package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.MuscleGroup
import dev.watchtracker.domain.workout.Split
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private class WeekSlabDraw(val color: Color, val topLeft: Offset, val size: Size)

/** Altitude against distance as a soft area chart. */
@Composable
fun ElevationProfile(profile: List<Pair<Double, Double>>, color: Color, modifier: Modifier = Modifier) {
    if (profile.size < 2) return
    val unit = distanceUnit()
    val measurer = rememberTextMeasurer()
    val axis = MaterialTheme.typography.labelSmall.copy(color = Palette.textMuted, fontSize = 10.sp)
    Spacer(modifier.fillMaxWidth().height(120.dp).drawWithCache {
        val right = size.width - 36.dp.toPx()
        val bottom = size.height - 16.dp.toPx()
        val top = 6.dp.toPx()
        val maxKm = profile.last().first.coerceAtLeast(0.01)
        val lo = profile.minOf { it.second }
        val hi = profile.maxOf { it.second }.let { if (it - lo < 10) lo + 10 else it }
        fun x(km: Double) = (km / maxKm).toFloat() * right
        fun y(m: Double) = (bottom - (m - lo) / (hi - lo) * (bottom - top)).toFloat()
        val line = Path().apply { profile.forEachIndexed { i, (km, m) -> if (i == 0) moveTo(x(km), y(m)) else lineTo(x(km), y(m)) } }
        val area = Path().apply { addPath(line); lineTo(x(maxKm), bottom); lineTo(0f, bottom); close() }
        val areaBrush = Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), color.copy(alpha = 0f)), top, bottom)
        val lineStroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val gridColor = Palette.ink.copy(alpha = 0.06f)
        val stroke1 = 1.dp.toPx()
        val labelX = right + 6.dp.toPx()
        val yMarks = listOf(lo, hi).map { m ->
            val yy = y(m)
            val l = measurer.measure("${m.roundToInt()} m", axis)
            Triple(yy, l, Offset(labelX, yy - l.size.height / 2))
        }
        val xLabelY = bottom + 2.dp.toPx()
        val end = measurer.measure(unit.formatKm(maxKm, 1), axis)
        val endPos = Offset(right - end.size.width, xLabelY)
        val zero = measurer.measure("0", axis)
        val zeroPos = Offset(0f, xLabelY)
        onDrawBehind {
            drawPath(area, areaBrush)
            drawPath(line, color, style = lineStroke)
            yMarks.forEach { (yy, l, tl) ->
                drawLine(gridColor, Offset(0f, yy), Offset(right, yy), stroke1)
                drawText(l, topLeft = tl)
            }
            drawText(end, topLeft = endPos)
            drawText(zero, topLeft = zeroPos)
        }
    })
}

/** One horizontal bar per split, longer = faster, with pace and heart rate printed. */
@Composable
fun SplitBars(splits: List<Split>, color: Color, usesPace: Boolean, modifier: Modifier = Modifier) {
    if (splits.isEmpty()) return
    val unit = distanceUnit()
    val speeds = splits.map { it.distanceM / it.seconds.coerceAtLeast(1.0) }
    val fastest = speeds.max()
    val slowest = speeds.min()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = maxWidth / LocalDensity.current.fontScale < 225.dp || LocalDensity.current.fontScale > 1.3f
        Column(verticalArrangement = Arrangement.spacedBy(if (stacked) 12.dp else 6.dp)) {
            splits.forEachIndexed { i, s ->
                val speed = speeds[i]
                val frac = if (fastest - slowest < 1e-6) 1f else (0.35f + 0.65f * ((speed - slowest) / (fastest - slowest)).toFloat())
                val isBest = speed == fastest && splits.size > 1
                val reading = if (usesPace) paceText(s.seconds / (s.distanceM / unit.metres))
                    else "%.1f ${unit.symbol}/h".format(Locale.US, unit.fromKm(speed * 3.6))
                val barColor = if (isBest) color else color.copy(alpha = .45f)
                if (stacked) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Split ${s.index} · ${unit.formatKm(s.distanceM / 1000.0)}",
                            style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                        Text(reading + s.avgHr?.let { " · $it bpm" }.orEmpty(),
                            style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Spacer(Modifier.fillMaxWidth(frac).height(7.dp).background(barColor, RoundedCornerShape(6.dp)))
                    }
                    return@forEachIndexed
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (s.distanceM < unit.metres * .99) "%.2f".format(Locale.US, s.distanceM / unit.metres) else "${s.index}",
                        Modifier.width(42.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Palette.textSecondary,
                    )
                    Box(Modifier.weight(1f).height(22.dp)) {
                        Box(
                            Modifier
                                .fillMaxWidth(frac)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(6.dp))
                                .background(barColor),
                        )
                        Text(
                            reading,
                            Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (Palette.isDark || isBest) Color.White else Palette.textPrimary,
                        )
                    }
                    Text(
                        s.avgHr?.let { "$it" } ?: "",
                        Modifier.width(46.dp).padding(start = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = Palette.textSecondary,
                    )
                }
            }
        }
    }
}

internal fun paceText(secPerKm: Double): String {
    val s = secPerKm.roundToInt()
    return "%d:%02d".format(Locale.US, s / 60, s % 60)
}

