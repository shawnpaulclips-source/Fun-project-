# Hisense VIDAA OS — network control research

Model years: 2018–2026 per sources (VIDAA U4–U8 and later builds; firmware-specific behavior noted per row). Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Control surface: the TV's built-in MQTT broker on TCP 36669, reached over TLS. Undocumented by Hisense; everything here is reverse-engineered from the RemoteNOW/VIDAA app and community projects. Hisense has no public API (petition [18] says so).
- Auth: PIN shown on the TV is entered once to pair (`authenticationcode`). Newer firmware (2024+ builds, VIDAA U6 onward) also needs a client certificate for mutual TLS, extracted from the official app keystore [4][8]. Some newer firmware adds time-based credentials and token refresh [14].
- Strengths: volume (absolute 0–100 set and a read-back broadcast), mute, key presses, source change, app launch, power via Wake-on-LAN. Volume and keys are the only well-attested write paths.
- Picture: read-only on the wire for the picture-mode menu and a few flags (menu_id 4 "Picture Mode", menu_id 11 "AspectRatio") [9]. No verified write path for any picture setting.
- Sound: no verified wire-level path beyond volume and mute. Sound-mode and audio-output control is claimed by one third-party integration with no protocol shown [19].
- Gaps: no picture or sound write topics confirmed on any firmware; community reports say commands stopped working after firmware updates (Feb 2023 [11], Dec 2023 [11], 2026 U6 build [13]). Security advisory CVE-2026-123998 covers the broker on V0000.01.00a.P0220 [16][17].
- Count: 1 yes, 9 partial, 40 no (see matrix). Every row is UNVERIFIED pending the 0C pass.

