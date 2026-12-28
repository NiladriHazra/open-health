package dev.watchtracker.ui.components

import androidx.compose.ui.graphics.drawscope.clipPath
import dev.watchtracker.domain.HeartZones
import dev.watchtracker.domain.ZoneMethod
import dev.watchtracker.ui.theme.Heading
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.MutableFloatState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.HrMath
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.StageSpan
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Body
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private val axisStyle get() = TextStyle(color = Palette.textMuted, fontSize = 10.sp, fontFamily = Body)
private val tooltipValueStyle get() = TextStyle(color = Palette.textPrimary, fontSize = 14.sp, fontFamily = Condensed, fontWeight = FontWeight.Bold)
private val tooltipLabelStyle get() = TextStyle(color = Palette.textSecondary, fontSize = 11.sp, fontFamily = Body)

/** The highlight follows the finger between bars. Labels still use the exact selected period. */
internal fun Modifier.trackBarDrag(
    position: MutableFloatState,
    onSelect: (Float, Int) -> Unit,
): Modifier = pointerInput(position) {
    fun track(x: Float) {
        if (size.width < 1) return
        position.floatValue = x.coerceIn(0f, size.width.toFloat())
        onSelect(position.floatValue, size.width)
    }
    fun reset() { position.floatValue = Float.NaN }
    try {
        detectHorizontalDragGestures(
            onDragStart = { track(it.x) },
            onDragEnd = ::reset,
            onDragCancel = ::reset,
        ) { change, _ -> track(change.position.x) }
    } finally {
        reset()
    }
}

/** Reports the finger's x while pressed and null on release; vertical scrolling still wins. */
private fun Modifier.scrub(key: Any?, onScrub: (Float?) -> Unit) = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onScrub(down.position.x)
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: break
            if (!change.pressed || change.isConsumed) break
            onScrub(change.position.x)
        }
        onScrub(null)
    }
}

/** Two-line tooltip pinned to the top of the plot: bold value over a muted label. */
private fun DrawScope.tooltip(measurer: TextMeasurer, value: String, label: String, centerX: Float) {
    val v = measurer.measure(value, tooltipValueStyle)
    val l = measurer.measure(label, tooltipLabelStyle)
    val padX = 10.dp.toPx()
    val padY = 6.dp.toPx()
    val width = maxOf(v.size.width, l.size.width) + padX * 2
    val height = v.size.height + l.size.height + padY * 2
    val left = (centerX - width / 2).coerceIn(0f, size.width - width)
    drawRoundRect(Palette.surfaceHigh, Offset(left, 0f), Size(width, height), CornerRadius(10.dp.toPx()))
    drawRoundRect(Palette.hairline, Offset(left, 0f), Size(width, height), CornerRadius(10.dp.toPx()), style = Stroke(1.dp.toPx()))
    drawText(v, topLeft = Offset(left + padX, padY))
    drawText(l, topLeft = Offset(left + padX, padY + v.size.height))
}

