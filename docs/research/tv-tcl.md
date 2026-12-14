# TCL TVs (Google TV / Android TV, Roku TV, Fire TV, Linux/Novatek and China T-Cast variants) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

Scope note: TCL does not publish a LAN control API for any of its OS variants. Everything below comes from community reverse engineering, decompiled apps, and open-source integrations. Most sources name one or two specific models and firmware builds. Nothing here is verified on hardware. Every row is `UNVERIFIED`.

## Summary

- No official TCL LAN API exists for any variant. Control surfaces are: (a) remote-key protocols, (b) ADB over TCP 5555 with Android settings and service calls, (c) Roku ECP on port 8060 for Roku TCL sets, and (d) a China-region T-Cast/TCL+ protocol (TCP 6553).
- Google TV / Android TV sets (MediaTek and Realtek platforms) have the richest control. The Android TV Remote v2 protocol (TLS 6466/6467, pairing once with an on-screen code) covers navigation, power, mute and volume step. It does not cover picture or sound settings. [2][10]
- Picture and sound settings are reachable only through ADB on Google TV. The best-documented route is `am startservice` to `com.tcl.settings.ShowWindowService` with `SHOW_WINDOW`, which opens TCL's own panel and can set picture mode and brightness. [6][13][15]
- Absolute volume set and volume/state read-back are not documented for the remote-key protocols. Roku ECP exposes a read (`query/audio-device`, Roku OS 16.1+) but no absolute set. [5]
- Sound settings beyond volume/mute (EQ, DRC, AVL, dialogue, eARC mode, av-sync, Bluetooth, room calibration, audio description) have no source in this research. Most rows are `no`.
- Picture settings beyond picture mode, backlight, contrast, brightness, sharpness, colour, tint, noise reduction and aspect have no source. Most rows are `no`.
- Biggest gap: no verified settings key or write path for any picture or sound value on any TCL Google TV firmware. The `tcl_sys_*` keys in one settings dump [16] and the `tcl_tv_display` service calls [15] are the only concrete leads, and both are device-specific.

Counts: yes 0 · partial 21 · no 29 (50 rows).

## Tweak matrix

