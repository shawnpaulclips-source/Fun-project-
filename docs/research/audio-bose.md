# Bose smart soundbars — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).
Scope: Smart Soundbar 300/600/700/900, Smart Ultra Soundbar, TV Speaker, older SoundTouch-based bars. Tweaks 1–25 from docs/research/TWEAKS.md.

## Summary

- Two control surfaces exist and they do not share an auth model. (a) SoundTouch Web API: HTTP on TCP 8090 with XML bodies, WebSocket notifications on 8080, no auth. Bose published the v1.0 Web API PDF (effective 2026-01-07) as the end-of-life step; cloud shutdown moved to 2026-05-06 [9][12]. (b) Newer Bose Music-app soundbars: local WebSocket `wss://<ip>:8082/?product=...` with subprotocol `eco2`, JSON resources such as `/audio/volume` and `/audio/bass`, gated by a token obtained from a Bose cloud login (Azure AD B2C, then exchanged at id.api.bose.io) [1][3][4].
- Second surface is reverse-engineered, not Bose-documented. pybose states it is unofficial and was derived from app traffic [1]. Treat every 8082 endpoint as UNVERIFIED until checked against a real device.
- Strongest reachable set: volume, mute, bass, treble, center, height, subwoofer gain, surround, avSync, audio mode, auto volume, CEC mode, sources, power, now-playing, Bluetooth source/sink listing (names from pybose) [2][3].
- Biggest gaps: no source found for numeric ranges on most 8082 audio settings, for read-back response bodies on 8082, for dialogue-boost values, for an eARC mode setting, for digital output delay, for simultaneous TV-speaker + Bluetooth output, or for any named Bose equivalent of Q-SYMPHONY / WOW Orchestra / Acoustic Center Sync.
- Phone-side auth on 8082 requires a Bose account. Local control then works without internet, but the initial login and token refresh go to Bose cloud [4].
- Pre-existing pointer correction: the Home Assistant repository is `cavefire/Bose-Homeassistant`. `cavefire/hass-bose` returned 404 [7].

## Tweak matrix

