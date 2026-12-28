package dev.watchtracker.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import dev.watchtracker.data.journal.EnergyCheckIn
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.HrSample
import androidx.compose.ui.text.style.TextAlign
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.layoutLaneChips
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import kotlin.math.roundToInt

@Composable
internal fun EnergyDayTimeline(
    events: List<EnergyEvent>, clock: EnergyClock, samples: List<HrSample>,
    checks: List<EnergyCheckIn>, edit: (EnergyCheckIn?) -> Unit,
) {
    val day = clock.day
    val zone = clock.zone
    val sorted = remember(events) { events.sortedBy { it.start } }
    val grid = Palette.textMuted.copy(.24f)
    val tint = if (Palette.isDark) Color(0xFF7BE2CB) else Color(0xFF137F70)
    val ink = Palette.textPrimary
    val base = Palette.surface
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val hours = when {
            maxWidth >= 350.dp * scale -> 6
            maxWidth >= 220.dp * scale -> 12
            else -> 24
        }
        val axis = remember(sorted, day, zone, hours, checks.firstOrNull()?.at) {
            val earliest = listOfNotNull(sorted.firstOrNull()?.start, checks.firstOrNull()?.at).minOrNull()
            energyAxis(day, zone, earliest ?: day.atStartOfDay(zone).toInstant(), hours)
        }
        val segments = remember(axis, samples) { axis.pulseSegments(samples) }
        val pulse = remember(segments) { segments.flatten() }
        val low = remember(pulse) { pulse.minOfOrNull { it.bpm } }
        val high = remember(pulse) { pulse.maxOfOrNull { it.bpm } }
        val positions = remember(axis, sorted) { sorted.map { axis.position(it.start) to axis.position(it.end) } }
        val gutter = if ((low != high || checks.isNotEmpty()) && maxWidth > 260.dp * scale) 30.dp * scale else 0.dp
        val plot = maxWidth - gutter
        val chips = remember(plot, positions, sorted) {
            val lane = positions.map { (start, end) ->
                val mid = plot.value * (start + end) / 2
                (mid - 11f).coerceAtLeast(0f) to mid
            }
            layoutLaneChips(lane, sorted.map { it.label }, { 22f }, gap = 2f, maxX = plot.value, slack = 4f)
        }
        var selected by remember(axis, pulse) { mutableIntStateOf(-1) }
        var ratingTime by remember(axis, checks) { mutableStateOf<Instant?>(null) }
        val point = pulse.getOrNull(selected)
        val reading = when {
            point != null -> "${point.bpm} bpm · ${clock.reading(point.time)}"
            low == null -> ""
            low == high -> "$low bpm"
            else -> "$low – $high bpm"
        }
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when {
                    checks.isNotEmpty() -> "Your ratings · 1–5"
                    pulse.isNotEmpty() -> "Heart rate"
                    sorted.isNotEmpty() -> "Activity timeline"
                    else -> "Your energy"
                }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = ink)
                TextButton({ edit(null) }) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp), tint = Palette.accent)
                    Text("Check in", Modifier.padding(start = 4.dp), color = Palette.accent, style = MaterialTheme.typography.titleMedium)
                }
            }
            if (checks.isEmpty() && sorted.isEmpty() && pulse.isEmpty()) {
                Text("Rate how you feel from 1 to 5.", color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            if (checks.isNotEmpty()) {
                EnergyRatingPlot(checks, axis, clock, gutter, edit,
                    pulseTime = { pulse.getOrNull(selected)?.time },
                    onInspect = { time -> selected = -1; ratingTime = time })
            }
            if (pulse.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (checks.isNotEmpty()) Text("Heart rate", style = MaterialTheme.typography.titleMedium, color = ink)
                Text(reading, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = tint,
                    textAlign = if (checks.isEmpty()) TextAlign.Start else TextAlign.End)
            }
            if (sorted.isNotEmpty()) Box(Modifier.fillMaxWidth().height(26.dp)) {
                chips.forEach { chip ->
                    val event = sorted[chip.first]
                    if (chip.count > 1) {
                        Text("+${chip.count}", Modifier.absoluteOffset(x = chip.x.dp),
                            style = MaterialTheme.typography.labelSmall, color = event.ink)
                    } else {
                        Icon(event.icon, null, Modifier.absoluteOffset(x = chip.x.dp).size(22.dp), tint = event.ink)
                    }
                }
            }
            val inspect = if (pulse.isEmpty()) Modifier else Modifier
                .pointerInput(pulse, axis, checks) {
                    detectTapGestures { p ->
                        ratingTime = null
                        val next = axis.closestPulse(pulse, p.x / size.width)
                        selected = if (selected == next) -1 else next
                    }
                }
                .pointerInput(pulse, axis, checks) {
                    detectHorizontalDragGestures(
                        onDragStart = { ratingTime = null; selected = axis.closestPulse(pulse, it.x / size.width) },
                        onHorizontalDrag = { change, _ -> selected = axis.closestPulse(pulse, change.position.x / size.width) },
                    )
                }
                .semantics {
                    contentDescription = "Heart rate, $reading"
                    customActions = buildList {
                        if (selected < pulse.lastIndex) add(CustomAccessibilityAction("Next reading") { ratingTime = null; selected++; true })
                        if (selected > 0) add(CustomAccessibilityAction("Previous reading") { selected--; true })
                        if (selected >= 0) add(CustomAccessibilityAction("Show range") { selected = -1; true })
                    }
                }
            Box(Modifier.fillMaxWidth().height(when {
                pulse.isEmpty() -> if (checks.isEmpty()) 64.dp else 32.dp
                checks.isNotEmpty() -> 90.dp
                else -> 155.dp
            })) {
                if (gutter > 0.dp && low != null && high != null && low != high) {
                    Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.SpaceBetween) {
                        val labels = if (high - low > 1) listOf(high, (high + low) / 2, low) else listOf(high, low)
                        for (value in labels) Text(value.toString(), style = MaterialTheme.typography.labelSmall,
                            color = Palette.textSecondary)
                    }
                }
                fun position(sample: HrSample, size: Size): Offset {
                    val fraction = if (low == null || high == null || low == high) .5f
                        else (sample.bpm - low).toFloat() / (high - low)
                    return Offset(axis.position(sample.time) * size.width, size.height * (.9f - .8f * fraction))
                }
                Spacer(Modifier.matchParentSize().padding(end = gutter).then(inspect).grain(.045f).drawWithCache {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    val line = Stroke(1.65.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val paths = segments.filter { it.size >= 2 }.map { group ->
                        val trace = Path().apply {
                            for ((index, sample) in group.withIndex()) {
                                val p = position(sample, size)
                                if (index == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                            }
                        }
                        val area = Path().apply {
                            addPath(trace)
                            lineTo(position(group.last(), size).x, size.height)
                            lineTo(position(group.first(), size).x, size.height)
                            close()
                        }
                        trace to area
                    }
                    val wash = Brush.verticalGradient(listOf(tint.copy(.24f), tint.copy(.025f)))
                    onDrawBehind {
                        for (tick in axis.ticks) {
                            val x = axis.position(tick) * size.width
                            drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                        }
                        if (pulse.isNotEmpty()) for (i in 0..4) {
                            val y = size.height * (.1f + .2f * i)
                            drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
                        }
                        sorted.forEachIndexed { i, event ->
                            val (start, end) = positions[i]
                            if (end <= start) return@forEachIndexed
                            val left = start * size.width
                            val width = (end - start) * size.width
                            val color = event.ink
                            drawRect(Brush.verticalGradient(listOf(color.copy(.18f), color.copy(.04f))),
                                Offset(left, 0f), Size(width, size.height))
                            drawRect(color, Offset(left, 0f), Size(width.coerceAtLeast(1.dp.toPx()), 2.dp.toPx()))
                        }
                        for ((trace, area) in paths) {
                            drawPath(area, wash)
                            drawPath(trace, tint, style = line)
                        }
                        for (segment in segments) if (segment.size == 1)
                            drawCircle(tint, 2.dp.toPx(), position(segment.single(), size))
                    }
                })
                Canvas(Modifier.matchParentSize().padding(end = gutter)) {
                    // The time guide can cross a gap. A dot always requires a recorded pulse.
                    val at = point?.time ?: ratingTime ?: return@Canvas
                    val x = axis.position(at) * size.width
                    drawLine(ink.copy(.52f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                    if (point != null) {
                        val focus = position(point, size)
                        drawCircle(base, 6.dp.toPx(), focus)
                        drawCircle(tint, 4.dp.toPx(), focus)
                    }
                }
            }
            Layout(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = gutter), content = {
                axis.ticks.forEach { tick ->
                    Text(clock.reading(tick, tick = true), style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                }
            }) { labels, constraints ->
                val width = constraints.maxWidth
                val items = labels.map { it.measure(constraints.copy(minWidth = 0, maxWidth = width / 2)) }
                layout(width, items.maxOf { it.height }) {
                    var previous = -1
                    items.forEachIndexed { index, label ->
                        val x = (width * axis.position(axis.ticks[index])).roundToInt()
                        val left = (x - label.width / 2).coerceIn(0, width - label.width)
                        if (index == items.lastIndex || index == 0 ||
                            left > previous && left + label.width + 4.dp.roundToPx() <= width - items.last().width) {
                            label.place(left, 0)
                            previous = left + label.width + 4.dp.roundToPx()
                        }
                    }
                }
            }
        }
    }
}