Platform column is folded into "Years / FW / region". Roku-specific behaviour is noted per row where it differs.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | sound_mode | partial | ADB keyevent navigation into TCL Sound menu. Sound preset names are menu items; no settings key or intent for writing the preset was found. | Sequence of `input keyevent 20 / 23` steps into Display & Sound > Sound (tanase-sebastian, Dec 2025). No response channel. | Preset names not enumerated in sources. Menu item: "Sound preset" with Reset. | adb (pairing or 5555) | Google TV, TCL 43C645 / 55S450G class [15]; menu path in TCL support page [14] | no | UI flicker; step count breaks if menu order differs by model | `keyseq:` Settings > Sound > Sound preset [14] | [14][15] | UNVERIFIED |
| 2 | volume | partial | Remote-key protocol: step up/down only. Google TV via Android TV Remote v2 `KEYCODE_VOLUME_UP/DOWN`. China T-Cast: key 21/22. Roku: `keypress/VolumeUp`, `VolumeDown`. | Roku: `POST http://<ip>:8060/keypress/VolumeUp` (response code not captured in fetched text [5]). T-Cast: `149>>21` [11][12]. Remote v2 key name list not fetched [10]. | Step only. Absolute set not documented on any variant. Roku `query/audio-device` reads level (Roku OS 16.1+). | pairing-token (Remote v2); none (T-Cast handshake, see Protocol notes); none (Roku, if "Control by mobile apps" is Enabled) | Google TV (Remote v2; builds per model not enumerated in [2]); China TCL+/T-Cast [11][12]; Roku OS 14.1+ gate [5] | write-only on Google TV and T-Cast. read+write on Roku (read via `query/audio-device`) [5]. | Volume bar overlay on TV. Step size may be 2 with Accessibility on (bug report) [3]. | None documented. | `keyseq:` (not needed for step) | [2][5][10][11][12] | UNVERIFIED |
| 3 | mute | partial | Remote-key toggle. Remote v2 `KEYCODE_MUTE`. T-Cast key 23 (toggle) or `131>>true/false` (may fail on China firmware) [12]. Roku `keypress/VolumeMute`. | T-Cast: `149>>23` (toggle) [12]. Roku: `POST /keypress/VolumeMute`. | on/off toggle; set-to-state not documented except T-Cast `131>>true` / `131>>false` [12]. | as #2 | as #2 | Roku read via `query/audio-device` [5]; Google TV and T-Cast read not documented. | Overlay. | Blind toggle can desync state. | `keyseq:` Volume mute key via remote | [2][5][12] | UNVERIFIED |
| 4 | audio_output | partial | ADB. Opens the audio output screen (`androidtvremote2` optional ADB feature) and Digital audio out menu. No settings key for output target was found. | ADB: open audio output settings via `am start` or keyevent navigation [10]. | TV speaker / HDMI ARC / eARC / optical / Bluetooth; exact menu options not fetched. | adb | Google TV, TCL Q6C / C6K class [4][10] | no | Opens UI; eARC renegotiation possible. | Menu: Sound > Advanced > Digital audio out [14] | [4][10][14] | UNVERIFIED |
| 5 | dialogue_enhance | no | No source found. Dialogue enhancer is absent from the TCL Sound menu in TCL support [14]. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` (no source found) | [14] | UNVERIFIED |
| 6 | auto_volume | partial | Menu item "Auto Volume control" under Sound > Advanced settings [14]. Writing via adb keyevent nav is possible but not tested. No settings key found. | `input keyevent` navigation into Sound > Advanced > Auto Volume control (sequence not captured). | on/off | adb | Google TV [14] | no | UI nav fragile | `keyseq:` Sound > Advanced settings > Auto Volume control [14] | [14] | UNVERIFIED |
| 7 | drc_night | no | No TCL key or menu item found. A `tcl_sys_audio_*` settings dump lists a night-mode key, name not captured in the fetched text [16]. | no source found (read lead only: `settings list global` [16]) | no source found | adb | Google TV [16] | unverified read lead only | none | `unsupported` | [16] | UNVERIFIED |
| 8 | eq_bands | no | No source found for band count, frequencies or gain. A `tcl_sys_audio_*` dump mentions an EQ band key [16]. | no source found | no source found | adb | Google TV [16] | no | none | `unsupported` | [16] | UNVERIFIED |
| 9 | bass | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 10 | treble | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 11 | balance | partial | Read lead: `tcl_sys_audio_balance=0` appears in one device's global settings dump [16]. Write path not verified. Menu: Sound > Advanced > Balance [14]. | Read: `adb shell settings list global` (lists `tcl_sys_audio_balance=0`) [16]. Write: no source found. | L/R offset; range not stated in sources. | adb | Google TV [14][16] | read (lead only) | none known | `keyseq:` Sound > Advanced > Balance [14] | [14][16] | UNVERIFIED |
| 12 | virtual_surround | partial | Sound processing modes menu: Auto, Dolby Atmos, DTS Virtual:X, OFF [22]. No settings key found. | adb keyevent navigation (no sequence captured). | Auto / Dolby Atmos / DTS Virtual:X / OFF [22] | adb | TCL Google TV user guide [22] | no | UI nav | `keyseq:` Sound menu > processing mode [22] | [22] | UNVERIFIED |
| 13 | atmos | partial | Read lead: `tcl_sys_audio_atmos=1` in one device's settings dump [16]. Menu label is Dolby Atmos under processing modes [22]. An XDA user says the Dolby toggle is EQ and virtualisation, not Atmos output [16][22]. Semantics unclear. | Read: `settings list global` → `tcl_sys_audio_atmos=1` [16]. Write: no source found. | 0 / 1 (observed value only) | adb | Google TV [16][22] | read (lead only) | Unknown | `keyseq:` Sound menu > Dolby Atmos [22] | [16][22] | UNVERIFIED |
| 14 | digital_out_format | partial | Settings Advanced > Digital audio out: Pass Through, PCM, Auto [14][22]. Dump shows `tcl_sys_audio_spdif_outmode=1` [16]. Write key not verified. | Read: `settings list global` → `tcl_sys_audio_spdif_outmode=1` [16]. Write: keyseq into menu. | Pass Through / PCM / Auto [22] (key value map unknown) | adb | Google TV [14][16][22] | read (lead only) | Changing to PCM may limit multichannel | `keyseq:` Settings > Sound > Advanced > Digital audio out [14] | [14][16][22] | UNVERIFIED |
| 15 | earc_mode | no | No eARC on/off/auto setting found. Workaround for eARC audio dropouts reselects the HDMI passthrough input via intent so the TV renegotiates output [21]. | `adb shell am start -a android.intent.action.VIEW -d content://android.media.tv/passthrough/com.tcl.tvinput%2F.TvPassThroughService%2FHW15` [9] (same family as [15]). | no source found for a mode value | adb | Google TV, passthrough input IDs vary per device [9][15][21] | no | Input switch on screen | `deeplink:` passthrough content URI (input ID varies) [9][21] | [9][15][21] | UNVERIFIED |
| 16 | av_sync | no | No source found for lip-sync offset on TCL. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 17 | digital_out_delay | partial | Menu item "Digital audio out delay", shown only when Digital audio out is PCM [14]. | keyseq into Sound > Advanced. | ms/steps not stated in sources. | adb | Google TV [14] | no | UI nav | `keyseq:` Sound > Advanced > Digital audio out delay [14] | [14] | UNVERIFIED |
| 18 | room_calibration | no | No source found. TCL menu lists TV placement only [14]. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | [14] | UNVERIFIED |
| 19 | adaptive_sound | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 20 | bt_audio_device | no | No source found for TCL Bluetooth audio over LAN. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 21 | bt_dual_audio | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 22 | headphone_volume | no | No source found. "Audio only" mode exists in the Sound menu (screen off, sound on) [14], not a headphone level. | no source found | no source found | no source found | no source found | no source found | no source found | `keyseq:` Sound > Audio only [14] (not the same tweak) | [14] | UNVERIFIED |
| 23 | audio_description | no | No source found for TCL audio description. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 24 | placement_eq | partial | Menu item "TV placement" under Sound [14]. Mapping to placement compensation is inferred from the name. | keyseq into Sound > TV placement. | Placement options not stated in sources. | adb | Google TV [14] | no | UI nav | `keyseq:` Sound > TV placement [14] | [14] | UNVERIFIED |
| 25 | channel_levels | no | No source found for sub, centre, rear or height levels. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 26 | picture_mode | partial | ADB. `am startservice` to TCL settings `ShowWindowService` with `SHOW_WINDOW`, `--es Type picture`, `--es ITEM picture_mode`, `--es MOTION SET`, then the mode name [6][13]. Read: refresh via logcat watcher and the integration's refresh action [6]. | `adb shell am startservice -n com.android.tv.settings/com.tcl.settings.ShowWindowService -a com.tcl.settings.SHOW_WINDOW --es Type picture` [13]. Mode set: `--es ITEM picture_mode --es MOTION SET`, plus a mode-value extra whose name was not captured in the fetched text [6]. Read: `service call tcl_tv_display 27` reported in community snippet only [15]. | Keys: smart, vivid, standard, sport, movie [6]. Labels are localised; a map in the integration must match the display language [6]. Movie/HDR may use raw internal modes [6]. | adb (5555; pairing per model) | Google TV, MediaTek MT5867/MT9689 class; tested TCL Google TV Android 12, TvSettings 3.30.02 [6]; Q651G Android 12 [13]. Fire TV variant: picture menu via keyseq [18]. | read+write (read via integration refresh [6]; read via service call unverified [15]) | Opens a short settings window (about 0.3 s confirmation) [6]. Overrides survive until app switch or 4 h [6]. | `keyseq:` Settings > Picture > Picture preset (menu path [14]) | [6][13][14][15][18] | UNVERIFIED |
| 27 | backlight | partial | Two paths. (a) `service call tcl_tv_display 100 i32 0 i32 <0-100> i32 0` sets, `101` reads (hex, 0x32 = 50) [15]. Blocked by SELinux from shell on some devices [15][6]. (b) `am startservice ... --es ITEM brightness --es MOTION SET --es MOTION_VALUE <0-100>` opens a UI slider, cannot read value [15]. | (a) `adb shell service call tcl_tv_display 100 i32 0 i32 50 i32 0` → no reply expected; `adb shell service call tcl_tv_display 101` → `Parcel(00000000 00000032 '....2...')` [15]. (b) `adb shell am startservice -n com.tcl.settings/.ShowWindowService -a com.tcl.settings.SHOW_WINDOW --es Type Settings --es ITEM brightness --es MOTION SET --es MOTION_VALUE 50` [15]. | 0–100 [15] | adb | Reported on TCL 55S450G and 43C645 class [15]. Some devices: service not found or SELinux denial [15]. | read+write where (a) works; write-only for (b) | (b) leaves a slider open, closes with keyevent 4 [15]. | `keyseq:` Settings > Picture > Brightness [14] | [6][14][15] | UNVERIFIED |
| 28 | contrast | partial | Advanced > Brightness settings > Contrast [14]. Written only by menu navigation. | keyseq. | Range not stated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Advanced > Brightness settings > Contrast [14] | [14] | UNVERIFIED |
| 29 | brightness | partial | Mapping ambiguity. TCL Picture > Brightness is the top-level panel control [14]. "Brightness settings > Black level" is the black level [14]. The backlight service call is treated under #27. Menu path is the only path found. | keyseq. | Range not stated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Brightness or Advanced > Brightness settings > Black level [14] | [14] | UNVERIFIED |
| 30 | sharpness | partial | Advanced > Clarity > Sharpness [14]. | keyseq. | Range not stated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Advanced > Clarity > Sharpness [14] | [14] | UNVERIFIED |
| 31 | color | partial | Picture > Color saturation, and Advanced > Color > Color saturation [14]. | keyseq. | Range not stated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Color saturation [14] | [14] | UNVERIFIED |
| 32 | tint | partial | Advanced > Color > Tint [14]. | keyseq. | Range not stated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Advanced > Color > Tint [14] | [14] | UNVERIFIED |
| 33 | color_temp | no | No TCL color-temperature menu item in the cited support page [14]. No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | [14] | UNVERIFIED |
| 34 | white_balance | no | No source found outside TCL service/factory menus, which are not in scope [3]. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | [3] | UNVERIFIED |
| 35 | gamma | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 36 | local_dimming | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 37 | motion_smoothing | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 38 | noise_reduction | partial | Advanced > Clarity > Digital noise reduction [14]. | keyseq. | Range not stated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Advanced > Clarity > Digital noise reduction [14] | [14] | UNVERIFIED |
| 39 | dynamic_tone_mapping | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 40 | dynamic_contrast | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 41 | hdmi_black_level | no | No source found for RGB range or black level. The only HDMI setting found is HDMI Advanced Standard (EDID) [9], which is a different control. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | [9] | UNVERIFIED |
| 42 | color_gamut | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 43 | aspect_ratio | partial | Picture > Advanced > Screen settings > Screen mode [14]. Whether this equals aspect or overscan is not stated. | keyseq. | Screen mode options not enumerated. | adb | Google TV [14] | no | UI nav | `keyseq:` Picture > Advanced > Screen settings > Screen mode [14] | [14] | UNVERIFIED |
| 44 | game_mode | no | No source found for a TCL game-mode key or menu item. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 45 | vrr | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 46 | filmmaker_mode | no | No source found. "Movie" picture preset exists [6] but is not Filmmaker Mode. | no source found | no source found | no source found | no source found | no source found | no source found | `keyseq:` Picture preset > Movie (not the same tweak) [6] | [6] | UNVERIFIED |
| 47 | eye_comfort | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 48 | ambient_sensor | no | No source found. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 49 | dolby_vision_mode | no | No source found for DV picture mode control. | no source found | no source found | no source found | no source found | no source found | no source found | `unsupported` | none | UNVERIFIED |
| 50 | picture_reset | partial | Menu items "Picture reset" and "Apply all picture mode" (apply to current source or all sources) [14]. Roku: Settings > System > Advanced system settings > Factory reset (broader) [17]. | keyseq into Picture > Picture reset. | n/a | adb | Google TV [14]; Roku [17] | n/a | Resets picture settings for current source | `keyseq:` Settings > Picture > Picture reset [14] | [14][17] | UNVERIFIED |