## Tweak matrix

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | partial | Claimed by one integration (set_sound_setting service). No topic or payload found. | no source found | Standard, Theatre, Music, Speech, Late Night, Sports (claimed) | pin | Claimed for "Hisense 2018+ / U4–U8" [19] | n/a | none documented | unsupported | [19] | UNVERIFIED |
| 2 | `volume` | yes | Absolute set: publish level to platform_service changevolume. Read: publish to getvolume, then consume broadcast volumechange. | Publish `50` to `/remoteapp/tv/platform_service/AutoHTPC/actions/changevolume`. Publish `""` to `/remoteapp/tv/platform_service/AutoHTPC/actions/getvolume`. Broadcast `/remoteapp/mobile/broadcast/platform_service/actions/volumechange` carries `volume_value`. | Integer 0–100 [3][7] | pin to pair; client cert on newer firmware [4][8] | U6G 2021 tested [9]; a U6 build reported send failures [13]; U4–U8 claimed [6] | read+write (via volumechange broadcast) | None documented. Volume-up/down keys also exist. | keyseq:KEY_VOLUMEUP / KEY_VOLUMEDOWN via remote sendkey [3] | [3][6][7][9][13] | UNVERIFIED |
| 3 | `mute` | partial | Toggle only: sendkey KEY_MUTE. No absolute set found. Bridge publishes state/mute, but the source of that state is not explained. | `KEY_MUTE` → `/remoteapp/tv/remote_service/<client>/actions/sendkey` [3][9] | on/off, toggle only | pin | Claimed U4–U8 [6] | read-only via bridge state topic [7] (mechanism not shown) | ARC/eARC soundbar broadcasts can falsely trigger TV mute [6] | keyseq:KEY_MUTE | [3][6][7][9] | UNVERIFIED |
| 4 | `audio_output` | partial | Exposed as a read attribute by one integration. No topic or payload found. | no source found | TV Speakers / ARC / eARC (claimed) [19] | pin | Claimed U4–U8 [19] | read-only (claimed) | none documented | unsupported | [19] | UNVERIFIED |
| 5 | `dialogue_enhance` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 6 | `auto_volume` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 7 | `drc_night` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 8 | `eq_bands` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 9 | `bass` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 10 | `treble` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 11 | `balance` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 12 | `virtual_surround` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 13 | `atmos` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 14 | `digital_out_format` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 15 | `earc_mode` | no | Physical eARC port mentioned only [9]. No setting found. | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | [9] | UNVERIFIED |
| 16 | `av_sync` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 17 | `digital_out_delay` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 18 | `room_calibration` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 19 | `adaptive_sound` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 20 | `bt_audio_device` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 21 | `bt_dual_audio` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 22 | `headphone_volume` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 23 | `audio_description` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 24 | `placement_eq` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 25 | `channel_levels` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 26 | `picture_mode` | partial | Read: publish `{"action":"get_menu_info"}` to `/remoteapp/tv/platform_service/<MAC>$normal/actions/picturesetting`. Response arrives as `notify_value_changed` on the broadcast picturesetting data topic. Write: no verified wire format. | Request `{"action":"get_menu_info"}`. Response fragment: `menu_id":4` named "Pciture Mode" (sic) with `menu_value":3` [9]. | Enum names from one integration: Standard, Cinema Day, Cinema Night, Dynamic, Sports, Game, Filmmaker [19]. Index-to-name map not verified. | pin | Two-year-old U6G/U8G data [9]. 2024 model had no integration as of Jan 2026 [10]. | read-only (verified on 2021–22 hardware only) | none documented | unsupported | [9][10][19] | UNVERIFIED |
| 27 | `backlight` | partial | Claimed slider in one integration. No topic or payload found. | no source found | 0–100 (claimed) [19] | pin | Claimed [19] | n/a | none documented | unsupported | [19] | UNVERIFIED |
| 28 | `contrast` | partial | Claimed slider in one integration. No topic or payload found. | no source found | 0–100 (claimed) [19] | pin | Claimed [19] | n/a | none documented | unsupported | [19] | UNVERIFIED |
| 29 | `brightness` | partial | Claimed slider in one integration. No topic or payload found. | no source found | 0–100 (claimed) [19] | pin | Claimed [19] | n/a | none documented | unsupported | [19] | UNVERIFIED |
| 30 | `sharpness` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 31 | `color` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 32 | `tint` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 33 | `color_temp` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 34 | `white_balance` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 35 | `gamma` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 36 | `local_dimming` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 37 | `motion_smoothing` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 38 | `noise_reduction` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 40 | `dynamic_contrast` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 41 | `hdmi_black_level` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 42 | `color_gamut` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 43 | `aspect_ratio` | partial | Read: menu_id 11 "AspectRatio" menu_flag (-1 on, 1 off) and menu_value in picturesetting data. Overscan and Panoramic flags appear in the same data. No write path found. | Broadcast fragment `{"menu_flag":-1,"menu_id":11,"menu_name":"AspectRatio","menu_value":3}` [9] | menu_value enum not mapped; flags -1/1 [9] | pin | U6G/U8G 2021–22 [9] | read-only | none documented | unsupported | [9] | UNVERIFIED |
| 44 | `game_mode` | no | Game picture mode appears in one list [19]. No ALLM or game-mode toggle found. | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | [19] | UNVERIFIED |
| 45 | `vrr` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 46 | `filmmaker_mode` | partial | Filmmaker Mode appears in one picture-mode list [19]. Only as a picture-mode name; no separate control found. | no source found | Filmmaker (claimed) [19] | pin | Claimed [19] | n/a | none documented | unsupported | [19] | UNVERIFIED |
| 47 | `eye_comfort` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 48 | `ambient_sensor` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |
| 50 | `picture_reset` | no | no source found | no source found | no source found | no source found | no source found | no source found | no source found | unsupported | no source found | UNVERIFIED |

## Protocol notes

**Transport and port.** MQTT broker on the TV, TCP 36669 [3][2][13]. Older firmware ran mosquitto 1.4.2 with plain or basic auth; newer firmware uses TLS on the same port [3]. Connection options seen in the wild: `mqtts`, encryption on, cert validation off [3][8].

**Credentials.** Username `hisenseservice`, password `multimqttservice` [3][13]. Claimed by community sources as the default broker login. The 2026 advisory says the broker accepts publicly documented default credentials and that the 4-digit PIN has no rate limit or lockout [16][17]. Treat the credentials as a known weakness, not an API.

**Discovery.** SSDP auto-discovery [7][8]. UPnP on TCP 38400 used for brand detection (modelDescription) [6]. No other discovery detail found.

**Power.** Not MQTT. Wake-on-LAN to the TV's MAC, which must be enabled in TV network settings [15][2][8]. Some TVs drop the network interface in standby; one plugin needed a "fake sleep" mode for that [15].

