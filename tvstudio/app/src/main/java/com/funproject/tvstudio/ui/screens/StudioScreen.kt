package com.funproject.tvstudio.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.capability.Availability
import com.funproject.tvstudio.capability.ValueSpec
import com.funproject.tvstudio.ui.AppViewModel
import com.funproject.tvstudio.ui.TweakRow
import com.funproject.tvstudio.ui.components.ChoiceChips
import com.funproject.tvstudio.ui.components.Panel
import com.funproject.tvstudio.ui.components.PressButton
import com.funproject.tvstudio.ui.components.SectionLabel
import com.funproject.tvstudio.ui.components.StatusBadge
import com.funproject.tvstudio.ui.components.Toggle
import com.funproject.tvstudio.ui.components.TrackSlider
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

@Composable
fun StudioScreen(vm: AppViewModel, onGoDevices: () -> Unit) {
    val d by vm.selected.collectAsState()
    val rows by vm.rows.collectAsState()
    val busy by vm.studioBusy.collectAsState()
    val experimental by vm.experimental.collectAsState()
    var tab by rememberSaveable { mutableStateOf("sound") }

    if (d == null) {
        EmptyState("Nothing to tune", "Add a TV first. Its sound and picture settings show up here.", "Find a TV", onGoDevices)
        return
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (tab == "sound") "Sound Studio" else "Picture Lab", style = Type.display)
                    Text(d!!.name, style = Type.body)
                }
                PressButton("", icon = Icons.Rounded.Refresh) { vm.loadStudio() }
            }
            Spacer(Modifier.height(16.dp))
            Tabs(tab) { tab = it }
            Spacer(Modifier.height(10.dp))
            LoadingBar(busy)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Switch) { vm.setExperimental(!experimental) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Science, null, tint = if (experimental) Palette.Amber else Palette.Faint)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Experimental controls", style = Type.label)
                    Text("Unverified and disputed mechanisms. They may do nothing or change the wrong setting.", style = Type.body)
                }
                Toggle(experimental) { vm.setExperimental(it) }
            }
        }

        AnimatedContent(
            tab,
            transitionSpec = {
                val dir = if (targetState == "picture") 1 else -1
                (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 5 * dir } + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(tween(220)) { -it / 5 * dir } + fadeOut(tween(160)))
            },
            label = "studio",
        ) { group ->
            val mine = rows.filter { it.tweak.def.group == group }
            val active = mine.filter { it.tweak.availability == Availability.LIVE || it.tweak.availability == Availability.EXPERIMENTAL }
            val menuOnly = mine.filter { it.tweak.availability == Availability.FALLBACK_ONLY }
            val gone = mine.filter { it.tweak.availability == Availability.UNSUPPORTED }
            var showGone by remember { mutableStateOf(false) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 120.dp)) {
                if (active.isEmpty()) item {
                    Text("Nothing in this group can be reached on ${d!!.name}${if (!experimental) " without experimental controls" else ""}.", style = Type.body, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(active, key = { it.tweak.def.id }) { r ->
                    TweakCard(vm, r, routed = r.deviceId != d!!.id)
                    Spacer(Modifier.height(10.dp))
                }
                if (menuOnly.isNotEmpty()) item {
                    SectionLabel("Menu only (${menuOnly.size})")
                    Text("No network control on this model. Tap to jump to the right place on the TV.", style = Type.body)
                    Spacer(Modifier.height(6.dp))
                }
                items(menuOnly, key = { "m:" + it.tweak.def.id }) { r -> MenuRow(vm, r) }
                if (gone.isNotEmpty()) item {
                    SectionLabel("Not reachable over the network (${gone.size})") {
                        Icon(if (showGone) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = Palette.Muted,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { showGone = !showGone })
                    }
                    AnimatedVisibility(showGone, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Column {
                            gone.forEach { r ->
                                val hidden = r.tweak.variant?.status in setOf("DISPUTED", "UNVERIFIED") && !experimental
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                    Text(r.tweak.def.label, style = Type.label.copy(color = Palette.Muted), modifier = Modifier.weight(1f))
                                    Text(
                                        when {
                                            hidden -> "experimental"
                                            r.tweak.variant == null -> "no network API"
                                            else -> r.tweak.variant.mechanism.take(28)
                                        },
                                        style = Type.caption,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(vm: AppViewModel, r: TweakRow) {
    val fb = r.tweak.variant?.fallback
    val hidden = r.tweak.variant?.status in setOf("DISPUTED", "UNVERIFIED") && r.tweak.variant?.mechanism != "menu only"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { vm.runFallback(r) }.padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.tweak.def.label, style = Type.label)
            Text(if (hidden) "Experimental control off" else fb?.note ?: if (fb?.type == "keyseq") fb.keys.joinToString(" › ") else "Opens settings", style = Type.caption, maxLines = 1)
        }
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open on TV", tint = Palette.Ember)
    }
}

@Composable
private fun Tabs(tab: String, onTab: (String) -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Surface).border(1.dp, Palette.Line, RoundedCornerShape(14.dp)).padding(4.dp)
    ) {
        val half = maxWidth / 2
        val x by animateDpAsState(if (tab == "sound") 0.dp else half, spring(dampingRatio = 0.75f, stiffness = 500f), label = "tab")
        Box(Modifier.offset(x = x).width(half).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(Palette.Ember))
        Row(Modifier.fillMaxSize()) {
            listOf("sound" to "Sound", "picture" to "Picture").forEach { (id, label) ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).clickable(role = Role.Tab) { onTab(id) },
                    contentAlignment = Alignment.Center,
                ) { Text(label, style = Type.label.copy(color = if (tab == id) Palette.Ink else Palette.Muted)) }
            }
        }
    }
}

@Composable
private fun LoadingBar(active: Boolean) {
    val t = rememberInfiniteTransition(label = "load")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "p")
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        if (active) Canvas(Modifier.fillMaxSize()) {
            val w = size.width * 0.3f
            val x = -w + (size.width + w) * p
            drawLine(Palette.Ember, Offset(x.coerceAtLeast(0f), 0f), Offset((x + w).coerceAtMost(size.width), 0f), size.height)
        }
    }
}

