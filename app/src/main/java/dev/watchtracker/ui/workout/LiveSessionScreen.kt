package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.scrubbable
import androidx.compose.ui.draw.clipToBounds
import dev.watchtracker.ui.components.pressSquish
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Link
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.ui.graphics.vector.ImageVector
import dev.watchtracker.domain.workout.RoutineExercise
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Watch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.glass.GlassSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration

/**
 * The workout in progress: one card per exercise with set rows (previous, weight, reps, done),
 * a rest timer that starts when a set is ticked, and a running summary at the top.
 */
private val SetGreen = Color(0xFF34C77B)
private val setInk: Color
    @Composable get() = if (Palette.isDark) Color(0xFF71E5AA) else Color(0xFF12623F)
private val FinishRed: Color
    @Composable get() = if (Palette.isDark) Color(0xFFFF9283) else Color(0xFFB44328)

private fun workoutTime(duration: Duration) = clock(duration).padStart(5, '0')
private fun remainingRest(end: Long, now: Long) = workoutTime(Duration.ofMillis((end - now).coerceAtLeast(0L) + 999L))


/**
 * The workout in progress: a big running clock with Finish, illustrated exercise
 * cards whose sets are pill rows (weight, reps, a play or check), rest chips between sets, and a
 * floating bar that always shows what's next with one big button to log it.
 */
