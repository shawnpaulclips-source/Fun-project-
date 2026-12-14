# Philips TVs (TP Vision) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

Scope note: the requested 2020–2026 window is thinly documented. Almost all public API sources describe 2016–2018 Android (MSAF) and 2018 Saphi sets. Post-2019 behaviour below is taken from community reports and is marked where so. Every Status cell is UNVERIFIED.

## Summary

- Control surface: JointSpace JSON API. Android/MSAF sets: HTTPS on port 1926, `/6/` path, digest auth after a PIN pairing. Saphi (Linux) sets: HTTP on port 1925, no pairing reported (`pairing_type: none`), `/1/` or `/6/` path depending on firmware. Probe both, do not assume.
- Volume and mute are the only tweaks with a documented, multi-source endpoint (`/6/audio/volume`, read and write). Power state and key injection (`/6/input/key`) are also documented.
- Ambilight is the only area with a documented settings surface beyond volume: `/6/ambilight/*` (power, style, supported styles, current configuration). It is not one of the 50 tweaks, but the ambilight endpoints are the cheapest way to prove the transport works.
- Picture and sound menu items are reachable only indirectly: `GET /6/menuitems/settings/structure` lists menu nodes by `context` name (e.g. `picture_style`, `contrast`, `bass`, `sound_style`), and `settings/update` writes by numeric `nodeid`. Node ids are model- and firmware-specific; no published id table exists for picture or sound items. Every id other than the Ambilight example ids is "no source found".
- Biggest gaps: no source for dialogue enhance, AVL, DRC, EQ bands, audio output, eARC, AV sync, Bluetooth, Atmos, local dimming, white balance, gamma, VRR, HDMI range, Filmmaker mode, or picture reset. For these the only honest fallback is `unsupported` unless the 0C pass finds a model-specific source.
- Biggest risk: the pairing flow (HMAC-signed grant, digest credentials) is reproduced only from one open-source reference, and several community reports describe pairing failures and "OK but no effect" updates on newer firmware.
- Counts (Reach): yes 2, partial 13, no 35.

## Tweak matrix

