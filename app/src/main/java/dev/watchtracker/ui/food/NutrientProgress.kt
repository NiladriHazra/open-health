package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutrientProgress(foods: List<FoodEntry>, date: LocalDate,
    add: (suspend (FoodEntry) -> Unit)? = null, closeFacts: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("nutrition_goals", 0) }
    val dayKey = "nutrient_day_$date"
    var goals by remember(prefs) { mutableStateOf(NutritionCodec.readGoals(prefs.getString("nutrient_goals", null))) }
    var manual by remember(prefs, dayKey) { mutableStateOf(NutritionCodec.readEntries(prefs.getString(dayKey, null))) }
    // The main Nutrition card and the history sheet can both edit the same targets.
    DisposableEffect(prefs, dayKey) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (key == "nutrient_goals") goals = NutritionCodec.readGoals(store.getString(key, null))
            if (key == dayKey) manual = NutritionCodec.readEntries(store.getString(key, null))
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun updateGoals(next: List<NutrientGoal>) {
        prefs.edit { putString("nutrient_goals", NutritionCodec.goals(next)) }
        goals = next
    }
    fun updateManual(next: List<NutrientEntry>) {
        prefs.edit { if (next.isEmpty()) remove(dayKey) else putString(dayKey, NutritionCodec.entries(next)) }
        manual = next
    }
    if (closeFacts != null) DailyFacts(foods, date, goals, manual, ::updateGoals, ::updateManual, add = add, close = closeFacts)
    else NutrientTracker(foods, date, goals, manual, ::updateGoals, ::updateManual, add = add, preview = false)
}

private fun nutrientColor(goal: NutrientGoal, value: Double): Color = when {
    goal.kind == GoalKind.LIMIT -> Color(0xFFF38967)
    value >= goal.daily -> Color(0xFF43B68A)
    else -> Color(0xFFF6AE49)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutrientTracker(
    foods: List<FoodEntry>, date: LocalDate, goals: List<NutrientGoal>, manual: List<NutrientEntry>,
    updateGoals: (List<NutrientGoal>) -> Unit, updateManual: (List<NutrientEntry>) -> Unit,
    startPicker: GoalKind? = null, startGroup: NutrientGroup? = null,
    startDetail: Nutrient? = null, startEdit: Nutrient? = null, add: (suspend (FoodEntry) -> Unit)? = null,
    preview: Boolean = true, initialEdit: GoalEditorStart? = null, previewQuickAdd: Boolean = false,
) {
    var label by rememberSaveable(date) { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(startPicker) }
    var detail by rememberSaveable(date) { mutableStateOf(startDetail) }
    var edit by rememberSaveable { mutableStateOf(startEdit) }
    var editorStart by remember { mutableStateOf(initialEdit) }
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .75f) else Palette.textSecondary
    Column(Modifier.fillMaxWidth().easeHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GoalKind.entries.forEach { kind ->
            val group = goals.filter { it.kind == kind }.sortedWith(compareBy({ it.nutrient.group.ordinal }, { it.nutrient.title }))
            val name = "${kind.label} nutrients"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text(if (kind == GoalKind.TARGET) "Aim to meet or exceed" else "Stay at or below",
                        style = MaterialTheme.typography.bodyMedium, color = secondary)
                }
                if (group.isNotEmpty()) IconButton({ picker = kind }) { Icon(Icons.Outlined.Settings, "Manage $name", tint = Palette.textPrimary) }
            }
            if (group.isEmpty()) {
                Column(Modifier.fillMaxWidth().softCard().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No ${kind.label.lowercase()} goals", color = secondary)
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Add goals", Modifier.widthIn(max = 210.dp), icon = Icons.Outlined.Add) { picker = kind }
                }
            } else Column(Modifier.fillMaxWidth().softCard()) {
                group.forEachIndexed { index, goal ->
                    if (index > 0) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 70.dp), color = Palette.divider)
                    key(goal.nutrient) {
                        val value = goal.nutrient.total(foods, manual)
                        NutritionGoalRow(goal.nutrient.title, goal.nutrient.goalSymbol, nutrientColor(goal, value),
                            value / goal.daily, goal.status(value), card = false) { detail = goal.nutrient }
                    }
                }
            }
        }
        TextButton({ label = true }, Modifier.fillMaxWidth()) { Text("View nutrition facts", color = Palette.accent) }
    }
    if (label) DailyFacts(foods, date, goals, manual, updateGoals, updateManual, add = add, preview = if (preview) "label" else null) { label = false }
    fun closeEditor() { edit = null; editorStart = null }
    fun dismiss() { picker = null; detail = null; closeEditor() }
    if (picker != null || detail != null) OpenHealthBottomSheet(onDismissRequest = ::dismiss,
        containerColor = Palette.background, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        val goal = goals.firstOrNull { it.nutrient == detail }
        if (goal != null) {
            NutrientDetail(goal, foods, manual.filter { it.nutrient == detail }, date,
                onEdit = { edit = goal.nutrient }, onAdd = {
                    val zone = ZoneId.systemDefault()
                    val time = if (date == LocalDate.now(zone)) java.time.Instant.now()
                        else date.atTime(12, 0).atZone(zone).toInstant()
                    updateManual(manual + NutrientEntry(goal.nutrient, it, time))
                }, onDelete = { id -> updateManual(manual.filterNot { it.id == id }) },
                close = { detail = null }, previewQuickAdd = preview && previewQuickAdd)
        } else {
            NutrientPicker(goals, picker ?: GoalKind.TARGET, startGroup, onEdit = { edit = it },
                onOpen = { detail = it }, onDone = ::dismiss, update = updateGoals)
        }
        edit?.let { nutrient ->
            GoalDialog(nutrient, goals.firstOrNull { it.nutrient == nutrient },
                picker.takeIf { detail == null }, ::closeEditor, editorStart) { updated ->
                updateGoals(goals.filterNot { it.nutrient == nutrient } + listOfNotNull(updated))
                closeEditor()
                if (updated == null) detail = null
            }
        }
        BackHandler(picker != null && detail != null && edit == null) { detail = null }
    }
}

