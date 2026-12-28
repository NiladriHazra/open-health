package dev.watchtracker.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text

class MainActivity : ComponentActivity() {
    private val askForeground = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (WearState.canTrack(this)) turnOn() else WearState.setStatus("Needs permission", "Allow sensors to track heart rate")
    }

    private val askBackground = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearState.load(this)
        setContent {
            val ui by WearState.ui.collectAsState()
            val fix = SensorService.lastFailure?.takeIf { it.hasResolution() }
            OpenWatchScreen(
                ui = ui,
                onTracking = { on -> if (on) start() else stop() },
                onAllDay = { on ->
                    WearState.setAllDay(this, on)
                    if (WearState.isEnabled(this)) SensorService.start(this)
                },
                onFix = fix?.let { e -> { e.resolve(this) } },
                onMeasure = { kind -> MeasureActivity.open(this, kind) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // Brings the service back if the system stopped it while tracking was on.
        if (WearState.isEnabled(this) && WearState.canTrack(this)) SensorService.start(this)
        else if (WearState.isEnabled(this)) WearState.setStatus("Needs permission", "Turn tracking off and on to allow sensors")
    }

    private fun start() {
        if (WearState.canTrack(this)) turnOn() else askForeground.launch(WearState.foregroundPermissions().toTypedArray())
    }

    private fun turnOn() {
        WearState.setEnabled(this, true)
        SensorService.start(this)
        WearState.backgroundPermission?.takeUnless { WearState.granted(this, it) }?.let { askBackground.launch(it) }
    }

    private fun stop() {
        WearState.setEnabled(this, false)
        SensorService.stop(this)
    }
}

@Composable
private fun OpenWatchScreen(
    ui: WearUi,
    onTracking: (Boolean) -> Unit,
    onAllDay: (Boolean) -> Unit,
    onFix: (() -> Unit)?,
    onMeasure: (MeasureKind) -> Unit,
) {
    // Only what this watch's Health Platform says it supports.
    val measures = MeasureKind.entries.filter { it.type.name in ui.supported }
    MaterialTheme {
        var browsing by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
        var workout by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        AppScaffold {
            if (workout) {
                PhoneWorkout { workout = false }
                return@AppScaffold
            }
            if (browsing) {
                TemplateBrowser { browsing = false }
                return@AppScaffold
            }
            val listState = rememberScalingLazyListState()
            ScreenScaffold(scrollState = listState) { padding ->
                ScalingLazyColumn(
                    state = listState,
                    contentPadding = padding,
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    item { WatchHeading(ui.status, ui.enabled) }
                    ui.hint?.takeIf { ui.enabled }?.let { hint ->
                        item {
                            Text(
                                hint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    // Real readings only; before the first one, a plain line instead of dashes.
                    if (ui.lastHr != null || ui.lastHrv != null) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                ui.lastHr?.let { Reading("HR", it, "bpm") }
                                ui.lastHrv?.let { Reading("HRV", it, "ms") }
                            }
                        }
                    } else if (ui.enabled) {
                        item {
                            Text(
                                "Waiting for readings",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    item { WatchTile(WristMark.SETS, "Phone workout", "Sets and rest") { workout = true } }
                    item { WatchTile(WristMark.STACK, "Templates", "Saved on watch") { browsing = true } }
                    if (measures.isNotEmpty()) {
                        item { ListHeader { Text("Measure") } }
                        measures.forEach { kind ->
                            item {
                                FilledTonalButton(
                                    onClick = { onMeasure(kind) },
                                    label = { Text(kind.title) },
                                    secondaryLabel = { Text(measureNote(kind)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        item { ListHeader { Text("Tracking") } }
                    }
                    item {
                        SwitchButton(
                            checked = ui.enabled,
                            onCheckedChange = onTracking,
                            label = { Text("Tracking") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        SwitchButton(
                            checked = ui.allDay,
                            onCheckedChange = onAllDay,
                            label = { Text("All day") },
                            secondaryLabel = { Text(if (ui.allDay) "Uses more battery" else "9 PM to 11 AM only") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (ui.pending > 0 || ui.lastSync > 0) {
                        item {
                            Text(
                                if (ui.pending > 0) "${ui.pending} waiting for the phone" else "Synced ${ago(ui.lastSync)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    onFix?.let { fix ->
                        item { Button(onClick = fix, label = { Text("Fix") }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Reading(label: String, value: Int, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge)
        Text("$label $unit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun measureNote(kind: MeasureKind) = when (kind) {
    MeasureKind.ECG -> "30 s, finger on top button"
    MeasureKind.BODY -> "15 s, fingers on both buttons"
    MeasureKind.SPO2 -> "30 s spot check"
}

/** "just now", "12 min ago", "3 h ago", "2 days ago". */
private fun ago(time: Long): String {
    val min = (System.currentTimeMillis() - time) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 48 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} days ago"
    }
}
