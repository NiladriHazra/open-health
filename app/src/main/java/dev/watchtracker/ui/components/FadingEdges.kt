package dev.watchtracker.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Soft edges for anything that scrolls: content melts away over [size] at the top and bottom
 * instead of being cut by a hard line. [top] and [bottom] (0 to 1) say how strong each fade is,
 * so an edge with nothing more to scroll stays crisp.
 */
fun Modifier.fadingEdges(top: Float, bottom: Float, size: Dp = 28.dp): Modifier =
    fadeMasks(size, { top }, { bottom })

// DstOut removes strength * gradient. Keep both masks fixed while the edge strengths animate.
private fun Modifier.fadeMasks(edge: Dp, top: () -> Float, bottom: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val h = edge.toPx().coerceAtMost(size.height / 3)
        val bounds = Size(size.width, h)
        val lower = Offset(0f, size.height - h)
        val topMask = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), endY = h)
        val bottomMask = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = lower.y, endY = size.height)
        onDrawWithContent {
            drawContent()
            val up = top()
            val down = bottom()
            if (up > 0f) drawRect(topMask, size = bounds, alpha = up, blendMode = BlendMode.DstOut)
            if (down > 0f) drawRect(bottomMask, lower, bounds, alpha = down, blendMode = BlendMode.DstOut)
        }
    }

/** Fades only the edges that have more to scroll, easing in and out as you reach them. */
@Composable
fun Modifier.fadingEdges(state: ScrollState, size: Dp = 28.dp): Modifier =
    animatedFades(state.canScrollBackward, state.canScrollForward, size)

@Composable
fun Modifier.fadingEdges(state: LazyListState, size: Dp = 28.dp): Modifier =
    animatedFades(state.canScrollBackward, state.canScrollForward, size)

@Composable
private fun Modifier.animatedFades(backward: Boolean, forward: Boolean, size: Dp): Modifier {
    val top by animateFloatAsState(if (backward) 1f else 0f, tween(220), label = "fadeTop")
    val bottom by animateFloatAsState(if (forward) 1f else 0f, tween(220), label = "fadeBottom")
    return fadeMasks(size, { top }, { bottom })
}
