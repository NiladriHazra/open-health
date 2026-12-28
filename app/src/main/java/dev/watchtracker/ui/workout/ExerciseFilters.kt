package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

private val Measure.label: String get() = when (this) {
    Measure.SECONDS -> "Duration"
    Measure.REPS -> "Reps only"
    Measure.WEIGHT_REPS -> "Weight and reps"
}

internal data class ExerciseFilters(
    val groups: Set<MuscleGroup> = emptySet(),
    val equipment: Set<Equipment> = emptySet(),
    val types: Set<Measure> = emptySet(),
    val muscles: Set<Muscle> = emptySet(),
) : java.io.Serializable {
    fun search(query: String, exercises: List<Exercise> = ExerciseLibrary.all): List<Exercise> {
        val words = query.trim().split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotEmpty)
        return exercises.filter { ex ->
            (groups.isEmpty() || ex.group in groups || ex.secondary.any { it.group in groups }) &&
                (muscles.isEmpty() || ex.primary in muscles || ex.secondary.any { it in muscles }) &&
                (equipment.isEmpty() || ex.equipment in equipment) &&
                (types.isEmpty() || ex.measure in types) &&
                words.all { word ->
                    ex.name.contains(word, true) || ex.equipmentLabel.contains(word, true) ||
                        ex.primary.label.contains(word, true) || ex.group.label.contains(word, true) ||
                        ex.secondary.any { it.label.contains(word, true) } || ex.measure.label.contains(word, true)
                }
        }.sortedWith(compareBy({ groups.isNotEmpty() && it.group !in groups }, { it.name }))
    }
}

private enum class FilterMenu { MUSCLE, EQUIPMENT, TYPE }

@Composable
internal fun ExerciseFilterRow(filters: ExerciseFilters, openMuscles: Boolean = false, onChange: (ExerciseFilters) -> Unit) {
    var menu by rememberSaveable { mutableStateOf(if (openMuscles) FilterMenu.MUSCLE else null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { FilterChipButton("All muscles", filters.muscles.map { it.label }) { menu = FilterMenu.MUSCLE } }
        item { FilterChipButton("All equipment", filters.equipment.map { it.label }) { menu = FilterMenu.EQUIPMENT } }
        item { FilterChipButton("All types", filters.types.map { it.label }) { menu = FilterMenu.TYPE } }
    }
    val dismiss = { menu = null }
    when (menu) {
        FilterMenu.MUSCLE -> MuscleOptions("Muscles", Muscle.entries, filters.muscles, dismiss) { onChange(filters.copy(muscles = it)) }
        FilterMenu.EQUIPMENT -> FilterOptions("Equipment", Equipment.entries, filters.equipment, { it.label }, dismiss) { onChange(filters.copy(equipment = it)) }
        FilterMenu.TYPE -> FilterOptions("Exercise type", Measure.entries, filters.types, { it.label }, dismiss) { onChange(filters.copy(types = it)) }
        null -> Unit
    }
}

@Composable
private fun FilterChipButton(title: String, chosen: List<String>, onClick: () -> Unit) {
    val active = chosen.isNotEmpty()
    val color = if (active) Palette.background else Palette.textPrimary
    val label = when (chosen.size) {
        0 -> title
        1 -> chosen.first()
        else -> "${chosen.size} ${title.removePrefix("All ")}"
    }
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(if (active) Palette.textPrimary else Palette.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = color, style = MaterialTheme.typography.labelLarge)
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = color, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun <T : Enum<T>> FilterOptions(
    title: String, options: List<T>, selected: Set<T>, label: (T) -> String,
    dismiss: () -> Unit, apply: (Set<T>) -> Unit,
) = PickSheet(title, selected, dismiss, apply) { draft, change ->
    ChoiceChips(options, { it in draft }, label) { change(if (it in draft) draft - it else draft + it) }
}

@Composable
internal fun MuscleOptions(
    title: String, muscles: List<Muscle>, selected: Set<Muscle>, dismiss: () -> Unit, apply: (Set<Muscle>) -> Unit,
) = PickSheet(title, selected, dismiss, apply) { draft, change -> MusclePicks(muscles, draft, change) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T : Enum<T>> PickSheet(
    title: String, selected: Set<T>, dismiss: () -> Unit, apply: (Set<T>) -> Unit,
    content: @Composable (Set<T>, (Set<T>) -> Unit) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(selected) }
    OpenHealthBottomSheet(
        onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge)
                if (draft.isNotEmpty()) TextButton({ draft = emptySet() }) { Text("Clear all") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 10.dp)) {
                content(draft) { draft = it }
            }
            PillButton(if (draft.isEmpty()) "Done" else "Apply (${draft.size})", { apply(draft); dismiss() },
                Modifier.ownRow().padding(vertical = 12.dp))
        }
    }
}
