/**
 * ESPN's public site API → the Shasha sports format (v2). ESPN's API is unofficial and changes without notice: all
 * knowledge of its shape lives in this file, so the app only ever reads the small format below and a change at ESPN
 * is fixed here, on the server, without an app update.
 *
 * Shasha format v2
 *   Game   { id, sport, league: {id, name, short}, status, start, clock?, minute?, period?, detail?, home, away,
 *            homeScore?, awayScore?, venue?, round?, tags[], broadcasts[], events[], stats?[], lineups?[] }
 *   Team   { id, name, short, names[], color?, crest? }
 *   status scheduled | live | finished | postponed | cancelled
 *   Event  { minute, extra?, team, player, kind: goal | own_goal | penalty_goal | yellow | red | sub, assist?, playerOut? }
 *   Stat   { kind: possession | shots | on_target | corners | fouls | yellow_cards, home, away }
 *   Lineup { team, formation?, starters[], bench[] }  Player { number?, name, position? }
 *   Row    { rank, team, played, won, drawn, lost, goalsFor, goalsAgainst, points, form?, note? }
 *   Scorer { name, team, goals }
 * Ids: game "<sport>/<league>:<event>", league "<sport>/<league>", team "soccer:<id>" (clubs play in several
 * competitions) or "<sport>/<league>:<id>" for the other sports.
 */

/** Sports the app knows, by ESPN sport path. */
export const SPORTS = {
  soccer: { kind: 'football', length: 90 },
  basketball: { kind: 'basketball', length: 48 },
  hockey: { kind: 'ice_hockey', length: 60 },
  baseball: { kind: 'baseball', length: 180 },
  football: { kind: 'american_football', length: 60 },
  rugby: { kind: 'rugby', length: 80 },
  mma: { kind: 'fight', length: 30 },
  tennis: { kind: 'tennis', length: 150 },
  racing: { kind: 'motorsport', length: 120 },
  golf: { kind: 'golf', length: 600 },
};

/**
 * The leagues the proxy asks ESPN about, and the only ones it accepts: [cup] marks knockout competitions (their
 * later rounds are tagged), [table] those with a league table.
 */
