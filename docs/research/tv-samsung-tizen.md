# Samsung Tizen TVs (2020–2026) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Four local-network surfaces exist and none is officially documented by Samsung: (a) the Samsung remote WebSocket on 8001/8002 (key injection, app launch, token pairing); (b) IP Control, an HTTPS JSON-RPC service on 1516 (1515 on 2019 models) that must be enabled on the TV as "IP Remote"; (c) UPnP RenderingControl (volume/mute) on 9197 or 7676; (d) an on-TV Tizen app (Samsung Tizen Local Agent on 8765), which is the only route that can reach the Tizen web audio/TV APIs.
- SmartThings cloud is the only source found for picture mode, sound mode, Filmmaker Mode and input source with a documented capability name. Its personal access tokens expire 2026-12-15, the day after this research date, and the replacement is a paid plan ([18]).
- Auth: WebSocket and IP Control both use a pairing token obtained by pressing Allow on the TV. The WebSocket token rides in the query string on wss/8002 only. SmartThings uses cloud OAuth or PAT. The on-TV agent uses a 6-digit PIN in a 60-second pair mode, then a bearer token.
- Strengths: volume, mute, keys, power-on and input switching have multiple local routes. IP Control exposes absolute volume (0–100), mute state, speaker output and read-only picture/sound state.
- Gaps: no local source found for any of the sound DSP features (dialogue enhance, auto volume, EQ, Atmos, eARC, digital output format, delay, Bluetooth, placement EQ, channel levels) on the TV itself. No local write source found for white balance, gamma, local dimming, tone mapping, HDMI black level, VRR, eye comfort, ambient sensor or reset. Almost everything in the picture write set is UNVERIFIED.
- Reach totals across all 50 tweaks: yes 0, partial 14, no 36. Nothing is confirmed on hardware in this pass; the Status column is UNVERIFIED for every row.
- Firmware breakage is routine: the art-mode WebSocket was removed and returned on some firmware ([27]); IP Control is absent on many older models ([15]); the 2019 TLS stack needs SECLEVEL=0 ([16]).

## Tweak matrix

