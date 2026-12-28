package dev.watchtracker.data.food

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * An item on its way into the log: nutrition for a base portion and how much of it is being
 * logged. The base is [servings] of [unit] (2 rotis) weighing about [grams]; either can be
 * missing. Stepping changes [factor], and [entry] scales every nutrient by it, so the numbers
 * follow the portion live.
 */
data class Portion(
    val base: FoodEntry,
    val grams: Double? = null,
    val servings: Double? = null,
    val unit: String? = null,
    val unitPlural: String? = null,
    val confidence: Confidence? = null,
    val note: String = "",
    val factor: Double = 1.0,
    /** Counting in grams rather than servings; only offered when the weight is known. */
    val byWeight: Boolean = servings == null && grams != null,
    /** Preserve typed fractions. Estimated quantities keep their original display rounding. */
    val explicitQuantity: Boolean = false,
) {
    val canWeigh: Boolean get() = grams != null && grams > 0
    val canCount: Boolean get() = servings != null && servings > 0 && unit != null

    /** The amount shown on the stepper, in grams or servings. */
    val amount: Double
        get() = when {
            byWeight && canWeigh -> grams!! * factor
            canCount -> servings!! * factor
            else -> factor
        }

    /** "1½ bowls", "250 g", or "2× 1 plate" when the base portion has no unit. */
    val amountLabel: String
        get() = when {
            byWeight && canWeigh -> if (explicitQuantity) "${exact(amount)} g" else "${amount.roundToInt()} g"
            canCount && explicitQuantity -> "${exact(amount)} ${if (amount > 1.0001) unitPlural ?: plural(unit!!) else unit}"
            canCount -> countLabel(servings!! * factor)
            abs(factor - 1.0) < 0.000001 -> base.portion.ifBlank { "1 portion" }
            explicitQuantity -> "${exact(factor)}× ${base.portion.ifBlank { "portion" }}"
            else -> "${fraction(factor)}× ${base.portion.ifBlank { "portion" }}"
        }

    private fun exact(value: Double): String = java.math.BigDecimal.valueOf(value)
        .setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    /** A count of this portion's unit, to the nearest quarter: "1½ bowls", "1 glass". */
    fun countLabel(count: Double): String {
        val shown = (count * 4).roundToInt() / 4.0
        return "${fraction(shown)} ${if (shown > 1.0001) unitPlural ?: plural(unit!!) else unit}"
    }

    /** The portion as logged: the count with its weight when both are known. */
    val portionLabel: String
        get() = when {
            byWeight && canWeigh -> amountLabel
            canCount && canWeigh && explicitQuantity -> "$amountLabel (${exact(grams!! * factor)} g)"
            canCount && canWeigh -> "$amountLabel (${(grams!! * factor).roundToInt()} g)"
            else -> amountLabel
        }

    /** The step for this portion's unit: half a serving for small counts, a round number of grams by size. */
    private val step: Double
        get() = when {
            byWeight && canWeigh -> gramStep(grams!!)
            canCount -> if (servings!! <= 4) 0.5 else 1.0
            else -> 0.25
        }

    fun stepped(up: Boolean): Portion {
        val s = step
        val snapped = (amount / s).let { if (up) floor(it + 1e-6) + 1 else kotlin.math.ceil(it - 1e-6) - 1 } * s
        val next = snapped.coerceAtLeast(s)
        val baseAmount = when {
            byWeight && canWeigh -> grams!!
            canCount -> servings!!
            else -> 1.0
        }
        return copy(factor = next / baseAmount)
    }

    /** Switches between grams and servings, keeping the same amount of food. */
    fun toggled(): Portion = if (canWeigh && canCount) copy(byWeight = !byWeight) else this

    /** Replaces the nutrition for the current amount; the base is worked back so stepping still scales. */
    fun edited(name: String, kcal: Double, protein: Double, carbs: Double, fat: Double): Portion {
        val f = factor.takeIf { it > 0 } ?: 1.0
        fun ratio(old: Double, new: Double) = if (old > 0) new / (old * f) else 1.0
        val keep = ratio(base.kcal, kcal)
        return copy(
            base = base.copy(
                name = name.trim().ifBlank { base.name },
                kcal = kcal / f,
                protein = protein / f,
                carbs = carbs / f,
                fat = fat / f,
                fiber = base.fiber * keep,
                sugar = base.sugar * keep,
                sodiumMg = base.sodiumMg * keep,
                additionalNutrients = base.additionalNutrients.scaledBy(keep),
            ),
            confidence = null,
            note = "",
        )
    }

    /** The entry to log, every nutrient scaled to the chosen amount. */
    fun entry(meal: Meal): FoodEntry = base.copy(
        meal = meal,
        portion = portionLabel,
        kcal = base.kcal * factor,
        protein = base.protein * factor,
        carbs = base.carbs * factor,
        fat = base.fat * factor,
        fiber = base.fiber * factor,
        sugar = base.sugar * factor,
        sodiumMg = base.sodiumMg * factor,
        additionalNutrients = base.additionalNutrients.scaledBy(factor),
        ingredients = base.ingredients.map { it.copy(quantity = it.quantity * factor) },
    )

    companion object {
        fun of(item: EstimatedItem) = Portion(
            base = item.entry,
            grams = item.grams,
            servings = item.servings,
            unit = item.unit,
            unitPlural = item.unitPlural,
            confidence = item.confidence,
            note = item.note,
        )

        /** A packaged product: by the label's serving when it gives one, else 100 g at a time. */
        fun of(product: Product, meal: Meal) = if (product.servingKnown) {
            Portion(product.entry(product.servingGrams, meal), grams = product.servingGrams, servings = 1.0, unit = "serving", unitPlural = "servings", confidence = Confidence.HIGH)
        } else {
            Portion(product.entry(100.0, meal), grams = 100.0, confidence = Confidence.HIGH, byWeight = true)
        }

        /**
         * Something already logged. Its portion text is read back where it's plain ("2 rotis",
         * "1 bowl (250 g)", "150 g") so it steps by the same units; anything else scales as a whole.
         */
        fun of(entry: FoodEntry): Portion {
            val text = entry.portion.trim()
            WEIGHT.matchEntire(text)?.let { m ->
                val grams = m.groupValues[1].toDouble()
                return Portion(entry, grams = grams, byWeight = true, explicitQuantity = grams % 1.0 != 0.0)
            }
            val m = COUNT.matchEntire(text) ?: return Portion(entry)
            val count = when (val n = m.groupValues[1]) { "½" -> 0.5; "¼" -> 0.25; "¾" -> 0.75; else -> n.toDoubleOrNull() } ?: return Portion(entry)
            val word = m.groupValues[2].lowercase()
            val grams = m.groupValues[3].toDoubleOrNull()
            if (count <= 0 || word in SIZES) return if (grams != null) Portion(entry, grams = grams, byWeight = true) else Portion(entry)
            val single = if (count > 1) singular(word) else word
            return Portion(entry, grams = grams, servings = count, unit = single,
                unitPlural = if (count > 1) word else plural(word),
                explicitQuantity = count * 4 % 1.0 != 0.0 || (grams != null && grams % 1.0 != 0.0))
        }

        private val WEIGHT = Regex("""(\d+(?:\.\d+)?)\s*g""")
        private val COUNT = Regex("""(\d+(?:\.\d+)?|½|¼|¾)\s+([A-Za-z]+)(?:\s*\((\d+(?:\.\d+)?)\s*g\))?""")
        private val SIZES = setOf("small", "medium", "large", "regular", "big", "whole", "half", "mini", "extra")

        fun singular(word: String): String = when {
            word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
            word.endsWith("sses") || word.endsWith("xes") || word.endsWith("ches") || word.endsWith("shes") -> word.dropLast(2)
            word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
            else -> word
        }

        fun gramStep(grams: Double): Double = when {
            grams <= 40 -> 5.0
            grams <= 150 -> 10.0
            grams <= 400 -> 25.0
            else -> 50.0
        }

        /** 1.5 as "1½", 0.25 as "¼"; anything else to one decimal at most. */
        fun fraction(v: Double): String {
            val whole = floor(v + 1e-6).toInt()
            val rest = v - whole
            val part = when {
                abs(rest) < 0.01 -> ""
                abs(rest - 0.25) < 0.01 -> "¼"
                abs(rest - 0.5) < 0.01 -> "½"
                abs(rest - 0.75) < 0.01 -> "¾"
                else -> return String.format(Locale.US, "%.1f", v).removeSuffix(".0")
            }
            return if (whole == 0 && part.isNotEmpty()) part else "$whole$part"
        }

        fun plural(unit: String): String = when {
            unit.endsWith("s") || unit.endsWith("x") || unit.endsWith("ch") || unit.endsWith("sh") -> unit + "es"
            unit.endsWith("y") && unit.length > 1 && unit[unit.length - 2] !in "aeiou" -> unit.dropLast(1) + "ies"
            else -> unit + "s"
        }
    }
}