Reach key: yes = reachable over LAN with no cloud step (SoundTouch 8090 only); partial = LAN reachable but the token comes from a Bose cloud login, or only the method name is sourced; no = no source found.
Auth key: none = SoundTouch 8090/8080; cloud-oauth = Bose account JWT used on 8082.
Years/FW: no firmware-version mapping was found for any endpoint. Region: no source found for regional differences.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | sound_mode | partial | 8082 `/audio/mode`: GET reads, POST writes `{"value": mode}` (pybose `get_audio_mode`/`set_audio_mode`). SoundTouch 8090: no sound-mode endpoint found; `/audiodspcontrols` is capability-gated with no example. | `POST wss/8082 /audio/mode {"value":"<MODE>"}`. Response shape `AudioMode {persistence, value, properties{supportedPersistence, supportedValues}}` [5]. Exact mode strings: no source found. | Enumerated per device via `properties.supportedValues`. Named modes (Movie/Music/Voice): no source found. Dialogue is a separate toggle, see row 5. | cloud-oauth | Bose Music-app era (2020+ soundbars). FW: no source found. | read+write (GET `/audio/mode`) | Unknown. | Unsupported. Sound mode is not a documented HDMI/CEC or keypress function. | [1][3][5] | UNVERIFIED |
| 2 | volume | partial | 8082 `/audio/volume` GET and PUT (pybose). SoundTouch 8090 `GET /volume`, `POST /volume` with `<volume>N</volume>`. | 8082: `PUT {"value": N}` [3]. 8090: `POST /volume` body `<volume>50</volume>`; response `<volume deviceID=...><targetvolume/><actualvolume/><muteenabled/>` [8]. | 8082: integer, min/max in response `AudioVolume` [5]. 8090: no numeric range stated [8]. | 8082 cloud-oauth; 8090 none | 8090: SoundTouch family, cloud shutdown 2026-05-06 [12]. | read+write | Speaker emits `/audio/volume/increment` and `/decrement` subscription events (pybose lists them) [3]. | 8090 fallback: `keyseq:VOLUME_UP`, `keyseq:VOLUME_DOWN` via POST /key [8]. 8082: unsupported. | [1][3][5][8] | UNVERIFIED |
| 3 | mute | partial | 8082: `PUT /audio/volume {"muted": bool}` (pybose `set_audio_volume_muted`). 8090: `muteenabled` in `/volume` response; write path no source found. | `PUT /audio/volume {"muted": true}`. | boolean | cloud-oauth (8082) | as row 2 | read+write on 8082 (`muted` in GET). 8090 read only. | none noted | unsupported | [3][5][8] | UNVERIFIED |
| 4 | audio_output | no | No source found for a TV-speaker / ARC / eARC / Bluetooth output selector. `/system/sources` and `/content/playbackRequest` select playback sources, not output targets [3]. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [3] | UNVERIFIED |
| 5 | dialogue_enhance | partial | 8082 `/audio/dialogBoost` appears in pybose method list only; no read/write body or values found [2]. Bose support describes an app toggle, "AI Dialogue Mode" on Smart Ultra, that turns off on standby, power-off, or input change [15]. | `/audio/dialogBoost` request/response: no source found. | Values: no source found. | cloud-oauth | Smart Ultra documents AI Dialogue Mode [15]. Soundbar 900 page says no AI Dialogue Mode [15]. Soundbar 700: no source found. | Unknown. | Auto-off on standby, power-off, input change [15]. | unsupported | [2][15] | UNVERIFIED |
| 6 | auto_volume | partial | 8082 `/audio/autoVolume` GET; PUT `{"value": v}` (pybose). | `PUT /audio/autoVolume {"value":"AUTO"}`. | Comment in pybose lists `NORMAL`, `AUTO` [5]. | cloud-oauth | Bose Music-app era. | read+write | none noted | unsupported | [3][5] | UNVERIFIED |
| 7 | drc_night | no | No source found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 8 | eq_bands | partial | 8082 `/audio/eqSelect` (pybose lists path). Selects preset EQ. pybose wishlist says equalizer not implemented [1]. Band count/frequencies: no source found. | `/audio/eqSelect`: body no source found. | Examples: `EQ_OFF`, `EQ_RETAIL_A`, `EQ_RETAIL_B`, `EQ_AIQ_A` [5]. | cloud-oauth | Bose Music-app era. | read (`supportedModes`, `storedEQValid`) [5] | none noted | unsupported | [1][2][5] | UNVERIFIED |
| 9 | bass | yes (8090) / partial (8082) | 8090: `GET /bass`, `POST /bass` body `<bass>N</bass>`; range from `GET /bassCapabilities` (`bassMin`, `bassMax`, `bassDefault`) [8]. 8082: `/audio/bass` GET; POST `{"value": N}` (pybose) [3]. | 8090 GET `/bass` → `<bass deviceID=...><targetbass/><actualbass/></bass>` [8]. | 8090: runtime from `/bassCapabilities`; numeric values not stated [8]. 8082: `Audio` type with int `min`, `max`, `step`; values per device, not verified [5]. | none (8090); cloud-oauth (8082) | 8090 SoundTouch family. 8082 Bose Music-app era. | read+write | none noted | 8090 fallback: none found. | [3][5][8] | UNVERIFIED |
| 10 | treble | partial | 8082 `/audio/treble` (pybose). 8090: tone controls under `/audioproducttonecontrols`, capability-gated, no XML example [8]. | 8082 POST `{"value": N}` [3]. | per-device `Audio` min/max/step [5]; numeric no source found. | cloud-oauth (8082); none (8090) | as row 9 | read+write | none noted | unsupported | [3][5][8] | UNVERIFIED |
| 11 | balance | no | 8090 `GET/POST /balance` exists but only for stereo pairs; SoundTouch 10 range shown as -7..7. POST must go over WS 8080 with `<balanceSet>`, since HTTP POST hangs [8]. No soundbar balance source found on 8082 [2][3]. | Soundbar: no source found. | Stereo pair example only [8]. | none (8090, stereo pair) | SoundTouch 10 pair. | read (GET `/balance`); write via WS 8080 only | Blocks in deep standby, short timeout required [8]. | unsupported | [8] | UNVERIFIED |
| 12 | virtual_surround | partial | 8082 `/audio/surround` listed (pybose `AUDIO_SETTINGS`). Meaning is unclear: pybose lists it next to center/height/subwooferGain, which look like speaker-level controls, so it may be a surround level rather than a virtualizer [3]. | `POST /audio/surround {"value": N}` [3]. | no source found. | cloud-oauth | Bose Music-app era. | read+write | none noted | unsupported | [3] | UNVERIFIED |
| 13 | atmos | no | No source found for an Atmos on/off or passthrough setting. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 14 | digital_out_format | partial | 8082 `/audio/format` listed in pybose method list; body and values not found [2]. `/audio/contentType` (`UNSPECIFIED`, `AUDIO`, `VIDEO`) is a separate endpoint [5]. | `/audio/format` request/response: no source found. | `AUDIO_FORMAT_UNKNOWN` (example only) [5]. | cloud-oauth | Bose Music-app era. | read (assumed) | unknown | unsupported | [2][5] | UNVERIFIED |
| 15 | earc_mode | no | No source found for an eARC on/off/auto control. Nearest is CEC mode, row 25 notes and the CEC section. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [14] | UNVERIFIED |
| 16 | av_sync | partial | 8082 `/audio/avSync` GET; POST `{"value": N}` (pybose `AUDIO_SETTINGS`) [3]. 8090: `/audiodspcontrols` mentions video sync delay, capability-gated, no example [8]. | `POST /audio/avSync {"value": N}` [3]. | Units and range: no source found. | cloud-oauth (8082) | Bose Music-app era. | read+write | none noted | unsupported | [3][8] | UNVERIFIED |
| 17 | digital_out_delay | no | No source found. `/audio/rebroadcastLatency/mode` (pybose) is a rebroadcast/Bluetooth latency mode, not a digital output delay [2][3]. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [2][3] | UNVERIFIED |
| 18 | room_calibration | partial | 8082 `/adaptiq` is listed in pybose subscription resources only; no write endpoint found [3]. `/accessories/playTones` is the tone-playback path used by calibration in pybose's list [3]. ADAPTiQ start/results mechanics: no source found. | Subscription only. | no source found. | cloud-oauth | Bose Music-app era. | unknown | Calibration plays tones through the speakers. Likely disruptive but unverified. | unsupported (run ADAPTiQ in Bose app) | [2][3] | UNVERIFIED |
| 19 | adaptive_sound | no | No source found for a separate adaptive/AI sound mode. Dialogue AI is row 5. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [15] | UNVERIFIED |
| 20 | bt_audio_device | partial | 8082 Bluetooth methods listed by pybose README and AvailableMethods: `/bluetooth/source/list`, `/status`, `/connect`, `/disconnect`, `/remove`, `/scan`, `/pair`, `/volume`; and `/bluetooth/sink/*` (`status`, `list`, `connect`, `disconnect`, `remove`, `pairable`, `macAddr`). Which direction is which: pybose README calls them source/sink without defining them [1][2]. | `/bluetooth/source/list`: no source found for body. | no source found. | cloud-oauth | Bose Music-app era. | read (list/status) | Scan and pair can change pairing state. | unsupported | [1][2] | UNVERIFIED |
| 21 | bt_dual_audio | no | `/bluetooth/source/volume` is listed (pybose) [2]. Simultaneous TV-speaker and Bluetooth output: no source found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [2] | UNVERIFIED |
| 22 | headphone_volume | no | No source found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 23 | audio_description | no | No source found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 24 | placement_eq | partial | 8082 `/audio/mountOrientation` listed in pybose method list (wall/stand compensation likely; values not found) [2]. | `/audio/mountOrientation` request/response: no source found. | no source found. | cloud-oauth | Bose Music-app era. | unknown | Mount change without setting it can mis-EQ. Unverified. | unsupported | [2] | UNVERIFIED |
| 25 | channel_levels | partial | 8082 `/audio/subwooferGain`, `/audio/center`, `/audio/height`, `/audio/surround`: GET, POST `{"value": N}` (pybose). `/audio/subwooferPolarity`: GET, PUT `{"value": ...}`; values `POLARITY_IN_PHASE`, `POLARITY_OUT_OF_PHASE` [3][5]. | `POST /audio/subwooferGain {"value": N}` [3]. | Per-device `Audio` min/max/step [5]; numeric no source found. | cloud-oauth | Bose Music-app era. | read+write | none noted | unsupported | [3][5] | UNVERIFIED |

