# CLAUDE.md — Shasha, IPTV player for Android TV

You are building a native **Android TV app in Kotlin with Jetpack Compose for TV** for Android TV, Google TV and Fire TV devices. The design is finished and approved. Your job is to implement it faithfully, milestone by milestone.

Read in this order before writing code:
1. This file
2. `docs/SCREENS.md` — every screen, with its screenshot
3. `docs/DESIGN.md` — tokens, the cinematic look, focus, glass, motion
4. `docs/DATA_SOURCES.md` — M3U, Xtream, XMLTV, Stremio, sports, stream ranking
5. `docs/ANDROID_TV.md` — remote keys, playback, system integrations, memory, devices
6. `docs/CASTING.md` — phone remote, send-to-TV, Google Cast, DLNA
7. `docs/PROGRESS.md`

## Name and brand

- The app is called **Shasha** (Arabic **شاشة**, “screen”). Wordmark is lowercase `shasha`; in sentences write “Shasha”. Casting protocol: **Shasha Connect**.
- `app_name` = `Shasha` (English) / `شاشة` (Arabic `values-ar`). Suggested `applicationId`: `app.shasha.tv` — confirm with the owner before the first Play upload.
- Logo = **Channel stack** (three stacked screens, play on the front one, orange live dot). All files are in `assets/brand/`; rules on screenshot `09-05` and in `docs/DESIGN.md › Brand`. Never redraw the logo by hand: convert the SVGs to vector drawables.

## What the app does

- **Live TV** from M3U/M3U8 playlists and Xtream Codes servers, 7-day **TV guide** (XMLTV) and **catch-up**.
- **Movies and series** from Xtream VOD, M3U VOD groups and **Stremio addons**, merged into one list per title.
- **Stremio**: install addons by URL, or sign in and install every addon in the account; catalogs, metadata, streams, subtitles.
- **Sports**: live scores linked to the channels showing each game, followed teams, goal alerts, *Match day* auto-switch, in-player *Match centre*.
- **Profiles** with their own start screen, favourites, history, PIN and kids limits.
- **Player extras**: Multiview (up to 4), picture-in-picture while browsing, quick zap, instant zapping, sleep timer, stream info, automatic fallback to another source when a stream fails.
- **Power tools**: channel manager, source health (account expiry, connections, dead-channel check).
- **Casting into the app** from phones and computers: own protocol (Shasha Connect) with a phone web companion, **Google Cast** (Android TV/Google TV builds), DLNA (stretch).
- **Onboarding**: welcome + 9 guided steps + tour.

The app ships **no content**. It plays only sources the user adds. Keep it that way.

## Stack

- **Kotlin**, Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`). Use the latest stable versions at the time you set up; pin them in the catalog.
- **UI:** Jetpack Compose + **Compose for TV** (`androidx.tv:tv-material`, `androidx.tv:tv-foundation`). Don't mix in `androidx.compose.material3` components that have TV equivalents.
- **Playback:** **Media3 ExoPlayer** (HLS, DASH, progressive, MPEG-TS) with `OkHttpDataSource` for per-source headers; optional `media3-decoder-ffmpeg` extension for missing audio codecs (check licence before shipping).
- **Architecture:** single-activity, Navigation Compose, MVVM with `ViewModel` + `StateFlow`, **Hilt** for DI, **Room** (EPG index, favourites, history, channel edits), **DataStore** (settings), **WorkManager** (refresh, dead-channel check), **Coil** (images), **kotlinx.serialization**, **OkHttp**, coroutines.
- **Embedded server** for casting: **Ktor (CIO engine)** with WebSockets, serving the companion web page from `app/src/main/assets/web/`.
- **Google Cast:** Cast Connect (`play-services-cast-tv`) in the `google` flavor only.

## Modules & flavors

```
settings.gradle.kts
gradle/libs.versions.toml
core/            pure Kotlin/JVM library — models, parsers, clients, services. No Android APIs. Unit-tested with JUnit.
  model/  parser/ (M3uParser, XmltvParser streaming, gzip sniffing, XtreamJson)  client/ (XtreamClient, StremioAddonClient, StremioAccountClient, SportsFeed)
  service/ (SourceSync, EpgIndex, ChannelMatcher, StreamRanker, DuplicateMerger, SearchIndex, DeadChannelChecker, MatchDayRules, ChannelEdits)
