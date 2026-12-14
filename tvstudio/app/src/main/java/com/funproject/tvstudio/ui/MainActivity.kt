package com.funproject.tvstudio.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.funproject.tvstudio.capture.Capture
import com.funproject.tvstudio.control.DeviceController
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.PairingPrompt
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.StatusDot
import com.funproject.tvstudio.ui.screens.AppsScreen
import com.funproject.tvstudio.ui.screens.CaptureRequest
import com.funproject.tvstudio.ui.screens.CaptureScreen
import com.funproject.tvstudio.ui.screens.DevicesScreen
import com.funproject.tvstudio.ui.screens.Field
import com.funproject.tvstudio.ui.screens.RemoteScreen
import com.funproject.tvstudio.ui.screens.StudioScreen
import com.funproject.tvstudio.ui.screens.driverLabel
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.TvStudioTheme
import com.funproject.tvstudio.ui.theme.Type
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class Tab(val label: String, val icon: ImageVector) {
    REMOTE("Remote", Icons.Rounded.Gamepad),
    STUDIO("Studio", Icons.Rounded.Tune),
    APPS("Apps", Icons.Rounded.Apps),
    CAPTURE("Capture", Icons.Rounded.Videocam),
    DEVICES("Devices", Icons.Rounded.Devices),
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private var pendingCapture: CaptureRequest? = null

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val req = pendingCapture ?: return@registerForActivityResult
        pendingCapture = null
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            Capture.start(this, res.resultCode, data, req.replay, req.mirror, req.windowSec, req.quality)
        } else vm.toast("Screen capture wasn't allowed", true)
    }

    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) vm.toast("Recording video only: no permission to capture app audio")
        askProjection()
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val apkPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.sideload(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { TvStudioTheme { Root(vm, onStartCapture = ::startCapture, onPickApk = { apkPicker.launch("application/vnd.android.package-archive") }) } }
    }

    /** Coming back to the app: the TV may have slept or the Wi-Fi changed, so relink with saved credentials. */
    override fun onStart() {
        super.onStart()
        vm.autoConnect()
    }

    private fun startCapture(req: CaptureRequest) {
        pendingCapture = req
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else askProjection()
    }

    private fun askProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projection.launch(mpm.createScreenCaptureIntent())
    }
}

@Composable
private fun Root(vm: AppViewModel, onStartCapture: (CaptureRequest) -> Unit, onPickApk: () -> Unit) {
    val devices by vm.devices.collectAsState()
    var tab by rememberSaveable { mutableStateOf(if (devices.isEmpty()) Tab.DEVICES else Tab.REMOTE) }

    Box(Modifier.fillMaxSize().background(Palette.Ink)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            AnimatedContent(
                tab,
                transitionSpec = {
                    (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 24 }) togetherWith
                        fadeOut(tween(140))
                },
                modifier = Modifier.weight(1f),
                label = "tab",
            ) { t ->
                when (t) {
                    Tab.REMOTE -> RemoteScreen(vm) { tab = Tab.DEVICES }
                    Tab.STUDIO -> StudioScreen(vm) { tab = Tab.DEVICES }
                    Tab.APPS -> AppsScreen(vm, onPickApk) { tab = Tab.DEVICES }
                    Tab.CAPTURE -> CaptureScreen(vm, onStartCapture)
                    Tab.DEVICES -> DevicesScreen(vm)
                }
            }
        }
        NavBar(tab, Modifier.align(Alignment.BottomCenter)) { tab = it }
        Toasts(vm, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
        PairingHost(vm)
    }
}

@Composable
private fun NavBar(tab: Tab, modifier: Modifier, onTab: (Tab) -> Unit) {
    val capture by com.funproject.tvstudio.capture.Capture.state.collectAsState()
    Box(
        modifier
            .fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Palette.Ink.copy(alpha = 0.92f), Palette.Ink)))
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(22.dp)).background(Palette.Surface).border(1.dp, Palette.Line, RoundedCornerShape(22.dp))
        ) {
            val slot = maxWidth / Tab.entries.size
            val x by animateDpAsState(slot * tab.ordinal, spring(dampingRatio = 0.72f, stiffness = 420f), label = "nav")
            Box(Modifier.offset(x = x + slot / 2 - 22.dp, y = 6.dp).size(44.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(Palette.Ember))
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { t ->
                    val on = t == tab
                    val tint by animateColorAsState(if (on) Palette.Cream else Palette.Faint, tween(200), label = "tint")
                    val scale by animateFloatAsState(if (on) 1.08f else 1f, spring(dampingRatio = 0.5f), label = "s")
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onTab(t) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box {
                            Icon(t.icon, t.label, tint = tint, modifier = Modifier.size(22.dp).scale(scale))
                            if (t == Tab.CAPTURE && capture.running) {
                                Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp).size(7.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Rose))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(t.label, style = Type.caption.copy(color = tint))
                    }
                }
            }
        }
    }
}

