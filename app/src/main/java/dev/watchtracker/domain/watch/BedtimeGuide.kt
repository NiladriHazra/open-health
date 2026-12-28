package dev.watchtracker.domain.watch

import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.SleepStage
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

/** A suggested bedtime that lands the user's sleep need before their usual wake time. */
data class BedtimeSuggestion(
    val bedtime: LocalTime,
    /** Fifteen minutes either side of [bedtime]. */
    val windowStart: LocalTime,
    val windowEnd: LocalTime,
    /** The user's typical wake time over the nights used. */
    val wake: LocalTime,
    val need: Duration,
    /** Shortfall against [need] over the last seven nights. */
    val debt: Duration,
    /** Extra time in bed added to pay some of [debt] back. */
    val payback: Duration,
    val nights: Int,
)

/**
 * Our take on Samsung's Bedtime Guidance, which Samsung keeps inside Samsung Health. It works
 * back from the habitual wake time (anchoring wake time is the core of CBT-I and circadian
 * advice) by the sleep need, a typical 15 minutes to fall asleep and a slice of recent sleep
 * debt, capped at 45 minutes because larger shifts break the rhythm.
 */
object BedtimeGuide {
    const val MIN_NIGHTS = 3
    val LATENCY: Duration = Duration.ofMinutes(15)
    val MAX_PAYBACK: Duration = Duration.ofMinutes(45)

    fun suggest(sleeps: List<SleepSession>, need: Duration, zone: ZoneId, today: LocalDate): BedtimeSuggestion? {
        // Main sleep per morning over the last two weeks: the longest session ending that day.
        val nights = sleeps
            .groupBy { it.end.atZone(zone).toLocalDate() }
            .filterKeys { !it.isAfter(today) && it.isAfter(today.minusDays(14)) }
            .mapValues { (_, s) -> s.maxBy { it.duration } }
            .filterValues { it.duration >= Duration.ofHours(3) }
        if (nights.size < MIN_NIGHTS) return null

        val wake = circularMean(nights.values.map { it.end.atZone(zone).toLocalTime() })
        val lastWeek = nights.filterKeys { it.isAfter(today.minusDays(7)) }.values
        val debt = lastWeek.fold(Duration.ZERO) { acc, s -> acc + (need - asleep(s)).coerceAtLeast(Duration.ZERO) }
        val payback = roundTo5((debt.dividedBy(4)).coerceAtMost(MAX_PAYBACK))
        val bedtime = roundTo5(wake.minus(need).minus(LATENCY).minus(payback))
        return BedtimeSuggestion(
            bedtime = bedtime,
            windowStart = bedtime.minusMinutes(15),
            windowEnd = bedtime.plusMinutes(15),
            wake = wake,
            need = need,
            debt = debt,
            payback = payback,
            nights = nights.size,
        )
    }

    /** Time asleep: the session minus awake stages. */
    fun asleep(s: SleepSession): Duration =
        if (s.stages.isEmpty()) s.duration
        else s.stages.filter { it.stage != SleepStage.AWAKE }.fold(Duration.ZERO) { acc, st -> acc + st.duration }

    /** Mean clock time that handles midnight: 23:50 and 00:10 average to 00:00, not noon. */
    fun circularMean(times: List<LocalTime>): LocalTime {
        val angles = times.map { it.toSecondOfDay() / 86_400.0 * 2 * Math.PI }
        val a = atan2(angles.sumOf { sin(it) }, angles.sumOf { cos(it) }).let { if (it < 0) it + 2 * Math.PI else it }
        return LocalTime.ofSecondOfDay(((a / (2 * Math.PI)) * 86_400).roundToLong() % 86_400)
    }

    private fun roundTo5(t: LocalTime): LocalTime {
        val minutes = ((t.toSecondOfDay() / 60.0) / 5).roundToLong() * 5
        return LocalTime.ofSecondOfDay((minutes * 60) % 86_400)
    }

    private fun roundTo5(d: Duration): Duration = Duration.ofMinutes((d.toMinutes() / 5.0).roundToLong() * 5)
}
