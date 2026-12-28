package dev.watchtracker.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HrSample(val time: Instant, val bpm: Int)

data class TimedValue(val time: Instant, val value: Double)

/** Ordered top-to-bottom as drawn on a hypnogram. */
enum class SleepStage(val label: String) {
    AWAKE("Awake"),
    REM("REM"),
    LIGHT("Light"),
    DEEP("Deep"),

    /** Asleep, but the source didn't say which stage. */
    SLEEPING("Asleep"),
}

data class StageSpan(val start: Instant, val end: Instant, val stage: SleepStage) {
    val duration: Duration get() = Duration.between(start, end)
}

data class SleepSession(
    val start: Instant,
    val end: Instant,
    val stages: List<StageSpan>,
    val manual: ManualSleepKind? = null,
) {
    val duration: Duration get() = Duration.between(start, end)
}

data class Workout(
    val start: Instant,
    val end: Instant,
    val type: String,
    val title: String?,
    /** Health Connect record id, used to request route consent for this session. */
    val id: String = "",
    /** Package name of the app that recorded it. */
    val origin: String = "",
    val notes: String? = null,
    val distanceM: Double? = null,
    val totalKcal: Double? = null,
    val elevationM: Double? = null,
    val avgSpeedMps: Double? = null,
    val maxSpeedMps: Double? = null,
    val avgPowerW: Double? = null,
    /** Steps per minute when running or walking, revolutions per minute when cycling. */
    val avgCadence: Double? = null,
    val laps: List<WorkoutLap> = emptyList(),
    val segments: List<WorkoutSegment> = emptyList(),
    val route: List<RoutePoint> = emptyList(),
    val routeStatus: RouteStatus = RouteStatus.NONE,
)

data class WorkoutLap(val start: Instant, val end: Instant, val distanceM: Double?)

/** A set or interval inside a workout; [type] is Health Connect's segment type name. */
data class WorkoutSegment(val start: Instant, val end: Instant, val type: String, val repetitions: Int)

data class RoutePoint(val time: Instant, val latitude: Double, val longitude: Double, val altitudeM: Double?)

/** Whether a GPS route is available, needs a one-time consent from the user, or doesn't exist. */
enum class RouteStatus { NONE, AVAILABLE, CONSENT_REQUIRED }

data class BloodPressure(val time: Instant, val systolic: Double, val diastolic: Double)

/** Groups of data whose sources are ranked separately, so one app can win for sleep and another for weight. */
enum class SourceCategory(val label: String) {
    ACTIVITY("Steps and activity"),
    HEART("Heart rate and HRV"),
    SLEEP("Sleep"),
    WORKOUTS("Workouts"),
    BODY("Body composition"),
    VITALS("Vitals"),
    NUTRITION("Nutrition and hydration"),
}

data class DailyActivity(
    val steps: Long?,
    val activeKcal: Double?,
    val totalKcal: Double?,
    val distanceM: Double? = null,
    val floors: Double? = null,
    val elevationM: Double? = null,
    val hydrationL: Double? = null,
    val nutritionKcal: Double? = null,
    val proteinG: Double? = null,
    val carbsG: Double? = null,
    val fatG: Double? = null,
)

/** Everything read from the data source, before any scoring. */
data class RawHealthData(
    val zone: ZoneId,
    val heartRate: List<HrSample>,
    val restingHr: List<TimedValue>,
    val hrv: List<TimedValue>,
    val sleep: List<SleepSession>,
    val workouts: List<Workout>,
    val spo2: List<TimedValue>,
    val respiratoryRate: List<TimedValue>,
    val activity: Map<LocalDate, DailyActivity>,
    /** Data types we asked for but weren't allowed to read. */
    val missingTypes: Set<String> = emptySet(),
    /** Package names of every app that wrote recent data, used to suggest the right source. */
    val originsWithData: Set<String> = emptySet(),
    val weightKg: List<TimedValue> = emptyList(),
    val bodyFatPct: List<TimedValue> = emptyList(),
    val leanMassKg: List<TimedValue> = emptyList(),
    val boneMassKg: List<TimedValue> = emptyList(),
    val bodyWaterKg: List<TimedValue> = emptyList(),
    /** Basal metabolic rate in kcal per day. */
    val bmrKcal: List<TimedValue> = emptyList(),
    val heightM: List<TimedValue> = emptyList(),
    /** ml/kg/min. */
    val vo2max: List<TimedValue> = emptyList(),
    /** Nightly skin temperature deviation from the wearer's baseline, in degrees Celsius. */
    val skinTempDeltaC: List<TimedValue> = emptyList(),
    val bloodPressure: List<BloodPressure> = emptyList(),
    /** mmol/L. */
    val bloodGlucose: List<TimedValue> = emptyList(),
    /** Apps that wrote each category recently, regardless of which one is used. */
    val originsByCategory: Map<SourceCategory, Set<String>> = emptyMap(),
    /** Extras read straight from Samsung Health (Energy Score, sleep score, skin temperature). */
    val samsung: SamsungDirectData = SamsungDirectData(),
    /** Absolute skin temperature in degrees Celsius from the OpenWatch watch app, per five-minute window. */
    val watchSkinC: List<TimedValue> = emptyList(),
    /** Skeletal muscle mass in kg from the watch's body composition sensor (Health Connect has no such type). */
    val skeletalMuscleKg: List<TimedValue> = emptyList(),
)

