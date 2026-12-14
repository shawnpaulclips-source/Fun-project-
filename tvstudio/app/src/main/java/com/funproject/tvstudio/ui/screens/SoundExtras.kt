package com.funproject.tvstudio.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.boost.TvBooster
import com.funproject.tvstudio.calls.CallAction
import com.funproject.tvstudio.control.LinkState
import com.funproject.tvstudio.device.DeviceRecord
import com.funproject.tvstudio.ui.AppViewModel
import com.funproject.tvstudio.ui.components.ChoiceChips
import com.funproject.tvstudio.ui.components.Panel
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.StatusDot
import com.funproject.tvstudio.ui.components.Toggle
import com.funproject.tvstudio.ui.components.TrackSlider
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type
import kotlin.math.roundToInt

/** Human name for a platform id, for sentences like "Samsung TVs don't…". */
fun platformName(id: String): String = when (id) {
    "samsung_tizen" -> "Samsung"
    "lg_webos" -> "LG webOS"
    "google_tv" -> "Google TV"
    "android_tv" -> "Android TV"
    "tcl" -> "TCL"
    "roku" -> "Roku"
    "fire_tv" -> "Fire TV"
    "sony_bravia" -> "Sony BRAVIA"
    "vizio" -> "Vizio"
    "hisense_vidaa" -> "Hisense VIDAA"
    "philips" -> "Philips"
    "panasonic" -> "Panasonic"
    else -> id.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

/** Shown above the Studio when the TV isn't connected, so dead controls never look broken. */
@Composable
fun ConnectBanner(vm: AppViewModel, d: DeviceRecord) {
    val link by vm.selectedLink.collectAsState()
    AnimatedVisibility(link != LinkState.Connected, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Panel(Modifier.fillMaxWidth().padding(bottom = 10.dp), accent = if (link is LinkState.Failed) Palette.Rose else Palette.Amber) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (link) {
                    LinkState.Connecting -> CircularProgressIndicator(Modifier.size(20.dp), color = Palette.Amber, strokeWidth = 2.dp)
                    else -> Icon(Icons.Rounded.WifiOff, null, tint = if (link is LinkState.Failed) Palette.Rose else Palette.Amber)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when (link) {
                            LinkState.Connecting -> "Connecting to ${d.name}…"
                            is LinkState.NeedsPairing -> "Waiting for you to approve"
                            is LinkState.Failed -> "Can't reach ${d.name}"
                            else -> "Not connected"
                        },
                        style = Type.label,
                    )
                    Text(
                        when (val l = link) {
                            LinkState.Connecting -> "Settings will fill in once it answers."
                            is LinkState.NeedsPairing -> l.prompt.message
                            is LinkState.Failed -> l.message
                            else -> "Connect to read and change settings."
                        },
                        style = Type.body, maxLines = 2,
                    )
                }
                if (link != LinkState.Connecting && link !is LinkState.NeedsPairing) {
                    Spacer(Modifier.width(8.dp))
                    PressButton(if (link is LinkState.Failed) "Retry" else "Connect", primary = true) { vm.connect(d) }
                }
            }
        }
    }
}

