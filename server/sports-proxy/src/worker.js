/**
 * Shasha sports proxy (v2): asks ESPN's public site API once for every TV and answers in the Shasha sports format
 * (see espn.js). ESPN's API is unofficial; everything that knows its shape is in espn.js, so when ESPN changes, the
 * fix is a proxy deploy, not an app update.
 *
 *   GET /v2/day?date=YYYY-MM-DD&tz=Area/City   every game of the allowed leagues that starts on that local day
 *   GET /v2/game?id=<league>:<event>           one game with events, stats and line-ups
 *   GET /v2/table?league=<sport>/<league>      league table
 *   GET /v2/scorers?league=soccer/<league>     top scorers (football)
 *   GET /v2/rounds?league=soccer/<league>      the season's rounds (blocks of match dates) and the current one
 *   GET /v2/round?league=…&id=YYYYMMDD-YYYYMMDD one round's games
 *   GET /v2/team?id=<team id>                  a team's recent results and next games, all competitions
 *   GET /v2/teams?league=<sport>/<league>      a league's teams
 *   GET /v2/teams?q=name                       teams by name (3 to 30 letters), allowed sports only
 *   GET /v2/names?q=name&q=name…               each team's names in other languages, from Wikidata (at most 10)
 * Anything else, and any league not in espn.js's list, is refused without asking ESPN.
 *
 * Answers are cached for everyone (Cache API): a day with a game on for LIVE_TTL, otherwise DAY_TTL; one game
 * LIVE_TTL while it is on and for good once it is over. When ESPN can't be reached the last answer is served with
 * `x-shasha-stale: 1`.
 *
 * Settings (wrangler.toml vars / secrets):
 *   APP_TOKEN   optional secret: when set, requests must carry it in `x-shasha-app`
 *   UPSTREAM    ESPN site API base (default https://site.api.espn.com/apis)
 *   SEARCH      ESPN search base (default https://site.api.espn.com/apis/common/v3/search)
 *   DAY_TTL     seconds a day with nothing on stays fresh  (default 600)
 *   LIVE_TTL    seconds anything being played stays fresh (default 30)
 *   SLOW_TTL    seconds tables, scorers, rounds and team lists stay fresh (default 3600; team lists 7 days)
 *   BOXERBOOK_KEY  optional secret: Boxerbook API key (boxing; without one Boxerbook may refuse a cloud network)
 *
 * No dependencies: runs on Cloudflare Workers and, for tests, on Node 18+.
 */
import * as bein from './bein.js';
import * as boxerbook from './boxerbook.js';
import * as espn from './espn.js';
import * as wikidata from './wikidata.js';

const DEFAULT_UPSTREAM = 'https://site.api.espn.com/apis';
// site.web.api.espn.com answers 403 to Cloudflare Workers; site.api.espn.com serves the same search.
const DEFAULT_SEARCH = 'https://site.api.espn.com/apis/common/v3/search';
const KEEP_SECONDS = 3 * 24 * 3600; // stale answers to fall back on
const ORIGIN = 'https://shasha-sports.internal'; // cache keys only
const FOREVER = 30 * 24 * 3600;
/** ESPN's numeric football league ids, for its combined list (`soccer/all`), which names leagues only by number. */
const SOCCER_BY_NUMBER = Object.fromEntries(espn.LEAGUES.filter((l) => l.espn).map((l) => [l.espn, l]));

export default {
  async fetch(request, env) {
    return handle(request, env, { fetch: (...a) => fetch(...a), cache: caches.default, now: () => Date.now() });
  },
};

