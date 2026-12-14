package com.funproject.tvstudio.drivers

import android.content.Context
import com.funproject.tvstudio.control.BaseController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.VolumeState
import com.funproject.tvstudio.control.op
import com.funproject.tvstudio.control.str
import com.funproject.tvstudio.core.SecureStore
import com.funproject.tvstudio.device.DeviceRecord
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException

/**
 * ADB over the network (:5555). Needs Developer options › Network/ADB debugging on the TV (Google TV,
 * Android TV, Fire TV, Fire-TV-based Panasonic/TCL/Hisense). First connection pops "Allow debugging?"
 * on the TV with this phone's key. Reaches `settings`, intents, input, package install.
 */
class AdbController(device: DeviceRecord, store: SecureStore, private val context: Context) : BaseController(device, store) {
    override val driverId = "adb"
    override val supportsApps = true
    override val supportsText = true
    override val supportedKeys = AndroidTvRemoteController.KEYCODES.keys

    private var dadb: Dadb? = null

    private fun keyPair(): AdbKeyPair {
        val dir = File(context.filesDir, "adb").apply { mkdirs() }
        val priv = File(dir, "adbkey"); val pub = File(dir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) AdbKeyPair.generate(priv, pub)
        return AdbKeyPair.read(priv, pub)
    }

    override suspend fun connect() = withContext(Dispatchers.IO) {
        _state.value = LinkState.Connecting
        val port = device.extra["adbPort"]?.toIntOrNull() ?: 5555
        try {
            coroutineScope {
                val job = async {
                    val d = Dadb.create(device.host, port, keyPair())
                    d.shell("echo ok").output.trim().also { if (it != "ok") throw IOException("ADB shell didn't answer") }
                    d
                }
                // If auth takes more than a moment the TV is showing its "Allow debugging" dialog.
                delay(1_500)
                if (job.isActive) _state.value = LinkState.NeedsPairing(
                    PairingPrompt(PairingPrompt.Kind.ACCEPT_ON_TV, "Allow debugging on the TV", "Tick \"Always allow from this computer\" and choose Allow.")
                )
                dadb = job.await()
            }
            _state.value = LinkState.Connected
            runCatching { refreshVolume() }
        } catch (e: Exception) {
            _state.value = LinkState.Failed(
                "ADB not reachable on ${device.host}:$port. Turn on Developer options › Network debugging (Fire TV: ADB debugging). ${e.message ?: ""}".trim()
            )
            throw IOException(e.message, e)
        }
        Unit
    }

    override suspend fun disconnect() { runCatching { dadb?.close() }; dadb = null; _state.value = LinkState.Idle }

    suspend fun shell(cmd: String): String = withContext(Dispatchers.IO) {
        val d = dadb ?: throw IOException("ADB not connected")
        val r = d.shell(cmd)
        if (r.exitCode != 0 && r.errorOutput.isNotBlank()) throw IOException(r.errorOutput.trim().take(200))
        r.output
    }

    suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        (dadb ?: throw IOException("ADB not connected")).install(apk)
    }

    override suspend fun sendKey(key: RemoteKey) {
        shell("input keyevent ${AndroidTvRemoteController.KEYCODES[key] ?: unsupported("Key ${key.label}")}")
    }

    override suspend fun sendText(text: String) {
        val escaped = text.map { c ->
            when {
                c == ' ' -> "%s"
                c.isLetterOrDigit() -> c.toString()
                else -> "\\$c"
            }
        }.joinToString("")
        shell("input text $escaped")
    }

    override suspend fun apps(): List<TvApp> {
        val out = shell("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER")
        val pkgs = out.lines().map { it.trim() }.filter { it.contains('/') }.map { it.substringBefore('/') }.distinct()
        val list = pkgs.ifEmpty {
            shell("pm list packages -3").lines().mapNotNull { l -> l.trim().removePrefix("package:").takeIf { it.isNotBlank() } }
        }
        return list.map { TvApp(it, prettyPackage(it)) }.sortedBy { it.name.lowercase() }
    }

    override suspend fun launchApp(app: TvApp) {
        val r = shell("monkey -p ${app.id} -c android.intent.category.LEANBACK_LAUNCHER 1")
        if (r.contains("No activities found")) shell("monkey -p ${app.id} -c android.intent.category.LAUNCHER 1")
    }

    override suspend fun openUri(uri: String) {
        when {
            uri.startsWith("intent:") -> shell("am start -a ${uri.removePrefix("intent:")}")
            uri.startsWith("component:") -> shell("am start -n ${uri.removePrefix("component:")}")
            else -> shell("am start -a android.intent.action.VIEW -d '${uri.replace("'", "")}'")
        }
    }

    override suspend fun refreshVolume() {
        val out = shell("cmd media_session volume --stream 3 --get")
        val m = Regex("""volume is (\d+) in range \[(\d+)\.\.(\d+)]""").find(out) ?: return
        val muted = runCatching { shell("dumpsys audio | grep -m1 -A3 'STREAM_MUSIC'") }.getOrDefault("").contains("Muted: true")
        _volume.value = VolumeState(m.groupValues[1].toInt(), m.groupValues[3].toInt(), muted)
    }

    override suspend fun setVolume(level: Int) { shell("cmd media_session volume --stream 3 --set $level"); refreshVolume() }

    override suspend fun setMute(muted: Boolean) {
        if (_volume.value?.muted != muted) sendKey(RemoteKey.MUTE)
        refreshVolume()
    }

    override suspend fun read(binding: JsonObject): JsonPrimitive? {
        genericRead(binding.op())?.let { return it }
        return when (binding.op()) {
            "adbSetting" -> shell("settings get ${binding.str("ns") ?: "global"} ${binding.str("key")}").trim()
                .takeIf { it.isNotEmpty() && it != "null" }?.let(::JsonPrimitive)
            "adbShell" -> binding.str("get")?.let { shell(it).trim() }?.let(::JsonPrimitive)
            else -> null
        }
    }

    override suspend fun write(binding: JsonObject, value: JsonPrimitive) {
        if (genericWrite(binding.op(), value)) return
        val v = value.content.replace(Regex("[^A-Za-z0-9._:-]"), "")
        when (binding.op()) {
            "adbSetting" -> shell("settings put ${binding.str("ns") ?: "global"} ${binding.str("key")} $v")
            "adbShell" -> shell(binding.str("set")!!.replace("\$value", v))
            "intent" -> openUri(binding.str("uri")!!)
            else -> unsupported("Binding ${binding.op()}")
        }
    }

    override suspend fun info(): Map<String, String> {
        val props = shell("getprop").lines().mapNotNull { l ->
            Regex("""\[(.+?)]: \[(.*)]""").find(l)?.let { it.groupValues[1] to it.groupValues[2] }
        }.toMap()
        return linkedMapOf(
            "host" to device.host,
            "model" to "${props["ro.product.manufacturer"] ?: ""} ${props["ro.product.model"] ?: ""}".trim(),
            "android" to "${props["ro.build.version.release"] ?: "?"} (SDK ${props["ro.build.version.sdk"] ?: "?"})",
            "fire os" to (props["ro.build.version.name"] ?: "—"),
            "build" to (props["ro.build.display.id"] ?: "—"),
        )
    }

    private fun prettyPackage(p: String): String {
        val known = mapOf(
            "com.netflix.ninja" to "Netflix", "com.google.android.youtube.tv" to "YouTube", "com.amazon.amazonvideo.livingroom" to "Prime Video",
            "com.disney.disneyplus" to "Disney+", "com.wbd.stream" to "Max", "com.spotify.tv.android" to "Spotify", "com.plexapp.android" to "Plex",
            "com.google.android.youtube.tvmusic" to "YouTube Music", "org.videolan.vlc" to "VLC", "com.android.vending" to "Play Store",
            "com.google.android.apps.tv.launcherx" to "Google TV Home", "com.amazon.venezia" to "Appstore",
        )
        known[p]?.let { return it }
        val last = p.split('.').filterNot { it in setOf("com", "tv", "android", "app", "google", "amazon", "firetv", "leanback") }.lastOrNull() ?: p
        return last.replaceFirstChar { it.uppercase() }
    }
}
