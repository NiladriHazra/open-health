package dev.watchtracker.data.food

import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Base64
import java.util.UUID

internal data class CopyOptions(
    val enabled: Boolean = false,
    val macros: Boolean = true,
    val micros: Boolean = false,
)

internal fun copyKey(value: String): String = Base64.getUrlEncoder().withoutPadding()
    .encodeToString(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

/** Do not expose the food log's own ID. Several items can share a meal and timestamp. */
internal fun foodCopyId(id: String): String? {
    if (id.length != 36 || runCatching { UUID.fromString(id).toString() }.getOrNull() != id) return null
    return "food." + copyKey("entry:$id")
}

internal data class CopyAmount(val label: String, val value: Double, val unit: String)

/** One projection feeds both the review and Health Connect. Never serialize the FoodEntry. */
internal data class NutritionCopy(
    val clientId: String,
    val time: Instant,
    val meal: Meal,
    val kcal: Double?,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val mineralsAndVitamins: Map<Nutrient, Double>,
) {
    val amounts: List<CopyAmount> = buildList {
        kcal?.let { add(CopyAmount("Calories", it, "kcal")) }
        protein?.let { add(CopyAmount("Protein", it, "g")) }
        carbs?.let { add(CopyAmount("Carbohydrates", it, "g")) }
        fat?.let { add(CopyAmount("Fat", it, "g")) }
        mineralsAndVitamins.forEach { (key, value) -> add(CopyAmount(key.title, value, key.unit)) }
    }

    private fun mass(n: Nutrient): Mass? = mineralsAndVitamins[n]?.let {
        when (n.unit) {
            "mg" -> Mass.milligrams(it)
            "µg" -> Mass.micrograms(it)
            else -> null
        }
    }

    fun record(version: Long, zone: ZoneId): NutritionRecord {
        require(version > 0 && amounts.isNotEmpty())
        // A logged meal has a timestamp, not a measured duration. Use the shortest nonempty interval.
        val end = time.plusMillis(1)
        return NutritionRecord(
            startTime = time, startZoneOffset = zone.rules.getOffset(time),
            endTime = end, endZoneOffset = zone.rules.getOffset(end),
            metadata = Metadata.manualEntry(clientRecordId = clientId, clientRecordVersion = version),
            mealType = when (meal) {
                Meal.BREAKFAST -> MealType.MEAL_TYPE_BREAKFAST
                Meal.LUNCH -> MealType.MEAL_TYPE_LUNCH
                Meal.DINNER -> MealType.MEAL_TYPE_DINNER
                Meal.SNACK -> MealType.MEAL_TYPE_SNACK
            },
            energy = kcal?.let { Energy.kilocalories(it) },
            protein = protein?.let { Mass.grams(it) },
            totalCarbohydrate = carbs?.let { Mass.grams(it) },
            totalFat = fat?.let { Mass.grams(it) },
            sodium = mass(Nutrient.SODIUM),
            calcium = mass(Nutrient.CALCIUM), chloride = mass(Nutrient.CHLORIDE),
            chromium = mass(Nutrient.CHROMIUM), copper = mass(Nutrient.COPPER),
            iodine = mass(Nutrient.IODINE), iron = mass(Nutrient.IRON),
            magnesium = mass(Nutrient.MAGNESIUM), manganese = mass(Nutrient.MANGANESE),
            molybdenum = mass(Nutrient.MOLYBDENUM), phosphorus = mass(Nutrient.PHOSPHORUS),
            potassium = mass(Nutrient.POTASSIUM), selenium = mass(Nutrient.SELENIUM), zinc = mass(Nutrient.ZINC),
            biotin = mass(Nutrient.BIOTIN), folate = mass(Nutrient.FOLATE), niacin = mass(Nutrient.NIACIN),
            pantothenicAcid = mass(Nutrient.PANTOTHENIC), riboflavin = mass(Nutrient.RIBOFLAVIN),
            thiamin = mass(Nutrient.THIAMIN), vitaminA = mass(Nutrient.VITAMIN_A),
            vitaminB6 = mass(Nutrient.VITAMIN_B6), vitaminB12 = mass(Nutrient.VITAMIN_B12),
            vitaminC = mass(Nutrient.VITAMIN_C), vitaminD = mass(Nutrient.VITAMIN_D),
            vitaminE = mass(Nutrient.VITAMIN_E), vitaminK = mass(Nutrient.VITAMIN_K),
        )
    }
}

internal fun FoodEntry.nutritionCopy(options: CopyOptions): NutritionCopy? {
    if (!options.enabled) return null
    val clientId = foodCopyId(id) ?: return null
    // A missing quantity in the food log is represented by zero. Do not claim it was measured.
    fun amount(value: Double, maximum: Double = 100_000.0): Double? =
        value.takeIf { it > 0 && it <= maximum }?.let { amountText(it).toDouble() }?.takeIf { it > 0 }
    val micros = buildMap<Nutrient, Double> {
        if (options.micros) for (key in Nutrient.entries) {
            if (key != Nutrient.SODIUM && key.group != NutrientGroup.MINERALS && key.group != NutrientGroup.VITAMINS) continue
            // Health Connect caps each mineral or vitamin at 100 g.
            val max = when (key.unit) {
                "mg" -> 100_000.0
                "µg" -> 100_000_000.0
                else -> continue
            }
            amount(key.fromFood(this@nutritionCopy), max)?.let { put(key, it) }
        }
    }
    fun macro(value: Double) = if (options.macros) amount(value) else null
    return NutritionCopy(clientId, Instant.ofEpochMilli(time.toEpochMilli()), meal,
        macro(kcal), macro(protein), macro(carbs), macro(fat), micros).takeIf { it.amounts.isNotEmpty() }
}
