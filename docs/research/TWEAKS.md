# TV Sound Studio + Picture Lab — the 50 tweaks

Canonical list for Phase 0 research. `id` is the stable key used in every research table
and in `app/src/main/assets/capabilities.json`. Never renumber; append only.

## Sound (1–25)

| # | id | Tweak | Notes for researchers |
|---|----|-------|-----------------------|
| 1 | `sound_mode` | Sound mode / preset | Standard, Movie, Music, Clear Voice, Amplify, Adaptive, etc. |
| 2 | `volume` | Master volume | Absolute set + step; range and step as TV reports |
| 3 | `mute` | Mute | Set + read state |
| 4 | `audio_output` | Output target | TV speaker / HDMI ARC / eARC / optical / Bluetooth / receiver |
| 5 | `dialogue_enhance` | Dialogue enhancement | Clear Voice, Voice Amplifier, AI Voice, Dialogue Enhancer |
| 6 | `auto_volume` | Auto volume leveling | Auto Volume, Volume Leveler, AVL |
| 7 | `drc_night` | Dynamic range compression / night mode | DRC, Night Mode, Dolby DRC Line/RF |
| 8 | `eq_bands` | Multi-band equalizer | Band count, frequencies, gain range |
| 9 | `bass` | Bass | |
| 10 | `treble` | Treble | |
| 11 | `balance` | Balance L/R | |
| 12 | `virtual_surround` | Virtual surround | Virtual:X, DTS Virtual:X, Dolby virtualizer, Surround |
| 13 | `atmos` | Dolby Atmos on/off | Including Atmos passthrough setting |
| 14 | `digital_out_format` | Digital output format | PCM / Bitstream / Auto / Passthrough / Dolby Digital |
| 15 | `earc_mode` | eARC mode | eARC on/off/auto |
| 16 | `av_sync` | AV sync / lip-sync offset | Range in ms or steps |
| 17 | `digital_out_delay` | Digital (SPDIF/ARC) output delay | |
| 18 | `room_calibration` | Room calibration | SpaceFit, AI Room Calibration, Sound Optimization |
| 19 | `adaptive_sound` | Adaptive / AI sound | AI Sound Pro, Adaptive Sound+, Sound Optimizer |
| 20 | `bt_audio_device` | Bluetooth audio device select | List paired, connect/disconnect |
| 21 | `bt_dual_audio` | Bluetooth + TV speaker simultaneous | Multi Output Audio, Sound Share |
| 22 | `headphone_volume` | Headphone / secondary output volume | |
| 23 | `audio_description` | Audio description track | Accessibility AD on/off, AD volume |
| 24 | `placement_eq` | Placement EQ | Wall mount / stand compensation |
| 25 | `channel_levels` | Subwoofer / channel levels | Sub level, center, rear, height |

## Picture (26–50)

| # | id | Tweak | Notes for researchers |
|---|----|-------|-----------------------|
| 26 | `picture_mode` | Picture mode | Standard, Movie, Vivid, Cinema, Expert, Calibrated, etc. |
| 27 | `backlight` | Backlight / OLED light / brightness of panel | |
| 28 | `contrast` | Contrast | |
| 29 | `brightness` | Brightness (black level) | |
| 30 | `sharpness` | Sharpness | |
| 31 | `color` | Color saturation | |
| 32 | `tint` | Tint / hue (G/R) | |
| 33 | `color_temp` | Color temperature preset | Cool/Standard/Warm1/Warm2 or numeric |
| 34 | `white_balance` | White balance 2-point / 20-point | Gain/offset per channel |
| 35 | `gamma` | Gamma / ST.2084 tone | |
| 36 | `local_dimming` | Local dimming | Off/Low/Med/High |
| 37 | `motion_smoothing` | Motion smoothing / judder / blur | TruMotion, Auto Motion Plus, Motionflow, Effect |
| 38 | `noise_reduction` | Noise reduction | Including MPEG/block NR |
| 39 | `dynamic_tone_mapping` | Dynamic tone mapping (HDR) | |
| 40 | `dynamic_contrast` | Dynamic contrast / contrast enhancer | |
| 41 | `hdmi_black_level` | HDMI black level / RGB range | Limited / Full / Auto |
| 42 | `color_gamut` | Color gamut / color space | Auto / Native / custom |
| 43 | `aspect_ratio` | Aspect ratio / Just Scan / overscan | |
| 44 | `game_mode` | Game mode / ALLM | |
| 45 | `vrr` | VRR / FreeSync / G-Sync | |
| 46 | `filmmaker_mode` | Filmmaker mode | |
| 47 | `eye_comfort` | Eye comfort / energy saving | Blue light, Eco, Power saving |
| 48 | `ambient_sensor` | Ambient light sensor / adaptive brightness | |
| 49 | `dolby_vision_mode` | Dolby Vision IQ / DV picture mode | |
| 50 | `picture_reset` | Picture reset / apply to all inputs | |
