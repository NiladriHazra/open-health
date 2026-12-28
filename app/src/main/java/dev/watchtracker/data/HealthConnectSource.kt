package dev.watchtracker.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BloodGlucoseRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.CyclingPedalingCadenceRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.FloorsClimbedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SkinTemperatureRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.watchtracker.data.connectors.DataKind
import dev.watchtracker.data.db.CachedRecord
import dev.watchtracker.data.db.ChangeAccumulator
import dev.watchtracker.data.db.DailyActivityEntity
import dev.watchtracker.data.db.HrSampleEntity
import dev.watchtracker.data.db.IntervalEntity
import dev.watchtracker.data.db.IntervalKind
import dev.watchtracker.data.db.PointEntity
import dev.watchtracker.data.db.PointKind
import dev.watchtracker.data.db.RecordBatch
import dev.watchtracker.data.db.RouteEntity
import dev.watchtracker.data.db.SeriesEntity
import dev.watchtracker.data.db.SeriesKind
import dev.watchtracker.data.db.SleepEntity
import dev.watchtracker.data.db.StageCodec
import dev.watchtracker.data.db.WorkoutCodec
import dev.watchtracker.data.db.WorkoutEntity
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
import java.time.Period
import java.time.ZoneId
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.reflect.KClass

/** What the setup check read: counts per kind per app, kinds that failed to read, and the source's latest record. */
data class OriginProbe(val counts: Map<DataKind, Map<String, Int>>, val failed: Set<DataKind>, val sourceLastSeen: Instant?)

/** Null means skip this aggregate. Passing an empty set would read our own copies too. */
internal fun externalFoodOrigins(writers: Set<DataOrigin>, own: String): Set<DataOrigin>? =
    writers.filterNotTo(mutableSetOf<DataOrigin>()) { it.packageName == own || it.packageName.isBlank() }
        .takeIf { it.isNotEmpty() }

/**
 * Reads Galaxy Watch data that Samsung Health syncs into Health Connect, plus anything other
 * connected apps write (scales, running apps, food loggers). User-confirmed food copies are
 * handled separately and excluded from nutrition reads.
 */
