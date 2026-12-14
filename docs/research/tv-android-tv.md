# Android TV (OEM builds) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Three control surfaces exist on Android TV builds. (a) The Android TV Remote Service v2 on TCP 6466 (commands) and 6467 (pairing): keys, power state, app and deep-link launch, text input. It exposes no settings namespace. (b) ADB over TCP 5555 with the `settings` shell command (`get`/`put`/`list` on global/system/secure). (c) On-device `android.media.quality.MediaQualityManager` (Android 15+ per the HAL note in the brief; API level not stated in the fetched page). It is an app-side API, not a network surface.
- Auth: Remote v2 uses a 6-character PIN shown on the TV, then TLS with client and server certificate binding. ADB needs developer options and an RSA key accepted on the TV. MediaQualityManager is privilege-gated (SecurityException is documented; the permission name was not captured).
- Only the generic AOSP `settings` namespace and Remote v2 key events have any source in this pass. Only two picture-related `settings` key-value pairs were found at all: `picture_mode` (generic, from an unattributed French Projectivy guide) and nothing else.
- No source was found for any OEM-specific key, package, or provider. Searches for `com.sony.dtv`, `com.tcl`, `com.hisense`, and `com.mediatek.wwtv` returned nothing usable. Consumer support pages document menu paths only.
- Counts for the 50 rows: yes 0, partial 3, no 47. Every row is UNVERIFIED.
- Biggest gap: no network route exists for absolute sound or picture control on any brand. The only write route that reaches picture settings is ADB, and only the single generic `picture_mode` key is sourced for it.

## Tweak matrix

Columns follow the template. Reach: yes/partial/no. Auth: none/pairing-token/psk/pin/dev-mode/adb/cloud-oauth. Read-back: read+write/write-only/read-only/n/a. Fallback: keyseq/deeplink/unsupported. "no source found" means no citable source exists for that cell.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | no | No source found for a network or ADB key. Menu: Settings → Sound [11] (TCL consumer page). | — | no source found | n/a | no source found | n/a | — | unsupported | [11] | UNVERIFIED |
| 2 | `volume` | partial | Remote v2 key event VOLUME_UP (code 24) [1]. VOLUME_DOWN uses the same press/release frame; its numeric code is not in any fetched source. No absolute set. | Press: `82,4,8,24,16,1`; release: `82,4,8,24,16,2` (length-prefixed frames, bytes as given in [1]). Level read: the remote status message carries a volume level (layout not captured) [1]. | Step only. Range per TV: no source found. | pin | Generic Android TV. Per-OEM: no source found. | read-only (level in status message) [1] | Key repeat can overshoot. No absolute value. | unsupported | [1] | UNVERIFIED |
| 3 | `mute` | partial | Remote v2 key event VOLUME_MUTE, Android KeyEvent constant [1][4]. Numeric code: no source found. Mute state read: no source found. | Press/release frame as row 2 with the mute code. | Toggle only | pin | Generic Android TV. | none sourced | Toggle, so state can drift from the app's view. | unsupported | [1] | UNVERIFIED |
| 4 | `audio_output` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 5 | `dialogue_enhance` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 6 | `auto_volume` | no | No source found. Related on-device read API: `MediaQualityManager.isAutoSoundQualityEnabled()`, which may not map to AVL [4]. | — | no source found | n/a | no source found | n/a | — | unsupported | [4] | UNVERIFIED |
| 7 | `drc_night` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 8 | `eq_bands` | no | Equalizer capabilities are readable on-device through `MediaQualityManager.getEqualizerCapabilities()` (gain range, band centers) [4]. No network route. Set path not in fetched text. | — | Capabilities via API only. Values: no source found. | n/a | no source found | Capabilities only [4] | — | unsupported | [4] | UNVERIFIED |
| 9 | `bass` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 10 | `treble` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 11 | `balance` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 12 | `virtual_surround` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 13 | `atmos` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 14 | `digital_out_format` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 15 | `earc_mode` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 16 | `av_sync` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 17 | `digital_out_delay` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 18 | `room_calibration` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 19 | `adaptive_sound` | no | No source found for a write. On-device read: `MediaQualityManager.isAutoSoundQualityEnabled()` [4]. | — | Boolean read only [4] | n/a | no source found | read-only (on-device API) [4] | — | unsupported | [4] | UNVERIFIED |
| 20 | `bt_audio_device` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 21 | `bt_dual_audio` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 22 | `headphone_volume` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 23 | `audio_description` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 24 | `placement_eq` | no | No source found. Menu: "TV placement" under Sound [11]. | — | no source found | n/a | no source found | n/a | — | unsupported | [11] | UNVERIFIED |
| 25 | `channel_levels` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 26 | `picture_mode` | partial | ADB only. `settings put global picture_mode <n>`. Value 0 is reported as user SDR, 22 in HDR [6]. The source does not name a TV brand or firmware. | Write: `adb shell settings put global picture_mode 0`. Read: `adb shell settings get global picture_mode` [6]. | Integer. Only 0 (SDR) and 22 (HDR) are sourced. Others: no source found. | adb | Unattributed. Brand and firmware: no source found. | read+write (ADB) [6] | Changes the active picture preset on the device. Whether the TV UI reflects it: no source found. | unsupported (menu: Settings → Picture → Picture Mode [13]) | [6][13] | UNVERIFIED |
| 27 | `backlight` | no | No source found. Ambient-backlight API is a separate feature [4]. | — | no source found | n/a | no source found | n/a | — | unsupported | [4] | UNVERIFIED |
| 28 | `contrast` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 29 | `brightness` | no | No source found. AOSP `settings put system screen_brightness` [7] controls Android display brightness, not panel black level. Not a substitute. | — | no source found | n/a | no source found | n/a | — | unsupported | [7] | UNVERIFIED |
| 30 | `sharpness` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 31 | `color` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 32 | `tint` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 33 | `color_temp` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 34 | `white_balance` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 35 | `gamma` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 36 | `local_dimming` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 37 | `motion_smoothing` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 38 | `noise_reduction` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 40 | `dynamic_contrast` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 41 | `hdmi_black_level` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 42 | `color_gamut` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 43 | `aspect_ratio` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 44 | `game_mode` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 45 | `vrr` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 46 | `filmmaker_mode` | no | No source found. Menu: Filmmaker Mode as a picture mode on Hisense [13]. | — | no source found | n/a | no source found | n/a | — | unsupported | [13] | UNVERIFIED |
| 47 | `eye_comfort` | no | No source found. Hisense Energy Saving is a picture mode; choosing another mode disables it [13]. | — | no source found | n/a | no source found | n/a | — | unsupported | [13] | UNVERIFIED |
| 48 | `ambient_sensor` | no | No source found for a write. On-device read: `MediaQualityManager.isAutoPictureQualityEnabled()` [4]. Hisense light sensor path: Settings → Picture → General [13]. | — | Boolean read only [4] | n/a | no source found | read-only (on-device API) [4] | — | unsupported | [4][13] | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | No source found. | — | no source found | n/a | no source found | n/a | — | unsupported | — | UNVERIFIED |
| 50 | `picture_reset` | no | No source found. Menu: picture reset to defaults [11]. | — | no source found | n/a | no source found | n/a | — | unsupported | [11] | UNVERIFIED |

