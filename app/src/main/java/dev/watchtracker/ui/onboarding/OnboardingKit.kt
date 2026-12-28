package dev.watchtracker.ui.onboarding

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.inProgress
import dev.watchtracker.ui.components.StatusText
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.shadow
import dev.watchtracker.ui.components.pressSquish
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.animation.core.animateFloatAsState
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.theme.Heading
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------------------------
// Geometric backdrop: a faint dot grid with two clusters of pixel tiles in the step's colours.
// ---------------------------------------------------------------------------------------------

private class GeoCell(val col: Int, val row: Int, val right: Boolean, val kind: Int, val phase: Float)

private fun geoCells(seed: Int, right: Boolean, corner: Int): List<GeoCell> {
    val rnd = kotlin.random.Random(seed * 7919 + 13)
    val cells = ArrayList<GeoCell>()
    // A staircase hugging the right edge and one rising from the bottom-left corner.
    if (right) for (r in 0..5) for (c in 0..(5 - r)) if (rnd.nextFloat() < 0.58f) cells += GeoCell(c, r, true, rnd.nextInt(3), rnd.nextFloat())
    for (r in 0 until corner) for (c in 0..(corner + 1 - r)) if (rnd.nextFloat() < 0.55f) cells += GeoCell(c, r, false, rnd.nextInt(3), rnd.nextFloat())
    return cells
}

/** Full-screen pattern behind onboarding: dot grid plus softly twinkling pixel tiles. */
@Composable
internal fun GeoBackdrop(
    theme: CardTheme,
    modifier: Modifier = Modifier,
    seed: Int = 0,
    intensity: Float = 1f,
    /** Include the staircase on the right edge. */
    right: Boolean = true,
    /** Rows in the bottom-left cluster. */
    corner: Int = 5,
    /** Raises the bottom-left cluster, e.g. above a docked button. */
    lift: Dp = 0.dp,
) {
    val dark = Palette.isDark
    val cells = remember(seed, right, corner) { geoCells(seed, right, corner) }
    val time by rememberInfiniteTransition(label = "geo").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart),
        label = "geoTime",
    )
    val dot = Palette.ink.copy(alpha = (if (dark) 0.06f else 0.07f) * intensity)
    val light = theme.fill.copy(alpha = (if (dark) 0.20f else 0.55f) * intensity)
    val deep = theme.deep.copy(alpha = (if (dark) 0.34f else 0.42f) * intensity)
    Canvas(modifier.fillMaxSize()) {
        val c = 26.dp.toPx()
        val gap = c * 0.16f
        val cols = (size.width / c).toInt()
        val rows = (size.height / c).toInt()
        // Centre the grid so no tile is cut by the screen edge.
        val ox = (size.width - cols * c) / 2
        val oy = (size.height - rows * c) / 2
        val d = 2.dp.toPx()
        for (r in 0 until rows) for (col in 0 until cols) {
            drawRect(dot, Offset(ox + col * c + c / 2 - d / 2, oy + r * c + c / 2 - d / 2), Size(d, d))
        }
        val rightTop = (size.height * 0.30f / c).toInt()
        cells.forEach { cell ->
            val x = if (cell.right) (cols - 1 - cell.col) * c else cell.col * c
            val y = if (cell.right) (rightTop + cell.row) * c else (rows - 1 - cell.row - (lift.toPx() / c).roundToInt()) * c
            val tl = Offset(ox + x + gap / 2, oy + y + gap / 2)
            val s = Size(c - gap, c - gap)
            val twinkle = 0.7f + 0.3f * sin(((time + cell.phase) * 2f * PI).toFloat())
            val radius = CornerRadius(c * 0.14f)
            when (cell.kind) {
                0 -> drawRoundRect(light.copy(alpha = light.alpha * twinkle), tl, s, radius)
                1 -> drawRoundRect(deep.copy(alpha = deep.alpha * twinkle), tl, s, radius)
                else -> drawRoundRect(light.copy(alpha = light.alpha * 1.2f * twinkle), tl, s, radius, style = Stroke(c * 0.07f))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Chrome
// ---------------------------------------------------------------------------------------------

/** Story-style progress: one bar per step, the current one filled to [progress]. */
@Composable
internal fun StepBars(count: Int, index: Int, progress: Float, modifier: Modifier = Modifier) {
    Row(modifier.height(4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(count) { i ->
            val f = when {
                i < index -> 1f
                i == index -> progress.coerceIn(0f, 1f)
                else -> 0f
            }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Palette.track)) {
                if (f > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Palette.textPrimary))
            }
        }
    }
}

/** Full-width primary pill. Dimmed and inert while [enabled] is false. */
@Composable
internal fun BigButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, primary: Boolean = true) =
    GlassCapsule(onClick, modifier.ownRow(), enabled, tint = if (primary) Palette.textPrimary else null, minHeight = 42.dp, busy = label.inProgress) {
        StatusText(label, style = MaterialTheme.typography.titleMedium.copy(fontFamily = Heading))
    }

