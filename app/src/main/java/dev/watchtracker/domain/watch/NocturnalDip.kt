package dev.watchtracker.domain.watch

import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.Workout
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/** How far heart rate fell overnight compared with the waking hours before. */
data class NightDip(
    /** The morning the sleep ended. */
    val date: LocalDate,
    val sleepingHr: Double,
    val awakeHr: Double,
    /** Percent drop from awake to sleeping heart rate. */
    val dipPct: Double,
) {
    /** Below 10% is called "non-dipping" or blunted in the literature. */
    val blunted: Boolean get() = dipPct < NocturnalDip.HEALTHY_DIP_PCT
}

/**
 * Nocturnal heart-rate dipping, the closest defensible signal to Samsung's Vascular Load, which
 * needs raw PPG pulse-wave shape that Health Connect doesn't carry. A blunted overnight HR dip
 * (under 10%) is linked to higher cardiovascular risk and all-cause mortality (Ben-Dov et al.,
 * Hypertension 2007). It is a trend signal, not a diagnosis, and it isn't the same as Vascular Load.
 */
object NocturnalDip {
    const val HEALTHY_DIP_PCT = 10.0
    const val MIN_SAMPLES = 20

    /** Awake heart rate is taken from this window before falling asleep, skipping workouts. */
    val AWAKE_WINDOW: Duration = Duration.ofHours(12)

    /** Heart rate stays up for a while after training, so this much after a workout is skipped too. */
    val POST_WORKOUT: Duration = Duration.ofMinutes(60)

    fun forNight(session: SleepSession, hr: List<HrSample>, workouts: List<Workout>, zone: ZoneId): NightDip? {
        val awakeSpans = session.stages.filter { it.stage == SleepStage.AWAKE }
        val sleeping = hr.filter { s ->
            !s.time.isBefore(session.start) && s.time.isBefore(session.end) &&
                awakeSpans.none { !s.time.isBefore(it.start) && s.time.isBefore(it.end) }
        }
        val from = session.start.minus(AWAKE_WINDOW)
        val awake = hr.filter { s ->
            !s.time.isBefore(from) && s.time.isBefore(session.start) &&
                workouts.none { w -> !s.time.isBefore(w.start) && s.time.isBefore(w.end.plus(POST_WORKOUT)) }
        }
        if (sleeping.size < MIN_SAMPLES || awake.size < MIN_SAMPLES) return null
        val sleepHr = sleeping.map { it.bpm }.average()
        val awakeHr = awake.map { it.bpm }.average()
        if (awakeHr <= 0) return null
        return NightDip(session.end.atZone(zone).toLocalDate(), sleepHr, awakeHr, (awakeHr - sleepHr) / awakeHr * 100)
    }

    /** One dip per morning (the longest sleep), oldest first. */
    fun history(sleeps: List<SleepSession>, hr: List<HrSample>, workouts: List<Workout>, zone: ZoneId): List<NightDip> =
        sleeps.groupBy { it.end.atZone(zone).toLocalDate() }
            .values.map { s -> s.maxBy { it.duration } }
            .mapNotNull { forNight(it, hr, workouts, zone) }
            .sortedBy { it.date }
}