## Protocol notes

### Transport and ports

- Remote v2 pairing: TCP 6467. Commands: TCP 6466. Both run over TLS. The client presents a self-generated certificate (`client.pem`, CN `atvremote`) and skips peer verification in the reference examples [1].
- ADB over network: TCP 5555. Requires developer options and ADB debugging on the TV, plus an RSA key authorization prompt on the TV [5]. The fetched ADB page is an overview only and does not give the TCP-enable command; that command is not sourced here.
- Discovery: no discovery method was captured from a source in this pass. mDNS service names were not verified.
- The Home Assistant androidtv_remote integration uses local push and lists the Android TV Remote Service as the requirement. It does not describe ports [3].

### Remote v2 pairing flow (from [1], steps as stated by the source)

1. Pairing request on 6467: length-prefixed message with protocol version `8,2`, status `16,200,1` (OK), tag `82`, service name (example: `info.kodono.assistant`), and client name tag `18`. Error replies: `16,144,3` (ERROR) and `16,145,3` (BAD_CONFIGURATION).
2. Option message: length-prefixed, tag `162,1`, encoding type `3` (HEXADECIMAL), preferred role `1` (ROLE_TYPE_INPUT). Server acknowledges.
3. Configuration message: length-prefixed, tag `242,1`, same encoding fields. Server replies `250,1,0`. The TV displays a 6-character code.
4. Secret: tag `194,2,34,10`, size `32`, 32-byte SHA-256 digest. The digest covers, in order: client certificate modulus and exponent, server certificate modulus and exponent, and the last 4 characters of the displayed code decoded from hex. Leading null bytes are stripped; negative decimal values become unsigned bytes. The server replies in the same format for verification.

### Command channel (6466, from [1])