/** The proxy with its outside world passed in, so tests can run it. */
export async function handle(request, env, deps) {
  if (request.method !== 'GET') return json({ error: 'GET only' }, 405);
  if (env.APP_TOKEN && request.headers.get('x-shasha-app') !== env.APP_TOKEN) return json({ error: 'unknown app' }, 401);
  const url = new URL(request.url);
  const cfg = settings(env);
  const p = url.searchParams;
  const path = url.pathname.replace(/\/+$/, '');
  try {
    switch (path) {
      case '/v2/day': return answer(await day(p, cfg, deps));
      case '/v2/game': return answer(await oneGame(p, cfg, deps));
      case '/v2/tv': return answer(await tv(p, cfg, deps));
      case '/v2/table': return answer(await leagueAsk(p, 'table', cfg, deps));
      case '/v2/scorers': return answer(await leagueAsk(p, 'scorers', cfg, deps));
      case '/v2/rounds': return answer(await leagueAsk(p, 'rounds', cfg, deps));
      case '/v2/round': return answer(await round(p, cfg, deps));
      case '/v2/team': return answer(await teamGames(p, cfg, deps));
      case '/v2/teams': return answer(await teams(p, cfg, deps));
      case '/v2/athlete': return answer(await athleteAsk(p, cfg, deps));
      case '/v2/names': return answer(await otherNames(p, deps));
      default: return json({ error: 'not found' }, 404);
    }
  } catch (e) {
    return json({ error: 'upstream unavailable', detail: clean(`${e?.name || 'Error'}: ${e?.message || ''}`) }, 502);
  }
}

function settings(env) {
  const n = (v, d) => (Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v) : d);
  return {
    upstream: (env.UPSTREAM || DEFAULT_UPSTREAM).replace(/\/+$/, ''),
    search: (env.SEARCH || DEFAULT_SEARCH).replace(/\/+$/, ''),
    dayTtl: n(env.DAY_TTL, 600),
    liveTtl: n(env.LIVE_TTL, 30),
    slowTtl: n(env.SLOW_TTL, 3600),
    tvTtl: n(env.TV_TTL, 3600),
    boxerbookKey: env.BOXERBOOK_KEY || '',
  };
}

const bad = (why) => ({ errorStatus: 400, data: { error: why } });
const playing = (g) => g.status === 'live';
/** Within three hours of kick-off: the lists are kept short then too, so a game shows as live at once. */
const near = (g, now) => g.status === 'scheduled' && Math.abs(g.start - now) < 3 * 3600 * 1000;

/**
 * A day in the viewer's zone spans one or two UTC days. Each UTC day is one cached list for everyone (football from
 * ESPN's combined list, the other sports one league at a time) and is cut to the viewer's day here.
 */
async function day(p, cfg, deps) {
  const date = p.get('date') || '';
  const zone = p.get('tz') || 'UTC';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return bad('date must be YYYY-MM-DD');
  if (!validZone(zone)) return bad('unknown tz');
  const start = zonedMidnight(date, zone);
  const end = zonedMidnight(nextDate(date), zone);
  const utcDays = [...new Set([utcDate(start), utcDate(end - 1)])];
  const [box, ...lists] = await Promise.all([boxing(cfg, deps), ...utcDays.map((d) => utcDay(d, cfg, deps))]);
  const failed = lists.find((l) => l.errorStatus);
  if (failed && lists.every((l) => l.errorStatus)) return failed;
  const seen = new Set();
  const boxingGames = box.data?.games || [];
  const games = [...lists.flatMap((l) => l.data?.games || []), ...boxingGames]
    .filter((g) => g.start >= start && g.start < end && !seen.has(g.id) && seen.add(g.id))
    .sort((a, b) => a.start - b.start);
  // A golf tournament runs four days, an F1 session a couple of hours: kept when it overlaps the day.
  const seenFields = new Set();
  const fields = lists.flatMap((l) => l.data?.fields || [])
    .filter((f) => f.start < end && (f.end || f.start + f.length * 60000) > start && !seenFields.has(f.id) && seenFields.add(f.id))
    .sort((a, b) => a.start - b.start);
  // Boxerbook's terms ask for a credit wherever its data is shown.
  const credits = games.some((g) => g.league?.id === boxerbook.LEAGUE.id) ? [boxerbook.CREDIT] : undefined;
  return { data: { games, fields, ...(credits ? { credits } : {}) }, stale: lists.some((l) => l.stale) };
}

