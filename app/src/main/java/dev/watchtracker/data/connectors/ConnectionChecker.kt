package dev.watchtracker.data.connectors

import android.content.Context
import android.content.pm.PackageManager
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import dev.watchtracker.data.HealthConnectSource
import java.time.ZoneId

/**
 * Reads where the watch connection stands, live from Health Connect (never from the cache), for
 * the "Your watch" card and the guided setup.
 */
class ConnectionChecker(context: Context) {
    private val app = context.applicationContext
    private val health = HealthConnectSource(app)

    fun healthConnectState(): HealthConnectState = when (HealthConnectSource.sdkStatus(app)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthConnectState.READY
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectState.NEEDS_UPDATE
        else -> HealthConnectState.MISSING
    }

    /** Permissions to ask Health Connect for. */
    fun requestable(): Set<String> = runCatching { health.requestablePermissions() }.getOrDefault(HealthConnectSource.PERMISSIONS)

    /**
     * Checks Health Connect, our read access and what [sourcePackages] wrote in the last [days].
     * With no packages it counts any app. [lastSync] is when this phone last synced.
     */
    suspend fun probe(sourcePackages: Set<String>, lastSync: Long, zone: ZoneId = ZoneId.systemDefault(), days: Int = 7): ConnectionProbe {
        val hc = healthConnectState()
        val ready = hc == HealthConnectState.READY
        val requestable = if (ready) requestable() else HealthConnectSource.PERMISSIONS
        val verified = if (ready) runCatching { health.grantedPermissions() }.getOrNull() else null
        val granted = verified.orEmpty()
        val background = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        val read = if (ready && granted.isNotEmpty()) {
            runCatching { health.probeOrigins(days, zone, granted, sourcePackages) }.getOrNull()
        } else {
            null
        }
        return ConnectionProbe(
            healthConnect = hc,
            granted = granted.count { it in requestable },
            requestable = requestable.size,
            coreGranted = granted.containsAll(HealthConnectSource.CORE_PERMISSIONS),
            sourceInstalled = sourcePackages.isEmpty() || sourcePackages.any(::isInstalled),
            sourcePackages = sourcePackages,
            recent = read?.counts.orEmpty(),
            lastSync = lastSync,
            // The whole read blowing up is a failure for every kind, not "no data".
            readFailed = read?.failed ?: if (ready && granted.isNotEmpty()) DataKind.entries.toSet() else emptySet(),
            sourceLastSeen = read?.sourceLastSeen?.toEpochMilli() ?: 0,
            backgroundRead = if (verified != null && background in requestable) background in verified else null,
        )
    }

    fun isInstalled(pkg: String): Boolean = try {
        app.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    companion object {
        const val SAMSUNG_HEALTH = "com.sec.android.app.shealth"
        const val GALAXY_WEARABLE = "com.samsung.android.app.watchmanager"
        const val FITBIT = "com.fitbit.FitbitMobile"
        const val GOOGLE_FIT = "com.google.android.apps.fitness"
        const val PIXEL_WATCH = "com.google.android.apps.wear.companion"

        /** Health Connect as a Play app (Android 13 and older) or the system module (Android 14+). */
        val HEALTH_CONNECT_PACKAGES = setOf("com.google.android.apps.healthdata", "com.google.android.healthconnect.controller")

        fun packagesFor(app: WatchApp): Set<String> = when (app) {
            WatchApp.SAMSUNG -> setOf(SAMSUNG_HEALTH)
            WatchApp.FITBIT -> setOf(FITBIT)
            WatchApp.GOOGLE_FIT -> setOf(GOOGLE_FIT)
            WatchApp.OTHER -> emptySet()
        }
    }
}
