# Amazon Fire TV (Fire OS 7/8 and Vega OS) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Fire TV has no documented, public LAN control API for sound or picture settings. Every sound and picture tweak in TWEAKS.md is unverified at the key level; no source names a settings key for any of them.
- The only network-reachable surfaces with any sourcing are: (a) network ADB on port 5555 (5555–5585 range), which requires Developer Options, ADB Debugging, and a one-time "Allow USB debugging" approval on the TV [1]; (b) a community-reversed PIN-paired HTTPS remote API on port 8080 (key presses, app launch, media scan, text) [3][4][5]; (c) DIAL app launch [14]; (d) Matter Casting, which is cast-only [16].
- ADB gives shell access to `settings get/put` (sourced once: `settings put secure sleep_timeout 0` persists across power cycles, and is not in the on-screen menus [6]). The key names for audio and picture are not sourced. Key discovery must be done on-device with `settings list global|secure|system`.
- ADB key events are the only sourced route to volume-like control: `input keyevent` with the volume codes (24/25/164 are general Android values, not Fire TV-sourced). This is relative stepping with no read-back.
- Biggest gap: no read-back of any picture or sound value. Biggest strength: ADB is available on Fire OS 7 and 8 from an external host even after Amazon blocked on-device ADB for Fire TV apps [19].
- Vega OS (newer devices, e.g. Fire TV Stick 4K Select 2025 and Fire TV Stick HD 2026 per the developer table [28]) drops Android and the classic ADB path. Vega exposes `vega exec vda` over TCP/IP and a `vdcm get` config-store read [2], but there is no source that it covers audio or picture keys. Sideloading on Vega is disputed between sources [21][22][23].
- Fallback for almost everything is a UI key sequence (press and hold Home or Settings → Quick Settings → Picture or Display & Sounds) [9][10]. There is no verified deep link into the built-in Settings activities.
- Counts: yes 0, partial 3 (rows 2, 3, 13), no 47.

## Tweak matrix

