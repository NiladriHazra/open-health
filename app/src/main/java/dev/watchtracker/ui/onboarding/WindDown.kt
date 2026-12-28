package dev.watchtracker.ui.onboarding

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.domain.HealthAlerts
import dev.watchtracker.notify.AlertNotifier
import dev.watchtracker.ui.components.Backdrop
import dev.watchtracker.ui.components.BackdropArt
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dusk = Color(0xFF232C52)
private val pearl = Color(0xFFD8E0FF)
private val lavender = Color(0xFFB6C7FF)

private fun Context.canSendWindDown(): Boolean {
    if (!AlertNotifier.canPost(this)) return false
    return Build.VERSION.SDK_INT < 26 || getSystemService(NotificationManager::class.java)
        ?.getNotificationChannel("alerts_daily")?.importance != NotificationManager.IMPORTANCE_NONE
}

/** Opt into the existing sleep alert. The preview never reads saved health settings or asks Android for permission. */
@Composable
internal fun WindDown(preview: Boolean, onBack: () -> Unit, onNext: () -> Unit, active: Boolean) {
    val context = LocalContext.current
    val saved = remember(preview, context) { if (preview) null else SettingsStore(context).settings() }
    var bed by rememberSaveable(preview) { mutableStateOf(saved?.bedtime ?: LocalTime.of(22, 30)) }
    var wake by rememberSaveable(preview) { mutableStateOf(saved?.wakeTime ?: LocalTime.of(7, 0)) }
    var waiting by rememberSaveable { mutableStateOf(false) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    var learn by rememberSaveable { mutableStateOf(false) }
    val is24h = DateFormat.is24HourFormat(context)
    val clock = remember(is24h) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", Locale.getDefault()) }
    val duration = (wake.toSecondOfDay() - bed.toSecondOfDay() + 86400) % 86400
    fun rememberDecision() {
        // Prevent the generic home prompt from immediately asking again after Skip or denial.
        if (!preview) context.getSharedPreferences("alerts", Context.MODE_PRIVATE).edit { putBoolean("asked", true) }
    }
    fun finishIfAllowed() {
        waiting = false
        if (!preview) {
            if (!context.canSendWindDown()) {
                blocked = true
                return
            }
            val store = SettingsStore(context)
            store.save(store.settings().copy(bedtime = bed, wakeTime = wake))
            AlertNotifier.setEnabled(context, HealthAlerts.Category.SLEEP, true)
        }
        onNext()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) finishIfAllowed() else {
            waiting = false
            blocked = true
        }
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finishIfAllowed()
    }
    fun enable() {
        if (!active || waiting || duration == 0) return
        rememberDecision()
        if (preview || context.canSendWindDown()) {
            finishIfAllowed()
            return
        }
        waiting = true
        try {
            if (!blocked && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                settings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        } catch (_: android.content.ActivityNotFoundException) {
            waiting = false
            blocked = true
        }
    }
    BackHandler(enabled = active) { if (!waiting) onBack() }
    DarkGlass(dusk) {
    Box(Modifier.fillMaxSize().background(dusk), contentAlignment = Alignment.TopCenter) {
        Backdrop(BackdropArt.SLEEP, dark = true, height = 395.dp, fadeTo = dusk)
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                GlassIconButton(onClick = onBack, enabled = active && !waiting) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                }
                GlassTextButton(enabled = active && !waiting, onClick = { rememberDecision(); onNext() }) {
                    Text("Skip")
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
                NightSchedule(bed, duration)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color(0xDD141C39)).padding(16.dp)
                    .semantics(mergeDescendants = true) {}) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Notifications, null, tint = lavender, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reminder preview", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = pearl)
                        Text(clock.format(bed.minusMinutes(30)), style = MaterialTheme.typography.labelLarge, color = pearl)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Time to wind down", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("Bedtime is ${clock.format(bed)}. Dim the lights and put your phone away soon.",
                        style = MaterialTheme.typography.bodyMedium, color = pearl)
                }
                Text("Bedtime reminders", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, color = Color.White)
                Text("Choose your usual schedule. Open Health checks for a reminder 15–45 minutes before bed when your health data syncs.",
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = pearl)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScheduleTime("Bedtime", bed, clock, is24h, !waiting) { bed = it }
                    ScheduleTime("Wake up", wake, clock, is24h, !waiting) { wake = it }
                }
                if (duration == 0 || blocked) {
                    Text(if (duration == 0) "Choose different times for bedtime and wake-up."
                        else "Notifications are off. Allow notifications and Daily check-ins in Android settings, or skip for now.",
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = .08f))
                    .clickable(role = Role.Button, onClickLabel = if (learn) "Hide example" else "Show example") { learn = !learn }
                    .padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("What affects your wind-down?", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.titleSmall)
                        Text(if (learn) "−" else "+", color = lavender, style = MaterialTheme.typography.titleLarge)
                    }
                    AnimatedVisibility(learn) {
                        Text("Example · 11 minutes to fall asleep\nCompare your sleep timeline with evening habits in your journal, like caffeine or reading before bed.",
                            Modifier.padding(top = 8.dp), color = pearl, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text("You can change each notification type in Alerts.", style = MaterialTheme.typography.bodySmall,
                    color = pearl, textAlign = TextAlign.Center)
            }
            Button(onClick = ::enable, enabled = active && !waiting && duration != 0, busy = waiting,
                modifier = Modifier.ownRow().heightIn(min = 42.dp), tint = Color.White, ink = dusk) {
                StatusText(if (waiting) "Checking permission…" else if (blocked) "Open notification settings" else "Enable bedtime reminders",
                    style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center))
            }
        }
    }
    }
}

@Composable
private fun RowScope.ScheduleTime(
    label: String, time: LocalTime, clock: DateTimeFormatter, is24h: Boolean, enabled: Boolean, change: (LocalTime) -> Unit,
) {
    val pickTime = dev.watchtracker.ui.components.timePickerAction(time, is24h, change)
    Column(Modifier.weight(1f).clip(RoundedCornerShape(17.dp)).background(Color.White.copy(alpha = .13f))
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Change ${label.lowercase()}", onClick = pickTime).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = pearl, style = MaterialTheme.typography.labelMedium)
        Text(clock.format(time), color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun NightSchedule(bed: LocalTime, duration: Int) {
    val sweep by animateFloatAsState(360f * duration / 86400f, tween(320), label = "Sleep window")
    Box(Modifier.size(154.dp).background(Color(0x99151B38), CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(126.dp)) {
            val line = Stroke(13.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color.White.copy(alpha = .14f), style = line)
            drawArc(Brush.sweepGradient(listOf(lavender, Color(0xFFD3B5FF), lavender)),
                startAngle = 360f * bed.toSecondOfDay() / 86400f - 90f, sweepAngle = sweep, useCenter = false, style = line)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.Bedtime, null, tint = lavender, modifier = Modifier.size(19.dp))
            Text("${duration / 3600}h ${duration / 60 % 60}m", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Outlined.WbSunny, null, tint = Color(0xFFFED880), modifier = Modifier.size(17.dp))
        }
    }
}