Keys used in cells: `ctx:` = context name in the settings structure (GET `/6/menuitems/settings/structure`); node id must be read from that structure at runtime. `keys` = `/6/input/key` key names.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | partial | Settings menu write via `ctx:sound_style` (structure node 2.0); nodeid read from structure at runtime | GET structure → node with `"context":"sound_style"` (group 2.x); POST `/6/menuitems/settings/update` `{"values":[{"value":{"Nodeid":<id>,"Controllable":true,"Available":true,"data":{"value":<v>}}}]}` → no response body documented | Option values not documented (no source found) | pairing-token digest (Android); none (Saphi, reported) | Android MSAF 2016–2018 per pylips; 2020–2026 unknown | read+write (settings/current) | Setting writes reported as "OK" without visible effect on some firmware | keyseq: none sourced (Options/Home navigation not documented) → `unsupported` | [2][3][4][5][16] | UNVERIFIED |
| 2 | `volume` | yes | `/6/audio/volume` GET/POST | GET → `{"muted": false, "current": 18, "min": 0, "max": 60}`; POST `{"muted": false, "current": 18}` → no response body documented | `current` integer between `min` and `max` returned by GET (example 0–60; one community note says 25 assumed max on a 43PUS6753 — conflicting) | pairing-token digest (Android 1926); none (Saphi 1925, reported) | Android 2016–2018 documented; Saphi 2018 reported; 2020–2026 unknown | read+write | Changing volume while muted may unmute depending on payload; send both keys | keys `VolumeUp`/`VolumeDown` (`/6/input/key`) | [6][7][2][20][21] | UNVERIFIED |
| 3 | `mute` | yes | `/6/audio/volume` `muted` boolean; alt: key `Mute` | POST `{"muted": true, "current": 18}`; GET returns `"muted": true` | true/false | as #2 | as #2 | read+write | none documented | key `Mute` (toggle; HA integration toggles only when state differs) | [6][7][17] | UNVERIFIED |
| 4 | `audio_output` | no | no source found for an output-selection endpoint | — | — | — | — | n/a | — | `unsupported` (Philips support describes Dolby Digital pass-through as a menu setting only) | [28] | UNVERIFIED |
| 5 | `dialogue_enhance` | no | no source found; may sit under `ctx:advanced_sound` (2.8), contents unknown | — | — | — | — | n/a | — | `unsupported` | [3] | UNVERIFIED |
| 6 | `auto_volume` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 7 | `drc_night` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 8 | `eq_bands` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 9 | `bass` | partial | `ctx:bass` (structure node 2.1); write via settings/update with runtime nodeid | structure node `"context":"bass"`; update body as #1 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3][4] | UNVERIFIED |
| 10 | `treble` | partial | `ctx:treble` (2.2) | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3][4] | UNVERIFIED |
| 11 | `balance` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 12 | `virtual_surround` | partial | `ctx:auto_surround_3d` (2.4) and `ctx:surround_mode` (2.5) in structure; write by runtime nodeid. Which one maps to Virtual:X/DTS is unknown | structure nodes as above | option values not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 13 | `atmos` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 14 | `digital_out_format` | no | no source found; Philips support describes PCM/Dolby pass-through only as a menu behaviour | — | — | — | — | n/a | — | `unsupported` | [28] | UNVERIFIED |
| 15 | `earc_mode` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 16 | `av_sync` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 17 | `digital_out_delay` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 18 | `room_calibration` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 19 | `adaptive_sound` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 20 | `bt_audio_device` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 21 | `bt_dual_audio` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 22 | `headphone_volume` | partial | `ctx:headphones_volume` (2.3) | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 23 | `audio_description` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 24 | `placement_eq` | partial | `ctx:tv_placement` (2.7) | as #9 | option values not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 25 | `channel_levels` | partial | `ctx:subwoofer_level` (2.6) only; center/rear/height not listed in source | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 26 | `picture_mode` | partial | `ctx:picture_style` (1.0 / 1.1) via settings/update with runtime nodeid. Picture styles are documented in user manuals, not in the API | structure node `"context":"picture_style"`; update body as #1 | Manual lists Personal, Vivid, Natural, Standard, Movie, Photo, (Energy saving on some models) — API values not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | Changing a picture setting stores it under the current style (manual) | keyseq: none sourced → `unsupported` | [3][27] | UNVERIFIED |
| 27 | `backlight` | no | Ambilight brightness is a separate node (see protocol notes); no source for panel backlight / OLED light | — | — | — | — | n/a | — | `unsupported` | [1][3] | UNVERIFIED |
| 28 | `contrast` | partial | `ctx:contrast` (1.3) | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 29 | `brightness` | partial | `ctx:brightness` (1.5). Conflict: pylips README uses node 2131230769 as "Brightness" for Ambilight brightness — do not assume they are the same node | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [1][3] | UNVERIFIED |
| 30 | `sharpness` | partial | `ctx:sharpness` (1.4) | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 31 | `color` | partial | `ctx:colour` (1.2) — spelling as in source | as #9 | range not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | as #1 | `unsupported` | [3] | UNVERIFIED |
| 32 | `tint` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 33 | `color_temp` | no | no source found (no context name in the structure list) | — | — | — | — | n/a | — | `unsupported` | [3] | UNVERIFIED |
| 34 | `white_balance` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 35 | `gamma` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 36 | `local_dimming` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 37 | `motion_smoothing` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 38 | `noise_reduction` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 39 | `dynamic_tone_mapping` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 40 | `dynamic_contrast` | no | `ctx:advanced_picture` (1.7) exists but its contents are not documented; no source for a dynamic contrast id | — | — | — | — | n/a | — | `unsupported` | [3] | UNVERIFIED |
| 41 | `hdmi_black_level` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 42 | `color_gamut` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 43 | `aspect_ratio` | partial | `ctx:picture_format` (1.8). Values (Auto/Fill/etc.) not documented | as #9 | option values not documented | pairing-token digest (Android) | as #1 | read+write (unverified) | Format change may reflow the picture | `unsupported` | [3] | UNVERIFIED |
| 44 | `game_mode` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 45 | `vrr` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 46 | `filmmaker_mode` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 47 | `eye_comfort` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 48 | `ambient_sensor` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 49 | `dolby_vision_mode` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |
| 50 | `picture_reset` | no | no source found | — | — | — | — | n/a | — | `unsupported` | — | UNVERIFIED |