export const LEAGUES = [
  // Football: the follow list first, then the leagues people in the app's regions watch. [espn] is ESPN's league
  // number, which its combined football list uses instead of the slug.
  { id: 'soccer/eng.1', espn: '700', name: 'Premier League', short: 'PL', table: true },
  { id: 'soccer/esp.1', espn: '740', name: 'LaLiga', short: 'LL', table: true },
  { id: 'soccer/ger.1', espn: '720', name: 'Bundesliga', short: 'BL', table: true },
  { id: 'soccer/fra.1', espn: '710', name: 'Ligue 1', short: 'L1', table: true },
  { id: 'soccer/ita.1', espn: '730', name: 'Serie A', short: 'SA', table: true },
  { id: 'soccer/uefa.champions', espn: '775', name: 'Champions League', short: 'UCL', cup: true, table: true },
  { id: 'soccer/ksa.1', espn: '21231', name: 'Saudi Pro League', short: 'SPL', table: true },
  { id: 'soccer/afc.champions', espn: '3902', name: 'AFC Champions League Elite', short: 'ACL', cup: true },
  { id: 'soccer/fifa.world', espn: '606', name: 'World Cup', short: 'WC', cup: true },
  { id: 'soccer/afc.asian.cup', espn: '20219', name: 'Asian Cup', short: 'AC', cup: true },
  { id: 'soccer/uefa.euro', espn: '781', name: 'Euros', short: 'EURO', cup: true },
  { id: 'soccer/caf.nations', espn: '3908', name: 'Africa Cup of Nations', short: 'AFCON', cup: true },
  { id: 'soccer/global.gulf_cup', espn: '23107', name: 'Arabian Gulf Cup', short: 'GC', cup: true },
  { id: 'soccer/uefa.europa', espn: '776', name: 'Europa League', short: 'UEL', cup: true, table: true },
  { id: 'soccer/uefa.europa.conf', espn: '20296', name: 'Conference League', short: 'UECL', cup: true, table: true },
  { id: 'soccer/eng.2', espn: '3914', name: 'Championship', short: 'EFL', table: true },
  { id: 'soccer/eng.fa', espn: '3918', name: 'FA Cup', short: 'FAC', cup: true },
  { id: 'soccer/eng.league_cup', espn: '3920', name: 'Carabao Cup', short: 'EFL Cup', cup: true },
  { id: 'soccer/esp.copa_del_rey', espn: '3951', name: 'Copa del Rey', short: 'CDR', cup: true },
  { id: 'soccer/ger.dfb_pokal', espn: '3954', name: 'DFB-Pokal', short: 'DFB', cup: true },
  { id: 'soccer/ita.coppa_italia', espn: '3956', name: 'Coppa Italia', short: 'CI', cup: true },
  { id: 'soccer/fra.coupe_de_france', espn: '3952', name: 'Coupe de France', short: 'CDF', cup: true },
  { id: 'soccer/ksa.kings.cup', espn: '22057', name: "King's Cup", short: 'KC', cup: true },
  { id: 'soccer/ned.1', espn: '725', name: 'Eredivisie', short: 'ERE', table: true },
  { id: 'soccer/por.1', espn: '715', name: 'Liga Portugal', short: 'LP', table: true },
  { id: 'soccer/tur.1', espn: '3946', name: 'S\u00fcper Lig', short: 'SL', table: true },
  { id: 'soccer/sco.1', espn: '735', name: 'Scottish Premiership', short: 'SPFL', table: true },
  { id: 'soccer/bel.1', espn: '3901', name: 'Belgian Pro League', short: 'JPL', table: true },
  { id: 'soccer/usa.1', espn: '770', name: 'MLS', short: 'MLS', table: true },
  { id: 'soccer/uefa.nations', espn: '2395', name: 'Nations League', short: 'UNL', cup: true },
  { id: 'soccer/caf.champions', espn: '2391', name: 'CAF Champions League', short: 'CAFCL', cup: true },
  { id: 'soccer/conmebol.libertadores', espn: '783', name: 'Copa Libertadores', short: 'LIB', cup: true },
  { id: 'soccer/fifa.cwc', espn: '5501', name: 'Club World Cup', short: 'CWC', cup: true },
  { id: 'soccer/fifa.worldq.uefa', espn: '786', name: 'World Cup qualifying (Europe)', short: 'WCQ' },
  { id: 'soccer/fifa.worldq.afc', espn: '789', name: 'World Cup qualifying (Asia)', short: 'WCQ' },
  { id: 'soccer/fifa.worldq.caf', espn: '790', name: 'World Cup qualifying (Africa)', short: 'WCQ' },
  { id: 'soccer/fifa.worldq.conmebol', espn: '787', name: 'World Cup qualifying (South America)', short: 'WCQ' },
  { id: 'soccer/fifa.friendly', espn: '3922', name: 'International friendly', short: 'INT' },
  { id: 'basketball/nba', name: 'NBA', short: 'NBA', table: true },
  { id: 'basketball/euroleague', name: 'EuroLeague', short: 'EL' },
  { id: 'hockey/nhl', name: 'NHL', short: 'NHL', table: true },
  { id: 'baseball/mlb', name: 'MLB', short: 'MLB', table: true },
  { id: 'football/nfl', name: 'NFL', short: 'NFL', table: true },
  { id: 'rugby/270557', name: 'United Rugby Championship', short: 'URC' },
  { id: 'rugby/267979', name: 'Premiership Rugby', short: 'PREM' },
  { id: 'rugby/180659', name: 'Six Nations', short: '6N', cup: true },
  { id: 'rugby/164205', name: 'Rugby World Cup', short: 'RWC', cup: true },
  { id: 'rugby/242041', name: 'Super Rugby Pacific', short: 'SRP' },
  { id: 'rugby/270559', name: 'Top 14', short: 'T14' },
  { id: 'rugby/244293', name: 'The Rugby Championship', short: 'TRC', cup: true },
  { id: 'mma/ufc', name: 'UFC', short: 'UFC' },
  { id: 'tennis/atp', name: 'ATP', short: 'ATP' },
  { id: 'tennis/wta', name: 'WTA', short: 'WTA' },
  { id: 'racing/f1', name: 'Formula 1', short: 'F1' },
  { id: 'golf/pga', name: 'PGA Tour', short: 'PGA' },
  { id: 'golf/eur', name: 'DP World Tour', short: 'DPWT' },
  { id: 'golf/lpga', name: 'LPGA Tour', short: 'LPGA' },
  { id: 'golf/liv', name: 'LIV Golf', short: 'LIV' },
];
export const LEAGUE_IDS = new Set(LEAGUES.map((l) => l.id));

const str = (v) => (v === undefined || v === null ? undefined : String(v));
const num = (v) => {
  const n = Number(v);
  return v === '' || v === null || v === undefined || !Number.isFinite(n) ? undefined : n;
};
const hex = (c) => (typeof c === 'string' && /^[0-9a-f]{6}$/i.test(c) ? `#${c.toLowerCase()}` : undefined);
const https = (u) => (typeof u === 'string' && u.startsWith('https://') ? u : undefined);
const drop = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== undefined && v !== null && !(Array.isArray(v) && v.length === 0)));

export function sportOf(leagueId) {
  return leagueId.split('/')[0];
}

/** Sports whose events are a field (a grid, a leaderboard), not two sides: sent as `fields`, not games. */
export const FIELD_SPORTS = new Set(['racing', 'golf']);

/**
 * Football clubs, drivers and golfers have one id across all their competitions (a golfer plays the PGA and the
 * DP World Tour); other teams are per league.
 */
export function teamId(leagueId, espnTeamId) {
  const sport = sportOf(leagueId);
  return sport === 'soccer' || FIELD_SPORTS.has(sport) ? `${sport}:${espnTeamId}` : `${leagueId}:${espnTeamId}`;
}