/**
 * Boxing from Boxerbook (ESPN has none): the next 30 days and the last 14 days' results in one answer for everyone,
 * kept an hour (15 minutes on a fight night). Its free quota is small, so it is asked at most that often. A bout
 * keeps the start the schedule gave it once it has moved to the results. Fails soft: no boxing, the rest stands.
 */
async function boxing(cfg, deps) {
  const name = 'boxerbook/v2'; // v2: boxers by slug
  const ttl = (body) => ((body.games || []).some((g) => g.status === 'scheduled' && Math.abs(g.start - deps.now()) < 12 * 3600 * 1000) ? 900 : cfg.slowTtl);
  const got = await cached(name, ttl, deps, async () => {
    const old = await deps.cache.match(cacheKey(name));
    // Starts older than the results window are of no more use.
    const kept = old ? (await old.json())?.starts || {} : {};
    const starts = Object.fromEntries(Object.entries(kept).filter(([, t]) => t > deps.now() - 16 * 24 * 3600 * 1000));
    const ask = (path) => fetchBoxerbook(path, cfg, deps);
    const [sched, res] = await Promise.all([ask('/schedule?when=30d'), ask('/results?days=14').catch(() => null)]);
    return boxerbook.games(sched, res, starts);
  });
  return got.errorStatus ? { data: { games: [] } } : got;
}

async function fetchBoxerbook(path, cfg, deps) {
  const headers = { accept: 'application/json', 'user-agent': 'ShashaSportsProxy/2', ...(cfg.boxerbookKey ? { 'x-api-key': cfg.boxerbookKey } : {}) };
  const r = await deps.fetch(`${boxerbook.BASE}${path}`, { headers });
  if (!r.ok) throw new Error(`boxerbook ${r.status}`);
  return r.json();
}

/** A league's table, kept as long as /v2/table keeps it (the same cache). */
function tableOf(id, cfg, deps) {
  return cached(`table/${id}`, cfg.slowTtl, deps, async () => ({ rows: espn.table(id, await upstream(`${cfg.upstream}/v2/sports/${id}/standings`, deps)) }));
}

/**
 * Which channels air a UTC day's games, from beIN's guide (MENA): { airings: { [gameId]: [{ name, id?, lang? }] } }.
 * Its own route: a day's list is near the request limit already. A Qatar date runs 21:00–21:00 UTC, so two are read.
 */
async function tv(p, cfg, deps) {
  const date = p.get('date') || '';
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return bad('date must be YYYY-MM-DD');
  const day = await utcDay(date, cfg, deps);
  if (day.errorStatus) return day;
  const pages = await Promise.all([date, nextDate(date)].map((q) => cached(`bein/${q}`, cfg.tvTtl, deps, async () => {
    const r = await deps.fetch(bein.url(q), { headers: { 'user-agent': 'Mozilla/5.0', accept: 'text/html' } });
    if (!r.ok) throw new Error(`bein ${r.status}`);
    return { airings: bein.airings(await r.text()) };
  })));
  const list = pages.flatMap((pg) => pg.data?.airings || []);
  return { data: { airings: bein.join(day.data?.games || [], list) }, stale: day.stale || pages.some((pg) => pg.stale || pg.errorStatus) };
}

