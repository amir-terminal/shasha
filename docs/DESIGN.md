# Design

Source of truth for values: `design/tokens.json`. Visual reference: `design/screenshots/09-01-StyleGuide.jpg`. Generate `ui/theme/Tokens.kt` from it; every size halved for dp/sp.

## The look: cinematic

- **Artwork first.** Menu screens sit on full-bleed artwork of the focused item (`Backdrop` control). Utility screens (settings, sources, managers) use a dimmed backdrop (80–86 % black).
- **Scrims, not raw artwork, under text.** A left scrim and a bottom scrim (values in tokens) on hero screens; glass panels everywhere else.
- **Glass.** Panels are translucent black with a 1 px `rgba(255,255,255,.08)` border: 80 % for panels, 72 % for lists over video, 55 % for chips and the resting rail. In Compose use `Color` with alpha; avoid real-time blur on TV hardware (too expensive on low-end boxes) — translucency over a pre-blurred backdrop bitmap is enough.
- **Two signal colours only.** Accent blue `#4CC2FF` = focus/selection. Orange `#FF8A3D` = live. Green = OK, amber = warning, lilac = Stremio, cyan = casting. Every badge also has text.
- **No gradients as decoration, no drop shadows** except the PiP window and toasts that float over video.

## Type

- **Space Grotesk** for titles and numbers, **Inter** for everything else (both OFL; bundle as app fonts). Arabic: bundle Noto Sans Arabic (or rely on the system fallback) and test RTL.
- Scale: hero 92 · screen title 40–52 · row title 24 · item 19 · body 18 · meta 15 · kicker 14 caps. Minimum body 14 px, labels/badges 13 px (design px).

## Focus

- Focused item: 4 px accent ring, 5 px gap, plus `row.selected` background on rows. Cards also scale 1.04. Draw the ring yourself with `Modifier.onFocusChanged` + border/scale (or tv-material `ClickableSurfaceDefaults` border/scale) so it matches the design.
- Selection inside a list when focus is elsewhere: `row.selected` background + accent text, no ring.
- Default focus per screen is the primary action shown with the ring in each screenshot.

## Rail

Collapsed 96 px, icons only, translucent. Focus entering the rail expands it to 320 px over the content (do not reflow the page), labels appear, background goes to 96 %. Leaving collapses it. Profile avatar on top. Active item = 4 px accent bar on its left edge.

## Motion

Focus 120 ms · rail 200 ms · panels 200 ms · backdrop follows focus after 300 ms with a 400 ms crossfade · OSD hides after 5 s · countdowns as rings. **Reduce motion** (Settings › Accessibility): no scale, no crossfade, instant panels.

## Artwork

`assets/artwork/` holds original placeholder backdrops (1920×1080) and posters (400×600) made for the prototype — free to use as design data and empty-state art. Real artwork comes from sources (tvg-logo, Xtream `stream_icon`/`cover`, Stremio `poster`/`background`/`logo`). When an item has no backdrop, use its poster blurred, else a placeholder from this folder chosen by a stable hash of the title.

## Components

| Control | Reference |
|---|---|
| Rail, HintBar, ObSteps | `09-02`, `09-03`, `09-04` |
| Backdrop (crossfade + scrims) | Home, Details, Discover |
| GlassPanel | Live TV, Details streams, Match day |
| PosterCard 2:3 · LandscapeCard 16:9 | Browse, Home, Discover, My list |
| ChannelRow · ChannelTile | Live TV, Guide, Search |
| ScoreCard · MatchPanel · StatBar | Sports, Match centre |
| ToggleRow · ValueRow · ButtonRow | Settings, onboarding |
| SegmentedTabs · Chip · FilterChip · Badge · StatusDot | everywhere |
| OnScreenKeyboard · PinPad · CountdownRing · ProgressRing · QrCode | Search, PIN, Up next, Building, Cast |
| Toast (score alert, incoming cast) | Quick zap, Incoming cast |
| Spotlight (tour) | Guided tour |

## Brand

- **Name:** Shasha · شاشة (“screen”). Wordmark: Space Grotesk 700, lowercase, letter-spacing −0.04em; Arabic in Cairo 700, accent blue `#4CC2FF`. Latin and Arabic are equals: pair them, never shrink one.
- **Mark — Channel stack:** three stacked rounded screens (back two at 30% and 60% opacity), play triangle on the front screen, orange live dot `#FF8A3D` top-right.
- **Variants** (`assets/brand/`): `shasha-mark.svg` (on dark), `shasha-mark-on-light.svg`, `shasha-mark-mono-white.svg` (watermark, cast previews), `shasha-icon.svg` (blue tile, dark screens, blue play), `shasha-icon-foreground.svg` (adaptive icon, 108 dp canvas, safe zone respected).
- **Clear space** = twice the dot size. Minimum mark size 24 dp on TV, 20 px on phones. No other colours, outlines or shadows; never add “IPTV” to the name or logo.
- **Video watermark** (optional, off by default in Settings › Player): mono white mark at 55% opacity, top-right, height ≈ 4% of the screen; shown for 5 s on start and while paused; never over subtitles; hidden in Ambient mode.
