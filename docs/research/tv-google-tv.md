# Google TV (Android TV OS) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Control surfaces on Google TV: (a) the Android TV Remote Service v2 protocol (TLS on TCP 6466, pairing on 6467, protobuf RemoteMessage), which needs only a one-time PIN pairing and no developer mode; (b) ADB over the network (TCP 5555), which needs Developer options and gives `settings`, `dumpsys`, `am`, and `cmd` shell access; (c) Cast (8009), which only controls Cast sessions, not device settings.
- Remote v2 can send key presses (including VOLUME_UP/DOWN/MUTE, POWER, SETTINGS, TV_INPUT, ZOOM mode), launch app links, and send IME text. It can read pushed state: power (`remote_start.started`) and volume (`volume_level`, `volume_max`, `volume_muted` in `remote_set_volume_level`). It cannot set absolute volume, mute, or any picture or sound parameter [1][2][3].
- Absolute volume set on the network requires ADB (`cmd media_session volume --set`, unverified on current builds). Sound-mode, EQ, bass/treble, Dolby, eARC, AV sync, and all picture parameters have no network API found in this pass. The only ADB-writable audio setting with a source is `encoded_surround_output` (global) [13][14].
- Android 16 MediaQualityManager (picture and sound profiles, EQ capabilities, ambient backlight) exists, but it is an on-device app API that needs system permission to create or set profiles. It is not reachable from a LAN controller [6][7][8].
- Biggest strengths: remote v2 is well-documented, has reference implementations, and needs no developer mode. Biggest gaps: no network path for picture settings, sound presets, EQ, eARC, or AV sync. Most rows are `no` with `keyseq` or `deeplink` fallbacks, and none are verified on hardware.
- OEM note: panel-level picture and sound settings (Samsung/TCL/Hisense/Sony/Philips Google TV builds) live in vendor-specific TvSettings activities or vendor intents that were not identified in this pass. Only AOSP-level `com.android.tv.settings` actions are confirmed [5].

## Tweak matrix

