package dev.watchtracker.ui.food

import dev.watchtracker.R
import dev.watchtracker.data.food.FoodEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FoodIllustrationTest {
    private val food = FoodEntry(name = "Avocado toast", kcal = 196.0)

    @Test fun respectsSavedChoices() {
        assertNull(FoodSymbols.illustration(food.copy(iconKey = "avocado")))
        assertNull(FoodSymbols.illustration(food.copy(photo = "sample.jpg")))
        assertEquals(R.drawable.food_art_avocado_toast, FoodSymbols.illustration(food))
    }

    @Test fun recipeIngredientsUseArtworkUnlessTheUserSuppliedAnIconOrPhoto() {
        val ingredients = mapOf(
            "Tomatoes" to R.drawable.food_art_tomato,
            "Fresh mozzarella" to R.drawable.food_art_mozzarella,
            "Fresh basil" to R.drawable.food_art_basil,
            "Balsamic glaze" to R.drawable.food_art_balsamic_glaze,
            "Salt" to R.drawable.food_art_salt,
            "Black pepper" to R.drawable.food_art_black_pepper,
            "  GROUND BLACK PEPPER " to R.drawable.food_art_black_pepper,
        )
        for ((name, drawable) in ingredients) {
            val entry = food.copy(name = name)
            assertEquals(name, drawable, FoodSymbols.illustration(entry))
            assertNull(name, FoodSymbols.illustration(entry.copy(iconKey = "herbs")))
            assertNull(name, FoodSymbols.illustration(entry.copy(photo = "photo.jpg")))
        }
    }

    @Test fun ingredientArtDoesNotOverrideDishesOrCompoundNames() {
        for (name in listOf("Tomato soup", "Tomatoes and fresh basil", "Mozzarella sticks", "Basil pesto",
            "Salad with balsamic glaze", "Salted caramel", "Garlic salt", "Salt and black pepper",
            "Black pepper beef", "Bell pepper", "Balsamic vinegar")) {
            assertNull(name, FoodSymbols.illustration(food.copy(name = name)))
        }
    }

    @Test fun distinguishesPreparedMealsAndSingleIngredients() {
        fun art(name: String) = FoodSymbols.illustration(food.copy(name = name))
        assertEquals(R.drawable.food_art_avocado, art("Avocado with scrambled egg"))
        assertEquals(R.drawable.food_art_avocado_toast, art("Wholemeal toast with avocado"))
        assertEquals(R.drawable.food_art_cookies, art("Butter cookies"))
        assertEquals(R.drawable.food_art_chicken_curry, art("Chicken Curry"))
        assertEquals(R.drawable.food_art_roast_chicken, art("Fried chicken with corn"))
        assertEquals(R.drawable.food_art_olive_oil, art("Manual fat"))
        assertEquals(R.drawable.food_art_olive_oil, art("Custom fat"))
        assertNull(art("Low fat yogurt"))
        assertNull(art("Chicken soup"))
        assertNull(art("Toast"))
    }
}
