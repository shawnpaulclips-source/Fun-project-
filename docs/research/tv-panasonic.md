# Panasonic Viera (Home Screen and Fire TV-based) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary
- Control surface is the Viera UPnP/SOAP-style HTTP service on TCP 55000. Key input runs through `nrc/control_0` (`p00NetworkControl:1`, `X_SendKey`). Volume and mute run through `dmr/control_0` (`RenderingControl:1`, `GetVolume`/`SetVolume`/`GetMute`/`SetMute`). Picture mode runs through `pac/control_0` (`p00ProAVControlService:1`).
- Auth: plain on the RenderingControl and PAC paths per the reference library's code. From about 2018–2019 onward, `X_SendKey` and other `p00NetworkControl` actions are wrapped in an encrypted session (`X_DisplayPinCode` → `X_RequestAuth` → `X_GetEncryptSessionId`, AES-128-CBC + HMAC-SHA256). This is community reverse engineering, not vendor documentation.
- Reachable with source support: volume (absolute set/get, plus step keys), mute (set/get), and picture mode (6 presets, read and write, through PAC). Picture mode depends on the model publishing PAC.
- Gaps: no source found for any sound setting (sound mode, EQ, bass/treble, balance, Atmos/eARC, AV sync, outputs, Bluetooth, placement EQ, channel levels), for picture settings beyond picture mode (backlight, contrast, gamma, white balance, local dimming, motion, HDR, color gamut, VRR, ALLM, aspect), or for any Fire TV-based Panasonic network API. Key names exist for some of these (`NRC_SURROUND-ONOFF`, `NRC_ASPECT-ONOFF`, `NRC_GAME-ONOFF`, `NRC_SAP-ONOFF`, `NRC_P_NR-ONOFF`), but no source describes what they do.
- Counts (this file): yes 2 · partial 2 · no 46.
- Every row is UNVERIFIED. Nothing here has been run against a physical TV.

