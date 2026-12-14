package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException

/**
 * Generic UPnP MediaRenderer: volume + mute through RenderingControl, media push through AVTransport.
 * The fallback for any TV that advertises a DMR over SSDP (Panasonic, Philips Saphi, older sets), and the
 * transport mirroring uses for "play this URL". Panasonic Viera NRC keys ride on the same SOAP stack.
 */
class DlnaController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "dlna"
    private val panasonic = device.platform == "panasonic"
    override val supportedKeys: Set<RemoteKey> =
        if (panasonic) PANASONIC_KEYS.keys else setOf(RemoteKey.VOL_UP, RemoteKey.VOL_DOWN, RemoteKey.MUTE)

    val renderer: RenderingControl by lazy {
        val rc = device.extra["rcUrl"] ?: if (panasonic) "http://${device.host}:55000/dmr/control_0" else throw IOException("No RenderingControl URL known for this device")
        RenderingControl(rc, device.extra["avUrl"])
    }

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        try {
            refreshVolume()
            _state.value = LinkState.Connected
        } catch (e: Exception) {
            _state.value = LinkState.Failed(e.message ?: "Renderer not reachable")
            throw e
        }
    }

    override suspend fun refreshVolume() { _volume.value = VolumeState(renderer.volume(), 100, renderer.mute()) }
    override suspend fun setVolume(level: Int) { renderer.setVolume(level); refreshVolume() }
    override suspend fun setMute(muted: Boolean) { renderer.setMute(muted); refreshVolume() }

    override suspend fun sendKey(key: RemoteKey) {
        if (panasonic) {
            val code = PANASONIC_KEYS[key] ?: unsupported("Key ${key.label}")
            Soap.call("http://${device.host}:55000/nrc/control_0", "urn:panasonic-com:service:p00NetworkControl:1", "X_SendKey", listOf("X_KeyEvent" to code))
            return
        }
        when (key) {
            RemoteKey.VOL_UP -> setVolume(((_volume.value?.level ?: renderer.volume()) + 1).coerceAtMost(100))
            RemoteKey.VOL_DOWN -> setVolume(((_volume.value?.level ?: renderer.volume()) - 1).coerceAtLeast(0))
            RemoteKey.MUTE -> setMute(!renderer.mute())
            else -> unsupported("Key ${key.label}")
        }
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? = genericRead(binding.op())

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        if (binding.op() == "panasonicPicture") {
            Soap.call("http://${device.host}:55000/pac/control_0", "urn:panasonic-com:service:p00ProAVControlService:1", "X_SetPictureMode",
                listOf("X_PictureMode" to value.content))
            return
        }
        unsupported("Binding ${binding.op()}")
    }

    override suspend fun openUri(uri: String) = renderer.play(uri, "TV Studio", "video/mp2t")

    companion object {
        val PANASONIC_KEYS = mapOf(
            RemoteKey.POWER to "NRC_POWER-ONOFF", RemoteKey.UP to "NRC_UP-ONOFF", RemoteKey.DOWN to "NRC_DOWN-ONOFF",
            RemoteKey.LEFT to "NRC_LEFT-ONOFF", RemoteKey.RIGHT to "NRC_RIGHT-ONOFF", RemoteKey.OK to "NRC_ENTER-ONOFF",
            RemoteKey.BACK to "NRC_RETURN-ONOFF", RemoteKey.HOME to "NRC_HOME-ONOFF", RemoteKey.MENU to "NRC_MENU-ONOFF",
            RemoteKey.SETTINGS to "NRC_MENU-ONOFF", RemoteKey.INFO to "NRC_INFO-ONOFF", RemoteKey.EXIT to "NRC_CANCEL-ONOFF",
            RemoteKey.VOL_UP to "NRC_VOLUP-ONOFF", RemoteKey.VOL_DOWN to "NRC_VOLDOWN-ONOFF", RemoteKey.MUTE to "NRC_MUTE-ONOFF",
            RemoteKey.CH_UP to "NRC_CH_UP-ONOFF", RemoteKey.CH_DOWN to "NRC_CH_DOWN-ONOFF", RemoteKey.INPUT to "NRC_CHG_INPUT-ONOFF",
            RemoteKey.PLAY to "NRC_PLAY-ONOFF", RemoteKey.PAUSE to "NRC_PAUSE-ONOFF", RemoteKey.PLAY_PAUSE to "NRC_PLAY-ONOFF",
            RemoteKey.STOP to "NRC_STOP-ONOFF", RemoteKey.REWIND to "NRC_REW-ONOFF", RemoteKey.FAST_FORWARD to "NRC_FF-ONOFF",
            RemoteKey.RED to "NRC_RED-ONOFF", RemoteKey.GREEN to "NRC_GREEN-ONOFF", RemoteKey.YELLOW to "NRC_YELLOW-ONOFF", RemoteKey.BLUE to "NRC_BLUE-ONOFF",
            RemoteKey.GUIDE to "NRC_EPG-ONOFF", RemoteKey.CAPTIONS to "NRC_STTL-ONOFF", RemoteKey.ASPECT to "NRC_ASPECT-ONOFF",
            RemoteKey.HDMI1 to "NRC_HDMI1", RemoteKey.HDMI2 to "NRC_HDMI2", RemoteKey.HDMI3 to "NRC_HDMI3", RemoteKey.HDMI4 to "NRC_HDMI4",
            RemoteKey.NUM_0 to "NRC_D0-ONOFF", RemoteKey.NUM_1 to "NRC_D1-ONOFF", RemoteKey.NUM_2 to "NRC_D2-ONOFF", RemoteKey.NUM_3 to "NRC_D3-ONOFF",
            RemoteKey.NUM_4 to "NRC_D4-ONOFF", RemoteKey.NUM_5 to "NRC_D5-ONOFF", RemoteKey.NUM_6 to "NRC_D6-ONOFF", RemoteKey.NUM_7 to "NRC_D7-ONOFF",
            RemoteKey.NUM_8 to "NRC_D8-ONOFF", RemoteKey.NUM_9 to "NRC_D9-ONOFF",
        )
    }
}