@Composable
private fun NutrientPicker(
    goals: List<NutrientGoal>, kind: GoalKind, startGroup: NutrientGroup?, onEdit: (Nutrient) -> Unit,
    onOpen: (Nutrient) -> Unit, onDone: () -> Unit, update: (List<NutrientGoal>) -> Unit,
) {
    val paused = remember { mutableStateMapOf<Nutrient, NutrientGoal>() }
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf(startGroup) }
    val visible = Nutrient.entries.filter { (group == null || group == it.group) && it.title.contains(query.trim(), true) }
        .sortedBy { it.title }
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.9f).navigationBarsPadding().imePadding().padding(horizontal = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${kind.label} nutrients", Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
            GlassTextButton(onDone, prominent = true) { Text("Done") }
        }
        TextField(query, { query = it }, Modifier.fillMaxWidth(),
            singleLine = true, placeholder = { Text("Search nutrients") })
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { FilterChip(group == null, { group = null }, { Text("All") }) }
            items(NutrientGroup.entries) { g ->
                FilterChip(group == g, { group = g }, { Text(g.label) })
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (visible.isEmpty()) item { Text("No matches", color = Palette.textSecondary) }
            items(visible, key = { it.name }) { n ->
                val g = goals.firstOrNull { it.nutrient == n }
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button) {
                    if (g == null) onEdit(n) else onOpen(n)
                }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(n.title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text(if (g == null) n.unit else "${g.kind.label} · ${g.amount(g.daily)}",
                            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    IconButton({ onEdit(n) }) { Icon(Icons.Outlined.Settings, "Edit ${n.title}", tint = Palette.textSecondary) }
                    Switch(g?.kind == kind, { checked ->
                        val prior = paused[n]
                        when {
                            !checked && g != null -> {
                                paused[n] = g
                                update(goals.filterNot { it.nutrient == n })
                            }
                            prior != null && g == null -> update(goals + prior)
                            else -> onEdit(n)
                        }
                    }, modifier = Modifier.semantics { contentDescription = "${kind.label} · ${n.title}" })
                }
            }
        }
    }
}

