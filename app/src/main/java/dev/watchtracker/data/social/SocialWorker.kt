package dev.watchtracker.data.social

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.watchtracker.MainActivity
import dev.watchtracker.R
import dev.watchtracker.domain.social.Nudge
import dev.watchtracker.domain.social.SharePolicy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Friends in the background, every 15 minutes while the user has a friends profile: posts a
 * notification for new nudges, cheers, friend requests and challenge invites (there is no push
 * channel yet, so this poll is how they arrive), then publishes the latest day summary from the
 * on-device cache so friends see fresh numbers without the app being opened.
 */
class SocialWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repo = SocialRepository.get(applicationContext)
        val owner = repo.overview?.me?.person?.userId ?: return Result.success()
        runCatching { checkInbox(repo) }
        val current = repo.overview ?: return Result.success()
        val me = current.me ?: return Result.success()
        if (me.paused || me.person.userId != owner) return Result.success()
        if (SharePolicy.toPublish(current).isEmpty() && repo.lastPublish.first == 0L) return Result.success()
        runCatching { publishFromCache(owner) }
        return Result.success()
    }

    private suspend fun checkInbox(repo: SocialRepository) {
        val since = repo.inboxSince ?: Instant.now().minusSeconds(3600).toString()
        val inbox = repo.api.inbox(since)
        val fresh = inbox.nudges.filter { !repo.notified(it.id) }
        fresh.take(4).forEach { SocialNotifier.nudge(applicationContext, it) }
        inbox.requests.filter { !repo.notified("req_" + it.person.userId + "_" + it.at) }.forEach {
            SocialNotifier.post(applicationContext, "req_" + it.person.userId, it.person.name, "Wants to be friends, @${it.person.username}")
        }
        inbox.invites.filter { !repo.notified("inv_" + it.first) }.forEach { (id, title, from) ->
            SocialNotifier.post(applicationContext, "inv_$id", "${from?.name ?: "A friend"} challenged you", title)
        }
        inbox.at?.let { repo.inboxSince = it }
        if (fresh.isNotEmpty() || inbox.requests.isNotEmpty() || inbox.invites.isNotEmpty()) repo.refresh()
    }

    private suspend fun publishFromCache(owner: String) {
        val scope = SocialSync.verifiedScope(applicationContext, background = true) ?: return
        val zone = ZoneId.systemDefault()
        val store = dev.watchtracker.data.SettingsStore(applicationContext)
        val source = store.dataSource
        val raw = dev.watchtracker.data.HealthSync(applicationContext).cached(
            DAYS, zone, source, expectedScope = scope, requireComplete = true) ?: return
        val settings = dev.watchtracker.domain.Personalise.scoringSettings(dev.watchtracker.data.ProfileStore(applicationContext).profile(), store.settings())
        val days = dev.watchtracker.domain.Scoring.buildDays(raw, settings, LocalDate.now(zone), DAYS)
        if (source != store.dataSource || zone != ZoneId.systemDefault()) return
        SocialSync.publish(applicationContext, days, scope, owner, background = true, zone = zone)
    }

    companion object {
        private const val WORK = "social_poll"
        /** The app's window (30 days plus 30 of baseline), so shared recovery matches what the app shows. */
        private const val DAYS = dev.watchtracker.MainViewModel.DAYS + dev.watchtracker.MainViewModel.BASELINE_DAYS

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SocialWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        }
    }
}

/** Friends notifications: one channel, tapping opens the Friends screen. */
object SocialNotifier {
    private const val CHANNEL = "friends"
    const val OPEN_FRIENDS = "FRIENDS"

    /** Sender as the title, their words as the body, with Reply (inline) and On it (or Thanks for a cheer). */
    fun nudge(context: Context, n: Nudge) {
        val quick = if (n.cheer) "thanks" else "onit"
        val replyInput = androidx.core.app.RemoteInput.Builder(NudgeActionReceiver.KEY_TEXT).setLabel("Reply to ${n.from.name}").build()
        val reply = NotificationCompat.Action.Builder(R.drawable.ic_widget_mark, "Reply", NudgeActionReceiver.intent(context, n, null, mutable = true))
            .addRemoteInput(replyInput).setAllowGeneratedReplies(true).build()
        val quickAction = NotificationCompat.Action.Builder(R.drawable.ic_widget_mark, if (n.cheer) "Thanks" else "On it", NudgeActionReceiver.intent(context, n, quick, mutable = false)).build()
        post(context, n.id, n.from.name, n.message, listOf(reply, quickAction))
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel("social", id.hashCode())

    fun post(context: Context, id: String, title: String, body: String, actions: List<NotificationCompat.Action> = emptyList()) {
        if (!dev.watchtracker.notify.AlertNotifier.canPost(context)) return
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(dev.watchtracker.notify.AlertNotifier.EXTRA_OPEN, OPEN_FRIENDS)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_widget_mark)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .apply { actions.forEach(::addAction) }
            .build()
        try {
            NotificationManagerCompat.from(context).notify("social", id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission withdrawn between the check and the post.
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Friends", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Nudges, cheers, friend requests and challenge invites"
        })
    }
}
