package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.net.URLEncoder

/**
 * Yamaha Extended Control (MusicCast) HTTP API: /YamahaExtendedControl/v1/<zone>/<verb>?args.
 * Every response carries response_code (0 = OK). getFeatures reports per-zone ranges and the
 * sound programs/enums the unit actually supports, which [describe] feeds to the UI.
 */
class YamahaController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "yamaha_yxc"
    override val supportedKeys = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE, RemoteKey.POWER_ON, RemoteKey.POWER_OFF)

    private val base get() = "http://${device.host}/YamahaExtendedControl/v1"
    private val zone = "main"
    private var features: JsonObject? = null

    private suspend fun api(path: String): JsonObject {
        val o = Net.json.parseToJsonElement(Net.plain.getText("$base/$path", mapOf("X-AppName" to "MusicCast/TVStudio"))).jsonObject
        val code = o.str("response_code")?.toIntOrNull() ?: 0
        if (code != 0) throw IOException("Yamaha response_code $code for $path")
        return o
    }

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try {
            features = api("system/getFeatures")
            refreshVolume()
            _state.value = LinkState.Connected
        } catch (e: Exception) { _state.value = LinkState.Failed(e.message ?: "MusicCast not reachable"); throw e }
    }

    private suspend fun status() = api("$zone/getStatus")

    override suspend fun refreshVolume() {
        val s = status()
        _volume.value = VolumeState(s.str("volume")?.toIntOrNull() ?: 0, s.str("max_volume")?.toIntOrNull() ?: zoneRange("volume")?.second ?: 100, s.str("mute") == "true")
    }

    override suspend fun setVolume(level: Int) { api("$zone/setVolume?volume=$level"); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { api("$zone/setMute?enable=$muted"); refreshVolume() }

    override suspend fun sendKey(key: RemoteKey) {
        when (key) {
            RemoteKey.VOL_UP -> api("$zone/setVolume?volume=up")
            RemoteKey.VOL_DOWN -> api("$zone/setVolume?volume=down")
            RemoteKey.MUTE -> api("$zone/setMute?enable=${!(_volume.value?.muted ?: false)}")
            RemoteKey.POWER_ON -> api("$zone/setPower?power=on")
            RemoteKey.POWER_OFF -> api("$zone/setPower?power=standby")
            else -> unsupported("Key ${key.label}")
        }
        refreshVolume()
    }

    /** Binding: {"op":"yxc","field":"sound_program","set":"setSoundProgram","arg":"program","sub":null} */
    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "yxc") return null
        val s = status()
        val sub = binding.str("sub")
        val holder = if (sub != null) s[sub] as? JsonObject else s
        return holder?.get(binding.str("field")!!) as? JsonPrimitive
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "yxc") unsupported("Binding ${binding.op()}")
        val wire = if (binding.str("wire") == "bool") value.bool().toString() else value.content
        val extra = binding.str("extra")?.let { "&$it" } ?: ""
        api("$zone/${binding.str("set")}?${binding.str("arg")}=${URLEncoder.encode(wire, "UTF-8")}$extra")
    }

    private fun zoneFeatures(): JsonObject? = (features?.get("zone") as? JsonArray)?.mapNotNull { it as? JsonObject }?.firstOrNull { it.str("id") == zone }

    private fun zoneRange(id: String): Pair<Int, Int>? = (zoneFeatures()?.get("range_step") as? JsonArray)?.mapNotNull { it as? JsonObject }
        ?.firstOrNull { it.str("id") == id }?.let { (it.str("min")?.toIntOrNull() ?: 0) to (it.str("max")?.toIntOrNull() ?: 0) }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "yxc") return null
        val z = zoneFeatures() ?: return null
        binding.str("rangeId")?.let { id ->
            val r = (z["range_step"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.firstOrNull { it.str("id") == id } ?: return null
            return ValueSpec("range", min = r.str("min")?.toDoubleOrNull(), max = r.str("max")?.toDoubleOrNull(), step = r.str("step")?.toDoubleOrNull() ?: 1.0)
        }
        binding.str("listId")?.let { id ->
            val list = z[id] as? JsonArray ?: return null
            return ValueSpec("enum", options = list.mapNotNull { (it as? JsonPrimitive)?.content }.map { Opt(it, SonyRpc.prettify(it)) })
        }
        return null
    }

    override suspend fun info(): Map<String, String> {
        val d = runCatching { api("system/getDeviceInfo") }.getOrNull()
        return linkedMapOf("host" to device.host).apply {
            d?.str("model_name")?.let { put("model", it) }
            d?.str("system_version")?.let { put("firmware", it) }
            d?.str("device_id")?.let { put("mac", it) }
        }
    }
}
