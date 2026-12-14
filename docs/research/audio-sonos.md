# Sonos home theater (Arc, Arc Ultra, Beam gen 1/2, Ray, Playbar/Playbase, Amp, Sub, surrounds) — network control research

Model years: 2020–2026. Researched: 2026-12. Author: research agent (Phase 0B).
Scope: sound tweaks 1–25 from docs/research/TWEAKS.md only. Matrix has 25 rows. All Status values are UNVERIFIED pending the 0C pass.

## Summary

- Local control surface is UPnP/SOAP on port 1400 (`/MediaRenderer/RenderingControl/Control`), no auth observed. It exposes the home theater EQ settings through `GetEQ`/`SetEQ` with an `EQType` string. This is the only path with real home theater coverage found in sources.
- Confirmed EQType strings from SoCo: `DialogLevel`, `NightMode`, `SubGain`, `SubEnable`, `SurroundEnable`, `SurroundLevel`, `MusicSurroundLevel`, `SurroundMode`, `AudioDelay`. Soundbar-only ones return NotSupported on sub-less or non-bar groups.
- Bass/treble/loudness/mute/volume/balance use standard RenderingControl actions. Ranges: bass and treble clamped to -10..10 in SoCo, volume 0..100.
- Trueplay tuning is not reachable from local UPnP as far as sources show. Support pages say tuning runs in the iOS app (Android quick tuning only on some newer models). No local tuning action was found.
- No sources found for: sound presets, auto volume leveling, EQ bands beyond bass/treble, Atmos toggle, eARC mode, Bluetooth output, audio description, placement EQ, height channel level, center level, or a documented output-target switch (only read-only `HTAudioIn`).
- Cloud Control API (`docs.sonos.com/docs/control`) covers group/player volume, mute and playback. No home theater EQ, dialog, night mode or sub namespace was found there.
- Biggest gap: the S2/2024 local WebSocket (port 1443, `X-Sonos-Api-Key`) is documented only through a third-party Python client. Its namespaces seen are `groups:1` and `audioClip:1`. Nothing in sources shows it exposing home theater settings. Its auth model (API key and/or client certificate) is not confirmed.
- Several SoCo names disagree with the Sonos state variable list (`SubEnable` vs `SubEnabled`, `surround_mode` vs `SurroundMode`). Treat the EQType strings as unverified on real hardware until probed.

## Tweak matrix