/** An ESPN team (from a scoreboard, a summary or a teams list) → Team. */
export function team(leagueId, t) {
  if (!t || t.id === undefined) return undefined;
  const names = [t.displayName, t.shortDisplayName, t.name, t.location && t.name && t.location !== t.name ? `${t.location} ${t.name}` : undefined, t.location, t.nickname]
    .filter((n) => typeof n === 'string' && n.trim().length >= 2)
    .map((n) => n.trim());
  const logo = t.logo || (Array.isArray(t.logos) ? t.logos[0]?.href : undefined);
  return drop({
    id: teamId(leagueId, t.id),
    name: (t.displayName || t.name || '').trim(),
    short: (t.abbreviation || '').trim() || undefined,
    names: [...new Set(names)],
    color: hex(t.color),
    crest: https(logo),
  });
}

/** ESPN status → ours. */
export function status(s) {
  const name = s?.type?.name || '';
  if (/POSTPONED|DELAYED|SUSPENDED|RAIN_DELAY/.test(name)) return 'postponed';
  if (/CANCEL|ABANDON|FORFEIT/.test(name)) return 'cancelled';
  const state = s?.type?.state;
  if (state === 'in') return 'live';
  if (state === 'post') return 'finished';
  return 'scheduled';
}

const ORDINAL = { 1: '1st', 2: '2nd', 3: '3rd' };

/**
 * What a card shows while a game is on: football "67′" / "45+2′" / "HT", basketball "Q4 3:12", hockey "P2 12:00",
 * baseball "Top 5th", rugby "54′". The minute is football's and rugby's played minute, for the timeline.
 */
export function clock(sport, s) {
  const name = s?.type?.name || '';
  const shortDetail = s?.type?.shortDetail || '';
  if (name === 'STATUS_HALFTIME') return { clock: 'HT', minute: sport === 'rugby' ? 40 : 45 };
  if (name === 'STATUS_END_PERIOD' && sport !== 'soccer') return { clock: shortDetail || undefined };
  if (name === 'STATUS_EXTRA_TIME_HALF_TIME' || name === 'STATUS_END_OF_EXTRATIME') return { clock: 'ET', minute: 105 };
  if (name === 'STATUS_SHOOTOUT') return { clock: 'PEN', minute: 120 };
  const display = String(s?.displayClock ?? '');
  const period = num(s?.period);
  switch (sport) {
    case 'soccer':
    case 'rugby': {
      const m = /^(\d+)'?(?:\s*\+\s*(\d+))?/.exec(display);
      if (!m) return { clock: shortDetail || undefined };
      const base = Number(m[1]);
      const extra = m[2] ? Number(m[2]) : 0;
      return { clock: extra ? `${base}+${extra}′` : `${base}′`, minute: base + extra };
    }
    case 'basketball':
      return { clock: period ? `${period > 4 ? `OT${period - 4 > 1 ? period - 4 : ''}` : `Q${period}`} ${display}`.trim() : shortDetail || undefined };
    case 'hockey':
      return { clock: period ? `${period > 3 ? 'OT' : `P${period}`} ${display}`.trim() : shortDetail || undefined };
    case 'football':
      return { clock: period ? `${period > 4 ? 'OT' : `Q${period}`} ${display}`.trim() : shortDetail || undefined };
    case 'baseball':
      return { clock: shortDetail || (period ? `${ORDINAL[period] || `${period}th`}` : undefined) };
    default:
      return { clock: shortDetail || undefined };
  }
}

/** "round-of-16" → "Round of 16"; the regular season and league phases say nothing. */
export function roundName(slug) {
  // Only knockout stages name a round; season slugs ("2026-27-english-premier-league") and phases say nothing.
  if (!slug || !/round|final|semi|quarter|playoff|play-off|knockout/i.test(slug) || /\d{4}/.test(slug)) return undefined;
  const words = String(slug).replace(/[-_]+/g, ' ').trim();
  return words ? words[0].toUpperCase() + words.slice(1) : undefined;
}

export function tags(cup, slug, note) {
  const t = new Set();
  const text = `${slug || ''} ${note || ''}`.toLowerCase();
  if (/\bfinal\b/.test(text) && !/semi|quarter/.test(text)) t.add('final');
  if (cup && /round|semi|quarter|final|knockout|playoff|leg/.test(text)) t.add('knockout');
  return [...t];
}

/** Goals and cards from a scoreboard's `details` (soccer only). */
export function scoreboardEvents(leagueId, details) {
  if (!Array.isArray(details)) return [];
  return details.map((d) => {
    const text = (d.type?.text || '').toLowerCase();
    const kind = d.ownGoal ? 'own_goal' : d.penaltyKick && d.scoringPlay ? 'penalty_goal' : d.scoringPlay ? 'goal'
      : d.redCard || text.includes('red') ? 'red' : d.yellowCard || text.includes('yellow') ? 'yellow' : null;
    if (!kind) return null;
    const m = /^(\d+)'?(?:\s*\+\s*(\d+))?/.exec(String(d.clock?.displayValue || ''));
    const athlete = d.athletesInvolved?.[0]?.displayName;
    if (!m || !d.team?.id) return null;
    return drop({ minute: Number(m[1]), extra: m[2] ? Number(m[2]) : undefined, team: teamId(leagueId, d.team.id), player: athlete || '', kind });
  }).filter(Boolean);
}

