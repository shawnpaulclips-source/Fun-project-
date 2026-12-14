package com.funproject.tvstudio.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.capture.CaptureStatus
import com.funproject.tvstudio.ui.AppViewModel
import com.funproject.tvstudio.ui.components.ChoiceChips
import com.funproject.tvstudio.ui.components.Panel
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.SectionLabel
import com.funproject.tvstudio.ui.components.Toggle
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type

data class CaptureRequest(val replay: Boolean, val mirror: Boolean, val windowSec: Int, val quality: String)

private val WINDOWS = listOf(15, 30, 60, 120, 300)

@Composable
fun CaptureScreen(vm: AppViewModel, onStart: (CaptureRequest) -> Unit) {
    val s by vm.capture.collectAsState()
    var replay by rememberSaveable { mutableStateOf(true) }
    var mirror by rememberSaveable { mutableStateOf(false) }
    var window by rememberSaveable { mutableIntStateOf(30) }
    var quality by rememberSaveable { mutableStateOf("balanced") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 120.dp)) {
        Text("Capture", style = Type.display)
        Text("Replay buffer and live mirroring from this phone.", style = Type.body)
        Spacer(Modifier.height(18.dp))

        AnimatedContent(s.running, transitionSpec = { (fadeIn(tween(240)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(160)) }, label = "cap") { running ->
            if (running) LivePanel(vm, s) else SetupPanel(replay, mirror, window, quality,
                onReplay = { replay = it }, onMirror = { mirror = it }, onWindow = { window = it }, onQuality = { quality = it },
                onStart = { onStart(CaptureRequest(replay, mirror, window, quality)) })
        }

        s.error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = Type.body.copy(color = Palette.Rose))
        }

        if (s.running && s.mirror) MirrorPanel(vm, s)

        s.lastClip?.let { uri ->
            val ctx = LocalContext.current
            SectionLabel("Last clip")
            PressButton("Open clip", icon = Icons.Rounded.Movie) {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { vm.toast("No video player installed", true) }
            }
        }
    }
}

@Composable
private fun SetupPanel(
    replay: Boolean, mirror: Boolean, window: Int, quality: String,
    onReplay: (Boolean) -> Unit, onMirror: (Boolean) -> Unit, onWindow: (Int) -> Unit, onQuality: (String) -> Unit, onStart: () -> Unit,
) {
    Column {
        Panel(Modifier.fillMaxWidth()) {
            Column {
                OptionRow("Replay buffer", "Keeps the last ${label(window)} in memory. Save a clip any time from here or the notification.", replay, onReplay)
                Spacer(Modifier.height(14.dp))
                OptionRow("Mirror to TV", "Streams the screen as MPEG-TS over your LAN and pushes it to a DLNA TV. Expect 1–3 s of delay.", mirror, onMirror)
            }
        }
        SectionLabel("Replay length")
        ChoiceChips(WINDOWS.map { it.toString() to label(it) }, window.toString(), enabled = replay) { onWindow(it.toInt()) }
        SectionLabel("Quality")
        ChoiceChips(listOf("low_latency" to "Fast · 720p", "balanced" to "Balanced · 1080p", "high" to "High · 1080p60"), quality) { onQuality(it) }
        Spacer(Modifier.height(6.dp))
        Text("Long sessions heat the phone. Bitrate drops on its own as it warms up.", style = Type.body)
        Spacer(Modifier.height(18.dp))
        PressButton("Start capture", icon = Icons.Rounded.FiberManualRecord, primary = true, enabled = replay || mirror, modifier = Modifier.fillMaxWidth(), onClick = onStart)
    }
}

@Composable
private fun OptionRow(title: String, body: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.label)
            Text(body, style = Type.body)
        }
        Spacer(Modifier.width(12.dp))
        Toggle(on) { onChange(it) }
    }
}

