package dev.watchtracker.ui.components

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.MainViewModel
import dev.watchtracker.domain.CaloriesDisplay
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * One metric the history chart can show. [colors] run from the low end of the scale to the high
 * end and colour the line by value. [fixed] pins the y axis (0 to 100 %, 0 to 21 strain).
 */
data class MetricSpec(
    val label: String,
    val unit: String,
    val pick: (DayMetrics) -> Double?,
    val colors: List<Color>,
    val format: (Double) -> String = { it.roundToInt().toString() },
    val fixed: ClosedFloatingPointRange<Double>? = null,
    /** Fixed zones (low, normal, high) instead of the personal typical range, e.g. recovery 34 to 67. */
    val zones: ClosedFloatingPointRange<Double>? = null,
    val higherIsBetter: Boolean = true,
    /** Minute-valued durations and clock times need the same units on every chart label. */
    val minuteTicks: Boolean = false,
)

internal fun MetricSpec.axisLabel(value: Double, grouped: Boolean = true): String {
    if (minuteTicks || value != value.roundToInt().toDouble()) return format(value)
    return if (grouped) "%,d".format(Locale.US, value.roundToInt()) else value.roundToInt().toString()
}

object MetricSpecs {
    private val warm = listOf(Color(0xFFFFD54A), Color(0xFFFF9F0A), Color(0xFFFF3B30))
    private val cool = listOf(Color(0xFF7C8CFF), Color(0xFF5BB8FF), Color(0xFF2DD4BF))
    private val recoveryColors = listOf(Color(0xFFFF5A4F), Color(0xFFFFC53D), Color(0xFF33D17A))

    val recovery = MetricSpec("Recovery", "%", { it.recovery?.toDouble() }, recoveryColors, fixed = 0.0..100.0, zones = 34.0..67.0)
    val strain = MetricSpec("Strain", "", { it.strain }, warm, { String.format(Locale.US, "%.1f", it) }, fixed = 0.0..21.0, zones = 10.0..14.0)
    val hrv = MetricSpec("HRV", "ms", { it.hrv }, recoveryColors)
    val restingHr = MetricSpec("Resting HR", "bpm", { it.restingHr?.toDouble() }, recoveryColors.reversed(), higherIsBetter = false)
    val breathing = MetricSpec("Breathing", "/min", { it.respiratoryRate }, cool, { String.format(Locale.US, "%.1f", it) }, higherIsBetter = false)
    val sleepScore = MetricSpec("Sleep score", "%", { d -> d.sleep?.performance?.toDouble() }, listOf(Color(0xFFB39CFF), Color(0xFF7C8CFF), Color(0xFF5B6CFF)), fixed = 0.0..100.0, zones = 70.0..85.0)
    val sleepHours = MetricSpec("Sleep", "h", { d -> d.sleep?.asleep?.toMinutes()?.div(60.0) }, listOf(Color(0xFFB39CFF), Color(0xFF7C8CFF), Color(0xFF5B6CFF)), { String.format(Locale.US, "%.1f", it) })
    val steps = MetricSpec("Steps", "", { it.steps?.toDouble() }, cool, { if (it >= 1000) String.format(Locale.US, "%.1fk", it / 1000) else it.roundToInt().toString() })
    val activeKcal = MetricSpec("Active energy", "kcal", { day ->
        day.activeKcal?.takeIf { it.isFinite() && it >= 0 }
    }, warm)
    private val totalKcal = MetricSpec("Total energy", "kcal", { day ->
        day.totalKcal?.takeIf { it.isFinite() && it > 0 }
    }, warm)

    /** Resolve one measure for the entire chart, including comparison days without readings. */
    fun dailyEnergy(display: CaloriesDisplay, preferTotal: Boolean = false): MetricSpec = when (display) {
        CaloriesDisplay.AUTOMATIC -> if (preferTotal) totalKcal else activeKcal
        CaloriesDisplay.ACTIVE -> activeKcal
        CaloriesDisplay.TOTAL -> totalKcal
    }

    val avgHr = MetricSpec("Daytime HR", "bpm", { it.avgHr?.toDouble() }, warm, higherIsBetter = false)
}

