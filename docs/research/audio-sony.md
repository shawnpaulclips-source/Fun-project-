# Sony soundbars + AVRs (HT-A / HT-S / BRAVIA Theatre, STR-DH / STR-AN) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0).

## Summary

- Control surface is the Sony Audio Control API (ScalarWebAPI family): JSON-RPC-style POST to `http://<ip>:10000/sony/<service>` on most units, and to other ports on some (54480 seen on SRS-ZR5/ZR7). Services `/sony/audio`, `/sony/avContent`, `/sony/system`, `/sony/guide` are confirmed by device dumps for HT-ST5000 and SRS-ZR5 [8][11][12].
- Discovery is UPnP for the ScalarWebAPI; `songpal discover` is the reference implementation [9].
- Strongest confirmed surface: volume and mute (`setAudioVolume`, `setAudioMute`, `getVolumeInformation`), sound settings by target name (`soundField`, `nightMode`, `voice`, `clearAudio`, `subwooferLevel`, `avSyncMs`), custom EQ bands, Bluetooth connect by MAC.
- Biggest gaps: no source found for enum values of `soundField`, `voice`, `clearAudio`, `nightMode` on soundbars; no source for eARC/CEC state over the network; no source for any Acoustic Center Sync toggle on the bar or TV API.
- Auth on soundbars is not documented in any source I could read. The TV-side spec (different product) marks getters None and setters Generic [5]. Treat soundbar auth as unknown until a device test.
- Model coverage: HT-ST5000 and SRS-ZR5/ZR7 dumps are the only full dumps read. HT-A5000 is reported working in community threads [15]. HT-A7000 support was added in python-songpal 0.14 (2022) [16]. HT-A9 is listed as supported by homebridge-sony-audio [22]. No source found for HT-A3000 or any 2024+ BRAVIA Theatre model.
- Every row below is UNVERIFIED. Nothing was tested on hardware.
- Caveat on sourcing: developer.sony.com was unreachable (fetch error). Sony's per-method pages under pro-bravia.sony.net returned overview text only on fetch, so their field details come from search snippets and the bravia_api crate source [5], which is TV-side.

