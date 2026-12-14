package com.funproject.tvstudio.boost

import android.content.Context
import com.funproject.tvstudio.control.Hub
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.UnsupportedOp
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.drivers.AdbController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.ln
import kotlin.math.roundToInt

/** What the TV-side companion last reported. */
data class BoostStatus(
    val on: Boolean,
    val gainMb: Int,
    val globalOk: Boolean,
    val globalError: String?,
    val sessions: Int,
    val version: Int,
    val nonce: String = "",
) {
    /** True when the boost is actually reaching audio, not just switched on. */
    val effective: Boolean get() = on && (globalOk || sessions > 0)
}

/**
 * Volume Boost past the TV's own 100%: the phone installs a tiny companion (assets/booster.apk)
 * on an Android-based TV over ADB and drives a LoudnessEnhancer there. Samsung, LG, Roku and the
 * other closed platforms don't let any app touch their audio path, so boost is Android-TV-only.
 */
class TvBooster(private val context: Context, private val hub: Hub) {

    /** Platforms whose TVs run Android underneath and can take the companion over ADB. */
    fun platformCanBoost(d: DeviceRecord): Boolean = "adb" in hub.activeDrivers(d) || "adb" in hub.optionalDrivers(d)

    fun adbEnabled(d: DeviceRecord): Boolean = "adb" in hub.activeDrivers(d)

    private suspend fun adb(d: DeviceRecord): AdbController {
        val c = hub.all(d).firstOrNull { it.driverId == "adb" } as? AdbController
            ?: throw UnsupportedOp("Turn on network debugging for ${d.name} first")
        return hub.ensure(c) as AdbController
    }

    suspend fun set(d: DeviceRecord, percent: Int, onStage: (String) -> Unit = {}): BoostStatus {
        val adb = adb(d)
        ensureInstalled(adb, onStage)
        val gain = gainMbFor(percent)
        onStage("Applying ${percent}%")
        if (gain == 0) return off(d)
        start(adb, "$ACTION_SET --ei gain_mb $gain")
        return awaitStatus(adb) { it.gainMb == gain } ?: throw IOException("The TV didn't confirm the boost. Check Developer options are still on.")
    }

    suspend fun off(d: DeviceRecord): BoostStatus {
        val adb = adb(d)
        if (installedVersion(adb) == null) return BoostStatus(false, 0, false, null, 0, 0)
        start(adb, ACTION_OFF)
        return awaitStatus(adb) { !it.on } ?: BoostStatus(false, 0, false, null, 0, VERSION)
    }

    /** Current state on the TV, or null when the companion isn't installed. */
    suspend fun status(d: DeviceRecord): BoostStatus? {
        val adb = adb(d)
        if (installedVersion(adb) == null) return null
        start(adb, ACTION_STATUS)
        return awaitStatus(adb) { true }
    }

    private var nonce = "0"

    private suspend fun start(adb: AdbController, args: String) {
        nonce = java.lang.Long.toHexString(System.nanoTime())
        val sdk = adb.shell("getprop ro.build.version.sdk").trim().toIntOrNull() ?: 26
        val verb = if (sdk >= 26) "start-foreground-service" else "startservice"
        val out = adb.shell("am $verb -n $SERVICE -a $args --es nonce $nonce")
        if (out.contains("Error", ignoreCase = true) || out.contains("Exception")) throw IOException(out.lines().firstOrNull { it.contains("Error") || it.contains("Exception") }?.trim() ?: out.trim())
    }

    private suspend fun awaitStatus(adb: AdbController, accept: (BoostStatus) -> Boolean): BoostStatus? {
        repeat(8) {
            delay(350)
            val last = adb.shell("logcat -d -v brief -s $TAG:I").lines().lastOrNull { it.contains("event=") }
            parse(last)?.let { if (it.nonce == nonce && accept(it)) return it }
        }
        return null
    }

    private suspend fun installedVersion(adb: AdbController): Int? {
        val out = adb.shell("dumpsys package $PKG | grep versionCode")
        return Regex("versionCode=(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
    }

    private suspend fun ensureInstalled(adb: AdbController, onStage: (String) -> Unit) {
        val v = installedVersion(adb)
        if (v != null && v >= VERSION) return
        onStage(if (v == null) "Installing the boost helper on the TV" else "Updating the boost helper")
        val apk = withContext(Dispatchers.IO) {
            File(context.cacheDir, "booster.apk").also { f -> context.assets.open("booster.apk").use { i -> f.outputStream().use { i.copyTo(it) } } }
        }
        try {
            try { adb.install(apk) }
            catch (e: Exception) {
                // Signed by a different build (e.g. CI vs local): replace it.
                if (e.message?.contains("UPDATE_INCOMPATIBLE") == true || e.message?.contains("SIGNATURES") == true) {
                    adb.shell("pm uninstall $PKG")
                    adb.install(apk)
                } else throw e
            }
        } finally { apk.delete() }
        if (installedVersion(adb) == null) throw IOException("The TV refused to install the boost helper")
    }

    companion object {
        const val PKG = "com.funproject.tvstudio.booster"
        const val SERVICE = "$PKG/.BoostService"
        const val ACTION_SET = "com.funproject.tvstudio.booster.SET"
        const val ACTION_OFF = "com.funproject.tvstudio.booster.OFF"
        const val ACTION_STATUS = "com.funproject.tvstudio.booster.STATUS"
        const val TAG = "TvStudioBoost"
        const val VERSION = 1
        const val MAX_PERCENT = 200

        /**
         * Perceived loudness doubles roughly every +10 dB, so 200% = +10 dB, 150% ≈ +5.8 dB.
         * Returned in millibels for LoudnessEnhancer.setTargetGain.
         */
        fun gainMbFor(percent: Int): Int {
            val p = percent.coerceIn(100, MAX_PERCENT)
            return (1000.0 * ln(p / 100.0) / ln(2.0)).roundToInt()
        }

        fun parse(line: String?): BoostStatus? {
            line ?: return null
            fun f(k: String) = Regex("\\b$k=([^ ]+)").find(line)?.groupValues?.get(1)
            val global = f("global") ?: return null
            return BoostStatus(
                on = f("on") == "true",
                gainMb = f("gain_mb")?.toIntOrNull() ?: 0,
                globalOk = global == "ok",
                globalError = global.takeIf { it != "ok" && it != "none" },
                sessions = f("sessions")?.toIntOrNull() ?: 0,
                version = f("version")?.toIntOrNull() ?: 0,
                nonce = f("nonce") ?: "",
            )
        }
    }
}
