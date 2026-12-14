# Onkyo / Pioneer / Integra AVR (and networked soundbars) — network control research

Model years: 2020–2026 (sources cover 2009–2024). Researched: 2026-12-14. Author: research agent (Phase 0B).
Scope: sound tweaks 1–25 from docs/research/TWEAKS.md only.
Status column is UNVERIFIED for every row, per the Phase 0C pass.

## Summary

- Control surface is ISCP over TCP (eISCP), default port 60128. Plain ASCII commands wrapped in a 16-byte binary header. No authentication found in any source.
- Discovery is a UDP broadcast of `!xECNQSTN` to port 60128. The receiver answers with `!1ECN<model>/<port>/<area>`. Sources confirm this from the Onkyo spreadsheet (v1.34), not from a PAC-era firmware test.
- Reach for receiver-side sound tweaks is strong: listening mode, volume, mute, tone, sub and center levels, Audyssey, Dynamic Volume, Late Night, A/V sync, Lip Sync and dialog control all have documented commands.
- Gaps: no main-zone balance, no headphone output, no audio description, no placement EQ, no digital-output format, no digital delay, and no soundbar or TV combo sync command in any source. Bluetooth pairing is only referenced by name (NBT).
- Two encodings conflict. The 2009 spec uses 1 dB steps for sub and center levels. The 1.34 spreadsheet and the community yaml use 0.5 dB hex encoding for the same commands. Volume is also encoded both ways. A device-side test is required before the app trusts a range.
- No source documents any PAC-era (2021+) protocol change. The 2024 PAC firmware notes mention Google Cast 2.0, Dirac and streaming, not eISCP or CEC.
- Pioneer legacy (pre-2016) receivers use a different text protocol on port 23 or 8102. Source coverage for it is thin. Newer Pioneer receivers use eISCP.

## Tweak matrix

Frame notation: request and response are the ISCP payload only (`!1` + command + parameter + end character). The full wire frame is a 16-byte eISCP header followed by the payload. Exact bytes are in Protocol notes. `[EOF]` is 0x1A, `[CR]` is 0x0D, `[LF]` is 0x0A. Command names are from the sources; per-model availability differs and must be checked on the device.