@Composable
private fun TweakCard(vm: AppViewModel, r: TweakRow, routed: Boolean) {
    val t = r.tweak
    val v = t.variant
    val spec = r.spec
    val live = t.availability == Availability.LIVE || t.availability == Availability.EXPERIMENTAL
    Panel(Modifier.fillMaxWidth().animateContentSize(), accent = when {
        r.error != null -> Palette.Rose
        t.availability == Availability.EXPERIMENTAL -> Palette.Amber
        else -> null
    }) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.def.label, style = Type.title)
                    if (routed) Text("via ${r.deviceName}", style = Type.caption.copy(color = Palette.Teal))
                    t.driver?.let { d -> if (d == "adb" || d == "smartthings") Text("over ${driverLabel(d)}", style = Type.caption) }
                }
                if (live && v?.fallback != null && v.fallback.type != "unsupported") {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open this setting on the TV", tint = Palette.Muted,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.runFallback(r) }.padding(8.dp))
                    Spacer(Modifier.width(4.dp))
                }
                if (v != null && live) StatusBadge(v.status)
            }
            if (t.def.hint.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(t.def.hint, style = Type.body)
            }
            Spacer(Modifier.height(12.dp))

            when {
                live && spec != null -> Control(spec, r, enabled = !r.busy) { vm.setTweak(r, it) }
                live -> PressButton("Apply", icon = Icons.Rounded.PlayArrow, enabled = !r.busy) { vm.setTweak(r, JsonPrimitive(true)) }
                t.availability == Availability.FALLBACK_ONLY -> {
                    Text(v?.fallback?.note ?: "No direct control. This opens the right screen on the TV.", style = Type.body)
                    Spacer(Modifier.height(10.dp))
                    PressButton(if (v?.fallback?.type == "keyseq") "Navigate there on the TV" else "Open on the TV", icon = Icons.AutoMirrored.Rounded.OpenInNew) { vm.runFallback(r) }
                }
            }

            v?.sideEffects?.let { Spacer(Modifier.height(10.dp)); Text("⚠ $it", style = Type.body.copy(color = Palette.Amber)) }
            v?.conflict?.takeIf { t.availability == Availability.EXPERIMENTAL }?.let { Spacer(Modifier.height(6.dp)); Text("Sources disagree: $it", style = Type.caption) }
            r.error?.let { Spacer(Modifier.height(8.dp)); Text(it, style = Type.body.copy(color = Palette.Rose)) }
        }
    }
}

@Composable
private fun Control(spec: ValueSpec, r: TweakRow, enabled: Boolean, onSet: (JsonPrimitive) -> Unit) {
    val value = r.value
    when (spec.type) {
        "range" -> {
            val min = (spec.min ?: 0.0).toFloat()
            val max = (spec.max ?: 100.0).toFloat()
            val step = (spec.step ?: 1.0).toFloat()
            val cur = value?.doubleOrNull?.toFloat() ?: value?.content?.toFloatOrNull() ?: min
            val unit = spec.unit?.let { " $it" } ?: ""
            TrackSlider(cur, min, max, step, enabled = enabled, unknown = value == null,
                format = { if (step >= 1f) "${it.roundToInt()}$unit" else "%.1f$unit".format(it) }) {
                onSet(if (step >= 1f) JsonPrimitive(it.roundToInt()) else JsonPrimitive(it.toDouble()))
            }
        }
        "enum" -> {
            val opts = spec.options.map { it.value to it.label }
            if (opts.isEmpty()) Text("The device didn't report any options.", style = Type.body)
            else ChoiceChips(opts, value?.content, enabled = enabled) { onSet(JsonPrimitive(it)) }
        }
        "toggle" -> {
            val on = isOn(value, spec)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (value == null) "Unknown" else if (on) "On" else "Off", style = Type.label, modifier = Modifier.weight(1f))
                Toggle(on, enabled) { want ->
                    onSet(if (want) spec.on?.let { JsonPrimitive(it) } ?: JsonPrimitive(true) else spec.off?.let { JsonPrimitive(it) } ?: JsonPrimitive(false))
                }
            }
        }
        else -> PressButton(if (spec.on != null && spec.on != "true" && spec.on != "toggle") "Switch on" else "Run", icon = Icons.Rounded.PlayArrow, enabled = enabled, primary = true) {
            onSet(JsonPrimitive(spec.on ?: "true"))
        }
    }
}

private fun isOn(v: JsonPrimitive?, spec: ValueSpec): Boolean {
    v ?: return false
    v.booleanOrNull?.let { return it }
    if (spec.on != null) return v.content.equals(spec.on, ignoreCase = true)
    return v.content.lowercase() in setOf("on", "1", "true", "enabled", "yes")
}
