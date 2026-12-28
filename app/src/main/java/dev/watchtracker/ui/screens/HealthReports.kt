package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.MainViewModel
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.DateNav
import dev.watchtracker.ui.components.DetailScaffold
import dev.watchtracker.ui.components.LocalEnsureDays
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val fullMonth = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.US)
private val dayName = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val shortDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

@Composable
internal fun HealthReports(
    state: UiState, day: DayMetrics, close: () -> Unit, prev: (() -> Unit)?, next: (() -> Unit)?,
    calendar: () -> Unit, onWeekly: (LocalDate, Boolean) -> Unit, onOpenCoach: () -> Unit,
    initialPeriod: ReportPeriod = ReportPeriod.WEEK, today: LocalDate = LocalDate.now(),
    onOpenDay: (Detail, LocalDate) -> Unit,
) {
    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    var anchor by rememberSaveable(day.date) { mutableStateOf(day.date) }
    var chosen by rememberSaveable { mutableStateOf<WeekMetric?>(null) }
    val weekly = period == ReportPeriod.WEEK
    val aiReady = state.ai.consent && state.ai.configured
    if (weekly) LaunchedEffect(day.date, aiReady) { if (aiReady) onWeekly(day.date, false) }
    DetailScaffold("Health reports", null, close) {
        item("report_period") {
            RubberSegment(ReportPeriod.entries.map { it.label }, period.ordinal, { period = ReportPeriod.entries[it] })
        }
        if (weekly) {
            item("report_day") { DateNav(day.date, prev, next, onOpenCalendar = calendar) }
            weeklyDetail(state, day, ZoneId.systemDefault(), aiReady, onWeekly, onOpenCoach, onOpenDay)
        } else {
            item("recap") {
                val window = recapWindow(period, anchor, today)
                val series = remember(state.days, window) { recapSeries(state.days, window) }
                val preferred = initialRecapMetric(series, state.profile.goals)
                val current = series.find { it.metric == chosen } ?: series.find { it.metric == preferred }
                val first = remember(state.days) { state.days.minOfOrNull { it.date } ?: today }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecapDates(window, first, today) { anchor = minOf(period.shift(anchor, it), today) }
                    if (current == null) {
                        Text("No readings for this ${period.label.lowercase()}.",
                            Modifier.fillMaxWidth().padding(vertical = 32.dp), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
                    } else {
                        RecapHero(window, current, series, { chosen = it }, openMonth = {
                            chosen = current.metric
                            anchor = it
                            period = ReportPeriod.MONTH
                        })
                        RecapComparison(window, current, state)
                    }
                    RecapHistory(window, today, first, state)
                }
            }
        }
    }
}

@Composable
private fun RecapDates(window: RecapWindow, first: LocalDate, today: LocalDate, move: (Long) -> Unit) {
    val start = window.current.from
    val monthly = window.period == ReportPeriod.MONTH
    val label = if (monthly) start.format(fullMonth) else start.year.toString()
    val period = window.period.label.lowercase()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ move(-1) }, enabled = first < start) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous $period")
        }
        Text(label, Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
        IconButton({ move(1) }, enabled = window.period.shift(start, 1) <= today) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next $period")
        }
    }
}

@Composable
private fun RecapHero(
    window: RecapWindow, series: RecapSeries, options: List<RecapSeries>, choose: (WeekMetric) -> Unit,
    openMonth: (LocalDate) -> Unit,
) {
    val metric = series.metric
    val yearly = window.period == ReportPeriod.YEAR
    val inspection = rememberSaveable(window.current.from, yearly, metric) { mutableStateOf<Int?>(null) }
    val inspecting by remember(inspection, series.points) {
        derivedStateOf { inspection.value?.let { it in series.points.indices } == true }
    }
    val color = when (metric) {
        WeekMetric.SLEEP -> if (Palette.isDark) Color(0xffb4afff) else Color(0xff5851ac)
        WeekMetric.STEPS -> if (Palette.isDark) Color(0xff7cd9f5) else Color(0xff126b97)
        WeekMetric.RECOVERY -> if (Palette.isDark) Color(0xff71dbb4) else Color(0xff10775f)
        else -> lerp(WeekInk.metric(metric), Palette.textPrimary, .18f)
    }
    val surface = Palette.surface
    val bg = remember(surface, color) { Brush.linearGradient(listOf(lerp(surface, color, .06f), lerp(surface, color, .22f))) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(bg).grain(.095f)
        .padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.clip(CircleShape).clickable(role = Role.Button, enabled = options.size > 1,
                    onClickLabel = "Choose metric") { menu = true }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(metric.icon(), null, Modifier.size(20.dp), tint = color)
                    Text(metric.label, Modifier.weight(1f, fill = false), color = Palette.textPrimary,
                        style = MaterialTheme.typography.titleSmall)
                    if (options.size > 1) Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.textPrimary)
                }
                GlassMenu(menu, { menu = false }) {
                    options.forEach { option ->
                        GlassMenuItem(option.metric.label, { choose(option.metric); menu = false }, selected = metric == option.metric, icon = option.metric.icon())
                    }
                }
            }
            if (inspecting) TextButton({ inspection.value = null }) { Text("Reset") }
        }
        RecapDetails(series, yearly, color, inspection, openMonth)
    }
}

