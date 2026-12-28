package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId

/** Synthetic meals and session-only goals. No access to the user’s food log or preferences. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalReview(withTargets: Boolean, close: () -> Unit) {
    val today = LocalDate.now()
    val sample = remember(today) {
        (0..42).filterNot { it in setOf(4, 11, 18) }.map { age ->
            val protein = 77.0 + (age * 19) % 44
            val carbs = 172.0 + (age * 17) % 75
            val fat = 58.0 + (age * 13) % 31
            FoodEntry(name = "Sample meals", time = today.minusDays(age.toLong()).atTime(12, 0)
                .atZone(ZoneId.systemDefault()).toInstant(), protein = protein, carbs = carbs, fat = fat,
                kcal = (protein + carbs) * 4 + fat * 9)
        }
    }
    var goals by remember(withTargets) { mutableStateOf(Macro.entries.associateWith {
        if (withTargets) listOf(100, 220, 60)[it.ordinal] else 0
    }) }
    var calories by remember(withTargets) { mutableIntStateOf(if (withTargets) 1900 else 0) }
    var split by remember { mutableStateOf<String?>(null) }
    var edit by remember { mutableStateOf(false) }
    NutritionGoalsSheet(sample, today, goals, calories, { edit = true }, close, sample = true)
    if (edit) OpenHealthBottomSheet(onDismissRequest = { edit = false }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        GoalEditor(goals, calories, split) { next, energy, percentages ->
            goals = next
            calories = energy
            split = percentages
            edit = false
        }
    }
}
