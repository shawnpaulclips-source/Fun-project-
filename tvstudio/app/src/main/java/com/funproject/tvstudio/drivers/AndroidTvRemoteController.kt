package com.funproject.tvstudio.drivers

import android.util.Base64
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.UnsupportedOp
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.Net
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.core.TofuTrustManager
import com.funproject.tvstudio.core.hexToBytes
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLSocket

/**
 * Android TV Remote Service v2 — what the Google TV phone remote uses. Works on every Google TV and
 * Android TV build (Sony, TCL, Hisense, Philips, Chromecast with Google TV, Google TV Streamer).
 * Pairing on :6467 (polo protocol, 6-hex-digit code on screen), control on :6466 with the same client
 * certificate. Gives keys, app links, power state and pushed volume; no picture/sound settings.
 */
class AndroidTvRemoteController(device: DeviceRecord, store: SecureStore) : BaseController(device, store) {
    override val driverId = "atv_remote"
    override val supportsApps = true
    override val supportsText = true
    override val supportedKeys = KEYCODES.keys

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: SSLSocket? = null
    private var out: OutputStream? = null
    private var reader: Job? = null
    private var pairSocket: SSLSocket? = null
    private var pairTrust: TofuTrustManager? = null
    private val writeLock = Any()
    private var watchdog: Job? = null
    @Volatile private var lastRx = 0L

    @Volatile var isOn: Boolean? = null
        private set

    // ---- client certificate ----

