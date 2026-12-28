package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.theme.Palette

/** Synthetic templates and settings only. Never consult personal routines or transfer data. */
@Composable
internal fun TemplateOptionsReview(route: String, close: () -> Unit) {
    CompositionLocalProvider(LocalManualActivityPreview provides true) {
        if (route.startsWith("templateexclude") || route == "templateadvanced") {
            val checked = ExerciseLibrary.builtIns.sortedBy { it.name }.take(3).map { it.id }
            val setup = TemplateSetup(TrainingLevel.BEGINNER, TrainingSpace.SMALL, TrainingSpace.SMALL.equipment, TemplateGoal.STRENGTH)
            TemplateExclusions(setup, startPicker = route in setOf("templateexclude", "templateexcludechecked"),
                checked = if (route == "templateexcludechecked") checked else emptyList(),
                initialDraft = if (route == "templateexcluded") checked else emptyList(),
                dismiss = close, profile = { _, _ -> close() }, save = { close() })
        } else {
            val shelf = remember(route) {
                RoutineShelf(ids = if (route == "templatepinned") listOf(1L) else emptyList(),
                    list = route == "templatelist", menu = route == "templateoptions",
                    editing = route == "templatepins" || route == "templatepinadded",
                    initialSelection = if (route == "templatepinadded") listOf(1L) else null)
            }
            var routines by remember {
                mutableStateOf(listOf(TrainingSplit.LEGS, TrainingSplit.UPPER, TrainingSplit.FULL).mapIndexed { i, split ->
                    Routine(i + 1L, listOf("Leg day strength", "Upper body strength", "Full body workout")[i],
                        QuickPlans.build(split, 60, null).asRoutine())
                })
            }
            LazyColumn(Modifier.fillMaxSize().background(Palette.background).windowInsetsPadding(WindowInsets.safeDrawing),
                contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { ScreenHeader("Fitness", close, "Last 30 days") }
                routineRows(routines, { close() }, { close() }, RoutineActions(
                    edit = { close() }, duplicate = { r ->
                        routines = routines + r.copy(id = (routines.maxOfOrNull { it.id } ?: 0L) + 1L, name = r.copyName(routines))
                    }, delete = { r -> routines = routines - r }, shelf = shelf), preview = true)
            }
        }
    }
}