@Composable
private fun optionSurface(selected: Boolean): Modifier {
    val shape = RoundedCornerShape(15.dp)
    val outline by animateColorAsState(if (selected) Palette.textPrimary else Color.Transparent, tween(180), label = "Outline")
    return Modifier.fillMaxWidth().pressSquish(0.985f)
        .shadow(6.dp, shape, ambientColor = Color(0x20191C29), spotColor = Color(0x21191C29))
        .clip(shape).background(Palette.surface).border(1.dp, outline, shape)
}

/** A single choice always has its own radio control. The entire row is tappable. */
@Composable
internal fun ChoiceTile(title: String, selected: Boolean, onClick: () -> Unit, detail: String? = null) {
    val stroke by animateColorAsState(if (selected) Palette.textPrimary else Palette.hairline, tween(180), label = "Radio")
    Row(
        optionSurface(selected).selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = Heading, fontSize = 16.sp), color = Palette.textPrimary)
            if (detail != null) {
                Spacer(Modifier.height(5.dp))
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(18.dp).border(if (selected) 5.dp else 1.dp, stroke, CircleShape))
    }
}

@Composable
internal fun GoalTile(theme: CardTheme, title: String, detail: String, checked: Boolean, singleChoice: Boolean = false, onClick: () -> Unit) {
    val fill by animateFloatAsState(if (checked) 1f else 0f, tween(240), label = "Goal selection")
    Box(
        optionSurface(checked).then(
            if (singleChoice) Modifier.selectable(checked, role = Role.RadioButton, onClick = onClick)
            else Modifier.toggleable(value = checked, role = Role.Checkbox, onValueChange = { onClick() })
        ).heightIn(min = if (singleChoice) 144.dp else 124.dp).padding(16.dp),
    ) {
        Column(Modifier.align(Alignment.BottomStart).padding(end = 72.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        val base = Palette.surfaceHigh
        val face = Palette.surface
        val ink = if (Palette.isDark) theme.fill else theme.deep
        Box(Modifier.align(Alignment.TopEnd).size(58.dp).clip(CircleShape).grain(0.055f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val d = size.minDimension
                val rim = d * 0.15f
                drawCircle(Brush.linearGradient(listOf(face, base, theme.fill.copy(0.35f))))
                drawCircle(Brush.radialGradient(listOf(face, face, theme.fill.copy(0.2f))))
                drawArc(
                    Brush.sweepGradient(listOf(theme.fill, ink, theme.fill)), -90f, 112f + 180f * fill, false,
                    Offset(rim / 2, rim / 2), Size(d - rim, d - rim), style = Stroke(rim, cap = StrokeCap.Round),
                )
                drawCircle(Brush.verticalGradient(listOf(base, face)), d * 0.33f)
                drawCircle(Color.White.copy(0.28f), d * 0.33f, style = Stroke(1.dp.toPx()))
            }
            PixelGlyph(theme.glyph, ink, size = 19.dp)
        }
        if (checked) Icon(Icons.Filled.Check, null, Modifier.align(Alignment.BottomEnd).size(19.dp), tint = Palette.textPrimary)
    }
}

// ---------------------------------------------------------------------------------------------
// Ruler: drag, fling or tap along a tape; arrow keys nudge it one tick.
// ---------------------------------------------------------------------------------------------

/**
 * Horizontal tape measure centred on [value]. Each tick is [step]; every [major]th tick is
 * long and numbered with [labelFor]. Calls [onChange] continuously while dragging and with a
 * value rounded to [step] when it settles.
 */
@Composable
internal fun RulerPicker(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    major: Int,
    onChange: (Float) -> Unit,
    color: Color,
    label: String,
    modifier: Modifier = Modifier,
    labelFor: (Float) -> String = { it.roundToInt().toString() },
) {
    val density = LocalDensity.current
    val spacing = with(density) { 11.dp.toPx() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val latest by rememberUpdatedState(value)
    val emit by rememberUpdatedState(onChange)
    var focused by remember { mutableStateOf(false) }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = Palette.textSecondary)
    val tick = Palette.ink
    val labels = remember(labelStyle) { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }

    fun clamp(v: Float) = v.coerceIn(range.start, range.endInclusive)
    fun snap(v: Float) = clamp((v / step).roundToInt() * step)
    fun set(v: Float) {
        val next = clamp(v)
        if (snap(next) != snap(latest)) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        emit(next)
    }
    fun settle(target: Float) {
        scope.launch { animate(latest, snap(target), animationSpec = tween(320, easing = FastOutSlowInEasing)) { v, _ -> set(v) } }
    }

    val focus = remember { FocusRequester() }
    val dragState = rememberDraggableState { dx -> set(latest - dx / spacing * step) }
    Box(
        modifier
            .fillMaxWidth()
            .height(74.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { settle(latest - step); true }
                    Key.DirectionRight -> { settle(latest + step); true }
                    else -> false
                }
            }
            .focusRequester(focus)
            .focusable()
            .semantics {
                contentDescription = label
                stateDescription = labelFor(snap(value))
                progressBarRangeInfo = ProgressBarRangeInfo(clamp(value), range, ((range.endInclusive - range.start) / step).roundToInt() - 1)
                setProgress { target -> settle(target); true }
            }
            .draggable(
                dragState,
                Orientation.Horizontal,
                onDragStarted = { runCatching { focus.requestFocus() } },
                onDragStopped = { velocity -> settle(latest - velocity / spacing * step * 0.22f) },
            )
            .pointerInput(range, step) {
                detectTapGestures { pos ->
                    runCatching { focus.requestFocus() }
                    settle(latest + (pos.x - size.width / 2f) / spacing * step)
                }
            },
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.horizontalGradient(0f to Color.Transparent, 0.18f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            val center = size.width / 2
            val halfTicks = (center / spacing).toInt() + 2
            val base = (value / step).roundToInt()
            val top = 8.dp.toPx()
            for (k in -halfTicks..halfTicks) {
                val n = base + k
                val v = n * step
                if (v < range.start - step / 2 || v > range.endInclusive + step / 2) continue
                val x = center + (v - value) / step * spacing
                val isMajor = n % major == 0
                val isMid = !isMajor && major % 2 == 0 && n % (major / 2) == 0
                val h = when {
                    isMajor -> 30.dp.toPx()
                    isMid -> 20.dp.toPx()
                    else -> 12.dp.toPx()
                }
                drawLine(tick.copy(alpha = if (isMajor) 0.55f else 0.22f), Offset(x, top), Offset(x, top + h), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
                if (isMajor) {
                    val text = labelFor(v)
                    val layout = labels.getOrPut(text) { measurer.measure(text, labelStyle) }
                    drawText(layout, topLeft = Offset(x - layout.size.width / 2f, top + h + 6.dp.toPx()))
                }
            }
            // The needle.
            drawLine(color, Offset(center, 2.dp.toPx()), Offset(center, top + 38.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            if (focused) drawCircle(color, 4.dp.toPx(), Offset(center, 2.dp.toPx()))
        }
    }
}

/**
 * A big condensed number you can type into. Shows [display] (or [placeholder], muted) and
 * reports raw text through [onText]; it follows [display] again once it loses focus.
 */
@Composable
internal fun NumeralField(
    display: String,
    placeholder: String,
    onText: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    width: Dp = 120.dp,
    size: Int = 48,
    keyboard: KeyboardType = KeyboardType.Number,
    ime: ImeAction = ImeAction.Next,
    range: ClosedFloatingPointRange<Double>,
    onValid: (String, Boolean) -> Unit,
) {
    val manager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    var text by remember(label) { mutableStateOf(display) }
    val input = if (focused) text else display
    val valid = input.isEmpty() || input.toDoubleOrNull()?.let { it in range } == true
    val style = TextStyle(
        fontFamily = Condensed,
        fontWeight = FontWeight.SemiBold,
        fontSize = size.sp,
        textAlign = TextAlign.Center,
        color = Palette.textPrimary,
    )
    val shape = RoundedCornerShape(16.dp)
    BasicTextField(
        input,
        { raw ->
            val value = raw.replace(',', '.')
            if (value.length <= 5 && value.all { it.isDigit() || (it == '.' && keyboard == KeyboardType.Decimal) } && value.count { it == '.' } <= 1) {
                text = value
                val allowed = value.isEmpty() || value.toDoubleOrNull()?.let { it in range } == true
                onValid(label, allowed)
                if (allowed) onText(value)
            }
        },
        modifier
            .width(width)
            .clip(shape)
            .then(if (focused) Modifier.background(Palette.surface).hairline(shape, strength = 2f) else Modifier)
            .onFocusChanged {
                if (it.isFocused && !focused) text = display
                if (focused && !it.isFocused) onValid(label, true)
                focused = it.isFocused
            }
            .semantics { contentDescription = label },
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ime),
        keyboardActions = KeyboardActions(
            onNext = { if (valid) manager.moveFocus(FocusDirection.Next) },
            onDone = { if (valid) manager.clearFocus() },
        ),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.Center) {
                if (input.isEmpty()) Text(placeholder, style = style.copy(color = Palette.textMuted))
                inner()
            }
        },
    )
}
