#!/usr/bin/env python3
"""
Generates tvstudio/app/src/main/assets/capabilities.json: platform x model-year x tweak.

Every binding here must match an op the app's driver for that transport parses
(see tvstudio/app/src/main/java/com/funproject/tvstudio/drivers/*). Statuses:

  VERIFIED   official/vendor documentation and an independent implementation agree
  LIKELY     one maintained open-source implementation uses it; not contradicted
  DISPUTED   sources conflict, or the value set is model-dependent and unconfirmed
  UNVERIFIED a single report/forum post or an inference

DISPUTED and UNVERIFIED ship only behind the app's "Experimental controls" switch.
Research behind each row lives in docs/research/<platform>.md; no row here has been
checked on hardware.

Run:  python3 tools/capabilities/build.py
"""
import json
import os
import sys
from datetime import date

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "tvstudio", "app", "src", "main", "assets", "capabilities.json")

# --------------------------------------------------------------------------- tweaks

TWEAKS = [
    (1, "sound_mode", "sound", "Sound mode", "Preset: standard, movie, music, voice…"),
    (2, "volume", "sound", "Volume", ""),
    (3, "mute", "sound", "Mute", ""),
    (4, "audio_output", "sound", "Sound output", "TV speakers, ARC/eARC, optical, Bluetooth"),
    (5, "dialogue_enhance", "sound", "Dialogue enhancement", "Clear Voice, Voice Amplifier, Dialog Enhancer"),
    (6, "auto_volume", "sound", "Auto volume", "Levels loud ads and quiet scenes"),
    (7, "drc_night", "sound", "Night mode / DRC", "Compresses dynamic range for late viewing"),
    (8, "eq_bands", "sound", "Equalizer", ""),
    (9, "bass", "sound", "Bass", ""),
    (10, "treble", "sound", "Treble", ""),
    (11, "balance", "sound", "Balance", "Left / right"),
    (12, "virtual_surround", "sound", "Virtual surround", "Virtual:X, DTS Virtual:X, surround upmix"),
    (13, "atmos", "sound", "Dolby Atmos", ""),
    (14, "digital_out_format", "sound", "Digital audio format", "PCM, bitstream, auto, passthrough"),
    (15, "earc_mode", "sound", "eARC", ""),
    (16, "av_sync", "sound", "AV sync", "Lip-sync delay"),
    (17, "digital_out_delay", "sound", "Digital output delay", "SPDIF/ARC delay"),
    (18, "room_calibration", "sound", "Room calibration", "SpaceFit, Audyssey, Trueplay"),
    (19, "adaptive_sound", "sound", "Adaptive sound", "AI sound, Clear Audio+, enhancer"),
    (20, "bt_audio_device", "sound", "Bluetooth audio device", ""),
    (21, "bt_dual_audio", "sound", "Bluetooth + speakers", "Play on both at once"),
    (22, "headphone_volume", "sound", "Headphone volume", ""),
    (23, "audio_description", "sound", "Audio description", "Narration track for accessibility"),
    (24, "placement_eq", "sound", "Placement EQ", "Wall mount vs stand"),
    (25, "channel_levels", "sound", "Subwoofer level", "Sub / channel trims"),
    (26, "picture_mode", "picture", "Picture mode", ""),
    (27, "backlight", "picture", "Backlight", "Panel light output (OLED light on OLEDs)"),
    (28, "contrast", "picture", "Contrast", ""),
    (29, "brightness", "picture", "Brightness", "Black level"),
    (30, "sharpness", "picture", "Sharpness", ""),
    (31, "color", "picture", "Color", "Saturation"),
    (32, "tint", "picture", "Tint", "Green / red"),
    (33, "color_temp", "picture", "Color temperature", ""),
    (34, "white_balance", "picture", "White balance", "2/20-point gain and offset"),
    (35, "gamma", "picture", "Gamma", ""),
    (36, "local_dimming", "picture", "Local dimming", ""),
    (37, "motion_smoothing", "picture", "Motion smoothing", "TruMotion, Auto Motion Plus, Motionflow"),
    (38, "noise_reduction", "picture", "Noise reduction", ""),
    (39, "dynamic_tone_mapping", "picture", "Dynamic tone mapping", "HDR"),
    (40, "dynamic_contrast", "picture", "Dynamic contrast", ""),
    (41, "hdmi_black_level", "picture", "HDMI black level", "Limited / full RGB range"),
    (42, "color_gamut", "picture", "Color gamut", ""),
    (43, "aspect_ratio", "picture", "Aspect ratio", "Just Scan / overscan"),
    (44, "game_mode", "picture", "Game mode", "Low-latency picture"),
    (45, "vrr", "picture", "VRR", "FreeSync / G-Sync / HDMI VRR"),
    (46, "filmmaker_mode", "picture", "Filmmaker Mode", ""),
    (47, "eye_comfort", "picture", "Energy saving", "Eco, power saving, eye comfort"),
    (48, "ambient_sensor", "picture", "Ambient light sensor", ""),
    (49, "dolby_vision_mode", "picture", "Dolby Vision mode", ""),
    (50, "picture_reset", "picture", "Picture reset", ""),
]
TWEAK_IDS = {t[1] for t in TWEAKS}
SOUND_IDS = {t[1] for t in TWEAKS if t[2] == "sound"}

# --------------------------------------------------------------------------- helpers


def rng(lo, hi, step=1, unit=None):
    d = {"type": "range", "min": lo, "max": hi, "step": step}
    if unit:
        d["unit"] = unit
    return d


def enum(*opts):
    """enum(("value","Label"), ...) or enum() for a device-reported list."""
    return {"type": "enum", "options": [{"value": v, "label": l} for v, l in opts]}


def toggle(on=None, off=None):
    d = {"type": "toggle"}
    if on is not None:
        d["on"] = on
        d["off"] = off
    return d


def action(send="true"):
    return {"type": "action", "on": send}


def keys(*k, note=None):
    d = {"type": "keyseq", "keys": list(k)}
    if note:
        d["note"] = note
    return d


def deeplink(uri, note=None):
    d = {"type": "deeplink", "uri": uri}
    if note:
        d["note"] = note
    return d


def var(mech, binding, value, status, *, reach="yes", years=(2016, 2026), auth="none", read=False,
        side=None, fallback=None, sources=(), conflict=None):
    v = {
        "reach": reach,
        "years": list(years),
        "mechanism": mech,
        "binding": binding,
        "value": value,
        "auth": auth,
        "readBack": read,
        "status": status,
    }
    if side:
        v["sideEffects"] = side
    if fallback:
        v["fallback"] = fallback
    if sources:
        v["sources"] = list(sources)
    if conflict:
        v["conflict"] = conflict
    return v


def menu(fallback, note=None, years=(2016, 2026)):
    """No network control: only a remote-key or deep-link route to the TV's own menu."""
    fb = dict(fallback)
    if note and "note" not in fb:
        fb["note"] = note
    return {"reach": "no", "years": list(years), "mechanism": "menu only", "binding": None, "value": None,
            "auth": "none", "readBack": False, "status": "VERIFIED", "fallback": fb}


