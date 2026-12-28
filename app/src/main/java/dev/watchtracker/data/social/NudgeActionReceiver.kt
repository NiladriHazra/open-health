package dev.watchtracker.data.social

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.RemoteInput
import dev.watchtracker.domain.social.Nudge
import kotlinx.coroutines.launch

/**
 * Answers a nudge straight from its notification: "On it" / "Thanks" send that reply, "Reply"
 * sends what was typed. The nudge is marked read and the notification goes away.
 */
class NudgeActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val to = intent.getStringExtra(EXTRA_TO) ?: return
        val nudgeId = intent.getStringExtra(EXTRA_ID) ?: return
        val preset = intent.getStringExtra(EXTRA_PRESET)
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_TEXT)?.toString()?.trim()?.take(120)
        if (preset == null && text.isNullOrBlank()) return
        val pending = goAsync()
        val repo = SocialRepository.get(context)
        repo.scope.launch {
            try {
                runCatching { repo.api.nudge(to, preset, text) }
                runCatching { repo.api.markRead(listOf(nudgeId)) }
            } finally {
                SocialNotifier.cancel(context, nudgeId)
                pending.finish()
            }
        }
    }

    companion object {
        const val KEY_TEXT = "reply_text"
        private const val EXTRA_TO = "to"
        private const val EXTRA_ID = "nudge"
        private const val EXTRA_PRESET = "preset"

        /** [mutable] for the inline reply, which Android fills in with the typed text. */
        fun intent(context: Context, n: Nudge, preset: String?, mutable: Boolean): PendingIntent {
            val i = Intent(context, NudgeActionReceiver::class.java)
                .putExtra(EXTRA_TO, n.from.userId)
                .putExtra(EXTRA_ID, n.id)
                .apply { preset?.let { putExtra(EXTRA_PRESET, it) } }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (mutable) 0 else PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, (n.id + (preset ?: "reply")).hashCode(), i, flags)
        }
    }
}
