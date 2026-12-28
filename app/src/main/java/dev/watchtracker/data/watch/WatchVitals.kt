package dev.watchtracker.data.watch

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.TimedValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Duration
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One five-minute window from the OpenWatch watch app: mean heart rate, RMSSD from its
 * beat-to-beat intervals (null below 30 clean beats), mean skin temperature in degrees Celsius,
 * and [n], the number of clean beats. Newer watch apps add SDNN, pNN50 and mean NN from the same
 * beats, and wrist movement from the accelerometer; older ones leave those null.
 */
data class WatchVital(
    val t: Long,
    val hr: Double?,
    val rmssd: Double?,
    val skin: Double?,
    val n: Int,
    /** Breaths per minute estimated on the watch from the beat rhythm. */
    val br: Double? = null,
    /** Standard deviation of normal beat intervals in the window, ms. */
    val sdnn: Double? = null,
    /** Percent of successive normal beats more than 50 ms apart. */
    val pnn50: Double? = null,
    /** Mean normal beat interval, ms. */
    val nn: Double? = null,
    /** Movement index, milli-g (0 when perfectly still). */
    val mv: Double? = null,
    /** Minutes of the window with no wrist movement. */
    val still: Int? = null,
    /** Minutes of the window the accelerometer covered. */
    val am: Int? = null,
)

/** Wire format and merge rules for what the watch app sends. */
object WatchVitals {
    const val PATH = "/openwatch/vitals"

    /**
     * Parses the watch payload, a JSON array of {t, n, hr?, rmssd?, skin?, br?, sdnn?, pnn50?, nn?,
     * mv?, still?, am?}; unknown keys are ignored and bad entries skipped, so old and new watch
     * apps both parse.
     */
    fun parse(json: String): List<WatchVital> = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.toVital() }
    }.getOrDefault(emptyList())

    internal fun encode(entries: List<WatchVital>): String {
        val array = JSONArray()
        entries.forEach { v ->
            array.put(
                JSONObject().put("t", v.t).put("n", v.n)
                    .putOpt("hr", v.hr).putOpt("rmssd", v.rmssd).putOpt("skin", v.skin).putOpt("br", v.br)
                    .putOpt("sdnn", v.sdnn).putOpt("pnn50", v.pnn50).putOpt("nn", v.nn)
                    .putOpt("mv", v.mv).putOpt("still", v.still).putOpt("am", v.am),
            )
        }
        return array.toString()
    }

    private fun JSONObject.toVital(): WatchVital? {
        val t = optLong("t").takeIf { it > 0 } ?: return null
        return WatchVital(
            t = t,
            hr = optDoubleOrNull("hr")?.takeIf { it in 25.0..240.0 },
            rmssd = optDoubleOrNull("rmssd")?.takeIf { it in 1.0..300.0 },
            skin = optDoubleOrNull("skin")?.takeIf { it in 25.0..42.0 },
            n = optInt("n"),
            br = optDoubleOrNull("br")?.takeIf { it in 5.0..35.0 },
            sdnn = optDoubleOrNull("sdnn")?.takeIf { it in 1.0..400.0 },
            pnn50 = optDoubleOrNull("pnn50")?.takeIf { it in 0.0..100.0 },
            nn = optDoubleOrNull("nn")?.takeIf { it in 250.0..2500.0 },
            mv = optDoubleOrNull("mv")?.takeIf { it in 0.0..5000.0 },
            still = optIntOrNull("still")?.takeIf { it in 0..10 },
            am = optIntOrNull("am")?.takeIf { it in 1..10 },
        )
    }

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeUnless { it.isNaN() } else null

    private fun JSONObject.optIntOrNull(key: String): Int? = optDoubleOrNull(key)?.toInt()

    /**
     * Heart rate from the watch fills the time Health Connect has no reading for, so the latest
     * minutes show even while Samsung Health is still holding its export back. Each window is one
     * reading at its midpoint; any Health Connect sample within [near] of it wins.
     */
    fun mergeHr(healthConnect: List<HrSample>, watch: List<HrSample>, near: Duration = Duration.ofMinutes(8)): List<HrSample> {
        if (healthConnect.isEmpty()) return watch
        val times = healthConnect.map { it.time.toEpochMilli() }.sorted()
        return (healthConnect + watch.filter { w ->
            val t = w.time.toEpochMilli()
            val i = times.binarySearch(t).let { if (it < 0) -it - 1 else it }
            val nearest = listOfNotNull(times.getOrNull(i - 1), times.getOrNull(i)).minOfOrNull { abs(it - t) }
            nearest == null || nearest > near.toMillis()
        }).sortedBy { it.time }
    }

    /**
     * Health Connect's HRV first: watch samples only fill time Health Connect has nothing for
     * (no reading within 12 hours), so one night never averages two different methods.
     */
    /**
     * One reading per [within] (oldest kept), oldest first: the same measurement reaching us both
     * through Health Connect and straight from Samsung or the watch is counted once.
     */
    fun distinctReadings(readings: List<TimedValue>, within: Duration = Duration.ofMinutes(2)): List<TimedValue> {
        val out = ArrayList<TimedValue>()
        for (r in readings.sortedBy { it.time }) {
            val last = out.lastOrNull()
            if (last == null || Duration.between(last.time, r.time) > within) out += r
        }
        return out
    }

    fun mergeHrv(healthConnect: List<TimedValue>, watch: List<TimedValue>): List<TimedValue> {
        if (healthConnect.isEmpty()) return watch
        val times = healthConnect.map { it.time.toEpochMilli() }.sorted()
        val gap = Duration.ofHours(12).toMillis()
        return healthConnect + watch.filter { w ->
            val t = w.time.toEpochMilli()
            val i = times.binarySearch(t).let { if (it < 0) -it - 1 else it }
            val nearest = listOfNotNull(times.getOrNull(i - 1), times.getOrNull(i)).minOfOrNull { abs(it - t) }
            nearest == null || nearest > gap
        }
    }
}