| # | id | Reach | Mechanism | Example request → response | Values / range | Auth | Years / FW / region | Read-back | Side effects | Fallback if not reachable | Sources | Status |
|---|----|-------|-----------|----------------------------|----------------|------|---------------------|-----------|--------------|---------------------------|---------|--------|
| 1 | `sound_mode` | partial | LMD "Listening Mode" set by 2-hex code. Model-gated. | `!1LMD01[EOF][CR][LF]` (DIRECT) → `!1LMD01`. Query `!1LMDQSTN` → `!1LMD01` | 2009 spec: 00 STEREO, 01 DIRECT, 02 SURROUND, 03 FILM/GAME-RPG, 04 THX, 05 ACTION, 06 MUSICAL, 07 MONO MOVIE, 08 ORCHESTRA, 09 UNPLUGGED, 0A STUDIO-MIX, 0B TV LOGIC, 0C ALL CH STEREO, 0D THEATER-DIMENSIONAL, 0E ENHANCED 7/ENHANCE, 0F MONO. Community yaml adds 40 straight-decode, 41 dolby-ex, 80 PLII/PLIIx movie / dolby-atmos / dolby-surround, FF auto-surround, plus UP/DOWN/MOVIE/MUSIC/GAME/THX/AUTO/SURR/STEREO. Full list about 100 codes in yaml. | none | Codes in 2009 spec (v1.15) and 1.34 sheet (2016). Per-model columns differ. PAC-era code list not checked against a 2024 unit. | read+write (QSTN) | Changes DSP program. Mode codes that a model lacks are not documented. | unsupported | [1][2][3] | UNVERIFIED |
| 2 | `volume` | yes | MVL master volume. Absolute set, UP/DOWN, UP1/DOWN1 (1 dB), QSTN. | `!1MVL28` → `!1MVL28` (level hex 0x28). Query `!1MVLQSTN` → `!1MVL28` | Two encodings. 2009 spec: `00`–`64` hex = 0–100, 1-step. Community yaml: `0`–`200` hex = 0.0–100.0 in 0.5 dB steps. Hex 0x28 = 40, which is 40 (1-step) or 20.0 (0.5-step). Also `0`–`80` and `0`–`50` on some models. | none | 2009 spec for old units. yaml describes newer 0.5-step units. PAC-era encoding not confirmed. | read+write | None documented. Volume change may trigger display update. | unsupported | [1][2][3] | UNVERIFIED |
| 3 | `mute` | yes | AMT audio mute. Set on/off, TG toggle, QSTN. CMT adds per-channel mute in yaml. | `!1AMT01` (on) → `!1AMT01`. Query `!1AMTQSTN` → `!1AMT00` | `00` off, `01` on, `TG` toggle, `QSTN`. CMT per-channel: `aabbccddeeffgghhiijjkkllmm` with `00`/`01`/`TG`. | none | Present in 2009 spec, 1.34 sheet and yaml. | read+write | None documented. | unsupported | [1][2][3] | UNVERIFIED |
| 4 | `audio_output` | partial | HAO "HDMI Audio Out (Main)" and HAS "(Sub)". Controls whether receiver HDMI output carries audio. Does not select TV speaker or Bluetooth. | `!1HAO02` (auto) → `!1HAO02`. Query `!1HAOQSTN` → `!1HAO02` | `00` off, `01` on, `02` auto, `UP`, `QSTN` (yaml). Sheet 1.34 lists HAO and HAS with set/get and wrap-around. | none | HAO/HAS in 1.34 sheet (2016) and yaml. Not in 2009 spec. Semantics of "Auto" not documented. | read+write | Can route audio away from HDMI output. Effect on TV ARC path not documented. | unsupported | [2][3] | UNVERIFIED |
| 5 | `dialogue_enhance` | yes | SCD "Screen Centered Dialog / Dialog Enhancement" for dialog enhancement. DLC "Dialog Control" for level. | SCD: set Off, UP1–UP4, Wrap-Around, Center Spread Off/On. DLC: `!1DLC+3` (example level) → not confirmed. Full syntax for UP1–UP4 not extracted. | SCD: Off, UP1, UP2, UP3, UP4 (names only). DLC: `00` to `+6`. | none | 1.34 sheet (2016) lists SCD and DLC. Not in 2009 spec. | not confirmed (sheet lists set/get rows for DLC) | Changes center-channel processing. | unsupported | [2] | UNVERIFIED |
| 6 | `auto_volume` | yes (model-gated) | ADV Audyssey Dynamic Volume. LDM Loudness Management is a second candidate (Off/On). ITV IntelliVolume is also listed. | `!1ADV02` (medium) → `!1ADV02`. Query `!1ADVQSTN` → `!1ADV02` | ADV: `00` off, `01` light, `02` medium, `03` heavy, `UP`, `QSTN`. LDM: off/on. | none | ADV appears in 2009 spec with per-model columns. Many models marked No. | read+write | Changes level processing. | unsupported | [1][2][3] | UNVERIFIED |
| 7 | `drc_night` | yes | LTN Late Night. Codes map to Dolby Digital and TrueHD behaviour. | `!1LTN01` → `!1LTN01`. Query `!1LTNQSTN` → `!1LTN01` | `00` off, `01` low (Dolby Digital) / on (TrueHD), `02` high, `03` auto (TrueHD, some models), `UP`, `QSTN`. | none | LTN in 2009 spec, 1.34 sheet and yaml. Code `03` gated to some models. | read+write | None documented. | unsupported | [1][2][3] | UNVERIFIED |
| 8 | `eq_bands` | partial | CEQ Graphics Equalizer Operation Command exists in the 1.34 sheet. AEQ, MCM, EQS (in yaml, not expanded) are related. | Not extracted. | Band count, frequencies and gain range: no source found. | none | CEQ in 1.34 sheet (2016). Band layout not extracted. | not confirmed | Not documented. | unsupported | [2][3] | UNVERIFIED |
| 9 | `bass` | yes | TFR front tone, Bxx (bass) and Txx (treble). Also TFW, TFH, TCT, TSR, TSB, TSW (sub tone). | `!1TFRB+6T00` (bass +6, treble 0) → `!1TFRB+6T00`. Query `!1TFRQSTN` → `!1TFRB+6T00` | `-A` to `+A` (-10 to +10) in 2-step per spec. Sheet min -10 max +10 step 2. Hex codes `-A`, `00`, `+A`. BUP/BDOWN move 2 steps. | none | 2009 spec for TFR. 1.34 sheet lists TFR/TFW/TFH/TCT/TSR/TSB/TSW. Per-model columns. | read+write | Bass/treble are front-channel tone. Other channels unaffected. | unsupported | [1][2][3] | UNVERIFIED |
| 10 | `treble` | yes | TFR Txx (same command as bass). | `!1TFRB00T+6` (treble +6) → `!1TFRB00T+6`. Query `!1TFRQSTN` → `!1TFRB00T+6` | Same as 9. | none | Same as 9. | read+write | Same as 9. | unsupported | [1][2][3] | UNVERIFIED |
| 11 | `balance` | partial (zones 2/3 only) | Main-zone balance: no source found. ZBL (zone 2) and BL3 (zone 3) exist. | Zone 2 example not extracted. Main zone: no source found. | Zone 2: `-A` to `+A` (L+10 to R+10, 1-step). Main: no source found. | none | ZBL and BL3 in 2009 spec and 1.34 sheet. | Zone 2 query exists (per spec). Main: n/a. | Zone 2 only. | unsupported | [1][2] | UNVERIFIED |
| 12 | `virtual_surround` | partial | LMD values that name virtualisation: THEATER-DIMENSIONAL (0D), ENHANCED 7/ENHANCE (0E). Sheet 1.34 lists DOLBY VIRTUAL. Virtual:X / DTS Virtual:X: no source found. | Using LMD examples above. | Via LMD code list. | none | 1.34 sheet and 2009 spec. | read+write via LMD QSTN | Changes DSP program. | unsupported | [1][2] | UNVERIFIED |
| 13 | `atmos` | partial | No explicit Atmos on/off command found. Dolby Atmos is selected through LMD 80 (dolby-atmos) per yaml. Sheet 1.34 notes a firmware update enables Dolby Atmos on some units. | Via LMD `!1LMD80` (value per yaml; not tested). | LMD 80 per yaml. No passthrough setting code found. | none | Atmos mentioned in 1.34 sheet. Firmware-gated. | read via LMD QSTN | Changes DSP program. | unsupported | [2][3] | UNVERIFIED |
| 14 | `digital_out_format` | no | No command for PCM / Bitstream / Passthrough found. HAO is HDMI audio out on/off/auto, not format. | No source found. | No source found. | none | No source found. | n/a | n/a | unsupported | [2][3] | UNVERIFIED |
| 15 | `earc_mode` | partial | ARC "Audio Return Channel" set Off / Wrap-Around / Auto / QSTN. CEC on/off is separate. eARC mode has no separate command found. | ARC query exists. Value codes not extracted. No eARC code found. | ARC: Off, Wrap-Around, Auto (names only). eARC: no source found. | none | ARC in 1.34 sheet. eARC firmware on TX-RZ830 and DRX-5.2 announced Oct 2018 [5]. | read+write (ARC QSTN) | Changes HDMI return path. Manual says ARC can be set only when HDMI Control (RIHD) is On [7]. | unsupported | [2][5][7] | UNVERIFIED |
| 16 | `av_sync` | yes | AVS A/V Sync. Lip Sync (LPS) is a second command: Off, On, Wrap-Around, QSTN. | `!1AVS+100` (+100 ms) → `!1AVS+100`. Query `!1AVSQSTN` → `!1AVS+100`. | `snnn`: sign plus 3 digits, in ms. Step depends on model. UP and DOWN move one step. | none | AVS in 1.34 sheet and yaml. LPS in 1.34 sheet. Not in 2009 spec. | read+write | None documented. | unsupported | [2][3] | UNVERIFIED |
| 17 | `digital_out_delay` | no | No delay command found. LPS "Lip Sync / Auto Delay" and "Auto Phase Control Current Delay (0–16 ms)" appear in 1.34 sheet. Output delay setting not found. | No source found. | Auto Phase Control delay 0–16 ms: read-only label in sheet. Setting: no source found. | none | 1.34 sheet. | n/a | n/a | unsupported | [2] | UNVERIFIED |
| 18 | `room_calibration` | partial | Start calibration: no source found. State: ADY toggles Audyssey 2EQ/MultEQ on/off. MCACC MEMORY 1–6 select stored calibration. MFB reports Fullband MCACC status. | `!1ADY01` → `!1ADY01`. Query `!1ADYQSTN` → `!1ADY01`. | ADY: `00` off, `01` on, `UP`, `QSTN`. MCACC MEMORY 1–6 names only. | none | ADY in 2009 spec and yaml. MCACC in 1.34 sheet. | read+write (ADY, MCACC state via MFB) | Turning ADY off changes all DSP correction. | unsupported | [1][2][3] | UNVERIFIED |
| 19 | `adaptive_sound` | partial | ADQ Audyssey Dynamic EQ. MOT Music Optimizer. No "AI Sound Pro" equivalent found. | `!1ADQ01` → `!1ADQ01`. Query `!1ADQQSTN` → `!1ADQ01` | ADQ: `00` off, `01` on, `UP`, `QSTN`. MOT: `00` off, `01` on, `UP`, `QSTN`. | none | ADQ in 2009 spec and yaml. MOT in 2009 spec, 1.34 sheet and yaml. | read+write | Changes level processing. | unsupported | [1][2][3] | UNVERIFIED |
| 20 | `bt_audio_device` | partial | NBT "Bluetooth (Internal) Operation Command" exists in 1.34 sheet. Strings include PAIRING and CLEAR PAIRING INFORMATION. Connect/disconnect syntax not extracted. Input switching to Bluetooth is SLI. | No verified example. | Model-gated. | none | Bluetooth models only. 1.34 sheet. | not confirmed | CLEAR PAIRING INFORMATION clears all pairings. | unsupported | [2] | UNVERIFIED |
| 21 | `bt_dual_audio` | no | No multi-output or simultaneous TV-speaker and Bluetooth command found. | No source found. | No source found. | none | No source found. | n/a | n/a | unsupported | [2][3] | UNVERIFIED |
| 22 | `headphone_volume` | no | No headphone command found in 2009 spec, 1.34 sheet or yaml. | No source found. | No source found. | none | No source found. | n/a | n/a | unsupported | [1][2][3] | UNVERIFIED |
| 23 | `audio_description` | no | No audio description command found. | No source found. | No source found. | none | No source found. | n/a | n/a | unsupported | [1][2][3] | UNVERIFIED |
| 24 | `placement_eq` | no | No placement, wall or stand compensation command found. SPL is speaker layout, not placement. Auto Phase Control is listed in the sheet but is not placement EQ. | No source found. | No source found. | none | No source found. | n/a | n/a | unsupported | [1][2] | UNVERIFIED |
| 25 | `channel_levels` | yes | SWL subwoofer temporary level. CTL center temporary level. Other channels: temporary channel level per sheet. LFE mute level per sheet. | `!1SWL-1E` (sub -15.0 dB) → `!1SWL-1E`. Query `!1SWLQSTN` → `!1SWL-1E`. CTL: `!1CTL-18` (-12.0 dB) → `!1CTL-18`. | Sheet 1.34 (0.5 dB hex): Subwoofer `-1E` (-15.0 dB) to `00` (0.0) to `+18` (+12.0). Other channels `-18` (-12.0 dB) to `+18` (+12.0). 2009 spec: SWL `-F` to `+C` (-15 to +12, 1 dB); CTL `-C` to `+C`. LFE mute `00` (0 dB) to `01` (-1 dB) and up. | none | 2009 spec for old 1 dB encoding. 1.34 sheet and yaml for 0.5 dB. Model-gated. | read+write (QSTN) | "Temporary" level: whether it persists over power cycle is not documented. | unsupported | [1][2][3] | UNVERIFIED |

