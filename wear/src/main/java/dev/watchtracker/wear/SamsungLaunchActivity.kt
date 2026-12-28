package dev.watchtracker.wear

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.util.Log

/**
 * Opens a measurement on the watch when the phone asks (openwatch://measure/<what>, sent with
 * the phone's RemoteActivityHelper). Body composition, blood oxygen, heart rate and stress open
 * in Samsung Health, whose results reach the phone through Samsung Health; ECG opens in
 * OpenWatch. Never shown itself: it hands off and closes.
 */
class SamsungLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val what = intent?.data?.lastPathSegment
        // Samsung doesn't share ECG results with other apps, so an ECG is taken in OpenWatch itself.
        if (what == "ecg") {
            MeasureActivity.open(this, MeasureKind.ECG)
            finish()
            return
        }
        val opened = actionsFor(what).any { action ->
            try {
                startActivity(Intent(action).setPackage(SAMSUNG_HEALTH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: ActivityNotFoundException) {
                Log.w("OpenWatch", "no Samsung screen for $action")
                false
            } catch (e: SecurityException) {
                Log.w("OpenWatch", "Samsung refused $action", e)
                false
            }
        }
        if (!opened) Log.w("OpenWatch", "couldn't open Samsung's $what")
        finish()
    }

    companion object {
        const val SAMSUNG_HEALTH = "com.samsung.android.wear.shealth"
        private const val ACTION = "com.samsung.android.wear.shealth.intent.action."

        /** Samsung's screens for each measurement, straight to measuring first, then its main page. */
        fun actionsFor(what: String?): List<String> = when (what) {
            "bia" -> listOf("START_BODY_COMPOSITION_PREPARE_MEASURE", "VIEW_BODY_COMPOSITION_MAIN")
            "spo2" -> listOf("VIEW_SPO2_MEASURE", "VIEW_SPO2_MAIN")
            "hr" -> listOf("VIEW_HEART_MEASURE")
            "stress" -> listOf("START_STRESS_MEASURE", "VIEW_STRESS_MAIN")
            else -> emptyList()
        }.map { ACTION + it }
    }
}
