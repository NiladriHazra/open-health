package dev.watchtracker.ui.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import dev.watchtracker.domain.workout.*

/** Starts the real wizard at a review checkpoint without loading or updating saved answers. */
@Composable
internal fun TemplateBuilderReview(route: String, close: () -> Unit) {
    if (route == "generating") {
        WorkoutTransition(saving = false)
        return
    }
    val step = when (route) {
        "level", "beginner" -> BuilderStep.LEVEL
        "space", "small" -> BuilderStep.SPACE
        "equipment", "smith" -> BuilderStep.EQUIPMENT
        "goal", "strength" -> BuilderStep.GOAL
        "method", "guided" -> BuilderStep.METHOD
        "time", "long" -> BuilderStep.TIME
        "muscles" -> BuilderStep.MUSCLES
        else -> BuilderStep.EFFORT
    }
    val space = TrainingSpace.SMALL.takeIf { step > BuilderStep.SPACE || route == "small" }
    val equipment = space?.equipment.orEmpty() + when {
        step > BuilderStep.EQUIPMENT || route == "smith" -> setOf(Equipment.EZ_BAR, Equipment.SMITH)
        step == BuilderStep.EQUIPMENT -> setOf(Equipment.EZ_BAR)
        else -> emptySet()
    }
    val start = BuilderStart(
        step, TrainingLevel.BEGINNER.takeUnless { route == "level" }, space, equipment,
        TemplateGoal.STRENGTH.takeIf { step > BuilderStep.GOAL || route == "strength" },
        true.takeIf { step > BuilderStep.METHOD || route == "guided" },
        minutes = if (step > BuilderStep.TIME || route == "long") 90 else 30,
        editing = route == "draft",
    )
    CompositionLocalProvider(LocalManualActivityPreview provides true) {
        val manual = remember { mutableStateOf(false) }
        if (manual.value) RoutineEditor(null, close, { _, _ -> }, null)
        else TemplateWizard(start, {}, close, freeform = {
            LaunchedEffect(Unit) { manual.value = true }
        }) { _, _ -> close() }
    }
}
