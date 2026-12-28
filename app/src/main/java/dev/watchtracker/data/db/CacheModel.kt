package dev.watchtracker.data.db

import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.data.SourceMetric
import dev.watchtracker.data.hasExternalNutrition
import dev.watchtracker.domain.BloodPressure
import dev.watchtracker.domain.DailyActivity
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.RoutePoint
import dev.watchtracker.domain.RouteStatus
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SourceCategory
import dev.watchtracker.domain.StageSpan
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.domain.Workout
import dev.watchtracker.domain.WorkoutLap
import dev.watchtracker.domain.WorkoutSegment
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Packs sleep stages into one short string ("offsetSec,durationSec,stageOrdinal;…" relative to
 * the session start) so reading a night costs a split, not a JSON parse or a join.
 */
object StageCodec {
    fun encode(sessionStart: Instant, stages: List<StageSpan>): String = buildString {
        stages.forEachIndexed { i, s ->
            if (i > 0) append(';')
            append(s.start.epochSecond - sessionStart.epochSecond).append(',')
            append(s.end.epochSecond - s.start.epochSecond).append(',')
            append(s.stage.ordinal)
        }
    }

    fun decode(sessionStartMs: Long, packed: String): List<StageSpan> {
        if (packed.isEmpty()) return emptyList()
        val base = sessionStartMs / 1000
        val stages = SleepStage.entries
        val out = ArrayList<StageSpan>(packed.count { it == ';' } + 1)
        var i = 0
        while (i < packed.length) {
            val c1 = packed.indexOf(',', i)
            val c2 = packed.indexOf(',', c1 + 1)
            var end = packed.indexOf(';', c2 + 1)
            if (end < 0) end = packed.length
            val start = base + packed.substring(i, c1).toLong()
            val duration = packed.substring(c1 + 1, c2).toLong()
            val stage = stages.getOrElse(packed.substring(c2 + 1, end).toInt()) { SleepStage.SLEEPING }
            out += StageSpan(Instant.ofEpochSecond(start), Instant.ofEpochSecond(start + duration), stage)
            i = end + 1
        }
        return out
    }
}

/**
 * Packs workout laps, segments and GPS routes into short strings, offsets in seconds from the
 * workout start, so the cache stays one row per workout.
 */
object WorkoutCodec {
    fun encodeLaps(start: Instant, laps: List<WorkoutLap>): String = laps.joinToString(";") {
        "${it.start.epochSecond - start.epochSecond},${it.end.epochSecond - start.epochSecond},${it.distanceM ?: ""}"
    }

    fun decodeLaps(startMs: Long, packed: String): List<WorkoutLap> = rows(packed).map { f ->
        WorkoutLap(at(startMs, f[0]), at(startMs, f[1]), f.getOrNull(2)?.toDoubleOrNull())
    }

    fun encodeSegments(start: Instant, segments: List<WorkoutSegment>): String = segments.joinToString(";") {
        "${it.start.epochSecond - start.epochSecond},${it.end.epochSecond - start.epochSecond},${it.type.replace(separators, " ")},${it.repetitions}"
    }

    fun decodeSegments(startMs: Long, packed: String): List<WorkoutSegment> = rows(packed).map { f ->
        WorkoutSegment(at(startMs, f[0]), at(startMs, f[1]), f[2], f.getOrNull(3)?.toIntOrNull() ?: 0)
    }

    fun encodeRoute(start: Instant, points: List<RoutePoint>): String = buildString {
        points.forEachIndexed { i, p ->
            if (i > 0) append(';')
            append(p.time.epochSecond - start.epochSecond).append(',')
            append(p.latitude).append(',').append(p.longitude).append(',')
            p.altitudeM?.let { append(it) }
        }
    }

    fun decodeRoute(startMs: Long, packed: String): List<RoutePoint> = rows(packed).map { f ->
        RoutePoint(at(startMs, f[0]), f[1].toDouble(), f[2].toDouble(), f.getOrNull(3)?.toDoubleOrNull())
    }

    private val separators = Regex("[;,]")

    private fun rows(packed: String): List<List<String>> =
        if (packed.isEmpty()) emptyList() else packed.split(';').map { it.split(',') }

    private fun at(startMs: Long, offsetSec: String): Instant = Instant.ofEpochMilli(startMs).plusSeconds(offsetSec.toLong())
}

/** One Health Connect record flattened for the cache. */
sealed interface CachedRecord {
    val id: String

