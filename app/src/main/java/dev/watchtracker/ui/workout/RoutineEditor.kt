package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.ui.semantics.selected
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.compose.BackHandler
import dev.watchtracker.domain.workout.SetType
import dev.watchtracker.domain.workout.SetTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.rememberCoroutineScope
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenuSeparator
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.Exercise
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.MuscleGroup
import androidx.compose.material.icons.filled.SwapVert
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.RoutineMath
import dev.watchtracker.domain.workout.TrainingSplit
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

internal data class ExercisePickerStart(
    val query: String = "",
    val selected: List<String> = emptyList(),
    val filters: ExerciseFilters = ExerciseFilters(),
    val openMuscles: Boolean = false,
)

internal data class RoutineEditorStart(
    val exerciseOptions: Boolean = false,
    val addOptions: Boolean = false,
    val picker: ExercisePickerStart? = null,
    val replacing: Boolean = false,
    val order: List<Int>? = null,
    val linking: Boolean = false,
    val peers: Set<Int>? = null,
    val entry: SetEntry? = null,
    val createSuperset: Boolean = false,
    val added: List<RoutineExercise> = emptyList(),
)

private val draftSaver = Saver<SnapshotStateList<EditItem>, String>(
    save = { encodeRoutineDraft(it) },
    restore = { decodeRoutineDraft(it).toMutableStateList() },
)