## Tweak matrix

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | no | No network path sourced. Library and HA integration expose volume/mute only for sound. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1][7] | UNVERIFIED |
| 2 | `volume` | yes | UPnP RenderingControl:1 at `http://<host>:55000/dmr/control_0`. Actions `GetVolume` / `SetVolume`, args `InstanceID=0`, `Channel=Master`, `DesiredVolume`. Read returns `CurrentVolume`. Steps via `X_SendKey` with `NRC_VOLUP-ONOFF` / `NRC_VOLDOWN-ONOFF`. | `GetVolume(InstanceID=0, Channel=Master)` → `<CurrentVolume>` integer. Full SOAP envelope and SOAPAction header string: no source found beyond the library's URL/URN constants. | Integer. Range and step size not sourced; read the TV's reported value and clamp to it. | none on the DMR path per library code (only `URN_REMOTE_CONTROL` actions are wrapped in encryption) [1][2]. Conflicting forum report of an auth gate on all commands in 2019+ regions [9]. Needs device test. | Model-agnostic in the library. Encrypted-command support starts about 2018–2019 [4][5][11]. Home Screen vs Fire TV: no source found. | read+write | Library sends `SetVolume`/`GetVolume` directly. HA reads `self._remote.volume` [1][7]. | None sourced. | keyseq:`NRC_VOLUP-ONOFF` / `NRC_VOLDOWN-ONOFF` (step only, no absolute value) [3] | [1][2][3][4][7][9] | UNVERIFIED |
| 3 | `mute` | yes | UPnP RenderingControl:1 at `/dmr/control_0`. `GetMute` / `SetMute`, args `InstanceID=0`, `Channel=Master`, `DesiredMute` = `"1"` or `"0"`. Read returns `CurrentMute`. | `GetMute(InstanceID=0, Channel=Master)` → `<CurrentMute>` 0 or 1. | `"1"` / `"0"` on write. | Same as volume: none on the DMR path per library code [1][2]. | Same as volume. | read+write | HA reads `self._remote.muted`, writes via `async_set_mute` [1][7]. | None sourced. | keyseq:`NRC_MUTE-ONOFF` (toggle; state unknown without read) [3] | [1][2][3][7] | UNVERIFIED |
| 4 | `audio_output` | no | No source found for output selection (speaker/ARC/eARC/optical/BT). | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1][2] | UNVERIFIED |
| 5 | `dialogue_enhance` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 6 | `auto_volume` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 7 | `drc_night` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 8 | `eq_bands` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 9 | `bass` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 10 | `treble` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 11 | `balance` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 12 | `virtual_surround` | no | No network path sourced. `NRC_SURROUND-ONOFF` exists in the key table, but no source describes its behaviour. | n/a | no source found | n/a (unreachable) | no source found | n/a | Unknown. Key behaviour unsourced. | keyseq:`NRC_SURROUND-ONOFF` (behaviour unsourced; a toggle at best) [3] | [3] | UNVERIFIED |
| 13 | `atmos` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 14 | `digital_out_format` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 15 | `earc_mode` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 16 | `av_sync` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 17 | `digital_out_delay` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 18 | `room_calibration` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 19 | `adaptive_sound` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 20 | `bt_audio_device` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 21 | `bt_dual_audio` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 22 | `headphone_volume` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 23 | `audio_description` | no | No source found. `NRC_SAP-ONOFF` exists in the key table; its function is unsourced and it may not be audio description. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [3] | UNVERIFIED |
| 24 | `placement_eq` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 25 | `channel_levels` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 26 | `picture_mode` | partial | PAC service at `http://<host>:55000/pac/control_0`, URN `panasonic-com:service:p00ProAVControlService:1`. Read: `X_SendInquiryCmd` with `X_InquiryCmdType=PAC_QPC`, result in `X_InquiryCmdResult`. Write: `X_SendCtrlCmd` with `X_CtrlCmd=PAC_VPC:<code>`, then the library polls the read until it matches. Codes: `VVT`=Dynamic, `STD`=Normal, `HTR`=True Cinema, `CNM`=Cinema, `GAM`=Game, `CST`=Custom [1]. | Read `PAC_QPC` → `X_InquiryCmdResult` containing a code (exact result string: no source found). Write accepts dynamic / normal / true cinema / cinema / game / custom (case-folded) [1]. | 6 presets. Other codes are passed through unchanged on read [1]. Model variants differ: LFV70 pro display lists STD/DYN/CNM [12], which is a different family. | none per library code (PAC is not wrapped in the encrypted envelope) [1]. Library notes PAC is optional: "older or consumer Panasonic models may not publish them" [5]. | Consumer models that publish PAC only. No year list sourced. FZ-era (about 2019+) pincode models named as the encrypted tier [5]. Fire TV Panasonic: no source found. | read+write | Read polled after write; hardcoded preset list, library comment says "QPL is inconsistent on some models (GX800 omits GAME)" [1]. | Changes the live picture preset. No other side effects sourced. | unsupported (no key path sourced for presets) | [1][5][12][13][18] | UNVERIFIED |
| 27 | `backlight` | no | No source found for backlight or OLED light. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 28 | `contrast` | no | No source found. Picture-setting PAC codes for consumer sets are not sourced; the LFV70/CQ1 serial lists are pro-display only [12][13]. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1][12][13] | UNVERIFIED |
| 29 | `brightness` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1][12] | UNVERIFIED |
| 30 | `sharpness` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 31 | `color` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 32 | `tint` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 33 | `color_temp` | no | No source found for a consumer colour-temperature command. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 34 | `white_balance` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 35 | `gamma` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 36 | `local_dimming` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 37 | `motion_smoothing` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 38 | `noise_reduction` | no | No source found. `NRC_P_NR-ONOFF` exists in the key table; behaviour unsourced. | n/a | no source found | n/a (unreachable) | no source found | n/a | Unknown. | keyseq:`NRC_P_NR-ONOFF` (behaviour unsourced) [3] | [3] | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 40 | `dynamic_contrast` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 41 | `hdmi_black_level` | no | No source found. The `NRC_HDMI1..4-ONOFF` keys select inputs only [3][6]. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [3][6] | UNVERIFIED |
| 42 | `color_gamut` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 43 | `aspect_ratio` | no | No source found for a set/get path. `NRC_ASPECT-ONOFF` exists in the key table; behaviour unsourced. | n/a | no source found | n/a (unreachable) | no source found | n/a | Unknown. | keyseq:`NRC_ASPECT-ONOFF` (cycles aspect presumably; behaviour unsourced) [3] | [3] | UNVERIFIED |
| 44 | `game_mode` | partial | Not ALLM. Only the picture preset `GAM` = "Game" is reachable, via row 26's PAC path [1]. ALLM/low-latency toggle: no source found. `NRC_GAME-ONOFF` exists in the key table; behaviour unsourced. | `PAC_VPC:GAM` (write) → Game preset applied [1]. | Preset only. | Same as row 26 for the preset. Key path: no source found. | Same as row 26 [1]. | read+write (preset only) | Read via `PAC_QPC` returns `GAM` [1]. | Changes live picture preset. | keyseq:`NRC_GAME-ONOFF` (behaviour unsourced) [3] | [1][3] | UNVERIFIED |
| 45 | `vrr` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 46 | `filmmaker_mode` | no | No source found. The PAC preset `HTR` ("True Cinema") is not Filmmaker Mode [1]. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 47 | `eye_comfort` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 48 | `ambient_sensor` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 50 | `picture_reset` | no | No source found. | n/a | no source found | n/a (unreachable) | no source found | n/a | n/a | unsupported | [1] | UNVERIFIED |

