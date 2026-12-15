# Progress

Claude Code updates this file after each milestone.

| Milestone | Status | Notes |
|---|---|---|
| 1 Core | done (2026-11-30) | `:core` pure Kotlin/JVM, 93 unit tests passing. See below. |
| 2 App shell & design system | done (2026-11-30) | Both flavors build, lint clean, 105 unit tests. Checked on the Android TV emulator. See below. |
| 3 Onboarding & sources | done (2026-11-30) | Both flavors build, lint clean, 119 core + 15 app unit tests. Full first-run flow checked on the emulator with a real playlist. See below. |
| 4 Profiles | done (2026-11-30) | Both flavors build, lint clean, 128 core + 16 app unit tests. Checked on the emulator in English and Arabic. See below. |
| 5 Live TV & player | done (2026-11-30) | Both flavors build, lint clean, 134 core + 17 app unit tests. Checked on the emulator in English and Arabic with local test streams. See below. |
| 6 Guide & catch-up | done (2026-11-30) | Both flavors build, lint clean, 142 core + 17 app unit tests. Checked on the emulator in English and Arabic with a local XMLTV guide and archive. See below. |
| 7 VOD & Stremio | done (2026-12-01) | Both flavors build, lint clean, 159 core + 17 app unit tests. Checked on the emulator in English and Arabic with the owner's Xtream library and a local Stremio fixture addon; Up next, Trailer and Stremio sign-in checked in a second pass (2026-12-03). |
| Home redesign & live sports | done (2026-12-05) | Profile-driven Home, real games from API-Sports through the Shasha sports proxy, game panel, score bug, crests, league channel list, line-ups, paused-scores note, six sports. Both flavors build, 210 core + 17 app unit tests, 20 proxy tests; lint: 6 old UnusedResources warnings, no errors. See *Home redesign* below. |
| 8 Search & My list | done (2026-12-07) | Search with keyboard, voice and addon search; My list with 5 tabs, named favourite lists and reordering; Watch Next on the TV home. Both flavors build, 226 core + 17 app unit tests; lint: 6 old UnusedResources warnings, no errors. Checked on the emulator in English. See below. |
| 9 Sports | in progress | Plan below (*Milestone 9 · Sports — plan*). Feed (football, basketball, ice hockey, baseball, rugby, handball, volleyball), proxy and Home's sports chapter done (above). Not started: Sports screen, Match day rules, Match centre screen, goal alert toast. |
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
- `01-01` Welcome: matches within a few px. Title block needed a manual 20 px lift: CSS line-height .98 lets glyphs overflow the line box, Compose doesn't. The QR and code are real since “Set up from my phone” (see that section). In Arabic the title wraps to three lines.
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

## Milestone 3 · Onboarding & sources

**Done**
- Storage: Hilt (`ShashaApplication`, `di/AppModule`), Room `ShashaDatabase` (sources, channels, VOD, guide channels, programmes, addons, profiles, followed teams; schema exported to `app/schemas/`), DataStore `SettingsRepo`, `LocaleController` (app locale via `locales_config`).
- Secrets: `SecretStore` encrypts each secret with AES-256-GCM under an Android Keystore key. Room rows hold only `{{sN:…}}` placeholders (`core/security/SecretTemplate`), so Xtream logins and playlist/guide/addon links never sit in the database in clear text. Sync failures log the exception class only.
- Core: `SourceSync` (7 jobs: live, VOD, guide, addons, your choices, sports, dead-channel check; one source failing keeps its old data and the others go on), `SourceTester` (the “Test connection” result), `StremioAccountClient` (VERIFY: unofficial API), `ContentFilters`, `EpgIndex`. `M3uParser` now ignores lines that aren't stream links, so an HTML login page is reported as “not a playlist” instead of becoming channels.
- `SyncCoordinator` (single sync at a time, progress as `StateFlow`) and WorkManager: sources every 12 h, guides daily, both on any network.
- Section 1: Welcome → 9 steps (Language, Sources, Stremio, Profiles, Sports, Interests, Preferences, Building your TV, All set) → Tour (4 spotlight tips). One `OnboardingViewModel` scoped to the graph; Back walks the steps.
- `02-01` Launch & sync: shown when the last sync is missing or older than 12 h. It goes straight on when the sync finishes within 1.5 s, otherwise shows progress and continues 0.4 s after it ends. Skip and Back both continue.
- `07-01` Sources: list with status, Blue = refresh, Yellow = remove (both also in Hold OK), add panel with M3U / Xtream / EPG / Stremio tabs, Test connection, then add + sync just that source.
- Start route: first run → Welcome; otherwise Launch or Home, then Who's watching (placeholder until M4).
- Cleartext HTTP is allowed (`network_security_config`): many IPTV servers are http only. System CAs only, no user CAs.
- English + Arabic strings for every new screen, plurals for all counts.

**Checked on the emulator** (Television_1080p, API 36; fixtures served locally)
- Full first run with a test playlist + guide: Building showed the real counts (3 channels, 1 title, 5 programmes) → All set → Tour → Home → Who's watching.
- Test connection: unreachable host, HTML instead of a playlist, and a good playlist each show the right message. Focus stays on the button while testing.
- Sources: add, Blue refresh, Yellow remove with the confirm dialog, Hold OK menu. After the dialog, focus goes back to the same row.
- Relaunch: a recent sync goes straight on. Back from Who's watching → Home with focus on the page → Back → “Leave Shasha?”. Checked in English and Arabic.

**Screens vs screenshots**
- `01-01`…`01-10`, Tour `01-11`: layout, copy and focus match. Title lines needed small manual trims (CSS line boxes vs Compose).
- `01-09` Building: the ETA line shows “Still working…” because there is no real estimate. The “Demo” button is left out because the app ships no content.
- `02-01` Launch: one row per *job* (Live, VOD, Guide, Addons, Sports) instead of one per source, with a kind tag (XTREAM/M3U/EPG/ADDON/SPORT).
- `07-01` Sources: matches after layout fixes. The “Health” pill has no dead-channel count and shows “arrives later” until M10. The phone card shows the real QR and pairing code (Set up from my phone). The guide row shows the programme count instead of “% matched” (matching arrives in M6).

**Deviations / decisions to confirm**
- Remove asks for confirmation (not in the design). OK on a source row opens its options menu.
- Add-panel tabs select on focus. Name fields are prefilled (“My playlist”, …) so Add works with the remote alone.
- No genres or teams are preselected. The PIN switch defaults to off. The profile menu is reached with Hold OK.
- Stremio email sign-in replaces the QR card inline. Every addon in the account is listed as “Will install”.
- Languages without a translation show “English for now”. The wordmark `shasha` is not translated.
- Home is still the M2 placeholder under the Tour.

**Stubbed / deferred**
- Who's watching, profile data and PIN: done in M4. Sports job: fake feed in M9. Dead-channel check job: M10 (currently counts 0).
- Coil is set up but there is no remote artwork yet. Placeholder art only.

**VERIFY**
- Stremio account API (email sign-in, addon collection) is unofficial and tested only against fixtures. It is behind `FeatureFlags.STREMIO_ACCOUNT` (on). Link-code / QR approval is behind `STREMIO_LINK_CODE` (off until verified).

## Milestone 4 · Profiles

