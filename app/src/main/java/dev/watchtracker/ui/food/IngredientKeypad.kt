package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.amountText
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette

internal data class KeypadAmount(val raw: String, val unit: IngredientUnit)

internal fun KeypadAmount.multiplier(base: Ingredient): Double? {
    val parts = raw.replace(',', '.').split('/')
    if (parts.size > 2 || parts.any { !it.matches(Regex("[0-9]+([.][0-9]+)?")) }) return null
    val numerator = parts[0].toDoubleOrNull() ?: return null
    val denominator = if (parts.size == 1) 1.0 else parts[1].toDoubleOrNull() ?: return null
    if (denominator <= 0.0 || !denominator.isFinite()) return null
    return base.multiple(numerator / denominator, unit)
}

internal fun nextAmountKey(current: String, key: String, replace: Boolean): String {
    if (key == "delete") return current.dropLast(1)
    val start = if (replace && key != "/") "" else current
    val part = start.substringAfter('/')
    return when {
        start.length >= 14 -> current
        key == "." && '.' !in part -> start + if (part.isEmpty()) "0." else "."
        key == "/" && key !in start && start.lastOrNull()?.isDigit() == true -> "$start/"
        key.length == 1 && key.first() in '0'..'9' -> start + key
        else -> current
    }
}

/** Choosing a unit here changes the meaning of the typed amount. The outer chips convert the same quantity. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IngredientKeypad(
    base: Ingredient, initial: KeypadAmount, originalRatio: Double?,
    cancel: () -> Unit, portionName: String = "Portions", preview: ((Double?) -> Unit)? = null,
    confirm: (IngredientUnit, Double) -> Unit,
) {
    var raw by rememberSaveable { mutableStateOf(initial.raw) }
    var unit by rememberSaveable { mutableStateOf(initial.unit) }
    var replace by rememberSaveable { mutableStateOf(true) }
    val ratio = if (replace && unit == initial.unit && originalRatio != null) originalRatio
        else KeypadAmount(raw, unit).multiplier(base)
    LaunchedEffect(ratio) { preview?.invoke(ratio) }
    fun press(key: String) {
        raw = nextAmountKey(raw, key, replace)
        replace = false
    }
    OpenHealthBottomSheet(onDismissRequest = cancel, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton(cancel) { Text("Cancel") }
                Text(if (base.grams == null) portionName else "Amount", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Palette.textPrimary)
                Spacer(Modifier.width(74.dp))
            }
            Row(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(16.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(raw.ifEmpty { "—" }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    color = if (ratio == null && raw.isNotEmpty()) Palette.critical else Palette.textPrimary)
                val hint = if (ratio == null) "Enter a valid amount" else {
                    val mass = base.grams?.let { "${amountText(it * ratio)} g · " }.orEmpty()
                    "${mass}${kcalText(base.nutrients.kcal * ratio)} kcal"
                }
                Text(hint, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            }
            if (base.grams != null) Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IngredientUnit.entries.forEach { option ->
                    FilterChip(
                        selected = unit == option, onClick = { unit = option },
                        label = { Text(if (option == IngredientUnit.PORTION) portionName else option.label) })
                }
            }
            val shape = RoundedCornerShape(14.dp)
            @Composable fun number(key: String, modifier: Modifier) {
                Surface(onClick = { press(key) }, shape = shape, color = Palette.surface, modifier = modifier.heightIn(min = 52.dp).pressSquish()) {
                    Box(contentAlignment = Alignment.Center) {
                        if (key == "delete") Icon(Icons.AutoMirrored.Outlined.Backspace, "Delete digit", tint = Palette.textPrimary)
                        else Text(key, Modifier.semantics {
                            if (key == "/") contentDescription = "Fraction"
                            if (key == ".") contentDescription = "Decimal point"
                        }, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(IntrinsicSize.Max)) {
                Column(Modifier.weight(3f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("123", "456", "789", ".0/").forEach { keys ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            keys.forEach { number(it.toString(), Modifier.weight(1f)) }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    number("delete", Modifier.fillMaxWidth().weight(1f))
                    Surface(onClick = { ratio?.let { confirm(unit, it) } }, shape = shape, enabled = ratio != null,
                        modifier = Modifier.fillMaxWidth().weight(1f).pressSquish(),
                        color = if (ratio == null) Palette.surfaceHigh else Palette.textPrimary) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Done", style = MaterialTheme.typography.titleMedium,
                                color = if (ratio == null) Palette.textSecondary else Palette.background)
                        }
                    }
                }
            }
        }
    }
}