Reach key: `partial` = a local or cloud route with a documented name, conditional on IP Remote being on, pairing, model and firmware. `no` = no route found in this pass.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | partial | Write: SmartThings `custom.soundmode` → `setSoundMode(mode)`, mode must be in `supportedSoundModes`. Read: IP Control `getTVStates` (sound mode field, read-only). Local write via WebSocket `com.samsung.tv.mobilebff` `set.settings.data` is unverified. | SmartThings: capability `custom.soundmode`, command `setSoundMode`, args `["standard"]` → no response shape sourced. IP Control: method `getTVStates` → response shape not sourced. | Legacy SmartThings enum: `clear voice`, `movie`, `music`, `standard`, `unknown`. Real list is per-TV `supportedSoundModes`. Translated names: Standard, Amplify. | Write: cloud-oauth. Read: pairing-token. | Cloud path on all SmartThings TVs. Local read on models that run IP Control. | Read via `soundMode`/`SOUND_MODE` attribute ([7][8]) | Community reports SmartThings sound-mode commands accepted with empty/null payloads ([10] search snippet) | unsupported (no confirmed local write) | [7][8][9][12][14] | UNVERIFIED |
| 2 | `volume` | partial | IP Control JSON-RPC method `directVolumeControl` (absolute). Fallbacks: WebSocket remote key `KEY_VOLUP`/`KEY_VOLDOWN`; UPnP RenderingControl GetVolume/SetVolume on 9197. SmartThings `audioVolume`. | WebSocket: `{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"KEY_VOLUP","Option":"false","TypeOfRemote":"SendRemoteKey"}}` ([3][5]). IP Control request/response shape: not sourced. | IP Control 0–100 step 1 ([14]). WebSocket: one step per key, no range. SmartThings: integer 0–100 (`int(volume*100)` in HA code) ([8]). | IP Control: pairing-token. WebSocket: pairing-token. UPnP: none for reads, gated writes on some models ([25]). SmartThings: cloud-oauth. | 2020+ with IP Remote on. UPnP 9197 reported on several models; one model rejects SetVolume with 501 ([25]). | Yes via `getTVStates` volume and `getVideoStates` ([14]). Keys are write-only. UPnP GetVolume ([25]). | Key injection has no feedback. UPnP RenderingControl appears several seconds after power-on ([25]). | keyseq:KEY_VOLUP / KEY_VOLDOWN (step only, no absolute) | [2][3][5][8][14][25] | UNVERIFIED |
| 3 | `mute` | partial | IP Control: read `muteControl`; write method not named in sources (HA integration reads then writes opposite explicit state). Enum values `muteOn`/`muteOff` observed in standby ([16]). WebSocket `KEY_MUTE` toggles only. SmartThings `audioMute` `mute`/`unmute`. | WebSocket: `params.DataOfCmd = "KEY_MUTE"` with the same envelope as row 2 ([3]). IP Control read: method `muteControl` ([14]), response shape not sourced. | `muteOn`, `muteOff` (IP Control, [16]). SmartThings `muted`/`unmuted`/`unknown` ([7]). | IP Control: pairing-token. WebSocket: pairing-token. SmartThings: cloud-oauth. | As row 2. | Yes on IP Control via `muteControl` and `getTVStates` ([14]). Key path has none. SmartThings `mute` attribute ([8]). | KEY_MUTE toggles, so mute and unmute both send the same key on key-only setups ([26] search snippet). | In standby, `mute` changed from `muteOff` to `muteOn` while the TV was off ([16]). | keyseq:KEY_MUTE (toggle, no read) | [3][7][8][14][16][26] | UNVERIFIED |
| 4 | `audio_output` | partial | IP Control `speakerSelect` with values `External` / `Internal` ([16]). TheFab21/Amirul forks report "TV speaker, external, or Q-Symphony" selection via IP Control or SmartThings ([13]). SmartThings audio output capability name not found. | IP Control: `speakerSelect` in state payload; write method not sourced. | `Internal` (TV speaker), `External` (HDMI ARC/eARC or optical). Q-Symphony when a Samsung soundbar is paired ([13]). | pairing-token (IP Control); cloud-oauth (SmartThings). | IP Control on models that run it. Q-Symphony needs a compatible soundbar ([17]). | Read: `speakerSelect` ([16]). | Changing output can silence TV speakers; not verified. | unsupported (no confirmed local write) | [13][16][17] | UNVERIFIED |
| 5 | `dialogue_enhance` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 6 | `auto_volume` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 7 | `drc_night` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 8 | `eq_bands` | no | TV speaker EQ: no source found. Soundbar EQ is SmartThings-only on `:1516` soundbars ([17]). | n/a | n/a | n/a | Soundbars only, SmartThings path | n/a | n/a | unsupported (TV); soundbar via SmartThings | [17] | UNVERIFIED |
| 9 | `bass` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 10 | `treble` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 11 | `balance` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 12 | `virtual_surround` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 13 | `atmos` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 14 | `digital_out_format` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 15 | `earc_mode` | no | no eARC setting found in any source. Audio output selection is the closest route (row 4). | n/a | n/a | n/a | n/a | n/a | Output change may silence TV speaker ([13], unverified) | unsupported | [13] | UNVERIFIED |
| 16 | `av_sync` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 17 | `digital_out_delay` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 18 | `room_calibration` | no | no source found. Samsung "Sound Optimization" not found in any source. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 19 | `adaptive_sound` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 20 | `bt_audio_device` | no | no source found for TV-side Bluetooth. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 21 | `bt_dual_audio` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 22 | `headphone_volume` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 23 | `audio_description` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 24 | `placement_eq` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 25 | `channel_levels` | no | Subwoofer level on soundbars is SmartThings-only ([17]). TV channel levels: no source found. | n/a | n/a | n/a | Soundbars only | n/a | n/a | unsupported (TV) | [17] | UNVERIFIED |
| 26 | `picture_mode` | partial | Write: SmartThings `custom.picturemode` → `setPictureMode(mode)` from `supportedPictureModes` ([8][9]). On some 2025 models: `samsungvd.pictureMode` → `setPictureMode` with a mode ID such as `modeDynamic` ([11]). Local read/write: WebSocket `com.samsung.tv.mobilebff` `get.settings.data`, layer `s/setting.layer.picturemode` (decompiled firmware, not yet run on TV, [12]). IP Control reads picture mode in `getTVStates` ([14]). | SmartThings example from [11]: `"arguments":["modeDynamic"]`. mobilebff: `get.settings.data` returns 22 layers ([12]); response shape beyond that not sourced. | Names: Dynamic, Standard, Eco, Movie, FilmMaker (mobilebff, [12]); Natural, Dynamic, Standard, Movie translated by HA ([9]); IDs: `modeDynamic`, `modeEco`, `modeFilmmakerMode`, `modeMovie`, `modeStandard` ([11]). Per-input lists differ: 5 modes on TV input, 4 on HDMI ([12]). | SmartThings: cloud-oauth. Local: pairing-token. | 2020+ on SmartThings; 2025 S95F (Tizen 9.0) needs `samsungvd` path ([11]). mobilebff seen on 2024–2025 Frame firmware ([12]). | Read yes via `pictureMode` and `supportedPictureModes` attributes ([9]). | Setting `Optimised` on Frame in art mode reports as unknown ([9]). Changing mode can change other picture values. | keyseq:KEY_PMODE (key name exists in [2], behavior unverified) | [2][8][9][11][12][14] | UNVERIFIED |
| 27 | `backlight` | partial | IP Control "expert picture calibration" sliders incl. backlight, per fork README ([13]). Read via `getVideoStates` (contrast, brightness, sharpness, color, tint only in sourced list) ([14]). Write method not named. | Read: method `getVideoStates` ([14]). Write: not sourced. | Range not sourced. | pairing-token. | Models that run IP Control; "normal viewing only" per [13]. | Read only, `getVideoStates` lists no backlight ([14]); backlight read unverified. | Calibration sliders may be limited to normal viewing mode ([13]). | unsupported | [13][14] | UNVERIFIED |
| 28 | `contrast` | partial | Read: IP Control `getVideoStates` ([14]). Write: calibration sliders per fork README ([13]). | Read: `getVideoStates` ([14]), shape not sourced. | Range not sourced. | pairing-token. | As row 27. | Read yes via `getVideoStates` ([14]). | Calibration only on normal viewing ([13]). | unsupported | [13][14] | UNVERIFIED |
| 29 | `brightness` | partial | Read: IP Control `getVideoStates` ([14]). Write: calibration sliders per [13]. | As row 28. | Range not sourced. | pairing-token. | As row 27. | Read yes via `getVideoStates` ([14]). | As row 28. | unsupported | [13][14] | UNVERIFIED |
| 30 | `sharpness` | partial | Read: IP Control `getVideoStates` ([14]). Write: calibration sliders per [13]. | As row 28. | Range not sourced. | pairing-token. | As row 27. | Read yes via `getVideoStates` ([14]). | As row 28. | unsupported | [13][14] | UNVERIFIED |
| 31 | `color` | partial | Read: IP Control `getVideoStates` field `color` ([14]). Write: calibration sliders per [13]. | As row 28. | Range not sourced. | pairing-token. | As row 27. | Read yes via `getVideoStates` ([14]). | As row 28. | unsupported | [13][14] | UNVERIFIED |
| 32 | `tint` | partial | Read: IP Control `getVideoStates` field `tint` ([14]). Write: color tone / white balance preset per [13]. | As row 28. | Range not sourced. | pairing-token. | As row 27. | Read yes via `getVideoStates` ([14]). | As row 28. | unsupported | [13][14] | UNVERIFIED |
| 33 | `color_temp` | partial | Color tone preset via IP Control per fork README ([13]). Write method not sourced. | Not sourced. | Presets: not sourced (Cool/Standard/Warm names not confirmed). | pairing-token. | Models that run IP Control. | Not confirmed. | Not confirmed. | unsupported | [13] | UNVERIFIED |
| 34 | `white_balance` | no | No 2/20-point white balance route found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 35 | `gamma` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 36 | `local_dimming` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 37 | `motion_smoothing` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 38 | `noise_reduction` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 40 | `dynamic_contrast` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 41 | `hdmi_black_level` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 42 | `color_gamut` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 43 | `aspect_ratio` | partial | Read: IP Control `getTVStates` field "picture size" ([14]). Keys exist: `KEY_ASPECT`, `KEY_PICTURE_SIZE`, `KEY_4_3`, `KEY_16_9` ([2]). Keys cannot read back. | Key: `{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"KEY_ASPECT","Option":"false","TypeOfRemote":"SendRemoteKey"}}` ([3]). | Read: picture size, value list not sourced. Keys: `KEY_4_3`, `KEY_16_9`, `KEY_ASPECT`, `KEY_PICTURE_SIZE`. | pairing-token. | Models that run IP Control. | Read only ([14]). | Key behaviour per model unverified ([2] says keys "may not work depending on TV model or firmware"). | keyseq:KEY_ASPECT (unverified behaviour) | [2][3][14] | UNVERIFIED |
| 44 | `game_mode` | no | No Game Mode route found. `KEY_GAME` exists in the key list ([2]) but its effect is not documented in any source. | Key `KEY_GAME` (envelope as row 43) ([2][3]). | n/a | pairing-token (key path). | n/a | none | No side effects sourced. | keyseq:KEY_GAME (unverified) | [2][3] | UNVERIFIED |
| 45 | `vrr` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 46 | `filmmaker_mode` | partial | SmartThings only for toggling per [13]: "FILMMAKER MODE and Natural have no dedicated key and are cloud-only." Also `samsungvd.pictureMode` → `modeFilmmakerMode` on 2025 S95F ([11]). Mobilebff lists FilmMaker as a picture mode element ([12]). | SmartThings: `samsungvd.pictureMode` `setPictureMode` with arg `modeFilmmakerMode` ([11]). | `modeFilmmakerMode` ([11]). FILMMAKER MODE missing on HDMI in the mobilebff capture ([12]). | cloud-oauth (SmartThings). | 2025 S95F (Tizen 9.0, `VD-STV-2025`) ([11]). | Read via `pictureMode` attribute on SmartThings ([11]). | Filmmaker Mode lock: changing picture controls may drop out of Filmmaker Mode (not sourced). | unsupported (local) | [11][12][13] | UNVERIFIED |
| 47 | `eye_comfort` | no | No eye-comfort or eco route found. `KEY_ESAVING` exists in the key list ([2]) with no documented behaviour. | Key `KEY_ESAVING` (envelope as row 43) ([2][3]). | n/a | pairing-token (key path). | n/a | none | Unknown. | keyseq:KEY_ESAVING (unverified) | [2][3] | UNVERIFIED |
| 48 | `ambient_sensor` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | no source found. Picture mode list may include DV presets, not confirmed. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 50 | `picture_reset` | no | No reset route found. `KEY_FACTORY` exists in the key list but the sources warn it "may brick/misconfigure the TV" ([2]). Do not map it. | n/a | n/a | n/a | n/a | n/a | Factory key may brick TV ([2]) | unsupported | [2] | UNVERIFIED |

