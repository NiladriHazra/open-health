package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.endPoint
import androidx.compose.ui.graphics.drawscope.clipPath
import dev.watchtracker.ui.components.lineShadow
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.drawText
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.workout.ManualActivity
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Prefer detailed source records when the main history also contains the same workout. */
internal fun withCachedActivities(live: List<CardioSession>, history: List<CardioSession>): List<CardioSession> {
    val starts = live.map { it.start.epochSecond }.sorted()
    val ids = live.mapTo(mutableSetOf()) { it.id }
    val older = history.filter { candidate ->
        val time = candidate.start.epochSecond
        val position = starts.binarySearch(time)
        if (position >= 0 || !ids.add(candidate.id)) false else {
            val next = -position - 1
            (next == 0 || time - starts[next - 1] > 180) && (next == starts.size || starts[next] - time > 180)
        }
    }
    return (live + older).sortedByDescending { it.start }
}

internal enum class SummaryMetric(val label: String) {
    TIME("Active duration"), DISTANCE("Distance"), ELEVATION("Elevation");
    val icon get() = when (this) {
        TIME -> Icons.Outlined.Timer
        DISTANCE -> Icons.Outlined.Place
        ELEVATION -> Icons.Outlined.Terrain
    }
    fun format(value: Double, unit: DistanceUnit): String = when (this) {
        TIME -> when {
            value < 60 -> "${value.toLong()}s"
            value < 3600 -> "${value.toLong() / 60}m"
            else -> "${value.toLong() / 3600}h ${value.toLong() / 60 % 60}m"
        }
        DISTANCE -> unit.formatKm(value / 1000, 1)
        ELEVATION -> if (unit == DistanceUnit.MILES) "${(value / .3048).roundToInt()} ft" else "${value.roundToInt()} m"
    }
}

internal enum class SummarySource { LIFT, CARDIO, MANUAL }
internal data class SummaryRow(
    val source: SummarySource, val id: String, val type: String, val title: String, val at: LocalDateTime,
    val seconds: Long, val distance: Double? = null, val climb: Double? = null,
) {
    fun amount(metric: SummaryMetric): Double? = when (metric) {
        SummaryMetric.TIME -> seconds.toDouble()
        SummaryMetric.DISTANCE -> distance
        SummaryMetric.ELEVATION -> climb
    }?.takeIf { it.isFinite() && it >= 0 }
}

internal fun summaryRows(
    lifts: List<StrengthSession>, cardio: List<CardioSession>, manual: List<ManualActivity>, zone: ZoneId,
): List<SummaryRow> = buildList<SummaryRow> {
    lifts.forEach { s ->
        s.activeDuration?.let { add(SummaryRow(SummarySource.LIFT, s.id.toString(), "Strength training", s.name,
            s.start.atZone(zone).toLocalDateTime(), it.seconds)) }
    }
    cardio.forEach { s ->
        add(SummaryRow(SummarySource.CARDIO, s.id, s.type.label, s.title, s.start.atZone(zone).toLocalDateTime(),
            s.duration.seconds, s.totalDistanceM.takeIf { it > 0 || s.distanceM == 0.0 }, s.elevationGainM))
    }
    manual.forEach { s ->
        add(SummaryRow(SummarySource.MANUAL, s.id, s.type, s.title, s.start.atZone(zone).toLocalDateTime(),
            s.minutes * 60L, s.distance?.times(if (s.miles) 1609.344 else 1000.0)))
    }
}.filter { it.seconds >= 0 }.sortedByDescending { it.at }

