package com.funproject.tvstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.ui.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A Google TV with network debugging on: the Sound tab shows the live boost and call controls. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = TvStudioApp::class)
class BoostRenderTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val outDir = File("build/screens").apply { mkdirs() }

    private lateinit var scenario: ActivityScenario<MainActivity>

    private fun shot(name: String) {
        repeat(3) { compose.mainClock.advanceTimeBy(600); compose.waitForIdle(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        scenario.onActivity { a ->
            val v = a.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(bmp))
            File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun tab(label: String) {
        compose.onAllNodesWithText(label)[0].performClick()
        compose.mainClock.advanceTimeBy(800)
    }

    @org.junit.Before fun touchMode() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
    }

    @Test fun googleTvBoost() {
        val app = ApplicationProvider.getApplicationContext<TvStudioApp>()
        app.devices.devices.value.forEach { app.devices.remove(it.id) }
        app.devices.upsert(DeviceRecord("gtv", "Bedroom TV", "192.0.2.30", "google_tv", "tv", 2024, enabledDrivers = listOf("adb")))
        app.getSharedPreferences("ui", 0).edit().putString("selected", "gtv").commit()
        app.getSharedPreferences("boost", 0).edit().putInt("pct:gtv", 170).putBoolean("on:gtv", true).commit()
        com.funproject.tvstudio.calls.CallGuard.save(app, com.funproject.tvstudio.calls.CallSettings(com.funproject.tvstudio.calls.CallAction.LOWER, 15, true))
        ActivityScenario.launch(MainActivity::class.java).also { scenario = it }.use {
            compose.mainClock.autoAdvance = false
            tab("Studio"); shot("07-studio-boost")
        }
    }
}