## Protocol notes

### 1. Android TV Remote v2 (Google TV, Android TV)

- Transport: TLS. Pairing on TCP 6467. Persistent remote on TCP 6466. [2][10]
- Discovery: mDNS/NSD service `_androidtvremote2._tcp`. [10]
- Framing: protobuf messages. `polo.proto` for pairing, `remotemessage.proto` for commands. Length-prefixed with a varint. [10]
- Pairing: client generates a self-signed RSA 2048 certificate. The user types the 6-digit code shown on the TV. The certificate is stored and reused until the TV is reset. [10]
- Commands available per the README: d-pad, OK, back, home, power, mute, volume up/down, channel up/down, IME text input, app launch by package name or URL, push-to-talk audio (8 kHz mono 16-bit PCM). [10]
- Not covered by the fetched sources: key code values (`TvKeys` and `keys.py` were not retrievable), the `remotemessage.proto` field list, and whether the TV sends volume level or muted state back (proto file 404 on fetch, so unverified). Any state read-back claim for this protocol is `UNVERIFIED`. [10]
- Optional ADB features in the same library (requires network debugging on the TV): list and launch apps, switch HDMI/AV inputs and the Live TV tuner, open audio output settings and the quick settings panel. [10]

### 2. ADB over TCP (Google TV and Fire TV)

