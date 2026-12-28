package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.GoalKind
import dev.watchtracker.data.food.Nutrient
import java.time.LocalDate
import kotlin.math.min
import kotlin.math.roundToInt

/** A match to the current personal plan, never a clinical rating or a default diet. */
internal data class NutritionScore(val balance: Int, val sodium: Int?, val addedSugar: Int?) {
    val value = listOfNotNull(balance, sodium, addedSugar).average().roundToInt()
}

internal fun FoodTargets.hasMacroPlan() = Macro.entries.all { (macros[it] ?: 0) > 0 }

/**
 * Compare shares of energy, so the score stays the same when a portion is doubled.
 * The overlap of the two distributions is 100% only for the same macro split.
 * A limit compares the recorded density to the user's daily amount per planned kcal.
 * We cannot infer a missing amount from other foods, or added sugar from total sugar.
 */
internal fun nutritionScore(entries: List<FoodEntry>, targets: FoodTargets): NutritionScore? {
    if (!targets.hasMacroPlan() || entries.isEmpty()) return null
    val actual = DoubleArray(Macro.entries.size)
    val plan = DoubleArray(actual.size)
    for (macro in Macro.entries) {
        plan[macro.ordinal] = targets.macros.getValue(macro).toDouble() * macro.calories
        for (entry in entries) {
            val grams = macro.amount(entry)
            if (grams < 0 || !grams.isFinite()) return null
            actual[macro.ordinal] += grams * macro.calories
        }
    }
    val planned = plan.sum()
    val energy = actual.sum()
    if (energy <= 0 || !energy.isFinite()) return null
    // A calorie-only entry would silently distort the split of a multi-item day.
    if (entries.any { it.kcal > 0 && it.protein + it.carbs + it.fat == 0.0 }) return null
    val overlap = actual.indices.sumOf { min(actual[it] / energy, plan[it] / planned) }
    fun limit(nutrient: Nutrient): Int? {
        val goal = targets.nutrients.firstOrNull { it.nutrient == nutrient && it.kind == GoalKind.LIMIT } ?: return null
        var reported = 0.0
        for (entry in entries) {
            val amount = nutrientReported(entry, nutrient) ?: return null
            if (amount < 0) return null
            reported += amount
        }
        val budget = goal.daily * (energy / planned)
        if (!reported.isFinite() || !budget.isFinite()) return null
        return if (reported <= budget) 100 else (100 * (budget / reported)).roundToInt()
    }
    return NutritionScore((100 * overlap).roundToInt(), limit(Nutrient.SODIUM), limit(Nutrient.ADDED_SUGARS))
}

internal data class ScoreChange(val days: Int, val delta: Int?, val trend: List<Double?>)

/** Compare complete seven-day windows. A missed day is a gap, never a zero. */
internal fun scoreChanges(scores: Map<LocalDate, NutritionScore>, end: LocalDate): List<ScoreChange> {
    fun week(date: LocalDate): Double? {
        var sum = 0
        for (offset in 0L..6L) sum += scores[date.minusDays(offset)]?.value ?: return null
        return sum / 7.0
    }
    val current = week(end)
    return listOf(3, 7, 14, 30, 90).map { span ->
        val line = (span downTo 0).map { week(end.minusDays(it.toLong())) }
        val earlier = line.first()
        ScoreChange(span, if (current != null && earlier != null) (current - earlier).roundToInt() else null, line)
    }
}