## Protocol notes

### Discovery

- No SSDP or mDNS discovery source was checked in this pass. Discovery by IP is the only route sourced. Use the TV's static IP or DHCP reservation.
- Wake-on-LAN is referenced by the CLI and by [17] for power-on from standby. Port 1516 stops answering when the TV is fully off, so power-on usually needs WOL first ([15]).

### Ports

| Port | Proto | Use | Source |
|------|-------|-----|--------|
| 8001 | ws / http | Remote WebSocket (plain, non-TLS), REST `/api/v2/` device info | [3][4] |
| 8002 | wss / https | Remote WebSocket with token, art-mode channel, IME text input | [4][13] |
| 1515 | HTTPS JSON-RPC (self-signed) | IP Control on 2019 models; `Samsung IP Control Server/1.0` | [15][16] |
| 1516 | HTTPS JSON-RPC (self-signed) | IP Control on 2020+ models | [15][16] |
| 9197 | HTTP SOAP | UPnP RenderingControl (volume/mute), community-reported | [25] |
| 7676 | HTTP | MainTVAgent2 (source/input in one HA thread); RenderingControl fallback on some models | [25] |
| 8765 | WebSocket | On-TV Tizen Local Agent (third-party), 6-digit PIN pairing | [17] |
| 55000 | legacy TCP | Pre-2014 Samsung remote protocol (not in scope) | [1] |

