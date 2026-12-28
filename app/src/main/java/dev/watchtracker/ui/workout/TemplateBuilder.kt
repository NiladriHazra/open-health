package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.Slider
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.components.fadingEdges

internal enum class BuilderStep(val question: String) {
    LEVEL("How experienced are you with strength training?"),
    SPACE("Where do you usually train?"),
    EQUIPMENT("What equipment can you use?"),
    GOAL("What’s your training goal?"),
    METHOD("Choose a method"),
    TIME("How much time do you have?"),
    MUSCLES("Which muscles should we focus on?"),
    EFFORT("How challenging should it feel?"),
}

@Composable
internal fun TemplateBuilder(
    onClose: () -> Unit,
    freeform: @Composable () -> Unit,
    onSave: suspend (String, List<RoutineExercise>) -> Unit,
) {
    val context = LocalContext.current
    val preview = LocalManualActivityPreview.current
    val prefs = remember(context, preview) {
        if (preview) null else context.getSharedPreferences("workout_template", android.content.Context.MODE_PRIVATE)
    }
    val saved = remember(prefs) { TemplateSetup.decode(prefs?.getString("setup", null)) }
    TemplateWizard(
        initial = saved?.let { BuilderStart(BuilderStep.METHOD, it.level, it.space, it.equipment, it.goal, excluded = it.excluded) } ?: BuilderStart(),
        onSetup = { prefs?.edit()?.putString("setup", it.encode())?.apply() },
        onClose = onClose, freeform = freeform, onSave = onSave,
    )
}

internal data class BuilderStart(
    val step: BuilderStep = BuilderStep.LEVEL,
    val level: TrainingLevel? = null,
    val space: TrainingSpace? = null,
    val equipment: Set<Equipment> = emptySet(),
    val goal: TemplateGoal? = null,
    val guided: Boolean? = null,
    val minutes: Int = 30,
    val editing: Boolean = false,
    val excluded: Set<String> = emptySet(),
)

