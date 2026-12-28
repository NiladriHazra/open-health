package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.AiState
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.Routine
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.buddies.BuddyActions
import dev.watchtracker.ui.buddies.CheckInSheet
import dev.watchtracker.ui.buddies.CheckInStart
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.WorkoutViewModel
import dev.watchtracker.ui.workout.isTemplateIn

// Match successful tool receipts only. Never infer a mutation from the model's prose.
private val logged = Regex("""Logged (.+) to (Breakfast|Lunch|Dinner|Snack), ([0-9]+) kcal""")
internal data class LoggedMeal(val foods: String, val meal: String, val kcal: String)
internal fun loggedMeal(action: String): LoggedMeal? = logged.matchEntire(action)?.destructured?.let { (foods, meal, kcal) ->
    LoggedMeal(foods, meal, kcal)
}

internal fun checkInForReceipt(action: String, routines: List<Routine>) =
    routines.singleOrNull { action == "Routine: ${it.describe()}, ${it.task.take(60)}" }

private val fullBody = Regex("""\bfull[- ]body\b""", RegexOption.IGNORE_CASE)
private val workout = Regex("""\b(?:workout|routine|session)\b""", RegexOption.IGNORE_CASE)
private val duration = Regex("""\b([0-9]{1,3})[ -]?(?:mins?|minutes?)\b""", RegexOption.IGNORE_CASE)
internal fun fullBodyMinutes(request: String): Int? {
    if (!fullBody.containsMatchIn(request) || !workout.containsMatchIn(request)) return null
    return duration.find(request)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 20..120 }
}

@Composable
internal fun ReplyReceipts(
    actions: List<String>, ai: AiState, author: Buddy?, controls: BuddyActions?, tint: Color,
) {
    val preview = isAtomPreview()
    val routines = author?.routines.orEmpty()
    val cards = remember(actions, routines) {
        actions.map { action -> checkInForReceipt(action, routines) to loggedMeal(action) }
    }
    if (cards.all { it.first == null && it.second == null }) {
        ActionList(actions)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEachIndexed { i, (routine, meal) ->
            when {
                routine != null && author != null && controls != null -> key(routine.id) {
                    var open by remember { mutableStateOf(false) }
                    Receipt(Icons.Outlined.Event, tint, routine.title,
                        if (routine.enabled) routine.describe() else "Paused · ${routine.describe()}",
                        "Edit check-in", { open = true })
                    if (open) CheckInSheet(ai.buddies, ai.consent, author.id, controls::saveBuddy,
                        persistSort = !preview, start = CheckInStart(draft = routine), close = { open = false })
                }
                meal != null -> Receipt(Icons.Outlined.Restaurant, tint, "${meal.meal} logged · ${meal.kcal} kcal", meal.foods)
                else -> ActionList(listOf(actions[i]))
            }
        }
    }
}

/** An optional local template, separate from the generated answer. Only Save writes a routine. */
@Composable
internal fun WorkoutSuggestion(minutes: Int, recovery: Int?, tint: Color) {
    val app = LocalContext.current.applicationContext as Application
    val preview = isAtomPreview()
    val plan = remember(minutes, recovery, preview, app) {
        val excluded = if (preview) emptySet() else TemplateSetup.decode(
            app.getSharedPreferences("workout_template", 0).getString("setup", null))?.excluded.orEmpty()
        QuickPlans.build(TrainingSplit.FULL, minutes, recovery, excluded)
    }
    if (plan.exercises.isEmpty()) return
    var open by remember(plan) { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    Receipt(Icons.Outlined.FitnessCenter, tint, "Full body template",
        "${plan.exercises.size} exercises · ${plan.totalSets} sets", "Review template", { open = true })
    if (open) {
        val vm: WorkoutViewModel = if (preview) {
            viewModel(key = "fitness-preview") { WorkoutViewModel(app, preview = true) }
        } else viewModel()
        val routines by vm.routines.collectAsStateWithLifecycle()
        val saved = plan.isTemplateIn(routines)
        TemplateSheet(plan, saved, save = { vm.savePlan(plan) }, close = { open = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(plan: WorkoutPlan, saved: Boolean, save: () -> Unit, close: () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background, contentColor = Palette.textPrimary,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Text(plan.name, style = MaterialTheme.typography.headlineSmall)
            Text("From the Open Health library", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 14.dp)) {
                plan.exercises.forEach { item ->
                    val exercise = ExerciseLibrary.findBuiltIn(item.exerciseId) ?: return@forEach
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(exercise.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.width(12.dp))
                        val unit = if (exercise.measure == Measure.SECONDS) "s" else " reps"
                        Text("${item.sets} × ${item.reps}$unit", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                }
            }
            if (saved) Text("Saved to templates", style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
            PillButton(if (saved) "Done" else "Save template", if (saved) close else save,
                Modifier.ownRow().padding(vertical = 12.dp))
        }
    }
}

@Composable
private fun Receipt(
    icon: ImageVector, tint: Color, title: String, subtitle: String, action: String? = null, click: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    val accent = lerp(tint, Palette.textPrimary, .42f)
    Row(Modifier.fillMaxWidth().cardSurface(shape)
        .then(if (click != null) Modifier.clickable(role = Role.Button, onClickLabel = action, onClick = click) else Modifier)
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(40.dp).background(tint.copy(.15f), RoundedCornerShape(13.dp)).padding(9.dp), tint = accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        if (click != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textSecondary)
    }
}