/**
 * Builds or edits a routine: a big name, quick templates that fill it in, then each exercise
 * with its art, sets x reps x weight steppers, its own rest and up/down moves. The summary on top
 * keeps the length and the muscles it trains in view.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoutineEditor(routine: Routine?, onBack: () -> Unit, onSave: suspend (String, List<RoutineExercise>) -> Unit, onDelete: (() -> Unit)?, showTypePicker: Boolean = false, start: RoutineEditorStart = RoutineEditorStart(), generated: Boolean = false) {
    val context = LocalContext.current
    val preview = LocalManualActivityPreview.current
    val defaultRest = remember(context, preview) { if (preview) 120 else WorkoutControls.load(context).rest }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable(routine?.id) { mutableStateOf(routine?.name ?: "") }
    val items = rememberSaveable(routine?.id, saver = draftSaver) {
        routine?.exercises.orEmpty().mapIndexed { index, ex -> EditItem(index.toLong(), ex) }.toMutableStateList()
    }
    var nextUid by rememberSaveable(routine?.id) { mutableLongStateOf((items.maxOfOrNull { it.uid } ?: -1L) + 1L) }
    var picking by rememberSaveable(routine?.id) { mutableStateOf(start.picker != null && !start.replacing) }
    var reordering by remember { mutableStateOf(start.order != null) }
    var addMenu by remember { mutableStateOf(start.addOptions) }
    var importing by rememberSaveable { mutableStateOf<ImportSource?>(null) }
    var replaceUid by rememberSaveable(routine?.id) { mutableStateOf(if (start.replacing) items.firstOrNull()?.uid else null) }
    var linking by remember { mutableStateOf(if (start.linking) 0 else null) }
    var notice by remember { mutableStateOf<WorkoutNotice?>(null) }
    var choosingTemplate by remember { mutableStateOf(false) }
    val listState = rememberLazyListState(if (start.addOptions || start.exerciseOptions) 3 else 0)
    val list = items.map { it.ex }
    val minutes = RoutineMath.estimateMinutes(list)
    val canSave = items.isNotEmpty()
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val compact = items.size > 5
    // A routine can contain the same exercise twice. Keep expansion with the draft row on reorder.
    var openRows by rememberSaveable(routine?.id, compact) {
        mutableStateOf(items.take(1).map { it.uid })
    }
    val creating = routine == null || generated || routine.id == 0L

    fun applyLinks(links: List<Int?>) {
        links.forEachIndexed { i, link ->
            val item = items[i]
            if (item.ex.supersetId != link) items[i] = item.copy(ex = item.ex.copy(supersetId = link))
        }
        linking = null
    }

    fun changeGroup(anchor: Int, peers: Set<Int>) {
        val before = items.map { it.ex.supersetId }
        val after = supersetLinks(before, anchor, peers)
        applyLinks(after)
        notice = supersetNotice(anchor, before, after)
    }

    if (preview && start.createSuperset) LaunchedEffect(Unit) { changeGroup(0, setOf(1)) }

    if (reordering) RoutineReorder(list, start.order, { reordering = false }) { order ->
        val sorted = order.map { items[it] }
        items.clear()
        items.addAll(sorted)
        reordering = false
    }

    linking?.let { anchor ->
        SupersetEditor(anchor, list.map { LinkOption(it.exerciseId, it.sets, it.supersetId) }, { linking = null }, start.peers) { peers ->
            changeGroup(anchor, peers)
        }
    }

    fun applyTemplate(split: TrainingSplit) {
        items.clear()
        RoutineMath.template(split).forEach { items += EditItem(nextUid++, it) }
        openRows = items.take(1).map { it.uid }
        if (name.isBlank() || TrainingSplit.entries.any { name == "${it.label} day" }) name = "${split.label} day"
        choosingTemplate = false
    }

    fun close() {
        if (saving) return
        if (name != routine?.name.orEmpty() || list != routine?.exercises.orEmpty()) confirmDiscard = true
        else onBack()
    }
    BackHandler { close() }
    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text("Discard changes?") },
        confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack() }, destructive = true) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } })
    fun save() {
        if (!canSave || saving) return
        saving = true
        failed = false
        val title = name.trim().ifBlank { "New workout" }
        scope.launch {
            if (commitRoutine { onSave(title, list) }) onBack()
            else {
                saving = false
                failed = true
            }
        }
    }
    if (saving) androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
        Box(Modifier.background(Palette.surface, RoundedCornerShape(20.dp)).padding(24.dp)) {
            ActivityIndicator(color = Palette.textPrimary)
        }
    }

    fun appendExercises(additions: List<RoutineExercise>) {
        if (additions.isEmpty()) return
        val first = items.size
        additions.forEach { items += EditItem(nextUid++, it.copy(restSec = defaultRest)) }
        importing = null
        notice = exercisesAdded(additions)
        // Header, title, summary and exercise heading precede the editable rows.
        listState.requestScrollToItem(4 + first)
    }
    if (preview && start.added.isNotEmpty()) {
        var appended by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!appended) {
                appendExercises(start.added)
                appended = true
            }
        }
    }
    importing?.takeUnless { preview }?.let { source ->
        ExerciseImportSheet(source, onDismiss = { importing = null }, onAdd = ::appendExercises)
    }
    if (picking || replaceUid != null) {
        ExercisePickerSheet(
            replacing = replaceUid != null,
            start = start.picker ?: ExercisePickerStart(),
            already = items.map { it.ex.exerciseId }.toSet(),
            onDismiss = { picking = false; replaceUid = null },
            onAdd = { picked ->
                picked.forEach { ex ->
                    val index = items.indexOfFirst { it.uid == replaceUid }
                    if (index >= 0) {
                        val previous = items[index]
                        if (previous.ex.exerciseId != ex.id) {
                            items[index] = previous.copy(ex = previous.ex.replacingWith(ex))
                        }
                    } else {
                        items += EditItem(nextUid++, RoutineExercise(ex.id, 3, ex.defaultTarget(), defaultRest))
                    }
                }
                picking = false
                replaceUid = null
            },
        )
    }

    if (choosingTemplate) TemplateSheet(onDismiss = { choosingTemplate = false }, onPick = ::applyTemplate)

    Box(Modifier.fillMaxSize().background(Palette.background).imePadding()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(-WorkoutActionOverlap)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth().workoutListEdge(listState),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp,
                    bottom = WorkoutActionOverlap + 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "bar") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundIcon(Icons.Filled.Close, "Close", ::close, size = 48.dp)
                        Text(
                            if (creating) "Add workout template" else "Edit template",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            color = Palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.width(48.dp))
                    }
                    if (generated) {
                        Row(Modifier.padding(top = 8.dp).fillMaxWidth()
                            .background(Palette.accent.copy(alpha = .09f), RoundedCornerShape(16.dp)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Check, null, tint = Palette.accent, modifier = Modifier.size(21.dp))
                            Text("Workout plan created", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        }
                    }
                }
                item(key = "name") {
                    Column(Modifier.padding(top = 6.dp)) {
                        Box {
                            if (name.isEmpty()) Text("New workout", style = headingStyle(26.sp, -0.65f), color = Palette.textMuted)
                            BasicTextField(
                                name,
                                { name = it.replace('\n', ' ').take(40) },
                                Modifier.fillMaxWidth(),
                                textStyle = headingStyle(26.sp, -0.65f).copy(color = Palette.textPrimary),
                                cursorBrush = SolidColor(FitInk.strength),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                                ),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            .clickable(enabled = canSave, role = Role.Button) { showDetails = !showDetails },
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("${items.size} exercises · ${list.sumOf { it.sets }} sets", Modifier.weight(1f),
                                color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                            if (canSave) Text(if (showDetails) "Hide details" else "~$minutes min  ›",
                                color = Palette.accent, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                item(key = "summary") {
                    AnimatedVisibility(canSave && showDetails, enter = fadeIn(), exit = fadeOut()) {
                        SoftCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RingIcon(Icons.Outlined.Timer, FitInk.strength, size = 58.dp, progress = (minutes / 90f).coerceIn(0.05f, 1f))
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("~$minutes min", style = headingStyle(25.sp, -0.6f), color = Palette.textPrimary)
                                    Text("Including rest", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("${items.size} exercises · ${list.sumOf { it.sets }} sets",
                                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            val groups = RoutineMath.setsByGroup(list)
                            if (groups.isNotEmpty()) {
                                Spacer(Modifier.height(14.dp))
                                MuscleShareBar(groups)
                                Spacer(Modifier.height(10.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    groups.forEach { (g, sets) -> GroupPill(g, sets) }
                                }
                            }
                        }
                    }
                }
                if (items.isEmpty()) {
                    item(key = "empty") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Exercises", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            SmallIcon(Icons.Filled.Add, "Add exercises", true) { picking = true }
                        }
                        Column(Modifier.fillMaxWidth().padding(top = 10.dp)
                            .background(Palette.surface, RoundedCornerShape(24.dp))
                            .padding(horizontal = 22.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.width(106.dp).height(66.dp)) {
                                listOf("dumbbell_bench_press", "back_squat", "barbell_row").forEachIndexed { i, id ->
                                    ExerciseThumb(ExerciseLibrary.find(id), 56.dp,
                                        Modifier.offset(x = (i * 25).dp, y = if (i == 1) 0.dp else 5.dp)
                                            .rotate((i - 1) * 8f).shadow(2.dp, RoundedCornerShape(14.dp)))
                                }
                            }
                            Text("No exercises added", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                            PillButton("Add exercises", { picking = true }, icon = Icons.Filled.Add)
                            TextButton(onClick = { choosingTemplate = true }) {
                                Text("Browse templates", color = Palette.textSecondary)
                            }
                        }
                    }
                } else {
                    item(key = "exHead") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Exercises", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            if (compact) {
                                val allOpen = items.all { it.uid in openRows }
                                TextButton({ openRows = if (allOpen) emptyList() else items.map { it.uid } }) {
                                    Text(if (allOpen) "Collapse all" else "Expand all", color = Palette.accent)
                                }
                            }
                            if (items.size > 1) SmallIcon(Icons.Filled.SwapVert, "Reorder exercises", true) { reordering = true }
                            Box {
                                SmallIcon(Icons.Filled.Add, "Add exercises", true) { addMenu = true }
                                GlassMenu(addMenu, { addMenu = false }) {
                                    GlassMenuItem("Search exercises", { addMenu = false; picking = true })
                                    ImportSource.entries.forEach { source ->
                                        GlassMenuItem(source.label, { addMenu = false; importing = source }, enabled = !preview)
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(items, key = { _, it -> it.uid }) { i, item ->
                        ExerciseEditCard(
                            index = i,
                            count = items.size,
                            item = item.ex,
                            cardExpanded = !compact || item.uid in openRows,
                            toggleCard = if (!compact) null else ({
                                openRows = if (item.uid in openRows) openRows - item.uid else openRows + item.uid
                            }),
                            defaultRest = defaultRest,
                            showTypePicker = showTypePicker && i == 0,
                            showOptions = start.exerciseOptions && i == 0,
                            initialEntry = start.entry.takeIf { i == 0 },
                            onChange = { items[i] = item.copy(ex = it) },
                            onMove = { delta ->
                                val j = i + delta
                                if (j in items.indices) { val moved = items.removeAt(i); items.add(j, moved) }
                            },
                            onReplace = { replaceUid = item.uid },
                            onDuplicate = { items.add(i + 1, item.copy(uid = nextUid++, ex = item.ex.copy(supersetId = null))) },
                            groupSize = list.count { it.supersetId == item.ex.supersetId },
                            onLink = { linking = i },
                            onUnlink = { changeGroup(i, emptySet()) },
                            onRemove = {
                                items.removeAt(i)
                                openRows = openRows - item.uid
                                applyLinks(normalizedLinks(items.map { it.ex.supersetId }))
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    item(key = "actions") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.15f) 1 else 2) {
                            HalfAction("Add exercises", Icons.Outlined.Search, Modifier.weight(1f)) { picking = true }
                            HalfAction("Templates", Icons.Outlined.GridView, Modifier.weight(1f)) { choosingTemplate = true }
                        }
                    }
                }
                if (!preview) item(key = "photo") {
                    dev.watchtracker.ui.onboarding.BigButton("Add from photo or description", { importing = ImportSource.DESCRIPTION }, primary = false)
                }
                item(key = "report_template") { dev.watchtracker.ui.screens.TemplateReportLink(preview) }
                if (onDelete != null) {
                    item(key = "delete") {
                        HoldToConfirmButton("Hold to delete routine", onHold = { onDelete(); onBack() }, Modifier.padding(top = 12.dp))
                    }
                }
            }
            Column(Modifier.fillMaxWidth()
                .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (failed) Text("Couldn’t save. Your edits are still here.", Modifier.padding(bottom = 8.dp),
                    color = Palette.critical, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = ::save, enabled = canSave && !saving,
                    modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
                    Text(if (failed) "Try again" else "Save", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        StatusBarScrim()
        WorkoutBanner(notice, Modifier.align(Alignment.TopCenter)) { notice = null }
    }
}

/** Sets per muscle as one segmented capsule in each group's colour. */
@Composable
private fun MuscleShareBar(groups: List<Pair<MuscleGroup, Int>>) {
    val total = groups.sumOf { it.second }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        groups.forEach { (g, n) ->
            Box(Modifier.weight(n.toFloat() / total).fillMaxHeight().background(g.theme().fill))
        }
    }
}

