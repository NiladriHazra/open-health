package dev.watchtracker.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.health.connect.client.permission.HealthPermission
import androidx.room.withTransaction
import dev.watchtracker.BuildConfig
import dev.watchtracker.data.db.CacheAssembler
import dev.watchtracker.data.db.HealthDatabase
import dev.watchtracker.data.db.PointKind
import dev.watchtracker.data.db.RecordBatch
import dev.watchtracker.data.db.SyncStateEntity
import dev.watchtracker.data.db.WorkoutCodec
import dev.watchtracker.data.watch.WatchVitals
import dev.watchtracker.data.watch.WatchVitalsStore
import dev.watchtracker.data.watch.WatchMeasureStore
import dev.watchtracker.data.watch.WatchMeasurement
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.RoutePoint
import dev.watchtracker.domain.SourceCategory
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.domain.Workout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal class HealthReadPermissionRequired : IllegalStateException("No Health Connect readings are shared.")

/**
 * Keeps an on-device copy of the user's Health Connect records from every connected app, so the
 * app can draw instantly, then brings it up to date with the Changes API instead of re-reading
 * everything. Which app wins for each category is decided when reading, by [SourcePolicy], so
 * changing preferences never needs a re-download.
 */
class HealthSync(context: Context) {
    private val appContext = context.applicationContext
    private val samsung = dev.watchtracker.data.samsung.SamsungDirectSync(appContext)
    private val healthConnect = HealthConnectSource(context)
    private val db = HealthDatabase.get(context)
    private val dao = db.dao()

    /** Instantly returns what's cached for the window (null if nothing cached yet). */
    suspend fun cached(days: Int, zone: ZoneId, source: DataSource, expectedScope: String,
        requireComplete: Boolean = false): RawHealthData? = withContext(Dispatchers.IO) {
        lock.withLock {
            timed("cached($days)") {
                val state = state()
                if (state[KEY_SCOPE] != SCOPE || state[KEY_SYNCED_FROM] == null) return@timed null
                if (!SyncRules.canUseCache(expectedScope, state[KEY_GRANTS], requireComplete,
                        state[KEY_TOKEN], state[KEY_LAST_SYNC]?.toLongOrNull())) return@timed null
                read(days, zone, source, state)
            }
        }
    }

    /**
     * Brings the cache up to date and returns the window. Full read on first run, a change in
     * granted types, window extension beyond what's synced, or an expired token; otherwise
     * incremental via the changes token. Daily totals for the last 3 days are always refreshed
     * (and the whole window on full reads). [source] is the app picked in setup; it ranks first
     * unless the user customised the [SourcePolicy].
     */
    suspend fun sync(days: Int, zone: ZoneId, source: DataSource, fullRead: Boolean = false,
        selectedDate: LocalDate? = null, automatic: Boolean = false, expectedScope: String? = null,
        // Setup, connectors and workers cannot display partial data. Let them keep their
        // last successful snapshot. Home supplies an explicit handler and shows a retry state.
        onPartialRead: () -> Unit = { throw java.io.IOException("Health Connect sync incomplete") },
    ): RawHealthData = lock.withLock {
        withContext(Dispatchers.IO) {
            timed("sync($days)") {
                val granted = healthConnect.grantedPermissions()
                val scope = healthConnect.grantScope(granted) ?: throw HealthReadPermissionRequired()
                if (expectedScope != null && expectedScope != scope) throw SecurityException("Health Connect access changed")
                // A worker already in flight when the app opened may have just filled this window.
                // Explicit refreshes, selected-day reads and wider windows must always reach the provider.
                val pass = lastPass
                if (automatic && !fullRead && selectedDate == null && pass?.coversForeground(scope, zone, days, source) == true) {
                    val cached = state()
                    if (cached[KEY_SCOPE] == SCOPE && cached[KEY_GRANTS] == scope &&
                        cached[KEY_LAST_SYNC]?.toLongOrNull() == pass.at && cached[KEY_SYNCED_FROM] != null
                    ) return@timed read(days, zone, source, cached)
                }
                syncLocked(days, zone, source, fullRead, selectedDate, granted, null, onPartialRead)
            }
        }
    }

