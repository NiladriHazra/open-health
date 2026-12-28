package dev.watchtracker.data.workout

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.watchtracker.data.strava.StravaClient
import dev.watchtracker.domain.workout.CardioMerge
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.domain.workout.HrPoint
import dev.watchtracker.domain.workout.RoutePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import kotlin.reflect.KClass

/**
 * Runs, rides, walks and other sessions from the watch (via Health Connect) and from Strava,
 * merged so the same workout recorded by both shows once.
 */
class CardioRepository(private val context: Context, private val strava: StravaClient) {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }
    private val routes by lazy { RouteStore(context) }

    /** Keeps a route the user allowed for one session, so the map stays after the next read. */
    fun rememberRoute(sessionId: String, route: List<RoutePoint>) = routes.put(sessionId, route)

    /**
     * VO2 max readings the watch wrote (Samsung records one after outdoor runs), oldest first,
     * from the app's health cache.
     */
    suspend fun vo2Max(days: Long = 365): List<Pair<Instant, Double>> = withContext(Dispatchers.IO) {
        runCatching {
            val now = System.currentTimeMillis()
            dev.watchtracker.data.db.HealthDatabase.get(context).dao()
                .points(listOf(dev.watchtracker.data.db.PointKind.VO2MAX), now - days * 86_400_000L, now + 1)
                .filter { it.value in 10.0..95.0 }
                .map { Instant.ofEpochMilli(it.timeMs) to it.value }
        }.getOrDefault(emptyList())
    }

    suspend fun load(days: Long = 90): List<CardioSession> = withContext(Dispatchers.IO) {
        coroutineScope {
            val watch = async { runCatching { fromHealthConnect(days) }.getOrDefault(emptyList()) }
            val remote = async { if (strava.isConnected) runCatching { strava.activities(days) }.getOrDefault(emptyList()) else linkedStrava(days) }
            CardioMerge.dedupe(watch.await() + remote.await())
        }
    }

    /** Strava activities pulled through the online connector, when Strava was linked that way. */
    private fun linkedStrava(days: Long): List<CardioSession> {
        val since = java.time.Instant.now().minus(java.time.Duration.ofDays(days))
        return dev.watchtracker.data.connectors.ConnectorStore(context).load()
            .filter { it.source == "strava" && it.start.isAfter(since) && it.durationMin > 0 }
            .map { a ->
                CardioSession(
                    id = "strava:${a.id}",
                    source = CardioSource.STRAVA,
                    type = StravaClient.typeOf(a.type),
                    title = a.title.ifBlank { StravaClient.typeOf(a.type).label },
                    start = a.start,
                    end = a.start.plusSeconds((a.durationMin * 60).toLong()),
                    distanceM = a.distanceM,
                    elevationGainM = null,
                    // The connector returns no locations. Never join legacy, unowned map lines.
                    route = emptyList(),
                    heartRate = emptyList(),
                    calories = a.kcal,
                    summaryAvgHr = a.avgHr,
                )
            }
    }

    /** Permissions the Workouts tab asks for on top of the app's existing ones. */
    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(ElevationGainedRecord::class),
    )

    /**
     * Lets every workout's route load without asking session by session (Android 15 and later).
     * Optional: without it each route is allowed from its own screen.
     */
    val routePermission: String? = if (android.os.Build.VERSION.SDK_INT >= 35) "android.permission.health.READ_EXERCISE_ROUTES" else null

    /** What the Allow button asks for: the required reads plus all-routes access where offered. */
    val requestPermissions: Set<String> get() = permissions + listOfNotNull(routePermission)

    suspend fun missingPermissions(): Set<String> =
        runCatching { permissions - client.permissionController.getGrantedPermissions() }.getOrDefault(permissions)

    /** True when routes load without per-session consent. */
    suspend fun allRoutesAllowed(): Boolean = routePermission?.let { p ->
        runCatching { p in client.permissionController.getGrantedPermissions() }.getOrDefault(false)
    } ?: false

    private suspend fun <T : Record> readAll(type: KClass<T>, range: TimeRangeFilter, granted: Set<String>): List<T> {
        if (HealthPermission.getReadPermission(type) !in granted) return emptyList()
        val out = mutableListOf<T>()
        var token: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, range, pageSize = 5000, pageToken = token))
            out += response.records
            token = response.pageToken
        } while (token != null)
        return out
    }

    private suspend fun fromHealthConnect(days: Long): List<CardioSession> = coroutineScope {
        val granted = client.permissionController.getGrantedPermissions()
        val range = TimeRangeFilter.between(Instant.now().minus(Duration.ofDays(days)), Instant.now())
        val sessionsJob = async { readAll(ExerciseSessionRecord::class, range, granted) }
        val hrJob = async { readAll(HeartRateRecord::class, range, granted) }
        val sessions = sessionsJob.await()
        val healthDao = runCatching { dev.watchtracker.data.db.HealthDatabase.get(context).dao() }.getOrNull()
        val hr = hrJob.await().flatMap { r -> r.samples.map { HrPoint(it.time, it.beatsPerMinute.toInt()) } }.sortedBy { it.time }

        sessions.map { s ->
            async {
                val type = typeOf(s.exerciseType)
                val routeResult = s.exerciseRouteResult
                val id = "hc:${s.metadata.id}"
                // A route Health Connect wants consent for may already be on the phone: one the
                // user allowed here before, or one the main sync cached.
                val route = (routeResult as? ExerciseRouteResult.Data)?.exerciseRoute?.let(::toPoints)?.takeIf { it.size >= 2 }
                    ?: routes.get(id)
                    ?: runCatching {
                        healthDao?.route(s.metadata.id)?.let { e ->
                            dev.watchtracker.data.db.WorkoutCodec.decodeRoute(s.startTime.toEpochMilli(), e.points)
                                .map { RoutePoint(it.time, it.latitude, it.longitude, it.altitudeM) }
                        }
                    }.getOrNull()?.takeIf { it.size >= 2 }
                    ?: emptyList()
                val windowHr = hr.filter { it.time >= s.startTime && it.time <= s.endTime }
                val sessionRange = TimeRangeFilter.between(s.startTime, s.endTime)
                val aggregate = runCatching {
                    val metrics = buildSet {
                        if (HealthPermission.getReadPermission(DistanceRecord::class) in granted) add(DistanceRecord.DISTANCE_TOTAL)
                        if (HealthPermission.getReadPermission(ElevationGainedRecord::class) in granted) add(ElevationGainedRecord.ELEVATION_GAINED_TOTAL)
                        if (HealthPermission.getReadPermission(androidx.health.connect.client.records.TotalCaloriesBurnedRecord::class) in granted) {
                            add(androidx.health.connect.client.records.TotalCaloriesBurnedRecord.ENERGY_TOTAL)
                        }
                    }
                    if (metrics.isEmpty()) null else client.aggregate(AggregateRequest(metrics, sessionRange))
                }.getOrNull()
                CardioSession(
                    id = id,
                    source = CardioSource.HEALTH_CONNECT,
                    type = type,
                    title = s.title?.takeIf { it.isNotBlank() } ?: type.label,
                    start = s.startTime,
                    end = s.endTime,
                    distanceM = aggregate?.get(DistanceRecord.DISTANCE_TOTAL)?.inMeters?.takeIf { it > 0 },
                    elevationGainM = aggregate?.get(ElevationGainedRecord.ELEVATION_GAINED_TOTAL)?.inMeters,
                    route = route,
                    heartRate = windowHr,
                    calories = aggregate?.get(androidx.health.connect.client.records.TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.takeIf { it > 0 },
                    routeNeedsConsent = routeResult is ExerciseRouteResult.ConsentRequired && route.isEmpty(),
                )
            }
        }.map { it.await() }
    }

    companion object {
        fun toPoints(route: ExerciseRoute): List<RoutePoint> =
            route.route.map { RoutePoint(it.time, it.latitude, it.longitude, it.altitude?.inMeters) }

        /** The Health Connect session id behind a merged session id, for route consent requests. */
        fun healthConnectId(sessionId: String): String? = sessionId.removePrefix("hc:").takeIf { sessionId.startsWith("hc:") }

        fun typeOf(exerciseType: Int): CardioType = when (exerciseType) {
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> CardioType.RUN
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> CardioType.WALK
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> CardioType.HIKE
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> CardioType.RIDE
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> CardioType.SWIM
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING,
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE -> CardioType.ROW
            else -> CardioType.OTHER
        }
    }
}
