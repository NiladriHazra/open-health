package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.glass.GlassSurface
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A normal background sync has no reload message. A failed or partial sync retains the previous time. */
internal fun completedReload(previous: Instant?, state: UiState): Instant? =
    state.lastUpdated?.takeIf { checked ->
        previous != null && checked != previous && !state.refreshing &&
            !state.syncFailed && !state.reloadMessage.isNullOrBlank()
    }

@Composable
internal fun ReloadBanner(checked: Instant, dismiss: () -> Unit) {
    LaunchedEffect(checked) {
        delay(4_000)
        dismiss()
    }
    val time = checked.atZone(ZoneId.systemDefault())
    val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(time)
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).format(time)
    ConfirmationBanner("Synced at $clock on $date", dismiss)
}

@Composable
internal fun FoodLoggedBanner(dismiss: () -> Unit) {
    LaunchedEffect(Unit) { delay(4_000); dismiss() }
    ConfirmationBanner("Food logged", dismiss)
}

@Composable
private fun ConfirmationBanner(message: String, dismiss: () -> Unit) {
    val ink = if (Palette.isDark) Color(0xff89e8bf) else Color(0xff07603f)
    GlassSurface(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
        .semantics { liveRegion = LiveRegionMode.Polite }, shape = CircleShape, onClick = dismiss) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = ink)
            Text(message, style = MaterialTheme.typography.titleSmall, color = ink)
        }
    }
}
