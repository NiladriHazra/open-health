package dev.watchtracker.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Turns raw watch data into daily scores.
 *
 * These are our own transparent estimates built from published ideas (Edwards TRIMP for
 * strain, personal-baseline deviation for recovery), not WHOOP's or Samsung's algorithms.
 */
object Scoring {
    const val MIN_BASELINE_NIGHTS = 4
    const val MAX_STRAIN = 21.0

    private const val BASELINE_DAYS = 30L

    /**
     * Larger = more training load needed to reach the same strain. Calibrated so an hour at 87% of
     * max lands around 15 (strenuous) and an ordinary day of living around 4 to 7.
     */
    private const val STRAIN_SCALE = 120.0

    /** Background HR is sampled every few minutes; don't let a gap count as a long effort. */
    private const val MAX_SAMPLE_GAP_MIN = 10.0

    fun buildDays(
        raw: RawHealthData,
        settings: UserSettings,
        today: LocalDate,
        days: Int,
    ): List<DayMetrics> {
        val zone = raw.zone
        val dates = (days - 1 downTo 0).map { today.minusDays(it.toLong()) }
        val hrByDate = raw.heartRate.sortedBy { it.time }.groupBy { it.time.localDate(zone) }
        val choices = settings.calculations
        val source = choices.temperatureSource
        val autoTemperature = source == TemperatureSource.AUTOMATIC
        // Keep the journal intact, including naps and the sleep context for stress samples.
        val nights = if (choices.includeManualNights) raw.sleep else raw.sleep.filterNot { it.manual == ManualSleepKind.PRIMARY }
        val sleepByDate = distinctSleep(nights).groupBy { it.end.localDate(zone) }

        val heartZones = settings.heartZones
        // First pass: everything that doesn't depend on other days.
        val partial = dates.map { date ->
            val dayHr = hrByDate[date].orEmpty()
            val sleep = summariseSleep(sleepByDate[date].orEmpty(), settings, zone)
            val (rhr, rhrEstimated) = restingHr(date, raw, sleep, hrByDate, zone, choices)
            val load = trainingLoad(dayHr, heartZones, rhr)
            val activity = raw.activity[date]

            DayMetrics(
                date = date,
                recovery = null,
                recoveryDetail = null,
                strain = if (dayHr.isEmpty()) null else strainFromTrimp(load.trimp),
                zoneMinutes = load.zoneMinutes,
                heartZones = heartZones,
                sleep = sleep,
                restingHr = rhr,
                restingHrEstimated = rhrEstimated,
                // Overnight only when there was a night: daytime RMSSD runs far lower than sleeping
                // RMSSD, so an afternoon reading must not stand in for the night recovery compares.
                hrv = reading(raw.hrv, date, sleep, zone, choices.hrvWindow,
                    overnightOnly = true, aggregation = choices.hrvAggregation),
                respiratoryRate = reading(raw.respiratoryRate, date, sleep, zone, choices.breathingWindow),
                spo2 = reading(raw.spo2, date, sleep, zone, choices.oxygenWindow),
                steps = activity?.steps,
                activeKcal = activity?.activeKcal,
                totalKcal = activity?.totalKcal,
                // Time-weighted: a workout's dense readings shouldn't outvote a day of sparse ones.
                avgHr = HrMath.timeWeightedAverage(dayHr),
                peakHr = dayHr.maxOfOrNull { it.bpm },
                hrSamples = dayHr,
                workouts = raw.workouts
                    .filter { it.start.localDate(zone) == date }
                    .sortedBy { it.start }
                    .map { summariseWorkout(it, dayHr, settings.maxHr) },
                stress = stress(dayHr, rhr, settings.maxHr, raw),
                skinTempDeltaC = if (autoTemperature || source == TemperatureSource.HEALTH_CONNECT)
                    reading(raw.skinTempDeltaC, date, sleep, zone, NightWindow.AUTOMATIC) else null,
                distanceM = activity?.distanceM,
            )
        }

        // Automatic retains the original order of Health Connect, Samsung, then OpenWatch.
        val direct = SamsungMerge.apply(partial, raw.samsung,
            includeTemperature = autoTemperature || source == TemperatureSource.SAMSUNG_HEALTH)
        val merged = if ((autoTemperature || source == TemperatureSource.OPENWATCH) && raw.watchSkinC.isNotEmpty()) {
            val watchSkin = watchSkinDeltas(partial, raw.watchSkinC)
            direct.map { day -> if (day.skinTempDeltaC != null) day else day.copy(skinTempDeltaC = watchSkin[day.date]) }
        } else direct

        // Second pass: recovery compares each night against the nights before it.
        val byDate = merged.associateBy { it.date }
        return merged.map { day -> day.withRecovery(byDate) }
    }

