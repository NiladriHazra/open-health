package dev.watchtracker.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette

// UIKit's navigation spring: mass 3, stiffness 1000, critically damped. It never overshoots.
private const val PushStiffness = 1000f / 3f
private val PushSlide = spring(dampingRatio = 1f, stiffness = PushStiffness, visibilityThreshold = IntOffset.VisibilityThreshold)
private val PushDim = spring<Float>(dampingRatio = 1f, stiffness = PushStiffness)
private const val Dimmed = .86f

/**
 * iOS navigation. A page slides in from the trailing edge at its real size and covers the screen
 * below, which drifts a third as far and dims; going back runs the same way in reverse.
 * [page] is null while the root is showing.
 */
@Composable
internal fun <T : Any> PushStack(page: T?, modifier: Modifier = Modifier, content: @Composable (T?) -> Unit) {
    val still = rememberReduceMotion()
    // The root leaves while covered. Keep its scroll position and settled values for the way back.
    val saved = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = page,
        modifier = modifier,
        transitionSpec = {
            val push = targetState != null
            when {
                still -> fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                push -> slideInHorizontally(PushSlide) { it } togetherWith
                    slideOutHorizontally(PushSlide) { -it * 3 / 10 }
                else -> slideInHorizontally(PushSlide) { -it * 3 / 10 } togetherWith
                    slideOutHorizontally(PushSlide) { it }
            }.apply { targetContentZIndex = if (push) 1f else -1f } using null
        },
        label = "Page",
    ) { current ->
        val scrim = if (current == null && !still) {
            transition.animateFloat(transitionSpec = { PushDim }, label = "Dim") { state ->
                if (state == EnterExitState.Visible) 0f else 1f - Dimmed
            }
        } else null
        val scrimColor = Palette.background
        // The moving page casts a soft shadow on the one it covers, while a background scrim dims the root.
        val boxModifier = if (current == null) {
            if (scrim == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().drawWithContent {
                drawContent()
                val alpha = scrim.value
                if (alpha > 0f) drawRect(scrimColor, alpha = alpha)
            }
        } else {
            Modifier.fillMaxSize().drawWithCache {
                val edge = 14.dp.toPx()
                val shadow = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color.Black.copy(alpha = .10f)),
                    startX = -edge,
                    endX = 0f,
                )
                onDrawBehind {
                    if (transition.currentState != transition.targetState) {
                        drawRect(shadow, Offset(-edge, 0f), Size(edge, size.height))
                    }
                }
            }
        }
        Box(boxModifier) { if (current == null) saved.SaveableStateProvider("root") { content(null) } else content(current) }
    }
}