@Composable
internal fun LiveSessionScreen(
    live: LiveSession,
    history: List<StrengthSession>,
    vm: WorkoutViewModel,
    onMinimize: () -> Unit,
    onAddExercise: () -> Unit,
    onReplaceExercise: (Int) -> Unit,
    editNameOnOpen: Boolean = false,
    initialPanel: LivePanel? = null,
) {
    BackHandler(enabled = live.reviewAtMs == null, onBack = onMinimize)
    val focus = LocalFocusManager.current
    var editName by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(editNameOnOpen) }
    // Keep synthetic captures stable while real workout timers continue to tick.
    val review = LocalManualActivityPreview.current
    var now by remember(live.pausedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(live.pausedAtMs) {
        if (live.paused || review) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(500)
        }
    }
    val time = live.pausedAtMs ?: now
    var emptyFinish by remember { mutableStateOf(false) }
    val requestFinish: () -> Unit = {
        focus.clearFocus(force = true)
        if (live.doneSets > 0) vm.requestFinish() else emptyFinish = true
    }
    if (emptyFinish) AlertDialog(
        onDismissRequest = { emptyFinish = false },
        title = { Text("No completed sets") },
        text = { Text("Complete at least one set to save this workout, or discard the draft.") },
        confirmButton = { GlassTextButton({ emptyFinish = false }) { Text("Back to workout") } },
        dismissButton = { TextButton({ emptyFinish = false; vm.discard() }, destructive = true) { Text("Discard draft") } })
    val watch = rememberWatchAccess(vm, live, review)
    val cancelFinish = {
        if (!vm.saveState.value.busy) {
            watch.select(null)
            vm.cancelFinish()
        }
    }
    if (live.confirmingFinish) {
        val skipped = live.totalSets - live.doneSets
        AlertDialog(
            onDismissRequest = cancelFinish,
            title = { Text("Finish workout?", color = Palette.textPrimary) },
            text = {
                val count = when {
                    skipped > 0 -> "${live.doneSets} of ${live.totalSets} sets complete. Only checked sets will be saved."
                    live.doneSets == 1 -> "Your set is complete."
                    else -> "All ${live.doneSets} sets are complete."
                }
                Text("$count Review your effort before saving.", color = Palette.textSecondary)
            },
            dismissButton = {
                GlassTextButton(cancelFinish) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(vm::reviewFinish) { Text("End workout") }
            })
    } else if (live.reviewAtMs != null) WorkoutEffortSheet(live, vm, watch, cancelFinish)
    var menu by remember { mutableStateOf(initialPanel == LivePanel.MENU) }
    var watchOpen by remember(live.start) { mutableStateOf(initialPanel == LivePanel.WATCH) }
    if (watchOpen) WatchAccessSheet(watch, review) { watchOpen = false }
    var sourceOpen by remember(live.start) { mutableStateOf(initialPanel == LivePanel.SOURCE) }
    if (sourceOpen) WorkoutSourceSheet(review, watch = watch, close = { sourceOpen = false }) {
        sourceOpen = false
        watchOpen = true
    }
    var settings by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(initialPanel?.takeIf { it == LivePanel.SETTINGS || it == LivePanel.REST || it == LivePanel.CHANGED })
    }
    val controls by vm.controls.collectAsState()
    settings?.let { WorkoutSettings(controls, it, vm::changeControls) { settings = null } }
    var reordering by androidx.compose.runtime.saveable.rememberSaveable(live.start) { mutableStateOf(false) }
    if (reordering && live.exercises.size > 1) {
        val rows = remember(live.exercises) {
            live.exercises.map { RoutineExercise(it.exerciseId, it.sets.size, it.targetReps, it.restSec, supersetId = it.supersetId) }
        }
        RoutineReorder(rows, initial = null, dismiss = { reordering = false }) { order ->
            vm.reorderExercises(order)
            reordering = false
        }
    }
    var discarding by remember { mutableStateOf(false) }
    val next = remember(live) { live.nextSet() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val longSession = live.exercises.size > 5
    val activeGroup = next?.let { live.exercises[it.first].supersetId }
    // Keep the previous card steady when the timer expires, even during a set edit.
    val previous = remember(live.start, next, live.doneSets, live.exercises.size) { live.restOwner?.first }
    var expanded by rememberSaveable(live.start, longSession) { mutableStateOf(emptyList<String>()) }
    val upcoming = remember(live.exercises, next?.first) { live.upcomingExercise(next?.first) }
    var hideUpcoming by rememberSaveable(live.start, upcoming) { mutableStateOf(false) }
    val exerciseKeys = remember(live.exercises) { live.exercises.mapIndexed { i, e -> "${e.exerciseId}#$i" } }
    // Never hide the running timer or a member of the current circuit.
    fun pinned(i: Int) = i == next?.first || i == live.restOwner?.first || i == previous ||
        (activeGroup != null && live.exercises[i].supersetId == activeGroup)
    fun opened(i: Int) = pinned(i) || (i == upcoming && !hideUpcoming) || exerciseKeys[i] in expanded
    var linking by remember(live.start) { mutableStateOf<Int?>(null) }
    var notice by remember(live.start) { mutableStateOf<WorkoutNotice?>(null) }
    fun changeGroup(anchor: Int, peers: Set<Int>) {
        val before = live.exercises.map { it.supersetId }
        vm.setSuperset(anchor, peers)
        linking = null
        val after = vm.live.value?.exercises?.map { it.supersetId } ?: return
        notice = supersetNotice(anchor, before, after)
    }
    linking?.let { anchor ->
        SupersetEditor(anchor, live.exercises.map { LinkOption(it.exerciseId, it.sets.size, it.supersetId) }, { linking = null }) { peers ->
            changeGroup(anchor, peers)
        }
    }

    Box(Modifier.fillMaxSize().background(Palette.background).imePadding()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            ).navigationBarsPadding().workoutBackdrop(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = 120.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val split = maxWidth < ((if (live.elapsed(time).toHours() > 0 || live.paused) 352 else 266) * LocalDensity.current.fontScale).dp
                    val twoRows = split && maxWidth >= 270.dp && LocalDensity.current.fontScale <= 1.4f && live.elapsed(time).toMinutes() < 10
                    val clockAndName: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier) {
                            if (!twoRows) RollingClock(workoutTime(live.elapsed(time)))
                            val requester = remember { FocusRequester() }
                            if (editName && live.reviewAtMs == null) LaunchedEffect(Unit) {
                                requester.requestFocus()
                                editName = false
                            }
                            BasicTextField(
                                live.name,
                                { vm.rename(it.replace('\n', ' ')) },
                                modifier = Modifier.focusRequester(requester).semantics { contentDescription = "Workout name" },
                                maxLines = 2,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                                textStyle = MaterialTheme.typography.labelLarge.copy(color = Palette.textSecondary),
                                cursorBrush = SolidColor(Palette.textPrimary),
                            )
                        }
                    }
                    Column {
                        if (split) clockAndName(Modifier.fillMaxWidth().padding(bottom = 10.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (split) 8.dp else 12.dp, Alignment.End)) {
                            if (!split) clockAndName(Modifier.weight(1f))
                            if (twoRows) Box(Modifier.weight(1f)) { RollingClock(workoutTime(live.elapsed(time)), compact = true) }
                            if (live.paused) RoundIcon(Icons.Filled.PlayArrow, "Resume workout", vm::resume, size = 42.dp)
                            Text(
                                "Finish",
                                Modifier.clip(RoundedCornerShape(50)).background(FinishRed.copy(alpha = 0.16f)).clickable(role = Role.Button, onClick = requestFinish).pressSquish()
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = FinishRed,
                            )
                            Box {
                                RoundIcon(Icons.Filled.MoreHoriz, "More", { menu = true }, size = 42.dp)
                                GlassMenu(menu, { menu = false }) {
                                    WorkoutMenuAction(
                                        if (live.paused) "Resume workout" else "Pause workout",
                                        if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                    ) {
                                        menu = false
                                        if (live.paused) vm.resume() else vm.pause()
                                    }
                                    WorkoutMenuAction("Reorder exercises", Icons.Filled.SwapVert, enabled = live.exercises.size > 1) {
                                        focus.clearFocus(force = true)
                                        menu = false
                                        reordering = true
                                    }
                                    androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = Palette.divider)
                                    WorkoutMenuAction("Live data source", Icons.Outlined.Sensors, detail = "This phone · Sets and timers") {
                                        focus.clearFocus(force = true)
                                        menu = false
                                        sourceOpen = true
                                    }
                                    WorkoutMenuAction("Watch controls", Icons.Filled.Watch,
                                        detail = watch.controlStatus) {
                                        focus.clearFocus(force = true)
                                        menu = false
                                        watchOpen = true
                                    }
                                    androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = Palette.divider)
                                    WorkoutMenuAction("Workout settings", Icons.Outlined.Settings) {
                                        menu = false
                                        settings = LivePanel.SETTINGS
                                    }
                                    WorkoutMenuAction("Minimise", Icons.Filled.KeyboardArrowDown) {
                                        menu = false
                                        onMinimize()
                                    }
                                    WorkoutMenuAction("Discard workout", Icons.Outlined.DeleteOutline, tint = Palette.critical) {
                                        menu = false
                                        discarding = true
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (watch.node != null || watch.issue != null) item(key = "watch-access") {
                WatchAccessLine(watch) { watchOpen = true }
            }
            if (discarding) item(key = "discard") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dev.watchtracker.ui.components.HoldButton("Hold to discard", vm::discard, Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text("Keep", Modifier.clip(RoundedCornerShape(50)).clickable { discarding = false }.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                }
            }
            if (live.exercises.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Atom(size = 72.dp, color = AtomColor.PEACH, expression = AtomExpression.CURIOUS, motion = AtomMotion.LOOK_AROUND)
                        Spacer(Modifier.height(12.dp))
                        Text("Add your first exercise", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    }
                }
            }
            if (longSession) item(key = "workoutProgress") {
                val allOpen = exerciseKeys.indices.all(::opened)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${live.doneSets} of ${live.totalSets} sets", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            live.exercises.forEachIndexed { index, exercise ->
                                val progress = exercise.sets.count { it.done }.toFloat() / exercise.sets.size.coerceAtLeast(1)
                                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape)
                                    .background(if (index == next?.first) Palette.accent.copy(alpha = .35f) else Palette.divider)) {
                                    Spacer(Modifier.fillMaxHeight().fillMaxWidth(progress).background(SetGreen))
                                }
                            }
                        }
                    }
                    if (exerciseKeys.indices.any { !pinned(it) }) {
                        TextButton({
                            hideUpcoming = allOpen
                            expanded = if (allOpen) emptyList() else exerciseKeys
                        }) {
                            Text(if (allOpen) "Compact view" else "Expand all", color = Palette.accent)
                        }
                    }
                }
            }
            itemsIndexed(live.exercises, key = { i, _ -> exerciseKeys[i] }) { i, e ->
                val key = exerciseKeys[i]
                val canCollapse = longSession && !pinned(i)
                if (canCollapse && !opened(i)) {
                    CompactExercise(e) { expanded = expanded + key }
                    return@itemsIndexed
                }
                ExerciseCard(i, e, history, live, time, next, vm, onLink = { linking = i },
                    onCollapse = if (canCollapse) ({
                        if (i == upcoming) hideUpcoming = true
                        expanded = expanded - key
                    }) else null,
                    onUnlink = { changeGroup(i, emptySet()) }) { onReplaceExercise(i) }
                if (i < live.exercises.lastIndex && e.supersetId == null) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RestRule(Modifier.weight(1f), reverse = false)
                        Box(Modifier.padding(horizontal = 12.dp).size(48.dp).shadow(4.dp, CircleShape)
                            .background(Palette.surface, CircleShape).clip(CircleShape)
                            .clickable(role = Role.Button) { linking = i }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Link, "Create superset", tint = Palette.textSecondary, modifier = Modifier.size(22.dp))
                        }
                        RestRule(Modifier.weight(1f), reverse = true)
                    }
                }
            }
            item(key = "stats") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatPill("${live.doneSets}", if (live.doneSets == 1) "set done" else "sets done")
                    StatPill(tonnage(live.volumeKg), "volume")
                    StatPill("${live.exercises.size}", "exercises")
                }
            }
            item(key = "add") {
                val shape = dev.watchtracker.ui.components.CardShape
                Row(
                    Modifier.fillMaxWidth().clip(shape).border(1.dp, Palette.textMuted.copy(alpha = 0.35f), shape)
                        .clickable(role = Role.Button, onClick = onAddExercise).pressSquish().padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Add exercise", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    Icon(Icons.Filled.Add, null, tint = Palette.textPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }
        LiveBar(live, time, next, vm, requestFinish, Modifier.align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            jumpToExercise = if (longSession && next != null) ({
                // Header, optional discard confirmation and progress precede the exercises.
                scope.launch { list.animateScrollToItem(next.first + if (discarding) 3 else 2) }
            }) else null)
        WorkoutBanner(notice, Modifier.align(Alignment.TopCenter)) { notice = null }
    }
}