    private fun DayMetrics.withRecovery(byDate: Map<LocalDate, DayMetrics>): DayMetrics {
        if (restingHr == null && sleep == null && hrv == null) return this

        val history = (1..BASELINE_DAYS).mapNotNull { byDate[date.minusDays(it)] }
        val rhrHistory = history.mapNotNull { it.restingHr?.toDouble() }
        val hrvHistory = history.mapNotNull { it.hrv }

        val rhrScore = if (restingHr != null && rhrHistory.size >= 3) {
            (rhrHistory.average() - restingHr) / max(rhrHistory.stdDev(), 2.0)
        } else {
            0.0
        }
        val hrvScore = if (hrv != null && hrvHistory.size >= 3) {
            (hrv - hrvHistory.average()) / max(hrvHistory.stdDev(), 4.0)
        } else {
            null
        }
        val sleepScore = sleep?.let { ((it.performance - 85) / 15.0).coerceIn(-3.0, 1.0) } ?: 0.0

        // A very hard previous day nudges recovery down a little.
        val yesterdayStrain = byDate[date.minusDays(1)]?.strain ?: 0.0
        val strainPenalty = if (yesterdayStrain > 14) -(yesterdayStrain - 14) / 7 * 0.5 else 0.0

        val combined = if (hrvScore != null) {
            0.5 * hrvScore + 0.25 * rhrScore.coerceIn(-3.0, 3.0) + 0.25 * sleepScore
        } else {
            0.55 * rhrScore.coerceIn(-3.0, 3.0) + 0.45 * sleepScore
        } + strainPenalty

        val score = (100 * sigmoid(1.1 * combined + 0.35)).roundToInt().coerceIn(1, 99)
        return copy(
            recovery = score,
            recoveryDetail = RecoveryDetail(
                baselineRhr = rhrHistory.takeIf { it.isNotEmpty() }?.average(),
                baselineHrv = hrvHistory.takeIf { it.isNotEmpty() }?.average(),
                baselineNights = max(rhrHistory.size, hrvHistory.size),
                usedHrv = hrvScore != null,
            ),
        )
    }

    /**
     * One record per stretch of sleep. Samsung Health sometimes writes a night twice: once whole
     * and again as the pieces either side of a brief wake. Longest first, a session that mostly
     * overlaps one already kept is the same sleep and is dropped, so nothing counts twice.
     */
    fun distinctSleep(sessions: List<SleepSession>): List<SleepSession> {
        val kept = mutableListOf<SleepSession>()
        for (s in sessions.sortedByDescending { it.duration }) {
            val len = s.duration.toMillis().coerceAtLeast(1)
            val overlap = kept.sumOf { k ->
                (minOf(k.end.toEpochMilli(), s.end.toEpochMilli()) - maxOf(k.start.toEpochMilli(), s.start.toEpochMilli())).coerceAtLeast(0)
            }
            if (overlap < len / 2) kept += s
        }
        return kept.sortedBy { it.start }
    }

    private fun summariseSleep(
        sessions: List<SleepSession>,
        settings: UserSettings,
        zone: ZoneId,
    ): SleepSummary? {
        // Ignore naps that end in the evening; they belong to the day, not the night.
        val nights = sessions.filter { it.countsTowardNight(zone) }
        if (nights.isEmpty()) return null
        val main = nights.maxBy { it.duration }

        val totals = mutableMapOf<SleepStage, Duration>()
        var asleep = Duration.ZERO
        var inBed = Duration.ZERO
        for (session in nights) {
            inBed += session.duration
            if (session.stages.isEmpty()) {
                asleep += session.duration
                totals.merge(SleepStage.SLEEPING, session.duration) { a, b -> a.plus(b) }
            } else {
                for (span in session.stages) {
                    totals.merge(span.stage, span.duration) { a, b -> a.plus(b) }
                    if (span.stage != SleepStage.AWAKE) asleep += span.duration
                }
            }
        }

        val need = Duration.ofMinutes((settings.sleepNeedHours * 60).roundToInt().toLong())
        return SleepSummary(
            start = main.start,
            end = main.end,
            inBed = inBed,
            asleep = asleep,
            need = need,
            stageTotals = totals,
            stages = main.stages.sortedBy { it.start },
            efficiency = if (inBed.isZero) 0.0 else asleep.toMinutes().toDouble() / inBed.toMinutes(),
            performance = (100.0 * asleep.toMinutes() / need.toMinutes()).roundToInt().coerceIn(0, 100),
        )
    }

