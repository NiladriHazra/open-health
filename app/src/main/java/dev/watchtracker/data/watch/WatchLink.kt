package dev.watchtracker.data.watch

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.Wearable
import androidx.wear.remote.interactions.RemoteActivityHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import dev.watchtracker.data.ProfileStore
import dev.watchtracker.domain.Sex
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant

/** What the OpenWatch watch app last said about itself. Kept internal: it decides what the phone offers. */
data class WatchStatus(
    val receivedAt: Long,
    /** Health Platform tracker types, e.g. ECG_ON_DEMAND, SKIN_TEMPERATURE_CONTINUOUS. */
    val types: Set<String>,
    /** "off", "overnight" or "all_day". */
    val mode: String?,
    /** When the watch last closed a window with a reading. */
    val lastSample: Long?,
    val battery: Int?,
    val appVersion: String?,
) {
    val canEcg: Boolean get() = "ECG_ON_DEMAND" in types
    val canBodyComposition: Boolean get() = "BIA_ON_DEMAND" in types
    val canSpo2: Boolean get() = "SPO2_ON_DEMAND" in types
    val tracking: Boolean get() = mode != null && mode != "off"
}

/** One on-demand measurement taken on the watch. */
sealed interface WatchMeasurement {
    val t: Long

    /** A single-lead ECG: [uv] the trace in microvolts at [hz], [hr] the average rate found in it. */
    data class Ecg(override val t: Long, val hz: Double, val uv: List<Int>, val hr: Int?, val seconds: Int) : WatchMeasurement {
        val durationSeconds: Double get() = uv.size / hz
    }

    /** Body composition from the watch's BIA sensor. Masses in kg, BMR in kcal a day. */
    data class Body(
        override val t: Long,
        val fatPct: Double?,
        val fatKg: Double?,
        val skeletalMuscleKg: Double?,
        val skeletalMusclePct: Double?,
        val waterKg: Double?,
        val fatFreeKg: Double?,
        val bmrKcal: Double?,
    ) : WatchMeasurement

    /** A blood oxygen spot check. */
    data class Spo2(override val t: Long, val spo2: Int, val hr: Int?) : WatchMeasurement
}

/** Wire format for the watch's status and measurements, and the profile reply. */
object WatchLink {
    const val STATUS_PATH = "/openwatch/status"
    const val MEASURE_PATH = "/openwatch/measure"
    const val PROFILE_PATH = "/openwatch/profile"

    /** {"t", "types":[...], "mode", "last"?, "battery"?, "app"?}; null when it isn't a status. */
    fun parseStatus(json: String, now: Long = System.currentTimeMillis()): WatchStatus? = runCatching {
        val o = JSONObject(json)
        val types = o.optJSONArray("types") ?: return null
        WatchStatus(
            receivedAt = now,
            types = (0 until types.length()).mapNotNull { types.optString(it).takeIf(String::isNotBlank) }.toSet(),
            mode = o.optString("mode").takeIf { it.isNotBlank() },
            lastSample = o.optLong("last").takeIf { it > 0 },
            battery = o.optInt("battery", -1).takeIf { it in 0..100 },
            appVersion = o.optString("app").takeIf { it.isNotBlank() },
        )
    }.getOrNull()

    fun encodeStatus(s: WatchStatus): String = JSONObject()
        .put("received", s.receivedAt)
        .put("types", JSONArray(s.types.sorted()))
        .putOpt("mode", s.mode).putOpt("last", s.lastSample).putOpt("battery", s.battery).putOpt("app", s.appVersion)
        .toString()

    fun decodeStatus(json: String): WatchStatus? = runCatching {
        val o = JSONObject(json)
        parseStatus(json, o.optLong("received"))
    }.getOrNull()

    /**
     * One measurement: {"kind":"ecg","t","hz","uv":[...],"hr"?,"dur"}, {"kind":"bia","t","fat"?,
     * "fatKg"?,"smm"?,"smmPct"?,"water"?,"ffm"?,"bmr"?} or {"kind":"spo2","t","spo2","hr"?}.
     * Implausible values are dropped; a measurement with nothing usable left is null.
     */
    fun parseMeasurement(json: String): WatchMeasurement? = runCatching { JSONObject(json).toMeasurement() }.getOrNull()

    private fun JSONObject.toMeasurement(): WatchMeasurement? {
        val t = optLong("t").takeIf { it > 0 } ?: return null
        return when (optString("kind")) {
            "ecg" -> {
                val hz = num("hz")?.takeIf { it in 50.0..1000.0 } ?: return null
                val arr = optJSONArray("uv") ?: return null
                val uv = (0 until arr.length()).map { arr.optInt(it) }
                if (uv.size < hz * 5) return null
                WatchMeasurement.Ecg(t, hz, uv, num("hr")?.toInt()?.takeIf { it in 25..240 }, num("dur")?.toInt() ?: (uv.size / hz).toInt())
            }
            "bia" -> WatchMeasurement.Body(
                t,
                fatPct = num("fat")?.takeIf { it in 2.0..75.0 },
                fatKg = num("fatKg")?.takeIf { it in 0.5..250.0 },
                skeletalMuscleKg = num("smm")?.takeIf { it in 5.0..120.0 },
                skeletalMusclePct = num("smmPct")?.takeIf { it in 5.0..80.0 },
                waterKg = num("water")?.takeIf { it in 5.0..150.0 },
                fatFreeKg = num("ffm")?.takeIf { it in 10.0..200.0 },
                bmrKcal = num("bmr")?.takeIf { it in 500.0..5000.0 },
            ).takeIf { it.fatPct != null || it.skeletalMuscleKg != null }
            "spo2" -> num("spo2")?.toInt()?.takeIf { it in 70..100 }?.let { WatchMeasurement.Spo2(t, it, num("hr")?.toInt()?.takeIf { h -> h in 25..240 }) }
            else -> null
        }
    }

