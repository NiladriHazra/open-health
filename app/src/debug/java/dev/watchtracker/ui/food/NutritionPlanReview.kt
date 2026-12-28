package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

/** Sample timeline and editable goals kept entirely in this preview. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutritionPlanReview(route: String, close: () -> Unit) {
    val mode = route.removePrefix("food-plan-")
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    var date by remember { mutableStateOf(today) }
    var history by remember(mode) {
        mutableStateOf<List<FoodEntry>>(if (mode == "trends-empty" || mode == "score-empty") emptyList() else
            (0L..110L).filter { it == 0L || (mode.startsWith("score") && it < 16L) || it % 4 != 2L && it !in 26L..43L }.map { days ->
                val protein = if (days == 0L) 51.0 else 51.0 + days * 11 % 64
                val carbs = if (days == 0L) 74.2 else 74.2 + days * 19 % 104
                val fat = if (days == 0L) 79.7 else 24.0 + days * 13 % 55
                FoodEntry(name = "Sample meals", time = today.minusDays(days).atTime(12, 0).atZone(zone).toInstant(),
                    kcal = 4 * (protein + carbs) + fat * 9, fat = fat, carbs = carbs, protein = protein)
            })
    }
    val initial = when (mode) {
        "empty", "confirm", "status-empty" -> 0
        "updated" -> 2000
        else -> 1892
    }
    var calories by remember(mode) { mutableIntStateOf(initial) }
    var goals by remember(mode) { mutableStateOf(Macro.entries.associateWith {
        macroGrams(initial, listOf(30, 40, 30))?.get(it.ordinal) ?: 0
    }) }
    var share by remember(mode) { mutableStateOf(if (initial == 0) null else "30,40,30") }
    var plan by remember(mode) { mutableStateOf(mode in setOf("summary", "updated", "edit", "confirm")) }
    var chart by remember(mode) { mutableStateOf(mode in setOf("balance", "weekly", "total")) }
    if (mode.startsWith("glucose")) {
        val empty = mode == "glucose-empty"
        val displayMg = remember { mutableStateOf(false) }
        val readings = remember(today, zone, empty) {
            if (empty) emptyList() else (0L..89L).filter { it % 9 != 7L }.flatMap { offset ->
                val day = today.minusDays(offset)
                val base = 4.7 + (offset * 13 % 9) / 10.0
                listOf(6 to base, 8 to base + .4, 12 to base + 1.5, 16 to base + offset % 3 * .5,
                    20 to base + .8).map { (hour, value) ->
                    TimedValue(day.atTime(hour, 0).atZone(zone).toInstant(), value)
                }
            }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            FoodTrends(if (empty) emptyList() else history, date, zone, previewTargets = FoodTargets(goals),
                burn = { 1800.0 }, glucoseTrends = {
                    GlucoseTrends(date, zone, readings, displayMg) { date = it }
                }) { date = it }
        }
    } else if (mode.startsWith("score")) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            FoodTrends(history, date, zone, previewTargets = FoodTargets(goals), burn = { 1800.0 },
                initialTab = if (mode == "score-overview") null else NutritionTab.Score) { date = it }
        }
    } else if (mode in setOf("trends", "trends-empty", "balance", "weekly", "total")) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            FoodTrends(history, date, zone) { date = it }
        }
        if (chart) MacroHistory(history.groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { FoodTotals.of(it.value) },
            date, { date = it; chart = false }, close, initialWindow = if (mode == "balance") 0 else 1,
            startAverage = mode != "total", hasPlan = true,
            scores = history.associate { it.time.atZone(zone).toLocalDate() to
                requireNotNull(nutritionScore(listOf(it), FoodTargets(goals))) })
    } else {
        var overview by remember(mode) { mutableStateOf(!mode.startsWith("status")) }
        if (mode.startsWith("status")) Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            var hidden by remember { mutableStateOf(false) }
            val todayTotals = FoodTotals.of(history.filter { it.time.atZone(zone).toLocalDate() == date })
            if (!hidden || calories > 0 || goals.values.any { it > 0 }) DailyGoalCard(goals, calories, todayTotals,
                open = { overview = true }, edit = { plan = true }, hide = { hidden = true })
            FoodTrends(history, date, zone) { date = it }
        }
        if (overview) NutritionGoalsSheet(history, date, goals, calories, { plan = true },
            { if (mode.startsWith("status")) overview = false else close() }, sample = true,
            add = { history = history + it },
            initialMetric = if (mode == "fat") Macro.FAT else null,
            sampleGoals = if (mode in setOf("empty", "confirm")) emptyList() else listOf(
                NutrientGoal(Nutrient.ADDED_SUGARS, GoalKind.TARGET, 25.0, 5.0),
                NutrientGoal(Nutrient.CHOLESTEROL, GoalKind.LIMIT, 300.0, 50.0)))
        if (plan) OpenHealthBottomSheet(onDismissRequest = { plan = false }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            MacroPlan(goals, calories, share, RecordedEnergy(1892, 7), initialStep = "edit".takeIf { mode == "edit" }) { next, kcal, split ->
                goals = next
                calories = kcal
                share = split
                plan = false
            }
        }
    }
}
