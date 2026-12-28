package dev.watchtracker.ui.social

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import dev.watchtracker.MainActivity
import dev.watchtracker.data.social.SocialNotifier
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.domain.social.Usernames

/**
 * Opens an invite link (openwatch://localhost/friend/<username>, from the invite page): keeps the
 * username for the Friends screen to offer, then opens the app on Friends. Shows nothing itself.
 */
class FriendLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val username = intent?.data?.lastPathSegment?.let(Usernames::normalize)?.takeIf { Usernames.problem(it) == null }
        if (username != null) SocialRepository.get(this).pendingUsername.value = username
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(dev.watchtracker.notify.AlertNotifier.EXTRA_OPEN, SocialNotifier.OPEN_FRIENDS),
        )
        finish()
    }
}
