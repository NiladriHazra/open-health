package dev.watchtracker.data.samsung

import android.content.Context
import android.util.Log
import dev.watchtracker.domain.SamsungBody
import dev.watchtracker.domain.SamsungDay
import dev.watchtracker.domain.SamsungDirectData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Keeps a small on-phone cache of Samsung's direct extras so reads are instant, and refreshes it
 * alongside every Health Connect sync: the whole window when the cache is empty or too short,
 * otherwise just the last few days (scores for a night can land hours after waking).
 */
class SamsungDirectSync(context: Context) {
    private val app = context.applicationContext
    private val source = SamsungHealthSource(app)
    private val file = File(app.filesDir, FILE)

    /** The cached extras; empty when the direct connection was never set up. */
    fun cached(): SamsungDirectData = memory ?: load().also { memory = it }

    /**
     * Brings the cache up to date for the last [days] days. Throttled unless [force]; never
     * throws, and gives up quietly after a timeout so a slow Samsung Health can't stall a sync.
     */
    suspend fun refresh(days: Int, zone: ZoneId, force: Boolean = false): SamsungDirectData = lock.withLock {
        withContext(Dispatchers.IO) {
            val current = cached()
            val now = Instant.now()
            if (!force && current.syncedAt?.isAfter(now.minusMillis(THROTTLE_MS)) == true) return@withContext current
            // A refused or missing connection is re-checked at most every few minutes, so the
            // 15 minute worker and every app resume don't each pay for a slow round trip.
            val lastNo = lastRefusedAt
            if (!force && lastNo != null && lastNo.isAfter(now.minusMillis(REFUSED_BACKOFF_MS))) return@withContext current
            val status = withTimeoutOrNull(TIMEOUT_MS) { source.status() } ?: SamsungStatus.UNAVAILABLE
            statusFlow.value = status
            lastRefusedAt = if (status.canRead) null else now
            if (!status.canRead) return@withContext current
            val today = LocalDate.now(zone)
            val windowStart = today.minusDays(days.toLong())
            val oldest = current.days.keys.minOrNull()
            val from = if (oldest == null || oldest.isAfter(windowStart)) windowStart else today.minusDays(RECENT_DAYS)
            val fresh = withTimeoutOrNull(TIMEOUT_MS) { source.readDays(from, today) } ?: return@withContext current
            // Measurements are rare, so the whole history is read each time; a failed read keeps what we had.
            val body = withTimeoutOrNull(TIMEOUT_MS) { source.bodyComposition(today.minusDays(BODY_DAYS), today) } ?: current.body
            val merged = SamsungDirectData(
                days = (current.days.filterKeys { it.isBefore(from) } + fresh)
                    .filterKeys { !it.isBefore(today.minusDays(KEEP_DAYS)) },
                syncedAt = now,
                body = body,
            )
            Log.d(TAG, "refresh from $from: ${fresh.size} days, ${merged.days.size} cached, ${body.size} body measurements")
            save(merged)
            memory = merged
            merged
        }
    }

    /** Re-checks the connection, e.g. when Connectors or Profile opens. */
    suspend fun checkStatus(): SamsungStatus = withContext(Dispatchers.IO) {
        (withTimeoutOrNull(TIMEOUT_MS) { source.status() } ?: SamsungStatus.UNAVAILABLE).also(::remember)
    }

    suspend fun requestPermissions(activity: android.app.Activity): SamsungStatus =
        source.requestPermissions(activity).also(::remember)

    private fun remember(status: SamsungStatus) {
        statusFlow.value = status
        lastRefusedAt = if (status.canRead) null else Instant.now()
    }

    private fun load(): SamsungDirectData =
        runCatching { if (file.exists()) SamsungCodec.decode(file.readText()) else null }.getOrNull() ?: SamsungDirectData()

    private fun save(data: SamsungDirectData) {
        runCatching {
            val tmp = File(file.parentFile, "$FILE.tmp")
            tmp.writeText(SamsungCodec.encode(data))
            tmp.renameTo(file)
        }.onFailure { Log.w(TAG, "save failed", it) }
    }

