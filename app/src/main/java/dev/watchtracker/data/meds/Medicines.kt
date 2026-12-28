package dev.watchtracker.data.meds

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.watchtracker.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

data class Medicine(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val dose: String = "",
    val times: List<LocalTime>,
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val color: Long = 0xFF3B82F6,
    val active: Boolean = true,
    /** Doses before this day don't count (it wasn't being taken yet). */
    val start: LocalDate = LocalDate.now(),
)

enum class DoseState { TAKEN, SKIPPED }

/** One scheduled dose on one day. */
data class Dose(val medicine: Medicine, val date: LocalDate, val time: LocalTime) {
    val key: String get() = "${medicine.id}|$date|$time"
    val at: LocalDateTime get() = date.atTime(time)
}

/** Medicines, their dose log and the reminders, all on the phone. */
class MedicineStore private constructor(private val context: Context) {
    private val file = File(context.filesDir, "medicines.json")
    private val _meds = MutableStateFlow<List<Medicine>>(emptyList())
    private val _log = MutableStateFlow<Map<String, DoseState>>(emptyMap())
    val medicines: StateFlow<List<Medicine>> = _meds
    val log: StateFlow<Map<String, DoseState>> = _log

    init { read() }

    fun doses(date: LocalDate): List<Dose> =
        _meds.value.filter { it.active && date.dayOfWeek in it.days && !date.isBefore(it.start) }.flatMap { m -> m.times.map { Dose(m, date, it) } }.sortedBy { it.time }

    fun state(dose: Dose): DoseState? = _log.value[dose.key]

    /** Share of scheduled doses marked taken over the last [days] days (up to now). */
    fun adherence(days: Int = 7, now: LocalDateTime = LocalDateTime.now()): Pair<Int, Int> {
        val all = (0 until days).flatMap { doses(now.toLocalDate().minusDays(it.toLong())) }.filter { !it.at.isAfter(now) }
        return all.count { state(it) == DoseState.TAKEN } to all.size
    }

    @Synchronized fun save(m: Medicine) { _meds.value = _meds.value.filter { it.id != m.id } + m; write(); MedReminders.scheduleNext(context) }
    @Synchronized fun delete(id: String) { _meds.value = _meds.value.filter { it.id != id }; write(); MedReminders.scheduleNext(context) }
    @Synchronized fun mark(key: String, state: DoseState?) {
        _log.value = if (state == null) _log.value - key else _log.value + (key to state)
        write()
        NotificationManagerCompat.from(context).cancel(key.hashCode())
    }

    private fun write() {
        val o = JSONObject()
        o.put("meds", JSONArray().apply {
            _meds.value.forEach { m ->
                put(JSONObject().put("id", m.id).put("name", m.name).put("dose", m.dose).put("color", m.color).put("active", m.active).put("start", m.start.toString())
                    .put("times", JSONArray(m.times.map { it.toString() })).put("days", JSONArray(m.days.map { it.name })))
            }
        })
        // Keep 60 days of log.
        val cutoff = LocalDate.now().minusDays(60).toString()
        o.put("log", JSONObject().apply { _log.value.filter { it.key.split("|").getOrNull(1).orEmpty() >= cutoff }.forEach { (k, v) -> put(k, v.name) } })
        runCatching { file.writeText(o.toString()) }
    }

    private fun read() = runCatching {
        val o = JSONObject(file.readText())
        val a = o.optJSONArray("meds") ?: JSONArray()
        _meds.value = (0 until a.length()).map { i ->
            val m = a.getJSONObject(i)
            val t = m.getJSONArray("times"); val d = m.getJSONArray("days")
            Medicine(
                m.getString("id"), m.getString("name"), m.optString("dose"),
                (0 until t.length()).map { LocalTime.parse(t.getString(it)) },
                (0 until d.length()).map { DayOfWeek.valueOf(d.getString(it)) }.toSet(),
                m.optLong("color", 0xFF3B82F6), m.optBoolean("active", true),
                m.optString("start").takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) } ?: LocalDate.now(),
            )
        }
        val l = o.optJSONObject("log") ?: JSONObject()
        _log.value = l.keys().asSequence().associateWith { DoseState.valueOf(l.getString(it)) }
    }

    companion object {
        @Volatile private var instance: MedicineStore? = null
        fun get(context: Context): MedicineStore = instance ?: synchronized(this) { instance ?: MedicineStore(context.applicationContext).also { instance = it } }
    }
}

