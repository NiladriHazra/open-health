package dev.watchtracker.ui.cycle

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.cycle.CYCLE_PERMISSIONS
import dev.watchtracker.data.cycle.CycleSource
import dev.watchtracker.data.cycle.CycleStore
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.cycle.CycleData
import dev.watchtracker.domain.cycle.CycleInsights
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.Contraceptive
import dev.watchtracker.domain.cycle.CycleSetup
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.CycleOutlook
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.ForecastCycle
import dev.watchtracker.domain.cycle.PhaseComparison
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

data class CycleUiState(
    val loading: Boolean = true,
    val data: CycleData = CycleData(),
    /** Only what the user logged on the phone; these periods can be edited or removed. */
    val log: CycleLog = CycleLog(),
    val outlook: CycleOutlook? = null,
    val forecast: List<ForecastCycle> = emptyList(),
    val comparisons: List<PhaseComparison> = emptyList(),
    /** Health Connect is installed and usable. */
    val healthConnect: Boolean = false,
    /** Cycle permissions not yet granted. */
    val missing: Set<String> = CYCLE_PERMISSIONS,
    /** Phase of each day across the scroller's range. */
    val bands: Map<LocalDate, dev.watchtracker.domain.cycle.CycleBand> = emptyMap(),
    val trends: List<dev.watchtracker.domain.cycle.DeviationSeries> = emptyList(),
    val methods: List<Contraceptive> = emptyList(),
    val atomEnabled: Boolean = false,
    val cycleConsent: Boolean = false,
)

/** Atom's short read on the day, from the cycle phase and the user's own data. */
data class CycleInsightText(val title: String = "", val body: String = "", val loading: Boolean = false)

/** Loads Health Connect cycle records and manual logs, and recomputes predictions on change. */
class CycleViewModel(app: Application) : AndroidViewModel(app) {
    private val source = CycleSource(app)
    private val store = CycleStore(app)
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val _state = MutableStateFlow(CycleUiState())
    val state: StateFlow<CycleUiState> = _state.asStateFlow()

    private val prefs = app.getSharedPreferences("cycle_prefs", android.content.Context.MODE_PRIVATE)
    private val settings = dev.watchtracker.data.SettingsStore(app)
    private val ai = dev.watchtracker.data.AiGatewayClient.forApp(app)
    private val _insight = MutableStateFlow<Map<LocalDate, CycleInsightText>>(emptyMap())
    val insight: StateFlow<Map<LocalDate, CycleInsightText>> = _insight.asStateFlow()

    private var imported = CycleData()
    private var days: List<DayMetrics> = emptyList()
    private var loaded = false

    /** Reads Health Connect again; [metrics] feeds the phase insights when the caller has them. */
    fun refresh(metrics: List<DayMetrics>? = null) {
        if (metrics != null) days = metrics
        viewModelScope.launch {
            val (data, missing) = withContext(Dispatchers.IO) {
                runCatching { source.load(zone) }.getOrDefault(CycleData()) to runCatching { source.missingPermissions() }.getOrDefault(CYCLE_PERMISSIONS)
            }
            writes.withLock {
                imported = data
                loaded = true
                recompute(store.loadAsync(), missing)
            }
        }
    }

    /** Loads once per process; screens call this on entry. */
    fun ensureLoaded(metrics: List<DayMetrics> = emptyList()) {
        if (settings.aiConsent != _state.value.atomEnabled || settings.cycleAiConsent != _state.value.cycleConsent) {
            _insight.value = emptyMap()
            _state.value = _state.value.copy(atomEnabled = settings.aiConsent, cycleConsent = settings.cycleAiConsent)
        }
        if (metrics.isNotEmpty() && metrics != days) {
            days = metrics
            if (loaded) viewModelScope.launch { writes.withLock { recompute(store.loadAsync(), _state.value.missing) } }
        }
        if (!loaded) refresh()
    }

    fun startPeriod(date: LocalDate) = edit { store.startPeriod(date) }

    fun endPeriod(date: LocalDate) = edit { store.endPeriod(date) }

    fun deletePeriod(start: LocalDate) = edit { store.deletePeriod(start) }

    fun saveDay(log: DayLog) = edit { store.logDay(log) }

    suspend fun saveMethods(methods: List<Contraceptive>) = persist {
        store.saveMethods(methods).also { prefs.edit().remove("contraception").apply() }
    }

    suspend fun configure(setup: CycleSetup, dates: Set<LocalDate>, consent: Boolean) = persist {
        store.configure(setup, dates).also { settings.cycleAiConsent = consent && settings.aiConsent }
    }

    fun loadInsight(date: LocalDate) {
        val state = _state.value
        val band = state.bands[date] ?: return
        if (_insight.value[date]?.let { it.loading || it.body.isNotBlank() } == true) return
        val fallback = CycleInsightText(fallbackTitle(band), fallbackBody(band, state.outlook, date))
        if (!settings.cycleAiConsent || !ai.isConfigured) { _insight.value = _insight.value + (date to fallback); return }
        _insight.value = _insight.value + (date to CycleInsightText(loading = true))
        viewModelScope.launch {
            val result = runCatching {
                if (!settings.cycleAiConsent) return@launch
                val json = ai.generateJson(INSIGHT_SYSTEM, insightPrompt(date, band, state), "cycle_insight", INSIGHT_SCHEMA)
                org.json.JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
            }.getOrNull()?.takeIf { it.optString("body").isNotBlank() }
            if (!settings.cycleAiConsent || _state.value.bands[date] != band) return@launch
            _insight.value = _insight.value + (date to (result?.let { CycleInsightText(it.optString("title").ifBlank { fallback.title }, it.optString("body")) } ?: fallback))
        }
    }