- Enable: Settings > Device Preferences > About > Android TV OS build, press OK seven times. Then Developer options > USB debugging. [3][26]
- Fire TV: Settings > My Fire TV > About, press centre seven times. Then Developer Options. [23]
- Connect: `adb connect <tv-ip>:5555`, accept the on-screen authorisation prompt. [3][9][15]
- Settings are not persistent across reboots on some builds per a guide's note (reported in a search snippet, not a fetched source). Treat as `UNVERIFIED`.
- One report says some TCL models show only an IP and port with no pairing code. Not verified.
- Settings namespaces: `settings list global` returns `tcl_sys_*` keys on at least one device (`tcl_sys_audio_atmos=1`, `tcl_sys_audio_balance=0`, `tcl_sys_audio_sound_mode=0`, `tcl_sys_audio_spdif_outmode=1`, `tcl_sys_country_code=NL`). Only one device's dump was fetched. Names and value meanings are not confirmed. [16]
- Write permission to the `tcl_sys_*` keys is not verified.
- Settings UI launch: `am start -a com.tcl.settings.action.QUICKSETTINGS` opens the quick menu. [15]
- Settings panels, Google TV Q651G (Android 12): `am startservice -n com.android.tv.settings/com.tcl.settings.ShowWindowService -a com.tcl.settings.SHOW_WINDOW --es Type picture`. The package `com.tcl.settings` is absent on that model. [13]
- Brightness slider: `am startservice -n com.tcl.settings/.ShowWindowService -a com.tcl.settings.SHOW_WINDOW --es Type Settings --es ITEM brightness --es MOTION SET --es MOTION_VALUE <0-100>`, then `input keyevent 4` to close. UI-based, no read-back. [15]
- Picture mode: `ShowWindowService` with `ITEM=picture_mode`, `MOTION=SET` and a mode key. SELinux blocks the direct `tcl_tv_display` binder call from the `shell` context on the tested devices. [6]
- Binder service `tcl_tv_display` (transaction 100 = set backlight `(type, value, act)`, 101 = get backlight). Reported working on one model and SELinux-denied (`scontext=u:r:shell:s0 tcontext=u:r:tcl_display_service:s0 tclass=binder`) on another. [15]
- Navigation fallback: `input keyevent 19` (up), `20` (down), `23` (enter). Key codes per a community guide, which says the sequence must be adapted per TV. [15]
- Input switching: `am start -a android.intent.action.VIEW -d content://com.tcl.tvinput%2F.TvPassThroughService%2F<HW id> -n com.tcl.tv/.TVActivity -f 0x10000000`. HW id varies per device. Reports conflict on whether it works. [9][15]
- Fire TV (Fire OS 7–8, TCL-branded models): picture mode set by navigating the picture settings menu over ADB with `couch-tv`. Mode names must match the on-screen names. Current Fire OS blocks TV-side apps from using ADB, not a computer. [18]
- Fire OS on Vega: no source found.