@Composable
private fun LivePanel(vm: AppViewModel, s: CaptureStatus) {
    val pulse = rememberInfiniteTransition(label = "rec")
    val a by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    val fill by animateFloatAsState(if (s.windowSec > 0) (s.bufferedSec.toFloat() / s.windowSec).coerceIn(0f, 1f) else 0f, tween(500), label = "fill")
    Panel(Modifier.fillMaxWidth(), accent = Palette.Ember) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 10.dp.toPx()
                        drawArc(Palette.Lift, -90f, 360f, false, style = Stroke(w, cap = StrokeCap.Round), topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w))
                        drawArc(Palette.Ember, -90f, 360f * fill, false, style = Stroke(w, cap = StrokeCap.Round), topLeft = Offset(w / 2, w / 2), size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (s.replay) "${s.bufferedSec}s" else "LIVE", style = Type.monoBig)
                        Text(if (s.replay) "of ${label(s.windowSec)}" else "mirroring", style = Type.caption)
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(10.dp)) { drawCircle(Palette.Rose.copy(alpha = a)) }
                        Spacer(Modifier.width(8.dp))
                        Text("Recording", style = Type.label)
                    }
                    Spacer(Modifier.height(8.dp))
                    Stat("Video", if (s.width > 0) "${s.width}×${s.height} · ${s.fps} fps" else "starting…")
                    Stat("Bitrate", "${s.bitrateKbps / 1000.0} Mbps".replace(".0 ", " "))
                    Stat("Audio", s.audio)
                    Stat("Buffer", "${s.bufferedMb} MB")
                    Stat("Thermal", s.thermal, if (s.thermal == "normal" || s.thermal == "light") Palette.Teal else Palette.Amber)
                }
            }
            Spacer(Modifier.height(16.dp))
            if (s.replay) {
                Text("Save the last…", style = Type.caption)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WINDOWS.filter { it <= s.windowSec }.takeLast(3).forEach { w ->
                        PressButton(label(w), icon = Icons.Rounded.Save, primary = w == s.windowSec, modifier = Modifier.weight(1f)) { vm.saveClip(w) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Buffer length", style = Type.caption)
                Spacer(Modifier.height(8.dp))
                ChoiceChips(WINDOWS.map { it.toString() to label(it) }, s.windowSec.toString()) { vm.setWindow(it.toInt()) }
                Spacer(Modifier.height(12.dp))
            }
            PressButton("Stop capture", icon = Icons.Rounded.Stop, danger = true, modifier = Modifier.fillMaxWidth()) { vm.stopCapture() }
        }
    }
}

@Composable
private fun MirrorPanel(vm: AppViewModel, s: CaptureStatus) {
    val clip = LocalClipboardManager.current
    val devices by vm.devices.collectAsState()
    val renderers = remember(devices) { vm.renderers() }
    SectionLabel("Mirror · ${s.viewers} watching")
    Panel(Modifier.fillMaxWidth()) {
        Column {
            Text("Stream address", style = Type.caption)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.streamUrl ?: "starting…", style = Type.mono, modifier = Modifier.weight(1f))
                s.streamUrl?.let { url ->
                    PressButton("", icon = Icons.Rounded.ContentCopy) { clip.setText(AnnotatedString(url)); vm.toast("Copied") }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Open it in VLC or any player on the LAN, or push it to a TV below.", style = Type.body)
            if (renderers.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("No saved device advertises a DLNA renderer. Scan again with the TV on.", style = Type.body)
            }
            renderers.forEach { d ->
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.name, style = Type.label, modifier = Modifier.weight(1f))
                    PressButton("Cast", icon = Icons.Rounded.Cast, primary = true, enabled = s.streamUrl != null) { vm.castTo(d) }
                    Spacer(Modifier.width(8.dp))
                    PressButton("", icon = Icons.Rounded.StopScreenShare) { vm.stopCast(d) }
                }
            }
        }
    }
}

@Composable
private fun Stat(k: String, v: String, color: androidx.compose.ui.graphics.Color = Palette.Cream) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(k, style = Type.caption, modifier = Modifier.width(64.dp))
        Text(v, style = Type.mono.copy(color = color), maxLines = 1)
    }
}

private fun label(sec: Int) = if (sec < 60) "${sec}s" else "${sec / 60} min"
