package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.*
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Keep the exact count on both the tile and detail (the wider Trends page abbreviates it).
internal val stepCount = MetricSpecs.steps.copy(format = { it.roundToLong().grouped() })

@Composable
internal fun ReadingHistory(spec: MetricSpec, days: List<DayMetrics>, date: LocalDate, close: () -> Unit) {
    MetricDetailSheet(spec.label, onDismiss = close) {
        MetricHistory(listOf(spec), days, date, card = false)
    }
}

internal fun dashboardComparison(now: Double?, history: List<Double>, hint: String): String {
    if (now == null || !now.isFinite()) return hint
    if (history.isEmpty()) return "First reading"
    val average = history.average()
    if (now == average) return "Right on your avg"
    if (average == 0.0) return "Above your avg"
    val change = ((now - average) / average * 100).roundToInt()
    return if (change == 0) "Right on your avg" else "${if (change > 0) "+" else ""}$change% vs avg"
}

@Composable
internal fun Dashboard(state: UiState, day: DayMetrics, vitals: Boolean = true, onOpen: (Detail) -> Unit) {
    // Keep the comparison period stable when opening a longer range loads older history.
    val history = remember(state.days, day.date) {
        val start = day.date.minusDays(30)
        state.days.filter { it.date >= start && it.date < day.date }
    }
    val week = remember(history, day) {
        val byDate = history.associateBy { it.date }
        WeekMath.dates(day.date).map { if (it == day.date) day else byDate[it] }
    }
    val today = day.date == LocalDate.now()
    val nightHint = if (today) "Measured while you sleep" else "Not measured this night"
    var selected by rememberSaveable(day.date) { mutableStateOf<String?>(null) }
    val specs = remember { listOf(stepCount, MetricSpecs.hrv, MetricSpecs.restingHr, MetricSpecs.breathing) }
    specs.firstOrNull { it.label == selected }?.let { spec ->
        ReadingHistory(spec, state.days, day.date) { selected = null }
    }

    @Composable
    fun RowScope.tile(spec: MetricSpec, theme: CardTheme, hint: String, seed: Int) {
        val value = spec.pick(day)?.takeIf(Double::isFinite)
        val comparison = remember(history, spec, value, hint) {
            dashboardComparison(value, history.mapNotNull { spec.pick(it)?.takeIf(Double::isFinite) }, hint)
        }
        val spark = remember(week, spec) { week.map { it?.let(spec.pick)?.takeIf(Double::isFinite) } }
        val sleep = spec == MetricSpecs.sleepHours
        MetricTile(
            theme = theme, label = spec.label,
            value = if (sleep) day.sleep?.asleep?.formatClock() else value?.let(spec.format),
            unit = spec.unit.takeUnless { sleep || it.isBlank() }, sub = comparison, spark = spark,
            onClick = { if (sleep) onOpen(Detail.SLEEP) else selected = spec.label },
            modifier = Modifier.weight(1f).fillMaxHeight().pressSquish(), seed = seed,
        )
    }

    val reportSpark = remember(week) { week.map { it?.strain } }
    val gap = Arrangement.spacedBy(10.dp)
    @Composable
    fun RowScope.reports() = MetricTile(
        MetricThemes.report, "Health reports", "7d", null, "Week, month and year",
        reportSpark, { onOpen(Detail.WEEKLY) }, Modifier.weight(1f).fillMaxHeight().pressSquish(), seed = 2,
    )
    if (!vitals) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) {
            tile(stepCount, MetricThemes.steps, if (today) "Updates as you move" else "No steps synced", 0)
            reports()
        }
        return
    }
    Column(verticalArrangement = gap) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) {
            tile(stepCount, MetricThemes.steps, if (today) "Updates as you move" else "No steps synced", 0)
            tile(MetricSpecs.hrv, MetricThemes.hrv, nightHint, 1)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) {
            tile(MetricSpecs.restingHr, MetricThemes.heartRate, nightHint, 2)
            tile(MetricSpecs.breathing, MetricThemes.respiration, nightHint, 0)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) {
            tile(MetricSpecs.sleepHours, MetricThemes.sleep, if (today) "After tonight" else "Not tracked", 1)
            reports()
        }
    }
}
