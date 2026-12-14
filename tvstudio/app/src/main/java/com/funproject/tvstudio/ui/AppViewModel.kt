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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val tv = TvStudioApp.of(app)
    val hub = tv.hub
    val caps = tv.caps
    private val installer = AppInstaller(app, hub)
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

    init {
        viewModelScope.launch {
            selected.collect { d -> if (d != null) { loadStudio(); } }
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
        catch (e: UnsupportedOp) { toast(e.message ?: "Not supported", true) }
        catch (e: Exception) { toast(e.message ?: e.javaClass.simpleName, true) }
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
            } catch (e: Exception) { toast("Scan failed: ${e.message}", true) }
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

    fun connect(d: DeviceRecord) = viewModelScope.launch {
        hub.all(d).forEach { c ->
            if (c.state.value is LinkState.Connected) return@forEach
            try {
                c.connect()
                if (c.state.value == LinkState.Connected) learnFromInfo(d, c)
            } catch (e: Exception) {
                if (c.state.value !is LinkState.NeedsPairing) toast("${d.name}: ${e.message ?: "connection failed"}", true)
            }
        }
        d.linkedAudioId?.let { id -> devices.value.firstOrNull { it.id == id } }?.let { a ->
            hub.all(a).forEach { c -> if (c.state.value !is LinkState.Connected) runCatching { c.connect() } }
        }
        if (selected.value?.id == d.id) loadStudio()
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

    fun pair(c: DeviceController, input: String) = act { c.submitPairing(input) ; selected.value?.let { if (it.id == c.device.id) loadStudio() } }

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
        c.sendKey(k)
    }

    fun text(s: String) = act {
        val d = selected.value ?: return@act
        val c = hub.all(d).firstOrNull { it.supportsText && it.state.value == LinkState.Connected } ?: throw UnsupportedOp("Text input isn't available on ${d.name}")
        c.sendText(s)
    }

    fun setVolume(level: Int) = act {
        val d = selected.value ?: return@act
        (volumeController(d, _volumeTarget.value) ?: throw UnsupportedOp("No volume control")).setVolume(level)
    }

    // ---------------- apps ----------------

    fun loadApps() = viewModelScope.launch {
        val d = selected.value ?: return@launch
        _appsBusy.value = true
        try {
            val c = hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected && it.driverId == "adb" }
                ?: hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected }
                ?: throw UnsupportedOp("Connect ${d.name} to list its apps")
            _apps.value = c.apps()
        } catch (e: Exception) { _apps.value = emptyList(); toast(e.message ?: "Couldn't list apps", true) }
        finally { _appsBusy.value = false }
    }

    fun launch(a: TvApp) = act {
        val d = selected.value ?: return@act
        val c = hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected && it.driverId == "adb" && a.extra["link"] == null }
            ?: hub.all(d).firstOrNull { it.supportsApps && it.state.value == LinkState.Connected } ?: throw UnsupportedOp("Not connected")
        c.launchApp(a)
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
            patch(row.tweak.def.id) { it.copy(busy = false, error = e.message ?: "Failed") }
            toast("${row.tweak.def.label}: ${e.message}", true)
        }
    }

    fun runFallback(row: TweakRow) = act(row.tweak.variant?.fallback?.note) {
        val dev = devices.value.firstOrNull { it.id == row.deviceId } ?: return@act
        hub.runFallback(dev, row.tweak)
    }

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