### Pairing flow — WebSocket (remote control)

1. Client opens `ws://<ip>:8001/api/v2/channels/samsung.remote.control?name=<base64 name>` (plain) or `wss://<ip>:8002/api/v2/channels/samsung.remote.control?name=<name>&token=<token>` (secure). Samsung's endpoint is `/api/v2/channels/<endpoint>` ([4]). The name is passed through `helper.serialize_string`, which the samsungtvws helper module encodes; the base64 step was not verified in the code read ([4]).
2. On first connect, the TV shows a prompt. The client waits for a message.
3. If the user allows, the TV sends `ms.channel.connect` with `data.token`. The client stores it ([4]).
4. If the user denies, the TV sends `ms.channel.unauthorized`. samsungtvws raises `UnauthorizedError` ([4]).
5. Reconnect with `token=<value>` in the query on 8002 only. The token is sent only over SSL ([4]).
6. Certificate verification is off on 8002 (`ssl.CERT_NONE`) ([4]).
7. On at least one 2020-era model (UA55DU8300) the TV answered `{"event":"ms.channel.timeOut"}` instead of the token prompt ([28] search snippet, not opened).

### Framing

- Remote keys: JSON envelope `{"method": "ms.remote.control", "params": {...}}`. `params` is `{"Cmd":"Click"|"Press"|"Release","DataOfCmd":"KEY_*","Option":"false","TypeOfRemote":"SendRemoteKey"}` ([3][5]).
- Text input: `TypeOfRemote: "SendInputString"`, text base64 in `DataOfCmd` ([3]).
- Samsung's outer message keys (`ms.channel.connect`, `ms.channel.unauthorized`, `ms.channel.timeOut`) are event names that the client reads from the TV's `event` field ([4]).
- samsungtvws waits `key_press_delay` (default 1.0 s) after each send ([2][4]).

