package dev.watchtracker.data

import android.content.Context
import android.content.pm.PackageManager

/**
 * The main app the user picked in setup. Every app writing to Health Connect is read; this one
 * ranks first in [SourcePolicy] (unless the user customised it), and others only fill days or
 * categories it has no data for, so the same steps or heart rate are never counted twice.
 */
enum class DataSource(
    val title: String,
    val devices: String,
    /** Health Connect data-origin package names written by this source. */
    val packages: Set<String>,
    /** Where the user turns on sharing to Health Connect. */
    val setupHint: String,
) {
    SAMSUNG_HEALTH(
        title = "Samsung Health",
        devices = "Galaxy Watch, Galaxy Ring, Galaxy phones",
        packages = setOf(SourcePolicy.SAMSUNG),
        setupHint = "Samsung Health → ⋮ → Settings → Health Connect → allow all",
    ),
    FITBIT(
        title = "Fitbit",
        devices = "Fitbit devices and Pixel Watch",
        packages = setOf(SourcePolicy.FITBIT),
        setupHint = "Fitbit → Health Connect → share your selected metrics",
    ),
    GOOGLE_FIT(
        title = "Google Fit",
        devices = "Android phones and watches syncing to Google Fit",
        packages = setOf(SourcePolicy.GOOGLE_FIT),
        setupHint = "Google Fit → Settings → Sync Fit with Health Connect",
    ),
    HEALTH_CONNECT(
        title = "Other watches",
        devices = "Choose a sharing app in watch setup",
        packages = emptySet(),
        setupHint = "Sync your watch, then enable sharing in its companion app or bridge if available.",
    );

    fun isInstalled(context: Context): Boolean = packages.any { pkg ->
        try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    companion object {
        fun ofPackage(pkg: String): DataSource? = entries.firstOrNull { pkg in it.packages }
    }
}