## TV + soundbar combo modes

- **Q-SYMPHONY / WOW Orchestra / Acoustic Center Sync equivalents:** no source found for a Bose equivalent or any Bose documentation of TV-brand audio-sync modes.
- **Multiroom and stereo:** SoundTouch 8090 has `/getZone`, `/setZone`, `/addZoneSlave`, `/removeZoneSlave` listed as implemented, with no body examples [8]. Stereo pair balance is `/balance` [8]. Soundbar grouping is mentioned in a support-search summary (Soundbar 700 groupable), no source fetched [16].
- **Surround speakers:** pybose exposes `/audio/center`, `/audio/height`, `/audio/surround`, `/audio/subwooferGain`, `/audio/subwooferPolarity` [3]. These are the knobs a combo would need. Whether the soundbar accepts them while a Bose surround kit is attached: no source found.
- **Interop with other vendors' TV modes:** no source found.

## HDMI-CEC / eARC behaviour

- **CEC setting:** Bose app, Settings → My Bose → Power → HDMI Power and Audio → "Turn HDMI-CEC on or off." Default is on. Options 2–7 handle older TVs, missing power-on, audio not routed to the bar, audio lost on reconnect, and TVs that turn back on [14].
- **Local CEC control:** `GET /cec` and `PUT /cec {"mode": ...}` [3]. Mode values: no source found beyond the app menu options above.
- **TV-driven volume:** Bose support says CEC lets the TV remote handle soundbar power and volume on the Lifestyle Ultra, and that HDMI-CEC is often on by default [17]. The support pages do not describe the protocol mechanics of TV-driven volume [14].
- **eARC/ARC:** a Bose support search summary says Dolby Atmos requires a High-Speed HDMI cable into the TV's ARC or eARC port [17]. Not fetched directly. eARC-specific volume behaviour: no source found.
- **What the phone can read:** `GET /audio/volume` (8082) or `GET /volume` (8090) returns the current level and mute state [5][8]. pybose subscribes to `/audio/volume/increment` and `/decrement` [3], which implies the speaker pushes volume-step events when volume changes from any source, including the TV remote. That is an inference from the subscription list, not a documented behaviour. Verify on device.
- **CEC-driven power:** `GET /system/power/control` and `POST {"power": "ON"|"OFF"}` on 8082 [3]. Interaction with CEC power sequencing: no source found.

