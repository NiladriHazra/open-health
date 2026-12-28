package dev.watchtracker.data.social

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.HealthRefresh
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SharePolicy
import dev.watchtracker.domain.social.SocialDay
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Publishes the user's own daily summary for friends after each sync. Only categories shared with
 * someone (or needed by a joined challenge) are sent; nothing at all while sharing is paused or
 * before the user has a friends profile. Throttled: an unchanged payload goes up at most every
 * few hours, a changed one at most every few minutes.
 */
object SocialSync {
    private val lock = Mutex()
    private class Summary(val days: List<DayMetrics>, val scope: String, val owner: String)
    @Volatile private var lastDays: Summary? = null

    @Synchronized
    internal fun clearReadings(context: Context) {
        if (lastDays == null) return
        lastDays = null
        SocialRepository.get(context).setMyDays(emptyList())
    }

    @Synchronized
    internal fun keepOnlyScope(context: Context, scope: String?) {
        if (scope == null || lastDays?.scope?.let { it != scope } == true) clearReadings(context)
    }

    internal suspend fun verifiedScope(context: Context, background: Boolean): String? {
        currentCoroutineContext().ensureActive()
        if (HealthConnectSource.sdkStatus(context) != HealthConnectClient.SDK_AVAILABLE) {
            clearReadings(context)
            return null
        }
        val source = HealthConnectSource(context)
        val granted = try {
            source.grantedPermissions()
        } catch (_: SecurityException) {
            clearReadings(context)
            return null
        }
        val scope = source.grantScope(granted)
        keepOnlyScope(context, scope)
        if ((background || HealthRefresh.foreground.get() == 0) && !source.backgroundGranted(granted)) return null
        return scope
    }

    /** Called by the app after every finished sync. Returns at once; work happens in the background. */
    fun onDays(context: Context, days: List<DayMetrics>, scope: String) {
        if (days.isEmpty()) return
        val repo = SocialRepository.get(context)
        val owner = repo.overview?.me?.person?.userId ?: return
        repo.scope.launch { runCatching { publish(context.applicationContext, days, scope, owner) } }
    }

    /** Sharing changed: send again now with the days the app last had. */
    suspend fun republish(context: Context) {
        val saved = lastDays ?: return
        runCatching { publish(context.applicationContext, saved.days, saved.scope, saved.owner, force = true) }
    }

    internal suspend fun publish(context: Context, days: List<DayMetrics>, scope: String, owner: String,
        background: Boolean = false, force: Boolean = false, zone: ZoneId = ZoneId.systemDefault()): Unit = lock.withLock {
        val repo = SocialRepository.get(context)
        val today = LocalDate.now(zone)
        val overview = repo.overview ?: return@withLock
        val me = overview.me ?: return@withLock
        if (me.person.userId != owner || verifiedScope(context, background) != scope) return@withLock
        val categories = SharePolicy.toPublish(overview)
        val wantsFood = ShareCategory.FOOD in categories
        val phase = if (ShareCategory.CYCLE in categories) cyclePhase(context, today, zone) else null
        val food = if (wantsFood) dev.watchtracker.data.food.FoodStore(context) else null
        val all = days.sortedBy { it.date }.map { d ->
            SharePolicy.summarize(
                d,
                foodKcal = food?.forDay(d.date, zone)?.takeIf { it.isNotEmpty() }?.let { dev.watchtracker.data.food.FoodTotals.of(it).kcal.roundToInt() },
                cyclePhase = phase.takeIf { d.date == today },
            )
        }.filterNot { it.empty }
        if (verifiedScope(context, background) != scope || repo.overview !== overview) return@withLock
        val summary = Summary(days, scope, owner)
        synchronized(SocialSync) {
            if (repo.overview !== overview) return@withLock
            lastDays = summary
            repo.setMyDays(all)
        }
        if (me.paused) return@withLock
        // Nobody to share with and nothing sent before: there's nothing to upload or clear.
        if (categories.isEmpty() && repo.lastPublish.first == 0L) return@withLock
        val window = SharePolicy.window(overview, today)
        val from = today.minusDays(window - 1L)
        val payload: List<SocialDay> = all.filter { !it.date.isBefore(from) && !it.date.isAfter(today) }.map { SharePolicy.filter(it, categories) }
        val streaks = if (ShareCategory.STREAKS in categories) SharePolicy.streaks(all, today) else null
        val fingerprint = (payload.toString() + streaks.toString()).hashCode()
        val (at, previous) = repo.lastPublish
        val age = System.currentTimeMillis() - at
        val due = force || (fingerprint != previous && age > MIN_GAP_MS) || age > MAX_AGE_MS
        if (!due || repo.overview !== overview || lastDays !== summary) return@withLock
        repo.api.publish(payload, streaks)
        if (repo.overview?.me?.person?.userId == owner) repo.lastPublish = System.currentTimeMillis() to fingerprint
    }

    private suspend fun cyclePhase(context: Context, today: LocalDate, zone: ZoneId): String? = runCatching {
        if (!dev.watchtracker.data.ProfileStore(context).profile().cycleEnabled) return null
        val imported = runCatching { dev.watchtracker.data.cycle.CycleSource(context).load(zone, months = 4) }.getOrDefault(dev.watchtracker.domain.cycle.CycleData())
        val data = imported.with(dev.watchtracker.data.cycle.CycleStore(context).load())
        dev.watchtracker.domain.cycle.CycleMath.outlook(data, today).phase?.name
    }.getOrNull()

    private const val MIN_GAP_MS = 5 * 60_000L
    private const val MAX_AGE_MS = 3 * 60 * 60_000L
}