Reach totals: yes 2 (#2, #3), partial 13 (#1, #9, #10, #12, #22, #24, #25, #26, #28, #29, #30, #31, #43), no 35.

## Protocol notes

**Transport and ports**
- Android/MSAF (2016–2018 documented): `https://<ip>:1926/6/<endpoint>`, TLS with self-signed cert (sources use `--insecure`). [2][9][16]
- Non-Android / Saphi: `http://<ip>:1925/<v>/<endpoint>`. Reported `/1/system` and `/6/system` both answer on 1925 for some Saphi sets; one Saphi set answered `/6/system` in a browser. [17][21][22]
- Homey's changelog (v3.8.0) states the port follows the transport: HTTPS → 1926, HTTP → 1925. Some Android XTV/MSAF firmware keeps requiring HTTPS. [22]
- Some 2023 Google TVs reject `activities/launch` `SELECTURI` with HTTP 200 and do not switch input (Homey v3.10.1, issue #105). [22]
- Power commands in pylips use port 8008 on `http://<ip>:8008/` (Chromecast-side endpoint), separate from JointSpace. [16]
- Discovery: mDNS `_philipstv_s_rpc._tcp.local.` for modern Android Philips TVs (Homey v3.0.0). [22]

**Versioning**
- JointSpace path version: `/1/`, `/5/`, `/6/`. The `/6/` API reports `api_version` `{Major:6, Minor:2, Patch:0}` in `/6/system`. [9][2]
- Unversioned `/system` can return HTTP 403 on some firmware; falling back to `/1/system`, `/5/system`, `/6/system` is a documented workaround. [22]

**Pairing (Android/MSAF, v6 digest) — as implemented in pylips.py**
1. `POST https://<ip>:1926/6/pair/request` with body `{"scope":["read","write","control"], "device":{"device_name":"<name>","device_os":"Android","app_name":"<app>","type":"native"}, "app_id":"<id>", "device_id":"<generated>"}`. The response carries `timestamp` (used in step 3). [16]
2. The TV shows a PIN on screen. The user enters it in the client.
3. `POST https://<ip>:1926/6/pair/grant` with body `{"auth":{"auth_AppId":"1","pin":"<pin>","auth_timestamp":<timestamp>,"auth_signature":"<sig>"}, "device":{...same device spec...}}`. The signature is an HMAC over `str(timestamp) + str(pin)` using a hardcoded constant in the reference code, then base64-encoded. The constant is present in pylips.py and is not reproduced in this file. The hash variant is ambiguous in the source (imports a `SHA` symbol); a community snippet uses HMAC-SHA256. Treat as UNVERIFIED. [16][23]
4. The grant response gives `auth_key`. That becomes the digest password; the generated `device_id` is the digest username. [16]
5. All later calls use HTTP digest auth on `https://<ip>:1926/6/...`. [2][16][23]

Note: the pylips wiki pages for pair/request and pair/grant could not be retrieved (page content not served); the flow above is from pylips.py, not the wiki. [16]

**Saphi pairing:** the model reports `pairing_type: none` and does not need digest auth on 1925. Community reports on some Saphi sets say pairing "stays loading" or fails with `ECONNRESET`. [21]

**Framing:** all POST/GET bodies are JSON. Partial updates are allowed: send only the keys that change. [2][6][7][11]

**Keepalive / subscriptions:** `POST /6/notifychange` exists, but the author says it "is failing most of the time even for Philips". No reliable push channel documented. Poll `powerstate` and `audio/volume` instead. [15]

**Error codes (JointSpace v1 doc):** 200 success; 400 bad JSON in POST; 404 incorrect path; 405 method not GET/POST; 503 resources unavailable. Newer firmware codes not documented. [19]

**Rate limits:** none documented. Community reports show the TV dropping connections under rapid polling; back off.

**Ambilight (not one of the 50, but the reachable surface)**
- `GET /6/ambilight/supportedstyles` → styles: OFF, FOLLOW_VIDEO, FOLLOW_AUDIO (algorithms incl. SPECTRUM_ANALYZER, PARTY, `maxTuning:2`), FOLLOW_COLOR (MANUAL_HUE, AUTOMATIC_HUE, `maxSpeed:255`), LOUNGE, MANUAL, EXPERT, GRID. [13]
- `POST /6/ambilight/power` `{"power":"On"}` or `"Off"`. [12]
- `POST /6/ambilight/currentconfiguration` `{"styleName":"FOLLOW_VIDEO","isExpert":false,"menuSetting":"IMMERSIVE"}` — `menuSetting` values not documented. [11]
- `POST /6/menuitems/settings/update` used with node `2131230774` (`ambilight_hue_off`, TOGGLE_NODE) and node `2131230769` (Ambilight brightness in pylips example). These two ids are the only numeric node ids with a source. Confirmed only for the TV in the example. [1][3][4]
- `POST /6/menuitems/settings/current` body `{"nodes":[{"nodeid":2131230774}]}` returns Ambilight + Hue state. [1][5]

**Input keys (`POST /6/input/key` `{"key":"<name>"}`):** Standby, Back, Find, RedColour, GreenColour, YellowColour, BlueColour, Home, VolumeUp, VolumeDown, Mute, Options, Dot, Digit0–Digit9, Info, CursorUp, CursorDown, CursorLeft, CursorRight, Confirm, Next, Previous, Adjust, WatchTV, Viewmode, Teletext, Subtitle, ChannelStepUp, ChannelStepDown, Source, AmbilightOnOff, PlayPause, Play, Pause, FastForward, Stop, Rewind, Record, Online. [8]

**Power state:** `GET /6/powerstate` → `{"powerstate":"On"}` (also `"Off"`). Only documented field. [10]

**Volume:** `GET /6/audio/volume` → `{"muted":bool,"current":int,"min":int,"max":int}`; `POST` takes `muted` and/or `current`. [6][7]

**Activities / tuning:** `POST /6/activities/tv` `{"channel":{"ccid":338,"preset":"3","name":"..."},"channelList":{"id":"allcab","version":"13"}}`. [14]

**Settings structure:** `GET /6/menuitems/settings/structure` returns nested nodes `{"node":{"node_id":..., "type":"PARENT_NODE", "context":"Setup_Menu", ...}}` with leaf `TOGGLE_NODE` etc. Groups listed by the wiki: 1.x picture (picture_style, colour, contrast, sharpness, brightness, 3d, advanced_picture, picture_format, quick_picture_settings); 2.x sound (sound_style, bass, treble, headphones_volume, auto_surround_3d, surround_mode, subwoofer_level, tv_placement, advanced_sound); 3.x Ambilight (ambilight_style, ambilight_halo_size, ambilight_brightness, ambilight_brightness_bottom_side, ambilight_saturation, ambilight_hue_menu, ambilight_advanced). The wiki gives these names without node ids or value lists. [3]

**Known firmware breakage (community reports)**
- Some updates return HTTP OK but no visible change. Read back every write. [Home Assistant forum thread cited in search; also 5]
- Android TVs no longer expose `/sources`; source switching needs another route. [22]
- Some pairing attempts end with `ECONNRESET` or a loading spinner on 2016–2018 Android and on Saphi with the 1925/1926 port guessed wrong. [21][22]
- Homey notes `pairing_type: none` sets stalling at add-device time (v3.8.2). [22]

**Reference implementations**
- pylips (Python, pairing + settings): https://github.com/eslavnov/pylips [1][16]
- ha-philipsjs / Home Assistant `philips_js` (media_player and __init__ are the integration layer; the protocol lives in the `haphilipsjs` library): [17][18]. The `haphilipsjs` repository could not be fetched (HTTP 404 on the raw path tried); its pairing code is UNVERIFIED here.
- philips_android_tv (biacho, suborb): 2016 Android pairing script and digest usage [23][24]
- homebridge-philipstv-enhanced: settings and Ambilight examples, Android 2016+ and some 2018 non-Android [20]
- Homey Philips TV app: most complete recent behavioural notes, including Saphi vs MSAF and 2023 Google TV issues [21][22]

**Not covered by any source found:** picture/sound value ranges as the TV reports them; picture-mode enumeration by API; Saphi-specific node ids; 2020–2026 firmware settings tree; Bluetooth; HDMI/eARC; any ADB-based picture or sound control.

**ADB (Android Philips sets, unverified)**
- Developer options are reported unlockable on some Android Philips sets (build number tap). Network ADB (port 5555) is reported to work on some, refused on others, and some 2015-era sets show no developer menu at all. [26]
- Use ADB only as a fallback path. No source gives a settings-write command over ADB for picture or sound. Treat as `unsupported` for this matrix.

## Sources

[1] pylips README — https://github.com/eslavnov/pylips (endpoint examples, ambilight node ids 2131230774 and 2131230769, Android 1926 / HTTPS notes, pairing required on Android)
[2] pylips docs Home — https://raw.githubusercontent.com/eslavnov/pylips/master/docs/Home.md (HTTPS 1926 for Android vs HTTP 1925 non-Android; digest with `--digest --insecure`; `api_version` 6.2; endpoint list)
[3] pylips wiki Settings menu structure (GET) — https://github.com/eslavnov/pylips/wiki/Settings-menu-structure-(GET) (group names 1.x/2.x/3.x, context ambilight_hue_off, node 2131230748 PARENT_NODE; no node id tables)
[4] pylips wiki Settings menu update (POST) — https://github.com/eslavnov/pylips/wiki/Settings-menu-update-(POST) (body shape with Nodeid, Controllable, Available, data; partial updates allowed)
[5] pylips wiki index — https://github.com/eslavnov/pylips/wiki (page list: Settings menu current POST, Ambilight, Audio, Input key, Activities, Notify change, etc.)
[6] pylips wiki Audio (GET) — https://github.com/eslavnov/pylips/wiki/Audio-(GET) (`muted`, `current`, `min`, `max`; example 0–60)
[7] pylips wiki Audio (POST) — https://github.com/eslavnov/pylips/wiki/Audio-(POST) (body `{"muted": false, "current": 18}`)
[8] pylips wiki Input key (POST) — https://github.com/eslavnov/pylips/wiki/Input-key-(POST) (full key name list)
[9] pylips wiki System (GET) — https://github.com/eslavnov/pylips/wiki/System-(GET) (`api_version`, `featuring`, `pairing_type: digest_auth_pairing`, `secured_transport`, encrypted model/serial)
[10] pylips wiki Power state (GET) — https://github.com/eslavnov/pylips/wiki/Power-state-(GET) (`{"powerstate":"On"}`)
[11] pylips wiki Ambilight config (POST) — https://github.com/eslavnov/pylips/wiki/Ambilight-config-(POST) (`styleName`, `isExpert`, `menuSetting`)
[12] pylips wiki Ambilight power (POST) — https://github.com/eslavnov/pylips/wiki/Ambilight-power-(POST) (`{"power":"On"}`)
[13] pylips wiki Ambilight supported styles (GET) — https://github.com/eslavnov/pylips/wiki/Ambilight-supported-styles-(GET) (style list, algorithms, maxTuning/maxSpeed)
[14] pylips wiki Activities TV (POST) — https://github.com/eslavnov/pylips/wiki/Activities-TV-(POST) (channel and channelList body)
[15] pylips wiki Notify change (POST) — https://github.com/eslavnov/pylips/wiki/Notify-change-(POST) (author reports endpoint unreliable)
[16] pylips source, pylips.py — https://raw.githubusercontent.com/eslavnov/pylips/master/pylips.py (pair/request and pair/grant bodies, HMAC signing sequence, digest username/password, port selection, power on 8008; the secret constant is NOT reproduced here)
[17] Home Assistant philips_js media_player — https://raw.githubusercontent.com/home-assistant/core/dev/homeassistant/components/philips_js/media_player.py (volume set/step, mute toggle, source, power via library)
[18] Home Assistant philips_js __init__ — https://raw.githubusercontent.com/home-assistant/core/dev/homeassistant/components/philips_js/__init__.py (config fields: host, api_version, username, password, system)
[19] JointSpace v1 API getting started — https://jointspace.sourceforge.net/projectdata/documentation/jasonApi/1/doc/API-gettingstarted.html (port 1925, JSON, status codes 200/400/404/405/503)
[20] homebridge-philipstv-enhanced — https://github.com/arkku/homebridge-philipstv-enhanced (2016+ Android with HTTPS, 2018 non-Android test, Ambilight endpoints, volume max note)
[21] Homey Philips TV community thread — https://community.homey.app/t/app-pro-philips-tv-jointspace/14064 (Saphi 65PUS6703/12 `pairing_type: none`, `os_type: Linux`; Android 49PUS7101/12 2016; pairing failures; ECONNRESET)
[22] Homey Philips TV changelog — https://homey-philips-tv.gitbook.io/en/overview/changelog (port-by-transport rule v3.8.0, 2023 Google TV SELECTURI issue v3.10.1/3.10.2, `/system` 403 fallback v3.7.2, mDNS v3.0.0, Android no `/sources` v3.10.0)
[23] biacho/philips_android_tv — https://github.com/biacho/philips_android_tv (2016 Android, HTTPS 1926, digest on all calls, `pair` command)
[24] suborb/philips_android_tv — https://github.com/suborb/philips_android_tv (search-result listing only; content not fetched)
[25] Home Assistant philips_js integration docs — https://www.home-assistant.io/integrations/philips_js/ (search-result listing only; port and PIN behaviour, not fetched in full)
[26] Third-party Android TV developer mode guide — https://anexplorer.io/devmode/android/tv (generic; Philips-specific notes come from search snippets of XDA and HA forums)
[27] Philips support, picture style — https://www.usa.philips.com/c-f/XC000017988/how-do-i-adjust-the-picture-settings-on-my-philips-android-television (picture style names; menu only)
[28] Philips support, audio formats — https://www.usa.philips.com/c-f/XC000008986/i-do-not-get-51-dolby-digital-audio-output-on-the-digital-coaxial-spdif-port-from-my-philips-tv-when-i-recieve-51-dolby-digital-audio-from-atsc-antenna-or-qam-cable-sources (Dolby pass-through as a menu setting)
