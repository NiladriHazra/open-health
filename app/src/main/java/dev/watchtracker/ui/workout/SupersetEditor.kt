package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.domain.workout.RoutineExercise

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.theme.Palette

internal data class LinkOption(val exerciseId: String, val sets: Int, val group: Int?)

/** A notice belongs to one committed change in the editor, never to a preset or a dismissed sheet. */
internal class WorkoutNotice(val title: String, val unlinked: Boolean = false, val added: Boolean = false)

internal fun exercisesAdded(items: List<RoutineExercise>): WorkoutNotice {
    val name = items.singleOrNull()?.let { ExerciseLibrary.find(it.exerciseId)?.name }
    return WorkoutNotice(if (name != null) "$name added" else "${items.size} exercises added", added = true)
}

internal fun supersetNotice(anchor: Int, before: List<Int?>, after: List<Int?>): WorkoutNotice? {
    if (before == after || anchor !in before.indices || anchor !in after.indices) return null
    val old = before[anchor]
    val group = after[anchor]
    val previousSize = if (old == null) 0 else before.count { it == old }
    val size = if (group == null) 0 else after.count { it == group }
    val title = when {
        previousSize > 1 && size == 0 -> if (previousSize > 2) "Circuit unlinked" else "Superset unlinked"
        size < 2 -> return null
        old == null -> if (size > 2) "New circuit created" else "New superset created"
        else -> if (size > 2) "Circuit updated" else "Superset updated"
    }
    return WorkoutNotice(title, group == null)
}

@Composable
internal fun WorkoutBanner(notice: WorkoutNotice?, modifier: Modifier, dismiss: () -> Unit) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(2800L, containsIcons = true,
                containsText = true, containsControls = true) ?: 2800L)
            dismiss()
        }
    }
    AnimatedContent(notice, modifier = modifier.windowInsetsPadding(
        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .padding(horizontal = 16.dp).padding(top = 8.dp).widthIn(max = 460.dp),
        transitionSpec = {
            (fadeIn(tween(150)) + slideInVertically(tween(230)) { -it / 2 }) togetherWith
                (fadeOut(tween(140)) + slideOutVertically(tween(170)) { -it / 2 })
        }, label = "Workout feedback") { message ->
        if (message != null) {
            val shape = dev.watchtracker.ui.components.CardShape
            Row(Modifier.fillMaxWidth().cardSurface(shape)
                .border(1.dp, Palette.hairline, shape)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clickable(role = Role.Button, onClickLabel = "Dismiss", onClick = dismiss)
                .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(message.title, Modifier.weight(1f), color = Palette.textPrimary, style = headingStyle(16.sp))
                Spacer(Modifier.width(12.dp))
                Icon(when { message.added -> Icons.Filled.Check; message.unlinked -> Icons.Outlined.LinkOff; else -> Icons.Outlined.Link }, null,
                    Modifier.size(22.dp), tint = if (message.unlinked) Palette.textSecondary else Palette.accent)
            }
        }
    }
}

/** Stable slot indices allow two copies of the same exercise in one circuit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SupersetEditor(anchor: Int, options: List<LinkOption>, onDismiss: () -> Unit, initialPeers: Set<Int>? = null, onApply: (Set<Int>) -> Unit) {
    val source = options.getOrNull(anchor) ?: return
    val editing = source.group != null
    val candidates = remember(anchor, options) { options.indices.filter { it != anchor } }
    val original = remember(anchor, options) { candidates.filterTo(mutableSetOf()) { editing && options[it].group == source.group } }
    var selected by remember(anchor, options) { mutableStateOf<Set<Int>>(initialPeers ?: original) }
    val title = if (editing) "Edit superset/circuit" else "Create superset/circuit"
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onDismiss, size = 48.dp)
                Text(title, Modifier.weight(1f), textAlign = TextAlign.Center, style = headingStyle(17.sp), color = Palette.textPrimary)
                Spacer(Modifier.width(48.dp))
            }
            val name = ExerciseLibrary.find(source.exerciseId)?.name ?: source.exerciseId
            LazyColumn(Modifier.weight(1f)) {
                item {
                    Text("Rest after one set of $name and each linked exercise.",
                        Modifier.padding(top = 8.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                items(candidates, key = { it }) { index ->
                    val option = options[index]
                    val ex = ExerciseLibrary.find(option.exerciseId)
                    val available = option.group == null || option.group == source.group
                    val checked = index in selected
                    GroupRow(index == candidates.first(), index == candidates.last(), inset = 64.dp) {
                        Row(Modifier.fillMaxWidth().toggleable(checked, enabled = available, role = Role.Checkbox) {
                            selected = if (it) selected + index else selected - index
                        }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            ExerciseThumb(ex, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(ex?.name ?: option.exerciseId, style = headingStyle(16.sp), color = if (available) Palette.textPrimary else Palette.textMuted)
                                Text(
                                    if (available) listOfNotNull(ex?.equipmentLabel, if (option.sets == 1) "1 set" else "${option.sets} sets").joinToString(" · ")
                                    else "Already in group ${option.group}",
                                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Checkbox(checked, onCheckedChange = null, enabled = available)
                        }
                    }
                }
            }
            if (editing) {
                Box(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(Palette.surfaceHigh).clickable(role = Role.Button) { onApply(emptySet()) }
                    .heightIn(min = 48.dp).padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text("Unlink", style = headingStyle(16.sp), color = Palette.critical)
                }
            }
            BigButton(if (editing) "Save" else "Create", { onApply(selected) }, Modifier.padding(vertical = 10.dp), enabled = selected.isNotEmpty() && selected != original)
        }
    }
}

@Composable
internal fun GroupActions(
    group: Int?, count: Int, onEdit: (() -> Unit)?, onUnlink: () -> Unit, onAddSet: (() -> Unit)? = null,
) {
    if (onEdit == null && group == null && onAddSet == null) return
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable fun action(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, click: () -> Unit) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = click).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp), tint = Palette.textSecondary)
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            }
        }
        // A linked routine card has its edit shortcut on the exercise thumbnail.
        if (onEdit != null && (group == null || onAddSet == null)) {
            val label = when {
                group == null -> "Superset"
                count > 2 -> "Circuit $group"
                else -> "Superset $group"
            }
            action(label, Icons.Outlined.Link, onEdit)
        }
        if (group != null) action("Unlink", Icons.Outlined.LinkOff, onUnlink)
        if (onAddSet != null) action("Add set", Icons.Filled.Add, onAddSet)
    }
}
