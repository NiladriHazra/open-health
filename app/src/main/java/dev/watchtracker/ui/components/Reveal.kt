package dev.watchtracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Progress for a chart's opening animation, which plays once. A lazy list drops cards that scroll
 * away; when one comes back its chart is already drawn instead of blinking out and growing again.
 */
@Composable
internal fun rememberReveal(vararg keys: Any?): Animatable<Float, AnimationVector1D> {
    var played by rememberSaveable(*keys) { mutableStateOf(false) }
    val still = rememberReduceMotion()
    val reveal = remember(*keys, still) { Animatable(if (still || played) 1f else 0f) }
    LaunchedEffect(reveal) { played = true }
    return reveal
}

/** Like [rememberReveal], for a gauge that travels to [target] rather than to 1. */
@Composable
internal fun rememberTravel(target: Float, start: Float = 0f): Animatable<Float, AnimationVector1D> {
    var reached by rememberSaveable { mutableFloatStateOf(start) }
    val still = rememberReduceMotion()
    val travel = remember(still) { Animatable(if (still) target else reached) }
    LaunchedEffect(target) { reached = target }
    return travel
}
