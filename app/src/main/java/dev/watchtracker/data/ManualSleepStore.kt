package dev.watchtracker.data

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.domain.ManualSleepKind
import dev.watchtracker.domain.SleepSession
import java.time.Instant

internal interface SleepLog {
    fun entries(): List<SleepSession>
    fun replace(previous: SleepSession?, current: SleepSession?)
}

/** Local additions only. No Health Connect write permission and no modification of imported data. */
internal class ManualSleepStore(context: Context) : SleepLog {
    private val prefs = context.applicationContext.getSharedPreferences("manual_sleep", Context.MODE_PRIVATE)

    override fun entries(): List<SleepSession> = prefs.all.mapNotNull { (key, value) ->
        runCatching {
            val (start, end) = key.split('/')
            SleepSession(Instant.ofEpochMilli(start.toLong()), Instant.ofEpochMilli(end.toLong()),
                emptyList(), ManualSleepKind.valueOf(value as String))
        }.getOrNull()
    }

    override fun replace(previous: SleepSession?, current: SleepSession?) {
        require(previous == null || previous.manual != null)
        require(current == null || current.manual != null)
        prefs.edit {
            previous?.let { remove(it.key()) }
            current?.let { putString(it.key(), it.manual!!.name) }
        }
    }

    private fun SleepSession.key() = "${start.toEpochMilli()}/${end.toEpochMilli()}"
}
