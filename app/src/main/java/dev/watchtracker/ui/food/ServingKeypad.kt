package dev.watchtracker.ui.food

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Portion
import java.math.BigDecimal

/** The keypad counts one serving, even when the original log entry contains several. */
internal val Portion.servingCount: Double get() = if (canCount) requireNotNull(servings) else 1.0

internal fun Portion.singleServing(): Ingredient {
    val single = copy(factor = 1.0 / servingCount)
    return Ingredient(base.name.ifBlank { "Food" }, single.portionLabel, FoodTotals.of(listOf(single.entry(Meal.SNACK))),
        grams = grams?.takeIf { canWeigh }?.div(servingCount))
}

internal fun Portion.resizedServing(unit: IngredientUnit, multiple: Double): Portion? {
    if (unit.weight != null && !canWeigh) return null
    if (!multiple.isFinite() || multiple <= 0.0) return null
    val next = multiple / servingCount
    if (!next.isFinite() || next <= 0.0) return null
    return copy(factor = next, byWeight = unit.weight != null, explicitQuantity = true)
}

@Composable
internal fun ServingKeypad(
    portion: Portion, close: () -> Unit, initialAmount: String? = null, apply: (Portion) -> Unit,
) {
    val single = remember(portion) { portion.singleServing() }
    val unit = if (portion.byWeight && portion.canWeigh) IngredientUnit.GRAM else IngredientUnit.PORTION
    val initial = initialAmount ?: BigDecimal.valueOf(portion.amount).stripTrailingZeros().toPlainString()
    IngredientKeypad(single, KeypadAmount(initial, unit),
        if (initialAmount == null) portion.factor * portion.servingCount else null, close,
        portionName = portion.unitPlural ?: portion.unit?.let { Portion.plural(it) } ?: "Portions") { choice, ratio ->
        portion.resizedServing(choice, ratio)?.let(apply)
    }
}
