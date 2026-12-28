package dev.watchtracker.domain

/** How far along the scores that need a few nights of sleep are, for their empty states. */
object Readiness {
    /** Energy and biological age settle after this many tracked nights. */
    const val NIGHTS_FOR_SCORES = 3

    /** Nights with sleep recorded among [days]. */
    fun nightsTracked(days: List<DayMetrics>): Int = days.count { it.sleep != null }

    /** "Ready after 3 nights (1/3)", for scores that need a few nights of sleep first. */
    fun nightsToGo(days: List<DayMetrics>): String =
        "Ready after $NIGHTS_FOR_SCORES nights (${nightsTracked(days).coerceAtMost(NIGHTS_FOR_SCORES)}/$NIGHTS_FOR_SCORES)"
}
