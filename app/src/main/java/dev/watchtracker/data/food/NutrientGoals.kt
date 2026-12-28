package dev.watchtracker.data.food

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import kotlin.math.roundToInt

enum class NutrientGroup(val label: String) {
    CORE("Core"), FATS("Fats"), MINERALS("Minerals"), VITAMINS("Vitamins"), OTHER("Other")
}

enum class Nutrient(val title: String, val unit: String, val group: NutrientGroup = NutrientGroup.CORE) {
    ADDED_SUGARS("Added sugars", "g"), CHOLESTEROL("Cholesterol", "mg"), FIBER("Fiber", "g"),
    SODIUM("Sodium", "mg"), SUGAR("Sugar", "g"),
    SATURATED("Saturated fat", "g", NutrientGroup.FATS), TRANS("Trans fat", "g", NutrientGroup.FATS),
    MONO("Monounsaturated fat", "g", NutrientGroup.FATS), POLY("Polyunsaturated fat", "g", NutrientGroup.FATS),
    OMEGA3("Omega-3", "g", NutrientGroup.FATS), OMEGA6("Omega-6", "g", NutrientGroup.FATS),
    CALCIUM("Calcium", "mg", NutrientGroup.MINERALS), CHLORIDE("Chloride", "mg", NutrientGroup.MINERALS),
    CHROMIUM("Chromium", "µg", NutrientGroup.MINERALS), COPPER("Copper", "mg", NutrientGroup.MINERALS),
    IODINE("Iodine", "µg", NutrientGroup.MINERALS), IRON("Iron", "mg", NutrientGroup.MINERALS),
    MAGNESIUM("Magnesium", "mg", NutrientGroup.MINERALS), MANGANESE("Manganese", "mg", NutrientGroup.MINERALS),
    MOLYBDENUM("Molybdenum", "µg", NutrientGroup.MINERALS), PHOSPHORUS("Phosphorus", "mg", NutrientGroup.MINERALS),
    POTASSIUM("Potassium", "mg", NutrientGroup.MINERALS), SELENIUM("Selenium", "µg", NutrientGroup.MINERALS),
    ZINC("Zinc", "mg", NutrientGroup.MINERALS),
    BIOTIN("Biotin (B7)", "µg", NutrientGroup.VITAMINS), FOLATE("Folate (B9)", "µg", NutrientGroup.VITAMINS),
    NIACIN("Niacin (B3)", "mg", NutrientGroup.VITAMINS), PANTOTHENIC("Pantothenic acid (B5)", "mg", NutrientGroup.VITAMINS),
    RIBOFLAVIN("Riboflavin (B2)", "mg", NutrientGroup.VITAMINS), THIAMIN("Thiamin (B1)", "mg", NutrientGroup.VITAMINS),
    VITAMIN_A("Vitamin A", "µg", NutrientGroup.VITAMINS), VITAMIN_B6("Vitamin B6", "mg", NutrientGroup.VITAMINS),
    VITAMIN_B12("Vitamin B12", "µg", NutrientGroup.VITAMINS), VITAMIN_C("Vitamin C", "mg", NutrientGroup.VITAMINS),
    VITAMIN_D("Vitamin D", "µg", NutrientGroup.VITAMINS), VITAMIN_E("Vitamin E", "mg", NutrientGroup.VITAMINS),
    VITAMIN_K("Vitamin K", "µg", NutrientGroup.VITAMINS),
    ALCOHOL("Alcohol", "drinks", NutrientGroup.OTHER), CAFFEINE("Caffeine", "mg", NutrientGroup.OTHER),
    CHOLINE("Choline", "mg", NutrientGroup.OTHER), WATER("Water", "ml", NutrientGroup.OTHER);

    fun fromFood(food: FoodEntry): Double = when (this) {
        FIBER -> food.fiber
        SODIUM -> food.sodiumMg
        SUGAR -> food.sugar
        else -> food.additionalNutrients[this] ?: 0.0
    }

    internal val hasDedicatedField get() = this == FIBER || this == SODIUM || this == SUGAR
}

internal enum class GoalKind(val label: String) { TARGET("Target"), LIMIT("Limit") }

internal fun nutrientValue(raw: String): Double? =
    raw.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.001..1_000_000.0 }

