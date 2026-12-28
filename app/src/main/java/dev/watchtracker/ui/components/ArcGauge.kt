package dev.watchtracker.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import kotlin.math.sqrt

/**
 * A shallow arc that runs off both sides of its tile, cut in as a groove. The zone the reading
 * belongs to is filled, a ruler of dots sits over it, and a white bead marks the reading.
 * [at], [from] and [to] are fractions of the arc.
 */
@Composable
internal fun ArcGauge(at: Float, from: Float, to: Float, ink: Color, modifier: Modifier = Modifier, reveal: () -> Float = { 1f }) {
    Spacer(modifier.drawWithCache {
        val half = size.width / 2
        val rise = size.height * .34f
        val radius = (half * half + rise * rise) / (2 * rise)
        val peak = 17.dp.toPx()
        fun point(f: Float, lift: Float = 0f): Offset {
            val dx = (f - .5f) * size.width
            val drop = radius - sqrt((radius * radius - dx * dx).coerceAtLeast(0f))
            // Lift along the arc's own radius, so the ruler stays parallel to the groove.
            return Offset(half + dx * (1 + lift / radius), peak + drop - lift * (1 - drop / radius))
        }
        fun arc(a: Float, b: Float) = Path().apply {
            val steps = 28
            for (i in 0..steps) point(a + (b - a) * i / steps).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        }
        val dark = Palette.isDark
        val whole = arc(-.04f, 1.04f)
        val zone = arc(from.coerceIn(0f, 1f), to.coerceIn(0f, 1f))
        val wide = 9.dp.toPx()
        val groove = if (dark) Color(0xFF2A2B30) else Color(0xFFE9EAED)
        val shade = if (dark) Color.Black.copy(alpha = .5f) else Color(0xFFD5D7DD)
        val dots = (size.width / 6.dp.toPx()).toInt().coerceAtLeast(8)
        onDrawBehind {
            // The groove: its far wall in shade, then the floor.
            drawPath(whole, shade, style = Stroke(wide + 2.dp.toPx()))
            drawPath(whole, groove, style = Stroke(wide))
            drawPath(zone, lerp(ink, Color.Black, .16f), style = Stroke(wide, cap = StrokeCap.Round))
            drawPath(zone, ink, style = Stroke(wide - 2.dp.toPx(), cap = StrokeCap.Round))
            for (i in 0..dots) {
                val f = i / dots.toFloat()
                drawCircle(if (f in from..to) ink else Palette.textMuted.copy(alpha = .35f), 1.dp.toPx(), point(f, 11.dp.toPx()))
            }
            val spot = point((from + (at - from) * reveal()).coerceIn(.04f, .96f))
            drawCircle(Color.Black.copy(alpha = .10f), 8.6.dp.toPx(), spot + Offset(0f, 1.dp.toPx()))
            drawCircle(ink, 7.8.dp.toPx(), spot)
            drawCircle(Color.White, 5.4.dp.toPx(), spot)
        }
    })
}
