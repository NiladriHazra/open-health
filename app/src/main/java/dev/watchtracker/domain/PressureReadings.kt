package dev.watchtracker.domain

import java.time.Instant
import java.time.temporal.ChronoUnit

internal data class PressureEntry(val reading: BloodPressure, val manual: Boolean)

/** Input and timestamp checks only. Never classify manual entries or adjust recorded values. */
internal object PressureReadings {
    fun history(imported: List<BloodPressure>, local: List<BloodPressure>): List<PressureEntry> =
        (imported.map { PressureEntry(it, false) } + local.map { PressureEntry(it, true) })
            .sortedByDescending { it.reading.time }

    fun issue(
        value: BloodPressure,
        existing: List<PressureEntry>,
        previous: BloodPressure?,
        now: Instant,
    ): String? = when {
        value.time > now -> "Choose a time in the past."
        value.systolic !in 1.0..999.0 || value.diastolic !in 1.0..999.0 -> "Enter both numbers in mmHg."
        value.systolic <= value.diastolic -> "Check that the top number is higher than the bottom number."
        existing.any {
            !(it.manual && it.reading == previous) &&
                it.reading.time.truncatedTo(ChronoUnit.MINUTES) == value.time.truncatedTo(ChronoUnit.MINUTES)
        } -> "There’s already a reading at this time. Choose another minute."
        else -> null
    }
}
