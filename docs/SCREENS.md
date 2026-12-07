# Screens

49 screens plus 4 design-system boards. Numbers match `design/screenshots/` and the design canvas. All sizes are design pixels at 1920×1080 (halve them for dp/sp). Source for each screen: `design/source/<Name>.dc.html`.

## Global rules

**Shell.** Menu screens = full-bleed `Backdrop` (artwork + left/bottom scrims) + collapsing `Rail` + content + `HintBar`.

- **Rail** (`09-02`): 96 px wide at rest, translucent (`rgba(8,11,16,.55)`), icons only, profile avatar on top. Moving focus into it (D-pad left) widens it to 320 px over the content with labels (`rgba(8,11,16,.96)`), 200 ms. Items: Home, Search, Live TV, Sports, TV Guide, Movies, Series, Discover, My list · Sources, Settings. Active item: 4 px accent bar on the left edge + accent icon. Avatar → Who's watching.
- **HintBar** (`09-03`): 64 px, bottom, translucent; OK (white circle), Back (arrow), mic, blue/yellow colour-key squares, other keys as grey pills (Hold OK, CH ±, ◀ ▶, ⏯). Content per screen is listed below.
- **Backdrop**: the focused item's artwork crossfades in after focus settles for 300 ms (400 ms fade). Text never sits directly on artwork — always a scrim or glass panel between.
- **Content** starts at x = 152–176 (right of the collapsed rail), 48–54 px from the top, 64–96 px from the right.

**Remote defaults** (full key table in `ANDROID_TV.md`)

| Key | Action |
|---|---|
| D-pad | Move focus |
| OK | Activate |
| Hold OK | Options menu for the focused item — always contains the blue/yellow actions |
| Back | Close overlay → previous page → exit confirm on the start screen |
| Blue / Yellow keys | Secondary actions shown in the hint bar (e.g. favourite, last channel) |
| CH ± | Page up / down; zap in the player; ±24 h in the guide |
| ◀ ▶ on a tab row | Previous / next tab (L1/R1 on game controllers) |
| 0–9 | Quick zap |
| ⏯ | Play/pause; returns from picture-in-picture |
| Mic | Voice search |

**States** for every data screen: Loading (skeleton tiles), Empty (one sentence + one action), Error (one sentence + Retry + link to Sources/Settings), Offline (banner).

---

## 1 · Onboarding (first run only)

Shared layout for steps 1–8 (`01-02`…`01-09`): header (logo, "Shasha · Setup", "Step N of 9 · about X left"), `ObSteps` progress (`09-04`: 9 segments, done = accent + ✓, current = white), left column (kicker, 52 px title, description, optional extras), right content area (x 800 → 1760), footer (Back · A/B hints · Skip for now (optional steps) · primary button with focus ring). Each step has its own backdrop. Everything the user picks is stored as a draft and applied in step 8.