### 3. Roku TV (ECP)

- HTTP on TCP 8060. Commands are `POST /keypress/<KEY>`, `keydown/<KEY>`, `keyup/<KEY>`. [5][2]
- Prerequisite (Roku OS 14.1+): Settings > System > Advanced system settings > Control by mobile apps set to Enabled (or "Permissive" on some TCL manuals). Blocked keys return an HTTP error, code varies by device. [5][20]
- TCL manuals list "Default", "Permissive" and "Disabled" for network access. "Disabled" rejects all external commands. [20]
- TV-only: `query/tv-channels`, `query/tv-active-channel`, `ChannelUp/Down`, `InputTuner`, `InputHDMI1–4`, `InputAV1` keys. [5]
- Volume read: `GET /query/audio-device` (Roku OS 16.1+) returns global and per-destination volume and mute. Response format not captured in the fetched text. [5]
- Picture and sound settings: no ECP endpoint documented for picture mode, sound mode, audio output or picture values. One HA thread from several years ago reports no picture-mode API. Treat as current: none found. [5][17]
- Picture settings are per input and per picture mode on Roku TCL [17]. Audio options (S/PDIF, ARC) are under Settings > Audio [17]. Neither is reachable by ECP.
- Roku TCL 2020 firmware: RTI driver notes the TV cannot be woken over IP once in standby. [19]

