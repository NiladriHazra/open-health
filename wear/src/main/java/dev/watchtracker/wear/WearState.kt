package dev.watchtracker.wear

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What the watch screen shows. [status] is one short line. */
data class WearUi(
    val enabled: Boolean = false,
    val allDay: Boolean = false,
    val status: String = "Off",
    /** Extra one-line hint under the status, for statuses the user has to fix. */
    val hint: String? = null,
    val lastHr: Int? = null,
    val lastHrv: Int? = null,
    val pending: Int = 0,
    /** Health Platform tracker types this watch supports, e.g. ECG_ON_DEMAND. */
    val supported: Set<String> = emptySet(),
    /** When the phone last had everything; 0 before the first delivery. */
    val lastSync: Long = 0L,
)

/** Height, weight, sex and age for body composition, from the phone's profile or entered on the watch. */
data class BodyProfile(val heightCm: Double?, val weightKg: Double?, val sex: String?, val age: Int?) {
    val complete: Boolean get() = heightCm != null && weightKg != null && sex != null && age != null
}

/** User choices (persisted) plus live status shared by the service and the screen. */
object WearState {
    private const val PREFS = "openwatch"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ALL_DAY = "allDay"
    private const val KEY_LAST_HR = "lastHr"
    private const val KEY_LAST_HRV = "lastHrv"
    private const val KEY_LAST_SAMPLE = "lastSample"
    private const val KEY_LAST_SYNC = "lastSync"
    private const val KEY_HEIGHT = "heightCm"
    private const val KEY_WEIGHT = "weightKg"
    private const val KEY_SEX = "sex"
    private const val KEY_AGE = "age"

    private val state = MutableStateFlow(WearUi())
    val ui: StateFlow<WearUi> = state.asStateFlow()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Loads the saved choices and last readings; call before showing the screen or starting the service. */
    fun load(context: Context) {
        val p = prefs(context)
        state.update {
            it.copy(
                enabled = p.getBoolean(KEY_ENABLED, false),
                allDay = p.getBoolean(KEY_ALL_DAY, false),
                lastHr = p.getInt(KEY_LAST_HR, -1).takeIf { v -> v > 0 },
                lastHrv = p.getInt(KEY_LAST_HRV, -1).takeIf { v -> v > 0 },
                pending = VitalsBuffer.size(context),
                supported = WatchStatus.supported(context),
                lastSync = p.getLong(KEY_LAST_SYNC, 0L),
            )
        }
    }

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)
    fun isAllDay(context: Context) = prefs(context).getBoolean(KEY_ALL_DAY, false)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
        state.update { it.copy(enabled = on, status = if (on) it.status else "Off", hint = if (on) it.hint else null) }
    }

    fun setAllDay(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALL_DAY, on).apply()
        state.update { it.copy(allDay = on) }
    }

    fun setStatus(status: String, hint: String? = null) = state.update { it.copy(status = status, hint = hint) }

    fun setPending(count: Int) = state.update { it.copy(pending = count) }

    /** Shows each good heart rate as it arrives; only window means are saved. */
    fun liveHeartRate(bpm: Int) = state.update { it.copy(lastHr = bpm) }

    fun setSupported(types: Set<String>) = state.update { it.copy(supported = types) }

    fun lastSample(context: Context): Long = prefs(context).getLong(KEY_LAST_SAMPLE, 0L)

    fun lastSync(context: Context): Long = prefs(context).getLong(KEY_LAST_SYNC, 0L)

    /** Everything waiting has reached the phone. */
    fun markSynced(context: Context) {
        val now = System.currentTimeMillis()
        prefs(context).edit().putLong(KEY_LAST_SYNC, now).apply()
        state.update { it.copy(lastSync = now) }
    }

    fun bodyProfile(context: Context): BodyProfile {
        val p = prefs(context)
        return BodyProfile(
            heightCm = p.getFloat(KEY_HEIGHT, -1f).takeIf { it > 0 }?.toDouble(),
            weightKg = p.getFloat(KEY_WEIGHT, -1f).takeIf { it > 0 }?.toDouble(),
            sex = p.getString(KEY_SEX, null),
            age = p.getInt(KEY_AGE, -1).takeIf { it > 0 },
        )
    }

    fun saveBodyProfile(context: Context, profile: BodyProfile) {
        prefs(context).edit().apply {
            profile.heightCm?.let { putFloat(KEY_HEIGHT, it.toFloat()) }
            profile.weightKg?.let { putFloat(KEY_WEIGHT, it.toFloat()) }
            profile.sex?.let { putString(KEY_SEX, it) }
            profile.age?.let { putInt(KEY_AGE, it) }
        }.apply()
    }

    /** Values from the phone replace what's stored; anything the phone doesn't know is kept. */
    fun savePhoneProfile(context: Context, heightCm: Double?, weightKg: Double?, sex: String?, age: Int?) =
        saveBodyProfile(context, BodyProfile(heightCm, weightKg, sex, age))

    fun recordReading(context: Context, hr: Int?, hrv: Int?) {
        val edit = prefs(context).edit()
        edit.putLong(KEY_LAST_SAMPLE, System.currentTimeMillis())
        hr?.let { edit.putInt(KEY_LAST_HR, it) }
        hrv?.let { edit.putInt(KEY_LAST_HRV, it) }
        edit.apply()
        state.update { it.copy(lastHr = hr ?: it.lastHr, lastHrv = hrv ?: it.lastHrv) }
    }

    /** Heart rate access: BODY_SENSORS up to Wear OS 5, the health permission from Wear OS 6 (API 36). */
    val heartRatePermission: String
        get() = if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE" else Manifest.permission.BODY_SENSORS

    /** Everything asked for on screen. Skin temperature and notifications are optional extras. */
    fun foregroundPermissions(): List<String> = buildList {
        add(heartRatePermission)
        add(Manifest.permission.ACTIVITY_RECOGNITION)
        if (Build.VERSION.SDK_INT >= 36) add("android.permission.health.READ_SKIN_TEMPERATURE")
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Lets tracking restart after a reboot without opening the app; null where none is needed. */
    val backgroundPermission: String?
        get() = when {
            Build.VERSION.SDK_INT >= 36 -> "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
            Build.VERSION.SDK_INT >= 33 -> Manifest.permission.BODY_SENSORS_BACKGROUND
            else -> null
        }

    fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** The minimum to track: heart rate access plus activity recognition for the health service type. */
    fun canTrack(context: Context) =
        granted(context, heartRatePermission) && granted(context, Manifest.permission.ACTIVITY_RECOGNITION)
}
