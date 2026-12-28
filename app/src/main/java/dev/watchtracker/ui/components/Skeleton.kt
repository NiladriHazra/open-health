package dev.watchtracker.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette

/** One shimmer clock per skeleton, so every block's highlight sweeps in step. */
@Composable
fun rememberShimmer(): State<Float> = rememberInfiniteTransition(label = "shimmer").animateFloat(
    initialValue = -1f,
    targetValue = 2f,
    animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
    label = "sweep",
)

/**
 * A placeholder block with a soft highlight sweeping across. The gradient is built once per size
 * and only translated per frame, so it costs a draw call and no allocations.
 */
@Composable
fun SkeletonBlock(
    shimmer: State<Float>,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    val base = Palette.ink.copy(alpha = if (Palette.isDark) 0.07f else 0.06f)
    val glow = Palette.ink.copy(alpha = if (Palette.isDark) 0.13f else 0.11f)
    Box(
        modifier
            .clip(shape)
            .background(base)
            .drawWithCache {
                val band = size.width.coerceAtLeast(1f)
                val brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to glow,
                    1f to Color.Transparent,
                    startX = 0f,
                    endX = band,
                )
                onDrawBehind {
                    translate(left = shimmer.value * band - band / 2f) {
                        drawRect(brush, topLeft = Offset.Zero, size = size)
                    }
                }
            },
    )
}

/** A line of text that hasn't arrived yet: [fraction] of the width, [height] tall. */
@Composable
fun SkeletonLine(shimmer: State<Float>, fraction: Float, height: Dp = 14.dp) {
    SkeletonBlock(shimmer, Modifier.fillMaxWidth(fraction).height(height), RoundedCornerShape(height / 2))
}

/**
 * Stand-in for Atom's day review while it is written: a two-line headline and three numbered
 * steps, laid out like the real thing so nothing jumps when it arrives.
 */
@Composable
fun DayReviewSkeleton(label: String, modifier: Modifier = Modifier) {
    val shimmer = rememberShimmer()
    Column(modifier.fillMaxWidth().semantics { contentDescription = label }) {
        SkeletonLine(shimmer, 0.94f, 20.dp)
        Spacer(Modifier.height(8.dp))
        SkeletonLine(shimmer, 0.62f, 20.dp)
        Spacer(Modifier.height(14.dp))
        listOf(0.86f, 0.72f, 0.58f).forEachIndexed { i, w ->
            if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 40.dp).height(1.dp).background(Palette.ink.copy(alpha = 0.06f)))
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SkeletonBlock(shimmer, Modifier.size(26.dp), RoundedCornerShape(7.dp))
                Spacer(Modifier.width(14.dp))
                SkeletonLine(shimmer, w)
            }
        }
    }
}

/** Generic stack of text lines, for cards whose content is still loading. */
@Composable
fun SkeletonParagraph(lines: Int = 3, modifier: Modifier = Modifier) {
    val shimmer = rememberShimmer()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(lines) { i -> SkeletonLine(shimmer, if (i == lines - 1) 0.6f else 0.92f - i * 0.06f) }
    }
}