**Done**
- Core: `PinPolicy` (4 digits, PBKDF2-HMAC-SHA256 hash, 5 wrong tries → 60 s wait, unlock lasts 4 h) and `KidsPolicy` (age limits, rating → minimum age, kids-group names in several languages), with tests.
- Room v2: profiles gain owner, language, channel group, age limit and last used. `MIGRATION_1_2` keeps existing data (first profile becomes the owner, “Kids channels” becomes the channel group “Kids”). Schema `2.json` exported.
- `ProfileRepository`, `PinRepository` (only the hash is stored, encrypted in `SecretStore`; wrong-try counters in their own DataStore file so a restart doesn't skip the wait), `ProfileSession` (who is watching, unlocks in memory, all profiles lock again when the screen turns off).
- `02-02` Who's watching: profiles + Add profile (up to 8), lock icon and start screen under each name, focus on the last used profile. Manage profiles = edit mode on the same screen (pencil on each avatar, OK opens Edit). Hold OK: Edit / Delete profile (Delete hidden for the owner).
- `02-03` Edit profile (also Add profile): avatar, 6 colours, name, PIN lock, language, Kids + age limit, 6 start screens with their backdrop, channel-group chips from the real playlist groups, Save / Cancel / Delete. Hold OK = Save. Back with changes asks before leaving.
- `02-04` PIN: number keys or the on-screen pad, wrong-try and wait messages (plurals), Continue / Lock again. Also used to choose + confirm a new PIN and to ask for the owner's PIN.
- Picking a profile opens its start screen and switches the app language when the profile has one. The rail shows the active profile.
- “Ask who's watching” setting (on by default; the toggle arrives with Settings in M13).

**Checked on the emulator**
- v1 → v2 migration on existing data. Add profile with a PIN, lock icon, wrong PIN (“4 tries left”), 5 wrong tries → wait, the wait survives an app restart, right PIN → Continue → start screen (Live TV for a channel-group profile).
- Edit: channel-group chips, backdrop follows the tile, Leave dialog, Hold OK save. Delete from the Hold OK menu with its dialog; the owner has no Delete.
- Language on pick: Arabic profile → whole app in Arabic, RTL. Who's watching, Edit profile, language list and Home checked in RTL.
- Not checked on the emulator: turning Kids off with an owner PIN (code path only; the test owner had no PIN).

**Screens vs screenshots**
- `02-02`: matches. The “Pick up where you left off” strip stays hidden until there is watch history (M5/M7); its space is kept so the layout doesn't jump. Clock follows the device 12/24 h setting.
- `02-03`: matches. Added a Kids row + age limit (decided). The backdrop uses a uniform dim instead of the design's gradient, which left a visible band.
- `02-04`: matches. The footer wraps to 2 lines (1 in the design). Copy says the unlock lasts “until the TV sleeps”.

**Deviations / decisions to confirm**
- One PIN per profile (decided). The owner's PIN also works for editing or deleting a locked profile, and for resetting another profile's PIN.
- A profile locked during setup without a PIN asks to choose one the first time it's picked.
- Turning Kids off needs the owner's PIN (when the owner has one).
- The PIN footer points to “Settings › Parental controls”, which arrives in M13. Until then the owner resets a PIN from Edit profile.
- Settings button on Who's watching shows “not ready yet” until M13.
- Deleting the active profile switches the rail to the last used profile or the owner.

**Stubbed / deferred**
- `KidsPolicy` is not applied to lists yet (no lists until M5/M7). Per-profile favourites and history arrive with those lists.
- No Room migration test: `room-testing` is not on the dependency list. The migration was checked on the emulator instead.

## Milestone 5 · Live TV & player

**Done**
- Core: `LiveIndex` (merge key per channel: tvg-id, else normalised name + group; one primary row per key; channel numbers keep the playlist's `tvg-chno` when free, the rest get the next free number), `QuickZap` (3 digits, 1.5 s commit, prefix matches) and `FallbackPlan` (playable streams in rank order, then the other Xtream format `.m3u8` ↔ `.ts`), with tests.
- Media3 1.11.1 (exoplayer, hls, dash, datasource-okhttp, ui-compose). One shared `PlayerController`: Live TV's muted preview and the full-screen player use the same player, so OK goes full screen without loading again. Small buffers, audio focus, match frame rate (only if seamless) from settings, released when the app stops.
- Room v3: channels gain `mergeKey`, `isPrimary`, `displayNumber`, `ordinal`; new tables `favourites`, `channel_history` (per profile) and `stream_stats` (success / failure / start-up time per stream, keyed by a SHA-256 hash, never the URL). `MIGRATION_2_3`, schema `3.json`. `ChannelIndexer` rebuilds the index after each sync and after removing a source, so lists are built in SQL and nothing loads the whole playlist into memory.
- `04-01` Live TV: groups (Favorites first), channels with number, logo, now + progress and favourite star, muted preview behind the panels (600 ms after focus settles), now / next / later and Full screen / Full guide / Edit list / Catch-up (when the channel has catch-up). CH ± pages 7 rows, number keys zap, Blue = favourite, Hold OK = favourite / sort by number, name or source / search. Loading, error + Retry, no sources + Add a source, empty group, empty favourites and offline states. Remembers the last group per profile and follows the player's channel when you come back.
- `05-01` Player: top bar (back, logo, number · name · source, programme, quality and audio chips, clock), seek bar over the programme (or the server's timeshift window when there is no guide), LIVE / “−m:ss · GO LIVE”, −10 / +10, previous / next channel, Channels (mini channel list), hints with Next programme. Controls hide after 5 s. ▲▼ and CH ± zap through the group you came from (wraps around); ◀▶ seek while the controls are hidden; OK shows them; Back hides them, then leaves to Live TV. Hold OK: Last channel (Yellow), Favorite (Blue), Channels, Go live, Audio & subtitles, Quality, More…, Multiview.
- `05-04` Quick zap: strip of 5 channels after a zap (◀▶ browse, OK watch, Back close, hides after 5 s), number entry top right with matches.
- `06-03` Stream error: cause in plain words (timeout, refused, removed, server, network, format, decoder, no playable stream), “Trying the same channel from another source in N s” countdown, other sources with a live check (Working / Not responding / Untested), Play selected source, Stop auto-switch / Retry, Other channels, Technical details (host, format, HTTP status, user agent, attempt — never a login or full URL). In the preview a failing stream silently moves on to the next.
- Instant zapping: the next and previous channel are preloaded only for Xtream accounts with 2+ connections, not on low-RAM devices, not for the preview (decided).
- Last channel: “Last channel” start screen opens the player on the profile's last channel (Live TV when there is none); Yellow returns to the channel before.
- Playlist logos (user content) load through Coil sized to their slot, letter tiles otherwise (decided). Kids profiles only see kids groups, never adult channels (decided).

**Checked on the emulator** (local test-pattern HLS streams generated with ffmpeg, served from the scratchpad)
- v2 → v3 migration on the M4 data, then index rebuild after a source refresh (merged duplicate tvg-ids, playlist numbers kept).
- Live TV preview, guide panel, groups; OK → full screen with no reload; zap ▲▼ with the strip; strip browse + OK; number keys (10 → 101, 105 → Relay News); mini channel list; Hold OK menu and focus back on the controls after it; −10 seek and timeshift window; Back → Live TV on the same channel.
- Stream error: 404 → “no longer on the server” with countdown, other source checked as Working, auto-switch plays it. Timeout (15 s) with no other source → Retry focused, technical details.
- Last channel start screen, and a profile with no history landing on Live TV.
- English and Arabic (RTL: panels, strip, seek bar and ◀▶ mirrored; times, digits and technical lines kept left to right).
- No URL in the app's logcat.

**Screens vs screenshots**
- `04-01`: matches. Rows without guide data show no programme line or progress.
- `05-01`: matches. Previous / next use media glyphs; the bitrate chip only shows when the stream reports a bitrate (single-variant HLS doesn't). Seek bar shows the server's timeshift window when there is no guide.
- `05-04`: matches (GOAL toast arrives with Sports in M9). Fewer than 5 channels in a group show all of them.
- `06-03`: matches; warning icon is a “!” disc instead of the triangle.

**Deviations / decisions to confirm**
- With the controls showing, ◀▶ move between buttons (−10 / +10 seek); ◀▶ seek directly only while the controls are hidden. The design's hint “◀▶ seek” is kept.
- Zapping goes through the group you opened the player from (the whole group for the Last channel start screen).
- Merged channels: same tvg-id, or same name + group. No transitive links (A=B by id, B=C by name) yet.
- Guide matching is by exact tvg-id until M6 adds `ChannelMatcher` on the guide (done in M6).
- Back from the player returns to Live TV (in-app picture-in-picture arrives in M11).
- Frame-rate matching only in “if seamless” mode; an “always” mode is deferred.

**Stubbed / deferred**
- Audio & subtitles, Quality, More…, Multiview, Full guide (M6: done), Edit list, Catch-up (M6: done) and Search show “not ready yet” (M6, M7, M8, M10, M11).
- No Room migration test (`room-testing` not on the dependency list); checked on the emulator.
- VERIFY on a real device and real providers: HLS DVR windows, Xtream `.ts` fallback, decoder errors, preloading with real connection limits.

## Milestone 6 · Guide & catch-up

**Done**
- Core: `CatchupUrls` (replay links for `xtream`/`xc`, `default`, `append`, `shift`, `flussonic`/`fs`, with the `catchup-source` placeholders), `GuideGrid` (rows with gaps split into hour chunks, focus that keeps its time anchor, ◀▶ / ▲▼ / page / now / ±24 h moves) and `CatchupRules` (replay states, day strip), with tests.
- Guide matching now uses core `ChannelMatcher` (tvg-id, then names, confidence ≥ 90) in `ChannelIndexer`; each channel stores its guide id and the longest archive its merged sources can replay.
- Room v4: `serverTimezone` on sources (Xtream `server_info.timezone`), `epgId` / `archiveDays` on channels, new per-profile tables `reminders`, `replay_progress`, `saved_programmes`. `MIGRATION_3_4` forces a reindex; schema `4.json`.
- `04-02` TV guide: preview with LIVE badge, details and chips (genre, episode, HD/4K only when the preview reports it, catch-up days), Watch + Remind me / Catch-up, half-hour grid with now line, 8 rows drawn at a time (programmes loaded ±8 rows and ±8 h). OK: on now → full screen, past → replay, future → reminder. Blue remind, Yellow now, CH ± ±24 h, group selector in the header (▲ from the top row, then ◀▶), Hold OK menu with all of them.
- `04-03` Catch-up: channels with an archive, 8-day strip (days outside the archive disabled), programmes with Replay / Watched / n % watched / On now / Later, aside with REPLAY artwork, Play from start, Add to My list (saved now, listed in M8). ◀▶ and L1/R1 change day, CH ± channel, Blue saves.
- Replays in the player: green REPLAY chip, seek bar over the programme, Watch live, progress saved every 15 s and on pause (→ Watched at 90 %). A missing recording gets its own error copy.
- Reminders: per profile, checked every 15 s, in-app card a minute before the start with Watch (Back dismisses, closes after 30 s).
- Live TV's Full guide and Catch-up buttons, and the player's “Full guide”, are wired. The GUIDE key opens the guide from any page once a profile is chosen.
- Core library desugaring (`desugar_jdk_libs` 2.1.5, approved) so `java.time` works on API 24–25. This also fixes guide parsing from M1 (`XmltvTime`) on those devices.

**Checked on the emulator** (local XMLTV covering −8…+9 days, catch-up channels in `default`, `append`, `shift` modes, a 3-minute archive file)
- v3 → v4 migration and reindex; “World Report” matched to the guide's “World Report HD” by name.
- Guide: ◀▶ / ▲▼ moves (◀ goes forward in time in Arabic), header group selector, CH ± next day, Yellow now, Blue reminder (dot, “Reminder set”, toast), Hold OK menu, ▲ from the header to the buttons, OK on a past show → replay, Back → guide with focus kept.
- Catch-up: opened from the guide and its menu, day strip with disabled days (5-day channel), Watched n % after a replay, Add to My list → “In My list”, missing recording → error with no other source.
- Reminder card: shows on Home and in the guide, Watch opens the channel full screen, Back dismisses. It keeps focus when the activity is recreated (e.g. the profile's language switches): the page's own first focus used to take it, so OK hit the page instead of Watch. Fixed and checked on the emulator. Notified reminders keep their dot in the guide.
- English and Arabic (RTL: grid, day strip and panels mirrored; arrow pills kept left to right).
- No URL in logcat.

**Screens vs screenshots**
- `04-02`: matches. Remind me shows only for future shows, Catch-up for on-now and past ones; the header shows the day until it gets focus, then the “◀ group ▶” selector. Hint says “Remind me” (no recording, decided). Times follow the device's 12/24-hour setting.
- `04-03`: matches. The aside stops at the safe area (design runs past it); first focus is the latest show you can replay rather than the channel.

**Deviations / decisions to confirm**
- ◀▶ change the group only from the header (the grid needs ◀▶ to move in time); L1/R1 and Hold OK also change it (decided). Catch-up: ◀▶ change the day from the day strip.
- Reminders are in-app only (no system notification); a reminder for a profile shows only while that profile is in use.
- A gap without guide data is one block per hour (“No information”), OK on it watches live.

**Stubbed / deferred**
- My list screen (saved programmes) arrives in M8.
- On this Android TV emulator image (API 36) the system takes the GUIDE key, so the app never sees it; the rail and Live TV buttons open the guide. VERIFY on real remotes.
- VERIFY with a real Xtream server: the timeshift link format and the server time zone; `flussonic` links and real archive lengths. The owner's test server (2026-12-01) has no channel with `tv_archive`, so catch-up still needs a server that has an archive.

**Checked with the owner's Xtream server (2026-12-01)**
- Sign in and import: 16,554 live channels in their groups, server EPG in Live TV and the guide, server time zone read (`server_info.timezone`), live preview plays.
- No URL, host, `player_api`, username or password in Shasha's log (another debug app on the emulator does log full Xtream URLs; not ours).
- Fixed: 4- and 5-digit channel numbers were clipped in the guide and the player channel list and wrapped in Live TV; the number column now grows.
- Fixed: with overlapping or doubled guide entries (common on this server), Live TV and the player picked a different “on now” show than the guide. One core rule (`GuideGrid.schedule`: an overlap ends the earlier show where the next one starts; same start keeps the first by row) now drives the guide grid, Live TV, the player and now/next/later. Checked against the server's QVC channels; unit-tested in core.

**Open, seen with real data**
- Live TV groups: long group names crowd their counts in Arabic, and the list scrolls under the hint bar.
- Focusable items have no TalkBack labels yet (planned for M13).

## Milestone 7 · VOD & Stremio

**Done**
- Room v5 (`MIGRATION_4_5`, schema `5.json`): VOD library index (movies and series from Xtream and M3U VOD groups, merged per title by IMDb / TMDB / name + year), Stremio catalog page cache, per-profile watch progress, My list, per-series track prefs. The index is written in transactions of 2,000 rows (a 86k-title library used to block Home).
- `03-01` Home: hero follows the focused card (Resume / Play S·E, Details, +), progress line, Continue watching, then Recently added when nothing is in progress, then Live now (favourite channels, then recent ones; no scores). The page lifts 92 dp when Live now has focus.
- `03-02` Discover: one chip per installed addon catalog + “Get more addons” (opens Stremio sign-in), cached first pages shown at once then refreshed, rows page as focus nears the end, hero with “N streams found” (movies only), Play best stream · Details & streams · + My list, L1/R1 or ◀▶ on the chips switch catalog.
- `03-03` Movies & series: Movies / Series tabs, Source, Genre, Year, Quality and Sort chips (each opens a picker), preview strip, category list with counts, 7-column grid paged from Room (70 per page, ±3 pages kept), CH ± pages three rows, Blue My list, Yellow search, Hold OK filters. Kids profiles see only their allowed groups. First focus on the first poster, restored after Details.
- `03-04` Details: backdrop (falls back to the poster when the server's backdrop link is dead), kicker with where the metadata came from, Play / Resume S·E, Trailer, +, season pills, episode cards with progress, Streams panel for the focused episode across all sources, best first; P2P (`infoHash`) listed as “Not supported”, external links as “Opens outside”. Blue marks watched.
- VOD player: shared `PlayerController` with fallback to the next stream, seek bar, ±10 s, next episode, Audio & subtitles, Quality, Details / All episodes; ◀▶ seek while the controls are hidden (mirrored in Arabic). Progress saved on pause, on leaving and every 10 s; nothing is saved when no stream played. Resume across sources.
- `05-03` Playback options: Audio, Subtitles (embedded + addon SRT/VTT drawn by the app, size, style, manual sync ±0.1 s, remembered per series / movie; “Search more subtitles…” asks every addon), Quality (remembered per source). No auto-sync (decided).
- `06-02` Up next: shows in the last 30 s, or at 97 % for files of 20 min and more (whichever comes first), 10 s countdown, Play now / Cancel → “Auto-play stopped”, More like this, Watch credits. No Rate episode (decided).
- Trailer: in-app YouTube IFrame embed in a WebView (as asked); refused embeds or a 20 s stall show “Can't play this trailer here”.
- `02-05` Stremio sign-in: email + password (link-code card left out), addon checklist showing only each addon's host (links can carry personal config), “Install N addons”, Use a different account. Opened from the Discover chip, Sources › Stremio and a Settings › Accounts stub. Auth key in `SecretStore`.
- Core: `XtreamJson` reads `duration` (“HH:MM:SS”) before `duration_secs`, which some panels fill with minutes (seen on the owner's server: a 3 h 31 event showed “3 min”). Unit-tested.

**Checked on the emulator**
- Arabic (RTL), owner's Xtream library (68,827 movies, 17,726 series): Home hero/rows/Live now focus, Movies grid (9,898 in “All movies”), filters and categories, focus restore, Details with two playlist entries merged into one title, VOD playback with embedded subtitles, Tracks panel, fallback through both streams when the server timed out, error card.
- English (LTR), fixture addon on 127.0.0.1:18765: install from Sources › Stremio, Discover catalogs and hero, Details streams with P2P “Not supported”, best stream plays with addon subtitles drawn, resume point shown on Details, series auto-advanced to the next episode.
- No URL or credentials in logcat.
- Second pass (2026-12-03, English, fixture series and movies): Up next card at 2:00 of a 2:30 episode with credits label, progress line, countdown ring, next episode code and “same stream source · <addon> 1080p”; the countdown starts the next episode; Cancel → “Auto-play stopped” (All episodes · Next episode); Watch credits dismisses the card and the credits play full screen; episodes moved on from show Watched on Details. Trailer plays full screen in the YouTube embed; OK pauses/plays, ▶ seeks +10 s; the “can't play here” card (forced from the page) has Back to details focused; Back returns focus to Trailer. Stremio sign-in opens from Discover's “+ Get more addons” with Email focused; empty fields show “Fill in the fields first”.

**Fixed during the check**
- Live now row had no room to compose below the fold, so focus could not reach it.
- Grid had no first focus; Details backdrop showed placeholder art when the server's link was dead.
- A failed resume saved an unknown duration, turning “3 h 31 left” into “1 min left”.
- The seek bar showed the previous title's position while the next one loaded.
- English synopses in Arabic put their full stop at the start; titles and synopses now lay out in their own direction.
- Tracks footer said “this series” on movies; Discover said “0 streams found” for series; addons added with the prefilled name kept “New addon” instead of the manifest name.
- Second pass: the Up next countdown reached 0 and did nothing (the next episode only started when the file ended); it now starts the next episode.
- Moving on from Up next (countdown, Play now, Next episode) left the episode at ~86 %, below the 90 % watched mark, so it never showed Watched; it now saves as finished. Skipping from the player menu mid-episode still keeps the real position.
- The trailer played with sound but no picture: AndroidView gives WebView WRAP_CONTENT, which sizes the page to its content, so the full-height player was 0 px tall. WebView is now MATCH_PARENT and the page uses 100vh.
- Back from the trailer (or from an episode) focused Play instead of the button you came from.
- Up next's source line showed an Arabic addon name and “1080p” in mixed-up order; the name is now isolated. The card also gained the design's progress line under the small video and the stream quality.
- Discover's first and last catalog chips had their focus ring clipped by the row.

**Not checked on a device (VERIFY)**
- Stremio account login needs a real account (unofficial API); only the screen, focus and empty-field error were checked, nothing was sent to Stremio.
- Hold OK (Sign-in help, and options menus generally): `adb input --longpress` arrives as a short press on this emulator, so it was not checked by hand; `KeyRouterTest` covers the long-press path. Check with a real remote.
- The trailer's “can't play here” card was forced from the page; a real embed-blocked video (YouTube errors 101/150/153) was not tried.
- Detail → player stream choice uses the same ranking on both screens; if live-history re-ranking changes between them, a different stream could start.

**Deviations / decisions to confirm**
- Home Live card shows the channel logo only (as drawn, no programme title).
- Discover's hero kicker reads “Selected” for a row item (design shows “Featured” only for the featured set).
- Stremio “also syncing” panel replaced by Already installed / Addon order (manual sync only, decided).
- Embedded subtitle sync only moves later (Media3 can't show embedded cues early); addon subtitles move both ways.
- Xtream titles known only by TMDB don't merge with Stremio titles known only by IMDb in the grid (Details still shows both streams when names and years match).
- Details highlights the Movies or Series rail item, also when opened from Discover.
- Up next: the design draws the focus ring around the whole card; here it is on Play now (the card has two buttons). “More like this” only shows when the library has similar titles (none for the fixtures).
- Stremio sign-in feature cards: “No password kept” and “Pick what to install” replace the design's “Your library” and “Watch progress” (library and progress sync aren't built); the cards have no icons yet.
- Back from Details to Discover or Home focuses the hero's first button, not the button that opened Details.

## Home redesign · profile-driven Home (between M7 and M8)

Asked by the owner after M7; drawn on the Home concepts canvas (boards Profile-Interests, Home-Sports, Home-Film, Home-News, note “nh”). This replaces the `03-01` Home layout above.

**Done**
- Room v6 (`MIGRATION_5_6`, schema `6.json`): `profiles.interests` (up to 3, in order) and `profiles.homeSuggest`.
- Interests step “What do you watch most?”: 6 tiles (Sports, Movies, Series, News, Live TV, Documentaries), numbered in the order picked, Hold OK to move earlier / later / remove, a line showing the Home order it gives, “Learn from what I watch” toggle, a hint to choose teams when Sports is picked. Asked once when a new non-kids profile is saved (Skip or Continue), and from Edit profile › What you watch most.
- Core `HomeOrderer` (unit-tested): picks in order; morning puts News first, late evening moves News back; a followed live game moves Sports to the front; a time-sensitive first chapter (Sports, News, Live) comes before Continue watching, otherwise Continue watching is first; then the other picks, Sports if the profile follows teams, Live, Movies, Series, Popular; Kids profiles get Continue + Kids only. `ChannelGenres` finds news / sports / documentary channels from group and channel names (keywords in English, Arabic, French, Spanish, German, Italian, Turkish and Dutch) — no outside data.
- Hero follows the first chapter: a game (scores, timeline with scorers, best channel with how sure we are, Watch live / Match centre / All sports, drawn sport scene behind), a news channel (muted live preview, programme with progress and Next, Watch with sound / Guide / All news), or titles (carousel every 8 s, off with reduce motion).
- Chapters: Sports (games today, live first then today then full time, with the channel each game is likely on; live sports channels with what's on), News (live on your news channels with now / next), Live TV, Movies (new, top rated), Series, Documentaries, Popular. A greeting line with the number of live games or news channels.
- Core sports models and `GameChannelRanker` (In the guide / Likely / Might be on); `FakeSportsFeed` in debug builds only, `NoSportsFeed` in release.
- `SportScene`: pitch, court, rink, field and track drawings for the 10 sports, team-coloured lights, beams that sway (still with reduce motion).
- The background blurs the focused row's art below the hero; search and clock only show while the hero does.

**Checked on the emulator (English, 2026-12-03)**
- Migration kept every profile. No interests → title hero, carousel, Continue watching, Movies, Series, Live TV.
- Interests step: picks, order line, focus kept inside the step, saved.
- Sports + News at 21:57: the live basketball game leads over the court scene; game cards with “Sports One · Likely” only for the games whose hint matches; live sports channels; then News with 12 channels.
- News only: News 24 muted preview behind the hero, programme 9:00–10:30 with Next; Watch with sound opens the player; the preview stops after leaving Home.

**Stubbed / not built**
- Add-ons chapter has no rows yet; “Learn from what I watch” is only stored (no suggestions are made); onboarding doesn't ask the first profile for interests.
- Match centre and All sports open the Sports screen (M9).
- Release builds have no sports data until a provider is chosen (VERIFY).
- Not checked: Arabic (RTL) on the new Home, the Movies-first order on a device.

**Review pass (2026-12-03)**
- Home no longer rebuilds everything when watch progress is saved (every 10 s during playback): Continue watching updates on its own; the rest reloads only when the profile, favourites, followed teams or the channel list (after a sync) change. The genre list is rebuilt after a sync instead of being kept for the whole session.
- Every minute, while Home is shown, scores, what's on and the next programme are refreshed; the chapter order and hero kind stay as they are, so nothing moves under the focus.
- News, sports and game channels are looked up once per load (they were looked up twice at the same time on first load); next-programme lookups run side by side.
- Fixed: a reload could pull focus back to the hero from a row; focus on the hero's button scrolled the page 80 dp and cut off the greeting; a game card with no channel did nothing on OK (now opens Sports); Skip on the interests step kept the picks made before skipping; pressing Save twice on a new profile could add it twice.
- Smoother: the background fades between the hero scene and the card colour; search and clock fade out; the news video fades in; the carousel pauses while the hero is off screen; the muted preview stops 1.5 s after the hero scrolls away and restarts when it returns (saves the decoder on small boxes); live dots and the sport scene's beams animate in the draw phase only (no recomposition per frame), with the still parts of the scene drawn once.

**Matched to the boards (Home-Full, Home-Sports, Home-Film, Home-News)**
- Top right: clock and profile avatar (the search pill is gone; Search stays on the rail and the mic).
- Pill buttons on Home (Play / More info / + ; Watch live / Match centre / All sports; Watch with sound with a speaker icon / Guide / All news). Details keeps its own buttons.
- Game hero: ★ You follow, one "LIVE 67′" pill, sport · competition · venue, 42 sp names with the score right after the name, timeline with 0′ · HT · 90′, dots when several games can lead (they turn every 8 s like the carousel).
- Title hero: two-part kicker, title up to 75 sp, carousel lines that fill over the slide's 8 s with "2 / 3", "Next up in the carousel" card on the right.
- News hero: 52 sp bulletin title, progress line with Next at its end, CH ± moves to the next news channel (decided: CH ±, not Left / Right as on the board).
- Rows: header with a reason and "View all ›", rows 32 dp apart; chapter openers (dot, spaced label, rule, one sentence) except for the first chapter, which follows the hero. A "View all" tile ends each row that leads somewhere, so the link is reachable with a remote.
- Cards: Continue watching with time left, play button, title, episode and source on the picture; live channel cards 170×100 with pulsing dot and orange progress; posters without captions 98×147; Top 10 at board size.
- The rest of the Home-Full strip (2026-12-04), see below.

**The full strip (Home-Full), 2026-12-04**
- Live chapter: Live now, then **On tonight** from the guide (favourite, recent, news and sports channels; day chips All / Now / Tonight / Tomorrow; LIVE or start-time badge; OK on a live entry tunes in, on a later one opens the Guide), **Jump to a channel** (round logos of the channels the profile uses most), then the **Spotlight** banner (best-rated unseen title: kicker, title, year · genre · length · ★, synopsis, Play / Add to My list, its poster tilted on the right; a tinted panel when the source has no backdrop).
- Movies chapter (For you): **Because you finished X** (same group as the last finished movie, unseen only, shown from 3 titles), **New on your sources** with a NEW badge, **Rated 8+ you haven't seen** with ★ badges. Ratings out of 100 from some providers are read as out of 10.
- Popular chapter: Top 10, then **Watch again** (titles the profile finished, ✓ Watched badge).
- End of Home: **Keep exploring** with Discover / Movies / Series / TV guide / Back to top (returns to the hero's main button).
- Chapter rules fade out to the right as on the board.
- Checked on emulator-5554 (English): every row reachable with Down, chips and Back to top work, both flavors build, core tests and lint pass.
- Not built from the board, and why: **Your moods** (needs a mood model over genres and history — to agree first), **Short on time** (the library has no runtime until Details are opened), the switchable underlined words (Favourites ▾, All channels ▾, movies ▾ in Top 10) and named days (Sat 5…), **More from your addons** rows (Stremio catalogs live in Discover; Home doesn't load them yet), the second poster of the Spotlight double bill.

**Channels, names and logos (2026-12-04)**
- **Clean names** (core `DisplayNames`, tested on 16,500 real provider names): region prefixes ("UK:", "4K-AR:", "IN-PREM:", "AR KH:"), superscript tags (ᴴᴰ ᴿᴬᵂ ⁴ᴷ ʰᵉᵛᶜ), banners ("#### … ####"), emoji inside words ("Sp⚽rts") and event lines ("NEXT | … | FR: MAX PPV 6") are pulled out; shouting names read "Sky Sports News", acronyms stay ("MBC", "DAZN"). Region and quality are kept beside the name for later chips. Movie and series titles lose prefixes and tags everywhere (library, Details, Continue watching).
- **Copies merged on Home**: "Sky Sports News ᴴᴰ / ᴿᴬᵂ / FHD" show once; the copy the profile uses (favourite or most watched) wins.
- **Your channels** replaces "Live now" and "Jump to a channel"; **Your news channels** replaces "Live on your news channels": round logo tiles, clean name, what's on when the guide knows, one press tunes in. Ranked favourites first, then most watched — channel history now counts plays (Room 6 → 7, `channel_history.plays`).
- **Community logos** (owner-approved exception, channel logos only): the iptv-org database's channel and logo lists are streamed (8 MB + 6 MB, never held whole), matched to the user's channels by clean name and the provider's region prefix (several countries and no region → no logo rather than a wrong one), and only the matches are kept (raw name → URL, ~330 KB in app storage). Bitmaps only (no SVG: would need a new dependency), at least 160 px wide, https only. Runs on Wi-Fi/Ethernet when there is no index, it is a week old, or the channel count moved by more than 10 %. On the test sources: 4,152 of 16,181 channels.
- **Logos are never enlarged** past their own size; a logo under ~45 % of its slot shows the letter tile instead.
- News hero: the programme title leads; without a guide the clean channel name stands in at 40 sp instead of 52.
- Cards without guide data say "No guide info" once instead of repeating the channel name; game cards no longer print "No channel found yet" on every card.
- Rated 8+ and Top 10 skip ratings of exactly 10.0 or 0 (panel placeholders); ratings out of 100 are read as out of 10.
- On tonight's All chip shows today and tomorrow, so the row isn't empty when today's guide is.
- The Blue (My list) hint shows only on titles, not on channels, games or a game / news hero.
- Rows other than the focused one dim to 70 % (hero focus: none dimmed).
- Not done: copies are merged on Home only (Live TV and the Guide still list each copy; a quality choice in the player is to do); region / quality chips are not drawn yet; Arabic (RTL) not checked on the new rows.

**Two kinds of Home, one strip (2026-12-04, owner's decision)**
- **Only two profile types**: *Films & series* or *Sport* (`HomeLead`, from the profile's first interest; older profiles whose first interest was News, Series, Live TV or Documentaries read as Films & series). "What do you watch most?" in Edit profile now shows those two tiles and picking one replaces the other; Hold OK move/remove is gone.
- **Order**: Films & series → Continue watching, films (Spotlight, Because you finished, New, Rated 8+), series, Most watched channels, games, Popular. Sport → games (hero is the game), Continue watching, Most watched channels, films, series, Popular. A followed team playing now still puts games first on a Films Home.
- **One strip**: no chapter headings between groups (`ChapterOpener` removed), every row 32 dp apart.
- **News profile dropped**: no news hero, no muted preview on Home, no "Your news channels"; News and Documentaries chapters are gone.
- **"Your channels" dropped; "Most watched channels" instead**, only once the profile keeps coming back: a day counts after 2 minutes of full-screen play in one go (zapping never counts), a channel needs 2 days within 30, leaves after 21 days without a visit, and the row stays hidden until 3 channels qualify (core `ChannelHabits`, tested). Watch time and days are stored per channel (Room 7 → 8: `channel_history.watchedMs`, `lastDay`, `dayBits`); a minute is credited after each full minute in the player. On tonight now follows these channels only.
- **Live sports channels row dropped**: game cards already open the channel that shows the game.
- Live game hero: 44 dp taller when the timeline shows, so its buttons no longer sit under the first row.
- Setup prototype updated to match (one choice "Films & series / The game", the other half further down, Most watched shown as a placeholder row).
- Checked on emulator-5554 (English): Sport profile (game hero, Games today, Continue watching, Spotlight) and a kids profile; migration 7 → 8 ran on existing data; both flavors build, core tests and lint pass. Not checked: the Most watched row with real habits (needs two days of watching), the new Interests screen on screen, Arabic.

**Game panel and a score that follows you (2026-12-04, owner's request)**
- **OK on a game card opens a right-hand panel** (04-04 Match panel, 298 dp: 270 dp from the board, widened so the right edge keeps the 48 dp overscan margin): competition · venue, crests and score with the clock, **Watch on**, **Key events** (minute, goal / yellow / red / substitution, player, team crest) and **Stats** as paired bars in the two teams' colours (possession, shots, on target, corners, fouls, yellow cards, as in 05-05). The hero's *Match centre* opens the same panel; *Watch live* plays the best channel straight away.
- **Every channel that may show the game is listed, not merged**: number · clean name, source name, confidence (In guide / Likely / Might) and the quality tag from the provider's name (4K, FHD, HD, SD). The first six show; "Show N more channels" opens the rest so events and stats stay close.
- Focus starts on the first channel, stays in the panel (◀ does nothing), and Back closes it and returns focus to the card or hero button that opened it. The stats box is focusable so ▼ scrolls to it.
- **Playing from the panel turns the player's channel list into the game's channels** (titled "Home – Away"), so ▲▼ and CH± switch between them.
- **Score bug in the player** (05-05, top-left; under the top bar while it shows, with "Starting…" below it): "■ RIV 2 – 1 NOR ■ 67′" for the chosen game, whatever channel is playing. It refreshes from the feed every 30 s, lights up orange for 4 s when the score changes, goes away 2 minutes after full time, and Hold OK → *Hide score* removes it. Hidden during replays and while the channel list is open. TalkBack reads it as a polite live region. (`playback/GameWatch`, singleton.)
- Core: `GameStat` / `StatKind`, `EventKind` (cards, substitutions); the fake feed has stats and a yellow card. Still a fake feed in debug builds and none in release: real data waits for the provider choice.
- Checked on emulator-5554 (English, Sport profile): panel with no channels; panel with 80 matching channels (from a broadcaster hint changed only for the test, then reverted); OK plays the channel; the score bug shows and stays after CH+; Back closes the panel and focus returns to the card. Both flavors build, core tests and lint pass. Not checked: "Show more" on screen (added after the run), Arabic, a real score change.

**Real games from API-Football (2026-12-04)**
- `core/sports/ApiFootballFeed` (football only). Requests: today's fixtures (one, kept an hour), `live=all` at most every 10 minutes while a game is on (updates scores and adds other live games), and one game with events and stats when its panel opens or while it is followed (kept 3 minutes while live, for good once finished). Intervals double when fewer than 30 requests are left.
- `RequestBudget`: 100 a day, reset at 00:00 UTC, count kept across restarts; lists stop 15 short so the watched game keeps its score; the provider's `x-ratelimit-requests-remaining` header and its "request limit" error override our count.
- Games shown: up to 40, the leagues in `PRIORITY` first (world and continental cups, the big five, Saudi, Egypt, Morocco, Tunisia, Algeria, national cups, Netherlands, Portugal, MLS; ids to **VERIFY** against `/leagues`), then other live games. Postponed, cancelled and abandoned games are dropped. Missed penalties and VAR are not events; a second yellow is a red.
- The key goes in the `x-apisports-key` header, never in a URL, and is scrubbed from error messages. Provider crests are not used (copyrighted); teams get drawn crests in a stable colour and a three-letter short name.
- No key in the build: sample games in debug builds, none in release, as before.
- 10 core tests with hand-written fixtures in the provider's format. Not checked against the real service: no key on this machine yet (put `shasha.sportsApiKey=…` in `local.properties`, then rebuild). **VERIFY** with a key: whether free-plan live scores are delayed, the league ids, and the per-minute limit.
- Superseded the same day by the sports proxy (below): the app no longer holds a key.
- Open: followed teams from onboarding are sample teams, so "your teams" never match real games yet; only today's date is fetched (late in the evening, tomorrow's early games are missing); "the best day" still to be explained by the owner.

**Sports proxy (2026-12-04, owner's decision, like IPTV Deck's own server)**
- `server/sports-proxy/src/worker.js`: allows only `GET /fixtures?date=…&timezone=…`, `?live=all` and `?id=…` (ids only for games it has already listed); everything else gets 4xx without asking the provider. Day lists are fetched per UTC day and cut to the viewer's local day, so viewers in every time zone share the same requests. Answers are cached for everyone (Cache API) for `DAY_TTL` 1 h, `LIVE_TTL` 15 min and `DETAIL_TTL` 5 min (sized for the free plan; lower them on a paid plan). Keeps 5 requests in reserve, follows the provider's remaining-count header, and serves the last answer (`x-shasha-stale: 1`) when it can't ask. Optional `APP_TOKEN`. The key is never returned or put in a URL.
- 11 Node tests (`node --test server/sports-proxy/test/*.test.mjs`, built-in runner, no packages). Deploy steps in `server/sports-proxy/README.md` (owner: Cloudflare account, `npx wrangler`, `wrangler secret put API_KEY`).
- App: `ApiFootballFeed.viaProxy` (no key; refreshes from the proxy every 20 min / 2 min / 1 min, which costs the provider nothing extra) and `ApiFootballFeed.direct` (tests). The build has `SPORTS_PROXY_URL` and `SPORTS_APP_TOKEN` instead of a key; without an address, debug builds keep the sample games. The per-install budget is now only a runaway guard (2,000 a day).
- Checked end to end on emulator-5554: the app against the real proxy code running locally (Node, in-memory cache) in front of a fake provider. Home showed the four games (live minute, scores, kick-off, FT), the panel showed events and stats from one detail request, and the proxy asked the "provider" 4 times in all. Found on the way: the emulator's clock is two days behind the host's (the harness was shifted to match; worth resetting the emulator's time).
- Deployed (2026-12-04) as `shasha-sports` at `https://shasha-sports.shashatv.workers.dev`, key set as a Worker secret. The real proxy answered with 341 games for the day, 17 in the priority leagues. On emulator-5554 the Sport profile's Home shows real live games (Saudi Pro League first), and the game panel opens with the real scoreline, minute and venue.
- Fixed with real data: Home sorted games by kick-off, which put minor live games ahead of the big leagues, so it now keeps the feed's order. Goals close together on the hero timeline no longer overlap: every goal gets a dot, and a label only where there is room. When two teams' crests come out in the same tone, the away crest moves to the next one.
- Not checked yet with real data: goals on the timeline, and events and stats in the panel (the games checked had none yet). Channel matching found no channel because the guide on the emulator has no real team names.
- Team crests (owner's decision, 2026-12-04): the provider's club badges are shown on the hero, game cards, panel and the player's score bug. Only https addresses are accepted; the drawn shield shows until the image loads or when it fails. Coil keeps them in its cache, so each crest is downloaded once.
- League channel list (`core/.../sports/Broadcasters.kt`): the usual broadcasters of about 30 leagues (beIN, SSC, Thmanyah, Sky, TNT, DAZN…), matched as whole words in the user's channel names and groups (a ball written for the "o" is understood, "SSC1" counts). Home searches every channel for those names, not only sports groups, so "AR| THMANYAH ⚽" is found. A match is *Likely*. Team names in the guide now count only as whole words, so "Gol" no longer matches "Golf". Games with a channel come first in Games today, matching its subtitle. VERIFY the list each season; rights differ by country.
- Checked on emulator-5554: CAF Champions League, LaLiga, Serie A, Bundesliga, Ligue 1 and FA Cup games now list the user's beIN/Sky/TNT channels in the panel. The Saudi games still show none there: the only Thmanyah channels are Arabic and this emulator hides other languages.
- Line-ups: the game panel shows both team sheets side by side (formation, starting eleven with shirt numbers, substitutes, coach) from the same detail request as events and stats; the provider usually publishes them about an hour before kick-off. Checked on the emulator with the sample games; not yet with a real game (the free plan's requests were used up that day).
- Scores paused: when the provider's requests for the day run out (the proxy marks its answer stale or refuses with 503, or the provider says so), the feed reports when updates resume (00:00 UTC, shown in local time with AM/PM on a 12-hour clock). Home's game hero says "Scores paused until …" on its channel line, and the game panel explains it under the score, so a frozen score is not taken for a live one. The first fresh answer clears it. Checked on emulator-5554 against the real proxy on a day the free plan was used up.
- Other sports (2026-12-04): the proxy also serves `/<sport>/games` for basketball, hockey, baseball, handball, volleyball, rugby and american-football, using the same API-Sports key. Each sport is its own API with its own free 100 a day, counted apart. They have no live list, so a day with a game on is refreshed every `LIVE_TTL`. 17 proxy tests. Deployed.
- App: `ApiSportsGamesFeed` (one per sport, day list every 5 min from the proxy) and `CombinedSportsFeed` (football first, then basketball, baseball, handball, volleyball). Crests, big leagues first (NBA, EuroLeague… VERIFY the other league ids), live games from other leagues, called-off games dropped. Scores are a number or `{ total }`; the clock is the provider's code (Q2, HT, S3, IN7). Broadcaster hints per league (NBA, EuroLeague, ACB, MLB) plus the sport's words ("basket", "volley"…). The pause is per sport. New `SportKind`s reuse the nearest backdrop (court, ball park, pitch).
- The "scores paused" note is per sport, since each sport has its own allowance (unit-tested; on the TV, a basketball game showed football's pause before this fix). The emulator stopped taking key presses before the fix could be seen on screen.
- Checked with real answers: basketball (206 games that day), baseball, handball and volleyball formats; on emulator-5554 a EuroLeague game (Besiktas v Panathinaikos) appears in Games today with DAZN and beIN channels. Hockey and rugby: the provider refused that day's list (the proxy hides why; the account may need those APIs enabled). American football had no games that day, so its format is unchecked. These three are served by the proxy but not shown in the app yet.
- Why hockey and rugby were refused (2026-12-05): the provider's per-minute limit ("Too many requests … per minute"), not the account. The proxy took any refusal that mentioned "request" as the day's limit and stopped asking that sport until 00:00 UTC. Fixed in the proxy and in the app's direct mode: a per-minute refusal now answers 429 *busy, try again in a minute* and the next poll tries again; only the day's limit pauses. The proxy also passes the provider's reason along (`errors.detail`, with the key and addresses removed), and its count moved to a new cache name so the wrong zeros from that day were dropped. 20 proxy tests. Deployed. Since then hockey (268 games) and rugby (71) answer; American football is refused with the per-minute message even when asked alone after a quiet minute, so it is likely not enabled on the API-Sports account (VERIFY on the provider's dashboard).
- Not done: several viewers missing the cache at the same moment can each ask the provider once (fine at this size); other sports (TheSportsDB) still to add.
- Ice hockey and rugby (2026-12-05): added to the feed (NHL, KHL, SHL, Liiga, Swiss National League, AHL, UK Elite League; United Rugby Championship, Top 14, Premiership Rugby, Sevens; other leagues only while live), with channel hints per league plus "hockey" / "rugby". The clock is the provider's code (P2, 2H); games won in overtime or on penalties are full time; awarded games are left out. 2 more core tests. Checked on emulator-5554: a live KHL game led the hero, live URC and Top 14 games and tonight's NHL games appeared in Games today with Likely channels (beIN, TNT Sports, TV4 Hockey). The general word "hockey" also finds a Swedish hockey channel for a KHL game: a guess, marked Likely, like "basket".
- The free plan allows only a few requests a minute across all sports, so when every sport's list expires together some are refused for a minute. The proxy then serves the last answer; it marked that answer stale, which the app shows as "Scores paused until 00:00". Fixed in the proxy (the last answer is served without the mark on a per-minute refusal, 21 proxy tests). Deployed 2026-12-06; on a new day, sports with nothing cached yet still answer 429 for a minute when asked together, and the app tries again on its next poll. Spaced out the same day: the proxy now makes at most `PER_MINUTE` (default 3) provider requests a minute across all sports; the rest get the last answer, or 429 with `retry-after`, and the app asks again a minute later. 22 proxy tests. Deployed. Asked all seven at once twice, a minute apart (22:49 UTC): football, ice hockey, rugby, handball and volleyball answered; basketball and baseball were refused by the provider with the per-minute message both times, even with only two requests that minute. Both ran all day refreshing live games every 15 minutes, so their 100 a day may be used up and the provider may word that as per-minute, as it seems to for American football. VERIFY on the provider's dashboard, or after 00:00 UTC.
- The emulator had lost DNS after a cold boot (no host names resolved, so no sports at all); restarted with `-dns-server 1.1.1.1,8.8.8.8`, which also corrected its clock.

**Close-out (2026-12-05)**
- All checks run on the committed work: `:core:test` (210), app unit tests (17), proxy tests (20), `assembleGoogleDebug`, `assembleAospDebug`, lint (6 `UnusedResources` warnings, there before this work; no errors).
- Superseded notes above, kept for history: "provider crests are not used" (crests allowed since 2026-12-04) and "release builds have no sports data until a provider is chosen" (any build with `shasha.sportsProxyUrl` set gets real data).
- Still open: only today's date is fetched; "the best day" to be explained by the owner; Arabic (RTL) not checked on the new Home; American football to enable on the provider's dashboard.

**Fixed after the review**
- The menu's Home did nothing when a profile starts on another screen (Sports, Last channel…): it navigated to Home with save/restore state, which restored the screen just left. Home now goes back down the stack to Home.

## Stremio check with real addons (2026-12-07)

- Installed Cinemeta (official catalogs and metadata) and OpenSubtitles v3 by URL from Sources on emulator-5554. Test connection, install and naming from the manifest work; Discover shows Cinemeta's real catalogs with art, Details shows real metadata (runtime, rating, genres), and with no stream addon the Streams panel says none were found and Play opens "No playable streams" instead of failing.
- **Fixed: Stremio sign-in always failed with "Unreadable answer from Stremio".** The account client read the answer on the calling (main) thread, which Android refuses; it had only been tested against fixtures. The answer is now read on the IO dispatcher; a test fails on the old code. Stremio's real wrong-password answer (`{"error":{"code":3,"message":"Wrong passphrase","wrongPass":true}}`) is a fixture now. On the TV a wrong password now shows "Stremio didn't accept this email or password". A real sign-in is still to be done by the owner.
- **Fixed: focus trapped in text fields.** Closing the system keyboard with Back left `TvTextField` in typing mode, so the D-pad only moved the cursor and the next Back left the screen (the Sources URL could never reach Install). Back now returns to the field and Up / Down leave it. Affects every text field (Sources, onboarding, Stremio sign-in).
- **Fixed in core: other sports looked up one game on the real clock** instead of the feed's (a date-dependent test failure; no effect for users).
- Fixed after the check (checked on the TV): catalogs with the same name in one addon get " · Movies" / " · Series" (chips, hero kicker, rows); with 0 streams the Discover hero focuses *Details & streams* instead of Play; the Sources *Manifest preview* fills after *Test connection* (name · version, description, catalogs and resources, and a warning when the addon has no streams); "No playable streams" shows only Back (no *Retry this source* when there is no source).
- Seen once, not reproduced (2 tries): Play on a 0-stream title went to Home instead of the "No playable streams" screen.
- Second round (checked on the TV): with no playable stream for what Play would start, Details starts on Trailer (or My list when there is no trailer), and moves there if the stream list comes back empty while Play has focus; the OK hint on Discover and Details says Play only while Play has focus, "Select" otherwise; an addon whose manifest doesn't load now shows Failed in Sources (checked whenever the addons are loaded, e.g. opening Discover) and Active again once it answers. The Xtream source was refreshed and shows Synced again.
- Not checked: streams and subtitles in playback (needs a stream addon chosen by the owner), series catalogs, the account's addon install.

## Followed teams (2026-12-07)
- **Real teams** replace the 12 sample teams. Sports proxy (deployed 2026-12-07): `GET /teams?search=…` (3–30 letters or digits, cleaned and lower-cased so one name is one cached answer) and `GET /teams?league=…&season=…`, also as `/<sport>/teams`, kept `TEAMS_TTL` (a week). The free plan only has the 2022–2024 seasons for league lists ("try from 2022 to 2024"): the proxy then asks the newest season allowed and keeps that answer under the season asked too. 26 proxy tests.
- Core `TeamDirectory` (unit-tested with a real answer): search per sport, a league's clubs, team ids the same as in games (`af:2932`, `as-basketball:145`) so a followed team is found in any game; a saved team gets its sport and crest back from its id. `REGIONS`: country → top football league (17 countries; VERIFY ids — 307 and 39 not yet checked against an answer).
- **Popular in your region** (owner's order): teams in today's three biggest games first (the feed already lists the big leagues first), then teams playing today in the viewer's country, then its top league's clubs; at most 12. Region = the one picked in setup, else the TV's country.
- Search waits 0.7 s after typing, covers football plus basketball when that chip is picked (the design's other chips, tennis, motorsport, combat and cycling, have no teams on the provider); teams from the viewer's country come first. States: searching, no match, fewer than 3 letters, busy (429: "try again in a minute"), failed.
- 01-06 Teams step uses it; picks are saved for the owner profile at Finish setup.
- **Edit profile › Teams you follow** (new row, not in the 02-03 design — added so teams can be changed after setup and per profile): opens a full-screen picker (search field focused, followed teams first with ✓, Done/Back keeps them and saves straight away, focus returns to the row). The row shows "None yet", the team, or "Team +N".
- Checked on the TV: popular teams from today's CAF Champions League games with crests, search "hilal" (12 clubs with crests and countries), follow / unfollow, saved across restarts, focus back on the row.
- Not checked: a league list from the provider (football answered only "too many requests per minute" for over an hour after 00:00 UTC on 2026-12-07, even with the TV app stopped; basketball searches worked), the Saudi-first ranking (emulator is set to the US), the setup step itself on the TV (only reachable by resetting the app), Arabic layout.
- Midnight recheck (00:05 UTC 2026-12-07): basketball 88 games and baseball 11 games, so their refusals were the daily allowance; American football refused per minute, still unknown.

## Milestone 8 · Search & My list (2026-12-07)

**Search (03-05)**
- On-screen keyboard (6 × 6, Space / Delete / Clear), voice, recent searches, and results for channels, *On TV now & later*, movies & series and Stremio addons (one status chip per addon: searching, N results, didn't answer).
- Matching: every word typed must start a word of the name. Case, accents and Arabic letter variants are folded (core `SearchIndex`, unit-tested). Ranking: whole name, then names starting with the query, then the rest.
- Voice: the system `SpeechRecognizer` in the app's language. The microphone permission is asked at first use. Only error codes are logged, never what was said.
- Remote: OK types or opens, Back deletes while the keyboard has focus, Blue = Space, mic = Voice, CH + / CH − jump to results / back to the keyboard. Each is also in Hold OK.
- OK on a show that is on now plays its channel; on a later show it sets or removes a reminder.
- **Deviation:** results come from SQL over Room (a `searchKey` column on channels, VOD and programmes, Room 8 → 9) instead of an in-memory index, to keep memory down on 1–2 GB boxes.

**My list (03-06)**
- Tabs: Continue watching, Watchlist (titles and programmes saved from Catch-up), Favorite channels, Reminders, History. ◀ ▶ on the tab row or L1 / R1 switch tabs. Blue removes the focused item. Yellow clears the tab after a confirmation. Both are in Hold OK.
- Favorite channels: named lists ("+ New list", Hold OK › Add to / Remove from a list, Hold OK on a list chip › Delete list). Reorder with Hold OK › Move, then the D-pad, then OK or Back to drop. **Live TV's Favorites group now follows this order.**
- History: live channels, VOD and Stremio (with % watched or "finished") and catch-up, newest first. OK opens each again.
- Clear all on Continue watching keeps finished titles as watched. Clear all on History also clears Continue watching, the last channel and Most watched.
- Deleting a profile also deletes its lists, watchlist, history and recent searches.

**Watch Next (TV home)**
- `WatchNextPublisher` mirrors the active profile's Continue watching (at most 10) into the TV home's Watch Next row.
- It uses the platform `TvContract` (Android 8+), so no new library. **New permission:** `com.android.providers.tv.permission.WRITE_EPG_DATA` (normal level), not in the CLAUDE.md list, because the provider refuses writes without it.
- A row opens the app and plays the title once its profile is picked (after Who's watching and the PIN, if any). Picking another profile drops it.
- A PIN-protected profile publishes nothing and clears the row, since everyone at the TV sees it. Artwork whose address carries credentials is never handed to the launcher.
- Fire TV has no such row; the calls fail quietly there.

**Deviations from the design (please confirm)**
- Back on Search deletes a letter while the keyboard has focus (the design's hint bar). This differs from "Back always goes back"; with nothing typed, or from the results, Back leaves.
- Search starts on the "a" key; the screenshot draws the ring on "n".
- The keyboard is Latin only. Should Arabic get its own layout? Voice and the system keyboard already handle Arabic.
- "Synced with Stremio · per profile" reads "Per profile": nothing syncs with a Stremio account's library yet.
- Watchlist has no NEW EP badge, because new episodes aren't tracked yet.
- Every reminder shows "Notify only": "Switch automatically" belongs to Match day (M9).
- The design says "Hold OK to pick up a channel"; Hold OK already opens the options menu, so it's Hold OK › Move.

**Checked on the emulator (English)**
- Search: layout, "bein" across channels, guide shows, Xtream and Cinemeta titles; Back, CH +, recent searches, and focus returning to a result.
- My list: every tab and its empty state, the Move flow and its saved order, and the Favorites order in Live TV.
- Watch Next: publishing ("2 rows" written).

**Not checked**
- Arabic layout of Search and My list.
- Voice on a real remote.
- The New list dialog on the TV.
- Opening a Watch Next row: this emulator's Google TV home shows no Continue watching row without a Google account, and the intent was not sent by hand.
- What Google TV vs Android TV launchers show (VERIFY).

**ANR after picking a profile (fixed 2026-12-07)**
- Symptom: no answer to a key for 5 s right after a profile was picked on Who's watching, worst while the launch sync ran. The earlier "emulator stalls" this week were this ANR.
- Cause: picking a profile makes Home (still under the start screen) rebuild. Its `load()` ran on the main thread. Room queries left it, but the CPU work didn't: `GameChannelRanker` ranked every game of the day against up to ~1,200 sports channels and re-normalised every channel name with regexes once per game. That took 1.4 s in one block on an idle emulator, and the sync's CPU and GC load stretched it past 5 s.
- Fix: Home's load runs on `Dispatchers.Default`, and `GameChannelRanker.prepare()` works out each channel's search keys once for all games (unit-tested against the old path).
- Found with a temporary debug watchdog that logged the main thread's stack when it stalled (/data/anr can't be read on this image). It was removed afterwards. Before: up to 2.5 s stalls in `NameNormalizer.searchKey` and `HomeViewModel.games`. After: none in app code. 5 launches and picks in a row on emulator-5554 gave no ANR and no slow key.
- Still there: 1–2 s of first-composition work at cold start in debug builds, before Who's watching appears. That isn't an ANR, but it's worth checking in a release build.

**Football leagues recheck (2026-12-07)**
- `TeamDirectory.REGIONS` league ids were checked against real fixtures. 14 confirmed: 307, 301, 305, 200, 39, 140, 78, 135, 61, 88, 94, 203, 253, 128.
- 144 (Belgium) and 71 (Brazil) are very likely, but had no games on the days checked.
- 233 (Egypt): no evidence yet.
- A league list (`/teams?league=307&season=2025`) answered with 18 Saudi clubs using the 2024 season, so the proxy's season fallback works.

## Milestone 9 · Sports — plan (2026-12-07)
Sources: the owner's sports doc ("6 systems", five phases) and the design canvas: section 10 (10.1–10.8, new) and step 1.6 *What gets you excited?* (`ObFollow`, replaces `ObSports` / `01-06`). Their `.dc.html` files are now in `design/source/`; there are no screenshots for them yet (they can't be rendered here), so the source files are the reference.

Section 10 is read as the next step of the profile-driven Home above, not a new Home: the Sports chapter becomes one row per followed sport, and a big night takes over the hero.

| Phase (doc) | Ships | Screens | Status |
|---|---|---|---|
| 1 · Core | Live TV, guide, VOD, sources | M1–M8 | done |
| 2 · My sports | Follows setup (leagues, teams, fighters, events; per-follow mode All / Big games only / My teams only), one Football row with filters, **importance score**, Match night hero, automatic game ↔ channel matching with "remember my correction" | 1.6, 10.1 (football slide), 04-04 Sports | in progress |
| 3 · Big nights | Fight night hero, hero slides (◀ ▶), clash warning → Multiview, **spoiler shield**, Edit Home (rows and hero rules) | 10.2, 10.3, 10.5, 10.8, 04-05 Match day | |
| 4 · In-game | Goal takeover, live match strip, goal alert toast, Match centre | 10.6, 10.7, 05-05 | |
| 5 · Festival | Olympics / World Cup takeover, remote-config skins | 10.4 | |

Core pieces (unit-tested, no Android):
- `EventImportance`: your team or fighter +100, followed league +60, derby / final / title fight / knockout +40, close in the table +30, live or within 3 h +20; a pinned team always wins. Highest = hero, next two = extra slides. Clash (two followed games starting together) and conditional rows ("only when your fighters fight") come from the same function.
- `EventSkin`: Match night, Fight night, Race weekend, Festival, chosen from the data; mood night / standard / final gold.
- `SpoilerShield`: hides the score of a followed game that started while you weren't watching it; ends when you watch it or after 3 days.
- Channel corrections: the viewer's pick for a game is remembered per competition and team (sharing between users needs a server: later).

Provider: the doc lists Sportradar, API-Sports or TheSportsDB behind a small Shasha server; that is the API-Sports proxy already built, polling every 30–60 s for live games. MMA and Olympics data are not on the current plan: their rows use the fake feed until a source is picked.

**Done so far (2026-12-07)**
- Core `EventImportance`, `EventSkin` / `EventMood`, `SpoilerShield`, `Follows` with `FollowMode` (`core/sports/Tonight.kt`), and `Game.tags` (derby, final, title fight, knockout) and `Game.tableGap`. 9 tests on the 10.1 / 10.3 Saturday (Clásico and PSG at 21:00, a fight at 03:00): points add up, league modes, hero and slides, clash, pinned team, no hero without follows, moods and skins, conditional rows, spoiler shield. 235 core tests pass.
- Home's game hero now uses the score: it turns through the top slides (a clash shows both games) instead of "followed and within 30 min". Follows are still teams only, so league points and tags apply once 1.6 and the provider's round names feed them.
- Both flavors build; lint has 6 old UnusedResources warnings (two unused search strings removed).
- Not checked on the TV: the ANR session was using the same emulator and reinstalled its own build, so the new hero order is only covered by the unit tests.

**1.6 What gets you excited? (2026-12-07)**
- Setup step 5 now follows the `ObFollow` design: search, sport tabs with counts (Football, MMA, Basketball, Special events), groups of follow tiles (leagues or tournaments as initials on a colour, teams with crests), *Your mix* chips and a *Your Home will look like* preview, Skip / Back / Continue · N follows. It replaces 01-06 *Teams to follow*.
- Hold OK on a league: All games / Big games only / My teams only (✓ on the current one; picking one follows the league), Goal alerts on/off, Follow / Unfollow. On a team: Goal alerts, Follow / Unfollow.
- Core `FollowCatalog` (5 tests): 12 football leagues (the viewer's own league first), NBA and EuroLeague, and 4 tournaments (World Cup, Asian Cup, Euros, AFCON), with ids as they appear in games (`af:39`); local search for leagues; main-sport order; the provider's round name gives big-game tags (Final, knockout rounds). Qatar (305) and UAE (301) added to the football feed's league list, otherwise their upcoming games never reached a follower. 240 core tests pass.
- Room v10 (`MIGRATION_9_10`): `followed_competitions` (mode, alerts) and `alerts` / `pinned` on `followed_teams`. The upgrade was run on the emulator's existing data without loss.
- Edit profile › *Sports you follow* (was *Teams you follow*) uses the same lists and panel.
- Home reads league follows and their modes into the importance score; a game counts as followed through a team or a league.
- Fixed for every screen: an item's Hold OK menu kept the options it had when focus arrived, so following a league and holding OK still offered "Follow". The Sports you follow screen also kept focus from reaching the menu, and focus now returns to the tile when the menu closes.
- Deviations: MMA tab shows "Fighters and fight cards arrive with MMA scores, which aren't connected yet" (no MMA source on the proxy; adding one is a proxy change that needs your go-ahead). Olympics is not offered: the provider only has the football tournament. The preview row for tournaments reads "Tournaments" instead of "Olympics & events". No "Hold mic to say it" (this field has no voice search yet). Up to 12 leagues and 12 teams per tab (the design shows 8; the rest scroll). The header says "change it any time in Settings › My sports" as designed; until Settings (M13) it's Edit profile › Sports you follow. The old step's global goal-alert and Match day switches are no longer asked; their settings keep the defaults.
- Checked on the TV through Edit profile: tabs and badge, follow and unfollow, Hold OK modes and the ✓, alerts line, saved and reloaded ("La Liga +2").
- Not checked: the setup step itself (reaching it needs the app's data cleared), Arabic layout, the Home hero with league follows on the TV (unit tests only).
- Merge note: the ANR session's uncommitted work changes `HomeViewModel.kt` and `Sports.kt` too.

**10.1 Match night hero (2026-12-07)**
- When Sports leads Home and a followed game hasn't started, the hero is the Match night layout of `HomeTonight.dc.html`: slide tabs at the top (kicker, title, a line that fills over one carousel turn), "◀ ▶ on the hero to switch" beside the clock, a kicker saying why the game is yours (*Tonight for you · Both your teams / You follow Real Madrid / You follow La Liga / Big game*), league and matchday, the title, kick-off with "in 14 min" and the venue, fact chips, *Watch on <best channel>*, *N more channels* (opens the game panel), and the two crests facing each other with a countdown in the last hour. Backdrop: the placeholder stadium darkened under a night-blue fade with stars, two floodlight beams and a glow (gold for a final).
- Live and finished games keep the score hero (timeline, Match centre); they get the slide tabs too.
- Slides come from the importance score; a clash is one slide (blue tab, *Clash · two of your teams at 21:00*) with a *Watch <other game>* button.
- Remote: Up from the buttons reaches the tabs, ◀ ▶ there switches the slide (the carousel stops while the tabs have focus), Down returns to the buttons, ▶ on the last button goes to the next slide. A slide change keeps focus on the hero's buttons.
- Core: `EventImportance.reason` (`HeroReason`), `Game.round` from the provider, `FollowCatalog.matchday` ("Regular Season - 17" → 17). 2 more tests; 242 core tests pass.
- Deviations: the title is "Home vs Away" (smaller on two lines for long names): the provider has no match names like "El Clásico". No form (W W D W W), head-to-head or "1st vs 2nd": the feed doesn't give them; *N pts apart*, *Derby / Final / Knockout* and *Line-ups out* are shown when known. *Multiview with PSG* is *Watch PSG vs Marseille* until Multiview (M11). The Fight night (10.2) and Olympics (10.4) slides are phases 3 and 5: a fight that hasn't started uses the Match night layout on its sport scene for now. The *X Remind me* and *Menu Edit Home* hints wait for the game reminder and Edit Home (10.5).
- Checked on the TV with a test copy of a real La Liga game moved to 14 minutes from now (not committed; the real feed had only finished games at 03:30): layout, crests, countdown, tabs with ◀ ▶, Down, ▶ past the last button, focus kept.
- Not checked: Arabic, a clash slide on the TV (unit tests only), Watch from the hero (same call as the game cards).

- Fixes after review (2026-12-07): the hero's buttons sit at the same height on every slide (264 dp; Match night keeps a fixed room for the title and the chips line, the score hero lines its details up above the buttons), and the game hero is one height for every slide so the rows below don't move. Game cards: the scores now end at the card's edge, one under the other, with even-width digits (they used to sit right after each team name). Checked on the TV with a scheduled, a two-line and a live test slide (test copies not committed).

- Owner's change (2026-12-07): Home's hero holds the screen down to the first row; the second row starts below the screen's edge (the boards showed part of a second row). Game hero 384 dp with its content 40 dp lower, title hero 372 dp with its content 26 dp lower. Focus that starts in the top 70 % of the screen no longer scrolls the page (was 50 %), so arriving on the lower hero buttons keeps the tabs in view. Checked on the TV: title hero and game hero, first row only, page not scrolled on arrival. Not checked: Down to the first row and back on the game hero (the app froze with the known ANR after a profile pick, twice; the ANR fix is on its own branch, not merged here).

- ANR fix merged (2026-12-07, owner's go-ahead): `claude/wizardly-hamilton-82436d` (Home's load off the main thread, channel keys prepared once for all games). After the merge, three profile picks in a row on the emulator with no freeze (before it, two of three froze), and Down from the game hero to the first row and back Up works with the taller hero. 243 core tests pass.

**10.1 Football row with filters (2026-12-07)**
- Home's Sports chapter is now one row per sport the profile follows (main sport always; the others only while one of their followed games is on), instead of one mixed *Your games* row. Without follows: one row for the sport with the most games today.
- Header: sport icon and name, then chips: All, Live (when something is live), My teams (when a game of yours is in the row), then up to 5 leagues with games in the row, followed leagues first. OK picks a chip; the cards follow it.
- Cards as designed (268 px): the league's colour down the edge, league name and status on top (LIVE 67′ in orange, kick-off time, "Sun 18:30" for another day, FT), both teams with their scores in one column, the channel showing it. OK opens the game panel. View all leads to Sports.
- Core: `RowFilter` / `RowFilters` (the chips and what each shows), `FollowCatalog.sportOfId`, a light `accent` colour per league (the design's six, chosen for the rest). 2 more tests; 245 core tests pass.
- Deviations: crests instead of the design's colour dots (the feed has them, and crests are allowed). The old 200 dp game card and its strings are removed. The MMA row of the design waits for an MMA source.
- Fixed in passing: the hint bar offered "Add to My list" on rows where nothing had been focused yet (the chips).
- Checked on the TV with test copies of real La Liga games (not committed): the row under the hero with nothing of the next row showing, chips, OK on La Liga, Down to the cards, the channel line. Not checked: Arabic, the My teams chip (this profile follows leagues only), a second sport's row, the hint fix and the day name after the last edits (build and lint only).

### Sports screen (6.1)
The owner picked the canvas board **6.1 Sports** (`Sports.dc.html` on the design canvas) over the repo's `04-04` (2026-12-07). The link they sent pointed at a canvas page id the canvas no longer has; 6.1 is its only Sports board.
- **Screen** (`ui/screens/sports/`): title, tabs (For you, then followed sports, then other sports with games today, 5 at most) and a day picker (Yesterday, Today, Tomorrow, two more days) on one line. *Live now for you*: up to three live cards (league, LIVE clock, crests and scores, best channel with "+N more", why it's yours). The picked day's games by league with the matchday ("LA LIGA · Matchday 17"); your team's rows get a gold edge and a YOUR TEAM tag. Yours: followed teams (pinned first, 6 at most) with their live, next (today or tomorrow) or last game.
- **Remote**: first focus on the first live card (as on the board), else the first game, else the tabs. OK on a live card plays its best channel (the panel when no channel is found); OK on a row or a team opens the 04-04 game panel from Home; Back closes it and focus returns to what opened it. Mic / Yellow = Search; Hold OK = My sports (Edit profile), Search. Back from the player returns to Sports.
- **Core**: `SportsBoard` (tabs, tab filter, live cards, league groups, a team's game) with tests. `SportsFeed.day(date, zone, sports)`: today is the list Home already keeps; another day is asked from the proxy only when picked (`date=` was already allowed, no proxy change), kept for the feed's day TTL when ahead and for good once past, six days at most. Football and the other API-Sports feeds both do it. Tests for the per-day cache.
- **Shared**: Home's game ↔ channel matching moved into `data/GameChannels` (same code), used by Home and Sports. `GamePanel` takes no "All sports" button on Sports (it closes the panel instead).
- **Left out until their screens exist**: This week (6.2), the Fight night, Tables and Highlights cards (6.7, 6.5, 6.13). MMA and The Games tabs come with a source for them. The live cards' momentum bar needs a statistics request per game: left out.
- **Deviations**: the backdrop is the Match night scene from Home (the board's stadium night). Row actions say what OK does (Watch / Details) instead of the board's Remind / Preview / Highlights: game reminders and highlights don't exist yet. With nothing live the day list moves up under the "Nothing live" line instead of leaving the cards' space empty. Content starts at 76 dp (152 px on the board) rather than the shell's 88 dp.
- **Requests**: picking another day costs the proxy one or two provider requests per sport the first time any TV asks (cached for everyone for DAY_TTL). For you on another day asks only the followed sports.
- Checked on the TV with test copies of two real La Liga games set live (not committed): live cards, rows, Matchday line, OK → panel → Back to the row, Right to Yours, Up to the tabs, Tomorrow (real fixtures from the proxy, your team's game first with its tag), the Football tab. Not checked: Arabic, a kids profile, a profile without follows, the long-press menu.

### Match day (6.14)
Canvas board **6.14 Match day** (`MatchDay.dc.html`, same as the repo's `04-05`), opened from a new **Match day on / off** pill in the Sports header.
- **Screen** (`ui/screens/matchday/`): kicker, *Never miss a goal*, the Auto-switch toggle (first focus, as on the board), followed games in priority order (number, home colour, score, league · matchday · best channel, clock, a Watching / Alerts / Starts / Score only tag; 5 shown, "+N more"), *Switch when* chips, the two fixed rules, and on the right *Now watching* and *What happened* (last 5). OK on a game plays its best channel and keeps its score on screen; a game with no channel says so under the list. Hold OK on a game: Move up, Move down, Not today (Blue). Yellow = Auto-switch on/off (also in Hold OK).
- **Core** (`sports/MatchDay.kt`, tested): `MatchDayRules` finds moments between two refreshes (kick-off, new goals, penalty goals, red cards, the start of a close finish: from the 85th minute, one goal or less apart, once), decides each one (switch / it's the game on screen / alert only / nothing followed on screen / staying for a close finish / too soon / too late) with at most one switch per refresh and per 90 s, and orders the games (the viewer's order, then importance, then kick-off). API-Football's "Penalty" goal detail is now read (`GameEvent.penalty`).
- **Engine** (`playback/MatchDayEngine`): while the Match day screen or the player (full screen) is shown it refreshes the followed games every 30 s. A switch plays the other game's best channel, then goes back after 40 s unless the viewer changed channel. The player shows a banner top-centre: the moment, then *Match day · back to Home – Away in N s*, then *Back to …*; alerts show for 8 s. Settings: `matchDayAutoSwitch` (off by default, as the toggle's first state) and the trigger set in DataStore.
- **Deviations**: *Big chance* is left out (no provider reports it). *Penalty* fires on penalty goals only (missed penalties and penalties awarded aren't reported as events). *Unfollow* is *Not today*: the game leaves the list and doesn't switch until the day changes (follows are edited in My sports). The viewer's order lasts for the day, in memory. *Now watching* is a card over the stadium picture, not live video (the mini player comes with picture-in-picture, M11). Auto-switch happens only while a followed game plays full screen: from anywhere else it alerts, since there is nothing to come back to.
- **Data delay — important**: the proxy keeps live games for `LIVE_TTL` = 900 s on the provider's free plan, so a goal can reach the TV up to ~15 minutes late. Match day only switches to moments the feed brings within 5 minutes of the game clock; later ones are logged as *Too late to switch* banners. With the free plan most goals will be too late. To make auto-switch useful, the proxy needs a paid plan and `LIVE_TTL` lowered to 60 (as `wrangler.toml` says) — a proxy deploy, not done.
- Checked on the TV with a temporary patch (three fake live games on real channels, not committed): screen, toggle, Watch this game, a goal while not watching (alert only), a red card while watching → switch to the other channel with the countdown banner, back after 40 s, the log ("Switched to … for 40 s, then back"). On the emulator the goldfish H.264 decoder leaves the larger previous frame visible behind a smaller stream after the change of channel; the switch uses the same play call as zapping, so this is the emulator's decoder. Not checked: Arabic, the long-press menu, Not today, reordering, a kids profile.

### This week (6.2)
Canvas board **6.2 Your week in sport** (`SportsWeek.dc.html`), opened from a new **This week** pill in the Sports header (where the board's Sports screen has its *This week* button).
- **Screen** (`ui/screens/sportsweek/`): ‹ Sports, the kicker with the dates (today to six days on), "N events · N clashes", the legend, seven day columns (today underlined in blue) of the games the profile follows: time (LIVE / FT with the score once started), "Home vs Away", league and "big game"; gold edge for your teams, purple for followed leagues, an orange ring and CLASH tag on clashing games. "Nothing you follow" on empty days. The first clash ahead is spelled out at the bottom ("CLASH ON WEDNESDAY · A vs B and C vs D both start at 21:00").
- **Remote**: first focus on the week's first game (then back to the game that was opened). OK opens the 04-04 game panel (Watch on…), Back closes it. Blue / Hold OK › **Remind me**: a reminder on the game's best channel at kick-off, the same in-app reminder the guide sets (shows a minute before, Watch plays the channel); "Reminder set" on the card. A game with no channel yet says so. Each day scrolls on its own when it has more games than fit.
- **Core**: `SportsWeek` (days, your-team / league marking, clashes = your teams' games starting within 30 min, as Home's Clash slide) with tests. `SportsFeed.covers(date)`: the feed learns the plan's window from the proxy's refusal and stops asking outside it (test). Per-day cache raised to 8 days.
- **The free sports plan only shows yesterday to tomorrow.** Asked for Wednesday, the provider answers "Free plans do not have access to this date". So on the current plan only today and tomorrow fill; the other days say "Not in your sports plan yet". A paid plan fills the whole week with no app change.
- **Requests**: the provider also allows only a few requests a minute on the free plan. The days are asked one after another (not all at once) and the board fills as they come; a day that couldn't be asked is retried a minute later, up to 4 rounds. Days already fetched come from the feed's cache (shared with the Sports day picker).
- **Deviations**: the board's *Plan Multiview* button is left out (Multiview is M11); the clash bar is information only. *Add to calendar* (Menu) is left out: there is no calendar on a TV. Fighters and Events in the legend are left out (no fight or event follows yet). The week starts today, not on Monday (the board's first column is today). The plan window is learnt each time the app starts, so right after a start, days the provider hasn't refused yet read "Nothing you follow" until it does.
- Checked on the TV with the real proxy: the board, first focus, OK → panel → Back to the card, Blue on and off with its message, tomorrow fetched (15 games, none followed), Wednesday onwards marked as not in the plan. Not checked: Arabic, a clash (none this week in the free window), a kids profile, a profile with no follows.

### League page
Canvas board **League page** (`LeaguePage.dc.html`). It opens from a football league's header in the Sports day list ("LA LIGA Matchday 15 ›"). That header can now take focus and spans the list's width, so ▲▼ stop on it between games. Back returns to the same header.
- **Screen** (`ui/screens/league/`):
  - Top: ‹ Sports, the league tile (initials on its colour), the name, and "Spain · 2026/27 · Matchday 17 of 38".
  - Follow pill: "Follow" when the league isn't followed. When it is, "Following · all games / big games only / my teams only". OK cycles the mode; Hold OK sets a mode directly or **Stop following**. The matchday list follows the mode, as on the board.
  - Table: #, team with crest, P W D L GD PTS, and the last five results as squares. The rank colour shows the zone; your teams get a gold row and a YOURS tag. The zone legend and "Showing 1–16 of 20 · ▼ for more" sit underneath. Grouped tables (cups) get a heading per group.
  - Right side: MATCHDAY n with "◀ 16 · 18 ▶" and the round's games (time / LIVE in orange / FT with the score, best channel; gold for big games and your teams), then TOP SCORERS (4).
- **Remote**:
  - First focus is the table's first row (as drawn); with no table, the first game.
  - OK on a game, or on a team's row (that team's game this matchday), opens the 04-04 game panel. Back returns to what opened it. A team without a game says so under the table.
  - **CH ±** changes the matchday; Hold OK has Previous / Next matchday.
- **Data**:
  - Core: `LeagueFeed` / `ApiFootballLeague` (table, rounds, current round, a round's games, scorers), cached in memory.
  - A season the plan doesn't have comes back as **Not in plan**, with the seasons it does have, and isn't asked again for a day.
  - `Seasons` picks the season under way: July start, or the calendar year for MLS, Brazil, Argentina, Japan, Korea, China and the Nordic leagues (VERIFY those ids).
  - `Game.season` comes from the fixtures.
  - Questions go one at a time and are retried a minute later (the free plan allows a few a minute). After a refusal for the season, nothing more is asked.
  - Live games on the page are asked again every 90 s.
  - Debug builds without a proxy use `FakeLeagueFeed`, an invented 20-club league.
- **Proxy**:
  - New routes `/standings`, `/fixtures/rounds`, `/fixtures?league=&season=&round=`, `/players/topscorers`, football only, with validated parameters.
  - Cache: a day for tables, scorers and the current round; longer for the round list; 2 min while a round has a live game.
  - Tests: 29 pass.
  - **Deployed** (2026-12-07). Checked on the TV: on the free plan, La Liga 2026/27 says the table, matchdays and scorers aren't in the plan ("it has seasons 2022 to 2024") and lists the games from yesterday to tomorrow. The CH ± hint only shows when there are matchdays to step through.
- **The free sports plan has no current season** ("try from 2022 to 2024"). Once the proxy is deployed, on the free plan, the page says the table, matchdays and scorers aren't in the plan yet (with the seasons it has) and lists the league's games from yesterday to tomorrow. A paid plan shows the real table with no app change. The page never shows an older season in place of the current one.
- **Deviations**:
  - Rows go to the game this matchday, not to a Team page (not built yet).
  - Zone colours for the Conference League (green) and promotion (lilac) aren't on the board.
  - The board's "Sample data" footnote is left out.
- **Checked on the TV**:
  - With the real feed: the entry from Sports, the header, the follow pill (cycle, Hold OK menu, the list filtering), a game panel and back, the "couldn't get" state (proxy not deployed), and Back to the header.
  - With the sample league (a temporary build): the table, zones, form, YOURS, matchday games with LIVE, scorers, CH ± to matchday 18 and back, and OK on a row opening its game.
  - Not checked: Arabic / RTL, TalkBack, a kids profile, the real table (needs the deploy and a paid plan).

### Team page
Canvas board **Team page** (`TeamPage.dc.html`).
- **Ways in**:
  - The tiles under **Yours** on Sports. OK now opens the Team page, as on the board; Hold OK › *Open the game* opens the game panel as before.
  - The **League page** table rows. They now open the Team page instead of the team's game.
  - Back returns to the tile or row.
- **Screen** (`ui/screens/team/`):
  - Background: the team's colour washed into the dark, its crest large and faint top right, a stripe along the top.
  - Header: the crest, "YOUR TEAM · PINNED", the name, and "league · 1st · 41 pts · ground". The position and points come from the league table; the ground is where the team plays its home games.
  - **Following** pill: OK cycles goal alerts → full time only → no alerts; "Follow" when the team isn't followed. Hold OK sets an alert level directly, **Pin to Home** / Unpin, or Stop following.
  - **Alert settings** opens Edit profile.
  - The **next game** card (first focus): LIVE with the score, or "NEXT · TONIGHT 21:00 · IN 14 MIN", "vs / at opponent", the tag (derby, final…) and the best channel. OK opens the game panel; Blue / Hold OK › **Remind me**.
  - **Coming up**: the next four, each with its competition in its colour. OK opens the game; Blue reminds.
  - **Recent results**: five cards, W/D/L and the score from the team's side.
  - Four tiles:
    - FORM, with "Unbeaten in 9", "Won the last 4" and similar.
    - TOP SCORER, from the league's top scorers.
    - GOALS, scored · conceded.
    - **YOU WATCHED**, this team's games the profile played this season.
- **Data**:
  - Core: `LeagueFeed.teamGames` (one question: `/fixtures?team=&season=`, the whole season in every competition) and `TeamSeason.summarize`, which gives next, coming up, results, form, streak, goals, the regular-season league and the home ground (tests).
  - The day lists from yesterday to tomorrow are merged in, as they are fresher for today's games.
  - Table and scorers come from the League page's questions.
  - Live or near kick-off, the page refreshes every 90 s.
  - Debug builds without a proxy: `FakeLeagueFeed.teamGames`, a sample season.
- **Database 10 → 11**:
  - `followed_teams.alertLevel` (GOALS / FULL_TIME / OFF); `alerts` stays in step.
  - New `watched_games` table, filled when a channel is played from a game (`GameWatch.follow`).
  - Saving follows (Edit profile, onboarding) now keeps each team's pin and alert level. Before, a save would have dropped a pin, although nothing set pins until now.
- **Proxy**:
  - New `/fixtures?team=…&season=…` route, football only, those two parameters only. Tests: 30 pass.
  - **Deployed** (2026-12-07). Checked on the TV: for Al-Hilal on the free plan, the page says "This season isn't in your sports plan yet (it has seasons 2022 to 2024)" and Top scorer says the same. The first ask right after the app starts can be turned away by the per-minute limit; the page then says "comes in a minute" and asks again a minute later.
  - **On the free plan** the season is refused ("2022 to 2024"). The page then says so above the results, and only yesterday to tomorrow is known, so there is little form and no table position or scorer. A paid plan fills everything with no app change.
- **Deviations**:
  - *Highlights · 4 min* on the result cards: there is no highlights source, so the card shows the competition instead.
  - The board's Alert settings goes to the profile's sports section; here it opens Edit profile.
  - The tile wash is computed from the team's colour (the board's is drawn for Real Madrid).
  - ▲ from the card and ▶ from Back go to the Following pill, which sits apart from them.
- **Checked on the TV**:
  - With the real feed (Al-Hilal live vs Al Ain): from Yours, the live card, the header, the pill cycle, the Hold OK menu, Pin (kicker → PINNED) and Unpin, alerts set back. Playing the game → YOU WATCHED 1 game. Back returns to the tile.
  - With the sample season (a temporary build): coming up, five results, form, goals.
  - Not checked: Arabic / RTL, TalkBack, a kids profile, Remind me on a coming-up game (none on the free plan), the full page with real data (needs a paid plan).
- **Seen in passing**: while the Team page was open, Match day switched channels. Fixed afterwards, see *Match day only on the Player page* below.

### Score-alert toast (05-04)
Board 05-04 (*Quick zap + score alert*, `QuickZap.dc.html`): the GOAL toast for followed teams.
- **Where**: top centre over any page of the app proper, the player included. Not on Welcome, onboarding, the tour or Who's watching (alerts wait until a profile is in). Hosted in the app root next to the reminder card; the options menu, the exit confirm and a reminder go first.
- **Toast**: GOAL badge, "Home 3 – 1 Away", "71′ · scorer · on 201 channel". A penalty reads "scorer (pen.)". **Switch** (first focus) plays the game's best channel full screen with its score kept on screen; **Dismiss** or Back closes it and focus goes back where it was. It closes by itself after 15 s. Several alerts at once queue (four at most).
- **Who gets alerts** (core `ScoreAlerts`, tests):
  - Each followed team's level from the Team page pill / 1.6: **Goal alerts** = every goal in its games (both sides) and the result at full time; **Full-time result only** = the result; **No alerts** = nothing. In a game of two followed teams, the higher level wins.
  - A followed league with alerts on gives goal alerts for the games its mode keeps (All: every game; Big games only: tagged games; My teams only: nothing beyond the teams).
  - Settings › Goal alerts off, or a kids profile: none.
  - Nothing on first sight, so opening the app doesn't replay goals already scored; a goal taken back is not an alert; a feed without goal events still alerts from the score going up (no scorer then).
  - No alert for the game on the Player page: it already shows that score.
- **Polling** (`ScoreAlertEngine`, app-wide): while the app is on screen, every 30 s while one of the profile's games is live or starts within 15 min, every 5 min otherwise (DATA_SOURCES › sports). It looks again at once when a profile comes in. Leaving the app stops it and forgets the scores.
- **Match day**: its banner leaves out goals that the toast already alerts (that team's goal alerts are on), so the player doesn't show both. Switches, cards, kick-offs and the final minutes still use the banner.
- **Deviations / not on the board**:
  - **Full-time toast**: the same toast with a white outline and FULL TIME badge, "Home 2 – 1 Away", "Home win" / "Draw", Dismiss only.
  - Switch is left out when no channel shows the game; the sub line then says "no channel shows it".
  - The board doesn't give how long the toast stays: 15 s here.
  - The GOAL takeover (10.6) is the in-player counterpart, see below.
- **Checked on the TV** (with a temporary test hook that added goals to the real live Al-Hilal v Al Ain game, then removed): the GOAL toast on Sports with "31′ · Test Scorer · on 7696 Bein Sports 2 English"; Switch → player on that channel with the score bug; no toast for that game while its player is shown; Back → the next goal's toast; Dismiss → focus back on the hero card; the FULL TIME toast with "Draw". A made-up game with no matching channel showed Dismiss only.
  - Not checked: Arabic / RTL, TalkBack, a league follow with alerts, a real goal from the feed, two alerts queued at once.

### Match day only on the Player page (fix)
- **Problem**: leaving the player keeps its channel playing in full-screen mode (for coming back), so Match day still counted the viewer as watching. It kept polling and **switched channels while you browsed** (seen on the Team page: "Switched to Bein Sports 2 English for 40 s, then back" in What happened, with the player not on screen). A later Back from the player then didn't follow the way the viewer came.
- **Fix**: `PlayerController.pageShown`, counted by the Player page as it comes in and leaves. Match day polls for switches and decides them only while it is true; the Match day screen still polls its list and still shows *Now watching* for the playing game. The score toast uses the same signal.
- Inside the player nothing changes: a switch keeps you in the player and goes back after the replay; Back leaves to the page that opened the player.
- **Checked on the TV** (a temporary hook gave Al Sadd a goal every refresh and followed its league, then removed): on the Team page for over a minute, no switch and nothing in What happened; from Match day › Watch, Al-Hilal in the player switched to Al Sadd ("Match day · back to Al-Hilal Saudi FC – Al Ain in 35 s"); Back → Match day, Back → Sports.
- **Not found**: what opened the player in the original sighting (no key was pressed then, and no code path navigates to the player on a switch). It hasn't happened again; with switches now only on the Player page, an off-page switch can no longer be behind it.

### GOAL takeover (10.6)
Board `GoalTakeover.dc.html`. Decided with the owner (2026-12-07): only for **a followed team's goal in the game on the Player page** (goals elsewhere keep the toast); shown **as soon as the feed reports it** (it can be ahead of the stream); **Replay goal through catch-up**, no Other angles; **OK uses the button, arrows stop the countdown, Back or any other key returns**.
- **When**: the score bug's game (`GameWatch`) gets a goal by a followed team whose alerts aren't off, while the Player page shows it live (not a replay). Core `ScoreAlerts.teamGoals` (tests).
- **Screen** (`ui/screens/player/GoalTakeover.kt`, over the player, 3 s):
  - The team's colour from the feed across the left with a lighter stripe and its dark shade fading into the video; dark or light ink by the colour's brightness. The board's white/gold/navy is Real Madrid's; here it comes from the one colour the feed gives.
  - "YOUR TEAM SCORES · 34′", **GOAL!**, the scorer with the crest (team name, "Penalty").
  - The score card with both crests; the scoring side's number in gold.
  - **MEANWHILE**: another followed game on now (from Match day's list), when there is one.
  - **Replay goal** (first focus) only when the channel has catch-up: plays the archive from 30 s before the goal's estimated time (kick-off + minute, + 15 min after the 45th; never later than a minute ago), 3 minutes long (`ScoreAlerts.replayWindow`, tests). Without catch-up there is no button and OK returns.
  - The countdown pill: "Back to the game in 2 s · any key now"; after an arrow, "Any key: back to the game".
- **Motion** (asked for by the owner): the wash sweeps in from the side (420 ms), GOAL! punches in from 135 % with a spring, the card slides in and the scoring number pops, the scorer and the rest rise in, the GOAL watermark drifts; it fades out in 200 ms. Reduce motion: no movement, it shows and hides at once. A second goal while it shows starts it again.
- **Not drawn from data**: the board's "Assist · 9th this season" and "now 5 points clear at the top" (the feed has no assists; season and table need a paid plan). The board's corner label "Goal takeover · 3 s · team colours" is a note, not UI.
- **Fix found on the way**: the player's own key handler saw keys first, so an arrow on the takeover opened the controls; it now leaves keys to the takeover while it shows.
- **Checked on the TV** (temporary hooks: a goal for Al-Hilal on every score refresh, the takeover kept 15 s and the button forced on, then removed): the takeover over Bein Sports 2 English; the entry recorded at 10 fps (wash, punch, card, pop, rise within 0.6 s); an arrow paused it with focus on Replay goal; Back returned to the game in the player; without catch-up no button.
  - Not checked: a real catch-up replay (no channel here has catch-up), Reduce motion on the device, Arabic / RTL, TalkBack, the Meanwhile box (no second followed game was live).

### Live match strip (10.7) and Match centre (05-05)
Boards `MatchStrip.dc.html` (10.7) and `MatchCentre.dc.html` (05-05). Decided with the owner (2026-12-07): **build both**; **▼ opens the strip while the player shows a game's score** (▲ or Back hide it; channels stay on CH± and ▲; without a game ▲▼ zap as before; Hold OK › Match strip / Match centre too); what the feed can't give is **substituted or hidden**.
- **Core** `MatchSheet` (tests): the line from kick-off to now with goals and cards on it, half-time mark, key moments newest first, the table rows around both teams, and `samePlayer` (line-ups say "R. Vargas", events "Rubén Vargas": same surname among the later names and same first letter, accents ignored).
- **Strip** (`ui/screens/player/match/MatchStrip.kt`, over the video): score pill top left (crests, score, clock, LIVE), "number · channel · quality" top right, and the panel with four tabs — focus picks the tab, OK plays / pauses:
  - **Live stats**: *The game so far* (replaces the board's momentum graph: kick-off to now, gold fill, goal dots in team colour, card bars, half-time tick), the feed's stats, *Your other games* (Match day's list without this game).
  - **Line-ups**: both elevens as chips with position and the formation.
  - **Key moments**: goals, cards and subs newest first, kick-off last. With catch-up on the channel each row is focusable and **Jump to it** plays the archive from just before it (`ScoreAlerts.replayWindow`); ▼ from the tabs goes into the rows.
  - **Table**: rows around both teams when the plan has the season, otherwise why ("isn't in your sports plan yet (it has seasons 2022 to 2024)", "comes in a minute", none for cups). Asked once per game.
  - Left out: the board's xG and saves (not in the feed).
  - Hold OK in the strip: Match centre, Multiview (Blue, not built yet), Audio & quality (not built yet), Close strip.
- **Match centre** (`MatchCentre.kt`): a 330 dp panel at the end with crests, names, the score, "67′ · 2nd half" (just "HT" at half-time), Stats / Line-ups / Timeline, and the footer note. The video shrinks to 16:9 in the rest of the screen with "number · channel · quality" and "Video keeps playing · ▶ hide panel · Back to return" under it.
  - Line-ups as lists with number, name and the player's goals / cards in this game; Timeline with the score after each goal, Second half and Kick-off markers, **Watch moment** on goals and cards when the channel has catch-up.
  - Keys: ◀▶ change tab; **▶ past the last tab hides the panel** (◀ in Arabic, the panel mirrors), Back too.
  - Deviations: the board's panel is 310 dp with 20 dp padding; here 330 dp with the content kept inside the 48 dp overscan margin. "Watch moment" is not offered on substitutions.
- Both close when a GOAL takeover starts; both open only over a live game (not a replay); opening one closes Quick zap and the channel list. The score bug hides while the strip shows its own pill. The video keeps one node and is only resized, so the stream isn't restarted.
- **Checked on the TV** (Sevilla 2–1 / 3–1 Malaga, La Liga, on Bein Sports 2 English): ▼ opens the strip; all four tabs with real stats, line-ups, moments and the "not in your plan" table; ▲ and Back hide it, a second Back leaves the player; Hold OK lists Match strip / Match centre (live) and the strip's own options; the Match centre's three tabs, ▶ past Timeline hides it, the video returns to full size; the score refreshed to 3–1 59′ while open.
  - Not checked: Jump to it / Watch moment with a real catch-up channel (none here has catch-up), Arabic / RTL, TalkBack, Reduce motion on the device.
  - Seen once and not reproduced: after a test run with Quick zap left open under the strip, the channel had changed to DAZN 1; opening a match view now closes Quick zap first.

### Multiview (05-06)
Board `Multiview.dc.html`. Decided with the owner (2026-12-08): the tiles start with **the channel playing, then channels showing live followed games, then favourites** (empty tiles say "Add a channel"); **OK plays the tile full screen**, ▼ from the bottom row goes into the control bar, the bar hides after 5 s and any key brings it back, **Back plays the selected tile full screen**, Hold OK has every action; over an Xtream account's stream limit Multiview **warns and lets you continue** ("Use N tiles" keeps only the tiles within the limit).
- **Core** `multiview/Multiview` (tests): the three layouts from the board (2 × 2, 1 + 3, side by side) as screen fractions, which tile each arrow goes to (◀▶ mirrored in Arabic), the bottom row, the first channels, the size cap per tile, and which accounts a set of tiles takes over its limit.
- **`MultiviewController`** (playback, singleton): one ExoPlayer per tile with small buffers, all muted but the selected tile, no audio focus, each capped to a video height that fits its tile (a 2 × 2 tile asks for 540p, a small 1 + 3 tile 360p) so the stream picks a lighter variant. The full-screen player is released first. A failing stream moves on to the channel's next one (12 s start timeout, HLS retry for extension-less links); links never go in the log.
  - **Decoders**: the limit comes from the H.264 hardware decoder's `maxSupportedInstances` (4 when it doesn't say); tiles past it, and any tile whose decoder fails to open (`DECODER_INIT_FAILED`, which also lowers the limit), say "This TV can't play another video at the same time". **VERIFY** on each target device.
  - Tiles hidden by a smaller layout stop (their decoder is freed) and start again when shown; everything stops when the app goes to the background and starts again on return.
- **Screen** (`ui/screens/multiview/`): tiles with the selected one ringed, Audio / Muted chip, the game's score chip (from Match day's live games), "number · channel" with the programme on now; the floating bar (MULTIVIEW, layouts with the board's pictograms, Change channel, Full screen, Hide), "Show controls" when hidden. Change channel opens the channel list (the group you came from, or the channel's own group when that list is just the channel). TalkBack reads "Tile 2 of 4: 6959 KURD MAX, Audio".
- **Ways in**: Multiview in the player's controls and Hold OK menu, and Blue / Hold OK in the match strip. Multiview replaces the player in the back stack, so Back from the full-screen tile leaves as the player did. Home's *Watch both* (10.3) and Sports week's *Plan Multiview* are not wired yet.
- Deviations: chips and the channel line on tiles that touch the screen's edge sit inside the 48 / 27 dp overscan margin (the board puts them 9 dp from the tile edge); the bar sits 27 dp from the bottom (board 18 dp).
- **Checked on the TV emulator**:
  - The limit question with the real NEO4K account (allows 1 stream): "Use 1 tile" gives one tile playing Fox Sports 2 and an empty tile; Back plays it full screen.
  - Four tiles with real players: since the only live source allows one stream, the tiles were pointed at Apple's public bipbop test stream for this check (hook removed). Four decoders ran, the size cap picked the 960 × 540 variant in 2 × 2 and 1920 × 1080 for the big 1 + 3 tile.
  - Keys with tiles not playing (the emulator can't keep up with four decoders: keys arrive seconds late and a late OK turns into Hold OK): ▶ ▼ between tiles, ▼ into the bar, ▶ + OK to 1 + 3, ▲ back to the tiles, ◀ from a small tile to the big one, Hold OK › Change channel and the list, Back to full screen.
  - Seen once and not reproduced: the very first run opened 4 tiles after "Use 1 tiles", putting 4 streams on the account for about two minutes (stopped at once). Twice more with logging the button gave one tile. Most likely cause: Multiview opened twice from the menu with a second, hidden copy starting its own tiles. Opening Multiview is now single-instance, and a Multiview page that goes away late can't close a newer one.
  - Emulator only, **VERIFY** on a device: after a layout change that lowers a tile's size cap, the stream drops to a smaller variant and the emulator's decoder draws the new frames in a corner over the old one (tiles whose cap stays or rises are clean; TextureView showed the same, so it's the decoder, not the surface).
  - Not checked: Arabic / RTL, TalkBack, a real device's decoder limit, a decoder failing to open, the bar's auto-hide while in the bar.

### Sports feed moved to ESPN (2026-12-09)

API-Sports is removed; scores, line-ups, events, tables, scorers, rounds and team search now come from ESPN's unofficial site API through the Shasha sports proxy (format v2, see `DATA_SOURCES.md › Sports scores`).

- **Proxy**: rewritten (`src/espn.js` holds all ESPN knowledge, `src/worker.js` the routes and cache). 13 proxy tests on trimmed real ESPN answers. Deployed 2026-12-09 and checked live (day, game, table, scorers, rounds, team, team search). ESPN's `site.web.api.espn.com` search answers 403 to Cloudflare Workers, so search uses `site.api.espn.com`, which serves the same answer. The old `API_KEY` secret was deleted the same day, so the worker holds no secrets; no `APP_TOKEN` secret is set, so the app header is not checked.
- **Core**: `ShashaSports` (one class for `SportsFeed` and `LeagueFeed`) replaces `ApiFootballFeed`, `ApiSportsGamesFeed`, `CombinedSportsFeed` and `RequestBudget`. Postponed and cancelled games are dropped; finished games show FT. `TeamDirectory` searches through the proxy. Competition ids are ESPN's (`soccer/eng.1`, `basketball/nba`).
- **Channel matching**: a channel the guide confirms for one game is no longer offered for another game within 2 h (`GameChannelRanker.rankAll`); team names also match without "Al", "FC" and the like, and a short first word no longer matches other clubs. The guide is now read for every candidate channel, not only those in sports groups.
- **Saved follows**: on start, `FollowMigration` moves old API-Sports ids to ESPN ids. Competitions map through `FollowCatalog.FROM_API_SPORTS` (dropped leagues are removed); teams are found by name (word match, clear best only). Teams it can't place are removed and named in a toast asking the viewer to pick them again; if the search fails (offline) the row stays for the next start.
- **League page**: rounds are date blocks ("12–14 Dec") instead of matchday numbers.
- Dropped (not on ESPN): UAE, Qatar, Egypt and Morocco leagues, handball, volleyball.
- Checked on the emulator: Home shows ESPN results with their channels. Not checked: Arabic / RTL, TalkBack, the follow-conversion toast (no old follows to convert on this emulator).
- Tests: 260 core, app unit tests, 13 proxy; both flavors build; lint 0 errors.

### Game-to-channel matching ported from Aurora TV (2026-12-09)

The owner's other app, Aurora TV, matched games to channels better; its rules are now in core `GameChannelRanker` (own file) and `GameChannels`.

- **Whole guide**: every guide entry around the day's games that names a team, on any channel wherever it is filed (one SQL pass, `LiveRepository.programmesNaming`), instead of only the guide of sports groups and broadcaster-named channels. Checked on a copy of the emulator's real database: the window held about 21,000 guide entries, the query kept 255 in 0.27 s on the Mac, and 12 of the day's 19 games were confirmed on channels the old shortlist never read (Ziggo, DigiSport, SuperSport, Canal+, Sport TV).
- **Confirmed** (IN_GUIDE): the guide's title *or description* names both teams, starting 45 min before to 60 min after kick-off or on at kick-off; or the channel itself is named after the game ("Arsenal vs Chelsea 20:00").
- **Guesses** (LIKELY) stay the broadcaster-named channels, now ordered: the channel the profile settled on for that competition, then the profile's languages (own, app's, cleanup's kept languages; unlabelled before other languages), then picture quality. `ChannelLanguages` reads prefixes, codes at the end ("… FHD PT"), language words and the script.
- **Remembered picks** (`GamePicks`, DataStore per profile): staying 2 minutes on one of a game's channels makes it first for that game and leads its level for the competition's next games.
- **Team names in other languages** (approved 2026-12-09): the proxy's new `/v2/names` asks Wikidata (free, no key) for each team's labels and aliases in 13 languages (Arabic first), one team at a time because Wikidata throttles bursts, cached a month per team for every TV; a failed lookup isn't cached. The app keeps them for good (`TeamNames`, DataStore), uses the stored ones at once and fetches missing ones in the background for the next refresh. They are searched in guide titles (6 per team; descriptions stay English names only, to keep the query light: about 1 s for 320 words on the Mac against the real 21,000-entry window). An Arabic-only entry such as "الهلال × النصر" now confirms the game. Deployed 2026-12-09 and checked live: five clubs answered with 14 to 30 names each (Arabic, Hebrew, Greek, Russian…) and an unknown team with none; 2.5 s the first time, 0.23 s from the cache.
- Wikidata asks automated clients to name a contact in the User-Agent; the proxy sends a plain `ShashaSportsProxy/2`. **Open question**: add a contact URL or address of the owner's choosing.
- **Rights by guide id** (2026-12-09): a channel's guide id (`beINSports1.qa`, `SkySportsFootball.uk`, `canalplussport.fr`) gives the country its feed is made for. `Rights` (core, `GuideIds.kt`) lists which channel families show each big competition per country, so a *Likely* guess is now beIN MENA or Canal+ France for the Premier League, not beIN France; news, cinema and other-sport channels of a family are left out. Countries the table doesn't cover, and channels without such an id, fall back to the name words as before. Rights-table guesses come before name-word guesses. The id also gives a language when the name doesn't (`…En.qa` → English, `.qa` → Arabic). Checked against the TV's 1,997 real guide ids: 68 channels are Premier League rights holders, 1,037 ruled out. The table is the 2026–27 picture: **VERIFY** each summer (Saudi league rights in MENA especially: no Thmanyah or SSC ids in this provider's guide).
- Home's game cards and sport rows leave finished games out (owner's request, 2026-12-09); results stay on the Sports screen, the League and Team pages.
- Game hero brought back to the board's positions (2026-12-09): kicker at 150 px, buttons at 528 px, the first row's header at 676 px (`GAME_HERO_HEIGHT` 338 dp, no extra shift), so the taller game cards sit fully above the hint bar. The Match night title wraps to two lines instead of cutting the away team ("Arsenal vs Real …"), and a card's channel name uses the whole line.
- **Deviation (owner's request, 2026-12-09):** Home's sport rows use the earlier 200×103 game card (team colours, pill, both teams with scores, progress line, best channel) instead of the 268 px design card, which was too small on a TV. Checked on the emulator: today's Champions League games, no finished ones. The emulator's clock had stuck a day behind after a snapshot boot, which hid every game; a cold boot (`-no-snapshot-load`) fixed it.
- Not ported, waiting on the owner: a channel picker for games with no confirmed channel (not in the design).
- Not checked on screen: driving the emulator by key presses kept landing on the wrong page (twice opening a channel, closed at once). The Sports tab showed "Nothing on this day" for 8 Dec once while the emulator's DNS was broken; not seen again after the fix, but not confirmed either.

**Next**: Audio & quality (05-03), or Home's *Watch both* (10.3) into Multiview.

### Home matches board 3.3 "big Saturday" (2026-12-09)
- The owner asked for an exact match with board 3.3, which reverses two earlier choices: the larger 200×103 cards, and "first row only" (7 Dec).
- Game card: 149×85.5 dp, as on the board.
  - Top line: a square in the league's colour, the league name in capitals, and a status pill ("● LIVE 71'" on orange, or the kick-off time).
  - Team lines: crest, name, ★ for followed teams, score.
  - A 2 dp progress line in the league's colour, with a half-time tick for football.
  - Bottom line: the channel, then Watch (live game with a channel) or Details.
  - Followed games are framed in gold.
- The Live chip lost its dot.
- Second and later sports: a compact strip (`StripGameCard`, 170×41.5 dp) with the sport's name and game count beside it. It follows the sport row 12 dp below. Not yet seen on the emulator, because the test profile follows only football.
- Motion: on each slide, the hero's words fade and rise 4 dp, in time with the backdrop crossfade (nothing moves with reduce motion on). A focused card's league light eases up rather than switching on.
- Layout fixes after the owner's check (2026-12-10):
  - Home no longer scrolls when focus moves to a row that is already fully in view, so the hero and slide tabs stay put on the first row.
  - Rows give the focus ring and its 1.05 zoom 12 dp of room on the start side; the first card's ring was clipped there.
  - Only a sport strip follows a sport row closely; Continue watching and other rows keep the 32 dp gap.
  - Game cards are 8 dp apart, as on the board.
  - Right past a row's last card stays put. Before, focus jumped up to the hero's last button and the page scrolled up and back down.
  - The match panel (Home, Sports, Sports week, team and league pages) now draws over the rail and hint bar, so its scrim dims the whole screen. Before, the rail and the strip beside it stayed bright. Checked open on the emulator.
- One-press reminder (owner's decision, 2026-12-10): OK on a game that hasn't started and has a channel sets a reminder, or clears it. It is the same reminder as Sports week: it shows a minute before kick-off on the best channel. The card then reads "✓ Reminder on" (on the strip it is added to the kicker). The long-press OK menu has Remind/Remove reminder (blue) and Details, so the panel stays one press away. A game with no channel still opens its panel. Not seen on the emulator: the feed had no upcoming game when checked.


### Edit Home, board 3.5 (2026-12-10)
- Opened from Home's long-press OK menu ("Edit Home"; not on Kids profiles). The hint bar shows "Hold OK · Edit Home".
- One row per sport (Football, Basketball, Combat sports) plus Home's own rows, in Home's order. The hero is pinned on top and marked FIXED.
- OK on a row changes when it shows. Sports cycle Always → When something's on → During the event → Hidden. Other rows switch between Always and Hidden. A sport with no follows starts Hidden.
- Hold OK on a row starts moving it; ▲▼ move it, and OK or Back puts it down. Up from the first row goes to Reset and Done.
- The hero column: Switch automatically on big nights, Event intro, Team colours on matchday, Hide scores, and Pinned team (OK steps through your followed teams).
- Stored per profile in `profiles.homeLayout` (Room v12, `MIGRATION_11_12`), encoded by `HomeLayout` in core (tests in `HomeLayoutTest`). Home reads it: row order, Hidden rows, When something's on (only with a game to show), and the big-night switch.
- Stored but not built yet: Event intro (the light sweep), Team colours on matchday, Hide scores (the spoiler shield isn't wired), Pinned team winning a clash (the clash hero comes next). "During the event" shows the row only while one of its games is live; it doesn't yet know about whole events such as a tournament.
- Checked on the emulator: open, change a mode, move a row (Home followed the new order), Reset.


### Clash hero, board 3.3 top half (2026-12-10)
- When two of the profile's teams play at the same time (core `TonightSlide.Clash`), the hero shows the board's clash layout (`ClashHero.kt`) instead of a single match hero:
  - left: the "Clash · two of your teams at 21:00" kicker, "Big <weekday>", what clashes, chips for what else is on tonight (live first), then Watch both in Multiview / Only <team> / Pin <team> and the pin rule;
  - right: the two games as tiles, crests facing each other (the score once a game is on). OK on a tile moves the AUDIO badge there, and Multiview opens with that tile's sound on. Under them: "Kick-off for both in …" and the hint.
- Watch both opens Multiview with just those two channels side by side (`MultiviewRoute.second` / `audio`). A game with no channel opens its panel instead.
- Pin <team> pins the followed team of the leading game (one pin per profile, as in Edit Home); once it is pinned the button reads Unpin.
- Focus fixes for every game hero: Down from any slide tab goes to the hero's main button, and when a slide of another kind replaces the focused button (clash ↔ match night), focus moves to the new main button instead of falling to the rail.
- Debug builds only: `adb shell am start -n app.shasha.tv/.MainActivity --es demo_hero clash` shows sample slides from `DesignData` (a clash, a fight and a live game), because the feed has no clash most days. The sample games have no channels, so nothing can play.
- Checked on the emulator with the sample: layout, focus tab → buttons → tiles, and the slide turning with focus kept. Not checked: OK on a tile (audio badge) and Watch both (it would open streams).
- Deviation: the board names the game ("Only El Clásico"); the app names the followed team ("Only Real Madrid"), because the feed has no nicknames for games.


### Follow UFC fighters and tennis players (2026-12-10)
- The owner couldn't find UFC fighters or tennis players on Sports you follow. Causes: the proxy searched ESPN for teams only (`type=team`), had no tennis leagues, and kept only the first bout of a UFC card; the app's MMA tab still said scores "aren't connected yet" and there was no Tennis tab.
- Proxy (`server/sports-proxy`):
  - search also asks ESPN for people (`type=player`) and keeps UFC fighters and ATP/WTA players; they stand in for teams (`mma/ufc:<id>`, `tennis/atp:<id>`), with their country flag as the crest (no photos). Search answers are cached under a new key so old team-only answers don't hide them;
  - a UFC card is now a game per bout (`mma/ufc:<event>:<bout>`), named "UFC 335 · Main event · Lightweight" for the last bout; bouts last 30 min;
  - ATP and WTA: a game per singles match (`tennis/atp:<tournament>:<match>`), scored in sets, round "Tournament · Round"; doubles are left out;
  - `/v2/game` takes the bout or match id. Tennis match details through ESPN's summary are untested.
  - a UFC card is filed by ESPN under the day it opens (prelims 22:00 UTC) while the main card runs past midnight: each day also asks for the previous day's UFC card and keeps the bouts starting that day (17 ESPN calls a UTC day).
- Deployed 2026-12-10 (version dcbe519b). Checked live: Makhachev, Sinner and Swiatek found by search; UFC 335 listed as 13 bouts with the main event named; ATP Next Gen Finals matches listed.
- App: the MMA tab shows UFC (every card) and your fighters; a new Tennis tab shows ATP, WTA and your players. Both say to search by name, since there is no popular list. `SportKind.TENNIS` maps from the proxy's "tennis".
- Not yet: popular fighters or players without a search, title-fight tags, fighter records for the tale of the tape (3.2).
- Fixed 2026-12-10 (owner: "still nothing" for "Islam"): the Follow screen kept only football and basketball from search answers, so fighters, players, drivers and golfers the proxy found were dropped. It now keeps every sport; the results heading reads "Teams and players" and the empty line names fighters, players, drivers and golfers. Checked on the emulator: "islam" lists Makhachev, Dulatov, Omarov, Reda (UFC) and Orynbasar (ATP).

### Formula 1 and golf (2026-12-10)
- These are a field (a grid, a leaderboard), not two sides, so they are a new kind: `FieldEvent` with `FieldEntry` (position, tie, golf score to par, flag) in core, `SportsFeed.fields(from, to)` (other feeds have none), `SportKind.GOLF` new.
- Proxy: `/v2/day` gains `fields` next to `games` (older apps ignore it). Formula 1 is a field per session of a Grand Prix weekend (practice 1–3, sprint qualifying, sprint, qualifying, race; `racing/f1:<event>:<session>`); golf is one field per tournament over its days (PGA Tour, DP World Tour, LPGA, LIV), its current round, ties sharing a position ("T4"). A day keeps a tournament while it overlaps it. Drivers and golfers have one id across competitions (`racing:<id>`, `golf:<id>`) and are found by name search. 5 more ESPN calls a UTC day (22).
- App: Follow screen tabs Motorsport (Formula 1, your drivers) and Golf (the four tours, your golfers); the tab row scrolls. Golf scenes borrow the cricket ground's grass.
- Sports screen (owner chose a leaderboard card, 2026-12-10, not in the design): each F1 session or golf tournament on the picked day is a card under its championship's header, styled like a game row: time / LIVE / Final, name and stage ("Abu Dhabi Grand Prix · Race", "Round 2"), circuit or course, then the top 3 with position, flag and golf's score to par; OK opens the top 10 (and back to 3). Your drivers and golfers are listed under the top ones with a YOURS tag, and their cards come before the day's games. Before the start: only yours, or "The order shows once it starts". Sport tabs appear for Motorsport and Golf when there is one that day. `SportsBoard.fields` picks and orders them (tested).
- Not yet: F1 and golf on Home, channels for a session (no match against the guide yet), alerts for a followed driver or golfer, the Race weekend hero. Checked on the emulator (2026-12-10): the Golf tab appears for Thu 10 Dec with the PGA Tour Q-School and the Mauritius Open under their tour headers ("Starts", "The order shows once it starts"), focus ring on the card; the Follow screen's seven tabs fit, Motorsport shows Formula 1 and Drivers, Golf the four tours and Golfers. A card with a leaderboard is not yet seen (no tournament had started; the emulator's clock is two days behind). Fixed on the way: the tabs follow the picked day (Golf appears on a day with golf even when today has none); a tab change on another day shows "Loading the day…", not "Nothing on this day"; golf before its start shows "Starts", since ESPN dates tournaments at midnight in the US, not the first tee time.
- Deployed 2026-12-10 (version ed7b5277). Checked live: 10 Dec lists the PGA Q-School and the Mauritius Open (not started: no order yet); 6 Dec lists the Abu Dhabi race (Verstappen, Piastri, Antonelli) and three finished golf events with ties; search finds Scheffler (`golf:9478`). Fixed on the way: a playoff winner showed as tied for 1st, and a golf round showed 0 before the start and 5 in a playoff.

### Athlete profiles and the tale of the tape (2026-12-10)
- Proxy: `/v2/athlete?id=` for a fighter, tennis player, golfer or driver (ESPN's athlete page, kept a day): photo, nickname, country, age, and for fighters record, KO and submission wins, height, weight, reach, stance, division and gym. Tennis players have no photo on ESPN.
- Proxy: UFC bouts carry each fighter's record (`tape`) and the card's city in the venue ("T-Mobile Arena, Las Vegas"). `/v2/game` for a bout adds height, reach and stance. ESPN has no summary for fight cards (it answered 404, so bout details never loaded): a bout now comes from its card's day, found through ESPN's core API.
- Team page for a person: the photo instead of the crest (also large and faint behind), "“Do Bronxs” · Lightweight · Brazil · 37 years old", and a row of facts (record, KO wins, sub wins, height, reach, stance, team).
- Deployed 2026-12-10 (version d3ba3ba5). ESPN's core API answers 403 to the Worker, so a card's date comes from the year's UFC scoreboard (`?dates=<year>`, kept a day). Live: Oliveira vs Lopes (UFC 335) comes with T-Mobile Arena, Las Vegas and both fighters' record, height, reach and stance.
- Seen on the emulator: Islam Makhachev's page shows his photo, "Welterweight · Russia · 35 years old" and 29-1-0, 5 KO, 13 sub, 5'10", 70.5", Southpaw, Eagles MMA.
- Tidied (2026-12-10): a person's page no longer asks for a season, table or scorers (ESPN has no team schedule for a person, so it used to retry for three minutes); the Form/Top scorer/Goals/Watched row is gone, Recent results shows only when there are some, the kicker reads "YOU FOLLOW". Fighters get a belt tile ("UFC Welterweight Title") and, in place of "No game coming up", their last or next fight: "LAST FIGHT · 15 AUG 2026 · UFC 330", "Won vs Ian Machado Garry", "U Dec · Round 5 · UFC Welterweight Title", with the opponent's photo (proxy: ESPN's fighter overview, inside `/v2/athlete` as `fight` and `belts`). The "Yours" tile on Sports shows a followed person's photo (asked once per person; the feed keeps profiles a day).
- Deployed 2026-12-10 (version c79bce0d; profiles cached under a new key `athlete2/` so the day-old ones without the fight don't linger). Seen on the emulator: "LAST FIGHT · 15 AUG 2026 · UFC 330 / Won vs Ian Machado Garry / U Dec · Round 5 · UFC Welterweight Title" with his opponent's photo, and the belt tile. Oliveira's comes as his next fight (UFC 335 vs Diego Lopes).
- Still to do: the alert pill and options say "goal alerts" on fighter pages. The Fight night hero (10.2) uses the tape next.

### Fight night hero, 10.2 (2026-12-10)
- `vod/FightNight.kt`: `FightHero` and `FightScene` from HomeTonight.dc.html (isFight): kicker pill with the fighter you follow, the card line in gold ("UFC 335 · MAIN EVENT · LIGHTWEIGHT", from the feed's `round`), "Oliveira vs Lopes" with surnames, "Main card 03:00 · Main event ≈ 04:30 your time · venue", the tale of the tape (record, height, reach, stance; only the ones known), and Watch on <channel> / Alert me at walkouts / Full card. Right: the fighters facing off with a glowing VS and "OLIVEIRA · CHAMPION" (or their record) under each, over a red glow and the octagon's outline.
- Deviation: the design's silhouettes are replaced by the provider's photos when ESPN has them (owner allowed athlete photos 2026-12-10); the silhouettes stay as the fallback (and in the demo).
- Main card = the card's latest start among its bouts (prelims start earlier); main event ≈ main card + 25 min per other main-card bout. Shown only for the main event. An estimate: ESPN gives every main-card bout the same start.
- "Alert me at walkouts" sets the usual reminder on the bout's channel, at the bout's listed start (the main card's start), not at the estimated walkout; it only shows when the bout has a channel. "Full card" opens Sports. The buttons sit at the same height as on every game slide, a little lower than the design, so they don't move when the carousel turns.
- HomeViewModel asks the bout's details (tape) and both fighters' profiles (photo, belt) once per bout.
- Seen on the emulator with the debug demo (`--es demo_hero fight`): layout, backdrop, ▶ from the last button turns to the next slide.
- Seen with a real bout through a debug switch, `--es demo_bout mma/ufc:600061401:401913649` (any bout id, whatever the day: the emulator's clock is two days behind, so UFC 335 never reaches Home's 18-hour window): "UFC 335 · MAIN EVENT · LIGHTWEIGHT", Oliveira vs Lopes, main card 2:00, main event ≈ 3:40, T-Mobile Arena, the full tape, both photos and "OLIVEIRA · 37-11-0" / "LOPES · 28-8-0". Photos stand side by side with the corner's light behind them (overlapping, one frame covered the other). Not yet checked in Arabic.

### Medal night hero, 10.4 (2026-12-10, sample data)
- Owner's choice: build on sample data behind a feed interface (no source: ESPN has no Olympics feed, and the next Games are in 2028).
- Core `sports/Games.kt` (tested in `GamesTest`): `GamesDay` (name, day, followed country, rank, medals, events), `GamesEvent`, `GamesFeed` with `NoGamesFeed` (what the app is wired to), and `GamesPlan` (the country's next events for the sentence, "Your sports today": the country's events and finals by time then what's live, the live count, the final to watch first).
- App `vod/MedalNight.kt`: `MedalHero` and `GamesScene` from HomeTonight.dc.html (isOly): "THE GAMES · DAY 9 · FOLLOWING QATAR", "Medal night", "Qatar is in the men's high jump final at 19:40, then handball quarter-final at 21:00.", Watch the final / Live now · 6; the medal table line (#31 Qatar 1 1 2) and Your sports today with QATAR / FINAL / LIVE badges; a dawn sky with a warm glow and the four ribbons. Slide tab "THE GAMES · DAY 9 / Medal night" in green. While a GamesFeed has a day, its slide leads Home (and counts as a big night).
- Deviations: no Medal alerts button (nothing to alert on without a source). Watch the final opens Live TV and Live now opens Sports: no events with channels yet. The Games row under the hero (olyRow) and following a country are not built. Only the debug demo shows it: `--es demo_hero olympics`.
- Seen on the emulator (demo). Not checked in Arabic.

## Set up from my phone · Shasha Connect, first part of M12 (2026-12-12)
Replaces the placeholder QR on Welcome (01-01). The phone scans, pairs and then does every setup step; the TV follows along.

**Built**
- Core `qr/QrCode`: QR encoder written for Shasha (owner's choice: no QR library). Byte mode, versions 1–10, levels L/M/Q/H, mask chosen by penalty. 10 tests: the standard's Reed–Solomon example, format/version bit tables, capacities, alignment positions, and every version × level × mask read back by a small decoder in the tests. The Welcome and 01-03 codes on the emulator also decode with macOS's own barcode reader.
- Core `cast/Pairing`: 4-digit code + a 12-character secret in the QR link (`http://<tv-ip>:<port>/pair?code=<secret>`), device token of 32 characters, only its SHA-256 kept; 5 wrong codes → new code; offers expire after 15 min; constant-time compares. Core `cast/PhoneProtocol`: the form the TV sends (`PhoneForm`: fields, actions, status, language, RTL) and the phone's messages (`field`, `action`, `text`, `key`, `hello`), size-limited. 12 tests. 321 core tests pass.
- App `platform/cast/CastServer` (Ktor CIO + WebSockets 3.6.2, on the CLAUDE.md list, added to the catalog): port 8571 or the next free one up to 8590, runs while the app is visible (stops 8 s after the app leaves the screen, so a language change that recreates the activity keeps the phone connected). Serves `assets/web/` (four whitelisted files), `/api/hello`, `/api/pair`, `/ws`. Only requests addressed to an IP literal are served (no DNS rebinding). Logs nothing about requests. `CastDevices` keeps the token hashes. `PhoneLink` passes forms and events between the server and the screens.
- App `ui/components/QrCode` (`QrCode`, `PhoneQrCode`, `phonePairingCode`) on Welcome (01-01), First source (01-03) and Sources (07-01); ready for the Cast hub. The Stremio step's QR stays a placeholder: it is Stremio's own link code (still off).
- Every setup step describes itself to the phone (`ObPhone`, through `ObScaffold`): Language (language, region, clock), Sources (kind, Xtream / playlist fields, Test connection with its result), Stremio (email sign-in), Profiles (names, kids, opens on, PIN, add), Sports (only a note: teams are picked on the TV), Interests (genres, languages, the three toggles), Preferences (8 toggles), Setting up (progress), Done (Start watching, tour). Back, Skip and the primary button do what the TV's do. Welcome shows Get started.
- Secrets are never sent back to the phone: Xtream username and password, playlist and guide links (they often hold a login) and Stremio email/password come back only as "filled".
- A focused `TvTextField` anywhere in the app takes CASTING `text` from the phone. Screens without a form of their own show the phone a remote: arrows, OK, Back, Menu, Play and a "Type on the TV" box. MainActivity sends the phone's keys through the same key handling as the remote's.
- Phone page `assets/web/` (HTML/CSS/JS, no build step, no outside requests): pairing (QR: confirm the code shown; typed address: enter the code), then the TV's form, drawn in the TV's language (English and Arabic, RTL). Styled after 08-03 (colours from tokens.json, device pill, rounded controls). Reconnects by itself; a forgotten phone goes back to pairing.
- Debug only: `shasha.castHost` in `local.properties` makes the QR show another address, and `tools/cast-relay.py` relays the Mac's LAN port to the emulator (after `adb forward tcp:8571 tcp:8571`), so a real phone can reach the emulator.

**Checked on the emulator** (through `adb forward`, phone page in a 390 × 844 browser)
- Welcome shows a real QR and `[code]`; the QR decodes to the pairing link. Pair from the QR link; pair by typing the code; 5 wrong codes give a new code on the TV; a non-IP Host is refused (403); unknown files 404.
- Get started on the phone opened Language on the TV; Arabic picked on the phone switched the TV to Arabic and the phone to Arabic / RTL without losing the connection; back to English; Continue → Sources; typing the server and username on the phone filled the TV's fields as they were typed; Test connection's "Can't reach it" showed on the phone; Skip through Stremio, Profiles, Sports, Interests (Drama toggled from the phone, on the TV too); Back from the phone all the way to Welcome. Made-up test values only; no stream opened; Finish setup not pressed.
- Both flavors build; lint passes.
- **Not checked:** a real phone (needs the relay, see above); the remote form (Sources and other screens after setup); Preferences, Setting up and Done from the phone (Finish setup would have completed setup on the emulator).

**Phone pages, second pass (2026-12-13)**
- Layout: a sticky top bar (Back arrow · the TV · Skip), the step, and a sticky dock with the primary button in thumb reach (Done: Take the tour beside Start watching). Step buttons (Test connection, Sign in, Add a profile) sit under their fields, with the TV's status line right after them (a spinner while it works).
- Progress: one segment per step with "Step n of 9 · name" and "Next: …". Welcome lists the seven steps; Done shows a check.
- Cards: fields can share a titled card (`PhoneField.group`): one card per profile, with stable labels (Name, Opens on), so typing a name no longer rebuilds the page. Choices can carry a description (`PhoneOption.sub`): the source kinds show the TV's descriptions as a radio list. Labels: "How did your provider give you access?" (new string, EN/AR).
- Each text field shows "✓ On the TV" once the TV has it (secrets: once filled). A Paste button on empty non-password fields where the browser allows it (a secure page, so not on the plain-HTTP LAN page yet). Multi-choices are chips with a check. Pairing code shown as digit tiles, still bracketed.
- The remote gained Home (08-03's four keys). Step changes fade in (off with reduced motion); Back flips in Arabic.
- Fix: if the form rebuilt during a step, text typed on the phone was lost; it and the caret are now kept.
- Core: `PhoneForm.stepLabels`, `PhoneField.group`, `PhoneOption.sub`, sent only when set. 1 test.
- Checked in a 390 × 844 browser against a mock TV (all steps, Arabic, pairing, remote); not yet on the emulator.

**Deviations / decisions to confirm**
- No design exists for the phone's setup pages: they follow 08-03's look. Please review.
- The code keeps the design's brackets, “[0978]” (owner's choice).
- No approval on the TV for a new phone (CASTING: "ask with PIN" by default): during first setup there is no PIN yet, and scanning the QR proves the phone sees the screen. Approval arrives with the Cast hub and Settings.
- The TV gives no sign that a phone is connected (not in the design). `PhoneLink.phones` has the count if a design wants it.
- Plain HTTP on the LAN, as CASTING describes: logins typed on the phone cross the home network unencrypted.
- Not done yet: mDNS advertising, the Cast hub, device list and revoke, Send / Now playing / desktop pages, Google Cast, DLNA.

## Decided
- App name: **Shasha** (شاشة) — logo “Channel stack”, files in `assets/brand/`
- `applicationId` placeholder `app.shasha.tv` until confirmed (one place, set up in M2)
- Extra dependencies approved: kxml2 (compileOnly + tests), JUnit 5 (JUnit 6.x line)
- M12 (2026-12-12): Ktor server (CIO, WebSockets) from the CLAUDE.md list; QR codes from our own encoder in core, no QR library; the phone mirrors each setup step's form; the pairing code keeps the design's brackets
- M3 stack added (all on the CLAUDE.md list): Hilt, Room, DataStore, WorkManager, Coil, KSP
- M4: one PIN per profile; Manage profiles = edit mode on Who's watching; Kids row in Edit profile; picking a profile switches to its language
- M5: playlist logos with letter tiles as fallback; preloading only for Xtream with 2+ connections; Kids profiles see only kids groups
- M6: ◀▶ group/day selector in the header / day strip; Blue = Remind only (no recording); Add to My list saved now, listed in M8; core library desugaring (`desugar_jdk_libs`) approved
- M9: league and tournament follows in their own table with a mode (All / Big games only / My teams only); 1.6 replaces 01-06
- M8: search over Room (`searchKey` columns) instead of an in-memory index; Watch Next through the platform TvContract with the `WRITE_EPG_DATA` permission, not `androidx.tvprovider`
- M7: Up next in the last 30 s; trailer in an in-app YouTube embed; Home Live now without scores; Stremio first pages cached; manual addon sync; no Rate episode; Stremio sign-in from Discover, Sources and a Settings stub
- Home news hero: CH ± switches news channel (Left / Right stay for the buttons and the menu)
- Home: chapters follow the profile's interests (asked once, editable), never reordered silently; Continue watching 1st or 2nd; news built from playlist groups and the guide only
- M2: fonts bundled; type scale from 09-01; Compose UI tests not added (focus checked by hand on the emulator)
- Athlete photos (the sports provider's headshots of fighters, players, drivers and golfers) allowed (2026-12-10, owner: "i want to get the profile of the fighter his picture"), a third exception after channel logos and crests
- Team crests from the sports provider allowed (2026-12-04), a second exception to "no copyrighted logos" after iptv-org channel logos
- Sports data (2026-12-04): **API-Football** behind the **Shasha sports proxy** (`server/sports-proxy`, a Cloudflare Worker with no dependencies). The provider key lives only on the proxy as a secret; the app holds none. This replaces the same day's "key built into the app" choice, so "secrets only in encrypted storage" holds again. The app reads the proxy address from `local.properties` (`shasha.sportsProxyUrl`, optional `shasha.sportsAppToken`). New top-level folder `server/`.

## Open questions
- Sources (07-01) phone card says "open the local address shown here", but the design shows no address. Show `http://<ip>:<port>` under the QR?
- Final `applicationId` (suggested `app.shasha.tv`)
- Options menu (Hold OK) has no design — current version described under Milestone 2
- Remaining doc conflicts:
  - `SCREENS.md` says 49 screens + 4 boards; `design/screenshots/` has 47 screens + 5 boards
  - `DATA_SOURCES.md`: `Launcher.LaunchUriAsync` (Windows API) → Android `ACTION_VIEW` intent; "screen 21" → `06-03`
  - `CASTING.md`: mDNS type `_iptvconnect._tcp` — rename to `_shasha._tcp`?
- Home's other states checked against their boards (2026-12-09). Title hero (03-01): kicker, title, meta, buttons, carousel dots and the "Next up" card where the board has them; left as is, with the owner's 7 December choices (title hero 372 dp, first row only). Rows further down (Spotlight, New on your sources, Rated 8+, New series, Top 10, Keep exploring) match. Two fixes:
  - An Arabic title in the hero came out as "الق…": Space Grotesk has no Arabic, and its letter spacing pulled the joined letters apart. Arabic titles now use Noto Sans Arabic without letter spacing, and take a Latin title's height (Noto's line is about twice as tall), so the meta line and buttons stay where they are on the other slides.
  - "Keep exploring" sat under the Top 10 row's big outlined numbers: 32 dp above it (was 20).
  - Live-score hero checked on screen with live games (2026-12-09 evening): timeline, buttons and the first row sit as drawn, the cards clear the hint bar. With four slides the tabs ran under "◀ ▶ on the hero to switch": the tab row now ends before the hint and clock (one header row, as on the board), and each tab shrinks to fit (110 dp at least).
  - Incident while checking: a live channel opened once on the NEO4K account (it failed at once, "Not responding"; the app was stopped). The cause was not found; most likely my OK on the profile picker landed after the screen changed. Later checks ran with the emulator behind a dead HTTP proxy, removed afterwards.
- Stremio TV channels in Live TV (2026-12-09, owner's choice: Live TV rather than a Stremio section). IPTV addons' `tv` / `channel` catalogs were skipped (only movie and series catalogs were read). Now read during the addon sync into Live TV as channels of the addon (core `StremioChannels`, DATA_SOURCES › Stremio TV channels); a channel's links are asked from the addon when it plays. 6 core tests (paging with repeated pages, per-genre catalogs, search catalogs skipped, lookup, failure keeps the old channels); 277 core tests pass.
  - Checked on the emulator with the owner's addon (All IPTV 1.3.6, already in Sources): Refresh source read 5,000 channels in 68 groups into Live TV, and they already show as game channels on Home ("Likely" / "In the guide"). Every catalog gave 100 channels: the addon doesn't page past 100 on this (free) link, so 83 catalogs ≈ 8,300 channels. The 5,000 cap cut the rest: raised to 20,000 (an Xtream list of 16,500 already works). Not re-checked on the TV after the raise (no refresh could be started without driving the UI, see below).
  - iptv-org-style names kept empty brackets ("beIN Sports 1 France ( )"): resolution notes "(576i)", "(270p)", empty brackets and "[Not 24/7]" / "[Geo-blocked]" now go (DisplayNames, 4 fixture rows).
  - **Open, needs a look before more UI testing on the emulator:** cards and channels opened without an OK press three times today. (1) This afternoon a NEO4K channel (failed, "Not responding"). (2) After a launch with `adb shell monkey -p app.shasha.tv … 1`, Home's game "where to watch" panel was open: monkey sends one random input event, likely the cause there; launch with `am start` instead. (3) With no OK sent: Left on the first game card of Home opened its panel, and Back, Up, Left from there opened the player on an All IPTV channel (no playable link, nothing streamed). Not explained yet.
  - Open: new addons in the Stremio account are not picked up by the scheduled refresh; only the sign-in screen lists them.


## Big games on the Match night hero (any big game, not only El Clásico)

- **Rivalries** — `core/sports/BigGames.kt`: 21 famous fixtures keyed by ESPN team ids (El Clásico, Madrid derby, North London derby, Manchester derby, Der Klassiker, Le Classique, Derby della Madonnina, Riyadh derby, Jeddah derby, Old Firm, Superclásico…). Either order matches. A rivalry adds `GameTag.DERBY`, so it counts as big for the hero. Names in EN and AR (`riv_*` in `strings_vod`).
- **Top-of-the-table games** are big too: both sides in their league's top 4 (`BigGames.TOP`).
- **Proxy** (deployed 2026-12-10, version 727e1830):
  - `/v2/day` football games carry `form` (last five, oldest first) from the scoreboard.
  - `/v2/game` football summaries add `form`, `table` (rank, points) and `h2h` (last meetings) via `espn.matchFacts`.
  - Tables are **not** added to the day list: a day already makes about 22 upstream requests per UTC day, and 10 more tables went over Cloudflare's per-call subrequest limit (the first deploy, a5a140b4, failed that way and was replaced within minutes). So a top-4 clash counts as big only once its details are loaded, which Home does for its hero slides.
  - Tests: 31 pass.
- **Core**: `Game.rivalry`, `homeSpot`/`awaySpot`, `homeForm`/`awayForm`, `headToHead`. `tableGap` is set only for a top-4 clash. Tests: `BigGamesTest`, fixture `v2_day_big.json`.
- **Hero** (`MatchNight.kt`):
  - the rivalry name is the title, with "Home vs Away" under it;
  - chips "1st vs 2nd · 2 pts apart" and "Last 5: RMA 2 · Draw 1 · BAR 2";
  - form under each crest;
  - no Derby chip when the name already says it.
  - Home asks each upcoming football slide's details once (`HomeViewModel.matchFacts`) for the last meetings.
- Debug: `--es demo_hero derby`. Checked on the emulator in English; **Arabic not checked**.
- Sources research for more precise broadcasters and commentators: `docs/research/SPORTS_SOURCES.md` on branch `claude/pensive-murdock-667da1` (not merged).

## Exact channel match: beIN's own guide (Confirmed)

- **Source:** the AJAX page behind bein.com's TV guide (MENA), the same one iptv-org/epg reads. It is not an API: the parser is small and fails soft. The Arabic page is used (the English one returned 503 on 2026-12-10); titles are English in both.
- **Proxy:** `src/bein.js` (+ `test/bein.test.mjs`, fixture `bein-epg.html`), route `/v2/tv?date=YYYY-MM-DD` (UTC day). Its own route because a day's list is near Cloudflare's subrequest limit.
  - Reads two Qatar dates (cached an hour, `TV_TTL`) and keeps live airings only, not replays.
  - The channel comes from the logo file: beIN SPORTS 1–9 (Arabic, iptv-org id `beINSportsN.qa`), 1–2 English and French, XTRA, the free channel, 4K and Alkass.
  - A slot joins an ESPN game when both sides match (distinctive words, prefixes like "Lyonnais"/"Lyon", either order for American leagues) and it opens 45 min before to 20 min after kick-off.
  - On 13 Dec real data, every airing whose game ESPN lists matched (19 of 27). The rest were Spain's second division, handball and "TBC" finals.
  - Deployed 2026-12-10 (version c1b52542). bein.com answers from Cloudflare: 32 games with channels on 10 Dec (Europa League, Conference League), 15 on 13 Dec.
- **Core:**
  - `Game.airings` (`Airing(name, guideId, language)`), fetched with each day (fails soft).
  - `ChannelConfidence.CONFIRMED` comes first: the same guide id, or the same channel name and number in the same language ("AR| beIN SPORTS 1 HD"; not "beIN SPORTS 10", "1 MAX" or "FR| beIN SPORTS 1").
  - A bare name with no language is Likely.
  - Another country's channel of the same name is not Confirmed: the airings' guide ids give the broadcaster's country (`qa`), and a channel whose guide id names another one (`beINSports2.au`) is skipped. Found on the emulator, where beIN Australia 2 showed as Confirmed for a MENA airing.
  - Checked on the emulator (8 Dec, Villarreal vs Sabah): "✓ Confirmed" on `UK: BEIN SP⚽RTS 2 ENGLISH` (`beINSports2En.qa`), the channel beIN listed. Other broadcasters stay Likely.
  - Only the best guesses are listed: every Confirmed and In-the-guide channel and the viewer's own pick, then two Likely channels when nothing is confirmed, one beside a confirmed channel. Might only when there is nothing better (`GameChannelRanker.shortlist`). Checked on the emulator (11 Dec, Elche vs Sevilla): three In the guide and one Likely.
  - The family's other channels are no longer guessed for that game (the viewer's own guide still counts).
  - Tests: `AiringsTest`.
- **App:** "✓ Confirmed" / "✓ مؤكَّد" on game channels.
- **Commentary:** no usable source names commentators (see the research write-up), so they're left out. Language comes from the channel.

### Boxing (Boxerbook) — 2026-12-14
- ESPN has no boxing ("Invalid sport"), so boxing comes from **Boxerbook** (`server/sports-proxy/src/boxerbook.js`), chosen by the owner over TheSportsDB. Free for personal, non-commercial and test use; a released app needs Boxerbook's App plan ($19/month) — decide before launch.
- Day list: televised cards only (those with a start time) and on them the main event, title fights and 10/12-rounders, as `sport: fight`, league `boxing/pro`, id `boxing/pro:<bout>`, the better-known boxer as home, broadcasters (DAZN, Prime Video, TNT Sports…) feeding the channel matching. Results from `/v1/results` turn a bout finished ("Dmitry Bivol won · UD R12"), keeping the start the schedule gave it. One cached answer (30 days ahead + 14 back) for everyone, an hour (15 min on a fight night); fails soft.
- Follow search also asks Boxerbook (`/v2/teams?q=`): "joshua" finds Anthony Joshua (Boxing · Heavyweight). `/v2/team?id=boxing/pro:<boxer>` gives a boxer's fights from the same answer; `/v2/game?id=boxing/pro:<bout>` one bout. Core: `sportOfId("boxing/…")` = FIGHT, so boxers sit with the UFC fighters (MMA chip, Combat sports tab).
- Deployed e58ecab5 (boxing) and 657c97a7 (search). 42 proxy tests.
- **Boxer profiles:** boxers are keyed by Boxerbook's slug (`boxing/pro:anthony-joshua-q573463`, Wikidata id at the end). `/v2/athlete` gives the photo (Wikimedia Commons, P18), age and height (Wikidata), country, division, record and the next or last fight. The app moves boxers followed by number to their slug at start (`FollowMigration`, boxers stay boxers). Search cache renamed `teams/q4/` so old ids aren't served. Deployed 967666f2, eb12bbf3, 93ed7ff7. 44 proxy tests.
- **Key:** Boxerbook refuses the worker without a key (cloud networks), so `BOXERBOOK_KEY` is required; the owner set it on 2026-12-14 (`npx wrangler secret put BOXERBOOK_KEY --name shasha-sports`). Checked live: 12 bouts on 20 Dec, Haney's profile with photo; Fury, Joshua and Adesanya show photos on the emulator.
- **Open:** Boxerbook's terms ask for a credit wherever its data shows: the day list sends `credits`, the app does not show it yet (design change, waiting for the owner). Released app needs the paid plan.
