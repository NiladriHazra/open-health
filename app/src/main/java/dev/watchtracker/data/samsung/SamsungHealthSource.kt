package dev.watchtracker.data.samsung

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.samsung.android.sdk.health.data.HealthDataService
import com.samsung.android.sdk.health.data.HealthDataStore
import com.samsung.android.sdk.health.data.data.HealthDataPoint
import com.samsung.android.sdk.health.data.error.ErrorCode
import com.samsung.android.sdk.health.data.error.HealthDataException
import com.samsung.android.sdk.health.data.error.ResolvablePlatformException
import com.samsung.android.sdk.health.data.permission.AccessType
import com.samsung.android.sdk.health.data.permission.Permission
import com.samsung.android.sdk.health.data.request.DataType
import com.samsung.android.sdk.health.data.request.DataTypes
import com.samsung.android.sdk.health.data.request.LocalDateFilter
import com.samsung.android.sdk.health.data.request.LocalTimeFilter
import com.samsung.android.sdk.health.data.request.ReadDataRequest
import dev.watchtracker.domain.SamsungBody
import dev.watchtracker.domain.SamsungDay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

/** One night's readings from Samsung Health, oldest first. */
data class NightVitals(val spo2: List<Pair<java.time.Instant, Double>>, val skinC: List<Pair<java.time.Instant, Double>>)

/** Where the direct Samsung Health connection stands, from the app's point of view. */
enum class SamsungStatus {
    /** Samsung Health isn't on this phone. */
    NOT_INSTALLED,

    /** Samsung Health is too old for the Data SDK (needs 6.30.2 or later). */
    UPDATE_REQUIRED,

    /** Installed but disabled, or never opened, so it can't answer yet. */
    NOT_READY,

    /** Samsung refused this app: no partnership yet and developer mode for data read is off. */
    DEVELOPER_MODE_OFF,

    /** Connected, but the user hasn't allowed any of our read types. */
    NO_PERMISSION,

    /** Some read types allowed; the extras we need are not all among them. */
    PARTIAL,
    READY,

    /** A transient failure (timeout, disconnected); worth retrying later. */
    UNAVAILABLE,
    ;

    val canRead: Boolean get() = this == READY || this == PARTIAL

    companion object {
        /** Maps a Data SDK error code to a status the UI can act on. */
        fun fromErrorCode(code: Int?): SamsungStatus = when (code) {
            ErrorCode.ERR_PLATFORM_NOT_INSTALLED -> NOT_INSTALLED
            ErrorCode.ERR_OLD_VERSION_PLATFORM -> UPDATE_REQUIRED
            ErrorCode.ERR_PLATFORM_DISABLED, ErrorCode.ERR_PLATFORM_NOT_INITIALIZED -> NOT_READY
            ErrorCode.ERR_INVALID_CALLER, ErrorCode.ERR_ACCESS_CONTROL, ErrorCode.ERR_INVALID_PLATFORM_SIGNATURE,
            ErrorCode.ERR_INVALID_UID,
            -> DEVELOPER_MODE_OFF
            ErrorCode.ERR_NO_USER_PERMISSION -> NO_PERMISSION
            else -> UNAVAILABLE
        }
    }
}

/**
 * Samsung Health Data SDK access. Only reads what Health Connect doesn't carry (Energy Score,
 * sleep score, skin temperature, sleep goal); every shared measurement keeps coming from Health
 * Connect so nothing is counted twice.
 */
class SamsungHealthSource(context: Context) {
    private val app = context.applicationContext
    private val store: HealthDataStore by lazy { HealthDataService.getStore(app) }