**Pairing flow.**
1. TV on, reachable on 36669 [15].
2. Publish to `/remoteapp/tv/ui_service/<client>/actions/authenticationcode` with payload `{"authNum": XXXX}`, where XXXX is the 4-digit code on the TV screen [3][2][15].
3. Newer firmware: client must present the mutual-TLS client cert and key (`client_mobile_android.p12`, converted to PEM/key) [8][4]. Certificate source is the official app keystore; not shipped by Hisense.
4. Newer firmware: time-based credentials. A TV whose clock or timezone disagrees with the client can reject it with MQTT code 5, "not authorized" [6]. Token refresh runs in the background and tokens persist across restarts [14].
5. Authorize a MAC: commands carry the client MAC (`clientid`, `REMOTENOW_MAC` placeholder). Rotating-MAC phones fail to authenticate [4][9].

**Message framing.** Plain MQTT topics with JSON or bare-string payloads. Key presses use a bare key-name string; volume uses a bare integer; app and source change use JSON objects [3][9]. No envelope or request ID documented. Responses come back on `/remoteapp/mobile/broadcast/...` and `/remoteapp/mobile/<client>/...` topics [3][9]. No explicit ack for sendkey documented.

**Key names (conflict between sources).** `KEY_VOLUMEUP` / `KEY_VOLUMEDOWN` [3] vs `KEY_VOLUME_UP` / `KEY_VOLUME_DOWN` [4][9]. `KEY_RETURNS` [3] vs `KEY_RETURN` (not sourced). Test each on target firmware before relying on either spelling.

**Keepalive, error codes, rate limits.** Only MQTT code 5 and "Connection refused: Identifier rejected" are documented [14][11]. No keepalive interval, rate limit, or retry policy found. No source found.

**Firmware breakage history.**
- Feb 2023: channel-change scripts broke after a TV software update [11].
- Dec 2023: "MQTT is locked down, seems to be a complex rolling code password now" after an update [11].
- 2024+ builds: open MQTT access restricted; integrations need the app-style auth [14].
- 2026: a VIDAA U6 build accepted monitoring but rejected control commands [13].
- CVE-2026-123998 (published 2026-11-06): auth bypass on the broker, port 36669, firmware V0000.01.00a.P0220. Vendor fix status not stated in sources [16][17].

**Reference implementations (in order of protocol detail).**
- `Krazy998/mqtt-hisensetv` (topics, payloads, auth code) [3].
- `warrenrees/pyvidaa` and `warrenrees/myhisense-tv` (mTLS, cert source, bridge topics) [8][7].
- `warrenrees/ha_vidaatv` (auth cascade, services; no wire detail) [6].
- `sehaas/ha_hisense_tv` (older PIN flow, read-only picture) [2].
- `newAM/hisensetv` (archived; CLI reference) [1].
- `MrAsterisco/hisensetv` and `homebridge-hisense-tv-remotenow` (Homebridge; pairing CLI) [5][15].
- `d3nd3/Hisense-mqtt-keyfiles` (client cert/key bundle) [4].
- `stevene1919/vidaa` (picture and sound features claimed; no protocol shown) [19].

**Picture menu protocol (2021–22 hardware).** Request `{"action":"get_menu_info"}` to picturesetting action topic. Reply in broadcast `notify_value_changed` with a `menu_info` array of `{menu_flag, menu_id, menu_name, menu_value}` entries. Picture Mode is menu_id 4 (value 3 on the sampled TV). Aspect Ratio is menu_id 11. Overscan and Panoramic flags switch -1 (on) and 1 (off) with power state [9]. A `set_value` action with `menu_id` is mentioned in a search summary but is not on any fetched page; treat as unverified [9].

**Unknowns.** No write path verified for any picture or sound setting. Model-to-menu_id mapping varies by model and firmware (sources disagree on which picture-mode index is which). No source found for rate limits, keepalive, or per-model API differences in picture/sound.

## Sources

