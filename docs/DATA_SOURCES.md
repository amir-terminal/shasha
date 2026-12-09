# Data sources

Everything here lives in the `:core` module (pure Kotlin) and must be covered by unit tests with fixtures.
Items marked **VERIFY** are based on common practice or unofficial APIs — confirm against real servers/docs before relying on them.

## M3U / M3U8 playlists

```
#EXTM3U url-tvg="http://example/epg.xml.gz" x-tvg-url="..."
#EXTINF:-1 tvg-id="news24.uk" tvg-name="News 24" tvg-logo="http://.../n24.png" tvg-chno="101" group-title="News" catchup="default" catchup-days="7",News 24
#EXTVLCOPT:http-user-agent=Mozilla/5.0
#EXTVLCOPT:http-referrer=http://example/
http://example/live/101.m3u8
```

- Parse line by line from a stream (playlists can be 100k+ lines). Tolerate BOMs, `\r\n`, missing `#EXTM3U`, attributes with or without quotes, commas inside quoted attribute values.
- Attributes: `tvg-id`, `tvg-name`, `tvg-logo`, `tvg-chno`, `group-title`, `catchup`, `catchup-days`, `catchup-source`, `tvg-shift`. Also `#EXTGRP:` as group fallback.
- Per-entry headers from `#EXTVLCOPT:http-user-agent`, `http-referrer`; also `|User-Agent=...` suffixes on the URL.
- Header attributes `url-tvg` / `x-tvg-url` → EPG URL(s), comma separated.
- Classify entries: live vs VOD by URL extension (`.mp4`, `.mkv`, `.avi` → VOD) and by group names; let the user override per group.

## Xtream Codes API (**VERIFY** per provider — not a formal standard)

Base: `{server}/player_api.php?username={u}&password={p}`

| Call | Purpose |
|---|---|
| (no action) | `user_info` (status, exp_date, max_connections), `server_info` |
| `&action=get_live_categories` / `get_live_streams[&category_id=]` | Live |
| `&action=get_vod_categories` / `get_vod_streams` / `get_vod_info&vod_id=` | Movies |
| `&action=get_series_categories` / `get_series` / `get_series_info&series_id=` | Series, seasons, episodes |
| `&action=get_short_epg&stream_id=&limit=` | Now/next |
| `&action=get_simple_data_table&stream_id=` | Full EPG incl. archive flags |
| `{server}/xmltv.php?username=&password=` | Full XMLTV guide |

Stream URLs:

- Live: `{server}/live/{u}/{p}/{stream_id}.m3u8` (prefer HLS) or `.ts`
- Movie: `{server}/movie/{u}/{p}/{stream_id}.{container_extension}`
- Episode: `{server}/series/{u}/{p}/{episode_id}.{container_extension}`
- Catch-up: `{server}/timeshift/{u}/{p}/{duration_min}/{YYYY-MM-DD:HH-MM}/{stream_id}.ts` (**VERIFY**)

EPG titles/descriptions from `get_short_epg` are often **base64** — decode. Respect `max_connections` (Multiview may exceed it: warn the user).

## XMLTV

```xml
<tv>
  <channel id="news24.uk"><display-name>News 24</display-name><icon src="..."/></channel>
  <programme start="20261125013000 +0000" stop="20261125023000 +0000" channel="news24.uk">
    <title lang="en">Evening Bulletin</title><desc>...</desc><category>News</category>
    <episode-num system="xmltv_ns">1.4.</episode-num>
  </programme>
</tv>
```

- Detect gzip by magic bytes `1F 8B`, not by extension.
- Stream with a pull parser (`XmlPullParser`/StAX); store programs in a compact per-channel index (sorted arrays of start/stop ticks + string table). Keep only `now − catch-up days` … `now + guide days`.
- Time format `yyyyMMddHHmmss zzz`; apply per-source time shift from Settings.
- **Channel matching:** `tvg-id` exact → normalized name (lowercase, strip "HD/FHD/4K", punctuation, country prefixes like "UK:") → manual map.

