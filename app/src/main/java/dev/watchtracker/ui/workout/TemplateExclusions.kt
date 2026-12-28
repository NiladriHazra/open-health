package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette

/** A temporary library selection is committed only when both Exclude and Save are pressed. */
@Composable
internal fun TemplateExclusions(
    setup: TemplateSetup, startPicker: Boolean = false, checked: List<String> = emptyList(),
    initialDraft: List<String> = setup.excluded.toList(),
    structure: TemplateStructure = TemplateStructure(), onStructure: (TemplateStructure) -> Unit = {},
    dismiss: () -> Unit, profile: (Set<String>, TemplateStructure) -> Unit, save: (TemplateSetup) -> Unit,
) {
    var flags by rememberSaveable { mutableStateOf(structure.encode()) }
    val plan = TemplateStructure.decode(flags)
    var draft by rememberSaveable { mutableStateOf(ArrayList(initialDraft)) }
    var choosing by rememberSaveable { mutableStateOf(startPicker) }
    val possible = remember(setup, draft) {
        GuidedTemplate.choices(setup.level, setup.equipment, draft.toSet()).isNotEmpty()
    }
    BackHandler { if (choosing) choosing = false else dismiss() }
    Column(Modifier.fillMaxSize().background(Palette.background).windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (choosing) {
            var selection by rememberSaveable { mutableStateOf(ArrayList(checked.filterNot { it in draft })) }
            val catalog = remember(draft) { ExerciseLibrary.builtIns.filterNot { it.id in draft } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton({ choosing = false }) { Text("Cancel") }
                Text("Library", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Palette.textPrimary)
                GlassTextButton({
                    draft = ArrayList((draft + selection).distinct())
                    choosing = false
                }, enabled = selection.isNotEmpty()) {
                    Text("Exclude")
                }
            }
            ExerciseBrowser(catalog, Modifier.weight(1f)) { ex ->
                val on = ex.id in selection
                ExerciseBrowserRow(ex, {
                    selection = ArrayList(selection.toggleExercise(ex.id))
                }, checked = on) {
                    Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.Add, null,
                        tint = if (on) Palette.textPrimary else Palette.textSecondary)
                }
            }
            return@Column
        }
        ScreenHeader("Advanced settings", dismiss)
        val exclusions = remember(draft) { draft.mapNotNull { ExerciseLibrary.findBuiltIn(it) } }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SoftCard(onClick = { profile(draft.toSet(), plan) }) {
                    CardTitle(setup.level.label, "Experience · ${setup.space.label}")
                    Spacer(Modifier.height(12.dp))
                    CardTitle(setup.goal.label, "Goal · ${setup.equipment.size} equipment types")
                    Spacer(Modifier.height(10.dp))
                    Text("Edit training setup", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                }
            }
            item {
                Text("Structure", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                SoftCard(padding = 12.dp) {
                    @Composable fun setting(title: String, value: Boolean, change: (Boolean) -> TemplateStructure) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .toggleable(value, role = Role.Switch) { flags = change(it).encode() },
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                            Switch(value, onCheckedChange = null)
                        }
                    }
                    setting("Warm-up", plan.warm) { plan.copy(warm = it) }
                    setting("Failure sets", plan.failure) { plan.copy(failure = it) }
                    setting("Cool-down", plan.cool) { plan.copy(cool = it) }
                    setting("Dropsets", plan.drop) { plan.copy(drop = it) }
                    setting("Supersets", plan.pairs) { plan.copy(pairs = it) }
                }
                Text("Applied where sets allow in guided templates.", Modifier.padding(top = 6.dp),
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            item {
                Text("Excluded exercises · ${draft.size}", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                Text("Skip in new guided and Atom workouts.",
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (exclusions.isNotEmpty()) item {
                Column {
                    exclusions.forEachIndexed { i, ex ->
                        GroupRow(i == 0, i == exclusions.lastIndex, inset = 64.dp) {
                            ExerciseBrowserRow(ex, { draft = ArrayList(draft - ex.id) }) {
                                Icon(Icons.Filled.Close, "Remove exclusion", Modifier.padding(end = 6.dp).size(20.dp), tint = Palette.textSecondary)
                            }
                        }
                    }
                }
            }
            item {
                GlassButton({ choosing = true }, Modifier.ownRow().heightIn(min = 42.dp)) {
                    Icon(Icons.Filled.Add, null, tint = Palette.textPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Add exercise", color = Palette.textPrimary)
                }
            }
        }
        if (!possible) Text("Keep at least one exercise for your level and equipment.", color = Palette.critical)
        BigButton("Save", { onStructure(plan); save(setup.copy(excluded = draft.toSet())) },
            enabled = possible && (plan != structure || draft.toSet() != setup.excluded))
    }
}