internal fun accumulated(rows: List<SummaryRow>, metric: SummaryMetric, start: LocalDate, size: Int): List<Double> {
    val daily = DoubleArray(size)
    var found = false
    for (row in rows) {
        val offset = row.at.toLocalDate().toEpochDay() - start.toEpochDay()
        if (offset !in 0L until size.toLong()) continue
        val value = row.amount(metric) ?: continue
        found = true
        daily[offset.toInt()] += value
    }
    if (!found) return emptyList()
    var sum = 0.0
    return daily.map { sum += it; sum }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivitySummarySheet(
    rows: List<SummaryRow>, latest: LocalDate, close: () -> Unit, open: (SummaryRow) -> Unit,
    preview: Boolean = false, initial: SummaryMetric = SummaryMetric.TIME,
    filter: SummaryMetric? = null, startAtList: Boolean = false, firstSynced: LocalDate? = null,
) {
    var period by rememberHistoryPeriod(latest)
    var metric by rememberSaveable { mutableStateOf(initial) }
    var editing by rememberSaveable { mutableStateOf(filter) }
    var logged by rememberSaveable { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf<String?>(null) }
    val unit = distanceUnit()
    val first = minOf(firstSynced ?: latest, rows.lastOrNull()?.at?.toLocalDate() ?: latest, latest)
    val earliest = minOf(first, latest.minusDays(364))
    val priorStart = period.start.minusDays(period.span.days)
    val ensure = LocalEnsureDays.current
    LaunchedEffect(priorStart, preview) {
        if (!preview) ensure(historyDaysNeeded(priorStart, LocalDate.now()))
    }
    val eligible = remember(rows, metric) { rows.filter { it.amount(metric) != null } }
    val types = remember(eligible) { eligible.map { it.type }.distinct() }
    val selected = remember(eligible, kind) { eligible.filter { kind == null || it.type == kind } }
    val history = remember(selected, period) { selected.filter { it.at.toLocalDate() in period.start..period.end }.groupBy { YearMonth.from(it.at) } }
    val series = remember(selected, metric, period) { accumulated(selected, metric, period.start, period.span.days.toInt()) }
    val previous = remember(selected, metric, period, first) {
        if (priorStart < first) emptyList() else accumulated(selected, metric, priorStart, period.span.days.toInt())
    }
    val state = rememberLazyListState(if (startAtList) 1 else 0)
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background, contentColor = Palette.textPrimary, toBottomEdge = true) {
        val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxWidth().fillMaxHeight(.93f)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.BarChart, null, tint = Palette.textSecondary)
                Text("Activity summary", Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium)
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close summary") }
            }
            LazyColumn(Modifier.fillMaxWidth(), state = state, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = foot + 18.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                item("chart") {
                    SoftCard(shape = RoundedCornerShape(22.dp), padding = 12.dp) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            listOf(series to period.end, previous to period.start.minusDays(1)).forEachIndexed { i, (values, end) ->
                                Column(Modifier.weight(1f), horizontalAlignment = if (i==0) Alignment.Start else Alignment.End) {
                                    Text(values.lastOrNull()?.let { metric.format(it, unit) } ?: "—",
                                        style = headingStyle(if (i==0) 30.sp else 19.sp), color = if (i==0) Palette.textPrimary else Palette.textSecondary)
                                    Text(end.format(DateTimeFormatter.ofPattern("d MMM yyyy")), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                }
                            }
                        }
                        LazyRow(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item { GlassIconButton({ editing = metric }) {
                                Icon(metric.icon, "Filter by ${metric.label}", tint = Palette.textPrimary)
                            } }
                            items(listOf<String?>(null) + types) { option ->
                                val on = kind == option
                                Text(option ?: "All", Modifier.clip(CircleShape).background(if (on) Palette.textPrimary else Palette.background)
                                    .selectable(on, role = Role.Tab) { kind = option }.padding(horizontal = 14.dp, vertical = 12.dp),
                                    style = MaterialTheme.typography.labelMedium, color = if (on) Palette.background else Palette.textPrimary)
                            }
                        }
                        if (series.isEmpty() && previous.isEmpty()) {
                            Text("No ${metric.label.lowercase()} recorded for this period.", Modifier.padding(vertical = 28.dp), color = Palette.textSecondary)
                        } else SummaryGraph(series, previous, Modifier.fillMaxWidth().height(178.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            listOf(period.start, period.start.plusDays(period.span.days / 2), period.end).forEach {
                                Text(it.format(DateTimeFormatter.ofPattern("d MMM")), style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                            }
                        }
                        if (priorStart < first) Text(
                            if (period.start < first) "Showing available history from ${first.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}."
                            else "Previous period unavailable.",
                            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        Spacer(Modifier.height(12.dp))
                        HistoryPeriodControls(period, earliest, latest, HistoryColors()) { period = it }
                    }
                }
                item("history") {
                    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Activity history", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        GlassIconButton({ logged = "" }) { Icon(Icons.Outlined.Add, "Log activity") }
                    }
                    if (history.isEmpty()) Text("No matching activities", color = Palette.textSecondary)
                }
                history.forEach { (month, entries) ->
                    item { Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")).uppercase(), Modifier.padding(start = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary) }
                    // A month shares one card, so a long history reads as a few cards instead of dozens.
                    item { SoftCard(padding = 0.dp) { Column(Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) {
                        entries.forEachIndexed { i, row ->
                            if (i > 0) RowDivider()
                            ActivityLine(row, row.at.format(DateTimeFormatter.ofPattern("EEE d MMM · h:mm a"))) {
                                if (row.source == SummarySource.MANUAL) logged = row.id else open(row)
                            }
                        }
                    } } }
                }
            }
        }
    }
    logged?.let {
        ManualActivitySheet(onDismiss = { logged = null }, preview = preview, selectedId = it, date = period.end)
    }
    editing?.let { choice ->
        OpenHealthBottomSheet(onDismissRequest = { editing = null }, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
            containerColor = Palette.background, contentColor = Palette.textPrimary) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    GlassIconButton({ editing = null }) { Icon(Icons.Outlined.Close, "Cancel filter") }
                    Text("Filter by", Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
                }
                SummaryMetric.entries.forEach { item ->
                    val on = choice == item
                    val shape = RoundedCornerShape(18.dp)
                    Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
                        .then(if (on) Modifier.border(1.dp, Palette.accent, shape) else Modifier)
                        .selectable(on, role = Role.RadioButton) { editing = item }.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(item.icon, null)
                        Text(item.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        if (on) Icon(Icons.Outlined.Check, null)
                    }
                }
                Spacer(Modifier.height(5.dp))
                Button({ if (metric != choice) kind = null; metric = choice; editing = null },
                    Modifier.ownRow().heightIn(min = 42.dp)) {
                    Text("Filter by “${choice.label}”")
                }
            }
        }
    }
}