## Protocol notes

**Transport and ports**
- HTTP (plain) POST to `http://<host>:<port>/<path>`. Default port 55000 (`DEFAULT_PORT`) [2]. HA's YAML config also defaults to 55000 [6].
- Paths (`constants.py`) [2]:
  - `nrc/ddd.xml`: device description (`get_device_info`) [1][2].
  - `nrc/sdd_0.xml`: service description; the `actionList` names `X_GetEncryptSessionId` when the TV is encrypted-capable. The library uses this to set `TV_TYPE_ENCRYPTED` (1) vs `TV_TYPE_NONENCRYPTED` (0) [1][2].
  - `nrc/control_0`: `p00NetworkControl:1` (`URN_REMOTE_CONTROL`), includes `X_SendKey`, `X_LaunchApp`, `X_GetAppList`, `X_DisplayPinCode`, `X_RequestAuth`, `X_GetEncryptSessionId` [1][2][8].
  - `dmr/control_0`: `RenderingControl:1` (`URN_RENDERING_CONTROL` = `schemas-upnp-org:service:RenderingControl:1`) [1][2].
  - `pac/control_0`: `p00ProAVControlService:1` (`URN_PRO_AV_CONTROL`) [1][2].
- UPnP eventing: the library implements `SUBSCRIBE`/`UNSUBSCRIBE` to `/{service}` with `SID`, `TIMEOUT`, `CALLBACK` headers, and handles `NOTIFY` with `LastChange`/`InstanceID` [1]. No further eventing detail sourced.

**Discovery**
- No mDNS/SSDP discovery method is sourced. The library and HA take an explicit host [1][6].

**Pairing (2019+ encrypted models) — community reverse engineering [1][8][9][10]**
1. `X_DisplayPinCode` to `nrc/control_0` with `X_DeviceName`. TV shows PIN. Response `<X_ChallengeKey>` (base64) → stored as IV [1][8].
2. Build key/HMAC material from the IV. The library's description: AES key from the IV via byte-pair/group transforms; HMAC key = IV repeated twice. The Ezlo post describes an XOR with a fixed 64-hex-character mask (taken from `libtvconnect.so` per [9]) to form the HMAC key. **These two descriptions conflict. Flagged for the verification pass.** [1][8][9]
3. `X_RequestAuth` with `X_AuthInfo` (encrypted `X_PinCode`). Response `<X_AuthResult>` decrypts to `X_ApplicationId` and `X_Keyword`. Error `errorCode` 600 on failure [1].
4. Session: base64-decode `X_Keyword`, derive session key/HMAC/IV, then `X_GetEncryptSessionId` with `X_ApplicationId` and encrypted `X_EncInfo`. Response `<X_EncResult>` decrypts to `<X_SessionId>` [1].
5. Store `app_id` and `enc_key` for reuse [4][5].

**Encrypted command framing (library)**
- Plaintext: 12 random bytes + 4-byte big-endian length + payload. AES-128-CBC encrypt, then append HMAC-SHA256, then base64 [1].
- Wrapped as `X_EncryptedCommand` with inner `X_SessionId`, `X_SequenceNumber` (starts at 1, increments per successful command), `X_OriginalCommand`. Response in `X_EncResult` [1].
- Only `URN_REMOTE_CONTROL` actions (excluding the three PIN/session actions) are wrapped [1].

