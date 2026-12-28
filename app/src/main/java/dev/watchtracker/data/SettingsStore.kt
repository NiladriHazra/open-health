package dev.watchtracker.data

import android.content.Context
import androidx.core.content.edit
import dev.watchtracker.domain.CalculationPreferences
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.domain.ZoneMethod
import dev.watchtracker.domain.ZonePreferences

/** Appearance: follow the phone, or force light/dark. */
enum class ThemeMode(val label: String) { AUTO("Auto"), SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private inline fun <reified T : Enum<T>> choice(key: String, fallback: T): T {
        val value = prefs.getString(key, null) ?: return fallback
        return enumValues<T>().firstOrNull { it.name == value } ?: fallback
    }

    private fun calculations(): CalculationPreferences {
        val defaults = CalculationPreferences()
        return CalculationPreferences(
            hrvAggregation = choice(KEY_HRV_AGGREGATION, defaults.hrvAggregation),
            hrvWindow = choice(KEY_HRV_WINDOW, defaults.hrvWindow),
            restingMethod = choice(KEY_RESTING_METHOD, defaults.restingMethod),
            restingWindow = choice(KEY_RESTING_WINDOW, defaults.restingWindow),
            oxygenWindow = choice(KEY_OXYGEN_WINDOW, defaults.oxygenWindow),
            breathingWindow = choice(KEY_BREATHING_WINDOW, defaults.breathingWindow),
            includeManualNights = prefs.getBoolean(KEY_MANUAL_NIGHTS, defaults.includeManualNights),
            temperatureSource = choice(KEY_TEMPERATURE_SOURCE, defaults.temperatureSource),
            caloriesDisplay = choice(KEY_CALORIES_DISPLAY, defaults.caloriesDisplay),
        )
    }

    fun settings() = UserSettings(
        calculations = calculations(),
        age = prefs.getInt(KEY_AGE, UserSettings().age),
        maxHrOverride = prefs.getInt(KEY_MAX_HR, 0),
        zonePreferences = ZonePreferences(
            method = prefs.getString(KEY_ZONE_METHOD, null)?.let { saved ->
                ZoneMethod.entries.firstOrNull { it.name == saved }
            } ?: ZoneMethod.MAX_HR,
            resting = prefs.getInt(KEY_ZONE_REST, 0),
            threshold = prefs.getInt(KEY_ZONE_THRESHOLD, 0),
            cycling = prefs.getBoolean(KEY_ZONE_CYCLING, false),
            manual = prefs.getString(KEY_ZONE_STARTS, null)?.split(',')?.map { it.toIntOrNull() ?: 0 }.orEmpty(),
        ),
        sleepGoalFromHistory = prefs.getBoolean(KEY_GOAL_FROM_HISTORY, false),
        sleepNeedHours = prefs.getFloat(KEY_SLEEP_NEED, UserSettings().sleepNeedHours.toFloat()).toDouble(),
        bedtime = prefs.getInt(KEY_BEDTIME, -1).takeIf { it >= 0 }?.let { java.time.LocalTime.ofSecondOfDay(it * 60L) },
        wakeTime = prefs.getInt(KEY_WAKE, -1).takeIf { it >= 0 }?.let { java.time.LocalTime.ofSecondOfDay(it * 60L) },
    )

    fun save(settings: UserSettings) = prefs.edit {
        putInt(KEY_AGE, settings.age)
        putInt(KEY_MAX_HR, settings.maxHrOverride)
        val calculations = settings.calculations
        putString(KEY_HRV_AGGREGATION, calculations.hrvAggregation.name)
        putString(KEY_HRV_WINDOW, calculations.hrvWindow.name)
        putString(KEY_RESTING_METHOD, calculations.restingMethod.name)
        putString(KEY_RESTING_WINDOW, calculations.restingWindow.name)
        putString(KEY_OXYGEN_WINDOW, calculations.oxygenWindow.name)
        putString(KEY_BREATHING_WINDOW, calculations.breathingWindow.name)
        putBoolean(KEY_MANUAL_NIGHTS, calculations.includeManualNights)
        putString(KEY_TEMPERATURE_SOURCE, calculations.temperatureSource.name)
        putString(KEY_CALORIES_DISPLAY, calculations.caloriesDisplay.name)
        val zones = settings.zonePreferences
        putString(KEY_ZONE_METHOD, zones.method.name)
        putInt(KEY_ZONE_REST, zones.resting)
        putInt(KEY_ZONE_THRESHOLD, zones.threshold)
        putBoolean(KEY_ZONE_CYCLING, zones.cycling)
        if (zones.manual.isEmpty()) remove(KEY_ZONE_STARTS)
        else putString(KEY_ZONE_STARTS, zones.manual.joinToString(","))
        putBoolean(KEY_GOAL_FROM_HISTORY, settings.sleepGoalFromHistory)
        putFloat(KEY_SLEEP_NEED, settings.sleepNeedHours.toFloat())
        putInt(KEY_BEDTIME, settings.bedtime?.let { it.toSecondOfDay() / 60 } ?: -1)
        putInt(KEY_WAKE, settings.wakeTime?.let { it.toSecondOfDay() / 60 } ?: -1)
    }

    var dataSource: DataSource
        get() = prefs.getString(KEY_DATA_SOURCE, null)?.let { runCatching { DataSource.valueOf(it) }.getOrNull() }
            ?: DataSource.SAMSUNG_HEALTH
        set(value) = prefs.edit { putString(KEY_DATA_SOURCE, value.name) }

    /** The Health Connect writer chosen in setup, never inferred from the watch brand. */
    val watchOrigin: String?
        get() = prefs.getString("watch_origin", null)?.takeIf { it.isNotBlank() }

