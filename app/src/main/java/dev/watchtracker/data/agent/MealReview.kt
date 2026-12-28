package dev.watchtracker.data.agent

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodSource
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.Portion
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

// Keep the estimate in the existing local tool receipt. It leaves with the chat and is never
// inferred from reply text, sent back in the transcript, or written to the food log on creation.
private const val MEAL_REVIEW = "atom:meal-review:v1:"

internal fun isMealReview(action: String) = action.startsWith("atom:meal-review:")

/** Only an explicit boolean false requests the existing immediate log operation. */
internal fun reviewFoodFirst(arguments: JSONObject) = arguments.opt("review_first") != false

internal fun mealReviewAction(entries: List<FoodEntry>): String {
    require(entries.isNotEmpty())
    return MEAL_REVIEW + JSONArray(entries.map { FoodStore.encode(it) })
}

internal fun mealReviewEntries(action: String): List<FoodEntry>? {
    if (!action.startsWith(MEAL_REVIEW)) return null
    return runCatching {
        val array = JSONArray(action.removePrefix(MEAL_REVIEW))
        require(array.length() > 0)
        val entries = List(array.length()) { i ->
            val item = array.getJSONObject(i)
            val entry = FoodStore.decode(item)
            require(entry.id.isNotBlank() && entry.name.isNotBlank() && item.opt("time") is Number &&
                item.getString("meal") == entry.meal.name && item.getString("source") == FoodSource.TEXT.name &&
                entry.photo == null && entry.barcode == null)
            require(listOf("kcal", "protein", "carbs", "fat", "fiber", "sugar", "sodium").all {
                val amount = item.getDouble(it)
                amount.isFinite() && amount >= 0
            })
            entry
        }
        require(entries.distinctBy { it.id }.size == entries.size)
        require(entries.all { it.meal == entries.first().meal && it.time == entries.first().time })
        entries
    }.getOrNull()
}

/** The editor can change amounts or exclude items. Identity, nutrients, meal and date come from the receipt. */
internal fun reviewedMeal(entries: List<FoodEntry>, choices: List<Portion?>): List<FoodEntry> {
    require(entries.size == choices.size)
    return entries.mapIndexedNotNull { i, item ->
        val edit = choices[i] ?: return@mapIndexedNotNull null
        require(edit.base.id == item.id && edit.factor.isFinite() && edit.factor > 0)
        val original = Portion.of(item)
        if (edit == original) item else original.copy(
            factor = edit.factor, byWeight = edit.byWeight, explicitQuantity = edit.explicitQuantity,
        ).entry(item.meal)
    }
}

internal fun loggedMealReceipt(entries: List<FoodEntry>): String {
    val names = entries.joinToString(", ") { it.name }
    return "Logged $names to ${entries.first().meal.label}, ${entries.sumOf { it.kcal }.roundToInt()} kcal"
}