@Composable
private fun WorkoutMenuAction(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    tint: Color = Palette.textPrimary,
    detail: String? = null,
    action: () -> Unit,
) {
    GlassMenuItem(label, action, icon = icon, iconTint = tint, subtitle = detail, enabled = enabled, destructive = tint == Palette.critical)
}

/** The session clock, each digit sliding up as it changes. */
@Composable
private fun RollingClock(text: String, compact: Boolean = false) {
    Row {
        text.forEachIndexed { i, ch ->
            androidx.compose.animation.AnimatedContent(
                ch,
                transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                modifier = Modifier.clipToBounds(),
                label = "digit$i",
            ) { c ->
                Text(c.toString(), style = TextStyle(fontFamily = dev.watchtracker.ui.theme.Heading, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", fontSize = if (compact) 26.sp else 34.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary)
            }
        }
    }
}

@Composable
private fun StatPill(value: String, label: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Palette.surface).hairline(RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(value, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
        Text(" $label", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}

@Composable
private fun CompactExercise(exercise: LiveExercise, expand: () -> Unit) {
    val ex = ExerciseLibrary.find(exercise.exerciseId)
    val done = exercise.sets.count { it.done }
    val count = exercise.sets.size
    val complete = done == count && count > 0
    val shape = dev.watchtracker.ui.components.CardShape
    Row(Modifier.fillMaxWidth().cardSurface(shape)
        .clickable(role = Role.Button, onClickLabel = "Expand exercise", onClick = expand)
        .semantics { stateDescription = "Collapsed" }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ExerciseThumb(ex, 42.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ex?.name ?: exercise.exerciseId, style = headingStyle(17.sp), color = Palette.textPrimary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (complete) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = setInk)
                val summary = when {
                    done > 0 -> "$done of $count sets done"
                    count == 1 -> "1 set"
                    else -> "$count sets"
                }
                Text(summary, style = MaterialTheme.typography.bodyMedium, color = if (complete) setInk else Palette.textSecondary)
            }
        }
        if (exercise.supersetId != null) Icon(Icons.Outlined.Link, "Linked exercise", Modifier.size(20.dp), tint = Palette.accent)
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.textSecondary)
    }
}

@Composable
private fun ExerciseCard(index: Int, e: LiveExercise, history: List<StrengthSession>, live: LiveSession, now: Long, next: Pair<Int, Int>?, vm: WorkoutViewModel, onLink: () -> Unit, onUnlink: () -> Unit, onCollapse: (() -> Unit)?, onReplace: () -> Unit) {
    val ex = ExerciseLibrary.find(e.exerciseId) ?: return
    val last = remember(history, e.exerciseId, live.start) { dev.watchtracker.domain.workout.previousWorkout(history, e.exerciseId, live.start) }
    val timed = ex.measure == Measure.SECONDS
    val weighted = ex.measure == Measure.WEIGHT_REPS || e.sets.any { it.weightKg > 0.0 }
    var showLast by remember { mutableStateOf(false) }
    var cardMenu by remember { mutableStateOf(false) }
    val controls by vm.controls.collectAsState()
    val machine = ex.equipment == dev.watchtracker.domain.workout.Equipment.MACHINE
    val smith = ex.equipment == dev.watchtracker.domain.workout.Equipment.SMITH
    val supportsPlates = machine || smith || ex.equipment == dev.watchtracker.domain.workout.Equipment.BARBELL
    val context = LocalContext.current
    val preview = LocalManualActivityPreview.current
    val stock = remember(ex.equipment, preview) {
        WeightInventory.load(context.takeIf { !preview && !machine && supportsPlates }, ex.equipment)
    }
    var plateSides by androidx.compose.runtime.saveable.rememberSaveable(e.exerciseId) { mutableStateOf(if (machine) 1 else 2) }
    var plateBar by androidx.compose.runtime.saveable.rememberSaveable(e.exerciseId) { mutableStateOf(if (machine) 0.0 else if (smith) stock.enabledBars.min() else stock.enabledBars.max()) }
    var inventory by androidx.compose.runtime.saveable.rememberSaveable(e.exerciseId) { mutableStateOf(ArrayList(stock.enabledPlates)) }
    var platesFor by androidx.compose.runtime.saveable.rememberSaveable(e.exerciseId) { mutableStateOf<Int?>(null) }
    val shape = dev.watchtracker.ui.components.CardShape
    var draftWeight by remember(platesFor) { mutableStateOf<Double?>(null) }
    val linked = e.supersetId != null
    val owner = live.restOwner?.takeIf { it.first == index }?.second
    val restEnd = live.restEndMs
    Column(Modifier.fillMaxWidth().cardSurface(shape)
        .then(if (linked) Modifier.border(1.dp, Palette.accent, shape) else Modifier.hairline(shape))
        .padding(horizontal = 14.dp).padding(top = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onCollapse == null) ExerciseThumb(ex, 42.dp)
            else Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onCollapse),
                contentAlignment = Alignment.Center) {
                ExerciseThumb(ex, 42.dp)
                Icon(Icons.Filled.KeyboardArrowUp, "Collapse ${ex.name}",
                    Modifier.align(Alignment.BottomEnd).size(20.dp).background(Palette.textPrimary, CircleShape),
                    tint = Palette.surface)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(ex.name, style = headingStyle(18.sp), color = Palette.textPrimary)
                val count = "${e.sets.size} " + if (e.sets.size == 1) "set" else "sets"
                val detail = "${ex.equipmentLabel} · $count"
                val small = MaterialTheme.typography.bodyMedium
                val width = androidx.compose.ui.text.rememberTextMeasurer().measure(detail, small).size.width
                BoxWithConstraints {
                    Text(if (width <= constraints.maxWidth) detail else count,
                        Modifier.semantics { contentDescription = detail },
                        style = small, color = Palette.textSecondary)
                }
            }
            val timedRest = e.restSec != 0
            GlassIconButton({ vm.toggleTimer(index) }, Modifier.semantics {
                stateDescription = if (timedRest) workoutTime(Duration.ofSeconds(e.restSec.toLong())) else "Off"
            }, prominent = timedRest, size = 38.dp) {
                Icon(Icons.Outlined.Timer, if (timedRest) "Turn off rest timer" else "Enable rest timer", Modifier.size(20.dp))
            }
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                GlassIconButton({ cardMenu = true }, size = 38.dp) {
                    Icon(Icons.Filled.MoreHoriz, "Exercise options", Modifier.size(20.dp))
                }
                GlassMenu(cardMenu, { cardMenu = false }) {
                    if (e.sets.none { it.done }) GlassMenuItem("Replace exercise", { cardMenu = false; onReplace() })
                    if (live.exercises.size > 1) GlassMenuItem(if (linked) "Edit superset/circuit" else "Create superset/circuit", { cardMenu = false; onLink() })
                    if (e.sets.size > 1) GlassMenuItem("Remove last set", { cardMenu = false; vm.removeSet(index, e.sets.lastIndex) })
                    GlassMenuItem("Remove exercise", { cardMenu = false; vm.removeExercise(index) }, destructive = true)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        e.sets.forEachIndexed { s, set ->
            if (s > 0 && (linked || e.restSec == 0)) Spacer(Modifier.height(8.dp))
            val isNext = next == index to s
            SetRow(
                number = set.type.mark.ifEmpty { "${e.sets.take(s + 1).count { it.type.working }}" },
                set = if (platesFor == s) set.copy(weightKg = draftWeight ?: set.weightKg) else set,
                weighted = weighted,
                timed = timed,
                isNext = isNext,
                mustStart = controls.confirm,
                weightStep = ex.incrementKg.takeIf { it > 0 } ?: 2.5,
                onWeight = { v -> v.toDoubleOrNull()?.let { vm.updateSet(index, s, weightKg = it) } },
                onReps = { v -> v.toIntOrNull()?.let { vm.updateSet(index, s, reps = it) } },
                onType = { vm.updateSet(index, s, type = it) },
                onDuplicate = { platesFor = null; vm.duplicateSet(index, s) },
                onDelete = if (e.sets.size > 1) ({ platesFor = null; vm.removeSet(index, s) }) else null,
                paused = live.paused,
                onDone = {
                    if (isNext && controls.confirm && set.startedAtActiveMs == null) vm.startNextSet()
                    else vm.toggleDone(index, s)
                },
                onPlates = if (supportsPlates && weighted) ({ platesFor = if (platesFor == s) null else s }) else null,
                editingPlates = platesFor == s,
            )
            if (platesFor == s) {
                LoadSheet(set.weightKg, machine, initial = if (controls.plates) LoadStep.PLATES else LoadStep.KEYPAD, initialSides = plateSides, initialBar = plateBar,
                    barOptions = stock.enabledBars, plateOptions = stock.enabledPlates,
                    available = inventory, onPreview = { draftWeight = it }, onSettings = { sides, bar, sizes ->
                        plateSides = sides
                        plateBar = bar
                        inventory = ArrayList(sizes)
                    }, onDone = { w ->
                        vm.updateSet(index, s, weightKg = w)
                        platesFor = null
                    }, onDismiss = { platesFor = null })
            }
            if (!linked && e.restSec > 0) {
                val active = set.done && s == owner && restEnd != null
                val recorded = set.timedRestSec ?: if (active && restEnd <= now) live.countedRestSec(now) else null
                val running = active && restEnd > now
                val label = if (running) remainingRest(restEnd, now)
                    else workoutTime(Duration.ofSeconds((recorded ?: e.restAfter(s)).toLong()))
                RestRow(label, running, recorded != null)
            }
        }
        if (linked) GroupActions(e.supersetId, live.exercises.count { it.supersetId == e.supersetId }, onLink, onUnlink)
        if (showLast) PreviousSets(ex, last) { showLast = false }
        if (linked || e.restSec == 0) Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            FooterAction(Icons.Outlined.ShowChart, "Previous", Modifier.weight(1f)) { showLast = true }
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 10.dp).background(Palette.divider.copy(alpha = 0.5f)))
            FooterAction(Icons.Filled.Add, "Add Set", Modifier.weight(1f)) { vm.addSet(index) }
        }
    }
}