## TV + soundbar combo modes

- No Onkyo, Pioneer or Integra equivalent to Q-Symphony, WOW Orchestra or Acoustic Center Sync was found in any source. Searches returned only the competitor products.
- Samsung Q-Symphony plays TV speakers and soundbar together, and uses the TV's center channel content for surround. Requires a compatible Samsung TV and soundbar [8].
- LG WOW Orchestra combines the speakers of a compatible LG soundbar and LG TV. Up to 7.1.4 channels with Dolby Atmos [8].
- Sony Acoustic Center Sync uses an S-CENTER jack to feed the TV in as the soundbar's center channel. Sony is discontinuing it [8].
- Onkyo SBT-A500 is a three-piece soundbar with a receiver unit and wireless subwoofer. Connects to the TV by one HDMI cable with ARC. Marketed with the Onkyo Controller app over Wi-Fi [9]. No eISCP control or TV-sync command for the SBT-A500 was found. Model's network control: no source found.
- Pioneer FS-EB70 soundbar received a DTS Play-Fi update [10]. No TV-sync or eISCP command found.
- Interop: none of the above are controllable through eISCP in any source. A combo-mode feature in the app needs its own vendor protocol. Not researched in this pass.

## HDMI-CEC / eARC behaviour

- CEC switch: `CEC` (HDMI CEC) on/off. Set `00` off, `01` on, `UP` wrap, `QSTN`. Example `!1CECQSTN` → `!1CEC01` (response shape assumed from the command pattern, not tested) [2][3].
- CCM "HDMI CEC Control Monitor": set to main (`01`) or zone 2 (`02`), with wrap-around and query [2][3] (yaml lists `01` main, `02` zone 2, `10` sub).
- CTV "TV Operation Command (via RIHD)": the receiver sends TV control to the TV. Parameters include CHUP, CHDN, VLUP, VLDN, MUTE, INPUT, PREV [2]. This is the phone-to-receiver-to-TV path. It is not a TV-driven volume read.
- Manual terminology: "HDMI Control (RIHD)" is the CEC master switch. "TV Control" lets a CEC-compatible TV control the receiver. Set Off if the TV is incompatible [7].
- ARC requires HDMI Control (RIHD) On. Manual says so [7]. ARC command values: Off, Wrap-Around, Auto, QSTN [2].
- eARC: firmware on TX-RZ830 and DRX-5.2 added eARC in Oct 2018 (HD audio and multichannel PCM from eARC TVs) [5]. No eARC-specific command found in any source.
- TV-driven volume (TV remote volume routed to receiver via CEC system audio): no source found for the command or setting. Whether MVL changes when the TV is driven is not documented.
- What the phone can read: MVL QSTN (volume), AMT QSTN (mute), CEC QSTN, CCM QSTN, ARC QSTN, HAO QSTN, LMD QSTN. None of these tell the phone whether the TV or the receiver is the volume master.

