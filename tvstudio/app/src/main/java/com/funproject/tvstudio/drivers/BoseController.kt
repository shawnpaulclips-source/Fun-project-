package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.int
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import com.funproject.tvstudio.core.Net.send
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException

/**
 * Bose SoundTouch Web API on :8090 (SoundTouch 300 / Solo / older bars; cloud features ended 2026-05,
 * the local API keeps working). Newer Bose Smart Soundbars use a cloud-JWT-gated local API that this
 * driver does not speak; those show up with volume over Cast/AirPlay only.
 */
class BoseController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "bose_soundtouch"
    override val supportedKeys = KEYS.keys

    private val base get() = "http://${device.host}:8090"
    private val xml = Net.XML_TYPE

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try { Net.plain.getText("$base/info"); refreshVolume(); _state.value = LinkState.Connected }
        catch (e: Exception) {
            _state.value = LinkState.Failed("No SoundTouch API on :8090. Bose Smart Soundbars need the Bose app for settings. ${e.message ?: ""}".trim())
            throw e
        }
    }

    private fun tag(x: String, t: String) = Regex("<$t[^>]*>([^<]*)</$t>").find(x)?.groupValues?.get(1)

    override suspend fun refreshVolume() {
        val x = Net.plain.getText("$base/volume")
        _volume.value = VolumeState(tag(x, "actualvolume")?.toIntOrNull() ?: 0, 100, tag(x, "muteenabled") == "true")
    }

    override suspend fun setVolume(level: Int) { Net.plain.send("POST", "$base/volume", "<volume>$level</volume>", xml); refreshVolume() }

    override suspend fun setMute(muted: Boolean) {
        if (_volume.value?.muted != muted) sendKey(RemoteKey.MUTE)
        refreshVolume()
    }

    override suspend fun sendKey(key: RemoteKey) {
        val k = KEYS[key] ?: unsupported("Key ${key.label}")
        Net.plain.send("POST", "$base/key", """<key state="press" sender="Gabbo">$k</key>""", xml)
        Net.plain.send("POST", "$base/key", """<key state="release" sender="Gabbo">$k</key>""", xml)
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        return when (binding.op()) {
            "boseBass" -> tag(Net.plain.getText("$base/bass"), "actualbass")?.toIntOrNull()?.let(::JsonPrimitive)
            else -> null
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        when (binding.op()) {
            "boseBass" -> Net.plain.send("POST", "$base/bass", "<bass>${value.int()}</bass>", xml)
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "boseBass") return null
        val x = Net.plain.getText("$base/bassCapabilities")
        if (tag(x, "bassAvailable") != "true") throw IOException("This speaker has no bass control")
        return ValueSpec("range", min = tag(x, "bassMin")?.toDoubleOrNull(), max = tag(x, "bassMax")?.toDoubleOrNull(), step = 1.0)
    }

    override suspend fun info(): Map<String, String> {
        val x = runCatching { Net.plain.getText("$base/info") }.getOrDefault("")
        return linkedMapOf("host" to device.host).apply {
            tag(x, "name")?.let { put("name", it) }
            tag(x, "type")?.let { put("model", it) }
            tag(x, "softwareVersion")?.let { put("firmware", it) }
            Regex("""deviceID="([0-9A-F]+)"""").find(x)?.groupValues?.get(1)?.let { put("mac", it) }
        }
    }

    companion object {
        val KEYS = mapOf(
            RemoteKey.VOL_UP to "VOLUME_UP", RemoteKey.VOL_DOWN to "VOLUME_DOWN", RemoteKey.MUTE to "MUTE",
            RemoteKey.POWER to "POWER", RemoteKey.PLAY to "PLAY", RemoteKey.PAUSE to "PAUSE", RemoteKey.PLAY_PAUSE to "PLAY_PAUSE",
            RemoteKey.FAST_FORWARD to "NEXT_TRACK", RemoteKey.REWIND to "PREV_TRACK",
        )
    }
}