Reach: `yes` / `partial` / `no`. Auth: `none` (no source found requiring auth for UPnP port 1400; treat as unverified) / `cloud-oauth` / `api-key` (local WebSocket). Read-back: `read+write` / `write-only` / `read-only` / `n/a`. Fallback: `keyseq:<keys>` / `deeplink:<uri>` / `unsupported`. Sources in brackets refer to the numbered list below.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | sound_mode | no | No preset action found in sources. RenderingControl state var `PresetNameList` is listed but no preset-selection action is documented in fetched sources. Closest real controls are the individual EQ settings (rows 5, 7, 9, 10, 12). | No source found for a sound-mode request. | No source found. | none (unverified) | No source found | n/a | n/a | unsupported (app-only, Sound Settings) | [1][4] | UNVERIFIED |
| 2 | volume | yes | `RenderingControl:1` `SetVolume` (Channel `Master`, `DesiredVolume`). Relative: `SetRelativeVolume` (`Adjustment`), result clamped 0–100 per SoCo docstring. Cloud alternative: `groupVolume`/`playerVolume` in Control API. | Request: `POST /MediaRenderer/RenderingControl/Control` port 1400, `SOAPACTION: urn:schemas-upnp-org:service:RenderingControl:1#SetVolume`, body `<u:SetVolume xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1"><InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>30</DesiredVolume></u:SetVolume>`. Response: `<u:SetVolumeResponse .../>` (empty; UPnP convention, no captured sample found). Read: `GetVolume` → `CurrentVolume`. | 0–100 integer (SoCo clamps 0–100 in balance setter). | none (unverified) | Same across Beam/Arc/Amp in fetched sources; no firmware differences found | read+write (`GetVolume` / `CurrentVolume`) [1] | Overrides group volume semantics if speaker is grouped; SetVolume on a bonded sub/surround may not behave as expected (no source found). | Cloud `groupVolume` via Control API [6] | [1][2][6] | UNVERIFIED |
| 3 | mute | yes | `RenderingControl:1` `SetMute` (Channel `Master`, `DesiredMute`). `GetMute` → `CurrentMute`. Action names listed in Sonos RenderingControl service description as quoted by HA forum. | Request body analogous to row 2 with `<DesiredMute>1</DesiredMute>`. Response empty. | 0 / 1 | none (unverified) | Listed in service XML; no model-specific caveat found | read+write | none found | Remote key sequence / app | [1][4] | UNVERIFIED |
| 4 | audio_output | partial | Read only. `DeviceProperties:1` `GetZoneInfo` returns `HTAudioIn` (int input format code, mapped in SoCo `AUDIO_INPUT_FORMATS`). Source switching exists in SoCo as `switch_to_tv`/`switch_to_line_in` but the implementation was not in fetched content. Output target (TV speaker vs ARC/eARC vs optical) is not documented in sources. | Request: `DeviceProperties:1` `GetZoneInfo` (no args) → response includes `<HTAudioIn>` int. Output selection: no source found. | HTAudioIn: int codes (table in SoCo, not reproduced here) | none (unverified) | Unknown for 2024+ firmware | read-only for HTAudioIn; write not found | None found | Use `x-sonos-htastream` in queue as source indicator (see CEC section) | Physical input via TV remote / app | [1][2][9] | UNVERIFIED |
| 5 | dialogue_enhance | partial | `GetEQ`/`SetEQ` with EQType `DialogLevel` (SoCo `dialog_mode`, bool 0/1, soundbars only). Arc Ultra: SoCo docstring says Ultra exposes a 5-level dialog level plus a separate speech-enhancement switch. Sonos support: Arc Ultra speech enhancement is Low/Medium/High/Max in app, default Medium, toggle on Now Playing. The 2025 AI version is app/voice. The local API mapping of the Ultra 5-level value was not found. | Request: `SetEQ` body with `<EQType>DialogLevel</EQType><DesiredValue>1</DesiredValue>`. Read: `GetEQ` with EQType `DialogLevel`, response field name not verified (UPnP convention `CurrentValue`). | SoCo: bool 0/1 for `DialogLevel`. Ultra: 5 levels per SoCo docstring; Sonos app: Low/Medium/High/Max. Exact mapping not found. | none (unverified) | Arc Ultra and soundbars. Ultra speech enhancement changed in 2025 update. Older Arc/Beam: DialogLevel bool, mapping unverified | read+write (bool) | Changes perceived dialog balance. Can affect Ultra AI speech processing. | Speech Enhancement toggle in app (no local path for AI version found) | [1][3][11][12][13] | UNVERIFIED |
| 6 | auto_volume | no | No source found for an auto volume leveling EQType or action. SoCo fetched content lists no such property. | No source found. | No source found. | none (unverified) | No source found | n/a | n/a | unsupported | [1] | UNVERIFIED |
| 7 | drc_night | yes | `GetEQ`/`SetEQ` EQType `NightMode` (SoCo `night_mode`, soundbar only, bool). This is the Sonos night mode (dynamic range reduction). | Request: `SetEQ` with `<EQType>NightMode</EQType><DesiredValue>1</DesiredValue>`. Read: `GetEQ` `NightMode`. Response field name not verified. | 0 / 1 | none (unverified) | Soundbars only (SoCo gates on `@only_on_soundbars`). Playbar/Arc/Beam/Ray assumed; Amp not confirmed | read+write | Lowers dynamic range; may affect speech and music. | Sound Settings → Night Sound in app | [1][4] | UNVERIFIED |
| 8 | eq_bands | no | Sonos exposes bass and treble only (2 bands) per RenderingControl `Bass`/`Treble` state vars. No multi-band EQ action found. | No source found for multi-band EQ. | Bass and treble only; clamped -10..10 in SoCo. | none | n/a | n/a | n/a | unsupported (bass/treble row 9/10 is closest) | [1][4] | UNVERIFIED |
| 9 | bass | yes | `RenderingControl:1` `SetBass` (`DesiredBass`), `GetBass` → `CurrentBass`. SoCo getter passes `Channel` `Master`; setter does not pass `Channel` (inconsistency in SoCo, possibly harmless, unverified on device). | Request: `<u:SetBass xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1"><InstanceID>0</InstanceID><DesiredBass>3</DesiredBass></u:SetBass>`. Response empty. Read: `GetBass` `CurrentBass`. | -10 to 10 (SoCo clamps to this range; device-side limit not verified) | none (unverified) | Model-neutral per fetched sources | read+write | None found | App Sound Settings | [1][4] | UNVERIFIED |
| 10 | treble | yes | Same as bass: `SetTreble` (`DesiredTreble`), `GetTreble` → `CurrentTreble`. Channel handling same inconsistency as bass. | Analogous to row 9 with `SetTreble`. | -10 to 10 (SoCo clamp) | none (unverified) | Model-neutral per fetched sources | read+write | None found | App Sound Settings | [1][4] | UNVERIFIED |
| 11 | balance | partial | No dedicated balance action. SoCo `balance` is implemented as per-channel volume: `GetVolume`/`SetVolume` with Channel `LF` and `RF`, values clamped 0–100. This is channel volume, not a balance control, and may not survive a regroup. | Request: `SetVolume` with `<Channel>LF</Channel><DesiredVolume>40</DesiredVolume>`, then `RF`. Read: `GetVolume` with Channel `LF` and `RF`. | 0–100 per channel | none (unverified) | Stereo pair / Arc/Playbar. Unverified on sub-equipped groups. | read+write (per channel) | Changes absolute channel level; can desync from master volume. | App balance slider (no source found for native balance) | [1] | UNVERIFIED |
| 12 | virtual_surround | partial | No virtual surround action. Closest: `SurroundEnable` (SoCo `surround_enabled`, bool) which toggles rear/surround speakers on soundbars. Not a virtualizer. | Request: `SetEQ` with `<EQType>SurroundEnable</EQType><DesiredValue>1</DesiredValue>`. Read: `GetEQ` `SurroundEnable`. | 0 / 1 | none (unverified) | Soundbar with rear speakers. Beam Gen 1 used in PR 646 testing | read+write | Changes whether rear speakers play. Unrelated to virtualization. | App Surround Speakers toggle | [1][3] | UNVERIFIED |
| 13 | atmos | no | No Atmos on/off action found. Atmos is decoded from the input stream and depends on eARC/TV-side settings (see CEC section). | No source found. | No source found. | none | n/a | n/a | n/a | unsupported (TV-side or Sonos app Audio Output settings) | [14] | UNVERIFIED |
| 14 | digital_out_format | partial | Read only input format. `DeviceProperties:1` `GetZoneInfo` `HTAudioIn` mapped to a format label via SoCo `soundbar_audio_input_format` (returns "Unknown audio input format: {code}" for codes not in the table). This is the incoming format, not a configurable output format. No setter. | Request: `GetZoneInfo` → `<HTAudioIn>` int. Output selection: no source found. | HTAudioIn int codes (table in SoCo, not reproduced here) | none (unverified) | Read-only | read-only | None | Sonos app / TV-side Digital Audio Out setting | [1][14] | UNVERIFIED |
| 15 | earc_mode | no | No eARC mode action in Sonos local or cloud APIs found. The Arc Ultra community thread lists "eARC Mode: Auto" under the Sonos Audio Output menu (app UI, not an API). | No source found. | No source found. | none | n/a | n/a | n/a | unsupported (TV-side eARC setting) | [14] | UNVERIFIED |
| 16 | av_sync | partial | `GetEQ`/`SetEQ` EQType `AudioDelay` (SoCo `audio_delay`, soundbar only). Range 0..5 per SoCo, a level index not milliseconds. Whether this maps to the app's A/V Sync setting is not confirmed in sources (Arc Ultra community thread mentions "A/V Sync: On" in the app). Do not treat as ms. | Request: `SetEQ` with `<EQType>AudioDelay</EQType><DesiredValue>2</DesiredValue>`. Read: `GetEQ` `AudioDelay`. | 0–5 integer (level, unit unverified) | none (unverified) | Soundbars. Unit mapping to ms not confirmed | read+write | Changes video-to-audio timing if the mapping is right. | App A/V Sync slider (ms unit unknown) | [1][14] | UNVERIFIED |
| 17 | digital_out_delay | no | No source found for an output delay separate from A/V sync. `AudioDelayLeftRear`/`AudioDelayRightRear` are rear speaker distance buckets (2 = under 0.6 m, 1 = 0.6–3 m, 0 = over 3 m) per PR 646, not output delay. | No source found. | Rear distance buckets (not output delay): 0/1/2 | none | n/a | n/a | n/a | unsupported (use row 16 if its mapping is confirmed) | [3] | UNVERIFIED |
| 18 | room_calibration | partial | Trueplay tuning runs in the iOS app. Android quick tuning only on some newer models per support page. RenderingControl state vars `RoomCalibrationEnabled`, `RoomCalibrationAvailable`, `RoomCalibrationID`, `RoomCalibrationCoefficients`, and actions `Get/SetRoomCalibrationStatus` exist. No documented local tuning run was found. Toggling enabled state may be possible; the semantics are unverified. | Request: `SetRoomCalibrationStatus` (argument names not verified). Read: `GetRoomCalibrationStatus`. | Enabled/disabled (bool, unverified) | none (unverified) | Trueplay-compatible models only (list at [7]) | read-only (state) / write unverified | Can change EQ result. | Trueplay in iOS app; Sonos app Trueplay toggle | [1][2][7][8] | UNVERIFIED |
| 19 | adaptive_sound | no | No local action for the AI Speech Enhancement or any adaptive mode found. Speech Enhancement is app/voice controlled on Arc Ultra (2025 AI version). | No source found. | Low/Medium/High/Max in app only. | cloud-oauth (if Control API exposes it; not found) | Arc Ultra 2025 update | n/a | n/a | unsupported (app toggle) | [11][12][13] | UNVERIFIED |
| 20 | bt_audio_device | no | No Bluetooth audio device action found for Sonos home theater products in sources. | No source found. | No source found. | none | n/a | n/a | n/a | unsupported | — | UNVERIFIED |
| 21 | bt_dual_audio | no | No source found. | No source found. | No source found. | none | n/a | n/a | n/a | unsupported | — | UNVERIFIED |
| 22 | headphone_volume | partial | `RenderingControl` state var `HeadphoneConnected` and action `GetHeadphoneConnected` exist (read-only). No headphone volume control found. | Request: `GetHeadphoneConnected` → `CurrentHeadphoneConnected` (name unverified). | 0 / 1 | none (unverified) | Products with headphone output (model list not verified) | read-only (connected state) | None | unsupported for volume | [1][2] | UNVERIFIED |
| 23 | audio_description | no | No source found. | No source found. | No source found. | none | n/a | n/a | n/a | unsupported | — | UNVERIFIED |
| 24 | placement_eq | no | No placement or wall-mount EQ action found. `SpeakerSize` is a state var in the RenderingControl XML (quoted by HA forum) with no documented action or values. | No source found. | No source found. | none | n/a | n/a | n/a | unsupported | [4] | UNVERIFIED |
| 25 | channel_levels | partial | Subwoofer: `SetEQ`/`GetEQ` EQType `SubGain` (SoCo `sub_gain`, int -15..15, raises NotSupported with no sub) and `SubEnable` (SoCo `sub_enabled`, bool). Crossover: `SubCrossover` (50–110 per HA forum, not in SoCo implementation). Polarity: `SubPolarity` (0 or 180 per HA forum). Surrounds: `SurroundLevel` (TV level, -15..15), `MusicSurroundLevel` (-15..15) via SoCo `surround_volume_tv`/`surround_volume_music`. Center and height channel level: no source found. | Request: `<u:SetEQ ...><EQType>SubGain</EQType><DesiredValue>3</DesiredValue></u:SetEQ>`. Read: `GetEQ` `SubGain`. Response field name not verified. | SubGain -15..15; SurroundLevel -15..15; MusicSurroundLevel -15..15; SubCrossover 50–110 (forum); SubPolarity 0/180 (forum) | none (unverified) | Sub gain applies to Sonos-branded subs per forum; third-party sub behavior unverified. Amp reports SubGain/Crossover 0 in forum dump (ZP120, FW 71.1-38080). | read+write | SubEnable naming differs from state var `SubEnabled` in forum XML; verify on device before shipping. | App Sound Settings | [1][3][4] | UNVERIFIED |

