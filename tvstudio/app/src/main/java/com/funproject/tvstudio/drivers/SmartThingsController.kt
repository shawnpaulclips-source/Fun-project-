package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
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
import java.io.IOException

/**
 * SmartThings cloud (api.smartthings.com) for Samsung TVs and soundbars: picture mode, sound mode,
 * volume, mute, input source, and soundbar OCF "execute" paths (/sec/networkaudio/...).
 * Auth is a personal access token pasted by the user. PATs issued after 2024-12-30 live 24 hours,
 * so the prompt reappears when the token expires (401).
 */
class SmartThingsController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "smartthings"
    override val supportedKeys: Set<RemoteKey> = setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE, RemoteKey.POWER_ON, RemoteKey.POWER_OFF)

    private val base = "https://api.smartthings.com/v1"
    private val stDeviceId get() = cred("deviceId")

    override suspend fun connect() {
        val token = cred("token")
        if (token == null) { promptToken(); return }
        _state.value = LinkState.Connecting
        try {
            if (stDeviceId == null) pickDevice()
            _state.value = LinkState.Connected
            runCatching { refreshVolume() }
        } catch (e: IOException) {
            if (e.message?.contains("401") == true) { clearCreds(); promptToken("Token rejected or expired. Paste a fresh one.") }
            else { _state.value = LinkState.Failed(e.message ?: "SmartThings unreachable"); throw e }
        }
    }

    private fun promptToken(msg: String = "Create a token at account.smartthings.com/tokens with Devices (list, see, control) and paste it here.") {
        _state.value = LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.TOKEN, "SmartThings token", msg))
    }

    override suspend fun submitPairing(input: String) {
        saveCred("token", input.trim())
        connect()
    }

    private val auth get() = mapOf("Authorization" to "Bearer ${cred("token") ?: throw IOException("401 no token")}")

    private suspend fun api(method: String, path: String, body: JsonElement? = null): JsonObject {
        val (code, text) = Net.cloud.send(method, "$base$path", body?.toString(), Net.JSON_TYPE, auth, allowError = true)
        if (code == 401) { clearCreds(); promptToken("Token expired. Paste a fresh one."); throw IOException("401 unauthorized") }
        if (code >= 400) throw IOException("SmartThings HTTP $code: ${text.take(160)}")
        return Net.json.parseToJsonElement(text.ifBlank { "{}" }).jsonObject
    }

    private suspend fun pickDevice() {
        val list = (api("GET", "/devices")["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val wanted = if (device.kind == "tv") listOf("oic.d.tv", "x.com.st.d.monitor") else listOf("oic.d.networkaudio", "oic.d.speaker")
        val candidates = list.filter { d ->
            val ocf = d["ocf"] as? JsonObject
            ocf?.str("ocfDeviceType") in wanted || d.str("deviceTypeName")?.contains(if (device.kind == "tv") "TV" else "Audio", true) == true
        }
        val match = candidates.firstOrNull { it.str("label")?.contains(device.name, true) == true || device.name.contains(it.str("label") ?: "\u0000", true) }
            ?: candidates.firstOrNull()
            ?: throw IOException("No ${if (device.kind == "tv") "TV" else "soundbar"} on this SmartThings account")
        saveCred("deviceId", match.str("deviceId")!!)
        saveCred("label", match.str("label") ?: "")
    }

    private suspend fun command(capability: String, command: String, args: List<JsonElement> = emptyList()) {
        val id = stDeviceId ?: throw IOException("No SmartThings device selected")
        api("POST", "/devices/$id/commands", buildJsonObject {
            put("commands", buildJsonArray {
                add(buildJsonObject {
                    put("component", "main"); put("capability", capability); put("command", command)
                    put("arguments", JsonArray(args))
                })
            })
        })
    }

    private suspend fun attribute(capability: String, attribute: String): JsonElement? {
        val id = stDeviceId ?: return null
        val st = api("GET", "/devices/$id/components/main/capabilities/$capability/status")
        return (st[attribute] as? JsonObject)?.get("value")
    }

    override suspend fun sendKey(key: RemoteKey) = when (key) {
        RemoteKey.VOL_UP -> command("audioVolume", "volumeUp")
        RemoteKey.VOL_DOWN -> command("audioVolume", "volumeDown")
        RemoteKey.MUTE -> setMute(!(_volume.value?.muted ?: false))
        RemoteKey.POWER_ON -> command("switch", "on")
        RemoteKey.POWER_OFF -> command("switch", "off")
        else -> unsupported("Key ${key.label}")
    }

    override suspend fun refreshVolume() {
        val v = (attribute("audioVolume", "volume") as? JsonPrimitive)?.int() ?: return
        val m = (attribute("audioMute", "mute") as? JsonPrimitive)?.content == "muted"
        _volume.value = VolumeState(v, 100, m)
    }

    override suspend fun setVolume(level: Int) { command("audioVolume", "setVolume", listOf(JsonPrimitive(level))); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { command("audioMute", if (muted) "mute" else "unmute"); refreshVolume() }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        return when (binding.op()) {
            "st" -> {
                val attr = binding.str("attribute") ?: return null
                attribute(binding.str("capability")!!, attr) as? JsonPrimitive
            }
            else -> null // "execute" paths are write-only through the public API
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        when (binding.op()) {
            "st" -> {
                val arg: JsonElement = when (binding.str("argType")) {
                    "int" -> JsonPrimitive(value.int())
                    "bool" -> JsonPrimitive(value.bool())
                    else -> JsonPrimitive(value.content)
                }
                command(binding.str("capability")!!, binding.str("command")!!, listOf(arg))
            }
            "execute" -> {
                val href = binding.str("href")!!
                val prop = binding.str("property")!!
                val arg: JsonElement = when (binding.str("argType")) {
                    "int" -> JsonPrimitive(value.int())
                    "bool" -> JsonPrimitive(value.bool())
                    else -> JsonPrimitive(value.content)
                }
                command("execute", "execute", listOf(JsonPrimitive(href), buildJsonObject { put(prop, arg) }))
            }
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        val supportedAttr = binding.str("supported") ?: return null
        val arr = attribute(binding.str("capability")!!, supportedAttr) as? JsonArray ?: return null
        return ValueSpec("enum", options = arr.mapNotNull { (it as? JsonPrimitive)?.content?.let { v -> Opt(v, v) } })
    }

    override suspend fun info(): Map<String, String> = mapOf(
        "cloud device" to (cred("label") ?: "—"),
        "token" to if (cred("token") != null) "stored" else "missing",
    )
}
