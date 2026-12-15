# Casting & companion

Phones and computers on the same network control the TV app and send things to it.

| Method | Where | Status |
|---|---|---|
| **Shasha Connect** (own protocol + web companion) | All devices | Primary — milestone 12 |
| **Google Cast** (Cast Connect receiver) | `google` flavor (Android TV, Google TV) | Milestone 12 |
| **DLNA / UPnP renderer** | All devices | Stretch, feature flag |
| AirPlay | — | Not possible on Android TV; shown as unavailable in the Cast hub |

## 1. Shasha Connect

`platform/CastServer` — Ktor (CIO) server inside the app while it is running.

- **Transport:** HTTP + WebSocket on a LAN port (default 8571, next free if taken). Keep a foreground-safe lifecycle: run while the app is visible; optionally keep listening for a short time in the background on devices that allow it.
- **Discovery:** advertise `_iptvconnect._tcp` with `NsdManager` (mDNS). Always show a **QR code** `http://<tv-ip>:<port>/pair?code=<pairing>` plus a 4-digit code (Welcome, Cast hub, Sources, onboarding QR panels).
- **Pairing:** phone opens the URL, confirms the code → server issues a device token (hashed at rest, listed and revocable in the Cast hub). New devices need approval per Settings (default: ask with PIN). Kids profile: casting off by default.
- **Companion web app:** static files in `app/src/main/assets/web/` — Remote, Send, Now playing (`08-03…08-05`), desktop sender (`08-06`). Plain HTML/CSS/JS, works in mobile Safari and Chrome. Also powers "Set up from my phone" in onboarding (fills the focused field on the TV).

### WebSocket messages (JSON)

| Direction | Type | Payload |
|---|---|---|
| phone → TV | `key` | `{ key: "up\|down\|left\|right\|ok\|back\|home\|options\|play\|blue\|yellow\|chUp\|chDown\|digit", value?, longPress? }` |
| phone → TV | `text` | `{ text }` — fills the focused text field |
| phone → TV | `send` | `{ kind: "video\|m3u\|addon\|xtream\|subtitle", url?, server?, user?, pass?, title?, startAt? }` |
| phone → TV | `fileOffer` | `{ name, size, mime }` → TV streams the file from the sender via HTTP range requests (nothing is uploaded) |
| phone → TV | `control` | `{ action: "seek\|pause\|resume\|volume\|channel\|tracks", value? }` |
| TV → phone | `state` | `{ screen, playing: { title, position, duration, source, live, audio, subs }, queue: [...] }` every 1 s while playing |
| TV → phone | `castResult` | `{ id, result: "playing\|queued\|declined\|needsApproval" }` |

`send` shows the **Incoming cast** toast (`08-02`) unless the device is trusted and nothing is playing. Credentials sent from the phone go straight into the secret store; never echo them back.

## 2. Google Cast (google flavor)

Use **Cast Connect** so the Android TV app itself is the receiver: add `play-services-cast-tv`, register a receiver application in the Google Cast SDK Developer Console with the app's package name (**VERIFY**: console setup, a Web Receiver fallback is required by Google for devices without the app), handle `LOAD` intents in the player, and map Cast media metadata to our Player. Senders: any Cast-enabled Android/Chrome app, and the "Cast" button in our phone companion when the phone has a Cast-capable browser. Not available in the `aosp` flavor (Fire TV has no Play Services).

## 3. DLNA / UPnP renderer (stretch)

Advertise a MediaRenderer via SSDP; implement AVTransport (`SetAVTransportURI`, `Play`, `Pause`, `Seek`, `Stop`, `GetPositionInfo`) and RenderingControl (volume). Same approval flow. Needs `CHANGE_WIFI_MULTICAST_STATE` and a `WifiManager.MulticastLock` while listening.

## 4. Send to phone

From the player quick menu: hand the current stream URL + position to a connected phone (`handoff` message); the phone page opens it in its own player when possible.