/** Volume Boost, 100–200 %, driven through the companion app on Android-based TVs. */
@Composable
fun BoostCard(vm: AppViewModel, d: DeviceRecord) {
    val b by vm.boost.collectAsState()
    val link by vm.selectedLink.collectAsState()
    val can = vm.canBoost(d)
    val adb = vm.boostAdbEnabled(d)
    val status = b.status
    val accent = when {
        b.error != null -> Palette.Rose
        status?.effective == true -> Palette.Ember
        else -> null
    }
    Panel(Modifier.fillMaxWidth().animateContentSize(), accent = accent) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.GraphicEq, null, tint = if (b.on && can && adb) Palette.Ember else Palette.Muted)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Volume boost", style = Type.title)
                    Text("Up to 200%, past the TV's own maximum", style = Type.caption)
                }
                if (can && adb) Toggle(b.on, enabled = !b.busy) { vm.setBoost(b.percent, it) }
            }
            Spacer(Modifier.height(12.dp))
            when {
                !can -> Text(
                    "${platformName(d.platform)} TVs don't let other apps process their sound, so a real boost isn't possible here. " +
                        "Boost works on Google TV, Android TV, Fire TV, TCL, Sony and Philips Android models. " +
                        "If your sound goes through a soundbar or receiver, link it in Devices and use its night or dialogue modes instead.",
                    style = Type.body,
                )
                !adb -> {
                    Text(
                        "The boost runs as a tiny helper app on the TV, installed and controlled over network debugging. Turn it on once:",
                        style = Type.body,
                    )
                    Spacer(Modifier.height(8.dp))
                    Steps(
                        listOf(
                            "On the TV: Settings › System › About, click Build seven times.",
                            "Settings › System › Developer options › turn on Network debugging (or USB debugging on older models).",
                            "Tap the button below, then press Allow on the TV when it asks.",
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    PressButton("Use network debugging", icon = Icons.Rounded.Link, primary = true) { vm.enableAdb(d) }
                }
                else -> {
                    var drag by remember(b.percent) { mutableIntStateOf(b.percent) }
                    BoostMeter(drag, active = b.on)
                    TrackSlider(
                        b.percent.toFloat(), 100f, TvBooster.MAX_PERCENT.toFloat(), 10f,
                        enabled = !b.busy && link == LinkState.Connected,
                        format = { "${it.roundToInt()}%" },
                        showReadout = false,
                        onPreview = { drag = it.roundToInt() },
                    ) { p ->
                        val pct = p.roundToInt()
                        drag = pct
                        if (b.on) vm.setBoost(pct, true) else vm.saveBoostPercent(pct)
                    }
                    if (link != LinkState.Connected) Text("Connect to change the boost.", style = Type.caption)
                    Spacer(Modifier.height(10.dp))
                    BoostStatusLine(vm)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Runs through a limiter, so peaks get squashed instead of distorting; past about 170% loud scenes start to sound flat. " +
                            "It can't touch Dolby or DTS sent straight to a soundbar (passthrough); set the TV's digital audio out to PCM if the bar doesn't get louder.",
                        style = Type.caption.copy(letterSpacing = Type.body.letterSpacing),
                    )
                }
            }
        }
    }
}

@Composable
private fun BoostMeter(percent: Int, active: Boolean) {
    val fill by animateFloatAsState((percent - 100) / 100f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow), label = "boost")
    val glow by animateFloatAsState(if (active) 1f else 0.35f, tween(260), label = "glow")
    val db = TvBooster.gainMbFor(percent) / 100.0
    val loud = if (percent <= 100) "normal" else "×%.1f loudness".format(percent / 100.0)
    Row(verticalAlignment = Alignment.Bottom) {
        Text("$percent%", style = Type.display.copy(color = if (active) Palette.Cream else Palette.Muted))
        Spacer(Modifier.width(10.dp))
        Text(if (percent <= 100) loud else "$loud · +%.1f dB".format(db), style = Type.mono.copy(color = Palette.Muted), modifier = Modifier.padding(bottom = 6.dp))
    }
    Spacer(Modifier.height(8.dp))
    Canvas(Modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = "Boost $percent percent, plus ${"%.0f".format(db)} decibels" }) {
        val segs = 10
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (segs - 1)) / segs
        for (i in 0 until segs) {
            val lit = fill * segs > i
            val hot = i >= 7
            val c = when {
                !lit -> Palette.Lift
                hot -> Palette.Rose.copy(alpha = glow)
                else -> Palette.Ember.copy(alpha = glow)
            }
            drawRoundRect(c, Offset(i * (w + gap), 0f), Size(w, size.height), CornerRadius(3.dp.toPx()))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text("100% normal", style = Type.caption, modifier = Modifier.weight(1f))
        Text("200%", style = Type.caption)
    }
}

@Composable
private fun BoostStatusLine(vm: AppViewModel) {
    val b by vm.boost.collectAsState()
    val s = b.status
    val (color, text) = when {
        b.busy -> Palette.Amber to (b.stage ?: "Applying…")
        b.error != null -> Palette.Rose to b.error!!
        s == null -> Palette.Faint to "Not checked yet. Connect to see what the TV reports."
        !s.on -> Palette.Faint to "Off. The TV plays at its normal level."
        s.globalOk && s.sessions > 0 -> Palette.Teal to "Boosting all TV sound and ${s.sessions} app stream${if (s.sessions == 1) "" else "s"}."
        s.globalOk -> Palette.Teal to "Boosting all TV sound."
        s.sessions > 0 -> Palette.Teal to "Boosting ${s.sessions} app stream${if (s.sessions == 1) "" else "s"}. This TV blocks system-wide effects, so apps that don't announce their audio won't get louder."
        else -> Palette.Amber to "On, but nothing is playing through it yet. Start a video; if it stays quiet, this TV blocks audio effects${s.globalError?.let { " ($it)" } ?: ""}."
    }
    Row(verticalAlignment = Alignment.Top) {
        StatusDot(color, pulsing = b.busy || s?.effective == true, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = Type.body.copy(color = if (color == Palette.Faint) Palette.Muted else color))
    }
}

