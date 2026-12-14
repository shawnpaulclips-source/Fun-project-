package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Sony BRAVIA REST API (pro-bravia.sony.net) with a pre-shared key:
 * TV › Settings › Network › Home network › IP control › Authentication = Normal and Pre-Shared Key.
 * Keys go over IRCC-IP (SOAP X_SendIRCC) using the codes the TV itself reports.
 */
class SonyBraviaController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "sony_bravia"
    override val supportsApps = true
    override val supportsText = true
    override val supportedKeys = IRCC_NAMES.keys + setOf(RemoteKey.POWER_ON)

    private val rpc = SonyRpc("http://${device.host}") { cred("psk")?.let { mapOf("X-Auth-PSK" to it) } ?: emptyMap() }
    private var ircc: Map<String, String> = emptyMap()

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        if (cred("psk") == null) { askPsk(); return }
        try {
            rpc.call("system", "getPowerStatus")
            // getVolumeInformation needs auth; use it to prove the PSK.
            refreshVolume()
            loadIrcc()
            _state.value = LinkState.Connected
        } catch (e: SonyRpcError) {
            if (e.code == 40100 || e.code == 403) { clearCreds(); askPsk("That key was rejected. Check IP control › Pre-Shared Key on the TV.") }
            else { _state.value = LinkState.Failed(e.message ?: "BRAVIA error"); throw e }
        } catch (e: Exception) {
            _state.value = LinkState.Failed(e.message ?: "BRAVIA not reachable")
            throw e
        }
    }

    private fun askPsk(msg: String = "On the TV: Settings › Network › Home network › IP control. Set Authentication to \"Normal and Pre-Shared Key\", choose a key, and type it here.") {
        _state.value = LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.PSK, "Pre-shared key", msg))
    }

    override suspend fun submitPairing(input: String) { saveCred("psk", input.trim()); connect() }

    private suspend fun loadIrcc() {
        val res = rpc.call("system", "getRemoteControllerInfo")
        val list = res.getOrNull(1) as? JsonArray ?: return
        ircc = list.mapNotNull { it as? JsonObject }.mapNotNull { o -> o.str("name")?.let { n -> o.str("value")?.let { n to it } } }.toMap()
    }

    override suspend fun sendKey(key: RemoteKey) {
        if (key == RemoteKey.POWER_ON) {
            rpc.call("system", "setPowerStatus", params = buildJsonArray { add(buildJsonObject { put("status", true) }) }); return
        }
        if (ircc.isEmpty()) loadIrcc()
        val code = IRCC_NAMES[key]?.firstNotNullOfOrNull { ircc[it] } ?: unsupported("Key ${key.label}")
        Soap.call(
            "http://${device.host}/sony/IRCC", "urn:schemas-sony-com:service:IRCC:1", "X_SendIRCC",
            listOf("IRCCCode" to code), extraHeaders = cred("psk")?.let { mapOf("X-Auth-PSK" to it) } ?: emptyMap(),
        )
    }

    override suspend fun sendText(text: String) {
        rpc.call("appControl", "setTextForm", params = buildJsonArray { add(JsonPrimitive(text)) })
    }

    override suspend fun apps(): List<TvApp> {
        val list = rpc.call("appControl", "getApplicationList").firstOrNull() as? JsonArray ?: return emptyList()
        return list.mapNotNull { it as? JsonObject }.mapNotNull { o ->
            TvApp(o.str("uri") ?: return@mapNotNull null, o.str("title") ?: "App", o.str("icon"))
        }.sortedBy { it.name.lowercase() }
    }

    override suspend fun launchApp(app: TvApp) {
        rpc.call("appControl", "setActiveApp", params = buildJsonArray { add(buildJsonObject { put("uri", app.id) }) })
    }

    override suspend fun openUri(uri: String) {
        val target = if (uri.contains("://") && !uri.startsWith("http")) uri else "localapp://webappruntime?url=$uri"
        rpc.call("appControl", "setActiveApp", params = buildJsonArray { add(buildJsonObject { put("uri", target) }) })
    }

    override suspend fun refreshVolume() {
        val list = rpc.call("audio", "getVolumeInformation").firstOrNull() as? JsonArray ?: return
        val spk = list.mapNotNull { it as? JsonObject }.let { l -> l.firstOrNull { it.str("target") == "speaker" } ?: l.firstOrNull() } ?: return
        _volume.value = VolumeState(
            level = spk.str("volume")?.toIntOrNull() ?: 0,
            max = spk.str("maxVolume")?.toIntOrNull() ?: 100,
            muted = spk.str("mute") == "true",
        )
    }

    override suspend fun setVolume(level: Int) {
        rpc.call("audio", "setAudioVolume", params = buildJsonArray { add(buildJsonObject { put("target", "speaker"); put("volume", level.toString()) }) })
        refreshVolume()
    }

    override suspend fun setMute(muted: Boolean) {
        rpc.call("audio", "setAudioMute", params = buildJsonArray { add(buildJsonObject { put("status", muted) }) })
        refreshVolume()
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "sony") return null
        val entry = rpc.settings(binding.str("service")!!, binding.str("get")!!, binding.str("version") ?: "1.0")[binding.str("target")] ?: return null
        return entry.str("currentValue")?.let(::JsonPrimitive)
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        when (binding.op()) {
            "sony" -> {
                val v = when (binding.str("wire")) { "onoff" -> if (value.bool()) "on" else "off"; else -> value.content }
                rpc.setSetting(binding.str("service")!!, binding.str("set")!!, binding.str("version") ?: "1.0", binding.str("target")!!, v)
            }
            "sonyPowerSaving" -> rpc.call("system", "setPowerSavingMode", params = buildJsonArray { add(buildJsonObject { put("mode", value.content) }) })
            "sonyScene" -> rpc.call("videoScreen", "setSceneSetting", params = buildJsonArray { add(buildJsonObject { put("value", value.content) }) })
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "sony") return null
        val entry = rpc.settings(binding.str("service")!!, binding.str("get")!!, binding.str("version") ?: "1.0")[binding.str("target")] ?: return null
        if (entry.str("isAvailable") == "false") return ValueSpec("enum", options = emptyList())
        return SonyRpc.specOf(entry)
    }

    override suspend fun info(): Map<String, String> {
        val out = linkedMapOf("host" to device.host)
        runCatching { rpc.call("system", "getSystemInformation").firstOrNull() as? JsonObject }.getOrNull()?.let { s ->
            s.str("model")?.let { out["model"] = it }
            s.str("generation")?.let { out["generation"] = it }
            s.str("macAddr")?.let { out["mac"] = it }
            s.str("area")?.let { out["region"] = it }
        }
        return out
    }

    companion object {
        /** RemoteKey → IRCC names to try, in order (names differ slightly across BRAVIA generations). */
        val IRCC_NAMES = mapOf(
            RemoteKey.POWER to listOf("TvPower", "Power"), RemoteKey.POWER_OFF to listOf("PowerOff"),
            RemoteKey.UP to listOf("Up"), RemoteKey.DOWN to listOf("Down"), RemoteKey.LEFT to listOf("Left"), RemoteKey.RIGHT to listOf("Right"),
            RemoteKey.OK to listOf("Confirm"), RemoteKey.BACK to listOf("Return"), RemoteKey.HOME to listOf("Home"),
            RemoteKey.MENU to listOf("ActionMenu", "Options"), RemoteKey.SETTINGS to listOf("ActionMenu", "Options"),
            RemoteKey.INFO to listOf("Display"), RemoteKey.EXIT to listOf("Exit"),
            RemoteKey.VOL_UP to listOf("VolumeUp"), RemoteKey.VOL_DOWN to listOf("VolumeDown"), RemoteKey.MUTE to listOf("Mute"),
            RemoteKey.CH_UP to listOf("ChannelUp"), RemoteKey.CH_DOWN to listOf("ChannelDown"), RemoteKey.INPUT to listOf("Input"),
            RemoteKey.PLAY to listOf("Play"), RemoteKey.PAUSE to listOf("Pause"), RemoteKey.PLAY_PAUSE to listOf("Play"), RemoteKey.STOP to listOf("Stop"),
            RemoteKey.REWIND to listOf("Rewind"), RemoteKey.FAST_FORWARD to listOf("Forward"),
            RemoteKey.RED to listOf("Red"), RemoteKey.GREEN to listOf("Green"), RemoteKey.YELLOW to listOf("Yellow"), RemoteKey.BLUE to listOf("Blue"),
            RemoteKey.GUIDE to listOf("GGuide", "EPG"), RemoteKey.CAPTIONS to listOf("ClosedCaption", "SubTitle"),
            RemoteKey.PICTURE_MODE to listOf("PictureMode"), RemoteKey.SOUND_MODE to listOf("SoundMode"), RemoteKey.ASPECT to listOf("Wide"),
            RemoteKey.HDMI1 to listOf("Hdmi1"), RemoteKey.HDMI2 to listOf("Hdmi2"), RemoteKey.HDMI3 to listOf("Hdmi3"), RemoteKey.HDMI4 to listOf("Hdmi4"),
            RemoteKey.NUM_0 to listOf("Num0"), RemoteKey.NUM_1 to listOf("Num1"), RemoteKey.NUM_2 to listOf("Num2"), RemoteKey.NUM_3 to listOf("Num3"),
            RemoteKey.NUM_4 to listOf("Num4"), RemoteKey.NUM_5 to listOf("Num5"), RemoteKey.NUM_6 to listOf("Num6"), RemoteKey.NUM_7 to listOf("Num7"),
            RemoteKey.NUM_8 to listOf("Num8"), RemoteKey.NUM_9 to listOf("Num9"),
        )
    }
}