## Protocol notes

**SoundTouch family (8090 / 8080)**
- HTTP on TCP 8090, XML bodies, `GET` and `POST` [8][9]. Bose's SoundTouch 300 port table lists 8090/TCP HTTP for SoundTouch/Bose Music, 8080–8085 (PC) or 8085–8089 (Mac) TCP/UDP for HTTP and DLNA [13]. Port 8082 is not in Bose's table [13].
- WebSocket notifications on 8080 [8][9]. The `gabbo` protocol name is required on some WebSocket requests [8]. `POST /key` uses `sender="Gabbo"` [8].
- Key request: `<key state="press" sender="Gabbo">PLAY</key>` then `release`. States are `press`, `release`, `repeat`. Names and attributes are case-sensitive [8].
- Source selection: `POST /select` with `<ContentItem source="..."><itemName>...</itemName></ContentItem>` [8].
- Known gaps: `/balance` POST hangs over HTTP [8]. Some endpoints are capability-gated via `GET /capabilities` [8].
- Lifecycle: Bose announced end-of-life in 2025 and moved cloud shutdown to 2026-05-06. Post-shutdown the app is local-only. Presets, TuneIn/Pandora browsing, and stereo pairing with SoundTouch 10 stop [12]. Bose published the API PDF (v1.0, 2026-01-07) [9][10]. The "open source" framing in press coverage refers to the documentation, not to Bose releasing code [10]. The API doc lists four sub-pages (speaker, system, endpoints overview, pairing and operation flow) that were not fetched [12].

