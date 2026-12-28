package dev.watchtracker.ui.workout

import android.app.Application
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.theme.Palette
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.domain.workout.*
import java.time.Instant

internal fun reviewFullBody() = Routine(2L, "Full Body Workout", listOf(
    RoutineExercise("arm_circles", 2, 10, 20, targets = listOf(
        SetTarget(0.0, 10, SetType.WARM_UP), SetTarget(0.0, 10))),
    RoutineExercise("bodyweight_squat", 2, 10, 30, targets = List(2) { SetTarget(0.0, 10, SetType.WARM_UP) }),
    RoutineExercise("back_squat", 3, 8, 90, targets = listOf(
        SetTarget(20.0, 8, SetType.WARM_UP), SetTarget(30.0, 6, SetType.WARM_UP), SetTarget(35.0, 6))),
    RoutineExercise("romanian_deadlift", 3, 8, 90, 30.0),
    RoutineExercise("dumbbell_bench_press", 4, 8, 90, 10.0),
    RoutineExercise("one_arm_dumbbell_row", 3, 10, 60, 12.0),
    RoutineExercise("seated_dumbbell_press", 2, 10, 60, 8.0),
    RoutineExercise("glute_bridge", 2, 10, 45),
    RoutineExercise("plank", 2, 45, 30),
    RoutineExercise("side_plank", 2, 30, 30),
))

@Composable
internal fun WorkoutReview(route: String, close: () -> Unit) {
    CompositionLocalProvider(LocalManualActivityPreview provides true) {
        WorkoutReviewContent(route, close)
    }
}