// Keep the metric picker and backdrop out of the update path for each selected bar.
@Composable
private fun ColumnScope.RecapDetails(
    series: RecapSeries, yearly: Boolean, color: Color, inspection: MutableState<Int?>,
    openMonth: (LocalDate) -> Unit,
) {
    val metric = series.metric
    val point = inspection.value?.let { series.points.getOrNull(it) }
    val value = if (point != null) point.average else series.current.average
    val caption = when {
        point != null && yearly -> point.start.format(monthName) + " · ${point.count} recorded " +
            if (point.count == 1) "day" else "days"
        point != null -> point.start.format(dayName)
        metric == WeekMetric.SLEEP -> "Average per night"
        metric == WeekMetric.STRESS -> "Daily average out of 3"
        metric == WeekMetric.STRAIN -> "Daily average out of 21"
        else -> "Daily average"
    }
    Text(caption, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
    BasicText(value?.let(metric::full) ?: "No reading", Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.displayMedium.copy(fontFamily = Condensed, color = Palette.textPrimary,
            fontWeight = FontWeight.Medium, letterSpacing = (-1).sp),
        autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = if (value == null) 38.sp else 60.sp), maxLines = 1)
    Spacer(Modifier.height(10.dp))
    RecapPlot(series, yearly, color, inspection)
    if (yearly && point?.average != null) {
        TextButton({ openMonth(point.start) }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("Review ${point.start.format(monthName)}")
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
    } else {
        val caption = if (yearly) "Monthly averages" else "Daily readings"
        Text("$caption", Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, textAlign = TextAlign.Center)
    }
}

private fun ReportDates.label(yearly: Boolean): String {
    val complete = if (yearly) to.dayOfYear == to.lengthOfYear() else to.dayOfMonth == to.lengthOfMonth()
    if (complete) return if (yearly) from.year.toString() else from.format(fullMonth)
    return if (yearly) "Jan 1 – ${to.format(shortDay)}, ${to.year}" else "${from.format(shortDay)}–${to.dayOfMonth}, ${to.year}"
}

@Composable
private fun RecapComparison(window: RecapWindow, series: RecapSeries, state: UiState) {
    val yearly = window.period == ReportPeriod.YEAR
    val current = window.current.label(yearly)
    val prior = window.prior.label(yearly)
    val insight = remember(series, state.goals, state.days) { series.goalLine(state.goals, state.days) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(series.changeLabel(prior), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        for ((label, readings) in listOf(current to series.current, prior to series.prior)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(label, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                    val unit = if (series.metric == WeekMetric.SLEEP) "nights" else "days"
                    Text("${readings.count} of ${readings.range.size} $unit recorded",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Text(readings.average?.let(series.metric::full) ?: "—", color = Palette.textPrimary,
                    style = MaterialTheme.typography.titleSmall)
            }
        }
        if (insight != null) {
            HorizontalDivider(color = Palette.divider)
            Text(insight, style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
        }
    }
}

@Composable
private fun RecapHistory(window: RecapWindow, today: LocalDate, first: LocalDate, state: UiState) {
    val requested = ChronoUnit.DAYS.between(window.prior.from, today).toInt() + 1
    val limit = maxOf(MainViewModel.MAX_DAYS, state.historyWindow.days)
    val target = minOf(limit, requested)
    val ensure = LocalEnsureDays.current
    if (first > today.minusDays(target.toLong() - 1L)) {
        TextButton({ ensure(target) }, enabled = !state.refreshing, modifier = Modifier.fillMaxWidth()) {
            StatusText(if (state.refreshing) "Loading history…" else "Load earlier readings")
        }
    } else if (first > window.prior.from && requested > limit) {
        Text(if (state.historyWindow == dev.watchtracker.data.HistoryWindow.TWO_YEARS)
            "Earlier dates are outside the available history."
            else "For an earlier comparison, choose a longer history in Customization.",
            Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}
