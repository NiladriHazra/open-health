package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyFacts(
    foods: List<FoodEntry>, date: LocalDate, goals: List<NutrientGoal>, manual: List<NutrientEntry>,
    updateGoals: (List<NutrientGoal>) -> Unit, updateManual: (List<NutrientEntry>) -> Unit,
    add: (suspend (FoodEntry) -> Unit)? = null, preview: String? = null, close: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context, preview) { if (preview == null) context.getSharedPreferences("nutrition_goals", 0) else null }
    var calories by remember { mutableIntStateOf(prefs?.getInt("calorie_goal", 0) ?: 1892) }
    var targets by remember { mutableStateOf(Macro.entries.associateWith {
        prefs?.getInt(it.name, 0) ?: when (it) { Macro.FAT -> 63; Macro.CARBS -> 220; Macro.PROTEIN -> 110 }
    }) }
    var split by remember { mutableStateOf(prefs?.getString("macro_percentages", null)) }
    var macro by rememberSaveable(date) { mutableStateOf(if (preview == "fat") Macro.FAT else null) }
    var energy by rememberSaveable(date) { mutableStateOf(preview == "energy") }
    var nutrient by rememberSaveable(date) { mutableStateOf(if (preview == "cholesterol") Nutrient.CHOLESTEROL else null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var configure by rememberSaveable { mutableStateOf(false) }
    NutritionLabel(date.format(DateTimeFormatter.ofPattern("MMM d, yyyy")), foods, manual,
        openMacro = { macro = it; energy = it == null },
        openNutrient = { nutrient = it; configure = goals.none { g -> g.nutrient == it } }, onClose = close)
    val selected = macro
    if (energy || selected != null) OpenHealthBottomSheet(
        onDismissRequest = { energy = false; macro = null }, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        if (selected != null) Sources(selected, foods, foods.sumOf(selected.amount), targets[selected] ?: 0,
            date, editGoal = { settings = true }, add = add)
        else CalorieSources(foods, date, calories, add, { settings = true }) { energy = false }
        if (settings) OpenHealthBottomSheet(onDismissRequest = { settings = false }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            MacroPlan(targets, calories, split) { values, kcal, percentage ->
                prefs?.edit {
                    values.forEach { (m, value) -> putInt(m.name, value) }
                    putInt("calorie_goal", kcal)
                    putString("macro_percentages", percentage)
                }
                targets = values
                calories = kcal
                split = percentage
                settings = false
            }
        }
    }
    nutrient?.let { n ->
        val goal = goals.firstOrNull { it.nutrient == n }
        if (goal != null) OpenHealthBottomSheet(onDismissRequest = { nutrient = null }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            NutrientDetail(goal, foods, manual.filter { it.nutrient == n }, date, onEdit = { configure = true },
                onAdd = {
                    val zone = ZoneId.systemDefault()
                    val time = if (date == LocalDate.now(zone)) java.time.Instant.now()
                        else date.atTime(12, 0).atZone(zone).toInstant()
                    updateManual(manual + NutrientEntry(n, it, time))
                }, onDelete = { id -> updateManual(manual.filterNot { it.id == id }) },
                close = { nutrient = null })
        }
        if (configure) GoalDialog(n, goal, null, {
            configure = false
            if (goal == null) nutrient = null
        }) { value ->
            updateGoals(goals.filterNot { it.nutrient == n } + listOfNotNull(value))
            if (value == null) nutrient = null
            configure = false
        }
    }
}

@Composable
private fun CalorieSources(
    foods: List<FoodEntry>, date: LocalDate, calories: Int, add: (suspend (FoodEntry) -> Unit)?,
    edit: () -> Unit, close: () -> Unit,
) {
    val time = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a")
        .withZone(ZoneId.systemDefault())
    var custom by rememberSaveable { mutableStateOf(false) }
    if (custom && add != null) MacroEntrySheet(null, date, { custom = false }, add)
    Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).navigationBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close calories", tint = Palette.textPrimary) }
            Text("Calories", Modifier.weight(1f), textAlign = TextAlign.Center, color = Palette.textPrimary,
                style = MaterialTheme.typography.titleMedium)
            GlassIconButton(edit) { Icon(Icons.Outlined.Settings, "Edit calorie goal", tint = Palette.textPrimary) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { NutritionGauge(foods.sumOf { it.kcal }, calories.toDouble(), "kcal", Palette.accent) }
            item {
                Text(if (date == LocalDate.now()) "Today’s entries" else date.format(DateTimeFormatter.ofPattern("MMM d, yyyy")),
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (foods.isEmpty()) Text("No entries yet", color = Palette.textSecondary)
            }
            items(foods.sortedByDescending { it.time }, key = { it.id }) { food ->
                Row(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FoodThumb(food, null, compact = true)
                    Column(Modifier.weight(1f)) {
                        Text(food.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(time.format(food.time), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("+${kcalText(food.kcal)} kcal", color = Palette.textPrimary)
                }
            }
        }
        if (add != null) PrimaryButton("Add custom", Modifier.padding(bottom = 14.dp)) { custom = true }
    }
}
