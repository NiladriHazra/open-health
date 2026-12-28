package dev.watchtracker.ui.food

import dev.watchtracker.data.food.parseRecipeEstimate
import org.junit.Assert.*
import org.junit.Test

class RecipeImportTest {
    private val raw = """
        {"title":"Caprese","servings":2,"ingredients":[
          {"name":"Tomatoes","amount":"2 large","grams":300,"kcal":54,"protein_g":3,"carbs_g":12,
            "fat_g":0,"fiber_g":4,"sugar_g":8,"sodium_mg":15},
          {"name":"Olive oil","amount":"2 tsp","grams":9,"kcal":80,"protein_g":0,"carbs_g":0,
            "fat_g":9,"fiber_g":0,"sugar_g":0,"sodium_mg":0}
        ]}
    """.trimIndent()

    @Test fun roundTripPreservesBatchWeightsAndDividesEstimatesExactlyOnce() {
        val draft = parseRecipeEstimate("```json\n$raw\n```").draft()
        assertEquals("Caprese", draft.name)
        assertEquals(2, draft.ingredients.size)
        assertEquals(300.0, draft.ingredients.first().grams!!, 0.0)
        assertEquals(67.0, draft.serving().kcal, 0.0)
        assertEquals(7.5, draft.serving().sodiumMg, 0.0)
        val corrected = draft.copy(servings = 4, ingredients = draft.ingredients.map { it.copy(quarters = 8) })
        assertEquals(67.0, corrected.serving().kcal, 0.0)
        assertEquals(corrected, Recipe.parse(corrected.serialize()))
    }

    @Test fun rejectBrokenInputRatherThanSavingPartialEstimates() {
        for (bad in listOf(
            raw.replace("Caprese", "  "),
            raw.replace("\"servings\":2", "\"servings\":1.5"),
            raw.replace("\"servings\":2", "\"servings\":0"),
            raw.replace("\"grams\":9", "\"grams\":-1"),
            raw.replace("\"fat_g\":9", "\"fat_g\":null"),
            raw.replace("\"fat_g\":9", "\"fat_g\":9999999999"),
            raw.replace("\"amount\":\"2 tsp\"", "\"amount\":\"\""),
            """{"title":"Empty","servings":1,"ingredients":[]}""",
        )) {
            assertTrue(runCatching { parseRecipeEstimate(bad) }.isFailure)
        }
    }

    @Test fun everyImportHasANewIdAndOlderRecipesWithoutGramFieldsRemainReadable() {
        val draft = parseRecipeEstimate(raw).draft()
        assertNotEquals(draft.id, parseRecipeEstimate(raw).draft().id)
        val legacy = draft.copy(ingredients = draft.ingredients.map { it.copy(grams = null) })
        assertFalse(legacy.serialize().contains("\"grams\""))
        assertEquals(legacy, Recipe.parse(legacy.serialize()))
    }
}
