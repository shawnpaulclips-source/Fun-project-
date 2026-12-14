package com.funproject.tvstudio.drivers

import android.util.Base64
import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.int
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.DigestAuthenticator
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.send
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.core.toHex
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import java.io.IOException
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Philips JointSpace. Saphi/older sets: http://:1925/6 with no auth. Android/Google TV sets:
 * https://:1926/6 with digest auth obtained by PIN pairing (pair/request → pair/grant, HMAC-SHA1
 * signed with the JointSpace shared secret). Settings are a TV-reported menu tree whose node ids
 * differ per model, so bindings match nodes by context/string_id at runtime.
 */
class PhilipsController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "philips_jointspace"
    override val supportsApps = true
    override val supportedKeys = KEYS.keys

    private var base = "http://${device.host}:1925/6"
    private var http: OkHttpClient = Net.plain
    private var secure = false
    private var pairTimestamp: String = ""
    private var structure: List<JsonObject>? = null

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        val sys = runCatching { Net.json.parseToJsonElement(Net.plain.send("GET", "http://${device.host}:1925/6/system").second).jsonObject }.getOrNull()
        val pairingType = ((sys?.get("featuring") as? JsonObject)?.get("systemfeatures") as? JsonObject)?.str("pairing_type")
        secure = pairingType == "digest_auth_pairing" || sys == null
        if (secure) {
            base = "https://${device.host}:1926/6"
            val user = cred("user"); val pass = cred("pass")
            if (user == null || pass == null) { beginPairing(); return }
            http = Net.tofu(store, "${device.id}:1926").newBuilder().authenticator(DigestAuthenticator(user, pass)).build()
        }
        try {
            refreshVolume()
            _state.value = LinkState.Connected
        } catch (e: IOException) {
            if (secure && e.message?.contains("401") == true) { clearCreds(); beginPairing() }
            else { _state.value = LinkState.Failed(e.message ?: "JointSpace not reachable"); throw e }
        }
    }

    private suspend fun beginPairing() {
        val id = cred("pendingId") ?: randomId().also { saveCred("pendingId", it) }
        val raw = Net.tofu(store, "${device.id}:1926")
        val (_, text) = raw.send("POST", "https://${device.host}:1926/6/pair/request", buildJsonObject {
            putJsonArray("scope") { add(JsonPrimitive("read")); add(JsonPrimitive("write")); add(JsonPrimitive("control")) }
            put("device", deviceSpec(id))
        }.toString())
        val res = Net.json.parseToJsonElement(text).jsonObject
        if (res.str("error_id") != "SUCCESS") throw IOException("Pairing refused: ${res.str("error_id")}")
        saveCred("pendingKey", res.str("auth_key")!!)
        pairTimestamp = res.str("timestamp") ?: ""
        _state.value = LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.PIN, "Enter the PIN", "Type the code shown on the TV.", 4))
    }

    override suspend fun submitPairing(input: String) {
        val id = cred("pendingId")!!; val key = cred("pendingKey")!!
        val pin = input.trim()
        val client = Net.tofu(store, "${device.id}:1926").newBuilder().authenticator(DigestAuthenticator(id, key)).build()
        val body = buildJsonObject {
            putJsonObject("auth") {
                put("auth_AppId", "1"); put("pin", pin); put("auth_timestamp", pairTimestamp)
                put("auth_signature", signature(pairTimestamp + pin))
            }
            put("device", deviceSpec(id))
        }
        val (code, text) = client.send("POST", "https://${device.host}:1926/6/pair/grant", body.toString(), allowError = true)
        if (code >= 400 || !text.contains("SUCCESS")) throw IOException("PIN rejected")
        saveCred("user", id); saveCred("pass", key)
        connect()
    }

    private fun deviceSpec(id: String) = buildJsonObject {
        put("device_name", "TV Studio"); put("device_os", "Android"); put("app_name", "TV Studio")
        put("type", "native"); put("app_id", "app.id"); put("id", id)
    }

    private fun signature(data: String): String {
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(Base64.decode(SECRET, Base64.DEFAULT), "HmacSHA1"))
        val hex = mac.doFinal(data.toByteArray()).toHex()
        return Base64.encodeToString(hex.toByteArray(), Base64.NO_WRAP)
    }

    private fun randomId(): String {
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val r = SecureRandom()
        return (1..16).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    private suspend fun get(path: String): JsonObject = Net.json.parseToJsonElement(http.send("GET", "$base/$path").second.ifBlank { "{}" }).jsonObject
    private suspend fun post(path: String, body: JsonElement): String = http.send("POST", "$base/$path", body.toString()).second

    override suspend fun sendKey(key: RemoteKey) {
        post("input/key", buildJsonObject { put("key", KEYS[key] ?: unsupported("Key ${key.label}")) })
    }

    override suspend fun refreshVolume() {
        val v = get("audio/volume")
        _volume.value = VolumeState(v.str("current")?.toIntOrNull() ?: 0, v.str("max")?.toIntOrNull() ?: 60, v.str("muted") == "true")
    }

    override suspend fun setVolume(level: Int) {
        post("audio/volume", buildJsonObject { put("muted", _volume.value?.muted ?: false); put("current", level) }); refreshVolume()
    }

    override suspend fun setMute(muted: Boolean) {
        post("audio/volume", buildJsonObject { put("muted", muted); put("current", _volume.value?.level ?: 0) }); refreshVolume()
    }

    override suspend fun apps(): List<TvApp> {
        val list = get("applications")["applications"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { it as? JsonObject }.mapNotNull { a ->
            val intent = a["intent"] as? JsonObject ?: return@mapNotNull null
            TvApp(a.str("id") ?: a.str("label") ?: return@mapNotNull null, a.str("label") ?: "App", extra = mapOf("intent" to intent.toString()))
        }.sortedBy { it.name.lowercase() }
    }

    override suspend fun launchApp(app: TvApp) {
        val intent = Net.json.parseToJsonElement(app.extra["intent"] ?: unsupported("Launching this app"))
        post("activities/launch", buildJsonObject { put("intent", intent) })
    }

    // ---- menu tree ----

    private suspend fun nodes(): List<JsonObject> {
        structure?.let { return it }
        val out = ArrayList<JsonObject>()
        fun walk(n: JsonObject) {
            out += n
            ((n["data"] as? JsonObject)?.get("nodes") as? JsonArray)?.forEach { c -> (c as? JsonObject)?.let(::walk) }
        }
        walk(get("menuitems/settings/structure"))
        structure = out
        return out
    }

    private suspend fun findNode(binding: JsonObject): JsonObject? {
        binding.str("nodeId")?.let { id -> return nodes().firstOrNull { it.str("node_id") == id } }
        val tokens = binding.str("match")!!.lowercase().split('|')
        val kind = binding.str("kind")
        return nodes().firstOrNull { n ->
            val hay = "${n.str("context")} ${n.str("string_id")}".lowercase()
            tokens.any { hay.contains(it) } && (kind == null || n.str("type")?.equals(kind, true) == true)
        }
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        if (binding.op() != "philipsMenu") return null
        val node = findNode(binding) ?: return null
        val res = Net.json.parseToJsonElement(post("menuitems/settings/current", buildJsonObject {
            putJsonArray("nodes") { add(buildJsonObject { put("nodeid", node.str("node_id")!!.toLong()) }) }
        })).jsonObject
        val data = (((res["values"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("value") as? JsonObject)?.get("data") as? JsonObject ?: return null
        return (data["value"] ?: data["selected_item"] ?: data["enum_id"]) as? JsonPrimitive
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() != "philipsMenu") unsupported("Binding ${binding.op()}")
        val node = findNode(binding) ?: throw IOException("This TV's menu has no matching node")
        val data = when (node.str("type")?.uppercase()) {
            "SLIDER" -> buildJsonObject { put("value", value.int()) }
            "TOGGLE" -> buildJsonObject { put("value", value.bool()) }
            else -> buildJsonObject { put("selected_item", value.int()) }
        }
        post("menuitems/settings/update", buildJsonObject {
            put("values", buildJsonArray {
                add(buildJsonObject {
                    putJsonObject("value") {
                        put("Nodeid", node.str("node_id")!!.toLong()); put("Controllable", "true"); put("Available", "true")
                        put("data", data)
                    }
                })
            })
        })
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "philipsMenu") return null
        val node = findNode(binding) ?: return null
        val data = node["data"] as? JsonObject ?: return null
        return when (node.str("type")?.uppercase()) {
            "SLIDER" -> ValueSpec("range", min = data.str("slider_min")?.toDoubleOrNull() ?: data.str("min")?.toDoubleOrNull(),
                max = data.str("slider_max")?.toDoubleOrNull() ?: data.str("max")?.toDoubleOrNull(), step = data.str("step_size")?.toDoubleOrNull() ?: 1.0)
            "TOGGLE" -> ValueSpec("toggle", on = "true", off = "false")
            "LIST" -> ValueSpec("enum", options = (data["enums"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { e ->
                e.str("enum_id")?.let { id -> Opt(id, e.str("string_id")?.substringAfterLast('.')?.let(SonyRpc::prettify) ?: id) }
            })
            else -> null
        }
    }

    override suspend fun info(): Map<String, String> {
        val out = linkedMapOf("host" to device.host, "api" to if (secure) "JointSpace 6 (https, digest)" else "JointSpace 6 (http)")
        runCatching { get("system") }.getOrNull()?.let { s ->
            s.str("name")?.let { out["name"] = it }
            s.str("model")?.let { out["model"] = it }
            s.str("os_type")?.let { out["os"] = it }
            s.str("serialnumber_encrypted")?.let { }
        }
        return out
    }

    companion object {
        /** JointSpace pairing secret shared by every JointSpace client (pylips, ha-philipsjs). */
        private const val SECRET = "JCqdN5AcnAHgJYseUn7ER5k3qgtemfUvMRghQpTfTZq7Cvv8EPQPqfz6dDxPQPSu4gKFPWkJGw32zyASgJkHwCjU"

        val KEYS = mapOf(
            RemoteKey.POWER to "Standby", RemoteKey.POWER_OFF to "Standby",
            RemoteKey.UP to "CursorUp", RemoteKey.DOWN to "CursorDown", RemoteKey.LEFT to "CursorLeft", RemoteKey.RIGHT to "CursorRight",
            RemoteKey.OK to "Confirm", RemoteKey.BACK to "Back", RemoteKey.HOME to "Home", RemoteKey.MENU to "Options", RemoteKey.SETTINGS to "Adjust",
            RemoteKey.INFO to "Info", RemoteKey.EXIT to "Back",
            RemoteKey.VOL_UP to "VolumeUp", RemoteKey.VOL_DOWN to "VolumeDown", RemoteKey.MUTE to "Mute",
            RemoteKey.CH_UP to "ChannelStepUp", RemoteKey.CH_DOWN to "ChannelStepDown", RemoteKey.INPUT to "Source",
            RemoteKey.PLAY_PAUSE to "PlayPause", RemoteKey.PLAY to "Play", RemoteKey.PAUSE to "Pause", RemoteKey.STOP to "Stop",
            RemoteKey.REWIND to "Rewind", RemoteKey.FAST_FORWARD to "FastForward",
            RemoteKey.RED to "RedColour", RemoteKey.GREEN to "GreenColour", RemoteKey.YELLOW to "YellowColour", RemoteKey.BLUE to "BlueColour",
            RemoteKey.GUIDE to "Find", RemoteKey.CAPTIONS to "Subtitle", RemoteKey.ASPECT to "Viewmode",
            RemoteKey.NUM_0 to "Digit0", RemoteKey.NUM_1 to "Digit1", RemoteKey.NUM_2 to "Digit2", RemoteKey.NUM_3 to "Digit3", RemoteKey.NUM_4 to "Digit4",
            RemoteKey.NUM_5 to "Digit5", RemoteKey.NUM_6 to "Digit6", RemoteKey.NUM_7 to "Digit7", RemoteKey.NUM_8 to "Digit8", RemoteKey.NUM_9 to "Digit9",
        )
    }
}
