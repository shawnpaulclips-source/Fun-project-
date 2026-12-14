package com.funproject.tvstudio

import com.funproject.tvstudio.capability.CapabilityFile
import com.funproject.tvstudio.capability.ResolvedTweak
import com.funproject.tvstudio.capability.Availability
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Guards the generated capabilities.json against drift from the drivers that execute it. */
class CapabilitiesTest {
    private val file: CapabilityFile = Json { ignoreUnknownKeys = true }
        .decodeFromString(CapabilityFile.serializer(), File("src/main/assets/capabilities.json").readText())

    /** Ops each driver's read/write actually handles (generic volume/mute included where the driver has them). */
    private val ops = mapOf(
        "lg_webos" to setOf("volume", "mute", "soundOutput", "setting", "luna"),
        "samsung_tizen" to setOf("volume", "mute"),
        "smartthings" to setOf("volume", "mute", "st", "execute"),
        "roku" to setOf("volumeStep", "mute"),
        "sony_bravia" to setOf("volume", "mute", "sony", "sonyPowerSaving", "sonyScene"),
        "vizio" to setOf("volume", "mute", "vizio"),
        "philips_jointspace" to setOf("volume", "mute", "philipsMenu"),
        "atv_remote" to setOf("volume", "mute", "key", "applink"),
        "adb" to setOf("volume", "mute", "adbSetting", "adbShell", "intent"),
        "dlna" to setOf("volume", "mute", "panasonicPicture"),
        "hisense_mqtt" to setOf("volume", "mute"),
        "sonos" to setOf("volume", "mute", "sonosEq", "sonosRc"),
        "denon" to setOf("volume", "mute", "denon"),
        "yamaha_yxc" to setOf("volume", "mute", "yxc"),
        "onkyo_eiscp" to setOf("volume", "mute", "iscp"),
        "sony_audio" to setOf("volume", "mute", "sony"),
        "lg_temescal" to setOf("volume", "mute", "temescal"),
        "bose_soundtouch" to setOf("volume", "mute", "boseBass"),
    )

    @Test fun allFiftyTweaksDefined() {
        assertEquals(50, file.tweaks.size)
        assertEquals((1..50).toList(), file.tweaks.map { it.num })
        assertEquals(25, file.tweaks.count { it.group == "sound" })
    }

    @Test fun everyPlatformPresentWithKnownDrivers() {
        val expected = setOf("samsung_tizen", "lg_webos", "google_tv", "android_tv", "roku", "fire_tv", "sony_bravia", "vizio", "hisense_vidaa",
            "philips", "panasonic", "tcl", "samsung_soundbar", "lg_soundbar", "sonos", "denon_marantz", "yamaha_musiccast", "onkyo_pioneer",
            "sony_audio", "bose", "vizio_soundbar")
        assertEquals(expected, file.platforms.map { it.id }.toSet())
        file.platforms.forEach { p -> p.drivers.forEach { assertTrue("${p.id}: unknown driver $it", it in ops) } }
    }

    @Test fun bindingsMatchDriverOps() {
        val tweakIds = file.tweaks.map { it.id }.toSet()
        for (p in file.platforms) for ((tid, variants) in p.tweaks) {
            assertTrue("${p.id}: unknown tweak $tid", tid in tweakIds)
            for (v in variants) {
                val b = v.binding ?: continue
                val op = (b["op"] as? JsonPrimitive)?.contentOrNull
                assertNotNull("${p.id}/$tid: binding without op", op)
                val driver = (b["driver"] as? JsonPrimitive)?.contentOrNull ?: p.drivers.first()
                assertTrue("${p.id}/$tid: driver $driver not on platform", driver in p.drivers)
                assertTrue("${p.id}/$tid: $driver can't handle op $op", op in ops.getValue(driver))
                assertTrue("${p.id}/$tid: status ${v.status}", v.status in setOf("VERIFIED", "LIKELY", "DISPUTED", "UNVERIFIED"))
                v.value?.let { s ->
                    assertTrue("${p.id}/$tid: value type ${s.type}", s.type in setOf("range", "enum", "toggle", "action"))
                    if (s.type == "range") assertTrue("${p.id}/$tid: empty range", (s.max ?: 0.0) > (s.min ?: 0.0))
                }
            }
        }
    }

    @Test fun disputedRowsAreExperimental() {
        for (p in file.platforms) for ((tid, variants) in p.tweaks) for (v in variants) {
            val def = file.tweaks.first { it.id == tid }
            val a = ResolvedTweak(def, v).availability
            if (v.binding != null && v.status in setOf("DISPUTED", "UNVERIFIED")) assertEquals("${p.id}/$tid", Availability.EXPERIMENTAL, a)
            if (v.binding != null && v.status in setOf("VERIFIED", "LIKELY")) assertEquals("${p.id}/$tid", Availability.LIVE, a)
        }
    }

    @Test fun fallbackKeysAreRealRemoteKeys() {
        for (p in file.platforms) for ((tid, variants) in p.tweaks) for (v in variants) {
            val fb = v.fallback ?: continue
            if (fb.type == "keyseq") fb.keys.forEach { assertNotNull("${p.id}/$tid: key $it", com.funproject.tvstudio.control.RemoteKey.parse(it)) }
            if (fb.type == "deeplink") assertNotNull("${p.id}/$tid: deeplink without uri", fb.uri)
        }
    }

    @Test fun audioPlatformsOnlyCarrySoundTweaks() {
        val sound = file.tweaks.filter { it.group == "sound" }.map { it.id }.toSet()
        file.platforms.filter { it.kind == "audio" }.forEach { p -> p.tweaks.keys.forEach { assertTrue("${p.id}/$it", it in sound) } }
    }
}