/** One scoreboard event → Game (no stats or line-ups: those come with [summary]). */
export function game(leagueId, league, e, comp, extra) {
  const sport = sportOf(leagueId);
  const meta = SPORTS[sport];
  const c = comp || e?.competitions?.[0];
  if (!meta || !c) return null;
  const competitors = c.competitors || [];
  const home = competitors.find((x) => x.homeAway === 'home') || competitors[0];
  const away = competitors.find((x) => x.homeAway === 'away') || competitors[1];
  // Fights have athletes, not teams: the two fighters stand in.
  const side = (x) => team(leagueId, x?.team || (x?.athlete ? { id: x.athlete.id || x.id, displayName: x.athlete.displayName, shortDisplayName: x.athlete.shortName, abbreviation: (x.athlete.shortName || '').slice(0, 3).toUpperCase(), logo: x.athlete.flag?.href } : undefined));
  const h = side(home);
  const a = side(away);
  if (!h || !a) return null;
  // A bout or a match has its own status; a team game's is the event's.
  const stat = comp ? c.status : e.status || c.status;
  const st = status(stat);
  const live = st === 'live';
  const cl = live ? clock(sport, stat) : {};
  const slug = e.season?.slug;
  const note = (c.notes || []).map((n) => n.headline).filter(Boolean).join(' · ') || undefined;
  const known = LEAGUES.find((l) => l.id === leagueId);
  const cup = known?.cup;
  const broadcasts = [...new Set([
    ...(c.broadcasts || []).flatMap((b) => b.names || []),
    ...(c.geoBroadcasts || []).map((b) => b.media?.shortName).filter(Boolean),
  ])].slice(0, 12);
  const scored = st !== 'scheduled' && st !== 'postponed' && st !== 'cancelled';
  // Tennis: sets won (ESPN gives no total score).
  const sets = (x) => (Array.isArray(x?.linescores) ? x.linescores.filter((l) => l.winner).length : undefined);
  const score = (x) => (sport === 'tennis' ? sets(x) : num(x.score));
  return drop({
    id: comp ? `${leagueId}:${e.id}:${c.id}` : `${leagueId}:${e.id}`,
    sport: meta.kind,
    league: drop({ id: leagueId, name: known?.name || league?.name, short: known?.short || league?.abbreviation }),
    status: st,
    start: Date.parse(comp ? c.date || c.startDate || e.date : e.date || c.date) || 0,
    clock: cl.clock,
    minute: cl.minute,
    period: live ? num(stat?.period) : undefined,
    detail: !live && st !== 'finished' && st !== 'scheduled' ? stat?.type?.shortDetail : undefined,
    home: h,
    away: a,
    homeScore: scored ? score(home) : undefined,
    awayScore: scored ? score(away) : undefined,
    // A fight card names its city ("T-Mobile Arena, Las Vegas"), shown on the Fight night hero.
    venue: sport === 'mma' && c.venue?.fullName ? [c.venue.fullName, c.venue.address?.city].filter(Boolean).join(', ') : c.venue?.fullName || e.venue?.displayName,
    tape: sport === 'mma' ? tapeOf(home, away) : undefined,
    // Each team's last five league results, oldest first ("DWWWW"), as ESPN's scoreboard gives them.
    form: sport === 'soccer' && (home.form || away.form) ? drop({ home: formOf(home.form), away: formOf(away.form) }) : undefined,
    round: extra?.round || roundName(slug) || (cup ? note : undefined),
    tags: extra ? tags(true, undefined, extra.round) : tags(cup, slug, note),
    broadcasts,
    length: meta.length,
    events: sport === 'soccer' ? scoreboardEvents(leagueId, c.details) : [],
  });
}

/**
 * A league's scoreboard for one day → Games. A UFC card is one event with a bout per competition (the main event
 * last): each bout is a game. A tennis tournament groups its matches by draw: each singles match is a game.
 */
export function scoreboard(leagueId, body) {
  const league = body?.leagues?.[0];
  const sport = sportOf(leagueId);
  if (FIELD_SPORTS.has(sport)) return [];
  return (body?.events || []).flatMap((e) => {
    if (sport === 'mma') {
      const bouts = e.competitions || [];
      const card = e.shortName || e.name || '';
      return bouts.map((c, i) => {
        const weight = c.type?.abbreviation;
        const round = [card, i === bouts.length - 1 ? 'Main event' : undefined, weight].filter(Boolean).join(' · ');
        return game(leagueId, league, e, c, { round });
      });
    }
    if (sport === 'tennis') {
      return (e.groupings || [])
        .filter((g) => /singles/.test(g.grouping?.slug || ''))
        .flatMap((g) => (g.competitions || []).map((c) => game(leagueId, league, e, c, { round: [e.name, c.round?.displayName].filter(Boolean).join(' · ') })));
    }
    return [game(leagueId, league, e)];
  }).filter(Boolean);
}