Notation: "no source found" means no source supports the claim. Years: all rows are "Fire OS 7/8 unverified per model; Vega unverified" unless noted.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | sound_mode | no | No network surface for a sound-mode key found. | No source found. | No source found. | n/a | Unverified per model. | n/a | n/a | unsupported (UI path: Settings → Display & Sounds → Audio) | [9][7] | UNVERIFIED |
| 2 | volume | partial | ADB `input keyevent 24` (up) / `25` (down) to step master volume. Keyevent form sourced from the androidtv library; codes 24/25 are general Android values, not Fire TV-sourced. Remote API 8080 shows no volume action. | `adb shell input keyevent 24` → no output; no volume value returned. | Step only. Absolute level and range: no source found. | adb | Fire OS 7/8 expected via external ADB; Vega unverified. | none (write-only, step-based) | Per-press step; rapid repeats reported to restart a HA-side test device [25][29]; Amazon says apps should not capture volume buttons [26]. | keyseq: `VOL+`/`VOL-` on the Fire TV remote | [25][26][19][29] | UNVERIFIED |
| 3 | mute | partial | ADB `input keyevent 164` (general Android mute keycode, not Fire TV-sourced). | `adb shell input keyevent 164` → no output. | Toggle only. | adb | Fire OS 7/8 expected via external ADB; Vega unverified. | none (toggle, no state read) | Toggle can desync from actual state if the user mutes from the remote. | keyseq: `MUTE` button on the Fire TV remote if present; otherwise unsupported | [25][26][19] | UNVERIFIED |
| 4 | audio_output | no | No network surface. Output selection is UI-only (Display & Sounds, HDMI CEC/ARC). | No source found. | TV speaker / HDMI ARC / eARC / optical / Bluetooth: UI only per [8][9]. | n/a | Unverified per model. | n/a | n/a | unsupported (UI path: Settings → Display & Sounds) | [8][9] | UNVERIFIED |
| 5 | dialogue_enhance | no | No source found for a Fire TV dialogue-enhancement setting. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [9] | UNVERIFIED |
| 6 | auto_volume | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [9] | UNVERIFIED |
| 7 | drc_night | no | No source found. Dolby DRC is not named in any source. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [7][9] | UNVERIFIED |
| 8 | eq_bands | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [9] | UNVERIFIED |
| 9 | bass | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [9] | UNVERIFIED |
| 10 | treble | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [9] | UNVERIFIED |
| 11 | balance | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [9] | UNVERIFIED |
| 12 | virtual_surround | no | No source found. Dolby Digital output is the only sourced audio processing toggle. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported (UI path: Display & Sounds → Audio → Dolby Digital Output) | [7][9] | UNVERIFIED |
| 13 | atmos | partial | Read-only. `settings get global audio_platform_capabilities` over ADB returns a JSON string of endpoint capabilities (Atmos capability is named in the Dolby guidance). The guidance documents a Java read via `Settings.Global.getString`, not a `settings` shell command. Shell form is an inference from standard Android. No write path documented. | `adb shell settings get global audio_platform_capabilities` → JSON (exact schema: no source found). | JSON capability string; Atmos flag per the guidance. Writes: none. | adb | Fire OS 6 is the example in the guidance; Fire OS 7/8 and Vega unverified. | read-only | None (read-only). | unsupported (UI path: Display & Sounds → Audio) | [7][6] | UNVERIFIED |
| 14 | digital_out_format | no | No network surface. Dolby Digital Output is UI-only. The guidance says MediaPlayer cannot do passthrough. | No source found. | UI options: no source found for the full list. | n/a | Unverified. | n/a | n/a | unsupported (UI path: Settings → Display & Sounds → Audio → Dolby Digital Output) | [7][9] | UNVERIFIED |
| 15 | earc_mode | no | No network surface. HDMI CEC/ARC toggle is UI-only (Settings → Display & Sounds → HDMI CEC Device Control). | No source found. | On/off per UI. | n/a | Unverified. | n/a | n/a | unsupported (UI path: HDMI CEC Device Control) | [8][6] | UNVERIFIED |
| 16 | av_sync | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 17 | digital_out_delay | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 18 | room_calibration | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 19 | adaptive_sound | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 20 | bt_audio_device | no | No source found for Bluetooth audio control on Fire TV. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 21 | bt_dual_audio | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 22 | headphone_volume | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 23 | audio_description | no | No source found for AD on/off or AD volume. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported (UI path: Accessibility settings, unverified) | none found | UNVERIFIED |
| 24 | placement_eq | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 25 | channel_levels | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 26 | picture_mode | no | No network surface. Picture Mode is in Quick Settings. | No source found. | Standard, Movie, Dolby Vision IQ, etc.; full list varies per device [10][11]. | n/a | Omni Mini-LED and QLED variants per [10][13]. | n/a | n/a | keyseq: press and hold HOME or SETTINGS until Quick Settings → Picture → Picture Mode [10] | [10][11] | UNVERIFIED |
| 27 | backlight | no | No source found. Omni Mini-LED lighting is adjusted in the Picture menu. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture → backlight (path unverified) | [10][13] | UNVERIFIED |
| 28 | contrast | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 29 | brightness | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 30 | sharpness | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 31 | color | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 32 | tint | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 33 | color_temp | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 34 | white_balance | no | No source found. No calibration API. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [13] | UNVERIFIED |
| 35 | gamma | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | [13] | UNVERIFIED |
| 36 | local_dimming | no | No source found for a local-dimming API. Mini-LED models expose the setting in the UI only per [13]. | No source found. | No source found. | n/a | Omni Mini-LED per [13]. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [13] | UNVERIFIED |
| 37 | motion_smoothing | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 38 | noise_reduction | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [10] | UNVERIFIED |
| 39 | dynamic_tone_mapping | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 40 | dynamic_contrast | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture (item unverified) | [13] | UNVERIFIED |
| 41 | hdmi_black_level | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 42 | color_gamut | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 43 | aspect_ratio | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 44 | game_mode | no | No source found for ALLM or Game mode control. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 45 | vrr | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 46 | filmmaker_mode | no | No source found. Picture modes listed in [11] do not name Filmmaker Mode. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture → Picture Mode (if listed) | [11] | UNVERIFIED |
| 47 | eye_comfort | no | No source found. | No source found. | No source found. | n/a | Unverified. | n/a | n/a | unsupported | none found | UNVERIFIED |
| 48 | ambient_sensor | no | No API. Adaptive Brightness is referenced as a UI toggle in a review snippet; the sensor drives night/day dimming independently of content. | No source found. | On/off per UI (unverified). | n/a | Omni models per [12] (snippet only). | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture → Adaptive Brightness (path unverified) | [12] | UNVERIFIED |
| 49 | dolby_vision_mode | no | No API. Dolby Vision IQ is listed as a picture mode in a non-Amazon guide. | No source found. | Dolby Vision IQ and related modes per [11]. | n/a | Unverified. | n/a | n/a | keyseq: HOME/SETTINGS hold → Picture → Picture Mode → Dolby Vision IQ [11] | [11][12] | UNVERIFIED |
| 50 | picture_reset | no | No source found for a reset API. "Apply to All Inputs" is a UI setting on Omni Mini-LED models. | No source found. | n/a | n/a | Omni Mini-LED per [10][13]. | n/a | n/a | unsupported (UI: Apply to All Inputs) | [10][13] | UNVERIFIED |

