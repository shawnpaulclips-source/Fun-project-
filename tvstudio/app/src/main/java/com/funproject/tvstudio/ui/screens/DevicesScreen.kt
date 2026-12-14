package com.funproject.tvstudio.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.discovery.Found
import com.funproject.tvstudio.ui.AppViewModel
import com.funproject.tvstudio.ui.components.ChoiceChips
import com.funproject.tvstudio.ui.components.Clickable
import com.funproject.tvstudio.ui.components.Monogram
import com.funproject.tvstudio.ui.components.Panel
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.Radar
import com.funproject.tvstudio.ui.components.SectionLabel
import com.funproject.tvstudio.ui.components.StatusDot
import com.funproject.tvstudio.ui.components.Toggle
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type

fun linkColor(s: LinkState): Color = when (s) {
    LinkState.Connected -> Palette.Teal
    LinkState.Connecting -> Palette.Amber
    is LinkState.NeedsPairing -> Palette.Ember
    is LinkState.Failed -> Palette.Rose
    LinkState.Idle -> Palette.Faint
}

fun linkText(s: LinkState): String = when (s) {
    LinkState.Connected -> "Connected"
    LinkState.Connecting -> "Connecting…"
    is LinkState.NeedsPairing -> "Waiting to pair"
    is LinkState.Failed -> s.message
    LinkState.Idle -> "Not connected"
}

@Composable
fun DevicesScreen(vm: AppViewModel) {
    val devices by vm.devices.collectAsState()
    val selected by vm.selected.collectAsState()
    val scan by vm.scan.collectAsState()
    val scanning by vm.scanning.collectAsState()
    var sheetFor by remember { mutableStateOf<DeviceRecord?>(null) }
    var manual by remember { mutableStateOf(false) }

    // First launch with nothing saved: start looking straight away instead of making them find the button.
    var autoScanned by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!autoScanned && devices.isEmpty() && !scanning) { autoScanned = true; vm.scan() }
    }

    val known = devices.map { it.host to it.platform }.toSet()
    val fresh = scan.filter { (it.host to it.platform) !in known }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 120.dp)) {
        item {
            Text("Devices", style = Type.display)
            Spacer(Modifier.height(4.dp))
            Text("TVs, soundbars and receivers on this network.", style = Type.body)
            Spacer(Modifier.height(18.dp))
            Panel(Modifier.fillMaxWidth(), accent = if (scanning) Palette.Ember else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Radar(scanning, Modifier.size(76.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (scanning) "Listening…" else "Find devices", style = Type.title)
                        Text(
                            if (scanning) "Checking every device on your Wi-Fi. Make sure the TV is switched on. ${if (scan.isEmpty()) "Nothing yet." else "${scan.size} found so far."}"
                            else "Phone and TV need to be on the same Wi-Fi.",
                            style = Type.body,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (scanning) PressButton("Stop", icon = Icons.Rounded.Stop) { vm.stopScan() }
                            else PressButton("Scan", icon = Icons.Rounded.Search, primary = true) { vm.scan() }
                            PressButton("By IP", icon = Icons.Rounded.Add) { manual = true }
                        }
                    }
                }
            }
        }

        if (fresh.isNotEmpty()) {
            item { SectionLabel("Found · tap to add") }
            items(fresh, key = { "f:" + it.host + it.platform }) { f -> FoundRow(vm, f) }
        }

        item { SectionLabel("Saved") }
        if (devices.isEmpty()) {
            item { Text(if (scanning) "Tap anything found above to save it. Taking long? Add the TV by its IP address, shown in its network settings." else "Nothing saved yet. Scan again, or add a device by IP.", style = Type.body, modifier = Modifier.padding(vertical = 8.dp)) }
        }
        items(devices, key = { it.id }) { d ->
            DeviceRow(vm, d, d.id == selected?.id, onSettings = { sheetFor = d })
            Spacer(Modifier.height(8.dp))
        }
    }

    sheetFor?.let { d -> DeviceSheet(vm, devices.firstOrNull { it.id == d.id } ?: d) { sheetFor = null } }
    if (manual) ManualAddSheet(vm) { manual = false }
}

@Composable
private fun FoundRow(vm: AppViewModel, f: Found) {
    val p = vm.caps.platform(f.platform)
    Clickable(Modifier.fillMaxWidth().padding(vertical = 2.dp), onClick = { vm.add(f) }) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Monogram(p?.label ?: "?", tint = if (p == null) Palette.Faint else Palette.Ember)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, style = Type.label)
                Text(listOfNotNull(p?.label ?: "Unknown platform", f.model, f.year?.toString(), f.host).joinToString(" · "), style = Type.body)
            }
            Icon(Icons.Rounded.Add, "Add", tint = Palette.Ember)
        }
    }
}

