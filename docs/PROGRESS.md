# Progress

Claude Code updates this file after each milestone.

| Milestone | Status | Notes |
|---|---|---|
| 1 Core | done (2026-11-30) | `:core` pure Kotlin/JVM, 93 unit tests passing. See below. |
| 2 App shell & design system | done (2026-11-30) | Both flavors build, lint clean, 105 unit tests. Checked on the Android TV emulator. See below. |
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

## Milestone 2 · App shell & design system

**Done**
- `:app` (AGP 9.5.3, compileSdk 37.1, minSdk 24, target 37), flavors `google` / `aosp`, `applicationId` only in `gradle.properties` (`shasha.applicationId`). Release builds minify and shrink resources.
- Brand: adaptive launcher icon on #4CC2FF (foreground + monochrome vector drawables converted from `assets/brand/*.svg` by `tools/brand/svg2vd.py`), 320×180 dp banner in all densities, in-app logo tile. Fonts bundled as static instances (Inter, Space Grotesk, Cairo, Noto Sans Arabic) with OFL licences in `assets/licenses/`.
- `Tokens.kt` is **generated** from `design/tokens.json` per variant (`buildSrc/TokensGenerator`, 3 tests): colours, radii, spacing, focus, motion, remote-key colours, px ÷ 2. `ShashaColors` / `ShashaFocus` / `ShashaMotion` name them for screens; the few colours used verbatim by design sources but missing from tokens are marked "design source".
- Theme: type scale from the Style guide (09-01), `LocalReduceMotion` (no scale, no slide, fades kept but ≤ 150 ms), `ShashaAnim`.
- Components: `focusRing` (4 px ring, 5 px gap, 1.04 scale on primary buttons and cards), `ShashaButton` (primary / secondary / danger), `Chip` (tabs), `ToggleSwitch`, `Badge`, `ArtCard`, `GlassPanel`, `Backdrop` (300 ms follow, 400 ms crossfade, left + bottom scrims mirrored in RTL, dimmed mode for utility screens), `PlaceholderArt` (stable hash over `assets/artwork`), `Rail`, `HintBar` + `KeyGlyph`, `MenuShell`, `OptionsMenu`.
- `platform/KeyRouter` (pure, 9 tests) + `AndroidKeys` + `MainActivity.dispatchKeyEvent`: OK is held back until release; Hold OK (≥ 500 ms or the system's long-press flag) opens the Options menu without clicking; colour keys, CH ± (repeat while held), L1/R1 tabs, digits, media keys, MENU/INFO/GUIDE/SEARCH become `RemoteAction`s. `BUTTON_B`/`ESCAPE` → Back.
- `RemoteActions` registry: screens declare options and actions; `Modifier.remoteOptions` adds the focused item's own options. The Options menu always lists the item's options, then the screen's colour-key actions with their colour squares, so everything works with OK/Back/D-pad only. Focus returns to the item afterwards.
- Navigation Compose with type-safe routes, one per rail destination; Welcome → Get started → Home (onboarding replaces this in M3). Back: overlay → rail → previous page → “Leave Shasha?” on the start screen (Welcome, Home). Rail destinations sit one level above Home.
- Placeholder screens for every rail destination (real shell, title, “arrives in milestone N”) and for Who's watching.
- Debug Style guide (09-01) reachable from every placeholder in debug builds, with a right-to-left preview switch and a reduce-motion switch; it also demonstrates item options, blue/yellow keys and the hint bar.
- English + Arabic strings for everything on screen; Arabic switches the whole UI to RTL (rail on the right, D-pad towards the start enters it, chevrons and scrims mirror).
- Backup: Android backup and device transfer exclude everything (`data_extraction_rules.xml`, `backup_rules.xml`), so no secret can leave the device that way.
- `make test | lint | build | check | install`.

**Checked on the emulator** (Television_1080p, Android TV API 36; no real device yet)
- Cold start → Welcome with focus on Get started; OK → Home; D-pad left expands the rail on Home; D-pad down + OK → Search; Back → Home; Back → “Leave Shasha?” with Stay focused; Back → closes it, focus back on the same button.
- Style guide: Hold OK on Primary → menu (Play from start, Favourite ■, Details ■); choosing Favourite and pressing the yellow key both run their actions.
- App locale set to Arabic: Welcome, Home and the rail mirror correctly.

**Screens vs screenshots**
- `01-01` Welcome: matches within a few px. Title block needed a manual 20 px lift: CSS line-height .98 lets glyphs overflow the line box, Compose doesn't. QR is a placeholder (real QR with the cast server in M12). In Arabic the title wraps to three lines.
- `09-01` Style guide: same grid and content, built from live components, so the “rest / focused” pairs show focus only on the item that has it; two extra buttons (Favourite, Details) demonstrate the colour keys; a Debug row and a hint bar are added. The board draws the “Hero 92” sample at 72 px; we do the same there, the real Hero style stays 92 px.
- `09-02` Rail: avatar, item and bottom-item positions match 03-01/09-02 to ±1 px. Profile name is design sample data (`DesignData`) until profiles exist (M4).
- `09-03` Hint bar: matches; on menu screens it starts right of the rail as in 03-01.
- Options menu (Hold OK): **not drawn in the design** — built from the glass panel and row styles of 09-01 as a panel on the end side. Please review.

**Stubbed / deferred**
- Hilt not added yet (no injected services until M3); Coil not added yet (all artwork is local placeholder art until real sources in M3/M7). Both are on the CLAUDE.md stack.
- Focus restoring *across navigation* (coming back to a page) lands on the page's default item; restoring the last focused row/card arrives with real lists in M5/M7. Within a page (rail, overlays) the last focused item is restored.
- Arabic text currently renders with the system Arabic font fallback; the bundled Noto Sans Arabic / Cairo are not yet switched in by locale.
- Real “Who's watching”, Sources and Settings screens: M3/M4/M13.

**Deviations / decisions to confirm**
- `MainActivity.dispatchKeyEvent` carries `@SuppressLint("RestrictedApi")`: androidx marks `ComponentActivity`'s override as library-internal, but `Activity.dispatchKeyEvent` is public platform API.
- `KEYCODE_BACK` stays with the system (OnBackPressedDispatcher / predictive back); only `BUTTON_B` and `ESCAPE` are routed by `KeyRouter`. Extra mappings: gamepad `SELECT` → ⏯, `START` → Options.
- Wi-Fi is declared `required="false"` so Ethernet-only TVs can install; `screenOrientation` removed (ignored on Android 16+, TVs are landscape).
- Card focus scale 1.04 (tokens) although the Style guide board shows 1.06.

**Settled (from the M1 doc conflicts)**
- Reduce motion: no scale, no slide, short fades kept.
- Rail: collapsed 96 px / expanded 320 px; `space.railWidth: 128` ignored.
- Type scale: Style guide 09-01 (hero 92, screen title 40, row 24, item 19, body 18, meta 15, kicker 14).

## Decided
- App name: **Shasha** (شاشة) — logo “Channel stack”, files in `assets/brand/`
- `applicationId` placeholder `app.shasha.tv` until confirmed (one place, set up in M2)
- Extra dependencies approved: kxml2 (compileOnly + tests), JUnit 5 (JUnit 6.x line)
- M2: fonts bundled; type scale from 09-01; Compose UI tests not added (focus checked by hand on the emulator)

## Open questions
- Final `applicationId` (suggested `app.shasha.tv`)
- Sports data provider for `ISportsFeed`
- Commits are blocked: `.claude/hooks/block-secrets.sh` calls `scripts/scan-secrets.sh`, which does not exist yet
- Options menu (Hold OK) has no design — current version described under Milestone 2
- Remaining doc conflicts:
  - `SCREENS.md` says 49 screens + 4 boards; `design/screenshots/` has 47 screens + 5 boards
  - `DATA_SOURCES.md`: `Launcher.LaunchUriAsync` (Windows API) → Android `ACTION_VIEW` intent; "screen 21" → `06-03`
  - `CASTING.md`: mDNS type `_iptvconnect._tcp` — rename to `_shasha._tcp`?
  - minSdk 24 likely needs core library desugaring (`desugar_jdk_libs`) in `:app` — not on the dependency list
