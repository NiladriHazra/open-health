package dev.watchtracker.domain.workout

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** Routine building helpers: how long it takes, what it trains and the ready-made starts. */
object RoutineMath {
    /** Seconds one working set takes, before rest. */
    private const val SET_SEC = 40
    /** Walking over, loading and a warm-up set per exercise. */
    private const val SETUP_SEC = 90

    /** Rough session length in minutes: work, the planned rest between sets, and set-up per exercise. */
    fun estimateMinutes(items: List<RoutineExercise>): Int {
        if (items.isEmpty()) return 0
        val work = items.sumOf { item ->
            val seconds = if (ExerciseLibrary.find(item.exerciseId)?.measure == Measure.SECONDS)
                (0 until item.sets).sumOf { item.target(it).reps.toLong() }
            else item.sets * SET_SEC.toLong()
            seconds + SETUP_SEC
        }
        val individualRest = items.filter { it.supersetId == null }.sumOf { exercise -> (0 until exercise.sets - 1).sumOf(exercise::restAfter) }
        val roundRest = items.filter { it.supersetId != null }.groupBy { it.supersetId }.values.sumOf { group ->
            (1 until group.maxOf { it.sets }).sumOf { round -> group.last { it.sets >= round }.restAfter(round - 1) }
        }
        val sec = work + individualRest + roundRest
        return (sec / 60.0).roundToInt().coerceAtLeast(1)
    }

    /** Working sets per muscle group, primary muscle only, biggest first. */
    fun setsByGroup(items: List<RoutineExercise>): List<Pair<MuscleGroup, Int>> =
        items.mapNotNull { e -> ExerciseLibrary.find(e.exerciseId)?.let { it.group to e.sets } }
            .groupBy({ it.first }, { it.second })
            .map { (g, s) -> g to s.sum() }
            .sortedByDescending { it.second }

    /** The quick-start templates offered when building a routine. */
    val templates: List<TrainingSplit> = listOf(
        TrainingSplit.PUSH, TrainingSplit.PULL, TrainingSplit.LEGS, TrainingSplit.UPPER, TrainingSplit.LOWER, TrainingSplit.FULL,
    )

    /** A template's exercises, picked from the library: compounds first, sensible sets and rest. */
    fun template(split: TrainingSplit): List<RoutineExercise> =
        QuickPlans.build(split, 60, null).asRoutine()

    /** Rest steps offered by the stepper, in seconds. */
    val restSteps: List<Int> = listOf(30, 45, 60, 75, 90, 120, 150, 180, 240, 300)

    fun nextRest(current: Int, up: Boolean): Int {
        val i = restSteps.indexOfFirst { it >= current }.let { if (it < 0) restSteps.lastIndex else it }
        val exact = restSteps.getOrNull(i) == current
        return when {
            up -> restSteps[(if (exact) i + 1 else i).coerceAtMost(restSteps.lastIndex)]
            else -> restSteps[(i - 1).coerceAtLeast(0)]
        }
    }
}

/** Training days across strength and cardio, for the consistency calendar and streaks. */
object TrainingCalendar {
    data class Day(val strength: Int, val cardio: Int) {
        val total: Int get() = strength + cardio
    }

    fun days(strength: List<StrengthSession>, cardio: List<CardioSession>, zone: ZoneId): Map<LocalDate, Day> {
        val out = mutableMapOf<LocalDate, Day>()
        strength.forEach { s -> out.merge(s.start.atZone(zone).toLocalDate(), Day(1, 0)) { a, b -> Day(a.strength + b.strength, a.cardio + b.cardio) } }
        cardio.forEach { s -> out.merge(s.start.atZone(zone).toLocalDate(), Day(0, 1)) { a, b -> Day(a.strength + b.strength, a.cardio + b.cardio) } }
        return out
    }

    private fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Weeks in a row with at least one session, counting back from this week. This week only
     * breaks the streak once it's over, so a Monday without training yet doesn't reset it.
     */
    fun weekStreak(days: Set<LocalDate>, today: LocalDate): Int {
        val weeks = days.map(::monday).toSet()
        var week = monday(today)
        if (week !in weeks) week = week.minusWeeks(1)
        var n = 0
        while (week in weeks) { n++; week = week.minusWeeks(1) }
        return n
    }

    /** Usual sessions a week over the four weeks before this one, at least 2 and 3 with no history. */
    fun weeklyTarget(dates: List<LocalDate>, today: LocalDate): Int {
        val thisMonday = monday(today)
        val from = thisMonday.minusWeeks(4)
        val past = dates.count { !it.isBefore(from) && it.isBefore(thisMonday) }
        if (past == 0) return 3
        return (past / 4.0).roundToInt().coerceIn(2, 7)
    }
}

