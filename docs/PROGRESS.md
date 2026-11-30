# Progress

Claude Code updates this file after each milestone.

| Milestone | Status | Notes |
|---|---|---|
| 1 Core | done (2026-11-30) | `:core` pure Kotlin/JVM, 93 unit tests passing. See below. |
| 2 App shell & design system | not started | |
| 3 Onboarding & sources | not started | |
| 4 Profiles | not started | |
| 5 Live TV & player | not started | |
| 6 Guide & catch-up | not started | |
| 7 VOD & Stremio | not started | |
| 8 Search & My list | not started | |
| 9 Sports | not started | |
| 10 Power tools | not started | |
| 11 Player extras | not started | |
| 12 Casting | not started | |
| 13 Settings & accessibility | not started | |

## Milestone 1 · Core

**Done**
- Gradle 9.9.3 wrapper (checksum pinned), version catalog, `:core` module (JVM 17 bytecode, warnings as errors). `make setup | test | lint | check` for CI.
- `model/`: `Channel`, `StreamCandidate` (kind: direct / external / P2P / YouTube; quality; format; headers), `CatchupInfo`, `EpgChannel`, `Programme`, `VodItem`, Xtream models, Stremio models, `XtreamCredentials`.
- `security/Redactor`: hides credentials in Xtream paths (`live|movie|series|timeshift`), query parameters, `user:pass@` and any known secret in every encoded form. Used by `toString()` of credentials, streams and the Xtream client, and by every `SourceException` message.
- `parser/M3uParser` (streaming), `XmltvParser` (pull parser, gzip sniffing, time window, time shift), `XmltvTime`, `XtreamJson` (tolerant mapping, base64 EPG).
- `client/XtreamClient` (account, categories, live/VOD/series, VOD/series info, short and full EPG, all stream URLs, streaming array reader for huge panels), `StremioAddonClient` (manifest, catalog, meta, streams, subtitles; only calls declared resources).
- `service/NameNormalizer` (incl. Arabic normalization), `ChannelMatcher`, `ChannelKeys`, `QualityParser`, `StreamRanker`, `DuplicateMerger` (channels and titles).
- Fixtures in `core/src/test/resources/` are synthetic (`.invalid` hosts, no real channels).

**Not run yet:** both app flavors and Android lint — `:app` is created in Milestone 2. No emulator needed for M1.

**Deviations / decisions to confirm**
- `ChannelMatcher` checks the manual map **first** (DATA_SOURCES lists it last), so the user's choice in Guide matching always wins.
- M3U live/VOD: file extension, then `/movie/` or `/series/` in the path, then a group containing the word "VOD". Groups named "Movies"/"Series" are *not* treated as VOD, because live lists use those names for movie channels (Live TV `04-01` has a "Movies" group). The user can override per group.
- `StreamRanker` follows the documented order literally: quality before source order and before past success. A 4K stream that failed before still ranks above a working 1080p one; the history only breaks ties. Revisit if this feels wrong in use.
- No `java.time` / `java.util.Base64` in `:core` (minSdk 24): XMLTV times are parsed by hand (verified against `java.time` in tests), base64 via okio.
- XmlPullParser: `compileOnly` kxml2 (Android provides the parser at runtime); kxml2 + JUnit 5 for tests — approved 2026-11-30.
- OkHttp keeps `@` unencoded in URL path segments; the Redactor covers that form.

**VERIFY (needs real servers)**
- Xtream catch-up URL format and whether the timestamp is server-local time (`XtreamClient.catchupUrl` takes the offset).
- Xtream field shapes vary per panel; the mapper is lenient, but test against at least two real panels.

## Decided
- App name: **Shasha** (شاشة) — logo “Channel stack”, files in `assets/brand/`
- `applicationId` placeholder `app.shasha.tv` until confirmed (one place, set up in M2)
- Extra dependencies approved: kxml2 (compileOnly + tests), JUnit 5 (JUnit 6.x line)

## Open questions
- Final `applicationId` (suggested `app.shasha.tv`)
- Sports data provider for `ISportsFeed`
- Commits are blocked: `.claude/hooks/block-secrets.sh` calls `scripts/scan-secrets.sh`, which does not exist yet
- Doc conflicts to settle before Milestone 2:
  - `SCREENS.md` says 49 screens + 4 boards; `design/screenshots/` has 47 screens + 5 boards
  - Reduce motion: `DESIGN.md` "no scale, no crossfade" vs `tokens.json` "disable scale + slide, keep fades"
  - `tokens.json` `space.railWidth: 128` vs `railCollapsed: 96`
  - Type scale: `DESIGN.md` meta 15 / item 19 / row 24 vs tokens meta 16 / title 20 / h2 26
  - `DATA_SOURCES.md`: `Launcher.LaunchUriAsync` (Windows API) → Android `ACTION_VIEW` intent; "screen 21" → `06-03`
  - `CASTING.md`: mDNS type `_iptvconnect._tcp` — rename to `_shasha._tcp`?
  - minSdk 24 likely needs core library desugaring (`desugar_jdk_libs`) in `:app` — not on the dependency list
