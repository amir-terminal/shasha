// Run: node --test server/sports-proxy/test/*.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { handle } from '../src/worker.js';

const fx = (name) => readFileSync(new URL(`./fixtures/${name}`, import.meta.url), 'utf8');
const T0 = Date.parse('2026-12-08T12:00:00Z');

/** A stand-in for the Cache API: keeps responses by URL. */
class FakeCache {
  constructor() { this.store = new Map(); }
  async match(req) { const r = this.store.get(req.url); return r ? r.clone() : undefined; }
  async put(req, res) { this.store.set(req.url, res.clone()); }
}

/** ESPN answered from fixtures by path; [down] makes every request fail. */
function world() {
  const calls = [];
  let now = T0;
  const state = { down: false };
  const deps = {
    cache: new FakeCache(),
    now: () => now,
    fetch: async (url) => {
      calls.push(url);
      if (state.down) return new Response('no', { status: 503 });
      const u = new URL(url);
      const p = u.pathname;
      let body = '{}';
      if (u.hostname === 'www.bein.com') {
        if (state.beinDown) return new Response('no', { status: 503 });
        return new Response(fx('bein-epg.html'), { status: 200, headers: { 'content-type': 'text/html' } });
      }
      if (u.hostname === 'boxerbook.com') {
        if (state.boxingDown) return new Response('{"title":"Too Many Requests"}', { status: 429 });
        body = p.endsWith('/schedule') ? fx('boxerbook-schedule.json') : p.endsWith('/boxers/search') ? fx('boxerbook-search.json') : fx('boxerbook-results.json');
        return new Response(body, { status: 200, headers: { 'content-type': 'application/json' } });
      }
      if (u.hostname === 'www.wikidata.org') {
        if (state.wikidataDown) return new Response('You are making too many requests', { status: 429 });
        if ((u.searchParams.get('props') || '') === 'claims') body = fx('wikidata-joshua.json');
        else body = u.searchParams.get('action') === 'wbsearchentities'
          ? (u.searchParams.get('search') === 'Al Hilal' ? fx('wikidata-search-hilal.json') : '{"search":[]}')
          : fx('wikidata-labels-hilal.json');
      } else if (p.endsWith('/soccer/all/scoreboard')) body = state.premier ? premierDay() : fx('espn-soccer-all.json');
      else if (p.endsWith('/basketball/nba/scoreboard')) body = fx('espn-nba-scoreboard.json');
      else if (p.endsWith('/racing/f1/scoreboard') && u.searchParams.get('dates') === '20261206') body = fx('espn-f1-scoreboard.json');
      else if (p.endsWith('/mma/ufc/scoreboard') && u.searchParams.get('dates') === '20261212') body = fx('espn-ufc-scoreboard.json');
      else if (p.endsWith('/soccer/uefa.champions/summary')) body = fx('espn-summary.json');
      else if (p.endsWith('/mma/ufc/scoreboard') && u.searchParams.get('dates') === '2026') body = JSON.stringify({ events: [{ id: JSON.parse(fx('espn-ufc-scoreboard.json')).events[0].id, date: '2026-12-12T22:00Z' }] });
      else if (p.includes('/mma/ufc/athletes/') && p.endsWith('/overview')) body = fx('espn-ufc-overview.json');
      else if (p.includes('/mma/ufc/athletes/')) body = fx('espn-ufc-athlete.json');
      else if (p.endsWith('/standings')) body = fx('espn-standings.json');
      else if (p.endsWith('/statistics')) body = fx('espn-statistics.json');
      else if (p.endsWith('/schedule')) body = fx('espn-schedule.json');
      else if (p.endsWith('/search')) body = fx(u.searchParams.get('type') === 'player' ? 'espn-search-players.json' : 'espn-search.json');
      else if (p.endsWith('/eng.1/scoreboard') && !u.searchParams.has('dates')) body = fx('espn-calendar.json');
      return new Response(body, { status: 200, headers: { 'content-type': 'application/json' } });
    },
  };
  return { deps, calls, state, tick: (ms) => { now += ms; } };
}

