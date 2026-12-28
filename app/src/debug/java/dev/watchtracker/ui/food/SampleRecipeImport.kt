package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodTotals

/** Entirely offline fixture. Input and servings match the seven editable rows. */
internal fun sampleImport(step: String? = null): RecipePreview {
    val parts = listOf(
        Ingredient("Tomatoes", "2 large", FoodTotals(54.0, 3.0, 12.0, 0.0, 4.0, 8.0, 15.0), grams = 300.0),
        Ingredient("Fresh mozzarella", "1 ball", FoodTotals(350.0, 28.0, 3.0, 25.0, 0.0, 0.0, 520.0), grams = 125.0),
        Ingredient("Fresh basil", "8 leaves", FoodTotals(1.0, 0.1, 0.1, 0.0, 0.1, 0.0, 0.0), grams = 4.0),
        Ingredient("Olive oil", "2 tsp", FoodTotals(80.0, 0.0, 0.0, 9.0, 0.0, 0.0, 0.0), grams = 9.0),
        Ingredient("Balsamic glaze", "1 tbsp", FoodTotals(30.0, 0.0, 7.0, 0.0, 0.0, 6.0, 10.0), grams = 15.0),
        Ingredient("Salt", "1 dash", FoodTotals(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 140.0), grams = 0.35),
        Ingredient("Black pepper", "1 pinch", FoodTotals(0.5, 0.0, 0.1, 0.0, 0.1, 0.0, 0.0), grams = 0.2),
    )
    val example = Recipe("Caprese salad", 2, parts)
    return RecipePreview(step, example,
        "Caprese salad · serves 2\n\n" + parts.joinToString("\n") { "${it.name} · ${it.portion}" })
}