async function utcDay(d, cfg, deps) {
  const compact = d.replaceAll('-', '');
  const ttl = (body) => ([...(body.games || []), ...(body.fields || [])].some((g) => playing(g) || near(g, deps.now())) ? cfg.liveTtl : cfg.dayTtl);
  return cached(`day/${d}`, ttl, deps, async () => {
    const others = espn.LEAGUES.filter((l) => espn.sportOf(l.id) !== 'soccer');
    // A UFC card is filed under the day it opens (prelims at 22:00 UTC); its main card runs past midnight, so
    // the day before is asked too, and each bout is kept by its own start.
    const before = previousDate(d).replaceAll('-', '');
    const [football, earlierCards, ...rest] = await Promise.all([
      upstream(`${cfg.upstream}/site/v2/sports/soccer/all/scoreboard?dates=${compact}`, deps),
      upstream(`${cfg.upstream}/site/v2/sports/mma/ufc/scoreboard?dates=${before}`, deps).catch(() => null),
      ...others.map((l) => upstream(`${cfg.upstream}/site/v2/sports/${l.id}/scoreboard?dates=${compact}`, deps).catch(() => null)),
    ]);
    const games = [];
    for (const e of football?.events || []) {
      // "s:600~l:775~e:401915290": the league's number is only in the uid.
      const number = /~l:(\d+)~/.exec(e.uid || '')?.[1];
      const league = number && SOCCER_BY_NUMBER[number];
      if (!league) continue;
      const g = espn.game(league.id, { name: league.name, abbreviation: league.short }, e);
      if (g) games.push(g);
    }
    const fields = [];
    rest.forEach((body, i) => {
      if (!body) return;
      games.push(...espn.scoreboard(others[i].id, body));
      fields.push(...espn.fields(others[i].id, body));
    });
    // Only the bouts that start on this UTC day; the card's earlier bouts belong to the day before.
    if (earlierCards) games.push(...espn.scoreboard('mma/ufc', earlierCards).filter((g) => utcDate(g.start) === d && !games.some((x) => x.id === g.id)));
    return { games, fields };
  });
}

/** One game: ESPN's summary, merged into the game from the day list when the proxy has it. */
async function oneGame(p, cfg, deps) {
  const id = p.get('id') || '';
  // "soccer/eng.1:401915290"; a UFC bout or tennis match adds its competition: "mma/ufc:600056789:401913649", "tennis/atp:865-2026:187758".
  if (/^boxing\/pro:\d{1,12}$/.test(id)) {
    const g = (await boxing(cfg, deps)).data?.games?.find((x) => x.id === id);
    return g ? { data: { game: g } } : { errorStatus: 404, data: { error: 'no such game' } };
  }
  const m = /^([a-z]+\/[a-z0-9._]+):(\d{1,12}(?:-\d{4})?)(?::(\d{1,12}))?$/.exec(id);
  if (!m || !espn.LEAGUE_IDS.has(m[1])) return bad('unknown game');
  const [, leagueId, event, comp] = m;
  const ttl = (body) => (body.game?.status === 'finished' ? FOREVER : body.game?.status === 'live' || near(body.game || {}, deps.now()) ? cfg.liveTtl : cfg.dayTtl);
  return cached(`game/${leagueId}/${event}${comp ? `/${comp}` : ''}`, ttl, deps, async () => {
    let g;
    if (espn.sportOf(leagueId) === 'mma') {
      // No summary for a fight card: its date from the year's cards (kept a while; ESPN's core API refuses the
      // proxy), then the bout from that day's scoreboard, which has the live status.
      const year = new Date(deps.now()).getUTCFullYear();
      let date;
      for (const y of [year, year - 1, year + 1]) {
        const cards = await cached(`ufc-cards/${y}`, cfg.slowTtl, deps, async () => ({
          cards: ((await upstream(`${cfg.upstream}/site/v2/sports/${leagueId}/scoreboard?dates=${y}`, deps)).events || []).map((e) => ({ id: String(e.id), date: e.date })),
        }));
        date = cards.data?.cards?.find((c) => c.id === event)?.date;
        if (date) break;
      }
      if (!date) throw new Error('no such card');
      const day = utcDate(Date.parse(date)).replace(/-/g, '');
      const board = await upstream(`${cfg.upstream}/site/v2/sports/${leagueId}/scoreboard?dates=${day}`, deps);
      g = espn.scoreboard(leagueId, board).find((x) => x.id === id);
    } else {
      const body = await upstream(`${cfg.upstream}/site/v2/sports/${leagueId}/summary?event=${event}`, deps);
      g = espn.summary(leagueId, body, null, comp);
    }
    if (!g) throw new Error('no such game');
    // A bout: both fighters' height, reach and stance (their pages are kept a day; a failed one leaves the tape short).
    if (espn.sportOf(leagueId) === 'mma') {
      const ids = [g.home.id, g.away.id].map((t) => t.split(':').pop());
      const pages = await Promise.all(ids.map((a) => cached(`fighter/${a}`, cfg.slowTtl, deps, async () => espn.fighter(await upstream(`${cfg.upstream}/common/v3/sports/mma/ufc/athletes/${a}`, deps)))));
      const [h, w] = pages.map((p) => p.data || {});
      g.tape = { home: { ...(g.tape?.home || {}), ...h }, away: { ...(g.tape?.away || {}), ...w } };
    }
    return { game: g };
  });
}

