package dev.watchtracker.data.cycle

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalBodyTemperatureRecord
import androidx.health.connect.client.records.CervicalMucusRecord
import androidx.health.connect.client.records.IntermenstrualBleedingRecord
import androidx.health.connect.client.records.MenstruationFlowRecord
import androidx.health.connect.client.records.MenstruationPeriodRecord
import androidx.health.connect.client.records.OvulationTestRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SexualActivityRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.domain.cycle.CycleData
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.MucusType
import dev.watchtracker.domain.cycle.OvulationResult
import dev.watchtracker.domain.cycle.PeriodSpan
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

/** Health Connect record types read for cycle tracking. */
val CYCLE_RECORD_TYPES: Set<KClass<out Record>> = setOf(
    MenstruationPeriodRecord::class,
    MenstruationFlowRecord::class,
    OvulationTestRecord::class,
    CervicalMucusRecord::class,
    BasalBodyTemperatureRecord::class,
    IntermenstrualBleedingRecord::class,
    SexualActivityRecord::class,
)

/** Read permissions for cycle tracking; request them only after the user opts in. */
val CYCLE_PERMISSIONS: Set<String> = CYCLE_RECORD_TYPES.map { HealthPermission.getReadPermission(it) }.toSet()

/**
 * Reads cycle records from Health Connect, written by any app (Samsung Health, Fitbit, Flo, Clue,
 * Natural Cycles). Separate from [HealthConnectSource] so cycle data is only touched when the user
 * opted in. Read-only.
 */
class CycleSource(private val context: Context) {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    val available: Boolean get() = HealthConnectSource.sdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    suspend fun grantedPermissions(): Set<String> =
        if (!available) emptySet() else runCatching { client.permissionController.getGrantedPermissions() }.getOrDefault(emptySet())

    /** Cycle permissions still missing. */
    suspend fun missingPermissions(): Set<String> = CYCLE_PERMISSIONS - grantedPermissions()

    /** The last [months] months of cycle records the user allowed; types without permission are skipped. */
    suspend fun load(zone: ZoneId, months: Long = 13): CycleData = coroutineScope {
        val granted = grantedPermissions()
        if (granted.isEmpty()) return@coroutineScope CycleData()
        val now = Instant.now()
        val range = TimeRangeFilter.between(now.minus(months * 31, ChronoUnit.DAYS), now)

        suspend fun <T : Record> read(type: KClass<T>): List<T> {
            if (HealthPermission.getReadPermission(type) !in granted) return emptyList()
            return runCatching {
                val out = mutableListOf<T>()
                var token: String? = null
                do {
                    val page = client.readRecords(ReadRecordsRequest(type, range, pageSize = 1000, pageToken = token))
                    out += page.records
                    token = page.pageToken
                } while (token != null)
                out
            }.getOrDefault(emptyList())
        }

        val periods = async { read(MenstruationPeriodRecord::class) }
        val flows = async { read(MenstruationFlowRecord::class) }
        val tests = async { read(OvulationTestRecord::class) }
        val mucus = async { read(CervicalMucusRecord::class) }
        val bbt = async { read(BasalBodyTemperatureRecord::class) }
        val bleeding = async { read(IntermenstrualBleedingRecord::class) }
        val intimacy = async { read(SexualActivityRecord::class) }

        fun day(time: Instant, offset: ZoneOffset?): LocalDate = time.atZone(offset ?: zone).toLocalDate()

        val all: List<Record> = periods.await() + flows.await() + tests.await() + mucus.await() + bbt.await() + bleeding.await() + intimacy.await()
        CycleData(
            periods = periods.await().map { PeriodSpan(day(it.startTime, it.startZoneOffset), day(it.endTime.minusMillis(1), it.endZoneOffset)) },
            flow = flows.await().sortedBy { it.time }.map { r -> day(r.time, r.zoneOffset) to toFlow(r.flow) }.toMap(),
            ovulationTests = tests.await().sortedBy { it.time }.mapNotNull { r -> toOvulation(r.result)?.let { day(r.time, r.zoneOffset) to it } }.toMap(),
            mucus = mucus.await().sortedBy { it.time }.mapNotNull { r -> toMucus(r.appearance)?.let { day(r.time, r.zoneOffset) to it } }.toMap(),
            // The first reading of the morning is the basal one; later readings are ignored.
            basalTempC = bbt.await().sortedByDescending { it.time }
                .associate { r -> day(r.time, r.zoneOffset) to r.temperature.inCelsius }
                .filterValues { it in 34.0..39.0 },
            spotting = bleeding.await().map { day(it.time, it.zoneOffset) }.toSet(),
            intimacy = intimacy.await().map { day(it.time, it.zoneOffset) }.toSet(),
            origins = all.map { it.metadata.dataOrigin.packageName }.toSet(),
        )
    }

    private fun toFlow(value: Int): Flow = when (value) {
        MenstruationFlowRecord.FLOW_LIGHT -> Flow.LIGHT
        MenstruationFlowRecord.FLOW_MEDIUM -> Flow.MEDIUM
        MenstruationFlowRecord.FLOW_HEAVY -> Flow.HEAVY
        // Unknown flow still means bleeding was logged.
        else -> Flow.MEDIUM
    }

    private fun toOvulation(value: Int): OvulationResult? = when (value) {
        OvulationTestRecord.RESULT_POSITIVE -> OvulationResult.POSITIVE
        OvulationTestRecord.RESULT_HIGH -> OvulationResult.HIGH
        OvulationTestRecord.RESULT_NEGATIVE -> OvulationResult.NEGATIVE
        OvulationTestRecord.RESULT_INCONCLUSIVE -> OvulationResult.INCONCLUSIVE
        else -> null
    }

    private fun toMucus(value: Int): MucusType? = when (value) {
        CervicalMucusRecord.APPEARANCE_DRY -> MucusType.DRY
        CervicalMucusRecord.APPEARANCE_STICKY -> MucusType.STICKY
        CervicalMucusRecord.APPEARANCE_CREAMY -> MucusType.CREAMY
        CervicalMucusRecord.APPEARANCE_WATERY -> MucusType.WATERY
        CervicalMucusRecord.APPEARANCE_EGG_WHITE -> MucusType.EGG_WHITE
        CervicalMucusRecord.APPEARANCE_UNUSUAL -> MucusType.UNUSUAL
        else -> null
    }
}
