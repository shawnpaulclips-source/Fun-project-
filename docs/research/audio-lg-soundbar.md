# LG soundbar (SN/SP/S/SC/SG, 2020–2026) — network control research

Model years: 2020–2026. Researched: 2026-12. Scope: sound tweaks 1–25 from docs/research/TWEAKS.md. Author: research agent (Phase 0).

## Summary
- Control surface: the soundbar's own LAN protocol on TCP 9741. Messages are JSON, AES-CBC encrypted with a fixed key and IV shared by every client. No pairing step is documented for the bar, so auth is effectively `none` on the LAN.
- Reference implementation is google/python-temescal (archived 2024-05-28). Successor is fthiery/aiotemescal, tested in its README on a single model (SP8YA). Home Assistant core `lg_soundbar` depends on temescal and is migrating to aiotemescal.
- Strengths: volume, mute, EQ preset, input/function, woofer/rear/center trim, AV sync, night mode, AVC, DRC, NeuralX are all named in the protocol. Writes are the documented direction.
- Gaps: no verified response JSON in the sources beyond a few fragments. No firmware or model-year table exists. Bass and treble are readable only (not writable per current sources). No source for Atmos, digital output format, eARC mode, room calibration, placement EQ, audio description, or bass/treble band layout.
- SN-series quirks (one community project measured on real hardware): power via `b_powerkey` produces no response, and there is no `b_powerstatus` field. Standby is inferred from `i_curr_func`. Trim levels are unsigned on the wire.
- TV-side (webOS) controls for WOW Orchestra, soundOutput, and sound mode are not on the bar's 9741 protocol. The sources reach them only through community-found SSAP/luna paths that vary by firmware, and one needs root.
- Every row below is UNVERIFIED. The 0C pass sets the final status.

## Tweak matrix

Column notes: "Reach" is about the soundbar's own 9741 protocol unless the row says TV-side. Request examples are the outbound frames documented by temescal. Response examples are shown only where a source quotes one. Everywhere else the response is "no source found".