## Protocol notes

### Local UPnP/SOAP (port 1400)
- Endpoint for RenderingControl: `http://<speaker-ip>:1400/MediaRenderer/RenderingControl/Control` [2]. Other services follow the same base URL pattern; `DeviceProperties` path not fetched.
- Framing (from SoCo `Service.soap_body_template` and `build_command`) [2]:
  ```
  <?xml version="1.0"?>
  <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
  <u:{action} xmlns:u="urn:schemas-upnp-org:service:{service_type}:{version}">{arguments}</u:{action}>
  </s:Body>
  </s:Envelope>
  ```
  Headers: `Content-Type: text/xml; charset="utf-8"`, `SOAPACTION: urn:schemas-upnp-org:service:{service_type}:{version}#{action}`. For RenderingControl, `service_type` = `RenderingControl`, `version` = `1` [2].
- Example request (constructed from the template above, not from a captured device trace): `SetEQ` with `EQType` `NightMode` and `DesiredValue` `1`. No captured response sample was found in sources. Expected response shape follows UPnP convention (`<u:SetEQResponse xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1"/>`), which is unverified.
- Read-back: `GetEQ` with `InstanceID` 0 and `EQType`. Output field name is not confirmed in the fetched sources (UPnP convention is `CurrentValue`). Standard actions observed: `CurrentVolume` (`GetVolume`), `CurrentBass`/`CurrentTreble` (`GetBass`/`GetTreble`), `CurrentLoudness` (`GetLoudness`) [1].
- Value types: SoCo uses ints for `DesiredValue` and `int(...)` casts. Booleans are sent as 0/1 [1].
- Service list from the HA forum XML dump (Beam, plus Amp dump) [4]: `GetMute/SetMute`, `GetVolume/SetVolume`, `SetRelativeVolume`, `GetVolumeDB/SetVolumeDB`, `GetVolumeDBRange`, `GetBass/SetBass`, `GetTreble/SetTreble`, `GetEQ/SetEQ`, `ResetBasicEQ`, `ResetExtEQ`, `GetLoudness/SetLoudness`, `Get/SetOutputFixed`, `GetHeadphoneConnected`, `RampToVolume`, `RestoreVolumePriorToRamp`, `SetChannelMap`, `Get/SetRoomCalibrationStatus`.
- State vars listed in the same dump [4]: `SubEnabled` (boolean), `SubGain`, `SubCrossover`, `SubPolarity`, `SurroundLevel`, `MusicSurroundLevel`, `SurroundEnabled`, `SurroundMode`, `NightMode`, `DialogLevel`, `SpeakerSize`, `AudioDelay`, `AudioDelayLeftRear`, `AudioDelayRightRear`, `OutputFixed`, `HeadphoneConnected`, `PresetNameList`, `ChannelMap`, room calibration vars.
- Naming conflict: SoCo sends `EQType` `SubEnable` [1]; the state var in the forum XML is `SubEnabled` [4]. The forum poster said `SubEnabled` did not work through the same GetEQ path. Verify on hardware.

