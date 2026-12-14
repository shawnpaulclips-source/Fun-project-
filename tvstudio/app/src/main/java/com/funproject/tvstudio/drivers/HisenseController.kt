package com.funproject.tvstudio.drivers

import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.io.IOException

/**
 * Hisense VIDAA RemoteNOW protocol: an MQTT broker on the TV at :36669. Older firmware accepts the
 * fixed service credentials in plaintext or plain TLS; newer firmware demands a client certificate
 * from the vendor app and refuses this driver (marked experimental in the matrix for that reason).
 * PIN authentication is triggered on first connect on firmware that requires it.
 */
class HisenseController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "hisense_mqtt"
    override val supportedKeys = KEYS.keys

    private var client: MqttClient? = null
    private val clientId get() = device.extra["mqttClient"] ?: "TVStudio"

    private fun topic(service: String, action: String) = "/remoteapp/tv/$service/$clientId/actions/$action"

    override suspend fun connect() = withContext(Dispatchers.IO) {
        _state.value = LinkState.Connecting
        var last: Exception? = null
        for (tls in listOf(true, false)) {
            try {
                val url = (if (tls) "ssl://" else "tcp://") + "${device.host}:36669"
                val c = MqttClient(url, clientId, MemoryPersistence())
                val opts = MqttConnectOptions().apply {
                    userName = "hisenseservice"
                    password = "multimqttservice".toCharArray()
                    connectionTimeout = 5
                    keepAliveInterval = 30
                    isCleanSession = true
                    if (tls) socketFactory = Net.tofuContext(store, "${device.id}:36669").first.socketFactory
                    setSSLHostnameVerifier { _, _ -> true }
                }
                c.setCallback(object : MqttCallback {
                    override fun connectionLost(cause: Throwable?) {
                        if (_state.value == LinkState.Connected) _state.value = LinkState.Failed("Connection lost: ${cause?.message}")
                    }
                    override fun messageArrived(topic: String, message: MqttMessage) = onMessage(topic, message.payload.decodeToString())
                    override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
                })
                c.connect(opts)
                c.subscribe("/remoteapp/mobile/#")
                client = c
                break
            } catch (e: Exception) { last = e }
        }
        if (client == null) {
            _state.value = LinkState.Failed("VIDAA broker refused the connection. Newer firmware requires the vendor app's client certificate. ${last?.message ?: ""}".trim())
            throw IOException(last)
        }
        publish(topic("ui_service", "gettvstate"), "")
        publish(topic("platform_service", "getvolume"), "")
        _state.value = LinkState.Connected
    }

    private fun onMessage(topic: String, payload: String) {
        when {
            topic.endsWith("volumechange") || topic.endsWith("getvolume") -> runCatching {
                val o = Net.json.parseToJsonElement(payload).jsonObject
                val v = o.str("volume_value")?.toIntOrNull() ?: return
                _volume.value = VolumeState(v, 100, false)
            }
            topic.contains("authentication") && !topic.endsWith("authenticationcode") ->
                _state.value = LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.PIN, "Enter the PIN", "Type the 4-digit code shown on the TV.", 4))
        }
    }

    override suspend fun submitPairing(input: String) = withContext(Dispatchers.IO) {
        publish(topic("ui_service", "authenticationcode"), """{"authNum":"${input.trim()}"}""")
        _state.value = LinkState.Connected
    }

    private fun publish(topic: String, payload: String) {
        val c = client ?: throw IOException("Not connected")
        c.publish(topic, MqttMessage(payload.toByteArray()).apply { qos = 0 })
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { client?.disconnect(); client?.close() }
        client = null
        _state.value = LinkState.Idle
    }

    override suspend fun sendKey(key: RemoteKey) = withContext(Dispatchers.IO) {
        publish(topic("remote_service", "sendkey"), KEYS[key] ?: unsupported("Key ${key.label}"))
    }

    override suspend fun setVolume(level: Int) = withContext(Dispatchers.IO) {
        publish(topic("platform_service", "changevolume"), level.coerceIn(0, 100).toString())
        _volume.value = (_volume.value ?: VolumeState(level)).copy(level = level)
    }

    override suspend fun setMute(muted: Boolean) = sendKey(RemoteKey.MUTE)

    override suspend fun read(binding: JsonObject): JsonPrimitive? = when (binding.op()) {
        "volume" -> _volume.value?.let { JsonPrimitive(it.level) }
        else -> null
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        unsupported("Binding ${binding.op()}")
    }

    companion object {
        val KEYS = mapOf(
            RemoteKey.POWER to "KEY_POWER", RemoteKey.UP to "KEY_UP", RemoteKey.DOWN to "KEY_DOWN", RemoteKey.LEFT to "KEY_LEFT",
            RemoteKey.RIGHT to "KEY_RIGHT", RemoteKey.OK to "KEY_OK", RemoteKey.BACK to "KEY_RETURNS", RemoteKey.HOME to "KEY_HOME",
            RemoteKey.MENU to "KEY_MENU", RemoteKey.SETTINGS to "KEY_MENU", RemoteKey.EXIT to "KEY_EXIT",
            RemoteKey.VOL_UP to "KEY_VOLUMEUP", RemoteKey.VOL_DOWN to "KEY_VOLUMEDOWN", RemoteKey.MUTE to "KEY_MUTE",
            RemoteKey.CH_UP to "KEY_CHANNELUP", RemoteKey.CH_DOWN to "KEY_CHANNELDOWN",
            RemoteKey.PLAY to "KEY_PLAY", RemoteKey.PAUSE to "KEY_PAUSE", RemoteKey.PLAY_PAUSE to "KEY_PLAY", RemoteKey.STOP to "KEY_STOP",
            RemoteKey.REWIND to "KEY_BACK", RemoteKey.FAST_FORWARD to "KEY_FORWARDS", RemoteKey.CAPTIONS to "KEY_SUBTITLE",
            RemoteKey.NUM_0 to "KEY_0", RemoteKey.NUM_1 to "KEY_1", RemoteKey.NUM_2 to "KEY_2", RemoteKey.NUM_3 to "KEY_3", RemoteKey.NUM_4 to "KEY_4",
            RemoteKey.NUM_5 to "KEY_5", RemoteKey.NUM_6 to "KEY_6", RemoteKey.NUM_7 to "KEY_7", RemoteKey.NUM_8 to "KEY_8", RemoteKey.NUM_9 to "KEY_9",
        )
    }
}
