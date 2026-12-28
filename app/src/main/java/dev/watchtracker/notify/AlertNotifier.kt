package dev.watchtracker.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import dev.watchtracker.MainActivity
import dev.watchtracker.R
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HealthAlerts
import dev.watchtracker.domain.HealthAlerts.Category
import dev.watchtracker.domain.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** One alert as kept for the in-app list. */
data class SentAlert(val id: String, val category: Category, val title: String, val body: String, val at: Instant)

/**
 * Sends the proactive alerts. Runs after every sync (the 15-minute background refresh and the
 * app's own refreshes): it checks the rules, drops what was already sent or switched off, holds
 * non-urgent alerts during the user's sleep window, and posts the rest.
 */
object AlertNotifier {
    private const val PREFS = "alerts"
    private const val KEY_SENT = "sent"
    private const val KEY_OFF = "off"
    private const val KEY_HISTORY = "history"
    private const val KEY_STEPS = "steps_mark"
    private const val MAX_PER_RUN = 3
    const val EXTRA_OPEN = "dev.watchtracker.OPEN"

    private val _history = MutableStateFlow<List<SentAlert>>(emptyList())
    val history: StateFlow<List<SentAlert>> = _history

    fun enabled(context: Context, category: Category): Boolean = category.name !in prefs(context).getStringSet(KEY_OFF, emptySet()).orEmpty()

    fun setEnabled(context: Context, category: Category, on: Boolean) {
        val off = prefs(context).getStringSet(KEY_OFF, emptySet()).orEmpty().toMutableSet()
        if (on) off.remove(category.name) else off.add(category.name)
        prefs(context).edit { putStringSet(KEY_OFF, off) }
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun loadHistory(context: Context): List<SentAlert> = readHistory(context).also { _history.value = it }

    /** Checks the latest days and posts anything new. Safe to call often. */
    @Synchronized
    fun check(context: Context, days: List<DayMetrics>, settings: UserSettings, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()) {
        if (days.isEmpty()) return
        val prefs = prefs(context)
        val today = LocalDate.ofInstant(now, zone)
        val stillSince = trackSteps(context, days.lastOrNull { it.date == today }?.steps, now, today)
        val alerts = HealthAlerts.evaluate(HealthAlerts.Input(days, now, zone, settings, stillSince = stillSince))
        if (alerts.isEmpty()) return

        val sent = readSent(prefs, now)
        val quiet = inQuietHours(now.atZone(zone).toLocalTime(), settings)
        val fresh = alerts
            .filter { it.id !in sent && enabled(context, it.category) }
            .filter { !quiet || it.category.urgent }
            .take(MAX_PER_RUN)
        if (fresh.isEmpty()) return

        ensureChannels(context)
        val post = canPost(context)
        fresh.forEach { alert ->
            if (post) runCatching { NotificationManagerCompat.from(context).notify(alert.id.hashCode(), build(context, alert)) }
            sent[alert.id] = now.toEpochMilli()
        }
        prefs.edit { putString(KEY_SENT, JSONObject(sent as Map<*, *>).toString()) }
        val history = (fresh.map { SentAlert(it.id, it.category, it.title, it.body, now) } + readHistory(context)).take(40)
        writeHistory(context, history)
        _history.value = history
    }

    /** Sleep window from the user's schedule, or 22:30 to 07:00 when none is set. */
    private fun inQuietHours(t: LocalTime, settings: UserSettings): Boolean {
        val start = settings.bedtime ?: LocalTime.of(22, 30)
        val end = settings.wakeTime ?: LocalTime.of(7, 0)
        return if (start.isBefore(end)) !t.isBefore(start) && t.isBefore(end) else !t.isBefore(start) || t.isBefore(end)
    }

    /** Returns when the step count last changed meaningfully today, for the "time to move" nudge. */
    private fun trackSteps(context: Context, steps: Long?, now: Instant, today: LocalDate): HealthAlerts.StepMark? {
        if (steps == null) return null
        val prefs = prefs(context)
        val mark = prefs.getString(KEY_STEPS, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        val sameDay = mark?.optString("date") == today.toString()
        val previous = if (sameDay) HealthAlerts.StepMark(mark!!.optLong("steps"), Instant.ofEpochMilli(mark.optLong("at"))) else null
        return if (previous == null || steps - previous.steps >= 60) {
            prefs.edit { putString(KEY_STEPS, JSONObject().put("date", today.toString()).put("steps", steps).put("at", now.toEpochMilli()).toString()) }
            null.takeIf { previous == null } ?: HealthAlerts.StepMark(steps, now)
        } else previous
    }

    private fun build(context: Context, alert: HealthAlerts.Alert) = NotificationCompat.Builder(context, channelFor(alert.category))
        .setSmallIcon(R.drawable.ic_widget_mark)
        .setContentTitle(alert.title)
        .setContentText(alert.body)
        .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
        .setColor(colorFor(alert.category))
        .setCategory(if (alert.category.urgent) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
        .setPriority(if (alert.category.urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setContentIntent(
            PendingIntent.getActivity(
                context, alert.id.hashCode(),
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_OPEN, alert.open),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()

    private fun channelFor(c: Category) = when (c) {
        Category.HEART -> "alerts_heart"
        Category.BODY, Category.STRESS -> "alerts_body"
        else -> "alerts_daily"
    }

    private fun colorFor(c: Category): Int = when (c) {
        Category.HEART -> 0xFFC4553F.toInt()
        Category.BODY, Category.STRESS -> 0xFFD4A23A.toInt()
        Category.MORNING -> 0xFF34A27C.toInt()
        Category.SLEEP -> 0xFF8E7CF0.toInt()
        else -> 0xFF2F6FD1.toInt()
    }

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel("alerts_heart", "Heart alerts", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "High or low heart rate while resting" },
                NotificationChannel("alerts_body", "Body signals", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Resting HR, HRV, breathing, oxygen, temperature and stress" },
                NotificationChannel("alerts_daily", "Daily check-ins", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Morning brief, workouts, steps, bedtime and weekly report" },
            ),
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Ids already sent, keeping only the last few days. */
    private fun readSent(prefs: android.content.SharedPreferences, now: Instant): MutableMap<String, Long> {
        val o = runCatching { JSONObject(prefs.getString(KEY_SENT, "{}") ?: "{}") }.getOrElse { JSONObject() }
        val cutoff = now.minus(Duration.ofDays(4)).toEpochMilli()
        return o.keys().asSequence().associateWith { o.optLong(it) }.filterValues { it >= cutoff }.toMutableMap()
    }

    private fun readHistory(context: Context): List<SentAlert> = runCatching {
        val a = JSONArray(prefs(context).getString(KEY_HISTORY, "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val cat = Category.entries.firstOrNull { it.name == o.optString("cat") } ?: return@mapNotNull null
            SentAlert(o.optString("id"), cat, o.optString("title"), o.optString("body"), Instant.ofEpochMilli(o.optLong("at")))
        }
    }.getOrDefault(emptyList())

    private fun writeHistory(context: Context, list: List<SentAlert>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("cat", it.category.name).put("title", it.title).put("body", it.body).put("at", it.at.toEpochMilli())) }
        prefs(context).edit { putString(KEY_HISTORY, a.toString()) }
    }
}
