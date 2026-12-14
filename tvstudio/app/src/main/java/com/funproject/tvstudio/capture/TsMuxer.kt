package com.funproject.tvstudio.capture

import java.io.ByteArrayOutputStream

/**
 * Minimal MPEG-2 transport stream muxer for live H.264 (Annex-B) + AAC (ADTS) — the format every DLNA
 * renderer and VLC will play progressively. One PAT/PMT before each keyframe, PCR on the video PID.
 */
class TsMuxer(private val hasAudio: Boolean) {
    private val cc = IntArray(0x2000)
    private var aacConfig: AacConfig? = null

    data class AacConfig(val profile: Int, val freqIndex: Int, val channels: Int)

    fun setAacConfig(csd: ByteArray) {
        if (csd.size < 2) return
        val b0 = csd[0].toInt() and 0xFF; val b1 = csd[1].toInt() and 0xFF
        aacConfig = AacConfig(profile = (b0 shr 3) - 1, freqIndex = ((b0 and 7) shl 1) or (b1 shr 7), channels = (b1 shr 3) and 0xF)
    }

    /** PAT + PMT. */
    fun header(): ByteArray {
        val out = ByteArrayOutputStream()
        val pat = section(0x00, byteArrayOf(0x00, 0x01, 0xC1.toByte(), 0x00, 0x00, 0x00, 0x01, (0xE0 or (PMT_PID shr 8)).toByte(), (PMT_PID and 0xFF).toByte()))
        packetize(out, 0x0000, pat, payloadStart = true, psi = true)
        val streams = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x1B, (0xE0 or (VIDEO_PID shr 8)).toByte(), (VIDEO_PID and 0xFF).toByte(), 0xF0.toByte(), 0x00))
            if (hasAudio) write(byteArrayOf(0x0F, (0xE0 or (AUDIO_PID shr 8)).toByte(), (AUDIO_PID and 0xFF).toByte(), 0xF0.toByte(), 0x00))
        }.toByteArray()
        val pmtBody = byteArrayOf(0x00, 0x01, 0xC1.toByte(), 0x00, 0x00, (0xE0 or (VIDEO_PID shr 8)).toByte(), (VIDEO_PID and 0xFF).toByte(), 0xF0.toByte(), 0x00) + streams
        packetize(out, PMT_PID, section(0x02, pmtBody), payloadStart = true, psi = true)
        return out.toByteArray()
    }

    fun video(annexB: ByteArray, ptsUs: Long, key: Boolean, spsPps: ByteArray?): ByteArray {
        val out = ByteArrayOutputStream()
        if (key) out.write(header())
        val aud = byteArrayOf(0, 0, 0, 1, 0x09, 0xF0.toByte())
        val es = if (key && spsPps != null) aud + spsPps + annexB else aud + annexB
        val pts = ptsUs * 90 / 1000
        writePes(out, VIDEO_PID, 0xE0, es, pts, withPcr = true, randomAccess = key)
        return out.toByteArray()
    }

    fun audio(raw: ByteArray, ptsUs: Long): ByteArray {
        val cfg = aacConfig ?: return ByteArray(0)
        val adts = adtsHeader(raw.size + 7, cfg) + raw
        val out = ByteArrayOutputStream()
        writePes(out, AUDIO_PID, 0xC0, adts, ptsUs * 90 / 1000, withPcr = false, randomAccess = false)
        return out.toByteArray()
    }

    private fun adtsHeader(len: Int, c: AacConfig) = byteArrayOf(
        0xFF.toByte(), 0xF1.toByte(),
        (((c.profile and 3) shl 6) or ((c.freqIndex and 0xF) shl 2) or ((c.channels shr 2) and 1)).toByte(),
        (((c.channels and 3) shl 6) or ((len shr 11) and 3)).toByte(),
        ((len shr 3) and 0xFF).toByte(),
        (((len and 7) shl 5) or 0x1F).toByte(),
        0xFC.toByte(),
    )

    private fun writePes(out: ByteArrayOutputStream, pid: Int, streamId: Int, es: ByteArray, pts90k: Long, withPcr: Boolean, randomAccess: Boolean) {
        val header = ByteArrayOutputStream()
        header.write(byteArrayOf(0, 0, 1, streamId.toByte()))
        val pesLen = if (streamId == 0xE0) 0 else (es.size + 8).coerceAtMost(0xFFFF)
        header.write(pesLen shr 8); header.write(pesLen and 0xFF)
        header.write(0x80); header.write(0x80); header.write(5)
        header.write(ptsBytes(pts90k, 0x2))
        val pes = header.toByteArray() + es
        var off = 0
        var first = true
        while (off < pes.size) {
            val pkt = ByteArray(188) { 0xFF.toByte() }
            pkt[0] = 0x47
            pkt[1] = ((if (first) 0x40 else 0) or (pid shr 8)).toByte()
            pkt[2] = (pid and 0xFF).toByte()
            var adapt: ByteArray? = null
            if (first && (withPcr || randomAccess)) {
                adapt = if (withPcr) {
                    val pcr = pts90k - 9000 // PCR leads PTS by 100 ms
                    byteArrayOf(7, (0x10 or if (randomAccess) 0x40 else 0).toByte(),
                        (pcr shr 25).toByte(), (pcr shr 17).toByte(), (pcr shr 9).toByte(), (pcr shr 1).toByte(),
                        (((pcr and 1) shl 7) or 0x7E).toByte(), 0)
                } else byteArrayOf(1, 0x40)
            }
            val adaptLen = adapt?.size ?: 0
            val space = 184 - adaptLen
            val remaining = pes.size - off
            if (remaining < space) {
                // pad with adaptation stuffing so the payload exactly fills the packet
                val stuff = space - remaining
                val base = adapt ?: byteArrayOf()
                adapt = if (base.isEmpty()) {
                    if (stuff == 1) byteArrayOf(0) else byteArrayOf((stuff - 1).toByte(), 0) + ByteArray(stuff - 2) { 0xFF.toByte() }
                } else {
                    val a = base.copyOf(base.size + stuff)
                    for (i in base.size until a.size) a[i] = 0xFF.toByte()
                    a[0] = (a.size - 1).toByte()
                    a
                }
            }
            val aLen = adapt?.size ?: 0
            pkt[3] = ((if (aLen > 0) 0x30 else 0x10) or (cc[pid] and 0xF)).toByte()
            cc[pid] = (cc[pid] + 1) and 0xF
            adapt?.copyInto(pkt, 4)
            val n = minOf(184 - aLen, pes.size - off)
            System.arraycopy(pes, off, pkt, 4 + aLen, n)
            off += n
            out.write(pkt)
            first = false
        }
    }

    private fun ptsBytes(pts: Long, marker: Int) = byteArrayOf(
        ((marker shl 4) or (((pts shr 30) and 7).toInt() shl 1) or 1).toByte(),
        (pts shr 22).toByte(), ((((pts shr 15) and 0x7F).toInt() shl 1) or 1).toByte(),
        (pts shr 7).toByte(), ((((pts) and 0x7F).toInt() shl 1) or 1).toByte(),
    )

    private fun section(tableId: Int, body: ByteArray): ByteArray {
        val len = body.size + 4 // + CRC
        val s = byteArrayOf(tableId.toByte(), (0xB0 or (len shr 8)).toByte(), (len and 0xFF).toByte()) + body
        val crc = crc32(s)
        return byteArrayOf(0) + s + byteArrayOf((crc shr 24).toByte(), (crc shr 16).toByte(), (crc shr 8).toByte(), crc.toByte())
    }

    private fun packetize(out: ByteArrayOutputStream, pid: Int, payload: ByteArray, payloadStart: Boolean, psi: Boolean) {
        val pkt = ByteArray(188) { 0xFF.toByte() }
        pkt[0] = 0x47
        pkt[1] = ((if (payloadStart) 0x40 else 0) or (pid shr 8)).toByte()
        pkt[2] = (pid and 0xFF).toByte()
        pkt[3] = (0x10 or (cc[pid] and 0xF)).toByte()
        cc[pid] = (cc[pid] + 1) and 0xF
        System.arraycopy(payload, 0, pkt, 4, minOf(payload.size, 184))
        out.write(pkt)
    }

    companion object {
        const val PMT_PID = 0x1000
        const val VIDEO_PID = 0x100
        const val AUDIO_PID = 0x101

        private val CRC_TABLE = IntArray(256) { i ->
            var c = i shl 24
            repeat(8) { c = if (c and 0x80000000.toInt() != 0) (c shl 1) xor 0x04C11DB7 else c shl 1 }
            c
        }

        fun crc32(data: ByteArray): Int {
            var crc = -1
            for (b in data) crc = (crc shl 8) xor CRC_TABLE[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
            return crc
        }
    }
}