@Composable
internal fun AmountField(title: String, unit: String, value: String, set: (String) -> Unit) {
    TextField(value, { if (it.length <= 12 && it.all { c -> c.isDigit() || c == ',' || c == '.' }) set(it) },
        Modifier.fillMaxWidth(), label = { Text(title) }, suffix = { Text(unit) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = value.isNotEmpty() && nutrientValue(value) == null)
}

internal data class GoalEditorStart(val menu: Boolean = false, val kind: GoalKind? = null, val daily: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalDialog(
    n: Nutrient, goal: NutrientGoal?, preferred: GoalKind?, close: () -> Unit,
    start: GoalEditorStart? = null, save: (NutrientGoal?) -> Unit,
) {
    var kind by rememberSaveable(n) { mutableStateOf<GoalKind?>(start?.kind ?: preferred ?: goal?.kind ?: GoalKind.TARGET) }
    var choosing by remember(n) { mutableStateOf(start?.menu == true) }
    var daily by rememberSaveable(n) { mutableStateOf(start?.daily ?: goal?.daily?.let(::amountText).orEmpty()) }
    var quick by rememberSaveable(n) { mutableStateOf(goal?.quick?.let(::amountText).orEmpty()) }
    val intent = kind
    val updated = intent?.let { n.editedGoal(it, daily, quick) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close editor", tint = Palette.textPrimary) }
                Text(n.title, Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Spacer(Modifier.width(48.dp))
            }
            Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button) { choosing = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tracking intent", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(when (intent) {
                        GoalKind.TARGET -> "Aim to reach this amount"
                        GoalKind.LIMIT -> "Stay at or below this amount"
                        null -> "Keep entries without a goal"
                    }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    Text(intent?.label ?: "None", color = Palette.accent)
                    GlassMenu(choosing, { choosing = false }) {
                        listOf(GoalKind.TARGET, GoalKind.LIMIT, null).forEach { choice ->
                            GlassMenuItem(choice?.label ?: "None", {
                                kind = choice
                                choosing = false
                            }, selected = choice == intent)
                        }
                    }
                }
                Chevron(tint = Palette.textSecondary)
            }
            if (intent != null) {
                AmountField("Daily ${intent.label.lowercase()}", n.unit, daily) { daily = it }
                AmountField("Quick add amount", n.unit, quick) { quick = it }
                if (quick.isBlank()) Text("Quick add uses the daily amount.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            PrimaryButton(if (intent == null) "Remove goal" else "Save",
                enabled = updated != goal && (intent == null || updated != null)) { save(updated) }
        }
    }
}

internal data class NutrientSource(
    val id: String, val time: java.time.Instant, val amount: Double, val food: FoodEntry? = null,
)

internal fun nutrientSources(
    nutrient: Nutrient, foods: List<FoodEntry>, manual: List<NutrientEntry>,
): List<NutrientSource> {
    val additions = manual.asReversed().filter { it.nutrient == nutrient }
        .map { NutrientSource(it.id, it.time, it.quantity) }
    val meals = foods.mapNotNull { food ->
        val amount = nutrient.fromFood(food)
        if (amount > 0) NutrientSource(food.id, food.time, amount, food) else null
    }
    return (additions + meals).sortedByDescending { it.time }
}

