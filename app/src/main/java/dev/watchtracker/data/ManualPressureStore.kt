package dev.watchtracker.data

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.domain.BloodPressure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

/** A null context creates an isolated, memory-only log for the debug preview. */
internal class ManualPressureStore(context: Context?) {
    companion object {
        private var shared: ManualPressureStore? = null

        @Synchronized
        fun get(context: Context) = shared ?: ManualPressureStore(context.applicationContext).also { shared = it }
    }

    private val prefs = context?.applicationContext?.getSharedPreferences("manual_pressure", Context.MODE_PRIVATE)
    private val values = MutableStateFlow(prefs?.all.orEmpty().mapNotNull { (key, value) ->
        runCatching {
            val (sys, dia) = (value as String).split('/')
            BloodPressure(Instant.ofEpochMilli(key.toLong()), sys.toDouble(), dia.toDouble())
        }.getOrNull()
    })
    val readings = values.asStateFlow()

    fun replace(previous: BloodPressure?, current: BloodPressure?) {
        val remaining = values.value.filterNot { it == previous }
        prefs?.edit {
            previous?.let { remove(it.time.toEpochMilli().toString()) }
            current?.let { putString(it.time.toEpochMilli().toString(), "${it.systolic}/${it.diastolic}") }
        }
        values.value = if (current == null) remaining else remaining + current
    }
}
