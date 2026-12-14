package com.funproject.tvstudio.capture

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** One encoded access unit. */
class Sample(val video: Boolean, val data: ByteArray, val ptsUs: Long, val key: Boolean)

/**
 * Encoded replay ring: holds the last [windowSec] seconds of H.264 + AAC, trimmed at GOP boundaries so
 * the oldest sample is always a video keyframe. Memory is bounded by [maxBytes] as well as time.
 */
class ReplayRing(@Volatile var windowSec: Int, private val maxBytes: Long = 220L * 1024 * 1024) {
    private val q = ArrayDeque<Sample>()
    private var bytes = 0L

    @Synchronized
    fun add(s: Sample) {
        q.addLast(s); bytes += s.data.size
        val newest = s.ptsUs
        while (q.isNotEmpty() && (newest - q.first().ptsUs > windowSec * 1_000_000L || bytes > maxBytes)) {
            val removed = q.removeFirst(); bytes -= removed.data.size
        }
        // never start on a non-key video frame
        while (q.isNotEmpty() && !(q.first().video && q.first().key)) { val r = q.removeFirst(); bytes -= r.data.size }
    }

    @Synchronized
    fun bufferedSeconds(): Int = if (q.size < 2) 0 else ((q.last().ptsUs - q.first().ptsUs) / 1_000_000L).toInt()

    @Synchronized
    fun bufferedBytes(): Long = bytes

    @Synchronized
    fun snapshot(lastSec: Int): List<Sample> {
        if (q.isEmpty()) return emptyList()
        val cutoff = q.last().ptsUs - lastSec * 1_000_000L
        val list = q.toList()
        val startIdx = list.indexOfFirst { it.video && it.key && it.ptsUs >= cutoff }.let { if (it < 0) 0 else it }
        return list.subList(startIdx, list.size)
    }

    @Synchronized
    fun clear() { q.clear(); bytes = 0 }

    companion object {
        /** Mux a snapshot to MP4 in Movies/TV Studio via MediaStore. Returns the content URI. */
        fun export(context: Context, samples: List<Sample>, videoFormat: MediaFormat, audioFormat: MediaFormat?): Uri {
            require(samples.isNotEmpty()) { "Replay buffer is empty" }
            val name = "TVStudio_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/TV Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("MediaStore refused the file")
            try {
                resolver.openFileDescriptor(uri, "rw")!!.use { pfd ->
                    val muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    val vt = muxer.addTrack(videoFormat)
                    val at = audioFormat?.let { muxer.addTrack(it) }
                    muxer.start()
                    val t0 = samples.first().ptsUs
                    val info = MediaCodec.BufferInfo()
                    var lastV = -1L; var lastA = -1L
                    for (s in samples) {
                        if (!s.video && at == null) continue
                        val pts = (s.ptsUs - t0).coerceAtLeast(0)
                        // MediaMuxer requires strictly increasing timestamps per track
                        if (s.video) { if (pts <= lastV) continue; lastV = pts } else { if (pts <= lastA) continue; lastA = pts }
                        info.set(0, s.data.size, pts, if (s.key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        muxer.writeSampleData(if (s.video) vt else at!!, ByteBuffer.wrap(s.data), info)
                    }
                    muxer.stop(); muxer.release()
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                return uri
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        }
    }
}