[1] newAM/hisensetv (archived) — https://github.com/newAM/hisensetv (CLI flags, --authorize 4-digit PIN flow, --key list, --get volume example, "no longer maintained")
[2] sehaas/ha_hisense_tv — https://github.com/sehaas/ha_hisense_tv (port 36669, PIN pairing, MAC for Wake-on-LAN, picture read-only, volume control)
[3] Krazy998/mqtt-hisensetv — https://github.com/Krazy998/mqtt-hisensetv (credentials, sendkey/changesource/launchapp/changevolume/getvolume topics and payloads, authenticationcode payload, TLS settings, key names)
[4] d3nd3/Hisense-mqtt-keyfiles — https://github.com/d3nd3/Hisense-mqtt-keyfiles (hi_keys.zip with client cert chain and PKCS8 key; MAC in each command; MQTT Explorer steps)
[5] MrAsterisco/hisensetv — https://github.com/MrAsterisco/hisensetv (fork; key list and command options)
[6] warrenrees/ha_vidaatv — https://github.com/warrenrees/ha_vidaatv (auth cascade, token persistence, MQTT code 5, supported brands and U4–U8 claim, ARC soundbar mute fix, volume and mute only)
[7] warrenrees/myhisense-tv — https://github.com/warrenrees/myhisense-tv (hisense2mqtt set/state topics, SSDP discovery, PIN pairing, volume and mute)
[8] warrenrees/pyvidaa — https://github.com/warrenrees/pyvidaa (mutual TLS, PKCS#12 source, UUID and MAC roles, verify_ssl default off, certificate lookup path)
[9] Home Assistant community, "Hisense U6G (and possibly other) Android TV Control" — https://community.home-assistant.io/t/hisense-u6g-and-possibly-other-android-tv-control/364853 (volumechange broadcast, picturesetting get_menu_info, menu_id 4 and 11 data, rotating MAC, 2021–23 posts)
[10] Home Assistant community, "Hisense integration including TV picture mode" — https://community.home-assistant.io/t/hisense-integration-including-tv-picture-mode/973989 (no picture-mode integration for 2024 model as of Jan 2026)
[11] Home Assistant community, "Hisense TV Control" p.15 — https://community.home-assistant.io/t/hisense-tv-control/97638?page=15 (sendkey, changechannel, firmware lockdown Dec 2023, "Connection refused: Identifier rejected")
[12] Home Assistant community, "Hisense TV Control" first post — https://community.home-assistant.io/t/hisense-tv-control/97638/1 (2019 sendkey and state topics, "KEY_POWER")
[13] Home Assistant community, "Hisense tv mqtt ip control" — https://community.home-assistant.io/t/hisense-tv-mqtt-ip-control/991347 (VIDAA U6 build, Feb 2026: monitoring works, control payloads logged but no effect)
[14] Home Assistant community, "Hisense vidaa os media player integration - new mqtt authentication supported" — https://community.home-assistant.io/t/hisense-vidaa-os-media-player-integration-new-mqtt-authentication-supported/1017931 (token refresh, 4-tier auth cascade, "newer firmware" that blocks open MQTT)
[15] homebridge-hisense-tv-remotenow README v4.0.1 — https://cdn.jsdelivr.net/npm/homebridge-hisense-tv-remotenow@4.0.1/README.md (authorize flow, PIN on TV, WoL requirements, SSL options, U6/U7 native HomeKit)
[16] Rapid7, CVE-2026-123998 — https://www.rapid7.com/db/vulnerabilities/cve-2026-123998/ (broker auth bypass on TCP 36669, firmware V0000.01.00a.P0220, published Nov 6 2026, CVSS v4.0 7.2)
[17] VulnCheck advisory, Hisense VIDAA Smart TV MQTT Broker Authentication Bypass — https://www.vulncheck.com/advisories/hisense-vidaa-smart-tv-mqtt-broker-authentication-bypass (same CVE; affected firmware; no vendor fix status stated)
[18] OpenPetition, "Add a documented, secure MQTT API to VIDAA OS Hisense TVs" — https://www.openpetition.de/petition/online/add-a-documented-secure-mqtt-api-to-vidaa-os-hisense-tvs (states no official API exists; campaign Apr–Oct 2026)
[19] stevene1919/vidaa — https://github.com/stevene1919/vidaa (claimed picture modes and sliders, sound modes, audio_output attribute, set_picture_setting and set_sound_setting services; "U4 to U8, 2018 to 2026+"; no protocol shown)
