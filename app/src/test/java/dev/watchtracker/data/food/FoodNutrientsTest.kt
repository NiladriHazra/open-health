package dev.watchtracker.data.food

import dev.watchtracker.ui.food.Ingredient
import dev.watchtracker.ui.food.Recipe
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FoodNutrientsTest {
    private val bowl = FoodEntry(name = "Oats", portion = "1 bowl", kcal = 200.0, fiber = 4.0)

    @Test fun labelUsesPer100gMassAndScalesToServingWithoutGuessingUnknowns() {
        val product = OpenFoodFacts.parse("123", JSONObject("""{
            "serving_quantity": 50,
            "nutriments": {"energy-kcal_100g": 360, "iron_100g": 0.006, "vitamin-b12_100g": 0.000004,
              "saturated-fat_100g": 10, "alcohol_100g": 7, "water_100g": 40,
              "calcium_100g": -1, "sodium_100g": 0.1, "iron_unit": "mg", "iron_value": 6}
        }"""))!!
        val food = Portion.of(product, Meal.BREAKFAST).entry(Meal.BREAKFAST)
        assertEquals(3, food.additionalNutrients.size)
        assertEquals(3.0, Nutrient.IRON.fromFood(food), 1e-9)
        assertEquals(2.0, Nutrient.VITAMIN_B12.fromFood(food), 1e-9)
        assertEquals(5.0, Nutrient.SATURATED.fromFood(food), 1e-9)
        assertEquals(50.0, Nutrient.SODIUM.fromFood(food), 1e-9)
    }

    @Test fun individualEditsFollowCurrentPortionAndDoNotOverwriteTheOtherFields() {
        val p = Portion.of(bowl).stepped(true).withNutrient(Nutrient.IRON, 3.0).withNutrient(Nutrient.FIBER, 9.0)
        val one = p.stepped(false).entry(Meal.LUNCH)
        assertEquals(2.0, Nutrient.IRON.fromFood(one), 1e-9)
        assertEquals(6.0, one.fiber, 1e-9)
        assertEquals(200.0, one.kcal, 1e-9)
        assertEquals(4.0, Nutrient.IRON.total(listOf(one), listOf(NutrientEntry(Nutrient.IRON, 2.0))), 1e-9)
        assertTrue(p.withNutrient(Nutrient.IRON, null).base.additionalNutrients.isEmpty())
        assertTrue(runCatching { p.withNutrient(Nutrient.IRON, Double.NaN) }.isFailure)
    }

    @Test fun foodLogRetainsAddedNutrientsAndReadsLegacyEntriesAndUnknownKeys() {
        val raw = FoodStore.encode(bowl)
        assertTrue(FoodStore.decode(raw).additionalNutrients.isEmpty())
        raw.put("nutrients", JSONObject("""{"IRON":2,"SUGAR":90,"FUTURE":3,"FIBER":20,"IODINE":-2}"""))
        val food = FoodStore.decode(raw)
        assertEquals(mapOf(Nutrient.IRON to 2.0), food.additionalNutrients)
        assertEquals(4.0, food.fiber, 1e-9)
        assertEquals(food, FoodStore.decode(FoodStore.encode(food)))
    }

    @Test fun recipesPreserveAndCombineLabelsAcrossIngredientAndServingChanges() {
        val enriched = bowl.copy(additionalNutrients = mapOf(Nutrient.MAGNESIUM to 60.0))
        val part = Ingredient("Oats", "1 bowl", FoodTotals.of(listOf(enriched)), quarters = 6)
        val recipe = Recipe("Porridge", 3, listOf(part, part.copy(quarters = 2)))
        val read = Recipe.parse(recipe.serialize())
        assertEquals(recipe, read)
        assertEquals(40.0, Nutrient.MAGNESIUM.fromFood(read.serving()), 1e-9)
    }
}