/** Light tick each time the scrubbed item changes, like a physical detent. */
@Composable
private fun HapticTicks(index: Int?) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(index) {
        if (index != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

/** Averages samples into time buckets (finer during workouts) to remove watch jitter. */
private fun smoothHr(samples: List<HrSample>, workouts: List<WorkoutSummary>): List<HrSample> {
    if (samples.size < 3) return samples
    val out = ArrayList<HrSample>()
    var bucketStart = samples.first().time
    var sum = 0
    var count = 0
    var last = samples.first().time
    for (s in samples) {
        val inWorkout = workouts.any { s.time >= it.start && s.time <= it.end }
        val span = if (inWorkout) 60L else 600L
        if (s.time.epochSecond - bucketStart.epochSecond >= span || Duration.between(last, s.time).toMinutes() > 30) {
            if (count > 0) out += HrSample(bucketStart.plusSeconds((last.epochSecond - bucketStart.epochSecond) / 2), sum / count)
            bucketStart = s.time
            sum = 0
            count = 0
        }
        sum += s.bpm
        count++
        last = s.time
    }
    if (count > 0) out += HrSample(bucketStart, sum / count)
    return out
}

/**
 * Heart rate across one day: avg / min / max / resting summary above the plot, a lane of
 * activity chips that never overlap, the activities as soft tinted bands, a smooth line
 * coloured by heart-rate zone with dots where readings are sparse, and a press-and-drag callout.
 */
@Composable
fun HeartRateChart(
    samples: List<HrSample>,
    workouts: List<WorkoutSummary>,
    from: Instant,
    to: Instant,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
    restingHr: Int? = null,
    zoneScale: HeartZones = HeartZones.maximum(190),
) {
    if (samples.size < 2) {
        EmptyChart("No heart-rate readings for this day", modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    val minimum = remember(samples) { samples.minOf { it.bpm } }
    val maximum = remember(samples) { samples.maxOf { it.bpm } }
    val average = remember(samples) {
        HrMath.timeWeightedAverage(samples) ?: samples.map { it.bpm }.average().roundToInt()
    }
    val lo = (floor((minimum - 6) / 10.0) * 10).coerceAtLeast(30.0)
    val hi = (ceil((maximum + 6) / 10.0) * 10).coerceAtLeast(lo + 40)
    val span = Duration.between(from, to).seconds.toFloat().coerceAtLeast(1f)
    val axisPx = with(density) { 34.dp.toPx() }
    fun xOf(t: Instant, w: Float) = (Duration.between(from, t).seconds / span * (w - axisPx)).coerceIn(0f, w - axisPx)
    val shown = remember(workouts, from, to) { workouts.filter { it.end > from && it.start < to }.sortedBy { it.start } }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            listOf(
                // Time-weighted, so a dense workout burst doesn't outvote the rest of the day.
                "AVG" to average,
                "MIN" to minimum,
                "MAX" to maximum,
                "RESTING" to (restingHr ?: minimum),
            ).forEach { (label, v) ->
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp), color = Palette.textMuted, maxLines = 1)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$v", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp), color = Palette.textPrimary, maxLines = 1)
                        Text(" bpm", Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                    }
                }
            }
        }
        val bins = remember(samples, from, to) { hrBins(samples, from, to, HR_BINS) }
        val icons = shown.map { rememberVectorPainter(activityStyle(it.title ?: it.type).icon) }
        var picked by remember(samples) { mutableStateOf<Int?>(null) }
        HapticTicks(picked)
        val currentPicked = rememberUpdatedState(picked)
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(if (shown.isEmpty()) 190.dp else 214.dp)
                .onSizeChanged { width = it.width.toFloat() }
                .scrub(bins) { sx ->
                    picked = sx?.let { px ->
                        val plot = width - axisPx
                        val k = (px / plot * bins.size).toInt().coerceIn(0, bins.size - 1)
                        // Snap to the nearest half hour that has readings.
                        bins.indices.filter { bins[it] != null }.minByOrNull { abs(it - k) }
                    }
                }
                .drawWithCache {
                    val plotRight = size.width - axisPx
                    val laneH = if (shown.isEmpty()) 0f else 24.dp.toPx()
                    val top = laneH + 10.dp.toPx()
                    val bottom = size.height - 22.dp.toPx()
                    if (plotRight <= 0f || bottom <= top) return@drawWithCache onDrawBehind { }
                    fun x(t: Instant) = xOf(t, size.width)
                    fun y(bpm: Double) = (bottom - (bpm - lo) / (hi - lo) * (bottom - top)).toFloat()

                    val stroke1 = 1.dp.toPx()
                    val gridColor = Palette.ink.copy(alpha = 0.06f)
                    val scrubColor = Palette.ink.copy(alpha = 0.25f)
                    val labelX = plotRight + 8.dp.toPx()
                    val yGrid = listOf(lo, (lo + hi) / 2, hi).map { t ->
                        val yy = y(t)
                        val label = measurer.measure(t.toInt().toString(), axisStyle)
                        Triple(yy, label, Offset(labelX, (yy - label.size.height / 2).coerceIn(top - label.size.height / 2, bottom - label.size.height / 2)))
                    }
                    val dayStart = from.atZone(zone).toLocalDate().atStartOfDay(zone)
                    val hourY = bottom + 6.dp.toPx()
                    val hourLabels = listOf(6 to "6 AM", 12 to "12 PM", 18 to "6 PM").mapNotNull { (hour, text) ->
                        val t = dayStart.plusHours(hour.toLong()).toInstant()
                        if (t in from..to) {
                            val label = measurer.measure(text, axisStyle)
                            val lx = (x(t) - label.size.width / 2).coerceIn(0f, (plotRight - label.size.width).coerceAtLeast(0f))
                            label to Offset(lx, hourY)
                        } else null
                    }

                    val iconSize = 15.dp.toPx()
                    val iconDim = Size(iconSize, iconSize)
                    val bandRadius = CornerRadius(6.dp.toPx())
                    val bandAlpha = if (Palette.isDark) 0.14f else 0.10f
                    val minBandW = 4.dp.toPx()
                    val iconGap = 3.dp.toPx()
                    val bands = ArrayList<HrBandDraw>(shown.size)
                    val iconDraws = ArrayList<HrIconDraw>(shown.size)
                    var lastIconRight = -Float.MAX_VALUE
                    shown.forEachIndexed { i, w ->
                        val style = activityStyle(w.title ?: w.type)
                        val x0 = x(w.start)
                        val x1 = x(w.end).coerceAtLeast(x0 + minBandW)
                        bands.add(HrBandDraw(style.color.copy(alpha = bandAlpha), Offset(x0, top), Size(x1 - x0, bottom - top)))
                        val cx = ((x0 + x1) / 2).coerceIn(iconSize / 2, (plotRight - iconSize / 2).coerceAtLeast(iconSize / 2))
                        if (cx - iconSize / 2 > lastIconRight + iconGap) {
                            iconDraws.add(HrIconDraw(i, cx - iconSize / 2, (laneH - iconSize) / 2, ColorFilter.tint(style.color)))
                            lastIconRight = cx + iconSize / 2
                        }
                    }

                    val slot = plotRight / bins.size
                    val barW = (slot * 0.62f).coerceIn(2.dp.toPx(), 6.dp.toPx())
                    val barRadius = CornerRadius(barW / 2)
                    val bars = bins.mapIndexedNotNull { k, b ->
                        if (b == null) return@mapIndexedNotNull null
                        val cx = slot * k + slot / 2
                        val y0 = y(b.max.toDouble())
                        val y1 = y(b.min.toDouble()).coerceAtLeast(y0 + barW)
                        val base = zoneScale.index(b.max)?.let { HrZoneColors[it] } ?: HrRestColor
                        HrBarDraw(k, base, base.copy(alpha = 0.35f), Offset(cx - barW / 2, y0), Size(barW, y1 - y0))
                    }

                    onDrawBehind {
                        val active = currentPicked.value
                        // Quiet grid, labels in their own gutter.
                        yGrid.forEach { (yy, label, tl) ->
                            drawLine(gridColor, Offset(0f, yy), Offset(plotRight, yy), stroke1)
                            drawText(label, topLeft = tl)
                        }
                        hourLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                        // Activities: a soft band behind the bars and a small icon above it.
                        bands.forEach { band -> drawRoundRect(band.color, band.topLeft, band.size, bandRadius) }
                        iconDraws.forEach { icon ->
                            translate(icon.left, icon.top) {
                                with(icons[icon.index]) { draw(iconDim, colorFilter = icon.tint) }
                            }
                        }
                        // One rounded bar per half hour, low to high, coloured by how hard the heart worked.
                        bars.forEach { bar ->
                            val color = if (active != null && active != bar.index) bar.faded else bar.color
                            drawRoundRect(color, bar.topLeft, bar.size, barRadius)
                        }
                        active?.let { k ->
                            val b = bins[k] ?: return@let
                            val cx = slot * k + slot / 2
                            drawLine(scrubColor, Offset(cx, top), Offset(cx, bottom), stroke1)
                            val during = shown.firstOrNull { it.start < b.end && it.end > b.start }?.let { activityStyle(it.title ?: it.type).label }
                            val range = if (b.min == b.max) "${b.max} bpm" else "${b.min} to ${b.max} bpm"
                            val time = b.start.formatTime(zone) + (during?.let { " · $it" } ?: "")
                            tooltip(measurer, range, time, cx)
                        }
                    }
                },
        )
    }
}

