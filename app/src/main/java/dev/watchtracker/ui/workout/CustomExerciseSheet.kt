package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun CustomExerciseButton(query: String, reviewCreate: (() -> Unit)? = null, onCreated: (Exercise) -> Unit) {
    // Creating an exercise registers it in a process-wide library and writes to disk.
    if (LocalManualActivityPreview.current && reviewCreate == null) return
    var opened by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.surface)
            .clickable(role = Role.Button) { if (reviewCreate != null) reviewCreate() else opened = true }.padding(15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, null, tint = Palette.textPrimary)
        Spacer(Modifier.width(10.dp))
        Text("Add custom exercise", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
    }
    if (opened) CustomExerciseSheet(query, { opened = false }) {
        opened = false
        onCreated(it)
    }
}

private val separators = Regex("""[\s\p{Z}]+""")
internal fun exerciseName(raw: String) = separators.replace(raw, " ").trim().take(60).trimEnd()

internal fun exerciseNames(catalog: List<Exercise>, editingId: String?) =
    catalog.asSequence().filter { it.id != editingId }.map { exerciseName(it.name).lowercase() }.toSet()

internal fun customPattern(source: Exercise?, primary: Muscle, secondary: Set<Muscle>): Pattern = when {
    source != null && source.primary == primary && source.secondary.toSet() == secondary -> source.pattern
    primary == Muscle.CARDIO -> Pattern.CONDITIONING
    secondary.isEmpty() -> Pattern.ISOLATION
    else -> Pattern.COMPOUND
}

private val Equipment.repMeasure: Measure get() = when (this) {
    Equipment.BAND, Equipment.BODYWEIGHT -> Measure.REPS
    else -> Measure.WEIGHT_REPS
}

// ExerciseLibrary derives the repetition version of a timed movement from its equipment.
internal fun Exercise.preservesHistory(next: Equipment) =
    measure != Measure.SECONDS || equipment.repMeasure == next.repMeasure

private val paired = setOf(Equipment.CABLE, Equipment.DUMBBELL, Equipment.KETTLEBELL)
internal data class EquipmentChoice(val kind: Equipment, val count: Int? = null) {
    val label get() = when (count) {
        1 -> "${kind.label} (Single)"
        2 -> "${kind.label} (Double)"
        else -> if (kind in paired) "${kind.label} (unspecified)" else kind.label
    }
}

private val choices = Equipment.entries.sortedBy { it.label }.flatMap {
    if (it in paired)
        listOf(EquipmentChoice(it, 1), EquipmentChoice(it, 2))
    else listOf(EquipmentChoice(it))
}