@Composable
private fun RestRule(modifier: Modifier, reverse: Boolean) {
    val ink = Palette.ink.copy(alpha = if (Palette.isDark) .25f else .17f)
    val clear = ink.copy(alpha = 0f)
    Spacer(modifier.height(1.dp).background(Brush.horizontalGradient(if (reverse) listOf(ink, clear) else listOf(clear, ink))))
}

@Composable
private fun RestRow(label: String, running: Boolean, recorded: Boolean) {
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RestRule(Modifier.weight(1f), reverse = false)
        Text(label, Modifier.background(if (running) Palette.textPrimary else Palette.surface, shape)
            .border(1.dp, if (running) Color.Transparent else Palette.divider, shape)
            .semantics { stateDescription = when { running -> "Rest remaining"; recorded -> "Recorded rest"; else -> "Planned rest" } }
            .padding(horizontal = 9.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = when { running -> Palette.surface; recorded -> setInk; else -> Palette.textPrimary })
        RestRule(Modifier.weight(1f), reverse = true)
    }
}

@Composable
private fun FooterAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Palette.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
    }
}

/** One set: number, weight and reps pills, and a play (next) or check button that pops when tapped. */
@Composable
private fun SetRow(
    number: String,
    set: LiveSet,
    weighted: Boolean,
    timed: Boolean,
    isNext: Boolean,
    mustStart: Boolean,
    weightStep: Double,
    onWeight: (String) -> Unit,
    onReps: (String) -> Unit,
    onType: (dev.watchtracker.domain.workout.SetType) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: (() -> Unit)?,

    paused: Boolean,
    onDone: () -> Unit,
    /** Barbell sets open the plate loader from the weight instead of the keyboard. */
    onPlates: (() -> Unit)? = null,
    editingPlates: Boolean = false,
) {
    val tint by animateColorAsState(if (set.done) SetGreen.copy(alpha = 0.18f) else Color.Transparent, label = "setTint")
    Row(verticalAlignment = Alignment.CenterVertically) {
        var showMenu by remember { mutableStateOf(false) }
        Box {
            val accent = when { set.done -> setInk; set.warmup -> Palette.warning; else -> Palette.textPrimary }
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .background(if (set.done || set.warmup) accent.copy(alpha = 0.14f) else Color.Transparent)
                    .border(1.dp, accent.copy(alpha = 0.24f), CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Set options") { showMenu = true },
                contentAlignment = Alignment.Center,
            ) {
                if (set.warmup) Icon(Icons.Outlined.LocalFireDepartment, "Warm-up set", Modifier.size(21.dp), tint = accent)
                else Text(number, style = headingStyle(16.sp), color = accent)
            }
            GlassMenu(showMenu, { showMenu = false }) {
                SetTypeMenu(set.type) { showMenu = false; onType(it) }
                GlassMenuItem("Duplicate set", { showMenu = false; onDuplicate() })
                if (onDelete != null) GlassMenuItem("Delete set", { showMenu = false; onDelete() }, destructive = true)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (weighted) {
            if (onPlates != null) {
                val shape = RoundedCornerShape(11.dp)
                val ink = when { editingPlates -> Palette.accent; set.done -> setInk; else -> Palette.textPrimary }
                val edge = when { editingPlates -> Palette.accent; set.done -> Color.Transparent
                    else -> Palette.ink.copy(alpha = if (isNext) .48f else .15f) }
                Box(Modifier.weight(1f).heightIn(min = 42.dp).clip(shape)
                    .background(if (editingPlates) Palette.accent.copy(alpha = .12f) else tint)
                    .border(1.dp, edge, shape)
                    .clickable(role = Role.Button, onClickLabel = "Edit weight", onClick = onPlates)
                    .padding(horizontal = 3.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                        Text(kg(set.weightKg), style = headingStyle(18.sp), color = ink, modifier = Modifier.alignByBaseline())
                        Text("kg", style = headingStyle(16.sp), color = if (editingPlates || set.done) ink else Palette.textSecondary,
                            modifier = Modifier.alignByBaseline())
                    }
                }
            } else {
                ValuePill(kg(set.weightKg), "kg", tint, set.done, isNext, Modifier.weight(1f).scrubbable(set.weightKg, weightStep) { onWeight(kg(it)) }, decimal = true, onWeight)
            }
            Spacer(Modifier.width(8.dp))
        }
        ValuePill(set.reps.toString(), if (timed) "sec" else "reps", tint, set.done, isNext, Modifier.weight(1f).scrubbable(set.reps.toDouble(), if (timed) 5.0 else 1.0) { onReps(it.toInt().toString()) }, decimal = false, onReps)
        Spacer(Modifier.width(8.dp))
        DoneButton(set.done, isNext, !mustStart || set.startedAtActiveMs != null,
            !paused && (!mustStart || isNext || set.done), onDone)
    }
}

@Composable
private fun ValuePill(
    value: String, unit: String, tint: Color, done: Boolean, isNext: Boolean,
    modifier: Modifier, decimal: Boolean, onChange: (String) -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    val edge = if (done) Color.Transparent else Palette.ink.copy(alpha = if (isNext) .48f else .15f)
    NumberField(value, onChange, modifier.heightIn(min = 42.dp).clip(shape).background(tint)
        .border(1.dp, edge, shape).padding(horizontal = 4.dp), decimal = decimal, bare = true,
        color = if (done) setInk else Palette.textPrimary, unit = unit,
        unitColor = if (done) setInk else Palette.textSecondary)
}

/** Play for the next set, a check once done; scales up with a little bounce and a tick. */
@Composable
private fun DoneButton(done: Boolean, isNext: Boolean, active: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val start = isNext && !done && !active
    val action = when {
        done -> "Mark set incomplete"
        start -> "Start set"
        !active -> "Finish the current set first"
        else -> "Complete set"
    }
    val haptics = LocalHapticFeedback.current
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(done) {
        if (done) {
            pop.snapTo(0.7f)
            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 500f))
        }
    }
    val bg by animateColorAsState(
        when {
            done -> Color(0xFF148153)
            isNext && !start -> Palette.textPrimary
            else -> Color.Transparent
        },
        label = "done",
    )
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, if (done || isNext && !start) Color.Transparent else Palette.ink.copy(alpha = if (isNext) .48f else .15f), CircleShape)
            .alpha(if (enabled) 1f else .45f)
            .semantics { contentDescription = action }
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (start) Icons.Filled.PlayArrow else Icons.Filled.Check,
            null,
            tint = when { done -> Color.White; start -> Palette.textPrimary; isNext -> Palette.background; else -> Palette.textMuted },
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Always-visible bar at the bottom: the exercise you're on with the rest countdown (or how long
 * the session has run) and one big button to log the next set. Buzzes when rest ends.
 */
