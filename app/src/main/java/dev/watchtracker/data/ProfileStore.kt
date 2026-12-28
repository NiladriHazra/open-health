package dev.watchtracker.data

import android.content.Context
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.Units
import dev.watchtracker.domain.UserProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

/** A renamed profile keeps its choice. Account identifiers never become raw preference keys. */
internal fun betaDismissalKey(subject: String?): String {
    val owner = subject?.let { id ->
        MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    } ?: "local"
    return "beta_dismissed_$owner"
}

/** The user's profile in its own SharedPreferences, as one JSON value so fields save together. */
class ProfileStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("profile", Context.MODE_PRIVATE)

    init {
        if (updates.value == null) updates.value = load()
    }

    /** The saved profile, or null before onboarding. */
    fun load(): UserProfile? = prefs.getString(KEY_PROFILE, null)?.let(ProfileCodec::decode)

    /** The saved profile, or an empty one. */
    fun profile(): UserProfile = load() ?: UserProfile()

    fun save(profile: UserProfile) {
        prefs.edit { putString(KEY_PROFILE, ProfileCodec.encode(profile)) }
        updates.value = profile
    }

    /** True once the user finished (or skipped through) profile onboarding. */
    var onboarded: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDED, false)
        set(value) = prefs.edit { putBoolean(KEY_ONBOARDED, value) }

    /** Changes saved through any [ProfileStore] in this process, for screens that react live. */
    val changes: StateFlow<UserProfile?> get() = updates.asStateFlow()

    internal fun betaDismissed(subject: String?) = prefs.getBoolean(betaDismissalKey(subject), false)

    internal fun dismissBeta(subject: String?) = prefs.edit { putBoolean(betaDismissalKey(subject), true) }

    fun clear() {
        val owner = dev.watchtracker.data.auth.AccountStore(app).load()?.sub
        dev.watchtracker.data.journal.JournalDetailStore(app).saveEnergy(owner, dev.watchtracker.data.journal.EnergyJournal())
        prefs.edit { clear() }
        updates.value = null
    }

    private companion object {
        const val KEY_PROFILE = "profile_json"
        const val KEY_ONBOARDED = "onboarded"
        val updates = MutableStateFlow<UserProfile?>(null)
    }
}

/** JSON form of [UserProfile]. Unknown or broken values fall back to defaults instead of failing. */
internal object ProfileCodec {
    fun encode(p: UserProfile): String = JSONObject()
        .put("v", 1)
        .put("name", p.name)
        .put("sex", p.sex.name)
        .put("birthDate", p.birthDate?.toString() ?: JSONObject.NULL)
        .put("heightCm", p.heightCm ?: JSONObject.NULL)
        .put("weightKg", p.weightKg ?: JSONObject.NULL)
        .put("goals", JSONArray(p.goals.map { it.name }))
        .put("priorities", JSONArray(FocusPriority.forGoals(p.priorities, p.goals).map { it.name }))
        .put("trackCycle", p.trackCycle)
        .put("units", p.units.name)
        .toString()

    fun decode(json: String): UserProfile? = runCatching {
        val o = JSONObject(json)
        val savedGoals = o.optJSONArray("goals")
        val goals = (0 until (savedGoals?.length() ?: 0)).mapNotNull { i ->
            FocusArea.entries.firstOrNull { it.name == savedGoals?.optString(i) }
        }.toSet()
        val savedPriorities = o.optJSONArray("priorities")
        val priorities = (0 until (savedPriorities?.length() ?: 0)).mapNotNull { i ->
            FocusPriority.entries.firstOrNull { it.name == savedPriorities?.optString(i) }
        }.toSet()
        UserProfile(
            name = o.optString("name"),
            sex = enumOr(o.optString("sex"), Sex.UNSPECIFIED),
            birthDate = o.optStringOrNull("birthDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            heightCm = o.optDoubleOrNull("heightCm"),
            weightKg = o.optDoubleOrNull("weightKg"),
            goals = goals,
            priorities = FocusPriority.forGoals(priorities, goals),
            trackCycle = o.optBoolean("trackCycle", false),
            units = enumOr(o.optString("units"), Units.METRIC),
        )
    }.getOrNull()

    private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
        runCatching { enumValueOf<E>(name) }.getOrDefault(fallback)

    private fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }

    private fun JSONObject.optDoubleOrNull(key: String): Double? = if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }
}

/** Latest height and weight already in Health Connect, used to prefill onboarding. */
object ProfilePrefill {
    data class Body(val heightCm: Double?, val weightKg: Double?)

    /** Reads the newest reading of each from the last two years; nulls when not allowed or absent. */
    suspend fun fromHealthConnect(context: Context): Body = runCatching {
        if (HealthConnectSource.sdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) return Body(null, null)
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        val range = TimeRangeFilter.between(Instant.now().minus(730, ChronoUnit.DAYS), Instant.now())

        suspend fun <T : Record> latest(type: KClass<T>): T? =
            if (HealthPermission.getReadPermission(type) !in granted) null
            else client.readRecords(ReadRecordsRequest(type, range, ascendingOrder = false, pageSize = 1)).records.firstOrNull()

        Body(
            heightCm = latest(HeightRecord::class)?.height?.inMeters?.times(100)?.takeIf { it in 50.0..260.0 },
            weightKg = latest(WeightRecord::class)?.weight?.inKilograms?.takeIf { it in 20.0..400.0 },
        )
    }.getOrDefault(Body(null, null))
}
