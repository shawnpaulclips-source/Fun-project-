package com.funproject.tvstudio.install

import android.content.Context
import android.net.Uri
import com.funproject.tvstudio.control.Hub
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.UnsupportedOp
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.drivers.AdbController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Getting apps onto the TV from the phone: store deep links per platform, and APK sideload over ADB.
 */
class AppInstaller(private val context: Context, private val hub: Hub) {

    enum class Route { PLAY_STORE, AMAZON_APPSTORE, ROKU_STORE, LG_STORE, NONE }

    fun route(d: DeviceRecord): Route = when (d.platform) {
        "google_tv", "android_tv", "tcl", "sony_bravia", "philips" -> Route.PLAY_STORE
        "fire_tv" -> Route.AMAZON_APPSTORE
        "panasonic" -> if ("adb" in d.enabledDrivers) Route.AMAZON_APPSTORE else Route.NONE
        "roku" -> Route.ROKU_STORE
        "lg_webos" -> Route.LG_STORE
        else -> Route.NONE
    }

    fun hint(d: DeviceRecord): String = when (route(d)) {
        Route.PLAY_STORE -> "Package name, e.g. com.plexapp.android"
        Route.AMAZON_APPSTORE -> "Package name, e.g. com.plexapp.android"
        Route.ROKU_STORE -> "Channel ID, e.g. 13535 (Plex)"
        Route.LG_STORE -> "Opens the LG Content Store"
        Route.NONE -> "This TV has no store deep link; use its own app store"
    }

    /** Open the store page for [id] on the TV. */
    suspend fun openStore(d: DeviceRecord, id: String) {
        val trimmed = id.trim()
        when (route(d)) {
            Route.PLAY_STORE -> {
                val uri = "market://details?id=$trimmed"
                val adb = hub.all(d).firstOrNull { it.driverId == "adb" && it.state.value == LinkState.Connected }
                (adb ?: hub.all(d).firstOrNull { it.driverId == "atv_remote" } ?: throw UnsupportedOp("Connect the TV first")).openUri(uri)
            }
            Route.AMAZON_APPSTORE -> adb(d).openUri("amzn://apps/android?p=$trimmed")
            Route.ROKU_STORE -> (hub.primary(d) ?: throw UnsupportedOp("Connect the TV first")).openUri("roku-install:$trimmed")
            Route.LG_STORE -> (hub.primary(d) ?: throw UnsupportedOp("Connect the TV first")).openUri("lgapp:com.webos.app.discovery")
            Route.NONE -> throw UnsupportedOp("No store deep link exists for this platform")
        }
    }

    private fun adb(d: DeviceRecord): AdbController =
        hub.all(d).firstOrNull { it.driverId == "adb" && it.state.value == LinkState.Connected } as? AdbController
            ?: throw UnsupportedOp("Turn on the ADB connection for this TV (Device › Connections) and connect it first")

    fun canSideload(d: DeviceRecord) = hub.optionalDrivers(d).contains("adb") || hub.activeDrivers(d).contains("adb")

    /** Copy the picked APK to cache and push it with `adb install`. */
    suspend fun sideload(d: DeviceRecord, apk: Uri, onStage: (String) -> Unit) {
        val adb = adb(d)
        onStage("Copying APK")
        val file = withContext(Dispatchers.IO) {
            val f = File(context.cacheDir, "sideload.apk")
            context.contentResolver.openInputStream(apk)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
            f
        }
        try {
            onStage("Installing on ${d.name} (${file.length() / (1024 * 1024)} MB)")
            adb.install(file)
            onStage("Installed")
        } finally {
            file.delete()
        }
    }
}