Reach legend in this table: `partial` means reachable only through ADB or only through key presses or only for read/write of a subset. Sources in brackets refer to the Sources list below.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | no | No network API found. Sound presets are not in the remote v2 proto or in AOSP TvSettings intents. | n/a | n/a | n/a | No source found for Google TV build differences | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` opens the Display & Sound screen (com.android.tv.settings DisplaySoundActivity) [5] | [5] | UNVERIFIED |
| 2 | `volume` | partial | Write: remote v2 `RemoteKeyInject` with `key_code` VOLUME_UP (24) or VOLUME_DOWN (25), direction SHORT [1][2]. Read: TV pushes `RemoteSetVolumeLevel` with `volume_level`, `volume_max`, `volume_muted` [1][2]. Absolute set: ADB only, `cmd media_session volume --stream 3 --set N` (forum source, unverified on Google TV) [18]. | Remote: `{"remote_key_inject":{"key_code":24,"direction":3}}` (protobuf, not JSON). Read: `remote_set_volume_level{volume_max:N, volume_level:M, volume_muted:false}` pushed by TV. | Remote: step only. ADB: device-specific, typically 0–15 per forum [18]; `volume_max` reported by TV. | Remote: pairing-token. ADB: adb | Remote v2 is generic across Google TV models. ADB path: no per-year data found | read+write (remote: read is push-only, write is relative) | Key presses show the volume overlay. ADB `--set` may skip overlay unless `--show` is passed [18]. | Remote: relative steps only. Absolute: `adb` shell as above. Fallback `keyseq:VOLUME_UP/VOLUME_DOWN` | [1][2][11][18] | UNVERIFIED |
| 3 | `mute` | partial | Toggle only: remote v2 key `VOLUME_MUTE` (164) or `MUTE` (91) [1]. Read: `volume_muted` in `RemoteSetVolumeLevel` [1][2]. No set-absolute mute found. | `{"remote_key_inject":{"key_code":164,"direction":3}}`. Read: `volume_muted` push. | bool | pairing-token | No per-year data found | read-only (push) plus toggle write | Toggle can desync from target state if a push is missed. | Remote toggle plus wait for push. Fallback `keyseq:KEYCODE_VOLUME_MUTE` | [1][2] | UNVERIFIED |
| 4 | `audio_output` | no | No network API found for output routing (speaker / ARC / eARC / optical / BT). ADB `dumpsys audio` exposes the current output device in the androidtv library parser, but no setter was found [11]. | n/a | n/a | n/a | No source found | read-only via `adb shell dumpsys audio` (parsing only; not a setter) [11] | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5][11] | UNVERIFIED |
| 5 | `dialogue_enhance` | no | No network API found. Vendor-specific. | n/a | n/a | n/a | No source found | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5] | UNVERIFIED |
| 6 | `auto_volume` | no | No network API found. MediaQualityManager exposes `isAutoSoundQualityEnabled()` (read) on-device only [6]. | n/a | n/a | n/a | Android 16+ only for MQ API [6][7] | on-device only [6] | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5][6] | UNVERIFIED |
| 7 | `drc_night` | no | No network API found. Not covered by `encoded_surround_output` [14]. | n/a | n/a | n/a | No source found | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5][14] | UNVERIFIED |
| 8 | `eq_bands` | no | On-device only: `MediaQualityManager.getEqualizerCapabilities()` returns band frequencies and gain range; read-only and needs the caller to have the permission [6]. No setter found on the network. | n/a | Capabilities from `EqualizerCapabilities` (not enumerated in this pass) [6] | n/a | Android 16+ MQ API [6][7] | on-device only | n/a | `unsupported` on network. Fallback `deeplink:android.settings.SOUND_SETTINGS` [5] | [5][6] | UNVERIFIED |
| 9 | `bass` | no | On-device only: `SoundProfile` parameters include bass/treble per MQF docs [7]. No network setter. | n/a | n/a | n/a | Android 16+ [7] | on-device only | n/a | `unsupported` | [7] | UNVERIFIED |
| 10 | `treble` | no | Same as `bass` [7]. | n/a | n/a | n/a | Android 16+ [7] | on-device only | n/a | `unsupported` | [7] | UNVERIFIED |
| 11 | `balance` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5] | UNVERIFIED |
| 12 | `virtual_surround` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5] | UNVERIFIED |
| 13 | `atmos` | no | No direct Atmos setting found. Passthrough format is governed by `encoded_surround_output` (global) [14]; Atmos specifically not confirmed. | n/a | n/a | n/a | No source found | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5][14] | UNVERIFIED |
| 14 | `digital_out_format` | partial | ADB only: `settings put global encoded_surround_output <0|1|2|3>` (0 AUTO, 1 NEVER, 2 ALWAYS, 3 MANUAL per AOSP-derived source) [14]. Read: `settings get global encoded_surround_output`. Forum reports `2` forces passthrough for DTS/AC3 but not DD+ on one Mi Box build [13]. | `adb shell settings get global encoded_surround_output` → `0` | 0 AUTO, 1 NEVER, 2 ALWAYS, 3 MANUAL (3 pairs with an enabled-formats list) [14] | adb | Hidden framework setting. Behavior varies by device and firmware [9][13][14] | read+write | Changes passthrough for all apps. Needs `WRITE_SECURE_SETTINGS`-level shell (ADB shell). Global settings cannot be written by apps [9]. | `adb` as above. Fallback `deeplink:android.settings.SOUND_SETTINGS` [5] | [5][9][13][14] | UNVERIFIED |
| 15 | `earc_mode` | no | No source found for eARC on/off on Google TV. | n/a | n/a | n/a | No source found | no source found | n/a | `deeplink:android.settings.SOUND_SETTINGS` [5] | [5] | UNVERIFIED |
| 16 | `av_sync` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` (no settings entry confirmed) | none | UNVERIFIED |
| 17 | `digital_out_delay` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 18 | `room_calibration` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 19 | `adaptive_sound` | no | No source found for vendor AI sound. MQ `isAutoSoundQualityEnabled()` is on-device only [6]. | n/a | n/a | n/a | Android 16+ MQ API [6] | on-device only | n/a | `unsupported` | [6] | UNVERIFIED |
| 20 | `bt_audio_device` | no | No network API found. TvSettings has `.accessories.BluetoothAccessoryActivity` and `BluetoothDevicePickerActivity` components, invocable only through ADB `am start -n` [5]. | `adb shell am start -n com.android.tv.settings/.accessories.BluetoothDevicePickerActivity` (component name from [5]; not run) | n/a | adb | No per-year data | no source found | Opens a UI; no state read | `deeplink:` component via `keyseq:KEYCODE_SETTINGS` (menu path not confirmed) | [5] | UNVERIFIED |
| 21 | `bt_dual_audio` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 22 | `headphone_volume` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 23 | `audio_description` | partial | Key-based toggle only: remote v2 keys `TV_AUDIO_DESCRIPTION` (252), `TV_AUDIO_DESCRIPTION_MIX_UP` (253), `TV_AUDIO_DESCRIPTION_MIX_DOWN` (254) [1]. No read. Enable state not read. | `{"remote_key_inject":{"key_code":252,"direction":3}}` | toggle; mix up/down are relative | pairing-token | Key codes in proto v2 enum, device-dependent handling [1] | no (write-only) | Toggle may not match target state | `keyseq:TV_AUDIO_DESCRIPTION` | [1] | UNVERIFIED |
| 24 | `placement_eq` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 25 | `channel_levels` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 26 | `picture_mode` | no | No network API found. MQF defines system profile names `standard`, `vivid`, `sports`, `game`, `movie`, `energy_saving`, `user` for on-device use [8]; no picture-mode key in the remote v2 enum [1]. | n/a | MQF names [8] | n/a | Android 16+ [8] | on-device only | n/a | `unsupported` (picture settings screen not identified; `PICTURE_IN_PICTURE_SETTINGS` is PiP, not picture mode [5]) | [1][5][8] | UNVERIFIED |
| 27 | `backlight` | no | No network API. TvSettings declares a query action `com.google.android.tv.BACKLIGHT` [5]; its behavior is not documented. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | [5] | UNVERIFIED |
| 28 | `contrast` | no | No network API. MQF lists contrast as a picture parameter, on-device only [7]. | n/a | n/a | n/a | Android 16+ [7] | on-device only | n/a | `unsupported` | [7] | UNVERIFIED |
| 29 | `brightness` | no | No network API. MQF lists brightness on-device only [7]. Remote `BRIGHTNESS_UP/DOWN` (220/221) [1] is not verified to affect TV picture. | n/a | n/a | n/a | Android 16+ [7] | on-device only | n/a | `unsupported` | [1][7] | UNVERIFIED |
| 30 | `sharpness` | no | No network API. MQF on-device only [7]. | n/a | n/a | n/a | Android 16+ [7] | on-device only | n/a | `unsupported` | [7] | UNVERIFIED |
| 31 | `color` | no | No network API. MQF on-device only [7]. | n/a | n/a | n/a | Android 16+ [7] | on-device only | n/a | `unsupported` | [7] | UNVERIFIED |
| 32 | `tint` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 33 | `color_temp` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 34 | `white_balance` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 35 | `gamma` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 36 | `local_dimming` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 37 | `motion_smoothing` | no | No network API. Frame-rate matching is an app-side API (`Surface.setFrameRate`), not a TV setting [8]. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | [8] | UNVERIFIED |
| 38 | `noise_reduction` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 40 | `dynamic_contrast` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 41 | `hdmi_black_level` | no | No source found for HDMI black level / RGB range on Google TV. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 42 | `color_gamut` | no | No source found. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 43 | `aspect_ratio` | partial | Key-based cycle only: remote v2 `TV_ZOOM_MODE` (255) [1]. No read; no absolute set. | `{"remote_key_inject":{"key_code":255,"direction":3}}` | cycles zoom modes (device-dependent list) | pairing-token | Device-dependent | no (write-only) | Cycling; state unknown | `keyseq:TV_ZOOM_MODE` | [1] | UNVERIFIED |
| 44 | `game_mode` | no | No network API. MQF defines a system `game` profile name, on-device only [8]. ALLM not confirmed. | n/a | `game` profile name [8] | n/a | Android 16+ [8] | on-device only | n/a | `unsupported` | [8] | UNVERIFIED |
| 45 | `vrr` | no | No source found for a TV-side VRR toggle. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 46 | `filmmaker_mode` | no | No network API. Android 16 apps can request a cinema/Filmmaker-style preferred profile on-device [8]. | n/a | n/a | n/a | Android 16+ [8] | on-device only | n/a | `unsupported` | [8] | UNVERIFIED |
| 47 | `eye_comfort` | no | No network API. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | none | UNVERIFIED |
| 48 | `ambient_sensor` | no | No network API. MQ ambient backlight APIs (`isAmbientBacklightEnabled`, `setAmbientBacklightEnabled`) are on-device only and concern the ambient backlight feature, not the light sensor [6]. | n/a | boolean | n/a | Android 16+ [6] | on-device only | n/a | `unsupported` | [6] | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | No network API. Dolby Vision mode not in MQF parameter examples [7]. | n/a | n/a | n/a | No source found | no source found | n/a | `unsupported` | [7] | UNVERIFIED |
| 50 | `picture_reset` | no | No network API. MQF `setDefaultPictureProfile` and profile removal require system or owner permissions [7][8]. | n/a | n/a | n/a | Android 16+ [7][8] | on-device only | n/a | `unsupported` | [7][8] | UNVERIFIED |