Wire frame (applies to every row): `0x10` + 4-byte length + AES-256-CBC(JSON), PKCS-style pad where each pad byte = pad length. Key/IV in the Protocol notes.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | yes | Soundbar EQ preset via `EQ_VIEW_INFO` key `i_curr_eq` (temescal `set_eq`). HA `select_sound_mode` calls it. | `{"cmd":"set","data":{"i_curr_eq":N},"msg":"EQ_VIEW_INFO"}` → response: no source found | 0–18 in order: Standard(0), Bass(1), Flat(2), Boost(3), Treble and Bass(4), User(5), Music(6), Cinema(7), Night(8), News(9), Voice(10), ia_sound(11), Adaptive Sound Control(12), Movie(13), Bass Blast(14), Dolby Atmos(15), DTS Virtual X(16), Bass Boost Plus(17), DTS X(18). Names are per temescal; the README warns newer models need names in const.py. | none (LAN) | Named list is from temescal; not every bar supports all 19 | Not stated. HA reads `i_curr_eq` from EQ_VIEW_INFO. | read+write | No side effect documented | TV-side webOS sound mode (partial, see notes) | [1][2][8] | UNVERIFIED |
| 2 | `volume` | yes | `SPK_LIST_VIEW_INFO` key `i_vol` (temescal `set_volume`). HA clamps to `i_vol_min`/`i_vol_max`. | `{"cmd":"set","data":{"i_vol":N},"msg":"SPK_LIST_VIEW_INFO"}` → response: no source found | Integer. Min/max come from `i_vol_min`/`i_vol_max` in SPK_LIST_VIEW_INFO. Numeric bounds not in sources. | none | All models with 9741 per sources | Read `i_vol` from SPK_LIST_VIEW_INFO (HA) | none documented | keyseq not verified; unsupported on TV-side route | [1][8] | UNVERIFIED |
| 3 | `mute` | yes | `SPK_LIST_VIEW_INFO` key `b_mute` (temescal `set_mute`). | `{"cmd":"set","data":{"b_mute":true},"msg":"SPK_LIST_VIEW_INFO"}` → response: no source found | bool | none | not stated | Read `b_mute` from SPK_LIST_VIEW_INFO (HA) | none documented | unsupported | [1][8] | UNVERIFIED |
| 4 | `audio_output` | partial | Bar side: input/function select via `FUNC_VIEW_INFO` `i_curr_func` (temescal `set_func`). Input list from `ai_func_list` (HA `select_source`). TV side output target is a separate webOS call: `ssap://com.webos.service.apiadapter/audio/getSoundOutput` and `changeSoundOutput` (community libraries; not in official LS2 audio reference). Those TV-side values are tv_speaker, external_arc, external_optical, bt_soundbar, headphone, lineout. | `{"cmd":"set","data":{"i_curr_func":N},"msg":"FUNC_VIEW_INFO"}` → response: no source found. TV side: `ssap://com.webos.service.apiadapter/audio/changeSoundOutput {"output":"external_arc"}` (source reports the value; response no source found) | Bar func indices: Wifi(0), Bluetooth(1), Portable(2), Aux(3), Optical(4), CP(5), HDMI(6), ARC(7), Spotify(8), Optical2(9), HDMI2(10), HDMI3(11), LG TV(12), Mic(13), Chromecast(14), Optical/HDMI ARC(15), LG Optical(16), FM(17), USB(18), USB2(19). Real SN unit reports ai_func_list [0,1,15,6,19], verified usable [0,1,4,6,19,20]. | none on bar; TV-side needs webOS pairing (not verified) | SN-series list differs from temescal table | Read `i_curr_func` from FUNC_VIEW_INFO (HA). SN: standby = parked on network input. | Switching input can change TV output routing (TV side, not verified) | keyseq:unverified; deeplink: no source found | [1][8][9][13][14][15] | UNVERIFIED |
| 5 | `dialogue_enhance` | partial | No separate dialogue toggle found. Closest: EQ preset "Voice" (index 10) via `i_curr_eq`. | Same as row 1 with `"i_curr_eq":10` | Preset only | none | not stated | Read via EQ_VIEW_INFO `i_curr_eq` | Replaces other EQ preset | Not found on TV side: no source found | [1] | UNVERIFIED |
| 6 | `auto_volume` | partial | `SETTING_VIEW_INFO` key `b_auto_vol` (temescal `set_avc`). HA does not read it. | `{"cmd":"set","data":{"b_auto_vol":true},"msg":"SETTING_VIEW_INFO"}` → response: no source found | bool | none | Not stated | write-only per sources (no read observed) | Not documented | unsupported | [1][8] | UNVERIFIED |
| 7 | `drc_night` | partial | Night mode: `SETTING_VIEW_INFO` `b_night_mode` (temescal `set_night_mode`). DRC: `b_drc` (temescal `set_drc`). Night mode appears as EQ preset "Night" too. HA does not read `b_night_mode` or `b_auto_vol`. | `{"cmd":"set","data":{"b_night_mode":true},"msg":"SETTING_VIEW_INFO"}` → response: no source found | bool | none | Not stated | write-only per sources | Not documented | unsupported | [1][8][9] | UNVERIFIED |
| 8 | `eq_bands` | no | No band-gain setter in any source. Only the preset index `i_curr_eq` is writable. Band count, frequencies and gain range: no source found. | n/a | n/a | n/a | n/a | n/a | n/a | Use EQ preset (row 1) | [1][8][9] | UNVERIFIED |
| 9 | `bass` | partial | Read-only per sources: `i_bass` in `EQ_VIEW_INFO`. ha-lg-soundbar-plus says "reported and not yet exposed". sn11rg lists bass as a control but says it is untested. | Read: `{"cmd":"get","msg":"EQ_VIEW_INFO"}` → response field `i_bass` (no full response example) | Range: no source found | none | Not stated | read (partial) | none | Use EQ preset "Bass" (index 1) or "Bass Boost Plus" (17) | [1][7][8][9] | UNVERIFIED |
| 10 | `treble` | partial | Read-only per sources: `i_treble` in `EQ_VIEW_INFO`. Same notes as bass. | Read: `{"cmd":"get","msg":"EQ_VIEW_INFO"}` → `i_treble` (no full response example) | Range: no source found | none | Not stated | read (partial) | none | EQ preset "Treble and Bass" (4) | [1][7][8][9] | UNVERIFIED |
| 11 | `balance` | no | No balance key in any source. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | no source found | UNVERIFIED |
| 12 | `virtual_surround` | partial | NeuralX upmix: `SETTING_VIEW_INFO` `b_neuralx` (temescal `set_neuralx`). This is upmix, not Virtual:X. EQ presets "DTS Virtual X" (16) and "DTS X" (18) also exist. | `{"cmd":"set","data":{"b_neuralx":true},"msg":"SETTING_VIEW_INFO"}` → response: no source found | bool | none | Not stated | No read observed in sources | Not documented | unsupported | [1][3][8] | UNVERIFIED |
| 13 | `atmos` | no | No Atmos on/off key in any source. Preset "Dolby Atmos" (15) is an EQ preset, not a passthrough toggle. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 14 | `digital_out_format` | no | No source found for bar-side digital format. TV-side webOS "sound_mode" values (passThrough, auto, pcm) appear in one HA thread; not bar-side. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [18] | UNVERIFIED |
| 15 | `earc_mode` | no | No bar-side key. TV-side eARC toggle exists in the TV UI; no network key found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [19][20] | UNVERIFIED |
| 16 | `av_sync` | yes | `SETTING_VIEW_INFO` key `i_av_sync` (temescal `set_av_sync`). Note: webOS also has an `avSync` key on the TV (community, webOS 26). | `{"cmd":"set","data":{"i_av_sync":N},"msg":"SETTING_VIEW_INFO"}` → response: no source found | Integer. Unit and range: no source found | none | Not stated | No read key seen in HA | Not documented | TV-side avSync: partial (community only) | [1][17] | UNVERIFIED |
| 17 | `digital_out_delay` | no | No source found for a separate delay key. `i_av_sync` (row 16) is the only delay-like key. | n/a | n/a | n/a | n/a | n/a | n/a | Use row 16 if it is the same thing; no source found | [1] | UNVERIFIED |
| 18 | `room_calibration` | no | No calibration key in any source. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | no source found | UNVERIFIED |
| 19 | `adaptive_sound` | partial | EQ presets "Adaptive Sound Control" (12) and "ia_sound" (11) via `i_curr_eq`. Preset selection only. | Same as row 1 with `"i_curr_eq":12` | Preset only | none | Not stated | Read via `i_curr_eq` | none | unsupported beyond preset | [1] | UNVERIFIED |
| 20 | `bt_audio_device` | partial | Bluetooth is a func index (1) selected via `i_curr_func`. No paired-device list, connect or disconnect key found. `SETTING_VIEW_INFO` has `b_bt_standby` and `b_conn_bt_limit` (temescal), which are not device selection. | `{"cmd":"set","data":{"i_curr_func":1},"msg":"FUNC_VIEW_INFO"}` → no source found | Paired list: no source found | none | Not stated | Read `i_curr_func` | Connect to BT by selecting input | keyseq unverified | [1][2] | UNVERIFIED |
| 21 | `bt_dual_audio` | no | No Multi Output / Sound Share equivalent found for LG bars. WOW Orchestra is a different feature (see combo section). | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | no source found | UNVERIFIED |
| 22 | `headphone_volume` | no | No bar-side headphone key. TV-side `headphone` value appears in apiadapter output list (community). Not bar. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | [14] | UNVERIFIED |
| 23 | `audio_description` | no | No source found for AD on the bar. TV-side AD is a webOS accessibility setting; no key found. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | no source found | UNVERIFIED |
| 24 | `placement_eq` | no | No placement/wall-mount key in any source. | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | no source found | UNVERIFIED |
| 25 | `channel_levels` | yes | `SETTING_VIEW_INFO` keys: `i_woofer_level` (set_woofer_level), `i_rear_level` (set_rear_level), `i_top_level` (set_top_level), `i_center_level` (set_center_level). `b_rear` enables rear control. HA reads `i_woofer_min/max/level` and `i_rear_min/max/level` from SETTING_VIEW_INFO. | `{"cmd":"set","data":{"i_woofer_level":21},"msg":"SETTING_VIEW_INFO"}` → response: no source found. Read example from a real SN unit: `i_woofer_min:-15`, `i_woofer_max:6`, `i_woofer_level:21`. | Woofer raw: wire unsigned; dB = raw + min (ha-lg-soundbar-plus). Example: min -15, max 6, level 21. Rear and center ranges: no source found (except rear min/max keys named). | none | SN-series; other series unverified | Read woofer/rear via SETTING_VIEW_INFO (HA). Center read: no source found. | Not documented | keyseq unsupported | [1][8][9] | UNVERIFIED |

