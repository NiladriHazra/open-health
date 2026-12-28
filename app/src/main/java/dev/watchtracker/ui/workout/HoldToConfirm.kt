package dev.watchtracker.ui.workout

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Press and hold to confirm something that can't be undone. A liquid fill sweeps across at a
 * steady speed with a moving wave on its edge, the label turns from [textColor] to [fillTextColor]
 * as the edge passes over it, a glow charges with the hold, and on completion the label blurs to
 * [doneLabel] with a pulse and a firm haptic. Letting go early drains the fill back. TalkBack
 * users confirm with the button's action directly.
 */
@Composable
fun HoldToConfirmButton(
    label: String,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
    doneLabel: String = "Deleted",
    icon: ImageVector? = Icons.Outlined.DeleteOutline,
    backgroundColor: Color = Palette.surfaceHigh,
    fillColor: Color = Palette.critical,
    textColor: Color = Palette.critical,
    fillTextColor: Color = Color.White,
    height: Dp = 52.dp,
    radius: Dp = 26.dp,
    holdMillis: Int = 1600,
    releaseMillis: Int = 220,
    pressScale: Float = 0.97f,
    waveAmplitude: Dp = 6.dp,
    glow: Boolean = true,
    /** Milliseconds the done state stays before resetting; 0 keeps it done. */
    resetAfter: Long = 1200,
    enabled: Boolean = true,
    /** Pause after the fill completes before [onHold] runs, so the done state is seen. */
    actionDelayMillis: Long = 450,
    onTap: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val pulse = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val currentOnHold by rememberUpdatedState(onHold)
    val currentOnTap by rememberUpdatedState(onTap)
    val scale by animateFloatAsState(if (holding) pressScale else 1f, spring(dampingRatio = 0.6f, stiffness = 700f), label = "press")
    val shape = RoundedCornerShape(radius)

    LaunchedEffect(done) {
        if (!done) return@LaunchedEffect
        pulse.snapTo(0f)
        pulse.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        if (resetAfter > 0) {
            delay(resetAfter)
            done = false
            fill.animateTo(0f, tween(releaseMillis, easing = FastOutSlowInEasing))
        }
    }

    fun complete() {
        holding = false
        done = true
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        scope.launch {
            if (actionDelayMillis > 0) delay(actionDelayMillis)
            currentOnHold()
        }
    }

    val labelContent: @Composable (Color) -> Unit = { ink ->
        // The label always fills the button and stays centred, so swapping to the done label
        // never animates a shrinking box that cuts the words off mid-transition.
        AnimatedContent(
            done,
            Modifier.fillMaxSize().padding(horizontal = 14.dp),
            transitionSpec = { ((fadeIn(tween(200)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(150))).using(SizeTransform(clip = false)) },
            contentAlignment = Alignment.Center,
            label = "holdLabel",
        ) { d ->
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val ic = if (d) Icons.Filled.Check else icon
                if (ic != null) {
                    Icon(ic, null, Modifier.size(18.dp), tint = ink)
                    Spacer(Modifier.width(8.dp))
                }
                // Shrinks a step instead of being cut when the button is narrow.
                BasicText(
                    if (d) doneLabel else label,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall.copy(color = ink),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = MaterialTheme.typography.titleSmall.fontSize),
                )
            }
        }
    }

    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.5f }
            .drawBehind {
                // A soft glow that charges with the hold, drawn as rounded halos in the button's own
                // shape (a platform shadow renders as a blurred box under a wide pill).
                if (glow && fill.value > 0f) {
                    val r = radius.toPx()
                    for (k in 1..6) {
                        val g = k * 2.dp.toPx() * fill.value
                        drawRoundRect(
                            fillColor.copy(alpha = 0.06f * fill.value * (1f - k / 7f)),
                            topLeft = Offset(-g, -g),
                            size = androidx.compose.ui.geometry.Size(size.width + g * 2, size.height + g * 2),
                            cornerRadius = CornerRadius(r + g),
                        )
                    }
                }
                // The pulse ring that spreads out once when the hold completes.
                if (pulse.value in 0.001f..0.999f) {
                    val grow = 14.dp.toPx() * pulse.value
                    drawRoundRect(
                        fillColor.copy(alpha = 0.55f * (1 - pulse.value)),
                        topLeft = Offset(-grow, -grow),
                        size = androidx.compose.ui.geometry.Size(size.width + grow * 2, size.height + grow * 2),
                        cornerRadius = CornerRadius(radius.toPx() + grow),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            .clip(shape)
            .background(backgroundColor)
            .semantics {
                role = Role.Button
                contentDescription = "$label. Press and hold for ${"%.1f".format(java.util.Locale.US, holdMillis / 1000f)} seconds to confirm"
                if (enabled) onClick(label = label) { complete(); true }
            }
            .pointerInput(enabled, holdMillis) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    if (done) return@awaitEachGesture
                    holding = true
                    val start = System.currentTimeMillis()
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    var ticks: Job? = null
                    val run = scope.launch {
                        ticks = launch {
                            // Ticks speed up as the fill nears the end, so the hold feels like it's building.
                            var gap = holdMillis / 6L
                            while (true) { delay(gap); haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); gap = (gap * 0.75).toLong().coerceAtLeast(60L) }
                        }
                        fill.animateTo(1f, tween(((1f - fill.value) * holdMillis).toInt().coerceAtLeast(1), easing = LinearEasing))
                        ticks?.cancel()
                        complete()
                    }
                    // Null when the finger slides off or a parent (the list) takes the drag.
                    val up = waitForUpOrCancellation()
                    ticks?.cancel()
                    if (!done) {
                        run.cancel()
                        holding = false
                        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
                        scope.launch { fill.animateTo(0f, tween(releaseMillis, easing = FastOutSlowInEasing)) }
                        if (up != null && System.currentTimeMillis() - start < 250) currentOnTap?.invoke()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        labelContent(textColor)
        // The liquid: everything inside the wavy edge is drawn in the fill ink, so the label
        // inverts exactly where the edge crosses it.
        Box(
            Modifier
                .matchParentSize()
                .drawWithContent {
                    val p = fill.value
                    if (p <= 0f) return@drawWithContent
                    val amp = waveAmplitude.toPx()
                    val edge = p * (size.width + amp * 2) - amp
                    val phase = p * (holdMillis / 1100f) * 2 * PI.toFloat()
                    val path = Path().apply {
                        moveTo(0f, 0f)
                        val steps = 24
                        for (i in 0..steps) {
                            val y = size.height * i / steps
                            val x = edge + amp * sin(phase + i / steps.toFloat() * 2 * PI.toFloat())
                            lineTo(x.coerceAtLeast(0f), y)
                        }
                        lineTo(0f, size.height)
                        close()
                    }
                    // Clipped to the button's rounded shape as well as the wave, so the fill is
                    // never a square block whatever the parent does with clipping.
                    val r = radius.toPx().coerceAtMost(size.height / 2)
                    val rounded = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r))) }
                    clipPath(rounded) {
                        clipPath(path) {
                            drawRect(fillColor)
                            this@drawWithContent.drawContent()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { labelContent(fillTextColor) }
    }
}
