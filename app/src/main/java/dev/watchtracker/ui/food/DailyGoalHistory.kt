package dev.watchtracker.ui.food

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.PillTabs
import dev.watchtracker.ui.liquid.LinearProgressIndicator
import dev.watchtracker.ui.screens.MetricDetailSheet
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal data class MacroCoverage(val date: LocalDate, val reached: Int, val total: Int)

internal fun macroCoverage(totals: Map<LocalDate, FoodTotals>, targets: Map<Macro, Int>): List<MacroCoverage> {
    val saved = targets.filterValues { it > 0 }
    if (saved.isEmpty()) return emptyList()
    return totals.toSortedMap().map { (date, amounts) ->
        val reached = saved.count { (macro, target) ->
            val grams = macro.total(amounts)
            grams.isFinite() && grams >= target
        }
        MacroCoverage(date, reached, saved.size)
    }
}

/** Compare periods only if every date has at least one log, using the same current targets. */
internal fun goalComparison(days: List<MacroCoverage>, end: LocalDate, span: Int): Pair<Int, Int>? {
    require(span > 0)
    val start = end.minusDays(2L * span - 1)
    val period = days.filter { it.date in start..end }
    if (period.size != 2 * span || period.distinctBy { it.date }.size != period.size ||
        period.distinctBy { it.total }.size != 1) return null
    val midpoint = end.minusDays(span.toLong())
    val met = period.filter { it.reached == it.total }
    return met.count { it.date <= midpoint } to met.count { it.date > midpoint }
}

@Composable
internal fun MacroGoalCard(
    totals: Map<LocalDate, FoodTotals>, date: LocalDate, goals: Map<Macro, Int>,
    expanded: Boolean = false, startWindow: Int = 0, onOpen: (() -> Unit)? = null,
) {
    val days = remember(totals, goals) { macroCoverage(totals, goals) }
    if (days.isEmpty()) return
    var showing by rememberSaveable(date) { mutableStateOf(expanded) }
    val selected = days.firstOrNull { it.date == date }
    Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button, onClick = onOpen ?: { showing = true }).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Macro goals reached", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text(selected?.let { "${it.reached} of ${it.total} goals" } ?: "No food logged",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        GoalPlot(days, date, 7, Modifier.width(76.dp).height(32.dp))
        Chevron()
    }
    if (showing) MetricDetailSheet("Macro goals reached", { showing = false }) {
        MacroGoalHistory(totals, date, goals, startWindow)
    }
}

@Composable
internal fun MacroGoalHistory(
    totals: Map<LocalDate, FoodTotals>, date: LocalDate, goals: Map<Macro, Int>, startWindow: Int = 0,
) {
    val days = remember(totals, goals) { macroCoverage(totals, goals) }
    if (days.isEmpty()) {
        Text(if (goals.values.none { it > 0 }) "Set a macro goal to track progress" else "No meals logged",
            color = Palette.textSecondary)
        return
    }
    var window by rememberSaveable { mutableIntStateOf(startWindow) }
    val span = listOf(7, 30, 90)[window]
    val shown = days.filter { it.date in date.minusDays(span - 1L)..date }
    val fmt = DateTimeFormatter.ofPattern("MMM d")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PillTabs(listOf("7D", "30D", "90D"), window, { window = it }, Modifier.fillMaxWidth())
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (shown.isNotEmpty()) {
                Text("${shown.count { it.reached == it.total }} of ${shown.size} logged days",
                    style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                Text("Met every goal", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                GoalPlot(shown, date, span, Modifier.fillMaxWidth().height(198.dp), showScale = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt.format(date.minusDays(span - 1L)), color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                    Text(fmt.format(date), color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                }
                ChartNote("How goals are counted",
                    "Each dot shows how many of your current gram goals you reached that day. A gap means no food was logged.")
            } else Text("No food logged in this period", color = Palette.textSecondary)
        }
        if (shown.isNotEmpty()) {
            Text("Days by goal", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                goals.filterValues { it > 0 }.forEach { (macro, grams) ->
                    val count = shown.count { macro.total(totals.getValue(it.date)).let { amount -> amount.isFinite() && amount >= grams } }
                    Row {
                        Text("${macro.label} · $grams g", Modifier.weight(1f), color = Palette.textPrimary)
                        Text("$count of ${shown.size}", color = Palette.textSecondary)
                    }
                    LinearProgressIndicator(progress = { count.toFloat() / shown.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(), color = macro.ink, trackColor = Palette.track)
                }
            }
        }
        val comparisons = remember(days, date) {
            listOf(3, 7, 14, 30).mapNotNull { n -> goalComparison(days, date, n)?.let { n to it } }
        }
        if (comparisons.isNotEmpty()) {
            Text("Now vs previous", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChartNote("Days reaching every goal",
                    "Each row compares two periods of equal length. Both periods need at least one food log every day.")
                comparisons.forEach { (n, pair) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Last $n days", color = Palette.textPrimary)
                        Text("${pair.second} vs ${pair.first}", color = Palette.textSecondary)
                    }
                }
            }
        }
        if (shown.isNotEmpty()) {
            Text("Daily totals", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            shown.asReversed().forEach { point ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt.format(point.date), color = Palette.textPrimary)
                    Text("${point.reached} of ${point.total}", color = Palette.textSecondary)
                }
                HorizontalDivider(color = Palette.divider)
            }
        }
    }
}

@Composable
private fun GoalPlot(days: List<MacroCoverage>, date: LocalDate, span: Int, modifier: Modifier, showScale: Boolean = false) {
    val ink = Palette.accent
    val line = Palette.divider
    val total = days.first().total
    val labels = if (showScale) {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelSmall.copy(color = Palette.textSecondary)
        remember(total, style, measurer) { (0..total).map { measurer.measure(it.toString(), style) } }
    } else emptyList()
    Canvas(modifier.padding(5.dp)) {
        val inset = (labels.maxOfOrNull { it.size.height } ?: 0) / 2f
        val width = size.width - if (showScale) labels.maxOf { it.size.width } + 10.dp.toPx() else 0f
        fun y(count: Int) = inset + (size.height - 2 * inset) * (total - count) / total
        for (step in 0..total) {
            val pos = y(step)
            drawLine(line, Offset(0f, pos), Offset(width, pos), 1.dp.toPx())
            labels.getOrNull(step)?.let { label ->
                drawText(label, topLeft = Offset(size.width - label.size.width, pos - label.size.height / 2f))
            }
        }
        days.forEach { point ->
            val age = date.toEpochDay() - point.date.toEpochDay()
            if (age >= 0 && age < span) {
                val x = width * (1f - age.toFloat() / (span - 1))
                drawCircle(ink, minOf(4.dp.toPx(), width * .45f / span), Offset(x, y(point.reached)))
            }
        }
    }
}
