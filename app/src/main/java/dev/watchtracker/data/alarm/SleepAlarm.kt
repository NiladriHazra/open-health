package dev.watchtracker.data.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.watchtracker.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.roundToLong

enum class AlarmType(val label: String, val detail: String) {
    REGULAR("Regular", "The alarm will go off exactly at the time you set."),
    SMART("Smart alarm", "Checks for a rise in synced heart rate during your wake-up window. Without a signal, it rings at the end."),
    SLEEP_NEEDED("Sleep needed", "Counts from the bedtime you set, whether or not you fall asleep then."),
    OFF("No alarm", "No alarm is set."),
}

enum class AlarmHaptic(val label: String, val pattern: LongArray) {
    PROGRESSIVE("Progressive", longArrayOf(0, 120, 900, 180, 700, 260, 500, 400, 300, 600)),
    GENTLE("Gentle", longArrayOf(0, 120, 1400)),
    MEDIUM("Medium", longArrayOf(0, 300, 700)),
    INTENSE("Intense", longArrayOf(0, 600, 300)),
}

data class AlarmSettings(
    val type: AlarmType = AlarmType.OFF,
    val wake: LocalTime = LocalTime.of(7, 0),
    val windowMin: Int = 20,
    val haptic: AlarmHaptic = AlarmHaptic.PROGRESSIVE,
    /** For "sleep needed": the bedtime it counts from and the hours to give. */
    val bedtime: LocalTime? = null,
    val needHours: Double = 8.0,
) {
    fun goalBedtime(): LocalTime = bedtime ?: wake.minusMinutes((needHours * 60).roundToLong())

    /** The latest moment the alarm can ring. */
    fun ringTime(): LocalTime = when (type) {
        AlarmType.SLEEP_NEEDED -> goalBedtime().plusMinutes((needHours * 60).roundToLong())
        else -> wake
    }

    /** A smart alarm armed mid-window starts now. After an early ring, skip the rest of this window. */
    internal fun nextWindow(now: ZonedDateTime, afterRing: Boolean = false): Pair<Instant, Instant> {
        var end = now.toLocalDate().atTime(ringTime()).atZone(now.zone)
        if (!end.isAfter(now)) end = end.toLocalDate().plusDays(1).atTime(ringTime()).atZone(now.zone)
        if (type != AlarmType.SMART) return end.toInstant() to end.toInstant()
        if (afterRing && !end.minusMinutes(windowMin.toLong()).isAfter(now)) {
            end = end.toLocalDate().plusDays(1).atTime(ringTime()).atZone(now.zone)
        }
        val deadline = end.toInstant()
        val first = deadline.minusSeconds(windowMin * 60L)
        return maxOf(first, minOf(deadline, now.toInstant().plusSeconds(1))) to deadline
    }

    /** When it starts listening (smart) or rings (others). */
    fun startTime(): LocalTime = if (type == AlarmType.SMART) wake.minusMinutes(windowMin.toLong()) else ringTime()
}

/** Settings plus scheduling with the system alarm clock, so it survives Doze and shows in the status bar. */
object SleepAlarm {
    private const val PREFS = "sleep_alarm"
    const val ACTION_CHECK = "dev.watchtracker.alarm.CHECK"
    const val ACTION_RING = "dev.watchtracker.alarm.RING"
    const val CHANNEL = "sleep_alarm"
    internal const val DEADLINE = "wake_deadline_ms"