## Protocol notes

Transport and framing
- TCP, default destination port 60128. Receiver port can be set to 49152–65535 in the setup menu, then power-cycle [1][2].
- eISCP header is 16 bytes, all integers big-endian [1][2]:
  - bytes 0–3: ASCII `ISCP` (0x49 0x53 0x43 0x50)
  - bytes 4–7: header size, `0x00000010`
  - bytes 8–11: data size (length of the payload that follows)
  - byte 12: version, `0x01`
  - bytes 13–15: reserved, `0x000000`
- Payload is the ISCP message: start `!` (0x21), unit type `1` (receiver), 3-character command, parameter, then end character. End character is `[EOF]` (0x1A), or `[EOF][CR]`, or `[EOF][CR][LF]`, depending on model [1].
- Verified byte example. Request `!1MVL28` with end `[EOF][CR][LF]` gives a 26-byte frame:
  `49 53 43 50 00 00 00 10 00 00 00 0a 01 00 00 00 21 31 4d 56 4c 32 38 1a 0d 0a`
  (header 16 bytes, data size 0x0a = 10, payload 10 bytes). Computed locally from the layout above.
- Query example `!1MVLQSTN` with `[EOF][CR][LF]`: data size 0x0c. Frame is 28 bytes.
- Power on example `!1PWR01` with `[EOF][CR][LF]`: 26 bytes.
- Receiver answers a command with a status message within 50 ms. Intervals between received messages must be more than 50 ms [1].
- Unsolicited status: receiver sends an event notice when state changes, on the same socket [1]. Client must hold one continuous connection to get these [1].
- Connection limit: 2009 spec says one client connection [1]. 1.34 sheet says up to five [2]. Test on device.