    data class HeartRate(override val id: String, val samples: List<HrSampleEntity>) : CachedRecord
    data class Sleep(val entity: SleepEntity) : CachedRecord {
        override val id: String get() = entity.id
    }
    data class Exercise(val entity: WorkoutEntity, val route: RouteEntity? = null) : CachedRecord {
        override val id: String get() = entity.id
    }
    data class Point(val entity: PointEntity) : CachedRecord {
        override val id: String get() = entity.id
    }
    data class Interval(val entity: IntervalEntity) : CachedRecord {
        override val id: String get() = entity.id
    }
    data class Series(override val id: String, val samples: List<SeriesEntity>) : CachedRecord
}

/** Net effect of a run of upserts and deletions, ready to write in one transaction. */
data class RecordBatch(
    /** Heart-rate records to replace wholesale (all of a record's old samples are dropped first). */
    val heartRate: Map<String, List<HrSampleEntity>> = emptyMap(),
    val sleep: Map<String, SleepEntity> = emptyMap(),
    val workouts: Map<String, WorkoutEntity> = emptyMap(),
    val routes: Map<String, RouteEntity> = emptyMap(),
    val points: Map<String, PointEntity> = emptyMap(),
    val intervals: Map<String, IntervalEntity> = emptyMap(),
    /** Series records to replace wholesale, like heart rate. */
    val series: Map<String, List<SeriesEntity>> = emptyMap(),
    val deletedIds: Set<String> = emptySet(),
) {
    val isEmpty: Boolean
        get() = heartRate.isEmpty() && sleep.isEmpty() && workouts.isEmpty() && points.isEmpty() &&
            intervals.isEmpty() && series.isEmpty() && deletedIds.isEmpty()

    val size: Int
        get() = heartRate.size + sleep.size + workouts.size + points.size + intervals.size + series.size + deletedIds.size
}

/**
 * Folds an ordered stream of changes into a [RecordBatch]: the last word on each record id wins,
 * so an upsert after a deletion restores the record and a deletion after an upsert removes it.
 */
class ChangeAccumulator {
    private val heartRate = LinkedHashMap<String, List<HrSampleEntity>>()
    private val sleep = LinkedHashMap<String, SleepEntity>()
    private val workouts = LinkedHashMap<String, WorkoutEntity>()
    private val routes = LinkedHashMap<String, RouteEntity>()
    private val points = LinkedHashMap<String, PointEntity>()
    private val intervals = LinkedHashMap<String, IntervalEntity>()
    private val series = LinkedHashMap<String, List<SeriesEntity>>()
    private val deleted = LinkedHashSet<String>()

    fun upsert(record: CachedRecord) {
        deleted -= record.id
        when (record) {
            is CachedRecord.HeartRate -> heartRate[record.id] = record.samples
            is CachedRecord.Sleep -> sleep[record.id] = record.entity
            is CachedRecord.Exercise -> {
                workouts[record.id] = record.entity
                if (record.route != null) routes[record.id] = record.route else routes -= record.id
            }
            is CachedRecord.Point -> points[record.id] = record.entity
            is CachedRecord.Interval -> intervals[record.id] = record.entity
            is CachedRecord.Series -> series[record.id] = record.samples
        }
    }

    fun delete(id: String) {
        heartRate -= id
        sleep -= id
        workouts -= id
        routes -= id
        points -= id
        intervals -= id
        series -= id
        deleted += id
    }

    fun build() = RecordBatch(
        heartRate.toMap(), sleep.toMap(), workouts.toMap(), routes.toMap(), points.toMap(), intervals.toMap(), series.toMap(), deleted.toSet(),
    )
}

/**
 * Turns cached rows back into the exact [RawHealthData] shape the scoring code expects, choosing
 * between apps with [SourcePolicy.Policy] so the same measurement is never counted twice:
 * - Samples and readings (heart rate, HRV, vitals, body composition) and daily totals: per day,
 *   only the highest-ranked app that has data for that day.
 * - Sleep sessions and workouts: overlapping sessions from different apps are the same event, so
 *   the higher-ranked app's copy wins; sessions that don't overlap all count.
 */