## TV + soundbar combo modes

Question: can WOW Orchestra be toggled or read over the network? Answer from sources: no documented path. Details below.

### LG WOW Orchestra / WOW Interface / WOWCAST
- WOW Orchestra: plays TV speakers and the soundbar at once. Requires both TV and bar to support it. Activates automatically when the bar connects to the TV. Official LG pages: [18].
- WOW Interface: on-screen soundbar menu on the TV, opened with the TV remote. Official: [18].
- WOWCAST: wireless TV-to-bar link. Third-party guide says WOWCAST supports Orchestra the same way eARC does. Low-quality aggregator: [18][21].
- Bar-side toggle over 9741: no source found. temescal, aiotemescal, and HA `lg_soundbar` list no Orchestra or WOW key.
- TV-side via webOS settings: no source found for an official key. webosbrew's hidden-settings list has no sound or WOW category. Its only keys are general `noSignalScreenSaver`, network `allowMobileDeviceAccess` and time `autoOff15Min` [15].
- TV-side via luna/SSAP `setSystemSettings`: community reports 401 insufficient permissions after a firmware change and "404 no such service or method" on most firmware. Workarounds use an alert `onclose` luna URI (dialog bridge). Not an official API: [15][16].
- Rooted project that keeps dual output active by SSAP on 127.0.0.1:3000 and a luna-send watchdog: [16]. Root required. Author says webOS resets it after boot, input change and firmware update.
- Read-back: no source found for either path.