/** The six templates, two to a row. */
@Composable
private fun TemplateGrid(pending: TrainingSplit?, onPick: (TrainingSplit) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RoutineMath.templates.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { split -> TemplateCard(split, pending == split, Modifier.weight(1f)) { onPick(split) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** A template: its illustration on white, the name, and what it fills in. */
@Composable
private fun TemplateCard(split: TrainingSplit, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val list = remember(split) { RoutineMath.template(split) }
    val groups = remember(split) { RoutineMath.setsByGroup(list).take(2).joinToString(", ") { it.first.label.lowercase() } }
    val shape = dev.watchtracker.ui.components.CardShape
    Row(
        modifier
            .cardSurface(shape)
            .then(if (selected) Modifier.border(2.dp, FitInk.strength, shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .pressSquish()
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            Image(painterResource(dev.watchtracker.R.drawable.ic_exercise), null, Modifier.padding(4.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(split.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
            Text("${list.size} exercises", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
            Text(groups, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Half-width action with an icon that says what it opens. */
@Composable
private fun HalfAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) =
    GlassCapsule(onClick, modifier, minHeight = 46.dp) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.titleSmall)
    }

/** Templates once the routine has exercises: picking one swaps them in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(onDismiss: () -> Unit, onPick: (TrainingSplit) -> Unit) {
    var pending by remember { mutableStateOf<TrainingSplit?>(null) }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
            Text("Templates", style = headingStyle(26.sp, -0.5f), color = Palette.textPrimary)
            Text(
                if (pending == null) "Picking one replaces the current exercises" else "Tap ${pending!!.label} again to replace them",
                style = MaterialTheme.typography.bodySmall,
                color = if (pending == null) Palette.textSecondary else FitInk.deep(FitInk.strength),
                maxLines = 1,
            )
            Spacer(Modifier.height(14.dp))
            TemplateGrid(pending) { split -> if (pending == split) onPick(split) else pending = split }
        }
    }
}

private fun RoutineExercise.compactSummary(timed: Boolean): String {
    if (sets <= 0) return "No sets"
    val low = (0 until sets).minOf { target(it).reps }
    val high = (0 until sets).maxOf { target(it).reps }
    fun targetText(value: Int) = if (timed) setDuration(value) else value.toString()
    val range = if (low == high) targetText(low) else "${targetText(low)}–${targetText(high)}"
    val unit = if (timed) "" else if (high == 1) " rep" else " reps"
    return "$sets ${if (sets == 1) "set" else "sets"} · $range$unit"
}

/** One exercise in the routine: art, name, moves, then the set, rep, weight and rest steppers. */
@Composable
private fun ExerciseEditCard(
    index: Int,
    count: Int,
    item: RoutineExercise,
    cardExpanded: Boolean,
    toggleCard: (() -> Unit)?,
    defaultRest: Int,
    showTypePicker: Boolean,
    showOptions: Boolean,
    initialEntry: SetEntry?,
    onChange: (RoutineExercise) -> Unit,
    onMove: (Int) -> Unit,
    onReplace: () -> Unit,
    onDuplicate: () -> Unit,
    groupSize: Int,
    onLink: () -> Unit,
    onUnlink: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ex = ExerciseLibrary.find(item.exerciseId)
    val linked = item.supersetId != null
    val timed = ex?.measure == Measure.SECONDS
    var pounds by rememberSaveable(item.exerciseId) { mutableStateOf(initialEntry?.pounds ?: false) }
    val enabled = item.restSec > 0
    var previousRest by rememberSaveable(item.exerciseId) { mutableIntStateOf(item.restSec.takeIf { it > 0 } ?: defaultRest) }
    SoftCard(modifier.then(if (linked) Modifier.border(1.dp, Palette.accent, RoundedCornerShape(26.dp)) else Modifier), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).then(if (linked) Modifier.clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onLink) else Modifier), contentAlignment = Alignment.Center) {
                ExerciseThumb(ex, 42.dp)
                if (linked) {
                    val groupName = if (groupSize > 2) "circuit" else "superset"
                    Icon(Icons.Outlined.Link, "Edit $groupName ${item.supersetId}",
                        Modifier.align(Alignment.BottomEnd).size(20.dp).background(Palette.surface, CircleShape)
                            .padding(1.dp), tint = Palette.accent)
                } else {
                    Box(Modifier.align(Alignment.TopStart).size(20.dp).clip(CircleShape).background(Palette.textPrimary),
                        contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.background)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            val header = if (toggleCard == null) Modifier else Modifier
                .clickable(role = Role.Button, onClickLabel = if (cardExpanded) "Collapse exercise" else "Expand exercise",
                    onClick = toggleCard)
                .semantics { stateDescription = if (cardExpanded) "Expanded" else "Collapsed" }
                .heightIn(min = 48.dp)
            Row(Modifier.weight(1f).then(header).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(ex?.name ?: item.exerciseId, style = headingStyle(18.sp), color = Palette.textPrimary)
                    if (!cardExpanded) Text(item.compactSummary(timed),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    else ex?.let { Text(it.equipmentLabel, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary) }
                }
                if (toggleCard != null) Icon(if (cardExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    null, Modifier.size(22.dp), tint = Palette.textSecondary)
            }
            if (cardExpanded) GlassIconButton({
                if (enabled) previousRest = item.restSec
                onChange(item.copy(restSec = if (enabled) 0 else previousRest))
            }, Modifier.semantics {
                stateDescription = if (enabled) restDuration(item.restSec) else "Off"
                selected = enabled
            }, prominent = enabled, size = 38.dp) {
                Icon(Icons.Outlined.Timer, "Rest timer", Modifier.size(20.dp))
            }
            Spacer(Modifier.width(4.dp))
            Box {
                var expanded by remember { mutableStateOf(showOptions) }
                GlassIconButton({ expanded = true }, size = 38.dp) {
                    Icon(Icons.Filled.MoreHoriz, "Exercise options", Modifier.size(20.dp))
                }
                GlassMenu(expanded, { expanded = false }) {
                    if (index > 0) GlassMenuItem("Move up", { expanded = false; onMove(-1) })
                    if (index < count - 1) GlassMenuItem("Move down", { expanded = false; onMove(1) })
                    GlassMenuItem("Replace exercise", { expanded = false; onReplace() })
                    if (count > 1) GlassMenuItem(if (linked) "Edit superset/circuit" else "Create superset/circuit", { expanded = false; onLink() })
                    GlassMenuItem("Duplicate exercise", { expanded = false; onDuplicate() })
                    GlassMenuItem("Remove exercise", { expanded = false; onRemove() }, destructive = true)
                }
            }
        }
        if (!cardExpanded) return@SoftCard
        Spacer(Modifier.height(12.dp))
        val targets = List(item.sets) { item.target(it) }
        var editing by remember { mutableStateOf(initialEntry) }
        editing?.let { entry ->
            RoutineSetEditor(item, entry, { editing = null }) { changed, lb ->
                if (entry.kind == TargetKind.WEIGHT) pounds = lb
                onChange(changed)
                editing = null
            }
        }
        val largeTargets = targets.any { it.weightKg >= 1000 || it.reps >= 1000 || (it.restSec ?: item.restSec) >= 6000 }
        targets.forEachIndexed { position, target ->
            if (position > 0) Spacer(Modifier.height(8.dp))
            fun change(value: SetTarget) {
                onChange(item.withTargets(targets.toMutableList().apply { set(position, value) }))
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val restVisible = enabled && !linked
                val stacked = maxWidth < 312.dp || LocalDensity.current.fontScale > 1.1f || largeTargets
                Column {
                    if (position == 0) {
                        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            @Composable fun caption(text: String, area: Modifier) {
                                Text(text, area, style = MaterialTheme.typography.labelSmall,
                                    color = Palette.textSecondary, textAlign = TextAlign.Center)
                            }
                            caption("SET", Modifier.width(48.dp))
                            caption(if (pounds) "LB" else "KG", Modifier.weight(1f))
                            caption(if (timed) "TIME" else "REPS", Modifier.weight(1f))
                            if (restVisible && !stacked) caption("REST", Modifier.weight(1f))
                            Spacer(Modifier.width(48.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        var expanded by rememberSaveable { mutableStateOf(showTypePicker && position == 1) }
                        Box {
                            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Set options") { expanded = true },
                                contentAlignment = Alignment.Center) {
                                Text(target.type.mark.ifEmpty { "${targets.take(position + 1).count { it.type.working }}" }, Modifier.border(1.dp, Palette.hairline, CircleShape).padding(8.dp),
                                    style = MaterialTheme.typography.labelLarge, color = if (target.type.working) Palette.textPrimary else Palette.warning)
                            }
                            GlassMenu(expanded, { expanded = false }) {
                                SetTypeMenu(target.type) { expanded = false; change(target.copy(type = it)) }
                                GlassMenuSeparator()
                                GlassMenuItem("Duplicate set", {
                                    expanded = false
                                    onChange(item.withTargets(targets.toMutableList().apply { add(position + 1, target) }))
                                }, enabled = targets.size < 30)
                            }
                        }
                        TargetButton(if (target.weightKg > 0) displayedWeight(target.weightKg, pounds) else "—",
                            if (pounds) "lb" else "kg", "Edit weight for set ${position + 1}", Modifier.weight(1f)) {
                            editing = SetEntry(TargetKind.WEIGHT, position, pounds)
                        }
                        TargetButton(if (timed) setDuration(target.reps) else target.reps.toString(),
                            if (timed) "" else "reps", if (timed) "Edit duration" else "Edit reps", Modifier.weight(1f)) {
                            editing = SetEntry(if (timed) TargetKind.DURATION else TargetKind.REPS, position)
                        }
                        if (restVisible && !stacked) {
                            TargetButton(restDuration(item.restAfter(position)), "", "Edit rest after set ${position + 1}", Modifier.weight(1f), rest = true) {
                                editing = SetEntry(TargetKind.REST, position)
                            }
                        }
                        SmallIcon(Icons.Filled.Remove, "Delete set", enabled = targets.size > 1) {
                            onChange(item.withTargets(targets.filterIndexed { i, _ -> i != position }))
                        }
                    }
                    if (restVisible && stacked) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.weight(1f).height(1.dp).background(Palette.divider))
                            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClickLabel = "Edit rest after set ${position + 1}") {
                                    editing = SetEntry(TargetKind.REST, position)
                                }, contentAlignment = Alignment.Center) {
                                Text(restDuration(item.restAfter(position)), Modifier.border(1.dp, Palette.hairline,
                                    RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                                    color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(Modifier.weight(1f).height(1.dp).background(Palette.divider))
                        }
                    }
                }
            }
        }
        val addSet: (() -> Unit)? = if (targets.size < 30) ({
            onChange(item.withTargets(targets + targets.last().copy(type = SetType.NORMAL)))
        }) else null
        GroupActions(item.supersetId, groupSize, onLink.takeIf { count > 1 }, onUnlink, addSet)
        // Single exercises show rest beside each set; a round has one rest for everyone in it.
        if (enabled && linked) {
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Round rest", Modifier.weight(1f).padding(start = 6.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                StepButton(Icons.Filled.Remove, "Less rest") { onChange(item.copy(restSec = (item.restSec - 10).coerceAtLeast(10))) }
                Text(restDuration(item.restSec), Modifier.padding(horizontal = 6.dp), style = headingStyle(17.sp, 0f).copy(fontFeatureSettings = "tnum"),
                    color = Palette.textPrimary)
                StepButton(Icons.Filled.Add, "More rest") { onChange(item.copy(restSec = (item.restSec + 10).coerceAtMost(300))) }
            }
        }
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size(20.dp), tint = if (enabled) Palette.textSecondary else Palette.textMuted.copy(alpha = 0.4f)) }
}

/** A labelled value between minus and plus buttons on a soft capsule. */
@Composable
internal fun SetTypeMenu(selected: SetType, onSelect: (SetType) -> Unit) {
    SetType.entries.forEach { type ->
        GlassMenuItem(type.label, { onSelect(type) }, selected = type == selected)
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
    GlassIconButton(onClick) { Icon(icon, label, Modifier.size(16.dp)) }

/** Selection belongs to the whole picker, independent of the current page and filters. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExercisePickerSheet(
    replacing: Boolean, already: Set<String>, onDismiss: () -> Unit, copying: Boolean = false,
    start: ExercisePickerStart = ExercisePickerStart(), onAdd: (List<Exercise>) -> Unit,
) {
    val catalog = if (LocalManualActivityPreview.current) ExerciseLibrary.builtIns else ExerciseLibrary.all
    var picked by rememberSaveable { mutableStateOf(start.selected) }
    val single = copying || replacing
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.94f).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlassTextButton(onDismiss) { Text("Cancel") }
                Text(if (copying) "Copy exercise" else if (replacing) "Replace exercise" else "Add exercises",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center, color = Palette.textPrimary)
                Spacer(Modifier.width(76.dp))
            }
            ExerciseBrowser(catalog, Modifier.weight(1f).padding(horizontal = 16.dp), start,
                create = if (copying) null else { query ->
                    CustomExerciseButton(query) { created ->
                        val selected = if (replacing) emptyList() else picked.mapNotNull { ExerciseLibrary.find(it) }
                        onAdd(selected + created)
                    }
                },
            ) { ex ->
                val on = ex.id in picked
                ExerciseBrowserRow(ex, {
                    picked = picked.toggleExercise(ex.id, single)
                }, checked = on, inRoutine = ex.id in already) {
                    val icon = when {
                        on -> Icons.Filled.Check
                        copying -> Icons.Filled.ContentCopy
                        replacing -> Icons.Filled.SwapHoriz
                        else -> Icons.Filled.Add
                    }
                    Icon(icon, null, Modifier.size(32.dp)
                        .background(if (on) Palette.textPrimary else Palette.background, RoundedCornerShape(10.dp))
                        .padding(6.dp), tint = if (on) Palette.background else Palette.textPrimary)
                }
            }
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                val n = picked.size
                val bg by animateColorAsState(if (n > 0) Palette.textPrimary else Palette.surfaceHigh, label = "add")
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp)).background(bg)
                        .clickable(enabled = n > 0, role = Role.Button) { onAdd(picked.mapNotNull { ExerciseLibrary.find(it) }) }.pressSquish(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            copying -> if (n == 0) "Choose an exercise" else "Copy details"
                            replacing -> if (n == 0) "Choose a replacement" else "Replace exercise"
                            n == 0 -> "Select exercises"
                            n == 1 -> "Add 1 exercise"
                            else -> "Add $n exercises"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (n > 0) Palette.background else Palette.textMuted,
                    )
                }
            }
        }
    }
}