/** Half-hour slots across a day for the heart-rate range chart. */
private const val HR_BINS = 48

/** The lowest and highest heart rate within one slot of the chart. */
internal data class HrBin(val start: Instant, val end: Instant, val min: Int, val max: Int)

/** Splits [from, to) into [n] equal slots and keeps each slot's heart-rate range; empty slots are null. */
internal fun hrBins(samples: List<HrSample>, from: Instant, to: Instant, n: Int): List<HrBin?> {
    val step = Duration.between(from, to).dividedBy(n.toLong()).coerceAtLeast(Duration.ofMinutes(1))
    val lows = IntArray(n) { Int.MAX_VALUE }
    val highs = IntArray(n) { Int.MIN_VALUE }
    samples.forEach { s ->
        if (s.time < from || s.time >= to) return@forEach
        val k = (Duration.between(from, s.time).toMillis() / step.toMillis()).toInt().coerceIn(0, n - 1)
        lows[k] = minOf(lows[k], s.bpm)
        highs[k] = maxOf(highs[k], s.bpm)
    }
    return (0 until n).map { k ->
        if (highs[k] == Int.MIN_VALUE) null
        else HrBin(from.plus(step.multipliedBy(k.toLong())), from.plus(step.multipliedBy(k + 1L)), lows[k], highs[k])
    }
}

/** Strain shades from light to all out, matching the Trends tab. */
fun strainShade(strain: Double): Color = when {
    strain < 10 -> Color(0xFF9CC3F5)
    strain < 14 -> Color(0xFF5F9BEA)
    strain < 18 -> Color(0xFF3C74D8)
    else -> Color(0xFF2350B8)
}

internal val HeartZones.description: String get() = when (method) {
    ZoneMethod.MAX_HR -> "Max HR · $maximum bpm"
    ZoneMethod.RESERVE -> "Heart rate reserve"
    ZoneMethod.THRESHOLD -> "Lactate threshold · ${starts.last()} bpm"
    ZoneMethod.MANUAL -> "Your custom zones"
}

val HrRestColor = Color(0xFF7C9CCF)

/** Zone 1 to 5, cool to hot, the same everywhere heart-rate zones appear. */
val HrZoneColors = listOf(
    Color(0xFF5FB8E8),
    Color(0xFF4FCB8E),
    Color(0xFFF2C14E),
    Color(0xFFF2934A),
    Color(0xFFEF5B5B),
)

private class HrBandDraw(val color: Color, val topLeft: Offset, val size: Size)
private class HrIconDraw(val index: Int, val left: Float, val top: Float, val tint: ColorFilter)
private class HrBarDraw(val index: Int, val color: Color, val faded: Color, val topLeft: Offset, val size: Size)
private class StageBarDraw(
    val index: Int,
    val color: Color,
    val topLeft: Offset,
    val size: Size,
    val radius: CornerRadius,
    val highlightTopLeft: Offset?,
    val highlightSize: Size?,
)
private class TargetKeyDraw(val at: Double, val fillColor: Color, val spot: Offset, val size: Size, val radius: Float)
private class GridLineDraw(val y: Float, val label: TextLayoutResult, val labelPos: Offset)

private val hypnogramRows = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)

