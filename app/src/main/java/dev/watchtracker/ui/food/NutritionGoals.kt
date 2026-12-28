package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import dev.watchtracker.data.food.amountText
import dev.watchtracker.data.food.NutrientEntry
import dev.watchtracker.data.food.NutrientGoal
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.TrendBars
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

internal fun goalWindow(
    totals: Map<LocalDate, FoodTotals>, end: LocalDate, macro: Macro?,
): List<Pair<LocalDate, Double?>> = (29L downTo 0L).map { offset ->
    val date = end.minusDays(offset)
    date to totals[date]?.let { macro?.total?.invoke(it) ?: it.kcal }
}

internal fun goalComparison(value: Double?, goal: Int, energy: Boolean): String {
    if (value == null) return "No food logged"
    if (goal <= 0) return "No target"
    val difference = abs(value - goal)
    if (difference < (if (energy) 0.5 else 0.0005)) return "At target"
    val amount = if (energy) "${kcalText(difference)} kcal" else "${amountText(difference)} g"
    return if (value > goal) "$amount above" else "$amount below"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutritionGoalsSheet(
    history: List<FoodEntry>, date: LocalDate, goals: Map<Macro, Int>, calories: Int,
    edit: () -> Unit, close: () -> Unit, sample: Boolean = false, add: (suspend (FoodEntry) -> Unit)? = null,
    initialDay: LocalDate = date, sampleGoals: List<NutrientGoal> = emptyList(), initialMetric: Macro? = null,
    sampleManual: List<NutrientEntry> = emptyList(), startAtNutrients: Boolean = false,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val byDay = remember(history, zone) { history.groupBy { it.time.atZone(zone).toLocalDate() } }
    val totals = remember(byDay) { byDay.mapValues { FoodTotals.of(it.value) } }
    var end by rememberSaveable(date) { mutableStateOf(minOf(date, today)) }
    var day by rememberSaveable(date, initialDay) { mutableStateOf(initialDay.coerceIn(end.minusDays(29), end)) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var sources by rememberSaveable { mutableStateOf<Macro?>(null) }
    val macros = Macro.entries.reversed()
    var index by rememberSaveable { mutableIntStateOf(initialMetric?.let { macros.indexOf(it) + 1 } ?: 0) }
    val metric = macros.getOrNull(index - 1)
    val goal = if (metric == null) calories else goals[metric] ?: 0
    val points = remember(totals, end, metric) { goalWindow(totals, end, metric) }
    val selected = points.firstOrNull { it.first == day }?.second
    val tint = metric?.color ?: Palette.accent
    val start = points.first().first
    val monthDay = DateTimeFormatter.ofPattern("MMM d")
    val fullDay = DateTimeFormatter.ofPattern("MMM d, yyyy")
    fun page(next: LocalDate) {
        end = minOf(next, today)
        day = end
    }

    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close goals", tint = Palette.textPrimary) }
            Text("Nutrition goals", Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            GlassIconButton(edit) { Icon(Icons.Outlined.Settings, "Edit calorie and macro goals", tint = Palette.textPrimary) }
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).navigationBarsPadding()
            .verticalScroll(rememberScrollState(if (startAtNutrients) Int.MAX_VALUE else 0))
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(when {
                            selected == null -> "—"
                            metric == null -> "${kcalText(selected)} kcal"
                            else -> "${amountText(selected)} g"
                        }, style = HeadingNumber.copy(fontSize = 28.sp), color = Palette.textPrimary)
                        Text(day.format(fullDay), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    Text(goalComparison(selected, goal, metric == null), style = MaterialTheme.typography.labelLarge,
                        color = Palette.textSecondary)
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    Segmented(listOf("Calories") + macros.map { it.label }, index, { index = it })
                }
                TrendBars(points, maxOf(1.0, goal * 1.2), day, { day = it }, { tint },
                    format = { if (metric == null) kcalText(it) else grams(it) },
                    reference = goal.takeIf { it > 0 }?.toDouble(), referenceLabel = if (goal > 0) "Goal $goal" else null,
                    summary = false)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    RoundArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous 30 days",
                        start > (totals.keys.minOrNull() ?: today.minusDays(89))) { page(start.minusDays(1)) }
                    TextButton({ calendar = true }, Modifier.weight(1f)) {
                        Text("${start.format(monthDay)} – ${end.format(fullDay)}",
                            Modifier.weight(1f, fill = false), textAlign = TextAlign.Center, color = Palette.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp), tint = Palette.textSecondary)
                    }
                    RoundArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next 30 days", end < today) { page(end.plusDays(30)) }
                }
            }
            HorizontalDivider(color = Palette.divider)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Macronutrients", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                val hasGoals = goals.values.any { it > 0 }
                var expanded by rememberSaveable(day) { mutableStateOf(false) }
                if (!hasGoals) {
                    Column(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 1.dp).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Track calories and macros", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text("Set daily goals for calories, fat, carbs and protein.",
                            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            dev.watchtracker.ui.components.CardPill("Set goals", edit, quiet = true)
                            if (totals[day] != null) TextButton({ expanded = !expanded }) {
                                Text(if (expanded) "Hide intake" else "View intake", color = Palette.textPrimary)
                            }
                        }
                    }
                }
                if (hasGoals || expanded) {
                    val daily = totals[day]
                    macros.forEach { macro ->
                        val amount = daily?.let(macro.total)
                        val target = goals[macro] ?: 0
                        NutritionGoalRow(macro.label, macro.goalSymbol, macro.color,
                            if (target > 0) amount?.div(target) else null, macroGoalSummary(amount, target)) {
                            sources = macro
                        }
                    }
                }
            }
            if (sample) {
                var targets by remember { mutableStateOf(sampleGoals) }
                val manual = remember { mutableStateMapOf(date to sampleManual) }
                NutrientTracker(byDay[day].orEmpty(), day, targets, manual[day].orEmpty(),
                    updateGoals = { targets = it }, updateManual = { manual[day] = it }, add = add)
                Text("Sample data", color = Palette.textSecondary)
            } else NutrientProgress(byDay[day].orEmpty(), day, add = add)
        }
        if (calendar) FoodCalendarSheet(day, today, totals.mapValues { it.value.kcal },
            onPick = { page(it); calendar = false }) { calendar = false }
        sources?.let { macro ->
            OpenHealthBottomSheet(onDismissRequest = { sources = null }, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                Sources(macro, byDay[day].orEmpty(), totals[day]?.let(macro.total) ?: 0.0, goals[macro] ?: 0, day,
                    editGoal = { sources = null; edit() }, add = add)
            }
        }
    }
}
