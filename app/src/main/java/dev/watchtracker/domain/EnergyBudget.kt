package dev.watchtracker.domain

/**
 * What the body uses in a day, taken only from what the watch shares: active calories it measured
 * and Samsung Health's total for the day (its resting estimate for the whole day plus activity).
 * Nothing is computed from a formula, so with no total there is no balance to show.
 */
data class EnergyBudget(val active: Double?, val total: Double?) {
    /** The part of the day's total that is the body at rest (breathing, heartbeat, warmth). */
    val resting: Double? get() = total?.let { (it - (active ?: 0.0)).coerceAtLeast(0.0) }

    companion object {
        fun of(activity: DailyActivity?, day: DayMetrics?): EnergyBudget {
            val active = activity?.activeKcal ?: day?.activeKcal
            val total = activity?.totalKcal?.takeIf { it > 0 }
            // A total can't be below the activity inside it.
            return EnergyBudget(active, total?.let { maxOf(it, active ?: 0.0) })
        }
    }
}
