package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.int
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.send
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.UUID

/**
 * Vizio SmartCast HTTPS API (:7345 on SmartCast 4.0+, :9000 on older TVs and on speakers).
 * TVs pair with an on-screen PIN → AUTH token. Speakers need no pairing.
 * Settings are menu trees: GET /menu_native/dynamic/<root>/<group> lists ITEMS (CNAME, VALUE, HASHVAL),
 * /menu_native/static/<root>/<group> carries ranges and ELEMENTS; writes echo the current HASHVAL.
 */
class VizioController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "vizio"
    override val supportedKeys = KEYS.keys

    private val isSpeaker get() = device.kind == "audio"
    private val root get() = if (isSpeaker) "audio_settings" else "tv_settings"
    private var port = 7345
    private lateinit var http: OkHttpClient
    private var pairToken: Long = 0
    private var challenge: Int = 1

    private val deviceId: String
        get() = cred("deviceId") ?: UUID.randomUUID().toString().also { saveCred("deviceId", it) }

    private fun url(path: String) = "https://${device.host}:$port$path"
    private fun headers(): Map<String, String> = cred("auth")?.let { mapOf("AUTH" to it) } ?: emptyMap()

    private suspend fun call(method: String, path: String, body: JsonElement? = null): JsonObject {
        val (code, text) = http.send(method, url(path), body?.toString(), Net.JSON_TYPE, headers(), allowError = true)
        if (code >= 400) throw IOException("Vizio HTTP $code on $path")
        val o = Net.json.parseToJsonElement(text.ifBlank { "{}" }).jsonObject
        val result = (o["STATUS"] as? JsonObject)?.str("RESULT")
        if (result != null && result != "SUCCESS") throw IOException("Vizio: $result")
        return o
    }

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        val ports = (cred("port")?.toIntOrNull()?.let { listOf(it) } ?: emptyList()) + listOf(7345, 9000)
        var reached = false
        for (p in ports.distinct()) {
            port = p
            http = Net.tofu(store, "${device.id}:$p")
            if (runCatching { call("GET", "/state/device/deviceinfo") }.isSuccess) { reached = true; saveCred("port", p.toString()); break }
        }
        if (!reached) { _state.value = LinkState.Failed("No SmartCast API on 7345 or 9000"); throw IOException("unreachable") }
        if (!isSpeaker && cred("auth") == null) { beginPairing(); return }
        try {
            refreshVolume()
            _state.value = LinkState.Connected
        } catch (e: IOException) {
            if (!isSpeaker && (e.message?.contains("REQUIRES_PAIRING") == true || e.message?.contains("403") == true)) { clearCreds(); beginPairing() }
            else { _state.value = LinkState.Failed(e.message ?: "Vizio error"); throw e }
        }
    }

    private suspend fun beginPairing() {
        val res = call("PUT", "/pairing/start", buildJsonObject { put("DEVICE_ID", deviceId); put("DEVICE_NAME", "TV Studio") })
        val item = res["ITEM"] as? JsonObject ?: throw IOException("No pairing item")
        pairToken = item.str("PAIRING_REQ_TOKEN")?.toLongOrNull() ?: 0
        challenge = item.str("CHALLENGE_TYPE")?.toIntOrNull() ?: 1
        _state.value = LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.PIN, "Enter the PIN", "Type the 4-digit code shown on the TV.", 4))
    }

    override suspend fun submitPairing(input: String) {
        val res = call("PUT", "/pairing/pair", buildJsonObject {
            put("DEVICE_ID", deviceId); put("CHALLENGE_TYPE", challenge); put("RESPONSE_VALUE", input.trim()); put("PAIRING_REQ_TOKEN", pairToken)
        })
        val token = (res["ITEM"] as? JsonObject)?.str("AUTH_TOKEN") ?: throw IOException("Pairing failed")
        saveCred("auth", token)
        connect()
    }

    override suspend fun sendKey(key: RemoteKey) {
        val (codeset, code) = KEYS[key] ?: unsupported("Key ${key.label}")
        call("PUT", "/key_command/", buildJsonObject {
            put("KEYLIST", buildJsonArray { add(buildJsonObject { put("CODESET", codeset); put("CODE", code); put("ACTION", "KEYPRESS") }) })
        })
    }

    // ---- settings tree ----

    private suspend fun item(group: String, name: String): JsonObject? {
        val res = call("GET", "/menu_native/dynamic/$root/$group")
        return (res["ITEMS"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.firstOrNull { it.str("CNAME") == name }
    }

    private suspend fun setItem(group: String, name: String, value: JsonElement) {
        val cur = item(group, name) ?: throw IOException("This TV has no $group/$name setting")
        call("PUT", "/menu_native/dynamic/$root/$group/$name", buildJsonObject {
            put("REQUEST", "MODIFY"); put("HASHVAL", cur.str("HASHVAL")!!.toLong()); put("VALUE", value)
        })
    }

    override suspend fun refreshVolume() {
        val items = (call("GET", "/menu_native/dynamic/$root/audio")["ITEMS"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        val vol = items.firstOrNull { it.str("CNAME") == "volume" }?.str("VALUE")?.toIntOrNull() ?: return
        val mute = items.firstOrNull { it.str("CNAME") == "mute" }?.str("VALUE")?.equals("On", true) ?: false
        _volume.value = VolumeState(vol, 100, mute)
    }

    override suspend fun setVolume(level: Int) { setItem("audio", "volume", JsonPrimitive(level)); refreshVolume() }

    override suspend fun setMute(muted: Boolean) {
        call("PUT", "/key_command/", buildJsonObject {
            put("KEYLIST", buildJsonArray { add(buildJsonObject { put("CODESET", 5); put("CODE", if (muted) 3 else 2); put("ACTION", "KEYPRESS") }) })
        })
        refreshVolume()
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "vizio") return null
        return item(binding.str("group")!!, binding.str("name")!!)?.get("VALUE") as? JsonPrimitive
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "vizio") unsupported("Binding ${binding.op()}")
        val wire: JsonElement = when (binding.str("wire")) {
            "int" -> JsonPrimitive(value.int())
            "onoff" -> JsonPrimitive(if (value.content == "true" || value.content.equals("on", true)) "On" else "Off")
            else -> JsonPrimitive(value.content)
        }
        setItem(binding.str("group")!!, binding.str("name")!!, wire)
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "vizio") return null
        val res = call("GET", "/menu_native/static/$root/${binding.str("group")}")
        val it = (res["ITEMS"] as? JsonArray)?.mapNotNull { e -> e as? JsonObject }?.firstOrNull { e -> e.str("CNAME") == binding.str("name") } ?: return null
        val elements = (it["ELEMENTS"] as? JsonArray)?.mapNotNull { e -> (e as? JsonPrimitive)?.content }
        return when {
            !elements.isNullOrEmpty() -> {
                if (elements.map { e -> e.lowercase() }.toSet() == setOf("on", "off")) ValueSpec("toggle", on = "On", off = "Off")
                else ValueSpec("enum", options = elements.map { e -> Opt(e, e) })
            }
            it.str("MINIMUM") != null -> ValueSpec("range", min = it.str("MINIMUM")!!.toDouble(), max = it.str("MAXIMUM")?.toDouble(), step = it.str("INCREMENT")?.toDoubleOrNull() ?: 1.0)
            else -> null
        }
    }

    override suspend fun info(): Map<String, String> {
        val out = linkedMapOf("host" to device.host, "port" to port.toString())
        runCatching { call("GET", "/state/device/deviceinfo") }.getOrNull()?.let { r ->
            val item = (r["ITEMS"] as? JsonArray)?.firstOrNull() as? JsonObject
            val v = item?.get("VALUE") as? JsonObject
            v?.str("MODEL_NAME")?.let { out["model"] = it }
            v?.str("SYSTEM_INFO")?.let { out["system"] = it }
        }
        return out
    }

    companion object {
        val KEYS: Map<RemoteKey, Pair<Int, Int>> = mapOf(
            RemoteKey.REWIND to (2 to 1), RemoteKey.FAST_FORWARD to (2 to 0), RemoteKey.PAUSE to (2 to 2), RemoteKey.PLAY to (2 to 3), RemoteKey.PLAY_PAUSE to (2 to 3),
            RemoteKey.DOWN to (3 to 0), RemoteKey.LEFT to (3 to 1), RemoteKey.OK to (3 to 2), RemoteKey.RIGHT to (3 to 7), RemoteKey.UP to (3 to 8),
            RemoteKey.BACK to (4 to 0), RemoteKey.CAPTIONS to (4 to 4), RemoteKey.INFO to (4 to 6), RemoteKey.MENU to (4 to 8), RemoteKey.SETTINGS to (4 to 8),
            RemoteKey.HOME to (4 to 15),
            RemoteKey.VOL_DOWN to (5 to 0), RemoteKey.VOL_UP to (5 to 1), RemoteKey.MUTE to (5 to 4),
            RemoteKey.PICTURE_MODE to (6 to 0), RemoteKey.ASPECT to (6 to 2), RemoteKey.INPUT to (7 to 1),
            RemoteKey.CH_DOWN to (8 to 0), RemoteKey.CH_UP to (8 to 1), RemoteKey.EXIT to (9 to 0),
            RemoteKey.POWER_OFF to (11 to 0), RemoteKey.POWER_ON to (11 to 1), RemoteKey.POWER to (11 to 2),
        )
    }
}