/** Exact-time reminders: one alarm for the next dose, re-armed after each one and after reboot. */
object MedReminders {
    const val CHANNEL = "medicines"
    private const val ACTION_DUE = "dev.watchtracker.meds.DUE"
    const val ACTION_TAKEN = "dev.watchtracker.meds.TAKEN"
    const val ACTION_SKIP = "dev.watchtracker.meds.SKIP"
    const val ACTION_SNOOZE = "dev.watchtracker.meds.SNOOZE"
    private const val FOLLOW_UP_MIN = 30L

    fun scheduleNext(context: Context) {
        val store = MedicineStore.get(context)
        val now = LocalDateTime.now()
        // Next due dose, or a follow-up for one that's still unanswered.
        val candidates = (0..7).flatMap { store.doses(now.toLocalDate().plusDays(it.toLong())) }
            .filter { store.state(it) == null }
            .map { d -> if (d.at.isAfter(now)) d.at else d.at.plusMinutes(FOLLOW_UP_MIN) }
            .filter { it.isAfter(now) }
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(context, 801, Intent(context, MedReceiver::class.java).setAction(ACTION_DUE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        val next = candidates.minOrNull() ?: return
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    /** Notifies every dose that's due now (within a minute) or overdue by the follow-up time. */
    fun notifyDue(context: Context) {
        val store = MedicineStore.get(context)
        val now = LocalDateTime.now()
        val due = (0..1).flatMap { store.doses(now.toLocalDate().minusDays(it.toLong())) }.filter { store.state(it) == null }
        due.forEach { d ->
            val mins = java.time.Duration.between(d.at, now).toMinutes()
            when {
                mins in 0..1 -> post(context, d, followUp = false)
                mins in FOLLOW_UP_MIN..FOLLOW_UP_MIN + 1 -> post(context, d, followUp = true)
            }
        }
        scheduleNext(context)
    }

    private fun action(context: Context, action: String, d: Dose, code: Int) =
        PendingIntent.getBroadcast(context, d.key.hashCode() + code, Intent(context, MedReceiver::class.java).setAction(action).putExtra("key", d.key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    internal fun post(context: Context, d: Dose, followUp: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Medicine reminders", NotificationManager.IMPORTANCE_HIGH).apply { description = "Reminders to take your medicines" })
        val title = if (followUp) "Did you take ${d.medicine.name}?" else "Time for ${d.medicine.name}"
        val body = listOfNotNull(d.medicine.dose.takeIf { it.isNotBlank() }, "due ${d.time}").joinToString(" · ") + if (followUp) ". Tap Taken or Skip so Atom can track it." else ""
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_widget_mark)
            .setContentTitle(title)
            .setContentText(body)
            .setColor(d.medicine.color.toInt())
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, 802, Intent(context, dev.watchtracker.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Taken", action(context, ACTION_TAKEN, d, 1))
            .addAction(0, "Skip", action(context, ACTION_SKIP, d, 2))
            .apply { if (!followUp) addAction(0, "In 15 min", action(context, ACTION_SNOOZE, d, 3)) }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(d.key.hashCode(), n) }
    }
}

class MedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = MedicineStore.get(context)
        val key = intent.getStringExtra("key")
        when (intent.action) {
            MedReminders.ACTION_TAKEN -> key?.let { store.mark(it, DoseState.TAKEN) }
            MedReminders.ACTION_SKIP -> key?.let { store.mark(it, DoseState.SKIPPED) }
            MedReminders.ACTION_SNOOZE -> {
                key?.let { NotificationManagerCompat.from(context).cancel(it.hashCode()) }
                val am = context.getSystemService(AlarmManager::class.java)
                val pi = PendingIntent.getBroadcast(context, 803, Intent(context, MedReceiver::class.java).setAction("dev.watchtracker.meds.DUE_SNOOZED").putExtra("key", key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 15 * 60_000, pi) }
            }
            "dev.watchtracker.meds.DUE_SNOOZED" -> {
                val k = key ?: return
                val parts = k.split("|")
                val med = store.medicines.value.firstOrNull { it.id == parts[0] } ?: return
                if (store.state(Dose(med, LocalDate.parse(parts[1]), LocalTime.parse(parts[2]))) == null) {
                    MedReminders.post(context, Dose(med, LocalDate.parse(parts[1]), LocalTime.parse(parts[2])), followUp = false)
                }
            }
            else -> MedReminders.notifyDue(context)
        }
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) MedReminders.scheduleNext(context)
    }
}
