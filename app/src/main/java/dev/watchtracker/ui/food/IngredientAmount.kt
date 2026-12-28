package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.amountText
import dev.watchtracker.data.food.scaledBy
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlin.math.roundToInt

internal enum class IngredientUnit(val label: String, val weight: Double?, val step: Double) {
    PORTION("Portions", null, .25), GRAM("g", 1.0, 5.0), HUNDRED_GRAMS("100 g", 100.0, .25), OUNCE("oz", 28.349523125, .25), POUND("lb", 453.59237, .125),
}

/** The multiplier always refers to the original label. Unit switches never re-round the nutrients. */
internal fun Ingredient.multiple(amount: Double, unit: IngredientUnit): Double? {
    if (amount !in .000001..1_000_000.0) return null
    val multiplier = if (unit.weight == null) amount else amount * unit.weight / (grams ?: return null)
    if (grams != null && grams * multiplier !in .000001..1_000_000.0) return null
    return multiplier.takeIf { it.isFinite() && it > 0 && it <= 1_000_000.0 }
}

internal fun Ingredient.resized(multiplier: Double): Ingredient {
    require(multiplier.isFinite() && multiplier in 0.0..1_000_000.0 && multiplier > 0)
    if (multiplier == quarters / 4.0) return this
    // Preserve simple quarter servings in existing recipes, including unknown weights.
    if (multiplier * 4 % 1.0 == 0.0 && grams == null) return copy(quarters = (multiplier * 4).roundToInt())
    val g = grams?.times(multiplier)
    val updated = with(nutrients) {
        FoodTotals(kcal * multiplier, protein * multiplier, carbs * multiplier, fat * multiplier,
            fiber * multiplier, sugar * multiplier, sodiumMg * multiplier, additionalNutrients.scaledBy(multiplier))
    }
    return copy(
        portion = if (g != null) "${amountText(g)} g" else "${amountText(multiplier)} × ${portion.ifBlank { "1 portion" }}",
        nutrients = updated, grams = g, quarters = 4,
    )
}

/** Step in the selected unit without using the rounded label as the next input. */
internal fun Ingredient.stepped(ratio: Double, unit: IngredientUnit, direction: Int): Double? {
    val current = unit.weight?.let { ratio * (grams ?: return null) / it } ?: ratio
    return multiple(current + direction * unit.step, unit)
}

private fun Ingredient.displayAmount(multiplier: Double, unit: IngredientUnit): String {
    val value = unit.weight?.let { multiplier * requireNotNull(grams) / it } ?: multiplier
    return java.math.BigDecimal.valueOf(value).setScale(6, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IngredientAmountSheet(
    item: Ingredient, dismiss: () -> Unit, remove: () -> Unit,
    initialKeypad: KeypadAmount? = null, save: (Ingredient) -> Unit,
) {
    var base by remember(item) { mutableStateOf(item) }
    var unit by remember(base) { mutableStateOf(IngredientUnit.PORTION) }
    var ratio by remember(base) { mutableStateOf<Double?>(base.quarters / 4.0) }
    var input by remember(base) { mutableStateOf(base.displayAmount(base.quarters / 4.0, unit)) }
    var edit by remember { mutableStateOf(false) }
    var keypadOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialKeypad != null) }
    var fromPreview by remember { mutableStateOf(initialKeypad != null) }
    var previewRatio by remember(base) { mutableStateOf<Double?>(null) }
    val updated = ratio?.let { base.resized(it) }
    val current = previewRatio?.let { base.resized(it) } ?: updated ?: base
    val currentFood = remember(current) { current.scaled() }
    val decrease = ratio?.let { base.stepped(it, unit, -1) }
    val increase = ratio?.let { base.stepped(it, unit, 1) }
    fun change(next: Double?) {
        if (next == null) return
        input = base.displayAmount(next, unit)
        ratio = next
    }
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        val focus = LocalFocusManager.current
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(dismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Cancel changes", tint = Palette.textPrimary)
                }
                Text("Edit ingredient", Modifier.padding(horizontal = 52.dp), style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center, color = Palette.textPrimary)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FoodThumb(currentFood, null)
                Text(base.name, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                base.brand?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary) }
                RecipeNutrition(FoodTotals.of(listOf(currentFood)), 1, null, heading = "Nutrition facts", inline = true)
                HorizontalDivider(color = Palette.track)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Amount", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    if (base.portion.isNotBlank()) Text("Per portion · ${base.portion}", Modifier.weight(2f), textAlign = TextAlign.End,
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(onClick = { keypadOpen = true }, modifier = Modifier.weight(1f).pressSquish(),
                        color = Palette.surface, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val quantity = when (unit) {
                                IngredientUnit.PORTION -> if (input == "1") base.portion.ifBlank { "1 portion" } else "$input portions"
                                IngredientUnit.HUNDRED_GRAMS -> "$input × 100 g"
                                else -> "$input ${unit.label}"
                            }
                            Text(quantity, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            dev.watchtracker.ui.components.Chevron()
                        }
                    }
                    GlassIconButton({ change(decrease) }, enabled = decrease != null) {
                        Icon(Icons.Outlined.Remove, "Decrease amount")
                    }
                    GlassIconButton({ change(increase) }, enabled = increase != null) {
                        Icon(Icons.Outlined.Add, "Increase amount")
                    }
                }
                if (base.grams != null) Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IngredientUnit.entries.forEach { next ->
                        FilterChip(next == unit, {
                            ratio?.let { input = base.displayAmount(it, next) }
                            unit = next
                        }, label = { Text(next.label) }, enabled = updated != null)
                    }
                }
                if (updated == null) Text("Enter a valid amount greater than zero.", color = Palette.critical,
                    style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(remove, Modifier.weight(1f).heightIn(min = 48.dp), destructive = true) {
                        Text("Remove")
                    }
                    SecondaryButton("Edit", Icons.Outlined.Edit, Modifier.weight(1f)) {
                        focus.clearFocus()
                        edit = true
                    }
                }
            }
            PrimaryButton("Save amount", Modifier.padding(vertical = 12.dp), enabled = updated != null) {
                updated?.let(save)
            }
        }
        if (keypadOpen) {
            val start = initialKeypad.takeIf { fromPreview } ?: KeypadAmount(input, unit)
            IngredientKeypad(base, start, if (fromPreview) null else ratio,
                cancel = { keypadOpen = false; fromPreview = false; previewRatio = null },
                preview = { previewRatio = it }) { next, multiple ->
                previewRatio = null
                input = base.displayAmount(multiple, next)
                ratio = multiple
                unit = next
                keypadOpen = false
                fromPreview = false
            }
        }
        if (edit) IngredientCorrection(current, onDismiss = { edit = false }) {
            base = it
            edit = false
        }
    }
}