Discovery
- UDP broadcast on port 60128 with ASCII payload `!xECNQSTN` [2]. No eISCP header is shown with the UDP payload in fetched text; whether it is required is not verified.
- Response is ASCII `!1ECN<model>/<port>/<area>`. Example from sheet: `!1ECNTX-NR609/60128/DX` [2].
  - `1` = device category (AV or stereo receiver).
  - `<model>` = variable length model name.
  - `<port>` = 5-character port (sheet shows 60128).
  - `<area>` = 2 characters: `DX` North American, `XX` European or Asian, `JJ` Japanese [2].
- Sheet 1.34 says "Auto Detect Protocol (Ether)" applies to AVRs after 2011 [2].
- AMX beacon in the same sheet: `AMXB<-SDKClass=Receiver><-Make=ONKYO><-Model=TX-NR***><-Revision=1.0.0><-UUID=<MAC>><-Port=60128>`, transmitted every 30–60 s at random intervals. The UDP port for the AMX beacon is not in the fetched text [2].
- Home Assistant can auto-discover the receiver. Network Standby must be enabled for the integration to work [6].
- Community library autodiscovery broadcasts on every interface and repeats every second [4].

Firmware and model differences
- 2009 spec (v1.15) is the oldest document. It has no CEC, HAO, CTV, LPS or AVS commands. Command set is fixed per model [1].
- Sheet 1.34 (15 Jan 2016) adds CEC, CCM, CTV, HAO, HAS, ARC, AVS, LPS, SCD, DLC, LDM, ITV, NBT and the AMX beacon [2].
- Community yaml adds the 0.5 dB encodings for MVL and temporary levels and the expanded LMD code list [3].
- PAC-era (2021+): Premium Audio Company is the parent of Onkyo, Integra, Elite and Pioneer [15]. Home Assistant lists Onkyo and Integra network receivers from 2011 onward and Pioneer from 2016 [6].
- 2024 PAC firmware covers TX-RZ50, TX-RZ70, TX-NR7100, TX-NR6100, TX-NR6050, TX-NR5100, TX-8470, DRX-8.4, DRX-5.4, DRX-3.4, DTM-7.4, DRX-2.4, VSX-LX805/505/305/105, VSA-LX805, VSX-935. Changes: Dirac Live Bass Control, Amazon Music HD, TIDAL MAX, Google Cast 2.0 setup, source-based tone mapping (HDMI 2.1a) [14][15]. No eISCP or CEC change is reported [14][15].
- No source found for any eISCP or CEC protocol change in PAC-era firmware. Test each model.
- Home Assistant's Onkyo integration is pinned to aioonkyo 0.4.0 (manifest) [11]. Its discovery and framing code was not read.