object CacheAssembler {
    fun assemble(
        zone: ZoneId,
        heartRate: List<HrSampleEntity>,
        sleep: List<SleepEntity>,
        workouts: List<WorkoutEntity>,
        points: List<PointEntity>,
        activity: List<DailyActivityEntity>,
        missingTypes: Set<String>,
        originsWithData: Set<String>,
        intervals: List<IntervalEntity> = emptyList(),
        series: List<SeriesEntity> = emptyList(),
        policy: SourcePolicy.Policy = SourcePolicy.Policy(),
        originsByCategory: Map<SourceCategory, Set<String>> = emptyMap(),
        now: Long = System.currentTimeMillis(),
    ): RawHealthData {
        fun day(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()

        // Heart rate: per day, the best app. Rows arrive ordered by time; keep the first sample at each instant.
        val hrRows = pickPerDay(heartRate, SourceCategory.HEART, policy.forMetric(SourceMetric.HEART), { day(it.timeMs) }, { it.origin })
        val hr = ArrayList<HrSample>(hrRows.size)
        var lastTime = Long.MIN_VALUE
        for (row in hrRows) {
            if (row.timeMs == lastTime) continue
            hr += HrSample(Instant.ofEpochMilli(row.timeMs), row.bpm)
            lastTime = row.timeMs
        }

        val byKind = points.groupBy { it.kind }
        fun kindRows(kind: PointKind): List<PointEntity> =
            pickPerDay(byKind[kind].orEmpty(), categoryOf(kind), policy.forMetric(SourceMetric.valueOf(kind.name)), { day(it.timeMs) }, { it.origin })
        fun values(kind: PointKind): List<TimedValue> = kindRows(kind).map { TimedValue(Instant.ofEpochMilli(it.timeMs), it.value) }

        val sessions = dedupeSessions(sleep, SourceCategory.SLEEP, policy.forMetric(SourceMetric.SLEEP), { it.startMs }, { it.endMs }, { it.origin })
            .map { SleepSession(Instant.ofEpochMilli(it.startMs), Instant.ofEpochMilli(it.endMs), StageCodec.decode(it.startMs, it.stages)) }

        val intervalsByOrigin = intervals.groupBy { it.origin }
        val seriesByOrigin = series.groupBy { it.origin }
        val workoutPolicy = policy.forMetric(SourceMetric.WORKOUTS)
        val exercise = dedupeSessions(workouts, SourceCategory.WORKOUTS, workoutPolicy, { it.startMs }, { it.endMs }, { it.origin })
            .map { w -> enrich(w, intervalsByOrigin, seriesByOrigin, workoutPolicy) }

        return RawHealthData(
            zone = zone,
            heartRate = hr,
            restingHr = values(PointKind.RHR),
            hrv = values(PointKind.HRV),
            sleep = sessions,
            workouts = exercise,
            spo2 = values(PointKind.SPO2),
            respiratoryRate = values(PointKind.RESP),
            activity = dailyTotals(activity, policy, measuredTotalDays(intervals, zone, now)),
            missingTypes = missingTypes,
            originsWithData = originsWithData,
            weightKg = values(PointKind.WEIGHT),
            bodyFatPct = values(PointKind.BODY_FAT),
            leanMassKg = values(PointKind.LEAN_MASS),
            boneMassKg = values(PointKind.BONE_MASS),
            bodyWaterKg = values(PointKind.BODY_WATER),
            bmrKcal = values(PointKind.BMR),
            heightM = values(PointKind.HEIGHT),
            vo2max = values(PointKind.VO2MAX),
            skinTempDeltaC = values(PointKind.SKIN_TEMP),
            bloodPressure = kindRows(PointKind.BLOOD_PRESSURE).mapNotNull { p ->
                p.value2?.let { BloodPressure(Instant.ofEpochMilli(p.timeMs), p.value, it) }
            },
            // A partial sync retains old point rows even after a read grant is revoked.
            bloodGlucose = if ("Blood glucose" in missingTypes) emptyList() else values(PointKind.GLUCOSE),
            originsByCategory = originsByCategory,
        )
    }

    /**
     * Days (epoch day to origin) whose total-calories figure that app really measured: its own
     * total-calories records cover at least half of the day (of the elapsed part, for today).
     * Records written only around workouts don't make a day total.
     */
    fun measuredTotalDays(intervals: List<IntervalEntity>, zone: ZoneId, now: Long): Set<Pair<Long, String>> {
        val covered = HashMap<Pair<Long, String>, Long>()
        for ((origin, rows) in intervals.filter { it.kind == IntervalKind.TOTAL_KCAL && it.endMs > it.startMs }.groupBy { it.origin }) {
            // Merge overlaps first so a record written twice can't cover a day twice.
            val merged = ArrayList<LongArray>()
            for (r in rows.sortedBy { it.startMs }) {
                val last = merged.lastOrNull()
                if (last != null && r.startMs <= last[1]) last[1] = maxOf(last[1], r.endMs) else merged += longArrayOf(r.startMs, r.endMs)
            }
            for ((start, end) in merged.map { it[0] to it[1] }) {
                var day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
                while (true) {
                    val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
                    if (dayStart >= end) break
                    val dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val part = minOf(end, dayEnd) - maxOf(start, dayStart)
                    if (part > 0) covered.merge(day.toEpochDay() to origin, part, Long::plus)
                    day = day.plusDays(1)
                }
            }
        }
        return covered.filter { (key, ms) ->
            val day = LocalDate.ofEpochDay(key.first)
            val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val elapsed = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now) - dayStart
            elapsed > 0 && ms * 2 >= elapsed
        }.keys
    }

