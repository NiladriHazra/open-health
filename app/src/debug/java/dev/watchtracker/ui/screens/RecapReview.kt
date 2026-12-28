package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import dev.watchtracker.UiState
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.cos
import kotlin.math.sin

/** Fixed dates keep month lengths, gaps and comparisons the same across review devices. */
@Composable
internal fun RecapReview(sample: UiState, route: String, close: () -> Unit) {
    val period = when (route) {
        "recapweek" -> ReportPeriod.WEEK
        "recapyear", "recapsparse" -> ReportPeriod.YEAR
        else -> ReportPeriod.MONTH
    }
    val today = when (route) {
        "recappartial", "recapempty" -> LocalDate.of(2026, 2, 16)
        "recapyear", "recapsparse" -> LocalDate.of(2026, 12, 31)
        else -> LocalDate.of(2026, 11, 30)
    }
    var selected by remember(route) { mutableStateOf(today) }
    val demo = remember(sample, route) {
        val template = sample.days.first { it.sleep != null }
        val base = requireNotNull(template.sleep)
        val days = (729 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            val missing = date.dayOfMonth % 11 == 6 || (route == "recapempty" && date.month == today.month && date.year == today.year) ||
                (route == "recapsparse" && back > 45)
            val index = date.dayOfYear
            val minutes = 416L + (sin(index * .81) * 58 + cos(index * .27) * 28).toLong() +
                (if (date.year == 2026) 15 else 0) + (if (date.monthValue == 11) 20 else 0)
            val end = date.atTime(7, 0).toInstant(ZoneOffset.UTC)
            val duration = Duration.ofMinutes(minutes)
            val steps = 7300L + (sin(date.monthValue * 1.51) * 2000 + cos(index * .61) * 2200).toLong() +
                (if (date.year == 2026) 1230 else 0)
            template.copy(date = date, steps = steps.takeUnless { missing }, hrSamples = emptyList(), workouts = emptyList(),
                sleep = if (missing) null else base.copy(start = end.minus(duration), end = end, asleep = duration,
                    inBed = duration, need = Duration.ofHours(8), stages = emptyList(), stageTotals = emptyMap()),
                recovery = (55 + index * 17 % 39).takeUnless { missing },
                strain = (6.0 + index * 13 % 8).takeUnless { missing }, stress = null,
                hrv = (49.0 + index % 19).takeUnless { missing }, activeKcal = null,
                restingHr = (54 + index % 6).takeUnless { missing })
        }
        val fitness = period == ReportPeriod.YEAR
        val focus = if (fitness) FocusArea.FITNESS else FocusArea.SLEEP
        sample.copy(days = days, selectedDate = today, raw = null,
            profile = sample.profile.copy(goals = setOf(focus)), goals = if (fitness) listOf(
                Goal("sample", "Steps", GoalMetric.STEPS, 8000.0, "", days.first().date)) else emptyList())
    }
    val state = demo.copy(selectedDate = selected)
    HealthReports(state, requireNotNull(state.selectedDay), close, null, null, {}, { _, _ -> }, {},
        initialPeriod = period, today = today, onOpenDay = { _, _ -> close() })
}