**Bose Music-app soundbars (8082)**
- Endpoint: `wss://{host}:8082/?product=Madrid-iOS:31019F02-F01F-4E73-B495-B96D33AD3664`, subprotocol `eco2` [3]. Note: the product string and TLS mode come from pybose source; behaviour on other firmware: no source found.
- REST-style requests carry a header `token: <access_token>` [3]. Whether the WebSocket carries the same header: no source found.
- Resources are JSON. Writes are `PUT` or `POST` with `{"value": ...}` or named fields [3].
- Discovery: pybose has `BoseDiscovery.py` [6]. Details not fetched.
- Auth flow (pybose `BoseAuth.py`) [4]:
  1. Azure AD B2C at `https://myboseid.bose.com`, tenant `boseprodb2c.onmicrosoft.com`, policy `B2C_1A_MBI_SUSI`, client ID `e284648d-3009-47eb-8e74-670c5330ae54`. PKCE, redirect `bosemusic://auth/callback`.
  2. Two `SelfAsserted` POSTs (email, then password), then code from a 302 `Location` header, then token request.
  3. Exchange the Azure `id_token` at `https://id.api.bose.io/id-jwt-core/idps/aad/B2C_1A_MBI_SUSI/token` with `grant_type: "id_token"` and headers `X-ApiKey` (public constant in pybose), `X-Api-Version: 1`, `X-Software-Version: 1`, `X-Library-Version: 1`.
  4. Result: Bose control JWT plus refresh token and person ID. Validity is read from the `exp` claim without signature verification [4].
  5. Refresh: Azure refresh grant at `.../B2C_1A_MBI_SUSI/oauth2/v2.0/token`, then exchange again. HTTP 400/401/403 requires full re-login [4].
  - Nothing is persisted by pybose. The caller must store the token and Azure refresh token [1][4].
- Error classes in pybose: `BoseAuthRejectedError`, `BoseAuthUnavailableError`, `BoseLoginError`, `BoseLoginRejectedError` [1].
- Device support per the Home Assistant README: Smart Soundbar 300/500/600/700/900, Smart Ultra Soundbar, plus speakers and Music Amplifier [7]. Per-model endpoint availability: no source found.

**Phone-side constraints**
- Auth on 8082 needs a Bose account and internet at login and refresh only. Local calls then use the cached token.
- The Bose public API key and product string are embedded in a public library. They are not secrets, and the app should not present them as such.
- No SoundTouch auth exists on 8090. The phone must be on the same LAN and reach port 8090 directly.

## Sources