### IP Control (1516 / 1515)

- Transport: HTTPS JSON-RPC POST to `https://<ip>:1516` (or 1515). Self-signed certificate, CN `Samsung IP Control` ([16]). Header `Accept: application/json` is required or the TV returns HTTP 400 ([16]).
- Enable: TV Settings > All Settings > Connection > Network > Expert Settings > IP Remote. Power on, close Samsung Home, display an HDMI picture, then accept the Allow prompt on the TV ([15]).
- Pairing: JSON-RPC `createAccessToken` with no params. Result contains `AccessToken`. Pairing again invalidates the old token ([14][16] search snippets).
- Control: method plus `AccessToken` param ([16] search snippet, example `inputSourceControl`).
- Methods named in sources: `createAccessToken`, `getTVStates`, `getVideoStates`, `powerControl` (`powerOn`), `inputSourceControl` (`TV`, `HDMI1`–`HDMI4`), `directVolumeControl` (0–100), `directChannelControl` (0–999), `directAccessControl` (`applicationName`), `channelUpDnControl`, `volumeUpDnControl`, `muteControl` ([14][16]).
- Standby: the port stays open. `powerControl` with `powerOn` wakes the TV ([16]).
- Bad or stale token: flat `{"code": -32700, "message": "Parse error"}` with no JSON-RPC envelope ([16]).
- TLS: on the 2019 TV the only cipher is `DHE-RSA-AES256-GCM-SHA384` with a 1024-bit DH key, which current OpenSSL rejects. Fix: `CERT_NONE` and ciphers `DEFAULT:@SECLEVEL=0` ([16]).

