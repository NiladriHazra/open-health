package dev.watchtracker.wear

import android.content.Context
import android.os.BatteryManager
import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import org.json.JSONArray
import org.json.JSONObject

/**
 * What this watch can measure (the Health Platform's supported tracker types) and how tracking
 * is going, sent to the phone as {"t", "types":[...], "sdk", "mode", "last", "sync", "battery", "app"}.
 * The phone uses it to decide what to offer; it isn't shown as its own screen.
 */
object WatchStatus {
    private const val PREFS = "openwatch_status"
    private const val KEY_TYPES = "types"
    private const val KEY_SDK = "sdk"
    private const val KEY_SENT = "sent"
    /** Resent at most this often while tracking, so the phone knows the watch is alive. */
    const val RESEND_MS = 30 * 60_000L

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Saves and logs the supported types; true when they changed since last time. */
    fun saveCapabilities(context: Context, types: List<String>, sdkVersion: String?): Boolean {
        Log.i("OpenWatch", "supported trackers (${sdkVersion ?: "?"}): ${types.joinToString()}")
        val joined = types.sorted().joinToString(",")
        val changed = prefs(context).getString(KEY_TYPES, null) != joined
        prefs(context).edit().putString(KEY_TYPES, joined).putString(KEY_SDK, sdkVersion).apply()
        WearState.setSupported(types.toSet())
        return changed
    }

    fun supported(context: Context): Set<String> =
        prefs(context).getString(KEY_TYPES, null)?.split(',')?.filter { it.isNotEmpty() }?.toSet().orEmpty()

    fun lastSent(context: Context): Long = prefs(context).getLong(KEY_SENT, 0L)

    fun markSent(context: Context) = prefs(context).edit().putLong(KEY_SENT, System.currentTimeMillis()).apply()

    fun build(context: Context): String {
        val battery = runCatching {
            context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull()?.takeIf { it in 0..100 }
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
        val mode = when {
            !WearState.isEnabled(context) -> "off"
            WearState.isAllDay(context) -> "all_day"
            else -> "overnight"
        }
        return JSONObject()
            .put("t", System.currentTimeMillis())
            .put("types", JSONArray(supported(context).sorted()))
            .putOpt("sdk", prefs(context).getString(KEY_SDK, null))
            .put("mode", mode)
            .putOpt("last", WearState.lastSample(context).takeIf { it > 0 })
            .putOpt("sync", WearState.lastSync(context).takeIf { it > 0 })
            .putOpt("battery", battery)
            .putOpt("app", version)
            .toString()
    }
}

/** The profile the phone sends back for body composition: {"h": cm, "w": kg, "sex": "male"|"female", "age": years}. */
class PhoneMessageListener : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path == WatchTemplates.PATH) {
            WatchTemplates.receive(this, event)
            return
        }
        if (event.path != PhoneLink.PROFILE_PATH) return
        runCatching {
            val o = JSONObject(String(event.data, Charsets.UTF_8))
            WearState.savePhoneProfile(
                this,
                heightCm = o.optDouble("h").takeIf { !it.isNaN() && it in 100.0..250.0 },
                weightKg = o.optDouble("w").takeIf { !it.isNaN() && it in 25.0..300.0 },
                sex = o.optString("sex").takeIf { it == "male" || it == "female" },
                age = o.optInt("age", -1).takeIf { it in 10..100 },
            )
            Log.i("OpenWatch", "profile from phone")
        }
    }
}
