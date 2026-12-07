/**
 * Shasha sports proxy: one place that holds the sports provider's key and asks it once for every TV.
 *
 * The app calls the same requests it would make to API-Sports, without a key:
 *   GET /fixtures?date=YYYY-MM-DD&timezone=Area/City   football: today's games in the viewer's time zone
 *   GET /fixtures?live=all                             football: games being played now
 *   GET /fixtures?id=123                               football: one game with events and stats
 *   GET /<sport>/games?date=…&timezone=…               other sports (basketball, hockey, baseball, handball,
 *   GET /<sport>/games?id=123                          volleyball, rugby, american-football): same key, each
 *                                                      sport its own API and its own daily allowance
 *   GET /teams?search=name                             teams by name (3 to 30 letters or digits), for any sport
 *   GET /<sport>/teams?search=name                     under its own path, like games
 *   GET /teams?league=39&season=2025                   a league's teams (the app's "popular in your region")
 *   GET /standings?league=140&season=2025              football: a league's table (League page)
 *   GET /fixtures/rounds?league=140&season=2025        football: the season's rounds; &current=true for this one
 *   GET /fixtures?league=140&season=2025&round=…       football: one round's games
 *   GET /players/topscorers?league=140&season=2025     football: the league's top scorers
 * Anything else is refused. Other sports have no live list: while one of their games is on, the day list itself
 * is refreshed every LIVE_TTL. Answers are cached (Cache API) and shared by every install, so the number of
 * requests to the provider depends on time, not on how many people watch. Before the provider's daily
 * allowance runs out the proxy stops asking and serves the last answer it has.
 *
 * Settings (wrangler.toml vars / secrets):
 *   API_KEY      secret: the provider key (never sent to the app, never logged)
 *   APP_TOKEN    optional secret: when set, requests must carry it in `x-shasha-app`
 *   UPSTREAM     provider base URL (default API-Football v3)
 *   DAY_TTL      seconds a day's fixtures stay fresh   (default 3600)
 *   LIVE_TTL     seconds live scores stay fresh        (default 900: sized for the free plan's 100 a day)
 *   DETAIL_TTL   seconds one game's details stay fresh (default 300)
 *   RESERVE      provider requests kept back           (default 5)
 *   PER_MINUTE   provider requests a minute, all sports (default 3: the free plan refuses a few more)
 *   TEAMS_TTL    seconds a team search or league list stays fresh (default 7 days: teams rarely change)
 *
 * No dependencies: runs on Cloudflare Workers and, for tests, on Node 18+.
 */

const DEFAULT_UPSTREAM = 'https://v3.football.api-sports.io';
/** Other API-Sports APIs (one host each); the same key works for all. */
const OTHER_SPORTS = ['basketball', 'hockey', 'baseball', 'handball', 'volleyball', 'rugby', 'american-football'];
/** Statuses of a game not being played (scheduled, over, called off) across API-Sports' sports. */
const NOT_PLAYING = new Set(['NS', 'TBD', 'FT', 'AOT', 'AET', 'AP', 'PEN', 'POST', 'CANC', 'ABD', 'AWD', 'WO', 'SUSP', 'INTR', 'PST']);
/** Cache name of the provider's count. Was 'budget' before 2026-12-05, when a per-minute refusal could zero a day. */
const QUOTA = 'quota';
const KEEP_SECONDS = 2 * 24 * 3600; // how long the cache keeps stale answers to fall back on
/**
 * Provider requests made this minute. The free plan refuses beyond a few a minute across all sports, so the proxy
 * stops itself first and spreads a new day's lists over the next minutes. Kept in memory: one Worker instance
 * serves a data centre's requests, which is where the bursts come from.
 */
const GATE = { minute: -1, used: 0 };
const ORIGIN = 'https://shasha-sports.internal'; // cache keys only

export default {
  async fetch(request, env) {
    return handle(request, env, { fetch: (...a) => fetch(...a), cache: caches.default, now: () => Date.now(), gate: GATE });
  },
};