    /** Check background access under the same lock as the read. Null means the app already covers this pass. */
    internal suspend fun syncInBackground(
        days: Int, zone: ZoneId, source: DataSource, onAccess: suspend (String?) -> Unit,
    ): RawHealthData? =
        lock.withLock {
            withContext(Dispatchers.IO) {
                val granted = healthConnect.grantedPermissions()
                onAccess(healthConnect.grantScope(granted))
                if (!healthConnect.backgroundGranted(granted)) throw HealthReadPermissionRequired()
                // A recent foreground read can have been cancelled before it published anything.
                if (HealthRefresh.foreground.get() > 0) return@withContext null
                syncLocked(days, zone, source, false, null, granted, onAccess) {
                    throw java.io.IOException("Health Connect sync incomplete")
                }
            }
        }

    /** The GPS track of [workout], loaded on demand so lists of workouts stay light. */
    suspend fun route(workout: Workout): List<RoutePoint> = withContext(Dispatchers.IO) {
        dao.route(workout.id)?.let { WorkoutCodec.decodeRoute(workout.start.toEpochMilli(), it.points) }.orEmpty()
    }

    /** Apps that wrote each category recently, as of the last sync. */
    suspend fun originsByCategory(): Map<SourceCategory, Set<String>> = withContext(Dispatchers.IO) {
        decodeOrigins(state()[KEY_ORIGINS_BY_CATEGORY])
    }

    /** Build the settings list only when opened. Keep revoked or unsupported streams out of it. */
    internal suspend fun sourceDates(zone: ZoneId): Map<SourceMetric, Map<String, LocalDate>> = withContext(Dispatchers.IO) {
        val allowed = healthConnect.readableNames(healthConnect.grantedPermissions())
        if (allowed.isEmpty()) return@withContext emptyMap()
        val today = LocalDate.now(zone)
        val first = today.minusDays(365)
        val now = System.currentTimeMillis()
        val measured = if (SourceMetric.TOTAL.permission in allowed) CacheAssembler.measuredTotalDays(
            dao.totalIntervals(first.atStartOfDay(zone).toInstant().toEpochMilli(), now), zone, now,
        ) else emptySet()
        sourceDatesOf(dao.sourceStamps(), dao.activity(first.toEpochDay(), today.toEpochDay()), measured, allowed, zone)
    }

