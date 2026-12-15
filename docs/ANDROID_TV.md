# Android TV platform notes

## Devices

Target Android TV / Google TV (Play Services, `google` flavor) and Fire TV + generic boxes (`aosp` flavor). Test on: Android TV emulator (1080p), a Google TV streamer or Chromecast with Google TV, a Fire TV stick, and one low-end box (1–2 GB RAM, Android 9). 4K TVs still report 960×540 dp for the UI.

## Keys

Handle keys in one place (`platform/KeyRouter`) and expose semantic actions to screens.

| Key(s) | Action |
|---|---|
| `DPAD_*` | Move focus |
| `DPAD_CENTER`, `ENTER`, `BUTTON_A` | OK / activate |
| Long-press OK (≥ 500 ms) | **Options menu** for the focused item or the player (contains every colour-key action) |
| `BACK`, `BUTTON_B`, `ESCAPE` | Back (overlay → page → exit confirm on start screen) |
| `PROG_BLUE`, `BUTTON_X` | Blue action (favourite, add to list, remind…) — as shown in the hint bar |
| `PROG_YELLOW`, `BUTTON_Y` | Yellow action (last channel in player, undo, re-check…) |
| `PROG_RED`, `PROG_GREEN` | Reserved: red = remove/stop, green = confirm |
| `CHANNEL_UP/DOWN`, `PAGE_UP/DOWN`, `BUTTON_L2/R2` | CH ± (zap in player, page in lists/guide ±24 h) |
| `BUTTON_L1/R1` | Previous / next tab |
| `0`–`9` | Quick zap number entry |
| `MEDIA_PLAY_PAUSE`, `MEDIA_PLAY`, `MEDIA_PAUSE`, `MEDIA_FAST_FORWARD`, `MEDIA_REWIND` | Playback; ⏯ also returns from PiP to full screen |
| `MENU` (if present), `INFO`, `GUIDE` | Options, info overlay, TV guide |
| `SEARCH`, `VOICE_ASSIST` | Usually taken by the system assistant; in-app mic button starts `SpeechRecognizer` |

## Playback (Media3)

- `ExoPlayer` + `OkHttpDataSource.Factory` with per-source headers (User-Agent, Referer, Stremio `proxyHeaders`). HLS for Xtream live when available; MPEG-TS via `ProgressiveMediaSource`.
- Render with `PlayerSurface`/`SurfaceView` in Compose (not `TextureView`, for HDR and performance).
- **Frame-rate matching:** `setVideoChangeFrameRateStrategy(VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS)` by default; Setting "Match TV frame rate" switches to always (may blank the screen briefly). On older devices use `preferredDisplayModeId`.
- **Audio passthrough** (AC3/E-AC3/DTS) via Media3 audio capabilities when the user enables it; **HDR** passes through automatically on SurfaceView.
- **Tracks:** audio/subtitle selection via `TrackSelectionParameters`; external subtitles (addons) as `SubtitleConfiguration`; subtitle styling via `CaptionStyleCompat`; sync offset applied to cue times.
- Codec gaps: optional `media3-decoder-ffmpeg` audio extension.
- Live timeshift: use the HLS DVR window when available; otherwise show only GO LIVE.
- Release players on `onStop`; keep playing in system PiP.

## Picture-in-picture

- **In-app PiP** (`06-01`): Back in the player keeps the same `ExoPlayer` and moves its surface to a mini player in the root layout while the user browses. Don't recreate the player on navigation.
- **System PiP**: pressing Home while playing → `enterPictureInPictureMode` (Android 8+, TV supports it on most devices; check `FEATURE_PICTURE_IN_PICTURE`).

## Instant zapping

`ZapPreloader` prepares the next/previous channel `MediaSource` (and optionally a second muted player at lowest bitrate). Disable on devices with < 2 GB RAM (`ActivityManager.isLowRamDevice` / `memoryClass`), when the provider allows 1 connection, or in Multiview.

## Multiview

Up to 4 `ExoPlayer`s on separate `SurfaceView`s, all muted but the focused one, lowest suitable bitrate for small tiles. Hardware decoder count varies a lot: probe with `MediaCodecList`/start players one by one and fall back to fewer tiles with a message. **VERIFY** on each target device.

## System integrations

- **Watch Next / Continue watching row** on the TV home via `androidx.tvprovider` (`WatchNextProgram`). Behaviour differs between Android TV and Google TV launchers — **VERIFY** what each shows.
- **Preview channels** on the Android TV home (optional; not shown on Google TV home).
- **Live Channels app** (TV Input Framework, `TvInputService`) to list channels in the system guide — stretch goal, off by default.
- **Screensaver:** `AmbientDreamService` (DreamService) shows the Ambient screen; selectable in system screensaver settings. In-app Ambient after idle (menus only).
- **Voice:** in-app mic → `SpeechRecognizer`; assistant deep links (`ACTION_SEARCH` / searchable) — **VERIFY** per launcher.
- **Launcher:** 320×180 dp banner (`android:banner`) from `assets/brand/tv-banner-640x360.png` (xhdpi; 1280×720 for xxxhdpi), adaptive app icon from `assets/brand/shasha-icon-foreground.svg` on background `#4CC2FF`, `LEANBACK_LAUNCHER`.

## Storage & secrets

- Room: channels, groups, EPG (per-channel program tables with time indexes; prune outside the window), favourites, history, channel edits, reminders.
- DataStore: settings, per-profile preferences.
- Secrets: AES key in Android Keystore, encrypt values before writing to DataStore. Never back up secrets (`android:allowBackup` rules).
- Export/import settings (without secrets unless the user opts in) to USB (Storage Access Framework) or via the phone companion.

## Background work

WorkManager: source refresh (default 12 h), EPG refresh (daily), dead-channel check (nightly, unmetered, device idle, never while playing), addon manifest updates. Show progress in Launch & sync only when the user is waiting.

## Memory & performance

Low-end boxes are common. Keep the backdrop at screen size, decode posters at slot size, cap image memory cache, avoid recomposition storms in the guide (stable keys, `derivedStateOf`), measure with Macrobenchmark on a low-end device (scroll guide, open Home, zap).

## Sideloading & release

Debug: `adb connect <ip>:5555` (enable developer options + network debugging on the TV). Release: Google Play (Android TV/Google TV form factor review — TV app quality guidelines, banner, no touch requirement) and Amazon Appstore for the `aosp` flavor.
