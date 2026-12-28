package dev.watchtracker.ui.screens

import dev.watchtracker.domain.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A sleep session or a check-in before bed may start on the previous local date. */
internal class EnergyClock(val day: LocalDate, val zone: ZoneId, use24: Boolean) {
    private val full = DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mma", Locale.US)
    private val hour = if (use24) full else DateTimeFormatter.ofPattern("ha", Locale.US)
    private val weekday = DateTimeFormatter.ofPattern("EEE")

    fun time(value: LocalTime) = full.format(value).lowercase(Locale.US)
    fun time(value: Instant) = time(value.atZone(zone).toLocalTime())

    fun reading(value: Instant, tick: Boolean = false): String {
        val local = value.atZone(zone)
        val clock = if (tick && local.minute == 0) hour.format(local).lowercase(Locale.US) else time(local.toLocalTime())
        val date = local.toLocalDate()
        return if (date < day || !tick && date > day) "${weekday.format(local)} $clock" else clock
    }
}

/** Preserve empty days and avoid joining scores across a source switch. */
internal data class EnergyMorning(val date: LocalDate, val score: EnergyScore?, val joinsPrevious: Boolean)

internal fun energyWeek(date: LocalDate, readings: List<EnergyScore>): List<EnergyMorning> {
    val byDate = readings.associateBy { it.date }
    return List(7) { i ->
        val day = date.minusDays(6L - i)
        val reading = byDate[day]
        EnergyMorning(day, reading, i > 0 && reading != null && byDate[day.minusDays(1)]?.source == reading.source)
    }
}

/** Positions use elapsed time while ticks use local clock hours, even on DST transition days. */
internal data class EnergyAxis(val start: Instant, val end: Instant, val ticks: List<Instant>) {
    private val span = Duration.between(start, end).toMillis().coerceAtLeast(1L)
    fun position(time: Instant): Float = (Duration.between(start, time).toMillis().toFloat() / span).coerceIn(0f, 1f)
}

internal fun energyAxis(day: LocalDate, zone: ZoneId, earliest: Instant, hours: Int): EnergyAxis {
    val start = minOf(earliest, day.atStartOfDay(zone).toInstant())
    val end = day.plusDays(1).atStartOfDay(zone).toInstant()
    val ticks = listOf(start) + (hours until 24 step hours).map { day.atTime(it, 0).atZone(zone).toInstant() } + end
    return EnergyAxis(start, end, ticks)
}

internal data class EnergyEvent(
    val start: Instant, val end: Instant, val label: String, val duration: Duration,
    val workout: WorkoutSummary? = null,
) {
    val sleep: Boolean get() = workout == null
    val kcal: Double? get() = workout?.source?.totalKcal?.takeIf { it.isFinite() && it > 0 }
    val distance: Double? get() = workout?.source?.distanceM?.takeIf { it.isFinite() && it > 0 }
}

/** Sleep belongs to its wake date. Keep the main session distinct from additional sleep and naps. */
internal fun energyEvents(day: DayMetrics, sessions: List<SleepSession>, zone: ZoneId): List<EnergyEvent> = buildList<EnergyEvent> {
    val night = day.sleep
    val records = Scoring.distinctSleep(sessions.filter { it.end > it.start && it.end.atZone(zone).toLocalDate() == day.date })
    if (night != null && night.end > night.start && records.none { it.start == night.start && it.end == night.end }) {
        add(EnergyEvent(night.start, night.end, "Primary sleep", night.primarySession().asleep))
    }
    for (session in records) {
        val label = when {
            night != null && night.start == session.start && night.end == session.end -> "Primary sleep"
            session.countsTowardNight(zone) -> "Sleep"
            else -> "Nap"
        }
        add(EnergyEvent(session.start, session.end, label, session.napAsleep()))
    }
    for (workout in day.workouts) {
        if (workout.end <= workout.start) continue
        val label = workout.title?.takeIf { it.isNotBlank() } ?: workout.type
        add(EnergyEvent(workout.start, workout.end, label, workout.duration, workout))
    }
}.sortedByDescending { it.start }

/** Leave gaps where the watch stopped recording. The line is measured pulse, never inferred energy. */
internal fun EnergyAxis.pulseSegments(samples: List<HrSample>): List<List<HrSample>> {
    val valid = samples.filter { it.bpm > 0 && it.time >= start && it.time < end }.sortedBy { it.time }
    val result = mutableListOf<MutableList<HrSample>>()
    for (sample in valid) {
        val previous = result.lastOrNull()?.lastOrNull()
        if (previous == null || Duration.between(previous.time, sample.time) > Duration.ofMinutes(10)) {
            result.add(mutableListOf())
        }
        result.last().add(sample)
    }
    return result
}

/** Binary search keeps scrubbing responsive even for workouts with one sample per second. */
internal fun EnergyAxis.closestPulse(points: List<HrSample>, fraction: Float): Int {
    if (points.isEmpty()) return -1
    val offset = fraction.coerceIn(0f, 1f) * Duration.between(start, end).toMillis()
    val at = start.plusMillis(offset.toLong())
    val found = points.binarySearchBy(at) { it.time }
    if (found >= 0) return found
    val next = -(found + 1)
    if (next == 0 || next == points.size) return next.coerceAtMost(points.lastIndex)
    return if (Duration.between(points[next - 1].time, at) <= Duration.between(at, points[next].time)) next - 1 else next
}

/** Pair only explicit nearby self-reports. No assigned drain, recharge or inferred cause. */
internal data class EnergyPair(
    val before: dev.watchtracker.data.journal.EnergyCheckIn,
    val after: dev.watchtracker.data.journal.EnergyCheckIn,
)

internal fun EnergyEvent.checkIns(entries: List<dev.watchtracker.data.journal.EnergyCheckIn>): EnergyPair? {
    val window = Duration.ofMinutes(90)
    val before = entries.filter { it.at >= start.minus(window) && it.at <= start }.maxByOrNull { it.at } ?: return null
    val after = entries.filter { it.at >= end && it.at <= end.plus(window) }.minByOrNull { it.at } ?: return null
    return EnergyPair(before, after)
}