    private fun identity(): Pair<PrivateKey, X509Certificate> {
        val k = store.get("atv:key"); val c = store.get("atv:cert")
        if (k != null && c != null) {
            val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.decode(k, Base64.NO_WRAP)))
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(Base64.decode(c, Base64.NO_WRAP).inputStream()) as X509Certificate
            return key to cert
        }
        val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name("CN=atvremote/TV Studio")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 10L * 365 * 86_400_000L), name, kp.public)
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        store.put("atv:key", Base64.encodeToString(kp.private.encoded, Base64.NO_WRAP))
        store.put("atv:cert", Base64.encodeToString(cert.encoded, Base64.NO_WRAP))
        return kp.private to cert
    }

    private fun open(port: Int): Pair<SSLSocket, TofuTrustManager> {
        val (key, cert) = identity()
        val ks = KeyStore.getInstance("PKCS12").apply { load(null); setKeyEntry("me", key, KS_PASS, arrayOf(cert)) }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, KS_PASS) }
        val (ctx, tm) = Net.tofuContext(store, "${device.id}:atv", kmf.keyManagers)
        val raw = java.net.Socket(java.net.Proxy.NO_PROXY)
        raw.connect(InetSocketAddress(device.host, port), 4_000)
        val s = ctx.socketFactory.createSocket(raw, device.host, port, true) as SSLSocket
        s.soTimeout = 0
        s.startHandshake()
        return s to tm
    }

    // ---- connect / pair ----

    override suspend fun connect() {
        _state.value = LinkState.Connecting
        closeLinks()
        try {
            if (cred("paired") == null) { startPairing(); return }
            try {
                withContext(Dispatchers.IO) { startRemote() }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                closeLinks()
                // TV off or unreachable: keep the pairing and report it. Anything else (handshake refused,
                // socket closed straight after TLS, no answer to configure) means the TV no longer knows
                // our certificate, typically after a reset or update: pair again with a fresh code.
                if (unreachable(e)) throw e
                clearCreds()
                startPairing()
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) { _state.value = LinkState.Idle; throw e }
            if (_state.value !is LinkState.NeedsPairing) _state.value = LinkState.Failed(
                if (unreachable(e)) "${device.name} isn't answering on the remote port (6466). Is it switched on and on this Wi-Fi?"
                else e.message ?: "Android TV remote service refused the connection"
            )
            throw e
        }
    }

    private fun unreachable(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            if (t is java.net.ConnectException || t is java.net.NoRouteToHostException || t is java.net.UnknownHostException ||
                t is kotlinx.coroutines.TimeoutCancellationException ||
                (t is java.net.SocketTimeoutException && t.message?.contains("connect", true) == true)) return true
            t = t.cause
        }
        return false
    }

    private fun closeLinks() {
        reader?.cancel(); reader = null
        watchdog?.cancel(); watchdog = null
        runCatching { socket?.close() }; socket = null; out = null
        runCatching { pairSocket?.close() }; pairSocket = null
    }

    private suspend fun startPairing() = withContext(Dispatchers.IO) {
        // The code typed on the phone proves the TV's key (it's hashed into the secret), so a new
        // pairing may replace whatever certificate was pinned before.
        store.remove("pin:${device.id}:atv")
        val (s, tm) = open(6467)
        s.soTimeout = 10_000
        pairSocket = s; pairTrust = tm
        val o = s.outputStream; val i = s.inputStream
        sendPolo(o) { message(10) { string(1, "atvremote"); string(2, "TV Studio") } }
        expectPolo(i, 11)
        sendPolo(o) {
            message(20) {
                message(1) { varint(1, 3); varint(2, 6) }
                varint(3, 1)
            }
        }
        expectPolo(i, 20)
        sendPolo(o) {
            message(30) {
                message(1) { varint(1, 3); varint(2, 6) }
                varint(2, 1)
            }
        }
        expectPolo(i, 31)
        _state.value = LinkState.NeedsPairing(PairingPrompt(PairingPrompt.Kind.PIN, "Enter the code", "Type the 6-character code shown on the TV.", 6))
    }

    override suspend fun submitPairing(input: String) = withContext(Dispatchers.IO) {
        val code = input.trim().uppercase()
        if (code.length != 6 || !code.all { it.isDigit() || it in 'A'..'F' }) throw UnsupportedOp("The code is 6 characters, using only 0-9 and A-F")
        val s = pairSocket?.takeIf { !it.isClosed }
        if (s == null) { startPairing(); throw UnsupportedOp("That code expired. The TV is showing a new one now.") }
        val serverCert = pairTrust?.lastLeaf ?: run { startPairing(); throw UnsupportedOp("Pairing restarted. Enter the new code on the TV.") }
        val (_, clientCert) = identity()
        val c = clientCert.publicKey as RSAPublicKey
        val sv = serverCert.publicKey as RSAPublicKey
        val md = MessageDigest.getInstance("SHA-256")
        md.update(unsigned(c.modulus)); md.update(unsigned(c.publicExponent))
        md.update(unsigned(sv.modulus)); md.update(unsigned(sv.publicExponent))
        md.update(code.substring(2).hexToBytes())
        val hash = md.digest()
        if ((hash[0].toInt() and 0xFF) != code.substring(0, 2).toInt(16)) throw UnsupportedOp("That code doesn't match what the TV shows. Check each character and try again.")
        try {
            s.soTimeout = 10_000
            sendPolo(s.outputStream) { message(40) { bytes(1, hash) } }
            expectPolo(s.inputStream, 41)
        } catch (e: Exception) {
            // The TV drops the pairing session on timeout or after a rejected secret: get a fresh code up.
            runCatching { s.close() }; pairSocket = null
            startPairing()
            throw UnsupportedOp("The TV didn't accept that code (${e.message ?: "session closed"}). A new code is on the TV now.")
        }
        runCatching { s.close() }
        pairSocket = null
        saveCred("paired", "1")
        _state.value = LinkState.Connecting
        try { startRemote() } catch (e: Exception) {
            _state.value = LinkState.Failed("Paired, but the remote connection failed: ${e.message}")
            throw e
        }
    }

    private fun unsigned(b: BigInteger): ByteArray {
        val raw = b.toByteArray()
        var i = 0
        while (i < raw.size - 1 && raw[i] == 0.toByte()) i++
        return raw.copyOfRange(i, raw.size)
    }

    private fun sendPolo(o: OutputStream, body: ProtoWriter.() -> Unit) {
        val msg = ProtoWriter().varint(1, 2).varint(2, 200).apply(body).toByteArray()
        ProtoWriter.frame(o, msg)
    }

    private fun expectPolo(i: InputStream, field: Int): ProtoMessage {
        val m = ProtoMessage.parse(ProtoWriter.readFrame(i))
        val status = m.int(2) ?: 0
        if (status != 200) throw IOException("TV rejected pairing (status $status)")
        if (!m.has(field)) throw IOException("Unexpected pairing message")
        return m
    }

    private suspend fun startRemote() {
        val (s, _) = open(6466)
        socket = s; out = s.outputStream
        val started = CompletableDeferred<Unit>()
        reader?.cancel()
        lastRx = System.currentTimeMillis()
        reader = scope.launch {
            try {
                val inp = s.inputStream
                while (true) {
                    val m = ProtoMessage.parse(ProtoWriter.readFrame(inp))
                    lastRx = System.currentTimeMillis()
                    handle(m, started)
                }
            } catch (e: Exception) {
                if (!started.isCompleted) started.completeExceptionally(e)
                lost(s, "Connection lost: ${e.message ?: "closed by the TV"}")
            }
        }
        withTimeout(8_000) { started.await() }
        _state.value = LinkState.Connected
        // The TV pings every few seconds. Silence means it slept or left the network without closing
        // the socket; mark the link lost so the next key press reconnects instead of writing into the void.
        watchdog?.cancel()
        watchdog = scope.launch {
            while (true) {
                delay(5_000)
                if (socket !== s) break
                if (System.currentTimeMillis() - lastRx > SILENCE_MS) { lost(s, "The TV stopped answering"); break }
            }
        }
    }

    private fun lost(s: SSLSocket, why: String) {
        if (socket !== s) return
        runCatching { s.close() }
        socket = null; out = null
        if (_state.value == LinkState.Connected || _state.value == LinkState.Connecting) _state.value = LinkState.Failed(why)
    }

    private fun handle(m: ProtoMessage, started: CompletableDeferred<Unit>) {
        when {
            m.has(1) -> send {
                message(1) {
                    varint(1, FEATURES)
                    message(2) { string(1, "TV Studio"); string(2, "TV Studio"); varint(3, 1); string(4, "1"); string(5, "atvremote"); string(6, "1.0.0") }
                }
            }
            m.has(2) -> { send { message(2) { varint(1, FEATURES) } }; started.complete(Unit) }
            m.has(8) -> send { message(9) { varint(1, m.msg(8)?.long(1) ?: 0) } }
            m.has(40) -> { isOn = m.msg(40)?.long(1) == 1L; started.complete(Unit) }
            m.has(50) -> m.msg(50)?.let { v ->
                _volume.value = VolumeState(v.int(7) ?: 0, v.int(6) ?: 100, v.long(8) == 1L, stepOnly = true)
            }
        }
    }

    private fun send(body: ProtoWriter.() -> Unit) {
        val o = out ?: throw IOException("Not connected")
        val s = socket
        try {
            synchronized(writeLock) { ProtoWriter.frame(o, ProtoWriter().apply(body).toByteArray()) }
        } catch (e: IOException) {
            s?.let { lost(it, "Connection lost: ${e.message}") }
            throw e
        }
    }

    override suspend fun disconnect() {
        closeLinks()
        _state.value = LinkState.Idle
    }

    fun close() { scope.cancel() }

    // ---- commands ----

    private suspend fun keycode(code: Int) = withContext(Dispatchers.IO) {
        send { message(10) { varint(1, code.toLong()); varint(2, 3) } }
    }

    override suspend fun sendKey(key: RemoteKey) = keycode(KEYCODES[key] ?: unsupported("Key ${key.label}"))

    override suspend fun sendText(text: String) {
        for (ch in text) {
            val code = when (ch) {
                in 'a'..'z' -> 29 + (ch - 'a')
                in 'A'..'Z' -> 29 + (ch - 'A')
                in '0'..'9' -> 7 + (ch - '0')
                ' ' -> 62
                '.' -> 56
                ',' -> 55
                '-' -> 69
                '@' -> 77
                '/' -> 76
                '\n' -> 66
                else -> continue
            }
            keycode(code)
            delay(25)
        }
    }

    override suspend fun apps(): List<TvApp> = POPULAR_APPS

    override suspend fun launchApp(app: TvApp) = openUri(app.extra["link"] ?: app.id)

    override suspend fun openUri(uri: String) = withContext(Dispatchers.IO) {
        send { message(90) { string(1, uri) } }
    }

    override suspend fun setVolume(level: Int) = stepVolumeTo(level)
    override suspend fun setMute(muted: Boolean) {
        if (_volume.value?.muted != muted) sendKey(RemoteKey.MUTE)
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? = when (binding.op()) {
        "volume" -> _volume.value?.let { JsonPrimitive(it.level) }
        "mute" -> _volume.value?.let { JsonPrimitive(it.muted) }
        else -> null
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        when (binding.op()) {
            "key" -> sendKey(RemoteKey.parse(binding.str("key")!!) ?: unsupported("key"))
            "applink" -> openUri(binding.str("uri")!!)
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun info(): Map<String, String> = linkedMapOf(
        "host" to device.host,
        "protocol" to "Android TV Remote v2",
        "power" to when (isOn) { true -> "on"; false -> "standby"; null -> "unknown" },
    )

    companion object {
        /** PING | KEY | IME | POWER | VOLUME | APP_LINK, as the Google TV app announces. */
        const val FEATURES = 622L
        const val SILENCE_MS = 20_000L
        private val KS_PASS = "atvremote".toCharArray()

        val KEYCODES = mapOf(
            RemoteKey.POWER to 26, RemoteKey.POWER_ON to 224, RemoteKey.POWER_OFF to 223,
            RemoteKey.UP to 19, RemoteKey.DOWN to 20, RemoteKey.LEFT to 21, RemoteKey.RIGHT to 22, RemoteKey.OK to 23,
            RemoteKey.BACK to 4, RemoteKey.HOME to 3, RemoteKey.MENU to 82, RemoteKey.SETTINGS to 176, RemoteKey.INFO to 165,
            RemoteKey.EXIT to 4,
            RemoteKey.VOL_UP to 24, RemoteKey.VOL_DOWN to 25, RemoteKey.MUTE to 164,
            RemoteKey.CH_UP to 166, RemoteKey.CH_DOWN to 167, RemoteKey.INPUT to 178,
            RemoteKey.PLAY_PAUSE to 85, RemoteKey.PLAY to 126, RemoteKey.PAUSE to 127, RemoteKey.STOP to 86,
            RemoteKey.REWIND to 89, RemoteKey.FAST_FORWARD to 90,
            RemoteKey.RED to 183, RemoteKey.GREEN to 184, RemoteKey.YELLOW to 185, RemoteKey.BLUE to 186,
            RemoteKey.GUIDE to 172, RemoteKey.CAPTIONS to 175,
            RemoteKey.HDMI1 to 243, RemoteKey.HDMI2 to 244, RemoteKey.HDMI3 to 245, RemoteKey.HDMI4 to 246,
            RemoteKey.NUM_0 to 7, RemoteKey.NUM_1 to 8, RemoteKey.NUM_2 to 9, RemoteKey.NUM_3 to 10, RemoteKey.NUM_4 to 11,
            RemoteKey.NUM_5 to 12, RemoteKey.NUM_6 to 13, RemoteKey.NUM_7 to 14, RemoteKey.NUM_8 to 15, RemoteKey.NUM_9 to 16,
        )

        /** The remote protocol can't enumerate installed apps; these app links open them (or their store page). */
        val POPULAR_APPS = listOf(
            TvApp("youtube", "YouTube", extra = mapOf("link" to "https://www.youtube.com")),
            TvApp("netflix", "Netflix", extra = mapOf("link" to "https://www.netflix.com/title")),
            TvApp("primevideo", "Prime Video", extra = mapOf("link" to "https://app.primevideo.com")),
            TvApp("disney", "Disney+", extra = mapOf("link" to "https://www.disneyplus.com")),
            TvApp("max", "Max", extra = mapOf("link" to "https://play.max.com")),
            TvApp("spotify", "Spotify", extra = mapOf("link" to "spotify://")),
            TvApp("twitch", "Twitch", extra = mapOf("link" to "twitch://home")),
            TvApp("plex", "Plex", extra = mapOf("link" to "plex://")),
            TvApp("playstore", "Play Store", extra = mapOf("link" to "market://search?q=")),
        )
    }
}