## Protocol notes

### Android TV Remote Service v2 (remote + pairing)

- Transport: TLS over TCP. Remote on port 6466, pairing on 6467 [20]. Pairing uses a locally generated client certificate and a PIN displayed on the TV [3][20]. Discovery (mDNS service type) was not confirmed in this pass.
- Messages: outer `OuterMessage` with `protocol_version = 2` and `status = STATUS_OK` on every outgoing message [3]. Inner `RemoteMessage` oneof fields: `remote_configure=1`, `remote_set_active=2`, `remote_error=3`, `remote_ping_request=8`, `remote_ping_response=9`, `remote_key_inject=10`, `remote_ime_key_inject=20`, `remote_ime_batch_edit=21`, `remote_ime_show_request=22`, `remote_voice_begin=30`, `remote_voice_payload=31`, `remote_voice_end=32`, `remote_start=40`, `remote_set_volume_level=50`, `remote_adjust_volume_level=51`, `remote_set_preferred_audio_device=60`, `remote_reset_preferred_audio_device=61`, `remote_app_link_launch_request=90` [1].
- Pairing flow (from `async_start_pairing` / `async_finish_pairing`) [3]:
  1. Client sends `pairing_request` with `client_name` and `service_name = "atvremote"`.
  2. TV replies `pairing_request_ack`; client sends `options` with `preferred_role = ROLE_TYPE_INPUT` and an input encoding of `ENCODING_TYPE_HEXADECIMAL`, `symbol_length = 6`.
  3. TV replies `options`; client sends `configuration` with the same role and encoding.
  4. TV replies `configuration_ack`. The user reads the 6-hex-character PIN on the TV.
  5. Client computes the secret: SHA-256 over, in order, client modulus, client exponent, server modulus, server exponent (from the TLS peer certificate), then the PIN bytes from character 2 onward (last 4 hex chars = 2 bytes). The first byte of the digest must equal the first byte of the PIN (`int(pin[0:2],16)`), otherwise the client aborts [3].
  6. Client sends `secret` with the digest; TV replies `secret_ack`. Pairing done. The certificate can be stored and reused, skipping pairing on later connections (per the library README description) [4][20].