## Protocol notes

### 1. Network ADB (the only sourced settings-capable path)

- Enable: Settings → Device (or My Fire TV) → Developer Options → ADB Debugging. Turn on Apps from Unknown Sources as needed. USB Debugging is optional and disables the USB port for other uses [1].
- Find the IP: Settings → Device (or My Fire TV) → About → Network [1].
- Connect: `adb connect <ip>:5555`. Port may be any value 5555–5585 per Amazon [1]. Verify with `adb devices`.
- First connection requires accepting "Allow USB debugging?" on the TV. Without it the connection fails. "Always allow from this computer" persists it [1].
- Troubleshooting per Amazon: same network, firewall not blocking the port, `adb kill-server` / `adb start-server`, restart TV and router [1].
- Reported quirk: the TV may drop ADB connections after sitting idle; toggling ADB Debugging off and on restores them [24]. This is a forum report, not a vendor statement.
- Fire OS 8 and 7.6.6.9 / 8.1.0.3: Amazon blocked apps running on the device from opening local ADB connections (and running ADB commands through them). External hosts are unaffected per the reporting [19]. This matters because the phone app cannot use on-device ADB; it must act as an external host.
- Shell commands sourced: `adb shell settings put secure sleep_timeout 0` persists across power cycles and is not in the on-screen menus [6]. Settings key names for sound and picture: no source found. Discovery method (not sourced, standard Android): `adb shell settings list global|secure|system` on a device with the target setting toggled, then diff.
- Keyevent form `input keyevent <code>` is used by the androidtv library [25]. Numeric keycode example `input keyevent 23` appears in a gist [29]. Volume codes 24/25 and mute 164 are general Android values; no Fire TV source confirmed them.
- Android's soundbar mode command `cmd hdmi_control cec_setting set soundbar_mode` is a general Android debugging command [27]. Fire OS support: no source found.

### 2. Vega OS (newer devices)

