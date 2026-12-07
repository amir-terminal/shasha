// Run: node --test server/sports-proxy/test/*.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handle } from '../src/worker.js';

const KEY = 'secret-key-abc';
const T0 = Date.parse('2026-12-04T16:00:00Z');

function fixture(id, isoUtc) {
  return { fixture: { id, timestamp: Date.parse(isoUtc) / 1000, status: { short: 'NS' } }, league: { id: 39, name: 'L' }, teams: { home: { id: 1, name: 'A' }, away: { id: 2, name: 'B' } }, goals: {} };
}

/** A stand-in for the Cache API: keeps responses by URL. */
class FakeCache {
  constructor() { this.store = new Map(); }
  async match(req) { const r = this.store.get(req.url); return r ? r.clone() : undefined; }
  async put(req, res) { this.store.set(req.url, res.clone()); }
}

function world({ remaining = '90', days = {}, live = [], detail = {}, errors = null, status = 200 } = {}) {
  const calls = [];
  let now = T0;
  const deps = {
    cache: new FakeCache(),
    now: () => now,
    fetch: async (url, init) => {
      calls.push({ url, key: init.headers['x-apisports-key'] });
      const q = new URL(url).searchParams;
      let response = [];
      if (q.has('date')) response = days[q.get('date')] || [];
      if (q.has('live')) response = live;
      if (q.has('id')) response = detail[q.get('id')] ? [detail[q.get('id')]] : [];
      return new Response(JSON.stringify({ errors: errors || [], response }), { status, headers: { 'x-ratelimit-requests-remaining': remaining } });
    },
  };
  return { deps, calls, tick: (ms) => { now += ms; } };
}

const env = { API_KEY: KEY, PER_MINUTE: '100' };
const get = (path, w, e = env, headers = {}) => handle(new Request(`https://proxy.test${path}`, { headers }), e, w.deps);

test('a day in the viewer zone joins two UTC days and keeps only that day', async () => {
  const w = world({ days: {
    '2026-12-03': [fixture(1, '2026-12-03T20:30:00Z'), fixture(2, '2026-12-03T22:00:00Z')],
    '2026-12-04': [fixture(3, '2026-12-04T15:00:00Z'), fixture(4, '2026-12-04T21:30:00Z')],
  } });
  // Riyadh is UTC+3: 4 Dec local runs from 3 Dec 21:00 to 4 Dec 21:00 UTC.
  const res = await get('/fixtures?date=2026-12-04&timezone=Asia/Riyadh', w);
  assert.equal(res.status, 200);
  const ids = (await res.json()).response.map((f) => f.fixture.id);
  assert.deepEqual(ids, [2, 3]);
  assert.equal(w.calls.length, 2);
});

test('the key goes to the provider in a header, never to the app', async () => {
  const w = world({ days: { '2026-12-04': [fixture(3, '2026-12-04T15:00:00Z')] } });
  const res = await get('/fixtures?date=2026-12-04&timezone=UTC', w);
  const text = await res.text();
  assert.ok(!text.includes(KEY));
  assert.ok(w.calls.every((c) => c.key === KEY && !c.url.includes(KEY)));
  assert.equal(res.headers.get('x-ratelimit-requests-remaining'), null);
});

test('one provider request serves every viewer until it is old', async () => {
  const w = world({ live: [fixture(9, '2026-12-04T15:00:00Z')] });
  for (let i = 0; i < 5; i++) assert.equal((await get('/fixtures?live=all', w)).status, 200);
  assert.equal(w.calls.length, 1);
  w.tick(16 * 60 * 1000); // past LIVE_TTL (15 min)
  await get('/fixtures?live=all', w);
  assert.equal(w.calls.length, 2);
});

test('viewers in different zones share the same UTC day answers', async () => {
  const w = world({ days: { '2026-12-04': [], '2026-12-05': [], '2026-12-03': [] } });
  await get('/fixtures?date=2026-12-04&timezone=UTC', w);
  await get('/fixtures?date=2026-12-04&timezone=Europe/London', w);
  assert.equal(w.calls.length, 1);
});

test('details only for games the proxy has listed', async () => {
  const w = world({ days: { '2026-12-04': [fixture(3, '2026-12-04T15:00:00Z')] }, detail: { 3: fixture(3, '2026-12-04T15:00:00Z') } });
  assert.equal((await get('/fixtures?id=777', w)).status, 404);
  assert.equal(w.calls.length, 0);
  await get('/fixtures?date=2026-12-04&timezone=UTC', w);
  const res = await get('/fixtures?id=3', w);
  assert.equal(res.status, 200);
  assert.equal((await res.json()).response[0].fixture.id, 3);
});

