package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette

internal fun List<Routine>.pinnedFirst(ids: List<Long>): Pair<List<Routine>, List<Routine>> {
    val byId = associateBy { it.id }
    val ordered = ids.distinct().mapNotNull { byId[it] }
    val chosen = ids.toSet()
    return ordered to filterNot { it.id in chosen }
}

internal class RoutineShelf(
    private val prefs: SharedPreferences? = null,
    ids: List<Long> = prefs?.getString("pins", null)?.split(",")?.mapNotNull { it.toLongOrNull() }.orEmpty(),
    list: Boolean = prefs?.getBoolean("list", false) ?: false,
    menu: Boolean = false,
    editing: Boolean = false,
    val initialSelection: List<Long>? = null,
) {
    var pins by mutableStateOf(ids)
        private set
    var listView by mutableStateOf(list)
        private set
    var expanded by mutableStateOf(false)
    var options by mutableStateOf(menu)
    var editPins by mutableStateOf(editing)

    fun changeLayout() {
        listView = !listView
        prefs?.edit()?.putBoolean("list", listView)?.apply()
    }

    fun save(selection: List<Long>) {
        pins = selection.distinct()
        prefs?.edit()?.putString("pins", pins.joinToString(","))?.apply()
        expanded = false
        editPins = false
    }
}

@Composable
internal fun rememberRoutineShelf(preview: Boolean): RoutineShelf {
    val context = LocalContext.current
    return remember(preview, context) {
        RoutineShelf(if (preview) null else context.getSharedPreferences("workout_template", Context.MODE_PRIVATE))
    }
}

@Composable
internal fun RoutineOptions(
    routines: List<Routine>, state: RoutineShelf, preview: Boolean, add: () -> Unit,
) {
    TemplateSync(routines, preview) { sync ->
        SectionHeader("Workout templates") {
            Box {
                GlassIconButton({ state.options = true }) {
                    Icon(Icons.Filled.MoreHoriz, "Template options", tint = Palette.textPrimary)
                }
                GlassMenu(state.options, { state.options = false }) {
                    GlassMenuItem("Edit pins", { state.options = false; state.editPins = true }, icon = Icons.Filled.PushPin, enabled = routines.isNotEmpty())
                    GlassMenuItem(if (state.listView) "Grid view" else "List view", { state.options = false; state.changeLayout() }, icon = if (state.listView) Icons.Filled.GridView else Icons.Filled.ViewList)
                    HorizontalDivider(color = Palette.divider)
                    GlassMenuItem("Sync to watch", { state.options = false; sync() }, icon = Icons.Filled.Sync)
                }
            }
            GlassIconButton(add) { Icon(Icons.Filled.Add, "New routine", tint = Palette.textPrimary) }
        }
    }
    if (state.editPins) PinSheet(routines, state)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinSheet(routines: List<Routine>, state: RoutineShelf) {
    var draft by rememberSaveable { mutableStateOf(ArrayList(state.initialSelection ?: state.pins)) }
    val (pinned, rest) = routines.pinnedFirst(draft)
    OpenHealthBottomSheet(onDismissRequest = { state.editPins = false },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background, contentColor = Palette.textPrimary) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Edit pins", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                GlassTextButton({ state.editPins = false }) { Text("Cancel") }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pinned.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No pins", style = MaterialTheme.typography.titleMedium)
                        Text("Pin workouts to see them first in Fitness.", color = Palette.textSecondary)
                    }
                }
                items(pinned, key = { it.id }) { r ->
                    PinRow(r, true) { draft = ArrayList(draft - r.id) }
                }
                if (rest.isNotEmpty()) item { HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Palette.divider) }
                items(rest, key = { it.id }) { r ->
                    PinRow(r, false) { draft = ArrayList(draft + r.id) }
                }
            }
            dev.watchtracker.ui.onboarding.BigButton("Save", { state.save(pinned.map { it.id }) })
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun PinRow(routine: Routine, pinned: Boolean, toggle: () -> Unit) {
    SoftCard(onClick = toggle, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoutineLabel(routine, Modifier.weight(1f))
            Icon(if (pinned) Icons.Filled.RemoveCircleOutline else Icons.Filled.PushPin,
                if (pinned) "Unpin" else "Pin", tint = if (pinned) Palette.textPrimary else Palette.textSecondary)
        }
    }
}

@Composable
internal fun RoutineLabel(routine: Routine, modifier: Modifier) {
    Column(modifier) {
        Text(routine.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        val size = routine.exercises.size
        val sets = routine.exercises.sumOf { it.sets }
        Text("$size ${if (size == 1) "exercise" else "exercises"} · $sets ${if (sets == 1) "set" else "sets"}",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}
