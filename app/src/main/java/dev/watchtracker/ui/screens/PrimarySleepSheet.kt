package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Scoring combines split sessions, but the hypnogram describes only the longest one.
// Keep the whole-night score and goal separate from this session's stage totals.
internal fun SleepSummary.primarySession(): SleepSummary {
    val length = Duration.between(start, end)
    val spans = stages.sortedBy { it.start }.filter { it.end > start && it.start < end }
    var cursor = start
    val clipped = spans.mapNotNull { span ->
        val from = maxOf(cursor, span.start)
        val until = minOf(end, span.end)
        if (until <= from) return@mapNotNull null
        cursor = until
        span.copy(start = from, end = until)
    }
    val totals = clipped.groupingBy { it.stage }.fold(Duration.ZERO) { total, span -> total + span.duration }
        .ifEmpty { mapOf(SleepStage.SLEEPING to length) }
    val asleep = totals.filterKeys { it != SleepStage.AWAKE }.values.fold(Duration.ZERO, Duration::plus)
    return copy(inBed = length, asleep = asleep, stageTotals = totals, stages = clipped,
        efficiency = asleep.seconds.toDouble() / length.seconds.coerceAtLeast(1L))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrimarySleepSheet(
    day: DayMetrics, days: List<DayMetrics>, zone: ZoneId, raw: RawHealthData?, settings: UserSettings,
    initialSection: String = "SUMMARY", close: () -> Unit,
) {
    val night = day.sleep ?: return
    val sleep = remember(night) { night.primarySession() }
    val history = remember(days, day.date) { days.filter { it.date < day.date }.takeLast(30) }
    val contributors by key(sleep.start, sleep.end) {
        produceState<List<SleepComparison>>(emptyList(), sleep, history, raw, zone) {
            value = withContext(Dispatchers.Default) {
                sleepComparisons(sleep, history.mapNotNull { it.sleep }, raw, zone)
            }
        }
    }
    val startAt = when (initialSection) {
        "STAGES", "STAGES_PRESS" -> 1
        "NEED" -> 2
        "HR", "HRV", "RR", "SPO2", "RR_PRESS" -> 4
        else -> 0
    }
    val list = rememberLazyListState(startAt)
    // A zero-height vitals item can clamp the list back to the stages while data loads.
    // Re-anchor once after measurement, unless the user has already moved the list.
    var pendingAnchor by rememberSaveable(night.start, initialSection) { mutableStateOf(startAt == 1 || startAt == 4) }
    LaunchedEffect(list, pendingAnchor) {
        if (pendingAnchor) {
            snapshotFlow {
                list.isScrollInProgress || list.layoutInfo.visibleItemsInfo.any { it.key == "vitals" && it.size > 0 }
            }.first { it }
            if (!list.isScrollInProgress) list.scrollToItem(startAt)
            pendingAnchor = false
        }
    }
    var needOpen by rememberSaveable(night.start) { mutableStateOf(initialSection == "NEED") }
    val base = Color(0xFF20283C)
    OpenHealthBottomSheet(
        onDismissRequest = close, containerColor = base, contentColor = Color.White,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        NightSheetHeader("Primary sleep", close, sleep.start.atZone(zone).format(DateTimeFormatter.ofPattern("EEE, d MMM")) +
            " · ${sleep.start.formatTime(zone)}", Icons.Outlined.Bedtime)
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item("summary") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SleepSummaryCard(sleep, zone, day)
                    SleepContributors(contributors)
                }
            }
            item("stages") {
                SleepStagesView(sleep, zone, inspectStage = initialSection == "STAGES_PRESS")
            }
            item("need") {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SleepInk.surface)
                    .clickable(role = Role.Button) { needOpen = true }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Sleep goal", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(night.need.formatHm(), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Outlined.ChevronRight, null, tint = SleepInk.textSecondary)
                }
            }
            item("latency") {
                val delay = latency(sleep)?.toMinutes()?.takeIf { it > 0 }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SleepInk.surfaceHigh).padding(16.dp)) {
                    Text("Time to fall asleep", style = MaterialTheme.typography.titleSmall)
                    Text(delay?.let { "$it min" } ?: "No time to sleep recorded",
                        style = MaterialTheme.typography.bodyMedium, color = SleepInk.textSecondary)
                }
            }
            item("vitals") { SleepVitalsCard(day, history, sleep, zone, raw, days, initialSection) }
        }
    }
    if (needOpen) OpenHealthBottomSheet(onDismissRequest = { needOpen = false }, containerColor = base,
        contentColor = Color.White, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        NightSheetHeader("Sleep goal", { needOpen = false }, day.date.format(DateTimeFormatter.ofPattern("EEEE, d MMM")))
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.fillMaxWidth().background(SleepInk.surfaceHigh, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CalculationLine("Nightly goal", night.need.formatHm(), total = true)
                HorizontalDivider(color = SleepInk.track)
                CalculationLine("Total time asleep", night.asleep.formatHm())
                val gap = night.need.toMinutes() - night.asleep.toMinutes()
                when {
                    gap > 0 -> CalculationLine("Short of goal", Duration.ofMinutes(gap).formatHm())
                    gap < 0 -> CalculationLine("Above goal", Duration.ofMinutes(-gap).formatHm())
                }
                CalculationLine("Sleep score", "${night.performance}%", total = true)
                LinearProgressIndicator(progress = { night.performance.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth(), color = SleepInk.accent, trackColor = SleepInk.track)
            }
            Text("Your score is the share of your sleep goal you reached, up to 100%. Catch-up time only affects bedtime estimates.",
                color = SleepInk.textSecondary, style = MaterialTheme.typography.bodyMedium)
            if (night.inBed > sleep.inBed) Text("This total includes all qualifying sleep sessions for the night.",
                color = SleepInk.textSecondary, style = MaterialTheme.typography.bodyMedium)
            SleepResources(settings)
        }
    }
}
