package dev.watchtracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.updateAll
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.BackoffPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.EnergySource
import dev.watchtracker.domain.StageSpan
import dev.watchtracker.domain.StressContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** What the home-screen widgets show; a small, persisted copy of one day's scores. */
data class WidgetSnapshot(
    val date: LocalDate,
    val recovery: Int?,
    val strain: Double?,
    val sleepPerformance: Int?,
    val sleepMinutes: Long?,
    val hrv: Int?,
    val restingHr: Int?,
    val steps: Long?,
    val updatedAtMillis: Long,
    val activeKcal: Double? = null,
    /** Samsung Health's energy total for the day (resting plus activity), when shared. */
    val totalKcal: Double? = null,
    /** Last night's vitals against the 30-day norm: label to (value, mean, sd). */
    val vitals: List<VitalSnap> = emptyList(),
    /** Last night: when sleep started and ended, how much was needed, and minutes per stage. */
    val sleepStartMillis: Long? = null,
    val sleepEndMillis: Long? = null,
    val sleepNeedMinutes: Long? = null,
    val stageMinutes: Map<String, Long> = emptyMap(),
    /** The longest session's stages as minutes from [sleepStartMillis], merged and capped for size. */
    val hypnogram: List<StageBlock> = emptyList(),
    /** Latest awake stress reading (0-3) and when it was taken, today's average, and a 15-minute line. */
    val stressNow: Double? = null,
    val stressAtMillis: Long? = null,
    val stressAvg: Double? = null,
    val stressLine: List<StressDot> = emptyList(),
    val distanceM: Double? = null,
    val workouts: Int = 0,
    /** The user's usual resting HR and HRV (the recovery baseline), and whether it's still being learned. */
    val baselineRhr: Double? = null,
    val baselineHrv: Double? = null,
    val calibrating: Boolean = false,
    /** The last 30 days (oldest first, today last) per metric key, for Biology-style sparklines. */
    val history: Map<String, List<Double?>> = emptyMap(),
    /** Seven date slots including today, all from the same morning score source. */
    val morning: MorningHistory? = null,
)

/** Metric keys in [WidgetSnapshot.history]. */
object Trend {
    const val RECOVERY = "recovery"
    const val STRAIN = "strain"
    const val SLEEP = "sleep"
    const val HRV = "hrv"
    const val RHR = "rhr"
    const val STEPS = "steps"
    const val KCAL = "kcal"
    const val BREATH = "breath"
}

/** Biological age as the Biology tab shows it, kept after a complete foreground or background read. */
data class BioSnap(
    val chronological: Int,
    val biological: Double,
    val weekAgo: Double?,
    val confidence: Int,
    val asOf: LocalDate,
    /** Each group's push on the age in years (negative is younger), e.g. "Sleep" to -0.8. */
    val groups: List<Pair<String, Double>>,
) {
    val delta: Double get() = biological - chronological
}

/** A stretch of one sleep stage, in minutes from the start of the night. */
data class StageBlock(val from: Int, val to: Int, val stage: String)

/** Average stress (0-3) over the 15 minutes starting at [minute] of the day. */
data class StressDot(val minute: Int, val level: Double, val activity: Boolean = false)

data class VitalSnap(val label: String, val unit: String, val value: Double?, val mean: Double?, val sd: Double?, val decimals: Int)

/** How a widget's card looks behind the rings. */
enum class WidgetStyle(val label: String) { LIGHT("Light"), GLASS("Glass"), TEXTURE("Texture"), CLEAR("Clear") }

/** A publication must still belong to the same uninterrupted Health Connect grant. */
internal class WidgetHealthAccess {
    class Grant(val scope: String)
    private var active: Grant? = null

    fun observe(scope: String?): Grant? {
        if (active?.scope != scope) active = scope?.let(::Grant)
        return active
    }

    fun accepts(grant: Grant): Boolean = active === grant

    // HealthSync.SyncRules.scope lists record types and optional history, never background access.
    fun covers(saved: String?): Boolean {
        val current = active?.scope ?: return false
        if (saved.isNullOrBlank()) return false
        if (saved == current) return true
        val types = current.split(',').toSet()
        return saved.split(',').all { it in types }
    }
}