/** Each fighter's record ("37-11-0") from the card; the rest of the tale of the tape comes with the bout's details. */
function tapeOf(home, away) {
  const rec = (x) => drop({ record: (x?.records || []).find((r) => r.type === 'total' || r.name === 'overall')?.summary });
  const h = rec(home);
  const a = rec(away);
  return h.record || a.record ? { home: h, away: a } : undefined;
}

/** A fighter's page → height, reach and stance for the tale of the tape. */
export function fighter(body) {
  const a = athlete(body) || {};
  return drop({ height: a.height, reach: a.reach, stance: a.stance });
}

/** The league path of a person's id ("mma/ufc:2504169", "golf:9478", "racing:4665") for ESPN's athlete page. */
export function athletePath(id) {
  const m = /^(mma\/ufc|tennis\/atp|tennis\/wta|golf|racing):(\d{1,12})$/.exec(String(id || ''));
  if (!m) return null;
  const league = m[1] === 'golf' ? 'golf/pga' : m[1] === 'racing' ? 'racing/f1' : m[1];
  return `${league}/athletes/${m[2]}`;
}

/**
 * A fighter's overview → their next fight, or their last one with its result: { next, card, start, opponent,
 * opponentId, result ("W", "L" or "D"), method ("U Dec", "KO/TKO"), round, title (the belt at stake) }; and the
 * belts they hold.
 */
export function fightOf(body, espnId) {
  const u = body?.upcomingFight;
  const e = u?.league?.events?.[0];
  if (!e) return null;
  const cs = e.competitors || [];
  const me = cs.find((c) => String(c.id) === String(espnId));
  const them = cs.find((c) => c !== me);
  if (!me || !them) return null;
  const done = e.status === 'post' || e.fullStatus?.type?.completed === true;
  const result = !done ? undefined : me.winner === true ? 'W' : them.winner === true ? 'L' : 'D';
  const start = Date.parse(e.date);
  return {
    fight: drop({
      next: !done,
      card: str(e.shortName) || str(e.name),
      start: Number.isFinite(start) ? start : undefined,
      opponent: str(them.displayName),
      opponentId: `mma/ufc:${them.id}`,
      opponentPhoto: https(them.headshot),
      result,
      method: done ? str(e.fullStatus?.result?.shortDisplayName) || str(e.fullStatus?.result?.displayName) : undefined,
      round: done ? num(e.period) || undefined : undefined,
      title: str(e.types?.[0]?.text),
    }),
    belts: (me.accolades || []).filter((a) => a.type === 'Belt').map((a) => str(a.name)).filter(Boolean),
  };
}

/**
 * An athlete's page → their profile: photo (the provider's headshot, allowed by the owner 2026-12-10), nickname,
 * country, age, and for fighters record, KO and submission wins, height, reach, stance, weight class and gym.
 */
export function athlete(body) {
  const a = body?.athlete;
  if (!a?.displayName) return null;
  const stat = (name) => (a.statsSummary?.statistics || []).find((s) => s.name === name)?.displayValue;
  const wins = (v) => num(String(v || '').split('-')[0]);
  return drop({
    name: a.displayName,
    nickname: str(a.nickname),
    photo: https(a.headshot?.href),
    country: str(a.citizenship),
    flag: https(a.flag?.href),
    age: num(a.age),
    height: str(a.displayHeight)?.replace(/\s+/g, ''),
    weight: str(a.displayWeight),
    reach: str(a.displayReach),
    stance: str(a.stance?.text),
    division: str(a.weightClass?.text),
    gym: str(a.association?.name),
    record: stat('wins-losses-draws'),
    ko: wins(stat('tkos-tkoLosses')),
    sub: wins(stat('submissions-submissionLosses')),
  });
}

const STAT_NAMES = {
  possessionPct: 'possession', totalShots: 'shots', shotsOnTarget: 'on_target', wonCorners: 'corners', foulsCommitted: 'fouls', yellowCards: 'yellow_cards',
};

/**
 * A summary (one game) → the Game with its events, stats and line-ups. [base] is the game from a scoreboard when
 * the proxy has it (the summary's header carries less).
 */
/** "DWWWW" → "DWWWW" (only W, D, L, at most five), else undefined. */
function formOf(s) {
  const f = String(s || '').toUpperCase().replace(/[^WDL]/g, '').slice(-5);
  return f || undefined;
}

/**
 * A football match's summary → each side's form (last five, oldest first), league position and points, and the
 * last meetings: { form, table: { home: { rank, points }, away }, h2h: { home, draws, away, games } }.
 */