| # | Screen | What it does |
|---|---|---|
| 01-01 | **Welcome** | Hero "Your TV, all in one place", Get started (focus) · Set up from my phone (shows QR + pairing code panel; the phone then drives every step, see CASTING) · Restore a backup. Four feature tiles at the bottom. |
| 01-02 | **Language** | 3×3 language tiles in native names (Arabic tagged RTL; picking it mirrors the UI immediately). Region (auto) and clock format rows. |
| 01-03 | **First source** | Radio cards: Xtream login · Playlist link · Only Stremio addons · Playlist file (USB). The form below changes with the choice; Test connection. "Type it on your phone" QR. Primary = "Add & continue". Skippable. |
| 01-04 | **Stremio account** | QR + link code, "Waiting for approval…", link to email sign-in (`02-05`). After approval: addons found with "Will install" / "Not playable here". Skippable. |
| 01-05 | **Profiles** | Up to 5 cards in a row (You, names, Kids with KIDS badge, Add). Selected profile: start-screen chips (Home, Last channel, Sports, Kids channels, Discover) + PIN toggle. |
| 01-06 | **What gets you excited?** (`ObFollow`, canvas 1.6 — replaces *Teams to follow*, no screenshot yet) | Search (teams, leagues, fighters, events, mic), sport tabs with counts (Football, MMA, Basketball, Special events), groups of follow tiles with ✓, right panel *Your mix* chips and *Your Home will look like* preview rows. Hold OK on a follow: All games / Big games only / My teams only + alerts. Skip, Back, Continue · N follows. |
| 01-07 | **Interests & cleanup** | Genre tiles on artwork, channel languages to keep, toggles: hide adult groups (also PIN-locks them), hide 24/7 loops, hide other languages. Nothing is deleted. |
| 01-08 | **Preferences** | 8 toggles in two columns: auto-play next, instant switching, match frame rate, casting, ask before playing a cast, ambient mode, nightly dead-channel check, crash reports. Primary = "Finish setup". |
| 01-09 | **Building your TV** | Progress ring + job list (live channels, movies & series, guide, addons, your choices, sports, dead-channel check) with counts. "Continue" is enabled immediately; remaining jobs keep running in the background. |
| 01-10 | **All set** | ✓, summary chips (sources, channels, titles, addons, profiles, teams), four tips with remote keys, Start watching (→ Who's watching) · Take the 30-second tour. |
| 01-11 | **Guided tour** | Home underneath, dimmed; a spotlight with accent outline moves over: the rail, the Resume button, the rows, the live row. White tip card: "Tip N of 4", title, text, dots, Skip tour / Next / Got it. |

## 2 · Everyday start

| # | Screen | Notes |
|---|---|---|
| 02-01 | **Launch & sync** | Only if sync takes > 1.5 s. Logo, spinner, per-job progress rows, "Skip — use last sync" (focus), tip card. |
| 02-02 | **Who's watching** | 200 px avatars, name, "Opens on …", lock icon for PIN profiles; strip below shows the focused profile's last item with artwork. Manage profiles, Settings. Locked → `02-04`. Then go to that profile's **start screen**. |
| 02-03 | **Edit profile** | Avatar + 6 colours, name, PIN toggle, language. Right: "Where should this profile start?" 3×2 artwork tiles (Home, Last channel, Sports, Channel group, Discover, TV Guide); Channel group reveals group chips. Save, Cancel, Delete profile. |
| 02-04 | **PIN lock** | Blurred poster wall, dialog with 4 dots and 3×4 keypad; success state "Unlocked" (stays unlocked 4 h or until sleep). 5 wrong tries → 60 s cooldown. |
| 02-05 | **Stremio sign-in** | Waiting state (QR/code card + email/password card + 4 benefit tiles) and connected state (addon checklist, "Install N addons", also-syncing panel). |

## 3 · Home & discovery

| # | Screen | Notes |
|---|---|---|
| 03-01 | **Home** | Full-bleed backdrop of the focused item. Hero: kicker, 92 px title, meta (year · genre · length · quality badge · source), 2-line synopsis, progress, Resume (focus) · Details · +. Rows: **Continue watching** (380×214 cards, scale 1.04 + ring on focus, focus drives the hero), **Live now · your teams first** (score bugs, "starts in 15 min" note). Search pill + clock top-right. |
| 03-02 | **Discover** | Stremio catalogs. Catalog chips (one per addon catalog + Get more addons), hero (76 px title, "N streams found"), Play best stream · Details & streams · + My list, page dots, rows of 16:9 artwork cards. |
| 03-03 | **Movies & series** | Movies/Series tabs (rail highlights the matching item), filter chips (Source, Genre, Year, Quality, Sort), 200 px preview strip with backdrop, category list, 7-column poster grid (2:3) with 4K/NEW badges and progress. |
| 03-04 | **Details** | Full-bleed backdrop, title block, Play S·E (focus) · Trailer · +. Season pills + episode cards with thumbnails, WATCHED tags, progress. Right glass panel **Streams** merged from every source, best first; P2P greyed "Not supported". Progress follows the episode, not the stream. |
| 03-05 | **Search** | On-screen keyboard (6×6, Space/Delete/Clear), voice hint, recent searches. Results: channels, On TV now & later, movies & series posters, per-addon status chips. Incremental (250 ms debounce). |
| 03-06 | **My list** | Tabs: Continue watching · Watchlist (NEW EP badge) · Favourite channels (lists: All, Football, News, Kids, + New list; hold OK to reorder) · Reminders · History. |

## 4 · Live TV & sports

| # | Screen | Notes |
|---|---|---|
| 04-01 | **Live TV** | The focused channel plays **muted, full screen** behind everything (start 600 ms after focus settles). Groups panel (90 % glass) + channel panel (72 % glass). Bottom-right glass panel: now/next/later, Full screen · Full guide · Edit list (→ 04-06) · Catch-up. |
| 04-02 | **TV guide** | Preview of focused channel + details, grid (30 min = 272 px, rows 78 px), orange now-line, focused programme ring. Virtualize; only materialize ±2 h around the viewport. |
| 04-03 | **Catch-up** | Channels with archive, day strip (beyond archive disabled), programme list with states (Replay, Watched, n % watched, On now, Later), preview panel with REPLAY badge. |
| 04-04 | **Sports** | Header links: Match day · Match centre. Sport tabs, 3 live score cards, Starting soon, Latest results, right Match panel (score, key events, **Watch on** list, primary action). |
| 04-05 | **Match day** | Auto-switch toggle (focus), followed games in priority order, "Switch when" chips (goal, red card, penalty, big chance, kick-off, final minutes of a close game), return after replay (~40 s), never switch away in the last 5 min of a close game. Right: now watching + event feed. |
| 04-06 | **Channel manager** | Tabs: Groups (show/hide, rename, move, merge, lock, smart cleanup) · Channels (number, name, logo, guide match %, merged sources) · Guide matching (accept all ≥ 90 %) · Logos. Edits are per-profile overlays; the provider data is never changed. yellow key = undo. |

## 5 · Player

| # | Screen | Notes |
|---|---|---|
| 05-01 | **Player controls** | Top bar (back, logo, channel · source, title, quality/audio chips, clock), timeshift bar with "GO LIVE", controls (prev ch, −10, play/pause, +10, next ch), Channels · Audio & subtitles · Quality · More… · Multiview. OSD hides after 5 s. |
| 05-02 | **Quick menu** | Stream info overlay (resolution/fps/codec, bitrate, buffer, dropped frames, source, "next channel pre-loaded"), last channel button, 6 tiles: Sleep timer (Off / End of programme / 30 / 60 / 90 — fades audio 30 s), Stream info, Voice boost, Picture, Switch source, Send to phone. |
| 05-03 | **Audio, subtitles & quality** | 640 px right sheet: tabs, radio rows; subtitles: size, style, sync ±0.1 s, **Auto-sync**; live sample subtitle on the video (Arabic shown RTL). |
| 05-04 | **Quick zap + score alert** | 3-digit number entry (commits after 1.5 s), channel strip (focused large, neighbours dim), **GOAL** toast for followed teams (OK switch · Dismiss). |
| 05-05 | **Match centre** | Video 1300 px wide on the left, 620 px panel: score header, tabs Stats (paired bars) · Line-ups · Timeline (Watch moment = jump to catch-up/timeshift). |
| 05-06 | **Multiview** | Layouts 2×2, 1+3, side by side; focused tile has ring + Audio chip, others Muted; score bugs; floating control bar. Probe decoder limits; fall back to fewer tiles; respect Xtream `max_connections`. |

## 6 · Player moments

| # | Screen | Notes |
|---|---|---|
| 06-01 | **Picture-in-picture** | Back in the player keeps video playing in a corner (512×288 or 768×432) while browsing. Move to any corner, resize, ⏯ = full screen, blue key = close. |
| 06-02 | **Up next** | At credits: video shrinks into a card, countdown ring (10 s), Play now / Cancel → "Auto-play stopped" state, More like this. |
| 06-03 | **Stream error** | Plain-language cause, auto-fallback bar to the same channel on another source/format, alternatives list, Play selected · Stop auto-switch · Other channels · Technical details (credentials redacted). |
| 06-04 | **Ambient** | After idle (Settings): slowly changing artwork from the library, big clock, cards (starts in 35 min, new tonight, pick up). Any button wakes. Dims further after 30 min. |

## 7 · Sources & settings

| # | Screen | Notes |
|---|---|---|
| 07-01 | **Sources** | Source list with status, "Health · N dead" link, Add a source tabs (M3U, Xtream, EPG, Stremio addon) with forms and Test connection, phone QR card. |
| 07-02 | **Source health** | Xtream account: days until expiry ring, connections in use, response time, warning when Multiview exceeds connections. Other sources' status. Dead-channel check: progress, filters, list with reason and last-worked, nightly + auto-hide toggles, "Hide N dead channels". |
| 07-03 | **Settings** | 15 sections: General · Accounts & Stremio · Addons · Playback · Audio & subtitles · Languages & region · Live TV & EPG (incl. Channel manager, Source health, Instant zapping) · Cast & devices (incl. Cast hub) · Parental controls · Profiles · Appearance · Network & cache · Backup & reset · Accessibility · About. Rows are toggle / value / button. |

## 8 · Cast & companion

See `docs/CASTING.md` for the protocol.

| # | Screen | Notes |
|---|---|---|
| 08-01 | **Cast hub (TV)** | QR + pairing code + TV name, connected devices, ways to cast (Shasha Connect, DLNA, Google Cast on Android TV/Google TV — hidden on the aosp flavor; AirPlay shown as not available), queue from phones, rules (new devices ask with PIN, ask before interrupting, kids profile casting off). |
| 08-02 | **Incoming cast (TV)** | Toast over whatever is playing: who, what, resume point, source; Play now (focus) · Add to queue · Decline; "Always allow this device"; auto-declines after 20 s. |
| 08-03 | **Phone · Remote** | Web page served by the TV app: device pill, now-playing strip, D-pad / touchpad modes, Back/Home/Menu/Play, VOL/CH, Keyboard, 123, Voice; tab bar Remote · Send · Playing. 390×844 design. |
| 08-04 | **Phone · Send to TV** | Paste box with type detection (video link → Play on TV, M3U → Add as source, addon → Install, Xtream → Add server), photos/files from phone, share-sheet tip, recent. |
| 08-05 | **Phone · Now playing** | Artwork, scrubber, ±10, play/pause, audio/subtitle chips, Watch on this phone, queue. |
| 08-06 | **Desktop sender** | Browser page (1440×900): screens found, drop zone (file streams from the computer), paste link, send tab/playlist/subtitles, remote mini-controls, Type on TV, queue. |

## 9 · Design system

| # | Board |
|---|---|
| 09-01 | Style guide — colours, type scale, buttons/tabs/toggles at rest and focused, cards, glass over artwork, badges, remote keys, motion, safe area |
| 09-02 | Rail (collapsed at rest; expanded on focus) |
| 09-03 | HintBar |
| 09-04 | ObSteps (onboarding progress) |
| 09-05 | Brand — Shasha logo, lockups (Latin, Arabic RTL, light), app icon 512/96/48, Android TV banner, launcher preview, usage rules |

## Navigation map

```
First run:  Welcome → Language → First source → Stremio → Profiles → Teams → Interests → Preferences → Building → All set → (Tour) → Who's watching
Every day:  Launch & sync (if slow) → Who's watching → [PIN] → profile's start screen
Rail:       Home · Search · Live TV · Sports · TV Guide · Movies/Series · Discover · My list · Sources · Settings
Home → Player | Details | Search | Who's watching
Live TV → Player | Guide | Catch-up | Channel manager
Sports → Match day | Match centre | Player
Browse / Discover / Search / My list → Details → Player
Player → Quick menu | Tracks | Multiview | Quick zap | Match centre | Stream error | Up next | PiP (Back)
Sources → Source health · Settings → Cast hub · Stremio sign-in · Edit profile
Any time: Incoming cast toast; Ambient after idle
```

## Section 10 · Personal Home & big nights (canvas only, no screenshots yet)

Sources in `design/source/`; the Home rail item stays active.

| Board | File | What |
|---|---|---|
| 10.1 | `HomeTonight` | Hero *Tonight for you* in the event's skin (Match night: teams, kick-off countdown, form, Watch on …, more channels, Multiview), slide tabs on top (◀ ▶ on the hero), a Football row with filter chips and score cards, an MMA row shown only in fight weeks. |
| 10.2 | `HomeFightNight` | Same page, Fight night slide: tale of the tape, main event time, alert at walkouts. |
| 10.3 | `HomeClash` | Two followed games at the same time: Watch both in Multiview, only one, Pin a team. |
| 10.4 | `HomeOlympics` | Festival takeover: medal table, your country's schedule, The Games row. |
| 10.5 | `EditHome` | Rows per sport and per chapter with Always / When something's on / During the event / Hidden, hero rules, pinned team. |
| 10.6 | `GoalTakeover` | 3 s goal screen in team colours over the player. |
| 10.7 | `MatchStrip` | Bottom strip in the player: stats, line-ups, key moments, table. |
| 10.8 | `SpoilerShield` | Hidden scores for followed games you haven't watched. |

