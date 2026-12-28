package dev.watchtracker.wear

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.TrackerUserProfile
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** The three on-demand measurements, with the tracker each needs. */
enum class MeasureKind(val type: HealthTrackerType, val title: String) {
    ECG(HealthTrackerType.ECG_ON_DEMAND, "ECG"),
    BODY(HealthTrackerType.BIA_ON_DEMAND, "Body composition"),
    SPO2(HealthTrackerType.SPO2_ON_DEMAND, "Blood oxygen"),
}

sealed interface MeasureState {
    data object Ready : MeasureState
    data object Connecting : MeasureState
    /** [progress] 0..1; [hint] one short line, e.g. what to fix. [trace] the last few seconds of ECG. */
    data class Measuring(val progress: Float, val hint: String, val trace: List<Float> = emptyList()) : MeasureState
    /** [lines] are label to value pairs; [sent] once the phone has it. */
    data class Done(val headline: String, val lines: List<Pair<String, String>>, val sent: Boolean) : MeasureState
    data class Failed(val message: String) : MeasureState
}

/**
 * Runs one on-demand measurement through its own Health Platform connection, then keeps the
 * result in [MeasureBuffer] and sends it to the phone. Results are only ever what the sensor
 * reported; a measurement that doesn't finish is reported as such, never filled in.
 */
class Measurer(private val context: Context, private val scope: CoroutineScope, val kind: MeasureKind) {
    private val _state = MutableStateFlow<MeasureState>(MeasureState.Ready)
    val state: StateFlow<MeasureState> = _state.asStateFlow()

    private var service: HealthTrackingService? = null
    private var tracker: HealthTracker? = null
    private var timeout: Job? = null
    private var startedAt = 0L

    // ECG: samples after the settling time, with lead-off tracking.
    private val ecg = ArrayList<Float>(20_000)
    private var ecgFirstAt = 0L
    private var ecgLeadOffSince = 0L
    private var ecgContactAt = 0L
    private var lastUiAt = 0L

