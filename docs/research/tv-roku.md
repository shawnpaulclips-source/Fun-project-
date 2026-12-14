# Roku TV (TCL, Hisense, Sharp, Roku-branded Roku TVs) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Control surface is the External Control Protocol (ECP): HTTP on port 8060, no request body, no documented token. Access is gated by the device setting "Control by mobile apps" (Settings > System > Advanced system settings > Control by mobile apps) [1][2][3].
- The official ECP reference documents keypresses (including Roku TV keys VolumeUp, VolumeDown, VolumeMute, PowerOff, InputHDMI1–4, InputAV1, InputTuner) and one audio read endpoint, `query/audio-device` (Roku OS 16.1+), which returns volume and mute status [1].
- Biggest strength for the app: volume and mute can be read (16.1+) and stepped/toggled over HTTP. No absolute volume set, no audio output, no sound mode, no picture setting is documented anywhere in the official reference or the community sources reviewed.
- Undocumented ECP-2 WebSocket (`ws://<ip>:8060/ecp-session`, subprotocol `ecp-2`) carries an auth challenge and a richer request set. Community reverse engineering only; the official reference does not describe it [4][5][6][7]. Not verified against any device in this pass.
- Biggest gap: 48 of 50 tweaks have no sourced network path. The closest fallbacks found are not keypress sequences into the picture or sound menus. The only sourced hidden-menu codes are diagnostic (Developer settings, HDMI details, channel info) [8].
- Firmware breakage: on Roku OS 16 with Limited control mode, most keypresses return 403; a channel's own ECP calls to 127.0.0.1 are refused regardless of setting [3][9][10]. Control-mode option names disagree across sources (see Protocol notes).

## Tweak matrix

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | no | No sourced endpoint or key for sound mode | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 2 | `volume` | partial | Relative steps via `POST /keypress/VolumeUp` and `/keypress/VolumeDown`. Read via `GET /query/audio-device` (volume and mute status) | `POST http://<ip>:8060/keypress/VolumeUp` → no response body documented. `GET http://<ip>:8060/query/audio-device` → XML with volume and mute status (exact schema not in source) | Step only, size not documented. Absolute set: no source found. Read range: no source found | none (gated by Control by mobile apps) | Read: Roku OS 16.1+ [1]. Keypress keys: Roku TV keys per [1] | read-only (query); write is relative keypress only | Volume overlay appears on screen. Each keypress is one step | n/a (primary path is keypress) | [1][2][5] | UNVERIFIED |
| 3 | `mute` | partial | Toggle via `POST /keypress/VolumeMute`. Read via `GET /query/audio-device` mute status | `POST http://<ip>:8060/keypress/VolumeMute` → no response body documented. Read as in row 2 | Toggle only. Explicit mute/unmute: no source found | none (gated by Control by mobile apps) | Read: Roku OS 16.1+ [1] | read-only (state read; write is toggle) | Toggle is not idempotent; a set-to-muted request can unmute if already muted | n/a (primary path is keypress) | [1][5] | UNVERIFIED |
| 4 | `audio_output` | no | No sourced endpoint for output target (speaker/ARC/eARC/optical/BT) | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 5 | `dialogue_enhance` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 6 | `auto_volume` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 7 | `drc_night` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 8 | `eq_bands` | no | No sourced endpoint. Device-info does not list EQ support | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 9 | `bass` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 10 | `treble` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 11 | `balance` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 12 | `virtual_surround` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 13 | `atmos` | no | No sourced endpoint. Device-info field `supports-audio-volume-control` exists but says nothing about Atmos | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 14 | `digital_out_format` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 15 | `earc_mode` | no | No sourced endpoint or key. Device-info does not expose it | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 16 | `av_sync` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 17 | `digital_out_delay` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 18 | `room_calibration` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 19 | `adaptive_sound` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 20 | `bt_audio_device` | no | No sourced endpoint. Roku TV Bluetooth pairing not exposed in ECP docs | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 21 | `bt_dual_audio` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 22 | `headphone_volume` | no | No sourced endpoint or key. `query/audio-device` documented as volume and mute status only, output-specific values not described | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 23 | `audio_description` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 24 | `placement_eq` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 25 | `channel_levels` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 26 | `picture_mode` | no | No sourced endpoint or key. A community source lists the picture mode switch as "No (Android only)" [5] | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1][5] | UNVERIFIED |
| 27 | `backlight` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 28 | `contrast` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 29 | `brightness` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 30 | `sharpness` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 31 | `color` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 32 | `tint` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 33 | `color_temp` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 34 | `white_balance` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 35 | `gamma` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 36 | `local_dimming` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 37 | `motion_smoothing` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 38 | `noise_reduction` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 40 | `dynamic_contrast` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 41 | `hdmi_black_level` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 42 | `color_gamut` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 43 | `aspect_ratio` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 44 | `game_mode` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 45 | `vrr` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 46 | `filmmaker_mode` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 47 | `eye_comfort` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 48 | `ambient_sensor` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 50 | `picture_reset` | no | No sourced endpoint or key | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |

Notes on the matrix:
- Rows 4–25 and 26–50 are "no" because no source found an endpoint, key, or WebSocket message for these settings. "no source found" is the operative statement, not "impossible".
- The ECP-2 WebSocket (`ecp-session`) is the one place community sources report a richer request set (including audio output switching and a datagram audio stream). The request type names are not confirmed in any source reviewed, so no row is marked "partial" on that basis. See Protocol notes.
- No picture or sound settings deep link was found. `launch/tvinput.hdmi1` style paths are reported for input switching only [3].

## Protocol notes

### Transport and discovery
- ECP is HTTP on TCP 8060 [1][3]. Requests are `GET` for queries and `POST` with no body for commands [1].
- Discovery: no discovery method is documented in the ECP reference reviewed. SSDP/UPnP discovery is common in community clients but no source was fetched that confirms the search target for Roku TV specifically: no source found for the exact SSDP ST string.
- Keypress path: `POST /keypress/<KEY>`, `/keydown/<KEY>`, `/keyup/<KEY>`. Requires Control by mobile apps [1].
- Literal characters: `keypress/Lit_<char>` on an active on-screen keyboard, UTF-8 URL-encoded [1].

### Key names (documented)
- Standard: Home, Rev, Fwd, Play, Select, Left, Right, Down, Up, Back, InstantReplay, Info, Backspace, Search, Enter [1].
- Roku TV: VolumeDown, VolumeMute, VolumeUp, PowerOff [1].
- Roku TV channel: ChannelUp, ChannelDown [1].
- Roku TV inputs: InputTuner, InputHDMI1, InputHDMI2, InputHDMI3, InputHDMI4, InputAV1 [1].
- Find Remote: FindRemote [1].
- Community source reports `keypress/PowerOn` is accepted by Roku TVs though it is not in the official key list [5]. Unverified.

### Device info
- `GET /query/device-info` returns XML. As of Roku OS 15.0 it includes `supports-tv-power-control` and `supports-audio-volume-control` [1]. These are capability flags only; they do not confirm which settings exist.
- Community sources report `ecp-setting-mode` and `ecp-tls-enabled` fields in device-info [3][4]. Not in the official reference.

### Audio read
- `GET /query/audio-device`: returns volume and mute status (global values, active audio destinations, and values per destination), Roku OS 16.1+, requires Control by mobile apps [1]. Exact XML schema not in any source fetched.

### Control by mobile apps (the access gate)
- Official reference names only the option "Enabled" and says that when the setting blocks a command, the device returns an HTTP error and does not run it. Error codes are not specified [1].
- Community sources list the options as Limited, Enabled, Permissive, and Disabled, with Limited described as the common default on newer firmware [3][4][9][10]. A separate page describes a "Default" option [11]. These conflict. Option names are not confirmed against the official UI.
- Reported status codes: Limited returns 403 for most commands; Disabled returns 401 [4]. Also reported: "ECP command not allowed" in Limited mode [10]. Unverified across firmware.
- Roku OS 16: a channel's own ECP calls to 127.0.0.1:8060 are refused (403) regardless of the setting [5]. This is a single-author report, unverified.
- Reported bypass: `/launch/tvinput.hdmi1`-style launches succeed where `/keypress/InputHDMI1` returns 403 on one TCL model, Roku OS 16.0.4 [3]. Single-device report, unverified.

### ECP-2 WebSocket (undocumented)
- Endpoint: `ws://<ip>:8060/ecp-session`, subprotocol `ecp-2` [6][7][2]. Official reference does not describe it.
- Handshake: client waits for an auth challenge after connecting. Reported response is a SHA-1 hash of the challenge combined with a fixed value [7]. Exact construction not confirmed here. A third-party write-up names a hardcoded key; that key is not reproduced in this document and should not be used without a source for it [12].
- After auth, reported request types include audio-device query and audio-setting set (names from the research brief: `query-audio-device`, `set-audio-setting`, `query-tv-picture-settings`). No source fetched confirms these names or payloads. Treat all three names as unverified.
- Reported audio streaming: after auth, client switches audio output to datagram mode and receives Opus over RTP [2][6]. Not verified.
- Licensing note from the source: code from GPL-3 projects should not be copied into MIT-licensed projects. The alin23 `roku-audio-receiver` project is cited as a reference [2][6]. Treat it as a protocol reference only.
- Firmware caveat: the handshake is reverse engineered and may change with Roku firmware updates [4][6].

