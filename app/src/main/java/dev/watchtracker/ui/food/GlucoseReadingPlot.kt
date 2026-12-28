package dev.watchtracker.ui.food

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.Meal
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class GlucoseWindow(val from: Instant, val to: Instant) {
    val millis = Duration.between(from, to).toMillis().coerceAtLeast(1L)
    fun position(at: Instant) = (Duration.between(from, at).toMillis().toFloat() / millis).coerceIn(0f, 1f)
}

/** Group only the icons. Each event keeps its original line, time and meal action. */
internal fun glucoseMarkerGroups(
    window: GlucoseWindow, markers: List<Pair<Instant, Meal>>, spacing: Float,
): List<List<Pair<Instant, Meal>>> {
    val groups = mutableListOf<MutableList<Pair<Instant, Meal>>>()
    for (marker in markers.sortedBy { it.first }) {
        val group = groups.lastOrNull()
        if (group == null || window.position(marker.first) - window.position(group.first().first) >= spacing) {
            groups.add(mutableListOf(marker))
        } else group.add(marker)
    }
    return groups
}

/** Only join nearby readings. A gap or conflicting samples leave a break in the stroke.
 * The cutoff is a drawing rule based on the visible sampling interval, never a health threshold. */
internal fun glucoseRuns(points: List<TimedValue>): List<IntRange> {
    if (points.isEmpty()) return emptyList()
    if (points.size == 1) return listOf(0..0)
    val intervals = LongArray(points.lastIndex) { i ->
        Duration.between(points[i].time, points[i + 1].time).toMillis()
    }
    val maxGap = 15 * 60_000L
    val candidates = intervals.filter { it in 1..maxGap }.sorted()
    val cadence = candidates.getOrNull((candidates.size - 1) / 2) ?: 0L
    val limit = minOf(maxGap, cadence + cadence / 2)
    return buildList {
        var start = 0
        for (i in intervals.indices) {
            val conflict = (i > 0 && intervals[i - 1] == 0L) ||
                (i < intervals.lastIndex && intervals[i + 1] == 0L)
            if (conflict || intervals[i] !in 1..limit) {
                add(start..i)
                start = i + 1
            }
        }
        add(start..points.lastIndex)
    }
}

/** Snap outward to quarter hours, with space on each side of a single sample. */
internal fun glucoseWindow(times: List<Instant>, from: Instant, to: Instant, meal: Boolean = false): GlucoseWindow {
    if (times.isEmpty()) return GlucoseWindow(from, to)
    val first = Duration.between(from, times.min()).seconds
    val last = Duration.between(from, times.max()).seconds
    val left = if (meal) 0L else ((first - 300L).coerceAtLeast(0L) / 900L) * 900L
    val right = ((last + 300L + 899L) / 900L) * 900L
    val end = minOf(to, from.plusSeconds(maxOf(right, left + 1800L)))
    return GlucoseWindow(maxOf(from, minOf(from.plusSeconds(left), end.minusSeconds(1800L))), end)
}

@Composable
internal fun GlucoseReadingHeader(
    reading: Double, subtitle: String, mg: Boolean, tint: Color, switch: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth / LocalDensity.current.fontScale < 278.dp
        val value = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(glucoseNumber(reading, mg), Modifier.alignByBaseline(), color = Palette.textPrimary,
                    style = HeadingNumber.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold))
                Text(if (mg) " mg/dL" else " mmol/L", Modifier.alignByBaseline(), color = Palette.textPrimary,
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
        }
        val button = @Composable {
            TextButton(switch) { Text(if (mg) "Use mmol/L" else "Use mg/dL", color = tint, fontWeight = FontWeight.SemiBold) }
        }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                value()
                if (!compact) button()
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, fontWeight = FontWeight.Medium)
            if (compact) button()
        }
    }
}