test('near the daily limit the last answer is served, marked stale', async () => {
  const w = world({ remaining: '4', live: [fixture(9, '2026-12-04T15:00:00Z')] });
  await get('/fixtures?live=all', w); // the provider says 4 left: at the reserve
  w.tick(20 * 60 * 1000);
  const res = await get('/fixtures?live=all', w);
  assert.equal(w.calls.length, 1);
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('x-shasha-stale'), '1');
});

test('a new UTC day forgets the old count', async () => {
  const w = world({ remaining: '0', live: [] });
  await get('/fixtures?live=all', w);
  w.tick(24 * 3600 * 1000);
  await get('/fixtures?live=all', w);
  assert.equal(w.calls.length, 2);
});

test('the provider saying the limit is reached is not cached and stops further requests', async () => {
  const w = world({ errors: { requests: 'You have reached the request limit for the day' }, remaining: '' });
  const res = await get('/fixtures?live=all', w);
  assert.equal(res.status, 502);
  w.tick(20 * 60 * 1000);
  await get('/fixtures?live=all', w);
  assert.equal(w.calls.length, 1);
});

test('anything else is refused without asking the provider', async () => {
  const w = world();
  for (const path of ['/status', '/fixtures', '/fixtures?live=1', '/fixtures?id=abc', '/fixtures?date=tomorrow', '/fixtures?date=2026-12-04&timezone=Not/AZone', '/fixtures?date=2026-12-04&timezone=../../etc']) {
    const res = await get(path, w);
    assert.ok(res.status >= 400, path);
  }
  assert.equal((await handle(new Request('https://proxy.test/fixtures?live=all', { method: 'POST' }), env, w.deps)).status, 405);
  assert.equal(w.calls.length, 0);
});

test('an app token, when set, is required', async () => {
  const w = world({ live: [] });
  const e = { ...env, APP_TOKEN: 'tok' };
  assert.equal((await get('/fixtures?live=all', w, e)).status, 401);
  assert.equal((await get('/fixtures?live=all', w, e, { 'x-shasha-app': 'tok' })).status, 200);
});

test('without a key the proxy never calls the provider', async () => {
  const w = world({ live: [] });
  const res = await get('/fixtures?live=all', w, {});
  assert.equal(res.status, 503);
  assert.equal((await res.json()).errors.proxy, 'provider key not set');
  assert.equal(w.calls.length, 0);
});

function game(id, isoUtc, short = 'NS') {
  return { id, timestamp: Date.parse(isoUtc) / 1000, status: { short }, league: { id: 12, name: 'L' }, teams: { home: { id: 1, name: 'A' }, away: { id: 2, name: 'B' } }, scores: {} };
}

test('other sports go to their own API with the same key', async () => {
  const w = world({ days: { '2026-12-04': [game(5, '2026-12-04T15:00:00Z')] } });
  const res = await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(res.status, 200);
  assert.deepEqual((await res.json()).response.map((g) => g.id), [5]);
  assert.ok(w.calls.every((c) => c.url.startsWith('https://v1.basketball.api-sports.io/games?') && c.key === KEY));
});

