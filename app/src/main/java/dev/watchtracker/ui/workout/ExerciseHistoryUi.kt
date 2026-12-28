package dev.watchtracker.ui.workout

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.theme.Palette
import java.time.ZoneId

@Composable
internal fun ExerciseAbout(ex: Exercise, startGuide: Boolean = false) {
    var tab by rememberSaveable(ex.id) { mutableIntStateOf(if (startGuide) 1 else 0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ExerciseThumb(ex, 160.dp, Modifier.align(Alignment.CenterHorizontally))
        Segmented(listOf("About", "Guide"), tab, { tab = it })
        if (tab == 0) {
            val facts = listOf("Equipment" to ex.equipmentLabel, "Primary muscle" to ex.primary.label,
                "Secondary muscles" to ex.secondary.joinToString { it.label })
            facts.filter { it.second.isNotBlank() }.forEach { (name, value) ->
                Column {
                    Text(name, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                    Text(value, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                }
            }
            if (ex.measure == Measure.WEIGHT_REPS && ex.equipment in listOf(Equipment.MACHINE, Equipment.CABLE)) {
                StackLoggingHelp(ex.equipment)
            }
        } else {
            Text("How to log ${ex.name}", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            val instructions = listOf(
                "Add ${ex.name} to your workout.",
                when (ex.measure) {
                    Measure.REPS -> "Enter the number of repetitions for this set."
                    Measure.SECONDS -> "Enter the duration in seconds."
                    Measure.WEIGHT_REPS -> "Enter the load in kg and your reps."
                },
                "Tap the set number to change its type.",
                "Check off each completed set.",
                "Finish to save your workout.",
            )
            instructions.forEachIndexed { i, line ->
                Row {
                    Text("${i+1}", Modifier.width(26.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                    Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
            }
        }
    }
}

@Composable
internal fun PreviousSets(ex: Exercise, previous: StrengthSession?, close: () -> Unit) {
    val rows = previous?.sets.orEmpty().filter { it.done && it.exerciseId == ex.id }
    FitnessSheet(if (rows.isEmpty()) "No previous workout" else "Previous workout", close) {
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExerciseThumb(ex, 58.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(ex.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text(previous?.start?.atZone(ZoneId.systemDefault())?.format(fitDate) ?: "Your first saved set will appear here.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }
            if (rows.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("Set", Modifier.weight(1.3f), color = Palette.textSecondary)
                    if (ex.measure == Measure.WEIGHT_REPS) Text("Weight", Modifier.weight(1f), color = Palette.textSecondary)
                    Text(if (ex.measure == Measure.SECONDS) "Time" else "Reps", Modifier.weight(.85f), color = Palette.textSecondary)
                }
                rows.forEachIndexed { i, set ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                        Text(if (set.type == SetType.NORMAL) "${i + 1}" else set.type.label, Modifier.weight(1.3f))
                        if (ex.measure == Measure.WEIGHT_REPS) Text("${kg(set.weightKg)} kg", Modifier.weight(1f))
                        Text(if (ex.measure == Measure.SECONDS) "${set.reps} s" else "${set.reps}", Modifier.weight(.85f))
                    }
                }
            }
        }
        dev.watchtracker.ui.onboarding.BigButton("Done", close)
    }
}
