package dev.watchtracker.notify

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.InsertChart
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.watchtracker.domain.HealthAlerts.Category
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant

private fun Category.icon(): ImageVector = when (this) {
    Category.HEART -> Icons.Outlined.MonitorHeart
    Category.BODY -> Icons.Outlined.FavoriteBorder
    Category.MORNING -> Icons.Outlined.WbSunny
    Category.ACTIVITY -> Icons.Outlined.DirectionsRun
    Category.STRESS -> Icons.Outlined.SelfImprovement
    Category.SLEEP -> Icons.Outlined.Bedtime
    Category.SYNC -> Icons.Outlined.Sync
    Category.REPORT -> Icons.Outlined.InsertChart
}

private fun Category.tint(): Color = when (this) {
    Category.HEART -> Palette.critical
    Category.BODY, Category.STRESS -> Palette.warning
    Category.MORNING -> Palette.good
    Category.SLEEP -> Color(0xFF8E7CF0)
    else -> Palette.strain
}

/** What Atom watches for: recent alerts, and a switch for each kind. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var canPost by remember { mutableStateOf(AlertNotifier.canPost(context)) }
    LifecycleResumeEffect(Unit) { canPost = AlertNotifier.canPost(context); onPauseOrDispose { } }
    val on = remember { mutableStateMapOf<Category, Boolean>().apply { Category.entries.forEach { put(it, AlertNotifier.enabled(context, it)) } } }
    remember { AlertNotifier.loadHistory(context) }
    val history by AlertNotifier.history.collectAsState()

    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
            Text("Alerts", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary)
            Text("Atom checks your watch data every 15 minutes", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            if (!canPost) {
                Spacer(Modifier.height(14.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.textPrimary)
                        .clickable(role = Role.Button) {
                            val intent = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
                            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Notifications are off for Open Health", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.background)
                    Text("Turn on", style = MaterialTheme.typography.labelLarge, color = Palette.background, fontWeight = FontWeight.SemiBold)
                }
            }
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("Recent", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    history.take(6).forEach { a ->
                        val shape = RoundedCornerShape(16.dp)
                        Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface).hairline(shape).padding(12.dp), verticalAlignment = Alignment.Top) {
                            CategoryTile(a.category)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(a.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(ago(a.at), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                                }
                                Text(a.body, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("What to tell you about", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            val shape = RoundedCornerShape(20.dp)
            Column(Modifier.fillMaxWidth().clip(shape).background(Palette.surface).hairline(shape).padding(vertical = 4.dp)) {
                Category.entries.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryTile(c)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Text(c.detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(10.dp))
                        SquishSwitch(on[c] == true, { v -> on[c] = v; AlertNotifier.setEnabled(context, c, v) })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Not a medical device. If you feel unwell, see a doctor.", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
        }
    }
}

@Composable
private fun CategoryTile(c: Category) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.tint().copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(c.icon(), null, Modifier.size(18.dp), tint = c.tint())
    }
}

private fun ago(at: Instant): String {
    val m = Duration.between(at, Instant.now()).toMinutes()
    return when {
        m < 1 -> "now"
        m < 60 -> "${m}m"
        m < 24 * 60 -> "${m / 60}h"
        else -> "${m / (24 * 60)}d"
    }
}
