package dev.watchtracker.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Micro-interactions, after React Bits' Micro set: small controls that answer every touch with
 * motion and a haptic tick. Each one is a drop-in for a plain control elsewhere in the app.
 */

// ---------------------------------------------------------------------------------------------
// Rubber Segment: the selected pill slides between options and stretches toward where it's going.
// ---------------------------------------------------------------------------------------------

@Composable
fun RubberSegment(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, height: Dp = 46.dp) =
    PlatformRubberSegment(options, selected, onSelect, modifier, height)

// ---------------------------------------------------------------------------------------------
// Spring Check: the tick draws itself and the circle overshoots, with a haptic.
// ---------------------------------------------------------------------------------------------

@Composable
fun SpringCheck(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    color: Color = Palette.good,
    crossed: Boolean = false,
) {
    val haptics = LocalHapticFeedback.current
    val draw by animateFloatAsState(if (checked) 1f else 0f, tween(if (checked) 320 else 160), label = "tick")
    val scale = remember { Animatable(1f) }
    LaunchedEffect(checked) {
        if (checked) {
            scale.snapTo(0.72f)
            scale.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
        }
    }
    val fill by animateColorAsState(if (checked) color else Color.Transparent, label = "checkFill")
    val ring = Palette.textMuted.copy(alpha = 0.5f)
    Canvas(
        modifier
            .size(size)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .pointerInput(checked) {
                detectTapGestures {
                    haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.Confirm)
                    onToggle()
                }
            }
            .semantics { role = Role.Checkbox },
    ) {
        val r = this.size.minDimension / 2
        drawCircle(fill, r)
        if (draw < 1f) drawCircle(ring, r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        val path = Path().apply {
            if (crossed) {
                moveTo(r * 0.62f, r * 0.62f); lineTo(r * 1.38f, r * 1.38f)
                moveTo(r * 1.38f, r * 0.62f); lineTo(r * 0.62f, r * 1.38f)
            } else {
                moveTo(r * 0.55f, r * 1.02f); lineTo(r * 0.88f, r * 1.34f); lineTo(r * 1.45f, r * 0.7f)
            }
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * draw, part, true)
        drawPath(part, Color.White, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// ---------------------------------------------------------------------------------------------
// Hold Button: press and hold to confirm; a fill sweeps across, release early to cancel.
// ---------------------------------------------------------------------------------------------

@Composable
fun HoldButton(
    label: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Palette.critical,
    holdMillis: Int = 900,
    holdingLabel: String = "Keep holding",
) {
    val haptics = LocalHapticFeedback.current
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var holding by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .height(44.dp)
            .graphicsLayer { val s = 1f - 0.04f * progress.value; scaleX = s; scaleY = s }
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    holding = true
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    // Ticks speed up as the fill nears the end, so the hold feels like it's building.
                    val ticks = scope.launch {
                        var gap = holdMillis / 6L
                        while (true) {
                            delay(gap)
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            gap = (gap * 0.72).toLong().coerceAtLeast(50L)
                        }
                    }
                    val job = scope.launch {
                        progress.animateTo(1f, tween(holdMillis, easing = LinearEasing))
                        ticks.cancel()
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onConfirm()
                    }
                    tryAwaitRelease()
                    holding = false
                    ticks.cancel()
                    if (progress.value < 1f) {
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                        job.cancel()
                        scope.launch { progress.animateTo(0f, spring(dampingRatio = 0.8f)) }
                    }
                })
            }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSizeCompat()) {
            drawRect(color.copy(alpha = 0.32f), size = Size(this.size.width * progress.value, this.size.height))
        }
        Text(if (holding) holdingLabel else label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

/** Canvas sized to the button without needing BoxScope at the call site. */
private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxSize())

// ---------------------------------------------------------------------------------------------
// Squish Switch: the thumb stretches as it travels and lands with a squish.
// ---------------------------------------------------------------------------------------------

@Composable
fun SquishSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, color: Color = Palette.good) =
    PlatformSquishSwitch(checked, onChange, modifier, color)

// ---------------------------------------------------------------------------------------------
// Scrub Field: drag sideways on a number to change it, a tick per step.
// ---------------------------------------------------------------------------------------------

