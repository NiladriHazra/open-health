package dev.watchtracker.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.theme.Palette
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// Until the goal is reached the dot travels along the scale. Above goal the scale
// extends to the actual amount, with an engraved boundary and striped excess.
internal data class DialScale(val fill: Float, val boundary: Float)

internal fun dialScale(ratio: Double): DialScale = when {
    !ratio.isFinite() || ratio <= 0 -> DialScale(0f, 1f)
    ratio > 1 -> DialScale(1f, (1 / ratio).toFloat())
    else -> DialScale(ratio.toFloat(), 1f)
}

@Composable
internal fun GoalDial(
    ratio: Double?, summary: String, amount: String, label: String, ink: Color, modifier: Modifier = Modifier,
    alert: Boolean = false,
) {
    val scale = dialScale(ratio ?: 0.0)
    val motion = tween<Float>(if (rememberReduceMotion()) 0 else 380)
    val fill = animateFloatAsState(scale.fill, motion, label = "Recorded amount")
    val boundary = animateFloatAsState(scale.boundary, motion, label = "Goal position")
    val secondary = lerp(Palette.textSecondary, Palette.textPrimary, .22f)
    val dark = Palette.isDark
    val track = if (dark) Color(0xFF373A41) else Color(0xFFEDEFF4)
    val end = if (dark) lerp(ink, Color.White, .1f) else lerp(ink, Color(0xFF142752), .16f)
    val fontScale = LocalDensity.current.fontScale
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        if (ratio != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = secondary)
                Text("${(ratio * 100).roundToInt()}%", style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = if (alert) Palette.critical else Palette.textPrimary)
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.BottomCenter) {
            val radius = minOf(132.dp, (maxWidth / 2 - 16.dp).coerceAtLeast(1.dp))
            val separate = ratio != null && (fontScale > 1.25f || radius < 98.dp || amount.length > 11)
            if (ratio != null) Spacer(Modifier.width((radius + 16.dp) * 2).height(radius + 32.dp)
                .align(Alignment.TopCenter).drawWithCache {
                    val r = radius.toPx()
                    val c = Offset(size.width / 2, size.height - 16.dp.toPx())
                    val origin = c - Offset(r, r)
                    val bounds = Size(2 * r, 2 * r)
                    val w = minOf(15.dp.toPx(), r * .14f)
                    val stroke = Stroke(w, cap = StrokeCap.Round)
                    // Keep the bevel and soft falloff anchored to the rail as the amount changes.
                    val glow = Stroke(w * 2f, cap = StrokeCap.Round)
                    val rim = r + w
                    val falloff = Brush.radialGradient(
                        (r - w) / rim to ink.copy(0f),
                        (r - .5f * w) / rim to ink.copy(if (dark) .30f else .20f),
                        (r + .5f * w) / rim to ink.copy(if (dark) .32f else .24f),
                        1f to ink.copy(0f), center = c, radius = rim,
                    )
                    val bevel = Brush.radialGradient(
                        (r - .50f * w) / rim to Color.Black.copy(.12f),
                        (r - .18f * w) / rim to Color.Transparent,
                        (r + .30f * w) / rim to Color.White.copy(.18f),
                        (r + .50f * w) / rim to Color.White.copy(.04f), center = c, radius = rim,
                    )
                    val paint = Brush.horizontalGradient(listOf(lerp(ink, Color.White, .22f), ink, end),
                        startX = origin.x, endX = origin.x + bounds.width)
                    fun point(t: Float, distance: Float): Offset {
                        val angle = Math.PI * (1 + t)
                        return c + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * distance
                    }
                    val ticks = (0..20).map {
                        val major = it % 5 == 0
                        point(it / 20f, r - .85f * w) to point(it / 20f, r - (if (major) 1.28f else 1.05f) * w)
                    }
                    val halo = Brush.radialGradient(listOf(end.copy(.52f), end.copy(0f)), radius = w)
                    onDrawBehind {
                        val sweep = fill.value * 180f
                        val edge = boundary.value
                        if (sweep > 0) drawArc(falloff, 180f, sweep, false, origin, bounds, style = glow)
                        drawArc(track, 180f, 180f, false, origin, bounds, style = stroke)
                        ticks.forEachIndexed { i, pair ->
                            drawLine(secondary.copy(if (i % 5 == 0) .48f else .21f), pair.first, pair.second,
                                1.dp.toPx(), StrokeCap.Round)
                        }
                        if (sweep > 0) {
                            drawArc(paint, 180f, sweep, false, origin, bounds, style = stroke)
                        }
                        drawArc(bevel, 180f, 180f, false, origin, bounds, style = stroke)
                        if (edge < 1f) {
                            val spacing = 7.dp.toPx() / (Math.PI.toFloat() * r)
                            var t = edge + spacing
                            while (t < 1f - spacing) {
                                drawLine(Color.White.copy(.26f), point(t, r - .45f * w),
                                    point(t + .52f * spacing, r + .45f * w), 1.5.dp.toPx())
                                t += spacing
                            }
                            drawLine(Color.White, point(edge, r - .55f * w), point(edge, r + .55f * w), 2.dp.toPx())
                        }
                        val dot = point(fill.value, r)
                        withTransform({ translate(dot.x - center.x, dot.y - center.y) }) {
                            drawCircle(halo, w)
                        }
                        drawCircle(Color.White, w * .63f, dot)
                        drawCircle(end, w * .447f, dot)
                    }
                })
            Column(Modifier.fillMaxWidth(if (separate || ratio == null) 1f else .63f)
                .padding(top = if (separate) radius + 32.dp else 0.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                val size = when {
                    amount.length > 8 -> 24.sp
                    amount.length > 6 -> 29.sp
                    else -> 36.sp
                }
                Text(amount, color = Palette.textPrimary, style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = size, fontWeight = FontWeight.SemiBold, lineHeight = size * 1.12f), textAlign = TextAlign.Center)
                Text(label, color = secondary, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}