/** A fighter's, player's, driver's or golfer's profile (photo, record, measures), kept a day. */
async function athleteAsk(p, cfg, deps) {
  const id = p.get('id') || '';
  if (/^boxing\/pro:[a-z0-9-]{1,80}$/.test(id)) return boxerAsk(id, cfg, deps);
  const path = espn.athletePath(id);
  if (!path) return bad('unknown athlete');
  return cached(`athlete2/${path}`, cfg.slowTtl, deps, async () => {
    const fighter = id.startsWith('mma/');
    const [page, overview] = await Promise.all([
      upstream(`${cfg.upstream}/common/v3/sports/${path}`, deps),
      fighter ? upstream(`${cfg.upstream}/common/v3/sports/${path}/overview`, deps).catch(() => null) : null,
    ]);
    const a = espn.athlete(page);
    if (!a) throw new Error('no such athlete');
    const f = overview && espn.fightOf(overview, id.split(':')[1]);
    return { athlete: { id, ...a, ...(f?.fight ? { fight: f.fight } : {}), ...(f?.belts?.length ? { belts: f.belts } : {}) } };
  });
}

/**
 * A boxer's profile, kept a day: the Boxerbook search by his name (record, division, country), Wikidata for his
 * photo, age and height (the id at the end of his slug), and his fights from the boxing answer.
 */
async function boxerAsk(id, cfg, deps) {
  const [fights, about] = await Promise.all([boxing(cfg, deps), cached(`boxer/${id}`, cfg.slowTtl * 24, deps, async () => {
    const key = id.split(':').pop();
    const qid = boxerbook.wikidataId(id);
    const [found, wiki] = await Promise.all([
      fetchBoxerbook(`/boxers/search?q=${encodeURIComponent(boxerbook.nameOf(id))}`, cfg, deps).then((b) => (b?.results || []).find((r) => r.slug === key) || null).catch(() => null),
      qid ? deps.fetch(`${wikidata.API}?action=wbgetentities&ids=${qid}&props=claims&format=json`, { headers: { accept: 'application/json', 'user-agent': 'ShashaSportsProxy/2' } })
        .then((r) => (r.ok ? r.json() : null)).then((b) => boxerbook.wikiProfile(b, qid, deps.now())).catch(() => ({})) : {},
    ]);
    return { found, wiki };
  })]);
  // His next or last fight from the current boxing answer (the profile above is kept a day).
  const a = boxerbook.athlete(id, { ...(about.data || {}), games: fights.data?.games || [], now: deps.now() });
  return a ? { data: { athlete: a }, stale: about.stale } : bad('unknown athlete');
}

function leagueOf(p, need) {
  const league = p.get('league') || '';
  const known = espn.LEAGUES.find((l) => l.id === league);
  if (!known) return null;
  if (need === 'table' && !known.table) return null;
  if ((need === 'scorers' || need === 'rounds') && espn.sportOf(league) !== 'soccer') return null;
  return known;
}