/** The sample day with one Premier League game still to play (Arsenal vs Manchester City), with form. */
function premierDay() {
  const day = JSON.parse(fx('espn-soccer-all.json'));
  const e = JSON.parse(JSON.stringify(day.events.find((x) => x.status.type.state === 'pre')));
  e.uid = e.uid.replace(/~l:\d+~/, '~l:700~');
  e.id = '999001';
  const [h, a] = e.competitions[0].competitors;
  h.team = { id: '359', displayName: 'Arsenal', abbreviation: 'ARS' }; h.form = 'WWDWW';
  a.team = { id: '382', displayName: 'Manchester City', abbreviation: 'MNC' }; a.form = 'LWWWW';
  day.events = [e];
  return JSON.stringify(day);
}

const get = async (path, w, env = {}, headers = {}) => {
  const r = await handle(new Request(`https://proxy.test${path}`, { headers }), env, w.deps);
  return { status: r.status, stale: r.headers.get('x-shasha-stale'), body: await r.json() };
};

test('a day lists football from the combined list, named by league number, and the other sports', async () => {
  const w = world();
  // New York's 8 December: the Champions League afternoon and the NBA's evening (00:00 UTC on the 9th).
  const r = await get('/v2/day?date=2026-12-08&tz=America/New_York', w);
  assert.equal(r.status, 200);
  const leagues = new Set(r.body.games.map((g) => g.league.id));
  assert.ok(leagues.has('soccer/uefa.champions'));
  // The sample's last football game is from league 18481, which isn't in the list: left out.
  assert.equal(r.body.games.filter((g) => g.sport === 'football').length, 4);
  assert.ok(leagues.has('basketball/nba'));
  assert.ok(r.body.games.every((g) => g.league.name), 'every game has its league name');
  for (let i = 1; i < r.body.games.length; i++) assert.ok(r.body.games[i - 1].start <= r.body.games[i].start, 'sorted by start');
});

test('a day is asked once per UTC day and then served from the cache', async () => {
  const w = world();
  await get('/v2/day?date=2026-12-08&tz=UTC', w);
  const first = w.calls.length;
  await get('/v2/day?date=2026-12-08&tz=UTC', w);
  assert.equal(w.calls.length, first);
  // Riyadh's 8 December spans 7 and 8 December UTC: one more UTC day asked, the other shared.
  await get('/v2/day?date=2026-12-08&tz=Asia/Riyadh', w);
  assert.ok(w.calls.length > first);
  assert.ok(w.calls.length <= 2 * first);
  assert.ok(first <= 50, `${first} requests: within the Workers limit`);
});

test('when ESPN is down the last answer is served, marked stale', async () => {
  const w = world();
  await get('/v2/day?date=2026-12-08&tz=UTC', w);
  w.tick(3600 * 1000);
  w.state.down = true;
  const r = await get('/v2/day?date=2026-12-08&tz=UTC', w);
  assert.equal(r.status, 200);
  assert.equal(r.stale, '1');
  assert.ok(r.body.games.length > 0);
  // Nothing cached yet: an error, without ESPN's address.
  const fresh = world();
  fresh.state.down = true;
  const e = await get('/v2/table?league=soccer/eng.1', fresh);
  assert.equal(e.status, 502);
  assert.ok(!JSON.stringify(e.body).includes('espn'));
});

test('one game, table, scorers, rounds, a round, a team and team search', async () => {
  const w = world();
  const g = await get('/v2/game?id=soccer/uefa.champions:401915290', w);
  assert.equal(g.body.game.lineups.length, 2);
  const t = await get('/v2/table?league=soccer/eng.1', w);
  assert.equal(t.body.rows[0].rank, 1);
  const s = await get('/v2/scorers?league=soccer/eng.1', w);
  assert.equal(s.body.scorers[0].goals, 12);
  const r = await get('/v2/rounds?league=soccer/eng.1', w);
  assert.ok(r.body.rounds.length > 0);
  assert.ok(r.body.current);
  const team = await get('/v2/team?id=soccer:359', w);
  assert.ok(team.body.games.length > 0);
  const q = await get('/v2/teams?q=Al-Hilal!', w);
  assert.equal(q.body.teams[0].id, 'soccer:929');
  assert.equal(q.body.teams[0].league, 'soccer/ksa.1');
  assert.ok(w.calls.some((u) => u.includes('query=al%20hilal')), 'search cleaned before asking');
});