/** The proxy with its outside world passed in, so tests can run it. */
export async function handle(request, env, deps) {
  if (request.method !== 'GET') return json({ errors: { method: 'GET only' }, response: [] }, 405);
  if (env.APP_TOKEN && request.headers.get('x-shasha-app') !== env.APP_TOKEN) return json({ errors: { token: 'unknown app' }, response: [] }, 401);
  const url = new URL(request.url);
  const cfg = settings(env);
  const src = source(url.pathname, cfg);
  if (!src) return json({ errors: { path: 'not found' }, response: [] }, 404);
  const p = url.searchParams;
  try {
    if (src.endpoint === 'teams') return answer(await teams(src, p, cfg, deps));
    if (src.league || (src.endpoint === 'fixtures' && p.has('league'))) return answer(await league(src, p, cfg, deps));
    if (src.endpoint === 'fixtures' && src.sport === 'football' && p.has('team')) return answer(await teamSeason(src, p, cfg, deps));
    if (p.has('team')) return bad('team questions are football fixtures only');
    if (p.has('league')) return bad('league questions are football only');
    if (p.has('live')) {
      if (!src.live) return bad('no live list for this sport');
      if (p.get('live') !== 'all') return bad('live must be all');
      return answer(await cached(src, `live`, 'live=all', cfg.liveTtl, cfg, deps));
    }
    if (p.has('id')) {
      const id = p.get('id');
      if (!/^\d{1,10}$/.test(id)) return bad('id must be a number');
      // Only games the proxy has listed, so made-up ids can't spend the provider's allowance.
      if (!(await known(src, id, deps))) return json({ errors: { id: 'unknown game' }, response: [] }, 404);
      return answer(await cached(src, `id/${id}`, `id=${id}`, cfg.detailTtl, cfg, deps));
    }
    if (p.has('date')) {
      const date = p.get('date');
      const zone = p.get('timezone') || 'UTC';
      if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return bad('date must be YYYY-MM-DD');
      if (!validZone(zone)) return bad('unknown timezone');
      return answer(await localDay(src, date, zone, cfg, deps));
    }
    return bad('date, live or id needed');
  } catch (e) {
    // Never echo the provider's URL or the key: only the error's kind and a cleaned message.
    return json({ errors: { proxy: 'provider unavailable', detail: clean(`${e?.name || 'Error'}: ${e?.message || ''}`, cfg.key) }, response: [] }, 502);
  }
}

/**
 * Which provider API a path asks: football keeps its original names (`/fixtures`, cache keys without a prefix),
 * other sports live under `/<sport>/games` with their own cache keys and daily count.
 */
function source(pathname, cfg) {
  const path = pathname.replace(/\/+$/, '');
  if (path === '/fixtures') return { sport: 'football', upstream: cfg.upstream, endpoint: 'fixtures', live: true, prefix: '' };
  if (path === '/teams') return { sport: 'football', upstream: cfg.upstream, endpoint: 'teams', live: false, prefix: '' };
  // The League page's questions: football only, always by league and season.
  if (path === '/standings') return { sport: 'football', upstream: cfg.upstream, endpoint: 'standings', live: false, prefix: '', league: 'standings' };
  if (path === '/fixtures/rounds') return { sport: 'football', upstream: cfg.upstream, endpoint: 'fixtures/rounds', live: false, prefix: '', league: 'rounds' };
  if (path === '/players/topscorers') return { sport: 'football', upstream: cfg.upstream, endpoint: 'players/topscorers', live: false, prefix: '', league: 'scorers' };
  const m = /^\/([a-z-]{3,20})\/(games|teams)$/.exec(path);
  if (!m || !OTHER_SPORTS.includes(m[1])) return null;
  return { sport: m[1], upstream: `https://v1.${m[1]}.api-sports.io`, endpoint: m[2], live: false, prefix: `${m[1]}/` };
}

/**
 * Teams by name or by league. A search is cut to letters, digits and single spaces, lower-cased, so the same
 * name typed differently is one cached answer; both are kept TEAMS_TTL since teams rarely change.
 */
