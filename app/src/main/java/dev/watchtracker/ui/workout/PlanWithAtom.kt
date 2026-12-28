package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.filled.Bookmark
import dev.watchtracker.ui.components.fadingEdges
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.MuscleGroup
import dev.watchtracker.domain.workout.TrainingSplit
import dev.watchtracker.domain.workout.WorkoutPlan
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette

private fun groupTheme(group: MuscleGroup?): CardTheme = when (group) {
    MuscleGroup.CHEST -> CardThemes.stress
    MuscleGroup.BACK -> CardThemes.strain
    MuscleGroup.SHOULDERS -> CardThemes.goals
    MuscleGroup.ARMS -> CardThemes.health
    MuscleGroup.LEGS -> CardThemes.recovery
    MuscleGroup.CORE -> CardThemes.sleep
    else -> CardThemes.atom
}

private val Coral = androidx.compose.ui.graphics.Color(0xFFFF7A6B)

/** Muscle names and numbers in Atom's summary, set bold and coloured. */
@Composable
private fun highlighted(text: String): androidx.compose.ui.text.AnnotatedString {
    val muscles = remember {
        dev.watchtracker.domain.workout.Muscle.entries.map { it.label.lowercase() }.toSet() +
            setOf("quads", "hamstrings", "glutes", "calves", "chest", "back", "lats", "shoulders", "delts", "biceps", "triceps", "core", "legs", "arms", "abs")
    }
    val strong = Palette.textPrimary
    return androidx.compose.ui.text.buildAnnotatedString {
        Regex("[A-Za-z]+|\\d+[%x]?|[^A-Za-z\\d]+").findAll(text).forEach { m ->
            val word = m.value
            when {
                word.lowercase() in muscles -> withStyle(androidx.compose.ui.text.SpanStyle(color = Coral, fontWeight = FontWeight.SemiBold)) { append(word) }
                word.first().isDigit() || word.lowercase() in setOf("compound", "isolation") ->
                    withStyle(androidx.compose.ui.text.SpanStyle(color = strong, fontWeight = FontWeight.SemiBold)) { append(word) }
                else -> append(word)
            }
        }
    }
}

/**
 * The top of the Strength tab: describe a session in Atom's composer or tap an illustrated quick
 * pick, choose how long you have, and Atom builds it around your recovery and recent days.
 */
