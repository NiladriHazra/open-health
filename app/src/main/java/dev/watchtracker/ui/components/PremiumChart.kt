package dev.watchtracker.ui.components

import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.theme.Palette
import kotlin.math.sqrt

/** Where the latest reading sits against your own usual range. */
internal enum class Standing(val label: String) {
    BUILDING("Building range"), SO_FAR("So far today"), WITHIN("Normal range"), ABOVE("Above usual"), BELOW("Below usual")
}

/** Which way a reading is better, so colour means the same thing on every card. */
internal enum class Better { HIGHER, LOWER, NEITHER }

/** Your usual range: one standard deviation either side of the average, once there are enough days. */
internal fun usualRange(history: List<Double>): ClosedFloatingPointRange<Double>? {
    if (history.size < 3) return null
    val mean = history.average()
    val sd = sqrt(history.sumOf { (it - mean) * (it - mean) } / (history.size - 1)).coerceAtLeast(1e-6)
    return mean - sd..mean + sd
}

internal fun standing(latest: Double, range: ClosedFloatingPointRange<Double>?, partial: Boolean = false): Standing = when {
    partial -> Standing.SO_FAR
    range == null -> Standing.BUILDING
    latest > range.endInclusive -> Standing.ABOVE
    latest < range.start -> Standing.BELOW
    else -> Standing.WITHIN
}

/** Green is usual, blue is out of range the good way (or simply lower), amber is worth a look. */
internal object RangeInk {
    val usual = Color(0xFF2DBE8B)
    val cool = Color(0xFF4C8DF6)
    val warm = Color(0xFFF59A2E)

    fun above(better: Better) = if (better == Better.HIGHER) cool else warm
    fun below(better: Better) = if (better == Better.HIGHER) warm else cool

    fun of(standing: Standing, better: Better): Color = when (standing) {
        Standing.WITHIN -> usual
        Standing.ABOVE -> above(better)
        Standing.BELOW -> below(better)
        else -> Color(0xFF8D93A1)
    }

    /** The same colours, dark enough to read as text on a light card. */
    fun text(standing: Standing, better: Better): Color {
        val ink = of(standing, better)
        return when {
            standing == Standing.BUILDING || standing == Standing.SO_FAR -> Palette.textSecondary
            Palette.isDark -> ink
            ink == usual -> Color(0xFF12734F)
            ink == cool -> Color(0xFF275FBE)
            else -> Color(0xFF96500A)
        }
    }
}

/** A small filled symbol and a word: "✓ Normal range". */
@Composable
internal fun StandingLabel(standing: Standing, better: Better, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(17.dp).background(RangeInk.of(standing, better), CircleShape), contentAlignment = Alignment.Center) {
            Icon(when (standing) {
                Standing.WITHIN -> Icons.Filled.Check
                Standing.ABOVE -> Icons.Filled.ArrowUpward
                Standing.BELOW -> Icons.Filled.ArrowDownward
                else -> Icons.Filled.MoreHoriz
            }, null, Modifier.size(12.dp), tint = Color.White)
        }
        Text(standing.label, style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp),
            color = RangeInk.text(standing, better), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The top line of a chart card: a quiet symbol, the name, and whatever sits at the far end. */
@Composable
internal fun CardHeading(icon: ImageVector, title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = Palette.textMuted)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp), color = Palette.textSecondary,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing?.invoke()
    }
}

/** The latest point: a still halo, a rim in the card's colour and a solid centre. */
internal fun DrawScope.endPoint(color: Color, at: Offset, scale: Float = 1f) {
    val halo = 14.dp.toPx() * scale
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = .6f), .45f to color.copy(alpha = .42f), 1f to color.copy(alpha = 0f), center = at, radius = halo), halo, at)
    drawCircle(Color.White, 6.4.dp.toPx() * scale, at)
    drawCircle(color, 4.1.dp.toPx() * scale, at)
}

