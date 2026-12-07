# Shasha sports proxy

A small Cloudflare Worker between the app and the sports data provider (API-Sports: API-Football and its sister APIs for other sports).

- **The key stays here.** The app never contains it; it is a Worker secret, sent to the provider in a header and never returned or logged.
- **One request serves every TV.** Answers are cached and shared, so the provider sees a few requests an hour however many people watch.
- **Only what the app needs.** Football: `GET /fixtures?date=…&timezone=…`, `?live=all` and `?id=…` (only for games already listed). Other sports: `GET /<sport>/games?date=…&timezone=…` and `?id=…` for basketball, hockey, baseball, handball, volleyball, rugby and american-football. Teams: `GET /teams?search=…` (3–30 letters) and `/teams?league=…&season=…`, also as `/<sport>/teams`, kept `TEAMS_TTL` (a week). League page (football): `GET /standings`, `/fixtures/rounds` (`&current=true` for this round), `/fixtures?…&round=…` and `/players/topscorers`, each with `league=…&season=YYYY`; kept `DAY_TTL` (a round with a game on, `LIVE_TTL`). Team page (football): `GET /fixtures?team=…&season=YYYY` (nothing else), the team's whole season, kept `LIVE_TTL` while one of its games is on or within three hours, else `DAY_TTL`. A season the plan doesn't have is refused to the app, never swapped for an older one. Everything else is refused.
- **One key, every sport.** The same API-Sports key works for each sport's API; each has its own daily allowance, and the proxy counts them separately. Other sports have no live list, so a day with a game on is refreshed every `LIVE_TTL`.
- **It stops before the daily limit**, keeping `RESERVE` requests back, and serves the last answer it has (header `x-shasha-stale: 1`).
- **It spreads its requests**: at most `PER_MINUTE` (default 3) provider requests a minute across all sports, since the free plan refuses beyond a few. The rest get the last answer, or `429` with `retry-after` and are asked again a minute later, so a new day's lists fill in over the first few minutes.

No npm dependencies. Tests use Node's built-in runner:

```bash
node --test server/sports-proxy/test/*.test.mjs
```

## Deploy (owner)

Needs a free Cloudflare account and a free API-Football key (dashboard.api-football.com). `wrangler` is Cloudflare's command-line tool, run through `npx`; it is not added to the project.

```bash
cd server/sports-proxy
npx wrangler login
npx wrangler secret put API_KEY
npx wrangler deploy
```

Then put the Worker's address in `local.properties` and rebuild the app:

```properties
shasha.sportsProxyUrl=https://shasha-sports.<your-subdomain>.workers.dev
```

## Sizing

The free plan's 100 requests a day cover roughly: today's games once an hour (24), live scores every 15 minutes while games are on, and details for the games people open every 5 minutes. With many viewers or many live games it will hit the limit and serve stale scores: move to a paid plan and lower `LIVE_TTL` / `DETAIL_TTL` in `wrangler.toml`.