    companion object {
        private const val TAG = "SamsungDirect"
        private const val FILE = "samsung_direct.json"
        private const val THROTTLE_MS = 2 * 60 * 1000L
        private const val TIMEOUT_MS = 10_000L
        private const val REFUSED_BACKOFF_MS = 10 * 60 * 1000L
        private const val RECENT_DAYS = 3L
        private const val KEEP_DAYS = 400L
        private const val BODY_DAYS = 730L
        private val lock = Mutex()

        @Volatile
        private var memory: SamsungDirectData? = null

        @Volatile
        private var lastRefusedAt: Instant? = null

        private val statusFlow = MutableStateFlow<SamsungStatus?>(null)

        /** Last known status, shared by every screen; null until first checked. */
        val status: StateFlow<SamsungStatus?> = statusFlow.asStateFlow()
    }
}

/** JSON form of [SamsungDirectData]; unknown or broken entries are skipped, never fatal. */
internal object SamsungCodec {
    fun encode(data: SamsungDirectData): String = JSONObject()
        .put("v", 1)
        .put("syncedAt", data.syncedAt?.toEpochMilli() ?: JSONObject.NULL)
        .put("days", JSONArray(data.days.values.sortedBy { it.date }.map { d ->
            JSONObject()
                .put("date", d.date.toString())
                .putOpt("energy", d.energyScore)
                .putOpt("sleepScore", d.sleepScore)
                .putOpt("skinC", d.skinTempC)
                .putOpt("bed", d.bedtimeGoal?.toString())
                .putOpt("wake", d.wakeGoal?.toString())
        }))
        .put("body", JSONArray(data.body.map { b ->
            JSONObject()
                .put("t", b.time.toEpochMilli())
                .putOpt("w", b.weightKg).putOpt("fat", b.fatPct).putOpt("fatKg", b.fatKg).putOpt("smm", b.skeletalMuscleKg)
                .putOpt("water", b.waterKg).putOpt("ffm", b.fatFreeKg).putOpt("bmr", b.bmrKcal)
        }))
        .toString()

    fun decode(json: String): SamsungDirectData {
        val o = JSONObject(json)
        val days = o.optJSONArray("days") ?: JSONArray()
        val parsed = (0 until days.length()).mapNotNull { i ->
            val d = days.optJSONObject(i) ?: return@mapNotNull null
            val date = runCatching { LocalDate.parse(d.getString("date")) }.getOrNull() ?: return@mapNotNull null
            SamsungDay(
                date = date,
                energyScore = d.optIntOrNull("energy"),
                sleepScore = d.optIntOrNull("sleepScore"),
                skinTempC = if (d.has("skinC") && !d.isNull("skinC")) d.optDouble("skinC").takeUnless { it.isNaN() } else null,
                bedtimeGoal = d.optTime("bed"),
                wakeGoal = d.optTime("wake"),
            )
        }
        val synced = if (o.has("syncedAt") && !o.isNull("syncedAt")) Instant.ofEpochMilli(o.getLong("syncedAt")) else null
        val bodyArr = o.optJSONArray("body") ?: JSONArray()
        val body = (0 until bodyArr.length()).mapNotNull { i ->
            val b = bodyArr.optJSONObject(i) ?: return@mapNotNull null
            val t = b.optLong("t").takeIf { it > 0 } ?: return@mapNotNull null
            SamsungBody(
                Instant.ofEpochMilli(t), b.optDoubleOrNull("w"), b.optDoubleOrNull("fat"), b.optDoubleOrNull("fatKg"), b.optDoubleOrNull("smm"),
                b.optDoubleOrNull("water"), b.optDoubleOrNull("ffm"), b.optDoubleOrNull("bmr"),
            ).takeUnless { it.isEmpty }
        }
        return SamsungDirectData(parsed.associateBy { it.date }, synced, body)
    }

    private fun JSONObject.optIntOrNull(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optDoubleOrNull(key: String): Double? = if (has(key) && !isNull(key)) optDouble(key).takeUnless { it.isNaN() } else null

    private fun JSONObject.optTime(key: String): LocalTime? =
        if (has(key) && !isNull(key)) runCatching { LocalTime.parse(getString(key)) }.getOrNull() else null
}