    private suspend fun syncLocked(days: Int, zone: ZoneId, source: DataSource, fullRead: Boolean,
        selectedDate: LocalDate?, granted: Set<String>, backgroundAccess: (suspend (String?) -> Unit)?,
        onPartialRead: () -> Unit,
    ): RawHealthData {
        val background = backgroundAccess != null
        val grantKey = healthConnect.grantScope(granted) ?: throw HealthReadPermissionRequired()
        lastPass = null
        val state = state()
        val today = LocalDate.now(zone)
        val now = Instant.now()
        val priorExtended = state[KEY_EXTENDED_FROM]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val cutoffDay = retentionStart(today, days, priorExtended)
        val syncedFrom = state[KEY_SYNCED_FROM]?.toLongOrNull()?.let(Instant::ofEpochMilli)?.let { previous ->
            // Older versions pruned at 400 days without moving the sync marker forward.
            val retained = retentionStart(today, 0, priorExtended).atStartOfDay(zone).toInstant()
            maxOf(previous, retained)
        }
        val token = state[KEY_TOKEN]
        val sameScope = state[KEY_SCOPE] == SCOPE && state[KEY_GRANTS] == grantKey
        val history = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
        // Remember the ordinary-access boundary separately. Adding a record type or later
        // disabling extended history need not throw away the months since the first grant.
        val previousBoundary = state[KEY_ORDINARY_FROM]?.toLongOrNull()?.let(Instant::ofEpochMilli)
            ?: syncedFrom.takeIf { sameScope && !history && !token.isNullOrBlank() }
        val ordinaryFrom = SyncRules.ordinaryFrom(now, zone, previousBoundary)
        val readableFrom = ordinaryFrom.takeUnless { history }
        fun start(daysAgo: Long): Instant {
            val requested = today.minusDays(daysAgo).atStartOfDay(zone).toInstant()
            return maxOf(requested, readableFrom ?: requested)
        }
        val windowFrom = start(days.toLong())
        val windowStart = windowFrom.atZone(zone).toLocalDate()
        val bodyFrom = start(BODY_LOOKBACK_DAYS)

        val changes = if (!fullRead && sameScope && !token.isNullOrEmpty() && syncedFrom != null) healthConnect.changesSince(token) else null
        val updates = mutableMapOf(KEY_SCOPE to SCOPE, KEY_GRANTS to grantKey,
            KEY_ORDINARY_FROM to ordinaryFrom.toEpochMilli().toString())
        val discoveryFailed = java.util.concurrent.atomic.AtomicBoolean(false)
        val complete: Boolean
        val writeRecords: suspend () -> Unit

        if (changes == null || changes.expired) {
            // Full read. Take the token first so nothing written during the read is missed. It never
            // narrows what's cached: a shorter caller (the widget worker) still re-reads every day
            // the app had synced, so a full read can't silently drop older history.
            val fullFrom = SyncRules.fullReadFrom(windowFrom, syncedFrom.takeIf { state[KEY_SCOPE] == SCOPE })
                .let { maxOf(it, readableFrom ?: it) }
            val fullStart = fullFrom.atZone(zone).toLocalDate()
            val newToken = healthConnect.changesToken(granted)
            val origins = healthConnect.originsByCategory(zone, granted, readableFrom) { discoveryFailed.set(true) }
            val (read, daily, legacyOrigins) = coroutineScope {
                val records = async { healthConnect.readForCache(fullFrom, now, granted, bodyFrom) }
                val aggregates = async { healthConnect.dailyActivityByOrigin(fullStart, today, granted, totalsOrigins(origins)) }
                val recent = async { healthConnect.originsWithData(zone, granted) { discoveryFailed.set(true) } }
                Triple(records.await(), aggregates.await(), recent.await())
            }
            complete = SyncRules.complete(read.complete, daily.failedOrigins, discoveryFailed.get())
            writeRecords = {
                if (complete) {
                    dao.clearHeartRate()
                    dao.clearSleep()
                    dao.clearWorkouts()
                    dao.clearRoutes()
                    dao.clearPoints()
                    dao.clearIntervals()
                    dao.clearSeries()
                    dao.clearActivity()
                }
                apply(read.batch)
                dao.upsertActivity(daily.rows)
            }
            // No token after a partial read, so the next sync does the full read again.
            updates[KEY_TOKEN] = if (complete) newToken.orEmpty() else ""
            updates[KEY_SYNCED_FROM] = fullFrom.toEpochMilli().toString()
            updates[KEY_ORIGINS] = legacyOrigins.joinToString(SEP)
            updates[KEY_ORIGINS_BY_CATEGORY] = encodeOrigins(origins)
            updates[KEY_ORIGINS_AT] = now.toEpochMilli().toString()
            log("full read: ${read.batch.size} records, ${daily.rows.size} daily rows, failed ${read.failedTypes + daily.failedOrigins}")
        } else {
            // Incremental: apply what changed, extend backwards if the window grew, refresh recent totals.
            val extendFrom = if (windowFrom < syncedFrom!!) windowFrom else null
            val known = decodeOrigins(state[KEY_ORIGINS_BY_CATEGORY])
            // An app writing for the first time (say Samsung Health once sharing is switched on)
            // must count right away, not after the origins cache expires.
            val newOrigin = changes.origins.any { origin -> known.values.none { origin in it } } ||
                changes.totalsOrigins.any { it !in totalsOrigins(known) }
            val refreshOrigins = newOrigin || (state[KEY_ORIGINS_AT]?.toLongOrNull() ?: 0L) < now.toEpochMilli() - ORIGINS_TTL_MS
            val origins = if (refreshOrigins) healthConnect.originsByCategory(zone, granted, readableFrom) { discoveryFailed.set(true) } else known
            // A deleted record carries no time. If it could have been steps, calories, distance,
            // food or water, any day may have changed, so every day's totals are read again.
            val deleted = changes.batch.deletedIds.toList()
            val outside = deleted.chunked(ID_CHUNK).sumOf { dao.idsOutsideTotals(it).size }
            val activityFrom = SyncRules.activityFrom(
                today = today,
                // Widget checks can advance the shared token. Refresh affected historical
                // totals across the full retained range, even when the widget requests fewer days.
                windowStart = minOf(windowStart, syncedFrom.atZone(zone).toLocalDate()).coerceAtLeast(cutoffDay),
                extended = extendFrom != null,
                selectedDate = selectedDate,
                backlog = changes.earliest?.atZone(zone)?.toLocalDate(),
                totalsDeleted = outside < deleted.size,
            )
            val (older, daily, legacyOrigins) = coroutineScope {
                val olderAsync = extendFrom?.let { from -> async { healthConnect.readForCache(from, syncedFrom, granted) } }
                val aggregates = async { healthConnect.dailyActivityByOrigin(activityFrom, today, granted, totalsOrigins(origins)) }
                val recent = if (refreshOrigins) async { healthConnect.originsWithData(zone, granted) { discoveryFailed.set(true) } } else null
                Triple(olderAsync?.await(), aggregates.await(), recent?.await())
            }
            writeRecords = {
                apply(changes.batch)
                older?.let { apply(it.batch) }
                dao.deleteActivity(activityFrom.toEpochDay(), today.toEpochDay())
                dao.upsertActivity(daily.rows)
            }
            complete = SyncRules.complete(older?.complete != false, daily.failedOrigins, discoveryFailed.get())
            // Retry the same changes on failure, including older aggregates and deletions.
            if (complete) {
                updates[KEY_TOKEN] = changes.nextToken ?: token!!
                if (extendFrom != null) updates[KEY_SYNCED_FROM] = extendFrom.toEpochMilli().toString()
            }
            if (legacyOrigins != null) {
                updates[KEY_ORIGINS] = legacyOrigins.joinToString(SEP)
                updates[KEY_ORIGINS_BY_CATEGORY] = encodeOrigins(origins)
                updates[KEY_ORIGINS_AT] = now.toEpochMilli().toString()
            }
            log("incremental: ${changes.batch.size} changed, ${older?.batch?.size ?: 0} older, totals from $activityFrom")
        }

        if (discoveryFailed.get()) {
            updates.remove(KEY_ORIGINS)
            updates.remove(KEY_ORIGINS_BY_CATEGORY)
            updates[KEY_ORIGINS_AT] = "0"
        }
        updates[KEY_MISSING] = healthConnect.missingTypes(granted).joinToString(SEP)
        if (complete && days > STANDARD_RETENTION) updates[KEY_EXTENDED_FROM] = cutoffDay.toString()
        currentCoroutineContext().ensureActive()
        val verified = healthConnect.grantedPermissions()
        val verifiedScope = healthConnect.grantScope(verified)
        if (verifiedScope != grantKey) backgroundAccess?.invoke(verifiedScope)
        if (background && !healthConnect.backgroundGranted(verified)) throw HealthReadPermissionRequired()
        if (verifiedScope != grantKey) throw SecurityException("Health Connect access changed")
        // A first read may show the available types. Never overwrite a previous snapshot,
        // consume deletions or move its token forward when a later read is incomplete.
        val previousSnapshot = !token.isNullOrBlank() || state[KEY_LAST_SYNC] != null
        if (!complete && state[KEY_SYNCED_FROM] != null && (!sameScope || previousSnapshot)) {
            if (!sameScope) throw java.io.IOException("Health Connect access changed during an incomplete read")
            onPartialRead()
            return read(days, zone, source, state)
        }
        // Cancellation must roll back the permission scope and changes token with the rows.
        db.withTransaction {
            writeRecords()
            prune(cutoffDay, zone)
            dao.putState(updates.map { (k, v) -> SyncStateEntity(k, v) })
        }
        // Samsung's direct extras (Energy Score, sleep score, skin temperature) ride every sync;
        // a missing or refused connection just leaves the last cached values in place.
        try {
            samsung.refresh(days, zone)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            log("samsung: ${failure.message}")
        }
        val result = read(days, zone, source, state())
        currentCoroutineContext().ensureActive()
        if (complete) {
            val finished = System.currentTimeMillis()
            dao.putState(listOf(SyncStateEntity(KEY_LAST_SYNC, finished.toString())))
            lastPass = CompletedPass(grantKey, zone, days, source, background, today, finished)
        } else onPartialRead()
        return result
    }