    /**
     * Prefers a resting-HR record from the source. Otherwise uses the lowest sustained
     * (5-sample rolling) HR while asleep, which is what most wearables report.
     */
    private fun restingHr(
        date: LocalDate,
        raw: RawHealthData,
        sleep: SleepSummary?,
        hrByDate: Map<LocalDate, List<HrSample>>,
        zone: ZoneId,
        choices: CalculationPreferences,
    ): Pair<Int?, Boolean> {
        if (choices.restingMethod != RestingHrMethod.ESTIMATED) {
            raw.restingHr.filter { it.time.localDate(zone) == date }
                .takeIf { it.isNotEmpty() }
                ?.let { records -> return records.map { it.value }.average().roundToInt() to false }
            if (choices.restingMethod == RestingHrMethod.RECORDED) return null to false
        }

        val sleepWindow = choices.restingWindow.interval(sleep) ?: return null to true
        val asleep = (hrByDate[date].orEmpty() + hrByDate[date.minusDays(1)].orEmpty())
            .filter { it.time in sleepWindow }
            .sortedBy { it.time }
            .map { it.bpm }
        if (asleep.isEmpty()) return null to true
        if (asleep.size < 5) return asleep.min() to true
        val lowest = asleep.windowed(5).minOf { it.average() }
        return lowest.roundToInt() to true
    }

    private class Load(val trimp: Double, val zoneMinutes: List<Double>)

    /**
     * Banister's TRIMP: every minute weighted by heart-rate reserve (how far above your own resting
     * rate toward your max), rising exponentially with effort. Sleep and sitting add almost
     * nothing, a walk adds a little, hard efforts add a lot, so a day without a workout still
     * reads as the light load it was rather than zero. Zone minutes are kept for the zone charts.
     */
    private fun trainingLoad(samples: List<HrSample>, zones: HeartZones, restingHr: Int? = null): Load {
        val maxHr = zones.maximum
        val zoneMinutes = DoubleArray(5)
        val rest = (restingHr ?: 60).coerceAtMost(maxHr - 20).toDouble()
        var trimp = 0.0
        samples.forEachIndexed { i, sample ->
            val next = samples.getOrNull(i + 1)
            val minutes = if (next == null) {
                1.0
            } else {
                (Duration.between(sample.time, next.time).seconds / 60.0).coerceIn(0.0, MAX_SAMPLE_GAP_MIN)
            }
            val reserve = ((sample.bpm - rest) / (maxHr - rest)).coerceIn(0.0, 1.1)
            if (reserve > 0) trimp += minutes * reserve * 0.64 * exp(1.92 * reserve)
            val zone = zones.index(sample.bpm) ?: return@forEachIndexed
            zoneMinutes[zone] += minutes
        }
        return Load(trimp, zoneMinutes.toList())
    }

    /** 0-based zone index (zone 1 = 50-60% of max), or null below zone 1. */
    fun hrZone(bpm: Int, maxHr: Int): Int? {
        if (maxHr <= 0) return null
        return HeartZones.maximum(maxHr).index(bpm)
    }

    private fun strainFromTrimp(trimp: Double): Double {
        val strain = MAX_STRAIN * (1 - exp(-trimp / STRAIN_SCALE))
        return (strain * 10).roundToInt() / 10.0
    }

    /**
     * Heart-rate elevation above rest while awake and not exercising, mapped to 0–3.
     * Movement raises it too, so it reads as "load on the nervous system", not emotion alone.
     */
    private fun stress(dayHr: List<HrSample>, restingHr: Int?, maxHr: Int, raw: RawHealthData): StressSummary? {
        if (dayHr.size < 6) return null
        val rest = (restingHr ?: 60).toDouble()
        val sleeps = raw.sleep.map { it.start to it.end }
        val workouts = raw.workouts.map { it.start.minusSeconds(600) to it.end.plusSeconds(600) }
        val range = max(0.55 * (maxHr - rest), 20.0)

        val points = dayHr.map { s ->
            val context = when {
                sleeps.any { (from, to) -> s.time in from..to } -> StressContext.SLEEP
                workouts.any { (from, to) -> s.time in from..to } -> StressContext.ACTIVITY
                else -> StressContext.OTHER
            }
            StressPoint(s.time, ((s.bpm - rest) / range * 3).coerceIn(0.0, 3.0), context)
        }
        val minutes = StressContext.entries.associateWith { StressLevel.entries.associateWith { 0.0 }.toMutableMap() }
        points.forEachIndexed { i, p ->
            val next = points.getOrNull(i + 1)
            val gap = if (next == null) 1.0 else (Duration.between(p.time, next.time).seconds / 60.0).coerceIn(0.0, MAX_SAMPLE_GAP_MIN)
            minutes.getValue(p.context).merge(StressLevel.of(p.level), gap) { a, b -> a + b }
        }

        val awake = points.filter { it.context == StressContext.OTHER }
        if (awake.size < 3) return null

        // Longest run of consecutive high readings (gaps up to 15 min still count as one run).
        var best: Pair<Instant, Duration>? = null
        var runStart: Instant? = null
        var runEnd: Instant? = null
        for (p in awake) {
            val high = StressLevel.of(p.level) == StressLevel.HIGH
            val continues = runEnd != null && Duration.between(runEnd, p.time) <= Duration.ofMinutes(15)
            if (high && continues) {
                runEnd = p.time
            } else if (high) {
                runStart = p.time
                runEnd = p.time
            } else {
                runStart = null
                runEnd = null
            }
            if (runStart != null && runEnd != null) {
                val length = Duration.between(runStart, runEnd).plusMinutes(1)
                if (best == null || length > best.second) best = runStart to length
            }
        }

        return StressSummary(points, awake.map { it.level }.average(), minutes, best)
    }