export function matchFacts(body, homeId, awayId) {
  const espnId = (id) => String(id).split(':').pop();
  const [h, a] = [espnId(homeId), espnId(awayId)];
  const five = (id) => {
    const t = (body?.lastFiveGames || []).find((x) => String(x.team?.id) === id);
    const f = (t?.events || []).slice().sort((x, y) => Date.parse(x.gameDate) - Date.parse(y.gameDate)).map((e) => String(e.gameResult || '').toUpperCase()).filter((r) => 'WDL'.includes(r) && r).join('');
    return formOf(f);
  };
  const entries = (body?.standings?.groups || []).flatMap((grp) => grp?.standings?.entries || []);
  const row = (id) => {
    const e = entries.find((x) => String(x.id ?? x.team?.id) === id);
    if (!e) return undefined;
    const s = Object.fromEntries((e.stats || []).map((x) => [x.name, num(x.value ?? x.displayValue)]));
    return drop({ rank: s.rank, points: s.points });
  };
  const series = (body?.seasonseries || []).find((s) => s.type === 'head-to-head');
  const played = (series?.events || []).filter((e) => e.statusType?.completed);
  let hw = 0, aw = 0, dr = 0;
  for (const e of played) {
    const win = (e.competitors || []).find((c) => c.winner === true);
    const wid = win && String(win.team?.id ?? win.id);
    if (!win) dr++;
    else if (wid === h) hw++;
    else if (wid === a) aw++;
  }
  const form = drop({ home: five(h), away: five(a) });
  const table = drop({ home: row(h), away: row(a) });
  return drop({
    form: Object.keys(form).length ? form : undefined,
    table: table.home && table.away ? table : undefined,
    h2h: played.length ? { home: hw, draws: dr, away: aw, games: played.length } : undefined,
  });
}

export function summary(leagueId, body, base, compId) {
  // A bout or a tennis match: the competition with that id inside the event.
  const comps = body?.header?.competitions || [];
  const comp = compId ? comps.find((c) => String(c.id) === String(compId)) : comps[0];
  const league = body?.header?.league;
  let g = base;
  if (!g && comp && compId) g = game(leagueId, league, { id: body.header.id, date: comp.date, season: body.header.season, competitions: comps }, comp, {});
  if (!g && comp && !compId) g = game(leagueId, league, { ...comp, id: body.header.id, date: comp.date, status: comp.status, season: body.header.season, competitions: [comp] });
  if (!g) return null;
  const sport = sportOf(leagueId);
  const out = { ...g };
  if (sport === 'soccer') {
    Object.assign(out, matchFacts(body, g.home.id, g.away.id));
    const ev = (body.keyEvents || []).map((k) => {
      const type = (k.type?.type || k.type?.text || '').toLowerCase();
      const m = /^(\d+)'?(?:\s*\+\s*(\d+))?/.exec(String(k.clock?.displayValue || ''));
      if (!m || !k.team?.id) return null;
      const people = (k.participants || []).map((p) => p.athlete?.displayName).filter(Boolean);
      let kind = null;
      if (type.includes('own-goal') || type.includes('own goal')) kind = 'own_goal';
      else if (type.includes('penalty') && (type.includes('goal') || k.scoringPlay)) kind = 'penalty_goal';
      else if (type.includes('goal') || k.scoringPlay) kind = 'goal';
      else if (type.includes('red')) kind = 'red';
      else if (type.includes('yellow')) kind = 'yellow';
      else if (type.includes('substitution')) kind = 'sub';
      if (!kind || (type.includes('missed') || type.includes('saved'))) return null;
      return drop({
        minute: Number(m[1]), extra: m[2] ? Number(m[2]) : undefined, team: teamId(leagueId, k.team.id), kind,
        // ESPN lists the player coming on first for a substitution, and the scorer then the assist for a goal.
        player: people[0] || '',
        assist: kind === 'goal' ? people[1] : undefined,
        playerOut: kind === 'sub' ? people[1] : undefined,
      });
    }).filter(Boolean);
    if (ev.length) out.events = ev;
    const teams = body.boxscore?.teams || [];
    const byId = Object.fromEntries(teams.map((t) => [String(t.team?.id), Object.fromEntries((t.statistics || []).map((s) => [s.name, s.displayValue]))]));
    const homeStats = byId[g.home.id.split(':').pop()];
    const awayStats = byId[g.away.id.split(':').pop()];
    if (homeStats && awayStats) {
      out.stats = Object.entries(STAT_NAMES).map(([name, kind]) => {
        const hv = num(homeStats[name]);
        const av = num(awayStats[name]);
        return hv === undefined || av === undefined ? null : { kind, home: Math.round(hv), away: Math.round(av) };
      }).filter(Boolean);
    }
    const lineups = (body.rosters || []).map((r) => {
      const players = (r.roster || []).map((p) => drop({ number: num(p.jersey), name: p.athlete?.displayName || '', position: p.position?.abbreviation, starter: !!p.starter })).filter((p) => p.name);
      if (!players.length || !r.team?.id) return null;
      return drop({
        team: teamId(leagueId, r.team.id),
        formation: r.formation,
        starters: players.filter((p) => p.starter).map(({ starter, ...p }) => p),
        bench: players.filter((p) => !p.starter).map(({ starter, ...p }) => p),
      });
    }).filter(Boolean);
    if (lineups.length) out.lineups = lineups;
  }
  return drop(out);
}