/** A soft shadow under a chart line, so it sits above the card instead of being printed on it. */
internal fun DrawScope.lineShadow(line: Path) = translate(0f, 3.dp.toPx()) {
    val tint = if (Palette.isDark) Color.Black.copy(alpha = .16f) else Color(0xFF1B1E3C).copy(alpha = .03f)
    for (wide in 2..6 step 2) drawPath(line, tint, style = Stroke((wide + 1).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Fine diagonal threads, clipped to whatever shape they fill. */
internal fun hatch(left: Float, right: Float, top: Float, bottom: Float, pitch: Float): Path = Path().apply {
    val rise = bottom - top
    val step = maxOf(pitch, (right - left + rise) / 160f, 1f)
    var x = left - rise
    while (x < right) {
        moveTo(x, bottom)
        lineTo(x + rise, top)
        x += step
    }
}

/**
 * A reading over time against your usual range. The range is a shaded band; the line takes the
 * band's colour inside it and changes as it leaves. Days without a reading are bridged by dots,
 * so a gap never looks like a measured value.
 */
@Composable
internal fun RangeLine(
    values: List<Double?>, range: ClosedFloatingPointRange<Double>?, better: Better, modifier: Modifier = Modifier,
    partial: Boolean = false, reveal: () -> Float = { 1f },
) {
    Spacer(modifier.drawWithCache {
        val valid = values.filterNotNull().filter(Double::isFinite)
        if (valid.isEmpty() || size.minDimension <= 0f) return@drawWithCache onDrawBehind { }
        val low = minOf(valid.min(), range?.start ?: valid.min())
        val high = maxOf(valid.max(), range?.endInclusive ?: valid.max())
        val inset = 9.dp.toPx()
        fun y(v: Double) = if (high == low) size.height / 2 else inset + ((high - v) / (high - low)).toFloat() * (size.height - inset * 2)
        val points = values.mapIndexed { i, v ->
            v?.takeIf(Double::isFinite)?.let {
                Offset(2.dp.toPx() + (if (values.size == 1) .5f else i.toFloat() / values.lastIndex) * (size.width - inset - 2.dp.toPx()), y(it))
            }
        }
        val line = Path()
        val bridges = Path()
        val lone = mutableListOf<Offset>()
        var last: Offset? = null
        points.forEachIndexed { i, p ->
            if (p == null) return@forEachIndexed
            if (points.getOrNull(i - 1) != null) line.lineTo(p.x, p.y) else {
                last?.let { bridges.moveTo(it.x, it.y); bridges.lineTo(p.x, p.y) }
                line.moveTo(p.x, p.y)
                if (points.getOrNull(i + 1) == null) lone += p
            }
            last = p
        }
        val end = last!!
        val standing = standing(valid.last(), range)
        val endInk = if (partial || range == null) RangeInk.cool else RangeInk.of(standing, better)
        val top = range?.let { y(it.endInclusive) } ?: 0f
        val bottom = range?.let { y(it.start) } ?: size.height
        val ink = if (range == null) Brush.verticalGradient(listOf(RangeInk.cool, RangeInk.cool)) else {
            val soft = .035f
            val a = (top / size.height).coerceIn(soft, 1f - soft * 3)
            val b = (bottom / size.height).coerceIn(a + soft * 2, 1f - soft)
            Brush.verticalGradient(
                a - soft to RangeInk.above(better), a + soft to RangeInk.usual,
                b - soft to RangeInk.usual, b + soft to RangeInk.below(better),
                startY = 0f, endY = size.height,
            )
        }
        val corner = CornerRadius(5.dp.toPx())
        val band = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, top, size.width, bottom, corner))
        }
        val threads = hatch(0f, size.width, top, bottom, 4.dp.toPx())
        val dark = Palette.isDark
        val stroke = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val dots = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(.1f, 4.dp.toPx())))
        onDrawBehind {
            if (range != null) {
                drawPath(band, RangeInk.usual.copy(alpha = if (dark) .10f else .08f))
                clipPath(band) { drawPath(threads, RangeInk.usual.copy(alpha = if (dark) .22f else .20f), style = Stroke(.8.dp.toPx())) }
                listOf(top, bottom).forEach {
                    drawLine(RangeInk.usual.copy(alpha = .55f), Offset(0f, it), Offset(size.width, it), 1.dp.toPx(), StrokeCap.Round,
                        PathEffect.dashPathEffect(floatArrayOf(.1f, 4.dp.toPx())))
                }
            }
            clipRect(left = -inset, top = -inset, right = (size.width + inset) * reveal(), bottom = size.height + inset) {
                drawPath(bridges, Palette.textMuted.copy(alpha = .6f), style = dots)
                lineShadow(line)
                drawPath(line, ink, style = stroke)
                lone.forEach { if (it != end) drawCircle(ink, 2.dp.toPx(), it) }
                endPoint(endInk, end)
            }
        }
    })
}

/** A day-by-day ruler: a short mark for each day and a taller one each week. */
internal fun Modifier.dayRuler(days: Int): Modifier = drawBehind {
    if (days < 2) return@drawBehind
    for (i in 0 until days) {
        val week = (days - 1 - i) % 7 == 0
        val x = (i + 1) * size.width / days
        drawLine(Palette.textMuted.copy(alpha = if (week) .75f else .32f), Offset(x, 0f),
            Offset(x, if (week) size.height else size.height * .55f), 1.dp.toPx(), StrokeCap.Round)
    }
}

/** Capsule ticks that light up from the left, [parts] sharing the row by weight. */
@Composable
internal fun TickBar(parts: List<Pair<Color, Float>>, modifier: Modifier = Modifier, reveal: () -> Float = { 1f }) {
    Spacer(modifier.drawWithCache {
        val pitch = 6.dp.toPx()
        val count = (size.width / pitch).toInt().coerceAtLeast(1)
        val gap = size.width / count
        val wide = gap * .56f
        val total = parts.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(1f)
        val fills = parts.map { (color, _) ->
            Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(color, Color.White, .22f), color))
        }
        val owners = List(count) { i ->
            var reached = 0f
            parts.indexOfFirst { (_, share) -> reached += share / total; (i + .5f) / count <= reached }
        }
        onDrawBehind {
            val lit = count * reveal()
            owners.forEachIndexed { i, owner ->
                val at = Offset(i * gap + (gap - wide) / 2, 0f)
                val tick = Size(wide, size.height)
                val round = CornerRadius(wide / 2)
                if (owner < 0 || i > lit) drawRoundRect(Palette.track, at, tick, round)
                else drawRoundRect(fills[owner], at, tick, round)
            }
        }
    })
}