/** Blank quick-add follows the daily amount. Invalid input never falls back to a valid goal. */
internal fun Nutrient.editedGoal(kind: GoalKind, daily: String, quick: String): NutrientGoal? {
    val target = nutrientValue(daily) ?: return null
    val shortcut = if (quick.isBlank()) target else nutrientValue(quick) ?: return null
    return NutrientGoal(this, kind, target, shortcut)
}

internal data class NutrientGoal(
    val nutrient: Nutrient, val kind: GoalKind, val daily: Double, val quick: Double,
    val personal: Boolean = true,
) {
    init { require(daily in 0.001..1_000_000.0 && quick in 0.001..1_000_000.0) }
    fun status(value: Double): String = when {
        value > daily && kind == GoalKind.LIMIT -> "${amount(value - daily)} over"
        value >= daily && kind == GoalKind.TARGET -> "Target met"
        value == daily -> "At limit"
        else -> "${amount(daily - value)} left"
    }
    fun amount(value: Double): String = "${amountText(value)} ${nutrient.unit}"
}

internal fun amountText(value: Double): String =
    java.math.BigDecimal.valueOf(value).setScale(3, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

internal data class NutrientEntry(
    val nutrient: Nutrient,
    val quantity: Double,
    val time: Instant = Instant.now(),
    val id: String = UUID.randomUUID().toString(),
) {
    init { require(quantity in 0.001..1_000_000.0) }
}

internal fun Nutrient.total(foods: List<FoodEntry>, amounts: List<NutrientEntry>): Double =
    foods.sumOf { fromFood(it) } + amounts.filter { it.nutrient == this }.sumOf { it.quantity }

/** Manual nutrient entries are separate from meals. A vitamin dose must not create a meal or alter calorie totals. */
internal object NutritionCodec {
    // Preserve the guide amounts from the original three rings on upgrade.
    val defaults = listOf(
        NutrientGoal(Nutrient.FIBER, GoalKind.TARGET, 30.0, 5.0, personal = false),
        NutrientGoal(Nutrient.SUGAR, GoalKind.LIMIT, 50.0, 5.0, personal = false),
        NutrientGoal(Nutrient.SODIUM, GoalKind.LIMIT, 2300.0, 100.0, personal = false),
    )
    fun goals(items: List<NutrientGoal>) = JSONArray().apply {
        items.forEach { put(JSONObject().put("key", it.nutrient.name).put("kind", it.kind.name)
            .put("daily", it.daily).put("quick", it.quick).put("personal", it.personal)) }
    }.toString()
    fun readGoals(json: String?): List<NutrientGoal> = if (json == null) defaults else decode(json) {
        val nutrient = Nutrient.valueOf(it.getString("key"))
        val kind = GoalKind.valueOf(it.getString("kind"))
        val daily = it.getDouble("daily")
        // Older saves included untouched starter goals whenever any one goal changed.
        val starter = defaults.any { goal -> goal.nutrient == nutrient && goal.kind == kind && goal.daily == daily }
        NutrientGoal(nutrient, kind, daily, it.getDouble("quick"), it.optBoolean("personal", !starter))
    }.distinctBy { it.nutrient }

    fun entries(items: List<NutrientEntry>) = JSONArray().apply {
        items.forEach { put(JSONObject().put("key", it.nutrient.name).put("amount", it.quantity)
            .put("time", it.time.toString()).put("id", it.id)) }
    }.toString()
    fun readEntries(json: String?): List<NutrientEntry> = decode(json ?: "[]") {
        NutrientEntry(Nutrient.valueOf(it.getString("key")), it.getDouble("amount"),
            Instant.parse(it.getString("time")), it.getString("id"))
    }
    private fun <T : Any> decode(json: String, parse: (JSONObject) -> T): List<T> {
        val data = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until data.length()).mapNotNull { i -> runCatching { parse(data.getJSONObject(i)) }.getOrNull() }
    }
}

internal fun macroGrams(calories: Int, percentages: List<Int>): List<Int>? {
    if (calories !in 1..99999 || percentages.size != 3 || percentages.any { it !in 0..100 } || percentages.sum() != 100) return null
    return percentages.mapIndexed { i, pct -> (calories * pct / (if (i == 2) 900.0 else 400.0)).roundToInt() }
}
