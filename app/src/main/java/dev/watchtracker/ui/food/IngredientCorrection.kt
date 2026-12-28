package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Nutrient
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

private fun labelText(value: Double) = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

internal fun Ingredient.labelFields(): List<String> = with(nutrients) {
    listOf(grams, kcal, protein, carbs, fat, fiber, sugar, sodiumMg).map { it?.let(::labelText).orEmpty() }
}

/** Changes one base portion. The recipe's quantity and serving count scale it exactly once. */
internal fun Ingredient.correctedLabel(
    title: String, serving: String, fields: List<String>, extras: Map<Nutrient, String>,
): Ingredient? {
    if (title.isBlank() || fields.size != 8) return null
    val weight = if (fields[0].isBlank()) null else (fields[0].labelNumber()?.takeIf { it > 0.0 } ?: return null)
    val core = fields.drop(1).map { it.labelNumber() ?: return null }
    val more = extras.mapValues { (nutrient, raw) ->
        if (nutrient.hasDedicatedField) return null
        raw.labelNumber() ?: return null
    }
    return copy(name = title.trim(), portion = serving.trim(), grams = weight,
        nutrients = FoodTotals(core[0], core[1], core[2], core[3], core[4], core[5], core[6], more))
}

private fun String.labelNumber(): Double? {
    val raw = trim().replace(',', '.')
    if (raw.any { it !in '0'..'9' && it != '.' }) return null
    return raw.toDoubleOrNull()?.takeIf { it in 0.0..1_000_000.0 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IngredientCorrection(
    item: Ingredient, onDismiss: () -> Unit,
    startPicker: Boolean = false, initialExtras: List<Nutrient> = emptyList(),
    startIcons: Boolean = false, onApply: (Ingredient) -> Unit,
) {
    val focus = LocalFocusManager.current
    var title by rememberSaveable(item) { mutableStateOf(item.name) }
    var icons by rememberSaveable(item) { mutableStateOf(startIcons) }
    var icon by rememberSaveable(item) { mutableStateOf(item.iconKey) }
    var brand by rememberSaveable(item) { mutableStateOf(item.brand.orEmpty()) }
    val iconFood = remember(item, title, icon) {
        dev.watchtracker.data.food.FoodEntry(id = "ingredient", name = title.ifBlank { item.name },
            kcal = item.nutrients.kcal, iconKey = icon)
    }
    var serving by rememberSaveable(item) { mutableStateOf(item.portion) }
    var core by rememberSaveable(item) { mutableStateOf(ArrayList(item.labelFields())) }
    fun originals() = item.nutrients.additionalNutrients.entries.associate { it.key.name to labelText(it.value) }
    var extra by rememberSaveable(item) { mutableStateOf<Map<String, String>>(LinkedHashMap(originals()).apply {
        initialExtras.forEach { putIfAbsent(it.name, "") }
    }) }
    var choosing by rememberSaveable { mutableStateOf(startPicker) }
    val extras = extra.mapKeys { Nutrient.valueOf(it.key) }
    val scroll = rememberScrollState()
    LaunchedEffect(choosing, extra.keys) {
        if (!choosing && extra.values.any { it.isBlank() }) {
            withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
        }
    }
    val edited = item.correctedLabel(title, serving, core, extras)?.copy(
        iconKey = icon, brand = brand.trim().ifBlank { null })
    val labels = listOf("Weight" to "g", "Energy" to "kcal", "Protein" to "g", "Carbs" to "g",
        "Fat" to "g", "Fiber" to "g", "Sugar" to "g", "Sodium" to "mg")
    OpenHealthBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().imePadding()
            .padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onDismiss) { Icon(Icons.Outlined.Close, "Cancel", tint = Palette.textPrimary) }
                Text("Edit food", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.width(48.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FoodIconButton(iconFood) { focus.clearFocus(); icons = true }
                    TextField(title, { title = it }, Modifier.weight(1f), label = { Text("Food name") }, singleLine = true)
                }
                TextField(serving, { serving = it }, Modifier.fillMaxWidth(), label = { Text("Serving size") }, singleLine = true)
                TextField(brand, { brand = it.take(100) }, Modifier.fillMaxWidth(),
                    label = { Text("Brand (optional)") }, singleLine = true)
                Text("Per serving", style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                MacroSplit(core[2].labelNumber() ?: 0.0, core[3].labelNumber() ?: 0.0, core[4].labelNumber() ?: 0.0, legend = false)
                repeat(4) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) { col ->
                            val i = row * 2 + col
                            val (label, unit) = labels[i]
                            TextField(core[i], { text -> core = ArrayList(core).apply { set(i, text) } },
                                Modifier.weight(1f), singleLine = true, label = { Text(label) }, suffix = { Text(unit) },
                                placeholder = if (i == 0) ({ Text("Optional") }) else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                isError = if (i == 0) core[i].isNotBlank() && (core[i].labelNumber() ?: 0.0) <= 0 else core[i].labelNumber() == null)
                        }
                    }
                }
                if (extras.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth().softCard().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        extras.forEach { (n, raw) ->
                            key(n) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(n.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                                    TextField(raw, { text -> extra = LinkedHashMap(extra).apply { put(n.name, text) } },
                                        Modifier.fillMaxWidth(.42f), singleLine = true, suffix = { Text(n.unit) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        isError = raw.isNotBlank() && raw.labelNumber() == null)
                                    IconButton({ extra = LinkedHashMap(extra).apply { remove(n.name) } }) {
                                        Icon(Icons.Outlined.RemoveCircleOutline, "Remove ${n.title}", tint = Palette.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
                SecondaryButton("Add additional nutrients", Icons.Outlined.Add, Modifier.fillMaxWidth()) {
                    focus.clearFocus()
                    choosing = true
                }
                TextButton(onClick = {
                    title = item.name
                    serving = item.portion
                    brand = item.brand.orEmpty()
                    icon = item.iconKey
                    core = ArrayList(item.labelFields())
                    extra = LinkedHashMap(originals())
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("Reset to ${item.name}", color = Palette.textSecondary)
                }
            }
            if (extras.values.any { it.isBlank() }) Text("Enter an amount or remove the empty nutrient.",
                color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            PrimaryButton("Apply", enabled = edited != null) { edited?.let(onApply) }
        }
        if (icons) FoodIconPicker(iconFood, { icons = false }, initialCategory = FoodSymbols.find(icon)?.category ?: "All") { next ->
            icon = next
            true
        }
        if (choosing) AdditionalNutrients(
            values = extras.mapValues { it.value.labelNumber() }, extra = extra.keys.toList(),
            cancel = { choosing = false }, ingredient = true,
        ) { names ->
            extra = LinkedHashMap(names.associateWith { extra[it].orEmpty() })
            choosing = false
        }
    }
}