test('only allowed leagues, ids and shapes; nothing else reaches ESPN', async () => {
  const w = world();
  for (const path of [
    '/v2/day?date=8-12-2026', '/v2/day?date=2026-12-08&tz=Mars/Base', '/v2/game?id=soccer/egy.1:123', '/v2/game?id=../../x',
    '/v2/table?league=soccer/egy.1', '/v2/table?league=mma/ufc', '/v2/scorers?league=basketball/nba', '/v2/round?league=soccer/eng.1&id=20261201-20261231',
    '/v2/team?id=soccer:abc', '/v2/teams?q=ab', '/v2/teams?league=soccer/xyz',
  ]) {
    const r = await get(path, w);
    assert.equal(r.status, 400, path);
  }
  assert.equal((await get('/fixtures?date=2026-12-08', w)).status, 404);
  assert.equal(w.calls.length, 0);
  const post = await handle(new Request('https://proxy.test/v2/day', { method: 'POST' }), {}, w.deps);
  assert.equal(post.status, 405);
});

test('the app token, when set, is required', async () => {
  const w = world();
  assert.equal((await get('/v2/table?league=soccer/eng.1', w, { APP_TOKEN: 't' })).status, 401);
  assert.equal((await get('/v2/table?league=soccer/eng.1', w, { APP_TOKEN: 't' }, { 'x-shasha-app': 't' })).status, 200);
});

test('names in other languages come from Wikidata, one search and one lookup per team, cached', async () => {
  const w = world();
  const r = await get('/v2/names?q=Al%20Hilal&q=Nowhere%20Town', w);
  assert.equal(r.status, 200);
  const { teams } = r.body;
  assert.ok(teams['Al Hilal'].includes('الهلال'), 'the Arabic alias');
  assert.ok(teams['Al Hilal'].includes('אל-הילאל'), 'the Hebrew label');
  assert.ok(!teams['Al Hilal'].includes('Al Hilal'), 'not the name asked');
  assert.deepEqual(teams['Nowhere Town'], [], 'unknown to Wikidata: none, and cached as none');
  const asked = w.calls.length;
  await get('/v2/names?q=Al%20Hilal&q=Nowhere%20Town', w);
  assert.equal(w.calls.length, asked, 'the second time is answered from the cache');
});

test('a Wikidata refusal leaves the team out instead of caching nothing for it', async () => {
  const w = world();
  w.state.wikidataDown = true;
  const r = await get('/v2/names?q=Al%20Hilal', w);
  assert.equal(r.status, 200);
  assert.deepEqual(r.body.teams, {});
  w.state.wikidataDown = false;
  assert.ok((await get('/v2/names?q=Al%20Hilal', w)).body.teams['Al Hilal'].length > 0, 'asked again later');
});

test('names: at most ten teams, 3 to 60 letters', async () => {
  const w = world();
  assert.equal((await get('/v2/names', w)).status, 400);
  assert.equal((await get('/v2/names?' + Array.from({ length: 11 }, (_, i) => `q=Team${i}`).join('&'), w)).status, 400);
  assert.equal((await get('/v2/names?q=ab', w)).status, 400);
});


test('team search also finds UFC fighters and ATP/WTA players, with their flag as crest', async () => {
  const w = world();
  const q = await get('/v2/teams?q=makhachev', w);
  const fighter = q.body.teams.find((t) => t.id === 'mma/ufc:3332412');
  assert.ok(fighter, 'fighter found');
  assert.equal(fighter.name, 'Islam Makhachev');
  assert.equal(fighter.league, 'mma/ufc');
  assert.match(fighter.crest, /countries/);
  const player = q.body.teams.find((t) => t.id === 'tennis/atp:3623');
  assert.ok(player, 'tennis player found');
  // A footballer with the same name is not a follow by name.
  assert.ok(!q.body.teams.some((t) => t.name === 'Fränz Sinner'));
});