/** Sleep stages over the night. Rows encode the stage, so color is never the only cue. */
@Composable
fun Hypnogram(
    stages: List<StageSpan>,
    start: Instant,
    end: Instant,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    if (stages.isEmpty()) {
        EmptyChart("Your watch didn't record sleep stages for this night", modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    var scrubX by remember(stages) { mutableStateOf<Float?>(null) }
    val span = Duration.between(start, end).seconds.toFloat().coerceAtLeast(1f)
    val leftPx = with(density) { 46.dp.toPx() }
    fun xOf(t: Instant, w: Float) = leftPx + Duration.between(start, t).seconds / span * (w - leftPx)
    val hitIndex = scrubX?.let { sx ->
        stages.indexOfFirst { sx in xOf(it.start, width)..xOf(it.end, width) }
            .takeIf { it >= 0 } ?: stages.indices.minBy { abs(xOf(stages[it].start, width) - sx) }
    }
    HapticTicks(hitIndex)
    val currentHit = rememberUpdatedState(hitIndex)

    Spacer(
        modifier
            .fillMaxWidth()
            .height(190.dp)
            .onSizeChanged { width = it.width.toFloat() }
            .scrub(stages) { scrubX = it }
            .drawWithCache {
                val top = 46.dp.toPx()
                val bottom = size.height - 20.dp.toPx()
                val rowHeight = (bottom - top) / hypnogramRows.size
                fun x(t: Instant) = xOf(t, size.width)
                fun rowOf(stage: SleepStage) = hypnogramRows.indexOf(if (stage == SleepStage.SLEEPING) SleepStage.LIGHT else stage)
                fun rowCenter(stage: SleepStage) = top + rowHeight * (rowOf(stage) + 0.5f)

                val rowLabelStyle = axisStyle.copy(fontSize = 11.sp)
                val bandColor = Palette.ink.copy(alpha = 0.025f)
                val bandRadius = CornerRadius(6.dp.toPx())
                val bandLeft = leftPx - 4.dp.toPx()
                val bandWidth = size.width - leftPx + 4.dp.toPx()
                val rowLabels = hypnogramRows.map { stage ->
                    val label = measurer.measure(stage.label, rowLabelStyle)
                    label to Offset(0f, rowCenter(stage) - label.size.height / 2)
                }
                val rowBands = hypnogramRows.indices.filter { it % 2 == 0 }.map { r ->
                    Offset(bandLeft, top + rowHeight * r) to Size(bandWidth, rowHeight)
                }
                val connectorColor = Palette.ink.copy(alpha = 0.14f)
                val connectorStroke = 1.5.dp.toPx()
                val connectors = stages.zipWithNext().map { (a, b) ->
                    val bx = x(b.start)
                    Offset(bx, rowCenter(a.stage)) to Offset(bx, rowCenter(b.stage))
                }
                val barHeight = rowHeight * 0.56f
                val maxBarRadius = 5.dp.toPx()
                val minHighlightW = 6.dp.toPx()
                val hlInsetX = 2.dp.toPx()
                val hlInsetY = 1.dp.toPx()
                val hlH = 1.dp.toPx()
                val hlRadius = CornerRadius(1f)
                val hlBright = Color.White.copy(alpha = 0.18f)
                val hlDim = Color.White.copy(alpha = 0.05f)
                val bars = stages.mapIndexed { i, s ->
                    val sx = x(s.start)
                    val y0 = rowCenter(s.stage) - barHeight / 2
                    val w = (x(s.end) - sx - 1.5f).coerceAtLeast(3f)
                    val hasHl = w > minHighlightW
                    StageBarDraw(
                        index = i,
                        color = Palette.stage(s.stage),
                        topLeft = Offset(sx, y0),
                        size = Size(w, barHeight),
                        radius = CornerRadius(minOf(maxBarRadius, w / 2)),
                        highlightTopLeft = if (hasHl) Offset(sx + hlInsetX, y0 + hlInsetY) else null,
                        highlightSize = if (hasHl) Size(w - hlInsetX * 2, hlH) else null,
                    )
                }
                val edgeY = bottom + 6.dp.toPx()
                val edgeLabels = listOf(start to 0f, end to 1f).map { (t, align) ->
                    val label = measurer.measure(t.formatTime(zone), axisStyle)
                    label to Offset(leftPx + (size.width - leftPx - label.size.width) * align, edgeY)
                }
                onDrawBehind {
                    val hit = currentHit.value
                    rowLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                    // Alternating faint row bands read cleaner than dotted guides.
                    rowBands.forEach { (tl, sz) -> drawRoundRect(bandColor, tl, sz, bandRadius) }
                    connectors.forEach { (p0, p1) -> drawLine(connectorColor, p0, p1, connectorStroke) }
                    bars.forEach { bar ->
                        val dim = hit != null && hit != bar.index
                        drawRoundRect(bar.color, bar.topLeft, bar.size, bar.radius, alpha = if (dim) 0.3f else 1f)
                        // Lit top edge, like the glass hairline elsewhere.
                        if (bar.highlightTopLeft != null && bar.highlightSize != null) {
                            drawRoundRect(if (dim) hlDim else hlBright, bar.highlightTopLeft, bar.highlightSize, hlRadius)
                        }
                    }
                    edgeLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                    hit?.let { i ->
                        val spanHit = stages[i]
                        val cx = (x(spanHit.start) + x(spanHit.end)) / 2
                        tooltip(measurer, "${spanHit.stage.label} · ${spanHit.duration.formatHm()}", "${spanHit.start.formatTime(zone)} to ${spanHit.end.formatTime(zone)}", cx)
                    }
                }
            },
    )
}

/** Minutes in each HR zone as horizontal gradient bars. */
@Composable
fun ZoneBars(minutes: List<Double>, maxHr: Int, modifier: Modifier = Modifier) {
    val longest = minutes.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(modifier) {
        minutes.forEachIndexed { i, m ->
            val low = (maxHr * (0.5 + i * 0.1)).toInt()
            val high = (maxHr * (0.6 + i * 0.1)).toInt()
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Z${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                Text(
                    if (i == 4) "$low+" else "$low-$high",
                    Modifier.width(60.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textMuted,
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Palette.surfaceHigh),
                ) {
                    if (m > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth((m / longest).toFloat().coerceAtLeast(0.03f))
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(HrZoneColors[i]),
                        )
                    }
                }
                Text(
                    Duration.ofMinutes(m.toLong()).formatHm(),
                    Modifier.width(60.dp).padding(start = 10.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (m > 0) Palette.textPrimary else Palette.textMuted,
                )
            }
        }
    }
}

/** Where today's strain sits against the recommended range, on the 0 to 21 scale. */
@Composable
fun TargetBar(value: Double, target: ClosedFloatingPointRange<Double>, max: Double, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val fill = androidx.compose.animation.core.animateFloatAsState(value.toFloat(), androidx.compose.animation.core.tween(900), label = "strain")
    val good = Color(0xFF2BC48A)
    Spacer(modifier.fillMaxWidth().height(74.dp).drawWithCache {
        // Two keys to a point. Keys in the target range stand taller, on a threaded green bed.
        val n = (max * 2).toInt()
        val step = size.width / n
        val wide = step * .62f
        val top = 20.dp.toPx()
        val tall = 34.dp.toPx()
        val short = 22.dp.toPx()
        val left = (target.start / max).toFloat() * size.width
        val right = (target.endInclusive / max).toFloat() * size.width
        val bed = Path().apply {
            addRoundRect(RoundRect(left - 3.dp.toPx(), top - 4.dp.toPx(), right + 1.dp.toPx(), top + tall + 5.dp.toPx(), CornerRadius(8.dp.toPx())))
        }
        val bedColor = good.copy(alpha = if (Palette.isDark) .16f else .11f)
        val hatchPath = hatch(left - 4.dp.toPx(), right + 2.dp.toPx(), top - 4.dp.toPx(), top + tall + 5.dp.toPx(), 4.dp.toPx())
        val hatchColor = good.copy(alpha = .24f)
        val hatchStroke = Stroke(.8.dp.toPx())
        val tag = measurer.measure("Optimal", axisStyle.copy(fontSize = 11.sp, color = Palette.textSecondary))
        val tagPos = Offset(((left + right - tag.size.width) / 2).coerceIn(0f, (size.width - tag.size.width).coerceAtLeast(0f)), top - 5.dp.toPx() - tag.size.height)
        val strainColor = Palette.strain
        val keys = List(n) { i ->
            val at = (i + .5) / 2
            val inside = at in target
            val h = if (inside) tall else short
            TargetKeyDraw(at, if (inside) good else strainColor, Offset(i * step, top + (tall - h) / 2), Size(wide, h), wide / 2)
        }
        val tickStyle = axisStyle.copy(fontSize = 11.sp)
        val tickY = top + tall + 7.dp.toPx()
        val tickLabels = listOf(0.0, target.start, target.endInclusive, max).distinct().map { v ->
            val label = measurer.measure(if (v % 1.0 == 0.0) "${v.toInt()}" else "%.1f".format(Locale.US, v), tickStyle)
            val cx = (v / max).toFloat() * size.width
            label to Offset((cx - label.size.width / 2).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f)), tickY)
        }
        onDrawBehind {
            val currentFill = fill.value
            drawPath(bed, bedColor)
            clipPath(bed) { drawPath(hatchPath, hatchColor, style = hatchStroke) }
            drawText(tag, topLeft = tagPos)
            with(dev.watchtracker.ui.workout.KeyArt) {
                keys.forEach { key ->
                    if (key.at <= currentFill) raised(key.fillColor, key.spot, key.size, key.radius)
                    else slot(key.spot, key.size, key.radius)
                }
            }
            tickLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
        }
    })
}

