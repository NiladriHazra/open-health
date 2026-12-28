package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WorkoutCompanion(val title: String, val hint: String) {
    PHONE("Phone only", "Log sets and run timers here."),
    WEAR("Phone + Wear OS", "Choose a nearby watch after Start."),
}

/** A request to open the device picker, never a watch grant or a request to resume an old one. */
internal fun watchPickerStart(
    choice: WorkoutCompanion, previous: LiveSession?, started: LiveSession?, routineId: Long,
): Instant? = started?.takeIf {
    choice == WorkoutCompanion.WEAR && previous == null && it.routineId == routineId && it.reviewAtMs == null
}?.start

internal val WatchAccess.controlStatus: String get() = when {
    issue != null -> "Stopped · Check connection"
    node == null -> "Off · Phone only"
    ready -> "Allowed for this workout"
    else -> "Connecting…"
}

private val WorkoutCompanion.icon get() =
    if (this == WorkoutCompanion.PHONE) Icons.Outlined.PhoneAndroid else Icons.Filled.Watch

@Composable
internal fun WorkoutStartOptions(companion: WorkoutCompanion, device: () -> Unit, source: () -> Unit) {
    SoftCard(shape = RoundedCornerShape(18.dp), padding = 0.dp) {
        SourceAction(companion.icon, "Device", companion.title, device)
        HorizontalDivider(Modifier.padding(start = 46.dp), color = Palette.divider)
        SourceAction(Icons.Outlined.Sensors, "Live data source", "This phone", source)
    }
}

@Composable
private fun SourceAction(icon: ImageVector, label: String, status: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open)
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Icon(icon, null, Modifier.size(20.dp), tint = Palette.textSecondary)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Text(status, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall,
            color = Palette.textPrimary)
        Chevron()
    }
}

@Composable
internal fun WorkoutCompanionSheet(
    selected: WorkoutCompanion, close: () -> Unit, choose: (WorkoutCompanion) -> Unit,
) {
    SourceSheet("Workout device", close) {
        SoftCard(Modifier.selectableGroup(), padding = 0.dp) {
            WorkoutCompanion.entries.forEach { choice ->
                if (choice != WorkoutCompanion.PHONE) HorizontalDivider(Modifier.padding(start = 52.dp), color = Palette.divider)
                Row(Modifier.fillMaxWidth().selectable(selected == choice, role = Role.RadioButton) { choose(choice) }
                    .padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(choice.icon, null, Modifier.size(24.dp), tint = Palette.textPrimary)
                    Column(Modifier.weight(1f)) {
                        Text(choice.title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text(choice.hint, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                    RadioButton(selected == choice, onClick = null)
                }
            }
        }
        Text("Your phone records the workout. Watch controls require your approval each time.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun WorkoutSourceSheet(
    preview: Boolean, companion: WorkoutCompanion = WorkoutCompanion.PHONE, watch: WatchAccess? = null,
    close: () -> Unit, manage: () -> Unit,
) {
    SourceSheet("Live data source", close) {
        SoftCard(padding = 0.dp) {
            SourceInfo(Icons.Outlined.PhoneAndroid, "This phone", "Sets, weights and timers")
            HorizontalDivider(Modifier.padding(start = 50.dp), color = Palette.divider)
            SourceInfo(Icons.Outlined.FavoriteBorder, "Heart rate", "No live sensor feed in this workout")
            HorizontalDivider(Modifier.padding(start = 50.dp), color = Palette.divider)
            SourceAction(Icons.Filled.Watch, if (watch == null) "Device" else "Watch controls",
                watch?.controlStatus ?: companion.title, manage)
        }
        if (watch?.node != null) {
            Text("The watch can view targets, log sets and adjust rest. Locking the phone or leaving the workout stops access.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Text("Health Connect", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
            color = Palette.textPrimary)
        Text("Read access is for imported workout history. This session works without it.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        if (preview) Text("Preview · Permission checks are off", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium)
        else WorkoutReadAccess(watch?.node != null)
    }
}

@Composable
private fun SourceInfo(icon: ImageVector, title: String, detail: String) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(23.dp), tint = Palette.textPrimary)
        Column {
            Text(title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text(detail, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private data class ReadAccess(val workouts: Boolean, val heartRate: Boolean)

/** User initiated. Only check permission names, and forget the result on leaving the app. */
@Composable
private fun WorkoutReadAccess(watchEnabled: Boolean) {
    val context = LocalContext.current
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ReadAccess?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        checking = false
        result = null
        error = null
    }
    LaunchedEffect(checking) {
        if (!checking) return@LaunchedEffect
        result = try {
            withTimeoutOrNull(5000) {
                val granted = HealthConnectSource(context.applicationContext).grantedPermissions()
                ReadAccess(HealthPermission.getReadPermission(ExerciseSessionRecord::class) in granted,
                    HealthPermission.getReadPermission(HeartRateRecord::class) in granted)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { null }
        if (result == null) error = "Couldn’t check Health Connect access."
        checking = false
    }
    result?.let { access ->
        SoftCard(padding = 14.dp) {
            listOf("Workouts" to access.workouts, "Heart rate" to access.heartRate).forEach { (label, allowed) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                    Text(label, Modifier.weight(1f), color = Palette.textPrimary)
                    Text(if (allowed) "Allowed" else "Off", color = Palette.textSecondary)
                }
            }
        }
    }
    error?.let { Text(it, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium) }
    if (result == null && error == null) {
        GlassButton({ checking = true }, Modifier.ownRow().heightIn(min = 42.dp), enabled = !checking) {
            StatusText(if (checking) "Checking…" else "Check read access", color = Palette.textPrimary)
        }
    } else {
        if (watchEnabled) Text("Opening settings stops watch controls.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium)
        GlassButton({
            if (runCatching { context.startActivity(HealthConnectSource.settingsIntent()) }.isFailure) {
                error = "Health Connect settings are unavailable."
            }
        }, Modifier.ownRow().heightIn(min = 42.dp)) {
            Text("Open Health Connect", color = Palette.textPrimary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourceSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ScreenHeader(title, close)
            content()
        }
    }
}
