package dev.watchtracker.ui.food

import androidx.compose.material.icons.outlined.WaterDrop
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.TrendBars
import dev.watchtracker.ui.components.TrendSparkline
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.sqrt

internal data class GlucoseSummary(
    val morning: Double?, val mean: Double, val variability: Double?,
    val count: Int, val morningCount: Int,
)

/** Health Connect samples in mmol/L. Never impute missed days or infer fasting from clock time. */
internal fun glucoseHistory(
    readings: List<TimedValue>, date: LocalDate, zone: ZoneId,
): Map<LocalDate, GlucoseSummary> {
    val start = date.minusDays(89).atStartOfDay(zone).toInstant()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    return readings.asSequence()
        .filter { it.time >= start && it.time < end && it.value.isFinite() && it.value >= 0 }
        .distinct()
        .groupBy { it.time.atZone(zone).toLocalDate() }
        .mapValues { (_, samples) ->
            val mean = samples.sumOf { it.value } / samples.size
            val morningSamples = samples.filter { it.time.atZone(zone).hour in 6..11 }
            val morning = morningSamples
                .takeIf { it.isNotEmpty() }?.let { values -> values.sumOf { it.value } / values.size }
            val variability = if (mean > 0 && samples.size >= 2) {
                val variance = samples.sumOf { (it.value - mean) * (it.value - mean) } / samples.size
                100 * sqrt(variance) / mean
            } else null
            GlucoseSummary(morning, mean, variability, samples.size, morningSamples.size)
        }
}

private enum class GlucoseMetric(
    val title: String, val explanation: String, val tint: Color, val value: (GlucoseSummary) -> Double?,
) {
    Morning("Morning glucose", "Average from 6 AM to noon, including any meals.",
        Color(0xFFD48938), GlucoseSummary::morning),
    Average("Average glucose", "Average of all readings that day. Gaps stay blank.",
        Color(0xFF519CDB), GlucoseSummary::mean),
    Variation("Glucose variability", "Standard deviation as a percentage of the daily mean. Needs at least two readings.",
        Color(0xFF9481E8), GlucoseSummary::variability);

    fun unit(mg: Boolean) = if (this == Variation) "%" else if (mg) "mg/dL" else "mmol/L"
    fun format(value: Double, mg: Boolean) = if (this == Variation) foodTrendNumber(value) else glucoseNumber(value, mg)
    fun sampleCount(summary: GlucoseSummary): String {
        val count = if (this == Morning) summary.morningCount else summary.count
        return if (count == 1) "1 reading" else "$count readings"
    }
}