@Composable
private fun WorkoutReviewContent(route: String, close: () -> Unit) {
    if (route in setOf("breakdown", "breakdownmixed", "breakdownunknown", "breakdownmissing")) {
        val body = reviewFullBody()
        val original = body.exercises.flatMapIndexed { index, exercise ->
            List(exercise.sets) { row ->
                val target = exercise.target(row)
                val last = index == body.exercises.lastIndex && row == exercise.sets - 1
                val rest = exercise.restAfter(row).takeIf { it > 0 && !last }?.coerceAtMost(35 + index + row)
                LoggedSet(exercise.exerciseId, row, target.weightKg, target.reps,
                    warmup = target.type == SetType.WARM_UP, position = index, type = target.type, timedRestSec = rest)
            }
        }
        val sets = when (route) {
            "breakdownmixed" -> original +
                List(2) { LoggedSet("kettlebell_swing", it, 12.0, 10, position = 10) } +
                List(3) { LoggedSet("jump_rope", it, 0.0, 45, position = 11) }
            "breakdownunknown" -> listOf(
                LoggedSet("back_squat", 0, 40.0, 8),
                LoggedSet("jump_rope", 0, 0.0, 45),
                LoggedSet("missing_example", 0, 8.0, 6),
            )
            "breakdownmissing" -> original.filter { it.type == SetType.WARM_UP }
            else -> original
        }
        val end = remember { Instant.now() }
        SessionDetail(StrengthSession(0, body.name, end.minusSeconds(2400), end, null, sets), emptyList(), close)
        return
    }
    if (route in setOf("finding", "matches", "imported")) {
        ReviewImport(route, close)
        return
    }
    if (route == "ending" || route == "fullending" || route == "watchending") {
        WorkoutTransition(saving = true, completedSets = if (route == "fullending") reviewFullBody().exercises.sumOf { it.sets } else 10,
            savedOnPhone = route == "watchending")
        return
    }
    if (route == "newtemplate" || route == "coretemplate") {
        val draft = if (route == "newtemplate") null else Routine(0L, "Core", listOf(
            RoutineExercise("ab_crunch_machine", 2, 12, targets = listOf(
                SetTarget(20.0, 12, SetType.WARM_UP), SetTarget(20.0, 12))),
            RoutineExercise("ab_wheel_rollout", 1, 12),
            RoutineExercise("crunch", 1, 12),
            RoutineExercise("plank", 1, 30),
        ))
        RoutineEditor(draft, close, { _, _ -> }, null)
        return
    }
    if (route in setOf("templates", "templatemenu", "duplicated")) {
        ReviewTemplates(route, close)
        return
    }
    val editor = editorCheckpoint(route)
    if (editor != null) {
        val (routine, start) = editor
        RoutineEditor(routine, close, { _, _ -> }, null, start = start)
        return
    }
    if (route in listOf("copylibrary", "copypicked", "copied", "library", "created", "custom", "named", "equipment", "equipmentScroll",
            "equipmentPicked", "equipped", "biceps", "forearms", "muscles")) {
        var sample by remember(route) {
            mutableStateOf(if (route == "created") Exercise(
                "custom:review", "Dumbbell Bicep Curl", Muscle.BICEPS, listOf(Muscle.FOREARMS),
                Equipment.DUMBBELL, Pattern.ISOLATION, Measure.WEIGHT_REPS, 2,
            ) else null)
        }
        var sheet by remember(route) { mutableStateOf(route.takeUnless { it == "library" || it == "created" }) }
        LibraryScreen("Library", close, sample, { sheet = "custom" }) { close() }
        sheet?.let { state ->
            CustomExerciseSheet(if (state == "custom" || state.startsWith("cop")) "" else "Dumbbell Bicep Curl",
                { sheet = null }, sample = state) {
                sample = it.copy(id = "custom:review")
                sheet = null
            }
        }
        return
    }
    val weightPanel = when (route) {
        "smith" -> WeightPanel.LIST
        "smithmenu" -> WeightPanel.MENU
        "barinput" -> WeightPanel.INPUT
        "barsix" -> WeightPanel.SIX
        "baradded" -> WeightPanel.ADDED
        else -> null
    }
    if (weightPanel != null) {
        WeightInventorySheet(Equipment.SMITH, weightPanel, close) { close() }
        return
    }
    var startWithWatch by remember(route) { mutableStateOf(false) }
    val panel = if (startWithWatch) LivePanel.WATCH else when (route) {
        "workmenu" -> LivePanel.MENU
        "worksource" -> LivePanel.SOURCE
        "watchcontrols" -> LivePanel.WATCH
        "worksettings", "restsaved" -> LivePanel.SETTINGS
        "restpicker" -> LivePanel.REST
        "restchanged" -> LivePanel.CHANGED
        else -> null
    }
    val app = LocalContext.current.applicationContext as Application
    val vm: WorkoutViewModel = viewModel(key = "review-$route") { WorkoutViewModel(app, preview = true) }
    val setEdit = route in setOf("setwarm", "setmenu", "setnormal")
    val full = setEdit || route in setOf("fulltemplate", "warmup", "warming", "warmed", "squats", "alldone", "complete")
    var routine by remember {
        mutableStateOf(if (full) reviewFullBody().let { fullRoutine ->
            if (!setEdit || route == "setnormal") fullRoutine else fullRoutine.copy(
                exercises = listOf(fullRoutine.exercises.first().copy(
                    targets = List(2) { SetTarget(0.0, 10, SetType.WARM_UP) },
                )) + fullRoutine.exercises.drop(1)
            )
        } else Routine(1, "Beginner Strength Foundation", listOf(
            RoutineExercise("leg_press", 3, 8, if (route == "restoff") 0 else 180, targets = listOf(40.0, 45.0, 50.0).map { SetTarget(it, 8) }),
            RoutineExercise("dumbbell_bench_press", 3, 8, 180, weightKg = 10.0),
            RoutineExercise("bodyweight_squat", 2, 10),
            RoutineExercise("plank", 2, 30),
        )))
    }
    var screen by remember { mutableStateOf(if (setEdit || route == "restoff" || route == "reston") "edit" else route) }
    if (screen in setOf("template", "fulltemplate", "presettings", "predevice", "presource", "prewatch")) {
        RoutinePreview(routine, close, { screen = "edit" }, vm = vm, initialSettings = screen == "presettings",
            initialDevice = screen == "predevice", initialSource = screen == "presource",
            initialCompanion = if (screen == "prewatch") WorkoutCompanion.WEAR else WorkoutCompanion.PHONE) {
            startWithWatch = it == WorkoutCompanion.WEAR
            screen = if (full) "warmup" else "live"
        }
        return
    }
    if (screen == "edit") {
        RoutineEditor(routine, { screen = "template" }, { name, exercises -> routine = routine.copy(name = name, exercises = exercises) }, null, showTypePicker = route == "setmenu")
        return
    }
    val finished by vm.finished.collectAsState()
    val live by vm.live.collectAsState()
    LaunchedEffect(Unit) {
        if (live == null && finished == null) {
            vm.startRoutine(routine)
            val now = System.currentTimeMillis()
            val started = requireNotNull(vm.live.value)
            val complete = screen == "alldone" || screen == "complete"
            val seconds = when (screen) {
                "live" -> 4
                "workmenu" -> 19
                "paused" -> 20
                "first" -> 56
                "inprogress" -> 60
                "warmup" -> 51
                "warming" -> 69
                "warmed" -> 81
                "squats" -> 142
                "confirm" -> 158
                "summary", "effort5", "effort6", "effort7" -> 175
                "alldone", "complete" -> 2520
                else -> 123
            }
            val checked = when {
                complete -> started.totalSets
                screen == "squats" -> 3
                screen in listOf("first", "inprogress", "warmed") -> 1
                screen == "live" || full || panel != null || screen == "paused" -> 0
                else -> 2
            }
            val rest = !complete && checked > 0 && screen !in listOf("inprogress", "warmed", "squats")
            var index = 0
            val session = started.copy(
                start = Instant.ofEpochMilli(now - seconds * 1000L),
                pausedMs = if (complete) 90_000L else 0L,
                exercises = started.exercises.map { exercise ->
                    exercise.copy(sets = exercise.sets.map {
                        val done = index++ < checked
                        val timed = done && (index < checked || !rest && checked < started.totalSets)
                        it.copy(done = done, timedRestSec = if (timed) minOf(exercise.restSec, 12 + index * 3) else null)
                    })
                },
                restStartMs = if (rest) now - 1000L else null,
                restEndMs = if (rest) now + 179_000L else null,
                restOwner = if (rest) 0 to (checked - 1) else null,
            )
            vm.loadPreview(if (screen == "inprogress" || screen == "warming") session.startNextSetAt(now - 2000) else session)
            if (screen == "confirm") vm.requestFinish()
            if (screen == "paused") vm.pause()
            if (screen == "restsaved") vm.changeControls(WorkoutControls(rest = 130))
            val summary = screen in setOf("summary", "complete", "watchack", "watchabsent")
            if (screen.startsWith("effort") || summary) {
                vm.reviewFinish()
                vm.rateEffort(screen.removePrefix("effort").toIntOrNull() ?: if (complete) 7 else 6)
                if (summary) vm.finish()
            }
            if (screen == "applied") vm.updateSet(0, 2, weightKg = 30.0)
        }
    }
    finished?.let {
        val sample = when (screen) {
            "watchack" -> it.copy(watchConfirmed = true)
            "watchabsent" -> it.copy(watchConfirmed = false)
            else -> it
        }
        FinishedScreen(sample, routine, vm::saveSummaryTemplate, close)
        return
    }
    live?.let { session ->
        LiveSessionScreen(session, emptyList(), vm, close, close, { close() }, editNameOnOpen = screen == "keyboard", initialPanel = panel)
        val stage = when (screen) {
            "keypad", "adjusted" -> LoadStep.KEYPAD
            "plates", "removed", "added", "split" -> LoadStep.PLATES
            "settings", "paired", "filtered" -> LoadStep.SETTINGS
            else -> null
        }
        if (stage != null) {
            val target = when (screen) {
                "removed" -> 25.0
                "keypad", "plates" -> 50.0
                else -> 30.0
            }
            LoadSheet(target, true, stage, if (screen in listOf("paired", "filtered", "split", "adjusted")) 2 else 1,
                if (screen in listOf("filtered", "split", "adjusted")) plateSizes - 1.25 else plateSizes,
                { vm.updateSet(0, 2, weightKg = it); screen = "second" }, { screen = "second" })
        }
    }
}

