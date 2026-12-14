package com.funproject.tvstudio.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.funproject.tvstudio.TvStudioApp
import com.funproject.tvstudio.capability.Availability
import com.funproject.tvstudio.capability.ResolvedTweak
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.boost.BoostStatus
import com.funproject.tvstudio.boost.TvBooster
import com.funproject.tvstudio.calls.CallGuard
import com.funproject.tvstudio.calls.CallSettings
import com.funproject.tvstudio.capture.Capture
import com.funproject.tvstudio.control.DeviceController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.control.TvApp
import com.funproject.tvstudio.control.UnsupportedOp
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.discovery.Found
import com.funproject.tvstudio.discovery.WakeOnLan
import com.funproject.tvstudio.drivers.DlnaController
import com.funproject.tvstudio.drivers.RenderingControl
import com.funproject.tvstudio.install.AppInstaller
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

/** One row of the Sound Studio / Picture Lab: the tweak, where it routes, its live spec and value. */
data class TweakRow(
    val tweak: ResolvedTweak,
    val deviceId: String,
    val deviceName: String,
    val spec: ValueSpec?,
    val value: JsonPrimitive?,
    val busy: Boolean = false,
    val error: String? = null,
)

data class Toast(val id: Long = System.nanoTime(), val text: String, val error: Boolean = false)

/** Volume Boost card state for the selected TV. */
data class BoostUi(
    val percent: Int = 150,
    val on: Boolean = false,
    val busy: Boolean = false,
    val stage: String? = null,
    val status: BoostStatus? = null,
    val error: String? = null,
)