    fun encodeMeasurement(m: WatchMeasurement): JSONObject = when (m) {
        is WatchMeasurement.Ecg -> JSONObject().put("kind", "ecg").put("t", m.t).put("hz", m.hz).putOpt("hr", m.hr).put("dur", m.seconds).put("uv", JSONArray(m.uv))
        is WatchMeasurement.Body -> JSONObject().put("kind", "bia").put("t", m.t).putOpt("fat", m.fatPct).putOpt("fatKg", m.fatKg)
            .putOpt("smm", m.skeletalMuscleKg).putOpt("smmPct", m.skeletalMusclePct).putOpt("water", m.waterKg).putOpt("ffm", m.fatFreeKg).putOpt("bmr", m.bmrKcal)
        is WatchMeasurement.Spo2 -> JSONObject().put("kind", "spo2").put("t", m.t).put("spo2", m.spo2).putOpt("hr", m.hr)
    }

    private fun JSONObject.num(key: String): Double? = if (has(key) && !isNull(key)) optDouble(key).takeUnless { it.isNaN() } else null

    /** {"h": cm, "w": kg, "sex": "male"|"female", "age"}: only what the profile actually has. */
    fun profileJson(context: Context): String {
        val p = ProfileStore(context).profile()
        return JSONObject()
            .putOpt("h", p.heightCm?.takeIf { it in 100.0..250.0 })
            .putOpt("w", p.weightKg?.takeIf { it in 25.0..300.0 })
            .putOpt("sex", when (p.sex) { Sex.MALE -> "male"; Sex.FEMALE -> "female"; else -> null })
            .putOpt("age", p.age()?.takeIf { it in 10..100 })
            .toString()
    }

    fun replyProfile(context: Context, nodeId: String) {
        runCatching {
            Wearable.getMessageClient(context).sendMessage(nodeId, PROFILE_PATH, profileJson(context).toByteArray())
        }.onFailure { Log.w("WatchVitals", "profile reply failed", it) }
    }
}

/** Opens a measurement on the watch from the phone. */
object WatchLauncher {
    /**
     * Asks the watch to open [what] ("bia", "spo2", "ecg"): Samsung's own screen for body
     * composition and blood oxygen, OpenWatch's for ECG. True once a watch accepted it.
     */
    suspend fun open(context: Context, what: String): Boolean = withContext(Dispatchers.IO) {
        val nodes = runCatching { Wearable.getNodeClient(context).connectedNodes.await() }
            .onFailure { Log.w("WatchVitals", "no nodes", it) }.getOrNull().orEmpty()
        val helper = RemoteActivityHelper(context.applicationContext)
        val intent = Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setData(Uri.parse("openwatch://measure/$what"))
        nodes.sortedByDescending { it.isNearby }.any { node ->
            runCatching { helper.startRemoteActivity(intent, node.id).get(15, TimeUnit.SECONDS); true }
                .onFailure { Log.w("WatchVitals", "open $what on ${node.displayName} failed", it) }
                .getOrDefault(false)
        }
    }
}

/** The watch's last status, as a small JSON file. */
class WatchStatusStore private constructor(private val file: File) {
    private val _status = MutableStateFlow(read())
    val status: StateFlow<WatchStatus?> = _status.asStateFlow()

    @Synchronized
    fun save(s: WatchStatus) {
        runCatching { file.writeText(WatchLink.encodeStatus(s)) }
        _status.value = s
    }

    private fun read(): WatchStatus? = runCatching { if (file.exists()) WatchLink.decodeStatus(file.readText()) else null }.getOrNull()

    companion object {
        @Volatile
        private var instance: WatchStatusStore? = null

        fun get(context: Context): WatchStatusStore = instance ?: synchronized(this) {
            instance ?: WatchStatusStore(File(context.applicationContext.filesDir, "watch_status.json")).also { instance = it }
        }
    }
}

/** Every on-demand measurement from the watch, newest last. Keeps two years, and the newest 60 ECGs. */
class WatchMeasureStore private constructor(private val file: File) {
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<WatchMeasurement>> = _items.asStateFlow()

    @Synchronized
    fun add(m: WatchMeasurement) {
        val cutoff = Instant.now().minus(Duration.ofDays(730)).toEpochMilli()
        val all = (_items.value.filterNot { it.t == m.t && it::class == m::class } + m).filter { it.t >= cutoff }.sortedBy { it.t }
        val ecgKeep = all.filterIsInstance<WatchMeasurement.Ecg>().takeLast(MAX_ECG).toSet()
        val kept = all.filter { it !is WatchMeasurement.Ecg || it in ecgKeep }
        runCatching { file.writeText(JSONArray().apply { kept.forEach { put(WatchLink.encodeMeasurement(it)) } }.toString()) }
        _items.value = kept
    }

    private fun read(): List<WatchMeasurement> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { WatchLink.parseMeasurement(it.toString()) } }.sortedBy { it.t }
    }.getOrDefault(emptyList())

    companion object {
        private const val MAX_ECG = 60

        @Volatile
        private var instance: WatchMeasureStore? = null

        fun get(context: Context): WatchMeasureStore = instance ?: synchronized(this) {
            instance ?: WatchMeasureStore(File(context.applicationContext.filesDir, "watch_measures.json")).also { instance = it }
        }
    }
}
