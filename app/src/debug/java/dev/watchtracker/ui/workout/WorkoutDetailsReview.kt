package dev.watchtracker.ui.workout

import androidx.compose.runtime.*
import dev.watchtracker.domain.workout.*

/** The production controls, with in-memory drafts and no access to the personal exercise catalog. */
@Composable
internal fun WorkoutDetailsReview(route: String, close: () -> Unit) {
    CompositionLocalProvider(LocalManualActivityPreview provides true) {
        when {
            route.startsWith("distance") -> DistanceUnitsSheet(
                preview = true, close = close,
                initial = if (route == "distancepending") DistanceUnit.MILES else null,
                picker = when (route) {
                    "distancekm" -> DistanceUnit.KM
                    "distancemi" -> DistanceUnit.MILES
                    else -> null
                },
            )
            route.startsWith("duration") || route.startsWith("restset") -> {
                var routine by remember(route) {
                    val base = reviewFullBody()
                    val timed = route != "durationchanged"
                    val circles = base.exercises.first().copy(exerciseId = ExerciseLibrary.withDuration("arm_circles", timed))
                        .withTargets(List(2) { SetTarget(1.0, if (timed) 30 else 10, SetType.WARM_UP) })
                    val press = RoutineExercise("leg_press", 3, 8, restSec = 180, weightKg = 40.0)
                        .withTargets(listOf(SetTarget(40.0, 8, restSec = if (route == "restsetsaved") 300 else null),
                            SetTarget(45.0, 8), SetTarget(50.0, 8)))
                    val first = if (route.startsWith("restset")) press else circles
                    mutableStateOf(base.copy(exercises = listOf(first) + base.exercises.drop(1)))
                }
                var editing by remember(route) { mutableStateOf(true) }
                var showLive by remember(route) { mutableStateOf(false) }
                when {
                    showLive -> WorkoutReview("warmup", close)
                    editing -> RoutineEditor(routine, { editing = false },
                        { name, items -> routine = routine.copy(name = name, exercises = items) }, null,
                        start = RoutineEditorStart(entry = when (route) {
                            "restsetedit" -> SetEntry(TargetKind.REST)
                            "restsetfive" -> SetEntry(TargetKind.REST, initial = "500")
                            "durationinput" -> SetEntry(TargetKind.DURATION, initial = "")
                            "durationreps" -> SetEntry(TargetKind.DURATION, initial = "10", startKind = TargetKind.REPS)
                            else -> null
                        }))
                    else -> RoutinePreview(routine, close, { editing = true }) { showLive = true }
                }
            }
            route == "generatedpreview" -> WorkoutReview("fulltemplate", close)
            else -> {
                var exercise by remember(route) {
                    mutableStateOf(if (route == "customremoved") null else Exercise(
                        "custom:review", "Dumbbell Bicep Curl", Muscle.BICEPS, listOf(Muscle.FOREARMS),
                        Equipment.DUMBBELL, Pattern.COMPOUND, Measure.WEIGHT_REPS, 2,
                    ))
                }
                var create by remember { mutableStateOf(false) }
                LibraryScreen("Library", close, exercise, { create = true },
                    initialPanel = when (route) {
                        "customabout" -> ManageExercise.INFO
                        "customedit" -> ManageExercise.EDIT
                        "customremove" -> ManageExercise.REMOVE
                        else -> null
                    },
                    initialNotice = if (route == "customremoved") "Dumbbell Bicep Curl deleted" else null,
                ) { close() }
                if (create) CustomExerciseSheet("", { create = false }, sample = "custom") {
                    exercise = it.copy(id = "custom:added")
                    create = false
                }
            }
        }
    }
}