### Support-level SoCo behaviour (from `core.py`, fetched raw) [1]
- `dialog_mode`, `night_mode`, `surround_enabled`, `audio_delay`, `sub_enabled`, `sub_gain`, `surround_volume_tv`, `surround_volume_music`: `GetEQ`/`SetEQ` with the EQType names above. Soundbar-only ones raise or return None on non-bars.
- `surround_mode` (SoCo): alias for `surround_full_volume_enabled`, EQType `SurroundMode`, int. PR 646 notes: ambient = 0, full = 1 (Music Playback) [3]. Docstring says True = full volume, False = ambient.
- `sub_gain` range -15..15 [1]. Sub crossover 50–110 and polarity 0/180 from forum [4].
- `audio_delay` range 0..5 [1]. Unit not confirmed.
- Bass/treble clamped -10..10 in setter [1].
- `soundbar_audio_input_format`: `GetZoneInfo` (DeviceProperties) reads `HTAudioIn` [1].
- `channel` (zone group state): strings like `LF,RF`, `LF`, `RF`, `LR`, `RR`, `SW` [1].
- `SOURCES` mapping: `x-sonos-htastream:` → `TV`; `x-rincon-stream:` → `LINE_IN` [1].

### Local WebSocket (port 1443, S2/2024 app era)
- URI: `wss://{ip}:1443/websocket/api`. Headers: `X-Sonos-Api-Key: <key>`, `Sec-WebSocket-Protocol: v1.api.smartspeaker.audio`. TLS verification is disabled in that client (`verify_ssl=False`) [5].
- Household discovery: send an empty command dict and read `householdId` from the response. The client's own docstring calls this "an invalid command but returns the household ID anyway" [5].
- Namespaces seen in the client: `groups:1` (`getGroups`), `audioClip:1` (`loadAudioClip`, with a `volume` option) [5]. No home theater, EQ, or Trueplay namespace was found in that client.
- Auth: community thread says the LAN API is "pretty much the same as the cloud API, except you call a local device, and you need a client certificate" [15]. Not verified. Where the API key comes from was not found.
- Player metadata reports `websocketUrl` on port 1443 with `/websocket/api` [15 search result]. Home Assistant user reports 503 on connect [search result, not fetched].

