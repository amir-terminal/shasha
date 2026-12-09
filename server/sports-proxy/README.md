# Shasha sports proxy

A Cloudflare Worker between the app and ESPN's public site API. ESPN's API is **unofficial** (no key, no contract,
it can change without notice), so:

- the app never talks to ESPN: it reads the small **Shasha sports format v2** described at the top of
  `src/espn.js`, and only that;
- everything that knows ESPN's shape is in `src/espn.js`. When ESPN changes something, fix it there, run the tests
  and redeploy: no app update needed;
- answers are cached for every install (Cache API), so ESPN sees a few requests a minute whatever the number of TVs;
- only the leagues listed in `espn.js` (`LEAGUES`) are asked about. Any other league, id or path is refused before
  reaching ESPN.

Routes (`GET` only): `/v2/day`, `/v2/game`, `/v2/table`, `/v2/scorers`, `/v2/rounds`, `/v2/round`, `/v2/team`,
`/v2/teams`, `/v2/names` (see `src/worker.js`).

`/v2/names` asks **Wikidata** (free, no key) for teams' names in other languages, so the app finds games in guides
not written in English. Everything that knows Wikidata's answers is in `src/wikidata.js`. It asks one team at a time
(Wikidata throttles bursts) and caches each team for a month.

## Test

```bash
node --test server/sports-proxy/test/*.test.mjs
```

The fixtures in `test/fixtures/` are trimmed real ESPN answers (December 2026). When ESPN changes shape, capture a
new answer, trim it the same way and update the parser.

## Deploy (owner)

1. `cd server/sports-proxy`
2. `npx wrangler login` (your Cloudflare account)
3. Optional: `npx wrangler secret put APP_TOKEN` and put the same value in `local.properties` as
   `shasha.sportsAppToken`.
4. `npx wrangler deploy`
5. Put the Worker's address in `local.properties` as `shasha.sportsProxyUrl` and rebuild the app.
6. The first version's key is no longer needed: `npx wrangler secret delete API_KEY`.

## Sizing

A day is one ESPN request for all football (ESPN's combined list, which names leagues by number: `espn` in
`LEAGUES`) plus one per league of the other sports, so about 15 per UTC day. That stays under the free plan's 50
outside requests per call. While anything is on, the day is asked again every `LIVE_TTL` (30 s). A game's details
are asked every 30 s while it is on and kept for good once it ends.
