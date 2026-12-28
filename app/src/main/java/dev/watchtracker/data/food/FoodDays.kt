package dev.watchtracker.data.food

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Day-by-day reading of the food log, kept free of Android so it can be tested. */
object FoodDays {
    /** The day [by] days from [date], or null when that would pass [today]. */
    fun shift(date: LocalDate, by: Long, today: LocalDate): LocalDate? =
        date.plusDays(by).takeIf { !it.isAfter(today) }

    /** Calories eaten on each day that has anything logged. */
    fun kcalByDay(entries: List<FoodEntry>, zone: ZoneId): Map<LocalDate, Double> =
        entries.groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { (_, list) -> list.sumOf { it.kcal } }

    /**
     * When a meal was eaten: "8:30 am" for one time, "12:40 to 1:15 pm" for a spread inside the
     * same half of the day, "11:50 am to 12:20 pm" across noon.
     */
    fun timeRange(times: List<Instant>, zone: ZoneId): String? {
        if (times.isEmpty()) return null
        val local = times.map { it.atZone(zone).toLocalTime() }
        val first = local.min()
        val last = local.max()
        if (first.hour == last.hour && first.minute == last.minute) return clock(first)
        val sameHalf = (first.hour < 12) == (last.hour < 12)
        return if (sameHalf) "${bare(first)} to ${clock(last)}" else "${clock(first)} to ${clock(last)}"
    }

    /**
     * The meal the empty-state row offers for [date]: today, the meal for this time of day if it
     * has nothing yet; on other days, none (there's no "now" to suggest).
     */
    fun suggestedMeal(date: LocalDate, today: LocalDate, now: LocalTime, logged: Set<Meal>): Meal? =
        if (date != today) null else Meal.now(now).takeIf { it !in logged }

    /** Recent distinct foods to offer again, minus anything already logged in [exclude]. */
    fun recentToOffer(recent: List<FoodEntry>, exclude: List<FoodEntry>, limit: Int = 8): List<FoodEntry> =
        recent.filterNot { r -> exclude.any { it.name.equals(r.name, ignoreCase = true) } }.take(limit)

    private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val bareFormat = DateTimeFormatter.ofPattern("h:mm", Locale.US)

    private fun clock(t: LocalTime) = clockFormat.format(t).lowercase(Locale.US)
    private fun bare(t: LocalTime) = bareFormat.format(t)
}