- Vega is Linux-based, not Android. Apps must be Vega builds [21][22][23].
- Developer Mode enablement is referenced but not spelled out in the vda page [2]. The ADBT blog gives `vega exec vda shell vsm developer-mode enable` on a physical device [18].
- Network: Settings → My Fire TV → Developer Options → Connection Mode. Choose the standard port 5555 or a custom port above 1024 (Change port). Requires the latest OS with Developer Mode enabled. Reboots after change [2].
- Commands: `vega exec vda devices`, `vega exec vda tcpip 5555`, `vega exec vda connect <ip>:5555`, `vega exec vda usb`, and `vega exec vda -s <ip>:<port> shell vdcm get com.amazon.devconf/system/device-info/device-serial` [2]. The vdcm get path is a config-store read. Whether it exposes audio or picture keys: no source found. This is the first lead to test on a Vega device.
- Sideloading: AFTVnews says CLI sideloading over USB in Developer Mode [21, search snippet]. 9to5Google and ITS FOSS say Appstore-only [22][23]. DISPUTED. Verify on hardware before relying on it.
- ADB on Vega: no source found that describes a consumer ADB path. The ADBT blog covers app porting and the Virtual Device only [18].

### 3. PIN-paired remote API (port 8080, community-reversed, unofficial)

- Wake (optional): POST to port 8009 at `/apps/FireTVRemote` [3].
- Base: `https://<tv-ip>:8080`, self-signed certificates; clients disable verification [3][4].
- Pairing: POST `/v1/FireTV/pin/display` with `{"friendlyName": "<name>"}`, read the PIN on screen, POST `/v1/FireTV/pin/verify` with `{"pin":"xxxx"}`, store the returned `description` value as the token [3][4].
- Headers as reported: `X-Api-Key` (fixed value in the reference), `X-Client-Token: <token>` on control calls, `user-agent: okhttp/4.10.0`, `Content-Type: application/json; charset=utf-8` [3].
- Control: `POST /v1/FireTV?action=<dpad_up|dpad_down|dpad_left|dpad_right|select|home|back|menu|sleep>` [3]. Media: `POST /v1/media?action=<scan|play>` with scan JSON `{"direction":"forward","keyAction":{"keyActionType":"keyDown"}}` [3]. Launch app: `POST /v1/FireTV/app/<package>` [3]. Text: `POST /v1/FireTV/keyboard` with `{"text":"..."}` (marked experimental) [3].
- No volume, mute, picture, or sound action is listed. The reference says the list "may be more" and does not show them [3].
- Firmware and model coverage: one user reports connection refused on some models; it worked on a Cube Gen 3 [3]. Firmware versions unverified.
- Reference implementations: Node-RED flow [4]; Firehose Remote, MIT-licensed, states it talks to the TV directly on the LAN with no ADB and that anyone holding the pairing token can drive the TV [5]. Source repository not fetched.
- Security note: the token is a control credential. The Firehose listing says so [5].
- Status: unofficial. No Amazon documentation found for these endpoints.

### 4. DIAL

- Amazon documents DIAL on Fire TV via the Whisperplay service [14]. Discovery is SSDP; the Application-URL header is the REST base [14][15].
- GET on `/apps/<name>` returns state. POST launches with optional body. Unknown app returns 404. Installable and hidden states are not supported [15].
- Port 8009 appears only in an example for an app posting data back to itself (`http://127.0.0.1:8009/apps/<DIAL ID>/dial_data`) [15]. Not a second-screen control port per the source. Its use in the community PIN flow is separate [3].
- DIAL does not expose settings. It launches apps only, so it is out of scope for all 50 tweaks.

### 5. Matter Casting

- Available on Fire OS 7 and later per Amazon [16]. A German report lists specific models: Fire TV Stick 4K Max (2nd gen), Stick 4K (2nd gen), Stick 4K Max (1st gen), Stick (3rd gen), Stick Lite, and Cube (2nd and 3rd gen). Source: search snippet only [16, German report not fetched].
- Cast-only: phone starts content, controls playback [16]. No settings control. Apps: Prime Video, then Tubi (Dec 2025 announcement), with Plex, Pluto TV, Sling TV, and Starz announced [17, snippet].
- Matter controller and device-control exposure: no source found.

### 6. Home Assistant androidtv integration