    fun chooseWatchOrigin(pkg: String) {
        val source = DataSource.ofPackage(pkg) ?: DataSource.HEALTH_CONNECT
        prefs.edit {
            putString("watch_origin", pkg.takeIf { source == DataSource.HEALTH_CONNECT })
            putString(KEY_DATA_SOURCE, source.name)
        }
    }

    init {
        // The old combined choice opened Fitbit first when both apps were present.
        if (prefs.getString(KEY_DATA_SOURCE, null) == "GOOGLE") {
            dataSource = if (!DataSource.FITBIT.isInstalled(context) && DataSource.GOOGLE_FIT.isInstalled(context))
                DataSource.GOOGLE_FIT else DataSource.FITBIT
        }
    }

    /** AI Gateway key typed in-app; takes precedence over the one baked in from local.properties. */
    var aiKey: String
        get() = prefs.getString(KEY_AI_KEY, null).orEmpty()
        set(value) = prefs.edit { putString(KEY_AI_KEY, value.trim()) }

    /** User agreed that the coach may send a summary of their metrics to the AI model. */
    var aiConsent: Boolean
        get() = prefs.getBoolean(KEY_AI_CONSENT, false)
        set(value) = prefs.edit {
            putBoolean(KEY_AI_CONSENT, value)
            if (!value) remove(KEY_CYCLE_AI_CONSENT)
        }

    /** General coaching permission alone never enables reproductive data sharing. */
    var cycleAiConsent: Boolean
        get() = aiConsent && prefs.getBoolean(KEY_CYCLE_AI_CONSENT, false)
        set(value) = prefs.edit { putBoolean(KEY_CYCLE_AI_CONSENT, value && aiConsent) }

    /** Provider capabilities seen on this device, including reads the user chose to leave off. */
    internal var knownHealthReads: Set<String>?
        get() = prefs.getStringSet("known_health_reads", null)
        set(value) = prefs.edit { putStringSet("known_health_reads", value) }

    var historyWindow: HistoryWindow
        get() = HistoryWindow.fromDays(prefs.getInt("history_window_days", HistoryWindow.RECENT.days))
        set(value) = prefs.edit { putInt("history_window_days", value.days) }

    var themeMode: ThemeMode
        get() = prefs.getString(KEY_THEME, null)?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.LIGHT
        set(value) = prefs.edit { putString(KEY_THEME, value.name) }

    /** The coach finished its first-run interview and set goals. */
    var interviewDone: Boolean
        get() = prefs.getBoolean(KEY_INTERVIEW_DONE, false)
        set(value) = prefs.edit { putBoolean(KEY_INTERVIEW_DONE, value) }

    /**
     * Feature flag, off by default: when on, daily summaries and the profile sync to the
     * OpenWatch Cloudflare database and Atom answers through the server's memory (atom-chat).
     */
    var atomServerMemory: Boolean
        get() = prefs.getBoolean(KEY_ATOM_SERVER_MEMORY, false)
        set(value) = prefs.edit { putBoolean(KEY_ATOM_SERVER_MEMORY, value) }

    /** Last day the coach opened with a proactive check-in, so it does so once a day. */
    var lastCheckIn: String?
        get() = prefs.getString(KEY_LAST_CHECKIN, null)
        set(value) = prefs.edit { putString(KEY_LAST_CHECKIN, value) }

    /** AI text cached per key (e.g. one daily outlook per day) so we don't re-ask on every launch. */
    fun cachedAi(key: String): String? = prefs.getString("ai_$key", null)

    fun cacheAi(key: String, text: String) = prefs.edit { putString("ai_$key", text) }

    private companion object {
        const val KEY_DATA_SOURCE = "data_source"
        const val KEY_THEME = "theme_mode"
        const val KEY_INTERVIEW_DONE = "interview_done"
        const val KEY_ATOM_SERVER_MEMORY = "atom_cloudflare_memory"
        const val KEY_LAST_CHECKIN = "last_checkin"
        const val KEY_AI_KEY = "ai_gateway_key"
        const val KEY_CYCLE_AI_CONSENT = "cycle_ai_consent"
        const val KEY_AI_CONSENT = "ai_consent"
        const val KEY_AGE = "age"
        const val KEY_MAX_HR = "max_hr"
        const val KEY_HRV_AGGREGATION = "calculation_hrv_aggregation"
        const val KEY_HRV_WINDOW = "calculation_hrv_window"
        const val KEY_RESTING_METHOD = "calculation_resting_method"
        const val KEY_RESTING_WINDOW = "calculation_resting_window"
        const val KEY_OXYGEN_WINDOW = "calculation_oxygen_window"
        const val KEY_BREATHING_WINDOW = "calculation_breathing_window"
        const val KEY_MANUAL_NIGHTS = "calculation_manual_nights"
        const val KEY_TEMPERATURE_SOURCE = "calculation_temperature_source"
        const val KEY_CALORIES_DISPLAY = "calculation_calories_display"
        const val KEY_ZONE_METHOD = "zone_method"
        const val KEY_ZONE_REST = "zone_rest"
        const val KEY_ZONE_THRESHOLD = "zone_threshold"
        const val KEY_ZONE_CYCLING = "zone_cycling"
        const val KEY_ZONE_STARTS = "zone_starts"
        const val KEY_GOAL_FROM_HISTORY = "sleep_goal_from_history"
        const val KEY_SLEEP_NEED = "sleep_need"
        const val KEY_BEDTIME = "bedtime_min"
        const val KEY_WAKE = "wake_min"
    }
}
