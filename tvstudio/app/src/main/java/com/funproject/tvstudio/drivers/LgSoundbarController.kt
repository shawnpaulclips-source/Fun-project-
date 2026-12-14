package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.int
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * LG soundbars (SN/SP/S/SC/SG with Wi-Fi) on TCP :9741: frames are 0x10 + uint32 BE length + AES-256-CBC
 * (PKCS#7) JSON, fixed key/IV from the LG app (as used by google/python-temescal). Messages:
 * SPK_LIST_VIEW_INFO (volume/mute), EQ_VIEW_INFO (sound mode, bass/treble), SETTING_VIEW_INFO
 * (night, auto volume, DRC, levels, AV sync), FUNC_VIEW_INFO (input).
 */
class LgSoundbarController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "lg_temescal"
    override val supportedKeys = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE)

    private val aesKey = SecretKeySpec("T^&*J%^7tr~4^%^&I(o%^!jIJ__+a0 k".toByteArray(), "AES")
    private val aesIv = IvParameterSpec("'%^Ur7gy\$~t+f)%@".toByteArray())
    private val cache = HashMap<String, JsonObject>()

    private val link = LineLink(device.host, 9741) { input ->
        while (true) {
            val b = input.read()
            if (b < 0) return@LineLink null
            if (b == 0x10) break
        }
        val len = ByteBuffer.wrap(LineLink.readFully(input, 4) ?: return@LineLink null).int
        if (len !in 1..(1 shl 20)) return@LineLink ByteArray(0)
        LineLink.readFully(input, len)
    }

    init {
        link.listen { raw ->
            val o = decrypt(raw) ?: return@listen
            val msg = o.str("msg") ?: return@listen
            val data = o["data"] as? JsonObject ?: return@listen
            synchronized(cache) { cache[msg] = JsonObject((cache[msg] ?: JsonObject(emptyMap())) + data) }
            if (msg == "SPK_LIST_VIEW_INFO") {
                val v = (data["i_vol"] as? JsonPrimitive)?.intOrNull
                val max = (data["i_vol_max"] as? JsonPrimitive)?.intOrNull
                val mute = (data["b_mute"] as? JsonPrimitive)?.content == "true"
                if (v != null) _volume.value = VolumeState(v, max ?: _volume.value?.max ?: 40, mute)
            }
        }
    }

    private fun encrypt(json: String): ByteArray {
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.ENCRYPT_MODE, aesKey, aesIv) }
        val body = c.doFinal(json.toByteArray())
        return ByteBuffer.allocate(5 + body.size).put(0x10).putInt(body.size).put(body).array()
    }

    private fun decrypt(raw: ByteArray): JsonObject? = runCatching {
        if (raw.isEmpty() || raw.size % 16 != 0) return null
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding").apply { init(Cipher.DECRYPT_MODE, aesKey, aesIv) }
        Net.json.parseToJsonElement(c.doFinal(raw).decodeToString()).jsonObject
    }.getOrNull()

    private suspend fun get(msg: String): JsonObject? {
        val reply = link.query(encrypt("""{"cmd":"get","msg":"$msg"}""")) { decrypt(it)?.str("msg") == msg }
        return reply?.let { synchronized(cache) { cache[msg] } }
    }

    private suspend fun set(msg: String, field: String, value: JsonElement) {
        link.send(encrypt(buildJsonObject { put("cmd", "set"); putJsonObject("data") { put(field, value) }; put("msg", msg) }.toString()))
    }

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try {
            link.open()
            get("SPK_LIST_VIEW_INFO") ?: throw IOException("Soundbar didn't answer on :9741")
            _state.value = LinkState.Connected
        } catch (e: Exception) { _state.value = LinkState.Failed(e.message ?: "LG soundbar not reachable"); throw e }
    }

    override suspend fun disconnect() { link.close(); _state.value = LinkState.Idle }

    override suspend fun refreshVolume() { get("SPK_LIST_VIEW_INFO") }
    override suspend fun setVolume(level: Int) { set("SPK_LIST_VIEW_INFO", "i_vol", JsonPrimitive(level)); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { set("SPK_LIST_VIEW_INFO", "b_mute", JsonPrimitive(muted)); refreshVolume() }

    override suspend fun sendKey(key: RemoteKey) {
        val v = _volume.value ?: run { refreshVolume(); _volume.value } ?: throw IOException("No volume state")
        when (key) {
            RemoteKey.VOL_UP -> setVolume((v.level + 1).coerceAtMost(v.max))
            RemoteKey.VOL_DOWN -> setVolume((v.level - 1).coerceAtLeast(0))
            RemoteKey.MUTE -> setMute(!v.muted)
            else -> unsupported("Key ${key.label}")
        }
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "temescal") return null
        return get(binding.str("msg")!!)?.get(binding.str("field")!!) as? JsonPrimitive
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "temescal") unsupported("Binding ${binding.op()}")
        val field = binding.str("field")!!
        val wire = if (field.startsWith("b_")) JsonPrimitive(value.bool()) else JsonPrimitive(value.int())
        set(binding.str("msg")!!, field, wire)
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "temescal") return null
        val data = get(binding.str("msg")!!) ?: return null
        val field = binding.str("field")!!
        return when (field) {
            "i_curr_eq" -> (data["ai_eq_list"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                ?.map { Opt(it.toString(), EQUALISERS.getOrElse(it) { n -> "Mode $n" }) }?.let { ValueSpec("enum", options = it) }
            "i_curr_func" -> (data["ai_func_list"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                ?.map { Opt(it.toString(), FUNCTIONS.getOrElse(it) { n -> "Input $n" }) }?.let { ValueSpec("enum", options = it) }
            else -> {
                val stem = field.removePrefix("i_").removeSuffix("_level")
                val min = (data["i_${stem}_min"] as? JsonPrimitive)?.intOrNull
                val max = (data["i_${stem}_max"] as? JsonPrimitive)?.intOrNull
                if (min != null && max != null) ValueSpec("range", min = min.toDouble(), max = max.toDouble(), step = 1.0) else null
            }
        }
    }

    override suspend fun info(): Map<String, String> {
        val p = runCatching { get("PRODUCT_INFO") }.getOrNull()
        return linkedMapOf("host" to device.host).apply {
            p?.str("s_model_name")?.let { put("model", it) }
            p?.str("s_user_name")?.let { put("name", it) }
        }
    }

    companion object {
        val EQUALISERS = listOf(
            "Standard", "Bass", "Flat", "Boost", "Treble and Bass", "User", "Music", "Cinema", "Night", "News", "Voice",
            "AI Sound", "Adaptive Sound Control", "Movie", "Bass Blast", "Dolby Atmos", "DTS Virtual:X", "Bass Boost Plus", "DTS:X",
        )
        val FUNCTIONS = listOf(
            "Wi-Fi", "Bluetooth", "Portable", "Aux", "Optical", "CP", "HDMI", "ARC", "Spotify", "Optical 2", "HDMI 2", "HDMI 3",
            "LG TV", "Mic", "Chromecast", "Optical/HDMI ARC", "LG Optical", "FM", "USB", "USB 2", "E-ARC",
        )
    }
}