Pioneer legacy
- Home Assistant lists default port 23, and reports port 8102 for some VSX models (VSX-824, VSX-528, VSX-1021) [12]. Pioneer integration is marked legacy [12].
- Newer Pioneer receivers: Onkyo platform. Home Assistant says "the more recent Pioneer models work with" the Onkyo integration [12].
- One forum report says VSX-1131 uses eISCP on port 60128 [13].
- Volume: VU and VD reported on VSX-1022-K [13]. Source is a forum snippet, not a spec.
- User-listed Pioneer commands `?V` and `MF?`: no source found.
- Pioneer telnet text commands are not verified against a current document.

Failure modes and quirks
- Serial-to-TCP bridges do not work with the Onkyo integration. Only eISCP over Ethernet works [6].
- Zone 2 entities can disappear after power-off [6].
- Some receivers (TX-RZ30) allow only one eISCP connection per host [6].
- Port 60128 conflicts: other clients connected to the same port can disconnect the app [6].

Reference implementations
- miracle2k/onkyo-eiscp (Python): commands in eiscp-commands.yaml, discovery via `eISCP.discover(timeout=5)` [3][4].
- Home Assistant onkyo integration (aioonkyo 0.4.0) [6][11].
- The 1.34 spreadsheet and 2009 spec are the authoritative command sources. Other libraries are derived from them [1][2].

Not researched in this pass
- IR fallback (keyseq) for any row: unsupported in all rows. Not verified.
- Auth on PAC-era units: none found in any source.
- Model-by-model command availability tables: not extracted from the spreadsheet.

## Sources