@Composable
internal fun TemplateWizard(
    initial: BuilderStart, onSetup: (TemplateSetup) -> Unit, onClose: () -> Unit,
    freeform: @Composable () -> Unit, onSave: suspend (String, List<RoutineExercise>) -> Unit,
) {
    val context = LocalContext.current
    val preview = LocalManualActivityPreview.current
    val prefs = remember(context, preview) {
        if (preview) null else context.getSharedPreferences("workout_template", android.content.Context.MODE_PRIVATE)
    }
    var flags by rememberSaveable { mutableStateOf(prefs?.getString("structure", null) ?: "00000") }
    var editingWeights by rememberSaveable { mutableStateOf<Equipment?>(null) }
    val inventories = remember { mutableStateMapOf<Equipment, WeightInventory>() }
    editingWeights?.let { type ->
        WeightInventorySheet(type, dismiss = { editingWeights = null }) {
            inventories[type] = it
            editingWeights = null
        }
    }
    var step by rememberSaveable { mutableStateOf(initial.step) }
    var guided by rememberSaveable { mutableStateOf(initial.guided) }
    var writing by rememberSaveable { mutableStateOf(false) }
    var level by rememberSaveable { mutableStateOf(initial.level) }
    var space by rememberSaveable { mutableStateOf(initial.space) }
    var equipment by rememberSaveable { mutableStateOf(ArrayList(initial.equipment)) }
    var goal by rememberSaveable { mutableStateOf(initial.goal) }
    var minutes by rememberSaveable { mutableIntStateOf(initial.minutes) }
    var muscles by rememberSaveable { mutableStateOf(arrayListOf<Muscle>()) }
    var effort by rememberSaveable { mutableStateOf(TemplateEffort.MODERATE) }
    var editing by rememberSaveable { mutableStateOf(initial.editing) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var excluded by rememberSaveable { mutableStateOf(ArrayList(initial.excluded)) }
    var returnStep by rememberSaveable { mutableStateOf<BuilderStep?>(null) }
    var pendingStructure by rememberSaveable { mutableStateOf<String?>(null) }
    var previous by rememberSaveable { mutableStateOf<String?>(null) }
    fun saveStructure(value: String) {
        flags = value
        prefs?.edit()?.putString("structure", value)?.apply()
    }
    val setup = if (level != null && space != null && goal != null)
        TemplateSetup(requireNotNull(level), requireNotNull(space), equipment.toSet(), requireNotNull(goal), excluded.toSet()) else null
    fun restore(saved: TemplateSetup) {
        level = saved.level
        space = saved.space
        equipment = ArrayList(saved.equipment)
        goal = saved.goal
        excluded = ArrayList(saved.excluded)
    }
    val options = remember(level, equipment, excluded) {
        level?.let { GuidedTemplate.choices(it, equipment.toSet(), excluded.toSet()).map { ex -> ex.primary }.distinct() }.orEmpty()
    }
    val draft = remember(setup, minutes, muscles, effort, step) {
        if (setup == null || step != BuilderStep.EFFORT) null
        else GuidedTemplate.draft(setup.level, setup.equipment, setup.goal, minutes, emptySet(), effort, muscles.toSet(), setup.excluded)
    }
    if (advanced && setup != null) {
        TemplateExclusions(setup, dismiss = { advanced = false }, structure = TemplateStructure.decode(flags),
            onStructure = { value -> saveStructure(value.encode()) },
            profile = { changes, structure ->
                previous = setup.encode()
                pendingStructure = structure.encode()
                excluded = ArrayList(changes)
                returnStep = step
                step = BuilderStep.LEVEL
                advanced = false
            }, save = { updated ->
                onSetup(updated)
                excluded = ArrayList(updated.excluded)
                val allowed = GuidedTemplate.choices(updated.level, updated.equipment, updated.excluded).map { it.primary }.toSet()
                if (muscles.any { it !in allowed }) {
                    muscles = ArrayList(muscles.intersect(allowed))
                    if (step == BuilderStep.EFFORT) step = BuilderStep.MUSCLES
                }
                advanced = false
            })
        return
    }
    if (editing && draft != null) {
        val prepared by produceState<Routine?>(null, draft, flags) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                TemplateStructure.decode(flags).apply(draft)
            }
        }
        val plan = prepared
        if (plan == null) {
            BackHandler { editing = false }
            WorkoutTransition(saving = false)
        } else {
            RoutineEditor(plan, { editing = false }, onSave, null, generated = true)
        }
        return
    }
    val first = step == BuilderStep.LEVEL || (step == BuilderStep.METHOD && !writing)
    val last = step == BuilderStep.EFFORT
    val back: () -> Unit = {
        when {
            writing -> writing = false
            first && returnStep != null -> {
                TemplateSetup.decode(previous)?.let(::restore)
                pendingStructure = null
                step = requireNotNull(returnStep)
                returnStep = null
            }
            first -> onClose()
            else -> step = BuilderStep.entries[step.ordinal - 1]
        }
    }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().background(Palette.background).windowInsetsPadding(WindowInsets.safeDrawing)
        .imePadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (first) RoundIcon(Icons.Filled.Close, "Close", back, size = 48.dp)
            else RoundIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", back, size = 48.dp)
            Text("Generate template", Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (step >= BuilderStep.METHOD && !writing && setup != null) {
                RoundIcon(Icons.Filled.Settings, "Advanced settings", { advanced = true }, size = 48.dp)
            } else Spacer(Modifier.width(48.dp))
        }
        if (writing) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) { freeform() }
            return@Column
        }
        key(step) {
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f).fadingEdges(scroll).verticalScroll(scroll).padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(step.question, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                when (step) {
                    BuilderStep.METHOD -> {
                        Option("Guided template", guided == true, "Choose time, muscles and intensity. Works offline.") { guided = true }
                        Option("Freeform template", guided == false, "Describe a session to Atom or pick a workout split.") { guided = false }
                        if (setup != null) Hint("${setup.level.label} · ${setup.space.label} · ${setup.goal.label}")
                    }
                    BuilderStep.LEVEL -> TrainingLevel.entries.forEach {
                        Option(it.label, level == it, when (it) {
                            TrainingLevel.EXPERT -> "I train regularly with advanced lifts."
                            TrainingLevel.INTERMEDIATE -> "I’m comfortable following a routine."
                            TrainingLevel.BEGINNER -> "I’m starting out or getting back into it."
                        }) { level = it }
                    }
                    BuilderStep.SPACE -> TrainingSpace.entries.forEach {
                        Option(it.label, space == it, when (it) {
                            TrainingSpace.LARGE -> "Free weights, machines and cables"
                            TrainingSpace.SMALL -> "A selection of weights and machines"
                            TrainingSpace.HOME -> "Start with bodyweight exercises"
                            TrainingSpace.CUSTOM -> "Choose each piece of equipment"
                        }) {
                            if (space != it) equipment = ArrayList(it.equipment)
                            space = it
                        }
                    }
                    BuilderStep.EQUIPMENT -> {
                        ChoiceChips(Equipment.entries.filterNot { it == Equipment.OTHER }.sortedBy { it.label },
                            { it in equipment }, { it.label }) { equipment = equipment.toggled(it) }
                        listOf(Equipment.BARBELL, Equipment.SMITH).filter { it in equipment }.forEach { type ->
                            val context = LocalContext.current
                            val preview = LocalManualActivityPreview.current
                            val setup = inventories[type] ?: remember(type, preview) {
                                WeightInventory.load(context.takeUnless { preview }, type)
                            }
                            SoftCard(onClick = { editingWeights = type }, modifier = Modifier.padding(top = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${type.label} weights", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                        Text("${setup.enabledBars.size} bars · ${setup.enabledPlates.size} plates",
                                            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                    }
                                    dev.watchtracker.ui.components.Chevron(tint = Palette.textSecondary)
                                }
                            }
                        }
                        if (options.isEmpty() && equipment.isNotEmpty()) Hint("Choose another equipment type for this level.")
                    }
                    BuilderStep.GOAL -> TemplateGoal.entries.forEach {
                        Option(it.label, goal == it, "${it.reps} reps · ${it.rest}s rest") { goal = it }
                    }
                    BuilderStep.TIME -> {
                        Spacer(Modifier.height(28.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically) {
                            GlassIconButton({ minutes -= 5 }, enabled = minutes > 15) {
                                Icon(Icons.Filled.Remove, "Five minutes less", tint = Palette.textPrimary)
                            }
                            Text(durationLabel(minutes), Modifier.weight(1f), textAlign = TextAlign.Center,
                                style = headingStyle(34.sp), color = Palette.textPrimary)
                            GlassIconButton({ minutes += 5 }, enabled = minutes < 120) {
                                Icon(Icons.Filled.Add, "Five minutes more", tint = Palette.textPrimary)
                            }
                        }
                        dev.watchtracker.ui.components.GlassSlider(value = minutes.toFloat(), onValueChange = {
                            minutes = (it / 5).roundToInt().coerceIn(3, 24) * 5
                        }, range = 15f..120f, steps = 20,
                            modifier = Modifier.semantics { contentDescription = "Workout duration in minutes" })
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("15 min", color = Palette.textSecondary)
                            Text("2 hr", color = Palette.textSecondary)
                        }
                    }
                    BuilderStep.MUSCLES -> {
                        Option("Full body", muscles.isEmpty()) { muscles = arrayListOf() }
                        Spacer(Modifier.height(6.dp))
                        MusclePicks(options, muscles.toSet()) { muscles = ArrayList(it) }
                    }
                    BuilderStep.EFFORT -> {
                        val tone by animateColorAsState(when (effort) {
                            TemplateEffort.LIGHT -> Palette.good
                            TemplateEffort.MODERATE -> Palette.warning
                            TemplateEffort.HIGH -> Palette.accent
                            TemplateEffort.MAX -> Palette.critical
                        }, label = "intensity")
                        Box(Modifier.align(Alignment.CenterHorizontally).size(168.dp)
                            .background(Brush.radialGradient(listOf(tone.copy(alpha = .42f), tone.copy(alpha = 0f)))),
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size((72 + effort.ordinal * 8).dp).background(Palette.surface, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.ArrowUpward, null, Modifier.size(38.dp), tint = tone)
                            }
                        }
                        Text(effort.label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                        Slider(value = effort.ordinal.toFloat(),
                            onValueChange = { effort = TemplateEffort.entries[it.roundToInt()] },
                            valueRange = 0f..3f, steps = 2,
                            modifier = Modifier.semantics { contentDescription = "Workout intensity" }, tint = tone)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Light", color = Palette.textSecondary)
                            Text("Max", color = Palette.textSecondary)
                        }
                        Hint(if (draft == null) "Choose fewer muscle groups, a lighter effort or more time."
                            else "${draft.exercises.size} exercises · ${draft.exercises.sumOf { it.sets }} sets · about ${RoutineMath.estimateMinutes(draft.exercises)} min")
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (step == BuilderStep.GOAL) Hint("Save this setup on this device. Change it in template settings.")
        val ready = when (step) {
            BuilderStep.METHOD -> guided != null
            BuilderStep.LEVEL -> level != null
            BuilderStep.SPACE -> space != null
            BuilderStep.EQUIPMENT -> options.isNotEmpty()
            BuilderStep.GOAL -> goal != null
            BuilderStep.EFFORT -> draft != null
            else -> true
        }
        Button(onClick = {
            when {
                step == BuilderStep.METHOD && guided == false -> writing = true
                step == BuilderStep.GOAL && setup != null -> {
                    pendingStructure?.let(::saveStructure)
                    pendingStructure = null
                    onSetup(setup)
                    val invalidFocus = muscles.any { it !in options }
                    muscles = ArrayList(muscles.intersect(options.toSet()))
                    step = if (invalidFocus && returnStep == BuilderStep.EFFORT) BuilderStep.MUSCLES
                        else returnStep ?: BuilderStep.METHOD
                    returnStep = null
                }
                last -> editing = true
                else -> {
                    step = BuilderStep.entries[step.ordinal + 1]
                }
            }
        }, enabled = ready, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
            Text(if (last) "Generate" else if (step == BuilderStep.GOAL) "Save and continue" else "Continue")
        }
    }
}

private fun durationLabel(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} hr"
    else -> "${minutes / 60} hr ${minutes % 60} min"
}

private fun <T> List<T>.toggled(item: T) = ArrayList(this).apply { if (!remove(item)) add(item) }

@Composable
private fun Hint(message: String) {
    Text(message, Modifier.fillMaxWidth().padding(12.dp), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
}

@Composable
private fun Option(label: String, chosen: Boolean, detail: String? = null, multiple: Boolean = false, select: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val input = if (multiple) Modifier.toggleable(chosen, role = Role.Checkbox) { select() }
        else Modifier.selectable(chosen, role = Role.RadioButton, onClick = select)
    Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
        .border(1.dp, if (chosen) Palette.textPrimary else Palette.hairline, shape)
        .then(input).heightIn(min = 56.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        if (multiple) Checkbox(chosen, null)
        else if (chosen) Icon(Icons.Filled.Check, null, Modifier.size(22.dp), tint = Palette.textPrimary)
    }
}