    /** Apps whose daily totals are worth aggregating: anything that logs movement, food or water. */
    private fun totalsOrigins(origins: Map<SourceCategory, Set<String>>): Set<String> =
        origins[SourceCategory.ACTIVITY].orEmpty() + origins[SourceCategory.NUTRITION].orEmpty()

    /** Writes a batch: deletions first, then sampled records replaced wholesale, then upserts. */
    private suspend fun apply(batch: RecordBatch) {
        if (batch.isEmpty) return
        batch.deletedIds.chunked(CHUNK).forEach { ids ->
            dao.deleteHeartRate(ids)
            dao.deleteSleep(ids)
            dao.deleteWorkouts(ids)
            dao.deleteRoutes(ids)
            dao.deletePoints(ids)
            dao.deleteIntervals(ids)
            dao.deleteSeries(ids)
        }
        batch.heartRate.keys.chunked(CHUNK).forEach { dao.deleteHeartRate(it) }
        batch.series.keys.chunked(CHUNK).forEach { dao.deleteSeries(it) }
        // A workout re-sent without a route (consent revoked) must lose its old track.
        batch.workouts.keys.filterNot { it in batch.routes }.chunked(CHUNK).forEach { dao.deleteRoutes(it) }
        dao.upsertHeartRate(batch.heartRate.values.flatten())
        dao.upsertSleep(batch.sleep.values.toList())
        dao.upsertWorkouts(batch.workouts.values.toList())
        dao.upsertRoutes(batch.routes.values.toList())
        dao.upsertPoints(batch.points.values.toList())
        dao.upsertIntervals(batch.intervals.values.toList())
        dao.upsertSeries(batch.series.values.flatten())
    }