data class UserSettings(
    val age: Int = 25,
    /** 0 means "estimate from age". */
    val maxHrOverride: Int = 0,
    val sleepNeedHours: Double = 8.0,
    /** The user's usual bedtime and wake time; null until they set a sleep schedule. */
    val bedtime: java.time.LocalTime? = null,
    val wakeTime: java.time.LocalTime? = null,
    /** From the profile, not saved with settings; picks the max HR formula. */
    val sex: Sex = Sex.UNSPECIFIED,
    /** Source of the last accepted goal, never a request for automatic changes. */
    val sleepGoalFromHistory: Boolean = false,
    val zonePreferences: ZonePreferences = ZonePreferences(),
    val calculations: CalculationPreferences = CalculationPreferences(),
) {
    /** Gulati formula for women, Tanaka otherwise; both beat 220 - age for adults. */
    val heartZones: HeartZones get() = zonePreferences.resolve(maxHr) ?: HeartZones.maximum(maxHr)
    val maxHr: Int get() = if (maxHrOverride > 0) maxHrOverride else Personalise.maxHr(sex, age).bpm
}

data class SleepSummary(
    val start: Instant,
    val end: Instant,
    val inBed: Duration,
    val asleep: Duration,
    val need: Duration,
    val stageTotals: Map<SleepStage, Duration>,
    /** Stages of the longest session, for the hypnogram. */
    val stages: List<StageSpan>,
    val efficiency: Double,
    val performance: Int,
)

data class RecoveryDetail(
    val baselineRhr: Double?,
    val baselineHrv: Double?,
    val baselineNights: Int,
    val usedHrv: Boolean,
) {
    val calibrating: Boolean get() = baselineNights < Scoring.MIN_BASELINE_NIGHTS
}

data class WorkoutSummary(
    val start: Instant,
    val end: Instant,
    val type: String,
    val title: String?,
    val avgHr: Int?,
    val maxHr: Int?,
    val strain: Double?,
    /** The workout as read, with distance, pace, route and laps when the source provides them. */
    val source: Workout? = null,
) {
    val duration: Duration get() = Duration.between(start, end)
}

data class DayMetrics(
    val date: LocalDate,
    val recovery: Int?,
    val recoveryDetail: RecoveryDetail?,
    val strain: Double?,
    /** Minutes spent in HR zones 1..5 (index 0..4). */
    val zoneMinutes: List<Double>,
    val sleep: SleepSummary?,
    val restingHr: Int?,
    val restingHrEstimated: Boolean,
    val hrv: Double?,
    val respiratoryRate: Double?,
    val spo2: Double?,
    val steps: Long?,
    val activeKcal: Double?,
    val avgHr: Int?,
    val peakHr: Int?,
    val hrSamples: List<HrSample>,
    val workouts: List<WorkoutSummary>,
    val stress: StressSummary? = null,
    /** Average skin temperature deviation overnight, in degrees Celsius. */
    val skinTempDeltaC: Double? = null,
    val distanceM: Double? = null,
    /** Samsung Health's own scores for this day, when the direct connection is on. */
    val samsungEnergyScore: Int? = null,
    val samsungSleepScore: Int? = null,
    val heartZones: HeartZones? = null,
    /** Recorded daily total, kept separate from active calories and workout energy. */
    val totalKcal: Double? = null,
)

/** 0–3 scale. */
data class StressPoint(val time: Instant, val level: Double, val context: StressContext)

/** What the body was doing when a stress reading was taken. */
enum class StressContext { SLEEP, ACTIVITY, OTHER }

data class StressSummary(
    /** Every reading across the day, including sleep and workouts. */
    val points: List<StressPoint>,
    /** Average outside sleep and workouts: the headline stress number. */
    val average: Double,
    /** Minutes at low (0–1), medium (1–2) and high (2–3) stress, per context. */
    val minutes: Map<StressContext, Map<StressLevel, Double>>,
    /** Longest unbroken stretch of high stress outside workouts. */
    val longestHigh: Pair<Instant, Duration>?,
) {
    fun minutesFor(context: StressContext?): Map<StressLevel, Double> =
        if (context != null) {
            minutes[context].orEmpty()
        } else {
            StressLevel.entries.associateWith { level -> minutes.values.sumOf { it[level] ?: 0.0 } }
        }
}

enum class StressLevel(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High");

    companion object {
        fun of(level: Double): StressLevel = when {
            level < 1.0 -> LOW
            level < 2.0 -> MEDIUM
            else -> HIGH
        }
    }
}

enum class RecoveryZone(val label: String, val advice: String) {
    GREEN("Green", "Your body is primed. A good day to push training."),
    YELLOW("Yellow", "Maintaining. Train as planned, but listen to your body."),
    RED("Red", "Recovery is low. Prioritise rest, sleep and easy movement.");

    companion object {
        fun of(score: Int): RecoveryZone = when {
            score >= 67 -> GREEN
            score >= 34 -> YELLOW
            else -> RED
        }
    }
}
