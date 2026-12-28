package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.LoggedIngredient
import dev.watchtracker.data.food.putNutrients
import dev.watchtracker.data.food.readNutrients
import dev.watchtracker.data.food.scaledBy
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** A saved ingredient keeps only its nutritional snapshot, not meal times, photos or log identifiers. */
internal data class Ingredient(val name: String, val portion: String, val nutrients: FoodTotals, val quarters: Int = 4, val grams: Double? = null,
    val iconKey: String? = null, val brand: String? = null,
) {
    init {
        require(name.isNotBlank() && quarters > 0 && (grams == null || (grams.isFinite() && grams > 0)))
        with(nutrients) {
            require(listOf(kcal, protein, carbs, fat, fiber, sugar, sodiumMg).all { it.isFinite() && it >= 0 })
        }
    }

    fun scaled() = with(nutrients) {
        val multiplier = quarters / 4.0
        FoodEntry(name = this@Ingredient.name, iconKey = iconKey, kcal = kcal * multiplier, protein = protein * multiplier,
            carbs = carbs * multiplier, fat = fat * multiplier, fiber = fiber * multiplier, sugar = sugar * multiplier,
            sodiumMg = sodiumMg * multiplier, additionalNutrients = additionalNutrients.scaledBy(multiplier))
    }
}

internal data class Recipe(val name: String, val servings: Int, val ingredients: List<Ingredient>, val id: String = UUID.randomUUID().toString()) {
    init {
        require(name.isNotBlank() && servings > 0 && ingredients.isNotEmpty())
    }

    fun serving(): FoodEntry = with(FoodTotals.of(ingredients.map { it.scaled() })) {
        FoodEntry(name = this@Recipe.name, portion = "1 serving", kcal = kcal / servings, protein = protein / servings,
            carbs = carbs / servings, fat = fat / servings, fiber = fiber / servings, sugar = sugar / servings,
            sodiumMg = sodiumMg / servings, additionalNutrients = additionalNutrients.scaledBy(1.0 / servings),
            ingredients = ingredients.map { LoggedIngredient(it.name, it.portion, it.quarters / (4.0 * servings)) })
    }

    fun serialize(): String {
        val parts = JSONArray()
        for (item in ingredients) with(item.nutrients) {
            parts.put(JSONObject().put("name", item.name).put("portion", item.portion).put("quarters", item.quarters).put("grams", item.grams)
                .put("iconKey", item.iconKey).put("brand", item.brand)
                .put("kcal", kcal).put("protein", protein).put("carbs", carbs).put("fat", fat)
                .put("fiber", fiber).put("sugar", sugar).put("sodium", sodiumMg).putNutrients(additionalNutrients))
        }
        return JSONObject().put("name", name).put("servings", servings).put("id", id).put("parts", parts).toString()
    }

    companion object {
        fun parse(raw: String): Recipe {
            val obj = JSONObject(raw)
            val parts = obj.getJSONArray("parts")
            return Recipe(obj.getString("name"), obj.getInt("servings"), List(parts.length()) { i ->
                with(parts.getJSONObject(i)) {
                    Ingredient(getString("name"), getString("portion"),
                        FoodTotals(getDouble("kcal"), getDouble("protein"), getDouble("carbs"), getDouble("fat"),
                            getDouble("fiber"), getDouble("sugar"), getDouble("sodium"), readNutrients()), getInt("quarters"), optDouble("grams").takeIf { it > 0 },
                        (opt("iconKey") as? String)?.takeIf { it.isNotBlank() },
                        (opt("brand") as? String)?.takeIf { it.isNotBlank() })
                }
            }, obj.getString("id"))
        }
    }
}
