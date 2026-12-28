package dev.watchtracker.ui.workout

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.watchtracker.data.strava.StravaClient
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.theme.WatchTrackerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Receives the Strava OAuth redirect, finishes sign-in, then closes. */
class StravaAuthActivity : ComponentActivity() {
    private var status by mutableStateOf(Status.WORKING)
    private var message by mutableStateOf("Connecting to Strava")

    private enum class Status { WORKING, DONE, FAILED }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val data = intent?.data
        val code = data?.getQueryParameter("code")
        val error = data?.getQueryParameter("error")
        val state = data?.getQueryParameter("state")
        val scope = data?.getQueryParameter("scope").orEmpty()

        setContent {
            WatchTrackerTheme {
                Column(
                    Modifier.fillMaxSize().background(Palette.background).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    Atom(
                        size = 96.dp,
                        color = AtomColor.PEACH,
                        expression = when (status) {
                            Status.WORKING -> AtomExpression.THINKING
                            Status.DONE -> AtomExpression.EXCITED
                            Status.FAILED -> AtomExpression.CONFUSED
                        },
                        motion = when (status) {
                            Status.WORKING -> AtomMotion.TYPING
                            Status.DONE -> AtomMotion.CELEBRATE
                            Status.FAILED -> AtomMotion.SHAKE
                        },
                    )
                    Text(message, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    if (status == Status.FAILED) PillButton("Close", { finish() })
                }
            }
        }

        lifecycleScope.launch {
            when {
                error != null || code == null -> fail("Strava sign-in was cancelled.")
                !scope.contains("activity:read") -> fail("Allow \"View data about your activities\" so your runs can be shown.")
                else -> runCatching { StravaClient(this@StravaAuthActivity).exchangeCode(code, state) }
                    .onSuccess {
                        status = Status.DONE
                        message = "Strava connected"
                        delay(1200)
                        finish()
                    }
                    .onFailure { fail(it.message ?: "Couldn't connect to Strava.") }
            }
        }
    }

    private fun fail(text: String) {
        status = Status.FAILED
        message = text
    }
}