async function teams(src, p, cfg, deps) {
  if (p.has('search')) {
    const q = String(p.get('search')).normalize('NFC').toLowerCase().replace(/[^\p{L}\p{N} ]+/gu, ' ').replace(/\s+/g, ' ').trim();
    if (q.length < 3 || q.length > 30) return { errorStatus: 400, data: { errors: { request: 'search must be 3 to 30 letters' }, response: [] } };
    return cached(src, `teams/search/${encodeURIComponent(q)}`, `search=${encodeURIComponent(q)}`, cfg.teamsTtl, cfg, deps);
  }
  if (p.has('league')) {
    const league = p.get('league');
    const season = p.get('season') || '';
    if (!/^\d{1,6}$/.test(league)) return { errorStatus: 400, data: { errors: { request: 'league must be a number' }, response: [] } };
    if (!/^\d{4}(-\d{4})?$/.test(season)) return { errorStatus: 400, data: { errors: { request: 'season must be YYYY or YYYY-YYYY' }, response: [] } };
    const list = (s) => cached(src, `teams/league/${league}/${s}`, `league=${league}&season=${s}`, cfg.teamsTtl, cfg, deps);
    const got = await list(season);
    // The free plan only has older seasons ("try from 2022 to 2024"): a league's teams change little, so the
    // newest season allowed stands in.
    const allowed = /try from (\d{4}) to (\d{4})/i.exec(got.data?.errors?.detail || '');
    if (got.errorStatus && allowed && Number(season.slice(0, 4)) > Number(allowed[2])) {
      const year = allowed[2];
      const older = await list(season.includes('-') ? `${year}-${Number(year) + 1}` : year);
      // Kept under the season asked too, so the refused season isn't asked again every time.
      if (!older.errorStatus && !older.stale) await store(cacheKey(src.prefix + `teams/league/${league}/${season}`), older.data, cfg.teamsTtl, deps);
      return older;
    }
    return got;
  }
  return { errorStatus: 400, data: { errors: { request: 'search or league needed' }, response: [] } };
}

/**
 * A league's table, rounds, one round's games or top scorers (League page). Never a fallback to an older season:
 * a table from last season would pass for this one, so the plan's refusal goes to the app, which says so.
 * Tables, rounds and scorers change after games: kept DAY_TTL. A round with a game on is kept LIVE_TTL.
 */
async function league(src, p, cfg, deps) {
  const lg = p.get('league') || '';
  const season = p.get('season') || '';
  if (!/^\d{1,6}$/.test(lg)) return { errorStatus: 400, data: { errors: { request: 'league must be a number' }, response: [] } };
  if (!/^\d{4}$/.test(season)) return { errorStatus: 400, data: { errors: { request: 'season must be YYYY' }, response: [] } };
  const base = `league=${lg}&season=${season}`;
  switch (src.league) {
    case 'standings': return cached(src, `standings/${lg}/${season}`, base, cfg.dayTtl, cfg, deps);
    case 'scorers': return cached(src, `scorers/${lg}/${season}`, base, cfg.dayTtl, cfg, deps);
    case 'rounds': {
      if (p.has('current')) {
        if (p.get('current') !== 'true') return { errorStatus: 400, data: { errors: { request: 'current must be true' }, response: [] } };
        return cached(src, `rounds/${lg}/${season}/current`, `${base}&current=true`, cfg.dayTtl, cfg, deps);
      }
      return cached(src, `rounds/${lg}/${season}/all`, base, cfg.teamsTtl, cfg, deps);
    }
    default: {
      // /fixtures?league=…&season=…&round=…: one round (a whole season is too big to pass on).
      const round = String(p.get('round') || '').normalize('NFC');
      if (!/^[\p{L}\p{N} ._\-\/]{1,50}$/u.test(round)) return { errorStatus: 400, data: { errors: { request: 'round needed' }, response: [] } };
      const ttl = (body) => ((body.response || []).some(playing) ? cfg.liveTtl : cfg.dayTtl);
      return cached(src, `round/${lg}/${season}/${encodeURIComponent(round)}`, `${base}&round=${encodeURIComponent(round)}`, ttl, cfg, deps);
    }
  }
}

/**
 * Team page: /fixtures?team=…&season=… is one team's whole season in every competition (about 60 games at
 * most). Kept liveTtl while one of them is playing or starts within three hours, otherwise dayTtl.
 */
async function teamSeason(src, p, cfg, deps) {
  const team = p.get('team') || '';
  const season = p.get('season') || '';
  if (!/^\d{1,7}$/.test(team)) return { errorStatus: 400, data: { errors: { request: 'team must be a number' }, response: [] } };
  if (!/^\d{4}$/.test(season)) return { errorStatus: 400, data: { errors: { request: 'season must be YYYY' }, response: [] } };
  if ([...p.keys()].some((k) => k !== 'team' && k !== 'season')) return { errorStatus: 400, data: { errors: { request: 'only team and season' }, response: [] } };
  const near = (f) => Math.abs(gameTime(f) * 1000 - deps.now()) < 3 * 3600 * 1000;
  const ttl = (body) => ((body.response || []).some((f) => playing(f) || near(f)) ? cfg.liveTtl : cfg.dayTtl);
  return cached(src, `teamseason/${team}/${season}`, `team=${team}&season=${season}`, ttl, cfg, deps);
}

