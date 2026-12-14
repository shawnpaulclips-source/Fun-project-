package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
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
import java.io.IOException

/**
 * Sony Audio Control API (soundbars HT-*, AVRs STR-*): JSON-RPC on :10000 (:54480 on some units).
 * getSoundSettings returns each target with its candidates, so ranges and enums come from the device.
 */
class SonyAudioController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "sony_audio"
    override val supportedKeys = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE, RemoteKey.POWER_ON, RemoteKey.POWER_OFF)

    private var rpc = SonyRpc("http://${device.host}:10000") { emptyMap() }

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        for (port in listOf(10000, 54480)) {
            rpc = SonyRpc("http://${device.host}:$port") { emptyMap() }
            if (runCatching { rpc.call("system", "getPowerStatus", "1.1") }.isSuccess) {
                runCatching { refreshVolume() }
                _state.value = LinkState.Connected
                return
            }
        }
        _state.value = LinkState.Failed("No Sony Audio Control API on :10000 or :54480")
        throw IOException("unreachable")
    }

    override suspend fun refreshVolume() {
        val list = rpc.call("audio", "getVolumeInformation", "1.1", buildJsonArray { add(buildJsonObject { put("output", "") }) }).firstOrNull() as? JsonArray ?: return
        val main = list.mapNotNull { it as? JsonObject }.firstOrNull() ?: return
        _volume.value = VolumeState(main.str("volume")?.toIntOrNull() ?: 0, main.str("maxVolume")?.toIntOrNull() ?: 100, main.str("mute") == "on")
    }

    override suspend fun setVolume(level: Int) {
        rpc.call("audio", "setAudioVolume", "1.1", buildJsonArray { add(buildJsonObject { put("volume", level.toString()); put("output", "") }) })
        refreshVolume()
    }

    override suspend fun setMute(muted: Boolean) {
        rpc.call("audio", "setAudioMute", "1.1", buildJsonArray { add(buildJsonObject { put("mute", if (muted) "on" else "off"); put("output", "") }) })
        refreshVolume()
    }

    override suspend fun sendKey(key: RemoteKey) {
        when (key) {
            RemoteKey.VOL_UP -> rpc.call("audio", "setAudioVolume", "1.1", buildJsonArray { add(buildJsonObject { put("volume", "+1"); put("output", "") }) })
            RemoteKey.VOL_DOWN -> rpc.call("audio", "setAudioVolume", "1.1", buildJsonArray { add(buildJsonObject { put("volume", "-1"); put("output", "") }) })
            RemoteKey.MUTE -> { setMute(!(_volume.value?.muted ?: false)); return }
            RemoteKey.POWER_ON -> rpc.call("system", "setPowerStatus", "1.1", buildJsonArray { add(buildJsonObject { put("status", "active") }) })
            RemoteKey.POWER_OFF -> rpc.call("system", "setPowerStatus", "1.1", buildJsonArray { add(buildJsonObject { put("status", "off") }) })
            else -> unsupported("Key ${key.label}")
        }
        refreshVolume()
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "sony") return null
        val e = rpc.settings(binding.str("service") ?: "audio", binding.str("get")!!, binding.str("version") ?: "1.1")[binding.str("target")] ?: return null
        return e.str("currentValue")?.let(::JsonPrimitive)
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "sony") unsupported("Binding ${binding.op()}")
        val v = if (binding.str("wire") == "onoff") (if (value.bool()) "on" else "off") else value.content
        rpc.setSetting(binding.str("service") ?: "audio", binding.str("set")!!, binding.str("version") ?: "1.1", binding.str("target")!!, v)
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "sony") return null
        val e = rpc.settings(binding.str("service") ?: "audio", binding.str("get")!!, binding.str("version") ?: "1.1")[binding.str("target")] ?: return null
        return SonyRpc.specOf(e)
    }

    override suspend fun info(): Map<String, String> {
        val out = linkedMapOf("host" to device.host)
        runCatching { rpc.call("system", "getInterfaceInformation").firstOrNull() as? JsonObject }.getOrNull()?.let { s ->
            s.str("modelName")?.let { out["model"] = it }
            s.str("productName")?.let { out["product"] = it }
        }
        return out
    }
}