private val weekLabel = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/** Weekly totals as rounded columns, the current week highlighted. */
@Composable
fun WeekBars(weeks: List<Pair<LocalDate, Double>>, color: Color, format: (Double) -> String, modifier: Modifier = Modifier, usual: Double = 0.0) {
    if (weeks.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val axis = MaterialTheme.typography.labelSmall.copy(color = Palette.textMuted, fontSize = 10.sp)
    val valueStyle = MaterialTheme.typography.labelSmall.copy(color = Palette.textPrimary, fontSize = 11.sp)
    val quiet = androidx.compose.ui.graphics.lerp(color, Palette.surface, if (Palette.isDark) .5f else .55f)
    val base = Palette.textMuted.copy(alpha = .3f)
    Spacer(modifier.fillMaxWidth().height(124.dp).drawWithCache {
        val bottom = size.height - 20.dp.toPx()
        val top = 18.dp.toPx()
        val max = maxOf(weeks.maxOf { it.second }, usual, 1e-6)
        val slot = size.width / weeks.size
        val w = (slot * 0.6f).coerceAtMost(26.dp.toPx())
        val threads = dev.watchtracker.ui.components.hatch(0f, size.width, top, bottom, 5.dp.toPx())
        val usualColor = Palette.textMuted.copy(alpha = .7f)
        val usualStroke = 1.2.dp.toPx()
        val usualDash = if (usual > 0) {
            val y = bottom - ((usual / max) * (bottom - top)).toFloat()
            dev.watchtracker.ui.components.hDashPoints(0f, size.width, y, 1.dp.toPx(), 5.dp.toPx())
        } else null
        val best = weeks.indices.maxBy { weeks[it].second }
        val minBarH = 5.dp.toPx()
        val cornerPx = 6.dp.toPx()
        val emptyInset = 2.dp.toPx()
        val emptyStroke = 2.dp.toPx()
        val labelY = bottom + 6.dp.toPx()
        val bestGap = 2.dp.toPx()
        val activeAxis = axis.copy(color = Palette.textPrimary)
        val mutedAxis = axis.copy(color = Palette.textMuted)
        val slabs = ArrayList<WeekSlabDraw>(weeks.size)
        val emptyLines = ArrayList<Pair<Offset, Offset>>()
        val dateLabels = ArrayList<Pair<androidx.compose.ui.text.TextLayoutResult, Offset>>()
        var bestLabel: Pair<androidx.compose.ui.text.TextLayoutResult, Offset>? = null
        weeks.forEachIndexed { i, (week, v) ->
            val cx = slot * (i + 0.5f)
            val last = i == weeks.lastIndex
            val h = if (v > 0) ((v / max) * (bottom - top)).toFloat().coerceAtLeast(minBarH) else 0f
            if (h > 0) slabs.add(WeekSlabDraw(if (last) color else quiet, Offset(cx - w / 2, bottom - h), Size(w, h)))
            else emptyLines.add(Offset(cx - w / 2 + emptyInset, bottom) to Offset(cx + w / 2 - emptyInset, bottom))
            if (last || i % 4 == weeks.lastIndex % 4) {
                val l = measurer.measure(weekLabel.format(week), if (last) activeAxis else mutedAxis)
                dateLabels.add(l to Offset((cx - l.size.width / 2).coerceIn(0f, (size.width - l.size.width).coerceAtLeast(0f)), labelY))
            }
            if (v > 0 && !last && i == best) {
                val l = measurer.measure(format(v), valueStyle)
                bestLabel = l to Offset((cx - l.size.width / 2).coerceIn(0f, (size.width - l.size.width).coerceAtLeast(0f)), bottom - h - l.size.height - bestGap)
            }
        }
        onDrawBehind {
            usualDash?.let { drawPoints(it, PointMode.Lines, usualColor, usualStroke, cap = StrokeCap.Round) }
            slabs.forEach { item -> slab(item.color, item.topLeft, item.size, cornerPx, threads) }
            emptyLines.forEach { (p0, p1) -> drawLine(base, p0, p1, emptyStroke, StrokeCap.Round) }
            dateLabels.forEach { (l, tl) -> drawText(l, topLeft = tl) }
            bestLabel?.let { (l, tl) -> drawText(l, topLeft = tl) }
        }
    })
}

/**
 * Hard sets per muscle group this week against the 10 to 20 set range most lifters grow well in,
 * shaded behind each bar.
 */
@Composable
fun MuscleSetBars(sets: Map<MuscleGroup, Double>, color: Color, modifier: Modifier = Modifier) {
    val groups = MuscleGroup.entries.filter { it != MuscleGroup.CONDITIONING }
    val max = maxOf(22.0, sets.values.maxOrNull() ?: 0.0)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEach { g ->
            val v = sets[g] ?: 0.0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(g.label, Modifier.width(78.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                Spacer(Modifier.weight(1f).height(14.dp).drawWithCache {
                    val r = CornerRadius(size.height / 2)
                    val trackColor = Palette.ink.copy(alpha = 0.05f)
                    val bandColor = Palette.ink.copy(alpha = 0.06f)
                    val x10 = (10 / max).toFloat() * size.width
                    val x20 = (20 / max).toFloat() * size.width
                    val bandOrigin = Offset(x10, 0f)
                    val bandSize = Size(x20 - x10, size.height)
                    val w = (v / max).toFloat() * size.width
                    val barColor = if (v >= 10) color else color.copy(alpha = 0.5f)
                    val barSize = if (w > 0) Size(w.coerceAtLeast(size.height), size.height) else null
                    onDrawBehind {
                        drawRoundRect(trackColor, cornerRadius = r)
                        drawRect(bandColor, bandOrigin, bandSize)
                        if (barSize != null) drawRoundRect(barColor, Offset.Zero, barSize, r)
                    }
                })
                Spacer(Modifier.width(10.dp))
                Text(
                    if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(Locale.US, v),
                    Modifier.width(30.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = Palette.textPrimary,
                )
            }
        }
        Text("Shaded band: 10 to 20 hard sets a week", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
    }
}
