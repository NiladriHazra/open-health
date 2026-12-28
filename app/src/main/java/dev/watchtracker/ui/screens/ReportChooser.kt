package dev.watchtracker.ui.screens

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.chooser.ChooserResult
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import java.util.UUID

/** The chooser can confirm a destination, never a completed send. */
internal fun selectedReportDestination(
    pending: String?, action: String?, resultType: Int?, hasComponent: Boolean,
): Boolean = pending != null && pending == action && hasComponent &&
    (resultType == null || resultType == ChooserResult.CHOOSER_RESULT_SELECTED_COMPONENT)

/** Scoped to one open report. Nothing about the chosen app is retained. */
internal class ReportChooser(private val context: Context, private val onSelected: () -> Unit) : BroadcastReceiver() {
    private var pending: String? = null
    private var callback: PendingIntent? = null

    fun prepare(target: Intent): Intent {
        cancel()
        val action = "${context.packageName}.REPORT_DESTINATION.${UUID.randomUUID()}"
        return try {
            ContextCompat.registerReceiver(context, this, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            pending = action
            // Only the system chooser gets this one-shot sender. It fills in the selected
            // component. The callback carries no report text, attachment or URI grant.
            val sender = PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT)
            callback = sender
            Intent.createChooser(target, "Share report", sender.intentSender)
        } catch (_: RuntimeException) {
            cancel()
            // Sharing is still useful on devices without a working callback.
            Intent.createChooser(target, "Share report")
        }
    }

    fun cancel() {
        if (pending == null) return
        pending = null
        context.unregisterReceiver(this)
        callback?.cancel()
        callback = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (pending == null || intent.action != pending) return
        val selected = try {
            if (Build.VERSION.SDK_INT >= 35 && intent.hasExtra(Intent.EXTRA_CHOOSER_RESULT)) {
                val result = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_CHOOSER_RESULT, ChooserResult::class.java)
                selectedReportDestination(pending, intent.action, result?.type, result?.selectedComponent != null)
            } else {
                val component = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java)
                selectedReportDestination(pending, intent.action, null, component != null)
            }
        } catch (_: RuntimeException) {
            false
        }
        cancel()
        if (selected) onSelected()
    }
}
