/**
 * Shasha sports proxy: one place that holds the sports provider's key and asks it once for every TV.
 *
 * The app calls the same three requests it would make to API-Football, without a key:
 *   GET /fixtures?date=YYYY-MM-DD&timezone=Area/City   today's games in the viewer's time zone
 *   GET /fixtures?live=all                             games being played now
 *   GET /fixtures?id=123                               one game with events and stats
 * Anything else is refused. Answers are cached (Cache API) and shared by every install, so the number of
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
 *
 * No dependencies: runs on Cloudflare Workers and, for tests, on Node 18+.
 */

const DEFAULT_UPSTREAM = 'https://v3.football.api-sports.io';
const KEEP_SECONDS = 2 * 24 * 3600; // how long the cache keeps stale answers to fall back on
const ORIGIN = 'https://shasha-sports.internal'; // cache keys only

export default {
  async fetch(request, env) {
    return handle(request, env, { fetch: (...a) => fetch(...a), cache: caches.default, now: () => Date.now() });
  },
};

/** The proxy with its outside world passed in, so tests can run it. */
export async function handle(request, env, deps) {
  if (request.method !== 'GET') return json({ errors: { method: 'GET only' }, response: [] }, 405);
  if (env.APP_TOKEN && request.headers.get('x-shasha-app') !== env.APP_TOKEN) return json({ errors: { token: 'unknown app' }, response: [] }, 401);
  const url = new URL(request.url);
  if (url.pathname.replace(/\/+$/, '') !== '/fixtures') return json({ errors: { path: 'not found' }, response: [] }, 404);
  const p = url.searchParams;
  const cfg = settings(env);
  try {
    if (p.has('live')) {
      if (p.get('live') !== 'all') return bad('live must be all');
      return answer(await cached(`live`, 'live=all', cfg.liveTtl, cfg, deps));
    }
    if (p.has('id')) {
      const id = p.get('id');
      if (!/^\d{1,10}$/.test(id)) return bad('id must be a number');
      // Only games the proxy has listed, so made-up ids can't spend the provider's allowance.
      if (!(await known(id, cfg, deps))) return json({ errors: { id: 'unknown game' }, response: [] }, 404);
      return answer(await cached(`id/${id}`, `id=${id}`, cfg.detailTtl, cfg, deps));
    }
    if (p.has('date')) {
      const date = p.get('date');
      const zone = p.get('timezone') || 'UTC';
      if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return bad('date must be YYYY-MM-DD');
      if (!validZone(zone)) return bad('unknown timezone');
      return answer(await localDay(date, zone, cfg, deps));
    }
    return bad('date, live or id needed');
  } catch (e) {
    // Never echo the provider's URL or the key.
    return json({ errors: { proxy: 'provider unavailable' }, response: [] }, 502);
  }
}

function settings(env) {
  const n = (v, d) => (Number.isFinite(Number(v)) && Number(v) > 0 ? Number(v) : d);
  return {
    key: env.API_KEY || '',
    upstream: (env.UPSTREAM || DEFAULT_UPSTREAM).replace(/\/+$/, ''),
    dayTtl: n(env.DAY_TTL, 3600),
    liveTtl: n(env.LIVE_TTL, 900),
    detailTtl: n(env.DETAIL_TTL, 300),
    reserve: n(env.RESERVE, 5),
  };
}

/**
 * A day in the viewer's zone spans one or two UTC days. The provider is asked per UTC day (one answer for
 * everyone, whatever their zone) and the games are cut to the viewer's day here.
 */
async function localDay(date, zone, cfg, deps) {
  const start = zonedMidnight(date, zone);
  const end = zonedMidnight(nextDate(date), zone);
  const utcDays = [...new Set([utcDate(start), utcDate(end - 1)])];
  const bodies = await Promise.all(utcDays.map((d) => cached(`date/${d}`, `date=${d}&timezone=UTC`, cfg.dayTtl, cfg, deps)));
  const failed = bodies.find((b) => b.errorStatus);
  if (failed && bodies.every((b) => b.errorStatus)) return failed;
  const games = bodies.flatMap((b) => b.data?.response || []).filter((f) => {
    const t = (f.fixture?.timestamp || 0) * 1000;
    return t >= start && t < end;
  });
  return { data: { errors: [], results: games.length, response: games }, stale: bodies.some((b) => b.stale) };
}