private fun editorCheckpoint(route: String): Pair<Routine, RoutineEditorStart>? {
    if (route !in setOf("fullworkout", "exerciseoptions", "linked", "linkedmenu", "unlink", "superset",
            "supersetpicked", "supersetcreated", "addmenu", "addlibrary", "lunge", "lungepicked", "lungeadded", "groups",
            "groupspicked", "groupresults", "equipmentresults", "replace", "replacepicked", "replaced",
            "reorder", "reordered", "swapped")) return null
    val base = reviewFullBody()
    val items = base.exercises
    val order = items.indices.toList()
    val muscles = setOf(Muscle.ABS, Muscle.ADDUCTORS, Muscle.BICEPS)
    val routine = base.copy(exercises = when (route) {
        "linked", "linkedmenu", "unlink" -> items.mapIndexed { i, ex -> if (i < 2) ex.copy(supersetId = 1) else ex }
        "swapped" -> items.moveExercise(0, 1)
        "lungeadded" -> items + RoutineExercise("lunge", 3, 8, 120)
        "replaced" -> listOf(items.first().replacingWith(requireNotNull(ExerciseLibrary.find("ab_wheel_rollout")))) + items.drop(1)
        else -> items
    })
    val picker = when (route) {
        "addlibrary", "replace" -> ExercisePickerStart()
        "replacepicked" -> ExercisePickerStart("Ab Wheel", listOf("ab_wheel_rollout"))
        "lunge" -> ExercisePickerStart("Lunge")
        "lungepicked" -> ExercisePickerStart("Lunge", listOf("lunge"))
        "groups" -> ExercisePickerStart(openMuscles = true)
        "groupspicked" -> ExercisePickerStart(filters = ExerciseFilters(muscles = muscles), openMuscles = true)
        "groupresults" -> ExercisePickerStart(filters = ExerciseFilters(muscles = muscles))
        "equipmentresults" -> ExercisePickerStart(filters = ExerciseFilters(
            muscles = muscles, equipment = setOf(Equipment.BAND, Equipment.BARBELL, Equipment.BODYWEIGHT)))
        else -> null
    }
    return routine to RoutineEditorStart(
        exerciseOptions = route == "exerciseoptions" || route == "linkedmenu",
        addOptions = route == "addmenu", picker = picker,
        replacing = route == "replace" || route == "replacepicked",
        order = when (route) { "reorder" -> order; "reordered" -> order.moveExercise(0, 1); else -> null },
        linking = route in listOf("unlink", "superset", "supersetpicked"),
        peers = if (route == "supersetpicked") setOf(1) else null,
        createSuperset = route == "supersetcreated",
    )
}