/** Klipeo-style range slider: thin recessed track, blue fill, white pill thumb. */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) =
    PlatformGlassSlider(value, onValueChange, range, modifier, steps, onValueChangeFinished)

private val dayFormat = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val rangeFormat = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val calloutDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)

/** Rounds a chart's top to a friendly number so gridlines land on 5s, 10s, 1000s… */
private fun niceCeil(v: Double): Double {
    if (v <= 0) return 1.0
    val mag = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(v)))
    val n = v / mag
    val step = when {
        n <= 1.0 -> 1.0
        n <= 2.0 -> 2.0
        n <= 2.5 -> 2.5
        n <= 5.0 -> 5.0
        else -> 10.0
    }
    return step * mag
}

/** "AVERAGE" summary above a chart: big value, unit, and the date range covered. */
@Composable
private fun ChartSummary(values: List<Pair<LocalDate, Double?>>, format: (Double) -> String, unit: String, label: String = "AVERAGE") {
    val present = values.mapNotNull { it.second }
    val single = values.singleOrNull { it.second != null }
    Column(Modifier.padding(bottom = 6.dp)) {
        Text(if (single != null && label == "AVERAGE") "READING" else label, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp), color = Palette.textMuted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                if (present.isEmpty()) "--" else format(present.average()),
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp, letterSpacing = (-0.6).sp),
                color = Palette.textPrimary,
            )
            if (unit.isNotEmpty() && present.isNotEmpty()) {
                Text(" $unit", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
        if (values.isNotEmpty()) {
            Text(
                if (single != null) rangeFormat.format(single.first)
                else "${rangeFormat.format(values.first().first)} to ${rangeFormat.format(values.last().first)}",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.textMuted,
            )
        }
    }
}

/** Pre-measured horizontal gridlines with right-aligned labels, Apple Health style. */
private fun Density.measureGrid(
    measurer: TextMeasurer,
    ticks: List<Double>,
    y: (Double) -> Float,
    plotRight: Float,
    format: (Double) -> String,
): List<GridLineDraw> {
    val labelX = plotRight + 6.dp.toPx()
    return ticks.map { t ->
        val yy = y(t)
        val label = measurer.measure(format(t), axisStyle)
        GridLineDraw(yy, label, Offset(labelX, yy - label.size.height / 2))
    }
}