    private suspend fun prune(cutoffDay: LocalDate, zone: ZoneId) {
        val cutoff = cutoffDay.atStartOfDay(zone).toInstant().toEpochMilli()
        dao.pruneHeartRate(cutoff)
        dao.pruneSleep(cutoff)
        dao.pruneRoutes(cutoff)
        dao.pruneWorkouts(cutoff)
        dao.prunePoints(cutoff)
        dao.pruneIntervals(cutoff)
        dao.pruneSeries(cutoff)
        dao.pruneActivity(cutoffDay.toEpochDay())
    }

    /** Reads every table for the window in parallel and assembles the domain model through the source policy. */
    private suspend fun read(days: Int, zone: ZoneId, source: DataSource, state: Map<String, String>): RawHealthData = coroutineScope {
        val today = LocalDate.now(zone)
        val from = today.minusDays(days.toLong())
        val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val bodyFromMs = minOf(fromMs, today.minusDays(BODY_LOOKBACK_DAYS).atStartOfDay(zone).toInstant().toEpochMilli())
        val toMs = System.currentTimeMillis()
        val hr = async { dao.heartRate(fromMs, toMs) }
        val sleep = async { dao.sleep(fromMs, toMs) }
        val workouts = async { dao.workouts(fromMs, toMs) }
        val points = async { dao.points(WINDOW_KINDS, fromMs, toMs) }
        val bodyPoints = async { dao.points(BODY_KINDS, bodyFromMs, toMs) }
        val intervals = async { dao.intervals(fromMs, toMs) }
        val series = async { dao.series(fromMs, toMs) }
        val activity = async { dao.activity(from.toEpochDay(), today.toEpochDay()) }
        val origins = decodeOrigins(state[KEY_ORIGINS_BY_CATEGORY])
        CacheAssembler.assemble(
            zone = zone,
            heartRate = hr.await(),
            sleep = sleep.await(),
            workouts = workouts.await(),
            points = points.await() + bodyPoints.await(),
            activity = activity.await(),
            missingTypes = state[KEY_MISSING].splitSet(),
            originsWithData = state[KEY_ORIGINS].splitSet(),
            intervals = intervals.await(),
            series = series.await(),
            policy = SourcePolicy.effective(appContext, origins, source),
            originsByCategory = origins,
        ).let { raw ->
            // HRV and skin temperature from the OpenWatch watch app, which Samsung Health doesn't share.
            val watch = WatchVitalsStore.get(appContext)
            val since = from.atStartOfDay(zone).toInstant()
            // Body composition measured on the watch (our app or Samsung's) joins the scale's readings;
            // the latest wins. Samsung also writes weight and body fat to Health Connect, so the same
            // measurement can arrive twice: one reading per couple of minutes is kept.
            val bia = WatchMeasureStore.get(appContext).items.value.filterIsInstance<WatchMeasurement.Body>()
            val samsungDirect = samsung.cached()
            fun bodySeries(have: List<TimedValue>, pick: (WatchMeasurement.Body) -> Double?, samsungPick: (dev.watchtracker.domain.SamsungBody) -> Double?) =
                WatchVitals.distinctReadings(
                    have + bia.mapNotNull { m -> pick(m)?.let { TimedValue(Instant.ofEpochMilli(m.t), it) } } +
                        samsungDirect.body.mapNotNull { b -> samsungPick(b)?.let { TimedValue(b.time, it) } },
                )
            raw.copy(
                // Samsung can write a night both whole and in pieces; keep each stretch once.
                sleep = dev.watchtracker.domain.ManualSleep.merge(
                    dev.watchtracker.domain.Scoring.distinctSleep(raw.sleep),
                    ManualSleepStore(appContext).entries().filter { it.end >= since },
                    zone, Instant.ofEpochMilli(toMs),
                ),
                weightKg = bodySeries(raw.weightKg, { null }, { it.weightKg }),
                bodyFatPct = bodySeries(raw.bodyFatPct, { it.fatPct }, { it.fatPct }),
                leanMassKg = bodySeries(raw.leanMassKg, { it.fatFreeKg }, { it.fatFreeKg }),
                bodyWaterKg = bodySeries(raw.bodyWaterKg, { it.waterKg }, { it.waterKg }),
                bmrKcal = bodySeries(raw.bmrKcal, { it.bmrKcal }, { it.bmrKcal }),
                skeletalMuscleKg = bodySeries(emptyList(), { it.skeletalMuscleKg }, { it.skeletalMuscleKg }),
                samsung = samsungDirect.window(from, today),
                // Heart rate from the watch where Samsung Health hasn't exported yet, so the latest is current.
                heartRate = WatchVitals.mergeHr(raw.heartRate, watch.hrSamples().filter { it.time >= since }),
                hrv = WatchVitals.mergeHrv(raw.hrv, watch.hrvSamples().filter { it.time >= since }),
                watchSkinC = watch.skinSamples().filter { it.time >= since },
                // Breathing from the watch only where Health Connect has none (same rule as HRV).
                respiratoryRate = WatchVitals.mergeHrv(raw.respiratoryRate, watch.breathingSamples().filter { it.time >= since }),
            )
        }
    }

