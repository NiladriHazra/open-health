package dev.watchtracker.domain.workout

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal enum class StrengthMeasure(val label: String, val unit: String) {
    VOLUME("Total volume", "kg"), FREQUENCY("Workout frequency", "sessions"), LOAD("Muscular load", "sets"),
}

/** A session counts once per primary group. The existing hard-set metric also includes secondary work. */
internal fun strengthGroups(sessions: List<StrengthSession>, measure: StrengthMeasure): Map<MuscleGroup, Double> {
    if (measure == StrengthMeasure.LOAD) return StrengthMath.setsByGroup(sessions)
    val groups = mutableMapOf<MuscleGroup, Double>()
    for (session in sessions) {
        val seen = mutableSetOf<MuscleGroup>()
        for (set in session.workSets) {
            val group = ExerciseLibrary.find(set.exerciseId)?.group ?: continue
            if (measure == StrengthMeasure.VOLUME) groups.merge(group, set.volumeKg, Double::plus)
            else if (seen.add(group)) groups.merge(group, 1.0, Double::plus)
        }
    }
    return groups
}

/** Volume is cumulative within the selected dates. Unweighted exercises use reps or seconds. */
internal fun strengthSeries(
    sessions: List<StrengthSession>, exerciseId: String?, zone: ZoneId,
): List<Pair<LocalDate, Double>> {
    val weighted = exerciseId == null || ExerciseLibrary.find(exerciseId)?.measure == Measure.WEIGHT_REPS
    val days = sortedMapOf<LocalDate, Double>()
    for (session in sessions) {
        val sets = session.workSets.filter { exerciseId == null || it.exerciseId == exerciseId }
        if (sets.isEmpty()) continue
        val value = if (weighted) sets.sumOf { it.volumeKg } else sets.sumOf { it.reps.toDouble() }
        days.merge(session.start.atZone(zone).toLocalDate(), value, Double::plus)
    }
    var total = 0.0
    return days.map { (date, value) -> total += value; date to total }
}

internal fun previousWorkout(sessions: List<StrengthSession>, exerciseId: String, before: Instant): StrengthSession? =
    sessions.asSequence().filter { it.start < before && it.sets.any { row -> row.done && row.exerciseId == exerciseId } }
        .maxByOrNull { it.start }

internal data class CardioZoneTime(val date: LocalDate, val type: CardioType, val seconds: List<Double>)

internal fun zoneHistory(sessions: List<CardioSession>, maxHr: Int, zone: ZoneId): List<CardioZoneTime> =
    zoneHistory(sessions, dev.watchtracker.domain.HeartZones.maximum(maxHr), zone)

internal fun zoneHistory(sessions: List<CardioSession>, zones: dev.watchtracker.domain.HeartZones, zone: ZoneId): List<CardioZoneTime> =
    sessions.mapNotNull { session ->
        val times = CardioFitness.timeInZones(session.heartRate, zones, session.end)
        if (times.sum() > 0) CardioZoneTime(session.start.atZone(zone).toLocalDate(), session.type, times.toList()) else null
    }.sortedBy { it.date }

internal fun List<CardioZoneTime>.zoneTotals() = DoubleArray(5) { i -> sumOf { it.seconds[i] } }

internal fun dailyReadings(series: List<Pair<Instant, Double>>, zone: ZoneId): List<Pair<LocalDate, Double>> =
    series.filter { it.second.isFinite() && it.second > 0 }.sortedBy { it.first }
        .associate { it.first.atZone(zone).toLocalDate() to it.second }.toList()

/** Input is the selected period from dailyReadings, in date order, with a single source. */
internal class OxygenDistribution(val readings: List<Pair<LocalDate, Double>>) {
    val low = readings.minBy { it.second }
    val high = readings.maxBy { it.second }
    val latest = readings.last()
    val average = readings.map { it.second }.average()

    fun position(value: Double): Float? {
        val span = high.second - low.second
        if (span <= 0.0) return null
        return ((value - low.second) / span).toFloat().coerceIn(0f, 1f)
    }
}