@Composable
private fun Toasts(vm: AppViewModel, modifier: Modifier) {
    val toasts by vm.toasts.collectAsState()
    Column(modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        toasts.forEach { t ->
            key(t.id) {
                var shown by remember { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
                AnimatedVisibility(shown, enter = fadeIn(tween(180)) + slideInVertically(spring(dampingRatio = 0.7f)) { -it }, exit = fadeOut()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Palette.Lift)
                            .border(1.dp, if (t.error) Palette.Rose.copy(alpha = 0.6f) else Palette.Line, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (t.error) Palette.Rose else Palette.Teal))
                        Spacer(Modifier.width(10.dp))
                        Text(t.text, style = Type.body.copy(color = Palette.Cream))
                    }
                }
            }
        }
    }
}

/** Watches every connection of the selected device and its linked soundbar; surfaces a pairing dialog when one asks. */
@Composable
private fun PairingHost(vm: AppViewModel) {
    val sel by vm.selected.collectAsState()
    val devices by vm.devices.collectAsState()
    val controllers = remember(sel, devices) {
        val d = sel ?: return@remember emptyList<DeviceController>()
        val audio = d.linkedAudioId?.let { id -> devices.firstOrNull { it.id == id } }
        vm.controllers(d) + (audio?.let { vm.controllers(it) } ?: emptyList())
    }
    val flow = remember(controllers) {
        if (controllers.isEmpty()) flowOf(emptyList())
        else combine(controllers.map { c -> c.state.map { c to it } }) { it.toList() }
    }
    val states by flow.collectAsState(emptyList())
    val asking = states.firstOrNull { it.second is LinkState.NeedsPairing } ?: return
    val prompt = (asking.second as LinkState.NeedsPairing).prompt
    PairingDialog(vm, asking.first, prompt)
}

@Composable
private fun PairingDialog(vm: AppViewModel, c: DeviceController, p: PairingPrompt) {
    val scope = rememberCoroutineScope()
    var input by remember(c) { mutableStateOf("") }
    var busy by remember(c) { mutableStateOf(false) }
    var error by remember(c) { mutableStateOf<String?>(null) }
    val needsInput = p.kind != PairingPrompt.Kind.ACCEPT_ON_TV
    val full = input.isNotBlank() && (p.inputLength == null || input.length == p.inputLength)

    fun submit() {
        if (busy || !full) return
        busy = true; error = null
        scope.launch {
            val err = vm.pair(c, input)
            busy = false
            if (err != null) { error = err; input = "" }
        }
    }

    Dialog(onDismissRequest = { if (!busy) vm.dismissPairing(c) }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.Surface)
                .border(1.dp, (if (error != null) Palette.Rose else Palette.Ember).copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .padding(22.dp)
                .animateContentSize()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (error != null) Palette.Rose else Palette.Ember, pulsing = error == null)
                Spacer(Modifier.width(8.dp))
                Text("${c.device.name} · ${driverLabel(c.driverId)}".uppercase(), style = Type.caption)
            }
            Spacer(Modifier.height(10.dp))
            Text(p.title, style = Type.title)
            Spacer(Modifier.height(6.dp))
            Text(p.message, style = Type.body)
            if (needsInput) {
                Spacer(Modifier.height(14.dp))
                Field(
                    when (p.kind) {
                        PairingPrompt.Kind.PIN -> "Code on the TV"
                        PairingPrompt.Kind.PSK -> "Pre-shared key"
                        else -> "Token"
                    },
                    input,
                    if (p.kind == PairingPrompt.Kind.PIN && p.inputLength == 4) KeyboardType.NumberPassword else KeyboardType.Ascii,
                ) { v ->
                    error = null
                    input = if (p.kind == PairingPrompt.Kind.PIN) normalizeCode(v).take(p.inputLength ?: 12) else v
                    // A fixed-length code is complete the moment the last character lands: send it.
                    if (p.kind == PairingPrompt.Kind.PIN && p.inputLength != null && input.length == p.inputLength) submit()
                }
            }
            androidx.compose.animation.AnimatedVisibility(error != null) {
                Text(error ?: "", style = Type.body.copy(color = Palette.Rose), modifier = Modifier.padding(top = 10.dp))
            }
            if (busy) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = Palette.Ember, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Checking with the TV…", style = Type.body)
                }
            }
            Spacer(Modifier.height(18.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (needsInput) PressButton("Pair", primary = true, enabled = full && !busy) { submit() }
                if (p.kind == PairingPrompt.Kind.PIN) PressButton("New code", enabled = !busy) { error = null; input = ""; vm.restartPairing(c) }
                PressButton("Cancel", enabled = !busy) { vm.dismissPairing(c) }
            }
        }
    }
}

/** Codes are typed off a TV across the room: drop spaces and fix the usual O/0, I/1 slips. */
private fun normalizeCode(v: String): String =
    v.uppercase().filter { !it.isWhitespace() && it != '-' }.map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }.joinToString("")