    /** When the app last finished a sync with Health Connect (any screen or the background worker). */
    suspend fun lastSyncMillis(): Long = state()[KEY_LAST_SYNC]?.toLongOrNull() ?: 0L

    private suspend fun state(): Map<String, String> = dao.state().associate { it.key to it.value }

    private fun String?.splitSet(): Set<String> = if (isNullOrEmpty()) emptySet() else split(SEP).toSet()

    private fun encodeOrigins(origins: Map<SourceCategory, Set<String>>): String =
        origins.entries.joinToString(SEP) { (cat, pkgs) -> "${cat.name}=${pkgs.joinToString(",")}" }

    private fun decodeOrigins(packed: String?): Map<SourceCategory, Set<String>> =
        packed.splitSet().mapNotNull { line ->
            val cat = runCatching { SourceCategory.valueOf(line.substringBefore('=')) }.getOrNull() ?: return@mapNotNull null
            cat to line.substringAfter('=').split(',').filter { it.isNotEmpty() }.toSet()
        }.toMap()

    private inline fun <T> timed(label: String, block: () -> T): T {
        val start = SystemClock.elapsedRealtime()
        return block().also { log("$label took ${SystemClock.elapsedRealtime() - start} ms") }
    }

    private fun log(message: String) {
        if (BuildConfig.DEBUG) Log.d(TAG, message)
    }

    /** Pure rules for what a sync reads, kept apart so they can be tested without Health Connect. */
    internal object SyncRules {
        /** An incomplete initial read can support a local retry screen, never automatic sharing. */
        fun canUseCache(expected: String, saved: String?, requireComplete: Boolean, token: String?, lastSync: Long?): Boolean =
            expected.isNotBlank() && expected == saved &&
                (!requireComplete || (!token.isNullOrBlank() && lastSync != null && lastSync > 0))