### Sonos Control API (cloud)
- Volume: `groupVolume` / `playerVolume` namespaces (GET volume). `setMute` takes `muted` boolean. `volume` takes numbers sent as strings; no range given on the page [6].
- Playback: `playback` namespace with `play` command; examples use `/groups/{groupId}/playback:1/play` and `/groups/{groupId}/playback/play` [6].
- No home theater EQ, dialog, night mode, sub, surround, or audio clip namespace documented in fetched content [6].
- Auth: cloud-oauth (OAuth via Sonos developer account). Not part of local path.

### Trueplay
- Tuning requires the iOS app. Android quick tuning is available on some newer models (Arc Ultra, Beam Ultra, Era 100/100 Pro/300) per the support page. Advanced tuning is iOS only [8][7].
- Both devices must stay on the same Wi-Fi during tuning [8].
- No local API tuning action was found in sources. Only the enabled toggle (`Get/SetRoomCalibrationStatus`) is visible in the UPnP service list [4].

### Known breakage and gotchas
- New iOS device models may not support Trueplay at launch [7].
- SoCo setter for `bass`/`treble` does not pass `Channel` while the getter does [1]. Unverified against device.
- Arc Ultra speech enhancement changed in a 2025 update; some users report the old preset workflow was lost [13][12].
- SoCo `dialog_mode` treats `DialogLevel` as bool, but the Ultra docstring describes 5 levels [1]. Model-specific behaviour is unresolved.