@Composable
internal fun NutrientDetail(
    goal: NutrientGoal, foods: List<FoodEntry>, manual: List<NutrientEntry>, date: LocalDate,
    onEdit: () -> Unit, onAdd: (Double) -> Unit, onDelete: (String) -> Unit, close: () -> Unit,
    previewQuickAdd: Boolean = false,
) {
    val n = goal.nutrient
    val value = n.total(foods, manual)
    var custom by rememberSaveable(n, date) { mutableStateOf<String?>(null) }
    var selected by rememberSaveable(n, date) { mutableStateOf<String?>(null) }
    var removing by rememberSaveable(n, date) { mutableStateOf<String?>(null) }
    val entries = remember(foods, manual, n) { nutrientSources(n, foods, manual) }
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val time = remember(use24) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a").withZone(ZoneId.systemDefault()) }
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .75f) else Palette.textSecondary
    val list = rememberLazyListState()
    var pending by remember(n, date) { mutableStateOf<Pair<Set<String>, Double>?>(null) }
    var addedId by remember(n, date) { mutableStateOf<String?>(null) }
    fun addAmount(amount: Double) {
        if (pending != null) return
        pending = manual.map { it.id }.toSet() to amount
        onAdd(amount)
    }
    if (previewQuickAdd) {
        var shown by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!shown) {
                shown = true
                addAmount(goal.quick)
            }
        }
    }
    LaunchedEffect(manual, pending) {
        val (prior, amount) = pending ?: return@LaunchedEffect
        val new = manual.firstOrNull { it.nutrient == n && it.id !in prior && it.quantity == amount }
        if (new != null) {
            addedId = new.id
            pending = null
        } else {
            // The caller may reject an update. Never show a success indicator without a new entry.
            delay(1800)
            pending = null
        }
    }
    LaunchedEffect(addedId) {
        if (addedId != null) {
            list.scrollToItem(0)
            delay(3200)
            addedId = null
        }
    }
    val added = manual.firstOrNull { it.id == addedId }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close", tint = Palette.textPrimary) }
            Text(n.title, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            GlassIconButton(onEdit) { Icon(Icons.Outlined.Settings, "Edit goal", tint = Palette.textPrimary) }
        }
        if (added != null) {
            val success = if (Palette.isDark) Color(0xFF83D9B6) else Color(0xFF13684D)
            Surface(Modifier.align(Alignment.CenterHorizontally).semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            }, shape = RoundedCornerShape(22.dp), color = success.copy(.12f), contentColor = success) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(16.dp))
                    Text("Added ${goal.amount(added.quantity)}", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                NutrientMeter(goal, value, nutrientColor(goal, value))
            }
            item {
                Text(if (date == LocalDate.now()) "Today’s entries" else date.format(DateTimeFormatter.ofPattern("MMM d, yyyy")),
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(when {
                    entries.isEmpty() -> "No entries yet"
                    entries.all { it.food == null } -> "Manually added"
                    entries.all { it.food != null } -> "From logged food"
                    else -> "From food and manual entries"
                }, style = MaterialTheme.typography.bodyMedium, color = secondary)
            }
            items(entries, key = { (if (it.food == null) "manual:" else "food:") + it.id }) { entry ->
                val food = entry.food
                Row(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 1.dp)
                    .then(if (food != null) Modifier.clickable(role = Role.Button, onClickLabel = "View nutrition facts") {
                        selected = entry.id
                    } else Modifier)
                    .padding(start = 12.dp, end = if (food == null) 4.dp else 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (food != null) FoodThumb(food, null, compact = true)
                    else Icon(n.goalSymbol, null, Modifier.size(32.dp).padding(4.dp), tint = secondary)
                    Column(Modifier.weight(1f)) {
                        Text(food?.name ?: n.title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        Text((if (food == null) "Manual · " else "") + time.format(entry.time),
                            color = secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("+${goal.amount(entry.amount)}", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.widthIn(max = 118.dp))
                    if (food != null) Chevron(tint = secondary, size = 16.dp)
                    else IconButton({ removing = entry.id }) {
                        Icon(Icons.Outlined.Delete, "Remove ${goal.amount(entry.amount)} at ${time.format(entry.time)}", tint = secondary)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            val short = maxWidth / LocalDensity.current.fontScale < 316.dp || goal.amount(goal.quick).length > 9
            val quick = @Composable { modifier: Modifier ->
                PrimaryButton("Add ${goal.amount(goal.quick)}", modifier, enabled = pending == null, icon = Icons.Outlined.Add) {
                    addAmount(goal.quick)
                }
            }
            val entry = @Composable { modifier: Modifier ->
                SecondaryButton("Add custom", Icons.Outlined.Add, modifier) { custom = "" }
            }
            if (short) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quick(Modifier.fillMaxWidth())
                entry(Modifier.fillMaxWidth())
            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                quick(Modifier.weight(1f))
                entry(Modifier.weight(1f))
            }
        }
    }
    foods.firstOrNull { it.id == selected }?.let { food ->
        NutritionLabel(food.name, listOf(food)) { selected = null }
    }
    manual.firstOrNull { it.id == removing }?.let { entry ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Remove ${goal.amount(entry.quantity)}?") },
            text = { Text("This removes the manual ${n.title.lowercase()} entry at ${time.format(entry.time)}.") },
            confirmButton = { TextButton({ removing = null; onDelete(entry.id) }, destructive = true) { Text("Remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } })
    }
    custom?.let { raw ->
        val amount = nutrientValue(raw)
        AlertDialog(onDismissRequest = { custom = null }, title = { Text(n.title) },
            text = { AmountField("Amount", n.unit, raw) { custom = it } },
            confirmButton = { TextButton(enabled = amount != null && pending == null,
                onClick = { amount?.let(::addAmount); custom = null }) { Text("Add") } },
            dismissButton = { TextButton({ custom = null }) { Text("Cancel") } })
    }
}
