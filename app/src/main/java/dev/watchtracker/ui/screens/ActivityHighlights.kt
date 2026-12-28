package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.size
import dev.watchtracker.ui.components.PairAction
import dev.watchtracker.ui.components.ActionPair
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.fadingEdges
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.*
import dev.watchtracker.domain.workout.CardioFitness
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.RouteMath
import dev.watchtracker.domain.workout.Split
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.*
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Only distinct, unambiguous samples after this workout and before any subsequent activity. */
internal fun postWorkoutPulse(
    end: Instant, samples: List<HrSample>, workouts: List<WorkoutSummary>,
): List<HrSample> {
    val cutoff = workouts.filter { it.end > end }.minOfOrNull { it.start }
    val until = end.plusSeconds(120)
    return samples.asSequence()
        .filter { it.bpm > 0 && it.time in end..until && (cutoff == null || it.time < cutoff) }
        .distinct().groupBy { it.time }.values.mapNotNull { it.singleOrNull() }.sortedBy { it.time }
}

internal fun activitySplits(row: WorkoutSummary, session: CardioSession, splitM: Double = 1000.0): List<Split> {
    // toCardio supplies ordered pulse samples. Seek once per lap, including duplicate timestamps.
    val samples = session.heartRate
    fun meanPulse(start: Instant, end: Instant): Int? {
        var lo = 0
        var hi = samples.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (samples[mid].time < start) lo = mid + 1 else hi = mid
        }
        val first = lo
        var sum = 0L
        while (lo < samples.size && samples[lo].time < end) sum += samples[lo++].bpm
        return if (lo == first) null else (sum.toDouble() / (lo - first)).roundToInt()
    }
    val laps = row.source?.laps.orEmpty().sortedBy { it.start }.mapNotNull { lap ->
        val distance = lap.distanceM?.takeIf { it.isFinite() && it > 0 } ?: return@mapNotNull null
        if (lap.end <= lap.start || lap.start < row.start || lap.end > row.end) return@mapNotNull null
        Split(0, distance, Duration.between(lap.start, lap.end).toMillis() / 1000.0,
            meanPulse(lap.start, lap.end), 0.0)
    }
    if (laps.isNotEmpty()) return laps.mapIndexed { i, lap -> lap.copy(index = i + 1) }
    return if (session.routeTimed && session.route.size >= 2) RouteMath.splits(session.route, session.heartRate, splitM) else emptyList()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityHighlights(
    row: WorkoutSummary, session: CardioSession, day: DayMetrics, samples: List<HrSample>, maxHr: Int, zone: ZoneId,
    initialIndex: Int = 0, initialTitleAction: String? = null, onTitle: (suspend (String) -> Unit)? = null,
    subject: String? = null, preview: Boolean = false, nearby: List<WorkoutSummary> = day.workouts,
    close: () -> Unit, more: () -> Unit,
) {
    val scale = day.heartZones ?: HeartZones.maximum(maxHr)
    val curve = remember(session) { CardioFitness.hrCurve(session.heartRate, session.start) }
    val zones = remember(session, scale) {
        CardioFitness.timeInZones(session.heartRate, scale, session.end)
    }
    val unit = dev.watchtracker.ui.workout.distanceUnit()
    val splits = remember(row, session, unit) { activitySplits(row, session, unit.metres) }
    val after = remember(samples, row.end, nearby) { postWorkoutPulse(row.end, samples, nearby) }
    val load = remember(day, row, maxHr, zone, session) {
        if (session.heartRate.isEmpty() || row.start.atZone(zone).toLocalDate() != row.end.atZone(zone).toLocalDate()) null
        else CardioLoad.workoutLoad(day, row, maxHr)
    }
    val color = session.type.theme().fill
    val list = rememberLazyListState(initialIndex)
    OpenHealthBottomSheet(
        onDismissRequest = close, containerColor = Palette.background, contentColor = Palette.textPrimary,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(session.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(row.start.atZone(zone).format(DateTimeFormatter.ofPattern("EEE, d MMM")) +
                    " · ${row.start.formatTime(zone)} – ${row.end.formatTime(zone)}",
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (onTitle == null) GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close activity") }
            else ActionPair {
                ActivityTitleActions(session.shareCard(unit), initialTitleAction, onTitle)
                PairAction("Close activity", close) { Icon(Icons.Outlined.Close, null, Modifier.size(23.dp), tint = Palette.textPrimary) }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).navigationBarsPadding().fadingEdges(list, 22.dp), state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("summary") {
                SoftCard {
                    row.strain?.let { HighlightRow("Activity strain", it.oneDecimal()) }
                    HighlightRow("Duration", clock(row.duration))
                    if (session.totalDistanceM > 0) HighlightRow("Distance", unit.formatKm(session.totalDistanceM / 1000))
                    if (session.type.usesPace) session.paceSecPerKm?.let { HighlightRow("Pace", "${paceText(unit.pace(it))} / ${unit.symbol}") }
                    row.source?.totalKcal?.let { HighlightRow("Energy", "${it.roundToInt()} kcal") }
                    (row.avgHr ?: session.avgHr)?.let { HighlightRow("Average heart rate", "$it bpm") }
                }
            }
            item("impact") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (load != null) SoftCard {
                        Text("Cardio impact", style = MaterialTheme.typography.titleMedium)
                        HighlightRow("Workout load", load.oneDecimal())
                        val total = CardioLoad.dayLoad(day)
                        if (total != null && total > 0 && load in 0.0..total) {
                            val fraction = (load / total).toFloat()
                            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(7.dp),
                                color = color, trackColor = Palette.track)
                            Text("${(fraction * 100).roundToInt()}% of this day’s load", Modifier.padding(top = 6.dp),
                                color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    ActivityEffort(row, subject, preview || LocalTodayPreview.current != null || LocalManualActivityPreview.current,
                        initialEditor = initialTitleAction == "activityeffort")
                }
            }
            item("pulse") {
                if (curve.size >= 2) SoftCard {
                    var index by remember(curve) { mutableIntStateOf(curve.lastIndex) }
                    Text("Heart rate", style = MaterialTheme.typography.titleMedium)
                    (row.avgHr ?: session.avgHr)?.let { Text("$it bpm average", color = Palette.textSecondary) }
                    val (minutes, bpm) = curve[index]
                    val zoneLabel = scale.index(bpm)?.let { " · Zone ${it + 1}" }.orEmpty()
                    val bucket = if (curve.size < session.heartRate.size) " avg" else ""
                    Text("${session.start.plusSeconds((minutes * 60).roundToInt().toLong()).formatTime(zone)} · $bpm bpm$bucket$zoneLabel",
                        color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                    LineChart(remember(curve) { curve.map { it.first to it.second.toDouble() } }, color,
                        dots = false, average = false, selected = index, select = { index = it },
                        zoneColor = { value -> scale.index(value.roundToInt())?.let { zoneColors[it] } ?: color },
                        xLabel = { session.start.plusSeconds((it * 60).toLong()).formatTime(zone) },
                        yLabel = { it.roundToInt().toString() })
                }
            }
            item("zones") {
                if (zones.sum() > 0) SoftCard {
                    CardTitle("Heart rate zones", "Time in each recorded zone")
                    Spacer(Modifier.height(12.dp))
                    ZoneRows(zones, scale = scale)
                }
            }
            item("splits") {
                if (splits.isNotEmpty()) SoftCard {
                    CardTitle("Splits", if (session.type.usesPace) "Pace per ${unit.symbol} · Average bpm" else "Speed · Average bpm")
                    Spacer(Modifier.height(12.dp))
                    SplitBars(splits, FitInk.cardio, session.type.usesPace)
                }
            }
            item("after") {
                if (after.size > 1) SoftCard {
                    val change = after.last().bpm - after.first().bpm
                    val sign = if (change > 0) "+" else ""
                    val points = remember(after, row.end) {
                        after.map { Duration.between(row.end, it.time).toMillis() / 1000.0 to it.bpm.toDouble() }
                    }
                    var index by remember(points) { mutableIntStateOf(points.lastIndex) }
                    Text("Heart rate after exercise", style = MaterialTheme.typography.titleMedium)
                    HighlightRow("${after.first().bpm} → ${after.last().bpm} bpm", "$sign$change bpm")
                    Text("${points.first().first.roundToInt()}–${points.last().first.roundToInt()}s after finish · ${after.size} readings",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    LineChart(points, FitInk.cardio, average = false, selected = index, select = { index = it },
                        xLabel = { "${it.roundToInt()}s" }, yLabel = { it.roundToInt().toString() })
                    Text("${points[index].first.roundToInt()}s · ${after[index].bpm} bpm",
                        style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                }
            }
            item("full") { dev.watchtracker.ui.onboarding.BigButton("View full activity", more) }
        }
    }
}

@Composable
private fun HighlightRow(name: String, value: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        if (maxWidth / LocalDensity.current.fontScale < 235.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Text(value, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(name, Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            Text(value, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
        }
    }
}