test('a UFC main card past midnight UTC shows on the next day, asked from the day the card opens', async () => {
  const w = world();
  // UFC 335 is filed under 12 December; its main card starts at 02:00 UTC on the 13th.
  const r = await get('/v2/day?date=2026-12-13&tz=UTC', w);
  const bouts = r.body.games.filter((g) => g.league.id === 'mma/ufc');
  assert.ok(bouts.length > 0, 'main card found');
  assert.ok(bouts.every((g) => new Date(g.start).toISOString().startsWith('2026-12-13')));
  assert.ok(w.calls.some((u) => u.includes('mma/ufc/scoreboard?dates=20261212')));
});

test('search finds F1 drivers and golfers too; a day lists F1 sessions as fields', async () => {
  const w = world();
  const q = await get('/v2/teams?q=verstappen', w);
  assert.ok(q.body.teams.some((t) => t.id === 'racing:4665' && t.league === 'racing/f1'));
  assert.ok(q.body.teams.some((t) => t.id === 'golf:9478' && t.league === 'golf/pga'));
  assert.ok(!q.body.teams.some((t) => t.name === 'Storm Verstappen'), 'a footballer is not followed by name');
  const d = await get('/v2/day?date=2026-12-06&tz=UTC', w);
  const race = d.body.fields.find((f) => f.session === 'race');
  assert.ok(race, 'the race is listed');
  assert.ok(!d.body.games.some((g) => g.league.id === 'racing/f1'), 'not as a game');
});

test("a UFC bout comes from its card's day, with both fighters' tale of the tape", async () => {
  const w = world();
  const day = await get('/v2/day?date=2026-12-12&tz=America/New_York', w);
  const main = day.body.games.filter((g) => g.league.id === 'mma/ufc').find((g) => /Main event/.test(g.round));
  const r = await get(`/v2/game?id=${main.id}`, w);
  assert.equal(r.status, 200);
  assert.equal(r.body.game.id, main.id);
  assert.equal(r.body.game.tape.home.record, '37-11-0');
  assert.equal(r.body.game.tape.home.reach, '74"');
  assert.equal(r.body.game.tape.away.stance, 'Orthodox');
  assert.ok(!w.calls.some((u) => u.includes('/mma/ufc/summary')), 'no summary for fights');
});

test("/v2/athlete serves a fighter's profile and refuses a club", async () => {
  const w = world();
  const r = await get('/v2/athlete?id=mma/ufc:3332412', w);
  assert.equal(r.status, 200);
  assert.equal(r.body.athlete.id, 'mma/ufc:3332412');
  assert.ok(r.body.athlete.photo);
  assert.equal(r.body.athlete.fight.opponent, 'Ian Machado Garry', 'the overview is for 3332412, so the other corner is the opponent');
  assert.equal((await get('/v2/athlete?id=soccer:86', w)).status, 400);
});

test('a football game comes with each side form (positions come with its details: a day stays within the request limit)', async () => {
  const w = world();
  w.state.premier = true;
  const r = await get('/v2/day?date=2026-12-08&tz=UTC', w);
  const g = r.body.games.find((x) => x.league.id === 'soccer/eng.1');
  assert.ok(g, 'the Premier League game is listed');
  assert.deepEqual(g.form, { home: 'WWDWW', away: 'LWWWW' });
  assert.equal(g.table, undefined);
  assert.ok(!w.calls.some((u) => u.endsWith('/standings')), 'no table asked for a day');
});

test('tv joins a day of games with the beIN guide, keeps the guide an hour and fails soft', async () => {
  const w = world();
  const r = await get('/v2/tv?date=2026-12-08', w);
  assert.equal(r.status, 200);
  assert.equal(typeof r.body.airings, 'object');
  await get('/v2/tv?date=2026-12-08', w);
  assert.equal(w.calls.filter((u) => u.includes('bein.com')).length, 2, 'two Qatar dates, read once');
  const w2 = world();
  w2.state.beinDown = true;
  const r2 = await get('/v2/tv?date=2026-12-08', w2);
  assert.equal(r2.status, 200);
  assert.deepEqual(r2.body.airings, {});
  assert.equal((await get('/v2/tv?date=nope', w)).status, 400);
});