/** Cardio fitness signals from runs and rides that carry heart rate. */
object CardioFitness {
    /**
     * VO2 max estimated from one steady run: the oxygen cost of the pace (ACSM running equation,
     * 0.2 ml/kg/min per m/min plus 3.5 at rest) divided by the share of max it took, read from the
     * share of max heart rate (Swain: %HRmax = 0.64 x %VO2max + 37). Only runs of 10 minutes or
     * more, over 1 km and above 60% of max heart rate, where the relation holds.
     */
    fun estimateVo2Max(s: CardioSession, maxHr: Int): Double? {
        if (s.type != CardioType.RUN || maxHr <= 0) return null
        val hr = s.avgHr ?: return null
        val minutes = s.duration.seconds / 60.0
        if (minutes < 10 || s.totalDistanceM < 1000) return null
        val pctHr = hr * 100.0 / maxHr
        if (pctHr < 60 || pctHr > 100) return null
        val metresPerMin = s.totalDistanceM / minutes
        val vo2AtPace = 0.2 * metresPerMin + 3.5
        val pctVo2 = (pctHr - 37) / 0.64 / 100.0
        if (pctVo2 <= 0.3) return null
        return (vo2AtPace / pctVo2).takeIf { it in 20.0..85.0 }
    }

    /** Metres covered per heartbeat: goes up as the same effort carries you further. */
    fun metresPerBeat(s: CardioSession): Double? {
        val hr = s.avgHr ?: return null
        val minutes = s.duration.seconds / 60.0
        if (minutes < 5 || s.totalDistanceM < 500 || hr <= 0) return null
        return s.totalDistanceM / minutes / hr
    }

    fun timeInZones(hr: List<HrPoint>, maxHr: Int, end: Instant? = null): DoubleArray =
        timeInZones(hr, dev.watchtracker.domain.HeartZones.maximum(maxHr), end)

    /** Seconds in the five configured zones. Below the first boundary adds no time. */
    fun timeInZones(hr: List<HrPoint>, zones: dev.watchtracker.domain.HeartZones, end: Instant? = null): DoubleArray {
        val out = DoubleArray(5)
        if (hr.size < 2 || zones.maximum <= 0) return out
        val sorted = hr.sortedBy { it.time }
        for (i in sorted.indices) {
            val next = sorted.getOrNull(i + 1)?.time ?: end ?: continue
            // A gap longer than two minutes is the strap dropping out, not time in a zone.
            val sec = Duration.between(sorted[i].time, next).seconds.toDouble().coerceIn(0.0, 120.0)
            val z = zones.index(sorted[i].bpm) ?: continue
            out[z] += sec
        }
        return out
    }

    /** Kilometres per ISO week, keyed by the week's Monday. */
    fun weeklyKm(sessions: List<CardioSession>, zone: ZoneId): Map<LocalDate, Double> =
        sessions.groupBy { it.start.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
            .mapValues { (_, list) -> list.sumOf { it.totalDistanceM } / 1000.0 }

    /** Heart rate over time, bucketed to at most [maxPoints] averages for a light chart. */
    fun hrCurve(hr: List<HrPoint>, start: Instant, maxPoints: Int = 120): List<Pair<Double, Int>> {
        if (hr.size < 2) return emptyList()
        val sorted = hr.sortedBy { it.time }
        val step = (sorted.size / maxPoints).coerceAtLeast(1)
        return sorted.chunked(step).map { c -> Duration.between(start, c.first().time).seconds / 60.0 to c.map { it.bpm }.average().roundToInt() }
    }

    /** Pace (s/km) per stretch of [stepM] along the route, for the pace chart; GPS spikes are dropped. */
    fun paceCurve(route: List<RoutePoint>, stepM: Double = 200.0): List<Pair<Double, Double>> {
        if (route.size < 3) return emptyList()
        val cum = RouteMath.cumulative(route)
        val out = mutableListOf<Pair<Double, Double>>()
        var from = 0
        for (i in 1 until route.size) {
            if (cum[i] - cum[from] >= stepM) {
                val sec = Duration.between(route[from].time, route[i].time).toMillis() / 1000.0
                val pace = sec / ((cum[i] - cum[from]) / 1000.0)
                if (pace in 120.0..1800.0) out += cum[i] / 1000.0 to pace
                from = i
            }
        }
        return out
    }
}
