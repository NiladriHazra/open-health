package dev.watchtracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * One bar or point on a trend chart. Long ranges are bucketed into weeks, so a point can stand for
 * several days: [start] is its first day and [days] how many it covers.
 */
data class TrendPoint(val start: LocalDate, val days: Int, val value: Double?)

/** A coloured stretch of the value axis, e.g. recovery's green 67 to 100. */
data class ZoneBand(val from: Double, val to: Double, val color: Color)

object TrendBuckets {
    /** Daily points up to [maxPoints]; beyond that, weekly averages ending on the last day. */
    fun of(values: List<Pair<LocalDate, Double?>>, maxPoints: Int = 100): List<TrendPoint> {
        if (values.size <= maxPoints) return values.map { (d, v) -> TrendPoint(d, 1, v) }
        val chunks = values.reversed().chunked(7).reversed().map { it.reversed() }
        return chunks.map { week ->
            val present = week.mapNotNull { it.second }
            TrendPoint(week.first().first, week.size, present.takeIf { it.isNotEmpty() }?.average())
        }
    }
}

private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val longDay = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
private val monthOnly = DateTimeFormatter.ofPattern("MMM", Locale.US)

private val axisText get() = TextStyle(color = Palette.textMuted, fontSize = 10.sp, fontFamily = Body)

private fun pointLabel(p: TrendPoint): String =
    if (p.days > 1) "Week of ${shortDay.format(p.start)}" else longDay.format(p.start)

/** Card shell shared by every trend: flat surface, grain, Klipeo hairline. */
@Composable
fun TrendCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .cardSurface(CardShape),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) { content() }
    }
}

/**
 * Title row with the metric glyph, then the big average and a change chip against the previous
 * period. [better] says which direction is good: true up, false down, null neutral.
 */
@Composable
fun TrendHeader(
    title: String,
    theme: CardTheme,
    average: String,
    unit: String,
    change: Double?,
    changeText: (Double) -> String,
    better: Boolean?,
    range: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlyphChip(theme, size = 28.dp)
        Spacer(Modifier.width(10.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        trailing?.invoke()
    }
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            average,
            style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 32.sp, letterSpacing = (-0.8).sp),
            color = Palette.textPrimary,
        )
        if (unit.isNotEmpty()) {
            Text(if (unit == "%") unit else " $unit", Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Spacer(Modifier.width(10.dp))
        val changeLabel = change?.let(changeText)
        // A change that rounds to zero isn't news, so it gets no chip.
        if (change != null && changeLabel != null && changeLabel.any { it in '1'..'9' }) {
            ChangeChip(change, changeLabel, better, Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.weight(1f))
        Text(range, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
    }
}

@Composable
private fun ChangeChip(change: Double, text: String, better: Boolean?, modifier: Modifier = Modifier) {
    val flat = text.none { it in '1'..'9' }
    val good = when {
        flat || better == null -> null
        better -> change > 0
        else -> change < 0
    }
    val tint = when (good) {
        true -> Palette.good
        false -> Palette.critical
        null -> Palette.textSecondary
    }
    val arrow = if (flat) "" else if (change > 0) "↑ " else "↓ "
    Text(
        arrow + text.trimStart('+', '-'),
        modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = tint,
    )
}

/** Tiny "dot count" pills, e.g. how many green, yellow and red days; replaces a legend row. */
@Composable
fun ZoneCounts(counts: List<Pair<Color, Int>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        counts.forEach { (color, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(4.dp))
                Text("$n", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
            }
        }
    }
}

/** A card with no data: one quiet row with the glyph, a short line and a little pixel cluster. */
@Composable
fun TrendEmptyRow(title: String, line: String, theme: CardTheme) {
    TrendCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphChip(theme, size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(line, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
            }
            PixelCluster(theme, Modifier.size(width = 54.dp, height = 30.dp))
        }
    }
}