class HealthConnectSource(private val context: Context) {

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    // Individual record types can fail independently. Stopping the owner cancels the entire pass.
    private inline fun <T> captureRead(read: () -> T): Result<T> = try {
        Result.success(read())
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    private fun available(feature: Int) = runCatching {
        client.features.getFeatureStatus(feature) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }.getOrDefault(false)

    /** Types this Health Connect version can serve; skin temperature needs a newer provider. */
    private fun supported(type: KClass<out Record>): Boolean =
        type != SkinTemperatureRecord::class || available(HealthConnectFeatures.FEATURE_SKIN_TEMPERATURE)

    /**
     * Everything to request from the user: the read permissions, plus background reading (so
     * widgets can refresh), past-data reading (so the calendar reaches older days), skin
     * temperature and every workout's GPS route where this device supports them.
     */
    fun requestablePermissions(): Set<String> = buildSet {
        addAll(PERMISSIONS)
        if (supported(SkinTemperatureRecord::class)) add(HealthPermission.getReadPermission(SkinTemperatureRecord::class))
        if (available(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)) {
            add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
        }
        if (available(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)) {
            add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
        }
        // Lets routes from other apps load without asking per workout (Android 15+).
        if (Build.VERSION.SDK_INT >= 35) add(PERMISSION_READ_EXERCISE_ROUTES)
    }

    /** True when the user allowed reading data older than 30 days before first connecting. */
    suspend fun canReadHistory(): Boolean =
        HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in grantedPermissions()

    suspend fun grantedPermissions(): Set<String> =
        client.permissionController.getGrantedPermissions()

    internal fun backgroundGranted(granted: Set<String>): Boolean =
        HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted && grantScope(granted) != null

    /**
     * Reads the last [days] days straight from Health Connect, without the cache. When [source]
     * is set, only records written by that app are used.
     */
    suspend fun load(days: Int, zone: ZoneId, source: DataSource? = null): RawHealthData {
        val granted = grantedPermissions()
        val origins = source?.packages?.map { DataOrigin(it) }?.toSet().orEmpty()
        val today = LocalDate.now(zone)
        // One extra day so the first night's sleep (which starts the evening before) is complete.
        val from = today.minusDays(days.toLong()).atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(from, Instant.now())

        suspend fun <T : Record> readAll(type: KClass<T>): List<T> {
            if (HealthPermission.getReadPermission(type) !in granted || !supported(type)) return emptyList()
            return captureRead { readPages(type, range, origins) }.getOrDefault(emptyList())
        }

        val heartRate = readAll(HeartRateRecord::class)
            .flatMap { record -> record.samples.map { HrSample(it.time, it.beatsPerMinute.toInt()) } }
            .distinctBy { it.time }

        return RawHealthData(
            zone = zone,
            heartRate = heartRate,
            restingHr = readAll(RestingHeartRateRecord::class).map { TimedValue(it.time, it.beatsPerMinute.toDouble()) },
            hrv = readAll(HeartRateVariabilityRmssdRecord::class).map { TimedValue(it.time, it.heartRateVariabilityMillis) },
            sleep = readAll(SleepSessionRecord::class).map { it.toSession() },
            workouts = readAll(ExerciseSessionRecord::class).map {
                Workout(it.startTime, it.endTime, exerciseName(it.exerciseType), it.title, id = it.metadata.id, origin = it.metadata.dataOrigin.packageName)
            },
            spo2 = readAll(OxygenSaturationRecord::class).map { TimedValue(it.time, it.percentage.value) },
            respiratoryRate = readAll(RespiratoryRateRecord::class).map { TimedValue(it.time, it.rate) },
            activity = dailyActivityFor(granted, today.minusDays(days.toLong()), today, origins),
            missingTypes = missingTypes(granted),
            originsWithData = originsWithDataFor(granted, zone),
        )
    }

    private suspend fun <T : Record> readPages(type: KClass<T>, range: TimeRangeFilter, origins: Set<DataOrigin>): List<T> {
        val records = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(recordType = type, timeRangeFilter = range, dataOriginFilter = origins, pageSize = 5000, pageToken = pageToken),
            )
            records += response.records
            pageToken = response.pageToken
        } while (pageToken != null)
        return records
    }

    // ---- Record-level access for the on-device cache (see HealthSync). ----

    /** Record types the cache mirrors that the user has granted and this device supports. */
    fun cachedTypes(granted: Set<String>): Set<KClass<out Record>> =
        CACHED_TYPES.filterTo(LinkedHashSet()) { HealthPermission.getReadPermission(it) in granted && supported(it) }

    /** Include aggregate-only types and history access, both of which can change old totals. */
    internal fun syncTypes(granted: Set<String>) =
        cachedTypes(granted) + TOTALS_TYPES.filter { HealthPermission.getReadPermission(it) in granted && supported(it) }

    internal fun readableNames(granted: Set<String>): Set<String> =
        syncTypes(granted).mapNotNullTo(mutableSetOf()) { READ_TYPES[it] }

    /** Only supported record reads. Background, history and GPS access stay separate. */
    internal fun supportedReads(): Map<String, String> =
        READ_TYPES.filterKeys { supported(it) }.mapKeys { HealthPermission.getReadPermission(it.key) }

    internal fun grantScope(granted: Set<String>): String? {
        val types = syncTypes(granted)
        if (types.isEmpty()) return null
        val history = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
        return HealthSync.SyncRules.scope(types.map { it.simpleName.orEmpty() }, history)
    }

    /** Human-readable names of the data types the user hasn't shared. */
    fun missingTypes(granted: Set<String>): Set<String> =
        READ_TYPES.filterKeys { HealthPermission.getReadPermission(it) !in granted && supported(it) }.values.toSet()

    /**
     * Reads every cached record type in [from, to) at once, one coroutine per type, keeping each
     * record's id and data origin so later changes can be applied and the source policy can pick
     * between apps. Body composition is read from [bodyFrom] since weigh-ins are infrequent.
     */
    suspend fun readForCache(from: Instant, to: Instant, granted: Set<String>, bodyFrom: Instant = from): CacheRead = coroutineScope {
        val reads = cachedTypes(granted).map { type ->
            async {
                val start = if (type in BODY_TYPES) minOf(bodyFrom, from) else from
                type to captureRead {
                    readPages(type, TimeRangeFilter.between(start, to), emptySet()).mapNotNull { toCached(it) }
                }
            }
        }
        val acc = ChangeAccumulator()
        val failed = LinkedHashSet<String>()
        // A type whose read failed (rate limit, provider restart) is reported, never passed off as "no records".
        reads.awaitAll().forEach { (type, result) ->
            result.onSuccess { records -> records.forEach(acc::upsert) }.onFailure { failed += type.simpleName.orEmpty() }
        }
        CacheRead(acc.build(), failed)
    }

    /** Records read for the cache, and the record types whose read failed (so they must not replace what's cached). */
    data class CacheRead(val batch: RecordBatch, val failedTypes: Set<String>) {
        val complete: Boolean get() = failedTypes.isEmpty()
    }

    /** A Changes API token covering every granted cached type from every app; null if none are granted. */
    suspend fun changesToken(granted: Set<String>): String? {
        // Totals-only types (steps, food, water) aren't cached as records, but their changes tell
        // us when a new app starts writing them so its daily totals get aggregated straight away.
        val types = syncTypes(granted)
        if (types.isEmpty()) return null
        return client.getChangesToken(ChangesTokenRequest(types))
    }

    /** Everything that changed since [token]; [expired] means the caller must do a full read. */
    data class ChangesResult(
        val batch: RecordBatch,
        val nextToken: String?,
        val expired: Boolean,
        /** Apps that wrote any of the changed records, including totals-only types. */
        val origins: Set<String> = emptySet(),
        /** Start of the oldest changed record, so a watch's backlog re-totals every day it touches. */
        val earliest: Instant? = null,
        val totalsOrigins: Set<String> = emptySet(),
    )

    suspend fun changesSince(token: String): ChangesResult {
        val acc = ChangeAccumulator()
        val origins = HashSet<String>()
        val totalsOrigins = HashSet<String>()
        var earliest: Instant? = null
        var current = token
        while (true) {
            val response = client.getChanges(current)
            if (response.changesTokenExpired) return ChangesResult(RecordBatch(), null, expired = true)
            for (change in response.changes) {
                when (change) {
                    is UpsertionChange -> {
                        val pkg = change.record.metadata.dataOrigin.packageName
                        if (change.record is NutritionRecord && pkg == context.packageName) continue
                        origins += pkg
                        val record = change.record
                        if (record::class in TOTALS_TYPES || record is DistanceRecord ||
                            record is TotalCaloriesBurnedRecord || record is ElevationGainedRecord) totalsOrigins += pkg
                        val at = dataTime(change.record)
                        if (at != null && (earliest == null || at < earliest)) earliest = at
                        toCached(change.record)?.let(acc::upsert)
                    }
                    is DeletionChange -> acc.delete(change.recordId)
                }
            }
            current = response.nextChangesToken
            if (!response.hasMore) break
        }
        return ChangesResult(acc.build(), current, expired = false, origins = origins, earliest = earliest, totalsOrigins = totalsOrigins)
    }

    /** Which apps wrote steps, heart rate or sleep in the last week (all origins, for source hints). */
    suspend fun originsWithData(zone: ZoneId, granted: Set<String>, onFailure: () -> Unit = {}): Set<String> =
        originsWithDataFor(granted, zone, onFailure)

    /**
     * Which apps wrote each category recently: a small page of one or two representative types per
     * category, read in parallel. Body composition looks back a year, everything else 30 days.
     */
    suspend fun originsByCategory(zone: ZoneId, granted: Set<String>,
        readableFrom: Instant? = null,
        onFailure: () -> Unit = {},
    ): Map<SourceCategory, Set<String>> = coroutineScope {
        val now = Instant.now()
        fun range(days: Long): TimeRangeFilter {
            val start = LocalDate.now(zone).minusDays(days).atStartOfDay(zone).toInstant()
            return TimeRangeFilter.between(maxOf(start, readableFrom ?: start), now)
        }
        val month = range(30)
        val year = range(365)
        suspend fun <T : Record> origins(type: KClass<T>, range: TimeRangeFilter): Set<String> {
            if (HealthPermission.getReadPermission(type) !in granted || !supported(type)) return emptySet()
            return captureRead {
                client.readRecords(ReadRecordsRequest(type, range, ascendingOrder = false, pageSize = 300)).records
                    .mapTo(HashSet()) { it.metadata.dataOrigin.packageName }
            }.onFailure { onFailure() }.getOrDefault(emptySet())
        }
        // Every app that contributed to a total in the past year, however busy the others were: the
        // newest 300 records alone can all come from one app and hide a second app's steps or food,
        // and an app that stopped writing a month ago still has older days to total.
        suspend fun contributors(type: KClass<out Record>, metric: androidx.health.connect.client.aggregate.AggregateMetric<*>, range: TimeRangeFilter): Set<String> {
            if (HealthPermission.getReadPermission(type) !in granted) return emptySet()
            return captureRead { client.aggregate(AggregateRequest(setOf(metric), range)).dataOrigins.mapTo(HashSet()) { it.packageName } }
                .onFailure { onFailure() }.getOrDefault(emptySet())
        }
        val probes: Map<SourceCategory, List<suspend () -> Set<String>>> = mapOf(
            SourceCategory.ACTIVITY to listOf(
                { origins(StepsRecord::class, month) },
                { origins(DistanceRecord::class, month) },
                { contributors(StepsRecord::class, StepsRecord.COUNT_TOTAL, year) },
                { contributors(DistanceRecord::class, DistanceRecord.DISTANCE_TOTAL, year) },
                { contributors(ActiveCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, year) },
                { contributors(FloorsClimbedRecord::class, FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL, year) },
                { contributors(TotalCaloriesBurnedRecord::class, TotalCaloriesBurnedRecord.ENERGY_TOTAL, year) },
                { contributors(ElevationGainedRecord::class, ElevationGainedRecord.ELEVATION_GAINED_TOTAL, year) },
            ),
            SourceCategory.HEART to listOf({ origins(HeartRateRecord::class, month) }),
            SourceCategory.SLEEP to listOf({ origins(SleepSessionRecord::class, month) }),
            SourceCategory.WORKOUTS to listOf({ origins(ExerciseSessionRecord::class, month) }),
            SourceCategory.BODY to listOf({ origins(WeightRecord::class, year) }, { origins(BodyFatRecord::class, year) }),
            SourceCategory.VITALS to listOf(
                { origins(OxygenSaturationRecord::class, month) },
                { origins(BloodGlucoseRecord::class, month) },
                { origins(BloodPressureRecord::class, year) },
                { origins(SkinTemperatureRecord::class, month) },
            ),
            SourceCategory.NUTRITION to listOf(
                { origins(NutritionRecord::class, month) - context.packageName },
                { origins(HydrationRecord::class, month) },
                { contributors(NutritionRecord::class, NutritionRecord.ENERGY_TOTAL, year) - context.packageName },
                { contributors(HydrationRecord::class, HydrationRecord.VOLUME_TOTAL, year) },
            ),
        )
        probes.mapValues { (_, calls) -> calls.map { call -> async { call() } } }
            .mapValues { (_, jobs) -> jobs.awaitAll().flatten().toSet() }
    }

    /**
     * How much each app wrote in the last [days] days for the setup check, read live rather than
     * from the cache: step entries, heart rate samples, sleep sessions and workouts. Each kind
     * reads at most [maxPages] pages, so a very busy app is counted up to that point.
     */
    suspend fun recentCountsByOrigin(days: Int, zone: ZoneId, granted: Set<String>, maxPages: Int = 5): Map<DataKind, Map<String, Int>> =
        probeOrigins(days, zone, granted, emptySet(), maxPages).counts

    /**
     * The setup check's read of Health Connect: record counts per kind per app over [days], the
     * kinds whose read failed (so a failure is never mistaken for "nothing shared"), and when any
     * of [sourcePkgs] last wrote steps, heart rate, sleep or a workout in the past 30 days.
     */
    suspend fun probeOrigins(days: Int, zone: ZoneId, granted: Set<String>, sourcePkgs: Set<String>, maxPages: Int = 5): OriginProbe = coroutineScope {
        val now = Instant.now()
        val range = TimeRangeFilter.between(LocalDate.now(zone).minusDays(days.toLong()).atStartOfDay(zone).toInstant(), now)
        val failed = java.util.Collections.synchronizedSet(HashSet<DataKind>())
        suspend fun <T : Record> count(kind: DataKind, type: KClass<T>, weight: (T) -> Int): Map<String, Int> {
            if (HealthPermission.getReadPermission(type) !in granted) return emptyMap()
            val counts = HashMap<String, Int>()
            captureRead {
                var pageToken: String? = null
                var pages = 0
                do {
                    val response = client.readRecords(ReadRecordsRequest(type, range, pageSize = 1000, pageToken = pageToken))
                    response.records.forEach { r -> counts.merge(r.metadata.dataOrigin.packageName, weight(r), Int::plus) }
                    pageToken = response.pageToken
                } while (pageToken != null && ++pages < maxPages)
            }.onFailure { failed += kind }
            return counts
        }
        suspend fun <T : Record> latest(type: KClass<T>, end: (T) -> Instant): Instant? {
            if (sourcePkgs.isEmpty() || HealthPermission.getReadPermission(type) !in granted) return null
            return captureRead {
                client.readRecords(
                    ReadRecordsRequest(
                        type,
                        TimeRangeFilter.between(now.minus(java.time.Duration.ofDays(30)), now),
                        dataOriginFilter = sourcePkgs.map(::DataOrigin).toSet(),
                        ascendingOrder = false,
                        pageSize = 1,
                    ),
                ).records.firstOrNull()?.let(end)
            }.getOrNull()
        }
        val steps = async { count(DataKind.STEPS, StepsRecord::class) { 1 } }
        val heart = async { count(DataKind.HEART_RATE, HeartRateRecord::class) { it.samples.size } }
        val sleep = async { count(DataKind.SLEEP, SleepSessionRecord::class) { 1 } }
        val workouts = async { count(DataKind.WORKOUTS, ExerciseSessionRecord::class) { 1 } }
        val lastSeen = listOf(
            async { latest(StepsRecord::class) { it.endTime } },
            async { latest(HeartRateRecord::class) { it.endTime } },
            async { latest(SleepSessionRecord::class) { it.endTime } },
            async { latest(ExerciseSessionRecord::class) { it.endTime } },
        ).mapNotNull { it.await() }.maxOrNull()
        val counts = mapOf(
            DataKind.STEPS to steps.await(),
            DataKind.HEART_RATE to heart.await(),
            DataKind.SLEEP to sleep.await(),
            DataKind.WORKOUTS to workouts.await(),
        )
        OriginProbe(counts, failed.toSet(), lastSeen)
    }

    /**
     * Daily totals for [from]..[to], one row per app in [origins] so the source policy can pick
     * between them later. Each app's figures are de-duplicated by Health Connect itself.
     */
    suspend fun dailyActivityByOrigin(from: LocalDate, to: LocalDate, granted: Set<String>, origins: Set<String>): DailyRead = coroutineScope {
        val reads = origins.map { pkg ->
            async {
                pkg to captureRead { dailyActivityFor(granted, from, to, setOf(DataOrigin(pkg))) }
            }
        }.awaitAll()
        DailyRead(
            rows = reads.flatMap { (pkg, result) -> result.getOrNull().orEmpty().map { (date, a) ->
                    DailyActivityEntity(
                        epochDay = date.toEpochDay(),
                        steps = a.steps,
                        activeKcal = a.activeKcal,
                        totalKcal = a.totalKcal,
                        origin = pkg,
                        distanceM = a.distanceM,
                        floors = a.floors,
                        elevationM = a.elevationM,
                        hydrationL = a.hydrationL,
                        nutritionKcal = a.nutritionKcal,
                        proteinG = a.proteinG,
                        carbsG = a.carbsG,
                        fatG = a.fatG,
                    )
                }
            },
            failedOrigins = reads.filter { it.second.isFailure }.mapTo(LinkedHashSet()) { it.first },
        )
    }

    /** Daily rows per app, and the apps whose aggregate failed (their cached rows must be kept, not wiped). */
    data class DailyRead(val rows: List<DailyActivityEntity>, val failedOrigins: Set<String>)

    /** When a record's data happened (not when it was written), for the types that feed daily totals. */
    private fun dataTime(record: Record): Instant? = when (record) {
        is StepsRecord -> record.startTime
        is ActiveCaloriesBurnedRecord -> record.startTime
        is TotalCaloriesBurnedRecord -> record.startTime
        is DistanceRecord -> record.startTime
        is FloorsClimbedRecord -> record.startTime
        is ElevationGainedRecord -> record.startTime
        is HydrationRecord -> record.startTime
        is NutritionRecord -> record.startTime
        is ExerciseSessionRecord -> record.startTime
        else -> null
    }

    private fun toCached(record: Record): CachedRecord? {
        val id = record.metadata.id
        val origin = record.metadata.dataOrigin.packageName
        return when (record) {
            is HeartRateRecord -> {
                val start = record.startTime.toEpochMilli()
                val end = record.endTime.toEpochMilli()
                CachedRecord.HeartRate(
                    id,
                    record.samples.map { HrSampleEntity(id, it.time.toEpochMilli(), it.beatsPerMinute.toInt(), start, end, origin) },
                )
            }
            is SleepSessionRecord -> CachedRecord.Sleep(
                SleepEntity(
                    id,
                    record.startTime.toEpochMilli(),
                    record.endTime.toEpochMilli(),
                    StageCodec.encode(record.startTime, record.stages.map { StageSpan(it.startTime, it.endTime, mapStage(it.stage)) }),
                    origin,
                ),
            )
            is ExerciseSessionRecord -> exercise(record, id, origin)
            is RestingHeartRateRecord -> point(id, PointKind.RHR, record.time, record.beatsPerMinute.toDouble(), origin)
            is HeartRateVariabilityRmssdRecord -> point(id, PointKind.HRV, record.time, record.heartRateVariabilityMillis, origin)
            is OxygenSaturationRecord -> point(id, PointKind.SPO2, record.time, record.percentage.value, origin)
            is RespiratoryRateRecord -> point(id, PointKind.RESP, record.time, record.rate, origin)
            is WeightRecord -> point(id, PointKind.WEIGHT, record.time, record.weight.inKilograms, origin)
            is BodyFatRecord -> point(id, PointKind.BODY_FAT, record.time, record.percentage.value, origin)
            is LeanBodyMassRecord -> point(id, PointKind.LEAN_MASS, record.time, record.mass.inKilograms, origin)
            is BoneMassRecord -> point(id, PointKind.BONE_MASS, record.time, record.mass.inKilograms, origin)
            is BodyWaterMassRecord -> point(id, PointKind.BODY_WATER, record.time, record.mass.inKilograms, origin)
            is BasalMetabolicRateRecord -> point(id, PointKind.BMR, record.time, record.basalMetabolicRate.inKilocaloriesPerDay, origin)
            is HeightRecord -> point(id, PointKind.HEIGHT, record.time, record.height.inMeters, origin)
            is Vo2MaxRecord -> point(id, PointKind.VO2MAX, record.time, record.vo2MillilitersPerMinuteKilogram, origin)
            is BloodGlucoseRecord -> point(id, PointKind.GLUCOSE, record.time, record.level.inMillimolesPerLiter, origin)
            is BloodPressureRecord -> CachedRecord.Point(
                PointEntity(id, PointKind.BLOOD_PRESSURE, record.time.toEpochMilli(), record.systolic.inMillimetersOfMercury, origin, record.diastolic.inMillimetersOfMercury),
            )
            // One value per night: the mean deviation, stamped at wake-up so it lands on the right day.
            is SkinTemperatureRecord -> record.deltas.takeIf { it.isNotEmpty() }?.let { deltas ->
                point(id, PointKind.SKIN_TEMP, record.endTime, deltas.map { it.delta.inCelsius }.average(), origin)
            }
            is DistanceRecord -> interval(id, IntervalKind.DISTANCE, record.startTime, record.endTime, record.distance.inMeters, origin)
            is TotalCaloriesBurnedRecord -> interval(id, IntervalKind.TOTAL_KCAL, record.startTime, record.endTime, record.energy.inKilocalories, origin)
            is ElevationGainedRecord -> interval(id, IntervalKind.ELEVATION, record.startTime, record.endTime, record.elevation.inMeters, origin)
            is SpeedRecord -> CachedRecord.Series(id, record.samples.map { SeriesEntity(id, it.time.toEpochMilli(), SeriesKind.SPEED, it.speed.inMetersPerSecond, origin) })
            is PowerRecord -> CachedRecord.Series(id, record.samples.map { SeriesEntity(id, it.time.toEpochMilli(), SeriesKind.POWER, it.power.inWatts, origin) })
            is CyclingPedalingCadenceRecord -> CachedRecord.Series(
                id,
                record.samples.map { SeriesEntity(id, it.time.toEpochMilli(), SeriesKind.CYCLING_CADENCE, it.revolutionsPerMinute, origin) },
            )
            is StepsCadenceRecord -> CachedRecord.Series(id, record.samples.map { SeriesEntity(id, it.time.toEpochMilli(), SeriesKind.STEPS_CADENCE, it.rate, origin) })
            else -> null
        }
    }

    private fun exercise(record: ExerciseSessionRecord, id: String, origin: String): CachedRecord.Exercise {
        val routeResult = record.exerciseRouteResult
        val status = when (routeResult) {
            is ExerciseRouteResult.Data -> RouteStatus.AVAILABLE
            is ExerciseRouteResult.ConsentRequired -> RouteStatus.CONSENT_REQUIRED
            else -> RouteStatus.NONE
        }
        val route = (routeResult as? ExerciseRouteResult.Data)?.exerciseRoute?.route
            ?.map { RoutePoint(it.time, it.latitude, it.longitude, it.altitude?.inMeters) }
            ?.takeIf { it.isNotEmpty() }
            ?.let { RouteEntity(id, WorkoutCodec.encodeRoute(record.startTime, it)) }
        return CachedRecord.Exercise(
            WorkoutEntity(
                id = id,
                startMs = record.startTime.toEpochMilli(),
                endMs = record.endTime.toEpochMilli(),
                type = exerciseName(record.exerciseType),
                title = record.title,
                origin = origin,
                notes = record.notes,
                laps = WorkoutCodec.encodeLaps(record.startTime, record.laps.map { WorkoutLap(it.startTime, it.endTime, it.length?.inMeters) }),
                segments = WorkoutCodec.encodeSegments(
                    record.startTime,
                    record.segments.map { WorkoutSegment(it.startTime, it.endTime, segmentName(it.segmentType), it.repetitions) },
                ),
                routeStatus = (if (route == null && status == RouteStatus.AVAILABLE) RouteStatus.NONE else status).name,
            ),
            route,
        )
    }

    private fun point(id: String, kind: PointKind, time: Instant, value: Double, origin: String) =
        CachedRecord.Point(PointEntity(id, kind, time.toEpochMilli(), value, origin))

    private fun interval(id: String, kind: IntervalKind, start: Instant, end: Instant, value: Double, origin: String) =
        CachedRecord.Interval(IntervalEntity(id, kind, start.toEpochMilli(), end.toEpochMilli(), value, origin))

    /** Which apps wrote steps, heart rate or sleep in the last week, regardless of the chosen source. */
    private suspend fun originsWithDataFor(granted: Set<String>, zone: ZoneId, onFailure: () -> Unit = {}): Set<String> {
        val range = TimeRangeFilter.between(LocalDate.now(zone).minusDays(7).atStartOfDay(zone).toInstant(), Instant.now())
        val origins = mutableSetOf<String>()
        suspend fun <T : Record> collect(type: KClass<T>) {
            if (HealthPermission.getReadPermission(type) !in granted) return
            captureRead {
                client.readRecords(ReadRecordsRequest(type, range, pageSize = 200)).records
                    .mapTo(origins) { it.metadata.dataOrigin.packageName }
            }.onFailure { onFailure() }
        }
        collect(StepsRecord::class)
        collect(HeartRateRecord::class)
        collect(SleepSessionRecord::class)
        return origins
    }

    /**
     * Steps, distance, climbing, calories, food and water totals per day, aggregated by Health
     * Connect itself, which de-duplicates overlapping records within the filtered apps.
     */
    private suspend fun dailyActivityFor(
        granted: Set<String>,
        from: LocalDate,
        to: LocalDate,
        origins: Set<DataOrigin>,
    ): Map<LocalDate, DailyActivity> {
        val readFood = HealthPermission.getReadPermission(NutritionRecord::class)
        val own = context.packageName
        if (readFood !in granted || (origins.isNotEmpty() && origins.none { it.packageName == own })) {
            return groupedActivity(granted, from, to, origins)
        }
        // An empty Health Connect filter means ALL apps. Discover contributors first, then ask
        // only for external nutrition. Movement and water retain their original source policy.
        val other = groupedActivity(granted - readFood, from, to, origins)
        val writers = origins.ifEmpty {
            val range = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay())
            client.aggregate(AggregateRequest(setOf(NutritionRecord.ENERGY_TOTAL, NutritionRecord.PROTEIN_TOTAL,
                NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL, NutritionRecord.TOTAL_FAT_TOTAL), range)).dataOrigins
        }
        val external = externalFoodOrigins(writers, own) ?: return other
        val food = groupedActivity(setOf(readFood), from, to, external)
        return other + food.mapValues { (date, value) ->
            other[date]?.copy(nutritionKcal = value.nutritionKcal, proteinG = value.proteinG,
                carbsG = value.carbsG, fatG = value.fatG) ?: value
        }
    }

    private suspend fun groupedActivity(
        granted: Set<String>,
        from: LocalDate,
        to: LocalDate,
        origins: Set<DataOrigin>,
    ): Map<LocalDate, DailyActivity> {
        fun has(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted
        val metrics = buildSet {
            if (has(StepsRecord::class)) add(StepsRecord.COUNT_TOTAL)
            if (has(ActiveCaloriesBurnedRecord::class)) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
            if (has(TotalCaloriesBurnedRecord::class)) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
            if (has(DistanceRecord::class)) add(DistanceRecord.DISTANCE_TOTAL)
            if (has(FloorsClimbedRecord::class)) add(FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL)
            if (has(ElevationGainedRecord::class)) add(ElevationGainedRecord.ELEVATION_GAINED_TOTAL)
            if (has(HydrationRecord::class)) add(HydrationRecord.VOLUME_TOTAL)
            if (has(NutritionRecord::class)) {
                add(NutritionRecord.ENERGY_TOTAL)
                add(NutritionRecord.PROTEIN_TOTAL)
                add(NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL)
                add(NutritionRecord.TOTAL_FAT_TOTAL)
            }
        }
        if (metrics.isEmpty()) return emptyMap()

        val groups = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = metrics,
                timeRangeFilter = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()),
                timeRangeSlicer = Period.ofDays(1),
                dataOriginFilter = origins,
            ),
        )
        return groups.associate { group ->
            val r = group.result
            group.startTime.toLocalDate() to DailyActivity(
                steps = r[StepsRecord.COUNT_TOTAL],
                activeKcal = r[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
                totalKcal = r[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories,
                distanceM = r[DistanceRecord.DISTANCE_TOTAL]?.inMeters,
                floors = r[FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL],
                elevationM = r[ElevationGainedRecord.ELEVATION_GAINED_TOTAL]?.inMeters,
                hydrationL = r[HydrationRecord.VOLUME_TOTAL]?.inLiters,
                nutritionKcal = r[NutritionRecord.ENERGY_TOTAL]?.inKilocalories,
                proteinG = r[NutritionRecord.PROTEIN_TOTAL]?.inGrams,
                carbsG = r[NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL]?.inGrams,
                fatG = r[NutritionRecord.TOTAL_FAT_TOTAL]?.inGrams,
            )
        }
    }

    private fun SleepSessionRecord.toSession() = SleepSession(
        start = startTime,
        end = endTime,
        stages = stages.map { StageSpan(it.startTime, it.endTime, mapStage(it.stage)) },
    )

    private fun mapStage(stage: Int): SleepStage = when (stage) {
        SleepSessionRecord.STAGE_TYPE_DEEP -> SleepStage.DEEP
        SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepStage.LIGHT
        SleepSessionRecord.STAGE_TYPE_REM -> SleepStage.REM
        SleepSessionRecord.STAGE_TYPE_AWAKE,
        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> SleepStage.AWAKE
        else -> SleepStage.SLEEPING
    }

    companion object {
        private const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"

        /** Platform permission (Android 15+) to read routes from every app without per-workout consent. */
        const val PERMISSION_READ_EXERCISE_ROUTES = "android.permission.health.READ_EXERCISE_ROUTES"

        private val READ_TYPES: Map<KClass<out Record>, String> = mapOf(
            HeartRateRecord::class to "Heart rate",
            RestingHeartRateRecord::class to "Resting heart rate",
            HeartRateVariabilityRmssdRecord::class to "HRV",
            SleepSessionRecord::class to "Sleep",
            StepsRecord::class to "Steps",
            ExerciseSessionRecord::class to "Workouts",
            ActiveCaloriesBurnedRecord::class to "Active calories",
            TotalCaloriesBurnedRecord::class to "Total calories",
            OxygenSaturationRecord::class to "Blood oxygen",
            RespiratoryRateRecord::class to "Respiratory rate",
            DistanceRecord::class to "Distance",
            FloorsClimbedRecord::class to "Floors climbed",
            ElevationGainedRecord::class to "Elevation",
            SpeedRecord::class to "Speed",
            PowerRecord::class to "Power",
            CyclingPedalingCadenceRecord::class to "Cycling cadence",
            StepsCadenceRecord::class to "Running cadence",
            Vo2MaxRecord::class to "VO2 max",
            WeightRecord::class to "Weight",
            BodyFatRecord::class to "Body fat",
            LeanBodyMassRecord::class to "Lean body mass",
            BoneMassRecord::class to "Bone mass",
            BodyWaterMassRecord::class to "Body water",
            BasalMetabolicRateRecord::class to "Basal metabolic rate",
            HeightRecord::class to "Height",
            BloodPressureRecord::class to "Blood pressure",
            BloodGlucoseRecord::class to "Blood glucose",
            SkinTemperatureRecord::class to "Skin temperature",
            HydrationRecord::class to "Water",
            NutritionRecord::class to "Nutrition",
        )

        /** Weigh-ins are sparse, so these are read a year back instead of just the window. */
        private val BODY_TYPES: Set<KClass<out Record>> = setOf(
            WeightRecord::class,
            BodyFatRecord::class,
            LeanBodyMassRecord::class,
            BoneMassRecord::class,
            BodyWaterMassRecord::class,
            BasalMetabolicRateRecord::class,
            HeightRecord::class,
            Vo2MaxRecord::class,
        )

        /**
         * Records mirrored in the cache. Steps, floors, active calories, water and food are only
         * needed as daily totals, which come from aggregates; distance, total calories and climb
         * are also cached record by record to fill in each workout.
         */
        private val CACHED_TYPES: List<KClass<out Record>> = listOf(
            HeartRateRecord::class,
            RestingHeartRateRecord::class,
            HeartRateVariabilityRmssdRecord::class,
            SleepSessionRecord::class,
            ExerciseSessionRecord::class,
            OxygenSaturationRecord::class,
            RespiratoryRateRecord::class,
            SkinTemperatureRecord::class,
            BloodPressureRecord::class,
            BloodGlucoseRecord::class,
            DistanceRecord::class,
            TotalCaloriesBurnedRecord::class,
            ElevationGainedRecord::class,
            SpeedRecord::class,
            PowerRecord::class,
            CyclingPedalingCadenceRecord::class,
            StepsCadenceRecord::class,
        ) + BODY_TYPES

        /** Types only read as daily totals; watched through the changes token for new origins. */
        private val TOTALS_TYPES: List<KClass<out Record>> = listOf(
            StepsRecord::class,
            ActiveCaloriesBurnedRecord::class,
            FloorsClimbedRecord::class,
            HydrationRecord::class,
            NutritionRecord::class,
        )

        /** Read permissions every device supports; [requestablePermissions] adds the optional ones. */
        val PERMISSIONS: Set<String> = READ_TYPES.keys
            .filter { it != SkinTemperatureRecord::class }
            .map { HealthPermission.getReadPermission(it) }
            .toSet()

        fun sdkStatus(context: Context): Int = HealthConnectClient.getSdkStatus(context, PROVIDER_PACKAGE)

        /** Opens the Play Store so the user can install or update Health Connect. */
        fun installIntent(): Intent = Intent(Intent.ACTION_VIEW).apply {
            setPackage("com.android.vending")
            data = Uri.parse("market://details?id=$PROVIDER_PACKAGE&url=healthconnect%3A%2F%2Fonboarding")
            putExtra("overlay", true)
            putExtra("callerId", "dev.watchtracker")
        }

        /** Opens Health Connect's own settings, where the user can review app access. */
        fun settingsIntent(): Intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

        /** The reads the app can't do without: steps, heart rate, sleep and workouts. */
        val CORE_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(HeartRateRecord::class),
            HealthPermission.getReadPermission(SleepSessionRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        )

        /** Only after a user-requested grant dialog was suppressed by Health Connect. */
        internal fun needsReadSettings(granted: Set<String>, backgroundRead: Boolean?) =
            !granted.containsAll(CORE_PERMISSIONS) ||
                (backgroundRead == false && HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND !in granted)

        /**
         * Screens to try, best first, for reviewing what [pkg] may read or write in Health
         * Connect: that app's own page (Android 14+), then the data screen, then the settings.
         */
        fun manageAppIntents(context: Context, pkg: String): List<Intent> = buildList {
            if (Build.VERSION.SDK_INT >= 34) add(Intent(ACTION_MANAGE_HEALTH_PERMISSIONS).putExtra(Intent.EXTRA_PACKAGE_NAME, pkg))
            runCatching { HealthConnectClient.getHealthConnectManageDataIntent(context) }.getOrNull()?.let(::add)
            add(settingsIntent())
        }

        /** Play Store page for [pkg], falling back to the web page when the store is missing. */
        fun storeIntents(pkg: String): List<Intent> = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).setPackage("com.android.vending"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")),
        )

        private const val ACTION_MANAGE_HEALTH_PERMISSIONS = "android.health.connect.action.MANAGE_HEALTH_PERMISSIONS"

        private fun exerciseName(type: Int): String = when (type) {
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Running"
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Treadmill run"
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walking"
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hiking"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Indoor cycling"
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength training"
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Weightlifting"
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> "Calisthenics"
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
            ExerciseSessionRecord.EXERCISE_TYPE_PILATES -> "Pilates"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Pool swim"
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Open-water swim"
            ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "Elliptical"
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> "Rowing machine"
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING -> "Stair climbing"
            ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON -> "Badminton"
            ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL -> "Basketball"
            ExerciseSessionRecord.EXERCISE_TYPE_CRICKET -> "Cricket"
            ExerciseSessionRecord.EXERCISE_TYPE_SOCCER -> "Football"
            ExerciseSessionRecord.EXERCISE_TYPE_TENNIS -> "Tennis"
            ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "Dancing"
            else -> "Workout"
        }

        /** Health Connect's exercise segment types, in constant order (0..67). */
        private val SEGMENT_NAMES = listOf(
            "Exercise", "Arm curl", "Back extension", "Ball slam", "Barbell shoulder press", "Bench press",
            "Bench sit-up", "Cycling", "Indoor cycling", "Burpee", "Crunch", "Deadlift", "Triceps extension",
            "Dumbbell curl (left)", "Dumbbell curl (right)", "Dumbbell front raise", "Dumbbell lateral raise",
            "Dumbbell row", "Triceps extension (left)", "Triceps extension (right)", "Triceps extension",
            "Elliptical", "Forward twist", "Front raise", "HIIT", "Hip thrust", "Hula hoop", "Jumping jack",
            "Jump rope", "Kettlebell swing", "Lateral raise", "Lat pull-down", "Leg curl", "Leg extension",
            "Leg press", "Leg raise", "Lunge", "Mountain climber", "Workout", "Pause", "Pilates", "Plank",
            "Pull-up", "Punch", "Rest", "Rowing machine", "Running", "Treadmill run", "Shoulder press",
            "Triceps extension", "Sit-up", "Squat", "Stair climbing", "Stair machine", "Stretching",
            "Backstroke", "Breaststroke", "Butterfly", "Freestyle", "Mixed strokes", "Open-water swim",
            "Swimming", "Pool swim", "Upper twist", "Walking", "Weightlifting", "Wheelchair", "Yoga",
        )

        private fun segmentName(type: Int): String = SEGMENT_NAMES.getOrElse(type) { "Exercise" }
    }
}