@Composable
private fun DeviceRow(vm: AppViewModel, d: DeviceRecord, selected: Boolean, onSettings: () -> Unit) {
    val primary = remember(d) { vm.hub.primary(d) }
    val state by (primary?.state ?: kotlinx.coroutines.flow.MutableStateFlow(LinkState.Idle)).collectAsState()
    val p = vm.caps.platform(d.platform)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Palette.Raised else Palette.Surface)
            .border(1.dp, if (selected) Palette.Ember.copy(alpha = 0.6f) else Palette.Line, RoundedCornerShape(18.dp))
            .animateContentSize()
    ) {
        Clickable(Modifier.fillMaxWidth(), onClick = { vm.select(d); if (state !is LinkState.Connected) vm.connect(d) }) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(Palette.Lift), contentAlignment = Alignment.Center) {
                    Icon(if (d.kind == "audio") Icons.Rounded.Speaker else Icons.Rounded.Tv, null, tint = if (selected) Palette.Ember else Palette.Cream)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, style = Type.label)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(linkColor(state), pulsing = state == LinkState.Connecting || state is LinkState.NeedsPairing)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            listOfNotNull(linkText(state), p?.label, d.modelYear?.toString()).joinToString(" · "),
                            style = Type.body, maxLines = 1,
                        )
                    }
                }
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))) {
                    Clickable(Modifier.fillMaxSize(), onClick = onSettings) {
                        Icon(Icons.Rounded.Tune, "Device settings", tint = Palette.Muted, modifier = Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DeviceSheet(vm: AppViewModel, d: DeviceRecord, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val devices by vm.devices.collectAsState()
    val p = vm.caps.platform(d.platform)
    var name by remember(d.id) { mutableStateOf(d.name) }
    var mac by remember(d.id) { mutableStateOf(d.mac ?: "") }
    var host by remember(d.id) { mutableStateOf(d.host) }
    var confirmForget by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Palette.Surface, scrimColor = Color.Black.copy(alpha = 0.6f)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text(d.name, style = Type.title)
            Text(listOfNotNull(p?.label, d.model, d.host).joinToString(" · "), style = Type.body)
            p?.notes?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(8.dp)); Text(it, style = Type.body) }

            SectionLabel("Identity")
            Field("Name", name) { name = it }
            Spacer(Modifier.height(8.dp))
            Field("IP address", host, KeyboardType.Uri) { host = it }
            Spacer(Modifier.height(8.dp))
            Field("MAC (for Wake-on-LAN)", mac, KeyboardType.Ascii) { mac = it }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PressButton("Save", icon = Icons.Rounded.Check, primary = true) {
                    val hostChanged = host.trim() != d.host
                    vm.update(d.copy(name = name.trim().ifBlank { d.name }, host = host.trim(), mac = mac.trim().ifBlank { null }), reconnect = hostChanged)
                    vm.toast("Saved")
                }
                PressButton("Reconnect", icon = Icons.Rounded.Refresh) { vm.update(d, reconnect = true) }
                PressButton("Wake", icon = Icons.Rounded.Bolt, enabled = d.mac != null) { vm.wake(d) }
            }

            if (p != null && p.years.size >= 2) {
                SectionLabel("Model year") { Text(if (d.modelYear == null) "auto: newest" else "", style = Type.caption) }
                Text("Capabilities change by year. Detection is a guess, so fix it here if it's wrong.", style = Type.body)
                Spacer(Modifier.height(10.dp))
                val years = (p.years[0]..p.years[1]).toList().reversed()
                ChoiceChips(listOf("auto" to "Auto") + years.map { it.toString() to it.toString() }, d.modelYear?.toString() ?: "auto") {
                    vm.update(d.copy(modelYear = it.toIntOrNull()))
                }
            }

            val optional = vm.hub.optionalDrivers(d)
            if (optional.isNotEmpty()) {
                SectionLabel("Extra connections")
                optional.forEach { drv ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(driverLabel(drv), style = Type.label)
                            Text(driverHint(drv), style = Type.body)
                        }
                        Spacer(Modifier.width(12.dp))
                        Toggle(drv in d.enabledDrivers) { vm.toggleDriver(d, drv, it) }
                    }
                }
            }

            ConnectionList(vm, d)

            if (d.kind == "tv") {
                val audio = devices.filter { it.kind == "audio" }
                SectionLabel("Sound goes to")
                if (audio.isEmpty()) Text("Add a soundbar or receiver to route sound tweaks and volume to it.", style = Type.body)
                else ChoiceChips(listOf("none" to "TV speakers") + audio.map { it.id to it.name }, d.linkedAudioId ?: "none") { id ->
                    vm.linkAudio(d, audio.firstOrNull { it.id == id })
                }
            }

            SectionLabel("Danger")
            AnimatedVisibility(!confirmForget, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                PressButton("Forget device", icon = Icons.Rounded.DeleteOutline, danger = true) { confirmForget = true }
            }
            AnimatedVisibility(confirmForget, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Text("This removes the device and its pairing keys. You'll have to pair again.", style = Type.body)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PressButton("Forget", danger = true) { vm.forget(d); onDismiss() }
                        PressButton("Keep it") { confirmForget = false }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionList(vm: AppViewModel, d: DeviceRecord) {
    val controllers = remember(d) { vm.controllers(d) }
    if (controllers.isEmpty()) return
    SectionLabel("Connections")
    controllers.forEach { c ->
        val s by c.state.collectAsState()
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusDot(linkColor(s), pulsing = s == LinkState.Connecting)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(driverLabel(c.driverId), style = Type.label)
                Text(linkText(s), style = Type.body, maxLines = 2)
            }
            if (s !is LinkState.Connected && s != LinkState.Connecting) {
                PressButton("Connect") { vm.connect(d) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManualAddSheet(vm: AppViewModel, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var host by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("tv") }
    var platform by remember { mutableStateOf<String?>(null) }
    val valid = platform != null && Regex("^[A-Za-z0-9.-]+$").matches(host.trim())

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Palette.Surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).navigationBarsPadding().padding(bottom = 24.dp)) {
            Text("Add by IP", style = Type.title)
            Text("For devices discovery misses (guest VLANs, mDNS-blocking routers).", style = Type.body)
            Spacer(Modifier.height(14.dp))
            Field("IP address", host, KeyboardType.Uri) { host = it }
            Spacer(Modifier.height(8.dp))
            Field("Name (optional)", name) { name = it }
            SectionLabel("Type")
            ChoiceChips(listOf("tv" to "TV", "audio" to "Soundbar / receiver"), kind) { kind = it; platform = null }
            SectionLabel("Platform")
            ChoiceChips(vm.caps.platforms(kind).map { it.id to it.label }, platform) { platform = it }
            Spacer(Modifier.height(18.dp))
            PressButton("Add and connect", icon = Icons.Rounded.Link, primary = true, enabled = valid, modifier = Modifier.fillMaxWidth()) {
                vm.addManual(host, platform!!, name)
                onDismiss()
            }
        }
    }
}