- Server sends an info message (model, vendor, version, package, app). Client replies with a configuration message (tag `10`, sub-tag `8,238,4,18`, package `androidtv-remote`). Server replies `[18,0]`.
- Second configuration: client sends `18,3,8,238,4`. Server replies with power state (`194,2,2,8,1`, 1 = on), current app, and player name with volume level.
- Key press: two length-prefixed frames, `82,4,8` + key code + `16,1` (press) then `16,2` (release). Single-frame keys use `82,5,8,<code>,1,16,3` (example given for channel up).
- Known key codes from the source: 24 (KEYCODE_VOLUME_UP), 166 (KEYCODE_CHANNEL_UP). Other codes: the full list is in TvKeys.txt and remotemessage.proto in the tronikos library [2]. Those files were not fetched in this pass, so the other codes are no source found.
- App/deep link launch: tag `210,5`, total length, sub-message tag `10` with the URL (example in [1]: a Netflix deep link).
- Text input: payload starts `170,1`, nested length-prefixed blocks, ASCII text. Field names in [1]: `remoteImeBatchEdit`, `imeCounter`, `fieldCounter`, `editInfo`, `insert`, `textFieldStatus`, `start`, `end`, `value`.
- Keepalive: server sends 3 pings. Ping begins `66,6`. Reply `74,2,8,25` with no length prefix. No pong closes the connection [1].
- Length prefix encoding is not stated in the source. Varint is the usual protobuf choice but this is an inference, not sourced.
- Protobuf field numbers: not given as named fields in [1]. Tag bytes decode as (field << 3) | wire type, which is an inference.
- Error codes beyond the pairing status codes above: no source found.
- Rate limits: no source found.

### Remote v2 scope limits (from [3])

- Commands that do not work on Netflix. Launching apps by application ID often fails; deep links are preferred.
- Fire TV is unsupported.
- Some TCL and Xiaomi devices become unavailable after power-off; some disconnect every 15 seconds.
- Manufacturer keyboards can conflict with the virtual IME.
- Re-pairing loops: clear the Android TV Remote Service storage on the TV, then restart the integration [3].

### ADB settings provider

- Syntax from the Projectivy guide [6]: `adb shell settings list global`, `adb shell settings get global <key>`, `adb shell settings put global <key> <value>`.
- Community examples [7][8]: `settings put system screen_brightness`, `settings get system volume_music`. These are AOSP keys. Whether they affect TV panel or speaker output: no source found.
- Permission: writing to the secure and global namespaces may require WRITE_SECURE_SETTINGS on newer Android. Not sourced in this pass; the fetched ADB overview page does not state it.
- AOSP TV settings app package: `com.android.tv.settings` [14]. Vendor settings apps: see per-OEM notes.

### MediaQualityManager (on-device API)

- Source: [4]. Class `android.media.quality.MediaQualityManager` is a system API that arbitrates picture and sound profiles.
- Relevant methods: `getPictureProfile`, `getSoundProfile`, `createPictureProfile`, `updatePictureProfile`, `removePictureProfile`, `createSoundProfile`, `updateSoundProfile`, `removeSoundProfile`, `getParameterCapabilities(List<String>)`, `getEqualizerCapabilities()`, `isAutoPictureQualityEnabled()`, `isAutoSoundQualityEnabled()`, `isSuperResolutionEnabled()`, `isAmbientBacklightEnabled()`, `setAmbientBacklightEnabled`, `setAmbientBacklightSettings`, `setColorMuteEnabled`, `setMutedColor`, `usesDisplayTechnology`.
- Parameter names are drawn from `MediaQualityContract`. Vendor-defined names are allowed. The fetched page does not list the contract's constants.
- Profile types: `PictureProfile.TYPE_SYSTEM`, `TYPE_APPLICATION`; `SoundProfile.TYPE_SYSTEM`, `TYPE_APPLICATION`.
- Permission: a SecurityException is documented for `getEqualizerCapabilities`. The permission name and API level were not captured. Treat as privileged until verified.
- This is an on-device API. It is not reachable from the network, so it does not change the Reach value.

### Per-OEM subsections

Common caveat for every subsection: no source found for any vendor settings package or provider name; the only vendor material is consumer support pages, which document menu paths and not keys.

#### Generic Android TV / Google TV

- Remote v2 and ADB behave as described above on AOSP-derived builds [1][3][5].
- Picture-mode key `picture_mode` is reported under the global namespace in one guide [6]. Behaviour on generic builds: unverified.
- Years and firmware: no source found for year-specific differences.

#### Sony (Android TV / Google TV)

- Consumer menu: Quick Settings → Settings → Display & Sound → Picture [9]. The sony.ca page is search-snippet only; the page was not fetched.
- Pro BRAVIA reference (search-snippet only, not fetched): lists picture presets Vivid, Standard, Cinema, Game, Graphics, Photo, Custom, an Auto Picture Mode toggle, and a per-mode reset [10]. The document's file name suggests a USB-copy guide, so its relevance to the network surface is unconfirmed.
- Vendor package (`com.sony.dtv.*`) and ADB keys: no source found.

#### TCL

- Consumer menus: picture (advanced settings, brightness, colour, reset all picture settings), sound (TV placement, audio-only mode, TLink for CEC) [11][12].
- Remote v2 availability: some TCL devices become unavailable after power-off [3].
- Vendor package (`com.tcl.*`, TvSettings provider) and ADB keys: no source found.