## Stremio addon protocol

An addon is identified by its manifest URL `https://host/path/manifest.json`. Base = URL without `/manifest.json`. `stremio://` links → replace scheme with `https://`.

Manifest fields used: `id`, `version`, `name`, `description`, `logo`, `types`, `resources` (strings or objects with `types`/`idPrefixes`), `catalogs[]` (`type`, `id`, `name`, `extra[]` e.g. `search`, `genre`, `skip`), `idPrefixes`, `behaviorHints`.

| Resource | URL |
|---|---|
| Catalog | `{base}/catalog/{type}/{id}.json` or `{base}/catalog/{type}/{id}/{extra}.json` where extra = `search=term` / `genre=x` / `skip=100` (URL-encode values) |
| Meta | `{base}/meta/{type}/{id}.json` |
| Streams | `{base}/stream/{type}/{id}.json` — series id `tt1234567:1:2` (season:episode) |
| Subtitles | `{base}/subtitles/{type}/{id}.json` (optionally `/{extra}.json` with `videoHash`, `videoSize`) |

Only call an addon for a resource/type/id prefix it declares.

**Stream object** fields: `url` (playable HTTP), `ytId`, `infoHash` + `fileIdx` (P2P), `externalUrl`, `name`, `title`/`description`, `behaviorHints` (`notWebReady`, `bingeGroup`, `proxyHeaders.request`, `filename`, `videoSize`).

- `url` streams → play; apply `proxyHeaders.request` as HTTP headers.
- `infoHash` streams → **Not supported** (no torrent engine in this app). Keep them listed and greyed out.
- `externalUrl` → show "Opens outside the app" and launch with `Launcher.LaunchUriAsync`.
- `ytId` → not supported in v1.

### Stremio TV channels (owner's decision, 2026-12-09)

IPTV addons list channels as catalogs of type `tv` or `channel`. They go to **Live TV**, as channels of their addon (one more source next to the playlists), not to Discover.

- Read during the addon sync: every TV catalog that needs nothing, or only a `genre` from the manifest's options (read once per genre, the genre becoming the channel group). Catalogs that require `search` are skipped. Pages through `skip` until a page brings nothing new; each item once; at most 20,000 channels per addon.
- A channel = the item's name, `logo` (else `poster`), group (the genre read with, else the item's first genre, else the catalog name). The catalog lists no links: the channel keeps one placeholder stream (`LOOKUP`, never played) naming the addon item.
- On play (and for the two zap neighbours and Multiview), `{base}/stream/{type}/{id}.json` is asked then; its `url` streams play with `proxyHeaders`, `infoHash` ones stay Not supported, as for movies.
- Guide matching, numbers, favourites and merging with the same channel from a playlist work as for any channel. No catch-up.

### Stremio account (**VERIFY** — unofficial API)

Account features (login, library, addon collection) use Stremio's API at `https://api.strem.io/api/` (`login`, `addonCollectionGet`, `datastoreGet` for library). This is not a published, stable public API: isolate it behind `IStremioAccountClient`, handle failures gracefully, and keep the app fully usable with manually added addon URLs. The link-code / QR approval flow in the design must be confirmed to exist; if not, fall back to email login and phone-assisted entry.

## Stream ranking (`StreamRanker`)

Score = quality (4K > 1080p > 720p > SD, parsed from name/title/filename) → playable now (url, no unsupported hints) → source order from Settings (addon order, then Xtream, then M3U) → previous success with this source → smaller expected startup time. Ties keep addon order. Unsupported streams always last.

## Duplicate channels

Same `tvg-id` (or normalized name + same group) across sources merge into one channel with several `StreamCandidate`s. The preferred source (Settings › Live TV) plays first; the others feed the Stream error fallback (screen 21).

## Sports scores (`SportsFeed`)