@Composable
fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        textStyle = Type.mono,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Palette.Ember, unfocusedBorderColor = Palette.Line,
            focusedLabelColor = Palette.Ember, unfocusedLabelColor = Palette.Muted, cursorColor = Palette.Ember,
            focusedContainerColor = Palette.Raised, unfocusedContainerColor = Palette.Raised,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

fun driverLabel(id: String): String = when (id) {
    "lg_webos" -> "webOS (SSAP)"
    "samsung_tizen" -> "Samsung local API"
    "smartthings" -> "SmartThings cloud"
    "roku" -> "Roku ECP"
    "sony_bravia" -> "BRAVIA REST + IRCC"
    "vizio" -> "SmartCast"
    "philips_jointspace" -> "JointSpace"
    "atv_remote" -> "Android TV Remote"
    "adb" -> "ADB (network debugging)"
    "dlna" -> "DLNA / UPnP"
    "hisense_mqtt" -> "VIDAA MQTT"
    "sonos" -> "Sonos UPnP"
    "denon" -> "Denon/Marantz telnet"
    "yamaha_yxc" -> "MusicCast (YXC)"
    "onkyo_eiscp" -> "eISCP"
    "sony_audio" -> "Sony Audio Control API"
    "lg_temescal" -> "LG soundbar (port 9741)"
    "bose_soundtouch" -> "SoundTouch API"
    else -> id
}

fun driverHint(id: String): String = when (id) {
    "adb" -> "Unlocks picture/sound settings, app list and sideloading. Turn on Developer options → Network debugging on the TV first."
    "atv_remote" -> "Keys, text input and app links. Pairs with a code shown on the TV."
    "smartthings" -> "Picture and sound modes Samsung only exposes through the cloud. Needs a personal access token."
    "dlna" -> "Volume, mute and casting via UPnP."
    else -> "Additional control channel."
}