    fun categoryOf(kind: PointKind): SourceCategory = when (kind) {
        PointKind.RHR, PointKind.HRV -> SourceCategory.HEART
        PointKind.WEIGHT, PointKind.BODY_FAT, PointKind.LEAN_MASS, PointKind.BONE_MASS,
        PointKind.BODY_WATER, PointKind.BMR, PointKind.HEIGHT -> SourceCategory.BODY
        PointKind.SPO2, PointKind.RESP, PointKind.VO2MAX, PointKind.SKIN_TEMP,
        PointKind.BLOOD_PRESSURE, PointKind.GLUCOSE -> SourceCategory.VITALS
    }

    /** For each day, keeps only rows from the best-ranked allowed app that has rows that day. Order is preserved. */
    fun <T> pickPerDay(
        rows: List<T>,
        category: SourceCategory,
        policy: SourcePolicy.Policy,
        day: (T) -> Long,
        origin: (T) -> String,
    ): List<T> {
        if (rows.isEmpty()) return rows
        val best = HashMap<Long, String>()
        val bestRank = HashMap<Long, Int>()
        for (row in rows) {
            val o = origin(row)
            if (!policy.allows(o)) continue
            val d = day(row)
            val r = policy.rank(category, o)
            val current = bestRank[d]
            if (current == null || r < current || (r == current && o < best.getValue(d))) {
                bestRank[d] = r
                best[d] = o
            }
        }
        // Fast path: one app everywhere means nothing to filter.
        val winners = best.values.toSet()
        if (winners.size == 1) {
            val only = winners.first()
            if (rows.all { origin(it) == only }) return rows
        }
        return rows.filter { best[day(it)] == origin(it) }
    }

    /**
     * Keeps every session, except that when sessions from different apps overlap by more than half
     * of the shorter one, only the best-ranked app's copy survives. Result is ordered by start.
     */
    fun <T> dedupeSessions(
        sessions: List<T>,
        category: SourceCategory,
        policy: SourcePolicy.Policy,
        start: (T) -> Long,
        end: (T) -> Long,
        origin: (T) -> String,
    ): List<T> {
        val candidates = sessions.filter { policy.allows(origin(it)) }
        if (candidates.map(origin).distinct().size <= 1) return candidates.sortedBy(start)
        val ordered = candidates.sortedWith(compareBy<T>({ policy.rank(category, origin(it)) }, { -(end(it) - start(it)) }))
        val kept = ArrayList<T>()
        for (c in ordered) {
            val clash = kept.any { k ->
                if (origin(k) == origin(c)) return@any false
                val overlap = minOf(end(k), end(c)) - maxOf(start(k), start(c))
                overlap > 0 && overlap * 2 > minOf(end(k) - start(k), end(c) - start(c))
            }
            if (!clash) kept += c
        }
        return kept.sortedBy(start)
    }

    /**
     * Picks one source per metric per day. Nutrition macros stay with the calorie source.
     *
     * Health Connect's total-calories aggregate is never empty: where an app wrote nothing it fills
     * in a resting (BMR) estimate, from default body measurements when there are none. So an app
     * that recorded nothing still gets a "total" every day (1,565 kcal on every one of 397 days in
     * a real cache). A day's total therefore only counts when that app's own total-calories
     * records cover the day ([measuredTotals], epoch day to origin), and an estimated total never
     * makes an app the day's activity source.
     */
    fun dailyTotals(
        rows: List<DailyActivityEntity>,
        policy: SourcePolicy.Policy,
        measuredTotals: Set<Pair<Long, String>> = emptySet(),
    ): Map<LocalDate, DailyActivity> {
        val out = LinkedHashMap<LocalDate, DailyActivity>()
        val policies = SourceMetric.entries.associateWith { policy.forMetric(it) }
        for ((epochDay, dayRows) in rows.groupBy { it.epochDay }) {
            // Each stream selects one writer. A steps-only row must not suppress another app's calories.
            fun best(metric: SourceMetric, hasValue: (DailyActivityEntity) -> Boolean): DailyActivityEntity? {
                val rules = policies.getValue(metric)
                return dayRows.asSequence().filter { rules.allows(it.origin) && hasValue(it) }
                    .minWithOrNull(compareBy({ rules.rank(metric.category, it.origin) }, { it.origin }))
            }
            val steps = best(SourceMetric.STEPS) { it.steps != null }?.steps
            val active = best(SourceMetric.ACTIVE) { it.activeKcal != null }?.activeKcal
            val total = best(SourceMetric.TOTAL) { it.totalKcal != null && (epochDay to it.origin) in measuredTotals }?.totalKcal
            val distance = best(SourceMetric.DISTANCE) { it.distanceM != null }?.distanceM
            val floors = best(SourceMetric.FLOORS) { it.floors != null }?.floors
            val elevation = best(SourceMetric.ELEVATION) { it.elevationM != null }?.elevationM
            val water = best(SourceMetric.WATER) { it.hydrationL != null }?.hydrationL
            val eating = best(SourceMetric.NUTRITION) { it.hasExternalNutrition }
            if (steps == null && active == null && total == null && distance == null && floors == null &&
                elevation == null && water == null && eating == null) continue
            out[LocalDate.ofEpochDay(epochDay)] = DailyActivity(
                steps = steps, activeKcal = active, totalKcal = total, distanceM = distance, floors = floors,
                elevationM = elevation, hydrationL = water, nutritionKcal = eating?.nutritionKcal,
                proteinG = eating?.proteinG, carbsG = eating?.carbsG, fatG = eating?.fatG,
            )
        }
        return out
    }