@Composable
private fun LiveBar(live: LiveSession, now: Long, next: Pair<Int, Int>?, vm: WorkoutViewModel, requestFinish: () -> Unit, modifier: Modifier, jumpToExercise: (() -> Unit)?) {
    val haptics = LocalHapticFeedback.current
    val end = live.restEndMs
    val preview = LocalManualActivityPreview.current
    LaunchedEffect(end, live.paused, preview) {
        if (end == null || live.paused || preview) return@LaunchedEffect
        delay((end - System.currentTimeMillis()).coerceAtLeast(0))
        repeat(3) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            delay(180)
        }
        delay(1500)
        vm.skipRest()
    }
    val complete = next == null && live.doneSets > 0
    val resting = !complete && end != null && end > now
    val current = next?.let { live.exercises.getOrNull(it.first) }
    val name = if (live.paused) "Workout paused" else current?.let { ExerciseLibrary.find(it.exerciseId)?.name } ?: if (live.exercises.isEmpty()) "No exercises yet" else "All sets done"
    val currentSet = next?.let { current?.sets?.getOrNull(it.second) }
    val started = currentSet?.startedAtActiveMs
    val controls by vm.controls.collectAsState()
    LaunchedEffect(started, controls.interval, controls.haptic, live.paused, preview) {
        if (started == null || !controls.haptic || live.paused || preview) return@LaunchedEffect
        val period = controls.interval * 1000L
        while (true) {
            val since = live.elapsed(System.currentTimeMillis()).toMillis() - started
            delay(period - since.coerceAtLeast(0) % period)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    val setName = if (currentSet?.warmup == true) "Warm-up" else "Set ${(next?.second ?: 0) + 1}"
    val sub = when {
        live.paused -> "Resume to log sets"
        resting -> "Rest " + remainingRest(end!!, now)
        started != null -> "$setName · " + clock(Duration.ofMillis((live.elapsed(now).toMillis() - started).coerceAtLeast(0L)))
        currentSet?.warmup == true -> setName
        next != null -> "$setName of ${current?.sets?.size ?: 0}"
        live.doneSets == 0 -> "Add an exercise to begin"
        else -> "Tap Finish to save"
    }
    val total = if (end != null && live.restStartMs != null) (end - live.restStartMs).coerceAtLeast(1) else 1
    val fraction = if (resting) ((end!! - now).toFloat() / total).coerceIn(0f, 1f) else 0f
    val compactRest = resting && !live.paused && LocalDensity.current.fontScale > 1.1f
    Row(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassSurface(Modifier.weight(1f), shape = RoundedCornerShape(32.dp)) { Row(
            Modifier.heightIn(min = 64.dp)
                .drawBehind {
                    if (fraction > 0f) {
                        val inset = 28.dp.toPx()
                        drawRoundRect(Palette.accent.copy(alpha = .72f),
                            topLeft = androidx.compose.ui.geometry.Offset(inset, size.height - 4.dp.toPx()),
                            size = Size((size.width - 2 * inset).coerceAtLeast(0f) * fraction, 2.dp.toPx()),
                            cornerRadius = CornerRadius(1.dp.toPx()))
                    }
                }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val jump = if (jumpToExercise == null) Modifier else Modifier.heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = "Go to current exercise", onClick = jumpToExercise)
            Column(Modifier.weight(1f).then(jump), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (jumpToExercise != null) Icon(Icons.Filled.MyLocation, null, Modifier.padding(end = 5.dp).size(15.dp), tint = Palette.accent)
                    Text(name, style = headingStyle(18.sp), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (compactRest) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(remainingRest(end!!, now), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = setInk)
                        Text("+15", Modifier.clip(RoundedCornerShape(50)).clickable(onClickLabel = "Add 15 seconds") { vm.adjustRest(15) }
                            .padding(8.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        Text("Skip", Modifier.clip(RoundedCornerShape(50)).clickable { vm.skipRest() }.padding(8.dp),
                            style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                    }
                } else Text(sub, style = headingStyle(15.sp).copy(fontFeatureSettings = "tnum"), color = if (resting) Palette.accent else Palette.textSecondary, maxLines = 2)
            }
            if (resting && !live.paused && !compactRest) {
                Text("+15", Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "Add 15 seconds") { vm.adjustRest(15) }.padding(8.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Text("Skip", Modifier.clip(RoundedCornerShape(50)).clickable { vm.skipRest() }.padding(8.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            }
        } }
        Spacer(Modifier.width(10.dp))
        val enabled = live.reviewAtMs == null && (live.paused || next != null || complete)
        val startSet = controls.confirm && started == null && next != null
        val action = when {
            live.paused -> "Resume workout"
            complete -> "Finish workout"
            startSet -> "Start set"
            started != null -> "Complete set"
            else -> "Log next set"
        }
        GlassIconButton(
            onClick = {
                    when {
                        live.paused -> vm.resume()
                        complete -> requestFinish()
                        startSet -> vm.startNextSet()
                        next != null -> vm.toggleDone(next.first, next.second)
                    }
            }, enabled = enabled, size = 64.dp,
        ) {
            Icon(if (live.paused || startSet) Icons.Filled.PlayArrow else Icons.Filled.Check, action, Modifier.size(30.dp))
        }
    }
}