app/             Android TV app
  ui/theme/        Tokens.kt (from design/tokens.json), Type.kt, Shapes.kt
  ui/components/   Rail, HintBar, ObSteps, Backdrop, GlassPanel, PosterCard, LandscapeCard, ChannelRow, ScoreCard, ToggleRow, ValueRow,
                   SegmentedTabs, Chip, Badge, OnScreenKeyboard, PinPad, CountdownRing, ProgressRing, QrCode, Toast, Spotlight
  ui/screens/      one package per screen (see docs/SCREENS.md)
  playback/        PlayerController, MultiviewController, PipHost (in-app mini player), FallbackPolicy, ZapPreloader
  platform/        SettingsRepo, SecretStore (Keystore-backed), CastServer (Ktor), GoogleCastReceiver (google flavor), DlnaRenderer (stretch),
                   IdleWatcher, AmbientDreamService, WatchNextPublisher, LiveChannelsInput (stretch), KeyRouter
  src/main/assets/web/   phone/desktop companion (plain HTML/CSS/JS)
  src/google/      Google Cast code + Play Services deps
  src/aosp/        no-GMS stubs (Fire TV and other boxes)
```

Flavors: **`google`** (Android TV / Google TV, includes Google Cast) and **`aosp`** (Fire TV and boxes without Play Services). Everything else is shared.

Manifest: `android.software.leanback` required, `android.hardware.touchscreen` not required, `LEANBACK_LAUNCHER` intent filter, 320×180 banner, `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` (mDNS/SSDP), `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED` (scheduled refresh), `RECORD_AUDIO` (in-app voice search, ask at first use). minSdk 24, target the latest SDK.

## Hard constraints

- **Design pixels → dp:** the design is drawn at 1920×1080 px; TVs render at 960×540 dp. **Divide every design value by 2** (for both dp and sp).
- **Overscan safe area:** keep text and focusable items inside 48 dp left/right and 27 dp top/bottom. Full-bleed artwork and video may reach the edges.
- **Remote first:** every screen works with a D-pad remote that has only OK, Back, Home and a mic. Colour keys, CH±, numbers and game controllers are shortcuts on top — every colour-key action must also be in the long-press-OK options menu. See `docs/ANDROID_TV.md › Keys`.
- **Focus:** visible focus ring on every focusable item (`docs/DESIGN.md › Focus`), sensible initial focus on each screen (the item drawn with the ring in the screenshot), focus restored when coming back, never lost or trapped. Back always goes back.
- **Memory:** many TV boxes have 1–2 GB RAM. Virtualize every list/grid, size images to their slot in Coil, stream-parse playlists and XMLTV into Room, keep at most one full-quality player except in Multiview.
- **Secrets** (Xtream passwords, Stremio auth key, Trakt tokens) encrypted with an Android Keystore key. Never log URLs with credentials — Xtream URLs embed username/password; redact them in logs, crash reports and the stream-info overlay.
- **No P2P/torrent playback.** Stremio `infoHash` streams are listed but marked *Not supported*.

## Commands

```bash
./gradlew :core:test                    # run after every change to core
./gradlew :app:assembleGoogleDebug      # Android TV / Google TV build
./gradlew :app:assembleAospDebug        # Fire TV / no Play Services build
./gradlew lint
adb connect <tv-ip>:5555 && ./gradlew :app:installGoogleDebug
```

Test on the Android TV emulator (1080p TV profile) and on at least one real device (e.g. a Google TV streamer and a Fire TV stick). If you can't run an emulator here, say so in your summary.

## How to work

- One milestone at a time (below). Start by listing the screens and services it covers, then implement.
- For every screen: open its screenshot in `design/screenshots/` and its source in `design/source/` (sizes, colours, copy, states and sample data are there — see *Reading the design sources*). Match layout, spacing, type and copy.
- All colours, sizes and durations come from `ui/theme/Tokens.kt` (generated from `design/tokens.json`). No literal colours in screens.
- Sample data lives in a `DesignData` object used only by `@Preview`s and debug builds.
- Every new `core` class gets unit tests with fixtures in `core/src/test/resources/`.
- After a milestone: run tests and lint, update `docs/PROGRESS.md` (done, stubbed, deviations, open questions).
- Ask before changing the design. If something can't work on a device class (e.g. Google Cast on Fire TV), implement the closest thing and note it in `docs/PROGRESS.md`.

### Reading the design sources

`design/source/*.dc.html` are the design files: HTML with inline styles plus a `<script>` whose `renderVals()` returns the sample data and interaction states. `{{name}}` holes are filled from `renderVals()`. `<sc-for>` repeats, `<sc-if>` shows conditionally, `<dc-import name="Rail">` mounts another design file (menu rail, hint bar, onboarding progress). Image URLs like `/_blob/<id>` map to files in `assets/artwork/` via `design/artwork-map.json`. Values are design pixels — halve them. Hint bars in the sources sometimes use controller names (A, B, X, Y, LB RB…); `design/source/Hints.dc.html` shows how they map to remote keys, and the screenshots show the final glyphs.

## Milestones

1. **Core** — models, `M3uParser`, `XmltvParser`, `XtreamClient`, `StremioAddonClient`, `StreamRanker`, `ChannelMatcher`, `DuplicateMerger` with tests.
2. **App shell & design system** — Gradle setup, flavors, Tokens, Rail (collapsing nav drawer), HintBar, Backdrop, GlassPanel, focus visuals, KeyRouter (long-press OK menu, colour keys, CH±, numbers), navigation + back handling, a debug Style guide screen.
3. **Onboarding & sources** — section 1 (Welcome → 9 steps → tour), Sources, Launch & sync, Room storage, WorkManager refresh.
4. **Profiles** — Who's watching, Edit profile (start screen per profile), PIN lock, per-profile data.
5. **Live TV & player** — Live TV (muted preview behind lists), Player OSD, Quick zap, instant zapping, last channel, Stream error with automatic fallback.
6. **Guide & catch-up.**
7. **VOD & Stremio** — Home, Discover, Movies & series, Details (merged streams), Tracks panel, Up next, Stremio sign-in + install all.
8. **Search & My list** — including in-app voice search (SpeechRecognizer) and Watch Next publishing.
9. **Sports** — Sports screen, Match day rules, Match centre, score alert toast; `SportsFeed` with a fake feed until a provider is chosen.
10. **Power tools** — Channel manager, Source health.
11. **Player extras** — Multiview, in-app picture-in-picture, system PiP when leaving the app, quick menu (sleep timer, stream info, voice boost), Ambient screen + screensaver (DreamService).
12. **Casting** — CastServer (Ktor), phone/desktop companion pages, Incoming cast, Cast hub; Google Cast receiver in the `google` flavor; DLNA as stretch.
13. **Settings & accessibility** — all 15 sections, TalkBack labels, high contrast, reduce motion, bigger focus ring; home-screen integrations.

Each milestone must build both flavors, pass tests and lint, and be fully usable with a basic remote.

## Definition of done (per screen)

- Matches its screenshot at 1920×1080 (within reason).
- Remote mapping from the screen's hint bar works, including the long-press-OK equivalents; focus ring visible; Back goes back.
- Loading, empty, error and offline states exist.
- Works in English and Arabic (RTL layout direction mirrors the rail, rows and progress).
- TalkBack reads every focusable item.
- No credential appears in logs.

## Items to verify on real devices/servers

Marked **VERIFY** in the docs: the Stremio account API (unofficial) and link-code login, the Xtream catch-up URL format, Google Cast receiver setup (needs a receiver app ID registered in the Google Cast SDK Developer Console), home-screen integration behaviour on Google TV vs Android TV, hardware decoder limits for Multiview. Build these behind interfaces and feature flags.