#### Hisense

- Consumer menus: Settings → Picture → Picture Mode; Energy Saving is a picture mode [13]. Light sensor under Settings → Picture → General [13]. Recommended modes cited by reviewers: Theater Day, Theater Night, Filmmaker Mode [13].
- Vendor package (`com.hisense.*`) and ADB keys: no source found.

#### MediaTek TV settings (com.mediatek.wwtv.*)

- No source found for any MediaTek TV settings package or provider. The search returned only AOSP TvSettings results [14][15].

#### Amlogic / Realtek SoC builds

- No source found for SoC-specific settings providers, packages, or ADB keys.

## Sources

[1] Aymkdn/assistant-freebox-cloud wiki, "Google TV (aka Android TV) Remote Control (v2)" — https://github.com/Aymkdn/assistant-freebox-cloud/wiki/Google-TV-(aka-Android-TV)-Remote-Control-(v2) (fetched; ports, pairing flow, secret hash, command frames, keepalive, key codes 24 and 166)
[2] tronikos/androidtvremote2 — https://github.com/tronikos/androidtvremote2 (fetched; library overview, names TvKeys.txt and remotemessage.proto as key and message references; those files were not fetched)
[3] Home Assistant, Android TV Remote integration — https://www.home-assistant.io/integrations/androidtv_remote/ (fetched; requirements, limitations, Fire TV, TCL/Xiaomi availability, re-pairing)
[4] Android Developers, MediaQualityManager reference — https://developer.android.com/reference/android/media/quality/MediaQualityManager (fetched; method list, profile types, equalizer capabilities, SecurityException)
[5] Android Developers, Android Debug Bridge — https://developer.android.com/tools/adb (fetched; overview only, no TCP-enable or settings syntax in the captured text)
[6] Dealabs, "Installer Projectivy Launcher et des applis sur Android TV" — https://www.dealabs.com/discussions/installer-projectivy-launcher-et-des-applis-sur-android-tv-3102864 (search-snippet only; body not fetched; source for `settings put global picture_mode` with values 0 and 22 and list/get/put syntax; TV brand not named)
[7] Home Assistant community, "Access to all Android settings properties from Home Assistant" — https://community.home-assistant.io/t/access-to-all-android-settings-properties-from-home-assistant/172992 (search-snippet only; `settings put system screen_brightness` example)
[8] Home Assistant androidtv.adb_command action — https://www.home-assistant.io/actions/androidtv.adb_command/ (search-snippet only; key and ADB command action; `settings get system volume_music` example from the community thread)
[9] Sony Canada, "Adjust the picture settings on your Android TV" — https://www.sony.ca/en/electronics/support/televisions-projectors-lcd-tvs/articles/00190409 (search-snippet only; menu path)
[10] Sony Pro BRAVIA, USB-Copy document — https://pro-bravia.sony.net/wp-content/uploads/2026/06/USB-Copy_en.pdf (search-snippet only; picture presets and Auto Picture Mode; relevance unconfirmed)
[11] TCL Support, "Adjusting TV Settings on a TCL Android TV" — https://support.tcl.com/androidtv-setup-configuration/614300 (search-snippet only; picture and sound menu items, picture reset)
[12] TCL Support, "How to change your Android OS TV Settings" — https://support.tcl.com/en_US/us-androidtv-setup-configuration/how-to-change-your-android-os-tv-settings-645 (search-snippet only; Android TV settings menu structure)
[13] Hisense menu paths and reviews, e.g. RTINGS Hisense U9N settings — https://www.rtings.com/tv/reviews/hisense/u9n/settings ; Tom's Guide, "If you just bought a Hisense TV" — https://www.tomsguide.com/tvs/if-you-just-bought-a-hisense-tv-change-these-5-settings-right-away (search-snippet only; Picture Mode path, Energy Saving, light sensor, Filmmaker Mode; per-page attribution not confirmed)
[14] Android Open Source Project, TvSettings AndroidManifest (android-8.0.0_r28) — https://android.googlesource.com/platform/packages/apps/TvSettings/+/android-8.0.0_r28/Settings/AndroidManifest.xml (search-snippet only; package `com.android.tv.settings`, shared system UID)
[15] AOSP TvSettings repository log — https://android.googlesource.com/platform/packages/apps/TvSettings/+/log (search-snippet only; repository location, no vendor packages)
[16] Android Open Source Project, TV Input Framework — https://source.android.com/devices/tv?authuser=0 (search-snippet only; TV App activity, no vendor settings)

Note: the bracket references in the matrix and protocol notes point to the entries above. Entries 14 and 15 are cited in the Protocol notes and the MediaTek subsection. Entry 16 is listed for context only and is not cited in a cell.