/** Pre-measured date labels on sparse histories. Reserves the newest tick before fitting older labels. */
internal fun Density.measureDayLabels(
    measurer: TextMeasurer,
    dates: List<LocalDate>,
    highlight: Int?,
    x: (Int) -> Float,
    top: Float,
    right: Float,
    muted: Color = Palette.textSecondary,
    active: Color = Palette.textPrimary,
): List<Pair<TextLayoutResult, Offset>> {
    if (dates.isEmpty()) return emptyList()
    val weekly = dates.size in 2..7 && dates.last().toEpochDay() - dates.first().toEpochDay() == dates.lastIndex.toLong()
    val stride = ((dates.size - 1) / 5f).roundToInt().coerceAtLeast(1)
    val indices = if (weekly) dates.indices.reversed() else dates.lastIndex downTo 0 step stride
    val gap = 7.dp.toPx()
    val out = ArrayList<Pair<TextLayoutResult, Offset>>()
    var rightEdge = right
    for (i in indices) {
        val text = if (weekly) dates[i].dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.US)
            else dayFormat.format(dates[i])
        val label = measurer.measure(text, axisStyle.copy(fontSize = 11.sp,
            color = if (i == highlight) active else muted,
            fontWeight = if (i == highlight) FontWeight.SemiBold else FontWeight.Medium))
        val left = (x(i) - label.size.width / 2f).coerceIn(0f, (right - label.size.width).coerceAtLeast(0f))
        if (left + label.size.width <= rightEdge) {
            out.add(label to Offset(left, top))
            rightEdge = left - gap
        }
    }
    return out
}

/** Label actual dates on sparse histories. Reserve the newest tick before fitting older labels. */
internal fun DrawScope.dayLabels(
    measurer: TextMeasurer, dates: List<LocalDate>, highlight: Int?, x: (Int) -> Float, top: Float,
    right: Float = size.width, muted: Color = Palette.textSecondary, active: Color = Palette.textPrimary,
) {
    measureDayLabels(measurer, dates, highlight, x, top, right, muted, active).forEach { (label, tl) ->
        drawText(label, topLeft = tl)
    }
}

/** Value bubble with a guide line, pinned above the plot. */
private fun DrawScope.callout(measurer: TextMeasurer, value: String, date: String, cx: Float, guideBottom: Float, plotRight: Float) {
    val v = measurer.measure(value, tooltipValueStyle.copy(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 15.sp))
    val d = measurer.measure(date, tooltipLabelStyle)
    val padX = 10.dp.toPx()
    val padY = 6.dp.toPx()
    val w = maxOf(v.size.width, d.size.width) + padX * 2
    val h = v.size.height + d.size.height + padY * 2
    val left = (cx - w / 2).coerceIn(0f, (plotRight - w).coerceAtLeast(0f))
    drawLine(Palette.ink.copy(alpha = 0.25f), Offset(cx, h), Offset(cx, guideBottom), 1.dp.toPx())
    drawRoundRect(Palette.surfaceHigh, Offset(left, 0f), Size(w, h), CornerRadius(10.dp.toPx()))
    drawText(v, topLeft = Offset(left + padX, padY))
    drawText(d, topLeft = Offset(left + padX, padY + v.size.height))
}