### Reference implementations
- SoCo (Python): https://github.com/SoCo/SoCo (core.py, services.py) [1][2]
- sonos-websocket (Python, local WebSocket client): https://sources.debian.org/src/sonos-websocket/0.1.3-2/sonos_websocket/websocket.py [5]
- node-sonos-http-api (Node, HTTP wrapper; listed but not fetched): https://github.com/Thyraz/node-sonos-http-api [16]
- Home Assistant Sonos integration: listed via HA forum threads [4]. Integration source not fetched.
- aiosonos: no source fetched in this pass.

## TV + soundbar combo modes

- Sonos has no Q-Symphony, WOW Orchestra, or Acoustic Center Sync equivalent. No source found for any such feature in Sonos documentation or in the fetched material. Treat as confirmed absence only within the sources checked.
- Samsung Q-Symphony requires a Samsung soundbar or Samsung wireless speaker that supports it. Samsung's own page says the only wireless speaker option is the Samsung Music Frame [17].
- LG WOW Orchestra requires both a compatible LG TV and a compatible LG soundbar [18].
- Sony Acoustic Center Sync requires a compatible Sony TV. Samsung and LG TVs cannot use it. Sony is discontinuing it in future products [18].
- Reviewers argue brand matching is the requirement. No source found saying any of these works with a non-matching soundbar brand [18].
- Effect on a Sonos bar: none found. A Sonos bar is not a Samsung, LG, or Sony soundbar, so these modes should not engage. No source found showing a TV-side combo mode altering a Sonos bar's output or EQ.