@Composable
internal fun SummaryGraph(
    current: List<Double>, previous: List<Double>, modifier: Modifier, axis: ((Double) -> String)? = null,
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = Palette.textMuted)
    val muted = Palette.textMuted
    val hot = Color(0xFFF4587F)
    val amber = Color(0xFFFFAF38)
    androidx.compose.foundation.layout.Spacer(modifier.drawWithCache {
        val max = maxOf(current.lastOrNull() ?: 0.0, previous.lastOrNull() ?: 0.0, 1.0)
        val marks = axis?.let { format -> listOf(1.0, .5, 0.0).map { it to measurer.measure(format(max * it), label) } }.orEmpty()
        val gutter = if (marks.isEmpty()) 12.dp.toPx() else marks.maxOf { it.second.size.width } + 14.dp.toPx()
        val right = (size.width - gutter).coerceAtLeast(1f)
        val top = 12.dp.toPx()
        val bottom = size.height - 4.dp.toPx()
        fun at(i: Int, value: Double, count: Int) = Offset((i + 1) * right / count, bottom - (value / max).toFloat() * (bottom - top))
        fun trace(values: List<Double>) = Path().apply {
            moveTo(0f, bottom)
            values.forEachIndexed { i, value -> at(i, value, values.size).let { lineTo(it.x, it.y) } }
        }
        val before = trace(previous)
        val now = trace(current)
        val area = Path().apply { addPath(now); lineTo(right, bottom); lineTo(0f, bottom); close() }
        val threads = Path().apply { var x = 0f; while (x < right) { moveTo(x, top); lineTo(x, bottom); x += 4.dp.toPx() } }
        val ink = Brush.horizontalGradient(listOf(amber, hot), startX = 0f, endX = right)
        val fill = Brush.verticalGradient(listOf(hot.copy(alpha = .13f), hot.copy(alpha = 0f)), startY = top, endY = bottom)
        val stroke = Stroke(2.4.dp.toPx(), join = StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        onDrawBehind {
            marks.forEach { (share, text) ->
                val y = bottom - share.toFloat() * (bottom - top)
                drawText(text, topLeft = Offset(size.width - text.size.width, (y - text.size.height / 2).coerceIn(0f, size.height - text.size.height)))
            }
            if (previous.isNotEmpty()) {
                drawPath(before, muted.copy(alpha = .55f), style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
            }
            if (current.isNotEmpty()) {
                drawPath(area, fill)
                clipPath(area) { drawPath(threads, hot.copy(alpha = .12f), style = Stroke(1.dp.toPx())) }
                lineShadow(now)
                drawPath(now, ink, style = stroke)
                endPoint(hot, at(current.lastIndex, current.last(), current.size), 1.15f)
            }
        }
    })
}
