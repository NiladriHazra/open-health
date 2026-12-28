package dev.watchtracker.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts tracking after a reboot or app update if it was on and background access is allowed. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!WearState.isEnabled(context) || !WearState.canTrack(context)) return
        val background = WearState.backgroundPermission
        if (background != null && !WearState.granted(context, background)) return
        runCatching { SensorService.start(context) }
    }
}