[1] Onkyo, "Integra Serial Communication Protocol for AV Receiver", Technical Documentation v1.15 (31 Aug 2009). Mirror PDF: https://community.symcon.de/uploads/short-url/7mxbIQ7qRIghfbEQrvcrEkU57ad.pdf (eISCP header layout, port 60128, end character, MVL/AMT/LMD/TFR/SWL/CTL/LTN/RAS/ADY/ADQ/ADV/DVL/MOT tables; fetched and extracted locally)
[2] Onkyo ISCP command spreadsheet, "ISCP_AVR_134.xlsx", version 1.34 (15 Jan 2016). https://michael.elsdoerfer.name/onkyo/ISCP_AVR_134.xlsx (discovery `!xECNQSTN` and response format, AMX beacon, CEC/CCM/CTV, HAO/HAS, ARC, AVS, LPS, SCD, DLC, LDM, ITV, NBT, MCACC, temporary channel levels, control XML ranges; fetched and parsed locally)
[3] miracle2k/onkyo-eiscp, `eiscp-commands.yaml`. https://raw.githubusercontent.com/miracle2k/onkyo-eiscp/master/eiscp-commands.yaml (MVL 0.5 dB encoding, AMT, CMT, LMD codes, TFR/TFW/TFH, SWL, CTL, DIM, LTN, ADY, ADQ, ADV, AVS, MOT, HAO, CEC; read to roughly 100,000 characters)
[4] miracle2k/onkyo-eiscp repository README. https://github.com/miracle2k/onkyo-eiscp (default port 60128, autodiscovery broadcasts on every interface, repeats every second)
[5] areadvd.de, "Firmware-Update mit eARC für AV-Receiver von Onkyo/Integra", 11 Oct 2018. https://www.areadvd.de/news/firmware-update-mit-earc-fuer-av-receiver-von-onkyo-integra/ (eARC firmware on TX-RZ830 and DRX-5.2; HD audio and multichannel PCM)
[6] Home Assistant, Onkyo integration documentation. https://www.home-assistant.io/integrations/onkyo (Network Standby requirement, years 2011/2016, serial bridges unsupported, one connection per host on TX-RZ30, port 60128 in troubleshooting, zone 2 entity issue)
[7] Onkyo manual, "Advanced Setup", HDMI Control (RIHD), TV Control, Audio Return Channel. Search-result excerpt only, not fetched: https://www.manualslib.com/manual/115409/Onkyo-29400021.html?page=102
[8] Combo-mode references. Samsung Q-Symphony: https://www.makeuseof.com/what-is-samsung-q-symphony-how-does-it-work/ and https://www.samsung.com/hk_en/support/tv-audio-video/how-to-enjoy-q-symphony-on-your-samsung-tv/ . LG WOW Orchestra and Sony Acoustic Center Sync: https://cinemaconfig.com/reference/tv-as-center-channel . Sony discontinuation and performance: https://www.whathifi.com/tv-home-cinema/sony-is-killing-this-generally-dreadful-tv-and-soundbar-feature-now-samsung-and-lg-need-to-do-the-same . Search-result excerpts, not fetched in full.
[9] Onkyo SBT-A500 soundbar. Digital Trends CES 2017 article: https://www.digitaltrends.com/home-theater/onkyo-sbt-a500-network-surround-soundbar-ces-2017/ . Instruction manual copy: https://manualmachine.com/onkyo/sbta500/1217761-instruction-manual . Search-result excerpts, not fetched.
[10] Sound & Vision, "Onkyo and Pioneer Announce DTS Play-Fi Updates" (Pioneer FS-EB70, Onkyo SBT-A500). https://www.soundandvision.com/content/onkyo-and-pioneer-announce-dts-play-fi-updates . Search-result excerpt, not fetched.
[11] Home Assistant core, Onkyo integration manifest (`aioonkyo==0.4.0`). https://raw.githubusercontent.com/home-assistant/core/dev/homeassistant/components/onkyo/manifest.json (fetched). The aioonkyo repository itself could not be fetched.
[12] Home Assistant, Pioneer (legacy) integration documentation. https://www.home-assistant.io/integrations/pioneer/ (default port 23, port 8102 on VSX-824/528/1021, legacy status)
[13] Home Assistant community, "Cannot connect/configure Pioneer VSX 1022-K". https://community.home-assistant.io/t/cannot-connect-configure-pioneer-vsx-1022-k/175153/9 . Search-result excerpt, forum-level evidence only. VSX-1131 eISCP and port 60128 claim is from a forum excerpt, not verified.
[14] ecoustics, "Onkyo, Integra, Pioneer AVR firmware 2024", updated 13 Dec 2024. https://www.ecoustics.com/news/onkyo-integra-pioneer-avr-firmware-2024/ (fetched; model list, Dirac, Amazon Music HD, TIDAL MAX, Google Cast 2.0)
[15] CE Pro (Nov 2024), "Firmware updates add higher-quality streaming options to select Onkyo, Integra, Elite, Pioneer receivers". https://www.cepro.com/audio-video/amplifiers-receivers/firmware-updates-add-higher-quality-streaming-options-to-select-onkyo-integra-elite-pioneer-receivers (fetched; parent company Premium Audio Company; no protocol change mentioned)