## Tweak matrix

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | partial | `setSoundSettings` / `getSoundSettings` (`/sony/audio`), target `soundField` | Request: `{"method":"setSoundSettings","params":[{"settings":[{"target":"soundField","value":"<v>"}]}],"id":1,"version":"1.1"}` (shape from v1.1 search snippet [1][2]). Response: no source found | Enum values: no source found. `soundField` is an enumTarget on ZR5 [12] | Setter: no source for soundbar. TV spec: Generic [5] | Present on HT-ST5000 and SRS-ZR5 dumps [11][12]. Other models: no source | Yes via `getSoundSettings` (returns current and supported candidates) [1][5] | no source found | unsupported (no IR or deeplink source found) | [1][2][5][8][11][12] | UNVERIFIED |
| 2 | `volume` | partial | `setAudioVolume` (`/sony/audio`, v1.0 shape), `getVolumeInformation` (v1.0) | `{"method":"setAudioVolume","params":[{"target":"speaker","volume":"+1"}],"id":1,"version":"1.0"}`. Response shape: no source found | `volume`: `N` absolute, `+N` / `-N` relative [5][6]. Min/max from `getVolumeInformation` (`min_volume`, `max_volume`) [5]. Soundbar range: no source found. HT-XT3 misreports stepped decrease per HA [14] | Generic [5] (TV spec) | Soundbar presence: confirmed by songpal `volume` command [8] | Yes: `getVolumeInformation` returns `volume`, `mute`, `max_volume`, `min_volume` [5][7] | Relative steps may misbehave on some models [14] | unsupported | [5][6][7][8][14] | UNVERIFIED |
| 3 | `mute` | partial | `setAudioMute` (`/sony/audio`, v1.1) | Request param: crate says `status: bool` [5]; HT-ST5000 dump says `"mute": "str"` [11]. Type conflict. Response: no source found | Boolean-like, exact value: unresolved | Generic [5] | Method listed on ST5000 and ZR5 dumps [11][12] | Yes: `mute` in `getVolumeInformation` [5][7] | no source found | unsupported | [5][7][11][12] | UNVERIFIED |
| 4 | `audio_output` | partial (TV side only) | `getSoundSettings` target `outputTerminal` on the TV service. Bar side: no source found | Values on TV side: `speaker`, `speaker_hdmi`, `hdmi`, `audioSystem` [5] | Four enum values above (TV) | None for getter [5] | TV-side only. Bar side: no source | Read on TV side [5]. Bar side: no source | no source found | unsupported | [1][5] | UNVERIFIED |
| 5 | `dialogue_enhance` | partial | `setSoundSettings` / `getSoundSettings` target `voice` (apiMapping) and `clearAudio` (booleanTarget, labelled ClearAudio+) | Same envelope as row 1 with `"target":"voice"` or `"clearAudio"`. Response: no source found | `voice` values: no source found. `clearAudio`: boolean on ZR5 [12] | Setter: no source for soundbar | Listed on ST5000 [11] and ZR5 [12] | Yes via `getSoundSettings` [1] | no source found | unsupported | [11][12] | UNVERIFIED |
| 6 | `auto_volume` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found in sources read | UNVERIFIED |
| 7 | `drc_night` | partial | `nightMode` target via `setSoundSettings` (songpal example `songpal sound nightMode off`) [9]. Dolby DRC specifically: no source | Envelope as row 1 with `"target":"nightMode"` | Values: no source found beyond `off` [9] | Setter: no source for soundbar | `nightMode` listed on ST5000 apiMapping [11] | Yes via `getSoundSettings` [1][9] | no source found | unsupported | [1][9][11] | UNVERIFIED |
| 8 | `eq_bands` | partial | `getCustomEqualizerSettings` / `setCustomEqualizerSettings` (v1.0, `/sony/audio`) with band targets `100HzBandLevel`, `330HzBandLevel`, `1000HzBandLevel`, `3300HzBandLevel`, `10000HzBandLevel` [12]. Custom EQ directory marked `isAvailable: false` on ZR5 [12] | Request shape: no source found beyond target names. Response: no source found | Band gain range: no source found | Listed on ST5000 [11] and ZR5 [12] | Setter auth: no source found | Yes: `getCustomEqualizerSettings` [11][12] | `isAvailable: false` on ZR5 means it may not be present on every unit [12] | unsupported | [11][12] | UNVERIFIED |
| 9 | `bass` | no | no source found (closest: `100HzBandLevel` in row 8) | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 10 | `treble` | no | no source found (closest: `10000HzBandLevel` in row 8) | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 11 | `balance` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 12 | `virtual_surround` | no | no source found. Closest is `soundField` enum (row 1), values unknown | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 13 | `atmos` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 14 | `digital_out_format` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 15 | `earc_mode` | no | no source found (see CEC/eARC section) | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 16 | `av_sync` | partial | `setSoundSettings` / `getSoundSettings` target `avSyncMs` (apiMapping on ST5000) [11] | Envelope as row 1 with `"target":"avSyncMs"` | Units ms per name [11]. Range: no source found | Setter: no source for soundbar | Listed on ST5000 [11] | Yes via `getSoundSettings` [1] | no source found | unsupported | [1][11] | UNVERIFIED |
| 17 | `digital_out_delay` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 18 | `room_calibration` | no | no source found. Calibration not in any apiMapping read [11][12] | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 19 | `adaptive_sound` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 20 | `bt_audio_device` | partial | `/sony/avContent` `getBluetoothSettings` / `setBluetoothSettings` (v1.0) and `/sony/system` `connectBluetoothDevice` with `bdAddr` (v1.0, 1.1 on ZR5) [11][12] | `{"method":"connectBluetoothDevice","params":[{"bdAddr":"<mac>"}],"id":1,"version":"1.0"}`. Response: no source found | Input: MAC address string [11]. Paired-list schema: no source found | Auth: no source found | Methods present on ST5000 [11] and ZR5 [12] | Yes via `getBluetoothSettings` [12] | no source found | unsupported | [11][12] | UNVERIFIED |
| 21 | `bt_dual_audio` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 22 | `headphone_volume` | partial | `setAudioVolume` with `target:"headphone"` and `getVolumeInformation` target `headphone` (TV-side spec) [5] | `{"method":"setAudioVolume","params":[{"target":"headphone","volume":"5"}],"id":1,"version":"1.0"}`. Soundbar presence: no source found | `headphone` target on TV spec [5]. Soundbar: no source found | Generic [5] | Soundbar: no source found | Yes via `getVolumeInformation` [5] | no source found | unsupported | [5] | UNVERIFIED |
| 23 | `audio_description` | no | no source found | n/a | n/a | n/a | n/a | n/a | n/a | unsupported | none found | UNVERIFIED |
| 24 | `placement_eq` | partial | `setSpeakerSettings` target `tvPosition` (values `tableTop` / `wallMount`) [3][5]. Soundbar: method present on ST5000 [11]; `tvPosition` on bar: no source found | `{"method":"setSpeakerSettings","params":[{"settings":[{"target":"tvPosition","value":"wallMount"}]}],"id":1,"version":"1.0"}` (shape from search snippet [3]). Response: no source found | `tableTop`, `wallMount` [3][5] | Generic [5] | Soundbar `tvPosition` presence: no source found | Yes via `getSpeakerSettings` [4] | Error 40004 when multiple settings fail; re-read via getter to find which [3] | unsupported | [3][4][5][11] | UNVERIFIED |
| 25 | `channel_levels` | partial | `setSpeakerSettings` targets `subwooferLevel`, `subwooferFreq`, `subwooferPhase`, `subwooferPower` [5]. `subwooferLevel` example `songpal sound subwooferLevel 4` [9] | Envelope as row 24 with `"target":"subwooferLevel","value":"4"` | `subwooferLevel` 0–24, `subwooferFreq` 0–30, `subwooferPhase` normal/reverse, `subwooferPower` on/off [5]. Center / rear / height: no source found | Generic [5] | `setSpeakerSettings` on ST5000 [11] | Yes via `getSpeakerSettings` [4][5] | no source found | unsupported | [4][5][9][11] | UNVERIFIED |

