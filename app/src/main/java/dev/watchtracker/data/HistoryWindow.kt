package dev.watchtracker.data

import java.time.LocalDate

/** Default range requested at launch. A calendar selection may still request a larger range. */
enum class HistoryWindow(val days: Int, val label: String) {
    RECENT(30, "30 days"), QUARTER(90, "90 days"), HALF(180, "180 days"), YEAR(365, "1 year"), TWO_YEARS(730, "2 years");

    companion object {
        fun fromDays(days: Int): HistoryWindow = entries.firstOrNull { it.days == days } ?: RECENT
    }
}

internal const val SCORING_BASELINE = 30
internal const val STANDARD_RETENTION = 400L

/** Short requests (including widgets) must not evict previously requested extended history. */
internal fun retentionStart(today: LocalDate, days: Int, previousExtended: LocalDate?): LocalDate {
    val normal = today.minusDays(maxOf(STANDARD_RETENTION, days.toLong()))
    val earliest = today.minusDays(HistoryWindow.TWO_YEARS.days.toLong() + SCORING_BASELINE)
    return minOf(normal, previousExtended ?: normal).coerceAtLeast(earliest)
}