- Configure: after connect, TV sends `remote_configure` with `code1` (feature bitmask) and `device_info`. Client echoes its own `code1` and `device_info` (vendor/model/app_version/package_name) [2]. Feature bit values were not extracted; the library tests `Feature.KEY` and `Feature.APP_LINK` [2].
- Keepalive: TV pings with `remote_ping_request.val1`; client echoes `remote_ping_response.val1` [2]. Client closes after 16 s without traffic; a code comment says the server pings every 5 s [2].
- Errors: any reply with `status != STATUS_OK`, any protobuf decode error, or an unhandled message type closes the connection with no reply. Per-step timeout is 10 s (`PAIRING_TIMEOUT`) [3].
- Power state: `remote_start.started` pushed by TV [2]. Power on/off is sent as a `KEYCODE_POWER` key (26) [1][2]; no dedicated power-on message was found.
- Volume state: `remote_set_volume_level` with `volume_max` (6), `volume_level` (7), `volume_muted` (8); fields 1–5 are unnamed (`unknown1/2/4/5`), `player_model` is field 3 [1]. Only inbound; no client-side volume setter exists in the library [2].
- App launch: `remote_app_link_launch_request.app_link` (string, e.g. deep link URI) [1][2].
- IME text: `remote_ime_*` messages; voice via `remote_voice_*` (PCM 16-bit mono 8 kHz) [1][4].
- Key codes that matter for the matrix (proto enum values, which match Android KEYCODE numbers) [1]: VOLUME_UP 24, VOLUME_DOWN 25, POWER 26, MUTE 91, VOLUME_MUTE 164, SETTINGS 176, TV_INPUT 178, TV_ZOOM_MODE 255, TV_AUDIO_DESCRIPTION 252, TV_AUDIO_DESCRIPTION_MIX_UP 253, TV_AUDIO_DESCRIPTION_MIX_DOWN 254, BRIGHTNESS_DOWN 220, BRIGHTNESS_UP 221.
- Known firmware breakage / rate limits: none found in this pass. No source found.

