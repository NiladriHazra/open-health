package dev.watchtracker.domain

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

enum class ManualSleepKind { PRIMARY, NAP }

/** Health Connect records always win if a watch sync arrives after a manual log. */
object ManualSleep {
    fun problem(
        entry: SleepSession,
        others: List<SleepSession>,
        zone: ZoneId,
        now: Instant,
    ): String? = when {
        entry.manual == null || entry.duration < Duration.ofMinutes(1) ||
            entry.duration > Duration.ofHours(24) -> "Choose a duration between 1 minute and 24 hours."
        entry.end > now -> "Sleep must end in the past."
        others.any { it.start < entry.end && entry.start < it.end } -> "These times overlap another sleep entry."
        entry.manual == ManualSleepKind.PRIMARY && others.any {
            it.countsTowardNight(zone) && it.end.atZone(zone).toLocalDate() == entry.end.atZone(zone).toLocalDate()
        } -> "There’s already a night of sleep for this date. Choose Nap instead."
        else -> null
    }

    fun merge(
        recorded: List<SleepSession>,
        manual: List<SleepSession>,
        zone: ZoneId,
        now: Instant,
    ): List<SleepSession> {
        if (manual.isEmpty()) return recorded
        val accepted = recorded.toMutableList()
        for (entry in manual.sortedBy { it.start }) {
            if (problem(entry, accepted, zone, now) == null) accepted += entry
        }
        return accepted.sortedBy { it.start }
    }
}

/** Keep measured sessions on the existing night heuristic. Explicit naps never inflate night scores. */
internal fun SleepSession.countsTowardNight(zone: ZoneId) = when (manual) {
    ManualSleepKind.PRIMARY -> true
    ManualSleepKind.NAP -> false
    null -> end.atZone(zone).hour < 16 || duration >= Duration.ofHours(3)
}