@Composable
internal fun PlanWithAtomCard(
    loading: Boolean,
    writing: Set<String>,
    error: String?,
    saved: List<dev.watchtracker.data.workout.SavedPlan>,
    onPlan: (request: String, minutes: Int) -> Unit,
    onOpenSaved: (dev.watchtracker.data.workout.SavedPlan) -> Unit,
    onStartEmpty: () -> Unit,
    onBrowse: () -> Unit,
) {
    var custom by remember { mutableStateOf("") }
    var minutesIndex by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(2) }
    val durations = listOf(30, 45, 60, 90)
    val minutes = durations[minutesIndex]
    val savedKeys = saved.map { it.key }.toSet()
    val shape = dev.watchtracker.ui.components.CardShape
    Column(Modifier.fillMaxWidth().cardSurface(shape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Atom(size = 34.dp, color = AtomColor.SKY, expression = if (loading) AtomExpression.THINKING else AtomExpression.HAPPY, motion = if (loading) AtomMotion.TYPING else AtomMotion.IDLE, appear = false)
            Spacer(Modifier.width(10.dp))
            androidx.compose.animation.AnimatedContent(loading, label = "planTitle") { busy ->
                Text(if (busy) "Building your session" else "Plan today's session", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1)
            }
        }
        Spacer(Modifier.height(14.dp))
        val composerShape = RoundedCornerShape(24.dp)
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(composerShape).background(Palette.surfaceHigh).hairline(composerShape).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (custom.isEmpty()) Text("Describe it, like chest and shoulders", style = MaterialTheme.typography.bodyMedium, color = Palette.textMuted, maxLines = 1)
                BasicTextField(custom, { custom = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.textPrimary), cursorBrush = SolidColor(Palette.textPrimary))
            }
            val ready = custom.isNotBlank()
            val sendBg by androidx.compose.animation.animateColorAsState(if (ready) Palette.textPrimary else Palette.surface, label = "send")
            val customBusy = dev.watchtracker.data.workout.PlanCache.key(custom.trim(), minutes) in writing
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(sendBg).clickable(enabled = ready, role = Role.Button) { onPlan(custom.trim(), minutes) }.pressSquish(),
                contentAlignment = Alignment.Center,
            ) {
                if (customBusy) ActivityIndicator(Modifier.size(18.dp), color = Palette.textPrimary)
                else Icon(Icons.AutoMirrored.Filled.ArrowForward, "Plan it", tint = if (ready) Palette.background else Palette.textMuted, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        // Runs to the card's edges so tiles slide out of view instead of being cut at the padding.
        androidx.compose.foundation.lazy.LazyRow(
            Modifier.layout { measurable, constraints ->
                val extra = 32.dp.roundToPx()
                val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = constraints.minWidth + extra))
                layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
            },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(TrainingSplit.entries.size) { i ->
                val split = TrainingSplit.entries[i]
                val busy = dev.watchtracker.data.workout.PlanCache.key(split.ask, minutes) in writing
                // A plan already written opens as it is; only unwritten ones wait for Atom.
                val ready = dev.watchtracker.data.workout.PlanCache.key(split.ask, minutes) in savedKeys
                val tileShape = RoundedCornerShape(18.dp)
                Column(
                    Modifier
                        .width(96.dp)
                        .clip(tileShape)
                        .background(Palette.surfaceHigh)
                        .hairline(tileShape)
                        .clickable(role = Role.Button) { onPlan(split.ask, minutes) }
                        .pressSquish()
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(80.dp).clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color.White), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(dev.watchtracker.R.drawable.ic_exercise), null, Modifier.padding(6.dp).graphicsLayer { alpha = if (busy) 0.4f else 1f })
                        if (busy) ActivityIndicator(Modifier.size(28.dp), color = Coral)
                        if (ready && !busy) Box(
                            Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).clip(CircleShape).background(Palette.good),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Check, "Plan ready", Modifier.size(13.dp), tint = androidx.compose.ui.graphics.Color.White) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(split.label, style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary, maxLines = 2, minLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Time you have", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(6.dp))
        dev.watchtracker.ui.components.PillTabs(durations.map { "$it min" }, minutesIndex, { minutesIndex = it })
        // Plans typed in your own words stay here once written, until you delete them.
        val typed = saved.filter { sp -> TrainingSplit.entries.none { dev.watchtracker.data.workout.PlanCache.key(it.ask, sp.minutes) == sp.key } }.take(6)
        if (typed.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Your plans", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            Spacer(Modifier.height(6.dp))
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(typed.size) { i ->
                    val sp = typed[i]
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Palette.surfaceHigh).hairline(RoundedCornerShape(50))
                            .clickable(role = Role.Button) { onOpenSaved(sp) }.pressSquish().padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExerciseThumb(ExerciseLibrary.find(sp.plan.exercises.first().exerciseId), 28.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(sp.plan.name, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
                        Text("  ${sp.minutes} min", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(error != null) {
            Text(error.orEmpty(), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = Palette.critical, maxLines = 2)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Log freely", Icons.Filled.PlayArrow, Modifier.weight(1f), onStartEmpty)
            SecondaryButton("Exercises", Icons.Filled.Search, Modifier.weight(1f), onBrowse)
        }
    }
}

@Composable
private fun SecondaryButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) =
    GlassCapsule(onClick, modifier, minHeight = 46.dp) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(label)
    }

/** Atom's session: title and stat chips, Atom's take with highlights, illustrated exercises, then Start. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanSheet(
    plan: WorkoutPlan,
    savedPlan: dev.watchtracker.data.workout.SavedPlan?,
    isTemplate: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onStart: () -> Unit,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit,
) {
    var saved by remember(plan) { mutableStateOf(false) }
    // Rough session length: about 40 s per working set plus the planned rest.
    val minutes = kotlin.math.ceil(plan.exercises.sumOf { it.sets * (40 + it.restSec) } / 60.0).toInt()
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            // The title gets the full width; Save is a small bookmark at its top right, so long
            // plan names stay on one line instead of wrapping around a pill.
            val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    plan.name, Modifier.weight(1f).padding(top = 2.dp),
                    style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp, lineHeight = 30.sp),
                    color = Palette.textPrimary, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(10.dp))
                val done = saved || isTemplate
                val fill by androidx.compose.animation.animateColorAsState(if (done) Palette.good.copy(alpha = 0.16f) else Palette.surfaceHigh, label = "saveBg")
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(fill).hairline(CircleShape)
                        .clickable(enabled = !done, role = Role.Button, onClickLabel = "Save as template") {
                            saved = true; onSave(); haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                        }.pressSquish(),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.animation.Crossfade(done, label = "saveIcon") { on ->
                        Icon(
                            if (on) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            if (on) "Template saved" else "Save as template",
                            Modifier.size(20.dp), tint = if (on) Palette.good else Palette.textPrimary,
                        )
                    }
                }
            }
            if (savedPlan != null) {
                val at = java.time.Instant.ofEpochMilli(savedPlan.createdAt).atZone(java.time.ZoneId.systemDefault())
                Text(
                    "Written ${java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", java.util.Locale.US).format(at)}" +
                        (savedPlan.recovery?.let { " for $it% recovery" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip("${plan.exercises.size}", "exercises")
                StatChip("${plan.totalSets}", "sets")
                StatChip("~$minutes", "min")
            }
            Spacer(Modifier.height(4.dp))
            // Atom's take and the exercises scroll together, melting at the edges, never cut.
            val scroll = rememberScrollState()
            Column(
                Modifier.heightIn(max = 460.dp).fadingEdges(scroll).verticalScroll(scroll).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (plan.summary.isNotBlank()) {
                    val cardShape = RoundedCornerShape(18.dp)
                    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).cardSurface(cardShape).padding(14.dp), verticalAlignment = Alignment.Top) {
                        Atom(size = 24.dp, color = AtomColor.SKY, appear = false)
                        Spacer(Modifier.width(10.dp))
                        Text(highlighted(plan.summary), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                }
                plan.exercises.forEach { p ->
                    val ex = ExerciseLibrary.find(p.exerciseId)
                    val rowShape = RoundedCornerShape(18.dp)
                    Row(Modifier.fillMaxWidth().cardSurface(rowShape).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ExerciseThumb(ex, 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ex?.name ?: p.exerciseId, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${p.sets} × ${p.reps}", style = MaterialTheme.typography.labelLarge, color = Coral)
                                Text("  ·  ${ex?.equipment?.label ?: ""}  ·  ${p.restSec}s rest", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                            }
                            if (p.cue.isNotBlank()) Text(p.cue, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, maxLines = 2)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // The plan stays as written; these are the only ways it changes.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton("New plan", Icons.Filled.Refresh, Modifier.weight(1f), onRegenerate)
                HoldToConfirmButton("Hold to delete", onDelete, Modifier.weight(1f), height = 46.dp, radius = 23.dp)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(Palette.textPrimary).clickable(role = Role.Button, onClick = onStart).pressSquish(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Palette.background)
                Spacer(Modifier.width(8.dp))
                Text("Start", style = MaterialTheme.typography.titleMedium, color = Palette.background)
            }
        }
    }
}

@Composable
private fun StatChip(value: String, label: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Palette.surface).hairline(RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
        Text(" $label", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}

// A cached Atom answer is not yet a user-saved workout template.
internal fun WorkoutPlan.isTemplateIn(routines: List<dev.watchtracker.domain.workout.Routine>): Boolean {
    val items = asRoutine()
    return routines.any { it.name == name && it.exercises == items }
}