async function leagueAsk(p, what, cfg, deps) {
  const league = leagueOf(p, what);
  if (!league) return bad(`no ${what} for this league`);
  const id = league.id;
  switch (what) {
    case 'table':
      return tableOf(id, cfg, deps);
    case 'scorers':
      return cached(`scorers/${id}`, cfg.slowTtl, deps, async () => ({ scorers: espn.scorers(id, await upstream(`${cfg.upstream}/site/v2/sports/${id}/statistics`, deps)) }));
    default: {
      const got = await cached(`rounds/${id}`, cfg.slowTtl, deps, async () => ({ rounds: espn.rounds(await upstream(`${cfg.upstream}/site/v2/sports/${id}/scoreboard`, deps)) }));
      if (got.errorStatus) return got;
      // The current round: the one on now, else the next, else the last.
      const today = utcDate(deps.now());
      const list = got.data.rounds || [];
      const current = list.find((r) => r.from <= today && today <= r.to) || list.find((r) => r.from > today) || list[list.length - 1];
      return { data: { rounds: list, current: current?.id }, stale: got.stale };
    }
  }
}

/** One round's games: each of its dates from the league's scoreboard (at most four). */
async function round(p, cfg, deps) {
  const league = leagueOf(p, 'rounds');
  if (!league) return bad('no rounds for this league');
  const m = /^(\d{8})-(\d{8})$/.exec(p.get('id') || '');
  if (!m) return bad('round id must be YYYYMMDD-YYYYMMDD');
  const from = Date.parse(`${m[1].slice(0, 4)}-${m[1].slice(4, 6)}-${m[1].slice(6)}T00:00:00Z`);
  const to = Date.parse(`${m[2].slice(0, 4)}-${m[2].slice(4, 6)}-${m[2].slice(6)}T00:00:00Z`);
  const days = (to - from) / 86400000;
  if (!(days >= 0 && days <= 3)) return bad('a round is at most four days');
  const ttl = (body) => ((body.games || []).some((g) => playing(g) || near(g, deps.now())) ? cfg.liveTtl : cfg.slowTtl);
  return cached(`round/${league.id}/${m[0]}`, ttl, deps, async () => {
    const dates = Array.from({ length: days + 1 }, (_, i) => utcDate(from + i * 86400000).replaceAll('-', ''));
    const bodies = await Promise.all(dates.map((d) => upstream(`${cfg.upstream}/site/v2/sports/${league.id}/scoreboard?dates=${d}`, deps)));
    return { games: bodies.flatMap((b) => espn.scoreboard(league.id, b)).sort((a, b) => a.start - b.start) };
  });
}

/** A team's last results and next games. Football clubs: every competition; other sports: their league. */
async function teamGames(p, cfg, deps) {
  const id = p.get('id') || '';
  // A boxer: his bouts in Boxerbook's 30 days ahead and 14 days back (the answer the day lists use).
  if (/^boxing\/pro:[\p{L}\p{N}-]{1,60}$/u.test(id)) {
    const box = await boxing(cfg, deps);
    return { data: { games: (box.data?.games || []).filter((g) => g.home.id === id || g.away.id === id).sort((a, b) => a.start - b.start) }, stale: box.stale };
  }
  const m = /^(soccer|[a-z]+\/[a-z0-9._]+):(\d{1,10})$/.exec(id);
  if (!m || (m[1] !== 'soccer' && !espn.LEAGUE_IDS.has(m[1]))) return bad('unknown team');
  const base = m[1] === 'soccer' ? 'soccer/all' : m[1];
  const ttl = (body) => ((body.games || []).some((g) => playing(g) || near(g, deps.now())) ? cfg.liveTtl : cfg.slowTtl);
  return cached(`team/${m[1]}/${m[2]}`, ttl, deps, async () => {
    const [past, next] = await Promise.all([
      upstream(`${cfg.upstream}/site/v2/sports/${base}/teams/${m[2]}/schedule`, deps),
      upstream(`${cfg.upstream}/site/v2/sports/${base}/teams/${m[2]}/schedule?fixture=true`, deps).catch(() => null),
    ]);
    const sport = m[1].split('/')[0];
    const pick = (body) => (sport === 'soccer' ? espn.schedule('soccer', body) : espn.scoreboard(m[1], { leagues: [{}], events: (body?.events || []).map(espn.flattenScores) }));
    const seen = new Set();
    const games = [...pick(past), ...(next ? pick(next) : [])].filter((g) => !seen.has(g.id) && seen.add(g.id)).sort((a, b) => a.start - b.start);
    return { games };
  });
}

