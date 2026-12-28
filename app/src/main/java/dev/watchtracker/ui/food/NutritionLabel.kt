package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

/** A searchable daily label and the same list in a single food's portion editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NutritionLabel(
    subtitle: String, foods: List<FoodEntry>, manual: List<NutrientEntry> = emptyList(),
    onChange: ((Nutrient, Double?) -> Unit)? = null, startSelecting: Boolean = false,
    openMacro: ((Macro?) -> Unit)? = null, openNutrient: ((Nutrient) -> Unit)? = null, onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var edit by rememberSaveable { mutableStateOf<Nutrient?>(null) }
    val totals = remember(foods) { FoodTotals.of(foods) }
    val values = remember(foods, manual) {
        Nutrient.entries.associateWith { n ->
            n.total(foods, manual).takeIf { it > 0 || foods.any { f -> n in f.additionalNutrients } }
        }
    }
    var selecting by rememberSaveable { mutableStateOf(startSelecting && onChange != null) }
    var extra by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val filter = query.trim()
    val nutrients = Nutrient.entries.filter { n ->
        (n.title.contains(filter, true) || n.group.label.contains(filter, true)) &&
            (onChange == null || filter.isNotEmpty() || values[n] != null || n.name in extra)
    }.sortedBy { values[it] == null }
    val macros = if (onChange != null || (foods.isEmpty() && openMacro == null)) emptyList() else listOf(
        "Energy" to "${kcalText(totals.kcal)} kcal", "Protein" to grams(totals.protein),
        "Carbs" to grams(totals.carbs), "Fat" to grams(totals.fat),
    ).filter { it.first.contains(filter, true) }
    OpenHealthBottomSheet(onDismissRequest = onClose, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).navigationBarsPadding().imePadding()
            .padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (onChange == null) "Nutrition facts" else "Portion nutrients",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                GlassTextButton(onClose, prominent = true) { Text("Done") }
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Spacer(Modifier.height(12.dp))
            TextField(query, { query = it }, Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("Search nutrients") })
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(macros) { (title, amount) ->
                    LabelRow(title, amount, openMacro?.let { open ->
                        { open(Macro.entries.firstOrNull { it.label == title }) }
                    })
                }
                if (filter.isEmpty()) item {
                    if (onChange != null) SecondaryButton("Add additional nutrients", Icons.Filled.Add, Modifier.fillMaxWidth()) { selecting = true }
                    else Text("Totals include logged amounts only. Some foods have incomplete labels.",
                        Modifier.padding(vertical = 12.dp), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                items(nutrients, key = { it.name }) { n ->
                    val value = values[n]
                    val text = value?.let { "${amountText(it)} ${n.unit}" }
                        ?: if (onChange == null) "No data" else "Add (${n.unit})"
                    LabelRow(n.title, text, onChange?.let { { edit = n } } ?: openNutrient?.let { open -> { open(n) } })
                }
                if (nutrients.isEmpty() && macros.isEmpty() && filter.isNotBlank()) {
                    item { Text("No matches", color = Palette.textSecondary) }
                }
            }
        }
        if (selecting && onChange != null) {
            AdditionalNutrients(values, extra, cancel = { selecting = false }) { names ->
                extra = ArrayList(names)
                query = ""
                selecting = false
            }
        }
        edit?.let { nutrient ->
            var raw by rememberSaveable(nutrient) { mutableStateOf(values[nutrient]?.let(::amountText).orEmpty()) }
            val amount = customAmount(raw)
            AlertDialog(onDismissRequest = { edit = null }, title = { Text(nutrient.title) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextField(raw, { raw = it.take(12) }, singleLine = true,
                        label = { Text("Amount in this portion") }, suffix = { Text(nutrient.unit) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = raw.isNotEmpty() && amount == null)
                    if (values[nutrient] != null) TextButton({
                        onChange?.invoke(nutrient, null)
                        edit = null
                    }, destructive = true) { Text("Remove amount") }
                }
            }, confirmButton = {
                TextButton(enabled = amount != null, onClick = {
                    if (amount != null && raw != values[nutrient]?.let(::amountText)) onChange?.invoke(nutrient, amount)
                    edit = null
                }) { Text("Apply") }
            }, dismissButton = { TextButton({ edit = null }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun LabelRow(title: String, value: String, click: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .then(if (click == null) Modifier else Modifier.clickable(role = Role.Button, onClick = click)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
        Text(value, color = if (click != null) Palette.accent else Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium)
        if (click != null) Chevron()
    }
}

/** Selection adds empty fields only. A nutrient is stored after the user confirms its quantity. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AdditionalNutrients(
    values: Map<Nutrient, Double?>, extra: List<String>, cancel: () -> Unit,
    ingredient: Boolean = false, done: (Set<String>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(ArrayList(extra)) }
    OpenHealthBottomSheet(onDismissRequest = cancel, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Nutrients", Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
                GlassTextButton({ done(selected.toSet()) }, prominent = true) { Text("Done") }
            }
            TextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search nutrients") })
            val groups = Nutrient.entries.filter {
                (!ingredient || !it.hasDedicatedField) &&
                    (it.title.contains(query.trim(), true) || it.group.label.contains(query.trim(), true))
            }.sortedBy { if (ingredient && it.group == NutrientGroup.MINERALS) 0 else 1 }.groupBy { it.group }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp)) {
                if (groups.isEmpty()) item { Text("No matches", color = Palette.textSecondary) }
                groups.forEach { (group, members) ->
                    item { Text(group.label, Modifier.padding(vertical = 10.dp), color = Palette.textSecondary,
                        style = MaterialTheme.typography.titleSmall) }
                    items(members, key = { it.name }) { n ->
                        val recorded = values[n] != null
                        val checked = recorded || n.name in selected
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .toggleable(checked, enabled = !recorded, role = Role.Checkbox) { enabled ->
                                selected = ArrayList(if (enabled) selected + n.name else selected - n.name)
                            }, verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title, Modifier.weight(1f), color = Palette.textPrimary)
                            if (recorded) Text("${amountText(values.getValue(n)!!)} ${n.unit}",
                                color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.size(26.dp).background(if (checked) Palette.textPrimary else Palette.surface,
                                RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                                Icon(if (checked) Icons.Filled.Check else Icons.Filled.Add, null, Modifier.size(17.dp),
                                    tint = if (checked) Palette.background else Palette.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
