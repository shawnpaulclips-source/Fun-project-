package com.funproject.tvstudio.control

import android.content.Context
import com.funproject.tvstudio.capability.CapabilityRepository
import com.funproject.tvstudio.capability.ResolvedTweak
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.device.DeviceStore
import com.funproject.tvstudio.drivers.AdbController
import com.funproject.tvstudio.drivers.AndroidTvRemoteController
import com.funproject.tvstudio.drivers.BoseController
import com.funproject.tvstudio.drivers.DenonController
import com.funproject.tvstudio.drivers.DlnaController
import com.funproject.tvstudio.drivers.HisenseController
import com.funproject.tvstudio.drivers.LgSoundbarController
import com.funproject.tvstudio.drivers.LgWebOsController
import com.funproject.tvstudio.drivers.OnkyoController
import com.funproject.tvstudio.drivers.PhilipsController
import com.funproject.tvstudio.drivers.RokuController
import com.funproject.tvstudio.drivers.SamsungTizenController
import com.funproject.tvstudio.drivers.SmartThingsController
import com.funproject.tvstudio.drivers.SonosController
import com.funproject.tvstudio.drivers.SonyAudioController
import com.funproject.tvstudio.drivers.SonyBraviaController
import com.funproject.tvstudio.drivers.VizioController
import com.funproject.tvstudio.drivers.YamahaController
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/** Owns every live transport and routes capability bindings, keys and volume to the right one. */
class Hub(
    private val context: Context,
    val store: SecureStore,
    val devices: DeviceStore,
    val caps: CapabilityRepository,
) {
    private val live = ConcurrentHashMap<String, DeviceController>()

    fun create(driver: String, d: DeviceRecord): DeviceController = when (driver) {
        "lg_webos" -> LgWebOsController(d, store)
        "samsung_tizen" -> SamsungTizenController(d, store)
        "smartthings" -> SmartThingsController(d, store)
        "roku" -> RokuController(d, store)
        "sony_bravia" -> SonyBraviaController(d, store)
        "vizio" -> VizioController(d, store)
        "philips_jointspace" -> PhilipsController(d, store)
        "atv_remote" -> AndroidTvRemoteController(d, store)
        "adb" -> AdbController(d, store, context)
        "dlna" -> DlnaController(d, store)
        "hisense_mqtt" -> HisenseController(d, store)
        "sonos" -> SonosController(d, store)
        "denon" -> DenonController(d, store)
        "yamaha_yxc" -> YamahaController(d, store)
        "onkyo_eiscp" -> OnkyoController(d, store)
        "sony_audio" -> SonyAudioController(d, store)
        "lg_temescal" -> LgSoundbarController(d, store)
        "bose_soundtouch" -> BoseController(d, store)
        else -> throw IllegalArgumentException("Unknown driver $driver")
    }

    /** Drivers that are switched on for a device: the platform's primary plus any optional ones enabled. */
    fun activeDrivers(d: DeviceRecord): List<String> {
        val all = caps.platform(d.platform)?.drivers ?: return emptyList()
        return listOf(all.first()) + all.drop(1).filter { it in d.enabledDrivers }
    }

    fun optionalDrivers(d: DeviceRecord): List<String> = caps.platform(d.platform)?.drivers?.drop(1).orEmpty()

    fun controller(d: DeviceRecord, driver: String): DeviceController =
        live.getOrPut("${d.id}/$driver") { create(driver, d) }

    fun primary(d: DeviceRecord): DeviceController? = activeDrivers(d).firstOrNull()?.let { controller(d, it) }

    fun all(d: DeviceRecord): List<DeviceController> = activeDrivers(d).map { controller(d, it) }

    /** Rebuild controllers for a device after its record changed (host, drivers). */
    suspend fun reset(d: DeviceRecord) {
        live.keys.filter { it.startsWith("${d.id}/") }.forEach { k ->
            live.remove(k)?.let { c -> runCatching { c.disconnect() }; (c as? AndroidTvRemoteController)?.close() }
        }
    }

    suspend fun forget(d: DeviceRecord) {
        reset(d)
        store.remove("cred:${d.id}:")
        store.remove("pin:${d.id}:")
        devices.remove(d.id)
    }

    private val linkLocks = ConcurrentHashMap<String, Mutex>()

    /**
     * Make sure [c] is connected, reconnecting with its saved credentials if the link dropped.
     * Concurrent callers (a held volume key) share one reconnect. A transport waiting for a code
     * or an on-screen Allow is never restarted from here: that would throw away the code on screen.
     */
    suspend fun ensure(c: DeviceController): DeviceController {
        if (c.state.value == LinkState.Connected) return c
        pairingGuard(c)
        linkLocks.getOrPut("${c.device.id}/${c.driverId}") { Mutex() }.withLock {
            if (c.state.value == LinkState.Connected) return c
            pairingGuard(c)
            c.connect()
        }
        pairingGuard(c)
        if (c.state.value != LinkState.Connected) throw java.io.IOException((c.state.value as? LinkState.Failed)?.message ?: "${c.device.name} isn't answering")
        return c
    }

    private fun pairingGuard(c: DeviceController) {
        if (c.state.value is LinkState.NeedsPairing) throw UnsupportedOp("Finish pairing ${c.device.name} first: enter the code or press Allow on the TV")
    }

    /**
     * Run [block] on a live link. If it fails because the socket went stale (TV slept, Wi-Fi
     * roamed), drop the link, reconnect once with the saved credentials and try again.
     */
    suspend fun <T> withLink(c: DeviceController, block: suspend (DeviceController) -> T): T {
        ensure(c)
        return try {
            block(c)
        } catch (e: Exception) {
            if (!isLinkLoss(e, c)) throw e
            runCatching { c.disconnect() }
            block(ensure(c))
        }
    }

    fun forKey(d: DeviceRecord, key: RemoteKey): DeviceController? =
        all(d).firstOrNull { key in it.supportedKeys && it.state.value == LinkState.Connected }
            ?: all(d).firstOrNull { key in it.supportedKeys }

    fun forTweak(d: DeviceRecord, t: ResolvedTweak): DeviceController? {
        val driver = t.driver
        return if (driver != null) {
            if (driver in activeDrivers(d)) controller(d, driver) else null
        } else primary(d)
    }

    suspend fun runFallback(d: DeviceRecord, t: ResolvedTweak) {
        val fb = t.variant?.fallback ?: throw UnsupportedOp("No fallback for ${t.def.label}")
        when (fb.type) {
            "keyseq" -> fb.keys.forEach { name ->
                val key = RemoteKey.parse(name) ?: return@forEach
                withLink(forKey(d, key) ?: throw UnsupportedOp("No transport can send ${key.label}")) { it.sendKey(key) }
                delay(380)
            }
            "deeplink" -> withLink(all(d).firstOrNull { it.state.value == LinkState.Connected } ?: primary(d)
                ?: throw UnsupportedOp("Not connected")) { it.openUri(fb.uri!!) }
            else -> throw UnsupportedOp(fb.note ?: "Not supported on this TV")
        }
    }

    suspend fun readTweak(d: DeviceRecord, t: ResolvedTweak): JsonPrimitive? {
        val b = t.variant?.binding ?: return null
        val c = forTweak(d, t) ?: return null
        if (c.state.value != LinkState.Connected) return null
        return c.read(b)
    }

    suspend fun writeTweak(d: DeviceRecord, t: ResolvedTweak, v: JsonPrimitive) {
        val b = t.variant?.binding ?: throw UnsupportedOp("${t.def.label} has no network control on this device")
        val c = forTweak(d, t) ?: throw UnsupportedOp("Enable the ${t.driver} connection for this device first")
        withLink(c) { it.write(b, v) }
    }

    companion object {
        /** Errors that mean the connection itself is gone, as opposed to the TV refusing a request. */
        fun isLinkLoss(e: Throwable, c: DeviceController? = null): Boolean {
            if (e is UnsupportedOp || e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) return false
            if (c != null && c.state.value != LinkState.Connected) return true
            var t: Throwable? = e
            while (t != null) {
                if (t is java.net.SocketException || t is java.io.EOFException || t is javax.net.ssl.SSLException ||
                    t is java.net.SocketTimeoutException || t is kotlinx.coroutines.TimeoutCancellationException) return true
                val m = t.message ?: ""
                if (listOf("Not connected", "Socket closed", "not connected", "Broken pipe", "Connection reset", "closed").any { m.contains(it) }) return true
                t = t.cause
            }
            return false
        }
    }
}
