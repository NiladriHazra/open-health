package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.GoalDial
import androidx.compose.material.icons.filled.Add
import dev.watchtracker.data.food.amountText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.Egg
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.macroGrams
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class Macro(
    val label: String,
    val color: Color,
    val calories: Int,
    val total: (FoodTotals) -> Double,
    val amount: (FoodEntry) -> Double,
) {
    PROTEIN("Protein", ProteinColor, 4, FoodTotals::protein, FoodEntry::protein),
    CARBS("Carbs", CarbColor, 4, FoodTotals::carbs, FoodEntry::carbs),
    FAT("Fat", FatColor, 9, FoodTotals::fat, FoodEntry::fat);

    val ink: Color get() = when (this) {
        PROTEIN -> ProteinInk
        CARBS -> CarbInk
        FAT -> FatInk
    }
}

/** Grams compare mass. The percentage view compares energy from the three macros. */
internal fun macroShares(totals: FoodTotals, percent: Boolean): Map<Macro, Double> {
    val values = Macro.entries.associateWith { macro ->
        macro.total(totals) * if (percent) macro.calories else 1
    }
    val sum = values.values.sum()
    return values.mapValues { (_, amount) -> if (sum > 0.0) amount / sum else 0.0 }
}

@Composable
internal fun MacroDetailGrid(totals: FoodTotals, onFacts: () -> Unit, onSource: (Macro) -> Unit) {
    var percent by rememberSaveable { mutableStateOf(false) }
    val shares = remember(totals, percent) { macroShares(totals, percent) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "View nutrition facts") { onFacts() },
            verticalAlignment = Alignment.CenterVertically) {
            Text("Nutritional details", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textSecondary)
        }
        Segmented(listOf("g", "%"), if (percent) 1 else 0, { percent = it == 1 }, ground = Palette.surface)
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Macro.entries.reversed().forEach { macro ->
            val g = macro.total(totals)
            val ratio = shares.getValue(macro)
            Column(
                Modifier.weight(1f).pressSquish().clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "View ${macro.label} sources") { onSource(macro) }
                    .padding(vertical = 6.dp),
            ) {
                dev.watchtracker.ui.workout.ShareKeys(macro.color, ratio.toFloat(), Modifier.fillMaxWidth().height(34.dp))
                Spacer(Modifier.height(6.dp))
                Text(if (!percent) grams(g) else "${(100 * ratio).roundToInt()}%",
                    style = HeadingNumber.copy(fontSize = 19.sp), color = Palette.textPrimary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(macro.label, color = macro.ink, style = MaterialTheme.typography.labelLarge)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = macro.ink)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MacroCard(totals: FoodTotals, entries: List<FoodEntry>, date: LocalDate, history: List<FoodEntry>, observed: () -> RecordedEnergy? = { null }, add: suspend (FoodEntry) -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("nutrition_goals", 0) }
    var goals by remember(prefs) {
        mutableStateOf(Macro.entries.associateWith { prefs.getInt(it.name, 0) })
    }
    var calories by remember(prefs) { mutableIntStateOf(prefs.getInt("calorie_goal", 0)) }
    var percentage by remember(prefs) { mutableStateOf(prefs.getString("macro_percentages", null)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == "calorie_goal" || key == "macro_percentages" || Macro.entries.any { it.name == key }) {
                goals = Macro.entries.associateWith { store.getInt(it.name, 0) }
                calories = store.getInt("calorie_goal", 0)
                percentage = store.getString("macro_percentages", null)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val hasGoals = calories > 0 || goals.values.any { it > 0 }
    var hidden by remember(prefs) { mutableStateOf(prefs.getBoolean("hide_goal_prompt", false)) }
    var facts by rememberSaveable(date) { mutableStateOf(false) }
    var overview by rememberSaveable(date) { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(date) { mutableStateOf<Macro?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (hasGoals || !hidden) DailyGoalCard(goals, calories, totals, open = { overview = true },
            edit = { editing = true }, hide = {
                prefs.edit { putBoolean("hide_goal_prompt", true) }
                hidden = true
            })
        Column(Modifier.fillMaxWidth().softCard().padding(16.dp).easeHeight()) {
            MacroDetailGrid(totals, onFacts = { facts = true }, onSource = { selected = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 44.dp).clickable(role = Role.Button) { overview = true },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Goals & history", Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                    dev.watchtracker.ui.components.CardArrow()
                }
                if (hasGoals || hidden) GlassTextButton(onClick = { editing = true }) {
                    Text(if (hasGoals) "Edit goals" else "Set goals")
                }
            }
        }
    }

    if (facts) NutrientProgress(entries, date, add = add, closeFacts = { facts = false })
    if (overview) NutritionGoalsSheet(history, date, goals, calories,
        edit = { editing = true }, close = { overview = false }, add = add)
    if (editing) {
        OpenHealthBottomSheet(onDismissRequest = { editing = false }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            MacroPlan(goals, calories, percentage, observed(),
                profile = { dev.watchtracker.data.ProfileStore(context).load() }) { updated, energy, split ->
                prefs.edit {
                    updated.forEach { (macro, grams) -> putInt(macro.name, grams) }
                    putInt("calorie_goal", energy)
                    putString("macro_percentages", split)
                }
                goals = updated
                calories = energy
                percentage = split
                editing = false
            }
        }
    }
    selected?.let { macro ->
        OpenHealthBottomSheet(onDismissRequest = { selected = null }, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Sources(macro, entries, macro.total(totals), goals.getValue(macro), date,
                editGoal = { selected = null; editing = true }, add = add)
        }
    }
}

@Composable
internal fun GoalEditor(
    goals: Map<Macro, Int>, calories: Int, percentage: String?,
    onBack: (() -> Unit)? = null, save: (Map<Macro, Int>, Int, String?) -> Unit,
) {
    var kcal by rememberSaveable { mutableStateOf(calories.takeIf { it > 0 }?.toString().orEmpty()) }
    var percent by rememberSaveable { mutableStateOf(percentage != null) }
    var amounts by rememberSaveable { mutableStateOf(ArrayList(Macro.entries.map {
        goals.getValue(it).takeIf { g -> g > 0 }?.toString().orEmpty()
    })) }
    var split by rememberSaveable { mutableStateOf(ArrayList(
        percentage?.split(",")?.takeIf { it.size == 3 } ?: listOf("", "", "")
    )) }
    var locked by rememberSaveable { mutableStateOf(arrayListOf<Int>()) }
    val energy = kcal.toIntOrNull() ?: 0
    val computed = macroGrams(energy, split.map { it.toIntOrNull() ?: -1 })
    val targets = if (percent) computed else amounts.map { it.toIntOrNull() ?: 0 }
    val currentInputs = (if (percent) split else amounts).map { it.toIntOrNull() ?: 0 }
    val balance = balanceMacros(energy, currentInputs, percent, locked.toSet())
    val focus = LocalFocusManager.current
    var guide by rememberSaveable { mutableStateOf(false) }
    if (guide) MacroGuide(targets) { guide = false }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) GlassTextButton(onBack) { Text("Back") }
            Text("Custom goal", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            GlassIconButton({ focus.clearFocus(); guide = true }) {
                Icon(Icons.Outlined.Info, "About macronutrients", tint = Palette.textSecondary)
            }
        }
        if (targets != null && targets.any { it > 0 }) {
            MacroSplit(targets[0].toDouble(), targets[1].toDouble(), targets[2].toDouble(), legend = false)
        }
        TextField(kcal, { if (it.length <= 5 && it.all { c -> c in '0'..'9' }) kcal = it },
            Modifier.fillMaxWidth(), label = { Text("Calorie goal") }, suffix = { Text("kcal") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true, isError = kcal.isNotEmpty() && energy == 0)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Macros", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Segmented(listOf("Grams", "%"), if (percent) 1 else 0, { mode ->
                if (mode == 0 && computed != null) amounts = ArrayList(computed.map { if (it == 0) "" else it.toString() })
                if (mode == 1 && !percent && amounts.any { it.isNotBlank() }) {
                    val grams = amounts.map { it.toIntOrNull() ?: 0 }
                    if (grams != computed) macroPercentages(grams)?.let { result ->
                        split = ArrayList(result.map { it.toString() })
                    }
                }
                percent = mode == 1
            })
        }
        Macro.entries.reversed().forEach { macro ->
            val index = macro.ordinal
            val input = (if (percent) split else amounts)[index]
            val equivalent = if (percent) computed?.get(index)?.let { "$it g" }
                else macroPercentages(currentInputs)?.get(index)?.let { "$it%" }
            TextField(input, { next ->
                if (next.length <= (if (percent) 3 else 5) && next.all { it in '0'..'9' }) {
                    if (percent) split = ArrayList(split).apply { set(index, next) }
                    else amounts = ArrayList(amounts).apply { set(index, next) }
                }
            }, Modifier.fillMaxWidth(),
                label = { Text(macro.label + (equivalent?.let { " · $it" } ?: ""), color = macro.ink) },
                suffix = { Text(if (percent) "%" else "g") },
                trailingIcon = {
                    val fixed = index in locked
                    IconButton({ locked = ArrayList(if (fixed) locked - index else locked + index) }) {
                        Icon(if (fixed) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            if (fixed) "Unlock ${macro.label}" else "Lock ${macro.label}",
                            tint = if (fixed) Palette.accent else Palette.textSecondary)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                isError = if (percent) (input.toIntOrNull() ?: 0) > 100 else input.toIntOrNull() == 0)
        }
        if (percent && computed == null) Text("Enter a calorie goal and three percentages that total 100%.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        if (!percent) Text("Leave a field blank to remove that goal.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium)
        TextButton({
            focus.clearFocus()
            if (balance != null) {
                if (percent) split = ArrayList(balance.map { it.toString() })
                else amounts = ArrayList(balance.map { if (it > 0) it.toString() else "" })
            }
        }, Modifier.fillMaxWidth(), enabled = balance != null && balance != currentInputs) {
            Text(if (percent) "Balance to 100%" else "Balance to calorie goal")
        }
        PrimaryButton("Save goals", enabled = targets != null && (energy > 0 || targets.any { it > 0 }) &&
            (kcal.isEmpty() || energy > 0) &&
            (percent || amounts.none { it.toIntOrNull() == 0 })) {
            if (targets != null) save(Macro.entries.associateWith { targets[it.ordinal] }, energy,
                if (percent) split.joinToString(",") else null)
        }
        TextButton({
            focus.clearFocus()
            locked = arrayListOf()
            kcal = calories.takeIf { it > 0 }?.toString().orEmpty()
            amounts = ArrayList(Macro.entries.map { goals.getValue(it).takeIf { g -> g > 0 }?.toString().orEmpty() })
            split = ArrayList(percentage?.split(",")?.takeIf { it.size == 3 } ?: listOf("", "", ""))
            percent = percentage != null
        }, Modifier.fillMaxWidth()) { Text("Reset", color = Palette.textSecondary) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MacroGuide(grams: List<Int>?, dismiss: () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 30.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("About macronutrients", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    color = Palette.textPrimary)
                GlassIconButton(dismiss) { Icon(Icons.Outlined.Close, "Close guide", tint = Palette.textSecondary) }
            }
            Macro.entries.reversed().forEach { macro ->
                val (icon, example) = when (macro) {
                    Macro.FAT -> Icons.Outlined.WaterDrop to "A gram of fat provides 9 calories."
                    Macro.CARBS -> Icons.Outlined.BakeryDining to "Count the carbs in each portion."
                    Macro.PROTEIN -> Icons.Outlined.Egg to "Your protein goal is measured in grams."
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(macro.label, style = MaterialTheme.typography.titleMedium, color = macro.ink)
                        Text("${macro.calories} kcal per gram", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        Text(example, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        val amount = grams?.getOrNull(macro.ordinal)?.takeIf { it > 0 }
                        val quantity = amount ?: 10
                        val prefix = if (amount == null) "Example" else "Your entry"
                        Text("$prefix · $quantity g × ${macro.calories} = ${kcalText(quantity.toDouble() * macro.calories)} kcal",
                            style = MaterialTheme.typography.bodyMedium, color = macro.ink)
                    }
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(macro.color.copy(.13f)),
                        contentAlignment = Alignment.Center) { Icon(icon, null, tint = macro.ink) }
                }
            }
            Text("Percentages refer to calories. Grams are rounded, so the totals may differ slightly.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}

@Composable
internal fun NutritionGauge(total: Double, goal: Double, unit: String, color: Color, limit: Boolean = false) {
    val ratio = if (goal > 0) total / goal else 0.0
    val delta = total - goal
    val label = when {
        goal <= 0 -> "logged"
        abs(delta) < .0005 -> if (limit) "At limit" else "Goal reached"
        delta > 0 -> if (limit) "over limit" else "above goal"
        else -> "left"
    }
    val amount = if (goal <= 0 || abs(delta) < .0005) total else abs(delta)
    GoalDial(
        ratio = ratio.takeIf { goal > 0 },
        summary = "${amountText(total)} / ${amountText(goal)} $unit",
        amount = "${amountText(amount)} $unit", label = label, ink = color,
        modifier = Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = 14.dp),
        alert = limit && delta > 0,
    )
}

@Composable
internal fun Sources(macro: Macro, entries: List<FoodEntry>, total: Double, goal: Int, date: LocalDate,
    editGoal: (() -> Unit)? = null, add: (suspend (FoodEntry) -> Unit)? = null) {
    var custom by rememberSaveable { mutableStateOf(false) }
    if (custom && add != null) MacroEntrySheet(macro, date, { custom = false }, add)
    val sources = remember(entries, macro) { entries.filter { macro.amount(it) > 0 }.sortedByDescending { it.time } }
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .76f) else Palette.textSecondary
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val clock = remember(use24) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a") }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.88f).navigationBarsPadding().padding(horizontal = 18.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
            Text(macro.label, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            if (editGoal != null) GlassIconButton(editGoal, Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Outlined.Settings, "Edit macro goals", tint = Palette.textPrimary)
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { NutritionGauge(total, goal.toDouble(), "g", macro.color) }
            item {
                Text(if (date == LocalDate.now()) "Today’s entries" else date.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                    Modifier.padding(top = 8.dp), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                if (sources.isEmpty()) Text("No ${macro.label.lowercase()} logged yet.",
                    color = secondary, style = MaterialTheme.typography.bodyMedium)
            }
            items(sources, key = { it.id }) { entry ->
                Row(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoodThumb(entry, null, compact = true, fallbackMacro = macro)
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text("${entry.meal.label} · ${entry.time.atZone(java.time.ZoneId.systemDefault()).format(clock)}",
                            color = secondary, style = MaterialTheme.typography.labelMedium)
                    }
                    Text("+${amountText(macro.amount(entry))} g", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (add != null) PrimaryButton("Add custom", Modifier.padding(vertical = 12.dp), icon = Icons.Filled.Add) { custom = true }
    }
}
