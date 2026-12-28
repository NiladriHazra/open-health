package dev.watchtracker.ui.food

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.theme.Palette
import kotlin.math.*

@Composable
internal fun NutritionMist(modifier: Modifier = Modifier) {
    val dark = Palette.isDark
    val background = Palette.background
    val sky = remember(dark) {
        Brush.linearGradient(
            if (dark) listOf(Color(0xFF202A44), Color(0xFF302638), Color(0xFF302920))
            else listOf(Color(0xFFE3EBF6), Color(0xFFF0EEF5), Color(0xFFFFF4E0)),
        )
    }
    val fade = remember(background) {
        Brush.verticalGradient(0f to Color.Transparent, 0.52f to background.copy(alpha = 0.15f), 1f to background)
    }
    Box(modifier.fillMaxWidth().height(460.dp)
        .background(sky)
        .grain(0.035f)
        .background(fade))
}

/** A personal goal match when available, otherwise a comparison with measured energy used. */
@Composable
internal fun NutritionPlate(eaten: Double, used: Double?, score: Int? = null) {
    val ratio = used?.takeIf { it > 0 }?.let { eaten / it }
    val progress = (score?.let { it / 100f } ?: ratio?.toFloat() ?: 0f).coerceIn(0f, 1f)
    val fraction = animateFloatAsState(progress, tween(if (rememberReduceMotion()) 0 else 600), label = "Nutrition dial")
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val dark = Palette.isDark
    val track = if (dark) Color(0xFF545667) else Color(0xFFE2E2ED)
    val start = if (dark) Color(0xFFFFB3DB) else Color(0xFFE297CA)
    val end = if (dark) Color(0xFF8BABFF) else Color(0xFF6877EC)
    Box(Modifier.fillMaxWidth().height(190.dp).nutritionTableware(dark)
        .semantics(mergeDescendants = true) {}, contentAlignment = Alignment.Center) {
        Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            Spacer(Modifier.fillMaxSize().graphicsLayer().drawWithCache {
                val origin = Offset(size.width / 2, size.height / 2)
                val radius = size.minDimension / 2
                val width = radius * .031f
                val ticks = Array(72) { i ->
                    val t = i / 71f
                    val angle = Math.toRadians(135.0 + t * 270)
                    val unit = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    Triple(origin + unit * (radius * .725f), origin + unit * (radius * .815f),
                        lerp(start, end, t))
                }
                onDrawBehind {
                    val marked = (fraction.value * ticks.size).roundToInt()
                    ticks.forEachIndexed { i, (a, b, tint) ->
                        drawLine(if (i < marked) tint else track, a, b, width, cap = StrokeCap.Round)
                    }
                }
            })
            val number = score?.toString() ?: if (eaten > 0) kcalText(eaten) else "—"
            val label = if (score != null) "Goal match" else "kcal eaten"
            // The rest of the dashboard uses normal font scaling. Keep this fixed dial inside the ticks.
            val numberSize = when {
                number.length > 5 -> 23
                number.length > 3 -> 29
                else -> 36
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(number, style = HeadingNumber.copy(fontSize = (numberSize / fontScale).sp),
                    color = if (eaten > 0 || score != null) Palette.textPrimary else Palette.textMuted)
                Text(label, style = MaterialTheme.typography.labelMedium, fontSize = (13 / fontScale).sp,
                    lineHeight = (16 / fontScale).sp, color = if (score != null) FatInk else Palette.textSecondary)
            }
            val subtitle = when {
                score != null -> "Out of 100"
                ratio != null && eaten > 0 -> "${(ratio * 100).roundToInt()}% of used"
                else -> null
            }
            if (subtitle != null) {
                Text(subtitle, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
                    style = MaterialTheme.typography.labelSmall, fontSize = (11 / fontScale).sp,
                    lineHeight = (14 / fontScale).sp, color = Palette.textSecondary)
            }
        }
    }
}

@Composable
internal fun NetEnergyBar(net: Double) {
    val limit = (ceil(abs(net) / 500).coerceAtLeast(1.0) * 500).toInt()
    val position = animateFloatAsState((0.5 + net / (limit * 2.0)).toFloat(), tween(500), label = "Net energy")
    val track = Palette.track
    val marker = Palette.textPrimary
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .semantics { contentDescription = "Net energy ${net.roundToInt()} kcal" }
            .drawWithCache {
                val gradient = Brush.horizontalGradient(
                    listOf(Color(0xFFFF6536), Color(0xFFFFB447), track, Color(0xFF84BFFF), Color(0xFF7362EB)),
                )
                val inset = 9.dp.toPx()
                val width = size.width - 2 * inset
                val y = size.height / 2f
                val start = Offset(inset, y)
                val end = Offset(size.width - inset, y)
                val wide = 18.dp.toPx()
                val mid = 13.dp.toPx()
                val core = 7.dp.toPx()
                val halo = marker.copy(alpha = .15f)
                val dot = 6.dp.toPx()
                val ring = 5.5.dp.toPx()
                val ringStroke = Stroke(2.5.dp.toPx())
                onDrawBehind {
                    val point = Offset(inset + width * position.value, y)
                    drawLine(gradient, start, end, wide, cap = StrokeCap.Round, alpha = 0.08f)
                    drawLine(gradient, start, end, mid, cap = StrokeCap.Round, alpha = 0.18f)
                    drawLine(gradient, start, end, core, cap = StrokeCap.Round)
                    drawCircle(halo, inset, point)
                    drawCircle(gradient, dot, point)
                    drawCircle(Color.White, ring, point, style = ringStroke)
                }
            },
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sparse = maxWidth < 220.dp * LocalDensity.current.fontScale || limit > 9999
        val stops = if (sparse) listOf("−$limit", "0", "+$limit")
            else listOf("−$limit", "−${limit / 2}", "0", "+${limit / 2}", "+$limit")
        Row(Modifier.fillMaxWidth()) {
            stops.forEachIndexed { i, label ->
                val edge = i == 0 || i == stops.lastIndex
                Text(label, Modifier.weight(if (edge) .62f else 1f), style = MaterialTheme.typography.labelSmall,
                    color = Palette.textSecondary, textAlign = when (i) {
                        0 -> TextAlign.Start
                        stops.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    })
            }
        }
    }
}