### Power
- `keypress/PowerOff` is a documented Roku TV key [1]. `supports-tv-power-control` in device-info [1]. Wake-on-LAN is a community fallback for power-on [5]. Unverified on Roku TV.

### Hidden menus
- Developer settings sequence reported as Home ×3, Up ×2, Right, Left, Right, Left, Right [8]. Other sources list different codes for HDMI details and channel info [8]. Codes vary by OS version, model, remote type, and region, and a delay between presses can abort them [8]. Not confirmed on Roku TV via ECP.
- No source found for a picture or sound settings key sequence. The "**" sequence in the research brief has no source.

### Rate limits, error codes, timing
- No rate limits documented. A community bridge polls device-info every 2 seconds and active-app while the TV is on [5]. Unverified as a safe rate.
- Error codes: 401 and 403 reported in community sources [4][5]. No official error code table found.

### Reference implementations
- Home Assistant Roku integration (`python-roku`). No fetch done in this pass. Not cited for specific behavior.
- alin23/roku-audio-receiver (`roku.py`) [6]. Protocol reference for ECP-2.
- NSM-Barii/roku_tv_ecp_bypass [3]. README only, `poc.py` not reviewed, unverified.
- Seagey/couch-tv docs [5]. Single-author test notes.
- rokucommunity/roku-deploy PR 419 (ECP websocket wrappers) appeared in search, not fetched.

### Not found
- Roku TV Ready Technical Reference Manual (devtools.web.roku.com, 2024 13.0 edition) was returned as a binary PDF dump. Text not extractable through the fetch tool, so it was not used as evidence.

## Sources

[1] Roku Developer, External Control Protocol (ECP) — https://developer.roku.com/docs/developer-program/dev-tools/external-control-api.md (endpoints, key names, device-info fields, audio-device endpoint at Roku OS 16.1, Control by mobile apps note; no auth section)
[2] OrsaNova-Studios-LLC/open-tv-remote issue #2, "Roku private listening" — https://github.com/OrsaNova-Studios-LLC/open-tv-remote/issues/2 (ECP-2 endpoint and subprotocol, post-auth datagram audio report, GPL caveat)
[3] NSM-Barii/roku_tv_ecp_bypass — https://github.com/NSM-Barii/roku_tv_ecp_bypass (Roku OS 16.0.4 limited-mode report, /launch input switching, /ecp-session probe; README only)
[4] facebookincubator/muse-gadget-sdk PR #123, gadget-roku-tvs-and-players — https://github.com/facebookincubator/muse-gadget-sdk/pull/123 (ecp-setting-mode check; 403 for Limited, 401 for Disabled on OS 16.0.4)
[5] Seagey/couch-tv docs/ROKU.md — https://github.com/Seagey/couch-tv/blob/main/docs/ROKU.md (device-info power-mode, PowerOn keypress, Roku OS 14.1 note, OS 16 403 on loopback, single-author test notes)
[6] alin23/roku-audio-receiver roku.py — https://github.com/alin23/roku-audio-receiver/blob/master/roku.py (ECP-2 session connection and challenge-response, reference only)
[7] home-assistant/core issue #83819 — https://github.com/home-assistant/core/issues/83819?timeline_page=1 (ecp-2 capture from Android app, challenge response description)
[8] Tom's Guide, hidden Roku menus — https://www.tomsguide.com/entertainment/streaming-devices/theres-a-roku-hack-everyone-should-know-and-it-unlocks-5-hidden-menus (Developer settings and diagnostic key sequences; codes vary)
[9] Home Assistant Community, "Roku TV stopped communicating with HA" — https://community.home-assistant.io/t/roku-tv-stopped-communicating-with-ha/815334 (Limited mode and ECP command refusals; referenced in search, not fetched)
[10] Rapternet lab note, "Roku Integration ECP Command Not Allowed" — https://lab.rapternet.us/?p=4800 (Limited mode error report; search result, not fetched)
[11] Auxility, "Roku Control by Mobile Apps" — https://remote.auxility.ca/roku-app/control-by-mobile-apps/ (alternative "Default" option wording; conflicts with other sources)
[12] Building Roam, Scott Driggers — https://scottdriggers.com/blog/how-i-built-roam/ (undocumented ECP-2 notes; contains a hardcoded key this document does not reproduce)
[13] MakeUseOf, Roku control by mobile apps — https://www.makeuseof.com/how-to-use-roku-control-by-mobile-apps/ (settings path; search result, not fetched)
[14] Roku TV Ready Technical Reference Manual, 13.0 — https://devtools.web.roku.com/rokutvready/documentation/Roku-TV-Ready-Technical-Reference-Manual.pdf (fetched as binary, unreadable; not used as evidence)