// Legacy entries and built-in copy sources can have an unknown count. Do not guess one.
internal fun equipmentOptions(source: Exercise?): List<EquipmentChoice> {
    if (source == null || source.equipment !in paired || source.equipmentCount != null) return choices
    val index = choices.indexOfFirst { it.kind == source.equipment }
    return choices.toMutableList().apply { add(index, EquipmentChoice(source.equipment)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomExerciseSheet(
    initial: String, dismiss: () -> Unit, sample: String? = null,
    editing: Exercise? = null, remove: (() -> Unit)? = null,
    onCreated: (Exercise) -> Unit,
) {
    val context = LocalContext.current
    val preview = sample != null || LocalManualActivityPreview.current
    var name by rememberSaveable { mutableStateOf(exerciseName(initial)) }
    var submitted by remember { mutableStateOf(false) }
    val equipped = sample in listOf("equipped", "biceps", "forearms", "muscles")
    var equipment by rememberSaveable { mutableStateOf(editing?.equipment ?: if (equipped) Equipment.DUMBBELL else null) }
    var count by rememberSaveable { mutableStateOf(editing?.equipmentCount ?: if (equipped) 2 else null) }
    var measure by rememberSaveable { mutableStateOf(editing?.measure ?: if (equipped) Measure.WEIGHT_REPS else Measure.REPS) }
    var measureChosen by rememberSaveable { mutableStateOf(editing != null) }
    var primary by rememberSaveable { mutableStateOf<Muscle?>(editing?.primary ?: if (equipped && sample != "equipped") Muscle.BICEPS else null) }
    var secondary by rememberSaveable { mutableStateOf(editing?.secondary?.toSet() ?: if (sample == "muscles" || sample == "forearms") setOf(Muscle.FOREARMS) else emptySet<Muscle>()) }
    var choosingSecondary by rememberSaveable { mutableStateOf(sample == "forearms") }
    var copying by rememberSaveable { mutableStateOf(sample == "copylibrary" || sample == "copypicked") }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    val source = sourceId?.let { if (preview) ExerciseLibrary.findBuiltIn(it) else ExerciseLibrary.find(it) }
    fun copyName(ex: Exercise) = exerciseName(ex.name).take(55).trimEnd() + " copy"
    fun copyDetails(ex: Exercise) {
        if (name.isBlank() || name == source?.let(::copyName)) name = copyName(ex)
        sourceId = ex.id
        equipment = ex.equipment
        count = ex.equipmentCount
        measure = ex.measure
        measureChosen = true
        primary = ex.primary
        secondary = ex.secondary.toSet()
        copying = false
    }
    LaunchedEffect(sample) {
        if (sample == "copied" && sourceId == null) ExerciseLibrary.find("arnold_press")?.let(::copyDetails)
    }
    val original = editing ?: source
    val options = remember(original) { equipmentOptions(original) }
    val selectedEquipment = equipment?.let { EquipmentChoice(it, count) }
    val historyConflict = editing != null && selectedEquipment != null && !editing.preservesHistory(selectedEquipment.kind)
    val normalized = exerciseName(name)
    val draft = primary?.let { muscle ->
        val gear = selectedEquipment ?: return@let null
        val secondaryList = original?.secondary?.takeIf { it.toSet() == secondary } ?: secondary.toList()
        Exercise(editing?.id.orEmpty(), normalized, muscle, secondaryList, gear.kind,
            customPattern(original, muscle, secondary), measure, gear.count)
    }
    val catalog = if (preview) ExerciseLibrary.builtIns else ExerciseLibrary.all
    val names = remember(catalog, editing?.id) { exerciseNames(catalog, editing?.id) }
    val duplicate = normalized.isNotEmpty() && normalized.lowercase() in names
    val duplicateText = "This name is already in your library."
    val unchanged = editing?.let { it.copy(name = exerciseName(it.name)) }
    val canSave = normalized.isNotEmpty() && !duplicate && !historyConflict && draft != null &&
        draft != unchanged && !submitted

    OpenHealthBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).imePadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
            ExerciseSheetTitle(if (editing == null) "Add custom exercise" else "Edit exercise", dismiss)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val focus = remember { FocusRequester() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (draft != null) {
                        ExerciseThumb(draft, 42.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    BasicTextField(
                        value = name, onValueChange = { name = separators.replace(it, " ").take(60) },
                        modifier = Modifier.weight(1f).focusRequester(focus).semantics {
                            contentDescription = "Exercise name"
                            if (duplicate) error(duplicateText)
                        }.padding(vertical = 12.dp), singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(color = Palette.textPrimary),
                        cursorBrush = SolidColor(Palette.textPrimary),
                        decorationBox = { inner ->
                            if (name.isEmpty()) Text("New exercise", color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
                            inner()
                        },
                    )
                    GlassIconButton({ focus.requestFocus() }) {
                        Icon(Icons.Outlined.Edit, "Edit name", Modifier.size(18.dp), tint = Palette.textSecondary)
                    }
                }
                if (duplicate) Text(duplicateText, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                HorizontalDivider(color = Palette.hairline)
                if (editing == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Exercise details", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text("Copy an exercise or fill in the details below.", style = MaterialTheme.typography.bodyMedium,
                            color = Palette.textSecondary)
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface)
                            .border(1.dp, Palette.hairline, RoundedCornerShape(14.dp)).heightIn(min = 56.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clickable(role = Role.Button) { copying = true }
                                .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (source == null) {
                                    Text("Copy exercise details", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                                        color = Palette.textSecondary)
                                } else {
                                    ExerciseThumb(source, 40.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(source.name, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                                        Text(source.equipmentLabel, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                                    }
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary)
                            }
                            if (source != null) IconButton({
                                if (name == copyName(source)) name = ""
                                sourceId = null
                                if (equipment == source.equipment && count == source.equipmentCount) {
                                    equipment = null
                                    count = null
                                }
                                if (measure == source.measure) {
                                    measure = equipment?.repMeasure ?: Measure.REPS
                                    measureChosen = false
                                }
                                if (primary == source.primary) primary = null
                                secondary = secondary - source.secondary.toSet()
                            }) { Icon(Icons.Filled.Close, "Clear copied details", tint = Palette.textSecondary) }
                        }
                    }
                    HorizontalDivider(color = Palette.hairline)
                }
                SingleChoice("Equipment", selectedEquipment, options, { it.label },
                    trigger = { show ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Equipment", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surface)
                                .border(1.dp, Palette.hairline, RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClickLabel = "Select equipment", onClick = show)
                                .heightIn(min = 52.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(selectedEquipment?.label ?: "Select", Modifier.weight(1f),
                                    color = if (selectedEquipment == null) Palette.textSecondary else Palette.textPrimary,
                                    style = MaterialTheme.typography.labelLarge)
                                Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.textSecondary)
                            }
                        }
                    },
                    open = sample in listOf("equipment", "equipmentScroll", "equipmentPicked"),
                    initialPick = if (sample == "equipmentPicked") options.indexOf(EquipmentChoice(Equipment.DUMBBELL, 2)) else null,
                ) {
                    equipment = it.kind
                    count = it.count
                    if (!measureChosen) measure = it.kind.repMeasure
                }
                if (historyConflict) Text("This equipment changes how past sets are measured. Choose different equipment or create a new exercise.",
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Palette.textPrimary,
                    style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider(color = Palette.hairline)
                // Editing the unit of an existing exercise would reinterpret the user's saved sets.
                ExerciseType(measure, editing == null) {
                    measureChosen = true
                    measure = it
                }
                HorizontalDivider(color = Palette.hairline)
                SingleChoice("Primary muscle", primary, Muscle.entries.sortedBy { it.label }, { it.label },
                    trigger = { show -> MuscleRow("Primary muscle", setOfNotNull(primary), show) { primary = null } },
                ) {
                    primary = it
                    secondary = secondary - it
                }
                HorizontalDivider(color = Palette.hairline)
                MuscleRow("Secondary muscles (optional)", secondary, { choosingSecondary = true }) {
                    secondary = secondary - it
                }
                if (remove != null) TextButton(remove, Modifier.fillMaxWidth().heightIn(min = 48.dp), destructive = true) {
                    Text("Delete exercise")
                }
            }
            Button(
                onClick = {
                    if (!submitted && canSave) {
                        submitted = true
                        onCreated(if (editing == null && !preview) CustomExercises.create(context, draft) else draft)
                    }
                },
                enabled = canSave, modifier = Modifier.ownRow().padding(vertical = 12.dp).heightIn(min = 42.dp)) { Text("Save exercise") }
        }
        if (copying) ExercisePickerSheet(
            replacing = false, already = emptySet(), onDismiss = { copying = false }, copying = true,
            start = if (sample == "copypicked") ExercisePickerStart("Arnold", listOf("arnold_press")) else ExercisePickerStart(),
        ) { it.singleOrNull()?.let(::copyDetails) }
        if (choosingSecondary) MuscleOptions(
            "Secondary muscles", Muscle.entries.filter { it != primary }, secondary, { choosingSecondary = false },
        ) { secondary = it }
    }
}

