package dev.watchtracker.ui.connectors

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import dev.watchtracker.MainActivity

/**
 * Lands the browser back in the app after connecting a service through Composio. Composio has
 * already stored the connection; the Connectors screen re-checks its status when it resumes.
 */
class ConnectorReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