test('boxing comes from Boxerbook, credited, and one bout opens by id', async () => {
  const w = world();
  const r = await get('/v2/day?date=2026-12-19&tz=UTC', w, { BOXERBOOK_KEY: 'k' });
  assert.equal(r.status, 200);
  const box = r.body.games.filter((g) => g.league.id === 'boxing/pro');
  assert.deepEqual(box.map((g) => g.id).sort(), ['boxing/pro:192178', 'boxing/pro:204197', 'boxing/pro:204198', 'boxing/pro:204199']);
  assert.deepEqual(r.body.credits, [{ source: 'Boxerbook', url: 'https://boxerbook.com' }]);
  // Haney vs Paro is on the 20th in UTC.
  const next = await get('/v2/day?date=2026-12-20&tz=UTC', w);
  assert.ok(next.body.games.some((g) => g.id === 'boxing/pro:204154'));
  // One answer for every day and the game route: asked once.
  assert.equal(w.calls.filter((u) => u.includes('boxerbook.com/v1/schedule')).length, 1);
  const one = await get('/v2/game?id=boxing/pro:192178', w);
  assert.equal(one.status, 200);
  assert.equal(one.body.game.home.name, 'Nick Ball');
  assert.equal((await get('/v2/game?id=boxing/pro:1', w)).status, 404);
});

test('the key goes in a header, and boxing failing leaves the rest of the day', async () => {
  const w = world();
  const seen = [];
  const f = w.deps.fetch;
  w.deps.fetch = async (url, init) => { if (String(url).includes('boxerbook')) seen.push(init?.headers?.['x-api-key']); return f(url, init); };
  w.state.boxingDown = true;
  const r = await get('/v2/day?date=2026-12-08&tz=UTC', w, { BOXERBOOK_KEY: 'k' });
  assert.equal(r.status, 200);
  assert.ok(r.body.games.length > 0);
  assert.equal(r.body.credits, undefined);
  assert.ok(seen.length > 0 && seen.every((k) => k === 'k'));
});

test('boxers are found by name, and a boxer\'s fights come from the boxing answer', async () => {
  const w = world();
  const r = await get('/v2/teams?q=joshua', w);
  const aj = r.body.teams.find((t) => t.name === 'Anthony Joshua');
  assert.deepEqual(aj, { id: 'boxing/pro:anthony-joshua-q573463', name: 'Anthony Joshua', short: 'JOS', names: ['Anthony Joshua'], league: 'boxing/pro', leagueName: 'Boxing · Heavyweight' });
  const ball = await get('/v2/team?id=boxing/pro:nobody', w);
  assert.equal(ball.status, 200);
  assert.deepEqual(ball.body.games, []);
  const day = await get('/v2/day?date=2026-12-19&tz=UTC', w);
  const home = day.body.games.find((g) => g.id === 'boxing/pro:192178').home.id;
  const team = await get(`/v2/team?id=${home}`, w);
  assert.deepEqual(team.body.games.map((g) => g.id), ['boxing/pro:192178']);
});

test('a boxer\'s profile: photo, age and height from Wikidata, record from Boxerbook, his next fight', async () => {
  const w = world();
  const r = await get('/v2/athlete?id=boxing/pro:anthony-joshua-q573463', w);
  assert.equal(r.status, 200);
  const a = r.body.athlete;
  assert.equal(a.name, 'Anthony Joshua');
  assert.equal(a.photo, 'https://commons.wikimedia.org/wiki/Special:FilePath/Anthony_Joshua_2017.png?width=400');
  assert.equal(a.age, 37);
  assert.equal(a.height, `6'7"`);
  assert.equal(a.record, '31-4-0');
  assert.equal(a.division, 'Heavyweight');
  assert.equal(a.country, 'United Kingdom');
  assert.equal(a.fight, undefined, 'nothing booked');
  // A boxer on a card: his next fight.
  const day = await get('/v2/day?date=2026-12-19&tz=UTC', w);
  const g = day.body.games.find((x) => x.id === 'boxing/pro:192178');
  const b = (await get(`/v2/athlete?id=${g.home.id}`, w)).body.athlete;
  assert.equal(b.fight.next, true);
  assert.equal(b.fight.opponent, 'Anthony Cacace');
  assert.equal(b.fight.title, 'WBA junior lightweight title');
  assert.equal(b.fight.card, 'Queensberry Promotions');
});