Notes on the matrix:
- Rows 1–5, 7, 8, 16, 20, 22, 24, 25 cite target names that appear in the ST5000 and ZR5 dumps. Dumps show the method exists. They do not show valid values for soundbars.
- The `setSpeakerSettings` / `getSpeakerSettings` target set in [5] is the TV spec. Applying it to bars is inferred from the method's presence in the ST5000 dump [11]. Not confirmed on a bar.
- Auth for every row is unknown on soundbars. Do not ship a setter without a device test.

## TV + soundbar combo modes

### Sony Acoustic Center Sync (ACS)

- What it is: a BRAVIA TV acts as the centre channel of a compatible Sony bar. Sony says the TV and bar need current software, and the feature is set up in the TV's audio settings after an HDMI eARC link [17][18].
- Compatible models per Sony support: TV side includes 2024 BRAVIA 7/8/9 (XR70/XR80/XR90), 2025 BRAVIA 8 II and 5, 2026 BRAVIA 9 II and 7 II [17][18]. Bar side includes BRAVIA Theatre Quad (HT-A9M2), Theatre Bar 9 (HT-A9000), Theatre Bar 8 (HT-A8000), and several older HT-A models [18]. Lists vary by region [17].
- Physical path per search snippets: S-CENTER OUT on the bar to S-CENTER SPEAKER IN on the TV, plus eARC for the Atmos signal [18][19]. The eARC detail is from a search summary; I could not fetch the Sony help page to confirm it.
- Network toggle or read: no source found. No `centerSpeakerMode` or ACS target appears in any source I read. The `getSpeakerSettings` spec page could not be fetched; search returned no field list for it [4].
- Discontinuation: What Hi-Fi (27 May 2026) reports Sony is discontinuing Acoustic Centre Sync "in future TVs and home cinema products." It gives no product list or date [19]. Sony's listings still show 2026 models [17][18].

### Sony "BRAVIA Sync" and TV sound menu

- No source found for a network-accessible BRAVIA Sync setting on the bar. The Sony help guides I found cover HDMI control and the remote only [20].

### Q-Symphony (Samsung) and WOW Orchestra (LG)

- Per a search summary of press coverage, both are brand-locked and model-limited, and both need HDMI for the audio path. Each synchronises TV and bar speakers [19]. Sony's ACS is the Sony equivalent. Beyond that, I have no source for their network APIs and did not research them.
- Not reachable over the Sony Audio Control API. No source found for any equivalent Sony network flag.

## HDMI-CEC / eARC behaviour

