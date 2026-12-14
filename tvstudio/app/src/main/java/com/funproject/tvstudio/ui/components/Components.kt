package com.funproject.tvstudio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.funproject.tvstudio.ui.theme.Palette
import com.funproject.tvstudio.ui.theme.Type
import kotlin.math.roundToInt

/** Surface panel with a hairline border; the base for every grouped block. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), accent: Color? = null, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface)
            .border(BorderStroke(1.dp, accent?.copy(alpha = 0.45f) ?: Palette.Line), RoundedCornerShape(18.dp))
            .padding(padding)
    ) { content() }
}

/** Press-scaling tactile button. Ember when primary, raised otherwise. */
@Composable
fun PressButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    repeat: Boolean = false,
    onClick: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val haptic = LocalHapticFeedback.current
    val fire = holdToRepeat(repeat && enabled, pressed, onClick)
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    val bg by animateColorAsState(
        when {
            !enabled -> Palette.Raised.copy(alpha = 0.5f)
            danger -> if (pressed) Palette.Rose.copy(alpha = 0.8f) else Palette.Rose.copy(alpha = 0.16f)
            primary -> if (pressed) Palette.EmberDeep else Palette.Ember
            pressed -> Palette.Lift
            else -> Palette.Raised
        }, tween(140), label = "bg"
    )
    val fg = when { !enabled -> Palette.Faint; danger && !pressed -> Palette.Rose; primary || danger -> Palette.Ink; else -> Palette.Cream }
    Row(
        modifier
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(BorderStroke(if (focused) 2.dp else 1.dp, if (focused) Palette.Ember else if (primary) Color.Transparent else Palette.Line), RoundedCornerShape(14.dp))
            .clickable(src, null, enabled = enabled, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); fire() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
            if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
        }
        if (text.isNotEmpty()) Text(text, style = Type.label.copy(color = fg))
    }
}

/**
 * Holding a repeat key fires [onClick] after 450 ms and then every 140 ms, like a real remote.
 * Returns the click handler: a plain tap still fires once, and the release after a hold doesn't add an extra step.
 */
@Composable
fun holdToRepeat(enabled: Boolean, pressed: Boolean, onClick: () -> Unit): () -> Unit {
    val latest by androidx.compose.runtime.rememberUpdatedState(onClick)
    val repeated = remember { booleanArrayOf(false) }
    androidx.compose.runtime.LaunchedEffect(pressed, enabled) {
        if (!enabled || !pressed) return@LaunchedEffect
        repeated[0] = false
        kotlinx.coroutines.delay(450)
        repeated[0] = true
        while (true) { latest(); kotlinx.coroutines.delay(140) }
    }
    return { if (repeated[0]) repeated[0] = false else latest() }
}

/** Round icon key for the remote: springs on press, glows on focus. */
@Composable
fun KeyButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 56.dp, accent: Boolean = false, repeat: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val haptic = LocalHapticFeedback.current
    val fire = holdToRepeat(repeat, pressed, onClick)
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow), label = "k")
    val bg by animateColorAsState(if (pressed) (if (accent) Palette.EmberDeep else Palette.Lift) else (if (accent) Palette.Ember else Palette.Raised), tween(120), label = "kbg")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(size)
                .scale(scale)
                .clip(CircleShape)
                .background(bg)
                .border(BorderStroke(if (focused) 2.dp else 1.dp, if (focused) Palette.Ember else Palette.Line), CircleShape)
                .clickable(src, null, role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); fire() },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (accent) Palette.Ink else Palette.Cream, modifier = Modifier.size(size * 0.4f)) }
        Spacer(Modifier.height(6.dp))
        Text(label, style = Type.caption, textAlign = TextAlign.Center)
    }
}

/** Status dot that breathes while a link is connecting. */
@Composable
fun StatusDot(color: Color, pulsing: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "dot")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    Canvas(modifier.size(12.dp)) {
        if (pulsing) drawCircle(color.copy(alpha = 0.25f * a), radius = size.minDimension / 2)
        drawCircle(color.copy(alpha = if (pulsing) a else 1f), radius = size.minDimension / 3.2f)
    }
}