### Samsung Q-Symphony (comparison)
- Samsung TV + Samsung Q soundbar, blends bar drivers with TV speakers. Wired connection required per Samsung: [22]. Brand-locked. Network control: no source found for this report.

### Sony Acoustic Center Sync (comparison)
- Brand-locked to Sony bar + BRAVIA XR. Sources conflict on whether it combines speakers or uses the screen as center. Requires a sync cable per one source. SamMobile 2024 piece is the best reference: [21]. Network control: no source found.

## HDMI-CEC / eARC behaviour

- SIMPLINK is the LG name for HDMI-CEC. LG help: with SIMPLINK on and HDMI (ARC), the TV remote adjusts the connected device volume: [19].
- eARC needs both SIMPLINK and eARC Support in webOS settings (general guide, low quality): [24]. Menu placement varies by model.
- Bar-side blocks: some bars have "TV Remote Control" or "CEC Volume" disable toggles (general guide, low quality): [24]. Bar-side key names for these: no source found in temescal. temescal `set_tv_remote` writes `b_tv_remote`, and `set_auto_power` writes `b_auto_power`, under SETTING_VIEW_INFO [1].
- TV `soundOutput` values (community-reported, not in official LS2 reference): tv_speaker, external_arc, external_optical, bt_soundbar, headphone, lineout. Real TV log showed `soundOutput: 'external_arc'` [14][20]. Wrong value sends error "There is No matched extended item: soundOutput" when `optical` is used instead of `external_optical` [14].
- Official webOS reference: `com.webos.service.audio` `getSoundOutput`, field `soundOutput`, example value `pcm_output`. Does not list external_arc: [13].
- eARC volume on rooted TVs: a volume overlay activates only while soundOutput is external_arc, reads soundbar volume from webOS, and falls back to TV master volume on firmware without that interface. The author says the fallback is not a confirmed soundbar reading: [20].
- What the phone can still read over 9741 when the bar is on ARC/eARC: the bar's own `i_vol`, `b_mute`, `i_curr_func`, `i_curr_eq`, `i_woofer_level` and similar. These come from the bar and do not depend on the TV's soundOutput. No source found that says otherwise. Phone reads of TV soundOutput need webOS SSAP with a client key (auth not verified).
- Read the bar's `i_curr_func` for input state. HA reads ARC as a func entry (index 7 in temescal table) but the SN-series list differs (row 4). No source confirms ARC is reported in SN `ai_func_list`.