- Fire TV is driven through the Android Debug Bridge integration over ADB [24]. The Fire TV-specific integration is described as outdated [24, forum].
- ADB key: HA generates one if not provided [24].
- No sound-mode or picture support in the integration per the sources found. The Shield night-mode question has no sourced answer [24].

### 7. Picture and sound on the TV itself

- Picture: Quick Settings via press and hold Home or Settings → Picture [10][11]. Mini-LED models allow edits while not playing and an "Apply to All Inputs" toggle [10][13].
- Adaptive Brightness and Dolby Vision IQ interact with the ambient sensor [11][12]. Menu exact path unverified.
- Sound: Settings → Display & Sounds → Audio (Dolby Digital Output) [7][9]; HDMI CEC Device Control under Display & Sounds [6][8].
- The Dolby guidance says `audio_platform_capabilities` is a readable global setting in JSON. Writes are not documented [7].

### 8. Known breakage and conflicts

- Fire OS 8 and recent Fire OS 7 updates block on-device local ADB for apps [19]. External ADB works [19].
- Some signage vendors treat Fire OS 8 Sticks as unsupported and require ADB tooling to enable app permissions [search snippets; not fetched].
- Developer Options may be hidden by default on some newer builds; re-enable by tapping the device name under About until the popup appears (search snippet; source not fetched).
- Vega sideloading: DISPUTED between [21] and [22][23].

## Sources

