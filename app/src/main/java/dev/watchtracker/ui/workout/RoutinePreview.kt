package dev.watchtracker.ui.workout

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import dev.watchtracker.ui.components.PairAction
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.fadingEdges
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun RoutinePreview(
    routine: Routine, close: () -> Unit, edit: () -> Unit, vm: WorkoutViewModel? = null,
    initialSettings: Boolean = false, initialDevice: Boolean = false, initialSource: Boolean = false,
    initialCompanion: WorkoutCompanion = WorkoutCompanion.PHONE, start: (WorkoutCompanion) -> Unit,
) {
    BackHandler(onBack = close)
    var settings by rememberSaveable(routine.id) { mutableStateOf(initialSettings) }
    val preview = LocalManualActivityPreview.current
    val ongoing = vm?.live?.collectAsState()?.value != null
    var companion by remember(routine.id, ongoing) { mutableStateOf(initialCompanion) }
    var devices by remember(routine.id, ongoing) { mutableStateOf(initialDevice) }
    var source by remember(routine.id, ongoing) { mutableStateOf(initialSource) }
    if (vm != null && !ongoing) {
        if (devices) WorkoutCompanionSheet(companion, { devices = false }) {
            companion = it
            devices = false
        }
        if (source) WorkoutSourceSheet(preview, companion, close = { source = false }) {
            source = false
            devices = true
        }
    }
    if (settings && vm != null) {
        val controls by vm.controls.collectAsState()
        WorkoutSettings(controls, LivePanel.SETTINGS, vm::changeControls) { settings = false }
    }
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val count = routine.exercises.size
        val sets = routine.exercises.sumOf { it.sets }
        val duration = RoutineMath.estimateMinutes(routine.exercises)
        val exercises = if (count == 1) "1 exercise" else "$count exercises"
        val setsLabel = if (sets == 1) "1 set" else "$sets sets"
        ScreenHeader(routine.name, close, "$exercises · $setsLabel · ~$duration min",
            action = if (vm == null) null else ({
                PairAction("Workout settings", { settings = true }) { Icon(Icons.Outlined.Settings, null, Modifier.size(22.dp), tint = Palette.textPrimary) }
            }))
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).fadingEdges(scroll).verticalScroll(scroll).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            routine.exercises.forEach { item ->
                val exercise = ExerciseLibrary.find(item.exerciseId)
                val perSetRest = item.restSec > 0 && item.targets.any { it.restSec != null }
                val timed = exercise?.measure == Measure.SECONDS
                val weighted = exercise?.measure == Measure.WEIGHT_REPS || item.targets.any { it.weightKg > 0 } || item.weightKg > 0
                SoftCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExerciseThumb(exercise, 40.dp)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(exercise?.name ?: item.exerciseId, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            val rest = when {
                                perSetRest -> "Rest by set"
                                item.restSec > 0 -> "${restDuration(item.restSec)} rest"
                                else -> "Rest off"
                            }
                            Text("${exercise?.equipmentLabel.orEmpty()} · $rest", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val labels = listOfNotNull("Set", if (weighted) "kg" else null, if (timed) "Time" else "Reps", "Rest")
                        labels.forEachIndexed { index, title ->
                            Text(title, Modifier.weight(if (index == 0) .6f else 1f),
                                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                        }
                    }
                    var working = 0
                    repeat(item.sets) { n ->
                        val target = item.target(n)
                        if (target.type.working) working++
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val number = target.type.mark.ifEmpty { working.toString() }
                            val cells = listOfNotNull(number, if (!weighted) null else if (target.weightKg > 0) kg(target.weightKg) else "—",
                                if (timed) setDuration(target.reps) else target.reps.toString(),
                                if (item.restAfter(n) > 0) restDuration(item.restAfter(n)) else "Off")
                            cells.forEachIndexed { index, value ->
                                Text(value, Modifier.weight(if (index == 0) .6f else 1f)
                                    .background(Palette.ink.copy(alpha = .05f), RoundedCornerShape(12.dp))
                                    .padding(vertical = 8.dp), textAlign = TextAlign.Center,
                                    style = headingStyle(16.sp).copy(fontFeatureSettings = "tnum"), color = Palette.textPrimary)
                            }
                        }
                    }
                }
            }
        }
        if (vm != null && !ongoing) WorkoutStartOptions(companion, { devices = true }, { source = true })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Edit", edit, Modifier.weight(1f), primary = false)
            PillButton(if (ongoing) "Resume" else "Start", { start(companion) }, Modifier.weight(1f), icon = Icons.Filled.PlayArrow)
        }
    }
}