## Protocol notes

Transport
- TCP port 9741 on the bar. Default in temescal `__init__(address, port=9741)` [1]. Override via `TEMESCAL_PORT` documented in aiotemescal tests [3].
- Some recent models controlled only through LG ThinQ do not open 9741 [5].
- Port observation: LG SP8YA port 9741 open, and the LG app's traffic confirmed on it with a sniffer [6].
- No discovery mechanism documented here. HA moved to zeroconf discovery and aiotemescal [11].

Framing (from temescal `__init__.py`, extracted by summary, verify against raw source)
- Send: `bytearray([0x10, 0x00, 0x00, 0x00, length])` followed by the encrypted payload, where `length` is the payload length as one byte.
- Receive: read 1 byte, must be `0x10`; read 4 bytes big-endian (`struct.unpack(">I")`); read that many bytes; decrypt; `json.loads`.
- Inconsistency: sender writes a single length byte, so payloads over 255 bytes raise an error. Receiver expects 4 bytes. Any implementation should write a 4-byte big-endian length.
- Cipher: AES, MODE_CBC, 32-byte key, 16-byte IV, all fixed.
- Padding: `padlen = 16 - (len(data) % 16)`, each pad byte = `chr(padlen)`. Decrypt: last byte = pad length, strip, decode UTF-8.
- Key as extracted: `T^&*J%^7tr~4^%^&I(o%^!jIJ__+a0 k` (32 bytes).
- IV as extracted: `'%^Ur7gy$~t+f)%@` (16 bytes).
- These constants are public and shared by all clients. Verify against the raw file before implementing.

Message shape
- Get: `{"cmd":"get","msg":"<TYPE>"}` (no `data`).
- Set: `{"cmd":"set","data":{...},"msg":"<TYPE>"}`.
- Message types used by temescal: EQ_VIEW_INFO, SPK_LIST_VIEW_INFO, PLAY_INFO, FUNC_VIEW_INFO, SETTING_VIEW_INFO, PRODUCT_INFO, C4A_SETTING_INFO, RADIO_VIEW_INFO, SHARE_AP_INFO, UPDATE_VIEW_INFO, BUILD_INFO_DEV, OPTION_INFO_DEV, MAC_INFO_DEV, MEM_MON_DEV, TEST_DEV, TEST_TONE_REQ, FACTORY_SET_REQ [1].
- Response JSON: a `msg` and `data` shape is implied but no full example is quoted in any source. Keys read by HA are listed in row notes [8].
- temescal `get_info` uses SPK_LIST_VIEW_INFO (HA reads volume, mute, function, power from it) [1][8].
- Full response example: no source found.