- BRAVIA Sync (CEC-based TV-driven volume and power) on the bar: no source found for how it is enabled or read over the network.
- TV-driven volume: no source found that says whether TV-side volume keys change the bar's `getVolumeInformation` state, or whether `setAudioVolume` on the bar is overridden while CEC is active.
- TV REST API `outputTerminal` (TV spec, `getSoundSettings` v1.1): values `speaker`, `speaker_hdmi`, `hdmi`, `audioSystem` [5]. The TV-side crate source does not say that the value flips to the bar when CEC or eARC is active. Whether the phone can read the flip: no source found.
- `getCurrentExternalTerminalsStatus` is listed under `avContent` in a third-party gist, not the official audio spec. Unverified [search summary of gist; not fetched].
- What the phone can read reliably, per sources: volume and mute on the bar via `/sony/audio` `getVolumeInformation` [7][11][12]; sound settings candidates via `getSoundSettings` [1]; Bluetooth settings via `/sony/avContent` `getBluetoothSettings` [12]. Whether eARC or CEC state is exposed: no source found.
- eARC mode: no source found for a network-readable eARC setting on a bar or AVR.

## Protocol notes

- Transport: HTTP POST (`xhrpost:jsonizer`) or WebSocket (`websocket:jsonizer`) to `http://<ip>:<port>/sony/<service>`. `songpal` exposes both through `--post` and `--websocket` [8][11].
- Ports: 10000 is the common example [14][9]. SRS-ZR5/ZR7 use 54480 [12][13]. Group control examples use UPnP port 52323 [9]. Always use the port from discovery.
- Discovery: UPnP search for devices that implement ScalarWebAPI. `songpal discover` works only on the same subnet [9][14].
- Interface versions seen: HT-ST5000 `interfaceVersion 4.0.0`, firmware `M40.R.0377` [11]. SRS-ZR5 `interfaceVersion 2.2.0`, firmware `5.03` [12]. The SRS-ZR7 log in [13] also shows `2.2.0` / `5.03`.
- Method versions observed: `getSoundSettings` 1.1, `setSoundSettings` 1.1, `getVolumeInformation` 1.1, `setAudioVolume` 1.1 on ZR5 [12]. TV spec shows `setAudioVolume` 1.0 / 1.2 with a `ui` field on 1.2 [5][6].
- Method naming and params: `getMethodTypes`, `getVersions`, `getSupportedApiInfo`, `getServiceProtocols` are in `/sony/guide` and `/sony/audio` per dumps [11][12].
- Errors (TV spec): 40004 means one or more settings failed in a multi-set; re-read via the paired getter [3]. 40800 means target not supported or not controllable; 40801 means volume out of range (v1.2) [6]. Soundbar error codes: no source found.
- Pairing and keepalive: no pairing step appears in the songpal README excerpts I could read [9] or the HA page [14]. Keepalive: no source found.
- Home Assistant integration: local push updates, auto-discovery, one output terminal only, quick-start setting required for power-on [14].
- Rate limits and firmware breakage: no source found. HA notes an HT-XT3 volume-step bug [14]. HA also flagged a critical security update and asks users to update HA to 2026.12.2 or later [14]. The HA page does not say what the update covers.
- Reference implementations: python-songpal (GPL-3.0, alpha, last release 0.16.2) [9][16]. Also homebridge-sony-audio, which lists HT-A9, HT-A7000, HT-A5000 as supported [22] (search snippet only). A .NET wrapper exists for the Audio Control API [search result only].
- Sony HT-A7000 firmware 1.812 released 2026-03-31 adds BRAVIA Theatre Sub 8 support [20] (search snippet). No source found on whether it changes the API.
- Not checked: Google Cast built-in volume. Sony BRAVIA Connect / Music Center protocol for 2024+ bars: no source found. HT-A3000: no source found.

## Sources

