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
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate

/** Synthetic inputs only. All writes stay in this composition. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutrientFlowReview(route: String, close: () -> Unit) {
    val step = route.removePrefix("food-goal-")
    val today = LocalDate.now()
    val cholesterol = Nutrient.CHOLESTEROL
    val sugar = Nutrient.ADDED_SUGARS
    val over = step.startsWith("limit")
    val overview = step in setOf("limit-overview", "limit-basic", "limit-list")
    val zone = java.time.ZoneId.systemDefault()
    fun at(hour: Int, minute: Int) = today.atTime(hour, minute).atZone(zone).toInstant()
    val intentStep = step.startsWith("intent")
    val sugarStep = step.startsWith("sugar")
    val limit = over || step in setOf("intent-saved", "intent-overview")
    val initial = remember(step) {
        listOf(
            NutrientGoal(sugar, GoalKind.TARGET, if (sugarStep && step != "sugar-saved") 25.0 else 20.0, 5.0),
            NutrientGoal(cholesterol, if (limit) GoalKind.LIMIT else GoalKind.TARGET, 300.0, 50.0),
            NutrientGoal(Nutrient.FIBER, GoalKind.TARGET, 28.0, 5.0),
            NutrientGoal(Nutrient.CHROMIUM, GoalKind.LIMIT, 35.0, 5.0),
            NutrientGoal(Nutrient.COPPER, GoalKind.LIMIT, .9, .1),
            NutrientGoal(Nutrient.FOLATE, GoalKind.LIMIT, 400.0, 50.0),
        )
    }
    var goals by remember(step) {
        mutableStateOf(when (step) {
            "limit-overview", "limit-basic", "limit-list" -> buildList {
                if (step == "limit-list") add(NutrientGoal(sugar, GoalKind.TARGET, 25.0, 5.0))
                add(NutrientGoal(Nutrient.CAFFEINE, GoalKind.TARGET, 400.0, 50.0))
                if (step == "limit-list") add(NutrientGoal(cholesterol, GoalKind.LIMIT, 300.0, 50.0))
                add(NutrientGoal(Nutrient.ALCOHOL, GoalKind.LIMIT, 1.0, 1.0))
            }
            "all", "core", "empty" -> emptyList()
            "sugar", "sugar-edited", "sugar-saved" -> initial.take(1)
            else -> initial
        })
    }
    var manual by remember(step) {
        mutableStateOf(when {
            overview -> listOf(NutrientEntry(Nutrient.CAFFEINE, 70.0, at(9, 0)), NutrientEntry(Nutrient.ALCOHOL, 1.0, at(19, 0)))
            step.endsWith("-added") || intentStep -> listOf(NutrientEntry(cholesterol, 50.0, at(23, 29)))
            else -> emptyList()
        })
    }
    val foods = remember(over) {
        if (!over) emptyList() else listOf(
            FoodEntry(name = "Avocado with scrambled egg", time = at(14, 7), meal = Meal.LUNCH,
                kcal = 433.0, fat = 36.4, carbs = 11.2, protein = 15.7, iconKey = "avocado", additionalNutrients = mapOf(cholesterol to 390.7)),
            FoodEntry(name = "Butter cookies", time = at(14, 7), meal = Meal.LUNCH,
                kcal = 265.0, fat = 12.0, carbs = 32.8, protein = 4.0, iconKey = "cookie", additionalNutrients = mapOf(cholesterol to 77.1)),
            FoodEntry(name = "Fried chicken", time = at(12, 30), meal = Meal.LUNCH,
                kcal = 503.0, fat = 31.3, carbs = 30.2, protein = 31.6, iconKey = "chicken", additionalNutrients = mapOf(cholesterol to 102.0)),
        )
    }
    when (step) {
        "additional" -> {
            var pepper by remember {
                mutableStateOf(FoodEntry(name = "Ground black pepper", portion = "100 g", kcal = 251.0,
                    additionalNutrients = mapOf(Nutrient.COPPER to .9, Nutrient.MAGNESIUM to 171.0,
                        Nutrient.MANGANESE to 12.0, Nutrient.PHOSPHORUS to 158.0, Nutrient.SELENIUM to 4.9, Nutrient.ZINC to 1.2)))
            }
            NutritionLabel(pepper.name, listOf(pepper),
                onChange = { n, value -> pepper = Portion(pepper).withNutrient(n, value).base },
                startSelecting = true, onClose = close)
        }
        "history" -> GoalReview(true, close)
        "settings", "settings-end" -> NutritionSettingsSheet(preview = true, startAtEnd = step == "settings-end", close = close)
        "percent", "grams", "empty", "targets", "intent-overview", "limit-overview", "limit-basic", "limit-list" -> {
            var values by remember { mutableStateOf(when {
                step == "limit-overview" -> Macro.entries.associateWith { 0 }
                overview -> mapOf(Macro.FAT to 72, Macro.PROTEIN to 163, Macro.CARBS to 217)
                else -> Macro.entries.associateWith { listOf(142, 189, 63)[it.ordinal] }
            }) }
            var calories by remember { mutableIntStateOf(when { step == "limit-overview" -> 0; overview -> 2168; else -> 1892 }) }
            var split by remember { mutableStateOf(if (step == "percent") "30,40,30" else null) }
            var editing by remember { mutableStateOf(step == "percent" || step == "grams") }
            if (editing) OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                GoalEditor(values, calories, split) { next, energy, percentages ->
                    values = next
                    calories = energy
                    split = percentages
                    editing = false
                }
            } else NutritionGoalsSheet(foods, today, values, calories, { editing = true }, close,
                sample = true, sampleGoals = goals, sampleManual = manual,
                startAtNutrients = overview || step in setOf("empty", "targets", "intent-overview"))
        }
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Sample goals", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            NutrientTracker(foods, today, goals, manual, { goals = it }, { manual = it },
                previewQuickAdd = step == "limit-confirm",
                startPicker = if (sugarStep || step in setOf("core", "core-set", "all")) GoalKind.TARGET else null,
                startGroup = if (sugarStep || step in setOf("core", "core-set")) NutrientGroup.CORE else null,
                startDetail = if (over || step.startsWith("cholesterol") || intentStep) cholesterol else null,
                startEdit = when (step) {
                    "sugar", "sugar-edited" -> sugar
                    "intent", "intent-menu", "intent-limit" -> cholesterol
                    else -> null
                },
                initialEdit = when (step) {
                    "intent-menu" -> GoalEditorStart(menu = true)
                    "intent-limit" -> GoalEditorStart(kind = GoalKind.LIMIT)
                    "sugar-edited" -> GoalEditorStart(daily = "20")
                    else -> null
                })
        }
    }
}