/** Turns transport exceptions into something a person can act on. */
fun friendly(e: Throwable): String {
    var t: Throwable? = e
    while (t != null) {
        when (t) {
            is UnsupportedOp -> return t.message ?: "Not supported"
            is java.net.UnknownHostException -> return "That address doesn't exist on this network."
            is java.net.NoRouteToHostException -> return "No route to the TV. Make sure the phone is on Wi-Fi, not mobile data."
            is java.net.ConnectException -> return "Can't reach the TV. Check it's switched on and on the same Wi-Fi."
            is java.net.SocketTimeoutException -> return "The TV didn't answer in time. It may be asleep."
            is javax.net.ssl.SSLPeerUnverifiedException, is javax.net.ssl.SSLHandshakeException ->
                return "The TV's security certificate changed. Forget the device and pair it again."
        }
        t = t.cause
    }
    val m = e.message ?: return "Something went wrong (${e.javaClass.simpleName})"
    return when {
        m.contains("ECONNREFUSED") || m.contains("Connection refused") -> "The TV refused the connection. Its remote-control setting may be off."
        m.contains("timeout", true) || m.contains("timed out", true) -> "The TV didn't answer in time. It may be asleep."
        m.contains("EHOSTUNREACH") || m.contains("ENETUNREACH") -> "No route to the TV. Make sure the phone is on Wi-Fi."
        else -> m
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val tv = TvStudioApp.of(app)
    val hub = tv.hub
    val caps = tv.caps
    private val installer = AppInstaller(app, hub)
    val booster = TvBooster(app, hub)
    private val boostLock = kotlinx.coroutines.sync.Mutex()
    private val prefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)

    val devices: StateFlow<List<DeviceRecord>> = tv.devices.devices

    private val _selectedId = MutableStateFlow(prefs.getString("selected", null))
    val selected: StateFlow<DeviceRecord?> = combine(devices, _selectedId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull { it.kind == "tv" } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedLink: StateFlow<LinkState> = selected.flatMapLatest { d ->
        if (d == null) flowOf(LinkState.Idle) else hub.primary(d)?.state ?: flowOf(LinkState.Idle)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LinkState.Idle)

    /** Volume follows the linked soundbar/AVR when "Sound from" is set to it. */
    private val _volumeTarget = MutableStateFlow(prefs.getString("volTarget", "tv") ?: "tv")
    val volumeTarget = _volumeTarget.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val volume = combine(selected, _volumeTarget) { d, t -> d to t }.flatMapLatest { (d, t) ->
        val c = volumeController(d, t)
        c?.volume ?: flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _experimental = MutableStateFlow(prefs.getBoolean("experimental", false))
    val experimental = _experimental.asStateFlow()

    private val _toasts = MutableStateFlow<List<Toast>>(emptyList())
    val toasts = _toasts.asStateFlow()

    private val _scan = MutableStateFlow<List<Found>>(emptyList())
    val scan = _scan.asStateFlow()
    private val _scanning = MutableStateFlow(false)
    val scanning = _scanning.asStateFlow()
    private var scanJob: Job? = null

    private val _apps = MutableStateFlow<List<TvApp>>(emptyList())
    val apps = _apps.asStateFlow()
    private val _appsBusy = MutableStateFlow(false)
    val appsBusy = _appsBusy.asStateFlow()

    private val _rows = MutableStateFlow<List<TweakRow>>(emptyList())
    val rows = _rows.asStateFlow()
    private val _studioBusy = MutableStateFlow(false)
    val studioBusy = _studioBusy.asStateFlow()

    private val _installStage = MutableStateFlow<String?>(null)
    val installStage = _installStage.asStateFlow()

    val capture = Capture.state

    private val _boost = MutableStateFlow(BoostUi())
    val boost = _boost.asStateFlow()

    private val _calls = MutableStateFlow(CallGuard.settings(app))
    val calls = _calls.asStateFlow()
    val callState = CallGuard.state

    init {
        CallGuard.sync(app)
        viewModelScope.launch {
            selected.map { it?.id }.distinctUntilChanged().collect { if (it != null) { loadStudio(); autoConnect() } }
        }
    }

    // ---------------- feedback ----------------

    fun toast(text: String, error: Boolean = false) {
        val t = Toast(text = text, error = error)
        _toasts.update { (it + t).takeLast(3) }
        viewModelScope.launch { kotlinx.coroutines.delay(3_200); _toasts.update { l -> l.filterNot { it.id == t.id } } }
    }

    private fun act(label: String? = null, block: suspend () -> Unit) = viewModelScope.launch {
        try { block(); label?.let { toast(it) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { toast(friendly(e), true) }
    }

    // ---------------- devices ----------------

    fun select(d: DeviceRecord) {
        _selectedId.value = d.id
        prefs.edit().putString("selected", d.id).apply()
    }

    fun scan() {
        scanJob?.cancel()
        _scan.value = emptyList()
        _scanning.value = true
        scanJob = viewModelScope.launch {
            try {
                kotlinx.coroutines.withTimeoutOrNull(25_000) { tv.discovery.scan().collect { _scan.value = it } }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { toast("Scan failed: ${friendly(e)}", true) }
            finally { _scanning.value = false }
        }
    }

    fun stopScan() { scanJob?.cancel(); _scanning.value = false }

    fun add(f: Found): DeviceRecord {
        val existing = devices.value.firstOrNull { it.host == f.host && it.platform == f.platform }
        val d = existing?.copy(name = f.name, model = f.model ?: existing.model, extra = existing.extra + f.extra, mac = f.mac ?: existing.mac)
            ?: DeviceRecord(UUID.randomUUID().toString(), f.name, f.host, f.platform, caps.platform(f.platform)?.kind ?: f.kind, f.year, f.model, f.mac, f.extra)
        tv.devices.upsert(d)
        select(d)
        connect(d)
        return d
    }

    fun addManual(host: String, platform: String, name: String) {
        val p = caps.platform(platform) ?: return
        add(Found(host.trim(), name.ifBlank { p.label }, platform, p.kind))
    }

    fun update(d: DeviceRecord, reconnect: Boolean = false) {
        tv.devices.upsert(d)
        if (reconnect) act { hub.reset(d); connect(d) }
        else loadStudio()
    }

    fun forget(d: DeviceRecord) = act("Forgot ${d.name}") { hub.forget(d) }

    /** Transports whose pairing prompt was cancelled this session; auto-connect leaves them alone. */
    private val dismissed = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Explicit Connect/Retry: also restarts a pairing that was cancelled. */
    fun connect(d: DeviceRecord) = viewModelScope.launch { link(d, quiet = false, force = true) }

    /** Reconnect the selected TV (and its soundbar) with saved credentials; called on launch and resume. */
    fun autoConnect() {
        val d = selected.value ?: return
        viewModelScope.launch { link(d, quiet = true, force = false) }
    }

    private suspend fun link(d: DeviceRecord, quiet: Boolean, force: Boolean) {
        val before = hub.all(d).count { it.state.value == LinkState.Connected }
        for (c in hub.all(d)) {
            val key = "${d.id}/${c.driverId}"
            if (force) dismissed.remove(key)
            if (key in dismissed || c.state.value == LinkState.Connected || c.state.value == LinkState.Connecting || c.state.value is LinkState.NeedsPairing) continue
            try {
                hub.ensure(c)
                learnFromInfo(d, c)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                if (!quiet && c.state.value !is LinkState.NeedsPairing) toast("${d.name}: ${friendly(e)}", true)
            }
        }
        d.linkedAudioId?.let { id -> devices.value.firstOrNull { it.id == id } }?.let { a ->
            hub.all(a).forEach { c ->
                if ("${a.id}/${c.driverId}" in dismissed || c.state.value == LinkState.Connected || c.state.value is LinkState.NeedsPairing) return@forEach
                runCatching { hub.ensure(c) }
            }
        }
        val after = hub.all(d).count { it.state.value == LinkState.Connected }
        if (selected.value?.id == d.id && (after != before || !quiet)) loadStudio()
    }

    /** Cancel on the pairing dialog: drop that transport and don't nag again until Connect is pressed. */
    fun dismissPairing(c: DeviceController) = viewModelScope.launch {
        dismissed.add("${c.device.id}/${c.driverId}")
        runCatching { c.disconnect() }
    }

    /** Ask the TV for a fresh code / prompt (the old one expired or was mistyped too often). */
    fun restartPairing(c: DeviceController) = viewModelScope.launch {
        runCatching { c.disconnect() }
        try { c.connect() } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) { if (c.state.value !is LinkState.NeedsPairing) toast("${c.device.name}: ${friendly(e)}", true) }
    }

    private suspend fun learnFromInfo(d: DeviceRecord, c: DeviceController) {
        val info = runCatching { c.info() }.getOrNull() ?: return
        val cur = tv.devices.get(d.id) ?: return
        val mac = info["mac"]?.takeIf { Regex("([0-9A-Fa-f]{2}[:-]?){5}[0-9A-Fa-f]{2}").matches(it) }
        val model = info["model"]
        val updated = cur.copy(mac = cur.mac ?: mac, model = cur.model ?: model,
            modelYear = cur.modelYear ?: com.funproject.tvstudio.discovery.Classifier.year(cur.platform, model ?: cur.model))
        if (updated != cur) tv.devices.upsert(updated)
    }

    /** Submit a pairing code. Returns an error to show inside the dialog, or null on success. */
    suspend fun pair(c: DeviceController, input: String): String? = try {
        c.submitPairing(input)
        dismissed.remove("${c.device.id}/${c.driverId}")
        if (c.state.value == LinkState.Connected) {
            learnFromInfo(c.device, c)
            toast("Paired with ${c.device.name}")
            selected.value?.let { if (it.id == c.device.id) loadStudio() }
        }
        null
    } catch (e: kotlinx.coroutines.CancellationException) { throw e
    } catch (e: Exception) { friendly(e) }

    fun controllers(d: DeviceRecord): List<DeviceController> = hub.all(d)

    fun wake(d: DeviceRecord) = act("Wake packet sent") {
        val mac = d.mac ?: throw UnsupportedOp("No MAC address known for ${d.name}. Connect once while it's on, or add it in device settings.")
        WakeOnLan.wake(mac, tv.discovery.broadcastAddress())
    }

    fun linkAudio(tvDev: DeviceRecord, audio: DeviceRecord?) = update(tvDev.copy(linkedAudioId = audio?.id))

    fun toggleDriver(d: DeviceRecord, driver: String, on: Boolean) {
        val list = if (on) (d.enabledDrivers + driver).distinct() else d.enabledDrivers - driver
        update(d.copy(enabledDrivers = list), reconnect = true)
    }

    fun setExperimental(on: Boolean) {
        _experimental.value = on
        prefs.edit().putBoolean("experimental", on).apply()
        loadStudio()
    }

    fun setVolumeTarget(t: String) { _volumeTarget.value = t; prefs.edit().putString("volTarget", t).apply() }

    private fun linkedAudio(d: DeviceRecord?): DeviceRecord? = d?.linkedAudioId?.let { id -> devices.value.firstOrNull { it.id == id } }

    private fun volumeController(d: DeviceRecord?, target: String): DeviceController? {
        d ?: return null
        val dev = if (target == "audio") linkedAudio(d) ?: d else d
        return hub.all(dev).firstOrNull { it.state.value == LinkState.Connected && it.volume.value != null }
            ?: hub.primary(dev)
    }

    // ---------------- remote ----------------

    fun key(k: RemoteKey) = act {
        val d = selected.value ?: throw UnsupportedOp("Pick a TV first")
        val volumeKey = k == RemoteKey.VOL_UP || k == RemoteKey.VOL_DOWN || k == RemoteKey.MUTE
        val target = if (volumeKey && _volumeTarget.value == "audio") linkedAudio(d) ?: d else d
        if (k == RemoteKey.POWER_ON && d.mac != null) WakeOnLan.wake(d.mac, tv.discovery.broadcastAddress())
        val c = hub.forKey(target, k) ?: throw UnsupportedOp("${target.name} has no ${k.label} over the network")
        hub.withLink(c) { it.sendKey(k) }
    }

    fun text(s: String) = act {
        val d = selected.value ?: return@act
        val c = hub.all(d).firstOrNull { it.supportsText && it.state.value == LinkState.Connected }
            ?: hub.all(d).firstOrNull { it.supportsText } ?: throw UnsupportedOp("Text input isn't available on ${d.name}")
        hub.withLink(c) { it.sendText(s) }
    }

    fun setVolume(level: Int) = act {
        val d = selected.value ?: return@act
        hub.withLink(volumeController(d, _volumeTarget.value) ?: throw UnsupportedOp("No volume control")) { it.setVolume(level) }
    }

    // ---------------- apps ----------------

    fun loadApps() = viewModelScope.launch {
        val d = selected.value ?: return@launch
        _appsBusy.value = true
        try {
            val c = hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected && it.driverId == "adb" }
                ?: hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected }
                ?: hub.all(d).firstOrNull { it.supportsApps }
                ?: throw UnsupportedOp("${d.name} can't list its apps over the network")
            _apps.value = hub.withLink(c) { it.apps() }
        } catch (e: Exception) { _apps.value = emptyList(); toast(friendly(e), true) }
        finally { _appsBusy.value = false }
    }

    fun launch(a: TvApp) = act {
        val d = selected.value ?: return@act
        val c = hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected && it.driverId == "adb" && a.extra["link"] == null }
            ?: hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected }
            ?: hub.all(d).firstOrNull { it.supportsApps } ?: throw UnsupportedOp("${d.name} can't open apps over the network")
        hub.withLink(c) { it.launchApp(a) }
    }

    fun storeHint(d: DeviceRecord) = installer.hint(d)
    fun storeRoute(d: DeviceRecord) = installer.route(d)
    fun canSideload(d: DeviceRecord) = installer.canSideload(d)

    fun openStore(id: String) = act("Opened the store on the TV") {
        installer.openStore(selected.value ?: return@act, id)
    }

    fun sideload(uri: Uri) = act {
        val d = selected.value ?: return@act
        try { installer.sideload(d, uri) { _installStage.value = it } ; toast("Installed on ${d.name}") }
        finally { kotlinx.coroutines.delay(1_200); _installStage.value = null }
    }

    // ---------------- studio ----------------

    fun loadStudio() = viewModelScope.launch {
        val d = selected.value ?: run { _rows.value = emptyList(); return@launch }
        refreshBoost(d)
        val showExperimental = _experimental.value
        val list = ArrayList<TweakRow>()
        val audio = linkedAudio(d)
        val tvTweaks = caps.resolve(d.platform, d.modelYear)
        val audioTweaks = audio?.let { caps.resolve(it.platform, it.modelYear) }?.associateBy { it.def.id }.orEmpty()
        for (t in tvTweaks) {
            // Prefer the soundbar/AVR for a sound tweak when it has live control and the TV doesn't.
            val a = audioTweaks[t.def.id]
            val useAudio = audio != null && a != null && t.def.group == "sound" &&
                a.availability == Availability.LIVE && t.availability != Availability.LIVE
            val (dev, tw) = if (useAudio) audio!! to a!! else d to t
            if (tw.availability == Availability.EXPERIMENTAL && !showExperimental) {
                list += TweakRow(tw.copy(variant = tw.variant?.copy(binding = null, reach = "no")), dev.id, dev.name, null, null)
                continue
            }
            list += TweakRow(tw, dev.id, dev.name, tw.variant?.value, null)
        }
        _rows.value = list
        _studioBusy.value = true
        try {
            // Read live values and device-reported specs for everything controllable, newest first.
            for (row in list.filter { it.tweak.availability == Availability.LIVE || it.tweak.availability == Availability.EXPERIMENTAL }) {
                val dev = devices.value.firstOrNull { it.id == row.deviceId } ?: continue
                val c = hub.forTweak(dev, row.tweak) ?: continue
                if (c.state.value != LinkState.Connected) continue
                val spec = runCatching { row.tweak.variant?.binding?.let { c.describe(it) } }.getOrNull()
                val v = runCatching { hub.readTweak(dev, row.tweak) }.getOrNull()
                patch(row.tweak.def.id) { it.copy(spec = spec ?: it.spec, value = v ?: it.value) }
            }
        } finally { _studioBusy.value = false }
    }

    private fun patch(id: String, f: (TweakRow) -> TweakRow) = _rows.update { l -> l.map { if (it.tweak.def.id == id) f(it) else it } }

    fun setTweak(row: TweakRow, value: JsonPrimitive) = viewModelScope.launch {
        val dev = devices.value.firstOrNull { it.id == row.deviceId } ?: return@launch
        patch(row.tweak.def.id) { it.copy(value = value, busy = true, error = null) }
        try {
            hub.writeTweak(dev, row.tweak, value)
            val back = if (row.tweak.variant?.readBack == true) runCatching { hub.readTweak(dev, row.tweak) }.getOrNull() else null
            patch(row.tweak.def.id) { it.copy(value = back ?: value, busy = false) }
        } catch (e: Exception) {
            patch(row.tweak.def.id) { it.copy(busy = false, error = friendly(e)) }
            toast("${row.tweak.def.label}: ${friendly(e)}", true)
        }
    }

    fun runFallback(row: TweakRow) = act(row.tweak.variant?.fallback?.note) {
        val dev = devices.value.firstOrNull { it.id == row.deviceId } ?: return@act
        hub.runFallback(dev, row.tweak)
    }

    // ---------------- volume boost ----------------

    private fun boostPrefs() = getApplication<Application>().getSharedPreferences("boost", Context.MODE_PRIVATE)

    private fun refreshBoost(d: DeviceRecord) {
        val percent = boostPrefs().getInt("pct:${d.id}", 150)
        _boost.value = BoostUi(percent = percent, on = boostPrefs().getBoolean("on:${d.id}", false))
        if (!booster.platformCanBoost(d) || hub.all(d).none { it.driverId == "adb" && it.state.value == LinkState.Connected }) return
        viewModelScope.launch {
            boostLock.withLock {
                val st = runCatching { booster.status(d) }.getOrNull()
                if (selected.value?.id == d.id) _boost.update { it.copy(status = st, on = st?.on ?: false) }
            }
        }
    }

    fun canBoost(d: DeviceRecord) = booster.platformCanBoost(d)
    fun boostAdbEnabled(d: DeviceRecord) = booster.adbEnabled(d)
    fun enableAdb(d: DeviceRecord) = toggleDriver(d, "adb", true)

    fun saveBoostPercent(percent: Int) {
        val d = selected.value ?: return
        boostPrefs().edit().putInt("pct:${d.id}", percent).apply()
        _boost.update { it.copy(percent = percent) }
    }

    /** Apply [percent] (100–200) and on/off to the selected TV. */
    fun setBoost(percent: Int, on: Boolean) = viewModelScope.launch {
        val d = selected.value ?: return@launch
        boostPrefs().edit().putInt("pct:${d.id}", percent).putBoolean("on:${d.id}", on).apply()
        _boost.update { it.copy(percent = percent, on = on, busy = true, error = null, stage = null) }
        try {
            boostLock.withLock {
                val st = if (on && percent > 100) booster.set(d, percent) { stage -> _boost.update { it.copy(stage = stage) } } else booster.off(d)
                _boost.update { it.copy(status = st, busy = false, stage = null, on = st.on) }
                if (on && !st.effective) toast("Boost is on but the TV hasn't routed any audio through it yet. Start playing something.")
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            _boost.update { it.copy(busy = false, stage = null, error = friendly(e), on = false) }
        }
    }

    // ---------------- calls ----------------

    fun setCalls(s: CallSettings) { _calls.value = s; CallGuard.save(getApplication(), s) }
    fun testCalls() = CallGuard.test(getApplication())

    // ---------------- capture ----------------

    fun saveClip(seconds: Int) = Capture.command(getApplication(), Capture.ACTION_SAVE, android.os.Bundle().apply { putInt(Capture.EXTRA_WINDOW, seconds) })
    fun stopCapture() = Capture.command(getApplication(), Capture.ACTION_STOP)
    fun setWindow(sec: Int) = Capture.command(getApplication(), Capture.ACTION_SET, android.os.Bundle().apply { putInt(Capture.EXTRA_WINDOW, sec) })

    /** Renderers we can push the live stream to: any saved device with a DMR AVTransport, plus Panasonic. */
    fun renderers(): List<DeviceRecord> = devices.value.filter { it.extra["avUrl"] != null }

    fun castTo(d: DeviceRecord) = act("Sent the stream to ${d.name}") {
        val url = Capture.state.value.streamUrl ?: throw UnsupportedOp("Start mirroring first")
        val rc = d.extra["rcUrl"] ?: ""
        RenderingControl(rc, d.extra["avUrl"]).play(url, "TV Studio mirror", "video/mp2t")
    }

    fun stopCast(d: DeviceRecord) = act { RenderingControl(d.extra["rcUrl"] ?: "", d.extra["avUrl"]).stop() }

    @Suppress("unused")
    private fun dlnaOf(d: DeviceRecord) = hub.controller(d, "dlna") as? DlnaController
}
