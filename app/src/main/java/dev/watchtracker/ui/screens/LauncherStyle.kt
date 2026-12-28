package dev.watchtracker.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT as DEFAULT
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED as DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED as ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.os.Build
import dev.watchtracker.R

/** The aliases own the launcher filters. Widgets and other app entry points use MainActivity directly. */
internal enum class LauncherStyle(val alias: String, val background: Int?, val strap: Int) {
    WOVEN("Woven", null, R.mipmap.ic_launcher_foreground),
    INK("Ink", R.drawable.heart_ink, R.drawable.heart_ink_strap),
    GLACIER("Glacier", R.drawable.heart_glacier, R.drawable.heart_glacier_strap);

    fun component(context: Context) = ComponentName(context, "${context.packageName}.launcher.$alias")

    private fun enabled(context: Context) = when (context.packageManager.getComponentEnabledSetting(component(context))) {
        DEFAULT -> this == WOVEN
        ENABLED -> true
        else -> false
    }

    /** Caller runs package manager work off the UI thread. */
    fun applyTo(context: Context) {
        val pm = context.packageManager
        val ordered = listOf(this) + (entries - this)
        fun state(style: LauncherStyle) = when {
            this == WOVEN -> DEFAULT
            this == style -> ENABLED
            else -> DISABLED
        }
        if (Build.VERSION.SDK_INT >= 33) {
            pm.setComponentEnabledSettings(ordered.map {
                PackageManager.ComponentEnabledSetting(it.component(context), state(it), DONT_KILL_APP)
            })
        } else {
            // On Android 12 always enable the destination before disabling any previous launcher.
            val initial = ordered.associateWith { pm.getComponentEnabledSetting(it.component(context)) }
            try {
                ordered.forEach { style ->
                    if (initial[style] != state(style)) {
                        pm.setComponentEnabledSetting(style.component(context), state(style), DONT_KILL_APP)
                    }
                }
            } catch (error: RuntimeException) {
                // Restore enabled entries first. Leave the destination available if rollback fails.
                for (style in ordered.asReversed()) {
                    val previous = initial.getValue(style)
                    if (pm.getComponentEnabledSetting(style.component(context)) != previous) {
                        pm.setComponentEnabledSetting(style.component(context), previous, DONT_KILL_APP)
                    }
                }
                throw error
            }
        }
        check(current(context) == this)
    }

    companion object {
        fun current(context: Context) = entries.single { it.enabled(context) }
    }
}
