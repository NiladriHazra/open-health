package dev.watchtracker.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One heart-rate sample; [recordStartMs]/[recordEndMs] keep the parent record's span for window filtering. */
@Entity(
    tableName = "hr_sample",
    primaryKeys = ["recordId", "timeMs"],
    indices = [Index("recordEndMs"), Index("recordId")],
)
data class HrSampleEntity(
    val recordId: String,
    val timeMs: Long,
    val bpm: Int,
    val recordStartMs: Long,
    val recordEndMs: Long,
    val origin: String,
)

/** A sleep session; stages are packed by [StageCodec] so a read needs no child-table join. */
@Entity(tableName = "sleep_session", indices = [Index("endMs")])
data class SleepEntity(
    @PrimaryKey val id: String,
    val startMs: Long,
    val endMs: Long,
    val stages: String,
    val origin: String,
)

/**
 * An exercise session. Laps and segments are packed by [WorkoutCodec]; the GPS route lives in
 * [RouteEntity] so listing workouts never loads thousands of points.
 */
@Entity(tableName = "workout", indices = [Index("endMs")])
data class WorkoutEntity(
    @PrimaryKey val id: String,
    val startMs: Long,
    val endMs: Long,
    val type: String,
    val title: String?,
    val origin: String,
    val notes: String? = null,
    val laps: String = "",
    val segments: String = "",
    /** Name of a [dev.watchtracker.domain.RouteStatus]. */
    val routeStatus: String = "NONE",
)

/** A workout's GPS track, packed by [WorkoutCodec.encodeRoute]. */
@Entity(tableName = "workout_route")
data class RouteEntity(
    @PrimaryKey val workoutId: String,
    val points: String,
)

/** Kinds of single-instant measurements stored in [PointEntity]. */
enum class PointKind {
    RHR, HRV, SPO2, RESP,
    WEIGHT, BODY_FAT, LEAN_MASS, BONE_MASS, BODY_WATER, BMR, HEIGHT,
    VO2MAX, SKIN_TEMP, BLOOD_PRESSURE, GLUCOSE,
}

@Entity(tableName = "point_metric", indices = [Index("kind", "timeMs")])
data class PointEntity(
    @PrimaryKey val id: String,
    val kind: PointKind,
    val timeMs: Long,
    val value: Double,
    val origin: String,
    /** Second value for paired readings (diastolic for blood pressure). */
    val value2: Double? = null,
)

/** Totals over a span (distance, calories, climb), used to fill in workout stats. */
enum class IntervalKind { DISTANCE, TOTAL_KCAL, ELEVATION }

@Entity(tableName = "interval_metric", indices = [Index("kind", "endMs")])
data class IntervalEntity(
    @PrimaryKey val id: String,
    val kind: IntervalKind,
    val startMs: Long,
    val endMs: Long,
    val value: Double,
    val origin: String,
)

/** Sampled series recorded during workouts. */
enum class SeriesKind { SPEED, POWER, CYCLING_CADENCE, STEPS_CADENCE }

@Entity(
    tableName = "series_sample",
    primaryKeys = ["recordId", "timeMs"],
    indices = [Index("kind", "timeMs"), Index("recordId")],
)
data class SeriesEntity(
    val recordId: String,
    val timeMs: Long,
    val kind: SeriesKind,
    val value: Double,
    val origin: String,
)

/** Health Connect's de-duplicated daily aggregates, one row per day per app that wrote data. */
@Entity(tableName = "daily_activity", primaryKeys = ["epochDay", "origin"])
data class DailyActivityEntity(
    val epochDay: Long,
    val steps: Long?,
    val activeKcal: Double?,
    val totalKcal: Double?,
    val origin: String = "",
    val distanceM: Double? = null,
    val floors: Double? = null,
    val elevationM: Double? = null,
    val hydrationL: Double? = null,
    val nutritionKcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(@PrimaryKey val key: String, val value: String)