    /** Installed and usable: the Data SDK itself needs Android 10 or later. */
    fun isInstalled(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && try {
        app.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    suspend fun status(): SamsungStatus {
        if (!isInstalled()) return SamsungStatus.NOT_INSTALLED
        return try {
            statusFor(store.getGrantedPermissions(PERMISSIONS))
        } catch (e: HealthDataException) {
            Log.w(TAG, "status: ${e.errorCode} ${e.errorMessage}")
            SamsungStatus.fromErrorCode(e.errorCode)
        } catch (e: Exception) {
            Log.w(TAG, "status failed", e)
            SamsungStatus.UNAVAILABLE
        }
    }

    /**
     * Opens Samsung's own permission screen. A fixable platform problem (Samsung Health needs an
     * update or to be opened once) is handed to Samsung's resolution UI instead.
     */
    suspend fun requestPermissions(activity: Activity): SamsungStatus {
        if (!isInstalled()) return SamsungStatus.NOT_INSTALLED
        return try {
            statusFor(store.requestPermissions(PERMISSIONS, activity))
        } catch (e: ResolvablePlatformException) {
            if (e.hasResolution) e.resolve(activity)
            SamsungStatus.fromErrorCode(e.errorCode)
        } catch (e: HealthDataException) {
            Log.w(TAG, "requestPermissions: ${e.errorCode} ${e.errorMessage}")
            SamsungStatus.fromErrorCode(e.errorCode)
        }
    }

    /**
     * Reads the Samsung-only extras for [from]..[to] (inclusive local dates). Each type is read on
     * its own so one refused type doesn't lose the others.
     */
    suspend fun readDays(from: LocalDate, to: LocalDate): Map<LocalDate, SamsungDay> {
        val energy = safely("energy") { energy(from, to) }.orEmpty()
        val sleep = safely("sleep") { sleepScores(from, to) }.orEmpty()
        val skin = safely("skin") { skinTemps(from, to) }.orEmpty()
        val goal = safely("goal") { sleepGoal(to) }
        val dates = energy.keys + sleep.keys + skin.keys + listOfNotNull(goal?.let { to })
        return dates.associateWith { date ->
            SamsungDay(
                date = date,
                energyScore = energy[date],
                sleepScore = sleep[date],
                skinTempC = skin[date],
                bedtimeGoal = goal?.first?.takeIf { date == to },
                wakeGoal = goal?.second?.takeIf { date == to },
            )
        }.filterValues { !it.isEmpty }
    }

    private suspend fun energy(from: LocalDate, to: LocalDate): Map<LocalDate, Int> {
        val points = readAll { token ->
            DataTypes.ENERGY_SCORE.readDataRequestBuilder
                .setLocalDateFilter(LocalDateFilter.of(from, to.plusDays(1)))
                .setPageSize(PAGE)
                .apply { token?.let(::setPageToken) }
                .build()
        }
        return points.mapNotNull { p ->
            val score = p.getValue(DataType.EnergyScoreType.ENERGY_SCORE) ?: return@mapNotNull null
            p.localStart().toLocalDate() to score.roundToInt()
        }.toMap()
    }

    /** Sleep score per morning; with naps or split nights, the longest sleep that day wins. */
    private suspend fun sleepScores(from: LocalDate, to: LocalDate): Map<LocalDate, Int> {
        val points = readAll { token ->
            DataTypes.SLEEP.readDataRequestBuilder
                .setLocalTimeFilter(window(from, to))
                .setPageSize(PAGE)
                .apply { token?.let(::setPageToken) }
                .build()
        }
        return points.mapNotNull { p ->
            val score = p.getValue(DataType.SleepType.SLEEP_SCORE) ?: return@mapNotNull null
            val length = p.getValue(DataType.SleepType.DURATION)?.toMinutes() ?: 0L
            Triple(p.localEnd().toLocalDate(), score, length)
        }.groupBy { it.first }
            .mapValues { (_, nights) -> nights.maxBy { it.third }.second }
    }

    /** Average skin temperature per night, filed under the morning the night ended. */
    private suspend fun skinTemps(from: LocalDate, to: LocalDate): Map<LocalDate, Double> {
        val points = readAll { token ->
            DataTypes.SKIN_TEMPERATURE.readDataRequestBuilder
                .setLocalTimeFilter(window(from, to))
                .setPageSize(PAGE)
                .apply { token?.let(::setPageToken) }
                .build()
        }
        return points.mapNotNull { p ->
            val temp = p.getValue(DataType.SkinTemperatureType.SKIN_TEMPERATURE) ?: return@mapNotNull null
            nightOf(p.localEnd()) to temp.toDouble()
        }.groupBy({ it.first }, { it.second })
            .mapValues { (_, temps) -> temps.average() }
    }

    /**
     * Blood oxygen and skin temperature recorded during one night, minute by minute where the
     * watch keeps a series, read straight from Samsung Health (neither reaches Health Connect).
     */
    suspend fun nightVitals(start: java.time.Instant, end: java.time.Instant): NightVitals {
        val zone = ZoneId.systemDefault()
        val filter = LocalTimeFilter.of(LocalDateTime.ofInstant(start.minusSeconds(1800), zone), LocalDateTime.ofInstant(end.plusSeconds(1800), zone))
        fun inNight(t: java.time.Instant) = !t.isBefore(start.minusSeconds(600)) && !t.isAfter(end.plusSeconds(600))
        val spo2 = safely("night spo2") {
            readAll { token -> DataTypes.BLOOD_OXYGEN.readDataRequestBuilder.setLocalTimeFilter(filter).setPageSize(PAGE).apply { token?.let(::setPageToken) }.build() }
                .flatMap { p ->
                    val series = p.getValue(DataType.BloodOxygenType.SERIES_DATA).orEmpty().map { it.startTime to it.oxygenSaturation.toDouble() }
                    series.ifEmpty { listOfNotNull(p.getValue(DataType.BloodOxygenType.OXYGEN_SATURATION)?.let { p.startTime to it.toDouble() }) }
                }.filter { inNight(it.first) && it.second in 50.0..100.0 }.sortedBy { it.first }
        }.orEmpty()
        val skin = safely("night skin") {
            readAll { token -> DataTypes.SKIN_TEMPERATURE.readDataRequestBuilder.setLocalTimeFilter(filter).setPageSize(PAGE).apply { token?.let(::setPageToken) }.build() }
                .flatMap { p ->
                    val series = p.getValue(DataType.SkinTemperatureType.SERIES_DATA).orEmpty().map { it.startTime to it.skinTemperature.toDouble() }
                    series.ifEmpty { listOfNotNull(p.getValue(DataType.SkinTemperatureType.SKIN_TEMPERATURE)?.let { p.startTime to it.toDouble() }) }
                }.filter { inNight(it.first) && it.second in 25.0..42.0 }.sortedBy { it.first }
        }.orEmpty()
        return NightVitals(spo2, skin)
    }

    /** Blood oxygen per night (filed under the morning it ended): average and lowest reading. */
    suspend fun spo2Nights(from: LocalDate, to: LocalDate): Map<LocalDate, Pair<Double, Double>> = safely("spo2 nights") {
        readAll { token -> DataTypes.BLOOD_OXYGEN.readDataRequestBuilder.setLocalTimeFilter(window(from, to)).setPageSize(PAGE).apply { token?.let(::setPageToken) }.build() }
            .mapNotNull { p ->
                val avg = p.getValue(DataType.BloodOxygenType.OXYGEN_SATURATION)?.toDouble() ?: return@mapNotNull null
                val min = p.getValue(DataType.BloodOxygenType.MIN_OXYGEN_SATURATION)?.toDouble() ?: avg
                Triple(nightOf(p.localEnd()), avg, min)
            }
            .filter { it.second in 50.0..100.0 }
            .groupBy { it.first }
            .mapValues { (_, v) -> v.map { it.second }.average() to v.minOf { it.third } }
    }.orEmpty()

    /**
     * Every body composition measurement from [from] to [to], oldest first, with implausible
     * values dropped. Null when the read failed (not allowed, or Samsung Health busy).
     */
    suspend fun bodyComposition(from: LocalDate, to: LocalDate): List<SamsungBody>? = safely("body composition") {
        val filter = LocalTimeFilter.of(from.atStartOfDay(), to.plusDays(1).atStartOfDay())
        readAll { token -> DataTypes.BODY_COMPOSITION.readDataRequestBuilder.setLocalTimeFilter(filter).setPageSize(PAGE).apply { token?.let(::setPageToken) }.build() }
            .map { p ->
                fun f(field: com.samsung.android.sdk.health.data.data.Field<Float>, range: ClosedFloatingPointRange<Double>) =
                    p.getValue(field)?.toDouble()?.takeIf { !it.isNaN() && it in range }
                SamsungBody(
                    time = p.startTime,
                    weightKg = f(DataType.BodyCompositionType.WEIGHT, 25.0..300.0),
                    fatPct = f(DataType.BodyCompositionType.BODY_FAT, 2.0..75.0),
                    fatKg = f(DataType.BodyCompositionType.BODY_FAT_MASS, 0.5..250.0),
                    skeletalMuscleKg = f(DataType.BodyCompositionType.SKELETAL_MUSCLE_MASS, 5.0..120.0),
                    waterKg = f(DataType.BodyCompositionType.TOTAL_BODY_WATER, 5.0..150.0),
                    fatFreeKg = f(DataType.BodyCompositionType.FAT_FREE_MASS, 10.0..200.0),
                    bmrKcal = p.getValue(DataType.BodyCompositionType.BASAL_METABOLIC_RATE)?.toDouble()?.takeIf { it in 500.0..5000.0 },
                )
            }
            .filterNot { it.isEmpty }
            .sortedBy { it.time }
    }

    private suspend fun sleepGoal(date: LocalDate): Pair<LocalTime, LocalTime>? {
        val filter = LocalDateFilter.of(date, date.plusDays(1))
        val bed = store.aggregateData(DataType.SleepGoalType.LAST_BED_TIME.requestBuilder.setLocalDateFilter(filter).build())
            .dataList.firstOrNull()?.value
        val wake = store.aggregateData(DataType.SleepGoalType.LAST_WAKE_UP_TIME.requestBuilder.setLocalDateFilter(filter).build())
            .dataList.firstOrNull()?.value
        return if (bed != null && wake != null) bed to wake else null
    }

    private suspend fun readAll(build: (String?) -> ReadDataRequest<HealthDataPoint>): List<HealthDataPoint> {
        val out = ArrayList<HealthDataPoint>()
        var token: String? = null
        repeat(MAX_PAGES) {
            val response = store.readData(build(token))
            out += response.dataList
            token = response.pageToken?.takeIf { it.isNotEmpty() } ?: return out
        }
        return out
    }

    private suspend fun <T> safely(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: HealthDataException) {
        Log.w(TAG, "read $what: ${e.errorCode} ${e.errorMessage}")
        null
    } catch (e: Exception) {
        Log.w(TAG, "read $what failed", e)
        null
    }

    /** Local wall-clock times of a point, in the zone it was recorded in. */
    private fun HealthDataPoint.localStart(): LocalDateTime =
        LocalDateTime.ofInstant(startTime, zoneOffset ?: ZoneId.systemDefault())

    private fun HealthDataPoint.localEnd(): LocalDateTime =
        LocalDateTime.ofInstant(endTime ?: startTime, zoneOffset ?: ZoneId.systemDefault())

    private fun window(from: LocalDate, to: LocalDate) =
        LocalTimeFilter.of(from.minusDays(1).atTime(NIGHT_START), to.plusDays(1).atStartOfDay())

    private fun statusFor(granted: Set<Permission>): SamsungStatus = when {
        granted.containsAll(CORE) -> SamsungStatus.READY
        granted.isEmpty() -> SamsungStatus.NO_PERMISSION
        else -> SamsungStatus.PARTIAL
    }

    companion object {
        const val PACKAGE = "com.sec.android.app.shealth"
        private const val TAG = "SamsungHealth"
        private const val PAGE = 500
        private const val MAX_PAGES = 20
        private val NIGHT_START: LocalTime = LocalTime.of(18, 0)

        /** A reading taken in the evening belongs to the night that ends next morning. */
        fun nightOf(time: LocalDateTime): LocalDate =
            if (time.toLocalTime() >= NIGHT_START) time.toLocalDate().plusDays(1) else time.toLocalDate()

        /** The extras we read directly; asked for first and needed for [SamsungStatus.READY]. */
        private val CORE: Set<Permission> = setOf<DataType>(
            DataTypes.ENERGY_SCORE,
            DataTypes.SLEEP,
            DataTypes.SKIN_TEMPERATURE,
            DataTypes.SLEEP_GOAL,
        ).mapTo(LinkedHashSet()) { Permission.of(it, AccessType.READ) }

        /**
         * Everything we ask to read. Beyond [CORE], these let the direct connection back up
         * Health Connect later; today they're read through Health Connect only.
         */
        val PERMISSIONS: Set<Permission> = CORE + setOf<DataType>(
            DataTypes.HEART_RATE,
            DataTypes.STEPS,
            DataTypes.EXERCISE,
            DataTypes.BODY_COMPOSITION,
            DataTypes.BLOOD_OXYGEN,
            DataTypes.USER_PROFILE,
        ).map { Permission.of(it, AccessType.READ) }
    }
}