[1] Sony BRAVIA REST API, audio v1.1 getSoundSettings — https://pro-bravia.sony.net/develop/integrate/rest-api/spec/service/audio/v1_1/getSoundSettings/index.html (fetch returned overview only. Target, version and auth details from search snippet. TV-side spec.)
[2] Sony BRAVIA REST API, audio v1.1 setSoundSettings — https://pro-bravia.sony.net/develop/integrate/rest-api/spec/service/audio/v1_1/setSoundSettings/ (search snippet only)
[3] Sony BRAVIA REST API, audio v1.0 setSpeakerSettings — https://pro-bravia.sony.net/develop/integrate/rest-api/spec/service/audio/v1_0/setSpeakerSettings/index.html (search snippet: tvPosition values, error 40004)
[4] Sony BRAVIA REST API, audio v1.0 getSpeakerSettings — https://pro-bravia.sony.net/develop/integrate/rest-api/spec/service/audio/v1_0/getSpeakerSettings/index.html (search result only; no field list retrieved)
[5] bravia_api 0.1.0 crate, src/audio/mod.rs — https://docs.rs/crate/bravia_api/latest/source/src/audio/mod.rs (fetched. Method list, versions, auth levels, SoundTarget/SpeakerTarget values. TV-side API.)
[6] Sony BRAVIA REST API, audio v1.2 setAudioVolume — https://pro-bravia.sony.net/develop/integrate/rest-api/spec/service/audio/v1_2/setAudioVolume/ (search snippet: error 40800, 40801, `ui` field)
[7] Sony BRAVIA REST API, audio v1.0 getVolumeInformation — https://pro-bravia.sony.net/develop/integrate/rest-api/spec/service/audio/v1_0/getVolumeInformation/index.html (search result only; no auth detail beyond [5])
[8] python-songpal, songpal/main.py — https://raw.githubusercontent.com/rytilahti/python-songpal/master/songpal/main.py (fetched. CLI commands `sound`, `soundfield`, `speaker`, `eq`; `--post`/`--websocket`; `soundField` target hardcoded)
[9] python-songpal, GitHub repository — https://github.com/rytilahti/python-songpal (fetched. Command list, `nightMode` and `subwooferLevel` examples, UPnP discovery, ports 10000/54480/52323, alpha status, tested-model list)
[10] python-songpal, songpal/containers.py — https://raw.githubusercontent.com/rytilahti/python-songpal/master/songpal/containers.py (fetched. Generic ApiMapping and SettingCandidate structures; no target values)
[11] HT-ST5000 device-info dump (gist) — https://gist.github.com/thomnico/c3ff171ed1204da93affc086a1415129 (fetched. interfaceVersion 4.0.0, firmware M40.R.0377, full services list, apiMapping targets clearAudio, soundField, nightMode, voice, subwooferLevel, avSyncMs)
[12] SRS-ZR5 device-info dump (gist) — https://gist.github.com/Censored3/4fac9923b5a86540e650599ccb2fb49f (fetched; model and firmware read from fetch output. Custom EQ band targets, clearAudio/soundField types, services list. Model ID in the fetch output is SRS-ZR5 — verify before citing externally.)
[13] SRS-ZR7 living-room device log (gist) — https://gist.github.com/pschmitt/6c5a5899cf758ad4de673b840d7ca8a2 (fetched; SRS-ZR7 firmware 5.03, interfaceVersion 2.2.0, services list. Gist-to-model mapping between [12] and [13] to be re-checked.)
[14] Home Assistant Sony Songpal integration — https://www.home-assistant.io/integrations/songpal/ (fetched. Discovery, entities, limits, HT-XT3 step bug, security update notice)
[15] Home Assistant community, Songpal setup tip — https://community.home-assistant.io/t/songpal-integration-setup-tip/497095 (fetched. HT-A5000 confirmed by one user; another reports discovery miss; LSPX-S2 on port 54480; STR-AC7000ES works)
[16] python-songpal CHANGELOG — https://sources.debian.org/src/python-songpal/0.16.2-2/CHANGELOG.md (fetched. HT-A7000 support 0.14, 2022-02-17, PR #96; bugfix 0.14.1 PR #107; HT-X8500 issue #154 closed in 0.16.2)
[17] Sony support, Acoustic Center Sync compatibility — https://www.sony.ca/en/electronics/support/articles/00266459 (fetch returned 403. Model list and last-modified date from search snippet only)
[18] Sony Asia, How to set up Acoustic Center Sync — https://experience.sony-asia.com/ph/home/exploredetail/595 (search snippet only; setup steps and eARC wording)
[19] What Hi-Fi, Sony discontinuing Acoustic Centre Sync — https://www.whathifi.com/tv-home-cinema/sony-is-killing-this-generally-dreadful-tv-and-soundbar-feature-now-samsung-and-lg-need-to-do-the-same (fetched. Discontinuation wording, 27 May 2026; no product list; Q-Symphony/WOW Orchestra comparison from search summary of press coverage)
[20] Sony HT-A7000 software page — https://www.sony.co.in/electronics/support/sound-bars-home-theater-systems-sound-bars-surround-speakers/ht-a7000/software/00272378 (search snippet only; firmware 1.812, 31-03-2026, Sub 8 support)
[21] Sony BRAVIA REST API structure and overview — https://pro-bravia.sony.net/remote-display-control/rest-api/structure/ (fetched. JSON-RPC-compliant, HTTP, IRCC-IP, Simple IP, Serial, Cloud API overview)
[22] homebridge-sony-audio — https://www.npmjs.com/homebridge-sony-audio (search snippet only; lists HT-A9, HT-A7000, HT-A5000 as supported)