    fun start(profile: BodyProfile? = null) {
        stop()
        _state.value = MeasureState.Connecting
        service = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() {
                scope.launch { begin(profile) }
            }

            override fun onConnectionEnded() = Unit

            override fun onConnectionFailed(e: HealthTrackerException) {
                fail("Health Platform unavailable")
            }
        }, context.applicationContext).also { it.connectService() }
    }

    private fun begin(profile: BodyProfile?) {
        val s = service ?: return
        val t = runCatching {
            if (kind == MeasureKind.BODY && profile != null) {
                val user = TrackerUserProfile.Builder()
                    .setHeight(profile.heightCm!!.toFloat())
                    .setWeight(profile.weightKg!!.toFloat())
                    .setGender(if (profile.sex == "male") 1 else 0)
                    .setAge(profile.age!!)
                    .build()
                s.getHealthTracker(kind.type, user)
            } else {
                s.getHealthTracker(kind.type)
            }
        }.onFailure { Log.w(TAG, "tracker ${kind.type}", it) }.getOrNull()
        if (t == null) return fail("This watch can't measure that right now")
        tracker = t
        startedAt = SystemClock.elapsedRealtime()
        ecg.clear(); ecgFirstAt = 0L; ecgLeadOffSince = 0L; ecgContactAt = 0L
        _state.value = MeasureState.Measuring(0f, firstHint())
        t.setEventListener(listener)
        timeout = scope.launch {
            delay(if (kind == MeasureKind.ECG) ECG_TIMEOUT_MS else OTHER_TIMEOUT_MS)
            if (_state.value is MeasureState.Measuring) {
                fail(
                    when (kind) {
                        MeasureKind.ECG -> "No steady contact. Try again with your fingertip resting on the top button"
                        MeasureKind.BODY -> "Didn't finish. Keep both fingers on the buttons and your arms apart"
                        MeasureKind.SPO2 -> "Couldn't get a reading. Keep your wrist still and the watch snug"
                    },
                )
            }
        }
    }

    private fun firstHint() = when (kind) {
        MeasureKind.ECG -> "Rest a fingertip on the top button"
        MeasureKind.BODY -> "Middle and ring fingers on both buttons"
        MeasureKind.SPO2 -> "Keep your wrist still"
    }

    private val listener = object : HealthTracker.TrackerEventListener {
        override fun onDataReceived(points: List<DataPoint>) {
            // Late batches after a result or a stop are ignored.
            if (_state.value !is MeasureState.Measuring) return
            when (kind) {
                MeasureKind.ECG -> onEcg(points)
                MeasureKind.SPO2 -> onSpo2(points)
                MeasureKind.BODY -> onBia(points)
            }
        }

        override fun onFlushCompleted() = Unit

        override fun onError(error: HealthTracker.TrackerError) {
            Log.w(TAG, "${kind.type} error $error")
            fail(
                if (error == HealthTracker.TrackerError.PERMISSION_ERROR) "Needs permission. Allow it in the watch settings"
                else "Health Platform developer mode is off",
            )
        }
    }

    private fun onEcg(points: List<DataPoint>) {
        val now = SystemClock.elapsedRealtime()
        var leadOff = false
        val fresh = ArrayList<Float>(points.size)
        for (p in points) {
            val off: Int? = p.getValue(ValueKey.EcgSet.LEAD_OFF)
            val mv: Float? = p.getValue(ValueKey.EcgSet.ECG_MV)
            if (off != null && off != 0) leadOff = true
            if (mv != null) fresh += mv
        }
        if (leadOff) {
            if (ecgLeadOffSince == 0L) ecgLeadOffSince = now
            // A brief lift is forgiven; a real one restarts the 30 seconds.
            if (now - ecgLeadOffSince > LEAD_OFF_GRACE_MS && (ecg.isNotEmpty() || ecgContactAt != 0L)) {
                ecg.clear(); ecgFirstAt = 0L; ecgContactAt = 0L
            }
            if (ecg.isEmpty()) _state.value = MeasureState.Measuring(0f, "Rest a fingertip on the top button")
            return
        }
        ecgLeadOffSince = 0L
        if (ecgContactAt == 0L) ecgContactAt = now
        // The first two seconds after contact are the signal settling; they aren't kept.
        if (now - ecgContactAt < SETTLE_MS) {
            _state.value = MeasureState.Measuring(0f, "Hold still")
            return
        }
        if (ecgFirstAt == 0L) ecgFirstAt = now
        ecg += fresh
        val elapsed = now - ecgFirstAt
        if (now - lastUiAt > 100) {
            lastUiAt = now
            val rate = if (elapsed > 500) ecg.size * 1000.0 / elapsed else 500.0
            val tail = ecg.takeLast((rate * 3).toInt())
            val step = (tail.size / 150).coerceAtLeast(1)
            _state.value = MeasureState.Measuring(
                (elapsed / ECG_MS.toFloat()).coerceAtMost(1f),
                "${((ECG_MS - elapsed) / 1000).coerceAtLeast(0)} s, keep still",
                tail.filterIndexed { i, _ -> i % step == 0 },
            )
        }
        if (elapsed >= ECG_MS) finishEcg(elapsed)
    }

    private fun finishEcg(elapsedMs: Long) {
        val samples = ecg.toList()
        val rawHz = samples.size * 1000.0 / elapsedMs
        release()
        val (trace, hz) = EcgMath.downsample(samples, rawHz)
        val hr = EcgMath.heartRate(trace, hz)
        val json = JSONObject()
            .put("kind", "ecg")
            .put("t", System.currentTimeMillis() - elapsedMs)
            .put("dur", (elapsedMs / 1000.0).roundToInt())
            .put("hz", Math.round(hz * 100) / 100.0)
            .putOpt("hr", hr)
            .put("uv", JSONArray(trace.map { (it * 1000).roundToInt() }))
        Log.i(TAG, "ECG done: ${samples.size} samples at ${rawHz.roundToInt()} Hz, hr=$hr")
        save(json, "ECG recorded", listOfNotNull(hr?.let { "Average heart rate" to "$it bpm" }, "Length" to "${(elapsedMs / 1000.0).roundToInt()} s"))
    }

    private fun onSpo2(points: List<DataPoint>) {
        for (p in points) {
            val status: Int? = p.getValue(ValueKey.SpO2Set.STATUS)
            val spo2: Int? = p.getValue(ValueKey.SpO2Set.SPO2)
            val hr: Int? = p.getValue(ValueKey.SpO2Set.HEART_RATE)
            Log.d(TAG, "spo2 status=$status value=$spo2 hr=$hr")
            when (status) {
                SPO2_DONE -> if (spo2 != null && spo2 in 70..100) {
                    release()
                    val json = JSONObject().put("kind", "spo2").put("t", System.currentTimeMillis()).put("spo2", spo2)
                        .putOpt("hr", hr?.takeIf { it in 25..240 })
                    save(json, "$spo2%", listOfNotNull("Blood oxygen" to "$spo2%", hr?.takeIf { it in 25..240 }?.let { "Heart rate" to "$it bpm" }))
                    return
                }
                SPO2_MOVING -> progress("Keep your wrist still")
                SPO2_LOW_SIGNAL -> progress("Wear the watch a little higher and snug")
                else -> progress("Measuring")
            }
        }
    }

    private fun onBia(points: List<DataPoint>) {
        for (p in points) {
            val status: Int? = p.getValue(ValueKey.BiaSet.STATUS)
            val progress: Float? = p.getValue(ValueKey.BiaSet.PROGRESS)
            val fat: Float? = p.getValue(ValueKey.BiaSet.BODY_FAT_RATIO)
            val smm: Float? = p.getValue(ValueKey.BiaSet.SKELETAL_MUSCLE_MASS)
            Log.d(TAG, "bia status=$status progress=$progress fat=$fat smm=$smm")
            val done = fat != null && fat > 0f && smm != null && smm > 0f
            if (done) {
                release()
                val water: Float? = p.getValue(ValueKey.BiaSet.TOTAL_BODY_WATER)
                val bmr: Float? = p.getValue(ValueKey.BiaSet.BASAL_METABOLIC_RATE)
                val fatKg: Float? = p.getValue(ValueKey.BiaSet.BODY_FAT_MASS)
                val ffm: Float? = p.getValue(ValueKey.BiaSet.FAT_FREE_MASS)
                val smmPct: Float? = p.getValue(ValueKey.BiaSet.SKELETAL_MUSCLE_RATIO)
                fun r1(v: Float?) = v?.takeIf { it > 0f }?.let { Math.round(it * 10) / 10.0 }
                val json = JSONObject().put("kind", "bia").put("t", System.currentTimeMillis())
                    .putOpt("fat", r1(fat)).putOpt("fatKg", r1(fatKg)).putOpt("smm", r1(smm)).putOpt("smmPct", r1(smmPct))
                    .putOpt("water", r1(water)).putOpt("ffm", r1(ffm)).putOpt("bmr", bmr?.takeIf { it > 0f }?.roundToInt())
                save(
                    json, "Body fat ${r1(fat)}%",
                    listOfNotNull(
                        "Skeletal muscle" to "${r1(smm)} kg",
                        r1(water)?.let { "Body water" to "$it kg" },
                        bmr?.takeIf { it > 0f }?.let { "BMR" to "${it.roundToInt()} kcal" },
                    ),
                )
                return
            }
            val share = progress?.let { if (it > 1f) it / 100f else it }?.coerceIn(0f, 1f) ?: 0f
            _state.value = MeasureState.Measuring(
                share,
                if (status != null && status < 0) "Keep both fingers on the buttons, arms apart" else "Measuring, keep still",
            )
        }
    }

    private fun progress(hint: String) {
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        _state.value = MeasureState.Measuring((elapsed / SPO2_EXPECTED_MS.toFloat()).coerceAtMost(0.95f), hint)
    }

    private fun save(json: JSONObject, headline: String, lines: List<Pair<String, String>>) {
        _state.value = MeasureState.Done(headline, lines, sent = false)
        scope.launch(Dispatchers.IO) {
            MeasureBuffer.append(context, json)
            val result = PhoneLink.flush(context)
            val sent = result is PhoneLink.Result.Sent && MeasureBuffer.load(context).isEmpty()
            (_state.value as? MeasureState.Done)?.let { _state.value = it.copy(sent = sent) }
        }
    }

    private fun fail(message: String) {
        release()
        _state.value = MeasureState.Failed(message)
    }

    private fun release() {
        timeout?.cancel()
        timeout = null
        runCatching { tracker?.unsetEventListener() }
        tracker = null
        runCatching { service?.disconnectService() }
        service = null
    }

    /** Shows [message] as this measurement's failure, e.g. a permission that was declined. */
    fun blocked(message: String) = fail(message)

    /** Stops anything running and returns to the start. */
    fun stop() {
        release()
        _state.value = MeasureState.Ready
    }

    companion object {
        private const val TAG = "OpenWatch"
        const val ECG_MS = 30_000L
        private const val SETTLE_MS = 2_000L
        private const val LEAD_OFF_GRACE_MS = 1_000L
        private const val ECG_TIMEOUT_MS = 90_000L
        private const val OTHER_TIMEOUT_MS = 60_000L
        private const val SPO2_EXPECTED_MS = 30_000L
        private const val SPO2_DONE = 2
        private const val SPO2_MOVING = -4
        private const val SPO2_LOW_SIGNAL = -5
    }
}
