package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.capability.Opt
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.bool
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * LG webOS over SSAP (ws://:3000 legacy, wss://:3001 current). Registration uses the public LG
 * remote-app manifest; the TV shows an accept prompt the first time and returns a client-key.
 * Picture/sound settings: read with ssap://settings/getSystemSettings; write with
 * ssap://settings/setSystemSettings on webOS 9+ (2024+), otherwise through the luna-via-alert path
 * (createAlert with onclose → luna://com.webos.settingsservice/setSystemSettings, then closeAlert).
 */
class LgWebOsController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "lg_webos"
    override val supportsApps = true
    override val supportsText = true
    override val supportedKeys: Set<RemoteKey> = KEYMAP.keys + setOf(RemoteKey.POWER, RemoteKey.POWER_OFF)

    private var ws: WebSocket? = null
    private var pointer: WebSocket? = null
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JsonObject>>()
    private val ids = AtomicInteger(1)
    private var registered = CompletableDeferred<String>()
    private var directSettingsWrite: Boolean? = null
    private lateinit var client: OkHttpClient

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        pointer?.cancel(); pointer = null
        ws?.cancel(); ws = null
        registered = CompletableDeferred()
        val attempts = listOf("wss://${device.host}:3001" to true, "ws://${device.host}:3000" to false)
        var lastError: Throwable? = null
        for ((url, tls) in attempts) {
            try {
                client = if (tls) Net.tofu(store, "${device.id}:3001") else PINGING
                openSocket(url)
                val key = withTimeout(60_000) { registered.await() }
                saveCred("client-key", key)
                _state.value = LinkState.Connected
                refreshVolume()
                return
            } catch (t: Throwable) {
                lastError = t
                ws?.cancel(); ws = null
                if (t is kotlinx.coroutines.TimeoutCancellationException) break
                registered = CompletableDeferred()
            }
        }
        _state.value = LinkState.Failed(lastError?.message ?: "Could not reach the TV on 3000/3001")
        throw lastError ?: IOException("connect failed")
    }

    private suspend fun openSocket(url: String) {
        val opened = CompletableDeferred<Unit>()
        ws = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(Unit)
                webSocket.send(registrationMessage())
            }

            override fun onMessage(webSocket: WebSocket, text: String) = handle(text)

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t)
                if (!registered.isCompleted) registered.completeExceptionally(t)
                pending.values.forEach { it.completeExceptionally(t) }
                pending.clear()
                dropped(webSocket, "Connection lost: ${t.message ?: "socket error"}")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                if (!registered.isCompleted) registered.completeExceptionally(IOException("The TV closed the connection"))
                dropped(webSocket, "The TV closed the connection")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped(webSocket, "The TV closed the connection")
        })
        withTimeout(6_000) { opened.await() }
    }

    private fun registrationMessage(): String {
        val manifest = Net.json.parseToJsonElement(MANIFEST)
        val msg = buildJsonObject {
            put("type", "register")
            put("id", "register_0")
            putJsonObject("payload") {
                put("forcePairing", false)
                put("pairingType", "PROMPT")
                cred("client-key")?.let { put("client-key", it) }
                put("manifest", manifest)
            }
        }
        return msg.toString()
    }

    private fun handle(text: String) {
        val obj = runCatching { Net.json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        val type = obj.str("type")
        val id = obj.str("id")
        val payload = obj["payload"] as? JsonObject ?: JsonObject(emptyMap())
        when {
            id == "register_0" && type == "response" && payload.str("pairingType") == "PROMPT" ->
                _state.value = LinkState.NeedsPairing(
                    PairingPrompt(PairingPrompt.Kind.ACCEPT_ON_TV, "Accept on your TV", "Use the TV remote to accept the connection request from TV Studio.")
                )
            id == "register_0" && type == "registered" -> payload.str("client-key")?.let { registered.complete(it) }
            id == "register_0" && type == "error" -> registered.completeExceptionally(IOException(obj.str("error") ?: "Registration rejected"))
            id != null -> pending.remove(id)?.let { d ->
                if (type == "error") d.completeExceptionally(IOException(obj.str("error") ?: "TV returned an error"))
                else if (payload["returnValue"]?.let { (it as JsonPrimitive).booleanOrNull } == false)
                    d.completeExceptionally(IOException(payload.str("errorText") ?: "Request failed"))
                else d.complete(payload)
            }
            id == null && type == "response" && payload.containsKey("volumeStatus") -> parseVolume(payload)
        }
    }

    suspend fun request(uri: String, payload: JsonObject? = null): JsonObject {
        val sock = ws ?: throw IOException("Not connected")
        val id = "req_${ids.getAndIncrement()}"
        val d = CompletableDeferred<JsonObject>()
        pending[id] = d
        val msg = buildJsonObject {
            put("type", "request")
            put("id", id)
            put("uri", if (uri.startsWith("ssap://")) uri else "ssap://$uri")
            if (payload != null) put("payload", payload)
        }
        if (!sock.send(msg.toString())) { pending.remove(id); throw IOException("Socket closed") }
        return try { withTimeout(8_000) { d.await() } } finally { pending.remove(id) }
    }

    override suspend fun disconnect() {
        pointer?.close(1000, null); pointer = null
        val w = ws; ws = null; w?.close(1000, null)
        _state.value = LinkState.Idle
    }

    /** Main socket gone: drop it and the pointer socket so the next command reconnects with the client key. */
    private fun dropped(w: WebSocket, why: String) {
        if (ws !== w) return
        ws = null
        pointer?.cancel(); pointer = null
        pending.values.forEach { it.completeExceptionally(IOException(why)) }
        pending.clear()
        if (_state.value == LinkState.Connected) _state.value = LinkState.Failed(why)
    }

    // ---- remote ----

    private suspend fun pointerSocket(): WebSocket {
        pointer?.let { return it }
        val res = request("com.webos.service.networkinput/getPointerInputSocket")
        val path = res.str("socketPath") ?: throw IOException("TV did not return a pointer socket")
        val opened = CompletableDeferred<WebSocket>()
        val sock = client.newWebSocket(Request.Builder().url(path).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { opened.complete(webSocket) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t); if (pointer === webSocket) pointer = null
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); if (pointer === webSocket) pointer = null }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { if (pointer === webSocket) pointer = null }
        })
        pointer = withTimeout(5_000) { opened.await() }
        return pointer ?: sock
    }

    override suspend fun sendKey(key: RemoteKey) {
        when (key) {
            RemoteKey.POWER, RemoteKey.POWER_OFF -> { request("system/turnOff"); return }
            else -> {}
        }
        val name = KEYMAP[key] ?: unsupported("Key ${key.label}")
        val p = pointerSocket()
        if (!p.send("type:button\nname:$name\n\n")) { pointer = null; pointerSocket().send("type:button\nname:$name\n\n") }
    }

    override suspend fun sendText(text: String) {
        request("com.webos.service.ime/insertText", buildJsonObject { put("text", text); put("replace", 0) })
    }

    override suspend fun apps(): List<TvApp> {
        val res = request("com.webos.applicationManager/listApps")
        return (res["apps"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            if (o.str("visible") == "false") return@mapNotNull null
            TvApp(o.str("id") ?: return@mapNotNull null, o.str("title") ?: o.str("id")!!, o.str("icon"))
        }.sortedBy { it.name.lowercase() }
    }

    override suspend fun launchApp(app: TvApp) {
        request("system.launcher/launch", buildJsonObject {
            put("id", app.id)
            app.extra["contentId"]?.let { put("contentId", it) }
        })
    }

    override suspend fun openUri(uri: String) {
        when {
            uri.startsWith("lgapp:") -> {
                // lgapp:<appId>[?k=v&k2=v2] → launch with params (used for settings and LG Content Store pages)
                val body = uri.removePrefix("lgapp:")
                val appId = body.substringBefore('?')
                val params = body.substringAfter('?', "").split('&').filter { it.contains('=') }
                    .associate { it.substringBefore('=') to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }
                request("system.launcher/launch", buildJsonObject {
                    put("id", appId)
                    if (params.isNotEmpty()) putJsonObject("params") { params.forEach { (k, v) -> put(k, v) } }
                })
            }
            else -> request("system.launcher/open", buildJsonObject { put("target", uri) })
        }
    }

    // ---- volume ----

    private fun parseVolume(p: JsonObject) {
        val vs = p["volumeStatus"] as? JsonObject
        val level = (vs?.get("volume") ?: p["volume"])?.let { (it as JsonPrimitive).intOrNull } ?: return
        val muted = ((vs?.get("muteStatus") ?: p["muted"]) as? JsonPrimitive)?.booleanOrNull ?: false
        val max = (vs?.get("maxVolume") as? JsonPrimitive)?.intOrNull ?: 100
        _volume.value = VolumeState(level, max, muted)
    }

    override suspend fun refreshVolume() = parseVolume(request("audio/getVolume"))
    override suspend fun setVolume(level: Int) { request("audio/setVolume", buildJsonObject { put("volume", level) }); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { request("audio/setMute", buildJsonObject { put("mute", muted) }); refreshVolume() }

    // ---- capability bindings ----

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        return when (binding.op()) {
            "soundOutput" -> request("com.webos.service.apiadapter/audio/getSoundOutput").str("soundOutput")?.let(::JsonPrimitive)
            "setting" -> {
                val key = binding.str("key")!!
                val res = request("settings/getSystemSettings", buildJsonObject {
                    put("category", binding.str("category") ?: "picture")
                    putJsonArray("keys") { add(JsonPrimitive(key)) }
                })
                (res["settings"] as? JsonObject)?.get(key) as? JsonPrimitive
            }
            else -> null
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        when (binding.op()) {
            "soundOutput" -> request("com.webos.service.apiadapter/audio/changeSoundOutput", buildJsonObject { put("output", value.content) })
            "setting" -> {
                val wire: JsonElement = when (binding.str("wire")) {
                    "bool" -> JsonPrimitive(value.bool())
                    "string" -> JsonPrimitive(value.content)
                    else -> JsonPrimitive(value.content)
                }
                val params = buildJsonObject {
                    put("category", binding.str("category") ?: "picture")
                    putJsonObject("settings") { put(binding.str("key")!!, wire) }
                    if (binding.str("currentApp") == "true") put("current_app", true)
                }
                setSystemSettings(params)
            }
            "luna" -> luna(binding.str("uri")!!, Net.json.parseToJsonElement(binding.str("params")!!.replace("\$value", value.content)).jsonObject)
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun describe(binding: JsonObject): ValueSpec? {
        if (binding.op() != "setting") return null
        // webOS returns allowed values for enum keys via getSystemSettingDesc on many firmwares.
        return runCatching {
            val res = request("settings/getSystemSettingDesc", buildJsonObject {
                put("category", binding.str("category") ?: "picture")
                putJsonArray("keys") { add(JsonPrimitive(binding.str("key")!!)) }
            })
            val desc = (res["results"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return@runCatching null
            val values = desc["values"] as? JsonObject
            val arr = values?.get("arrayExt") as? JsonArray ?: values?.get("array") as? JsonArray
            val range = values?.get("range") as? JsonObject
            when {
                arr != null -> ValueSpec("enum", options = arr.mapNotNull { e ->
                    when (e) {
                        is JsonPrimitive -> Opt(e.content, e.content)
                        is JsonObject -> e.str("value")?.let { v -> Opt(v, e.str("name") ?: v) }
                        else -> null
                    }
                }.filter { it.value.isNotBlank() })
                range != null -> ValueSpec("range", min = range.str("min")?.toDoubleOrNull(), max = range.str("max")?.toDoubleOrNull(), step = range.str("interval")?.toDoubleOrNull() ?: 1.0)
                else -> null
            }
        }.getOrNull()
    }

    private suspend fun setSystemSettings(params: JsonObject) {
        if (directSettingsWrite != false) {
            try {
                request("settings/setSystemSettings", params)
                directSettingsWrite = true
                return
            } catch (e: IOException) {
                if (directSettingsWrite == true) throw e
                directSettingsWrite = false
            }
        }
        luna("com.webos.settingsservice/setSystemSettings", params)
    }

    /** luna:// call through the notification alert API. The call's own result is not observable. */
    private suspend fun luna(uri: String, params: JsonObject) {
        val lunaUri = "luna://$uri"
        val payload = buildJsonObject {
            put("message", " ")
            put("buttons", buildJsonArray { add(buildJsonObject { put("label", ""); put("onClick", lunaUri); put("params", params) }) })
            putJsonObject("onclose") { put("uri", lunaUri); put("params", params) }
            putJsonObject("onfail") { put("uri", lunaUri); put("params", params) }
        }
        val alert = request("system.notifications/createAlert", payload)
        val alertId = alert.str("alertId") ?: throw IOException("TV refused the alert (firmware may block this path)")
        delay(80)
        request("system.notifications/closeAlert", buildJsonObject { put("alertId", alertId) })
    }

    override suspend fun info(): Map<String, String> {
        val out = linkedMapOf("host" to device.host)
        runCatching { request("system/getSystemInfo") }.getOrNull()?.let { s ->
            s.str("modelName")?.let { out["model"] = it }
        }
        runCatching { request("com.webos.service.update/getCurrentSWInformation") }.getOrNull()?.let { s ->
            s.str("product_name")?.let { out["webOS"] = it }
            s.str("major_ver")?.let { mj -> out["firmware"] = "$mj.${s.str("minor_ver") ?: ""}" }
            s.str("device_id")?.let { out["mac"] = it }
        }
        return out
    }

    companion object {
        /** ws:// on 3000 with keep-alive pings, so a TV that drops off Wi-Fi is noticed within ~20 s. */
        private val PINGING: OkHttpClient = Net.plain.newBuilder().pingInterval(20, java.util.concurrent.TimeUnit.SECONDS).build()

        val KEYMAP = mapOf(
            RemoteKey.UP to "UP", RemoteKey.DOWN to "DOWN", RemoteKey.LEFT to "LEFT", RemoteKey.RIGHT to "RIGHT",
            RemoteKey.OK to "ENTER", RemoteKey.BACK to "BACK", RemoteKey.HOME to "HOME", RemoteKey.MENU to "MENU",
            RemoteKey.SETTINGS to "QMENU", RemoteKey.INFO to "INFO", RemoteKey.EXIT to "EXIT",
            RemoteKey.VOL_UP to "VOLUMEUP", RemoteKey.VOL_DOWN to "VOLUMEDOWN", RemoteKey.MUTE to "MUTE",
            RemoteKey.CH_UP to "CHANNELUP", RemoteKey.CH_DOWN to "CHANNELDOWN",
            RemoteKey.PLAY to "PLAY", RemoteKey.PAUSE to "PAUSE", RemoteKey.PLAY_PAUSE to "PLAY", RemoteKey.STOP to "STOP",
            RemoteKey.REWIND to "REWIND", RemoteKey.FAST_FORWARD to "FASTFORWARD",
            RemoteKey.RED to "RED", RemoteKey.GREEN to "GREEN", RemoteKey.YELLOW to "YELLOW", RemoteKey.BLUE to "BLUE",
            RemoteKey.GUIDE to "GUIDE", RemoteKey.CAPTIONS to "CC", RemoteKey.ASPECT to "ASPECT_RATIO",
            RemoteKey.NUM_0 to "0", RemoteKey.NUM_1 to "1", RemoteKey.NUM_2 to "2", RemoteKey.NUM_3 to "3", RemoteKey.NUM_4 to "4",
            RemoteKey.NUM_5 to "5", RemoteKey.NUM_6 to "6", RemoteKey.NUM_7 to "7", RemoteKey.NUM_8 to "8", RemoteKey.NUM_9 to "9",
        )

        /** Public LG remote-app manifest (signature from LG's own Remote app; same one every open-source client uses). */
        const val MANIFEST = """{"appVersion":"1.1","manifestVersion":1,"permissions":["LAUNCH","LAUNCH_WEBAPP","APP_TO_APP","CLOSE","TEST_OPEN","TEST_PROTECTED","CONTROL_AUDIO","CONTROL_DISPLAY","CONTROL_INPUT_JOYSTICK","CONTROL_INPUT_MEDIA_RECORDING","CONTROL_INPUT_MEDIA_PLAYBACK","CONTROL_INPUT_TV","CONTROL_POWER","CONTROL_TV_SCREEN","READ_APP_STATUS","READ_CURRENT_CHANNEL","READ_INPUT_DEVICE_LIST","READ_NETWORK_STATE","READ_RUNNING_APPS","READ_TV_CHANNEL_LIST","WRITE_NOTIFICATION_TOAST","READ_POWER_STATE","READ_COUNTRY_INFO","CONTROL_INPUT_TEXT","CONTROL_MOUSE_AND_KEYBOARD","READ_INSTALLED_APPS","READ_SETTINGS","READ_STORAGE_DEVICE_LIST"],"signatures":[{"signature":"eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0LXNpZ25pbmctY2VydCIsInNpZ25hdHVyZVZlcnNpb24iOjF9.hrVRgjCwXVvE2OOSpDZ58hR+59aFNwYDyjQgKk3auukd7pcegmE2CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G128qvIlpMT0YNY+n/FaOHE73uLrS/g7swl3/qH/BGFG2Hu4RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2A27Pq1n50cMchmcaXadJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM2DXzdKX9NmmyqzJ3o/0lkk/N97gfVRLW5hA29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw==","signatureVersion":1}],"signed":{"appId":"com.lge.test","created":"20140509","localizedAppNames":{"":"LG Remote App","ko-KR":"리모컨 앱","zxx-XX":"ЛГ Rэмotэ AПП"},"localizedVendorNames":{"":"LG Electronics"},"permissions":["TEST_SECURE","CONTROL_INPUT_TEXT","CONTROL_MOUSE_AND_KEYBOARD","READ_INSTALLED_APPS","READ_LGE_SDX","READ_NOTIFICATIONS","SEARCH","WRITE_SETTINGS","WRITE_NOTIFICATION_ALERT","CONTROL_POWER","READ_CURRENT_CHANNEL","READ_RUNNING_APPS","READ_UPDATE_INFO","UPDATE_FROM_REMOTE_APP","READ_LGE_TV_INPUT_EVENTS","READ_TV_CURRENT_TIME"],"serial":"2f930e2d2cfe083771f68e4fe7bb07","vendorId":"com.lge"}}"""
    }
}