### ADB over network

- Enable: Settings > Device Preferences/About > tap Build to enable Developer options, then USB debugging [15]. Wireless / network debugging (port shown on screen, pairing code on newer builds) was reported in a secondary guide [15]; not verified against Google's current docs.
- Port 5555: `adb tcpip 5555` over USB, then `adb connect <ip>:5555` [15]. Port 5555 must be reachable [15].
- Shell capabilities used in the matrix: `settings get|put global|system|secure` [9] (apps cannot write global settings; shell can) [9][13]; `dumpsys audio` [11]; `cmd media_session volume` (forum/blog only, unverified on Google TV) [18]; `am start -a android.settings.SOUND_SETTINGS` / `-n com.android.tv.settings/.<activity>` [5].
- Intent actions confirmed in AOSP TvSettings manifest [5]: `android.settings.SOUND_SETTINGS` (DisplaySoundActivity), `android.settings.PICTURE_IN_PICTURE_SETTINGS`, `android.settings.ACCESSIBILITY_SETTINGS`, `android.settings.CAPTIONING_SETTINGS`, `android.settings.WIFI_SETTINGS`, `android.settings.DEVICE_INFO_SETTINGS`, `android.settings.INPUT_METHOD_SETTINGS`, `com.google.android.tv.settings.energymodes`, `com.google.android.tv.settings.ambient`, `com.google.android.tv.BACKLIGHT` (query). `android.settings.DISPLAY_SETTINGS` was not found in the decoded manifest [5]. The manifest was decoded by hand from base64 and should be re-checked with `base64 -d` before the 0C pass.

### Picture quality framework (Android 16)

- `MediaQualityManager` (`android.media.quality`), `PictureProfile`, `SoundProfile`, `MediaQualityContract`. Requires `Build.VERSION_CODES.BAKLAVA` [6][7][8].
- `createPictureProfile` needs a system permission or allowlist; `setDefaultPictureProfile` needs `MANAGE_GLOBAL_PICTURE_QUALITY_SERVICE` [7]. None of this is network-accessible from a phone app.
- Standard system profile names: `standard`, `vivid`, `sports`, `game`, `movie`, `energy_saving`, `user` [8].
- Adjustment-listener path (`IPictureProfileAdjustmentListener`) exists for hardware-level changes made with the TV remote [7]. Not exposed to LAN clients.

### Cast receiver

- The `urn:x-cast:com.google.cast.receiver` namespace carries `SET_VOLUME` with `level` (0.0–1.0) and `muted` [16][17]. Source is a community CASTV2 write-up plus Google's web-sender docs; no Android TV receiver documentation for `SET_VOLUME` was found [16][17]. Treat as unverified. The Cast media namespace leaves system volume to sender-side APIs [18].

## Sources