test('sports keep separate answers', async () => {
  const w = world({ days: { '2026-12-04': [] } });
  await get('/fixtures?date=2026-12-04&timezone=UTC', w);
  await get('/hockey/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(w.calls.length, 2);
  assert.ok(w.calls[1].url.startsWith('https://v1.hockey.api-sports.io/'));
});

test('a day with a game on is asked again as often as live scores', async () => {
  const w = world({ days: { '2026-12-04': [game(5, '2026-12-04T15:00:00Z', 'Q2')] } });
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  w.tick(10 * 60 * 1000);
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(w.calls.length, 1);
  w.tick(6 * 60 * 1000); // past LIVE_TTL (15 min), well short of DAY_TTL
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(w.calls.length, 2);
});

test('a day with nothing on keeps the day TTL', async () => {
  const w = world({ days: { '2026-12-04': [game(5, '2026-12-04T20:00:00Z', 'NS')] } });
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  w.tick(30 * 60 * 1000);
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(w.calls.length, 1);
});

test('each sport has its own daily count', async () => {
  const w = world({ remaining: '4', live: [], days: { '2026-12-04': [] } });
  await get('/fixtures?live=all', w); // football says 4 left: at the reserve
  w.tick(20 * 60 * 1000);
  await get('/fixtures?live=all', w);
  assert.equal(w.calls.length, 1);
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(w.calls.length, 2);
});

test('other sports: details only for their own listed games, no live list, unknown sports refused', async () => {
  const w = world({ days: { '2026-12-04': [game(5, '2026-12-04T15:00:00Z')] }, detail: { 5: game(5, '2026-12-04T15:00:00Z') } });
  await get('/basketball/games?date=2026-12-04&timezone=UTC', w);
  assert.equal((await get('/hockey/games?id=5', w)).status, 404); // listed for basketball, not hockey
  assert.equal((await get('/basketball/games?id=5', w)).status, 200);
  assert.equal((await get('/basketball/games?live=all', w)).status, 400);
  assert.equal((await get('/tennis/games?date=2026-12-04', w)).status, 404);
  assert.equal((await get('/basketball/fixtures?date=2026-12-04', w)).status, 404);
});

test('a provider refusal says why, without the key or any address', async () => {
  const w = world({ errors: { plan: `Your plan does not include this API (key ${KEY}, see https://dashboard.example/x)` } });
  const res = await get('/hockey/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(res.status, 502);
  const body = await res.json();
  assert.equal(body.errors.proxy, 'provider unavailable');
  assert.ok(body.errors.detail.includes('plan does not include'));
  assert.ok(!JSON.stringify(body).includes(KEY) && !body.errors.detail.includes('https://'));
});

test('a provider failure without a message gives the HTTP status', async () => {
  const w = world({ status: 500 });
  const body = await (await get('/rugby/games?date=2026-12-04&timezone=UTC', w)).json();
  assert.equal(body.errors.detail, 'HTTP 500');
});

test('too many requests in a minute is not the day limit: the next request goes through', async () => {
  const w = world({ errors: { rateLimit: 'Too many requests. You have exceeded the limit of requests per minute of your subscription.' }, remaining: '' });
  const res = await get('/rugby/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(res.status, 429);
  w.tick(60 * 1000);
  await get('/rugby/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(w.calls.length, 2);
});

test('a per-minute refusal serves the last answer without the paused mark', async () => {
  const w = world({ days: { '2026-12-04': [fixture(3, '2026-12-04T15:00:00Z')] } });
  await get('/hockey/games?date=2026-12-04&timezone=UTC', w);
  w.tick(2 * 3600 * 1000);
  const busy = world({ errors: { rateLimit: 'Too many requests. You have exceeded the limit of requests per minute of your subscription.' } });
  w.deps.fetch = busy.deps.fetch;
  const res = await get('/hockey/games?date=2026-12-04&timezone=UTC', w);
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('x-shasha-stale'), null);
  assert.equal((await res.json()).response.length, 1);
});

test('the proxy asks the provider at most PER_MINUTE times a minute and lets the rest wait', async () => {
  const w = world();
  const e = { API_KEY: KEY, PER_MINUTE: '3' };
  const sports = ['basketball', 'hockey', 'baseball', 'handball', 'volleyball'];
  const first = await Promise.all(sports.map((s) => get(`/${s}/games?date=2026-12-04&timezone=UTC`, w, e)));
  assert.equal(w.calls.length, 3);
  const waiting = first.filter((r) => r.status === 429);
  assert.equal(waiting.length, 2);
  assert.ok(Number(waiting[0].headers.get('retry-after')) > 0);
  assert.equal(waiting[0].headers.get('x-shasha-stale'), null);
  w.tick(60 * 1000); // next minute: the two that waited get their turn, the others are cached
  const second = await Promise.all(sports.map((s) => get(`/${s}/games?date=2026-12-04&timezone=UTC`, w, e)));
  assert.equal(w.calls.length, 5);
  assert.ok(second.every((r) => r.status === 200));
});

test('team search: cleaned, lower-cased, cached a week, any sport under its own path', async () => {
  const w = world();
  let res = await get('/teams?search=Al%20Hilal!', w);
  assert.equal(res.status, 200);
  res = await get('/teams?search=al%20%20HILAL', w);
  assert.equal(res.status, 200);
  assert.equal(w.calls.length, 1);
  assert.ok(w.calls[0].url.startsWith('https://v3.football.api-sports.io/teams?search=al%20hilal'));
  w.tick(6 * 24 * 3600 * 1000);
  await get('/teams?search=al%20hilal', w);
  assert.equal(w.calls.length, 1);
  await get('/basketball/teams?search=lakers', w);
  assert.equal(w.calls[1].url, 'https://v1.basketball.api-sports.io/teams?search=lakers');
});

test('team search needs 3 to 30 letters; other team questions are refused', async () => {
  const w = world();
  assert.equal((await get('/teams?search=a%20', w)).status, 400);
  assert.equal((await get(`/teams?search=${'x'.repeat(31)}`, w)).status, 400);
  assert.equal((await get('/teams?id=33', w)).status, 400);
  assert.equal((await get('/teams?league=39', w)).status, 400);
  assert.equal((await get('/cricket/teams?search=india', w)).status, 404);
  assert.equal(w.calls.length, 0);
});

test('a league team list is asked once with its season', async () => {
  const w = world();
  assert.equal((await get('/teams?league=307&season=2025', w)).status, 200);
  await get('/teams?league=307&season=2025', w);
  assert.equal(w.calls.length, 1);
  assert.equal(w.calls[0].url, 'https://v3.football.api-sports.io/teams?league=307&season=2025');
  assert.equal((await get('/basketball/teams?league=12&season=2025-2026', w)).status, 200);
});

test('a season the plan does not have falls back to the newest one it has', async () => {
  const w = world();
  const real = w.deps.fetch;
  w.deps.fetch = async (url, init) => {
    if (url.includes('season=2025')) { w.calls.push({ url }); return new Response(JSON.stringify({ errors: { plan: 'Free plans do not have access to this season, try from 2022 to 2024.' }, response: [] }), { headers: { 'x-ratelimit-requests-remaining': '80' } }); }
    return real(url, init);
  };
  const res = await get('/teams?league=307&season=2025', w);
  assert.equal(res.status, 200);
  assert.deepEqual(w.calls.map((c) => new URL(c.url).searchParams.get('season')), ['2025', '2024']);
  await get('/teams?league=307&season=2025', w);
  assert.equal(w.calls.length, 2);
});

test('league page: table, rounds, one round and scorers, each asked once with its league and season', async () => {
  const w = world();
  for (const path of ['/standings?league=140&season=2025', '/fixtures/rounds?league=140&season=2025&current=true', '/fixtures/rounds?league=140&season=2025',
    '/fixtures?league=140&season=2025&round=Regular%20Season%20-%2017', '/players/topscorers?league=140&season=2025']) {
    assert.equal((await get(path, w)).status, 200, path);
    assert.equal((await get(path, w)).status, 200, path);
  }
  assert.deepEqual(w.calls.map((c) => new URL(c.url).pathname + new URL(c.url).search), [
    '/standings?league=140&season=2025', '/fixtures/rounds?league=140&season=2025&current=true', '/fixtures/rounds?league=140&season=2025',
    '/fixtures?league=140&season=2025&round=Regular%20Season%20-%2017', '/players/topscorers?league=140&season=2025',
  ]);
});

test('league page questions need a league number, a YYYY season and a sensible round', async () => {
  const w = world();
  for (const path of ['/standings?league=x&season=2025', '/standings?league=140', '/standings?league=140&season=2025-2026',
    '/fixtures?league=140&season=2025', '/fixtures?league=140&season=2025&round=%3Cscript%3E', '/fixtures/rounds?league=140&season=2025&current=1']) {
    assert.equal((await get(path, w)).status, 400, path);
  }
  assert.equal((await get('/standings/x?league=140&season=2025', w)).status, 404);
  assert.equal((await get('/basketball/games?league=12&season=2025&round=1', w)).status, 400);
  assert.equal(w.calls.length, 0);
});

test('a season the plan does not have is refused to the app, never swapped for an older table', async () => {
  const w = world({ errors: { plan: 'Free plans do not have access to this season, try from 2022 to 2024.' } });
  const res = await get('/standings?league=140&season=2025', w);
  assert.equal(res.status, 502);
  assert.match((await res.json()).errors.detail, /try from 2022 to 2024/);
  assert.equal(w.calls.length, 1);
});

test('team page: a team season is asked once; only team and season, football only', async () => {
  const w = world();
  assert.equal((await get('/fixtures?team=541&season=2026', w)).status, 200);
  assert.equal((await get('/fixtures?team=541&season=2026', w)).status, 200);
  assert.deepEqual(w.calls.map((c) => new URL(c.url).search), ['?team=541&season=2026']);
  for (const path of ['/fixtures?team=x&season=2026', '/fixtures?team=541', '/fixtures?team=541&season=2026&last=5', '/basketball/games?team=12&season=2026']) {
    assert.equal((await get(path, w)).status, 400, path);
  }
  assert.equal(w.calls.length, 1);
});