**Commands and reads**
- Keys: `X_SendKey` with `X_KeyEvent` = `NRC_<NAME>-ONOFF` [1][3]. Full key list in [3]; highlights: `NRC_VOLUP-ONOFF`, `NRC_VOLDOWN-ONOFF`, `NRC_MUTE-ONOFF`, `NRC_POWER-ONOFF`, `NRC_MENU-ONOFF`, `NRC_HOME-ONOFF`, `NRC_HDMI1..4-ONOFF`, `NRC_APPS-ONOFF`, `NRC_EPG-ONOFF`, `NRC_CHG_INPUT-ONOFF`, `NRC_ASPECT-ONOFF`, `NRC_GAME-ONOFF`, `NRC_SURROUND-ONOFF`, `NRC_P_NR-ONOFF`, `NRC_SAP-ONOFF`, `NRC_PICTAI-ONOFF`, `NRC_DISP_MODE-ONOFF`, `NRC_SUBMENU-ONOFF`. The key names are from the library's table; behaviour is only documented for volume, mute, power, input, and app keys [1][3][6].
- Apps: `X_GetAppList` (response parsed by splitting on `vc_app`, regex on `product_id=` — brittle) and `X_LaunchApp` with `X_AppType=vc_app`, `X_LaunchKeyword` = `product_id=` or `resource_id=` [1].
- Input switching (not a tweak row): PAC `X_SendInquiryCmd` `PAC_QIL` to list, `X_SendCtrlCmd` `PAC_IMS:<code>` to switch [1]. Input codes for consumer models are not sourced; pro-display CQ1 list shows `HM1`/`HM2` for HDMI [13].
- Volume/mute: DMR RenderingControl as above [1].

**Errors and limits**
- SOAP errors surface as `errorCode` / `errorDescription` [1]. Only code 600 (on `X_RequestAuth`) is sourced.
- Forum reports: hand-built requests with extra headers returned HTTP 400 or 500. Library author reports Panasonic's UPnP is sensitive to extra headers [9] (search-result excerpt only, not verified).
- No rate limits sourced.

**Firmware and version notes**
- Library and HA both say encryption/PIN auth was added for TVs "circa 2019" [4][6]. Homebridge plugin says 2018 onward [11]. Ranges differ; unverified.
- Library README: new pincode/encryption support "has not yet been tested thoroughly, use at your own risk" [4][5].
- HA integration: "Update to Home Assistant 2026.12.2 or later" (security notice on the integration page) [6]. Nature of the issue not stated.
- HA integration: `turn_on_action` "might not work properly with some models"; some models cannot power on (listed by model) [6].
- HA integration: "Powered On By Apps" and TV Remote App settings must be enabled on the TV (Network > TV Remote App Settings) [6][11].

**Home Screen (Firefox OS-derived) vs Fire TV-based (2024+)**
- Home Screen: Firefox OS was announced on 2014 Viera sets [15]. Mozilla's Firefox OS remote-control feature is a Firefox-on-Android companion feature, not a Viera control API [15][16 search excerpt]. No source found tying the Home Screen models to the library's port 55000 paths or PAC support. The HA model list covers many series without an OS split [6].
- Fire TV-based Panasonic: Panasonic announced Fire TV OS for 2024 flagship OLEDs (Z95A/Z93A in Europe) and other 2024 lines [17]. No source found that the Viera network control API (55000, PIN auth, PAC) is present on these models. No source found for their network remote app.
- ADB on Fire TV (generic Amazon docs): enable Developer Options → ADB Debugging, then `adb connect <ip>:<5555–5585>` and accept the TV prompt [14]. No source found that ADB is enabled or usable on any Panasonic Fire TV model. This path is only a diagnostic/fallback idea, not a documented control route for Panasonic.

**Reference implementations**
- `florianholzapfel/panasonic-viera` (Python, MIT per libraries.io) — the most complete source for the protocol [1][2][3][4][5].
- Home Assistant `panasonic_viera` integration — uses the library; media_player and remote entities [6][7].
- Homebridge `homebridge-vieramatic` — documents the 2018+ PIN/encryption requirement [11].
- Ezlo community thread — Lua implementation of pairing steps [8].
- LogicMachine and openHAB threads — user reports of working PIN scripts on 2019 models [9].
- `FastyBird/viera-connector` and `LewisSmallwood/PHP-Panasonic-TV-API` — listed in search results; not fetched; PHP API reportedly covers power/volume/mute only [search excerpt].