/** What to do with the TV when the phone rings. */
@Composable
fun CallsCard(vm: AppViewModel, d: DeviceRecord) {
    val s by vm.calls.collectAsState()
    val st by vm.callState.collectAsState()
    val target by vm.volumeTarget.collectAsState()
    val devices by vm.devices.collectAsState()
    val audio = d.linkedAudioId?.let { id -> devices.firstOrNull { it.id == id } }
    val acts = target == "audio" && audio != null
    Panel(Modifier.fillMaxWidth().animateContentSize(), accent = if (st.inCall) Palette.Teal else null) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Call, null, tint = if (s.action != CallAction.OFF) Palette.Teal else Palette.Muted)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("During calls", style = Type.title)
                    Text("Phone calls and WhatsApp, Meet, Teams and similar", style = Type.caption)
                }
            }
            Spacer(Modifier.height(12.dp))
            ChoiceChips(CallAction.entries.map { it.name to it.label }, s.action.name) { vm.setCalls(s.copy(action = CallAction.valueOf(it))) }
            Spacer(Modifier.height(10.dp))
            Text(
                when (s.action) {
                    CallAction.OFF -> "Nothing happens to the TV when your phone rings."
                    CallAction.MUTE -> "Mutes ${if (acts) audio!!.name else d.name} as soon as the phone rings or a call starts."
                    CallAction.LOWER -> "Drops ${if (acts) audio!!.name else d.name} to a quiet level while you talk."
                    CallAction.PAUSE -> "Pauses whatever is playing on ${d.name}. Live TV can't be paused, so pick Mute if you watch broadcast channels."
                },
                style = Type.body,
            )
            AnimatedVisibility(s.action == CallAction.LOWER, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Spacer(Modifier.height(10.dp))
                    Text("Lower to", style = Type.caption)
                    TrackSlider(s.lowerToPercent.toFloat(), 0f, 50f, 5f, format = { "${it.roundToInt()}%" }) {
                        vm.setCalls(s.copy(lowerToPercent = it.roundToInt()))
                    }
                }
            }
            AnimatedVisibility(s.action != CallAction.OFF, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Switch) { vm.setCalls(s.copy(restore = !s.restore)) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Put it back after the call", style = Type.label)
                            Text(if (s.action == CallAction.PAUSE) "Resumes playback when you hang up." else "Restores the volume you had before.", style = Type.body)
                        }
                        Toggle(s.restore) { vm.setCalls(s.copy(restore = it)) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusDot(if (st.inCall) Palette.Teal else if (st.running) Palette.Ember else Palette.Faint, pulsing = st.inCall)
                        Text(
                            when {
                                st.inCall -> "On a call. TV is " + when (s.action) { CallAction.MUTE -> "muted"; CallAction.LOWER -> "turned down"; CallAction.PAUSE -> "paused"; CallAction.OFF -> "untouched" }
                                st.last != null -> st.last!!
                                st.running -> "Listening for calls"
                                else -> "Starting…"
                            },
                            style = Type.body, modifier = Modifier.weight(1f),
                        )
                        PressButton("Test", icon = Icons.Rounded.PlayArrow) { vm.testCalls() }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Keeps a small notification while it's on, which is what lets Android notice calls without reading your call log.", style = Type.caption.copy(letterSpacing = Type.body.letterSpacing))
                }
            }
        }
    }
}

/** Experimental switch, parked at the end of the list where it's out of the way. */
@Composable
fun ExperimentalFooter(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Switch) { onChange(!on) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Science, null, tint = if (on) Palette.Amber else Palette.Faint)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Show experimental controls", style = Type.label)
            Text("Mechanisms nobody has confirmed. They may do nothing or change the wrong setting.", style = Type.body)
        }
        Toggle(on) { onChange(it) }
    }
}

@Composable
private fun Steps(lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.forEachIndexed { i, s ->
            Row {
                Text("${i + 1}", style = Type.mono.copy(color = Palette.Ember), modifier = Modifier.width(20.dp))
                Text(s, style = Type.body, modifier = Modifier.weight(1f))
            }
        }
    }
}
