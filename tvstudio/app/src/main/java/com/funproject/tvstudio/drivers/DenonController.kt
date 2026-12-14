package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.int
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException

/**
 * Denon / Marantz AVR and soundbar control protocol: ASCII commands terminated by CR on TCP :23
 * (one client at a time on many models). Volume MV00–98 (0.5 dB steps as MVxx5), mute MU, input SI,
 * surround MS, parameters PS*, channel levels CV*.
 */
class DenonController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "denon"
    override val supportedKeys = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE, RemoteKey.POWER_ON, RemoteKey.POWER_OFF,
        RemoteKey.UP, RemoteKey.DOWN, RemoteKey.LEFT, RemoteKey.RIGHT, RemoteKey.OK, RemoteKey.BACK, RemoteKey.MENU, RemoteKey.SETTINGS, RemoteKey.INFO)

    private val link = LineLink(device.host, 23, LineLink.delimited('\r'.code))

    init {
        link.listen { raw ->
            val s = raw.decodeToString().trim()
            when {
                s.startsWith("MVMAX") -> {}
                s.startsWith("MV") -> s.drop(2).toIntOrNull()?.let { v ->
                    val level = if (s.length == 5) v / 10 else v
                    _volume.value = (_volume.value ?: VolumeState(level, 98)).copy(level = level, max = 98)
                }
                s == "MUON" -> _volume.value = (_volume.value ?: VolumeState(0, 98)).copy(muted = true)
                s == "MUOFF" -> _volume.value = (_volume.value ?: VolumeState(0, 98)).copy(muted = false)
            }
        }
    }

    private suspend fun cmd(c: String) = link.send("$c\r".toByteArray())

    private suspend fun ask(c: String, prefix: String): String? =
        link.query("$c\r".toByteArray()) { it.decodeToString().startsWith(prefix) }?.decodeToString()?.trim()?.removePrefix(prefix)

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try {
            link.open()
            ask("PW?", "PW") ?: throw IOException("Receiver didn't answer on :23 (another app may hold the only control connection)")
            refreshVolume()
            _state.value = LinkState.Connected
        } catch (e: Exception) {
            _state.value = LinkState.Failed(e.message ?: "Denon/Marantz not reachable on :23")
            throw e
        }
    }

    override suspend fun disconnect() { link.close(); _state.value = LinkState.Idle }

    override suspend fun refreshVolume() {
        ask("MV?", "MV")
        ask("MU?", "MU")
    }

    override suspend fun setVolume(level: Int) { cmd("MV%02d".format(level.coerceIn(0, 98))); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { cmd(if (muted) "MUON" else "MUOFF"); refreshVolume() }

    override suspend fun sendKey(key: RemoteKey) {
        cmd(when (key) {
            RemoteKey.VOL_UP -> "MVUP"; RemoteKey.VOL_DOWN -> "MVDOWN"
            RemoteKey.MUTE -> if (_volume.value?.muted == true) "MUOFF" else "MUON"
            RemoteKey.POWER_ON -> "PWON"; RemoteKey.POWER_OFF -> "PWSTANDBY"
            RemoteKey.UP -> "MNCUP"; RemoteKey.DOWN -> "MNCDN"; RemoteKey.LEFT -> "MNCLT"; RemoteKey.RIGHT -> "MNCRT"
            RemoteKey.OK -> "MNENT"; RemoteKey.BACK -> "MNRTN"; RemoteKey.MENU, RemoteKey.SETTINGS -> "MNMEN ON"; RemoteKey.INFO -> "MNINF"
            else -> unsupported("Key ${key.label}")
        })
    }

    /**
     * Binding: {"op":"denon","cmd":"PSBAS","sep":" ","offset":"50","pad":"2"} for numeric,
     * {"op":"denon","cmd":"PSDRC","sep":" "} for enums, {"op":"denon","cmd":"PSDYNEQ","sep":" ","wire":"onoff"} for toggles.
     */
    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "denon") return null
        val c = binding.str("cmd")!!
        val sep = binding.str("sep") ?: ""
        val q = binding.str("query") ?: (c + (if (sep.isNotEmpty()) " ?" else "?"))
        val raw = ask(q, c + sep)?.trim() ?: return null
        return when {
            binding.str("wire") == "onoff" -> JsonPrimitive(raw == "ON")
            binding.str("offset") != null -> raw.take(binding.str("pad")?.toIntOrNull() ?: 2).toIntOrNull()?.let { JsonPrimitive(it - binding.str("offset")!!.toInt()) }
            binding.str("pad") != null -> raw.toIntOrNull()?.let(::JsonPrimitive)
            else -> JsonPrimitive(raw)
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "denon") unsupported("Binding ${binding.op()}")
        val c = binding.str("cmd")!!
        val sep = binding.str("sep") ?: ""
        binding.str("pre")?.let { cmd(it) }
        val wire = when {
            binding.str("wire") == "onoff" -> if (value.bool()) "ON" else "OFF"
            binding.str("offset") != null || binding.str("pad") != null -> {
                val pad = binding.str("pad")?.toIntOrNull() ?: 2
                "%0${pad}d".format(value.int() + (binding.str("offset")?.toInt() ?: 0))
            }
            else -> value.content
        }
        cmd("$c$sep$wire")
    }

    override suspend fun info(): Map<String, String> = linkedMapOf(
        "host" to device.host,
        "power" to (ask("PW?", "PW") ?: "?"),
        "input" to (ask("SI?", "SI") ?: "?"),
        "surround" to (ask("MS?", "MS") ?: "?"),
    )
}