## HDMI-CEC / eARC behaviour

- TV volume via CEC: Sonos says products connected to the TV's HDMI-ARC port work with the TV remote with no setup, provided CEC is enabled on the TV [9][10]. Community reports say a second HDMI device can break the TV remote's volume control [search result]. Community answers mention Simplink on LG TVs. The app path "Settings > System > TV > CEC > Separate Volume Control" was reported by community only, not confirmed [search result].
- TV autoplay: no source found describing what Sonos "TV Autoplay" does beyond the setting's name. The Arc Ultra guide lists it under Home Theater [search result].
- IR repeat: optical connections need IR remotes; Apple TV, Samsung One, Samsung F Series, and LG Magic Remote need setup because they don't output IR by default [9]. No source found for an IR repeat or blaster function on Sonos bars.
- Phone view of TV input state: the TV source appears as the URI prefix `x-sonos-htastream:`, mapped to `TV` in SoCo [1]. `HTAudioIn` in `GetZoneInfo` gives the incoming audio format code, not the input port [1][2]. No source found for a documented `switch_to_tv` request payload.
- eARC: community reports say eARC is required for Dolby TrueHD and Dolby MAT. Apple TV, PS5 and some apps use MAT for Atmos. With TV passthrough on, MAT goes to the bar as-is and is labeled Dolby Atmos. With passthrough off, the TV converts to DD+ [14]. These are user reports; no Sonos official article was found.
- Commonly reported TV-side settings (user reports, not official): eARC Auto or On, Pass-through Auto, Digital Audio Out Auto [14]. Sonos app: eARC Mode Auto and Auto System Prioritization shown on Arc Ultra [14].
- Atmos on the phone path: no Atmos flag readable from local UPnP was found. Detection would need the decoded format in `HTAudioIn` plus the source URI. Not verified.
- Older TVs without eARC likely cannot pass Atmos over HDMI [14].

## Sources