/** Whole tab empty: one inviting card instead of a stack of blank charts. */
@Composable
fun TrendsEmptyCard(onOpenSetup: () -> Unit) {
    TrendCard {
        PixelCluster(CardThemes.recovery, Modifier.fillMaxWidth().height(72.dp), wide = true)
        Spacer(Modifier.height(14.dp))
        Text("Your trends start here", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text("Connect your watch and they fill in night by night.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(16.dp))
        Button(onOpenSetup) { Text("Connect your watch") }
    }
}

/** Rising pixel columns in the metric's colours: a chart-shaped hint, not a fake chart. */
@Composable
private fun PixelCluster(theme: CardTheme, modifier: Modifier, wide: Boolean = false) {
    val dark = Palette.isDark
    Canvas(modifier) {
        val heights = if (wide) listOf(1, 2, 2, 3, 1, 2, 4, 3, 2, 3, 4, 5, 3, 4, 2, 3, 5, 4) else listOf(1, 2, 1, 3, 2)
        val cols = heights.size
        val rows = heights.max()
        val cell = minOf(size.width / (cols * 1.3f), size.height / (rows * 1.3f))
        val gap = cell * 0.3f
        val totalW = cols * cell + (cols - 1) * gap
        val left = if (wide) 0f else size.width - totalW
        heights.forEachIndexed { c, h ->
            for (r in 0 until h) {
                val top = size.height - (r + 1) * cell - r * gap
                val strong = r == h - 1
                val color = if (strong) theme.deep else theme.fill
                drawRoundRect(
                    color.copy(alpha = if (dark) (if (strong) 0.55f else 0.22f) else (if (strong) 0.7f else 0.35f)),
                    Offset(left + c * (cell + gap), top),
                    Size(cell, cell),
                    CornerRadius(cell * 0.22f),
                )
            }
        }
    }
}

/** Light haptic detent each time the scrubbed point changes. */
@Composable
private fun Detents(index: Int?) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(index) { if (index != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
}

/** Press and drag across the plot to scrub; a tap without moving selects that point. */
@Composable
private fun Modifier.scrubPoints(points: List<TrendPoint>, plotRight: () -> Float, onIndex: (Int?) -> Unit, onTap: (Int) -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap)
    val right by rememberUpdatedState(plotRight)
    return pointerInput(points) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun idx(x: Float) = ((x / right()) * points.size).toInt().coerceIn(points.indices)
            val start = idx(down.position.x)
            onIndex(start)
            var moved = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.size > 1) break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                    if (!change.pressed) {
                        if (!moved) tap(start)
                        break
                    }
                    onIndex(idx(change.position.x))
                }
            } finally {
                onIndex(null)
            }
        }
    }
}

internal fun hDashPoints(x0: Float, x1: Float, y: Float, on: Float, off: Float): List<Offset> {
    val step = on + off
    if (x1 <= x0 || step <= 0f || on <= 0f) return emptyList()
    val count = ceil(((x1 - x0) / step).toDouble()).toInt()
    val points = ArrayList<Offset>(count * 2)
    var x = x0
    while (x < x1) {
        points.add(Offset(x, y))
        points.add(Offset(minOf(x + on, x1), y))
        x += step
    }
    return points
}

internal fun vDashPoints(x: Float, y0: Float, y1: Float, on: Float, off: Float): List<Offset> {
    val step = on + off
    if (y1 <= y0 || step <= 0f || on <= 0f) return emptyList()
    val count = ceil(((y1 - y0) / step).toDouble()).toInt()
    val points = ArrayList<Offset>(count * 2)
    var y = y0
    while (y < y1) {
        points.add(Offset(x, y))
        points.add(Offset(x, minOf(y + on, y1)))
        y += step
    }
    return points
}

private class ZoneBarItem(val index: Int, val path: Path, val active: Color, val dim: Color)

/**
 * X labels: weekday letters for a week, about five dates for a month, and month names at the first
 * point of each month for longer ranges (thinned so they never crowd).
 */
