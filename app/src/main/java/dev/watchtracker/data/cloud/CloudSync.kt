package dev.watchtracker.data.cloud

import android.content.Context
import dev.watchtracker.domain.BioAge
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.EnergyScore
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.UserSettings
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Uploads the small per-day summaries and the profile card Atom's server memory reads.
 * Raw samples (heart rate series, sleep stages) never leave the phone.
 */
class CloudSync(context: Context) {
    private val cloud = Cloud.get(context)

    suspend fun uploadProfile(profile: UserProfile, settings: UserSettings) {
        val userId = cloud.ensureUser()
        cloud.upsertRow("profiles", userId, CloudRows.profile(userId, profile, settings))
    }

    /** Upserts the most recent [limit] days that have any data. */
    suspend fun uploadDays(days: List<DayMetrics>, bioAge: BioAge?, energy: EnergyScore?, limit: Int = 14) {
        val userId = cloud.ensureUser()
        val recent = days.sortedByDescending { it.date }.filter { CloudRows.hasData(it) }.take(limit)
        recent.forEachIndexed { i, day ->
            // Biological age is a current estimate, so it goes on the latest day only.
            val row = CloudRows.day(userId, day, bioAge.takeIf { i == 0 }, energy?.takeIf { it.date == day.date })
            cloud.upsertRow("days", CloudRows.dayId(userId, day.date), row)
        }
    }
}

/** Row shapes for the server tables; pure so they can be unit tested. */
object CloudRows {
    private val compact = DateTimeFormatter.BASIC_ISO_DATE

    fun dayId(userId: String, date: LocalDate) = "${userId}_${date.format(compact)}"

    fun hasData(d: DayMetrics) = d.sleep != null || d.recovery != null || d.strain != null || d.steps != null || d.hrv != null

    fun day(userId: String, d: DayMetrics, bioAge: BioAge?, energy: EnergyScore?): Map<String, Any?> = mapOf(
        "userId" to userId,
        "date" to d.date.toString(),
        "sleepMin" to d.sleep?.asleep?.toMinutes()?.toInt(),
        "sleepPerf" to d.sleep?.performance,
        "recovery" to d.recovery,
        "strain" to d.strain?.let { (it * 10).roundToInt() / 10.0 },
        "hrv" to d.hrv?.let { (it * 10).roundToInt() / 10.0 },
        "rhr" to d.restingHr?.toDouble(),
        "steps" to d.steps?.toInt(),
        "stress" to d.stress?.average?.let { (it * 100).roundToInt() / 100.0 },
        "energy" to energy?.score,
        "bioAge" to bioAge?.biological?.let { (it * 10).roundToInt() / 10.0 },
        "extras" to listOfNotNull(
            d.workouts.takeIf { it.isNotEmpty() }?.let { "${it.size} workout${if (it.size > 1) "s" else ""}" },
            d.spo2?.let { "SpO2 ${it.roundToInt()}%" },
            d.skinTempDeltaC?.let { "skin temp ${"%+.1f".format(java.util.Locale.US, it)} C" },
        ).joinToString(", ").ifBlank { null },
        "updatedAt" to Instant.now().toString(),
    )

    fun profile(userId: String, p: UserProfile, s: UserSettings): Map<String, Any?> = mapOf(
        "userId" to userId,
        "name" to p.name.trim().ifBlank { null },
        "sex" to p.sex.name,
        "birthDate" to p.birthDate?.toString(),
        "heightCm" to p.heightCm,
        "weightKg" to p.weightKg,
        "goals" to p.goals.map { it.name },
        "trackCycle" to p.cycleEnabled,
        "units" to p.units.name,
        "extras" to "Sleep need ${s.sleepNeedHours} h, max heart rate ${s.maxHr} bpm.",
        "updatedAt" to Instant.now().toString(),
    )
}