def b(op, driver=None, **kw):
    d = {"op": op}
    if driver:
        d["driver"] = driver
    for k, v in kw.items():
        d[k] = v if isinstance(v, str) else json.dumps(v) if isinstance(v, (dict, list)) else str(v).lower() if isinstance(v, bool) else str(v)
    return d


# --------------------------------------------------------------------------- TVs

def samsung_tizen():
    r = ["docs/research/tv-samsung-tizen.md"]
    st = lambda cap, cmd, attr, supported=None, arg="string": b("st", "smartthings", capability=cap, command=cmd, attribute=attr, argType=arg, **({"supported": supported} if supported else {}))
    t = {
        "volume": [var("UPnP RenderingControl SetVolume on 9197", b("volume", "samsung_tizen"), rng(0, 100), "LIKELY", read=True, sources=r)],
        "mute": [var("UPnP RenderingControl SetMute on 9197", b("mute", "samsung_tizen"), toggle(), "LIKELY", read=True, sources=r)],
        "sound_mode": [var("SmartThings custom.soundmode setSoundMode", st("custom.soundmode", "setSoundMode", "soundMode", "supportedSoundModes"), enum(), "VERIFIED",
                           years=(2017, 2026), auth="SmartThings token", read=True, sources=r + ["SmartThings capability custom.soundmode", "home-assistant samsungtv_smart"])],
        "picture_mode": [var("SmartThings custom.picturemode setPictureMode", st("custom.picturemode", "setPictureMode", "pictureMode", "supportedPictureModes"), enum(), "VERIFIED",
                             years=(2017, 2026), auth="SmartThings token", read=True, fallback=keys("PICTURE_MODE"), sources=r + ["SmartThings capability custom.picturemode", "home-assistant samsungtv_smart"])],
        "filmmaker_mode": [var("SmartThings setPictureMode \"FILMMAKER MODE\"", st("custom.picturemode", "setPictureMode", "pictureMode"), action("FILMMAKER MODE"), "DISPUTED",
                               years=(2020, 2026), auth="SmartThings token", conflict="Mode string differs by model; 2025 sets use samsungvd.pictureMode modeFilmmakerMode",
                               fallback=keys("PICTURE_MODE"), sources=r)],
        "aspect_ratio": [menu(keys("ASPECT", note="Cycles Picture Size with the remote key"))],
    }
    return t