**Provider (2026-12-09): ESPN's public site API, unofficial (VERIFY: undocumented, may change or be limited without notice).** The app never calls ESPN: the Shasha sports proxy (`server/sports-proxy`) asks ESPN, turns the answers into Shasha's own format (v2) and caches them; `ShashaSports` in core reads only that format. All ESPN knowledge (endpoints, league list, status codes, clock text) is in `server/sports-proxy/src/espn.js`.

- Routes: `/v2/day?date&tz`, `/v2/game?id`, `/v2/table?league`, `/v2/scorers?league`, `/v2/rounds?league`, `/v2/round?league&id`, `/v2/team?id`, `/v2/teams?league|q`.
- Ids: game `"<sport>/<league>:<event>"`, league `"soccer/eng.1"`, team `"soccer:<id>"` for football (one id across all competitions) and `"<sport>/<league>:<id>"` for other sports.
- Football comes from ESPN's `soccer/all` board, filtered to an allow-list of leagues; any other league answers 400.
- Rounds are blocks of match dates (weekend Fri–Mon, midweek Tue–Thu, id `YYYYMMDD-YYYYMMDD`), because ESPN has no matchday numbers; the app shows them as "12–14 Dec".
- Not covered by ESPN and dropped: UAE, Qatar, Egypt and Morocco leagues, handball, volleyball.
- Cache: live 30 s, quiet day 10 min, tables/teams 1 h, a finished game for good; a stale copy is served when ESPN fails.

**Which channel shows a game** (`GameChannelRanker`, rules from Aurora TV): the whole stored guide is searched for entries naming the teams around kick-off (title or description, both teams = confirmed), channels named after the game are confirmed too, and channels named after the competition's broadcasters are guesses. Ties follow the profile's remembered channel for the competition, its languages, then picture quality. Staying 2 minutes on a game's channel remembers it.
A channel's guide id country decides *Likely* guesses where the rights table (`Rights`) covers that country; elsewhere the broadcaster name words do.
Teams are also looked for by their names in other languages, from Wikidata through the proxy (`/v2/names`, cached a month; kept on the TV for good).

No provider is chosen. Define an interface returning `SportsEvent` (id, sport, competition, home/away names + colors, scores, status live/scheduled/finished, clock text, start time, key events). Poll live events every 30 s while the Sports screen or alerts are active, 5 min otherwise. Link events to channels through `ChannelMatcher` using EPG titles containing both team names within ±30 min of kick-off.

## Channel edits (`ChannelEdits`)

Per-profile overlay on top of provider data, never written back to the source: hidden groups/channels, custom names, custom numbers, group order, merges, custom logo, manual guide match. Keyed by a stable channel key: `tvg-id` if present, else `sourceId + normalized name`. Survives playlist refreshes; when a key disappears, keep the edit for 30 days.

## Dead-channel checker (`DeadChannelChecker`)

Background job, never while playing, at most 2 probes at a time, nightly by default. Probe = open the stream, read the HLS playlist or the first 256 KB, 15 s timeout. Results: OK / timeout / HTTP 4xx (removed, not in plan) / audio only / freezes (no new segments in 20 s). Store last-OK date. Optional auto-hide (Settings). Respect Xtream `max_connections`: skip probing while the account is at its limit.

## Match day rules (`MatchDayRules`)

Input: followed events in priority order + event stream from `SportsFeed`. Switch triggers (user-selectable): goal, red card, penalty, big chance, kick-off, final minutes of a close game (|score diff| ≤ 1 and minute ≥ 85). Do not switch away from the current game during its own final 5 minutes if close. Return to the previous game after the replay window (default 40 s) unless the user interacted. Rate-limit: max one automatic switch per 90 s.

## Search index (`SearchIndex`)

In-memory prefix index over channel names, EPG titles (now + next 24 h), VOD titles; normalized (case, diacritics, Arabic normalization of alef/ya/ta marbuta). Addon search runs in parallel against catalogs that declare `search`, each with its own status shown in the UI.

## Account status (Xtream)

From `user_info`: `status`, `exp_date` (unix), `active_cons`, `max_connections`, `is_trial`. Warn 7 days before expiry (Source health + a Home banner once per day).