const gameId = (f) => f?.fixture?.id ?? f?.id;
const gameTime = (f) => f?.fixture?.timestamp ?? f?.timestamp ?? 0;
const playing = (f) => {
  const s = f?.fixture?.status?.short ?? f?.status?.short;
  return !!s && !NOT_PLAYING.has(s);
};

function settings(env) {
  const n = (v, d) => (Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v) : d);
  return {
    key: env.API_KEY || '',
    upstream: (env.UPSTREAM || DEFAULT_UPSTREAM).replace(/\/+$/, ''),
    dayTtl: n(env.DAY_TTL, 3600),
    liveTtl: n(env.LIVE_TTL, 900),
    detailTtl: n(env.DETAIL_TTL, 300),
    reserve: n(env.RESERVE, 5),
    perMinute: n(env.PER_MINUTE, 3),
    teamsTtl: n(env.TEAMS_TTL, 7 * 24 * 3600),
  };
}

/**
 * A day in the viewer's zone spans one or two UTC days. The provider is asked per UTC day (one answer for
 * everyone, whatever their zone) and the games are cut to the viewer's day here.
 */
async function localDay(src, date, zone, cfg, deps) {
  const start = zonedMidnight(date, zone);
  const end = zonedMidnight(nextDate(date), zone);
  const utcDays = [...new Set([utcDate(start), utcDate(end - 1)])];
  // Without a live list, a day with a game on is asked again as often as live scores would be.
  const ttl = src.live ? cfg.dayTtl : (body) => ((body.response || []).some(playing) ? cfg.liveTtl : cfg.dayTtl);
  const bodies = await Promise.all(utcDays.map((d) => cached(src, `date/${d}`, `date=${d}&timezone=UTC`, ttl, cfg, deps)));
  const failed = bodies.find((b) => b.errorStatus);
  if (failed && bodies.every((b) => b.errorStatus)) return failed;
  const games = bodies.flatMap((b) => b.data?.response || []).filter((f) => {
    const t = gameTime(f) * 1000;
    return t >= start && t < end;
  });
  return { data: { errors: [], results: games.length, response: games }, stale: bodies.some((b) => b.stale) };
}

/** Is this game in a day list the proxy already has (yesterday, today or tomorrow in UTC)? */
async function known(src, id, deps) {
  const now = deps.now();
  const names = [-1, 0, 1].map((off) => `date/${utcDate(now + off * 86400000)}`).concat(src.live ? ['live'] : []);
  for (const name of names) {
    const hit = await deps.cache.match(cacheKey(src.prefix + name));
    if (hit && ((await hit.json()).response || []).some((f) => String(gameId(f)) === id)) return true;
  }
  return false;
}

/**
 * The cached answer when it is fresh; otherwise one provider request (if the allowance allows), cached for
 * everyone. When the provider can't be asked, the last answer is served, marked stale. [ttl] is seconds, or a
 * function of the cached body giving seconds.
 */
