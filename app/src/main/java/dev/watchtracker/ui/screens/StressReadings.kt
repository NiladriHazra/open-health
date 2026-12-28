package dev.watchtracker.ui.screens

import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.formatTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

internal data class StressReadings(val hrv: TimedValue?, val hr: HrSample?) {
    fun variability(average: Double?): Pair<String, Double?> {
        val fallback = average?.takeIf { it.isFinite() && it > 0 }
        return if (hrv == null && fallback != null) "Avg HRV" to fallback else "Last HRV" to hrv?.value
    }
}

/** A daily aggregate has no observation time. Only label a timestamped sample as the last reading. */
internal fun latestStressReadings(
    day: LocalDate, zone: ZoneId, heartRate: List<HrSample>, hrv: List<TimedValue>, now: Instant,
): StressReadings {
    val start = day.atStartOfDay(zone).toInstant()
    val end = day.plusDays(1).atStartOfDay(zone).toInstant()
    fun included(time: Instant) = time >= start && time < end && time <= now
    return StressReadings(
        hrv.asSequence().filter { included(it.time) && it.value.isFinite() && it.value > 0 }.maxByOrNull { it.time },
        heartRate.asSequence().filter { included(it.time) && it.bpm > 0 }.maxByOrNull { it.time },
    )
}

internal fun DayMetrics.stressOverview(zone: ZoneId): String? {
    val series = stress ?: return null
    val current = date == LocalDate.now() && StressMath.nowLevel(series) != null
    val value = stressReading()?.takeIf { it.isFinite() } ?: return null
    val outOf100 = ((value / 3).toFloat() * 100).roundToInt().coerceIn(0, 100)
    val stamp = series.points.maxOfOrNull { it.time }?.formatTime(zone)
    val lead = if (current && stamp != null) "At $stamp your recent stress was $outOf100 out of 100."
        else "Your average stress was $outOf100 out of 100."
    val average = StressMath.awakeAverage(series)
    return when {
        current && average != null -> "$lead Your average outside sleep and workouts was ${oneDp(average)} on the chart’s 0–3 scale."
        else -> "$lead That’s ${oneDp(value)} on the chart’s 0–3 scale."
    }
}