private fun measureXLabels(
    measurer: TextMeasurer,
    points: List<TrendPoint>,
    x: (Int) -> Float,
    top: Float,
    width: Float,
): List<Pair<TextLayoutResult, Offset>> {
    val n = points.size
    if (n == 0) return emptyList()
    val daily = points.all { it.days == 1 }
    val spanDays = points.sumOf { it.days }
    val style = axisText.copy(fontSize = 11.sp)
    val labels: List<Pair<Int, String>> = when {
        daily && n <= 10 -> points.indices.map { it to points[it].start.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.US) }
        spanDays <= 45 -> {
            val step = ceil(n / 5.0).toInt().coerceAtLeast(1)
            ((n - 1) downTo 0 step step).map { it to shortDay.format(points[it].start) }
        }
        else -> {
            val starts = points.indices.filter { i -> i == 0 || points[i].start.month != points[i - 1].start.month }
                .filter { i -> i > 0 || points.size < 3 || points[0].start.dayOfMonth <= 7 }
            val step = ceil(starts.size / 6.0).toInt().coerceAtLeast(1)
            starts.reversed().filterIndexed { k, _ -> k % step == 0 }.map { it to monthOnly.format(points[it].start) }
        }
    }
    return labels.map { (i, text) ->
        val label = measurer.measure(text, style)
        label to Offset((x(i) - label.size.width / 2).coerceIn(0f, (width - label.size.width).coerceAtLeast(0f)), top)
    }
}

/** Floating value pill at the top of the plot with a thin guide down to the point. */
private fun DrawScope.scrubLabel(measurer: TextMeasurer, value: String, date: String, valueColor: Color, cx: Float, guideTo: Float, plotRight: Float) {
    val v = measurer.measure(value, TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = valueColor))
    val d = measurer.measure(date, TextStyle(fontFamily = Body, fontSize = 11.sp, color = Palette.textSecondary))
    val padX = 10.dp.toPx()
    val gap = 6.dp.toPx()
    val h = maxOf(v.size.height, d.size.height) + 8.dp.toPx()
    val w = v.size.width + gap + d.size.width + padX * 2
    val left = (cx - w / 2).coerceIn(0f, (plotRight - w).coerceAtLeast(0f))
    drawLine(Palette.ink.copy(alpha = 0.22f), Offset(cx, h), Offset(cx, guideTo), 1.dp.toPx())
    drawRoundRect(Palette.surfaceHigh, Offset(left, 0f), Size(w, h), CornerRadius(h / 2))
    drawRoundRect(Palette.hairline, Offset(left, 0f), Size(w, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx()))
    drawText(v, topLeft = Offset(left + padX, (h - v.size.height) / 2))
    drawText(d, topLeft = Offset(left + padX + v.size.width + gap, (h - d.size.height) / 2))
}

/**
 * Zone-coloured bars. Each bar takes its zone's colour, rounded only at the data end and anchored
 * to the baseline. The zones also run down the right edge as a segmented strip with their
 * boundary values, so no legend row is needed. [target] shades each day's optimal range behind
 * its bar; [reference] draws one dashed line (e.g. sleep need) with its tick on the strip.
 */