## Sources
[1] florianholzapfel/panasonic-viera, `remote_control.py` (raw) — https://raw.githubusercontent.com/florianholzapfel/panasonic-viera/master/panasonic_viera/remote_control.py (method names, SOAP actions, URN use, PAC codes, encryption framing, sequence number, `get_apps` parsing)
[2] florianholzapfel/panasonic-viera, `constants.py` (raw) — https://raw.githubusercontent.com/florianholzapfel/panasonic-viera/master/panasonic_viera/constants.py (URL paths, URNs, `DEFAULT_PORT` 55000, TV type constants)
[3] florianholzapfel/panasonic-viera, `keys.py` (raw) — https://raw.githubusercontent.com/florianholzapfel/panasonic-viera/master/panasonic_viera/keys.py (full `NRC_*-ONOFF` key table)
[4] florianholzapfel/panasonic-viera GitHub README — https://github.com/florianholzapfel/panasonic-viera (pincode/encryption for models circa 2019, "untested, use at your own risk", PAC optional, example pairing flow)
[5] panasonic-viera on PyPI — https://pypi.org/project/panasonic-viera/ (latest 0.4.6 released 2026-09-14 per fetch; Python >=3.9; FZ models require pincode; PAC optional for consumer models)
[6] Home Assistant, Panasonic Viera integration docs — https://www.home-assistant.io/integrations/panasonic_viera (PIN pairing prompt, key list incl. NRC_HDMI1-4 and app codes marked undocumented, supported-model list, turn_on_action caveat, 2026.12.2 security note, port 55000 default)
[7] Home Assistant core, `components/panasonic_viera/media_player.py` (raw) — https://raw.githubusercontent.com/home-assistant/core/dev/homeassistant/components/panasonic_viera/media_player.py (volume, mute, source, power call sites)
[8] Ezlo community, "Panasonic TV - Pincode and encryption support" — https://community.ezlo.com/t/panasonic-tv-pincode-and-encryption-support/216268 (X_DisplayPinCode / X_RequestAuth / X_GetEncryptSessionId steps; dated 2020-12-27 post; model not named)
[9] LogicMachine forum, Panasonic Viera thread — https://forum.logicmachine.net/showthread.php?tid=232 (user reports of working 2019+ PIN auth; key mask reference; "Auth before I can send commands" in one region; search excerpt for request-header sensitivity: https://forum.logicmachine.net/showthread.php?pid=16481)
[10] Home Assistant community, "Please upgrade the panasonic viera component to support newer model TVs which require encryption" — https://community.home-assistant.io/t/please-upgrade-the-panasonic-viera-component-to-support-newer-model-tvs-which-require-encryption/127526 (search excerpt only; newer models need encryption at pairing)
[11] homebridge-vieramatic (npm) — https://npmjs.com/package/homebridge-vieramatic (2018+ PIN/encryption requirement; "Powered On by Apps" and Networked Standby settings path)
[12] Panasonic LFV70 serial command list (pro display, indirect evidence only) — https://docs.connect.panasonic.com/prodisplays/support/download/pdf/LFV70_SerialCommandList.pdf (VPC:MEN STD/DYN/CNM; not the network API)
[13] Panasonic CQ1 G serial command list (pro display, indirect evidence only) — https://docs.connect.panasonic.com/prodisplays/support/download/pdf/CQ1_G_SerialCommandList.pdf (IMS input codes HM1/HM2; QPC:MEN inquiry)
[14] Amazon Fire TV developer docs, connecting ADB — https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device.html (Developer Options, ADB Debugging, port 5555–5585, same-network requirement; generic Fire TV, not Panasonic-specific)
[15] Mozilla Support, "What Functionality Does Panasonic Viera TV and Firefox OS Support?" — https://support.mozilla.org/lt/questions/1000041 (Firefox OS on Panasonic Viera; no Viera control API documented; search excerpt)
[16] Mozilla wiki, "Firefox OS/Remote Control" — https://wiki.mozilla.org/Firefox_OS/Remote_Control (search excerpt only; not fetched)
[17] AFTVnews, "Panasonic switches to Amazon's Fire TV OS for its 2024 flagship OLED smart TVs" — https://www.aftvnews.com/panasonic-switches-to-amazons-fire-tv-os-for-its-2024-flagship-oled-smart-tvs/ (search excerpt only; Fire TV OS on 2024 Panasonic lines; no network-API detail)
[18] Crestron, Panasonic Pro AV Control v1.1 Help — https://applicationmarket.crestron.com/content/Help/Panasonic/Panasonic%20Pro%20AV%20Control%20v1.1%20Help.pdf (search excerpt only; PAC control of volume, input, viewing mode; no picture command list)

Notes on sources: [1]–[3], [5]–[8] and [14] were fetched; the fetched text is a summarizer's output of the source, so exact strings should be re-checked against the raw files in the verification pass. [10], [15]–[18] are search excerpts only. Nothing was run against a physical TV.
