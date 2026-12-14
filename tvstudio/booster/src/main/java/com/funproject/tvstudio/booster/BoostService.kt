package com.funproject.tvstudio.booster

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder
import android.util.Log

/**
 * Holds a LoudnessEnhancer (gain + built-in limiter) on the global output mix (session 0) and on
 * every audio session a player announces with ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION. Session 0
 * covers most apps on most TVs. The per-session path catches players whose output bypasses the
 * global mix. Neither path can touch audio the TV sends as a passthrough bitstream (Dolby/DTS to
 * a soundbar): that never passes through Android's mixer.
 *
 * Commands (from `adb shell am start-foreground-service -n <pkg>/.BoostService`):
 *   -a com.funproject.tvstudio.booster.SET --ei gain_mb <0..1500>
 *   -a com.funproject.tvstudio.booster.OFF
 *   -a com.funproject.tvstudio.booster.STATUS
 *   (each optionally with --es nonce <id>, echoed back so the phone matches its own reply)
 * Every command logs one line under tag TvStudioBoost that the phone reads back with logcat.
 */
class BoostService : Service() {
    private var global: LoudnessEnhancer? = null
    private val sessions = HashMap<Int, LoudnessEnhancer>()
    private var gainMb = 0
    private var globalError: String? = null
    private var receiverOn = false
    private var nonce = "-"

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR)
            if (id <= 0) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> attach(id)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> sessions.remove(id)?.let { runCatching { it.release() } }
            }
            report("session")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        nonce = intent?.getStringExtra(EXTRA_NONCE) ?: "-"
        when (intent?.action) {
            ACTION_OFF -> {
                prefs().edit().putBoolean(KEY_ON, false).apply()
                teardown()
                report("off")
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STATUS -> {
                if (global == null && sessions.isEmpty()) {
                    // A status probe must not leave a foreground service behind.
                    goForeground()
                    report("idle")
                    stopForegroundCompat(); stopSelf()
                    return START_NOT_STICKY
                }
                goForeground(); report("status")
                return START_STICKY
            }
            else -> {
                val gain = intent?.getIntExtra(EXTRA_GAIN, -1)?.takeIf { it >= 0 } ?: prefs().getInt(KEY_GAIN, 0)
                gainMb = gain.coerceIn(0, MAX_GAIN_MB)
                prefs().edit().putBoolean(KEY_ON, gainMb > 0).putInt(KEY_GAIN, gainMb).apply()
                if (gainMb == 0) {
                    teardown(); report("off"); stopForegroundCompat(); stopSelf()
                    return START_NOT_STICKY
                }
                goForeground()
                apply()
                report("on")
                return START_STICKY
            }
        }
    }

    private fun apply() {
        if (global == null) {
            global = try {
                LoudnessEnhancer(0).also { globalError = null }
            } catch (t: Throwable) {
                globalError = t.javaClass.simpleName + ": " + (t.message ?: "")
                null
            }
        }
        global?.let { runCatching { it.setTargetGain(gainMb); it.enabled = true }.onFailure { e -> globalError = e.message } }
        sessions.values.forEach { runCatching { it.setTargetGain(gainMb); it.enabled = true } }
        if (!receiverOn) {
            val f = IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(sessionReceiver, f, Context.RECEIVER_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") registerReceiver(sessionReceiver, f)
            receiverOn = true
        }
    }

    private fun attach(session: Int) {
        if (sessions.containsKey(session)) return
        runCatching { LoudnessEnhancer(session).apply { setTargetGain(gainMb); enabled = true } }
            .onSuccess { sessions[session] = it }
    }

    private fun teardown() {
        if (receiverOn) { runCatching { unregisterReceiver(sessionReceiver) }; receiverOn = false }
        runCatching { global?.release() }; global = null
        sessions.values.forEach { runCatching { it.release() } }; sessions.clear()
        gainMb = 0
    }

    private fun report(event: String) {
        val on = gainMb > 0
        Log.i(TAG, "event=$event on=$on gain_mb=$gainMb global=${if (global != null) "ok" else globalError?.replace(Regex("\\s+"), "_") ?: "none"} sessions=${sessions.size} sdk=${Build.VERSION.SDK_INT} version=${BuildConfigVersion} nonce=$nonce")
    }

    private fun goForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Volume boost", NotificationManager.IMPORTANCE_LOW))
        }
        val text = if (gainMb > 0) "Boost +%.1f dB".format(gainMb / 100f) else "Volume boost"
        @Suppress("DEPRECATION")
        val n: Notification = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this))
            .setSmallIcon(R.drawable.ic_boost).setContentTitle("TV Studio").setContentText(text).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
    }

    override fun onDestroy() { teardown(); super.onDestroy() }

    private fun prefs() = getSharedPreferences("boost", MODE_PRIVATE)

    companion object {
        const val TAG = "TvStudioBoost"
        const val ACTION_SET = "com.funproject.tvstudio.booster.SET"
        const val ACTION_OFF = "com.funproject.tvstudio.booster.OFF"
        const val ACTION_STATUS = "com.funproject.tvstudio.booster.STATUS"
        const val EXTRA_GAIN = "gain_mb"
        const val EXTRA_NONCE = "nonce"
        const val KEY_ON = "on"
        const val KEY_GAIN = "gain"
        const val CHANNEL = "boost"
        /** +15 dB ceiling: past this the limiter pumps audibly on everything. */
        const val MAX_GAIN_MB = 1500
        /** Bumped with versionCode; the phone reinstalls when the TV reports an older one. */
        const val BuildConfigVersion = 1
    }
}