### REST device info

- `GET http://<ip>:8001/api/v2/` returns JSON with a `device` object. Feature flags are strings (`"true"`/`"false"`), including `FrameTVSupport`, `GamePadSupport`, `TokenAuthSupport` ([19] search snippet, not opened).
- `PowerState` is absent on some Series 6/7 models and on some 2024+ models. Code must handle a missing key ([19][20] search snippets).

### SmartThings cloud (for comparison)

- Capabilities used in code: `switch` (on/off), `audioVolume` (`setVolume` 0–100, `volumeUp`/`volumeDown`), `audioMute` (`mute`/`unmute`), `custom.soundmode` (`setSoundMode`), `custom.picturemode` (`setPictureMode`), `samsungvd.pictureMode` (`setPictureMode` with `modeXxx` IDs), `samsungvd.mediaInputSource` (`setInputSource`) ([8][11]).
- Legacy `samsungTV` device type is deprecated; its schema lists `pictureMode` (`dynamic`, `movie`, `standard`, `unknown`) and `soundMode` (`clear voice`, `movie`, `music`, `standard`, `unknown`) ([7]).
- PAT expiry: 2026-12-15. Individual Developer Plan and Business Plan are the replacements. Pricing is not stated in the email ([18]).

### Art mode (outside the 50 tweaks, noted for completeness)

- Channel `com.samsung.art-app` on 8002, `ms.channel.emit` carrying `art_app_request` with `get_artmode_status` and `set_artmode_status` (the second name is a forum report, not confirmed in code) ([21][22] search snippets).
- Art-mode WebSocket was removed in the 2022 model year (LS03B) and returned on later firmware, anecdotal ([23] search snippet). Newer firmware may leave the TV in art mode on power-off ([24] search snippet).

### Quirks and firmware breakage

- 2019 TVs: IP Control on 1515, legacy TLS, one-token-per-TV ([16]).
- 2020+ Tizen 5.5–9+: IP Control on 1516, supported but "community hardware verification welcome" ([17]).
- Many models, older ones especially, do not run IP Control at all ([15]).
- UPnP RenderingControl comes up several seconds after power-on, so poll before writing ([25] search snippet).
- Writes to UPnP are gated to trusted devices on some models; reads are not gated ([25] search snippet).
- SmartThings sound-mode commands often return null or empty payloads even when accepted ([10] search snippet).
- `KEY_FACTORY` may brick or misconfigure the TV ([2]). Never send it from a UI.

### Reference implementations

- samsungtvws (Python, WebSocket/REST/art): https://github.com/xchwarze/samsung-tv-ws-api ([1][2][3][4][5])
- Home Assistant ha-samsungtv-smart forks (IP Control, SmartThings, art): https://github.com/TheFab21/ha-samsungtv-smart ([12][13]); https://github.com/ollo69/ha-samsungtv-smart ([8][11])
- Home Assistant Samsung IP Control integration: https://github.com/anjulahettige/home-assistant-samsung-tv-ip-control ([14][15])
- On-TV agent and cloud-free HA: https://github.com/molhamalnasr/samsung-tizen-local ([17])
- Samsung TVAudioControl (in-TV Tizen web app only): ([6])

## Sources