@Composable
fun ZoneBarChart(
    points: List<TrendPoint>,
    max: Double,
    zones: List<ZoneBand>,
    color: (Double) -> Color,
    format: (Double) -> String,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    target: ClosedFloatingPointRange<Double>? = null,
    reference: Double? = null,
) {
    if (points.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    var scrub by remember(points) { mutableStateOf<Int?>(null) }
    Detents(scrub)
    val axisWidth = with(density) { 30.dp.toPx() }
    val top = maxOf(max, points.mapNotNull { it.value }.maxOrNull() ?: 0.0, reference ?: 0.0)
    val selectedIndex = points.indexOfFirst { selected >= it.start && selected < it.start.plusDays(it.days.toLong()) }.takeIf { it >= 0 }
    val boundaries = zones.flatMap { listOf(it.from, it.to) }.distinct().filter { it > 0 && it < top }
    val ticks = (boundaries + listOfNotNull(reference)).distinct().sorted()

    val currentScrub = rememberUpdatedState(scrub)
    Spacer(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .onSizeChanged { width = it.width.toFloat() }
            .scrubPoints(points, { (width - axisWidth).coerceAtLeast(1f) }, { scrub = it }) { onSelect(points[it].start) }
            .drawWithCache {
                val plotRight = size.width - axisWidth
                val labelBand = 20.dp.toPx()
                val pillBand = 28.dp.toPx()
                val bottom = size.height - labelBand
                val plotTop = pillBand
                if (plotRight <= 0f || bottom <= plotTop) return@drawWithCache onDrawBehind { }
                val slot = plotRight / points.size
                fun x(i: Int) = (i + 0.5f) * slot
                fun y(v: Double) = (bottom - (v / top).coerceIn(0.0, 1.0) * (bottom - plotTop)).toFloat()

                val stroke1 = 1.dp.toPx()
                val boundaryColor = Palette.ink.copy(alpha = 0.06f)
                val baselineColor = Palette.ink.copy(alpha = 0.10f)
                val refColor = Palette.ink.copy(alpha = 0.4f)
                val boundaryDashes = boundaries.map { b -> hDashPoints(0f, plotRight, y(b), 4f, 6f) }
                val stripX = plotRight + 8.dp.toPx()
                val stripW = 3.dp.toPx()
                val stripRadius = CornerRadius(stripW / 2)
                val gap = 1.5.dp.toPx()
                val zoneStrips = zones.mapNotNull { z ->
                    val t = y(minOf(z.to, top)) + gap
                    val b = y(z.from) - gap
                    if (b > t) Triple(z.color.copy(alpha = 0.9f), Offset(stripX, t), Size(stripW, b - t)) else null
                }
                val tickLabels = buildList {
                    var lastTop = Float.MAX_VALUE
                    val labelX = stripX + stripW + 4.dp.toPx()
                    ticks.forEach { b ->
                        val label = measurer.measure(format(b), axisText)
                        val ty = y(b) - label.size.height / 2
                        // Skip a label that would collide with the one below it.
                        if (ty + label.size.height > lastTop) return@forEach
                        lastTop = ty
                        add(label to Offset(labelX, ty))
                    }
                }
                val barWidth = (slot * if (points.size <= 10) 0.42f else 0.58f).coerceIn(1.5.dp.toPx(), if (points.size <= 10) 16.dp.toPx() else 9.dp.toPx())
                val barRadius = CornerRadius(minOf(barWidth / 2, 4.dp.toPx()))
                val minBarTop = bottom - 2.dp.toPx()
                val trackColor = Palette.track
                val targetColor = Palette.strain.copy(alpha = if (Palette.isDark) 0.12f else 0.08f)
                val targetBand = target?.let { t ->
                    Offset(0f, y(t.endInclusive)) to Size(plotRight, y(t.start) - y(t.endInclusive))
                }
                val bars = points.mapIndexedNotNull { i, p ->
                    val v = p.value ?: return@mapIndexedNotNull null
                    val c = color(v)
                    val barTop = y(v).coerceAtMost(minBarTop)
                    val path = Path().apply {
                        addRoundRect(RoundRect(x(i) - barWidth / 2, barTop, x(i) + barWidth / 2, bottom, topLeftCornerRadius = barRadius, topRightCornerRadius = barRadius))
                    }
                    ZoneBarItem(i, path, c, lerp(c, trackColor, 0.65f))
                }
                val refDash = reference?.let { ref -> hDashPoints(0f, plotRight, y(ref), 5f, 6f) }
                val dotColor = Palette.textPrimary
                val dotRadius = 2.dp.toPx()
                val selectedDot = selectedIndex?.let { i -> Offset(x(i), bottom + 4.dp.toPx()) }
                val xLabelLayouts = measureXLabels(measurer, points, ::x, bottom + 7.dp.toPx(), size.width)
                onDrawBehind {
                    val active = currentScrub.value
                    // Quiet zone boundaries across the plot, the baseline, then the zone strip on the right.
                    boundaryDashes.forEach { drawPoints(it, PointMode.Lines, boundaryColor, stroke1) }
                    drawLine(baselineColor, Offset(0f, bottom), Offset(plotRight, bottom), stroke1)
                    zoneStrips.forEach { (c, tl, sz) -> drawRoundRect(c, tl, sz, stripRadius) }
                    tickLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                    // The usual optimal range as one soft band behind the bars.
                    targetBand?.let { (tl, sz) -> drawRect(targetColor, tl, sz) }
                    bars.forEach { bar ->
                        drawPath(bar.path, if (active == null || active == bar.index) bar.active else bar.dim)
                    }
                    refDash?.let { drawPoints(it, PointMode.Lines, refColor, stroke1) }
                    // A small dot marks the day picked elsewhere in the app.
                    if (active == null && selectedDot != null) drawCircle(dotColor, dotRadius, selectedDot)
                    xLabelLayouts.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                    active?.let { i ->
                        val p = points[i]
                        p.value?.let { v -> scrubLabel(measurer, format(v), pointLabel(p), color(v), x(i), y(v), plotRight) }
                            ?: scrubLabel(measurer, "No data", pointLabel(p), Palette.textMuted, x(i), bottom, plotRight)
                    }
                }
            },
    )
}

/** Cached paths for evenly spaced samples. Each missing reading ends both the stroke and its fill. */
internal class TrendTrace(
    samples: List<Offset?>,
    color: Color,
    top: Float,
    bottom: Float,
    width: Float,
) {
    private val line = Path()
    private val area = Path()
    private val dots = mutableListOf<Offset>()
    private val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val shadow = color.copy(alpha = if (Palette.isDark) .14f else .09f)
    private val halo = Stroke(width * 2.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val thread = Stroke(width * .27f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private val glint = Color.White.copy(alpha = if (Palette.isDark) .31f else .34f)
    private val fullPlot = bottom - top > width * 22f && width > 0f
    // Fine diagonal screen only for full plots; tiny sparklines keep their silhouettes.
    private val hatchBrush: Brush? = if (fullPlot) {
        val left = samples.firstNotNullOfOrNull { it }?.x ?: 0f
        val right = samples.lastOrNull { it != null }?.x ?: left
        val slope = .64f
        val span = (bottom - top) * slope
        val pitch = maxOf(width * 2.45f, (right - (left - span)) / 200f)
        val invNormSq = 1f / (1f + slope * slope)
        val pPerp = pitch * sqrt(invNormSq)
        val threadW = width * .27f
        val peakAlpha = threadW.coerceIn(0f, 1f)
        val halfCore = ((threadW - 1f) / 2f).coerceAtLeast(0f) / pPerp
        val halfEdge = ((threadW + 1f) / 2f) / pPerp
        val t0 = (.5f - halfEdge).coerceIn(.001f, .499f)
        val t1 = (.5f - halfCore).coerceIn(t0, .5f)
        val t2 = (.5f + halfCore).coerceIn(.5f, .999f)
        val t3 = (.5f + halfEdge).coerceIn(t2, .999f)
        val vx = pitch * invNormSq
        val vy = slope * pitch * invNormSq
        val clearWhite = Color.White.copy(alpha = 0f).toArgb()
        val peakWhite = Color.White.copy(alpha = peakAlpha).toArgb()
        val stripeShader = android.graphics.LinearGradient(
            left - vx * .5f, top - vy * .5f,
            left + vx * .5f, top + vy * .5f,
            intArrayOf(clearWhite, clearWhite, peakWhite, peakWhite, clearWhite, clearWhite),
            floatArrayOf(0f, t0, t1, t2, t3, 1f),
            android.graphics.Shader.TileMode.REPEAT,
        )
        val weaveShader = android.graphics.LinearGradient(
            0f, top, 0f, bottom,
            color.copy(alpha = if (Palette.isDark) .23f else .20f).toArgb(),
            color.copy(alpha = 0f).toArgb(),
            android.graphics.Shader.TileMode.CLAMP,
        )
        ShaderBrush(android.graphics.ComposeShader(weaveShader, stripeShader, android.graphics.PorterDuff.Mode.DST_IN))
    } else null
    private val ink = Brush.verticalGradient(
        listOf(lerp(color, Color.White, if (Palette.isDark) .16f else .04f), color,
            lerp(color, Palette.ink, .09f)),
        startY = top, endY = bottom,
    )
    private val shade = Brush.verticalGradient(
        0f to color.copy(alpha = if (Palette.isDark) .25f else .19f),
        .45f to color.copy(alpha = if (Palette.isDark) .12f else .09f),
        1f to color.copy(alpha = 0f),
        startY = top, endY = bottom,
    )

    init {
        // Harmonic tangents keep each segment between its two observed values, even at a sharp turn.
        fun tangent(i: Int): Float {
            val y = samples[i]!!.y
            val before = samples.getOrNull(i - 1)?.let { y - it.y }
            val after = samples.getOrNull(i + 1)?.let { it.y - y }
            if (before == null || after == null) return before ?: after ?: 0f
            return if (before * after <= 0f) 0f else 2f * before * after / (before + after)
        }

        var first = 0
        samples.forEachIndexed { i, point ->
            if (point == null) return@forEachIndexed
            val prev = samples.getOrNull(i - 1)
            if (prev == null) {
                first = i
                line.moveTo(point.x, point.y)
                area.moveTo(point.x, point.y)
            } else {
                val step = (point.x - prev.x) / 3f
                val startY = prev.y + tangent(i - 1) / 3f
                val endY = point.y - tangent(i) / 3f
                line.cubicTo(prev.x + step, startY, point.x - step, endY, point.x, point.y)
                area.cubicTo(prev.x + step, startY, point.x - step, endY, point.x, point.y)
            }
            if (samples.getOrNull(i + 1) == null) {
                if (i == first) dots.add(point)
                else {
                    area.lineTo(point.x, bottom)
                    area.lineTo(samples[first]!!.x, bottom)
                    area.close()
                }
            }
        }
    }

    fun draw(scope: DrawScope) = with(scope) {
        drawPath(area, shade)
        if (hatchBrush != null && !area.isEmpty) {
            drawPath(area, hatchBrush)
            drawPath(line, shadow, style = halo)
        }
        drawPath(line, ink, style = stroke)
        if (fullPlot) translate(top = -stroke.width * .23f) {
            drawPath(line, glint, style = thread)
        }
        dots.forEach { drawCircle(ink, stroke.width, it) }
    }
}

/** Small shared chart for metric cards, profile readings and workout history. */
@Composable
internal fun TrendSparkline(
    values: List<Double?>,
    color: Color,
    modifier: Modifier,
    baseline: Double? = null,
    reveal: () -> Float = { 1f },
) {
    Spacer(modifier.drawWithCache {
        val valid = values.filterNotNull().filter(Double::isFinite)
        if (valid.isEmpty() || size.minDimension <= 0f) return@drawWithCache onDrawBehind { }
        val reference = baseline?.takeIf(Double::isFinite)
        val low = minOf(valid.min(), reference ?: valid.min())
        val high = maxOf(valid.max(), reference ?: valid.max())
        val pad = minOf(5.dp.toPx(), size.minDimension / 2f)
        fun y(v: Double) = if (high == low) size.height * .5f
            else pad + ((high - v) / (high - low)).toFloat() * (size.height - pad * 2)
        val samples = values.mapIndexed { i, value ->
            val fraction = if (values.size == 1) .5f else i.toFloat() / values.lastIndex
            value?.takeIf(Double::isFinite)?.let { Offset(pad + fraction * (size.width - pad * 2), y(it)) }
        }
        val trace = TrendTrace(samples, color, pad, size.height, 1.8.dp.toPx())
        val end = samples.last { it != null }!!
        val dashPoints = reference?.let { hDashPoints(0f, size.width, y(it), 2.dp.toPx(), 3.dp.toPx()) }
        val dashColor = Palette.textMuted.copy(alpha = .5f)
        val dashWidth = 1.dp.toPx()
        val surfaceColor = Palette.surface
        onDrawBehind {
            if (dashPoints != null) drawPoints(dashPoints, PointMode.Lines, dashColor, dashWidth)
            clipRect(right = size.width * reveal()) {
                trace.draw(this)
                drawCircle(surfaceColor, pad * .85f, end)
                drawCircle(color, pad * .56f, end)
            }
        }
    })
}

/** Smooth daily line (resting HR, HRV) in the same system: thin stroke, faint fill, scrub pill. */
@Composable
fun SmoothTrendChart(
    points: List<TrendPoint>,
    color: Color,
    format: (Double) -> String,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val values = remember(points) { points.map { it.value?.takeIf(Double::isFinite) } }
    val present = remember(values) { values.filterNotNull() }
    val min = present.minOrNull() ?: return
    val max = present.max()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    var scrub by remember(points) { mutableStateOf<Int?>(null) }
    Detents(scrub)
    val axisWidth = with(density) { 30.dp.toPx() }
    val spread = (max - min).coerceAtLeast(2.0)
    val lo = min - spread * 0.3
    val hi = max + spread * 0.3
    val selectedIndex = points.indexOfFirst { selected >= it.start && selected < it.start.plusDays(it.days.toLong()) }.takeIf { it >= 0 }
    val restingIndex = selectedIndex ?: values.indexOfLast { it != null }

    val currentScrub = rememberUpdatedState(scrub)
    Spacer(
        modifier
            .fillMaxWidth()
            .height(160.dp)
            .onSizeChanged { width = it.width.toFloat() }
            .scrubPoints(points, { (width - axisWidth).coerceAtLeast(1f) }, { scrub = it }) { onSelect(points[it].start) }
            .drawWithCache {
                val plotRight = size.width - axisWidth
                val bottom = size.height - 20.dp.toPx()
                val plotTop = 28.dp.toPx()
                if (plotRight <= 0f || bottom <= plotTop) return@drawWithCache onDrawBehind { }
                val slot = plotRight / points.size
                fun x(i: Int) = (i + .5f) * slot
                fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - plotTop)).toFloat()
                val samples = values.mapIndexed { i, v -> v?.let { Offset(x(i), y(it)) } }
                val trace = TrendTrace(samples, color, plotTop, bottom, 2.25.dp.toPx())
                val dashOn = 2.dp.toPx()
                val dashOff = 3.dp.toPx()
                val stroke1 = 1.dp.toPx()
                val tickColor = Palette.ink.copy(alpha = .09f)
                val baseColor = Palette.ink.copy(alpha = .10f)
                val haloColor = color.copy(alpha = .16f)
                val surfaceColor = Palette.surface
                val labelOffsetX = plotRight + 8.dp.toPx()
                val ticks = listOf(min, max).distinct().map { v ->
                    val row = y(v)
                    val label = measurer.measure(format(v), axisText)
                    Triple(hDashPoints(0f, plotRight, row, dashOn, dashOff), label, Offset(labelOffsetX, row - label.size.height / 2))
                }
                val xLabelLayouts = measureXLabels(measurer, points, ::x, bottom + 7.dp.toPx(), size.width)
                val rHalo = 8.dp.toPx()
                val rRing = 5.5.dp.toPx()
                val rCore = 3.7.dp.toPx()
                onDrawBehind {
                    val active = currentScrub.value
                    ticks.forEach { (pts, label, tl) ->
                        drawPoints(pts, PointMode.Lines, tickColor, stroke1)
                        drawText(label, topLeft = tl)
                    }
                    trace.draw(this)
                    drawLine(baseColor, Offset(0f, bottom), Offset(plotRight, bottom), stroke1)
                    xLabelLayouts.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                    active?.let { i ->
                        val value = values[i]
                        scrubLabel(measurer, value?.let(format) ?: "No data", pointLabel(points[i]),
                            if (value == null) Palette.textMuted else color, x(i), samples[i]?.y ?: bottom, plotRight)
                    }
                    samples[active ?: restingIndex]?.let { center ->
                        drawCircle(haloColor, rHalo, center)
                        drawCircle(surfaceColor, rRing, center)
                        drawCircle(color, rCore, center)
                    }
                }
            },
    )
}

/** Formats a change for the chip: "+4", "-0.3", with the given suffix. */
fun signed(v: Double, decimals: Int = 0, suffix: String = ""): String {
    val r = if (decimals == 0) v.roundToInt().toString() else String.format(Locale.US, "%.${decimals}f", v)
    return (if (v > 0) "+" else "") + r + suffix
}
