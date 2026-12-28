package dev.watchtracker.ui.food

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.IntState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** A single cross-light for a bar of any height. Create once per plot width in drawWithCache. */
internal fun barSheen(width: Float) = Brush.horizontalGradient(
    0f to Color.White.copy(.04f), .3f to Color.White.copy(.19f),
    .7f to Color.Transparent, 1f to Color.Black.copy(.08f), endX = width.coerceAtLeast(1f),
)

internal fun DrawScope.nutritionBar(left: Float, width: Float, height: Float, color: Color, sheen: Brush) {
    if (height <= 0f || width <= 0f) return
    translate(left, size.height - height) {
        val bounds = Size(width, height)
        val radius = CornerRadius(width / 2)
        drawRoundRect(color, size = bounds, cornerRadius = radius)
        drawRoundRect(sheen, size = bounds, cornerRadius = radius)
    }
}

private fun IntState.barIndex(count: Int, fallback: Int) = intValue.takeIf { it in 0 until count } ?: fallback

/** Format each inspected slot once per window. A reverse scrub reuses the same labels.
 * The unvisited slots in a long history need no date, decimal or annotated text formatting. */
internal fun <T> barReading(count: Int, focus: IntState, fallback: Int, format: (Int) -> T): State<T> {
    val rows = List(count) { index -> lazy { format(index) } }
    return derivedStateOf { rows[focus.barIndex(count, fallback)].value }
}

/**
 * A drag between two ticks only moves the narrow highlight layers. Keep the wash behind
 * the bars and the rim above them. The two flat fades change only on a new selection.
 */
@Composable
internal fun NutritionBarPlot(
    modifier: Modifier, bars: Modifier, count: Int, focus: IntState, pointer: FloatState,
    fallback: Int, ink: Color, fade: Color,
) {
    // Both plots have a fixed height and take the available width. Match canvas x even in RTL.
    BoxWithConstraints(modifier, contentAlignment = AbsoluteAlignment.TopLeft) {
        val plotWidth = constraints.maxWidth.toFloat()
        if (count <= 0 || plotWidth == 0f) return@BoxWithConstraints
        val stride = plotWidth / count
        val width = stride * .92f
        val density = LocalDensity.current
        val radius = CornerRadius(minOf(with(density) { 12.dp.toPx() }, width / 2f))
        val marker = Modifier.fillMaxHeight().width(with(density) { ceil(width).toDp() })
            .graphicsLayer {
                val center = pointer.floatValue.takeIf { it.isFinite() }
                    ?: ((focus.barIndex(count, fallback) + .5f) * stride)
                translationX = (center - width / 2f).coerceIn(0f, plotWidth - width)
            }
        Spacer(marker.drawWithCache {
            val wash = Brush.verticalGradient(
                listOf(ink.copy(alpha = .035f), ink), endY = size.height.coerceAtLeast(1f),
            )
            onDrawBehind { drawRoundRect(wash, size = Size(width, size.height), cornerRadius = radius) }
        })
        Spacer(Modifier.matchParentSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .then(bars))
        if (width >= with(density) { 8.dp.toPx() }) {
            Spacer(marker.drawWithCache {
                val outline = Stroke(width = .7.dp.toPx())
                val inset = outline.width / 2
                val bounds = Size(width - outline.width, (size.height - outline.width).coerceAtLeast(0f))
                onDrawBehind {
                    drawRoundRect(ink.copy(alpha = .40f), Offset(inset, inset), bounds, radius, style = outline)
                }
            })
        }
        Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
            onDrawBehind {
                val selected = focus.barIndex(count, fallback)
                val before = (selected * stride).coerceAtMost(size.width)
                val after = ((selected + 1) * stride).coerceAtMost(size.width)
                if (before > 0f) drawRect(fade, size = Size(before, size.height))
                if (after < size.width) drawRect(fade, Offset(after, 0f), Size(size.width - after, size.height))
            }
        })
    }
}