/** Press-and-drag to inspect; returns the index under the finger (null when released). */
@Composable
private fun Modifier.inspect(
    values: List<Pair<LocalDate, Double?>>, plotRight: () -> Float, onIndex: (Int?) -> Unit,
    positions: List<Float>? = null, onTap: (Int) -> Unit,
): Modifier {
    val tap by rememberUpdatedState(onTap)
    val right by rememberUpdatedState(plotRight)
    return pointerInput(values) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun idx(x: Float): Int {
                val fraction = (x / right()).coerceIn(0f, 1f)
                if (positions == null) return (fraction * values.size).toInt().coerceIn(values.indices)
                val margin = minOf(8.dp.toPx(), right() / 4)
                val position = (x - margin) / (right() - margin * 2).coerceAtLeast(1f)
                return positions.indices.minBy { abs(positions[it] - position) }
            }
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

/** Nutrition history. Keep the reference and selected value above the bars, even when both coincide. */
@Composable
fun TrendBars(
    values: List<Pair<LocalDate, Double?>>,
    maxValue: Double,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    color: (Double) -> Color,
    modifier: Modifier = Modifier,
    format: (Double) -> String = { it.roundToInt().toString() },
    reference: Double? = null,
    referenceLabel: String? = null,
    unit: String = "",
    summary: Boolean = true,
) {
    if (values.isEmpty()) return
    if (values.none { it.second != null }) {
        EmptyChart("No data yet", modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    var inspecting by remember(values) { mutableStateOf<Int?>(null) }
    HapticTicks(inspecting)
    val present = values.mapNotNull { it.second }
    val peak = maxOf(present.max(), reference ?: 0.0)
    val top = if (peak <= 0.0 && maxValue <= 0.0) 1.0 else if (peak <= maxValue) maxValue else niceCeil(peak)
    val selectedIndex = values.indexOfFirst { it.first == selected }.takeIf { it >= 0 }
    val ticks = listOf(0.0, top / 2, top)
    val axisWidth = ticks.maxOf { measurer.measure(format(it), axisStyle).size.width } + with(density) { 8.dp.toPx() }
    val line = reference ?: present.average()
    val legend = referenceLabel ?: "Avg ${format(line)}"
    val dates = remember(values) { values.map { it.first } }

    val currentInspecting = rememberUpdatedState(inspecting)
    Column(modifier.fillMaxWidth()) {
        if (summary) ChartSummary(values, format, unit)
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .onSizeChanged { width = it.width.toFloat() }
                .inspect(values, { (width - axisWidth).coerceAtLeast(1f) }, { inspecting = it }) { onSelect(values[it].first) }
                .drawWithCache {
                    val plotRight = size.width - axisWidth
                    val axisHeight = measurer.measure("00", axisStyle.copy(fontSize = 11.sp)).size.height
                    val bottom = size.height - axisHeight - 8.dp.toPx()
                    val plotTop = maxOf(34.dp.toPx(), axisHeight + 18.dp.toPx())
                    if (plotRight <= 0f || bottom <= plotTop) return@drawWithCache onDrawBehind { }
                    val slot = plotRight / values.size
                    fun x(i: Int) = (i + .5f) * slot
                    fun y(v: Double) = (bottom - (v / top).coerceIn(0.0, 1.0) * (bottom - plotTop)).toFloat()
                    val barWidth = (slot * if (values.size <= 10) .56f else .62f).coerceAtMost(28.dp.toPx())
                    val paints = mutableMapOf<Color, Brush>()
                    val bars = values.mapIndexed { i, (_, v) ->
                        if (v == null) return@mapIndexed null
                        val tint = color(v)
                        // One gradient per tint for the entire plot, independent of the scrub position.
                        val paint = paints.getOrPut(tint) {
                            Brush.verticalGradient(
                                0f to lerp(tint, Color.White, if (Palette.isDark) .19f else .11f),
                                .42f to tint,
                                1f to lerp(tint, Palette.surface, .16f),
                                startY = plotTop, endY = bottom,
                            )
                        }
                        val barTop = y(v).coerceAtMost(bottom - 3.dp.toPx())
                        val radius = CornerRadius(minOf(barWidth / 2, bottom - barTop, 6.dp.toPx()))
                        val path = Path().apply {
                            addRoundRect(RoundRect(x(i) - barWidth / 2, barTop, x(i) + barWidth / 2, bottom,
                                topLeftCornerRadius = radius, topRightCornerRadius = radius))
                        }
                        path to paint
                    }
                    val dashStep = 3.dp.toPx()
                    val stroke1 = 1.dp.toPx()
                    val gridColor = Palette.ink.copy(alpha = 0.06f)
                    val trackColor = Palette.track
                    val scrubLineColor = Palette.ink.copy(alpha = .23f)
                    val rule = Palette.ink.copy(alpha = .46f)
                    val labelStyle = axisStyle.copy(fontSize = 11.sp, color = Palette.textSecondary)
                    val readingStyle = labelStyle.copy(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)
                    val referenceText = measurer.measure(legend, labelStyle)
                    val labelX = 23.dp.toPx()
                    val labelY = plotTop / 2f
                    val gridLines = measureGrid(measurer, ticks, ::y, plotRight, format)
                    val refDash = hDashPoints(0f, plotRight, y(line), dashStep, dashStep)
                    val legendDash = hDashPoints(0f, 16.dp.toPx(), labelY, dashStep, dashStep)
                    val dayLabelsTop = bottom + 6.dp.toPx()
                    val settledDayLabels = measureDayLabels(measurer, dates, selectedIndex, ::x, dayLabelsTop, size.width)
                    val selectedHeader = selectedIndex?.let { i ->
                        val (date, v) = values[i]
                        val value = v?.let { format(it) + if (unit.isBlank()) "" else " $unit" } ?: "No data"
                        measurer.measure(value, readingStyle) to measurer.measure(dayFormat.format(date), labelStyle)
                    }
                    val emptyH = 3.dp.toPx()
                    val emptyRadius = CornerRadius(1.5.dp.toPx())
                    val gap = 6.dp.toPx()
                    onDrawBehind {
                        val current = currentInspecting.value
                        val active = current ?: selectedIndex
                        gridLines.forEach { lineDraw ->
                            drawLine(gridColor, Offset(0f, lineDraw.y), Offset(plotRight, lineDraw.y), stroke1)
                            drawText(lineDraw.label, topLeft = lineDraw.labelPos)
                        }
                        bars.forEachIndexed { i, bar ->
                            if (bar == null) {
                                drawRoundRect(trackColor, Offset(x(i) - barWidth / 2, bottom - emptyH),
                                    Size(barWidth, emptyH), emptyRadius)
                            } else {
                                drawPath(bar.first, bar.second, alpha = if (active == null || active == i) 1f else .56f)
                            }
                        }
                        drawPoints(refDash, PointMode.Lines, rule, stroke1, cap = StrokeCap.Round)
                        if (current == null) {
                            settledDayLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                        } else {
                            dayLabels(measurer, dates, active, ::x, dayLabelsTop)
                        }

                        var available = size.width
                        if (active != null) {
                            val (reading, day) = if (current == null && selectedHeader != null) selectedHeader else {
                                val (date, v) = values[active]
                                val value = v?.let { format(it) + if (unit.isBlank()) "" else " $unit" } ?: "No data"
                                measurer.measure(value, readingStyle) to measurer.measure(dayFormat.format(date), labelStyle)
                            }
                            val valueX = size.width - reading.size.width
                            val dateX = valueX - gap - day.size.width
                            drawText(reading, topLeft = Offset(valueX, labelY - reading.size.height / 2f))
                            available = valueX - gap
                            if (dateX >= labelX + referenceText.size.width + gap || current != null) {
                                if (dateX >= 0f) {
                                    drawText(day, topLeft = Offset(dateX, labelY - day.size.height / 2f))
                                    available = dateX - gap
                                }
                            }
                            if (current != null) {
                                drawLine(scrubLineColor, Offset(x(active), plotTop), Offset(x(active), bottom),
                                    stroke1, cap = StrokeCap.Round)
                            }
                        }
                        if (labelX + referenceText.size.width <= available) {
                            drawPoints(legendDash, PointMode.Lines, rule, stroke1, cap = StrokeCap.Round)
                            drawText(referenceText, topLeft = Offset(labelX, labelY - referenceText.size.height / 2f))
                        }
                    }
                },
        )
    }
}

/**
 * Smooth daily line (HRV, resting HR, breathing) with a faint area fill, gridlines on the right, a
 * dashed average, a dot on the selected/latest day, and a value bubble while you press and drag.
 */
@Composable
fun TrendLine(
    values: List<Pair<LocalDate, Double?>>,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    format: (Double) -> String = { it.roundToInt().toString() },
    unit: String = "",
    summary: Boolean = true,
) {
    val samplesByDate = remember(values) {
        values.sortedBy { it.first }.map { (date, value) -> date to value?.takeIf(Double::isFinite) }
    }
    val present = samplesByDate.mapNotNull { it.second }
    if (present.isEmpty()) {
        EmptyChart("No data yet", modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var width by remember { mutableFloatStateOf(0f) }
    var inspecting by remember(samplesByDate) { mutableStateOf<Int?>(null) }
    HapticTicks(inspecting)
    val (lo, hi) = historyBounds(present.min(), present.max())
    val dates = remember(samplesByDate) { samplesByDate.map { it.first } }
    val positions = remember(dates) {
        val first = dates.first().toEpochDay()
        val span = dates.last().toEpochDay() - first
        dates.map { if (span == 0L) .5f else (it.toEpochDay() - first).toFloat() / span }
    }
    val ticks = (0..3).map { lo + (hi - lo) * it / 3 }.distinctBy(format)
    val axisWidth = ticks.maxOf { measurer.measure(format(it), axisStyle).size.width } + with(density) { 8.dp.toPx() }
    val selectedIndex = samplesByDate.indexOfFirst { it.first == selected && it.second != null }.takeIf { it >= 0 }

    val currentInspecting = rememberUpdatedState(inspecting)
    Column(modifier.fillMaxWidth()) {
        if (summary) ChartSummary(samplesByDate, format, unit)
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(170.dp)
                .onSizeChanged { width = it.width.toFloat() }
                .inspect(samplesByDate, { (width - axisWidth).coerceAtLeast(1f) }, { inspecting = it }, positions) { onSelect(samplesByDate[it].first) }
                .drawWithCache {
                    val plotRight = size.width - axisWidth
                    val bottom = size.height - measurer.measure("00", axisStyle.copy(fontSize = 11.sp)).size.height - 8.dp.toPx()
                    val plotTop = 34.dp.toPx()
                    if (plotRight <= 0f || bottom <= plotTop) return@drawWithCache onDrawBehind { }
                    val margin = minOf(8.dp.toPx(), plotRight / 4)
                    fun x(i: Int) = margin + positions[i] * (plotRight - 2 * margin)
                    fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - plotTop)).toFloat()
                    val samples = samplesByDate.mapIndexed { i, (_, v) -> v?.let { Offset(x(i), y(it)) } }
                    val trace = TrendTrace(samples, color, plotTop, bottom, 2.3.dp.toPx())
                    val avg = y(present.average())
                    val dashStep = 3.dp.toPx()
                    val stroke1 = 1.dp.toPx()
                    val gridColor = Palette.ink.copy(alpha = 0.06f)
                    val avgColor = Palette.ink.copy(alpha = .35f)
                    val haloColor = color.copy(alpha = .18f)
                    val surfaceColor = Palette.surface
                    val gridLines = measureGrid(measurer, ticks, ::y, plotRight, format)
                    val avgDash = if (present.size > 1) hDashPoints(0f, plotRight, avg, dashStep, dashStep) else null
                    val latest = samplesByDate.indexOfLast { it.second != null }
                    val settledActive = selectedIndex ?: latest
                    val dayLabelsTop = bottom + 6.dp.toPx()
                    val settledDayLabels = measureDayLabels(measurer, dates, settledActive, ::x, dayLabelsTop, plotRight)
                    val rHalo = 8.dp.toPx()
                    val rRing = 5.dp.toPx()
                    val rCore = 3.5.dp.toPx()
                    onDrawBehind {
                        val current = currentInspecting.value
                        gridLines.forEach { lineDraw ->
                            drawLine(gridColor, Offset(0f, lineDraw.y), Offset(plotRight, lineDraw.y), stroke1)
                            drawText(lineDraw.label, topLeft = lineDraw.labelPos)
                        }
                        if (avgDash != null) drawPoints(avgDash, PointMode.Lines, avgColor, stroke1)
                        trace.draw(this)
                        val active = current ?: settledActive
                        samples[active]?.let { point ->
                            drawCircle(haloColor, rHalo, point)
                            drawCircle(surfaceColor, rRing, point)
                            drawCircle(color, rCore, point)
                        }
                        if (current == null) {
                            settledDayLabels.forEach { (label, tl) -> drawText(label, topLeft = tl) }
                        } else {
                            dayLabels(measurer, dates, active, ::x, dayLabelsTop, right = plotRight)
                        }
                        current?.let { i ->
                            val value = samplesByDate[i].second?.let { format(it) + if (unit.isBlank()) "" else " $unit" }
                            callout(measurer, value ?: "No data", calloutDate.format(dates[i]), x(i),
                                samples[i]?.y ?: bottom, plotRight)
                        }
                    }
                },
        )
    }
}

@Composable
fun EmptyChart(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.surfaceHigh.copy(alpha = 0.6f))
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}

@Composable
fun ChartSpacer() = Spacer(Modifier.height(8.dp))