@Composable
internal fun GlucoseTrends(
    date: LocalDate, zone: ZoneId, readings: List<TimedValue>, displayMg: MutableState<Boolean>,
    ensureDays: ((Int) -> Unit)? = null, onDay: (LocalDate) -> Unit,
) {
    var selected by rememberSaveable(date) { mutableStateOf<GlucoseMetric?>(null) }
    // A continuous monitor can report tens of thousands of samples per quarter.
    var days by remember(readings, date, zone) { mutableStateOf<Map<LocalDate, GlucoseSummary>?>(null) }
    LaunchedEffect(readings, date, zone) {
        days = withContext(Dispatchers.Default) { glucoseHistory(readings, date, zone) }
    }
    val history = days
    val mg = displayMg.value
    val unread = if (history == null) emptyList() else GlucoseMetric.entries.filter { history[date]?.let(it.value) == null }
    if (unread.isNotEmpty()) dev.watchtracker.ui.components.MissingReadings(
        unread.map { it.title }, if (history?.get(date) == null) "No readings this day" else "Not enough readings this day",
        icon = androidx.compose.material.icons.Icons.Outlined.WaterDrop,
    ) { selected = unread.first() }
    GlucoseMetric.entries.filterNot { it in unread }.forEach { metric ->
        val week = remember(date, history, metric) {
            (6L downTo 0L).map { history?.get(date.minusDays(it))?.let(metric.value) }
        }
        val amount = week.last()
        Row(Modifier.fillMaxWidth().softCard()
            .clickable(role = Role.Button) { selected = metric }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(metric.title, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Text(when {
                    history == null -> "…"
                    amount == null -> "No data"
                    else -> "${metric.format(amount, mg)} ${metric.unit(mg)}"
                }, style = HeadingNumber.copy(fontSize = 22.sp), color = Palette.textPrimary)
                if (amount != null && history != null) Text(metric.sampleCount(history.getValue(date)),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                else if (history != null) Text(when {
                    history[date] == null -> "No readings this day"
                    metric == GlucoseMetric.Morning -> "No morning readings"
                    else -> "Not enough data"
                }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            if (week.any { it != null }) TrendSparkline(week, metric.tint, Modifier.width(84.dp).height(42.dp))
            dev.watchtracker.ui.components.CardArrow()
        }
    }
    selected?.let { metric ->
        GlucoseHistorySheet(metric, history, date, zone, displayMg, ensureDays, close = { selected = null }) {
            selected = null
            onDay(it)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GlucoseHistorySheet(
    metric: GlucoseMetric, history: Map<LocalDate, GlucoseSummary>?, date: LocalDate, zone: ZoneId,
    displayMg: MutableState<Boolean>, ensureDays: ((Int) -> Unit)?, close: () -> Unit, onDay: (LocalDate) -> Unit,
) {
    var window by rememberSaveable(date, metric) { mutableIntStateOf(0) }
    val span = listOf(7, 30, 90)[window]
    val mg = displayMg.value
    val unit = metric.unit(mg)
    LaunchedEffect(span, date, zone) {
        val required = span + ChronoUnit.DAYS.between(date, LocalDate.now(zone)).toInt()
        if (required > 30) ensureDays?.invoke(required)
    }
    val points = remember(history, metric, date, span) {
        (span - 1 downTo 0).map { offset ->
            val day = date.minusDays(offset.toLong())
            day to history?.get(day)?.let(metric.value)
        }
    }
    val logged = points.mapNotNull { (day, amount) -> amount?.let { day to it } }.reversed()
    var selected by rememberSaveable(points) { mutableStateOf(logged.firstOrNull()?.first) }
    val focus = logged.firstOrNull { it.first == selected } ?: logged.firstOrNull()
    val dateFormat = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy") }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Text(metric.title, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp),
            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (focus == null) {
                        StatusText(if (history == null) "Loading…" else "No data in this period",
                            style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                        Text(metric.explanation, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    } else {
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onDay(focus.first) },
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${metric.format(focus.second, mg)} $unit", style = HeadingNumber.copy(fontSize = 34.sp),
                                    color = Palette.textPrimary)
                                val count = history?.get(focus.first)?.let(metric::sampleCount)
                                Text(listOfNotNull(dateFormat.format(focus.first), count).joinToString(" · "),
                                    color = Palette.textSecondary)
                            }
                            dev.watchtracker.ui.components.CardArrow()
                        }
                        ChartNote("${logged.size} of $span days", metric.explanation)
                        TrendBars(points, 1.0, focus.first, { day ->
                            if (history?.get(day)?.let(metric.value) != null) selected = day
                        }, { metric.tint }, format = { metric.format(it, mg) }, unit = unit, summary = false)
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Segmented(listOf("7D", "1M", "3M"), window, { window = it })
                        if (metric != GlucoseMetric.Variation) Segmented(listOf("mmol/L", "mg/dL"),
                            if (mg) 1 else 0, { displayMg.value = it == 1 })
                    }
                }
            }
            if (logged.isNotEmpty()) item {
                Text("Daily history", Modifier.padding(18.dp),
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            }
            items(logged, key = { it.first.toEpochDay() }) { (day, amount) ->
                Row(Modifier.fillMaxWidth().background(Palette.surface)
                    .clickable(role = Role.Button) { onDay(day) }.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(dateFormat.format(day), color = Palette.textSecondary)
                        history?.get(day)?.let {
                            Text(metric.sampleCount(it), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                    }
                    Text("${metric.format(amount, mg)} $unit", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    dev.watchtracker.ui.components.CardArrow()
                }
            }
        }
    }
}