[1] tronikos/androidtvremote2, `remotemessage.proto` (protobuf message definitions, field numbers, RemoteKeyCode enum) — https://raw.githubusercontent.com/tronikos/androidtvremote2/main/src/androidtvremote2/remotemessage.proto (confirms message names, field numbers, key codes; the enum was transcribed from a model-summarized fetch and should be checked against the raw file in 0C)
[2] tronikos/androidtvremote2, `remote.py` — https://github.com/tronikos/androidtvremote2/blob/main/src/androidtvremote2/remote.py (configure handshake, volume-state receive, key/app-link send, ping, 16 s idle disconnect)
[3] tronikos/androidtvremote2, `pairing.py` — https://raw.githubusercontent.com/tronikos/androidtvremote2/main/src/androidtvremote2/pairing.py (pairing steps, PIN secret hash, 10 s timeout, status handling)
[4] tronikos/androidtvremote2 README — https://github.com/tronikos/androidtvremote2 (no ADB or developer mode needed; voice as PCM 16-bit mono 8 kHz; reference to Google's Java pairing implementation)
[5] AOSP TvSettings `Settings/AndroidManifest.xml` — https://android.googlesource.com/platform/packages/apps/TvSettings/+/refs/heads/main/Settings/AndroidManifest.xml (activity and intent-filter list; decoded from base64 by hand)
[6] Android Developers, `MediaQualityManager` reference — https://developer.android.com/reference/android/media/quality/MediaQualityManager (method list, `isAutoSoundQualityEnabled`, ambient backlight, `getEqualizerCapabilities`)
[7] Android Developers, Media Quality framework — https://developer.android.com/training/tv/mqf (Android 16 introduction, PQ/AQ parameter examples, HAL, permissions, `setDefaultPictureProfile`, `MANAGE_GLOBAL_PICTURE_QUALITY_SERVICE`)
[8] Android Developers, Adjust display settings — https://developer.android.com/training/tv/playback/adjust-display-settings (`BAKLAVA` gate, system profile names, `createPictureProfile` needs system permission, `Surface.setFrameRate`)
[9] Android Developers, `Settings.Global` reference — https://developer.android.com/reference/android/provider/Settings.Global (apps can read, not write; `adb_enabled` always 0 to third-party apps)
[10] androidtv (python-androidtv) `base_androidtv.py` — https://androidtv.readthedocs.io/en/latest/_modules/androidtv/androidtv/base_androidtv.html (fetched; only `_update` excerpt present, no volume/sound commands in the excerpt)
[11] androidtv (python-androidtv) module source, v0.0.31 — https://androidtv.readthedocs.io/en/v0.0.31/_modules/androidtv/androidtv.html (from search summary; `dumpsys audio` STREAM_MUSIC parse; older version, not fetched directly)
[12] Home Assistant community, Android TV media detection thread — https://community.home-assistant.io/t/android-tv-integration-detect-music-playing-in-background/569268 (media_session state mapping; search summary only)
[13] Mi Box 3 Int fix post (forum) — https://androidtv.live.com.de/posts/9vqm5a.html (`settings put global encoded_surround_output 2`; device-specific; not Google-documented)
[14] /e/OS frameworks/base commit (encoded_surround_output value meanings) — https://gitlab.e.foundation/e/os/android_frameworks_base/-/commit/59b495a649ed35ecf19c6c4def3b33df2ee9b4c9 (AUTO/NEVER/ALWAYS/MANUAL semantics; search summary only)
[15] Google Cast Android TV receiver debugging — https://developers.google.com/cast/docs/android_tv_receiver/debugging (USB debugging, `adb tcpip 5555`, `adb connect`; no settings or volume content)
[16] CASTV2 PROTOCOL.md (gcast crate) — https://docs.rs/crate/gcast/0.1.5/source/PROTOCOL.md (community; `SET_VOLUME` on `urn:x-cast:com.google.cast.receiver`; search summary only)
[17] Google Cast web sender `cast.framework.VolumeEventData` — https://developers.google.com/cast/docs/reference/web_sender/cast.framework.VolumeEventData (receiver volume 0–1, mute flag; search summary only)
[18] Community `cmd media_session volume --set` reports (forum/blog; search summary only, no official Android TV reference found) — https://widergy.com/alm6qnmsq/adb-shell-change-media-volume.html and https://kaweah.freedombox.rocks/kiwix/stackoverflow.com_en_all_2023-11/questions/21055947/adb-command-to-set-volume (unverified on Google TV)
[19] Remote v2 ports 6466/6467 — https://npmjs.com/package/androidtv-remote (search snippet only: pairing_port 6467, remote_port 6466; not fetched)
[20] Remote v2 port numbers (6466 remote, 6467 pairing) — search snippets only, not fetched and not verified to contain the port numbers: https://community.home-assistant.io/t/androidtv-remote-v2/818996 and https://sources.debian.org/src/python-androidtvremote2/0.1.1-2/README.md. Port numbers still need confirmation from the `androidtvremote2` source (`api.py` fetch returned 404) in the 0C pass.