/** Local chart colors let a night sheet stay dark without changing the app palette. */
internal data class HistoryColors(
    val surface: Color = Palette.surface,
    val surfaceHigh: Color = Palette.surfaceHigh,
    val background: Color = Palette.background,
    val track: Color = Palette.track,
    val textPrimary: Color = Palette.textPrimary,
    val textSecondary: Color = Palette.textSecondary,
    val textMuted: Color = Palette.textMuted,
    val ink: Color = Palette.ink,
)
internal val LocalHistoryTitle = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableState<String?>?> { null }
internal val LocalHistoryColors = androidx.compose.runtime.staticCompositionLocalOf<HistoryColors?> { null }

/** Lets screens deep in a list ask for older history without threading a callback through. */
val LocalEnsureDays = androidx.compose.runtime.staticCompositionLocalOf<(Int) -> Unit> { {} }

private data class Point(val date: LocalDate, val value: Double)
private class GridCellDraw(val col: Int, val origin: Offset, val level: Int, val date: LocalDate)
private class HistoryMarkDraw(
    val y: Float,
    val target: Boolean,
    val dash: List<Offset>?,
    val label: TextLayoutResult?,
    val labelPos: Offset,
)

internal fun historyDaysNeeded(first: LocalDate, today: LocalDate): Int =
    (ChronoUnit.DAYS.between(first, today) + 1).coerceIn(1, MainViewModel.MAX_DAYS.toLong()).toInt()

internal fun historyBounds(min: Double, max: Double): Pair<Double, Double> {
    val pad = (max - min).coerceAtLeast(1.0) * .18
    // Overnight temperature deltas can be entirely below zero.
    return (if (min < 0.0) floor(min - pad) else floor(min - pad).coerceAtLeast(0.0)) to ceil(max + pad)
}

/**
 * History: big value and date with its range status, metric tabs, a line coloured
 * by value over the personal typical range band, a dotted average with a pill, a 1M to 1Y
 * picker with paging arrows, and a low / normal / high breakdown.
 */