@Composable
private fun ReviewTemplates(route: String, close: () -> Unit) {
    var routines by remember {
        val full = reviewFullBody()
        val initial = listOf(full, Routine(1L, "Lower Body", full.exercises.subList(1, 4)))
        mutableStateOf(if (route == "duplicated") listOf(full.copy(id = 3L, name = full.copyName(initial))) + initial else initial)
    }
    var editing by remember { mutableStateOf<Routine?>(null) }
    var menu by remember { mutableStateOf(if (route == "templatemenu") 2L else null) }
    editing?.let { current ->
        RoutineEditor(current, { editing = null }, { name, exercises ->
            routines = listOf(current.copy(name = name, exercises = exercises)) + routines.filterNot { it.id == current.id }
        }, null)
        return
    }
    fun nextId() = (routines.maxOfOrNull { it.id } ?: 0L) + 1
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(horizontal = 16.dp)) {
        ScreenHeader("Templates", close)
        LazyColumn(contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            routineRows(routines, { close() }, { editing = it ?: Routine(nextId(), "", emptyList()) },
                RoutineActions(
                    edit = { menu = null; editing = it },
                    duplicate = { menu = null; routines = listOf(it.copy(id = nextId(), name = it.copyName(routines))) + routines },
                    delete = { target -> menu = null; routines = routines.filterNot { it.id == target.id } },
                    menuId = menu,
                ), preview = true)
        }
    }
}

/** Bundled exercise artwork and deterministic sample matches. No camera, provider or account access. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ReviewImport(route: String, close: () -> Unit) {
    val routine = remember { reviewFullBody().let { it.copy(exercises = it.exercises.take(2)) } }
    var state by remember { mutableStateOf(route) }
    var exercises by remember { mutableStateOf(listOf(RoutineExercise("cable_crossover", 3, 12), RoutineExercise("plank", 2, 45))) }
    val imported = state == "imported"
    key(imported) {
        RoutineEditor(routine, close, { _, _ -> }, null,
            start = RoutineEditorStart(added = if (imported) exercises else emptyList()))
    }
    if (state != "closed" && !imported) {
        val lookup = remember { ExerciseLookup() }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        var image by remember { mutableStateOf(android.graphics.BitmapFactory.decodeResource(context.resources,
            dev.watchtracker.R.drawable.art_workout)?.asImageBitmap()) }
        var text by remember { mutableStateOf("Cable crossover and plank") }
        val matches = remember { exercises }
        fun search(hold: Boolean) {
            lookup.start(scope, read = {
                if (hold) kotlinx.coroutines.awaitCancellation()
                matches
            }, matches = { exercises = it; state = "matches" }, failure = { state = "input" })
        }
        LaunchedEffect(Unit) { if (route == "finding") search(true) }
        dev.watchtracker.ui.components.OpenHealthBottomSheet(
            onDismissRequest = { lookup.cancel(); state = "closed" }, containerColor = Palette.background,
            sheetState = dev.watchtracker.ui.components.rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    lookup.active -> ExerciseImportProgress(image, lookup::cancel)
                    state == "matches" -> ExerciseImportReview(exercises, { i ->
                        exercises = exercises.filterIndexed { j, _ -> j != i }
                        if (exercises.isEmpty()) state = "input"
                    }, { state = "imported" }, { state = "input" })
                    else -> ExerciseImportFields(image, text, false, null, { text = it }, { image = null },
                        null, null) { search(false) }
                }
            }
        }
    }
}