/** A standings answer → table rows (first group: leagues; cups with groups give the first group only). */
export function table(leagueId, body) {
  const groups = body?.children?.length ? body.children : [body];
  const rows = groups.flatMap((grp) => {
    const entries = grp?.standings?.entries || [];
    return entries.map((en) => {
      const s = Object.fromEntries((en.stats || []).map((x) => [x.name, x.value ?? num(x.displayValue)]));
      const t = team(leagueId, en.team);
      if (!t) return null;
      return drop({
        rank: num(s.rank) ?? undefined,
        team: t,
        group: groups.length > 1 ? grp.name : undefined,
        played: num(s.gamesPlayed),
        won: num(s.wins),
        drawn: num(s.ties),
        lost: num(s.losses),
        goalsFor: num(s.pointsFor),
        goalsAgainst: num(s.pointsAgainst),
        // Other sports have no points: their "points" is a points difference. They rank by winning share.
        points: sportOf(leagueId) === 'soccer' ? num(s.points) : undefined,
        winShare: sportOf(leagueId) === 'soccer' ? undefined : num(s.winPercent),
        note: en.note?.description,
      });
    }).filter(Boolean);
  });
  const ranked = rows.sort((x, y) => (x.group || '').localeCompare(y.group || '')
    || (x.rank !== undefined && y.rank !== undefined ? x.rank - y.rank : (y.winShare ?? -1) - (x.winShare ?? -1)));
  let group = null;
  let n = 0;
  return ranked.map((r) => {
    if (r.group !== group) { group = r.group; n = 0; }
    n += 1;
    const { winShare, ...row } = r;
    return { ...row, rank: r.rank ?? n };
  });
}

/** The statistics answer → top scorers. */
export function scorers(leagueId, body) {
  const goals = (body?.stats || []).find((s) => s.name === 'goalsLeaders');
  return (goals?.leaders || []).map((l) => {
    const t = l.athlete?.team ? team(leagueId, l.athlete.team) : undefined;
    const n = /Goals:\s*(\d+)/.exec(l.displayValue || '');
    const value = num(l.value) ?? (n ? Number(n[1]) : undefined);
    if (!l.athlete?.displayName || value === undefined) return null;
    return drop({ name: l.athlete.displayName, team: t, goals: Math.round(value) });
  }).filter(Boolean).slice(0, 20);
}

/** A teams list → Teams. */
export function teams(leagueId, body) {
  const list = body?.sports?.[0]?.leagues?.[0]?.teams || [];
  return list.map((x) => team(leagueId, x.team)).filter(Boolean);
}

/** Schedules give each side's score as an object; scoreboards as a string. */
export function flattenScores(e) {
  for (const c of e?.competitions || []) for (const x of c.competitors || []) {
    if (x.score && typeof x.score === 'object') x.score = x.score.value ?? x.score.displayValue;
  }
  return e;
}

/** A team's schedule → Games (ESPN gives each its league; ones outside the proxy's list are left out). */
export function schedule(sportPath, body) {
  return (body?.events || []).map((e) => {
    const slug = typeof e.league === 'object' ? e.league?.slug : e.league;
    const leagueId = slug ? `${sportPath}/${slug}` : null;
    if (!leagueId || !LEAGUE_IDS.has(leagueId)) return null;
    flattenScores(e);
    return game(leagueId, typeof e.league === 'object' ? e.league : { name: slug }, e);
  }).filter(Boolean);
}

/**
 * The league's calendar (match dates) → rounds. ESPN has no matchday numbers, so a round is a block of match dates:
 * a weekend (Friday to Monday) or a midweek (Tuesday to Thursday), the way European leagues schedule them.
 */
export function rounds(body) {
  const cal = body?.leagues?.[0]?.calendar || [];
  const days = [...new Set(cal.map((c) => (typeof c === 'string' ? c : c?.startDate || c?.value || '')).map((d) => String(d).slice(0, 10)).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)))].sort();
  const block = (d) => {
    const t = Date.parse(`${d}T12:00:00Z`);
    const dow = new Date(t).getUTCDay(); // 0 Sunday … 6 Saturday
    // Days since the block began: a weekend block starts on Friday, a midweek one on Tuesday.
    const back = dow === 5 ? 0 : dow === 6 ? 1 : dow === 0 ? 2 : dow === 1 ? 3 : dow - 2;
    return new Date(t - back * 86400000).toISOString().slice(0, 10);
  };
  const out = [];
  for (const d of days) {
    const b = block(d);
    const last = out[out.length - 1];
    if (last && last.block === b) last.to = d;
    else out.push({ block: b, from: d, to: d });
  }
  return out.map((r) => ({ id: `${r.from.replaceAll('-', '')}-${r.to.replaceAll('-', '')}`, from: r.from, to: r.to }));
}