### 4. TCL key protocol, TCP 4123 (older TCL smart TVs, Linux/Novatek S69/S79 class)

- TCP 4123 to the TV IP. [1][2][7][8]
- Message is XML: `<?xml version="1.0" encoding="utf-8"?><root><action name="setKey" eventAction="TR_DOWN" keyCode="{}" /></root>`, where `{}` is replaced with a key name (for example `TR_KEY_UP`, `TR_KEY_BACK`, `TR_KEY_POWER`). [7][8]
- Keepalive: the literal bytes `nop` sent every 20 s; the reply is read with `recv(2048)`. [7]
- Discovery (UPnP): SSDP to `239.255.255.250:1900`, `ST: upnp:rootdevice`, `MX: 2`. The client fetches each device description and requires `<manufacturer>` = `Novatek`. [7]
- Auth: none documented. The archived `prototux` project says the local shell has no protection, and the UPnP path is only IR-equivalent keys. [8]
- Power-off works over this port. Power-on needs Wake-on-LAN or CEC. Power-on failed after long idle even with Network Standby enabled. [1]
- Volume and picture key names on this protocol: no source found beyond `TR_KEY_*` names above.
- Reports conflict on whether `TR_EVENT` values other than `TR_DOWN` are needed for release. Not captured.

### 5. China-region TCL+ / T-Cast (MagiConnect), TCP 6553

