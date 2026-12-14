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
import java.nio.ByteBuffer

/**
 * Onkyo / Pioneer / Integra eISCP over TCP :60128. Each frame is a 16-byte header
 * ("ISCP", header size 16, data size, version 1, 3 reserved) followed by "!1<CMD><PARAM>\r".
 * Values: MVL hex volume, AMT mute, LMD listening mode, TFR tone, SWL/CTL signed-hex levels.
 */
class OnkyoController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "onkyo_eiscp"
    override val supportedKeys = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE, RemoteKey.POWER_ON, RemoteKey.POWER_OFF)

    private val link = LineLink(device.host, device.extra["iscpPort"]?.toIntOrNull() ?: 60128) { input ->
        val header = LineLink.readFully(input, 16) ?: return@LineLink null
        val bb = ByteBuffer.wrap(header)
        if (bb.getInt(0) != 0x49534350) return@LineLink ByteArray(0) // "ISCP"
        val hsize = bb.getInt(4)
        val dsize = bb.getInt(8)
        if (hsize > 16) LineLink.readFully(input, hsize - 16)
        LineLink.readFully(input, dsize)
    }

    init {
        link.listen { raw ->
            val msg = parse(raw) ?: return@listen
            when {
                msg.startsWith("MVL") -> msg.drop(3).toIntOrNull(16)?.let { v -> _volume.value = (_volume.value ?: VolumeState(v, 80)).copy(level = v) }
                msg.startsWith("AMT") -> _volume.value = (_volume.value ?: VolumeState(0, 80)).copy(muted = msg.drop(3) == "01")
            }
        }
    }

    private fun parse(raw: ByteArray): String? {
        val s = raw.decodeToString().trimEnd('\r', '\n', '\u001a')
        return if (s.startsWith("!1")) s.drop(2) else null
    }

    private fun frame(cmd: String): ByteArray {
        val data = "!1$cmd\r".toByteArray()
        return ByteBuffer.allocate(16 + data.size).apply {
            put("ISCP".toByteArray()); putInt(16); putInt(data.size); put(1); put(0); put(0); put(0); put(data)
        }.array()
    }

    private suspend fun cmd(c: String) = link.send(frame(c))
    private suspend fun ask(c: String): String? =
        link.query(frame("${c}QSTN")) { parse(it)?.startsWith(c) == true }?.let { parse(it)?.drop(c.length) }?.takeIf { it != "N/A" }

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try {
            link.open()
            ask("PWR") ?: throw IOException("No eISCP answer on :60128")
            refreshVolume()
            _state.value = LinkState.Connected
        } catch (e: Exception) { _state.value = LinkState.Failed(e.message ?: "Receiver not reachable"); throw e }
    }

    override suspend fun disconnect() { link.close(); _state.value = LinkState.Idle }

    override suspend fun refreshVolume() { ask("MVL"); ask("AMT") }
    override suspend fun setVolume(level: Int) { cmd("MVL%02X".format(level.coerceIn(0, 0xC8))); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { cmd(if (muted) "AMT01" else "AMT00"); refreshVolume() }

    override suspend fun sendKey(key: RemoteKey) {
        cmd(when (key) {
            RemoteKey.VOL_UP -> "MVLUP"; RemoteKey.VOL_DOWN -> "MVLDOWN"; RemoteKey.MUTE -> "AMTTG"
            RemoteKey.POWER_ON -> "PWR01"; RemoteKey.POWER_OFF -> "PWR00"
            else -> unsupported("Key ${key.label}")
        })
        refreshVolume()
    }

    private fun signedHex(v: Int): String = when {
        v == 0 -> "00"
        v > 0 -> "+%X".format(v)
        else -> "-%X".format(-v)
    }

    private fun parseSignedHex(s: String): Int? = when {
        s == "00" -> 0
        s.startsWith("+") -> s.drop(1).toIntOrNull(16)
        s.startsWith("-") -> s.drop(1).toIntOrNull(16)?.let { -it }
        else -> s.toIntOrNull(16)
    }

    /** Binding: {"op":"iscp","cmd":"SWL","fmt":"signed"} | fmt hex2 | onoff | enum | toneB | toneT */
    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "iscp") return null
        val c = binding.str("cmd")!!
        val raw = ask(c) ?: return null
        return when (binding.str("fmt")) {
            "signed" -> parseSignedHex(raw)?.let(::JsonPrimitive)
            "hex2" -> raw.toIntOrNull(16)?.let(::JsonPrimitive)
            "onoff" -> JsonPrimitive(raw == "01")
            "toneB" -> Regex("B([+-]?[0-9A-F]+)").find(raw)?.groupValues?.get(1)?.let(::parseSignedHex)?.let(::JsonPrimitive)
            "toneT" -> Regex("T([+-]?[0-9A-F]+)").find(raw)?.groupValues?.get(1)?.let(::parseSignedHex)?.let(::JsonPrimitive)
            else -> JsonPrimitive(raw)
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "iscp") unsupported("Binding ${binding.op()}")
        val c = binding.str("cmd")!!
        val p = when (binding.str("fmt")) {
            "signed" -> signedHex(value.int())
            "hex2" -> "%02X".format(value.int())
            "onoff" -> if (value.bool()) "01" else "00"
            "toneB" -> "B" + signedHex(value.int()).let { if (it == "00") "00" else it }
            "toneT" -> "T" + signedHex(value.int()).let { if (it == "00") "00" else it }
            else -> value.content
        }
        cmd("$c$p")
    }

    override suspend fun info(): Map<String, String> = linkedMapOf(
        "host" to device.host,
        "power" to (ask("PWR") ?: "?"),
        "input" to (ask("SLI") ?: "?"),
        "listening mode" to (ask("LMD") ?: "?"),
    )
}
