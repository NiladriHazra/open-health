package dev.watchtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.ThemeMode
import dev.watchtracker.domain.DayPhase
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.theme.WatchTrackerTheme
import java.time.LocalTime

/** Health Connect permission rationale, also accessible from Settings. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = SettingsStore(this).themeMode
        setContent {
            val dark = when (mode) {
                ThemeMode.AUTO -> DayPhase.at(LocalTime.now()).dark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            Palette.isDark = dark
            androidx.compose.runtime.LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            WatchTrackerTheme {
                Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()
                    .verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("How Open Health uses your data", Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium, color = Palette.textPrimary)
                    DataUseText()
                }
            }
        }
    }
}

/** Shared by onboarding, Settings and the Health Connect permission rationale. */
internal enum class DataUseTopic(val title: String, val summary: String, val detail: String) {
    HEALTH("Health Connect", "You control read and write access.",
        "Your phone calculates scores and saves readings. You can allow background reads. Separate write access lets you copy meal times, types and nutrients to Health Connect. Other apps with nutrition access can read copies until you remove them."),
    GOOGLE("Google account", "Sign-in is separate from health access.",
        "Google verifies your identity. Calendar access is optional and requires separate permission."),
    ATOM("Atom and AI", "AI requests may include health data.",
        "The AI service can receive messages, relevant readings and attachments you select. Scheduled check-ins can also use your data."),
    SYNC("Sync health summaries", "Cloud sync is optional.",
        "Sync uploads your profile and daily summaries, even if Atom is off. Turn off Sync health summaries in Atom Intelligence to stop uploads."),
    FRIENDS("Friends", "Choose what each friend sees.",
        "Open Health uploads shared categories for your friends. You can pause sharing in Friends under Sharing and privacy."),
    WEATHER("Local weather", "Choose a city or a nearby area.",
        "Android looks up city names. Open Health sends a rounded area to MET Norway. Atom uses forecasts on this phone. Turn off weather on Home to clear your selection."),
    SUPPORT("Support", "Only reports you submit are sent.",
        "Open Health stores your reviewed report and optional photo with your account for 30 days."),
    SERVICES("Other services", "Food search and connected apps.",
        "Product searches and barcodes go to Open Food Facts. If you link an online health provider, Open Health can request readings through Composio."),
}

@Composable
internal fun DataUseText() {
    DataUseTopic.entries.forEach { topic ->
        Text(topic.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text("${topic.summary} ${topic.detail}", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
}