- Discovery UDP 6537. Control TCP 6553. Screenshot over HTTP on 6554. [11][12]
- Frame format per [11]: 4-byte big-endian length prefix, UTF-8 `>>`-delimited fields, AES-128-CBC with a fixed key. The key is Base64 `i5GMnI2ampGLkYycjZqakQ==`, decoded then XORed with 0xFF, giving `tnscreentnscreen`. IV is `12 34 56 78 90 AB CD EF` repeated. [11]
- Conflict: [12] presents the same messages as plain `>>` text and says the fixed AES key is not authentication. It does not say the framing is encrypted. Whether `>>` payloads ride inside AES is `UNVERIFIED`.
- Handshake: `159>><name>>1>><id>>1` (plaintext per [11]). [11]
- Key press: `149>><code>` with codes 11–16 navigation, 18 menu, 19 home, 20 power (toggle), 21 volume up, 22 volume down, 23 mute (toggle), 29 input menu, 45 smart TV. [12]
- Volume query codes 130 and 136 were removed from the client. [11]
- Mute command `131>>true/false`, may not work on China-region firmware. [12]
- Apps: `223>>GET` (list), `223>>OPEN>><package>`. [11]
- Screenshot: `225>>`. [12]
- Inputs cannot be enumerated over T-Cast (HDMI). Must be user-defined key sequences. [12]
- Pairing: none. First use requires the TV to be on. [12]
- Companion app listing (MagiConnect, Google TV/Android TV and Roku TV, same Wi-Fi, AP isolation must be off) [24]. Note: the listing claims Roku support, but no Roku-side protocol is documented.

### 6. Known firmware and model breakage

- Volume reads were removed from the T-Cast client. Reported volume keys stop working on some firmware. [11]
- `setupwraith` package disable reportedly breaks volume on some Google TVs. [9]
- `com.android.sdksandbox` disable reportedly causes a boot loop. [9]
- `dolby_ms12_enable` settings changes had no effect on one Google TV Streamer thread. Not TCL-specific. [25]
- 2020-era TCL firmware cannot be woken over IP once in standby. [19]

### 7. Reference implementations

- Roku ECP: `mcfriend99/tclremote` (Remote v2 + ECP + 4123), `ravem/TCL-remote` (Remote v2 + ADB for TCL 50Q6C). [2][4]
- Remote v2 library: `tronikos/androidtvremote2`. [10]
- Picture mode via ADB: `stathisktm/ha-tvpicture` (HA integration, TCL Google TV). [6]
- Fire TV picture mode via ADB: `Seagey/couch-tv`. [18]
- Key 4123 XML: `Zigazou/opentclremote`, `prototux/TCL-TV-reverse-engineering` (archived). [7][8]
- T-Cast decompile: `maozheng92/tcl-tv-app-Decompilation` (HA integration, China T-Cast). [11][12]
- Dolby/eARC fix: `hemmachat/earc-audio-fix-for-tcl`. [21]
- Debloat and settings paths: `tomgould/tcl-google-tv-tools`, `mojothemonkey2/TCL_Guide`. [3][9]

## Sources

