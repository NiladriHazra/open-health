package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

/** Synthetic, session-only food labels, meals and goals. */
@Composable
internal fun NutritionDetailReview(route: String, close: () -> Unit) {
    val step = route.removePrefix("food-detail-")
    key(step) {
        when (step) {
            "pepper", "minerals", "selected", "added" -> {
                val pepper = remember { recipeIngredient(FoodEntry(name = "Ground black pepper", portion = "100 g",
                    kcal = 251.0, protein = 10.4, carbs = 64.0, fat = 3.3, fiber = 25.3, sugar = .6, sodiumMg = 20.0,
                    additionalNutrients = mapOf(Nutrient.COPPER to .9, Nutrient.MAGNESIUM to 171.0,
                        Nutrient.MANGANESE to 12.0, Nutrient.PHOSPHORUS to 158.0, Nutrient.SELENIUM to 4.9,
                        Nutrient.ZINC to 1.2, Nutrient.VITAMIN_A to 27.4))) }
                var result by remember { mutableStateOf<Ingredient?>(null) }
                val updated = result
                if (updated != null) IngredientAmountSheet(updated, close, close) { close() }
                else IngredientCorrection(pepper, close, startPicker = step == "minerals" || step == "selected",
                    initialExtras = if (step == "added" || step == "selected") listOf(Nutrient.CHLORIDE, Nutrient.CHROMIUM)
                        else emptyList()) { result = it }
            }
            "overview", "overview-meal", "cgm", "cgm-hidden", "overview-data", "overview-setup",
            "overview-contributors", "overview-glucose", "overview-glucose-sparse", "overview-glucose-empty",
            "overview-glucose-settings", "overview-glucose-conflict" -> NutritionOverviewSample(step, close)
            "meal", "health-copy" -> MealDetailSample(close, step == "health-copy")
            "health-settings" -> NutritionSettingsSheet(preview = true, startAtEnd = true, sampleCopies = true, close = close)
            else -> GoalsDetailSample(step, close)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MealDetailSample(close: () -> Unit, startCopy: Boolean) {
    val zone = ZoneId.systemDefault()
    var items by remember {
        val time = LocalDate.now(zone).atTime(14, 7).atZone(zone).toInstant()
        mutableStateOf(listOf(
            FoodEntry(name = "Avocado with scrambled egg", time = time, meal = Meal.LUNCH, portion = "1 serving",
                kcal = 422.0, protein = 15.7, carbs = 11.2, fat = 36.4, fiber = 7.9, iconKey = "avocado",
                additionalNutrients = mapOf(Nutrient.POTASSIUM to 804.0, Nutrient.CALCIUM to 60.0)),
            FoodEntry(name = "Toast", time = time, meal = Meal.LUNCH, portion = "1 slice",
                kcal = 96.0, protein = 3.0, carbs = 18.0, fat = 1.3)))
    }
    var selected by remember { mutableStateOf(items.first().id) }
    val entry = items.firstOrNull { it.id == selected } ?: return
    var edit by remember { mutableStateOf(false) }
    if (!edit) MealEntryDetail(entry, items, null, zone, close, { selected = it.id }, startCopy = startCopy) { edit = true }
    else OpenHealthBottomSheet(onDismissRequest = { edit = false }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        var rows by remember(entry) { mutableStateOf(listOf(ReviewRow(entry.id, Portion.of(entry)))) }
        var meal by remember(entry) { mutableStateOf(entry.meal) }
        val source = remember { IngredientBarcodes(camera = { null }, searchProducts = { _, _ ->
            BrandResult.Matches(emptyList(), false)
        }, lookup = { BarcodeResult.Offline(it) }) }
        ReadyBody(Capture.Existing(entry), Stage.Ready(null, null), rows, { rows = it }, meal, { meal = it },
            null, "", FoodTotals.of(items), onLog = { changes ->
                items = items.map { if (it.id == selected) changes.first().copy(id = selected, time = entry.time) else it }
                edit = false
            }, onDelete = { close() }, barcodes = source)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalsDetailSample(step: String, close: () -> Unit) {
    val empty = step == "empty"
    val today = LocalDate.now()
    var items by remember {
        mutableStateOf<List<FoodEntry>>(if (empty) emptyList() else List(30) { i ->
            val energy = when (i) { 0 -> 1057.0; 2 -> 1773.0; else -> 1350.0 + i * 113 % 800 }
            FoodEntry(name = "Sample meals", time = today.minusDays(i.toLong()).atTime(12, 0)
                .atZone(ZoneId.systemDefault()).toInstant(), kcal = energy,
                protein = energy * .06, carbs = energy * .1, fat = energy * .04, fiber = 12.0,
                additionalNutrients = mapOf(Nutrient.ADDED_SUGARS to 17.0, Nutrient.CHOLESTEROL to 144.0))
        })
    }
    var goals by remember { mutableStateOf(Macro.entries.associateWith {
        if (empty) 0 else when (it) { Macro.PROTEIN -> 110; Macro.CARBS -> 219; Macro.FAT -> 64 }
    }) }
    var calories by remember { mutableIntStateOf(if (empty) 0 else 1892) }
    var split by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    val nutrients = remember { if (empty) emptyList() else listOf(
        NutrientGoal(Nutrient.FIBER, GoalKind.TARGET, 25.0, 5.0),
        NutrientGoal(Nutrient.ADDED_SUGARS, GoalKind.LIMIT, 20.0, 2.0),
        NutrientGoal(Nutrient.CHOLESTEROL, GoalKind.LIMIT, 300.0, 10.0)) }
    NutritionGoalsSheet(items, today, goals, calories, { editing = true }, close, sample = true,
        add = { items = items + it }, initialDay = if (step == "previous") today.minusDays(2) else today,
        sampleGoals = nutrients)
    if (editing) OpenHealthBottomSheet(onDismissRequest = { editing = false }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        GoalEditor(goals, calories, split) { next, energy, percentages ->
            goals = next
            calories = energy
            split = percentages
            editing = false
        }
    }
}

/** Shared production overview sections with no live store, account or permission callbacks. */
@Composable
private fun NutritionOverviewSample(step: String, close: () -> Unit) {
    val today = remember { LocalDate.now() }
    val zone = ZoneId.systemDefault()
    var date by remember { mutableStateOf(today) }
    var calendar by remember { mutableStateOf(false) }
    val glucoseDemo = step.startsWith("overview-glucose")
    val display = remember { mutableStateOf(NutritionDisplay(mealReading = glucoseDemo)) }
    val mg = rememberGlucoseUnit(preview = true)
    var settings by remember { mutableStateOf(step == "overview-glucose-settings") }
    var hideGoal by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf(false) }
    val entries = remember(step, date) {
        if ((glucoseDemo || step in setOf("overview-data", "overview-setup", "overview-contributors")) && date == today) {
            val time = date.atTime(14, 7).atZone(zone).toInstant()
            listOf(
                FoodEntry(name = "Avocado and scrambled egg", time = time, meal = Meal.LUNCH, kcal = 422.0,
                    carbs = 11.2, protein = 15.7, fat = 36.4, fiber = 7.9, sodiumMg = 308.0,
                    additionalNutrients = mapOf(Nutrient.OMEGA3 to .3, Nutrient.POTASSIUM to 804.0)),
                FoodEntry(name = "Cookies", time = time, meal = Meal.LUNCH, kcal = 248.0,
                    carbs = 32.0, fat = 12.0, protein = 3.0, sodiumMg = 130.0, sugar = 17.0),
                FoodEntry(name = "Coconut chicken", time = time.minusSeconds(5700), meal = Meal.LUNCH,
                    kcal = 531.0, carbs = 31.0, protein = 32.3, fat = 31.3, sodiumMg = 520.0, fiber = 2.0))
        } else if (step == "overview-meal" && date == today) listOf(
            FoodEntry(name = "Rice bowl", meal = Meal.LUNCH, time = date.atTime(12, 25).atZone(zone).toInstant(),
                kcal = 493.0, carbs = 44.0, fat = 21.0, protein = 32.0)) else emptyList()
    }
    val totals = FoodTotals.of(entries)
    val readings = remember(step, date) {
        if (glucoseDemo && date == today) {
            val at = entries.first().time
            val samples = when (step) {
                "overview-glucose-empty" -> emptyList()
                "overview-glucose-sparse" -> listOf(5.3)
                "overview-glucose-conflict" -> listOf(5.3, 5.8)
                else -> listOf(5.0, 5.3, 5.9, 6.1, 6.4, 6.2, 6.1, 5.9, 5.6, 5.5, 5.3, 5.2)
            }
            samples.mapIndexed { i, v ->
                val seconds = if (samples.size <= 2) 2100L else 300L + i * 600L
                dev.watchtracker.domain.TimedValue(at.plusSeconds(seconds), v)
            }
        } else if (step in setOf("overview-data", "overview-setup", "overview-contributors") && date == today)
            listOf(dev.watchtracker.domain.TimedValue(date.atTime(14, 25).atZone(zone).toInstant(), 5.0))
        else emptyList()
    }
    val goals = if (glucoseDemo || step in setOf("overview-meal", "overview-data", "overview-contributors")) mapOf(Macro.PROTEIN to 95, Macro.CARBS to 225, Macro.FAT to 70)
        else emptyMap()
    val score = nutritionScore(entries, FoodTargets(goals))?.value
    val budget = dev.watchtracker.domain.EnergyBudget(186.0, if (readings.isNotEmpty()) 1446.0 else 958.0)
    if (calendar) FoodCalendarSheet(date, today, FoodDays.kcalByDay(entries, zone),
        onPick = { date = it; calendar = false }) { calendar = false }
    val mealOverview = if (!display.value.glucose) null else mealGlucoseOverview(date, zone, entries,
        readings.takeIf { glucoseDemo || it.isNotEmpty() }, date.plusDays(1).atStartOfDay(zone).toInstant())
    if (settings) NutritionSettingsSheet(preview = true, overview = mealOverview, displayState = display,
        mg = mg.value) { settings = false }
    if (detail) GoalsDetailSample(if (goals.isEmpty()) "empty" else "goals") { detail = false }
    Box(Modifier.fillMaxSize()) {
        val overview = step.startsWith("overview") && step != "overview-contributors"
        if (overview) NutritionMist()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (overview) {
                DaySwitcher(date, today, close, { settings = true }, { date = date.minusDays(1) },
                    { date = minOf(date.plusDays(1), today) }, { calendar = true })
                NutritionPlate(totals.kcal, budget.total, score)
                NutritionLoggingActions({}, {}, {}, {})
                if (display.value.glucose) NutritionHighlights(entries, score, totals.kcal, mealOverview,
                    display.value.mealReading, mg.value, openFoods = { detail = true }, openGlucose = { settings = true })
                else NutritionSummary(totals.kcal, entries.size, entries.map { it.meal }.distinct().size, budget.total)
                MyFoods(entries, date, null, { _, _ -> true }, previewFoods = entries.take(2), preview = true) { _, _ -> }
                if (!hideGoal) DailyGoalCard(goals, if (goals.isEmpty()) 0 else 1910, totals, open = { detail = true },
                    edit = { detail = true }, hide = { hideGoal = true })
            }
            Column(Modifier.fillMaxWidth().softCard().padding(16.dp)) {
                MacroDetailGrid(totals, onFacts = { detail = true }, onSource = { detail = true })
            }
            EnergyCard(totals.kcal, budget)
            DailyFoodSources(dailySources(entries), entries.size, date)
            if (display.value.glucose) GlucoseTimeline(date, zone, readings, entries,
                allowed = glucoseDemo || readings.isNotEmpty(), refreshing = false, failed = false,
                settings = null, refresh = null, displayMg = mg, initialPromptHidden = step == "cgm-hidden")
            if (entries.isEmpty()) {
                FoodTimelineHeading(date, today) {}
                EmptyDay(date == today)
            }
        }
    }
}
