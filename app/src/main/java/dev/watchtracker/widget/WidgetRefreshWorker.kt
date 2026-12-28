package dev.watchtracker.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.watchtracker.data.HealthSync
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.HealthReadPermissionRequired
import dev.watchtracker.data.HealthRefresh
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.domain.Scoring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.LocalDate
import java.time.ZoneId

/**
 * Re-reads Health Connect in the background and republishes the widget snapshot.
 * Background work needs a separate grant. Only snapshots covered by current read access survive.
 */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        try {
            if (HealthRefresh.foreground.get() > 0) return Result.success()
            if (HealthConnectSource.sdkStatus(applicationContext) != androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE) {
                // A provider update must not permanently cancel a previously approved schedule.
                // Recheck grants on the next periodic run before reading anything.
                WidgetSync.observeAccess(applicationContext, null)
                dev.watchtracker.data.social.SocialSync.clearReadings(applicationContext)
                return Result.success()
            }
            val store = SettingsStore(applicationContext)
            // Same settings and same window (30 days plus 30 of baseline) as the app, so the widget
            // shows the very numbers the app does.
            val settings = scoringSettings()
            val source = store.dataSource
            var access: WidgetHealthAccess.Grant? = null
            val raw = HealthSync(applicationContext).syncInBackground(DAYS, zone, source) { scope ->
                access = WidgetSync.observeAccess(applicationContext, scope)
                dev.watchtracker.data.social.SocialSync.keepOnlyScope(applicationContext, scope)
            } ?: return Result.success()
            val grant = access ?: return Result.success()
            val days = Scoring.buildDays(raw, settings, today, DAYS)
            currentCoroutineContext().ensureActive()
            if (HealthRefresh.foreground.get() > 0 || store.dataSource != source ||
                zone != ZoneId.systemDefault() || today != LocalDate.now(zone)) return Result.success()
            var report: dev.watchtracker.domain.BioAgeReport? = null
            optional { report = bioOf(days, raw) }
            // Scoring can outlast a permission change. Verify again before publication or alerts.
            val health = HealthConnectSource(applicationContext)
            val current = health.grantedPermissions()
            val scope = health.grantScope(current)
            if (HealthRefresh.foreground.get() > 0) return Result.success()
            if (scope != grant.scope) {
                WidgetSync.observeAccess(applicationContext, scope)
                dev.watchtracker.data.social.SocialSync.keepOnlyScope(applicationContext, scope)
            }
            if (!health.backgroundGranted(current)) throw HealthReadPermissionRequired()
            if (scope != grant.scope) return Result.success()
            val snapshot = WidgetSync.snapshotOf(days, today, raw.activity[today], zone)
            if (!WidgetSync.publish(applicationContext, grant, snapshot, report)) return Result.success()
            optional { dev.watchtracker.notify.AlertNotifier.check(applicationContext, days, settings, zone = zone) }
            // Buddies' routines and groups' goal check-ins run on the same pass.
            optional { dev.watchtracker.data.agent.RoutineRunner.run(applicationContext, days, zone) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: HealthReadPermissionRequired) {
            if (HealthRefresh.foreground.get() == 0) optional { WidgetSync.backgroundAccess(applicationContext, false) }
            refreshStaleDate(today)
        } catch (_: SecurityException) {
            // Recheck on the next normal pass. Do not leave unverified readings on the launcher.
            if (HealthRefresh.foreground.get() == 0) {
                WidgetSync.observeAccess(applicationContext, null)
                dev.watchtracker.data.social.SocialSync.clearReadings(applicationContext)
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            refreshStaleDate(today)
            if (HealthRefresh.retryWorker(runAttemptCount)) return Result.retry()
        }
        return Result.success()
    }

    private suspend fun refreshStaleDate(today: LocalDate) = optional {
        val saved = WidgetSync.load(applicationContext)
        if (runAttemptCount == 0 && saved != null && saved.date != today) {
            WidgetSync.refreshAll(applicationContext)
        }
    }

    private suspend inline fun optional(block: () -> Unit) {
        currentCoroutineContext().ensureActive()
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // An optional consumer failing after a successful sync must never retry the sync.
        }
    }

    /** The same estimate the Biology tab shows: settings' age, the profile's sex, and any lab results. */
    private fun scoringSettings() = dev.watchtracker.domain.Personalise.scoringSettings(
        dev.watchtracker.data.ProfileStore(applicationContext).profile(),
        SettingsStore(applicationContext).settings(),
    )

    private fun bioOf(days: List<dev.watchtracker.domain.DayMetrics>, raw: dev.watchtracker.domain.RawHealthData): dev.watchtracker.domain.BioAgeReport? {
        val settings = scoringSettings()
        val sex = dev.watchtracker.data.ProfileStore(applicationContext).profile().sex
        val labs = dev.watchtracker.data.records.HealthRecordStore.get(applicationContext).reports.value.flatMap { r ->
            r.markers.map { dev.watchtracker.domain.BioAgeReports.Lab(it.name, it.value, it.unit, it.low, it.high, r.date) }
        }
        return dev.watchtracker.domain.BioAgeReports.build(days, raw, settings.age, sex, labs)
    }

    private companion object {
        const val DAYS = dev.watchtracker.MainViewModel.DAYS + dev.watchtracker.MainViewModel.BASELINE_DAYS
    }
}
