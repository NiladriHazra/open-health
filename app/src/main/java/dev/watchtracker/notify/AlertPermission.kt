package dev.watchtracker.notify

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette

/** The OS prompt is opened only by the explicit enable action. Honor prior wind-down decisions. */
@Composable
fun AlertPermissionPrompt() {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("alerts", android.content.Context.MODE_PRIVATE) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var show by remember { mutableStateOf(!AlertNotifier.canPost(context) && !prefs.getBoolean("asked", false)) }
    fun finish() {
        prefs.edit { putBoolean("asked", true) }
        show = false
    }
    if (show) AlertIntroduction(enable = {
        if (show) {
            finish()
            if (!AlertNotifier.canPost(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }, close = ::finish)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlertIntroduction(enable: () -> Unit, close: () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.NotificationsNone, null, Modifier.size(64.dp)
                .background(Palette.surface, RoundedCornerShape(20.dp)).padding(14.dp), tint = Palette.accent)
            Text("Want a reminder?", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
            Text("Get updates on your goals and bedtime. Choose which alerts you receive in Settings.",
                Modifier.padding(horizontal = 10.dp), color = Palette.textSecondary,
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)
                .background(Palette.surface, RoundedCornerShape(20.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Bedtime, null, tint = Palette.accent)
                Column(Modifier.weight(1f)) {
                    Text("Time to wind down", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text("Example · 9:30 PM", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
            BigButton("Enable notifications", enable)
            TextButton(close) { Text("Not now", color = Palette.textSecondary) }
        }
    }
}