[1] Amazon Developer, Connect to Fire TV Through ADB — https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device.html (ADB enable steps, port range 5555–5585, IP location, Allow USB debugging prompt, troubleshooting)
[2] Amazon Developer, VDA over TCP/IP (Vega 0.23) — https://developer.amazon.com/docs/vega/0.23/vda-over-tcpip.html (Connection Mode, port options, vega exec vda commands, vdcm get example)
[3] Home Assistant community, Rest commands for Fire TV — https://community.home-assistant.io/t/rest-commands-for-fire-tv/901314 (PIN endpoints, headers, action names; unofficial)
[4] Node-RED flow, FireTV Stick Remote via REST-API — https://flows.nodered.org/flow/6cc777ad9aa152691273fe2b976f4b29 (same endpoints; self-signed HTTPS note; unofficial)
[5] Firehose Remote, F-Droid listing — https://f-droid.org/packages/io.github.austriancanvassociety.firehoseremote/ (LAN-only, PIN pairing, token is a credential; source repo not fetched)
[6] stb-tester, Amazon Fire TV manual — https://stb-tester.com/manual/firetv (adb connect steps; `settings put secure sleep_timeout 0`; persistence; CEC path)
[7] Amazon Developer, Dolby Integration Guidelines (Fire TV) — https://developer.amazon.com/docs/fire-tv/dolby-integration-guidelines/ (audio_platform_capabilities global read; Dolby Digital Output UI path; truncated fetch)
[8] Amazon help, Manage the HDMI ARC or HDMI CEC Setting on Your TV — https://digprjsurvey.amazon.com/csad/help/node/GALJZAR7CWNP32KQ (search snippet only)
[9] Amazon help, Change the Audio Settings on Your Fire TV Smart TV — https://digprjsurvey.amazon.com/csad/help/node/G2BCG5ZU7JZG4K29 (search snippet only)
[10] Amazon help, Change the Picture Settings on Your Fire TV Smart TV — https://digprjsurvey.amazon.com/csad/help/node/GMFKJ2NJCQVUL62Z (search snippet only; Quick Settings hold, Apply to All Inputs)
[11] Panasonic help, How to select picture mode settings on an Amazon Fire TV — https://help.na.panasonic.com/answers/how-to-select-picture-mode-settings-on-an-amazon-fire-tv/ (search snippet only; non-Amazon)
[12] Trusted Reviews, Amazon Fire TV Omni QLED review — https://www.trustedreviews.com/reviews/amazon-fire-tv-omni-qled (search snippet only; Adaptive Brightness and Dolby Vision IQ)
[13] RTINGS, Amazon Fire TV Omni Mini-LED Series calibration settings — https://www.rtings.com/tv/reviews/amazon/fire-tv-omni-mini-led-series/settings (search snippet only)
[14] Amazon Developer, DIAL Integration (Fire TV) — https://developer.amazon.com/docs/fire-tv/dial-integration (search snippet only; Whisperplay)
[15] Amazon Developer, DIAL on Vega (0.23 docs) — https://developer.amazon.com/docs/vega/0.23/dial-vega.html (search snippet only; GET/POST app, 404, port 8009 example)
[16] Amazon Developer, Overview of Matter Casting — https://developer.amazon.com/docs/fire-tv/overview-of-matter-casting (search snippet only; Fire OS 7+ requirement)
[17] AFTVNews, Tubi first to support app downloads on Fire TV through Matter casting — https://www.aftvnews.com/tubi-is-the-first-to-support-app-downloads-on-fire-tv-through-matter-casting/ (search snippet only)
[18] Amazon Developer blog, Port your TV app to React Native with ADBT (2026/10) — https://developer.amazon.com/apps-and-games/blogs/2026/10/port-your-tv-app-to-react-native-with-adbt (fetched; ADBT scope, developer-mode command, no settings or shell access described)
[19] AFTVNews, Amazon blocks long running Fire TV capability (local ADB restriction) — https://www.aftvnews.com/amazon-blocks-long-running-fire-tv-capability-breaking-popular-apps-with-no-warning-and-giving-developers-the-runaround/ (fetched; FW 7.6.6.9 and 8.1.0.3; external ADB unaffected; Amazon's stated reason)
[20] Amazon Developer, Developing for Fire TV Devices Running Fire OS 8 — https://developer.amazon.com/docs/fire-tv/fire-os-8.html (fetched; no ADB or settings-permission changes listed in visible text)
[21] Android Authority, Amazon Fire TV OS / Vega OS explanation — https://www.androidauthority.com/amazon-fire-tv-os-vega-os-explanation-3615880 (search snippet only; AFTVnews-style CLI sideload claim is cited via the search result set)
[22] 9to5Google, Amazon Fire TV Android to Vega OS switch — https://9to5google.com/2025/09/30/amazon-fire-tv-android-vega-os-switch/ (search snippet only; no sideloading)
[23] It's FOSS, Amazon ditches Android for Vega OS — https://itsfoss.com/news/amazon-vega-os/ (search snippet only; Appstore-only claim)
[24] Home Assistant, Android Debug Bridge / androidtv integration — https://www.home-assistant.io/integrations/androidtv (search snippet only; ADB key generation, YAML removal in 2022.2, forum notes on ADB dropping and toggle fix)
[25] androidtv (python) basetv module — https://androidtv.readthedocs.io/en/v0.0.23/_modules/androidtv/basetv.html (search snippet only; `input keyevent {0}` construction)
[26] Amazon Developer, Remote Control Input (Fire TV) — https://developer.amazon.com/docs/fire-tv/remote-input.html (search snippet only; do not capture volume buttons)
[27] Android Open Source Project, Dynamic soundbar mode — https://source.android.com/docs/core/audio/soundbar (search snippet only; general Android hdmi_control command)
[28] Amazon Developer, Fire OS overview (device table with Vega OS versions) — https://developer.amazon.com/docs/fire-tv/fire-os-overview.html (search snippet only; Fire TV Stick 4K Select 2025 and Fire TV Stick HD 2026 listed as Vega OS)
[29] GitHub gist, adb shell input keyevent example — https://gist.github.com/bnhf/474c1bc768710afe848e81f77d76b4d6 (search snippet only; keycode 23 example)

Unverified items not sourced and flagged above: exact settings key names for any sound or picture tweak; Fire TV volume and mute keycodes (24/25/164 are general Android); Fire OS 8 PIN API presence; Vega consumer ADB path and sideloading; Matter controller support; Adaptive Brightness menu path; Developer Options hidden-menu behavior.
