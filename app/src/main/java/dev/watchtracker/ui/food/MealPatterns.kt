package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.GlucoseDay
import dev.watchtracker.domain.TimedValue
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

internal const val FOOD_HISTORY_GOAL = 20

// Aggregate entries created by MacroEntry don't identify a food or serving.
private val aggregateNames = Macro.entries.mapTo(mutableSetOf("manual calories")) {
    "manual ${it.label.lowercase(Locale.ROOT)}"
}

private fun FoodEntry.isSavedMealItem(): Boolean {
    if (id.isBlank() || time <= Instant.EPOCH || !kcal.isFinite() || kcal < 0) return false
    if (name.none { it.isLetterOrDigit() }) return false
    // A named, portioned zero-calorie item is a real log. A blank draft has no portion or amounts.
    return portion.isNotBlank() || kcal > 0 || protein > 0 || carbs > 0 || fat > 0
}

private fun FoodEntry.isAggregate() = name.trim().lowercase(Locale.ROOT) in aggregateNames

/** Recomputed from current entries, including days before this week's glucose window. */
private fun foodLogProgress(history: List<FoodEntry>, until: Instant, now: Instant): Int {
    val seen = mutableSetOf<String>()
    for (item in history) {
        if (item.time >= until || item.time > now || !item.isSavedMealItem() || item.isAggregate()) continue
        if (seen.add(item.id) && seen.size == FOOD_HISTORY_GOAL) break
    }
    return seen.size
}

internal data class PatternDay(val date: LocalDate, val meals: List<MealReadingGroup>) {
    val covered = meals.count { it.samples.isNotEmpty() }
}

internal data class MealComparison(val recent: MealReadingGroup, val previous: MealReadingGroup)

internal data class RepeatedFood(val name: String, val portion: String, val dates: List<PatternDay>) {
    // Dates are descending. Never compare a shared sample from overlapping meals to itself.
    val comparison: MealComparison? = run {
        val day = dates.firstOrNull { it.covered > 0 } ?: return@run null
        val recent = day.meals.filter { it.samples.isNotEmpty() }.maxBy { it.marker.time }
        val before = recent.marker.time.minusSeconds(WINDOW_SECONDS)
        val previous = dates.asSequence().filter { it.date < day.date }.flatMap { it.meals }
            .filter { it.samples.isNotEmpty() && it.marker.time < before }.maxByOrNull { it.marker.time }
        previous?.let { MealComparison(recent, it) }
    }
}

internal data class MealPatterns(
    val days: List<PatternDay>, val repeated: List<RepeatedFood>, val foodProgress: Int,
) {
    val mealCount = days.sumOf { it.meals.size }
    val withReadings = days.sumOf { it.covered }
    val shared = hasSharedReadings(days.flatMap { it.meals })
}

private data class Serving(val name: String, val portion: String, val barcode: String?)

/** Seven local dates ending on the chosen day. A late dinner can have readings after midnight. */
internal fun mealPatterns(
    end: LocalDate, zone: ZoneId, history: List<FoodEntry>, readings: List<TimedValue>, now: Instant,
): MealPatterns {
    val last = minOf(end, now.atZone(zone).toLocalDate())
    val from = last.minusDays(6).atStartOfDay(zone).toInstant()
    val until = last.plusDays(1).atStartOfDay(zone).toInstant()
    val foods = history.filter { it.time >= from && it.time < until && it.time <= now && it.isSavedMealItem() }
        .distinctBy { it.id }
    val cutoff = minOf(now, until.plusSeconds(7200))
    val nearby = if (foods.isEmpty()) emptyList() else readings.filter { it.time in from..cutoff }
    val days = (6L downTo 0L).map { offset ->
        val date = last.minusDays(offset)
        // The existing timeline owns the definition of one meal, including multi-item photos.
        val markers = GlucoseDay(date, zone, emptyList(), foods, allowed = true)
        PatternDay(date, glucoseMealGroups(markers, nearby))
    }
    val byMeal = days.flatMap { it.meals }.associateBy { it.marker.meal to it.marker.time }
    val repeated = foods.filter { !it.isAggregate() && it.portion.isNotBlank() }.groupBy {
        Serving(it.name.trim().lowercase(Locale.ROOT), it.portion.trim().lowercase(Locale.ROOT), it.barcode?.let(::barcodeKey))
    }.values.mapNotNull { entries ->
        // A second item in the same photo or another serving that day is not a second day.
        val occurrences = entries.groupBy { it.time.atZone(zone).toLocalDate() }
        if (occurrences.size < 2) return@mapNotNull null
        val food = entries.maxBy { it.time }
        val dates = occurrences.map { (date, logs) ->
            val meals = logs.mapNotNull { byMeal[it.meal to it.time] }.distinctBy { it.marker }
            PatternDay(date, meals)
        }.sortedByDescending { it.date }
        RepeatedFood(food.name.trim(), food.portion.trim(), dates)
    }.sortedWith(compareByDescending<RepeatedFood> { it.dates.size }.thenByDescending { it.dates.first().date }
        .thenBy { it.name })
    return MealPatterns(days, repeated, foodLogProgress(history, until, now))
}