@Composable
fun MetricHistory(
    allSpecs: List<MetricSpec>,
    days: List<DayMetrics>,
    selected: LocalDate,
    modifier: Modifier = Modifier,
    onEnsureDays: (Int) -> Unit = LocalEnsureDays.current,
    /** False inside a sheet: no card of its own. */
    card: Boolean = true,
) {
    val colors = LocalHistoryColors.current ?: HistoryColors()
    // A direct metric destination must keep its own empty state and older-history controls.
    val specs = remember(allSpecs, days, selected) {
        if (allSpecs.size == 1) allSpecs else allSpecs.filterIndexed { index, s ->
            index == 0 || days.any { it.date <= selected && s.pick(it)?.isFinite() == true }
        }
    }
    if (specs.isEmpty()) return
    var metric by rememberSaveable(allSpecs.first().label) { mutableStateOf(specs.first().label) }
    var period by rememberHistoryPeriod(selected)
    val spec = specs.firstOrNull { it.label == metric } ?: specs.first()
    val sheetTitle = if (card) null else LocalHistoryTitle.current
    if (sheetTitle != null) androidx.compose.runtime.SideEffect { sheetTitle.value = spec.label }
    val span = period.span
    val end = period.end
    val start = period.start
    val today = LocalDate.now()
    val earliest = today.minusDays(MainViewModel.MAX_DAYS - 1L)
    LaunchedEffect(start, today) { onEnsureDays(historyDaysNeeded(start, today)) }
    val inRange = remember(days, start, end) { days.filter { it.date in start..end } }
    val raw = remember(inRange, spec) {
        inRange.mapNotNull { d -> spec.pick(d)?.takeIf(Double::isFinite)?.let { Point(d.date, it) } }.sortedBy { it.date }
    }
    // Long spans read better as weekly averages.
    val weekly = span.days > 90
    val points = remember(raw, weekly, start) {
        if (!weekly) raw else raw.groupBy { ChronoUnit.WEEKS.between(start, it.date) }.map { (_, list) -> Point(list.last().date, list.map { it.value }.average()) }
    }
    val values = points.map { it.value }
    val avg = values.takeIf { it.isNotEmpty() }?.average()
    val sd = if (values.size > 2) sqrt(values.sumOf { (it - avg!!) * (it - avg) } / (values.size - 1)) else null
    val normal = spec.zones ?: if (avg != null && sd != null) (avg - sd)..(avg + sd) else null
    var scrub by remember(points, start, end, spec) { mutableStateOf<Int?>(null) }
    val shown = scrub?.let { points.getOrNull(it) } ?: points.lastOrNull()
    val dateFormat = remember { DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US) }

    val shape = RoundedCornerShape(24.dp)
    Column(
        if (card) modifier.fillMaxWidth().clip(shape).background(colors.surface).grain(0.04f).hairline(shape).padding(16.dp)
        else if (sheetTitle != null) modifier.fillMaxWidth().background(colors.surface)
        else modifier.fillMaxWidth().padding(horizontal = 4.dp),
    ) {
        Column(if (sheetTitle != null) Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .padding(top = 10.dp, bottom = 18.dp) else Modifier.fillMaxWidth()) {
            // Header: value and date on the left, range status on the right.
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        val value = shown?.let { spec.format(it.value) } ?: "—"
                        Text(value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium,
                            fontSize = if (spec.minuteTicks && value.length >= 7) 32.sp else 40.sp,
                            letterSpacing = (-1).sp), color = colors.textPrimary)
                        if (shown != null && spec.unit.isNotEmpty()) Text(" ${spec.unit}", Modifier.padding(bottom = 7.dp), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    val caption = when {
                        shown == null -> "${dateFormat.format(start)} – ${dateFormat.format(end)}"
                        span.days > 90 && raw.size > 1 -> "Weekly avg · ${dateFormat.format(shown.date)}"
                        else -> dateFormat.format(shown.date)
                    }
                    Text(caption, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
                if (shown != null && normal != null) {
                    // Same words and colours as the breakdown below.
                    val names = bandNames(spec)
                    val k = when { shown.value < normal.start -> 0; shown.value > normal.endInclusive -> 2; else -> 1 }
                    val fmtEdge = { v: Double -> spec.axisLabel(v, grouped = false) }
                    Column(if (spec.minuteTicks) Modifier.weight(1f) else Modifier, horizontalAlignment = Alignment.End) {
                        val status = if (spec.minuteTicks && k != 1) "${names[k]} typical" else names[k]
                        Text(status, style = MaterialTheme.typography.titleMedium, color = bandColor(spec, shown.value, normal))
                        Text(
                            if (spec.minuteTicks) "${fmtEdge(normal.start)} – ${fmtEdge(normal.endInclusive)}"
                            else (when {
                                spec == MetricSpecs.sleepScore || spec == MetricSpecs.recovery -> "Middle band "
                                spec.zones != null -> "Target "
                                else -> "Typical "
                            }) + "${fmtEdge(normal.start)} to ${fmtEdge(normal.endInclusive)}",
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.End,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            if (specs.size > 1) {
                Spacer(Modifier.height(14.dp))
                LazyRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(specs.size) { i ->
                        val on = specs[i].label == spec.label
                        FilterChip(on, { metric = specs[i].label }, { Text(specs[i].label) })
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            if (points.isEmpty()) {
                Text(
                    "No ${spec.label.lowercase()} in this range",
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surfaceHigh.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary,
                )
            } else {
                HistoryChart(colors, points, spec, avg!!, normal, start, end, weekly, scrub) { scrub = it }
            }
            Spacer(Modifier.height(12.dp))
            val first = minOf(earliest, selected, days.minOfOrNull { it.date } ?: selected)
            HistoryPeriodControls(period, first, selected, colors) { period = it }
        }
        if (raw.isNotEmpty()) {
            Column(if (sheetTitle != null) Modifier.fillMaxWidth().background(colors.background)
                .padding(horizontal = 16.dp, vertical = 24.dp) else Modifier.padding(top = 24.dp)) {
                ActivityGrid(colors, spec, inRange, end, normal)
                if (spec == MetricSpecs.strain || spec.label == "Strain score") {
                    dev.watchtracker.ui.screens.StrainHistory(days, end)
                }
            }
        }
    }
}

/** Names for the three bands: a target zone reads Low / Optimal / High, a personal range Below / Typical / Above. */
private fun bandNames(spec: MetricSpec) = when {
    spec == MetricSpecs.sleepScore || spec == MetricSpecs.recovery -> listOf("Low", "Moderate", "High")
    spec.zones != null -> listOf("Low", "Optimal", "High")
    else -> listOf("Below", "Typical", "Above")
}

/** Colour of a value's band: the scale's light end, its middle, or its deep end. */
private fun bandColor(spec: MetricSpec, v: Double, normal: ClosedFloatingPointRange<Double>?): Color = when {
    normal == null -> spec.colors[spec.colors.size / 2]
    v < normal.start -> spec.colors.first()
    v > normal.endInclusive -> spec.colors.last()
    else -> spec.colors[spec.colors.size / 2]
}

/**
 * The breakdown as a contribution graph: weeks as columns, weekdays as rows, one rounded square
 * per day shaded in five steps of the metric's colour. Month labels on top, Mon / Wed / Fri down
 * the side, a "Less to More" key, and a tooltip for the day under your finger. Days without data
 * stay as faint outlines so they read differently from a real zero.
 */
@Composable
private fun ActivityGrid(colors: HistoryColors, spec: MetricSpec, days: List<DayMetrics>, end: LocalDate, normal: ClosedFloatingPointRange<Double>?) {
    val accent = spec.colors[spec.colors.size / 2]
    val byDate = remember(days, spec) { days.mapNotNull { d -> spec.pick(d)?.takeIf(Double::isFinite)?.let { d.date to it } }.toMap() }
    val zone = spec.zones
    val known = byDate.values.sorted()
    // Level 0 is a real zero or bottom-of-scale day; 1 to 4 climb toward (and past) the target.
    fun level(v: Double): Int = when {
        zone != null -> when { v <= 0.05 -> 0; v < zone.start * 0.5 -> 1; v < zone.start -> 2; v <= zone.endInclusive -> 3; else -> 4 }
        known.size < 4 -> if (v > 0) 3 else 0
        else -> {
            val q = { f: Double -> known[((known.size - 1) * f).roundToInt()] }
            when { v <= q(0.0) -> 0; v < q(0.25) -> 1; v < q(0.5) -> 2; v < q(0.75) -> 3; else -> 4 }
        }
    }
    val opacity = floatArrayOf(0f, 0.28f, 0.5f, 0.75f, 1f)
    val track = colors.track
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 10.sp, color = colors.textMuted)
    val tipStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = colors.background)
    val tipBg = colors.textPrimary
    val reveal = remember(byDate) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(byDate) { reveal.animateTo(1f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    var touched by remember(byDate, end) { mutableStateOf<LocalDate?>(null) }

    Row(verticalAlignment = Alignment.Bottom) {
        Text("${spec.label} breakdown", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
    }
    Spacer(Modifier.height(10.dp))
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sideDp = 26.dp
        val gapDp = 3.dp
        val cellTarget = 13.dp
        val weeks = ((maxWidth - sideDp + gapDp) / (cellTarget + gapDp)).toInt().coerceIn(8, 53)
        val cellDp = (maxWidth - sideDp - gapDp * (weeks - 1)) / weeks
        // The grid ends on the week of [end]; weeks start on Sunday like GitHub's.
        val lastSunday = end.minusDays((end.dayOfWeek.value % 7).toLong())
        val firstSunday = lastSunday.minusWeeks((weeks - 1).toLong())
        val topDp = 16.dp
        val tipDateFormat = remember { DateTimeFormatter.ofPattern("MMM d", Locale.US) }
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(topDp + cellDp * 7 + gapDp * 6 + 6.dp)
                .pointerInput(firstSunday, weeks) {
                    val side = sideDp.toPx(); val gap = gapDp.toPx(); val cell = cellDp.toPx(); val top = topDp.toPx()
                    fun at(o: Offset): LocalDate? {
                        val w = ((o.x - side) / (cell + gap)).toInt()
                        val d = ((o.y - top) / (cell + gap)).toInt()
                        if (o.x < side || o.y < top || w !in 0 until weeks || d !in 0..6) return null
                        return firstSunday.plusDays((w * 7 + d).toLong()).takeIf { !it.isAfter(end) }
                    }
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            val p = e.changes.firstOrNull() ?: continue
                            if (!p.pressed) { touched = null; continue }
                            val d = at(p.position)
                            if (d != null && d != touched) { touched = d; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        }
                    }
                }
                .drawWithCache {
                    val side = sideDp.toPx(); val gap = gapDp.toPx(); val cell = cellDp.toPx(); val top = topDp.toPx()
                    val step = cell + gap
                    val cellSize = Size(cell, cell)
                    val radius = CornerRadius(cell * 0.26f)
                    val outlineStroke = Stroke(1.dp.toPx())
                    val touchStroke = Stroke(1.5.dp.toPx())
                    val weekdayLabels = listOf(1 to "Mon", 3 to "Wed", 5 to "Fri").map { (row, name) ->
                        val t = measurer.measure(name, label)
                        t to Offset(0f, top + row * step + (cell - t.size.height) / 2)
                    }
                    val monthGap = 4.dp.toPx()
                    val gridWidth = size.width
                    val monthLabels = buildList {
                        var lastMonth = -1
                        var lastLabelEnd = -1f
                        for (w in 0 until weeks) {
                            val m = firstSunday.plusWeeks(w.toLong()).plusDays(6).monthValue
                            if (m != lastMonth) {
                                val x = side + w * step
                                val t = measurer.measure(java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT, Locale.US), label)
                                if (x > lastLabelEnd + monthGap && x + t.size.width <= gridWidth) {
                                    add(t to Offset(x, 0f))
                                    lastLabelEnd = x + t.size.width
                                }
                                lastMonth = m
                            }
                        }
                    }
                    val cells = ArrayList<GridCellDraw>(weeks * 7)
                    for (w in 0 until weeks) {
                        val x = side + w * step
                        for (d in 0..6) {
                            val date = firstSunday.plusDays((w * 7 + d).toLong())
                            if (date.isAfter(end)) continue
                            val v = byDate[date]
                            cells.add(GridCellDraw(w, Offset(x, top + d * step), if (v == null) -1 else level(v), date))
                        }
                    }
                    val tipPadX = 8.dp.toPx()
                    val tipPadY = 4.dp.toPx()
                    val tipOffsetY = 6.dp.toPx()
                    val tipRadius = CornerRadius(8.dp.toPx())
                    onDrawBehind {
                        val progress = reveal.value
                        val activeTouch = touched
                        weekdayLabels.forEach { (t, tl) -> drawText(t, topLeft = tl) }
                        monthLabels.forEach { (t, tl) -> drawText(t, topLeft = tl) }
                        // Cells, fading in column by column.
                        cells.forEach { item ->
                            val t = ((progress * (weeks + 6)) - item.col).coerceIn(0f, 1f)
                            if (item.level < 0) {
                                drawRoundRect(track.copy(alpha = 0.6f * t), item.origin, cellSize, radius, style = outlineStroke)
                            } else {
                                drawRoundRect(track.copy(alpha = t), item.origin, cellSize, radius)
                                if (item.level > 0) drawRoundRect(accent.copy(alpha = opacity[item.level] * t), item.origin, cellSize, radius)
                            }
                            if (item.date == activeTouch) drawRoundRect(colors.textPrimary, item.origin, cellSize, radius, style = touchStroke)
                        }
                        // Tooltip above the touched day.
                        activeTouch?.let { date ->
                            val w = (ChronoUnit.DAYS.between(firstSunday, date) / 7).toInt()
                            val d = (ChronoUnit.DAYS.between(firstSunday, date) % 7).toInt()
                            val v = byDate[date]
                            val text = (if (v == null) "No data" else spec.format(v) + (if (spec.unit.isNotEmpty()) " ${spec.unit}" else "")) + " on " + tipDateFormat.format(date)
                            val tl = measurer.measure(text, tipStyle)
                            val pw = tl.size.width + tipPadX * 2; val ph = tl.size.height + tipPadY * 2
                            val cx = side + w * step + cell / 2
                            val cy = top + d * step - tipOffsetY
                            val left = (cx - pw / 2).coerceIn(0f, (size.width - pw).coerceAtLeast(0f))
                            val tp = (cy - ph).coerceAtLeast(0f)
                            drawRoundRect(tipBg, Offset(left, tp), Size(pw, ph), tipRadius)
                            drawText(tl, topLeft = Offset(left + tipPadX, tp + tipPadY))
                        }
                    }
                },
        )
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val score = spec == MetricSpecs.sleepScore || spec == MetricSpecs.recovery
        val inTarget = byDate.values.count { v -> normal != null && (if (score) v > normal.endInclusive else v in normal) }
        if (normal == null) Text(
            if (byDate.size == 1) "1 day recorded" else "${byDate.size} days recorded",
            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.textSecondary,
        ) else Text(
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.textPrimary)); append("$inTarget"); pop()
                append(when {
                    score -> if (inTarget == 1) " high score" else " high scores"
                    zone != null -> if (inTarget == 1) " day in target" else " days in target"
                    else -> if (inTarget == 1) " typical day" else " typical days"
                })
                pushStyle(androidx.compose.ui.text.SpanStyle(color = colors.textMuted)); append("  of ${byDate.size}"); pop()
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = colors.textSecondary,
        )
        Text("Less", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Spacer(Modifier.width(5.dp))
        (0..4).forEach { lv ->
            Box(Modifier.padding(horizontal = 1.5.dp).size(11.dp).clip(RoundedCornerShape(3.dp)).background(track)) {
                if (lv > 0) Box(Modifier.matchParentSize().background(accent.copy(alpha = opacity[lv])))
            }
        }
        Spacer(Modifier.width(5.dp))
        Text("More", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
    }
}

@Composable
internal fun RoundIcon(colors: HistoryColors, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val button = @Composable { GlassIconButton(onClick, enabled = enabled, size = 40.dp) { Icon(icon, label, Modifier.size(20.dp)) } }
    // Sleep history keeps its own dark palette in a light theme.
    if (colors.textPrimary == Color.White && !Palette.isDark) DarkGlass(colors.surface, button) else button()
}

@Composable
private fun HistoryChart(
    colors: HistoryColors,
    points: List<Point>,
    spec: MetricSpec,
    avg: Double,
    normal: ClosedFloatingPointRange<Double>?,
    start: LocalDate,
    end: LocalDate,
    weekly: Boolean,
    scrub: Int?,
    onScrub: (Int?) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val values = points.map { it.value }
    val (lo, hi) = spec.fixed?.let { f ->
        // A fixed scale is a cap, not a size: fit the data and the zone, with headroom.
        val top = maxOf(values.max(), spec.zones?.endInclusive ?: 0.0) * 1.15
        f.start to ceil(top.coerceAtMost(f.endInclusive)).coerceAtLeast(f.start + 1)
    } ?: run {
        historyBounds(values.min(), values.max())
    }
    val axis = TextStyle(color = colors.textSecondary, fontSize = 11.sp)
    val zone = spec.zones
    val marks = remember(lo, hi, zone, spec.minuteTicks) {
        if (zone != null) listOf(lo, zone.start, zone.endInclusive, hi).filter { it in lo..hi }.distinct()
        else {
            val step = niceStep((hi - lo) / 4).let { if (spec.minuteTicks) ceil(it) else it }
            generateSequence(ceil(lo / step) * step) { it + step }.takeWhile { it <= hi + 1e-9 }.take(8).toList()
        }
    }
    val labels = marks.associateWith { measurer.measure(spec.axisLabel(it), axis) }
    val gutter = (labels.values.maxOfOrNull { it.size.width } ?: 0) + with(LocalDensity.current) { 8.dp.toPx() }
    val mid = spec.colors[spec.colors.size / 2]
    val total = ChronoUnit.DAYS.between(start, end).coerceAtLeast(1).toFloat()
    val positions = remember(points, start, end) { points.map { ChronoUnit.DAYS.between(start, it.date) / total } }
    // Gaps belong only to the trace. Keep tap targets and summaries indexed by real readings.
    val breaks = remember(points, start, weekly) {
        val unit = if (weekly) ChronoUnit.WEEKS else ChronoUnit.DAYS
        val buckets = points.map { unit.between(start, it.date) }
        BooleanArray(points.size) { i -> i > 0 && buckets[i] - buckets[i - 1] > 1L }
    }
    val dates = remember(start, end) { List(5) { start.plusDays((total * it / 4).roundToInt().toLong()) } }
    val inset = with(LocalDensity.current) { 8.dp.toPx() }
    fun nearest(x: Float, width: Int): Int {
        val fraction = (x - inset) / (width - gutter - 2 * inset).coerceAtLeast(1f)
        return positions.indices.minBy { abs(positions[it] - fraction) }
    }
    val reveal = remember(points, spec) { androidx.compose.animation.core.Animatable(if (points.size == 1) 1f else 0f) }
    LaunchedEffect(reveal) {
        if (points.size > 1) reveal.animateTo(1f, tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val currentScrub by androidx.compose.runtime.rememberUpdatedState(onScrub)
    val currentScrubIndex = androidx.compose.runtime.rememberUpdatedState(scrub)
    val chartLabel = if (points.size == 1) "One ${spec.label.lowercase()} reading"
        else "${spec.label} · ${points.size} readings, ${spec.format(values.min())} to ${spec.format(values.max())}"
    Spacer(
        Modifier.fillMaxWidth().height(250.dp)
            .semantics { contentDescription = chartLabel }
            .pointerInput(positions, gutter, spec) {
                var last = -1
                detectHorizontalDragGestures(
                    onDragStart = { last = nearest(it.x, size.width); currentScrub(last) },
                    onDragEnd = { currentScrub(null) },
                    onDragCancel = { currentScrub(null) },
                    onHorizontalDrag = { change, _ ->
                        val i = nearest(change.position.x, size.width)
                        if (i != last) {
                            last = i
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentScrub(i)
                        }
                    },
                )
            }
            .pointerInput(positions, gutter, spec) {
                detectTapGestures(onTap = { currentScrub(nearest(it.x, size.width)) })
            }
            .drawWithCache {
                val plotR = size.width - gutter
                val axisHeight = measurer.measure("00", axis).size.height
                val top = maxOf(12.dp.toPx(), axisHeight / 2f)
                val bottom = size.height - axisHeight - 10.dp.toPx()
                if (plotR <= 2 * inset || bottom <= top) return@drawWithCache onDrawBehind {}
                fun x(fraction: Float) = inset + fraction * (plotR - 2 * inset)
                fun y(value: Double) = bottom - ((value - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) * (bottom - top)
                val coords = points.mapIndexed { i, point -> Offset(x(positions[i]), y(point.value)) }
                val trace = if (points.size > 1) {
                    val samples = buildList<Offset?> {
                        coords.forEachIndexed { i, point ->
                            if (breaks[i]) add(null)
                            add(point)
                        }
                    }
                    TrendTrace(samples, mid, top, bottom, 2.4.dp.toPx())
                } else null
                val stroke = .8.dp.toPx()
                val stroke1 = 1.dp.toPx()
                val targetStroke = 1.2.dp.toPx()
                val grid = colors.ink.copy(alpha = .075f)
                val vGridColor = grid.copy(alpha = .04f)
                val targetColor = mid.copy(.55f)
                val avgColor = colors.ink.copy(.32f)
                val scrubColor = colors.ink.copy(.45f)
                val haloColor = mid.copy(.18f)
                val pillColor = androidx.compose.ui.graphics.lerp(mid, Color.Black, .32f)
                val dashOn = 1.dp.toPx()
                val dashOff = 4.dp.toPx()
                val chartWidth = size.width
                val yMarks = buildList {
                    var lastY = Float.MAX_VALUE
                    var lastLabel: String? = null
                    labels.forEach { (value, label) ->
                        val yy = y(value)
                        val target = zone != null && (value == zone.start || value == zone.endInclusive)
                        val showLabel = lastY - yy >= label.size.height && label.layoutInput.text.text != lastLabel
                        if (showLabel) {
                            lastY = yy
                            lastLabel = label.layoutInput.text.text
                        }
                        add(
                            HistoryMarkDraw(
                                y = yy,
                                target = target,
                                dash = if (target) hDashPoints(0f, plotR, yy, dashOn, dashOff) else null,
                                label = if (showLabel) label else null,
                                labelPos = Offset(chartWidth - label.size.width, yy - label.size.height / 2f),
                            ),
                        )
                    }
                }
                val dateXs = dates.map { x(ChronoUnit.DAYS.between(start, it) / total) }
                val xDateLabels = measureDayLabels(
                    measurer, dates, null, { i -> dateXs[i] },
                    bottom + 7.dp.toPx(), right = plotR, muted = colors.textSecondary, active = colors.textPrimary,
                )
                val averageY = y(avg)
                val avgDash = if (trace != null) hDashPoints(0f, plotR, averageY, dashOn, dashOff) else null
                val scrubDash = vDashPoints(0f, top, bottom, dashOn, dashOff)
                val pill = avgLabel(spec.format(avg) + (spec.unit.takeIf { it == "%" } ?: ""))
                val pillSize = measurer.measure(pill, TextStyle(fontSize = 12.sp)).size
                val pillWidth = pillSize.width + 20.dp.toPx()
                val gap = 8.dp.toPx()
                val pillX = (1..9).asSequence().map { plotR * it / 10f - pillWidth / 2f }
                    .filter { it >= 0f && it + pillWidth <= plotR }
                    .maxByOrNull { left ->
                        coords.filter { it.x in (left - gap)..(left + pillWidth + gap) }
                            .minOfOrNull { abs(it.y - averageY) } ?: Float.MAX_VALUE
                    }
                val pillHeight = pillSize.height + 9.dp.toPx()
                val pillY = if (trace != null && pillX != null) {
                    val crowded = coords.any { it.x in (pillX - gap)..(pillX + pillWidth + gap) && abs(it.y - averageY) < pillHeight }
                    val yy = when {
                        !crowded -> averageY
                        averageY - pillHeight >= top -> averageY - pillHeight
                        else -> averageY + pillHeight
                    }
                    val lastMarker = coords.last()
                    if (lastMarker.x !in (pillX - gap)..(pillX + pillWidth + gap) || abs(lastMarker.y - yy) > pillHeight) yy else null
                } else null
                val dotR = 3.4.dp.toPx()
                val dotStroke = Stroke(1.6.dp.toPx())
                val haloR = 11.dp.toPx()
                val ringR = 6.dp.toPx()
                val coreR = 4.2.dp.toPx()
                onDrawBehind {
                    val activeScrub = currentScrubIndex.value
                    val focus = activeScrub?.takeIf { it in coords.indices } ?: coords.lastIndex
                    val marker = coords[focus]
                    yMarks.forEach { mark ->
                        if (mark.dash != null) {
                            drawPoints(mark.dash, PointMode.Lines, targetColor, targetStroke, cap = StrokeCap.Round)
                        } else {
                            drawLine(grid, Offset(0f, mark.y), Offset(plotR, mark.y), stroke, cap = StrokeCap.Round)
                        }
                        mark.label?.let { drawText(it, topLeft = mark.labelPos) }
                    }
                    dateXs.forEach { xx -> drawLine(vGridColor, Offset(xx, top), Offset(xx, bottom), stroke) }
                    if (trace != null) {
                        avgDash?.let { drawPoints(it, PointMode.Lines, avgColor, stroke1) }
                        clipRect(right = plotR * reveal.value) {
                            trace.draw(this)
                            if (coords.size <= 31) coords.forEachIndexed { i, point ->
                                if (i != focus) {
                                    drawCircle(colors.surface, dotR, point)
                                    drawCircle(mid, dotR, point, style = dotStroke)
                                }
                            }
                        }
                        if (pillX != null && pillY != null && activeScrub == null) {
                            drawChartPill(measurer, pill, pillX, pillY, pillColor)
                        }
                    }
                    if (activeScrub != null) {
                        translate(left = marker.x) { drawPoints(scrubDash, PointMode.Lines, scrubColor, stroke1) }
                    }
                    drawCircle(haloColor, haloR, marker)
                    drawCircle(colors.surface, ringR, marker)
                    drawCircle(mid, coreR, marker)
                    xDateLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                }
            },
    )
}

/** 1, 2, 2.5 or 5 times a power of ten, the nearest at or above [raw]. */
private fun niceStep(raw: Double): Double {
    if (raw <= 0) return 1.0
    val mag = Math.pow(10.0, floor(kotlin.math.log10(raw)))
    val n = raw / mag
    return mag * when { n <= 1 -> 1.0; n <= 2 -> 2.0; n <= 2.5 -> 2.5; n <= 5 -> 5.0; else -> 10.0 }
}
