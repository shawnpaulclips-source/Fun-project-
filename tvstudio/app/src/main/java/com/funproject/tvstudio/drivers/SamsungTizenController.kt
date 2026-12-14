package com.funproject.tvstudio.drivers

import android.util.Base64
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import com.funproject.tvstudio.core.Net.send
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException

/**
 * Samsung Tizen (2016+) remote over wss://:8002/api/v2/channels/samsung.remote.control.
 * The TV shows an Allow/Deny prompt on first connect and returns a token in ms.channel.connect.
 * Volume read/write goes through the TV's DLNA RenderingControl on :9197 (Tizen DMR).
 * Picture/sound modes are not exposed locally; they ride the SmartThings driver.
 */
class SamsungTizenController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "samsung_tizen"
    override val supportsApps = true
    override val supportsText = true
    override val supportedKeys = KEYS.keys

    private var ws: WebSocket? = null
    private var appsWaiter: CompletableDeferred<JsonArray>? = null
    private var dmr: RenderingControl? = null

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        val name = Base64.encodeToString("TV Studio".toByteArray(), Base64.NO_WRAP)
        val token = cred("token")
        val url = "wss://${device.host}:8002/api/v2/channels/samsung.remote.control?name=$name" + (token?.let { "&token=$it" } ?: "")
        val ready = CompletableDeferred<Unit>()
        val client = Net.tofu(store, "${device.id}:8002")
        ws?.cancel(); ws = null
        ws = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                // A valid token answers ms.channel.connect at once. No answer means the TV is showing
                // its Allow prompt (first pairing, or it dropped our token after a reset/update).
                promptJob = scope.launch {
                    delay(if (token == null) 0 else 1_500)
                    if (!ready.isCompleted) _state.value = LinkState.NeedsPairing(
                        PairingPrompt(PairingPrompt.Kind.ACCEPT_ON_TV, "Allow on your TV", "Choose Allow on the TV to let TV Studio control it.")
                    )
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val o = runCatching { Net.json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                when (o.str("event")) {
                    "ms.channel.connect" -> {
                        (o["data"] as? JsonObject)?.str("token")?.let { saveCred("token", it) }
                        ready.complete(Unit)
                    }
                    "ms.channel.unauthorized" -> {
                        clearCreds()
                        ready.completeExceptionally(IOException("The TV denied access. Allow TV Studio under Settings › General › External Device Manager › Device Connection Manager."))
                    }
                    "ms.channel.timeOut" -> ready.completeExceptionally(IOException("Nobody answered the prompt on the TV"))
                    "ed.installedApp.get" -> {
                        val data = (o["data"] as? JsonObject)?.get("data") as? JsonArray
                        appsWaiter?.complete(data ?: JsonArray(emptyList()))
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ready.completeExceptionally(t)
                dropped(webSocket, "Connection lost: ${t.message ?: "socket error"}")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                ready.completeExceptionally(IOException("The TV closed the connection"))
                dropped(webSocket, "The TV closed the connection")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped(webSocket, "The TV closed the connection")
        })
        try {
            withTimeout(45_000) { ready.await() }
            promptJob?.cancel()
        } catch (t: Throwable) {
            promptJob?.cancel()
            ws?.cancel(); ws = null
            _state.value = LinkState.Failed(t.message ?: "Could not connect on port 8002")
            throw t
        }
        dmr = RenderingControl(device.extra["rcUrl"] ?: "http://${device.host}:9197/upnp/control/RenderingControl1", device.extra["avUrl"])
        _state.value = LinkState.Connected
        runCatching { refreshVolume() }
    }

    override suspend fun disconnect() { val w = ws; ws = null; w?.close(1000, null); _state.value = LinkState.Idle }

    private var promptJob: kotlinx.coroutines.Job? = null
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /** Socket gone: forget it so the next command reconnects with the saved token. */
    private fun dropped(w: WebSocket, why: String) {
        if (ws !== w) return
        ws = null
        if (_state.value == LinkState.Connected) _state.value = LinkState.Failed(why)
    }

    private fun emit(obj: JsonObject) {
        val s = ws ?: throw IOException("Not connected")
        if (!s.send(obj.toString())) throw IOException("Socket closed")
    }

    override suspend fun sendKey(key: RemoteKey) {
        val code = KEYS[key] ?: unsupported("Key ${key.label}")
        emit(buildJsonObject {
            put("method", "ms.remote.control")
            putJsonObject("params") {
                put("Cmd", "Click"); put("DataOfCmd", code); put("Option", "false"); put("TypeOfRemote", "SendRemoteKey")
            }
        })
    }

    override suspend fun sendText(text: String) {
        emit(buildJsonObject {
            put("method", "ms.remote.control")
            putJsonObject("params") {
                put("Cmd", Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP))
                put("DataOfCmd", "base64"); put("TypeOfRemote", "SendInputString")
            }
        })
        emit(buildJsonObject { put("method", "ms.remote.control"); putJsonObject("params") { put("TypeOfRemote", "SendInputEnd") } })
    }

    override suspend fun apps(): List<TvApp> {
        val waiter = CompletableDeferred<JsonArray>().also { appsWaiter = it }
        emit(buildJsonObject {
            put("method", "ms.channel.emit")
            putJsonObject("params") { put("event", "ed.installedApp.get"); put("to", "host") }
        })
        val arr = withTimeout(6_000) { waiter.await() }
        return arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            TvApp(o.str("appId") ?: return@mapNotNull null, o.str("name") ?: o.str("appId")!!, o.str("icon")?.let { "http://${device.host}:8001/api/v2/applications/${o.str("appId")}/icon" })
        }.sortedBy { it.name.lowercase() }
    }

    override suspend fun launchApp(app: TvApp) {
        val (code, _) = Net.plain.send("POST", "http://${device.host}:8001/api/v2/applications/${app.id}", allowError = true)
        if (code >= 400) emit(buildJsonObject {
            put("method", "ms.channel.emit")
            putJsonObject("params") {
                put("event", "ed.apps.launch"); put("to", "host")
                putJsonObject("data") { put("appId", app.id); put("action_type", "NATIVE_LAUNCH") }
            }
        })
    }

    override suspend fun openUri(uri: String) {
        emit(buildJsonObject {
            put("method", "ms.channel.emit")
            putJsonObject("params") {
                put("event", "ed.apps.launch"); put("to", "host")
                putJsonObject("data") {
                    if (uri.startsWith("tizenapp:")) {
                        put("appId", uri.removePrefix("tizenapp:").substringBefore('?'))
                        put("action_type", "DEEP_LINK")
                        uri.substringAfter('?', "").takeIf { it.isNotEmpty() }?.let { put("metaTag", it) }
                    } else {
                        put("appId", "org.tizen.browser"); put("action_type", "NATIVE_LAUNCH"); put("metaTag", uri)
                    }
                }
            }
        })
    }

    override suspend fun refreshVolume() {
        val r = dmr ?: return
        _volume.value = VolumeState(r.volume(), 100, r.mute())
    }

    override suspend fun setVolume(level: Int) { (dmr ?: unsupported("Volume")).setVolume(level); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { (dmr ?: unsupported("Mute")).setMute(muted); refreshVolume() }

    override suspend fun read(binding: JsonObject): JsonPrimitive? = genericRead(binding.op())

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (!genericWrite(binding.op(), value)) unsupported("Binding ${binding.op()}")
    }

    override suspend fun info(): Map<String, String> {
        val out = linkedMapOf("host" to device.host)
        runCatching { Net.json.parseToJsonElement(Net.plain.getText("http://${device.host}:8001/api/v2/")).jsonObject }.getOrNull()?.let { root ->
            val d = root["device"] as? JsonObject ?: return@let
            d.str("modelName")?.let { out["model"] = it }
            d.str("model")?.let { out["platform"] = it }
            d.str("wifiMac")?.let { out["mac"] = it }
            d.str("firmwareVersion")?.let { out["firmware"] = it }
            d.str("FrameTVSupport")?.let { out["frame"] = it }
        }
        return out
    }

    companion object {
        val KEYS = mapOf(
            RemoteKey.POWER to "KEY_POWER", RemoteKey.POWER_OFF to "KEY_POWEROFF",
            RemoteKey.UP to "KEY_UP", RemoteKey.DOWN to "KEY_DOWN", RemoteKey.LEFT to "KEY_LEFT", RemoteKey.RIGHT to "KEY_RIGHT",
            RemoteKey.OK to "KEY_ENTER", RemoteKey.BACK to "KEY_RETURN", RemoteKey.HOME to "KEY_HOME", RemoteKey.MENU to "KEY_MENU",
            RemoteKey.SETTINGS to "KEY_MENU", RemoteKey.INFO to "KEY_INFO", RemoteKey.EXIT to "KEY_EXIT",
            RemoteKey.VOL_UP to "KEY_VOLUP", RemoteKey.VOL_DOWN to "KEY_VOLDOWN", RemoteKey.MUTE to "KEY_MUTE",
            RemoteKey.CH_UP to "KEY_CHUP", RemoteKey.CH_DOWN to "KEY_CHDOWN", RemoteKey.INPUT to "KEY_SOURCE",
            RemoteKey.PLAY to "KEY_PLAY", RemoteKey.PAUSE to "KEY_PAUSE", RemoteKey.PLAY_PAUSE to "KEY_PLAY", RemoteKey.STOP to "KEY_STOP",
            RemoteKey.REWIND to "KEY_REWIND", RemoteKey.FAST_FORWARD to "KEY_FF",
            RemoteKey.RED to "KEY_RED", RemoteKey.GREEN to "KEY_GREEN", RemoteKey.YELLOW to "KEY_YELLOW", RemoteKey.BLUE to "KEY_CYAN",
            RemoteKey.GUIDE to "KEY_GUIDE", RemoteKey.CAPTIONS to "KEY_CAPTION", RemoteKey.PICTURE_MODE to "KEY_PMODE",
            RemoteKey.ASPECT to "KEY_PICTURE_SIZE",
            RemoteKey.HDMI1 to "KEY_HDMI1", RemoteKey.HDMI2 to "KEY_HDMI2", RemoteKey.HDMI3 to "KEY_HDMI3", RemoteKey.HDMI4 to "KEY_HDMI4",
            RemoteKey.NUM_0 to "KEY_0", RemoteKey.NUM_1 to "KEY_1", RemoteKey.NUM_2 to "KEY_2", RemoteKey.NUM_3 to "KEY_3", RemoteKey.NUM_4 to "KEY_4",
            RemoteKey.NUM_5 to "KEY_5", RemoteKey.NUM_6 to "KEY_6", RemoteKey.NUM_7 to "KEY_7", RemoteKey.NUM_8 to "KEY_8", RemoteKey.NUM_9 to "KEY_9",
        )
    }
}
