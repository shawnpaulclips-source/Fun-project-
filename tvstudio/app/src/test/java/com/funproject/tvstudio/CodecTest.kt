package com.funproject.tvstudio

import com.funproject.tvstudio.capture.TsMuxer
import com.funproject.tvstudio.discovery.Classifier
import com.funproject.tvstudio.drivers.ProtoMessage
import com.funproject.tvstudio.drivers.ProtoWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class CodecTest {
    @Test fun mpegCrc32MatchesReference() {
        // CRC-32/MPEG-2 check value for "123456789".
        assertEquals(0x0376E6E7, TsMuxer.crc32("123456789".toByteArray()))
    }

    @Test fun psiSectionsCarryValidCrc() {
        val ts = TsMuxer(hasAudio = true).header()
        assertEquals(0, ts.size % 188)
        for (off in ts.indices step 188) {
            assertEquals(0x47, ts[off].toInt() and 0xFF)
            val pointer = ts[off + 4].toInt() and 0xFF
            val start = off + 5 + pointer
            val sectionLen = ((ts[start + 1].toInt() and 0x0F) shl 8) or (ts[start + 2].toInt() and 0xFF)
            val section = ts.copyOfRange(start, start + 3 + sectionLen)
            // CRC over a whole section including its CRC is zero.
            assertEquals(0, TsMuxer.crc32(section))
        }
    }

    @Test fun videoPacketsAre188Aligned() {
        val mux = TsMuxer(hasAudio = false)
        val nal = byteArrayOf(0, 0, 0, 1, 0x65) + ByteArray(5000) { it.toByte() }
        val out = mux.video(nal, 1_000_000, key = true, spsPps = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 3, 0, 0, 0, 1, 0x68, 4))
        assertEquals(0, out.size % 188)
        for (off in out.indices step 188) assertEquals(0x47, out[off].toInt() and 0xFF)
    }

    @Test fun protoRoundTrip() {
        val bytes = ProtoWriter().varint(1, 300).string(2, "tv").message(3) { bool(1, true) }.toByteArray()
        val m = ProtoMessage.parse(bytes)
        assertEquals(300, m.int(1))
        assertEquals("tv", m.string(2))
        assertEquals(1, m.msg(3)?.int(1))
    }

    @Test fun varintFraming() {
        val out = ByteArrayOutputStream()
        val body = ByteArray(200) { 7 }
        ProtoWriter.frame(out, body)
        assertArrayEquals(body, ProtoWriter.readFrame(ByteArrayInputStream(out.toByteArray())))
    }

    @Test fun modelYearHeuristics() {
        assertEquals(2020, Classifier.year("samsung_tizen", "QN65Q80TAFXZA"))
        assertEquals(2020, Classifier.year("samsung_tizen", "UN55TU7000FXZA"))
        assertEquals(2023, Classifier.year("lg_webos", "OLED65C3PUA"))
        assertEquals(2022, Classifier.year("sony_bravia", "XR-65A80K"))
        assertEquals(2021, Classifier.year("vizio", "M55Q7-J01"))
    }
}
