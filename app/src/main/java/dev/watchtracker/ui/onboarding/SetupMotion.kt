package dev.watchtracker.ui.onboarding

import android.os.Build
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.roundToInt

/** A single continuous rail. The end of the fill blends into the track during motion. */
@Composable
internal fun SetupProgress(index: Int, count: Int, drag: MutableFloatState? = null) {
    val fraction = ((index + 1f) / count.coerceAtLeast(1)).coerceIn(0f, 1f)
    val progress = remember { Animatable(fraction) }
    LaunchedEffect(index, count, drag) {
        snapshotFlow { drag?.floatValue ?: 0f }.collectLatest { delta ->
            if (delta == 0f) progress.animateTo(fraction, tween(320))
            else progress.snapTo(fraction + delta / count.coerceAtLeast(1))
        }
    }
    val track = Palette.track
    val ink = Palette.textPrimary
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.widthIn(max = 154.dp).fillMaxWidth().height(18.dp).progressSemantics(fraction)) {
        val thickness = 3.5.dp.toPx()
        val inset = thickness / 2
        val length = size.width - thickness
        if (length <= 0f) return@Canvas
        fun pos(f: Float) = Offset(inset + length * if (rtl) 1f - f else f, center.y)
        val f = progress.value.coerceIn(.012f, 1f)
        val amount = (abs(f - fraction) * 10f).coerceAtMost(1f)
        drawLine(track, pos(0f), pos(1f), thickness, StrokeCap.Round)
        val feather = minOf(12.dp.toPx() / length, f, 1f - f) * amount
        if (feather > .001f) {
            drawLine(ink, pos(0f), pos(f - feather), thickness, StrokeCap.Round)
            drawLine(Brush.linearGradient(listOf(ink, ink.copy(.56f), ink.copy(0f)),
                pos(f - feather), pos(f + feather)),pos(f - feather),pos(f + feather),thickness,StrokeCap.Round)
        } else drawLine(ink, pos(0f), pos(f), thickness, StrokeCap.Round)
    }
}

/** Keep native blur effects bounded and out of the frame loop. No effect on a settled page. */
@Composable
internal fun Modifier.softPage(distance: () -> Float): Modifier {
    val density = LocalDensity.current.density
    val enabled = remember { android.animation.ValueAnimator.areAnimatorsEnabled() }
    if (!enabled) return this
    val effects = remember(density) { arrayOfNulls<androidx.compose.ui.graphics.RenderEffect>(17) }
    return graphicsLayer {
        val f = abs(distance()).coerceIn(0f, 1f)
        val index = (f * 16f).roundToInt()
        if (Build.VERSION.SDK_INT >= 31) {
            renderEffect = if (index == 0) null else effects[index] ?: run {
                val radius = density * index * .55f
                BlurEffect(radius, radius, TileMode.Decal).also { effects[index] = it }
            }
        }
        scaleX = 1f - f * .022f
        scaleY = scaleX
        alpha = 1f - f * .45f
    }
}

@Composable
internal fun AnimatedContentScope.setupFocus(): Modifier {
    val softness = transition.animateFloat({ tween(275) }, label = "Question focus") {
        if (it == EnterExitState.Visible) 0f else 1f
    }
    return Modifier.softPage { softness.value }
}

@Composable
internal fun Modifier.questionSwipe(
    drag: MutableFloatState, allowBack: Boolean, allowNext: Boolean,
    back: () -> Unit, next: () -> Unit,
): Modifier {
    val span = with(LocalDensity.current) { 160.dp.toPx() }
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val min = if (allowBack) -1f else 0f
    val max = if (allowNext) 1f else 0f
    var settling by remember(drag) { mutableStateOf<Job?>(null) }
    val state = rememberDraggableState { delta ->
        drag.floatValue = (drag.floatValue + delta * sign / span).coerceIn(min, max)
    }
    return draggable(state, Orientation.Horizontal, enabled = allowBack || allowNext,
        onDragStarted = { settling?.cancel() },
        onDragStopped = { speed ->
            val amount = drag.floatValue
            // A committed page keeps its offset through the exit animation.
            when {
                allowNext && (amount > .46f || (amount > .12f && speed * sign > span * 4)) -> next()
                allowBack && (amount < -.46f || (amount < -.12f && speed * sign < -span * 4)) -> back()
                amount != 0f -> settling = launch {
                    animate(amount, 0f, animationSpec = spring(dampingRatio = 1f, stiffness = 430f)) { value, _ ->
                        drag.floatValue = value
                    }
                }
            }
        })
}
