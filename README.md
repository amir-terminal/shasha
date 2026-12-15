<p align="center">
  <img src="assets/brand/play-feature-graphic-1024x500.png" alt="shasha · Every channel, on your screen." width="720">
</p>

<p align="center">
  <b>Shasha</b> (شاشة, “screen”) is a cinematic IPTV and media player for Android TV, Google TV and Fire TV.<br>
  M3U, Xtream, XMLTV guide, Stremio addons, live sport, Multiview and casting from your phone.<br>
  Kotlin · Jetpack Compose for TV · Media3.
</p>

![Home](design/screenshots/03-01-Main.jpg)

> Screenshots are from the approved design (`design/screenshots/`, drawn at 1920×1080).

Shasha ships **no channels or content**. It plays only the sources you add yourself.

## Features

- **Live TV** from M3U/M3U8 playlists and Xtream Codes servers, with a 7-day TV guide (XMLTV) and catch-up.
- **Movies and series** from Xtream VOD, M3U VOD groups and Stremio addons, merged into one list per title.
- **Stremio:** install addons by URL, or sign in and install every addon in your account.
- **Sports:** live scores linked to the channels showing each game, followed teams and fighters, score alerts, *Match day* auto-switch and an in-player *Match centre*.
- **Profiles,** each with its own start screen, favourites, history, PIN and kids limits.
- **Player extras:** Multiview (up to 4), picture-in-picture while browsing, quick zap, sleep timer, stream info and automatic fallback to another source when a stream fails.
- **Power tools:** channel manager, source health (account expiry, connections, dead-channel check).
- **Casting into the TV:** Shasha Connect from a phone or computer, with Google Cast on Android TV and Google TV.
- **English and Arabic,** with right-to-left layout.
- **Remote first:** everything works with a basic D-pad remote (OK, Back, Home, mic).

## Screens

### Getting started

| Welcome | Sources | Who's watching |
|---|---|---|
| ![Welcome](design/screenshots/01-01-Welcome.jpg) | ![Add sources](design/screenshots/01-03-ObSources.jpg) | ![Profiles](design/screenshots/02-02-Profiles.jpg) |

### Watch

| Live TV | TV guide | Player |
|---|---|---|
| ![Live TV](design/screenshots/04-01-LiveTV.jpg) | ![TV guide](design/screenshots/04-02-Guide.jpg) | ![Player](design/screenshots/05-01-Player.jpg) |

| Discover | Details | Search |
|---|---|---|
| ![Discover](design/screenshots/03-02-Discover.jpg) | ![Details](design/screenshots/03-04-Details.jpg) | ![Search](design/screenshots/03-05-Search.jpg) |

### Sports

| Sports | Match day | Match centre |
|---|---|---|
| ![Sports](design/screenshots/04-04-Sports.jpg) | ![Match day](design/screenshots/04-05-MatchDay.jpg) | ![Match centre](design/screenshots/05-05-MatchCentre.jpg) |

### Player extras

| Multiview | Picture-in-picture | Quick zap |
|---|---|---|
| ![Multiview](design/screenshots/05-06-Multiview.jpg) | ![Picture-in-picture](design/screenshots/06-01-Pip.jpg) | ![Quick zap](design/screenshots/05-04-QuickZap.jpg) |

### Casting and settings

| Cast hub | Phone remote | Settings |
|---|---|---|
| ![Cast hub](design/screenshots/08-01-CastHub.jpg) | ![Phone remote](design/screenshots/08-03-PhoneRemote.jpg) | ![Settings](design/screenshots/07-03-Settings.jpg) |

Every screen, with its notes, is in [docs/SCREENS.md](docs/SCREENS.md).

## Status

Work in progress. Milestones 1–8 are built (core, app shell, onboarding and sources, profiles, Live TV and player, guide and catch-up, VOD and Stremio, search and My list). Sports and the phone setup (Shasha Connect) are mostly built. Power tools, player extras, the rest of casting and full settings are still to come. What's done, stubbed and open is tracked in [docs/PROGRESS.md](docs/PROGRESS.md).

So far it has been tested on the Android TV emulator only.

## Build

Needs JDK 17 and the Android SDK.

```bash
./gradlew :core:test                    # core unit tests
./gradlew :app:assembleGoogleDebug      # Android TV / Google TV (with Google Cast)
./gradlew :app:assembleAospDebug        # Fire TV and boxes without Play Services
```

Install on a TV or emulator:

```bash
adb connect <tv-ip>:5555 && ./gradlew :app:installGoogleDebug
```

Sports scores come from a small proxy (`server/sports-proxy`, a Cloudflare Worker). Point the app at it in `local.properties`:

```properties
shasha.sportsProxyUrl=https://<your-worker>.workers.dev
```

Without it, debug builds show sample games and release builds show none.

## Project layout

```
core/                 pure Kotlin: models, parsers (M3U, XMLTV, Xtream), clients (Stremio, sports), services
app/                  the Android TV app (Compose for TV, Media3, Hilt, Room, Ktor for casting)
  src/google/         Google Cast (Android TV / Google TV build)
  src/aosp/           no Play Services (Fire TV and other boxes)
  src/main/assets/web phone and desktop companion pages
server/sports-proxy/  Cloudflare Worker for scores, fixtures and fighter profiles
design/               design sources, tokens and screenshots
docs/                 screens, design, data sources, Android TV, casting, progress
```

## Docs

- [Screens](docs/SCREENS.md)
- [Design](docs/DESIGN.md): tokens, focus, glass, motion, brand
- [Data sources](docs/DATA_SOURCES.md): M3U, Xtream, XMLTV, Stremio, sports
- [Android TV](docs/ANDROID_TV.md): remote keys, playback, devices
- [Casting](docs/CASTING.md): Shasha Connect, Google Cast, DLNA
- [Progress](docs/PROGRESS.md)