async function cached(src, name, query, ttl, cfg, deps) {
  const key = cacheKey(src.prefix + name);
  const hit = await deps.cache.match(key);
  const storedAt = hit ? Number(hit.headers.get('x-stored-at')) : 0;
  const stale = hit ? await hit.json() : null;
  const fresh = typeof ttl === 'function' ? (stale ? ttl(stale) : 0) : ttl;
  if (hit && deps.now() - storedAt < fresh * 1000) return { data: stale, stale: false };

  if (!cfg.key) {
    return stale ? { data: stale, stale: true } : { errorStatus: 503, data: { errors: { proxy: 'provider key not set' }, response: [] } };
  }
  const left = await remaining(src, deps);
  if (left !== null && left <= cfg.reserve) {
    return stale ? { data: stale, stale: true } : { errorStatus: 503, data: { errors: { proxy: 'daily limit reached' }, response: [] } };
  }
  const gate = deps.gate || (deps.gate = { minute: -1, used: 0 });
  const minute = Math.floor(deps.now() / 60000);
  if (gate.minute !== minute) { gate.minute = minute; gate.used = 0; }
  if (gate.used >= cfg.perMinute) {
    // Not refused by the provider, just waiting our turn: the last answer if there is one, else ask again shortly.
    return stale ? { data: stale, stale: false } : { errorStatus: 429, retryAfter: 60 - Math.floor((deps.now() % 60000) / 1000), data: { errors: { proxy: 'busy, try again in a minute' }, response: [] } };
  }
  gate.used += 1;
  const res = await deps.fetch(`${src.upstream}/${src.endpoint}?${query}`, { headers: { 'x-apisports-key': cfg.key } });
  const header = res.headers.get('x-ratelimit-requests-remaining');
  if (header !== null && header !== '') await setRemaining(src, Number(header), deps);
  let body = null;
  try { body = await res.json(); } catch { body = null; }
  const errors = body && body.errors && (Array.isArray(body.errors) ? body.errors.length : Object.keys(body.errors).length);
  if (!res.ok || !body || errors) {
    const said = errors ? JSON.stringify(body.errors).toLowerCase() : '';
    const detail = errors ? clean(Object.values(body.errors).map((v) => (typeof v === 'string' ? v : JSON.stringify(v))).join('; '), cfg.key) : `HTTP ${res.status}`;
    // Too many requests this minute (the free plan allows a few a minute across all sports): try again shortly,
    // the day's allowance is untouched. Only the day's limit stops requests until 00:00 UTC.
    if (res.status === 429 || said.includes('minute')) {
      // The last answer, not marked stale: the mark tells the app scores are paused until 00:00 UTC.
      return stale ? { data: stale, stale: false } : { errorStatus: 429, data: { errors: { proxy: 'busy, try again in a minute', detail }, response: [] } };
    }
    if (said.includes('request')) await setRemaining(src, 0, deps);
    return stale ? { data: stale, stale: true } : { errorStatus: 502, data: { errors: { proxy: 'provider unavailable', detail }, response: [] } };
  }
  await store(key, body, ttl, deps);
  return { data: body, stale: false };
}

async function store(key, body, ttl, deps) {
  // Long-lived answers (team lists) are kept past their freshness too, to fall back on.
  const keep = Math.max(KEEP_SECONDS, typeof ttl === 'number' ? 2 * ttl : 0);
  await deps.cache.put(key, new Response(JSON.stringify(body), {
    headers: { 'content-type': 'application/json', 'x-stored-at': String(deps.now()), 'cache-control': `max-age=${keep}` },
  }));
}

/** The provider's own count of requests left today for this sport's API, as last seen (null: not seen yet). */
async function remaining(src, deps) {
  const hit = await deps.cache.match(cacheKey(src.prefix + QUOTA));
  if (!hit) return null;
  const { left, day } = await hit.json();
  return day === utcDate(deps.now()) ? left : null; // a new UTC day: the provider has reset
}

async function setRemaining(src, left, deps) {
  if (!Number.isFinite(left)) return;
  await deps.cache.put(cacheKey(src.prefix + QUOTA), new Response(JSON.stringify({ left, day: utcDate(deps.now()) }), {
    headers: { 'content-type': 'application/json', 'cache-control': `max-age=${KEEP_SECONDS}` },
  }));
}

function answer(r) {
  if (r.errorStatus) return json(r.data, r.errorStatus, r.retryAfter ? { 'retry-after': String(r.retryAfter) } : {});
  return json(r.data, 200, r.stale ? { 'x-shasha-stale': '1' } : {});
}

/** The provider's reason, safe to show: no key, no addresses, short. */
function clean(text, key) {
  let t = String(text);
  if (key) t = t.split(key).join('[key]');
  return t.replace(/https?:\/\/\S+/g, '[url]').replace(/\s+/g, ' ').trim().slice(0, 200);
}

function bad(why) {
  return json({ errors: { request: why }, response: [] }, 400);
}

function json(body, status = 200, extra = {}) {
  return new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json', 'cache-control': 'no-store', ...extra } });
}

function cacheKey(name) {
  return new Request(`${ORIGIN}/${name}`);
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

/** Epoch ms of 00:00 on [date] in [zone]. */
function zonedMidnight(date, zone) {
  const guess = Date.parse(`${date}T00:00:00Z`);
  // Two passes handle a zone whose offset differs on either side of the guess.
  let t = guess - offsetMs(guess, zone);
  t = guess - offsetMs(t, zone);
  return t;
}

/** The zone's offset from UTC at instant [ms]. */
function offsetMs(ms, zone) {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone: zone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
  }).formatToParts(new Date(ms));
  const v = Object.fromEntries(parts.map((p) => [p.type, p.value]));
  const asUtc = Date.UTC(Number(v.year), Number(v.month) - 1, Number(v.day), Number(v.hour), Number(v.minute), Number(v.second));
  return asUtc - Math.floor(ms / 1000) * 1000;
}