/** Every window the watch has sent, as a small JSON file. Keeps 60 days, one entry per window start. */
class WatchVitalsStore private constructor(private val file: File) {
    private val _entries = MutableStateFlow(read())
    val entries: StateFlow<List<WatchVital>> = _entries.asStateFlow()

    @Synchronized
    fun add(incoming: List<WatchVital>) {
        if (incoming.isEmpty()) return
        val cutoff = System.currentTimeMillis() - Duration.ofDays(KEEP_DAYS).toMillis()
        val merged = (_entries.value + incoming).associateBy { it.t }.values
            .filter { it.t >= cutoff }
            .sortedBy { it.t }
        file.writeText(WatchVitals.encode(merged))
        _entries.value = merged
    }

    /** Average heart rate per window, placed at the window's midpoint. */
    fun hrSamples(): List<HrSample> =
        _entries.value.mapNotNull { v ->
            v.hr?.takeIf { it in 25.0..240.0 }?.let { HrSample(Instant.ofEpochMilli(v.t + WINDOW_MS / 2), it.roundToInt()) }
        }

    /** RMSSD per window, for [dev.watchtracker.domain.RawHealthData.hrv]. */
    fun hrvSamples(): List<TimedValue> =
        _entries.value.mapNotNull { v -> v.rmssd?.let { TimedValue(Instant.ofEpochMilli(v.t), it) } }

    /** Breathing rate per window (breaths a minute), for respiratory rate. */
    fun breathingSamples(): List<TimedValue> =
        _entries.value.mapNotNull { v -> v.br?.let { TimedValue(Instant.ofEpochMilli(v.t), it) } }

    /** Absolute skin temperature per window, in degrees Celsius. */
    fun skinSamples(): List<TimedValue> =
        _entries.value.mapNotNull { v -> v.skin?.let { TimedValue(Instant.ofEpochMilli(v.t), it) } }

    private fun read(): List<WatchVital> =
        if (file.exists()) WatchVitals.parse(runCatching { file.readText() }.getOrDefault("[]")) else emptyList()

    companion object {
        private const val KEEP_DAYS = 60L
        /** The watch summarises five minutes at a time. */
        private const val WINDOW_MS = 5 * 60_000L

        @Volatile
        private var instance: WatchVitalsStore? = null

        fun get(context: Context): WatchVitalsStore = instance ?: synchronized(this) {
            instance ?: WatchVitalsStore(File(context.applicationContext.filesDir, "watch_vitals.json")).also { instance = it }
        }
    }
}

/**
 * Receives everything the OpenWatch watch app sends over the Wearable Data Layer: window
 * summaries, its status (answered with the profile body composition needs) and on-demand
 * measurements.
 */
class WatchVitalsListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path == TemplateTransfer.ACK) {
            TemplateTransfer.acknowledge(event.sourceNodeId, event.data)
            return
        }
        val body = String(event.data, Charsets.UTF_8)
        when (event.path) {
            WatchVitals.PATH -> {
                val vitals = WatchVitals.parse(body)
                WatchVitalsStore.get(this).add(vitals)
                Log.i("WatchVitals", "received ${vitals.size} windows from ${event.sourceNodeId}")
            }
            WatchLink.STATUS_PATH -> {
                WatchLink.parseStatus(body)?.let { WatchStatusStore.get(this).save(it) }
                WatchLink.replyProfile(this, event.sourceNodeId)
            }
            WatchLink.MEASURE_PATH -> {
                val m = WatchLink.parseMeasurement(body)
                if (m != null) WatchMeasureStore.get(this).add(m)
                Log.i("WatchVitals", "received measurement ${m?.javaClass?.simpleName}")
            }
        }
    }
}