Power
- temescal (`set_power`): aiotemescal sends `b_powerkey` [3]. HA `_set_power` writes `{"cmd":"set","data":{"b_powerkey":status},"msg":"SPK_LIST_VIEW_INFO"}` [8].
- SN-series: `b_powerkey` produces no response and no state change. `b_powerstatus`, `b_power`, `i_power`, `b_standby` unsupported on SN [9]. S95TR reports `b_powerstatus` per another project cited in [9]. Model-year split unverified.

Read quirks (SN, one project) [9]
- PLAY_INFO is pushed but never retracted; stale track can persist.
- Sleep timer accepted but no standby behaviour.
- Bar does not announce standby.
- Idle reply to a PLAY_INFO query is `{}`.
- Examples quoted: `i_curr_func: 4` returned while TV off.

Keepalive and reconnect (aiotemescal) [3]
- Persistent connection, reconnect backoff 1 to 5 s.
- TCP keepalive + `TCP_USER_TIMEOUT` (Linux, about 10 s).
- If no traffic for 30 s (`idle_timeout`) while reporting on, send SPK_LIST_VIEW_INFO and reconnect if no answer.
- Some devices wake when asked for state in standby; some stop sending updates after manual off [3].

Google Cast
- No local Cast volume protocol for LG bars found in sources. Owner's manuals say volume is changed via the Google Home app or voice, and the TV remote volume works via HDMI-CEC/SIMPLINK or LG Sound Sync, not Cast [23]. Cast port and API: no source found.

Error codes and rate limits: no source found.

Firmware and model-year differences
- SK10Y: PRODUCT_INFO omits `s_model_name` and `s_uuid` [10].
- SN-series: see power and func notes above [9].
- SP8YA: tested by aiotemescal [3][6].
- S95Q: listed as a documented device page in aiotemescal [3].
- ThinQ-only recent models: no 9741 [5].
- Input/sound-mode indices from newer models need names in const.py [3]. No table by year.

Reference implementations
- google/python-temescal (archived 2024-05-28; read-only) [1][2][4].
- fthiery/aiotemescal, asyncio rewrite [3][4].
- Home Assistant `lg_soundbar` core integration (migrating to aiotemescal) [8][11][12].
- ha-lg-soundbar-plus (SN-series fixes) [9].
- gladys-lg-soundbar (ThinQ caveat) [5].
- lgsb.js (JS client) [6].
- lgsb2mqtt (MQTT bridge) — https://github.com/hobbyquaker/lgsb2mqtt — listed in search results only; not fetched, contents unverified.
- sn11rg-soundbar: a Wowcast workaround project; bass and treble listed as controls, untested [7].

Open gaps to close in 0C
- Capture one real response for SETTING_VIEW_INFO and EQ_VIEW_INFO to pin the response shapes.
- Confirm the `b_powerkey` behaviour on SN, SC and SG separately.
- Confirm whether `i_bass`/`i_treble` are writable on any firmware.
- Confirm the TV-side soundOutput values against a real webOS firmware log.
- Confirm WOW Orchestra on-screen state readability. No network path found.

