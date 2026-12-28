package dev.watchtracker.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

// Read the window recomposer's observable scale once per theme, including changes while the app is open.
// Previews outside the application theme may have no MotionDurationScale in their coroutine context.
internal val LocalReducedMotion = compositionLocalOf<Boolean?> { null }

@Composable
internal fun systemReducedMotion(): Boolean {
    val scale = androidx.compose.runtime.rememberCoroutineScope().coroutineContext[androidx.compose.ui.MotionDurationScale]
    return scale?.let { it.scaleFactor == 0f } ?: rememberReduceMotion()
}

/** True when the user turned animations off in system settings. */
@Composable
fun rememberReduceMotion(): Boolean {
    LocalReducedMotion.current?.let { return it }
    val context = LocalContext.current
    return remember(context) {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
            .getOrDefault(1f) == 0f
    }
}

private val PressSpring = spring<Float>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
private val ReleaseSpring = spring<Float>(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)

/**
 * A gentle squish while pressed, springing back on release. Watches touches without consuming
 * them, so it sits on top of any clickable. Scale is applied in the draw layer only.
 * [releaseDamping] below 1 bounces on release; controls that repeat a lot (tabs) want it calmer.
 */
fun Modifier.pressSquish(pressedScale: Float = 0.96f, releaseDamping: Float = 0.45f): Modifier = composed {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val release = remember(releaseDamping) {
        if (releaseDamping == 0.45f) ReleaseSpring else spring<Float>(dampingRatio = releaseDamping, stiffness = Spring.StiffnessMediumLow)
    }
    Modifier
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                scope.launch { scale.animateTo(pressedScale, PressSpring) }
                // A tap ticks as the finger lifts; a touch that travels (a scroll) stays silent.
                val slop = viewConfiguration.touchSlop
                var travelled = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!travelled && (change.position - down.position).getDistanceSquared() > slop * slop) travelled = true
                    if (!change.pressed) break
                }
                if (!travelled) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.KeyboardTap)
                scope.launch { scale.animateTo(1f, release) }
            }
        }
        .graphicsLayer {
            val factor = scale.value
            scaleX = factor
            scaleY = factor
        }
}
