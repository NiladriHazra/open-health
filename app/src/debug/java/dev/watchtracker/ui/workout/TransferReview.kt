package dev.watchtracker.ui.workout

import androidx.compose.runtime.*
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.SetTarget
import dev.watchtracker.domain.workout.SetType

/** Sample-only watches. No Play Services, saved routines, or watch receipts are read or written. */
@Composable
internal fun TransferReview(section: String, close: () -> Unit) = key(section) {
    CompositionLocalProvider(LocalManualActivityPreview provides true) {
        if (section in listOf("DISCONNECTED", "CONNECTED", "CONFIRMED", "MULTIPLE")) {
            val watches = when (section) {
                "DISCONNECTED" -> emptyList()
                "MULTIPLE" -> listOf(TransferWatch("one", "Galaxy Watch"), TransferWatch("two", "Pixel Watch"))
                else -> listOf(TransferWatch("one", "Galaxy Watch"))
            }
            var selected by remember { mutableStateOf(watches.singleOrNull()?.id) }
            var receipts by remember {
                mutableStateOf<Map<String, Long>>(if (section == "CONFIRMED") mapOf("one" to System.currentTimeMillis()) else emptyMap())
            }
            val last = selected?.let { receipts[it] } ?: 0L
            TemplateOptionsReview("templatelist", close)
            TransferSheet(watches, selected, routineCount = 3, last = last, loading = false, busy = false,
                needsRefresh = false, message = if (last > 0) "Simulated confirmation · No routines were sent." else null,
                sample = true, close = close, choose = { selected = it }, refresh = {},
                send = { selected?.let { receipts = receipts + (it to System.currentTimeMillis()) } })
        } else {
            val reps = section == "REPS" || section == "REST_OFF"
            val routine = remember {
                val first = RoutineExercise(if (reps) "leg_press" else "plank", 2, if (reps) 8 else 30,
                    restSec = if (section == "REST_OFF") 0 else 120).withTargets(List(2) { index ->
                    SetTarget(if (reps) 40.0 else 0.0, if (reps) 8 else 30, if (index == 0) SetType.WARM_UP else SetType.NORMAL)
                })
                val completed = if (section == "WEIGHT_SAVED") first.changeTarget(SetEntry(TargetKind.WEIGHT, next = true), 1.0) else first
                Routine(1, "Full body workout", listOf(completed, RoutineExercise("bodyweight_squat", 2, 10),
                    RoutineExercise("barbell_bench_press", 3, 8, 120, 20.0)))
            }
            val entry = when (section) {
                "WEIGHT_ENTRY", "WEIGHT_NEXT" -> SetEntry(TargetKind.WEIGHT, next = section == "WEIGHT_NEXT", initial = "1")
                "WEIGHT_LB" -> SetEntry(TargetKind.WEIGHT, pounds = true, initial = "2.2")
                "DURATION" -> SetEntry(TargetKind.DURATION)
                "REPS" -> SetEntry(TargetKind.REPS)
                else -> null
            }
            RoutineEditor(routine, close, { _, _ -> close() }, null, showTypePicker = section == "SET_TYPE",
                start = RoutineEditorStart(entry = entry))
        }
    }
}