/** Badge for a capability's verification status. */
@Composable
fun StatusBadge(status: String, modifier: Modifier = Modifier) {
    val (c, t) = when (status) {
        "VERIFIED" -> Palette.Teal to "VERIFIED"
        "LIKELY" -> Palette.Cream to "LIKELY"
        "DISPUTED" -> Palette.Amber to "EXPERIMENTAL"
        else -> Palette.Amber to "UNVERIFIED"
    }
    Text(
        t,
        style = Type.caption.copy(color = c),
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(c.copy(alpha = 0.1f))
            .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/**
 * Ember track slider with a big readout. Drag anywhere on the track; the value commits on release
 * so TVs aren't flooded with intermediate writes.
 */
@Composable
fun TrackSlider(
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    unknown: Boolean = false,
    format: (Float) -> String = { if (step >= 1f) it.roundToInt().toString() else "%.1f".format(it) },
    showReadout: Boolean = true,
    onPreview: ((Float) -> Unit)? = null,
    onCommit: (Float) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf(value) }
    val shown = if (dragging) local else value
    val frac = if (max > min) ((shown - min) / (max - min)).coerceIn(0f, 1f) else 0f
    val animFrac by animateFloatAsState(frac, if (dragging) spring(stiffness = Spring.StiffnessHigh) else tween(260, easing = FastOutSlowInEasing), label = "frac")
    val haptic = LocalHapticFeedback.current

    fun snap(f: Float): Float {
        val raw = min + f.coerceIn(0f, 1f) * (max - min)
        val s = if (step > 0) (Math.round((raw - min) / step) * step + min) else raw
        return s.coerceIn(min, max)
    }

    val preview by androidx.compose.runtime.rememberUpdatedState(onPreview)
    androidx.compose.runtime.LaunchedEffect(shown, dragging) { if (dragging) preview?.invoke(shown) }
    Column(modifier) {
        if (showReadout) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (unknown && !dragging) "—" else format(shown), style = Type.monoBig.copy(color = if (enabled && !(unknown && !dragging)) Palette.Cream else Palette.Faint))
                Spacer(Modifier.weight(1f))
                Text("${format(min)} – ${format(max)}", style = Type.caption)
            }
            Spacer(Modifier.height(8.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .pointerInput(enabled, min, max, step) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { o ->
                        val v = snap(o.x / size.width)
                        local = v; onCommit(v)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                .pointerInput(enabled, min, max, step) {
                    if (!enabled) return@pointerInput
                    detectDragGestures(
                        onDragStart = { o -> dragging = true; local = snap(o.x / size.width) },
                        onDragEnd = { dragging = false; onCommit(local) },
                        onDragCancel = { dragging = false },
                    ) { change, _ ->
                        val v = snap(change.position.x / size.width)
                        if (v != local) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        local = v
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                val h = 8.dp.toPx()
                val y = size.height / 2 - h / 2
                drawRoundRect(Palette.Lift, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
                if (min < 0 && max > 0) {
                    val zero = (-min) / (max - min) * size.width
                    val x = animFrac * size.width
                    drawRoundRect(if (enabled) Palette.Ember else Palette.Faint, Offset(minOf(zero, x), y), Size(kotlin.math.abs(x - zero), h), CornerRadius(h / 2))
                    drawLine(Palette.Muted, Offset(zero, y - 6), Offset(zero, y + h + 6), strokeWidth = 2f)
                } else {
                    drawRoundRect(
                        Brush.horizontalGradient(listOf(Palette.EmberDeep, if (enabled) Palette.Ember else Palette.Faint)),
                        Offset(0f, y), Size(animFrac * size.width, h), CornerRadius(h / 2)
                    )
                }
                if (unknown && !dragging) return@Canvas
                val r = if (dragging) 13.dp.toPx() else 10.dp.toPx()
                drawCircle(Palette.Cream, r, Offset(animFrac * size.width, size.height / 2))
                drawCircle(if (enabled) Palette.Ember else Palette.Faint, r * 0.45f, Offset(animFrac * size.width, size.height / 2))
            }
        }
    }
}

/** Horizontally flowing choice chips with an animated selection fill. */
@Composable
fun ChoiceChips(options: List<Pair<String, String>>, selected: String?, modifier: Modifier = Modifier, enabled: Boolean = true, onSelect: (String) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val on = value.equals(selected, ignoreCase = true)
            val bg by animateColorAsState(if (on) Palette.Ember else Palette.Raised, tween(180), label = "chip")
            val src = remember { MutableInteractionSource() }
            val pressed by src.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.55f), label = "cs")
            Text(
                label,
                style = Type.label.copy(color = if (on) Palette.Ink else if (enabled) Palette.Cream else Palette.Faint, fontSize = Type.body.fontSize),
                modifier = Modifier
                    .scale(scale)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, if (on) Color.Transparent else Palette.Line, RoundedCornerShape(12.dp))
                    .clickable(src, null, enabled = enabled, role = Role.RadioButton) { onSelect(value) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

/** Pill toggle with a sliding knob. */
@Composable
fun Toggle(on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "tg")
    val track by animateColorAsState(if (on) Palette.Ember else Palette.Lift, tween(180), label = "tr")
    Box(
        Modifier
            .size(52.dp, 30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (enabled) track else Palette.Raised)
            .border(1.dp, Palette.Line, RoundedCornerShape(15.dp))
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!on) }
            .padding(4.dp)
    ) {
        Box(
            Modifier
                .padding(start = (22 * x).dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (on) Palette.Ink else Palette.Cream)
        )
    }
}

/** Radar sweep shown while discovery runs. */
@Composable
fun Radar(active: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "radar")
    val sweep by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "sw")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing)), label = "ring")
    Canvas(modifier) {
        val r = size.minDimension / 2
        val c = center
        listOf(0.33f, 0.66f, 1f).forEach { f -> drawCircle(Palette.Line, r * f, c, style = Stroke(1.dp.toPx())) }
        if (active) {
            drawArc(
                Brush.sweepGradient(listOf(Color.Transparent, Palette.Ember.copy(alpha = 0.55f)), c),
                startAngle = sweep - 70f, sweepAngle = 70f, useCenter = true, topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2)
            )
            drawCircle(Palette.Ember.copy(alpha = (1f - ring) * 0.6f), r * ring, c, style = Stroke(2.dp.toPx()))
        }
        drawCircle(if (active) Palette.Ember else Palette.Muted, 4.dp.toPx(), c)
        drawLine(Palette.Line, Offset(c.x, c.y - r), Offset(c.x, c.y + r), cap = StrokeCap.Round)
        drawLine(Palette.Line, Offset(c.x - r, c.y), Offset(c.x + r, c.y), cap = StrokeCap.Round)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = Type.caption)
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun Monogram(text: String, modifier: Modifier = Modifier, tint: Color = Palette.Ember) {
    Box(modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Text(text.take(2).uppercase(), style = Type.label.copy(color = tint))
    }
}

@Composable
fun Clickable(modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val bg by animateColorAsState(if (pressed) Palette.Raised else Color.Transparent, tween(120), label = "cl")
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(bg).clickable(src, null, onClick = onClick), content = content)
}