/** A search result's league when it is a UFC fighter, an ATP/WTA player, an F1 driver or a golfer; anyone else isn't followed by name. */
export function athleteLeague(a) {
  if (a?.type !== 'player') return null;
  if (a.sport === 'mma') return 'mma/ufc';
  if (a.sport === 'racing') return String(a.league || a.defaultLeagueSlug || '').toLowerCase() === 'f1' ? 'racing/f1' : null;
  if (a.sport === 'golf') {
    const slug = String(a.league || a.defaultLeagueSlug || '').toLowerCase();
    return ['pga', 'eur', 'lpga', 'liv'].includes(slug) ? `golf/${slug}` : null;
  }
  if (a.sport === 'tennis') {
    const slug = String(a.league || a.defaultLeagueSlug || '').toLowerCase();
    return slug === 'atp' || slug === 'wta' ? `tennis/${slug}` : null;
  }
  return null;
}

/** "Islam Makhachev" → "IM" (the tile's letters when the flag doesn't load). */
export function initials(name) {
  return String(name || '').split(/\s+/).filter(Boolean).map((w) => w[0]).join('').slice(0, 3).toUpperCase() || undefined;
}

/** ESPN's F1 session abbreviations → ours (the app names them in the viewer's language). */
const SESSIONS = { fp1: 'practice1', fp2: 'practice2', fp3: 'practice3', qual: 'qualifying', ss: 'sprint_qualifying', sprint: 'sprint', race: 'race' };

/**
 * A league's scoreboard → field events: each F1 session of a Grand Prix weekend, each golf tournament (its current
 * round). Entries are the drivers or players ranked once it has started: position (ties share it in golf, "T3"),
 * golf's score to par, the flag as their crest.
 */
export function fields(leagueId, body) {
  const sport = sportOf(leagueId);
  if (!FIELD_SPORTS.has(sport)) return [];
  const known = LEAGUES.find((l) => l.id === leagueId);
  const league = drop({ id: leagueId, name: known?.name, short: known?.short });
  return (body?.events || []).flatMap((e) => {
    if (sport === 'racing') {
      return (e.competitions || []).map((c) => field(leagueId, league, e, c, SESSIONS[String(c.type?.abbreviation || '').toLowerCase()] || c.type?.abbreviation));
    }
    const c = e.competitions?.[0];
    return c ? [field(leagueId, league, e, c, undefined)] : [];
  }).filter(Boolean);
}

function field(leagueId, league, e, c, session) {
  const sport = sportOf(leagueId);
  const meta = SPORTS[sport];
  const st = status(c.status || e.status);
  if (st === 'cancelled' || st === 'postponed') return null;
  const golf = sport === 'golf';
  const ranked = st !== 'scheduled';
  const entries = (c.competitors || []).map((x) => {
    const a = x.athlete;
    if (!a) return null;
    const t = team(leagueId, { id: a.id || x.id, displayName: a.displayName, shortDisplayName: a.shortName, abbreviation: initials(a.displayName), logo: a.flag?.href });
    return t && { ...t, order: num(x.order), score: golf ? str(x.score) : undefined };
  }).filter(Boolean);
  if (ranked) entries.sort((a, b) => (a.order ?? 9999) - (b.order ?? 9999));
  const out = entries.map((x, i) => {
    let pos = ranked ? x.order ?? i + 1 : undefined;
    let tied;
    if (ranked && golf && x.score) {
      const first = entries.findIndex((y) => y.score === x.score);
      pos = first + 1;
      tied = entries.filter((y) => y.score === x.score).length > 1 || undefined;
      // A tie for the lead after the last round goes to a playoff: ESPN's order has the winner first.
      if (st === 'finished' && pos === 1 && i > 0) { pos = 2; tied = entries.filter((y) => y.score === x.score).length > 2 || undefined; }
      if (st === 'finished' && i === 0) tied = undefined;
    }
    const { order, ...rest } = x;
    return drop({ ...rest, pos, tied });
  });
  const broadcasts = [...new Set([
    ...(c.broadcasts || []).flatMap((b) => b.names || []),
    ...(c.geoBroadcasts || []).map((b) => b.media?.shortName).filter(Boolean),
  ])].slice(0, 12);
  return drop({
    id: `${leagueId}:${e.id}:${c.id}`,
    sport: meta.kind,
    league,
    name: e.name,
    session,
    // ESPN's period is 0 before the first round and 5 in a playoff.
    round: golf && num(c.status?.period) > 0 ? Math.min(num(c.status.period), 4) : undefined,
    status: st,
    start: Date.parse(c.date || e.date) || 0,
    end: golf ? Date.parse(e.endDate) || undefined : undefined,
    length: meta.length,
    venue: c.venue?.fullName || e.circuit?.fullName || e.venue?.displayName,
    broadcasts,
    entries: out,
  });
}