[1] SoCo `soco/core.py` (raw, master) — https://raw.githubusercontent.com/SoCo/SoCo/refs/heads/master/soco/core.py (dialog_mode, night_mode, sub_gain, sub_enabled, surround_enabled, surround_volume_tv/music, audio_delay, bass/treble clamps, balance via LF/RF volume, HTAudioIn, SOURCES map, SOUNDBARS constants). Docstring-only: dialog/night/sub/surround properties list.
[2] SoCo `soco/services.py` (raw, master) — https://raw.githubusercontent.com/SoCo/SoCo/refs/heads/master/soco/services.py (SOAP template, headers, RenderingControl control_url `/MediaRenderer/RenderingControl/Control`).
[3] SoCo PR #646 "Add playbar/beam surround mode support" — https://github.com/SoCo/SoCo/pull/646 (SurroundMode ambient 0 / full 1; SurroundEnable; SurroundLevel and MusicSurroundLevel -15..15; AudioDelayLeftRear/RightRear distance buckets; tested on Beam + Play:1; not merged).
[4] Home Assistant community, "Sonos Sub Audio Level" — https://community.home-assistant.io/t/sonos-sub-audio-level/532241 (RenderingControl service XML dump; state vars; SubCrossover 50–110; SubGain -15..15; SubPolarity 0/180; Connect:Amp ZP120 FW 71.1-38080 dump).
[5] sonos-websocket `websocket.py` (Debian sources) — https://sources.debian.org/src/sonos-websocket/0.1.3-2/sonos_websocket/websocket.py (URI, X-Sonos-Api-Key header, subprotocol, verify_ssl=False, householdId via empty command, groups:1 and audioClip:1 namespaces).
[6] Sonos Control API documentation — https://docs.sonos.com/docs/control (groupVolume/playerVolume, setMute, playback namespace).
[7] Sonos support: Trueplay-compatible devices and Sonos products — https://support.sonos.com/article/trueplay-compatible-devices-and-sonos-products (search result snippet; not fetched in full).
[8] Sonos support: Tune your Sonos speakers with Trueplay — https://support.sonos.com/s/article/3251 (search result snippet: iOS primary, Android quick tuning on some models, same Wi-Fi requirement).
[9] Sonos support: TV remote requirements for Sonos home theater products — https://support.sonos.com/en-nz/article/tv-remote-requirements-for-sonos-home-theater-products (HDMI-ARC requirement, CEC enabled, IR/RF notes, optical IR-only, remotes needing setup).
[10] Sonos support: Control Sonos home theater with your TV remote — https://support.sonos.com/s/article/3402?language=de (search result snippet).
[11] Sonos support: Make dialogue easier to hear with Speech Enhancement — https://support.sonos.com/en-nz/article/make-dialogue-easier-to-hear-with-speech-enhancement (Low/Medium/High/Max, Medium default).
[12] Sonos newsroom: AI-powered speech enhancement — https://newsroom.sonos.com/254646-sonos-new-ai-powered-speech-enhancement-designed-with-and-for-people-with-hearing-loss (Max level details).
[13] Sonos Community: improved speech enhancement for Arc Ultra — https://en.community.sonos.com/product-updates/announcing-improved-speech-enhancement-for-sonos-arc-ultra-6929111 (May 2025 update, app and voice toggle).
[14] Sonos Community: understanding Dolby Atmos and Sonos Arc — https://en.community.sonos.com/home-theater-228993/understanding-dolby-atmos-and-sonos-arc-6843173 (eARC/MAT, passthrough, TV-side settings, Arc Ultra menu entries). User reports.
[15] Sonos Community: where is the LAN API documented — https://en.community.sonos.com/advanced-setups-229133/where-is-the-lan-api-documented-6930288 (client certificate claim, player websocketUrl on 1443). Search-result content, not fetched in full.
[16] node-sonos-http-api — https://github.com/Thyraz/node-sonos-http-api (listed only; not fetched).
[17] Samsung support: Improve your audio experience with Q-Symphony — https://www.samsung.com/us/support/answer/ANS00086542 (requires Samsung soundbar or wireless speaker; Music Frame only).
[18] Which?: brand matching TV and soundbar — https://www.which.co.uk/news/article/why-you-should-and-shouldnt-match-your-tv-and-soundbar-brand-aFarw8k9ici1 and What Hi-Fi?: Sony Acoustic Centre Sync discontinued — https://www.whathifi.com/tv-home-cinema/sony-is-killing-this-generally-dreadful-tv-and-soundbar-feature-now-samsung-and-lg-need-to-do-the-same (search result snippets for LG WOW and Sony ACS requirements).

## Open items for 0C

- Probe `GetEQ` for each EQType on a live Beam, Arc Ultra and Amp to confirm names (`SubEnable` vs `SubEnabled`), response field names, and value ranges.
- Confirm whether `AudioDelay` 0–5 is a level or ms, and whether it maps to the app's A/V Sync.
- Confirm Ultra `DialogLevel` value set (bool vs 5-level).
- Fetch the local WebSocket API key source and certificate requirement, and check whether any home theater namespace exists there.
- Verify TV autoplay and CEC volume path on a real TV; no official Sonos source found for either.
- Verify `SetRoomCalibrationStatus` argument names and whether any local Trueplay call changes tuning state.
