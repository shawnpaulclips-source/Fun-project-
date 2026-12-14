package com.funproject.tvstudio.capture

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.funproject.tvstudio.R
import com.funproject.tvstudio.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import kotlin.concurrent.thread

data class CaptureStatus(
    val running: Boolean = false,
    val replay: Boolean = false,
    val mirror: Boolean = false,
    val streamUrl: String? = null,
    val viewers: Int = 0,
    val bufferedSec: Int = 0,
    val bufferedMb: Int = 0,
    val windowSec: Int = 30,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrateKbps: Int = 0,
    val audio: String = "off",
    val thermal: String = "normal",
    val lastClip: Uri? = null,
    val error: String? = null,
)

/** Shared state between the service and the UI. */
object Capture {
    val status = MutableStateFlow(CaptureStatus())
    val state: StateFlow<CaptureStatus> = status

    const val EXTRA_RESULT_CODE = "code"
    const val EXTRA_RESULT_DATA = "data"
    const val EXTRA_REPLAY = "replay"
    const val EXTRA_MIRROR = "mirror"
    const val EXTRA_WINDOW = "window"
    const val EXTRA_QUALITY = "quality" // "low_latency" | "balanced" | "high"
    const val ACTION_START = "com.funproject.tvstudio.capture.START"
    const val ACTION_SAVE = "com.funproject.tvstudio.capture.SAVE"
    const val ACTION_STOP = "com.funproject.tvstudio.capture.STOP"
    const val ACTION_SET = "com.funproject.tvstudio.capture.SET"

    fun start(ctx: Context, resultCode: Int, data: Intent, replay: Boolean, mirror: Boolean, windowSec: Int, quality: String) {
        val i = Intent(ctx, CaptureService::class.java).setAction(ACTION_START)
            .putExtra(EXTRA_RESULT_CODE, resultCode).putExtra(EXTRA_RESULT_DATA, data)
            .putExtra(EXTRA_REPLAY, replay).putExtra(EXTRA_MIRROR, mirror).putExtra(EXTRA_WINDOW, windowSec).putExtra(EXTRA_QUALITY, quality)
        ContextCompat.startForegroundService(ctx, i)
    }

    fun command(ctx: Context, action: String, extras: Bundle? = null) {
        ctx.startService(Intent(ctx, CaptureService::class.java).setAction(action).apply { extras?.let { putExtras(it) } })
    }
}

class CaptureActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Capture.command(context, intent.action ?: return)
    }
}

/**
 * Foreground service (type mediaProjection) running one capture pipeline:
 * MediaProjection → VirtualDisplay → H.264 encoder (+ AudioPlaybackCapture → AAC), fanned out to the
 * replay ring and/or the live MPEG-TS server. On Android 14+ the projection token is single-use and
 * startForeground() with the mediaProjection type must happen before getMediaProjection().
 */