@Composable
internal fun GlucoseReadingPlot(
    points: List<TimedValue>, selected: TimedValue?, window: GlucoseWindow, tint: Color, mg: Boolean,
    clock: DateTimeFormatter, markers: List<Pair<Instant, Meal>>, previous: List<TimedValue> = emptyList(),
    openMeal: ((Instant, Meal) -> Unit)? = null,
    inspect: (TimedValue) -> Unit,
) {
    if (points.isEmpty()) return
    val grid = Palette.divider
    val muted = Palette.textSecondary
    val surface = Palette.surface
    val bounds = remember(points, previous) {
        val all = points + previous
        val low = all.minOf { it.value }
        val high = all.maxOf { it.value }
        val margin = maxOf((high - low) * .15, .3)
        maxOf(0.0, low - margin) to (high + margin)
    }
    val (low, high) = bounds
    val runs = remember(points) { glucoseRuns(points) }
    val priorRuns = remember(previous) { glucoseRuns(previous) }
    val focus = if (points.size == 1) 0 else selectedGlucoseIndex(points, selected)
    val active by rememberUpdatedState(focus)
    val pick by rememberUpdatedState(inspect)
    val reduce = rememberReduceMotion()
    val reveal = remember(window, reduce) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(reveal) { if (!reduce) reveal.animateTo(1f, tween(380)) }
    // Project timestamps once. A drag should only search sample locations, not rebuild the day.
    val positions = remember(points, window) { FloatArray(points.size) { window.position(points[it].time) } }
    fun nearest(x: Float) {
        val index = nearestGlucosePoint(positions, x)
        if (active != index) pick(points[index])
    }
    val text = MaterialTheme.typography.labelMedium
    val tick = with(LocalDensity.current) { 16.sp.toDp() }
    val iconSize = 26.dp
    val markerSize = if (openMeal == null) iconSize else 48.dp
    val markerHeight = if (markers.isEmpty()) 0.dp else markerSize
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val padding = if (markers.isEmpty()) 7.dp else markerSize / 2
                val width = (maxWidth - padding * 2).coerceAtLeast(1.dp)
                val displayed = remember(window, markers, width) {
                    glucoseMarkerGroups(window, markers, (markerSize + 2.dp) / width)
                }
                displayed.forEach { group ->
                    MealMarker(
                        group, clock, tint, openMeal,
                        Modifier.absoluteOffset(x = width * window.position(group.first().first)).size(markerSize),
                    )
                }
                Spacer(Modifier.fillMaxWidth().padding(horizontal = padding)
                    .padding(top = markerHeight + tick / 2, bottom = tick / 2).height(146.dp)
                    .semantics {
                        contentDescription = "Glucose readings"
                        val index = focus.coerceAtLeast(0)
                        val point = points[index]
                        stateDescription = "${clock.format(point.time)} · ${glucoseNumber(point.value, mg)} " +
                            if (mg) "mg/dL" else "mmol/L"
                        if (points.size > 1) {
                            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..points.lastIndex.toFloat(), points.size - 2)
                            setProgress { value ->
                                val next = value.roundToInt().coerceIn(points.indices)
                                pick(points[next])
                                next != focus
                            }
                        }
                    }
                    .pointerInput(positions) {
                        detectTapGestures { nearest(it.x / size.width.coerceAtLeast(1)) }
                    }
                    .pointerInput(positions) {
                        detectHorizontalDragGestures { change, _ -> nearest(change.position.x / size.width.coerceAtLeast(1)) }
                    }
                    // Moving the cursor should not record the trace, its fills or the comparison again.
                    .drawWithContent {
                        drawContent()
                        val index = active
                        if (index >= 0) {
                            val pos = Offset(size.width * positions[index],
                                size.height * ((high - points[index].value) / (high - low)).toFloat())
                            drawLine(tint.copy(.44f), Offset(pos.x, 0f), Offset(pos.x, size.height), 1.dp.toPx())
                            drawCircle(tint.copy(.17f), 11.dp.toPx(), pos)
                            drawCircle(surface, 7.dp.toPx(), pos)
                            drawCircle(tint, 5.dp.toPx(), pos)
                        }
                    }
                    .graphicsLayer()
                    .drawWithCache {
                        fun location(point: TimedValue, x: Float) = Offset(size.width * x,
                            size.height * ((high - point.value) / (high - low)).toFloat())
                        val samples = points.mapIndexed { index, point -> location(point, positions[index]) }
                        val comparison = previous.map { location(it, window.position(it.time)) }
                        val markerLines = markers.map { (instant, meal) -> window.position(instant) * size.width to meal.tint() }
                        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
                        // Cache paths for the entire reveal and for scrubbing. Never smooth across a gap.
                        fun trace(samples: List<Offset>, range: IntRange, area: Boolean = false) = Path().apply {
                            val first = samples[range.first]
                            moveTo(first.x, first.y)
                            for (i in range.first + 1..range.last) lineTo(samples[i].x, samples[i].y)
                            if (area) {
                                lineTo(samples[range.last].x, size.height)
                                lineTo(first.x, size.height)
                                close()
                            }
                        }
                        val connected = runs.filter { it.first < it.last }
                        val lines = connected.map { trace(samples, it) }
                        val areas = connected.map { trace(samples, it, area = true) }
                        val isolated = runs.filter { it.first == it.last }.map { samples[it.first] }
                        val prior = priorRuns.filter { it.first < it.last }.map { trace(comparison, it) }
                        val priorPoints = priorRuns.filter { it.first == it.last }.map { comparison[it.first] }
                        val trail = Brush.verticalGradient(listOf(tint.copy(.24f), tint.copy(.09f), tint.copy(.01f)))
                        val edge = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val lineStyle = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val oldStyle = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash)
                        val dot = 3.4.dp.toPx()
                        val tickSpacing = 5.dp.toPx()
                        val readingTicks = samples.filterIndexed { i, p ->
                            (i == 0 || p.x - samples[i - 1].x >= tickSpacing) &&
                                (i == samples.lastIndex || samples[i + 1].x - p.x >= tickSpacing)
                        }
                        onDrawBehind {
                            for (i in 0..2) {
                                val y = size.height * i / 2
                                drawLine(grid, Offset(0f, y), Offset(size.width, y), .8.dp.toPx())
                            }
                            for ((x, color) in markerLines) {
                                drawLine(color.copy(.055f), Offset(x, 0f), Offset(x, size.height),
                                    9.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(color.copy(.55f), Offset(x, 0f), Offset(x, size.height),
                                    1.dp.toPx(), pathEffect = dash)
                            }
                            clipRect(left = -dot, right = (size.width + 2 * dot) * reveal.value - dot,
                                top = -dot, bottom = size.height + dot) {
                                areas.forEach { drawPath(it, trail) }
                                prior.forEach { drawPath(it, muted.copy(.74f), style = oldStyle) }
                                priorPoints.forEach { drawCircle(muted.copy(.80f), dot, it) }
                                // Hairlines align with the actual sample times and disappear in dense histories.
                                readingTicks.forEach { pos ->
                                    drawLine(tint.copy(.09f), pos, Offset(pos.x, size.height), 1.dp.toPx())
                                }
                                lines.forEach {
                                    drawPath(it, tint.copy(.07f), style = edge)
                                    drawPath(it, tint, style = lineStyle)
                                }
                                readingTicks.forEach { drawCircle(tint, 1.65.dp.toPx(), it) }
                                isolated.forEach { drawCircle(tint, dot, it) }
                            }
                        }
                    })
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val ticks = if (maxWidth / LocalDensity.current.fontScale < 220.dp) 1 else 2
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (i in 0..ticks) {
                        val offset = window.millis * i / ticks
                        Text(if (previous.isEmpty()) clock.format(window.from.plusMillis(offset)) else "+${offset / 60000} min",
                            style = text, color = muted)
                    }
                }
            }
        }
        Column(Modifier.padding(top = markerHeight).height(146.dp + tick),
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            listOf(high, (high + low) / 2, low).forEach {
                Text(glucoseNumber(it, mg), style = text, color = muted)
            }
        }
    }
}