    /**
     * Fills a workout's distance, calories, climb, speed, power and cadence from the same app's
     * records during the session (falling back to the best-ranked app that recorded any).
     */
    private fun enrich(
        w: WorkoutEntity,
        intervalsByOrigin: Map<String, List<IntervalEntity>>,
        seriesByOrigin: Map<String, List<SeriesEntity>>,
        policy: SourcePolicy.Policy,
    ): Workout {
        fun <T> fromBestOrigin(byOrigin: Map<String, List<T>>, inside: (T) -> Boolean): List<T> {
            byOrigin[w.origin]?.filter(inside)?.takeIf { it.isNotEmpty() }?.let { return it }
            return byOrigin.entries
                .filter { policy.allows(it.key) }
                .sortedBy { policy.rank(SourceCategory.WORKOUTS, it.key) }
                .firstNotNullOfOrNull { (_, rows) -> rows.filter(inside).takeIf { it.isNotEmpty() } }
                .orEmpty()
        }
        val ints = fromBestOrigin(intervalsByOrigin) { it.endMs > w.startMs && it.startMs < w.endMs }
        fun total(kind: IntervalKind): Double? = ints.filter { it.kind == kind }.takeIf { it.isNotEmpty() }?.sumOf { i ->
            // Pro-rate records that only partly overlap the session.
            val span = (i.endMs - i.startMs).coerceAtLeast(1)
            val overlap = minOf(i.endMs, w.endMs) - maxOf(i.startMs, w.startMs)
            i.value * (overlap.toDouble() / span).coerceIn(0.0, 1.0)
        }
        val samples = fromBestOrigin(seriesByOrigin) { it.timeMs in w.startMs..w.endMs }
        fun of(kind: SeriesKind) = samples.filter { it.kind == kind }.map { it.value }.takeIf { it.isNotEmpty() }
        val speeds = of(SeriesKind.SPEED)
        val cadence = if (w.type.contains("cycl", ignoreCase = true)) {
            of(SeriesKind.CYCLING_CADENCE)
        } else {
            of(SeriesKind.STEPS_CADENCE) ?: of(SeriesKind.CYCLING_CADENCE)
        }
        val distance = total(IntervalKind.DISTANCE)
        val seconds = (w.endMs - w.startMs) / 1000.0
        return Workout(
            start = Instant.ofEpochMilli(w.startMs),
            end = Instant.ofEpochMilli(w.endMs),
            type = w.type,
            title = w.title,
            id = w.id,
            origin = w.origin,
            notes = w.notes,
            distanceM = distance,
            totalKcal = total(IntervalKind.TOTAL_KCAL),
            elevationM = total(IntervalKind.ELEVATION),
            avgSpeedMps = speeds?.average() ?: distance?.takeIf { seconds > 0 }?.div(seconds),
            maxSpeedMps = speeds?.max(),
            avgPowerW = of(SeriesKind.POWER)?.average(),
            avgCadence = cadence?.average(),
            laps = WorkoutCodec.decodeLaps(w.startMs, w.laps),
            segments = WorkoutCodec.decodeSegments(w.startMs, w.segments),
            routeStatus = runCatching { RouteStatus.valueOf(w.routeStatus) }.getOrDefault(RouteStatus.NONE),
        )
    }
}