class CaptureService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var videoCodec: MediaCodec? = null
    private var audioCodec: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var server: StreamServer? = null
    private var ts: TsMuxer? = null
    private var ring: ReplayRing? = null
    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var spsPps: ByteArray? = null
    @Volatile private var ptsBase = -1L
    @Volatile private var stopping = false
    private var thermalListener: PowerManager.OnThermalStatusChangedListener? = null
    private var baseBitrate = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            Capture.ACTION_START -> start(intent)
            Capture.ACTION_SAVE -> saveClip(intent.getIntExtra(Capture.EXTRA_WINDOW, ring?.windowSec ?: 30))
            Capture.ACTION_SET -> {
                if (intent.hasExtra(Capture.EXTRA_WINDOW)) {
                    val w = intent.getIntExtra(Capture.EXTRA_WINDOW, 30)
                    ring?.windowSec = w
                    Capture.status.value = Capture.status.value.copy(windowSec = w)
                }
            }
            Capture.ACTION_STOP -> shutdown()
            else -> if (projection == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        if (projection != null) {
            // Already capturing: attach the requested sinks to the running pipeline (no new consent).
            if (intent.getBooleanExtra(Capture.EXTRA_MIRROR, false) && server == null) startServer()
            if (intent.getBooleanExtra(Capture.EXTRA_REPLAY, false) && ring == null) ring = ReplayRing(intent.getIntExtra(Capture.EXTRA_WINDOW, 30))
            publish()
            return
        }
        createChannel()
        val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        startForeground(NOTIF_ID, notification("Starting capture…"), type)

        val code = intent.getIntExtra(Capture.EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val data: Intent = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Capture.EXTRA_RESULT_DATA, Intent::class.java)
        else intent.getParcelableExtra(Capture.EXTRA_RESULT_DATA)) ?: run { fail("Screen capture permission missing"); return }
        val replay = intent.getBooleanExtra(Capture.EXTRA_REPLAY, false)
        val mirror = intent.getBooleanExtra(Capture.EXTRA_MIRROR, false)
        val quality = intent.getStringExtra(Capture.EXTRA_QUALITY) ?: if (mirror) "low_latency" else "balanced"

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data) ?: run { fail("Capture permission was refused"); return }
        projection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { if (!stopping) shutdown() }
        }, null)

        if (replay) ring = ReplayRing(intent.getIntExtra(Capture.EXTRA_WINDOW, 30))
        try {
            startVideo(proj, quality)
            startAudio(proj)
            if (mirror) startServer()
            watchThermals()
            publish()
            scope.launch { while (isActive) { delay(1_000); publish() } }
        } catch (t: Throwable) {
            fail(t.message ?: "Encoder failed to start")
        }
    }

    // ---------------- video ----------------

    private fun startVideo(proj: MediaProjection, quality: String) {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(metrics)
        val landscape = metrics.widthPixels > metrics.heightPixels
        val longSide = when (quality) { "low_latency" -> 1280; "high" -> 1920; else -> 1920 }
        val (srcW, srcH) = metrics.widthPixels to metrics.heightPixels
        val scale = longSide.toFloat() / maxOf(srcW, srcH)
        val w = ((srcW * scale).toInt() / 16) * 16
        val h = ((srcH * scale).toInt() / 16) * 16
        val fps = if (quality == "high") 60 else 30
        baseBitrate = when (quality) { "low_latency" -> 6_000_000; "high" -> 16_000_000; else -> 10_000_000 }

        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, baseBitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, if (quality == "low_latency") 1 else 2)
            setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / fps)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
            setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel42)
            if (quality == "low_latency" && Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            if (quality == "low_latency") setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        try { codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) }
        catch (e: Exception) {
            // Some encoders reject High@4.2 at this size; fall back to the encoder's defaults.
            fmt.removeKey(MediaFormat.KEY_PROFILE); fmt.removeKey(MediaFormat.KEY_LEVEL)
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        val surface = codec.createInputSurface()
        codec.start()
        videoCodec = codec
        val dpi = metrics.densityDpi
        display = proj.createVirtualDisplay("tvstudio", if (landscape) w else w, h, dpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, null)
        Capture.status.value = Capture.status.value.copy(width = w, height = h, fps = fps, bitrateKbps = baseBitrate / 1000)

        thread(name = "venc", isDaemon = true) { drainVideo(codec) }
    }

    private fun drainVideo(codec: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (!stopping) {
            val idx = try { codec.dequeueOutputBuffer(info, 50_000) } catch (_: IllegalStateException) { break }
            when {
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val f = codec.outputFormat
                    videoFormat = f
                    val sps = f.getByteBuffer("csd-0"); val pps = f.getByteBuffer("csd-1")
                    if (sps != null && pps != null) spsPps = sps.toBytes() + pps.toBytes()
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size).also { buf.get(it) }
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        val pts = rel(info.presentationTimeUs)
                        ring?.add(Sample(true, bytes, pts, key))
                        server?.let { s -> ts?.let { m -> s.push(m.video(bytes, pts, key, spsPps), key) } }
                    }
                    runCatching { codec.releaseOutputBuffer(idx, false) }
                }
            }
        }
    }

    @Synchronized
    private fun rel(ptsUs: Long): Long {
        if (ptsBase < 0) ptsBase = ptsUs
        return (ptsUs - ptsBase).coerceAtLeast(0) + 1_000_000L // start at 1 s so PCR never goes negative
    }

    // ---------------- audio ----------------

    private fun startAudio(proj: MediaProjection) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Capture.status.value = Capture.status.value.copy(audio = "off (microphone permission needed for playback capture)")
            return
        }
        val config = AudioPlaybackCaptureConfiguration.Builder(proj)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val rate = 48_000
        val fmt = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(minBuf * 4).setAudioPlaybackCaptureConfig(config).build()
        } catch (e: Exception) {
            Capture.status.value = Capture.status.value.copy(audio = "off (${e.message})"); return
        }
        val aac = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, minBuf * 4)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(aac, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        rec.startRecording()
        audioRecord = rec; audioCodec = codec
        Capture.status.value = Capture.status.value.copy(audio = "device audio (apps that opt out stay silent)")
        thread(name = "aenc", isDaemon = true) { pumpAudio(rec, codec, rate) }
    }

    private fun pumpAudio(rec: AudioRecord, codec: MediaCodec, rate: Int) {
        val info = MediaCodec.BufferInfo()
        val startNs = System.nanoTime()
        var framesRead = 0L
        while (!stopping) {
            try {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    inBuf.clear()
                    val n = rec.read(inBuf, inBuf.capacity())
                    if (n > 0) {
                        val ptsUs = startNs / 1000 + framesRead * 1_000_000L / rate
                        framesRead += n / 4
                        codec.queueInputBuffer(inIdx, 0, n, ptsUs, 0)
                    } else codec.queueInputBuffer(inIdx, 0, 0, 0, 0)
                }
                var outIdx = codec.dequeueOutputBuffer(info, 0)
                while (outIdx != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        audioFormat = codec.outputFormat
                        codec.outputFormat.getByteBuffer("csd-0")?.let { ts?.setAacConfig(it.toBytes()); pendingAacCsd = it.toBytes() }
                    } else if (outIdx >= 0) {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && ptsBase >= 0) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            val bytes = ByteArray(info.size).also { buf.get(it) }
                            val pts = rel(info.presentationTimeUs)
                            ring?.add(Sample(false, bytes, pts, false))
                            server?.let { s -> ts?.let { m -> s.push(m.audio(bytes, pts), false) } }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                    }
                    outIdx = codec.dequeueOutputBuffer(info, 0)
                }
            } catch (_: IllegalStateException) { break }
        }
    }

    @Volatile private var pendingAacCsd: ByteArray? = null

    // ---------------- sinks ----------------

    private fun startServer() {
        val muxer = TsMuxer(hasAudio = audioCodec != null).also { m -> pendingAacCsd?.let(m::setAacConfig) }
        ts = muxer
        val addr = wifiAddress()
        server = StreamServer(addr) { muxer.header() }
        val host = addr?.hostAddress ?: "0.0.0.0"
        Capture.status.value = Capture.status.value.copy(streamUrl = "http://$host:${server!!.port}/live.ts")
        videoCodec?.let { c -> runCatching { c.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } }
    }

    private fun wifiAddress(): java.net.InetAddress? {
        val cm = getSystemService(ConnectivityManager::class.java)
        return cm.getLinkProperties(cm.activeNetwork)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
    }

    private fun saveClip(lastSec: Int) {
        val r = ring ?: run { Capture.status.value = Capture.status.value.copy(error = "Replay buffer is off"); return }
        val vf = videoFormat ?: return
        val snap = r.snapshot(lastSec)
        scope.launch(Dispatchers.IO) {
            try {
                val uri = ReplayRing.export(this@CaptureService, snap, vf, audioFormat)
                Capture.status.value = Capture.status.value.copy(lastClip = uri, error = null)
                getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification("Saved ${snap.lastOrNull()?.let { (it.ptsUs - snap.first().ptsUs) / 1_000_000 } ?: 0}s clip to Movies/TV Studio"))
            } catch (t: Throwable) {
                Capture.status.value = Capture.status.value.copy(error = "Save failed: ${t.message}")
            }
        }
    }

    // ---------------- thermals ----------------

    private fun watchThermals() {
        val pm = getSystemService(PowerManager::class.java)
        val l = PowerManager.OnThermalStatusChangedListener { status ->
            val name = when (status) {
                PowerManager.THERMAL_STATUS_NONE -> "normal"; PowerManager.THERMAL_STATUS_LIGHT -> "light"
                PowerManager.THERMAL_STATUS_MODERATE -> "moderate"; PowerManager.THERMAL_STATUS_SEVERE -> "severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "critical"; else -> "shutdown"
            }
            // Drop bitrate as the phone heats (S22-class SoCs throttle hard under sustained encode).
            val factor = when {
                status >= PowerManager.THERMAL_STATUS_CRITICAL -> 0.0
                status >= PowerManager.THERMAL_STATUS_SEVERE -> 0.4
                status >= PowerManager.THERMAL_STATUS_MODERATE -> 0.65
                else -> 1.0
            }
            if (factor == 0.0) { Capture.status.value = Capture.status.value.copy(thermal = name, error = "Stopped: phone is critically hot"); shutdown(); return@OnThermalStatusChangedListener }
            val br = (baseBitrate * factor).toInt()
            videoCodec?.let { c -> runCatching { c.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, br) }) } }
            Capture.status.value = Capture.status.value.copy(thermal = name, bitrateKbps = br / 1000)
        }
        pm.addThermalStatusListener(ContextCompat.getMainExecutor(this), l)
        thermalListener = l
    }

    // ---------------- lifecycle ----------------

    private fun publish() {
        val r = ring
        Capture.status.value = Capture.status.value.copy(
            running = projection != null, replay = r != null, mirror = server != null,
            viewers = server?.clientCount ?: 0,
            bufferedSec = r?.bufferedSeconds() ?: 0, bufferedMb = ((r?.bufferedBytes() ?: 0L) / (1024 * 1024)).toInt(),
            windowSec = r?.windowSec ?: Capture.status.value.windowSec,
        )
        val text = buildList {
            if (r != null) add("Replay ${r.bufferedSeconds()}s buffered")
            if (server != null) add("Mirroring to ${server!!.clientCount} viewer(s)")
        }.joinToString(" · ").ifEmpty { "Capturing" }
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(text)) }
    }

    private fun fail(msg: String) {
        Capture.status.value = Capture.status.value.copy(error = msg)
        shutdown()
    }

    private fun shutdown() {
        if (stopping) return
        stopping = true
        thermalListener?.let { runCatching { getSystemService(PowerManager::class.java).removeThermalStatusListener(it) } }
        runCatching { audioRecord?.stop(); audioRecord?.release() }
        runCatching { audioCodec?.stop(); audioCodec?.release() }
        runCatching { display?.release() }
        runCatching { videoCodec?.stop(); videoCodec?.release() }
        runCatching { server?.close() }
        runCatching { projection?.stop() }
        projection = null; server = null; ring?.clear(); ring = null
        Capture.status.value = Capture.status.value.copy(running = false, replay = false, mirror = false, streamUrl = null, viewers = 0, bufferedSec = 0, bufferedMb = 0)
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { shutdown(); super.onDestroy() }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.capture_channel), NotificationManager.IMPORTANCE_LOW))
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun action(a: String, req: Int) = PendingIntent.getBroadcast(this, req, Intent(this, CaptureActionReceiver::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("TV Studio capture")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .apply { if (ring != null) addAction(0, "Save clip", action(Capture.ACTION_SAVE, 1)) }
            .addAction(0, "Stop", action(Capture.ACTION_STOP, 2))
            .build()
    }

    companion object {
        const val NOTIF_ID = 42
        const val CHANNEL = "capture"
    }
}

private fun java.nio.ByteBuffer.toBytes(): ByteArray { val d = duplicate(); d.rewind(); return ByteArray(d.remaining()).also { d.get(it) } }
