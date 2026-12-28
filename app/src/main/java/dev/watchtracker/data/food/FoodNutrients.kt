package dev.watchtracker.data.food

import org.json.JSONObject

internal fun JSONObject.putNutrients(amounts: Map<Nutrient, Double>): JSONObject = apply {
    if (amounts.isNotEmpty()) put("nutrients", JSONObject().apply {
        amounts.forEach { (key, amount) ->
            if (!key.hasDedicatedField && amount.isFinite() && amount >= 0) put(key.name, amount)
        }
    })
}

internal fun JSONObject.readNutrients(): Map<Nutrient, Double> {
    val data = optJSONObject("nutrients") ?: return emptyMap()
    return buildMap {
        for (n in Nutrient.entries) {
            if (n.hasDedicatedField) continue
            val value = data.optDouble(n.name, Double.NaN)
            if (value.isFinite() && value >= 0) put(n, value)
        }
    }
}

internal fun Map<Nutrient, Double>.scaledBy(factor: Double): Map<Nutrient, Double> =
    if (isEmpty() || factor == 1.0) this else mapValues { it.value * factor }

internal fun sumAdditionalNutrients(entries: List<FoodEntry>): Map<Nutrient, Double> = buildMap {
    for (entry in entries) for ((key, amount) in entry.additionalNutrients) {
        put(key, (get(key) ?: 0.0) + amount)
    }
}

// Open Food Facts v2 nutrient amounts use grams per 100 g. Never interpret alcohol
// percentage as a drink count or infer a volume of water from product weight.
private val labelKeys = mapOf(
    Nutrient.ADDED_SUGARS to "added-sugars", Nutrient.CHOLESTEROL to "cholesterol",
    Nutrient.SATURATED to "saturated-fat", Nutrient.TRANS to "trans-fat",
    Nutrient.MONO to "monounsaturated-fat", Nutrient.POLY to "polyunsaturated-fat",
    Nutrient.OMEGA3 to "omega-3-fat", Nutrient.OMEGA6 to "omega-6-fat",
    Nutrient.CALCIUM to "calcium", Nutrient.CHLORIDE to "chloride",
    Nutrient.CHROMIUM to "chromium", Nutrient.COPPER to "copper",
    Nutrient.IODINE to "iodine", Nutrient.IRON to "iron", Nutrient.MAGNESIUM to "magnesium",
    Nutrient.MANGANESE to "manganese", Nutrient.MOLYBDENUM to "molybdenum",
    Nutrient.PHOSPHORUS to "phosphorus", Nutrient.POTASSIUM to "potassium",
    Nutrient.SELENIUM to "selenium", Nutrient.ZINC to "zinc",
    Nutrient.BIOTIN to "biotin", Nutrient.FOLATE to "folates", Nutrient.NIACIN to "vitamin-pp",
    Nutrient.PANTOTHENIC to "pantothenic-acid", Nutrient.RIBOFLAVIN to "vitamin-b2",
    Nutrient.THIAMIN to "vitamin-b1", Nutrient.VITAMIN_A to "vitamin-a",
    Nutrient.VITAMIN_B6 to "vitamin-b6", Nutrient.VITAMIN_B12 to "vitamin-b12",
    Nutrient.VITAMIN_C to "vitamin-c", Nutrient.VITAMIN_D to "vitamin-d",
    Nutrient.VITAMIN_E to "vitamin-e", Nutrient.VITAMIN_K to "vitamin-k",
    Nutrient.CAFFEINE to "caffeine", Nutrient.CHOLINE to "choline",
)

internal fun labelNutrients(data: JSONObject): Map<Nutrient, Double> = buildMap {
    for ((n, field) in labelKeys) {
        val grams = data.optDouble("${field}_100g", Double.NaN)
        if (grams !in 0.0..100.0) continue
        put(n, grams * when (n.unit) {
            "mg" -> 1_000.0
            "µg" -> 1_000_000.0
            else -> 1.0
        })
    }
}

/** Food edits specify an amount for the selected portion, while the stepper stores base values. */
internal fun Portion.withNutrient(n: Nutrient, value: Double?): Portion {
    require(value == null || value in 0.0..1_000_000.0)
    val amount = (value ?: 0.0) / factor
    return copy(base = when (n) {
        Nutrient.FIBER -> base.copy(fiber = amount)
        Nutrient.SODIUM -> base.copy(sodiumMg = amount)
        Nutrient.SUGAR -> base.copy(sugar = amount)
        else -> base.copy(additionalNutrients =
            if (value == null) base.additionalNutrients - n else base.additionalNutrients + (n to amount))
    })
}