        fun scope(types: List<String>, history: Boolean): String =
            (types + if (history) listOf("history") else emptyList()).sorted().joinToString(",")

        fun complete(records: Boolean, failedOrigins: Set<String>, discoveryFailed: Boolean): Boolean =
            records && failedOrigins.isEmpty() && !discoveryFailed

        /** Where a full read starts: the requested window, or further back if more was already cached. */
        fun fullReadFrom(windowFrom: Instant, syncedFrom: Instant?): Instant =
            if (syncedFrom != null && syncedFrom < windowFrom) syncedFrom else windowFrom

        /**
         * Without history access the boundary is 30 days before the first grant. Android does
         * not supply that date. Start with whole local days and keep the earliest successful
         * boundary so it does not slide forward each day. Extended access bypasses this floor.
         */
        fun ordinaryFrom(now: Instant, zone: ZoneId, previouslyRead: Instant?): Instant {
            val firstDay = now.minus(java.time.Duration.ofDays(30)).atZone(zone).toLocalDate().plusDays(1)
                .atStartOfDay(zone).toInstant()
            return minOf(firstDay, previouslyRead ?: firstDay)
        }

        /**
         * First day whose daily totals an incremental sync re-reads: the last few days always,
         * every day a synced backlog touched, and the whole window when it was just extended or a
         * deleted record may have been part of a total (a deletion says nothing about its day).
         */
        fun activityFrom(today: LocalDate, windowStart: LocalDate, extended: Boolean, backlog: LocalDate?, totalsDeleted: Boolean, selectedDate: LocalDate? = null): LocalDate {
            if (extended || totalsDeleted) return windowStart
            val recent = today.minusDays(RECENT_ACTIVITY_DAYS - 1)
            val touched = backlog?.coerceAtLeast(windowStart) ?: recent
            return minOf(recent, touched, selectedDate?.coerceAtLeast(windowStart) ?: recent)
        }
    }

    internal data class CompletedPass(
        val scope: String, val zone: ZoneId, val days: Int, val source: DataSource,
        val background: Boolean, val date: LocalDate, val at: Long,
    ) {
        fun coversForeground(key: String, area: ZoneId, window: Int, writer: DataSource,
            now: Long = System.currentTimeMillis(),
        ): Boolean =
            background && scope == key && zone == area && days >= window && source == writer &&
                now - at in 0L until 60_000L && date == Instant.ofEpochMilli(now).atZone(area).toLocalDate()
    }

    private companion object {
        const val TAG = "HealthSync"

        /** One sync at a time across the app and the widget worker. */
        val lock = Mutex()
        var lastPass: CompletedPass? = null

        /** Cache layout marker: every app's records, chosen between at read time. */
        const val SCOPE = "all-origins-v3"

        const val KEY_SCOPE = "scope"
        const val KEY_GRANTS = "grants"
        const val KEY_TOKEN = "changes_token"
        const val KEY_SYNCED_FROM = "synced_from"
        const val KEY_ORDINARY_FROM = "ordinary_from"
        const val KEY_EXTENDED_FROM = "extended_from"
        const val KEY_LAST_SYNC = "last_sync"
        const val KEY_MISSING = "missing_types"
        const val KEY_ORIGINS = "origins"
        const val KEY_ORIGINS_BY_CATEGORY = "origins_by_category"
        const val KEY_ORIGINS_AT = "origins_at"
        const val SEP = "\n"

        val BODY_KINDS = listOf(
            PointKind.WEIGHT, PointKind.BODY_FAT, PointKind.LEAN_MASS, PointKind.BONE_MASS,
            PointKind.BODY_WATER, PointKind.BMR, PointKind.HEIGHT, PointKind.VO2MAX,
        )
        val WINDOW_KINDS = PointKind.entries.filterNot { it in BODY_KINDS }

        const val RECENT_ACTIVITY_DAYS = 3L
        const val BODY_LOOKBACK_DAYS = 365L
        const val ORIGINS_TTL_MS = 12 * 60 * 60 * 1000L

        /** SQLite caps bound parameters; keep IN lists well under it. */
        const val CHUNK = 500

        /** [HealthDao.idsOutsideTotals] binds its list five times. */
        const val ID_CHUNK = 150
    }
}