/** A league's teams, or teams by name in the allowed sports. */
async function teams(p, cfg, deps) {
  if (p.has('league')) {
    const league = leagueOf(p, 'teams');
    if (!league) return bad('unknown league');
    return cached(`teams/${league.id}`, 7 * 24 * 3600, deps, async () => ({
      teams: espn.teams(league.id, await upstream(`${cfg.upstream}/site/v2/sports/${league.id}/teams`, deps)),
    }));
  }
  const q = String(p.get('q') || '').normalize('NFC').toLowerCase().replace(/[^\p{L}\p{N} ]+/gu, ' ').replace(/\s+/g, ' ').trim();
  if (q.length < 3 || q.length > 30) return bad('q must be 3 to 30 letters');
  return cached(`teams/q4/${encodeURIComponent(q)}`, 7 * 24 * 3600, deps, async () => {
    const [body, people, boxers] = await Promise.all([
      upstream(`${cfg.search}?query=${encodeURIComponent(q)}&limit=25&type=team`, deps),
      upstream(`${cfg.search}?query=${encodeURIComponent(q)}&limit=25&type=player`, deps).catch(() => null),
      // Boxers from Boxerbook (ESPN has no boxing); a refusal leaves the rest of the search.
      fetchBoxerbook(`/boxers/search?q=${encodeURIComponent(q)}`, cfg, deps).catch(() => null),
    ]);
    const found = (body?.items || []).map((t) => {
      const league = t.sport && (t.defaultLeagueSlug || t.league) ? `${t.sport}/${t.defaultLeagueSlug || t.league}` : null;
      // Teams of sports and leagues the app shows; football clubs from any league (their games come through cups).
      if (!league || !(t.sport === 'soccer' || espn.LEAGUE_IDS.has(league))) return null;
      const team = espn.team(league, { ...t, logos: t.logos });
      const known = espn.LEAGUES.find((l) => l.id === league);
      return team && { ...team, league: league, leagueName: known?.name };
    }).filter(Boolean);
    // Fighters and tennis players stand in for teams (as on their fight cards and matches): the flag is their crest.
    const athletes = (people?.items || []).map((a) => {
      const league = espn.athleteLeague(a);
      if (!league || a.isRetired) return null;
      const t = espn.team(league, { id: a.id, displayName: a.displayName, shortDisplayName: a.shortName, abbreviation: espn.initials(a.displayName), logo: a.flag?.href });
      const known = espn.LEAGUES.find((l) => l.id === league);
      return t && { ...t, league, leagueName: known?.name };
    }).filter(Boolean);
    return { teams: [...found, ...athletes, ...boxerbook.search(boxers)] };
  });
}

/**
 * Names in other languages for up to [MAX_NAMES] teams, each cached a month on its own (a team's names don't change;
 * a team Wikidata doesn't know is cached as none, so it isn't asked again).
 */
const MAX_NAMES = 10;
async function otherNames(p, deps) {
  const qs = [...new Set(p.getAll('q').map((q) => String(q).normalize('NFC').replace(/\s+/g, ' ').trim()))];
  if (qs.length === 0 || qs.length > MAX_NAMES || qs.some((q) => q.length < 3 || q.length > 60)) return bad(`q: 1 to ${MAX_NAMES} names of 3 to 60 letters`);
  // One team at a time: Wikidata throttles bursts. A team it failed on is left out (not cached), so the app asks again.
  const teams = {};
  let stale = false;
  for (const q of qs) {
    const r = await cached(`names/${encodeURIComponent(q.toLowerCase())}`, FOREVER, deps, async () => {
      const id = wikidata.pickEntity(await upstream(wikidata.searchUrl(q), deps), q);
      return { names: id ? wikidata.names(await upstream(wikidata.labelsUrl(id), deps), id, q) : [] };
    });
    if (r.errorStatus) continue;
    teams[q] = r.data?.names || [];
    stale ||= r.stale;
  }
  return { data: { teams }, stale };
}