## Sources
[1] google/python-temescal, temescal/__init__.py — https://github.com/google/python-temescal/blob/master/temescal/__init__.py (cipher, key/IV, framing, default port 9741, message types, set_* keys, EQ and function name tables)
[2] google/python-temescal, README — https://github.com/google/python-temescal/blob/master/README.md (archived, read-only status)
[3] fthiery/aiotemescal — https://github.com/fthiery/aiotemescal (rewrite; port override; keepalive; idle detection; tested SP8YA; b_powerkey for set_power; SPK_LIST s_user_name)
[4] aiotemescal 0.4.0 on PyPI — https://pypi.org/project/aiotemescal/0.4.0/ (port override via TEMESCAL_PORT)
[5] William-De71/gladys-lg-soundbar — https://github.com/William-De71/gladys-lg-soundbar (ThinQ-only models do not open 9741; 0x10 + length + AES-256-CBC framing)
[6] msloth/lgsb.js — https://github.com/msloth/lgsb.js/ (SP8YA port 9741 open; sniffed app traffic)
[7] samstevenson3265-design/sn11rg-soundbar — https://github.com/samstevenson3265-design/sn11rg-soundbar (Wowcast workaround; bass/treble listed, untested)
[8] Home Assistant core, lg_soundbar/media_player.py — https://github.com/home-assistant/core/blob/dev/homeassistant/components/lg_soundbar/media_player.py (outgoing calls and incoming keys per msg type; no night/AVC read)
[9] yf22jh-glitch/ha-lg-soundbar-plus — https://github.com/yf22jh-glitch/ha-lg-soundbar-plus (SN-series quirks; b_powerkey no response; ai_func_list; woofer range; unsigned trim)
[10] rorygallagher2024/glasshouse issue #1840 — https://github.com/rorygallagher2024/glasshouse/issues/1840 (SK10Y PRODUCT_INFO omits s_model_name, s_uuid)
[11] home-assistant/core PR #190126 (move to aiotemescal) — https://github.com/home-assistant/core/pull/190126
[12] home-assistant/core issue #194038 (archived source library) — https://github.com/home-assistant/core/issues/194038
[13] webOS OSE, com.webos.service.audio reference — https://www.webosose.org/docs/reference/ls2-api/com-webos-service-audio/ (getSoundOutput, soundOutput, example pcm_output)
[14] Homey community, LG webOS integration (external_arc log; apiadapter value list) — https://community.homey.app/t/lg-webos-better-integration/15007?page=24 ; Home Assistant issue #102956 (external_optical error) — https://github.com/home-assistant/core/issues/102956 ; Home Assistant feature request — https://community.home-assistant.io/t/lg-webos-support-digital-sound-output-setting/445637
[15] webosbrew.org, hidden system settings — https://www.webosbrew.org/pages/hidden-system-settings (only general, network, time keys; allowMobileDeviceAccess)
[16] andreisava92-boop/webos-orchestra — https://github.com/andreisava92-boop/webos-orchestra (rooted dual-output daemon; SSAP 127.0.0.1:3000; luna-send watchdog)
[17] spydey74/lg-webos-bsc — https://github.com/spydey74/lg-webos-bsc (webOS 26 sound keys: soundMode, soundOutput, digitalAudioPriority, eArcSupport, avSync; setSystemSettings 401)
[18] LG WoW Orchestra help — https://www.lg.com/ca_en/support/product-support/troubleshoot/help-library/cs-CT52001643-20153462402826/ ; LG S30A WOW Orchestra/Interface page — https://www.lg.com/sa_en/partners/speakers/soundbars/s30a/ ; third-party WOW explainer (low quality) — https://shophighspeed.com/guides/lg-wow-orchestra/
[19] LG help, TV speakers and SIMPLINK — https://www.lg.com/levant_en/support/product-help/CT20158005-1437134931767OLT
[20] emoorpheus/eArcNG — https://github.com/emoorpheus/eArcNG ; danzig666/Webos-EARC-Volume-Overlay — https://github.com/danzig666/Webos-EARC-Volume-Overlay
[21] SamMobile, Sony Acoustic Center Sync — https://www.sammobile.com/news/sony-bravia-soundbar-acoustic-center-sync-copy-q-symphony/ (2024; may be dated)
[22] Samsung Q-series soundbar, Q-Symphony — https://www.samsung.com/sg/audio-devices/q-series-soundbar
[23] LG SC9S owner's manual (Google Home, TV remote volume, Cast) — https://www.retailspecs.com/files/pdf/attachment/121308/LG-SC9S-owners-manual.pdf
[24] GearTrouble, LG TV eARC not working (low quality) — https://geartrouble.com/lg-tv-earc-not-working/
