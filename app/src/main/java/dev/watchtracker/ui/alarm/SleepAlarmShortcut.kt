package dev.watchtracker.ui.alarm

import dev.watchtracker.ui.components.cardSurface
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as AndroidIcon
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.watchtracker.MainActivity
import dev.watchtracker.R
import dev.watchtracker.data.alarm.AlarmSettings
import dev.watchtracker.notify.AlertNotifier
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalTime

internal const val OPEN_SLEEP_ALARM = "SLEEP_ALARM"
private const val SHORTCUT_ID = "sleep_alarm_settings"
internal val LocalAlarmPreview = staticCompositionLocalOf<MutableState<AlarmSettings>?> { null }

/** Only the destination belongs on the launcher. The editor handles saving the alarm. */
private fun pin(context: Context, manager: ShortcutManager): Boolean = runCatching {
    val intent = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_VIEW)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(AlertNotifier.EXTRA_OPEN, OPEN_SLEEP_ALARM)
    val shortcut = ShortcutInfo.Builder(context, SHORTCUT_ID)
        .setShortLabel("Sleep alarm")
        .setLongLabel("Set a sleep alarm")
        .setIcon(AndroidIcon.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(intent)
        .build()
    manager.requestPinShortcut(shortcut, null)
}.getOrDefault(false)

// Some devices expose only the list of allowed interruptions or the broader sound settings.
private fun openQuietSettings(context: Context) {
    for (action in listOf("android.settings.ZEN_MODE_SETTINGS", Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS,
            Settings.ACTION_SOUND_SETTINGS)) {
        try {
            context.startActivity(Intent(action))
            return
        } catch (_: ActivityNotFoundException) {
            continue
        } catch (_: SecurityException) {
            continue
        }
    }
    Toast.makeText(context, "Search for Do Not Disturb in Android settings.", Toast.LENGTH_LONG).show()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SleepShortcutsSheet(bedtime: LocalTime?, needHours: Double, preview: Boolean, close: () -> Unit) {
    var editor by rememberSaveable { mutableStateOf(false) }
    val sample = LocalAlarmPreview.current ?: if (preview) remember { mutableStateOf(AlarmSettings()) } else null
    CompositionLocalProvider(LocalAlarmPreview provides sample) {
        OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
            contentColor = Palette.textPrimary, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding()) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                    GlassIconButton(close, Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", Modifier.size(28.dp))
                    }
                    Text("Shortcuts", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                }
                HorizontalDivider(color = Palette.divider)
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Sleep", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                    val shape = RoundedCornerShape(16.dp)
                    Column(Modifier.fillMaxWidth().cardSurface(shape)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Sleep alarm", style = MaterialTheme.typography.titleMedium)
                            Text("Edit your alarm from the Home screen.",
                                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.divider)
                        SleepAlarmShortcut()
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.divider)
                        ShortcutRow(Icons.Outlined.Alarm, "Open sleep alarm") { editor = true }
                    }
                    Column(Modifier.fillMaxWidth().cardSurface(shape)) {
                        QuietSettings()
                    }
                }
            }
            if (editor) SleepAlarmSheet(bedtime, needHours) { editor = false }
        }
    }
}

@Composable
internal fun SleepAlarmShortcut() {
    val preview = LocalAlarmPreview.current != null
    val context = LocalContext.current
    val manager = remember(preview, context) {
        if (preview) null else context.getSystemService(ShortcutManager::class.java)
    }
    var pinned by remember(manager) { mutableStateOf(false) }
    var supported by remember(manager) { mutableStateOf(preview || manager != null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (manager != null) {
            supported = runCatching { manager.isRequestPinShortcutSupported }.getOrDefault(false)
            pinned = runCatching { manager.pinnedShortcuts.any { it.id == SHORTCUT_ID } }.getOrDefault(false)
        }
    }
    val title = when {
        pinned -> "Added to Home screen"
        !supported -> "This launcher doesn’t support shortcuts"
        else -> "Add to Home screen"
    }
    ShortcutRow(if (pinned) Icons.Outlined.CheckCircle else Icons.AutoMirrored.Outlined.AddToHomeScreen,
        title, enabled = !pinned && supported && !preview) {
        if (manager != null && !pin(context, manager)) {
            Toast.makeText(context, "This launcher couldn’t add the shortcut.", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
internal fun QuietSettings() {
    val context = LocalContext.current
    ShortcutRow(Icons.Outlined.Bedtime, "Do Not Disturb", enabled = LocalAlarmPreview.current == null,
        detail = "Choose quiet hours and allow alarms.") {
        openQuietSettings(context)
    }
}

@Composable
private fun ShortcutRow(icon: ImageVector, title: String, enabled: Boolean = true,
    detail: String? = null, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(enabled = enabled, role = Role.Button, onClick = click)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = .76f))
        }
        if (enabled || LocalAlarmPreview.current != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            Modifier.size(22.dp), tint = LocalContentColor.current.copy(alpha = .65f))
    }
}