/** Is this game in a day list the proxy already has (yesterday, today or tomorrow in UTC)? */
async function known(id, cfg, deps) {
  const now = deps.now();
  for (const off of [-1, 0, 1]) {
    const hit = await deps.cache.match(cacheKey(`date/${utcDate(now + off * 86400000)}`));
    if (!hit) continue;
    const body = await hit.json();
    if ((body.response || []).some((f) => String(f.fixture?.id) === id)) return true;
  }
  const live = await deps.cache.match(cacheKey('live'));
  if (live && ((await live.json()).response || []).some((f) => String(f.fixture?.id) === id)) return true;
  return false;
}

/**
 * The cached answer when it is fresh; otherwise one provider request (if the allowance allows), cached for
 * everyone. When the provider can't be asked, the last answer is served, marked stale.
 */
async function cached(name, query, ttl, cfg, deps) {
  const key = cacheKey(name);
  const hit = await deps.cache.match(key);
  const storedAt = hit ? Number(hit.headers.get('x-stored-at')) : 0;
  if (hit && deps.now() - storedAt < ttl * 1000) return { data: await hit.json(), stale: false };
  const stale = hit ? await hit.clone().json() : null;

  if (!cfg.key) {
    return stale ? { data: stale, stale: true } : { errorStatus: 503, data: { errors: { proxy: 'provider key not set' }, response: [] } };
  }
  const left = await remaining(deps);
  if (left !== null && left <= cfg.reserve) {
    return stale ? { data: stale, stale: true } : { errorStatus: 503, data: { errors: { proxy: 'daily limit reached' }, response: [] } };
  }
  const res = await deps.fetch(`${cfg.upstream}/fixtures?${query}`, { headers: { 'x-apisports-key': cfg.key } });
  const header = res.headers.get('x-ratelimit-requests-remaining');
  if (header !== null && header !== '') await setRemaining(Number(header), deps);
  let body = null;
  try { body = await res.json(); } catch { body = null; }
  const errors = body && body.errors && (Array.isArray(body.errors) ? body.errors.length : Object.keys(body.errors).length);
  if (!res.ok || !body || errors) {
    if (body && errors && JSON.stringify(body.errors).toLowerCase().includes('request')) await setRemaining(0, deps);
    return stale ? { data: stale, stale: true } : { errorStatus: 502, data: { errors: { proxy: 'provider unavailable' }, response: [] } };
  }
  const put = new Response(JSON.stringify(body), {
    headers: { 'content-type': 'application/json', 'x-stored-at': String(deps.now()), 'cache-control': `max-age=${KEEP_SECONDS}` },
  });
  await deps.cache.put(key, put);
  return { data: body, stale: false };
}

/** The provider's own count of requests left today, as last seen (null: not seen yet). */
async function remaining(deps) {
  const hit = await deps.cache.match(cacheKey('budget'));
  if (!hit) return null;
  const { left, day } = await hit.json();
  return day === utcDate(deps.now()) ? left : null; // a new UTC day: the provider has reset
}

async function setRemaining(left, deps) {
  if (!Number.isFinite(left)) return;
  await deps.cache.put(cacheKey('budget'), new Response(JSON.stringify({ left, day: utcDate(deps.now()) }), {
    headers: { 'content-type': 'application/json', 'cache-control': `max-age=${KEEP_SECONDS}` },
  }));
}

function answer(r) {
  if (r.errorStatus) return json(r.data, r.errorStatus);
  return json(r.data, 200, r.stale ? { 'x-shasha-stale': '1' } : {});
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
