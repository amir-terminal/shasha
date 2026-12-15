// Run: node --test server/sports-proxy/test/*.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import * as espn from '../src/espn.js';

const fx = (name) => JSON.parse(readFileSync(new URL(`./fixtures/${name}`, import.meta.url)));

test('a scoreboard becomes games with teams, score, venue, broadcasts and goals', () => {
  const games = espn.scoreboard('soccer/uefa.champions', fx('espn-cl-scoreboard.json'));
  assert.equal(games.length, 3);
  const g = games[0];
  assert.equal(g.id, 'soccer/uefa.champions:401915290');
  assert.equal(g.sport, 'football');
  assert.deepEqual(g.league, { id: 'soccer/uefa.champions', name: 'Champions League', short: 'UCL' });
  assert.equal(g.status, 'finished');
  assert.equal(g.home.id, 'soccer:510');
  assert.equal(g.home.name, 'Viking FK');
  assert.equal(g.home.color, '#000080');
  assert.match(g.home.crest, /^https:\/\//);
  assert.equal(g.homeScore, 3);
  assert.equal(g.awayScore, 2);
  assert.ok(g.broadcasts.includes('Paramount+'));
  const goals = g.events.filter((e) => e.kind.endsWith('goal'));
  assert.equal(goals.length, 5);
  assert.ok(goals.every((e) => e.team === 'soccer:510' || e.team === 'soccer:142'));
  // A game not started has no score.
  const later = games.find((x) => x.status === 'scheduled');
  if (later) assert.equal(later.homeScore, undefined);
});

test('other sports get their own ids and lengths', () => {
  const [g] = espn.scoreboard('basketball/nba', fx('espn-nba-scoreboard.json'));
  assert.equal(g.sport, 'basketball');
  assert.match(g.id, /^basketball\/nba:\d+$/);
  assert.match(g.home.id, /^basketball\/nba:\d+$/);
  assert.equal(g.length, 48);
  assert.ok(g.home.names.length >= 2, 'nickname and city kept for channel matching');
});

test('statuses and clocks', () => {
  const s = (name, state, displayClock, period, shortDetail) => ({ type: { name, state, shortDetail }, displayClock, period });
  assert.equal(espn.status(s('STATUS_POSTPONED', 'post')), 'postponed');
  assert.equal(espn.status(s('STATUS_CANCELED', 'post')), 'cancelled');
  assert.equal(espn.status(s('STATUS_FIRST_HALF', 'in')), 'live');
  assert.equal(espn.status(s('STATUS_FULL_TIME', 'post')), 'finished');
  assert.deepEqual(espn.clock('soccer', s('STATUS_FIRST_HALF', 'in', "67'")), { clock: '67′', minute: 67 });
  assert.deepEqual(espn.clock('soccer', s('STATUS_FIRST_HALF', 'in', "45'+2'")), { clock: '45+2′', minute: 47 });
  assert.deepEqual(espn.clock('soccer', s('STATUS_HALFTIME', 'in', "45'")), { clock: 'HT', minute: 45 });
  assert.deepEqual(espn.clock('basketball', s('STATUS_IN_PROGRESS', 'in', '3:12', 4)), { clock: 'Q4 3:12' });
  assert.deepEqual(espn.clock('basketball', s('STATUS_IN_PROGRESS', 'in', '1:00', 5)), { clock: 'OT 1:00' });
  assert.deepEqual(espn.clock('hockey', s('STATUS_IN_PROGRESS', 'in', '12:00', 2)), { clock: 'P2 12:00' });
  assert.deepEqual(espn.clock('baseball', s('STATUS_IN_PROGRESS', 'in', '0:00', 5, 'Top 5th')), { clock: 'Top 5th' });
});

test('round names only for knockout stages', () => {
  assert.equal(espn.roundName('2026-27-english-premier-league'), undefined);
  assert.equal(espn.roundName('league-phase'), undefined);
  assert.equal(espn.roundName('round-of-16'), 'Round of 16');
  assert.deepEqual(espn.tags(true, 'final', ''), ['final', 'knockout']);
  assert.deepEqual(espn.tags(true, 'semifinals', ''), ['knockout']);
  assert.deepEqual(espn.tags(false, 'regular-season', ''), []);
});

test('a summary adds events with assists and substitutions, stats and line-ups', () => {
  const base = espn.scoreboard('soccer/uefa.champions', fx('espn-cl-scoreboard.json'))[0];
  const g = espn.summary('soccer/uefa.champions', fx('espn-summary.json'), base);
  const goal = g.events.find((e) => e.kind === 'goal' && e.assist);
  assert.ok(goal, 'a goal with its assist');
  const sub = g.events.find((e) => e.kind === 'sub');
  assert.ok(sub.player && sub.playerOut, 'player on and player off');
  assert.equal(g.stats.find((s) => s.kind === 'possession').home + g.stats.find((s) => s.kind === 'possession').away, 100);
  assert.equal(g.lineups.length, 2);
  assert.equal(g.lineups[0].formation, '4-3-3');
  assert.equal(g.lineups[0].starters[0].position, 'G');
  // Without the scoreboard game the summary's header stands in.
  const alone = espn.summary('soccer/uefa.champions', fx('espn-summary.json'), null);
  assert.equal(alone.id, 'soccer/uefa.champions:401915290');
  assert.equal(alone.home.id, 'soccer:510');
});

test('table, scorers, teams, schedule and rounds', () => {
  const rows = espn.table('soccer/eng.1', fx('espn-standings.json'));
  assert.equal(rows[0].rank, 1);
  assert.equal(rows[0].team.id, 'soccer:359');
  assert.ok(rows[0].points > 0 && rows[0].played > 0);
  const scorers = espn.scorers('soccer/eng.1', fx('espn-statistics.json'));
  assert.equal(scorers[0].name, 'Erling Haaland');
  assert.equal(scorers[0].goals, 12);
  assert.equal(scorers[0].team.id, 'soccer:382');
  const sched = espn.schedule('soccer', fx('espn-schedule.json'));
  assert.ok(sched.length > 0);
  assert.ok(sched.every((x) => espn.LEAGUE_IDS.has(x.league.id)));
  const r = espn.rounds(fx('espn-calendar.json'));
  assert.ok(r.length > 3);
  for (const x of r) {
    const days = (Date.parse(x.to) - Date.parse(x.from)) / 86400000;
    assert.ok(days >= 0 && days <= 3, `${x.id} is one weekend or one midweek`);
  }
});

test('every football league has its ESPN number, a name and a short name', () => {
  for (const l of espn.LEAGUES) {
    assert.ok(l.name && l.short, l.id);
    if (l.id.startsWith('soccer/')) assert.match(l.espn, /^\d+$/, l.id);
  }
});

test('a UFC card becomes one game per bout, the main event named, fighters as sides', () => {
  const games = espn.scoreboard('mma/ufc', fx('espn-ufc-scoreboard.json'));
  assert.equal(games.length, 3);
  assert.ok(games.every((g) => g.sport === 'fight'));
  assert.equal(new Set(games.map((g) => g.id)).size, 3, 'each bout has its own id');
  assert.match(games[0].id, /^mma\/ufc:\d+:\d+$/);
  const main = games[games.length - 1];
  assert.match(main.round, /Main event/);
  assert.equal(main.home.name, 'Charles Oliveira');
  assert.match(main.home.id, /^mma\/ufc:\d+$/);
  assert.match(main.home.crest, /countries/);
  assert.equal(main.tape.home.record, '37-11-0', 'records come with the card');
  assert.equal(main.venue, 'T-Mobile Arena, Las Vegas');
});

test('a fighter page gives height, reach and stance', () => {
  assert.deepEqual(espn.fighter(fx('espn-ufc-athlete.json')), { height: "5'10\"", reach: '74"', stance: 'Orthodox' });
});

test('a tennis tournament becomes one game per singles match, scored in sets; doubles left out', () => {
  const games = espn.scoreboard('tennis/atp', fx('espn-atp-scoreboard.json'));
  assert.equal(games.length, 2);
  const g = games[0];
  assert.equal(g.sport, 'tennis');
  assert.match(g.id, /^tennis\/atp:[\d-]+:\d+$/, 'tournament ids look like 865-2026');
  assert.match(g.round, /Next Gen ATP Finals · Group Stage/);
  assert.equal(g.status, 'finished');
  assert.equal(g.homeScore + g.awayScore, 5, 'five sets played');
});

test('an F1 weekend becomes a field event per session, drivers ranked, one id per driver', () => {
  const body = fx('espn-f1-scoreboard.json');
  assert.deepEqual(espn.scoreboard('racing/f1', body), [], 'no two-sided games');
  const fields = espn.fields('racing/f1', body);
  assert.deepEqual(fields.map((f) => f.session), ['qualifying', 'race']);
  const race = fields[1];
  assert.equal(race.sport, 'motorsport');
  assert.match(race.id, /^racing\/f1:\d+:\d+$/);
  assert.match(race.name, /Abu Dhabi Grand Prix/);
  assert.equal(race.venue, 'Yas Marina Circuit');
  assert.equal(race.entries[0].pos, 1);
  assert.equal(race.entries[0].name, 'Max Verstappen');
  assert.match(race.entries[0].id, /^racing:\d+$/, 'a driver keeps one id');
  assert.match(race.entries[0].crest, /countries/);
});

test('a golf tournament is one field event over its days, ties share a position', () => {
  const [t] = espn.fields('golf/lpga', fx('espn-lpga-scoreboard.json'));
  assert.equal(t.sport, 'golf');
  assert.ok(t.end > t.start, 'four days');
  assert.equal(t.round, 4);
  assert.deepEqual(t.entries.map((e) => e.pos), [1, 2, 3, 4, 4, 4]);
  assert.equal(t.entries[3].tied, true);
  assert.equal(t.entries[0].score, '-24');
  assert.match(t.entries[0].id, /^golf:\d+$/);
});

test('a playoff winner is first, not tied; no round before the start', () => {
  const body = fx('espn-lpga-scoreboard.json');
  const c = body.events[0].competitions[0];
  const tie = structuredClone(body);
  tie.events[0].competitions[0].competitors[1].score = c.competitors[0].score;
  tie.events[0].competitions[0].status.period = 5;
  const [t] = espn.fields('golf/lpga', tie);
  assert.deepEqual(t.entries.slice(0, 3).map((e) => [e.pos, e.tied]), [[1, undefined], [2, undefined], [3, undefined]]);
  assert.equal(t.round, 4);
  const early = structuredClone(body);
  early.events[0].competitions[0].status = { period: 0, type: { name: 'STATUS_SCHEDULED', state: 'pre' } };
  assert.equal(espn.fields('golf/lpga', early)[0].round, undefined);
});

test('an athlete page gives the profile with the photo; ids map to ESPN league paths', () => {
  const a = espn.athlete(fx('espn-ufc-athlete.json'));
  assert.equal(a.name, 'Charles Oliveira');
  assert.match(a.photo, /^https:\/\/a\.espncdn\.com\/i\/headshots\/mma\//);
  assert.equal(a.record, '37-11-0');
  assert.equal(a.ko, 10);
  assert.equal(a.sub, 22);
  assert.equal(a.division, 'Lightweight');
  assert.equal(espn.athletePath('mma/ufc:2504169'), 'mma/ufc/athletes/2504169');
  assert.equal(espn.athletePath('golf:9478'), 'golf/pga/athletes/9478');
  assert.equal(espn.athletePath('racing:4665'), 'racing/f1/athletes/4665');
  assert.equal(espn.athletePath('soccer:86'), null, 'clubs have no athlete page');
});

test("a fighter's overview gives the last fight with its result, and the belt", () => {
  const f = espn.fightOf(fx('espn-ufc-overview.json'), '3332412');
  assert.equal(f.fight.next, false);
  assert.equal(f.fight.card, 'UFC 330');
  assert.equal(f.fight.opponent, 'Ian Machado Garry');
  assert.equal(f.fight.opponentId, 'mma/ufc:4738092');
  assert.equal(f.fight.result, 'W');
  assert.equal(f.fight.method, 'U Dec');
  assert.equal(f.fight.round, 5);
  assert.equal(f.fight.title, 'UFC Welterweight Title');
  assert.deepEqual(f.belts, ['UFC Welterweight Title']);
  const other = espn.fightOf(fx('espn-ufc-overview.json'), '4738092');
  assert.equal(other.fight.result, 'L');
  assert.deepEqual(other.belts, []);
});

test('a football summary gives each side form, position and points, and the last meetings', () => {
  const f = espn.matchFacts(fx('espn-summary-laliga.json'), 'soccer:1068', 'soccer:94');
  assert.match(f.form.home, /^[WDL]{5}$/);
  assert.equal(f.form.home, 'WWLLD', 'oldest first');
  assert.equal(f.table.home.rank, 3);
  assert.ok(f.table.away.points >= 0);
  assert.equal(f.h2h.games, 5);
  assert.equal(f.h2h.home + f.h2h.draws + f.h2h.away, 5);
});
