package dev.watchtracker.domain

import java.time.LocalDate

/** Which day Home shows. */
object HomeDay {
    /**
     * The day Home opens on. A day starts when you wake: until last night's sleep has
     * synced (and before noon), show yesterday rather than an empty today.
     */
    fun auto(days: List<DayMetrics>, today: LocalDate, hour: Int): LocalDate {
        val awake = days.firstOrNull { it.date == today }?.sleep != null
        if (awake || hour >= 12) return today
        val yesterday = today.minusDays(1)
        val hasYesterday = days.any { it.date == yesterday && (it.hrSamples.isNotEmpty() || it.steps != null || it.sleep != null) }
        return if (hasYesterday) yesterday else today
    }

    /**
     * The selected day after new data arrives. A date the user picked always stands, even while
     * its older window is still loading. Otherwise Home follows [auto] until the session's day has
     * [settled] (the first full sync landed); after that it only ever moves forward (yesterday
     * gives way to today once you're up), so a background refresh never flips the screen back.
     */
    fun select(current: LocalDate, picked: Boolean, settled: Boolean, days: List<DayMetrics>, today: LocalDate, hour: Int): LocalDate {
        if (picked) return current
        val auto = auto(days, today, hour)
        if (!settled) return auto
        return if (auto > current) auto else current
    }
}