def lg_webos():
    r = ["docs/research/tv-lg-webos.md", "bscpylgtv", "aiowebostv"]
    snd = deeplink("lgapp:com.palm.app.settings?target=sound", "Opens Settings › Sound on the TV")
    pic = deeplink("lgapp:com.palm.app.settings?target=picture", "Opens Settings › Picture on the TV")
    s = lambda key, cat="picture", wire="string", current=False: b("setting", "lg_webos", category=cat, key=key, wire=wire, **({"currentApp": "true"} if current else {}))
    picture_modes = enum(("standard", "Standard"), ("vivid", "Vivid"), ("eco", "Eco"), ("cinema", "Cinema"), ("sports", "Sports"),
                         ("game", "Game"), ("filmMaker", "Filmmaker"), ("expert1", "Expert (bright)"), ("expert2", "Expert (dark)"), ("photo", "Photo"))
    lvl = enum(("off", "Off"), ("low", "Low"), ("medium", "Medium"), ("high", "High"))
    side = "Applies to the current input and picture mode only."
    t = {
        "volume": [var("SSAP audio/setVolume", b("volume", "lg_webos"), rng(0, 100), "LIKELY", auth="client-key", read=True, sources=r)],
        "mute": [var("SSAP audio/setMute", b("mute", "lg_webos"), toggle(), "LIKELY", auth="client-key", read=True, sources=r)],
        "audio_output": [var("SSAP apiadapter/audio/changeSoundOutput", b("soundOutput", "lg_webos"),
                             enum(("tv_speaker", "TV speakers"), ("external_arc", "HDMI ARC/eARC"), ("external_optical", "Optical"),
                                  ("bt_soundbar", "Bluetooth"), ("headphone", "Headphones"), ("lineout", "Line out"),
                                  ("tv_external_speaker", "TV + optical"), ("tv_speaker_headphone", "TV + headphones")),
                             "LIKELY", auth="client-key", read=True, sources=r)],
        "sound_mode": [var("settings sound/soundMode", s("soundMode", "sound"),
                           enum(("aiSoundPlus", "AI Sound Pro"), ("standard", "Standard"), ("clearVoice", "Clear Voice"),
                                ("movie", "Cinema"), ("music", "Music"), ("sports", "Sports"), ("game", "Game")),
                           "LIKELY", auth="client-key", read=True, fallback=snd, sources=r)],
        "digital_out_format": [var("settings sound/soundOutputDigital", s("soundOutputDigital", "sound"),
                                   enum(("auto", "Auto"), ("passThrough", "Pass through"), ("pcm", "PCM")), "LIKELY",
                                   auth="client-key", read=True, fallback=snd, sources=r)],
        "atmos": [var("soundOutputDigital passThrough (assumed to carry Atmos)", s("soundOutputDigital", "sound"),
                      toggle("passThrough", "auto"), "UNVERIFIED", auth="client-key", fallback=snd, sources=r,
                      conflict="No source ties soundOutputDigital to Atmos handling")],
        "audio_description": [var("settings option/audioGuidance", s("audioGuidance", "option"), toggle("on", "off"), "DISPUTED",
                                  auth="client-key", read=True, sources=r, conflict="audioGuidance may be the screen reader, not the AD track")],
        "picture_mode": [var("settings picture/pictureMode (SSAP on webOS 9+, luna alert before)", s("pictureMode"), picture_modes,
                             "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "backlight": [var("settings picture/backlight", s("backlight"), rng(0, 100), "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "contrast": [var("settings picture/contrast", s("contrast"), rng(0, 100), "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "brightness": [var("settings picture/brightness", s("brightness"), rng(0, 100), "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "sharpness": [var("settings picture/sharpness", s("sharpness"), rng(0, 50), "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "color": [var("settings picture/color", s("color"), rng(0, 100), "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "tint": [var("settings picture/tint", s("tint"), rng(-50, 50), "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "color_temp": [var("settings picture/colorTemperature", s("colorTemperature"), rng(-50, 50), "DISPUTED", auth="client-key", read=True,
                           side=side, fallback=pic, sources=r, conflict="Numeric key vs whiteBalanceColorTemperature enum on newer firmware")],
        "gamma": [var("settings picture/gamma", s("gamma"), enum(("low", "1.9"), ("medium", "2.2"), ("high1", "2.4"), ("high2", "BT.1886")),
                      "UNVERIFIED", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "local_dimming": [var("settings picture/localDimming", s("localDimming"), lvl, "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "motion_smoothing": [var("settings picture/truMotionMode with current_app", s("truMotionMode", current=True),
                                 enum(("off", "Off"), ("cinemaClear", "Cinema Clear"), ("natural", "Natural"), ("smooth", "Smooth"), ("user", "User")),
                                 "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "noise_reduction": [var("settings picture/noiseReduction", s("noiseReduction"), enum(("off", "Off"), ("low", "Low"), ("medium", "Medium"), ("high", "High"), ("auto", "Auto")),
                                "UNVERIFIED", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "dynamic_tone_mapping": [var("settings picture/hdrDynamicToneMapping", s("hdrDynamicToneMapping"), toggle("on", "off"), "LIKELY",
                                     years=(2019, 2026), auth="client-key", read=True, side="Only has an effect on HDR content.", fallback=pic, sources=r)],
        "dynamic_contrast": [var("settings picture/dynamicContrast", s("dynamicContrast"), lvl, "LIKELY", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "color_gamut": [var("settings picture/colorGamut", s("colorGamut"), enum(("auto", "Auto"), ("extended", "Extended"), ("wide", "Wide"), ("srgb", "sRGB"), ("native", "Native")),
                            "UNVERIFIED", auth="client-key", read=True, side=side, fallback=pic, sources=r)],
        "aspect_ratio": [var("settings picture/aspectRatio with current_app", s("aspectRatio", current=True),
                             enum(("16x9", "16:9"), ("just_scan", "Just Scan"), ("original", "Original"), ("4x3", "4:3"), ("zoom", "Zoom")),
                             "DISPUTED", auth="client-key", fallback=keys("ASPECT"), sources=r, conflict="Category and values not confirmed")],
        "game_mode": [var("pictureMode = game", s("pictureMode"), action("game"), "LIKELY", auth="client-key", side="Switches the picture mode.", fallback=pic, sources=r)],
        "filmmaker_mode": [var("pictureMode = filmMaker", s("pictureMode"), action("filmMaker"), "LIKELY", years=(2020, 2026), auth="client-key",
                               side="Switches the picture mode.", fallback=pic, sources=r)],
        "dolby_vision_mode": [var("pictureMode Dolby Vision presets", s("pictureMode"),
                                  enum(("dolbyHdrCinemaBright", "DV Cinema Home"), ("dolbyHdrCinema", "DV Cinema"), ("dolbyHdrStandard", "DV Standard"),
                                       ("dolbyHdrVivid", "DV Vivid"), ("dolbyHdrGame", "DV Game")),
                                  "DISPUTED", auth="client-key", side="Only accepted while Dolby Vision content plays.", fallback=pic, sources=r,
                                  conflict="Mode strings differ between sources (dolby_cinema_bright vs dolbyHdrCinemaBright)")],
        "eye_comfort": [var("settings picture/energySaving", s("energySaving"),
                            enum(("auto", "Auto"), ("off", "Off"), ("min", "Minimum"), ("med", "Medium"), ("max", "Maximum"), ("screen_off", "Screen off")),
                            "LIKELY", auth="client-key", read=True, fallback=pic, sources=r)],
    }
    for tid in ["dialogue_enhance", "auto_volume", "drc_night", "eq_bands", "bass", "treble", "balance", "virtual_surround",
                "earc_mode", "adaptive_sound", "av_sync", "bt_dual_audio"]:
        t[tid] = [menu(snd)]
    for tid in ["white_balance", "hdmi_black_level", "vrr", "ambient_sensor", "picture_reset"]:
        t[tid] = [menu(pic, note="No network key; opens Settings › Picture" + (" (calibration data is never written: a bad LUT upload can brick the panel)" if tid == "white_balance" else ""))]
    return t


def android_family(research, settings_key=True, tcl=False):
    r = [research]
    t = {
        "volume": [var("Android TV Remote v2 volume (steps to target)", b("volume", "atv_remote"), rng(0, 100), "LIKELY", auth="pairing code", read=True,
                       sources=r + ["androidtvremote2"])],
        "mute": [var("Android TV Remote v2 mute", b("mute", "atv_remote"), toggle(), "LIKELY", auth="pairing code", read=True, sources=r + ["androidtvremote2"])],
        "digital_out_format": [var("adb settings global encoded_surround_output", b("adbSetting", "adb", ns="global", key="encoded_surround_output"),
                                   enum(("0", "Auto"), ("1", "Never (PCM)"), ("2", "Always"), ("3", "Manual")), "LIKELY", auth="ADB debugging",
                                   read=True, sources=r + ["AOSP Settings.Global.ENCODED_SURROUND_OUTPUT"])],
        "picture_mode": [menu(keys("SETTINGS", note="Opens the quick settings panel; picture is under Picture"))],
        "sound_mode": [menu(keys("SETTINGS", note="Opens the quick settings panel; sound is under Sound"))],
    }
    return t


def sony_bravia():
    r = ["docs/research/tv-sony-bravia.md", "Sony BRAVIA Professional Display REST API", "pybravia"]
    vid = lambda target: b("sony", "sony_bravia", service="video", get="getPictureQualitySettings", set="setPictureQualitySettings", target=target, version="1.0")
    aud = lambda target, get="getSoundSettings", set_="setSoundSettings": b("sony", "sony_bravia", service="audio", get=get, set=set_, target=target, version="1.1")
    t = {
        "volume": [var("audio.setAudioVolume", b("volume", "sony_bravia"), rng(0, 100), "VERIFIED", auth="PSK", read=True, sources=r)],
        "mute": [var("audio.setAudioMute", b("mute", "sony_bravia"), toggle(), "VERIFIED", auth="PSK", read=True, sources=r)],
        "audio_output": [var("audio.setSoundSettings outputTerminal", aud("outputTerminal"),
                             enum(("speaker", "TV speakers"), ("speaker_hdmi", "Speakers + HDMI"), ("hdmi", "HDMI ARC"), ("audioSystem", "Audio system")),
                             "LIKELY", years=(2016, 2026), auth="PSK", read=True, sources=r)],
        "placement_eq": [var("audio.setSpeakerSettings tvPosition", aud("tvPosition", "getSpeakerSettings", "setSpeakerSettings"),
                             enum(("tableTop", "Table top"), ("wallMount", "Wall mount")), "DISPUTED", auth="PSK", read=True, sources=r,
                             conflict="Documented as speaker config; effect on TV speakers unconfirmed")],
        "channel_levels": [var("audio.setSpeakerSettings subwooferLevel", aud("subwooferLevel", "getSpeakerSettings", "setSpeakerSettings"),
                               rng(0, 24), "LIKELY", auth="PSK", read=True, sources=r)],
        "picture_mode": [var("video.setPictureQualitySettings pictureMode", vid("pictureMode"), enum(), "VERIFIED", years=(2016, 2026), auth="PSK", read=True,
                             fallback=keys("PICTURE_MODE"), sources=r)],
        "backlight": [var("video brightness (panel luminance)", vid("brightness"), rng(0, 50), "LIKELY", auth="PSK", read=True, sources=r,
                          conflict="Sony's 'brightness' target is panel luminance, which is what other brands call backlight")],
        "contrast": [var("video contrast", vid("contrast"), rng(0, 100), "VERIFIED", auth="PSK", read=True, sources=r)],
        "sharpness": [var("video sharpness", vid("sharpness"), rng(0, 100), "VERIFIED", auth="PSK", read=True, sources=r)],
        "color": [var("video color", vid("color"), rng(0, 100), "VERIFIED", auth="PSK", read=True, sources=r)],
        "color_temp": [var("video colorTemperature", vid("colorTemperature"), enum(), "VERIFIED", auth="PSK", read=True, sources=r)],
        "local_dimming": [var("video autoLocalDimming", vid("autoLocalDimming"), enum(), "LIKELY", auth="PSK", read=True, sources=r)],
        "dynamic_contrast": [var("video xtendedDynamicRange", vid("xtendedDynamicRange"), enum(), "DISPUTED", auth="PSK", read=True, sources=r,
                                 conflict="X-tended Dynamic Range is peak-brightness boost, not classic dynamic contrast")],
        "color_gamut": [var("video colorSpace", vid("colorSpace"), enum(), "LIKELY", auth="PSK", read=True, sources=r)],
        "ambient_sensor": [var("video lightSensor", vid("lightSensor"), enum(), "LIKELY", auth="PSK", read=True, sources=r)],
        "game_mode": [var("pictureMode = game", vid("pictureMode"), action("game"), "LIKELY", auth="PSK", side="Switches the picture mode.", sources=r)],
        "dolby_vision_mode": [var("pictureMode Dolby Vision presets", vid("pictureMode"), enum(("dvBright", "DV Bright"), ("dvDark", "DV Dark"), ("dvVivid", "DV Vivid")),
                                  "UNVERIFIED", auth="PSK", side="Only accepted while Dolby Vision content plays.", sources=r)],
        "eye_comfort": [var("system.setPowerSavingMode", b("sonyPowerSaving", "sony_bravia"),
                            enum(("off", "Off"), ("low", "Low"), ("high", "High"), ("pictureOff", "Picture off")), "VERIFIED", auth="PSK", sources=r)],
        "aspect_ratio": [menu(keys("ASPECT"))],
        "sound_mode": [menu(keys("SOUND_MODE"))],
    }
    return t


def vizio(speaker=False):
    r = ["docs/research/tv-vizio.md", "pyvizio"]
    v = lambda group, name, wire=None: b("vizio", "vizio", group=group, name=name, **({"wire": wire} if wire else {}))
    t = {
        "volume": [var("menu_native audio/volume", b("volume", "vizio"), rng(0, 100), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "mute": [var("menu_native audio/mute", b("mute", "vizio"), toggle(), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "bass": [var("menu_native audio/bass", v("audio", "bass", "int"), rng(-12, 12), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "treble": [var("menu_native audio/treble", v("audio", "treble", "int"), rng(-12, 12), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "auto_volume": [var("menu_native audio/volume_leveling", v("audio", "volume_leveling"), enum(("Off", "Off"), ("On", "On")), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "virtual_surround": [var("menu_native audio/surround_sound", v("audio", "surround_sound"), enum(("Off", "Off"), ("On", "On")), "LIKELY", auth="PIN pairing", read=True, sources=r)],
    }
    if speaker:
        t["channel_levels"] = [var("menu_native audio/subwoofer", v("audio", "subwoofer", "int"), rng(-12, 12), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)]
        t["sound_mode"] = [var("menu_native audio/eq", v("audio", "eq"), enum(), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)]
        return t
    pic = keys("PICTURE_MODE", note="Opens the picture mode picker")
    t.update({
        "dialogue_enhance": [var("menu_native audio/dialogue_enhancer", v("audio", "dialogue_enhancer"), enum(), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "balance": [var("menu_native audio/balance", v("audio", "balance", "int"), rng(-50, 50), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "digital_out_format": [var("menu_native audio/digital_audio_out", v("audio", "digital_audio_out"), enum(), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "av_sync": [var("menu_native audio/lip_sync", v("audio", "lip_sync", "int"), rng(0, 10), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)],
        "audio_output": [var("menu_native audio/tv_speakers", v("audio", "tv_speakers"), enum(), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "picture_mode": [var("menu_native picture/picture_mode", v("picture", "picture_mode"), enum(), "DISPUTED", auth="PIN pairing", read=True, fallback=pic, sources=r,
                             conflict="Write path only seen in one community wrapper")],
        "backlight": [var("menu_native picture/backlight", v("picture", "backlight", "int"), rng(0, 100), "LIKELY", auth="PIN pairing", read=True, sources=r)],
        "contrast": [var("menu_native picture/contrast", v("picture", "contrast", "int"), rng(0, 100), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)],
        "brightness": [var("menu_native picture/brightness", v("picture", "brightness", "int"), rng(0, 100), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)],
        "sharpness": [var("menu_native picture/sharpness", v("picture", "sharpness", "int"), rng(0, 100), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)],
        "color": [var("menu_native picture/color", v("picture", "color", "int"), rng(0, 100), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)],
        "tint": [var("menu_native picture/tint", v("picture", "tint", "int"), rng(-50, 50), "UNVERIFIED", auth="PIN pairing", read=True, sources=r)],
        "game_mode": [var("menu_native picture/game_low_latency", v("picture", "game_low_latency"), enum(("Off", "Off"), ("On", "On")), "DISPUTED", auth="PIN pairing",
                          read=True, sources=r, conflict="Only the On value is documented")],
        "aspect_ratio": [menu(keys("ASPECT", note="Cycles Wide mode with the remote key"))],
    })
    return t


def philips():
    r = ["docs/research/tv-philips.md", "pylips"]
    m = lambda match, kind=None: b("philipsMenu", "philips_jointspace", match=match, **({"kind": kind} if kind else {}))
    exp = dict(auth="digest pairing", read=True, sources=r, conflict="Only volume and mute are documented; menu node ids vary by model and firmware")
    t = {
        "volume": [var("JointSpace audio/volume", b("volume", "philips_jointspace"), rng(0, 60), "LIKELY", auth="digest pairing", read=True, sources=r)],
        "mute": [var("JointSpace audio/volume muted", b("mute", "philips_jointspace"), toggle(), "LIKELY", auth="digest pairing", read=True, sources=r)],
        "picture_mode": [var("menuitems picture style", m("picture_style|picturestyle", "LIST"), enum(), "UNVERIFIED", **exp)],
        "backlight": [var("menuitems backlight contrast", m("backlight", "SLIDER"), rng(0, 10), "UNVERIFIED", **exp)],
        "contrast": [var("menuitems video contrast", m("video_contrast|picture_contrast", "SLIDER"), rng(0, 100), "UNVERIFIED", **exp)],
        "brightness": [var("menuitems brightness", m("brightness", "SLIDER"), rng(0, 70), "UNVERIFIED", **exp)],
        "sharpness": [var("menuitems sharpness", m("sharpness", "SLIDER"), rng(0, 10), "UNVERIFIED", **exp)],
        "color": [var("menuitems colour", m("main_colour|color_saturation|colour_saturation", "SLIDER"), rng(0, 100), "UNVERIFIED", **exp)],
        "sound_mode": [var("menuitems sound style", m("sound_style|soundstyle", "LIST"), enum(), "UNVERIFIED", **exp)],
        "bass": [var("menuitems bass", m("bass", "SLIDER"), rng(-8, 8), "UNVERIFIED", **exp)],
        "treble": [var("menuitems treble", m("treble", "SLIDER"), rng(-8, 8), "UNVERIFIED", **exp)],
        "aspect_ratio": [menu(keys("ASPECT", note="Cycles View mode with the remote key"))],
    }
    return t


def tv_menu_fallbacks(platform_id, t):
    """Every tweak a TV has no network path for gets the best menu route we know."""
    key_settings = {"samsung_tizen": "SETTINGS", "google_tv": "SETTINGS", "android_tv": "SETTINGS", "roku": "SETTINGS", "fire_tv": "SETTINGS",
                    "sony_bravia": "SETTINGS", "vizio": "MENU", "hisense_vidaa": "SETTINGS", "philips": "SETTINGS", "panasonic": "SETTINGS",
                    "tcl": "SETTINGS"}.get(platform_id)
    for tid, group in ((x[1], x[2]) for x in TWEAKS):
        if tid in t:
            continue
        where = "Sound" if group == "sound" else "Picture"
        if platform_id == "lg_webos":
            t[tid] = [menu(deeplink(f"lgapp:com.palm.app.settings?target={where.lower()}", f"No network control. Opens Settings › {where} on the TV."))]
        elif key_settings is None:
            continue
        elif tid == "picture_mode" and platform_id in ("samsung_tizen", "vizio", "sony_bravia"):
            t[tid] = [menu(keys("PICTURE_MODE"))]
        elif tid == "aspect_ratio" and platform_id in ("samsung_tizen", "panasonic", "philips", "vizio", "sony_bravia"):
            t[tid] = [menu(keys("ASPECT"))]
        else:
            t[tid] = [menu(keys(key_settings, note=f"No network control. Opens the TV's settings; look under {where}."))]
    return t


# --------------------------------------------------------------------------- audio

def sonos():
    r = ["docs/research/audio-sonos.md", "SoCo"]
    eq = lambda e, wire=None: b("sonosEq", "sonos", eq=e, **({"wire": wire} if wire else {}))
    rc = lambda get, set_, arg, out: b("sonosRc", "sonos", get=get, set=set_, arg=arg, out=out)
    return {
        "volume": [var("RenderingControl SetVolume", b("volume", "sonos"), rng(0, 100), "VERIFIED", read=True, sources=r + ["UPnP RenderingControl:1"])],
        "mute": [var("RenderingControl SetMute", b("mute", "sonos"), toggle(), "VERIFIED", read=True, sources=r + ["UPnP RenderingControl:1"])],
        "bass": [var("RenderingControl SetBass", rc("GetBass", "SetBass", "DesiredBass", "CurrentBass"), rng(-10, 10), "LIKELY", read=True, sources=r)],
        "treble": [var("RenderingControl SetTreble", rc("GetTreble", "SetTreble", "DesiredTreble", "CurrentTreble"), rng(-10, 10), "LIKELY", read=True, sources=r)],
        "dialogue_enhance": [var("SetEQ DialogLevel", eq("DialogLevel", "bool"), toggle(), "LIKELY", read=True, sources=r,
                                 conflict="Arc Ultra exposes DialogLevel as a 0–4 level; this sends on/off")],
        "drc_night": [var("SetEQ NightMode", eq("NightMode", "bool"), toggle(), "LIKELY", read=True, sources=r)],
        "channel_levels": [var("SetEQ SubGain", eq("SubGain"), rng(-15, 15), "LIKELY", read=True, sources=r)],
        "virtual_surround": [var("SetEQ SurroundEnable", eq("SurroundEnable", "bool"), toggle(), "DISPUTED", read=True, sources=r,
                                 conflict="SurroundEnable vs SubEnable naming differs between sources")],
        "av_sync": [var("SetEQ AudioDelay", eq("AudioDelay"), rng(0, 5), "UNVERIFIED", read=True, sources=r)],
    }


def denon():
    r = ["docs/research/audio-denon-marantz.md", "Denon AVR control protocol", "denonavr"]
    d = lambda cmd, **kw: b("denon", "denon", cmd=cmd, **kw)
    return {
        "volume": [var("telnet MV", b("volume", "denon"), rng(0, 98), "VERIFIED", read=True, sources=r)],
        "mute": [var("telnet MU", b("mute", "denon"), toggle(), "VERIFIED", read=True, sources=r)],
        "sound_mode": [var("telnet MS", d("MS"), enum(("MOVIE", "Movie"), ("MUSIC", "Music"), ("GAME", "Game"), ("DIRECT", "Direct"), ("PURE DIRECT", "Pure Direct"),
                                                      ("STEREO", "Stereo"), ("AUTO", "Auto"), ("DOLBY DIGITAL", "Dolby"), ("DTS SURROUND", "DTS"), ("MCH STEREO", "Multi-ch stereo")),
                           "VERIFIED", read=True, sources=r)],
        "drc_night": [var("telnet PSDRC", d("PSDRC", sep=" "), enum(("AUTO", "Auto"), ("LOW", "Low"), ("MID", "Mid"), ("HI", "High"), ("OFF", "Off")), "LIKELY", read=True, sources=r)],
        "auto_volume": [var("telnet PSDYNVOL", d("PSDYNVOL", sep=" "), enum(("HEV", "Heavy"), ("MED", "Medium"), ("LIT", "Light"), ("OFF", "Off")), "LIKELY", read=True, sources=r)],
        "adaptive_sound": [var("telnet PSDYNEQ (Audyssey Dynamic EQ)", d("PSDYNEQ", sep=" ", wire="onoff"), toggle(), "LIKELY", read=True, sources=r)],
        "room_calibration": [var("telnet PSMULTEQ (Audyssey curve)", d("PSMULTEQ", sep=":"), enum(("AUDYSSEY", "Reference"), ("BYP.LR", "L/R bypass"), ("FLAT", "Flat"), ("OFF", "Off")),
                                 "LIKELY", read=True, side="Needs a completed Audyssey calibration.", sources=r)],
        "bass": [var("telnet PSBAS (tone control on)", d("PSBAS", sep=" ", offset="50", pad="2", pre="PSTONE CTRL ON"), rng(-6, 6, unit="dB"), "VERIFIED", read=True,
                     side="Turns Tone Control on; unavailable in Direct/Pure Direct.", sources=r)],
        "treble": [var("telnet PSTRE (tone control on)", d("PSTRE", sep=" ", offset="50", pad="2", pre="PSTONE CTRL ON"), rng(-6, 6, unit="dB"), "VERIFIED", read=True,
                       side="Turns Tone Control on; unavailable in Direct/Pure Direct.", sources=r)],
        "channel_levels": [var("telnet PSSWL (subwoofer level)", d("PSSWL", sep=" ", offset="50", pad="2"), rng(-12, 12, unit="dB"), "LIKELY", read=True, sources=r)],
        "av_sync": [var("telnet PSDEL (audio delay)", d("PSDEL", sep=" ", offset="0", pad="3"), rng(0, 300, 10, "ms"), "LIKELY", read=True, sources=r)],
        "dialogue_enhance": [var("telnet PSDIC (dialog enhancer)", d("PSDIC", sep=" "), enum(("OFF", "Off"), ("LOW", "Low"), ("MED", "Medium"), ("HIGH", "High")),
                                 "UNVERIFIED", read=True, years=(2020, 2026), sources=r, conflict="Not in the 2012 protocol spec; newer models only")],
    }


def yamaha():
    r = ["docs/research/audio-yamaha.md", "Yamaha Extended Control API", "aiomusiccast"]
    y = lambda field, set_, arg, **kw: b("yxc", "yamaha_yxc", field=field, set=set_, arg=arg, **kw)
    return {
        "volume": [var("YXC setVolume", b("volume", "yamaha_yxc"), rng(0, 100), "VERIFIED", read=True, sources=r)],
        "mute": [var("YXC setMute", b("mute", "yamaha_yxc"), toggle(), "VERIFIED", read=True, sources=r)],
        "sound_mode": [var("YXC setSoundProgram", y("sound_program", "setSoundProgram", "program", listId="sound_program_list"), enum(), "VERIFIED", read=True, sources=r)],
        "dialogue_enhance": [var("YXC setClearVoice", y("clear_voice", "setClearVoice", "enable", wire="bool"), toggle(), "LIKELY", read=True, sources=r)],
        "drc_night": [var("YXC setAdaptiveDrc", y("adaptive_drc", "setAdaptiveDrc", "enable", wire="bool"), toggle(), "LIKELY", read=True, sources=r)],
        "adaptive_sound": [var("YXC setEnhancer", y("enhancer", "setEnhancer", "enable", wire="bool"), toggle(), "LIKELY", read=True, sources=r)],
        "bass": [var("YXC setToneControl bass", y("bass", "setToneControl", "bass", sub="tone_control", extra="mode=manual", rangeId="tone_control"), rng(-12, 12), "LIKELY",
                     read=True, side="Switches tone control to manual.", sources=r)],
        "treble": [var("YXC setToneControl treble", y("treble", "setToneControl", "treble", sub="tone_control", extra="mode=manual", rangeId="tone_control"), rng(-12, 12), "LIKELY",
                       read=True, side="Switches tone control to manual.", sources=r)],
        "channel_levels": [var("YXC setSubwooferVolume", y("subwoofer_volume", "setSubwooferVolume", "volume", rangeId="subwoofer_volume"), rng(-6, 6), "LIKELY", read=True, sources=r)],
    }


def onkyo():
    r = ["docs/research/audio-onkyo-pioneer.md", "Onkyo ISCP-V1.xx", "onkyo-eiscp"]
    i = lambda cmd, fmt: b("iscp", "onkyo_eiscp", cmd=cmd, fmt=fmt)
    return {
        "volume": [var("eISCP MVL", b("volume", "onkyo_eiscp"), rng(0, 80), "VERIFIED", read=True, sources=r,
                       conflict="Some models step 0.5 dB per unit, others 1 dB")],
        "mute": [var("eISCP AMT", b("mute", "onkyo_eiscp"), toggle(), "VERIFIED", read=True, sources=r)],
        "sound_mode": [var("eISCP LMD", i("LMD", "hex2"), enum(("00", "Stereo"), ("01", "Direct"), ("11", "Pure Audio"), ("0C", "All Ch Stereo"),
                                                         ("40", "Straight Decode"), ("80", "Dolby Surround"), ("82", "DTS Neural:X")), "LIKELY", read=True, sources=r)],
        "drc_night": [var("eISCP LTN (late night)", i("LTN", "hex2"), enum(("00", "Off"), ("01", "Low"), ("02", "High"), ("03", "Auto")), "LIKELY", read=True, sources=r)],
        "bass": [var("eISCP TFR bass", i("TFR", "toneB"), rng(-10, 10, 2, "dB"), "LIKELY", read=True, sources=r)],
        "treble": [var("eISCP TFR treble", i("TFR", "toneT"), rng(-10, 10, 2, "dB"), "LIKELY", read=True, sources=r)],
        "channel_levels": [var("eISCP SWL subwoofer level", i("SWL", "signed"), rng(-15, 12), "LIKELY", read=True, sources=r)],
        "room_calibration": [var("eISCP ADY (MultEQ)", i("ADY", "onoff"), toggle(), "LIKELY", read=True, side="Needs a completed room calibration.", sources=r)],
        "adaptive_sound": [var("eISCP ADQ (Dynamic EQ)", i("ADQ", "onoff"), toggle(), "LIKELY", read=True, sources=r)],
    }


def sony_audio():
    r = ["docs/research/audio-sony.md", "Sony Audio Control API"]
    s = lambda target, get="getSoundSettings", set_="setSoundSettings", wire=None: b("sony", "sony_audio", service="audio", get=get, set=set_, target=target, version="1.1",
                                                                                     **({"wire": wire} if wire else {}))
    return {
        "volume": [var("audio.setAudioVolume", b("volume", "sony_audio"), rng(0, 50), "VERIFIED", read=True, sources=r)],
        "mute": [var("audio.setAudioMute", b("mute", "sony_audio"), toggle(), "VERIFIED", read=True, sources=r)],
        "sound_mode": [var("setSoundSettings soundField", s("soundField"), enum(), "VERIFIED", read=True, sources=r)],
        "drc_night": [var("setSoundSettings nightMode", s("nightMode", wire="onoff"), toggle(), "LIKELY", read=True, sources=r)],
        "dialogue_enhance": [var("setSoundSettings voice", s("voice"), enum(), "LIKELY", read=True, sources=r)],
        "adaptive_sound": [var("setSoundSettings clearAudio", s("clearAudio", wire="onoff"), toggle(), "LIKELY", read=True, sources=r)],
        "channel_levels": [var("setSpeakerSettings subwooferLevel", s("subwooferLevel", "getSpeakerSettings", "setSpeakerSettings"), rng(0, 12), "LIKELY", read=True, sources=r)],
        "av_sync": [var("setSoundSettings avSyncMs", s("avSyncMs"), enum(), "UNVERIFIED", read=True, sources=r)],
    }


def lg_soundbar():
    r = ["docs/research/audio-lg-soundbar.md", "temescal"]
    m = lambda msg, field: b("temescal", "lg_temescal", msg=msg, field=field)
    return {
        "volume": [var("temescal SPK_LIST_VIEW_INFO i_vol", b("volume", "lg_temescal"), rng(0, 40), "LIKELY", read=True, sources=r)],
        "mute": [var("temescal b_mute", b("mute", "lg_temescal"), toggle(), "LIKELY", read=True, sources=r)],
        "sound_mode": [var("temescal EQ_VIEW_INFO i_curr_eq", m("EQ_VIEW_INFO", "i_curr_eq"), enum(), "LIKELY", read=True, sources=r)],
        "drc_night": [var("temescal SETTING_VIEW_INFO b_night_mode", m("SETTING_VIEW_INFO", "b_night_mode"), toggle(), "LIKELY", read=True, sources=r)],
        "auto_volume": [var("temescal SETTING_VIEW_INFO b_auto_vol", m("SETTING_VIEW_INFO", "b_auto_vol"), toggle(), "LIKELY", read=True, sources=r)],
        "virtual_surround": [var("temescal SETTING_VIEW_INFO b_neuralx", m("SETTING_VIEW_INFO", "b_neuralx"), toggle(), "LIKELY", read=True, sources=r)],
        "av_sync": [var("temescal SETTING_VIEW_INFO i_av_sync", m("SETTING_VIEW_INFO", "i_av_sync"), rng(0, 30), "LIKELY", read=True, sources=r)],
        "channel_levels": [var("temescal SETTING_VIEW_INFO i_woofer_level", m("SETTING_VIEW_INFO", "i_woofer_level"), rng(-15, 6), "LIKELY", read=True, sources=r)],
        "digital_out_format": [var("temescal SETTING_VIEW_INFO b_drc", m("SETTING_VIEW_INFO", "b_drc"), toggle(), "DISPUTED", read=True, sources=r,
                                   conflict="b_drc is dynamic range control, kept here only because the bar has no format switch")],
    }


def samsung_soundbar():
    r = ["docs/research/audio-samsung-soundbar.md", "ha-samsung-soundbar"]
    ex = lambda href, prop, arg="string": b("execute", "smartthings", href=href, property=prop, argType=arg)
    auth = "SmartThings token"
    return {
        "volume": [var("SmartThings audioVolume", b("volume", "smartthings"), rng(0, 100), "VERIFIED", auth=auth, read=True, sources=r + ["SmartThings capability audioVolume"])],
        "mute": [var("SmartThings audioMute", b("mute", "smartthings"), toggle(), "VERIFIED", auth=auth, read=True, sources=r + ["SmartThings capability audioMute"])],
        "sound_mode": [var("execute /sec/networkaudio/soundmode", ex("/sec/networkaudio/soundmode", "x.com.samsung.networkaudio.soundmode"),
                           enum(("standard", "Standard"), ("surround", "Surround"), ("game", "Game"), ("adaptive sound", "Adaptive"), ("smart", "Smart")),
                           "LIKELY", auth=auth, sources=r)],
        "drc_night": [var("execute advancedaudio nightmode", ex("/sec/networkaudio/advancedaudio", "x.com.samsung.networkaudio.nightmode", "int"), toggle("1", "0"),
                          "LIKELY", auth=auth, sources=r)],
        "dialogue_enhance": [var("execute advancedaudio voiceamplifier", ex("/sec/networkaudio/advancedaudio", "x.com.samsung.networkaudio.voiceamplifier", "int"),
                                 toggle("1", "0"), "LIKELY", auth=auth, sources=r)],
        "bass": [var("execute advancedaudio bassboost", ex("/sec/networkaudio/advancedaudio", "x.com.samsung.networkaudio.bassboost", "int"), toggle("1", "0"),
                     "LIKELY", auth=auth, sources=r, conflict="Bass boost on/off, not a level")],
        "channel_levels": [var("execute /sec/networkaudio/woofer", ex("/sec/networkaudio/woofer", "x.com.samsung.networkaudio.woofer", "int"), rng(-12, 6),
                               "LIKELY", auth=auth, sources=r)],
        "room_calibration": [var("execute /sec/networkaudio/spacefitSound", ex("/sec/networkaudio/spacefitSound", "x.com.samsung.networkaudio.spacefitSound", "int"),
                                 toggle("1", "0"), "UNVERIFIED", auth=auth, sources=r)],
        "adaptive_sound": [var("execute /sec/networkaudio/activeVoiceAmplifier", ex("/sec/networkaudio/activeVoiceAmplifier", "x.com.samsung.networkaudio.activeVoiceAmplifier", "int"),
                               toggle("1", "0"), "UNVERIFIED", auth=auth, sources=r)],
    }


def bose():
    r = ["docs/research/audio-bose.md", "Bose SoundTouch Web API", "libsoundtouch"]
    return {
        "volume": [var("SoundTouch POST /volume", b("volume", "bose_soundtouch"), rng(0, 100), "VERIFIED", read=True, sources=r)],
        "mute": [var("SoundTouch MUTE key", b("mute", "bose_soundtouch"), toggle(), "VERIFIED", read=True, sources=r)],
        "bass": [var("SoundTouch POST /bass", b("boseBass", "bose_soundtouch"), rng(-9, 0), "VERIFIED", read=True, sources=r)],
    }


# --------------------------------------------------------------------------- platforms

def platforms():
    P = []

    def add(pid, kind, label, drivers, years, auth, pairing, notes, research, tweaks):
        if kind == "tv":
            tweaks = tv_menu_fallbacks(pid, tweaks)
        for tid in tweaks:
            assert tid in TWEAK_IDS, (pid, tid)
            if kind == "audio":
                assert tid in SOUND_IDS, (pid, tid)
            for v in tweaks[tid]:
                drv = (v.get("binding") or {}).get("driver")
                assert drv is None or drv in drivers, (pid, tid, drv)
        P.append({"id": pid, "kind": kind, "label": label, "drivers": drivers, "years": list(years), "auth": auth, "pairing": pairing,
                  "notes": notes, "research": research, "tweaks": tweaks})

    add("samsung_tizen", "tv", "Samsung (Tizen)", ["samsung_tizen", "smartthings"], (2016, 2026), "token",
        "Accept the prompt on the TV", "Picture and sound modes go through SmartThings; turn it on under Extra connections and paste a personal access token (they expire after 24 h).",
        "docs/research/tv-samsung-tizen.md", samsung_tizen())
    add("lg_webos", "tv", "LG (webOS)", ["lg_webos"], (2016, 2026), "client-key", "Accept the prompt on the TV",
        "Picture writes use the settings service. webOS 9+ takes them directly; older firmware goes through a brief on-screen alert.",
        "docs/research/tv-lg-webos.md", lg_webos())
    add("google_tv", "tv", "Google TV", ["atv_remote", "adb"], (2020, 2026), "pairing code", "Enter the code shown on the TV",
        "Google TV has no picture API. ADB (Developer options › Network debugging) adds audio format and app management.",
        "docs/research/tv-google-tv.md", android_family("docs/research/tv-google-tv.md"))
    add("android_tv", "tv", "Android TV", ["atv_remote", "adb"], (2015, 2026), "pairing code", "Enter the code shown on the TV",
        "Picture settings belong to each TV maker's own app and are not exposed.", "docs/research/tv-android-tv.md",
        android_family("docs/research/tv-android-tv.md"))
    add("roku", "tv", "Roku", ["roku"], (2015, 2026), "none", "",
        "Settings › System › Advanced › Control by mobile apps must allow network access. Roku has no settings API: volume is step-only.",
        "docs/research/tv-roku.md", {
            "volume": [var("ECP keypress VolumeUp/VolumeDown", b("volumeStep", "roku"), enum(("up", "Step up"), ("down", "Step down")), "VERIFIED",
                           sources=["docs/research/tv-roku.md", "Roku External Control Protocol"])],
            "mute": [var("ECP keypress VolumeMute (toggle)", b("mute", "roku"), action("toggle"), "VERIFIED",
                         sources=["docs/research/tv-roku.md", "Roku External Control Protocol"])],
        })
    add("fire_tv", "tv", "Fire TV", ["adb"], (2017, 2026), "ADB debugging", "Allow the debugging prompt on the TV",
        "Turn on Settings › My Fire TV › Developer options › ADB debugging.", "docs/research/tv-fire-tv.md", {
            "volume": [var("adb cmd media_session volume", b("volume", "adb"), rng(0, 15), "LIKELY", auth="ADB debugging", read=True, sources=["docs/research/tv-fire-tv.md"])],
            "mute": [var("adb keyevent MUTE", b("mute", "adb"), toggle(), "LIKELY", auth="ADB debugging", read=True, sources=["docs/research/tv-fire-tv.md"])],
            "digital_out_format": [var("adb settings global encoded_surround_output", b("adbSetting", "adb", ns="global", key="encoded_surround_output"),
                                       enum(("0", "Auto"), ("1", "Never (PCM)"), ("2", "Always")), "UNVERIFIED", auth="ADB debugging", read=True,
                                       sources=["docs/research/tv-fire-tv.md"], conflict="Fire OS may ignore the AOSP key in favour of its own Dolby setting")],
        })
    add("sony_bravia", "tv", "Sony BRAVIA", ["sony_bravia", "atv_remote", "adb"], (2015, 2026), "PSK",
        "Set a pre-shared key on the TV: Network › Home network › IP control",
        "Turn on IP control with Pre-Shared Key authentication. Ranges and options come live from the TV.",
        "docs/research/tv-sony-bravia.md", sony_bravia())
    add("vizio", "tv", "Vizio SmartCast", ["vizio"], (2016, 2026), "PIN pairing", "Enter the PIN shown on the TV",
        "Ranges come live from the TV's own menu tree.", "docs/research/tv-vizio.md", vizio())
    add("hisense_vidaa", "tv", "Hisense (VIDAA)", ["hisense_mqtt"], (2019, 2026), "none", "",
        "Volume and keys only. Newer firmware requires client certificates the app doesn't have; those sets won't connect.",
        "docs/research/tv-hisense-vidaa.md", {
            "volume": [var("MQTT changevolume", b("volume", "hisense_mqtt"), rng(0, 100), "LIKELY", read=True, sources=["docs/research/tv-hisense-vidaa.md"])],
            "mute": [var("MQTT KEY_MUTE (toggle)", b("mute", "hisense_mqtt"), action("toggle"), "LIKELY", sources=["docs/research/tv-hisense-vidaa.md"])],
        })
    add("philips", "tv", "Philips", ["philips_jointspace", "atv_remote", "adb"], (2016, 2026), "digest pairing", "Enter the PIN shown on the TV",
        "Only volume and mute are documented. Picture and sound sliders are found by name in the TV's menu tree and are experimental.",
        "docs/research/tv-philips.md", philips())
    add("panasonic", "tv", "Panasonic", ["dlna", "adb"], (2015, 2026), "none", "",
        "Turn on TV Remote App settings › Networked Standby and the remote app.", "docs/research/tv-panasonic.md", {
            "volume": [var("UPnP RenderingControl SetVolume", b("volume", "dlna"), rng(0, 100), "VERIFIED", read=True,
                           sources=["docs/research/tv-panasonic.md", "UPnP RenderingControl:1", "panasonic_viera"])],
            "mute": [var("UPnP RenderingControl SetMute", b("mute", "dlna"), toggle(), "VERIFIED", read=True,
                         sources=["docs/research/tv-panasonic.md", "UPnP RenderingControl:1", "panasonic_viera"])],
            "picture_mode": [var("pac/control_0 X_SetPictureMode", b("panasonicPicture", "dlna"),
                                 enum(("dynamic", "Dynamic"), ("normal", "Normal"), ("cinema", "Cinema"), ("true_cinema", "True Cinema"), ("custom", "Custom")),
                                 "UNVERIFIED", fallback=keys("SETTINGS"), sources=["docs/research/tv-panasonic.md"])],
        })
    add("tcl", "tv", "TCL", ["atv_remote", "adb"], (2018, 2026), "pairing code", "Enter the code shown on the TV",
        "TCL Google TV and Android TV sets. Roku-based TCL sets use the Roku platform.", "docs/research/tv-tcl.md",
        android_family("docs/research/tv-tcl.md"))

    add("samsung_soundbar", "audio", "Samsung soundbar", ["smartthings"], (2018, 2026), "SmartThings token", "Paste a SmartThings personal access token",
        "Everything goes through SmartThings. Personal access tokens now expire after 24 hours.", "docs/research/audio-samsung-soundbar.md", samsung_soundbar())
    add("lg_soundbar", "audio", "LG soundbar", ["lg_temescal"], (2018, 2026), "none", "",
        "Uses the bar's local Wi-Fi protocol on port 9741.", "docs/research/audio-lg-soundbar.md", lg_soundbar())
    add("sonos", "audio", "Sonos", ["sonos"], (2016, 2026), "none", "", "Home theater settings apply to Beam, Arc, Ray and Playbar.",
        "docs/research/audio-sonos.md", sonos())
    add("denon_marantz", "audio", "Denon / Marantz", ["denon"], (2012, 2026), "none", "", "One telnet client at a time: close other control apps.",
        "docs/research/audio-denon-marantz.md", denon())
    add("yamaha_musiccast", "audio", "Yamaha MusicCast", ["yamaha_yxc"], (2016, 2026), "none", "", "Ranges and sound programs come live from the device.",
        "docs/research/audio-yamaha.md", yamaha())
    add("onkyo_pioneer", "audio", "Onkyo / Pioneer / Integra", ["onkyo_eiscp"], (2012, 2026), "none", "", "Network standby must be on.",
        "docs/research/audio-onkyo-pioneer.md", onkyo())
    add("sony_audio", "audio", "Sony soundbar / AVR", ["sony_audio"], (2016, 2026), "none", "", "Uses Sony's Audio Control API.",
        "docs/research/audio-sony.md", sony_audio())
    add("bose", "audio", "Bose SoundTouch", ["bose_soundtouch"], (2014, 2026), "none", "",
        "Local SoundTouch API on port 8090. Bose's cloud service ended in May 2026; local control is unaffected so far.",
        "docs/research/audio-bose.md", bose())
    add("vizio_soundbar", "audio", "Vizio soundbar", ["vizio"], (2017, 2026), "PIN pairing", "Enter the PIN shown on the bar's display, if it asks",
        "Same SmartCast protocol as Vizio TVs. No dedicated research pass; settings beyond volume are experimental.", "", vizio(speaker=True))
    return P


def main():
    data = {
        "schemaVersion": 1,
        "generated": date.today().isoformat(),
        "tweaks": [{"num": n, "id": i, "group": g, "label": l, "hint": h} for n, i, g, l, h in TWEAKS],
        "platforms": platforms(),
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(data, f, indent=1, ensure_ascii=False)
        f.write("\n")
    counts = {}
    for p in data["platforms"]:
        c = {"live": 0, "experimental": 0, "menu": 0}
        for vs in p["tweaks"].values():
            v = vs[0]
            if v["binding"] is None:
                c["menu"] += 1
            elif v["status"] in ("DISPUTED", "UNVERIFIED"):
                c["experimental"] += 1
            else:
                c["live"] += 1
        counts[p["id"]] = c
    w = max(len(k) for k in counts)
    for k, c in counts.items():
        print(f"{k:<{w}}  live {c['live']:>2}  experimental {c['experimental']:>2}  menu {c['menu']:>2}", file=sys.stderr)
    print(f"wrote {os.path.relpath(OUT, ROOT)}", file=sys.stderr)


if __name__ == "__main__":
    main()