/** Readings are sorted by time. Different values can have the same timestamp. */
internal fun selectedGlucoseIndex(points: List<TimedValue>, selected: TimedValue?): Int {
    if (selected == null) return -1
    var i = points.binarySearchBy(selected.time) { it.time }
    if (i < 0) return -1
    while (i > 0 && points[i - 1].time == selected.time) i--
    while (i < points.size && points[i].time == selected.time) {
        if (points[i] == selected) return i
        i++
    }
    return -1
}

/** Positions are ordered by time. Resolve ties and duplicate timestamps to the first reading. */
internal fun nearestGlucosePoint(positions: FloatArray, x: Float): Int {
    require(positions.isNotEmpty())
    fun firstAtOrAfter(value: Float): Int {
        var left = 0
        var right = positions.size
        while (left < right) {
            val mid = (left + right) ushr 1
            if (positions[mid] < value) left = mid + 1 else right = mid
        }
        return left
    }
    val next = firstAtOrAfter(x)
    if (next == 0) return 0
    if (next < positions.size && abs(positions[next] - x) < abs(x - positions[next - 1])) return next
    return firstAtOrAfter(positions[next - 1])
}

@Composable
private fun MealMarker(
    group: List<Pair<Instant, Meal>>, clock: DateTimeFormatter, tint: Color,
    openMeal: ((Instant, Meal) -> Unit)?, modifier: Modifier,
) {
    val (time, meal) = group.first()
    val color = if (group.size == 1) meal.tint() else tint
    val titles = remember(group, clock) { group.map { (at, type) -> "${type.label} · ${clock.format(at)}" } }
    val label = if (group.size == 1) titles.first() else "${group.size} meals near ${clock.format(time)}"
    var expanded by remember(group) { mutableStateOf(false) }
    val interaction = if (openMeal == null) Modifier else Modifier.clip(CircleShape).clickable(
        role = Role.Button, onClickLabel = if (group.size == 1) "Review meal readings" else "Choose a meal",
    ) {
        if (group.size == 1) openMeal(time, meal) else expanded = true
    }
    Box(modifier.then(interaction).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(26.dp).background(color.copy(.14f), CircleShape).clearAndSetSemantics {},
            contentAlignment = Alignment.Center) {
            if (group.size == 1) Icon(meal.icon(), null, Modifier.size(17.dp), tint = color)
            else Text(if (group.size > 9) "9+" else group.size.toString(), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, maxLines = 1, color = color)
        }
        if (openMeal != null && expanded) {
            GlassMenu(expanded = true, onDismissRequest = { expanded = false }) {
                group.forEachIndexed { index, (at, type) ->
                    GlassMenuItem(titles[index], { expanded = false; openMeal(at, type) }, icon = type.icon(), iconTint = type.tint())
                }
            }
        }
    }
}
