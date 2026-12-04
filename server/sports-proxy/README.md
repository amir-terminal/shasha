# Shasha sports proxy

A small Cloudflare Worker between the app and the sports data provider (API-Football today).

- **The key stays here.** The app never contains it; it is a Worker secret, sent to the provider in a header and never returned or logged.
- **One request serves every TV.** Answers are cached and shared, so the provider sees a few requests an hour however many people watch.
- **Only what the app needs.** `GET /fixtures?date=…&timezone=…`, `?live=all` and `?id=…` (only for games already listed). Everything else is refused.
- **It stops before the daily limit**, keeping `RESERVE` requests back, and serves the last answer it has (header `x-shasha-stale: 1`).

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
