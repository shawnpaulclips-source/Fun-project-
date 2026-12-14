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

/**
 * Boots the real app under Robolectric with a seeded LG TV + Sonos bar and saves one screenshot
 * per tab to build/screens/. Proves the app starts, capabilities load and every screen composes.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = TvStudioApp::class)
class RenderTest {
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

    @Test fun seeded() {
        val app = ApplicationProvider.getApplicationContext<TvStudioApp>()
        val bar = DeviceRecord("bar", "Arc", "192.0.2.20", "sonos", "audio", 2023, "Arc")
        val tv = DeviceRecord("tv", "Living Room OLED", "192.0.2.10", "lg_webos", "tv", 2023, "OLED65C3PUA", linkedAudioId = "bar")
        app.devices.upsert(bar)
        app.devices.upsert(tv)
        app.getSharedPreferences("ui", 0).edit().putString("selected", "tv").putBoolean("experimental", true).commit()
        ActivityScenario.launch(MainActivity::class.java).also { scenario = it }.use {
            compose.mainClock.autoAdvance = false
            shot("01-remote")
            tab("Studio"); shot("02-studio-sound")
            tab("Picture"); shot("03-studio-picture")
            tab("Apps"); shot("04-apps")
            tab("Capture"); shot("05-capture")
            tab("Devices"); shot("06-devices")
        }
    }
}