[1] samsung-tv-ws-api README — https://github.com/xchwarze/samsung-tv-ws-api (opened; confirms legacy port 55000, WebSocket/REST support, CLI commands, subnet limitation)
[2] samsung-tv-ws-api COMMANDS.md — https://github.com/xchwarze/samsung-tv-ws-api/blob/master/COMMANDS.md (opened; full KEY_* list, send-key semantics, `KEY_FACTORY` warning, "keys may not work depending on TV model or firmware")
[3] samsung-tv-ws-api samsungtvws/remote.py — https://github.com/xchwarze/samsung-tv-ws-api/blob/master/samsungtvws/remote.py (opened; `ms.remote.control` params, `SendRemoteKey`, `SendInputString`, `ProcessMouseDevice`)
[4] samsung-tv-ws-api samsungtvws/connection.py — https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/connection.py (opened; URL format, `ms.channel.connect`/`unauthorized`, token handling, CERT_NONE on 8002, key_press_delay)
[5] samsung-tv-ws-api samsungtvws/command.py — https://raw.githubusercontent.com/xchwarze/samsung-tv-ws-api/master/samsungtvws/command.py (opened; `{"method","params"}` envelope, `json.dumps`)
[6] Samsung TVAudioControl API reference — https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/tvaudiocontrol-api.html (opened; `setVolume` 0–100, `getVolume`, `setMute`, `isMute`, `setVolumeUp/Down`, privilege `http://tizen.org/privilege/tv.audio`, `InvalidValuesError`, `SecurityError` deprecated since 5.0)
[7] hongtat/smartthings-capabilities samsungTV.json — https://github.com/hongtat/smartthings-capabilities/blob/master/json/samsungTV.json (opened; legacy `pictureMode`, `soundMode` enums, `setVolume`, deprecated status)
[8] ollo69/ha-samsungtv-smart smartthings.py — https://raw.githubusercontent.com/ollo69/ha-samsungtv-smart/master/custom_components/samsungtv_smart/api/smartthings.py (opened; `custom.soundmode`/`setSoundMode`, `custom.picturemode`/`setPictureMode`, `switch`, `samsungvd.mediaInputSource`; audioVolume/audioMute via HA media_player)
[9] Home Assistant core PR #185932 — https://github.com/home-assistant/core/pull/185932 (opened; picture mode select from `supportedPictureModes`, translation of Dynamic/Standard/Natural/Movie, sound mode Standard/Amplify, Frame 65 QA65LS03BAUXZN tested)
[10] joeblack2k/ha_samsung_smartthings — https://github.com/joeblack2k/ha_samsung_smartthings (search snippet only; SmartThings sound-mode commands return null/empty payloads)
[11] ollo69/ha-samsungtv-smart issue #441 — https://github.com/ollo69/ha-samsungtv-smart/issues/441 (opened; `samsungvd.pictureMode`, `setPictureMode` with `modeDynamic` etc., 422 on `custom.picturemode`, QN83S95FAEXZA, Tizen 9.0, `VD-STV-2025`)
[12] TheFab21/ha-samsungtv-smart PR #369 — https://github.com/TheFab21/ha-samsungtv-smart/pull/369 (opened; `com.samsung.tv.mobilebff` channel, `get.settings.data`, `s/setting.layer.picturemode`, mode suffixes, 5/4-mode split, decompiled 2025 Frame firmware, not yet run on a physical TV)
[13] AmirulAndalib/ha-samsungtv-smart README — https://raw.githubusercontent.com/AmirulAndalib/ha-samsungtv-smart/master/README.md (opened; IP Control picture calibration sliders, colour tone, audio output TV/external/Q-Symphony, FILMMAKER MODE cloud-only, Art over 8001/8002, pinned certificate, TOFU pairing)
[14] anjulahettige/home-assistant-samsung-tv-ip-control docs/COMMANDS.md — https://raw.githubusercontent.com/anjulahettige/home-assistant-samsung-tv-ip-control/main/docs/COMMANDS.md (opened; 53 commands, `getTVStates`, `getVideoStates`, `directVolumeControl` 0–100, `muteControl`, `inputSourceControl`, `directChannelControl` 0–999, `directAccessControl`)
[15] anjulahettige/home-assistant-samsung-tv-ip-control repo — https://github.com/anjulahettige/home-assistant-samsung-tv-ip-control (opened; IP Remote enable path, 1515/1516 port split, Allow prompt, port 1516 closed when TV off)
[16] xchwarze/samsung-tv-ws-api PR #236 — https://github.com/xchwarze/samsung-tv-ws-api/pull/236 (opened; IP Control HTTPS JSON-RPC 1516/1515, `Accept: application/json`, `createAccessToken`, `getTVStates`, `powerControl`, `inputSourceControl`, `-32700` error, 2019 TLS workaround, standby `muteOn`/`speakerSelect` observations)
[17] molhamalnasr/samsung-tizen-local — https://github.com/molhamalnasr/samsung-tizen-local (opened; on-TV agent on 8765, 60 s pair mode with 6-digit code, bearer token, Partner-cert install, 1515/1516 ports, Q-Symphony, soundbar EQ/subwoofer SmartThings-only, support range Tizen 5.5–9+)
[18] Home Assistant Community: "SmartThings charging for API access as of December 15th, 2026" — https://community.home-assistant.io/t/smartthings-charging-for-api-access-as-of-december-15th-2026/1032782 (opened; PAT expiry 2026-12-15, Individual Developer and Business plans, no price stated)
[19] tavicu/homebridge-samsung-tizen issue #14 — https://github.com/tavicu/homebridge-samsung-tizen/issues/14 (search snippet only, not opened; REST device object, FrameTVSupport/PowerState)
[20] openhab-addons issue #17542 — https://github.com/openhab/openhab-addons/issues/17542 (search snippet only; PowerState absent on Series 6/7)
[21] openHAB community Samsung TV binding thread — https://community.openhab.org/t/help-samsung-tv-bindings-with-2016-samsung-tv/67053?page=12 (search snippet only; `com.samsung.art-app`, `art_app_request`, `get_artmode_status`)
[22] Home Assistant Community: "Samsung The Frame (2020) drops from Art Mode" — https://community.home-assistant.io/t/samsung-the-frame-2020-drops-from-art-mode-to-tv-a-few-seconds-after-a-new-picture-is-selected/1038243 (search snippet only; `set_artmode_status` named by forum poster)
[23] Samsung Developer Forum: art mode images — https://forum.developer.samsung.com/t/most-reliable-approach-to-manage-art-mode-images-on-samsung-frame-tvs/29155 (search snippet only; art WebSocket removed in 2022 model year, anecdotal)
[24] balmli/com.samsung.smart issue #90 — https://github.com/balmli/com.samsung.smart/issues/90 (search snippet only; Frame stays in art mode on power-off, newer firmware)
[25] ioBroker and UPnP community sources — https://github.com/Konrad-Mentrup/samsung-tv-control (search snippet only; port 9197 RenderingControl GetVolume/SetVolume); https://github.com/softwarecrash/ioBroker.samsungtv/pull/67 (search snippet only; RenderingControl timing after power-on); https://github.com/404MiguelMarinhoNotFound/california-project-codex/pull/38 (search snippet only; UPnP volume over ADB replacement); https://github.com/dooker/spotyamp/issues/25 (search snippet only; 9197/dmr)
[26] Hubitat Samsung TV Remote thread — https://community.hubitat.com/t/release-samsung-tv-remote-2016-and-later-tvs/166829 (search snippet only; mute toggles on key-only setups)
[27] samsung-tv-ws-api issue #108 — https://github.com/xchwarze/samsung-tv-ws-api/issues/108 (search snippet only; 2022 Frame art WebSocket commands not working)
[28] Samsung Developer Forum: UA55DU8300ULXL websocket remote issue — https://forum.developer.samsung.com/t/issue-with-websocket-remote-control-on-samsung-tv-model-ua55du8300ulxl/40467 (search snippet only; `ms.channel.timeOut` in place of token prompt)

Note on sources: references marked "search snippet only" were not opened in this pass. Claims from them are flagged as unverified community reports.