[1] cavefire/pybose README — https://github.com/cavefire/pybose (port 8082 websocket, JWT token lifecycle, error classes, method list, unimplemented EQ/bass/surround wishlist)
[2] cavefire/pybose AvailableMethods.txt — https://raw.githubusercontent.com/cavefire/pybose/main/AvailableMethods.txt (full 8082 resource paths including /audio/*, /adaptiq, /cec, /bluetooth/*)
[3] cavefire/pybose pybose/BoseSpeaker.py — https://raw.githubusercontent.com/cavefire/pybose/main/pybose/BoseSpeaker.py (wss URL and eco2 subprotocol, token header, audio settings, mode, CEC, source, power, now-playing, transport control)
[4] cavefire/pybose pybose/BoseAuth.py — https://raw.githubusercontent.com/cavefire/pybose/main/pybose/BoseAuth.py (B2C login, id_token exchange, refresh flow, stored state)
[5] cavefire/pybose pybose/BoseResponse.py — https://raw.githubusercontent.com/cavefire/pybose/main/pybose/BoseResponse.py (response type shapes for AudioMode, Audio min/max/step, AudioVolume, EqSelect, polarity, autoVolume and contentType values)
[6] cavefire/pybose package tree — https://github.com/cavefire/pybose/tree/main/pybose (module list: BoseAuth, BoseCloudResponse, BoseDiscovery, BoseResponse, BoseSpeaker, __init__)
[7] cavefire/Bose-Homeassistant README (supported model list) — https://github.com/cavefire/Bose-Homeassistant
[8] gesellix Bose-SoundTouch API endpoint reference — https://gesellix.github.io/Bose-SoundTouch/docs/reference/API-ENDPOINTS/ (SoundTouch 8090 endpoints, /key, /volume, /bass, /bassCapabilities, /balance, /audiodspcontrols capability gating)
[9] jaas666/bose-soundtouch-web-api README — https://github.com/jaas666/bose-soundtouch-web-api (community Markdown of Bose Web API v1.0, effective 2026-01-07, ports 8090 and 8080, sample volume POST)
[10] It's FOSS, Bose SoundTouch end-of-life and public API — https://itsfoss.com/news/bose-soundtouch-api/ (API documentation published; not a code release)
[11] Hackaday, 2026-01-09 — https://hackaday.com/2026/01/09/bose-soundtouch-smart-speakers-get-an-open-source-lifeline (press summary; search-surfaced, not fetched)
[12] gesellix, Bose SoundTouch community tools — https://gesellix.github.io/Bose-SoundTouch/docs/analysis/bose-soundtouch-community-tools/ (cloud shutdown 2026-05-06, local-only app after shutdown, lost features, Web API PDF referenced)
[13] Bose support, SoundTouch 300 network ports — https://support.bose.de/article/soundtouch-300-network-ports-used-by-bose-wi-fi-speakers (8090 TCP HTTP; 8080–8085 PC / 8085–8089 Mac range; 17008; no 8082 listed)
[14] Bose support, HDMI-CEC Power and Audio Settings — https://support.bose.co.uk/article/ssb-soundbar-hdmi-power-and-audio-settings (CEC on/off, default on, options 2–7)
[15] Bose support, Dialogue mode on/off — https://support.bose.com/s/article/susb-soundbar-turning-dialogue-mode-on-or-off---ka08c000001pxgyaau (AI Dialogue Mode toggle, auto-off on standby, power-off or input change; search-surfaced, not fetched). Soundbar 900 "no AI Dialogue Mode" statement from a Bose Smart Ultra product page search summary, not fetched.
[16] Bose support, Smart Soundbar 700 grouping — search summary only, no direct URL retained.
[17] Bose support, Lifestyle Ultra remote and CEC; Smart Ultra CEC troubleshooting; Smart Soundbar Atmos cable requirement — https://bose.co.uk/en_gb/support/articles/HC2842/productCodes/SSB-SOUNDBAR/article.html (search-surfaced summary, not fetched in full)
[18] Bose SoundTouch EOL page — https://bose.com/soundtouch-end-of-life (returned HTTP 403 when fetched; not used as a source)

Notes on sources:
- No fetch of the official Bose SoundTouch Web API PDF (assets.bosecreative.com) was successful in this pass. Endpoint details come from the gesellix reference [8] and the community Markdown conversion [9].
- No device-side verification was performed. Every row is UNVERIFIED.