/**
 * The cached answer when fresh; otherwise [make] (which asks ESPN), cached for everyone. When ESPN fails the last
 * answer is served, marked stale. [ttl] is seconds, or a function of the body giving seconds.
 */
async function cached(name, ttl, deps, make) {
  const key = cacheKey(name);
  const hit = await deps.cache.match(key);
  const storedAt = hit ? Number(hit.headers.get('x-stored-at')) : 0;
  const last = hit ? await hit.json() : null;
  const fresh = typeof ttl === 'function' ? (last ? ttl(last) : 0) : ttl;
  if (hit && deps.now() - storedAt < fresh * 1000) return { data: last, stale: false };
  let body;
  try {
    body = await make();
  } catch (e) {
    if (last) return { data: last, stale: true };
    return { errorStatus: 502, data: { error: 'upstream unavailable', detail: clean(`${e?.name || 'Error'}: ${e?.message || ''}`) } };
  }
  const seconds = typeof ttl === 'function' ? ttl(body) : ttl;
  await deps.cache.put(key, new Response(JSON.stringify(body), {
    headers: { 'content-type': 'application/json', 'x-stored-at': String(deps.now()), 'cache-control': `max-age=${Math.max(KEEP_SECONDS, 2 * seconds)}` },
  }));
  return { data: body, stale: false };
}

async function upstream(url, deps) {
  const res = await deps.fetch(url, { headers: { accept: 'application/json', 'user-agent': 'ShashaSportsProxy/2' } });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return res.json();
}

function answer(r) {
  if (r.errorStatus) return json(r.data, r.errorStatus);
  return json(r.data, 200, r.stale ? { 'x-shasha-stale': '1' } : {});
}

/** A failure's reason, safe to show: no addresses, short. */
function clean(text) {
  return String(text).replace(/https?:\/\/\S+/g, '[url]').replace(/\s+/g, ' ').trim().slice(0, 200);
}

function json(body, status = 200, extra = {}) {
  return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json', 'cache-control': 'no-store', ...extra } });
}

function cacheKey(name) {
  return new Request(`${ORIGIN}/v2/${name}`);
}

function validZone(zone) {
  if (zone.length > 40 || !/^[A-Za-z_]+(\/[A-Za-z0-9_+\-]+){0,2}$/.test(zone)) return false;
  try { new Intl.DateTimeFormat('en-US', { timeZone: zone }); return true; } catch { return false; }
}

function utcDate(ms) {
  return new Date(ms).toISOString().slice(0, 10);
}

function nextDate(date) {
  return utcDate(Date.parse(`${date}T00:00:00Z`) + 86400000);
}

function previousDate(date) {
  return utcDate(Date.parse(`${date}T00:00:00Z`) - 86400000);
}

/** Epoch ms of 00:00 on [date] in [zone]. */
function zonedMidnight(date, zone) {
  const guess = Date.parse(`${date}T00:00:00Z`);
  let t = guess - offsetMs(guess, zone);
  t = guess - offsetMs(t, zone);
  return t;
}

function offsetMs(ms, zone) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: zone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
  }).formatToParts(new Date(ms));
  const v = Object.fromEntries(parts.map((x) => [x.type, x.value]));
  const asUtc = Date.UTC(Number(v.year), Number(v.month) - 1, Number(v.day), Number(v.hour), Number(v.minute), Number(v.second));
  return asUtc - Math.floor(ms / 1000) * 1000;
}
