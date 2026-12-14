package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.Net.getText
import com.funproject.tvstudio.core.Net.send
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URLEncoder

/**
 * Roku External Control Protocol, http://<tv>:8060. No pairing. Roku OS 11+ gates ECP behind
 * Settings › System › Advanced system settings › Control by mobile apps; a 403 means it's off or Limited.
 */
class RokuController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "roku"
    override val supportsApps = true
    override val supportsText = true
    override val supportedKeys = KEYS.keys

    private val base get() = "http://${device.host}:8060"

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try {
            Net.plain.getText("$base/query/device-info")
            _state.value = LinkState.Connected
        } catch (e: IOException) {
            val msg = if (e.message?.contains("403") == true)
                "Roku refused control. On the TV: Settings › System › Advanced system settings › Control by mobile apps › Enabled."
            else e.message ?: "Roku not reachable on 8060"
            _state.value = LinkState.Failed(msg)
            throw IOException(msg, e)
        }
    }

    private suspend fun post(path: String) {
        val (code, _) = Net.plain.send("POST", "$base$path", allowError = true)
        if (code == 403) throw IOException("Roku refused the command (Control by mobile apps is Limited or Disabled)")
        if (code >= 400) throw IOException("Roku HTTP $code for $path")
    }

    override suspend fun sendKey(key: RemoteKey) = post("/keypress/${KEYS[key] ?: unsupported("Key ${key.label}")}")

    override suspend fun sendText(text: String) {
        text.forEach { c -> post("/keypress/Lit_${URLEncoder.encode(c.toString(), "UTF-8")}") }
    }

    override suspend fun apps(): List<TvApp> {
        val xml = Net.plain.getText("$base/query/apps")
        return Regex("""<app id="([^"]+)"[^>]*>([^<]*)</app>""").findAll(xml).map {
            TvApp(it.groupValues[1], Soap.xmlUnescape(it.groupValues[2]), "$base/query/icon/${it.groupValues[1]}")
        }.toList().sortedBy { it.name.lowercase() }
    }

    override suspend fun launchApp(app: TvApp) = post("/launch/${app.id}")

    override suspend fun openUri(uri: String) {
        when {
            uri.startsWith("roku-install:") -> post("/install/${uri.removePrefix("roku-install:")}")
            uri.startsWith("roku-launch:") -> post("/launch/${uri.removePrefix("roku-launch:")}")
            else -> unsupported("Opening links")
        }
    }

    override suspend fun setMute(muted: Boolean) = sendKey(RemoteKey.MUTE)

    override suspend fun read(binding: JsonObject): JsonPrimitive? = null

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        when (binding.op()) {
            "volumeStep" -> sendKey(if (value.content == "up") RemoteKey.VOL_UP else RemoteKey.VOL_DOWN)
            "mute" -> sendKey(RemoteKey.MUTE)
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun info(): Map<String, String> {
        val xml = Net.plain.getText("$base/query/device-info")
        fun tag(t: String) = Regex("<$t>([^<]*)</$t>").find(xml)?.groupValues?.get(1)
        return linkedMapOf<String, String>().apply {
            put("host", device.host)
            tag("friendly-model-name")?.let { put("model", it) }
            tag("model-number")?.let { put("model number", it) }
            tag("software-version")?.let { put("firmware", it) }
            (tag("wifi-mac") ?: tag("ethernet-mac"))?.let { put("mac", it) }
            tag("is-tv")?.let { put("tv", it) }
        }
    }

    companion object {
        val KEYS = mapOf(
            RemoteKey.POWER to "Power", RemoteKey.POWER_ON to "PowerOn", RemoteKey.POWER_OFF to "PowerOff",
            RemoteKey.UP to "Up", RemoteKey.DOWN to "Down", RemoteKey.LEFT to "Left", RemoteKey.RIGHT to "Right",
            RemoteKey.OK to "Select", RemoteKey.BACK to "Back", RemoteKey.HOME to "Home", RemoteKey.INFO to "Info",
            RemoteKey.SETTINGS to "Info", RemoteKey.VOL_UP to "VolumeUp", RemoteKey.VOL_DOWN to "VolumeDown", RemoteKey.MUTE to "VolumeMute",
            RemoteKey.CH_UP to "ChannelUp", RemoteKey.CH_DOWN to "ChannelDown",
            RemoteKey.PLAY_PAUSE to "Play", RemoteKey.PLAY to "Play", RemoteKey.PAUSE to "Play",
            RemoteKey.REWIND to "Rev", RemoteKey.FAST_FORWARD to "Fwd",
            RemoteKey.INPUT to "InputTuner", RemoteKey.HDMI1 to "InputHDMI1", RemoteKey.HDMI2 to "InputHDMI2",
            RemoteKey.HDMI3 to "InputHDMI3", RemoteKey.HDMI4 to "InputHDMI4",
        )
    }
}