/** Lets a number be dragged left or right in [step]s; [onScrub] gets the new value. */
@Composable
fun Modifier.scrubbable(value: Double, step: Double, min: Double = 0.0, onScrub: (Double) -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val px = with(LocalDensity.current) { 14.dp.toPx() }
    var start by remember { mutableFloatStateOf(0f) }
    var origin by remember { mutableStateOf(value) }
    var last by remember { mutableStateOf(value) }
    return this.pointerInput(step) {
        detectHorizontalDragGestures(
            onDragStart = { start = 0f; origin = value; last = value },
            onHorizontalDrag = { change, dx ->
                change.consume()
                start += dx
                val next = (origin + (start / px).roundToInt() * step).coerceAtLeast(min)
                if (next != last) {
                    last = next
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onScrub(next)
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Pulse Heart: beats at the heart rate it shows.
// ---------------------------------------------------------------------------------------------

@Composable
fun PulseHeart(bpm: Int?, modifier: Modifier = Modifier, size: Dp = 16.dp, color: Color = Color(0xFFFF5A5F)) {
    if (rememberReduceMotion()) {
        Icon(Icons.Filled.Favorite, null, tint = color, modifier = modifier.size(size))
        return
    }
    val period = ((60_000 / (bpm ?: 70).coerceIn(40, 200))).coerceAtLeast(300)
    val t = rememberInfiniteTransition(label = "pulse")
    val beat = t.animateFloat(
        1f, 1f,
        infiniteRepeatable(
            androidx.compose.animation.core.keyframes {
                durationMillis = period
                1f at 0
                1.22f at (period * 0.12f).toInt()
                0.96f at (period * 0.28f).toInt()
                1.1f at (period * 0.4f).toInt()
                1f at (period * 0.6f).toInt()
            },
            RepeatMode.Restart,
        ),
        label = "beat",
    )
    Icon(
        Icons.Filled.Favorite,
        null,
        tint = color,
        modifier = modifier.size(size).graphicsLayer { val s = beat.value; scaleX = s; scaleY = s },
    )
}

// ---------------------------------------------------------------------------------------------
// Status Mark: idle icon, spinning arc while busy, then a drawn check that fades back.
// ---------------------------------------------------------------------------------------------

@Composable
fun StatusMark(busy: Boolean, modifier: Modifier = Modifier, size: Dp = 18.dp, color: Color = Palette.textPrimary, idle: @Composable () -> Unit) {
    var showDone by remember { mutableStateOf(false) }
    var wasBusy by remember { mutableStateOf(busy) }
    LaunchedEffect(busy) {
        if (wasBusy && !busy) {
            showDone = true
            delay(1200)
            showDone = false
        }
        wasBusy = busy
    }
    val draw by animateFloatAsState(if (showDone) 1f else 0f, tween(300), label = "done")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        when {
            busy -> {
                val spin = rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(800, easing = LinearEasing)), label = "a")
                Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value }) {
                    drawArc(color, 0f, 270f, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            showDone || draw > 0f -> Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2
                val path = Path().apply { moveTo(r * 0.4f, r * 1.02f); lineTo(r * 0.85f, r * 1.45f); lineTo(r * 1.62f, r * 0.58f) }
                val m = PathMeasure().apply { setPath(path, false) }
                val part = Path(); m.getSegment(0f, m.length * draw, part, true)
                drawPath(part, Palette.good, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            else -> idle()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Swipe Row: swipe left to reveal a delete; past halfway it commits.
// ---------------------------------------------------------------------------------------------

@Composable
fun SwipeRow(onDelete: () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var armed by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width.toFloat() }) {
        Box(
            Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)).background(Palette.critical.copy(alpha = if (armed) 0.9f else 0.25f)),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text("Delete", Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelLarge, color = if (armed) Color.White else Palette.critical)
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .background(Palette.surface)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            scope.launch { offset.snapTo((offset.value + dx).coerceIn(-width, 0f)) }
                            val nowArmed = -offset.value > width * 0.45f
                            if (nowArmed != armed) {
                                armed = nowArmed
                                haptics.performHapticFeedback(if (nowArmed) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick)
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                if (armed) {
                                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    offset.animateTo(-width, tween(160))
                                    onDelete()
                                    offset.snapTo(0f)
                                    armed = false
                                } else {
                                    offset.animateTo(0f, spring(dampingRatio = 0.7f))
                                }
                            }
                        },
                    )
                },
        ) { content() }
    }
}