    private fun summariseWorkout(workout: Workout, dayHr: List<HrSample>, maxHr: Int): WorkoutSummary {
        val samples = dayHr.filter { it.time >= workout.start && it.time <= workout.end }
        return WorkoutSummary(
            start = workout.start,
            end = workout.end,
            type = workout.type,
            title = workout.title,
            avgHr = samples.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt(),
            maxHr = samples.maxOfOrNull { it.bpm },
            strain = samples.takeIf { it.isNotEmpty() }?.let { strainFromTrimp(trainingLoad(it, HeartZones.maximum(maxHr)).trimp) },
            source = workout,
        )
    }

    /**
     * Watch skin temperature as a deviation: each night's mean inside its sleep window minus the
     * mean of up to 30 earlier nights, once there are at least 3 of them.
     */
    internal fun watchSkinDeltas(days: List<DayMetrics>, samples: List<TimedValue>): Map<LocalDate, Double> {
        if (samples.isEmpty()) return emptyMap()
        val nights = days.sortedBy { it.date }.mapNotNull { day ->
            val sleep = day.sleep ?: return@mapNotNull null
            val from = sleep.start.minusSeconds(1800)
            val to = sleep.end.plusSeconds(1800)
            samples.filter { it.time in from..to }.takeIf { it.isNotEmpty() }?.let { s -> day.date to s.map { it.value }.average() }
        }
        return nights.mapIndexedNotNull { i, (date, temp) ->
            val earlier = nights.subList(0, i).map { it.second }.takeLast(30)
            if (earlier.size < SamsungMerge.MIN_BASELINE_NIGHTS) null else date to temp - earlier.average()
        }.toMap()
    }

    /** Strict windows stop at wake-up. Keep both inclusive margins for existing automatic scores. */
    private fun NightWindow.interval(sleep: SleepSummary?): ClosedRange<Instant>? {
        sleep ?: return null
        return when (this) {
            NightWindow.AUTOMATIC -> sleep.start.minusSeconds(1800)..sleep.end.plusSeconds(1800)
            NightWindow.SESSION -> sleep.start..sleep.end.minusNanos(1)
            NightWindow.LAST_HOUR -> maxOf(sleep.start, sleep.end.minusSeconds(3600))..sleep.end.minusNanos(1)
        }
    }

    private fun reading(
        values: List<TimedValue>,
        date: LocalDate,
        sleep: SleepSummary?,
        zone: ZoneId,
        window: NightWindow,
        overnightOnly: Boolean = false,
        aggregation: HrvAggregation = HrvAggregation.AVERAGE,
    ): Double? {
        if (values.isEmpty()) return null
        val interval = window.interval(sleep)
        val overnight = interval?.let { range -> values.filter { it.time in range } }.orEmpty()
        val selected = when {
            overnight.isNotEmpty() -> overnight
            window != NightWindow.AUTOMATIC || (overnightOnly && sleep != null) -> return null
            else -> values.filter { it.time.localDate(zone) == date }
        }
        if (selected.isEmpty()) return null
        val samples = selected.map { it.value }
        if (aggregation == HrvAggregation.AVERAGE) return samples.average()
        val sorted = samples.sorted()
        return (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2
    }

    private fun sigmoid(x: Double) = 1 / (1 + exp(-x))

    private fun List<Double>.stdDev(): Double {
        if (size < 2) return 0.0
        val mean = average()
        return sqrt(sumOf { (it - mean) * (it - mean) } / (size - 1))
    }

    private fun Instant.localDate(zone: ZoneId): LocalDate = atZone(zone).toLocalDate()
}