    private fun insightPrompt(date: LocalDate, band: dev.watchtracker.domain.cycle.CycleBand, state: CycleUiState): String {
        val o = state.outlook
        val day = days.lastOrNull { it.date == date }
        val dayOfPhase = generateSequence(date) { it.minusDays(1) }.takeWhile { state.bands[it] == band }.count()
        val cycleDay = o?.periods?.filter { !it.start.isAfter(date) }?.maxByOrNull { it.start }?.let { java.time.temporal.ChronoUnit.DAYS.between(it.start, date).toInt() + 1 }
        val when_ = when {
            date == o?.today -> "today"
            date.isBefore(o?.today ?: date) -> "a past day (" + date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.US)) + ")"
            else -> "an upcoming day (" + date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.US)) + ")"
        }
        val lines = listOfNotNull(
            "Day: $when_. Phase: ${band.label}, day $dayOfPhase of this phase.",
            cycleDay?.let { "Cycle day $it of about ${o?.stats?.cycleLength}." },
            day?.recovery?.let { "Recovery $it%." },
            day?.sleep?.let { "Slept ${it.asleep.toMinutes() / 60}h ${it.asleep.toMinutes() % 60}m." },
            day?.strain?.let { "Strain ${"%.1f".format(it)}." },
            day?.workouts?.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Workouts: ") { (it.title ?: it.type) + " " + it.duration.toMinutes() + " min" },
            state.trends.mapNotNull { s -> s.points.lastOrNull { it.date == date }?.let { "${s.metric.label}: ${"%+.1f".format(it.smooth)} ${s.metric.unit}" } }.joinToString(". ").ifBlank { null },
        )
        return lines.joinToString("\n") + "\nTitle: a warm 3 to 5 word headline in plain words, like Powering through your period or Riding the follicular high. No numbers, dates or abbreviations in the title. Body: 2 short observations using only recorded measurements. Treat phases as estimates. No causal claims or advice. Never write ISO dates or the abbreviation CD."
    }

    private fun fallbackTitle(band: dev.watchtracker.domain.cycle.CycleBand) = "${band.label} • Cycle overview"

    private fun fallbackBody(band: dev.watchtracker.domain.cycle.CycleBand, o: CycleOutlook?, date: LocalDate): String {
        if (o == null) return "Phase estimates use the dates in your log."
        val period = o.periods.lastOrNull { it.start <= date }
        return when {
            period == null -> "Phase estimates use the dates in your log."
            period.contains(date, o.today) -> "Period logged for this day. Your flow and symptom entries are available in the day card."
            else -> "Your last logged period started on ${period.start}. The ${band.label.lowercase()} phase shown here is an estimate."
        }
    }

    private companion object {
        const val INSIGHT_SYSTEM = "You are Atom, a warm, precise health coach. Be specific to the numbers given. No medical claims, no em dashes, no quotation marks."
        val INSIGHT_SCHEMA: org.json.JSONObject = org.json.JSONObject(
            """{"type":"object","properties":{"title":{"type":"string"},"body":{"type":"string"}},"required":["title","body"],"additionalProperties":false}""",
        )
    }

    // Adding an entry and then saving notes can happen in consecutive taps.
    private val writes = Mutex()

    private fun edit(change: () -> CycleLog) {
        viewModelScope.launch { persist(change) }
    }

    private suspend fun persist(change: () -> CycleLog) {
        writes.withLock {
            val log = withContext(Dispatchers.IO) { change() }
            recompute(log, _state.value.missing)
        }
    }

    private suspend fun CycleStore.loadAsync(): CycleLog = withContext(Dispatchers.IO) { load() }

    private suspend fun recompute(log: CycleLog, missing: Set<String>) {
        val today = LocalDate.now(zone)
        val next = withContext(Dispatchers.Default) {
            val merged = imported.with(log)
            val outlook = CycleMath.outlook(merged, today)
            val forecast = CycleMath.forecast(outlook)
            val bands = dev.watchtracker.domain.cycle.CycleTrends.timeline(merged, outlook, forecast, today.minusDays(200), today.plusDays(60))
            CycleUiState(
                bands = bands,
                trends = dev.watchtracker.domain.cycle.DeviationMetric.entries.map { dev.watchtracker.domain.cycle.CycleTrends.series(it, days, bands) },
                methods = log.methods.ifEmpty {
                    listOfNotNull(prefs.getString("contraception", null)?.let { Contraceptive(it, null, null) })
                },
                atomEnabled = settings.aiConsent,
                cycleConsent = settings.cycleAiConsent,
                loading = false,
                data = merged,
                log = log,
                outlook = outlook,
                forecast = forecast,
                comparisons = CycleInsights.compare(days, merged, today),
                healthConnect = source.available,
                missing = missing,
            )
        }
        if (_state.value.bands != next.bands || _state.value.cycleConsent != next.cycleConsent) _insight.value = emptyMap()
        _state.value = next
    }
}