[1] featherbear, tcl-link (TCL TV protocol RE, TCP 4123 power-off, FFalcon 50UF1 / TCL 50DP648) — https://github.com/featherbear/tcl-link (power-off over port 4123; power-on via WoL or CEC; no payloads)
[2] mcfriend99, tclremote (Remote v2 on 6466/6467; ECP on 8060; older TCL on 4123) — https://github.com/mcfriend99/tclremote (ports, pairing, command list)
[3] mojothemonkey2, TCL_Guide (ADB 5555, pm/appops, settings menu paths, TCL C645K firmware) — https://github.com/mojothemonkey2/TCL_Guide
[4] ravem, TCL-remote (TCL 50Q6C, Remote v2 + ADB) — https://github.com/ravem/TCL-remote
[5] Roku, External Control Protocol — https://developer.roku.com/dev/docs/external-control-api (ECP endpoints, query/audio-device, Control by mobile apps prerequisite)
[6] stathisktm, ha-tvpicture (picture mode via ShowWindowService, mode keys, SELinux note, tested build) — https://github.com/stathisktm/ha-tvpicture
[7] Zigazou, opentclremote (XML setKey, keepalive, UPnP discovery, Novatek check) — https://github.com/Zigazou/opentclremote
[8] prototux, TCL-TV-reverse-engineering (archived; UPnP, local shell, Novatek S69 note) — https://github.com/prototux/TCL-TV-reverse-engineering
[9] tomgould, tcl-google-tv-tools (ADB, package names, passthrough intent, TCL 65C6K Android 14) — https://github.com/tomgould/tcl-google-tv-tools
[10] tronikos, androidtvremote2 (Remote v2, pairing, ADB optional features) — https://github.com/tronikos/androidtvremote2
[11] maozheng92, tcl-tv-app-Decompilation PR #1 (T-Cast framing, AES, ports, handshake) — https://github.com/maozheng92/tcl-tv-app-Decompilation/pull/1
[12] maozheng92, tcl-tv-app-Decompilation (key codes, screenshots, toggles, firmware note) — https://github.com/maozheng92/tcl-tv-app-Decompilation
[13] Ansub, tv-detox PR #78 (ShowWindowService on Q651G, Type picture) — https://github.com/Ansub/tv-detox/pull/78
[14] TCL support, Adjusting TV settings on a TCL Android TV (picture and sound menu paths) — https://support.tcl.com/en_US/us-androidtv-setup-configuration/adjusting-tv-settings-on-a-tcl-android-tv-642
[15] det-peralta, TCL TV android adb command gist (service call tcl_tv_display, ShowWindowService brightness, keyevent sequences, SELinux denial, model reports) — https://gist.github.com/det-peralta/eab8c1ffbc0263c9dcd9359ccbdedd45
[16] Lyrion forum, Android / Google TV app / controlpoint (tcl_sys_* settings dump from one device) — https://forums.lyrion.org/forum/user-forums/logitech-media-server/1814449-android-google-tv-app-controlpoint
[17] Home Assistant community, Roku TCL TV controls (picture settings) — https://community.home-assistant.io/t/roku-tcl-tv-controls-picture-settings/244359 (search snippet; page not fetched)
[18] Seagey, couch-tv docs/CONFIG.md (Fire TV picture mode via ADB) — https://github.com/Seagey/couch-tv/blob/main/docs/CONFIG.md
[19] RTI, TCL TV Control driver (2020 firmware wake limit) — https://driverstore.rticontrol.com/driver/david-bowdler-tcl-tv-control (search snippet; page not fetched)
[20] TCL 50S435 user manual (Roku network access: Default / Permissive / Disabled) — https://www.notice-facile.com/en/manual/1371418/tcl+50s435 (search snippet)
[21] hemmachat, earc-audio-fix-for-tcl (passthrough input reselection over ADB) — https://github.com/hemmachat/earc-audio-fix-for-tcl (search snippet; repo not fetched)
[22] TCL Google TV user guide (Sound processing modes; Digital audio out) — https://manuals.plus/m/dad7a5d72abff3d18887a7ff21db8266c11c18f576a4b1f47c849e132aa2116d (search snippet)
[23] Fire TV developer options guide (Fire OS About + seven presses) — https://tecnoyfoto.com/en/enable-developer-options-fire-tv-guide-2026 (search snippet)
[24] MagiConnect T-Cast, Google Play listing (same-Wi-Fi requirement, Android TV and Roku TV support claim) — https://play.google.com/store/apps/details?id=com.magiconnect.tcast (search snippet)
[25] AVS Forum, Google TV Streamer 2024 thread (dolby_ms12_enable attempt, no effect) — https://www.avsforum.com/threads/google-tv-streamer-2024.3305123/page-25 (search snippet; not TCL-specific)
[26] alfanotv, Enable Developer Options in TCL Google TV — https://en.alfanotv.com/smart-home/enable-developer-options-in-tcl-google-tv-and-chromecast-with-google-tv/ (search snippet)