/** Absent or invalid results remove a previous score without preventing today's other updates. */
internal fun widgetBioJson(report: BioAgeReport?): String? {
    if (report == null || !report.biological.isFinite() || report.weekAgo?.isFinite() == false ||
        report.groups.any { !it.years.isFinite() }
    ) return null
    return JSONObject()
        .put("c", report.chronological).put("b", report.biological).put("conf", report.confidence)
        .put("asOf", report.asOf.toString())
        .apply { report.weekAgo?.let { put("w", it) } }
        .put("g", JSONArray().apply {
            report.groups.forEach { put(JSONArray().put(it.group.label).put(it.years)) }
        })
        .toString()
}

object WidgetSync {
    private const val PREFS = "widget"
    private const val KEY_SNAPSHOT = "snapshot"
    private const val WORK_NAME = "widget-refresh"
    private const val KEY_STYLE = "style"
    private const val KEY_BIO = "bio"

    private const val KEY_HEALTH_SCOPE = "health_scope"
    private val access = WidgetHealthAccess()

    /** Null hides unverified readings without changing the background schedule. Older unscoped
     * snapshots cannot establish which types they used. Keep preferences and local food logs intact. */
    internal suspend fun observeAccess(context: Context, scope: String?): WidgetHealthAccess.Grant? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val grant: WidgetHealthAccess.Grant?
        val removed: Boolean
        synchronized(access) {
            grant = access.observe(scope)
            removed = (prefs.contains(KEY_SNAPSHOT) || prefs.contains(KEY_BIO)) &&
                !access.covers(prefs.getString(KEY_HEALTH_SCOPE, null))
            if (removed) prefs.edit {
                remove(KEY_SNAPSHOT)
                remove(KEY_BIO)
                remove(KEY_HEALTH_SCOPE)
            }
        }
        // A STOP during revocation must not leave the old values on the launcher.
        if (removed) withContext(NonCancellable + Dispatchers.IO) { refreshAll(context) }
        return grant
    }

    /** The report and daily snapshot always come from one complete pass, including a null report. */
    internal suspend fun publish(
        context: Context, grant: WidgetHealthAccess.Grant, snapshot: WidgetSnapshot, report: BioAgeReport?,
    ): Boolean {
        val daily = snapshot.toJson().toString()
        val bio = widgetBioJson(report)
        synchronized(access) {
            if (!access.accepts(grant)) return false
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putString(KEY_HEALTH_SCOPE, grant.scope)
                putString(KEY_SNAPSHOT, daily)
                if (bio == null) remove(KEY_BIO) else putString(KEY_BIO, bio)
            }
        }
        refreshAll(context)
        return synchronized(access) { access.accepts(grant) }
    }

    /** Build a snapshot for today from computed days (pick the entry for today's date). */
    fun snapshotOf(
        days: List<DayMetrics>,
        today: LocalDate,
        activity: dev.watchtracker.domain.DailyActivity? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): WidgetSnapshot {
        val day = days.firstOrNull { it.date == today }
        val sleep = day?.sleep
        val awake = day?.stress?.points.orEmpty().filter { it.context != StressContext.SLEEP }.sortedBy { it.time }
        return WidgetSnapshot(
            date = today,
            recovery = day?.recovery,
            strain = day?.strain,
            sleepPerformance = day?.sleep?.performance,
            sleepMinutes = day?.sleep?.asleep?.toMinutes(),
            hrv = day?.hrv?.roundToInt(),
            restingHr = day?.restingHr,
            steps = day?.steps,
            updatedAtMillis = System.currentTimeMillis(),
            morning = morningHistory(days, today, zone),
            activeKcal = day?.activeKcal,
            totalKcal = dev.watchtracker.domain.EnergyBudget.of(activity, day).total,
            vitals = vitalsOf(days, today),
            sleepStartMillis = sleep?.start?.toEpochMilli(),
            sleepEndMillis = sleep?.end?.toEpochMilli(),
            sleepNeedMinutes = sleep?.need?.toMinutes(),
            stageMinutes = sleep?.stageTotals.orEmpty().mapKeys { it.key.name }.mapValues { it.value.toMinutes() }.filterValues { it > 0 },
            hypnogram = sleep?.let { hypnogramOf(it.start, it.stages) }.orEmpty(),
            stressNow = awake.lastOrNull()?.level,
            stressAtMillis = awake.lastOrNull()?.time?.toEpochMilli(),
            stressAvg = day?.stress?.average?.takeIf { awake.isNotEmpty() },
            stressLine = awake
                .groupBy { val t = it.time.atZone(zone).toLocalTime(); (t.hour * 60 + t.minute) / 15 * 15 }
                .map { (minute, points) ->
                    StressDot(minute, points.map { it.level }.average(), points.any { it.context == StressContext.ACTIVITY })
                }
                .sortedBy { it.minute },
            distanceM = day?.distanceM,
            workouts = day?.workouts?.size ?: 0,
            baselineRhr = day?.recoveryDetail?.baselineRhr,
            baselineHrv = day?.recoveryDetail?.baselineHrv,
            calibrating = day?.recoveryDetail?.calibrating == true,
            history = historyOf(days, today),
        )
    }

    private fun historyOf(days: List<DayMetrics>, today: LocalDate): Map<String, List<Double?>> {
        val byDate = days.associateBy { it.date }
        val window = (29 downTo 0).map { byDate[today.minusDays(it.toLong())] }
        fun series(pick: (DayMetrics) -> Double?) = window.map { it?.let(pick) }
        return mapOf(
            Trend.RECOVERY to series { it.recovery?.toDouble() },
            Trend.STRAIN to series { it.strain },
            Trend.SLEEP to series { it.sleep?.asleep?.toMinutes()?.div(60.0) },
            Trend.HRV to series { it.hrv },
            Trend.RHR to series { d -> d.restingHr?.toDouble()?.takeIf { !d.restingHrEstimated } },
            Trend.STEPS to series { it.steps?.toDouble() },
            Trend.KCAL to series { it.activeKcal },
            Trend.BREATH to series { it.respiratoryRate },
        ).filterValues { list -> list.any { it != null } }
    }

    fun loadBio(context: Context): BioSnap? = runCatching {
        val o = JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BIO, null) ?: return null)
        BioSnap(
            o.getInt("c"), o.getDouble("b"), if (o.has("w")) o.getDouble("w") else null, o.optInt("conf"), LocalDate.parse(o.getString("asOf")),
            o.optJSONArray("g")?.let { a -> (0 until a.length()).map { a.getJSONArray(it).let { g -> g.getString(0) to g.getDouble(1) } } }.orEmpty(),
        )
    }.getOrNull()

    /** Adjacent spans of the same stage merged, in whole minutes from the night's start; at most 160 blocks. */
    private fun hypnogramOf(start: Instant, spans: List<StageSpan>): List<StageBlock> {
        val blocks = mutableListOf<StageBlock>()
        spans.sortedBy { it.start }.forEach { span ->
            val from = Duration.between(start, span.start).toMinutes().toInt().coerceAtLeast(0)
            val to = Duration.between(start, span.end).toMinutes().toInt()
            if (to <= from) return@forEach
            val last = blocks.lastOrNull()
            if (last != null && last.stage == span.stage.name && from <= last.to + 1) blocks[blocks.lastIndex] = last.copy(to = maxOf(last.to, to))
            else blocks += StageBlock(from, to, span.stage.name)
        }
        return blocks.takeLast(160)
    }

    private fun vitalsOf(days: List<DayMetrics>, today: LocalDate): List<VitalSnap> {
        val day = days.firstOrNull { it.date == today }
        val hist = days.filter { it.date < today }.takeLast(30)
        fun snap(label: String, unit: String, decimals: Int, pick: (DayMetrics) -> Double?): VitalSnap {
            val h = hist.mapNotNull(pick)
            val m = h.takeIf { it.size >= 5 }?.average()
            val sd = if (m != null) kotlin.math.sqrt(h.sumOf { (it - m) * (it - m) } / (h.size - 1)) else null
            return VitalSnap(label, unit, day?.let(pick), m, sd, decimals)
        }
        return listOf(
            snap("Breath", "rpm", 1) { it.respiratoryRate },
            snap("RHR", "bpm", 0) { it.restingHr?.toDouble()?.takeIf { _ -> !it.restingHrEstimated } },
            snap("HRV", "ms", 0) { it.hrv },
            snap("SpO2", "%", 0) { it.spo2 },
            snap("Temp", "°C", 1) { it.skinTempDeltaC },
            snap("Sleep", "h", 1) { it.sleep?.asleep?.toMinutes()?.div(60.0) },
        )
    }

    fun style(context: Context): WidgetStyle =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STYLE, null)
            ?.let { runCatching { WidgetStyle.valueOf(it) }.getOrNull() } ?: DEFAULT_STYLE

    /** Default to a quiet opaque surface. Honor all explicitly saved styles. */
    val DEFAULT_STYLE = WidgetStyle.LIGHT

    suspend fun setStyle(context: Context, style: WidgetStyle) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY_STYLE, style.name) }
        refreshAll(context)
    }

    /** The last published snapshot, or null before the app has ever synced. */
    fun load(context: Context): WidgetSnapshot? {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SNAPSHOT, null)
            ?: return null
        return runCatching { fromJson(JSONObject(json)) }.getOrNull()
    }

    // Widget enablement alone never authorizes a background read. A foreground grant check
    // arms this schedule and every execution independently verifies the live permissions.
    private const val BACKGROUND = "background_refresh"
    private var scheduled: Boolean? = null

    @Synchronized
    fun schedule(context: Context) {
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(BACKGROUND, false)) {
            backgroundAccess(context, true)
        }
    }

    @Synchronized
    internal fun backgroundAccess(context: Context, granted: Boolean) {
        if (scheduled == granted) return
        val work = WorkManager.getInstance(context)
        if (granted) {
            work.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
                    .setInitialDelay(15, TimeUnit.MINUTES)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .build(),
            )
        } else {
            work.cancelUniqueWork(WORK_NAME)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(BACKGROUND, granted) }
        scheduled = granted
    }

    // Glance can recompose a live session without calling provideGlance again.
    internal val nutritionRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val healthRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)

    @Composable
    internal fun currentDay(context: Context): WidgetSnapshot? {
        val revision = healthRevision.collectAsState().value
        return remember(context, revision) { load(context)?.forToday() }
    }

    @Composable
    internal fun currentBio(context: Context): BioSnap? {
        val revision = healthRevision.collectAsState().value
        return remember(context, revision) { loadBio(context) }
    }

    private val nutrition: List<() -> GlanceAppWidget> =
        listOf(::EnergyWidget, ::MacroWidget, ::NetWidget, ::NutritionGoalsWidget)

    suspend fun refreshNutrition(context: Context) {
        nutrition.forEach { make -> update(context, make) }
    }

    /** Every OpenWatch widget, so one call redraws them all (after a sync, a style change or the background pass). */
    private val all: List<() -> GlanceAppWidget> = listOf(
        ::TodayWidget, ::RecoveryWidget, ::StatsWidget, ::HydrationWidget, ::HealthWidget,
        ::SleepWidget, ::StressWidget, ::ActivityWidget, ::AtomWidget, ::QuickLogWidget, ::MedicineWidget,
        ::BioAgeWidget, ::MorningEnergyWidget,
    ) + nutrition

    suspend fun refreshAll(context: Context) {
        healthRevision.update { it + 1L }
        nutritionRevision.update { it + 1L }
        all.forEach { make -> update(context, make) }
    }

    private suspend fun update(context: Context, make: () -> GlanceAppWidget) {
        try {
            make().updateAll(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A broken widget host must not prevent the other widgets from refreshing.
        }
    }

    private fun WidgetSnapshot.toJson() = JSONObject().apply {
        put("date", date.toString())
        recovery?.let { put("recovery", it) }
        strain?.let { put("strain", it) }
        sleepPerformance?.let { put("sleepPerformance", it) }
        sleepMinutes?.let { put("sleepMinutes", it) }
        hrv?.let { put("hrv", it) }
        restingHr?.let { put("restingHr", it) }
        steps?.let { put("steps", it) }
        put("updatedAt", updatedAtMillis)
        morning?.let { bank ->
            put("morningSource", bank.source.name)
            put("morningWeek", JSONArray().apply { bank.week.forEach { put(it ?: JSONObject.NULL) } })
        }
        activeKcal?.let { put("activeKcal", it) }
        totalKcal?.let { put("totalKcal", it) }
        sleepStartMillis?.let { put("sleepStart", it) }
        sleepEndMillis?.let { put("sleepEnd", it) }
        sleepNeedMinutes?.let { put("sleepNeed", it) }
        if (stageMinutes.isNotEmpty()) put("stages", JSONObject().apply { stageMinutes.forEach { (k, v) -> put(k, v) } })
        if (hypnogram.isNotEmpty()) put("hypno", JSONArray().apply { hypnogram.forEach { put(JSONArray().put(it.from).put(it.to).put(it.stage)) } })
        stressNow?.let { put("stressNow", it) }
        stressAtMillis?.let { put("stressAt", it) }
        stressAvg?.let { put("stressAvg", it) }
        if (stressLine.isNotEmpty()) put("stressLine", JSONArray().apply {
            stressLine.forEach { put(JSONArray().put(it.minute).put(it.level).put(it.activity)) }
        })
        distanceM?.let { put("distance", it) }
        put("workouts", workouts)
        baselineRhr?.let { put("baseRhr", it) }
        baselineHrv?.let { put("baseHrv", it) }
        put("calibrating", calibrating)
        if (history.isNotEmpty()) put("history", JSONObject().apply {
            history.forEach { (k, list) -> put(k, JSONArray().apply { list.forEach { v -> put(v ?: JSONObject.NULL) } }) }
        })
        put("vitals", org.json.JSONArray().apply {
            vitals.forEach { v ->
                put(JSONObject().put("l", v.label).put("u", v.unit).put("d", v.decimals)
                    .apply { v.value?.let { put("v", it) }; v.mean?.let { put("m", it) }; v.sd?.let { put("s", it) } })
            }
        })
    }

    private fun fromJson(json: JSONObject) = WidgetSnapshot(
        date = LocalDate.parse(json.getString("date")),
        recovery = json.optIntOrNull("recovery"),
        strain = if (json.has("strain")) json.getDouble("strain") else null,
        sleepPerformance = json.optIntOrNull("sleepPerformance"),
        sleepMinutes = if (json.has("sleepMinutes")) json.getLong("sleepMinutes") else null,
        hrv = json.optIntOrNull("hrv"),
        restingHr = json.optIntOrNull("restingHr"),
        steps = if (json.has("steps")) json.getLong("steps") else null,
        updatedAtMillis = json.optLong("updatedAt"),
        activeKcal = if (json.has("activeKcal")) json.getDouble("activeKcal") else null,
        totalKcal = if (json.has("totalKcal")) json.getDouble("totalKcal") else null,
        morning = json.optJSONArray("morningWeek")?.takeIf { it.length() == 7 }?.let { week ->
            val source = EnergySource.entries.firstOrNull { it.name == json.optString("morningSource") } ?: return@let null
            val values = List(7) { i -> week.optInt(i, -1).takeIf { it in 0..100 } }
            if (values.last() == null) null else MorningHistory(source, values)
        },
        vitals = json.optJSONArray("vitals")?.let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                VitalSnap(o.getString("l"), o.getString("u"), if (o.has("v")) o.getDouble("v") else null, if (o.has("m")) o.getDouble("m") else null, if (o.has("s")) o.getDouble("s") else null, o.optInt("d"))
            }
        }.orEmpty(),
        sleepStartMillis = json.optLongOrNull("sleepStart"),
        sleepEndMillis = json.optLongOrNull("sleepEnd"),
        sleepNeedMinutes = json.optLongOrNull("sleepNeed"),
        stageMinutes = json.optJSONObject("stages")?.let { o -> o.keys().asSequence().associateWith { o.getLong(it) } }.orEmpty(),
        hypnogram = json.optJSONArray("hypno")?.let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { StageBlock(it.getInt(0), it.getInt(1), it.getString(2)) } } }.orEmpty(),
        stressNow = json.optDoubleOrNull("stressNow"),
        stressAtMillis = json.optLongOrNull("stressAt"),
        stressAvg = json.optDoubleOrNull("stressAvg"),
        stressLine = json.optJSONArray("stressLine")?.let { a ->
            (0 until a.length()).map { i ->
                a.getJSONArray(i).let { StressDot(it.getInt(0), it.getDouble(1), it.optBoolean(2, false)) }
            }
        }.orEmpty(),
        distanceM = json.optDoubleOrNull("distance"),
        workouts = json.optInt("workouts"),
        baselineRhr = json.optDoubleOrNull("baseRhr"),
        baselineHrv = json.optDoubleOrNull("baseHrv"),
        calibrating = json.optBoolean("calibrating"),
        history = json.optJSONObject("history")?.let { o ->
            o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> (0 until a.length()).map { i -> if (a.isNull(i)) null else a.getDouble(i) } } }
        }.orEmpty(),
    )

    private fun JSONObject.optLongOrNull(key: String): Long? = if (has(key)) getLong(key) else null
    private fun JSONObject.optDoubleOrNull(key: String): Double? = if (has(key)) getDouble(key) else null

    private fun JSONObject.optIntOrNull(key: String): Int? = if (has(key)) getInt(key) else null
}