    fun load(context: Context): AlarmSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AlarmSettings(
            type = runCatching { AlarmType.valueOf(p.getString("type", "OFF")!!) }.getOrDefault(AlarmType.OFF),
            wake = runCatching { LocalTime.parse(p.getString("wake", "07:00")) }.getOrDefault(LocalTime.of(7, 0)),
            windowMin = p.getInt("window", 20),
            haptic = runCatching { AlarmHaptic.valueOf(p.getString("haptic", "PROGRESSIVE")!!) }.getOrDefault(AlarmHaptic.PROGRESSIVE),
            bedtime = p.getString("bedtime", null)?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
            needHours = p.getFloat("need", 8f).toDouble(),
        )
    }

    /** Keep all visible alarm rows current even when another sheet or Atom changed the alarm. */
    fun observe(context: Context, onChange: (AlarmSettings) -> Unit): () -> Unit {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange(load(context)) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun save(context: Context, s: AlarmSettings) {
        check(schedule(context, s)) { "Check alarm permissions and try again." }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString("type", s.type.name); putString("wake", s.wake.toString()); putInt("window", s.windowMin)
            putString("haptic", s.haptic.name); putString("bedtime", s.bedtime?.toString()); putFloat("need", s.needHours.toFloat())
        }
    }

    /** Next occurrence of [t] after now. */
    fun next(t: LocalTime, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime {
        val now = ZonedDateTime.now(zone)
        val today = now.with(t).withSecond(0).withNano(0)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    fun canSchedule(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    fun schedule(context: Context, s: AlarmSettings = load(context), afterRing: Boolean = false): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        if (s.type == AlarmType.OFF) {
            am.cancel(pending(context, ACTION_CHECK))
            am.cancel(pending(context, ACTION_RING))
            return true
        }
        if (!canSchedule(context)) return false
        val (start, end) = s.nextWindow(ZonedDateTime.now(), afterRing)
        val smart = s.type == AlarmType.SMART
        val success = arm(context, if (smart) ACTION_CHECK else ACTION_RING, start, end)
        if (success) am.cancel(pending(context, if (smart) ACTION_RING else ACTION_CHECK))
        return success
    }

    private fun arm(context: Context, action: String, at: Instant, deadline: Instant): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(context, 7, Intent(context, dev.watchtracker.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return runCatching {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at.toEpochMilli(), show), pending(context, action, deadline))
        }.isSuccess
    }

    internal fun recheck(context: Context, at: Instant, deadline: Instant) =
        arm(context, ACTION_CHECK, at, deadline)

    /** Snooze: ring again in [minutes] without the smart check. */
    fun recheckRing(context: Context, minutes: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val at = System.currentTimeMillis() + minutes * 60_000
        val show = PendingIntent.getActivity(context, 7, Intent(context, dev.watchtracker.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching { am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pending(context, ACTION_RING)) }
    }

    private fun pending(context: Context, action: String, deadline: Instant? = null) =
        PendingIntent.getBroadcast(context, action.hashCode(), Intent(context, SleepAlarmReceiver::class.java).setAction(action).apply { deadline?.let { putExtra(DEADLINE, it.toEpochMilli()) } }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Shows the full-screen wake-up screen. */
    fun ring(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Sleep alarm", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        }
        val full = PendingIntent.getActivity(
            context, 11, Intent(context, dev.watchtracker.ui.alarm.AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_widget_mark)
            .setContentTitle("Good morning")
            .setContentText("Time to wake up")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .build()
        runCatching { nm.notify(ALARM_ID, n) }
        runCatching { context.startActivity(Intent(context, dev.watchtracker.ui.alarm.AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    const val ALARM_ID = 4207

    /**
     * Light sleep or waking shows as heart rate rising above the night's settled level. True when
     * the last few minutes of watch heart rate sit 8% or more above the lowest 10-minute average
     * since midnight. Null when the watch hasn't synced recently enough to tell.
     */
    suspend fun looksLight(context: Context): Boolean? = runCatching {
        val client = HealthConnectClient.getOrCreate(context)
        val now = Instant.now()
        val from = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
        val samples = client.readRecords(ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(from, now))).records
            .flatMap { it.samples }.sortedBy { it.time }
        val recent = samples.filter { Duration.between(it.time, now) <= Duration.ofMinutes(8) }
        if (recent.size < 2) return@runCatching null
        val settled = samples.windowed(10, 5).minOfOrNull { w -> w.map { it.beatsPerMinute }.average() } ?: return@runCatching null
        recent.map { it.beatsPerMinute }.average() >= settled * 1.08
    }.getOrNull()
}

internal fun nextSmartCheck(now: Instant, deadline: Instant, light: Boolean?): Instant? =
    if (light == true || !now.isBefore(deadline)) null else minOf(now.plusSeconds(300), deadline)

class SleepAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> SleepAlarm.schedule(context)
            SleepAlarm.ACTION_RING -> {
                if (SleepAlarm.load(context).type == AlarmType.OFF) return
                SleepAlarm.ring(context)
                SleepAlarm.schedule(context, afterRing = true)
            }
            SleepAlarm.ACTION_CHECK -> {
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val s = SleepAlarm.load(context)
                        if (s.type != AlarmType.SMART) return@launch
                        // A pending alarm created before the deadline extra was added may still fire after an update.
                        val deadline = if (intent.hasExtra(SleepAlarm.DEADLINE)) {
                            Instant.ofEpochMilli(intent.getLongExtra(SleepAlarm.DEADLINE, 0))
                        } else {
                            val now = ZonedDateTime.now()
                            val end = s.nextWindow(now).second
                            if (end.isAfter(now.toInstant().plusSeconds(s.windowMin * 60L))) now.toInstant() else end
                        }
                        val light = if (Instant.now().isBefore(deadline)) {
                            kotlinx.coroutines.withTimeoutOrNull(4000) { SleepAlarm.looksLight(context) }
                        } else null
                        if (SleepAlarm.load(context) != s) return@launch
                        val next = nextSmartCheck(Instant.now(), deadline, light)
                        if (next == null || !SleepAlarm.recheck(context, next, deadline)) {
                            SleepAlarm.ring(context)
                            SleepAlarm.schedule(context, afterRing = true)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