@Composable
private fun ExerciseSheetTitle(title: String, close: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(close) { Icon(Icons.Filled.Close, "Close", tint = Palette.textPrimary) }
        Text(title, Modifier.weight(1f), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Spacer(Modifier.width(48.dp))
    }
}

@Composable
private fun ExerciseType(measure: Measure, editable: Boolean, select: (Measure) -> Unit) {
    val labels = listOf("Kg + reps", "Reps", "Duration")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Exercise type", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
        if (!editable) Text(labels[measure.ordinal], color = Palette.textSecondary)
        else RubberSegment(Measure.entries.map { labels[it.ordinal] }, measure.ordinal, { select(Measure.entries[it]) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MuscleRow(title: String, muscles: Set<Muscle>, open: () -> Unit, remove: (Muscle) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Icon(Icons.Filled.Add, null, Modifier.size(32.dp).background(Palette.surfaceHigh, CircleShape)
                .padding(6.dp), tint = Palette.textPrimary)
        }
        if (muscles.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            muscles.forEach { muscle ->
                val shape = RoundedCornerShape(16.dp)
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.matchParentSize().padding(vertical = 5.dp).background(Palette.surface, shape)
                        .border(1.dp, Palette.hairline, shape))
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(muscle.label, Modifier.weight(1f, fill = false).semantics { selected = true },
                            style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        IconButton({ remove(muscle) }, Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, "Remove ${muscle.label}", Modifier.size(16.dp), tint = Palette.textPrimary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SingleChoice(
    title: String,
    value: T?,
    options: List<T>,
    label: (T) -> String,
    trigger: @Composable (() -> Unit) -> Unit,
    open: Boolean = false,
    initialPick: Int? = null,
    select: (T) -> Unit,
) {
    var showing by rememberSaveable { mutableStateOf(open) }
    trigger { showing = true }
    if (!showing) return
    var pending by rememberSaveable { mutableIntStateOf(initialPick ?: options.indexOfFirst { it == value }) }
    OpenHealthBottomSheet(
        onDismissRequest = { showing = false },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
            ExerciseSheetTitle("Select ${title.lowercase()}") { showing = false }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp).selectableGroup()) {
                ChoiceChips(options.indices.toList(), { it == pending }, { label(options[it]) }, single = true) { pending = it }
            }
            Button(onClick = {
                select(options[pending])
                showing = false
            }, enabled = pending in options.indices,
                modifier = Modifier.ownRow().padding(vertical = 12.dp).heightIn(min = 42.dp)) {
                Text("Save", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
