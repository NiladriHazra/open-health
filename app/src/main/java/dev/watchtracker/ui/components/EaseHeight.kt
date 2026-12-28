package dev.watchtracker.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch

/**
 * Grows and shrinks with its content. animateContentSize() also clips to its box at all times,
 * which slices the glass and shadows of any control inside. This only trims the bottom edge, and
 * only while the height is moving.
 */
internal fun Modifier.easeHeight(spec: FiniteAnimationSpec<Int> = spring(stiffness = Spring.StiffnessMediumLow)): Modifier = composed {
    val scope = rememberCoroutineScope()
    var height by remember { mutableStateOf<Animatable<Int, AnimationVector1D>?>(null) }
    val goal = remember { intArrayOf(-1) }
    drawWithContent {
        if (height?.isRunning == true) {
            val spill = size.width
            clipRect(-spill, -spill, size.width + spill, size.height) { this@drawWithContent.drawContent() }
        } else drawContent()
    }.layout { measurable, constraints ->
        val child = measurable.measure(constraints)
        val shown = height
        if (goal[0] != child.height) {
            goal[0] = child.height
            if (shown == null) height = Animatable(child.height, Int.VectorConverter)
            else scope.launch { shown.animateTo(child.height, spec) }
        }
        val now = (shown?.value ?: child.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(child.width, now) { child.place(0, 0) }
    }
}
