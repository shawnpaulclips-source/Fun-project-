package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.int
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Sonos local UPnP on :1400. Home-theater settings (dialog, night, sub, surrounds, height) are
 * RenderingControl GetEQ/SetEQ EQTypes; tone and loudness are standard RenderingControl actions.
 * Send to the home-theater player (Arc/Beam/Ray/Playbar), not a satellite.
 */
class SonosController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "sonos"
    override val supportedKeys = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE, RemoteKey.PLAY, RemoteKey.PAUSE, RemoteKey.PLAY_PAUSE, RemoteKey.FAST_FORWARD, RemoteKey.REWIND)

    private val rcUrl get() = "http://${device.host}:1400/MediaRenderer/RenderingControl/Control"
    private val avUrl get() = "http://${device.host}:1400/MediaRenderer/AVTransport/Control"
    private val rc = "urn:schemas-upnp-org:service:RenderingControl:1"
    private val av = "urn:schemas-upnp-org:service:AVTransport:1"

    private suspend fun rcCall(action: String, vararg args: Pair<String, String>) = Soap.call(rcUrl, rc, action, listOf("InstanceID" to "0") + args)

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try { refreshVolume(); _state.value = LinkState.Connected }
        catch (e: Exception) { _state.value = LinkState.Failed(e.message ?: "Sonos not reachable on 1400"); throw e }
    }

    override suspend fun refreshVolume() {
        val v = rcCall("GetVolume", "Channel" to "Master")["CurrentVolume"]?.toIntOrNull() ?: 0
        val m = rcCall("GetMute", "Channel" to "Master")["CurrentMute"] == "1"
        _volume.value = VolumeState(v, 100, m)
    }

    override suspend fun setVolume(level: Int) { rcCall("SetVolume", "Channel" to "Master", "DesiredVolume" to level.coerceIn(0, 100).toString()); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { rcCall("SetMute", "Channel" to "Master", "DesiredMute" to if (muted) "1" else "0"); refreshVolume() }

    override suspend fun sendKey(key: RemoteKey) {
        when (key) {
            RemoteKey.VOL_UP -> { rcCall("SetRelativeVolume", "Channel" to "Master", "Adjustment" to "2"); refreshVolume() }
            RemoteKey.VOL_DOWN -> { rcCall("SetRelativeVolume", "Channel" to "Master", "Adjustment" to "-2"); refreshVolume() }
            RemoteKey.MUTE -> setMute(!(_volume.value?.muted ?: false))
            RemoteKey.PLAY, RemoteKey.PLAY_PAUSE -> Soap.call(avUrl, av, "Play", listOf("InstanceID" to "0", "Speed" to "1"))
            RemoteKey.PAUSE -> Soap.call(avUrl, av, "Pause", listOf("InstanceID" to "0"))
            RemoteKey.FAST_FORWARD -> Soap.call(avUrl, av, "Next", listOf("InstanceID" to "0"))
            RemoteKey.REWIND -> Soap.call(avUrl, av, "Previous", listOf("InstanceID" to "0"))
            else -> unsupported("Key ${key.label}")
        }
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        return when (binding.op()) {
            "sonosEq" -> rcCall("GetEQ", "EQType" to binding.str("eq")!!)["CurrentValue"]?.let { raw ->
                if (binding.str("wire") == "bool") JsonPrimitive(raw == "1") else JsonPrimitive(raw.toIntOrNull() ?: 0)
            }
            "sonosRc" -> rcCall(binding.str("get")!!, *channelArg(binding))[binding.str("out")!!]?.let { raw ->
                if (binding.str("wire") == "bool") JsonPrimitive(raw == "1") else JsonPrimitive(raw.toIntOrNull() ?: 0)
            }
            else -> null
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        val wire = if (binding.str("wire") == "bool") (if (value.bool()) "1" else "0") else value.int().toString()
        when (binding.op()) {
            "sonosEq" -> rcCall("SetEQ", "EQType" to binding.str("eq")!!, "DesiredValue" to wire)
            "sonosRc" -> rcCall(binding.str("set")!!, *channelArg(binding), binding.str("arg")!! to wire)
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    private fun channelArg(b: JsonObject): Array<Pair<String, String>> = if (b.str("channel") != null) arrayOf("Channel" to b.str("channel")!!) else emptyArray()

    override suspend fun info(): Map<String, String> {
        val xml = runCatching { Net.plain.getText("http://${device.host}:1400/xml/device_description.xml") }.getOrDefault("")
        fun tag(t: String) = Regex("<$t>([^<]*)</$t>").find(xml)?.groupValues?.get(1)
        return linkedMapOf("host" to device.host).apply {
            tag("roomName")?.let { put("room", it) }
            tag("modelName")?.let { put("model", it) }
            tag("softwareVersion")?.let { put("firmware", it) }
        }
    }
}
