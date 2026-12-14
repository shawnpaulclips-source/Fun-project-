package com.funproject.tvstudio.ui.screens

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.control.RemoteKey
import com.funproject.tvstudio.ui.AppViewModel
import com.funproject.tvstudio.ui.components.ChoiceChips
import com.funproject.tvstudio.ui.components.KeyButton
import com.funproject.tvstudio.ui.components.Panel
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.SectionLabel
import com.funproject.tvstudio.ui.components.StatusDot
import com.funproject.tvstudio.ui.components.TrackSlider
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
fun RemoteScreen(vm: AppViewModel, onGoDevices: () -> Unit) {
    val d by vm.selected.collectAsState()
    val link by vm.selectedLink.collectAsState()
    val vol by vm.volume.collectAsState()
    val target by vm.volumeTarget.collectAsState()
    val devices by vm.devices.collectAsState()
    var pad by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }

    val dev = d
    if (dev == null) {
        EmptyState("No TV yet", "Find your TV on the Devices tab and it'll show up here.", "Find a TV", onGoDevices)
        return
    }
    val audio = dev.linkedAudioId?.let { id -> devices.firstOrNull { it.id == id } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 120.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(dev.name, style = Type.display, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(linkColor(link), pulsing = link == LinkState.Connecting || link is LinkState.NeedsPairing)
                    Spacer(Modifier.width(6.dp))
                    Text(linkText(link), style = Type.body, maxLines = 1)
                }
            }
            AnimatedContent(link, label = "conn", transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) }, contentKey = { it::class }) { l ->
                when (l) {
                    LinkState.Connected -> Spacer(Modifier.width(1.dp))
                    LinkState.Connecting -> androidx.compose.material3.CircularProgressIndicator(Modifier.padding(10.dp).size(24.dp), color = Palette.Ember, strokeWidth = 2.5.dp)
                    else -> PressButton(if (l is LinkState.Failed) "Retry" else "Connect", primary = true) { vm.connect(dev) }
                }
            }
        }
        Spacer(Modifier.height(22.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            KeyButton(Icons.Rounded.PowerSettingsNew, "Power", accent = true) { vm.key(RemoteKey.POWER) }
            KeyButton(Icons.AutoMirrored.Rounded.Input, "Input") { vm.key(RemoteKey.INPUT) }
            KeyButton(Icons.Rounded.Home, "Home") { vm.key(RemoteKey.HOME) }
            KeyButton(Icons.Rounded.Settings, "Settings") { vm.key(RemoteKey.SETTINGS) }
        }

        Spacer(Modifier.height(26.dp))
        DPad(Modifier.fillMaxWidth(0.82f).align(Alignment.CenterHorizontally)) { vm.key(it) }
        Spacer(Modifier.height(22.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            KeyButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { vm.key(RemoteKey.BACK) }
            KeyButton(Icons.Rounded.Menu, "Menu") { vm.key(RemoteKey.MENU) }
            KeyButton(Icons.Rounded.Dialpad, if (pad) "Hide" else "Numbers") { pad = !pad }
            KeyButton(Icons.Rounded.Keyboard, if (typing) "Done" else "Type") { typing = !typing }
        }

        AnimatedVisibility(typing, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Field("Text for the TV's search box", text, modifier = Modifier.weight(1f).focusRequester(focus)) { text = it }
                Spacer(Modifier.width(8.dp))
                PressButton("", icon = Icons.AutoMirrored.Rounded.Send, primary = true, enabled = text.isNotBlank()) { vm.text(text); text = "" }
            }
        }

        AnimatedVisibility(pad, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.padding(top = 16.dp)) {
                listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(-1, 0, -2)).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        row.forEach { n ->
                            when (n) {
                                -1 -> PressButton("Ch +", modifier = Modifier.width(84.dp), repeat = true) { vm.key(RemoteKey.CH_UP) }
                                -2 -> PressButton("Ch −", modifier = Modifier.width(84.dp), repeat = true) { vm.key(RemoteKey.CH_DOWN) }
                                else -> PressButton("$n", modifier = Modifier.width(84.dp)) { vm.key(RemoteKey.valueOf("NUM_$n")) }
                            }
                        }
                    }
                }
            }
        }

        SectionLabel("Volume") {
            if (audio != null) {
                ChoiceChips(listOf("tv" to "TV", "audio" to audio.name.take(14)), target) { vm.setVolumeTarget(it) }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Column {
                val v = vol
                if (v != null && !v.stepOnly) {
                    TrackSlider(v.level.toFloat(), 0f, v.max.toFloat(), 1f) { vm.setVolume(it.toInt()) }
                    Spacer(Modifier.height(12.dp))
                } else {
                    Text(if (v == null) "Level unknown until connected" else "This device only takes volume steps", style = Type.body)
                    Spacer(Modifier.height(12.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    KeyButton(Icons.AutoMirrored.Rounded.VolumeDown, "Down", size = 52.dp, repeat = true) { vm.key(RemoteKey.VOL_DOWN) }
                    KeyButton(Icons.AutoMirrored.Rounded.VolumeOff, if (v?.muted == true) "Muted" else "Mute", size = 52.dp, accent = v?.muted == true) { vm.key(RemoteKey.MUTE) }
                    KeyButton(Icons.AutoMirrored.Rounded.VolumeUp, "Up", size = 52.dp, repeat = true) { vm.key(RemoteKey.VOL_UP) }
                }
            }
        }

        SectionLabel("Playback")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            KeyButton(Icons.Rounded.FastRewind, "Rewind", size = 50.dp, repeat = true) { vm.key(RemoteKey.REWIND) }
            KeyButton(Icons.Rounded.PlayArrow, "Play/Pause", size = 50.dp) { vm.key(RemoteKey.PLAY_PAUSE) }
            KeyButton(Icons.Rounded.Stop, "Stop", size = 50.dp) { vm.key(RemoteKey.STOP) }
            KeyButton(Icons.Rounded.FastForward, "Forward", size = 50.dp, repeat = true) { vm.key(RemoteKey.FAST_FORWARD) }
        }

        SectionLabel("Shortcuts")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(RemoteKey.HDMI1, RemoteKey.HDMI2, RemoteKey.HDMI3).forEach { k ->
                PressButton(k.label, modifier = Modifier.weight(1f)) { vm.key(k) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(RemoteKey.PICTURE_MODE, RemoteKey.SOUND_MODE, RemoteKey.CAPTIONS).forEach { k ->
                PressButton(k.label, modifier = Modifier.weight(1f)) { vm.key(k) }
            }
        }

    }
}

/** Circular D-pad: four wedge zones plus a centre OK; the pressed wedge lights up and springs. */
@Composable
private fun DPad(modifier: Modifier, onKey: (RemoteKey) -> Unit) {
    var pressed by remember { mutableStateOf<RemoteKey?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val glow by animateFloatAsState(if (pressed != null) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "glow")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.aspectRatio(1f).semantics(mergeDescendants = true) {
            contentDescription = "Direction pad. Use actions for up, down, left, right and OK."
            customActions = listOf(
                RemoteKey.UP to "Up", RemoteKey.DOWN to "Down", RemoteKey.LEFT to "Left", RemoteKey.RIGHT to "Right", RemoteKey.OK to "OK",
            ).map { (k, n) -> CustomAccessibilityAction(n) { onKey(k); true } }
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { o ->
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val dx = o.x - c.x
                            val dy = o.y - c.y
                            val r = hypot(dx, dy)
                            val outer = size.width / 2f
                            if (r > outer) return@detectTapGestures
                            val k = if (r < outer * 0.34f) RemoteKey.OK else {
                                val a = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
                                when {
                                    abs(a) <= 45 -> RemoteKey.RIGHT
                                    a > 45 && a < 135 -> RemoteKey.DOWN
                                    a < -45 && a > -135 -> RemoteKey.UP
                                    else -> RemoteKey.LEFT
                                }
                            }
                            pressed = k; tick++
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onKey(k)
                            kotlinx.coroutines.coroutineScope {
                                val held = if (k == RemoteKey.OK) null else launch {
                                    delay(450)
                                    while (true) { onKey(k); delay(140) }
                                }
                                tryAwaitRelease()
                                held?.cancel()
                            }
                            pressed = null
                        }
                    )
                }
        ) {
            val r = size.minDimension / 2
            val c = center
            drawCircle(Brush.radialGradient(listOf(Palette.Lift, Palette.Raised), c, r), r, c)
            drawCircle(Palette.Line, r, c, style = Stroke(1.dp.toPx()))
            val wedgeAngle = mapOf(RemoteKey.RIGHT to 0f, RemoteKey.DOWN to 90f, RemoteKey.LEFT to 180f, RemoteKey.UP to 270f)
            wedgeAngle.forEach { (k, ang) ->
                val on = pressed == k
                rotate(ang, c) {
                    if (on) {
                        drawArc(
                            Palette.Ember.copy(alpha = 0.22f * glow), startAngle = -45f, sweepAngle = 90f, useCenter = true,
                            topLeft = Offset(c.x - r, c.y - r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2)
                        )
                    }
                    val tip = Offset(c.x + r * 0.78f, c.y)
                    val p = Path().apply {
                        moveTo(tip.x, tip.y)
                        lineTo(tip.x - r * 0.11f, tip.y - r * 0.1f)
                        lineTo(tip.x - r * 0.11f, tip.y + r * 0.1f)
                        close()
                    }
                    drawPath(p, if (on) Palette.Ember else Palette.Cream.copy(alpha = 0.75f))
                }
            }
            listOf(45f, 135f, 225f, 315f).forEach { a ->
                rotate(a, c) { drawLine(Palette.Line, Offset(c.x + r * 0.36f, c.y), Offset(c.x + r * 0.96f, c.y), 1.dp.toPx()) }
            }
            val okOn = pressed == RemoteKey.OK
            val okR = r * 0.32f * (if (okOn) 1f - 0.06f * glow else 1f)
            drawCircle(if (okOn) Palette.EmberDeep else Palette.Ember, okR, c)
        }
        Text("OK", style = Type.title.copy(color = Palette.Ink))
    }
}

@Composable
fun EmptyState(title: String, body: String, action: String?, onAction: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawRoundRect(Palette.Line, style = Stroke(2.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()),
                    topLeft = Offset(0f, size.height * 0.12f), size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.62f))
                drawLine(Palette.Line, Offset(size.width * 0.35f, size.height * 0.9f), Offset(size.width * 0.65f, size.height * 0.9f), 2.dp.toPx())
                drawCircle(Palette.Ember, 5.dp.toPx(), Offset(size.width * 0.5f, size.height * 0.43f))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = Type.title)
        Spacer(Modifier.height(6.dp))
        Text(body, style = Type.body, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(18.dp))
            PressButton(action, primary = true, onClick = onAction)
        }
    }
}
