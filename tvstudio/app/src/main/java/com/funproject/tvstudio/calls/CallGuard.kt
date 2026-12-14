package com.funproject.tvstudio.calls

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.funproject.tvstudio.R
import com.funproject.tvstudio.TvStudioApp
import com.funproject.tvstudio.control.DeviceController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.device.DeviceRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What to do to the TV while the phone is on a call. */
enum class CallAction(val label: String) { OFF("Off"), MUTE("Mute"), LOWER("Lower"), PAUSE("Pause") }

data class CallSettings(val action: CallAction = CallAction.OFF, val lowerToPercent: Int = 15, val restore: Boolean = true)

data class CallGuardState(val running: Boolean = false, val inCall: Boolean = false, val last: String? = null)

/**
 * Settings + shared state. Settings persist in prefs "calls"; the service reads them on every call
 * so changes apply without a restart.
 */
object CallGuard {
    private val _state = MutableStateFlow(CallGuardState())
    val state: StateFlow<CallGuardState> = _state
    internal fun update(f: (CallGuardState) -> CallGuardState) { _state.value = f(_state.value) }

    fun settings(ctx: Context): CallSettings {
        val p = ctx.getSharedPreferences("calls", Context.MODE_PRIVATE)
        return CallSettings(
            runCatching { CallAction.valueOf(p.getString("action", "OFF")!!) }.getOrDefault(CallAction.OFF),
            p.getInt("lowerTo", 15), p.getBoolean("restore", true),
        )
    }

    fun save(ctx: Context, s: CallSettings) {
        ctx.getSharedPreferences("calls", Context.MODE_PRIVATE).edit()
            .putString("action", s.action.name).putInt("lowerTo", s.lowerToPercent).putBoolean("restore", s.restore).apply()
        sync(ctx)
    }

    /** Start or stop the background watcher to match the saved setting. */
    fun sync(ctx: Context) {
        val i = Intent(ctx, CallGuardService::class.java)
        if (settings(ctx).action == CallAction.OFF) ctx.stopService(i)
        else runCatching { ContextCompat.startForegroundService(ctx, i) }
    }

    /** Run the configured action for a few seconds as if a call came in, then restore. */
    fun test(ctx: Context) {
        ctx.startService(Intent(ctx, CallGuardService::class.java).setAction(CallGuardService.ACTION_TEST))
    }
}

class CallGuardBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) CallGuard.sync(context)
    }
}

/**
 * Watches for calls without the phone permission: on Android 12+ through the audio mode
 * (ringing, cellular and VoIP calls all switch it), on 10–11 through the call-state listener
 * (which needs no permission there) plus an audio-mode poll for VoIP apps.
 */
class CallGuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private lateinit var audio: AudioManager
    private var modeListener: AudioManager.OnModeChangedListener? = null
    private var phoneListener: PhoneStateListener? = null
    private var poll: Job? = null
    private var restoreJob: Job? = null
    private var inCall = false
    @Volatile private var testing = false

    /** What we changed, so the end of the call can put it back. */
    private data class Saved(val device: DeviceRecord, val action: CallAction, val level: Int?, val muted: Boolean?)
    private var saved: Saved? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        goForeground()
        if (Build.VERSION.SDK_INT >= 31) {
            val l = AudioManager.OnModeChangedListener { mode -> onMode(mode) }
            audio.addOnModeChangedListener(ContextCompat.getMainExecutor(this), l)
            modeListener = l
        } else {
            val tm = getSystemService(TelephonyManager::class.java)
            @Suppress("DEPRECATION")
            val l = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (state == TelephonyManager.CALL_STATE_IDLE) onMode(audio.mode) else onCallActive(true)
                }
            }
            @Suppress("DEPRECATION")
            runCatching { tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE) }
            phoneListener = l
            poll = scope.launch { while (isActive) { onMode(audio.mode); delay(2_000) } }
        }
        CallGuard.update { it.copy(running = true) }
        onMode(audio.mode)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        if (intent?.action == ACTION_TEST && !testing && !inCall) scope.launch {
            testing = true
            onCallActive(true, fromTest = true)
            delay(4_000)
            onCallActive(false, fromTest = true)
            testing = false
            onMode(audio.mode) // a real call that started during the test takes over again
        }
        return START_STICKY
    }

    private fun onMode(mode: Int) {
        val active = mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION || (Build.VERSION.SDK_INT >= 30 && mode == AudioManager.MODE_CALL_SCREENING)
        onCallActive(active)
    }

    @Synchronized
    private fun onCallActive(active: Boolean, fromTest: Boolean = false) {
        // While a test runs, the real audio mode is still "normal"; don't let the poll cancel it.
        if (testing && !fromTest && !active) return
        if (active == inCall) return
        inCall = active
        CallGuard.update { it.copy(inCall = active) }
        if (active) {
            restoreJob?.cancel()
            scope.launch { lock.withLock { begin() } }
        } else {
            // Calls often flap ringing → idle → in-call within a second; wait before restoring.
            restoreJob = scope.launch { delay(RESTORE_DELAY_MS); lock.withLock { if (!inCall) end() } }
        }
    }

    private suspend fun begin() {
        if (saved != null) return
        val s = CallGuard.settings(this)
        if (s.action == CallAction.OFF) return
        val d = target() ?: return note("No TV selected")
        val c = ready(d) ?: return note("Couldn't reach ${d.name}")
        runCatching { TvStudioApp.of(this).hub.withLink(c) { c ->
            when (s.action) {
                CallAction.MUTE -> {
                    c.refreshVolume()
                    val wasMuted = c.volume.value?.muted
                    if (wasMuted != true) c.setMute(true)
                    saved = Saved(d, s.action, null, wasMuted)
                }
                CallAction.LOWER -> {
                    c.refreshVolume()
                    val v = c.volume.value
                    if (v == null || v.stepOnly) {
                        repeat(8) { c.sendKey(RemoteKey.VOL_DOWN); delay(90) }
                        saved = Saved(d, s.action, -8, null)
                    } else {
                        val target = (v.max * s.lowerToPercent / 100).coerceAtLeast(0)
                        if (v.level > target) c.setVolume(target)
                        saved = Saved(d, s.action, v.level, null)
                    }
                }
                CallAction.PAUSE -> {
                    c.sendKey(if (RemoteKey.PAUSE in c.supportedKeys) RemoteKey.PAUSE else RemoteKey.PLAY_PAUSE)
                    saved = Saved(d, s.action, null, null)
                }
                CallAction.OFF -> Unit
            }
            note("${s.action.label}: ${d.name}")
        } }.onFailure { note("${d.name}: ${it.message ?: "failed"}") }
    }

    private suspend fun end() {
        val sv = saved ?: return
        saved = null
        if (!CallGuard.settings(this).restore) return
        val c = ready(sv.device) ?: return note("Couldn't reach ${sv.device.name} to restore")
        runCatching { TvStudioApp.of(this).hub.withLink(c) { c ->
            when (sv.action) {
                CallAction.MUTE -> if (sv.muted != true) c.setMute(false)
                CallAction.LOWER -> when {
                    sv.level == null -> Unit
                    sv.level < 0 -> repeat(-sv.level) { c.sendKey(RemoteKey.VOL_UP); delay(90) }
                    else -> c.setVolume(sv.level)
                }
                CallAction.PAUSE -> c.sendKey(if (RemoteKey.PLAY in c.supportedKeys) RemoteKey.PLAY else RemoteKey.PLAY_PAUSE)
                CallAction.OFF -> Unit
            }
            note("Restored ${sv.device.name}")
        } }.onFailure { note("Restore failed: ${it.message}") }
    }

    /** The device whose sound we touch: the linked soundbar when volume is routed there. */
    private fun target(): DeviceRecord? {
        val app = TvStudioApp.of(this)
        val ui = getSharedPreferences("ui", MODE_PRIVATE)
        val list = app.devices.devices.value
        val tv = list.firstOrNull { it.id == ui.getString("selected", null) } ?: list.firstOrNull { it.kind == "tv" } ?: return null
        if (ui.getString("volTarget", "tv") == "audio") tv.linkedAudioId?.let { id -> list.firstOrNull { it.id == id } }?.let { return it }
        return tv
    }

    private suspend fun ready(d: DeviceRecord): DeviceController? {
        val hub = TvStudioApp.of(this).hub
        val all = hub.all(d)
        all.firstOrNull { it.state.value == LinkState.Connected && it.volume.value != null }?.let { return it }
        for (c in all) {
            if (c.state.value is LinkState.NeedsPairing) continue
            if (c.state.value != LinkState.Connected) withTimeoutOrNull(6_000) { runCatching { hub.ensure(c) } }
            if (c.state.value == LinkState.Connected) return c
        }
        return null
    }

    private fun note(s: String) = CallGuard.update { it.copy(last = s) }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Call handling", NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) })
        }
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val what = when (CallGuard.settings(this).action) {
            CallAction.MUTE -> "TV mutes during calls"
            CallAction.LOWER -> "TV turns down during calls"
            CallAction.PAUSE -> "TV pauses during calls"
            CallAction.OFF -> "Call handling"
        }
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle("TV Studio").setContentText(what)
            .setOngoing(true).setSilent(true).setContentIntent(open).setPriority(NotificationCompat.PRIORITY_MIN).build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0)
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 31) modeListener?.let { audio.removeOnModeChangedListener(it) }
        @Suppress("DEPRECATION")
        phoneListener?.let { runCatching { getSystemService(TelephonyManager::class.java).listen(it, PhoneStateListener.LISTEN_NONE) } }
        poll?.cancel()
        // Never leave the TV muted because the guard was switched off mid-call.
        if (saved != null) runBlockingRestore()
        scope.cancel()
        CallGuard.update { CallGuardState() }
        super.onDestroy()
    }

    private fun runBlockingRestore() {
        val s = saved ?: return
        CoroutineScope(Dispatchers.IO).launch { saved = s; end() }
    }

    companion object {
        const val ACTION_TEST = "com.funproject.tvstudio.calls.TEST"
        const val CHANNEL = "calls"
        const val NOTIFICATION_ID = 7
        const val RESTORE_DELAY_MS = 1_500L
    }
}
