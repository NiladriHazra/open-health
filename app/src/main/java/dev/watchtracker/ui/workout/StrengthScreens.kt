package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.PersonalRecord
import dev.watchtracker.domain.workout.PrKind
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.TrendLine
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.domain.workout.RoutineMath
import dev.watchtracker.domain.workout.TrainingCalendar
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)

internal fun PersonalRecord.valueText(): String = when (kind) {
    PrKind.EST_1RM, PrKind.HEAVIEST -> "${kg(value)} kg"
    PrKind.SESSION_VOLUME -> tonnage(value)
    PrKind.MOST_REPS -> if (ExerciseLibrary.find(exerciseId)?.measure == Measure.SECONDS) "${value.toInt()} s" else "${value.toInt()} reps"
}

/** Strength tab: the week at a glance, Atom's planner, routines, recent records and history. */
internal fun LazyListScope.strengthTab(
    routines: List<Routine>,
    sessions: List<StrengthSession>,
    records: List<PersonalRecord>,
    onStartEmpty: () -> Unit,
    onStartRoutine: (Routine) -> Unit,
    onEditRoutine: (Routine?) -> Unit,
    actions: RoutineActions,
    onOpenSession: (StrengthSession) -> Unit,
    onHistory: () -> Unit,
    onBrowse: () -> Unit,
    onOpenExercise: (String) -> Unit,
    preview: Boolean,
    planCard: @Composable () -> Unit,
) {
    item(key = "hero") { StrengthHero(sessions) }
    item(key = "start") { planCard() }
    if (sessions.isNotEmpty()) item(key = "strength_overview") { StrengthOverview(sessions, onOpenExercise) }
    routineRows(routines, onStartRoutine, onEditRoutine, actions, preview)
    if (records.isNotEmpty()) {
        item(key = "prHead") { SectionHeader("Recent records") }
        item(key = "prs") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                items(records.take(8), key = { "pr:${it.sessionId}:${it.exerciseId}:${it.kind}" }) { pr -> RecordTile(pr) { onOpenExercise(pr.exerciseId) } }
            }
        }
    }
    workoutPreview(sessions, onOpenSession, onHistory)
    if (sessions.isEmpty()) {
        item(key = "histEmpty") {
            SoftCard {
                EmptyCardRow(Icons.Outlined.FitnessCenter, FitInk.strength, "No workouts logged yet", "Plan one above, start a routine or log freely", dev.watchtracker.R.drawable.art_workout)
            }
        }
    }
}

internal data class RoutineActions(
    val edit: (Routine) -> Unit,
    val duplicate: (Routine) -> Unit,
    val delete: (Routine) -> Unit,
    val menuId: Long? = null,
    val shelf: RoutineShelf = RoutineShelf(),
)

internal fun LazyListScope.routineRows(
    routines: List<Routine>,
    onStartRoutine: (Routine) -> Unit,
    onEditRoutine: (Routine?) -> Unit,
    actions: RoutineActions,
    preview: Boolean,
) {
    val shelf = actions.shelf
    item(key = "routinesHead") {
        RoutineOptions(routines, shelf, preview) { onEditRoutine(null) }
    }
    if (routines.isEmpty()) {
        item(key = "routines") { RoutineInvite { onEditRoutine(null) } }
        return
    }
    val (pinned, rest) = routines.pinnedFirst(shelf.pins)
    val collapsible = pinned.isNotEmpty() && rest.isNotEmpty()
    val visible = if (collapsible && !shelf.expanded) pinned else pinned + rest
    val inlineMore = collapsible && !shelf.expanded && !shelf.listView && visible.size % 2 == 1
    visible.chunked(if (shelf.listView) 1 else 2).forEach { row ->
        item(key = "routines:${row.first().id}") {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                val addMore = inlineMore && row.size == 1
                if ((row.size == 1 && !addMore) || maxWidth < 328.dp || LocalDensity.current.fontScale > 1.15f) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { r -> RoutineCard(r, { onStartRoutine(r) }, { onEditRoutine(r) }, actions, Modifier.fillMaxWidth()) }
                        if (addMore) ShowMoreRoutines(rest.size, shelf, Modifier.fillMaxWidth().height(52.dp))
                    }
                } else {
                    // A name that wraps gives its neighbour the same height.
                    var nameLines by remember(row.map { it.name }) { mutableStateOf(1) }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { r ->
                            RoutineCard(r, { onStartRoutine(r) }, { onEditRoutine(r) }, actions, Modifier.weight(1f),
                                nameLines) { nameLines = maxOf(nameLines, it) }
                        }
                        if (addMore) ShowMoreRoutines(rest.size, shelf, Modifier.weight(1f).align(Alignment.CenterVertically).height(116.dp))
                    }
                }
            }
        }
    }
    if (collapsible && !inlineMore) item(key = "routine-expand") {
        TextButton({ shelf.expanded = !shelf.expanded }, modifier = Modifier.fillMaxWidth()) {
            Text(if (shelf.expanded) "Show pins only" else "See ${rest.size} more", color = Palette.textPrimary)
        }
    }
}

@Composable
private fun ShowMoreRoutines(count: Int, shelf: RoutineShelf, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(22.dp)).background(Palette.surfaceHigh)
        .clickable(role = Role.Button) { shelf.expanded = true }, contentAlignment = Alignment.Center) {
        Text("See $count more", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
    }
}

/** "4,320 kg" as ("4,320", "kg"), "12.3 t" as ("12.3", "t"). */
internal fun tonnageParts(kg: Double): Pair<String, String> = tonnage(kg).split(' ').let { it[0] to it.getOrElse(1) { "" } }

/**
 * The week at a glance: workouts against your usual week on the gauge, the days trained, and
 * this week's volume, hard sets and streak.
 */
@Composable
private fun StrengthHero(sessions: List<StrengthSession>) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val dates = remember(sessions) { sessions.map { it.start.atZone(zone).toLocalDate() } }
    val thisWeek = sessions.filter { !it.start.atZone(zone).toLocalDate().isBefore(monday) }
    val lastWeek = sessions.filter { val d = it.start.atZone(zone).toLocalDate(); !d.isBefore(monday.minusWeeks(1)) && d.isBefore(monday) }
    val target = remember(dates) { TrainingCalendar.weeklyTarget(dates, today) }
    val done = thisWeek.size
    val volume = thisWeek.sumOf { it.volumeKg }
    val lastVolume = lastWeek.sumOf { it.volumeKg }
    val weeks = remember(dates, monday) { (11 downTo 0).map { monday.minusWeeks(it.toLong()) }.map { w -> w to dates.count { it >= w && it < w.plusWeeks(1) }.toDouble() } }
    val minutes = thisWeek.sumOf { it.activeDuration?.toMinutes() ?: 0L }
    WeekCard(
        Icons.Outlined.FitnessCenter, "Workouts this week", "$done", "of $target",
        when {
            sessions.isEmpty() -> "None logged yet"
            done >= target -> "Your usual week is done"
            else -> "${target - done} more for your usual"
        },
        done >= target && done > 0, weeks, target.toDouble(), FitInk.strength, { "${it.toInt()}" },
    ) {
        val (v, u) = tonnageParts(volume)
        StatCell(
            if (lastVolume > 0 && volume > 0) "Volume, ${if (volume >= lastVolume) "+" else ""}${((volume - lastVolume) / lastVolume * 100).toInt()}%" else "Volume",
            v, u,
        )
        StatDivider()
        StatCell("Hard sets", "${thisWeek.sumOf { it.workSets.size }}")
        StatDivider()
        StatCell("Time", if (minutes >= 60) "${minutes / 60}h ${minutes % 60}" else "$minutes", if (minutes >= 60) "m" else "min")
    }
}

/** Inviting empty state for routines: a fan of exercise art and one clear action. */
@Composable
private fun RoutineInvite(onNew: () -> Unit) {
    SoftCard(onClick = onNew) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(112.dp).height(64.dp)) {
                listOf("back_squat", "barbell_bench_press", "pull_up").forEachIndexed { i, id ->
                    ExerciseThumb(ExerciseLibrary.find(id), 60.dp, Modifier.offset(x = (i * 26).dp, y = if (i == 1) 0.dp else 4.dp).shadow(2.dp, RoundedCornerShape(16.dp)))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Build your first routine", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text("Start from Push, Pull or Legs", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, "New routine", Modifier.size(18.dp), tint = Palette.textSecondary)
        }
    }
}

@Composable
private fun RoutineCard(r: Routine, onStart: () -> Unit, onEdit: () -> Unit, actions: RoutineActions, modifier: Modifier = Modifier,
    nameLines: Int = 1, onNameLines: (Int) -> Unit = {}) {
    var menu by remember(r.id) { mutableStateOf(actions.menuId == r.id) }
    var deleting by rememberSaveable(r.id) { mutableStateOf(false) }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete routine?") },
        text = { Text("Remove “${r.name}” from your templates?") },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } },
        confirmButton = { TextButton({ deleting = false; actions.delete(r) }, destructive = true) { Text("Delete") } })
    val groups = RoutineMath.setsByGroup(r.exercises)
    val minutes = RoutineMath.estimateMinutes(r.exercises)
    SoftCard(modifier, onClick = onEdit, padding = 12.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (actions.shelf.listView) RoutineLabel(r, Modifier.weight(1f))
            else BoxWithConstraints(Modifier.weight(1f).height(48.dp)) {
                val limit = if (maxWidth >= 106.dp) 3 else if (maxWidth >= 76.dp) 2 else 1
                r.exercises.take(limit).forEachIndexed { i, e ->
                    ExerciseThumb(ExerciseLibrary.find(e.exerciseId), 46.dp, Modifier.offset(x = (i * 30).dp).shadow(2.dp, RoundedCornerShape(12.dp)))
                }
            }
            Box {
                IconButton({ menu = true }) {
                    Icon(Icons.Filled.MoreHoriz, "Options for ${r.name}", tint = Palette.textPrimary)
                }
                GlassMenu(menu, { menu = false }) {
                    GlassMenuItem("Edit workout", { menu = false; actions.edit(r) })
                    GlassMenuItem("Duplicate", { menu = false; actions.duplicate(r) })
                    GlassMenuItem("Delete", { menu = false; deleting = true }, destructive = true)
                }
            }
        }
        if (actions.shelf.listView) return@SoftCard
        Spacer(Modifier.height(10.dp))
        Text(r.name, style = headingStyle(18.sp), color = Palette.textPrimary, minLines = nameLines, maxLines = 2,
            onTextLayout = { onNameLines(it.lineCount) }, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text("${r.exercises.size} exercises · ~$minutes min", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Spacer(Modifier.height(6.dp))
        // The muscles it trains, as one thin bar in their colours.
        val total = groups.sumOf { it.second }.coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            groups.forEach { (g, n) -> Box(Modifier.weight(n.toFloat() / total).height(6.dp).background(g.theme().fill)) }
        }
        Text(
            groups.take(3).joinToString(", ") { it.first.label },
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = Palette.textMuted,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(20.dp)).background(Palette.textPrimary)
                .clickable(role = Role.Button, onClickLabel = "Start ${r.name}", onClick = onStart).pressSquish(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = Palette.background)
            Spacer(Modifier.width(6.dp))
            Text("Start", style = MaterialTheme.typography.labelLarge, color = Palette.background)
        }
    }
}

/** A muscle group as a small tinted pill in its own colour. */
@Composable
internal fun GroupPill(g: dev.watchtracker.domain.workout.MuscleGroup, count: Int? = null) {
    val c = g.theme().fill
    Text(
        if (count != null) "${g.label} $count" else g.label,
        Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = FitInk.deep(c),
        maxLines = 1,
    )
}

@Composable
private fun RecordTile(pr: PersonalRecord, onClick: () -> Unit) {
    val ex = ExerciseLibrary.find(pr.exerciseId)
    SoftCard(Modifier.width(196.dp), onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingIcon(Icons.Outlined.EmojiEvents, FitInk.amber, size = 44.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(pr.valueText(), style = headingStyle(22.sp), color = Palette.textPrimary, maxLines = 1)
                pr.previous?.let { Text("was ${pr.copy(value = it).valueText()}", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(ex?.name ?: pr.exerciseId, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text("${pr.kind.label} · ${dayFormat.format(pr.date.atZone(ZoneId.systemDefault()))}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
    }
}

/** One logged session: a ring split by the muscle groups it trained, the totals, and its sets. */
@Composable
internal fun SessionRow(s: StrengthSession, onClick: () -> Unit) {
    val volume = remember(s) { s.volumeKg }
    val setCount = remember(s) { s.sets.count { it.done && it.type.working } }
    val byGroup = remember(s) { StrengthMath.setsByGroup(listOf(s)).filterKeys { it != dev.watchtracker.domain.workout.MuscleGroup.CONDITIONING } }
    val top = byGroup.maxByOrNull { it.value }?.key
    SoftCard(shape = RoundedCornerShape(40.dp), onClick = onClick, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingIcon(
                Icons.Outlined.FitnessCenter,
                top?.theme()?.fill ?: FitInk.strength,
                size = 54.dp,
                segments = byGroup.entries.sortedByDescending { it.value }.map { it.key.theme().fill to it.value.toFloat() },
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        dayFormat.format(s.start.atZone(ZoneId.systemDefault())),
                        s.activeDuration?.let(::clock),
                        tonnage(volume).takeIf { volume > 0 },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                    maxLines = 1,
                )
            }
            Column(Modifier.padding(end = 10.dp), horizontalAlignment = Alignment.End) {
                Text("$setCount", style = headingStyle(22.sp), color = Palette.textPrimary)
                Text("sets", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
            }
        }
    }
}

/** One exercise over time: estimated 1RM trend, records and every set logged. */
@Composable
internal fun ExerciseProgress(exerciseId: String, sessions: List<StrengthSession>, records: List<PersonalRecord>, onBack: () -> Unit, startGuide: Boolean = false) {
    BackHandler(onBack = onBack)
    val zone = ZoneId.systemDefault()
    val logs = remember(sessions, exerciseId) {
        sessions.mapNotNull { session ->
            val rows = session.sets.filter { it.exerciseId == exerciseId && it.done && it.type.working }
            if (rows.isEmpty()) null else session to rows
        }
    }
    val ex = ExerciseLibrary.find(exerciseId)
    if (ex == null) {
        LazyColumn(Modifier.fillMaxSize().background(Palette.background).windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ScreenHeader("Unavailable exercise", onBack) }
            items(logs, key = { it.first.id }) { (session, rows) ->
                Panel(title = session.start.atZone(zone).format(fitDate)) { CompletedSets(rows, null) }
            }
        }
        return
    }
    val history = remember(sessions, exerciseId, zone) { StrengthMath.e1RmHistory(exerciseId, sessions, zone) }
    var selected by remember { mutableStateOf(history.lastOrNull()?.first ?: LocalDate.now()) }
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 110.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "head") { ScreenHeader(ex.name, onBack, "${ex.primary.label} · ${ex.equipmentLabel} · ${ex.pattern.label}") }
            item(key = "about") {
                SoftCard {
                    ExerciseAbout(ex, startGuide)
                    if (logs.isEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text("Your history starts with your first completed working set.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    } else {
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val best = history.maxOfOrNull { it.second }
                            StatCell("Sessions", "${logs.size}")
                            StatDivider()
                            StatCell("Sets", "${logs.sumOf { it.second.size }}")
                            StatDivider()
                            if (ex.measure == Measure.WEIGHT_REPS && best != null) StatCell("Best 1RM", kg(StrengthMath.roundTo(best, 0.5)), "kg")
                            else StatCell("Best", "${logs.maxOf { it.second.maxOf { set -> set.reps } }}", if (ex.measure == Measure.SECONDS) "s" else "reps")
                        }
                    }
                }
            }
            if (ex.measure == Measure.WEIGHT_REPS && history.size >= 2) {
                item(key = "trend") {
                    Panel(title = "Estimated 1RM", theme = ex.group.theme()) {
                        TrendLine(history.map { it.first to it.second }, selected, { selected = it }, ex.group.theme().fill, format = { kg(it) }, unit = "kg")
                    }
                }
            }
            val prs = records.filter { it.exerciseId == exerciseId }
            if (prs.isNotEmpty()) {
                item(key = "prs") {
                    Panel(title = "Records", theme = CardThemes.goals) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            PrKind.entries.mapNotNull { k -> prs.filter { it.kind == k }.maxByOrNull { it.value } }.forEach { pr ->
                                Row {
                                    Text(pr.kind.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                                    Text(pr.valueText(), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                                }
                            }
                        }
                    }
                }
            }
            items(logs, key = { "log:${it.first.id}" }) { (s, rows) ->
                Panel(title = dayFormat.format(s.start.atZone(zone)), theme = ex.group.theme()) {
                    rows.forEachIndexed { i, set ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
                            Text(
                                when (ex.measure) {
                                    Measure.WEIGHT_REPS -> "${kg(set.weightKg)} kg × ${set.reps}"
                                    Measure.REPS -> optionalLoad(set.weightKg) + "${set.reps} reps"
                                    Measure.SECONDS -> optionalLoad(set.weightKg) + "${set.reps} s"
                                },
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Palette.textPrimary,
                            )
                            if (ex.measure == Measure.WEIGHT_REPS) {
                                Text("e1RM ${kg(StrengthMath.roundTo(StrengthMath.epley1Rm(set.weightKg, set.reps), 0.5))}", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
                            }
                        }
                    }
                }
            }
        }
        StatusBarScrim()
    }
}

/** A logged session: per-exercise sets, totals and the records it set. */
@Composable
internal fun SessionDetail(session: StrengthSession, records: List<PersonalRecord>, onBack: () -> Unit, onOpenExercise: ((String) -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    BackHandler(onBack = onBack)
    val zone = ZoneId.systemDefault()
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 8.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 110.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "head") { ScreenHeader(session.name, onBack, dayFormat.format(session.start.atZone(zone)),
                action = if (session.id > 0L) ({ WorkoutShare(session.shareCard()) }) else null) }
            item(key = "stats") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Active", session.activeDuration?.let(::clock) ?: "-", Modifier.weight(1f))
                    StatTile("Sets", "${session.sets.count { it.done }}", Modifier.weight(1f))
                    StatTile("Volume", tonnage(session.volumeKg), Modifier.weight(1f))
                }
            }
            item(key = "timing") { SessionTiming(session) }
            item(key = "muscles") { SessionMuscles(session) }
            val prs = records.filter { it.sessionId == session.id }
            if (prs.isNotEmpty()) {
                item(key = "prs") { RecordsCelebration(prs) }
            }
            session.sets.groupBy { it.exerciseId to it.position }.entries.forEachIndexed { index, (_, logged) ->
                val id = logged.first().exerciseId
                val ex = ExerciseLibrary.find(id)
                item(key = "ex:$index") {
                    Panel(title = ex?.name ?: "Unavailable exercise", theme = ex?.group?.theme(),
                        onClick = onOpenExercise?.takeIf { ex != null }?.let { open -> { open(id) } }) {
                        logged.first().supersetId?.let { group ->
                            val count = session.sets.filter { it.supersetId == group }.distinctBy { it.position }.size
                            Text(if (count > 2) "Circuit $group" else "Superset $group", style = MaterialTheme.typography.labelLarge, color = Palette.accent)
                        }
                        CompletedSets(logged, ex?.measure)
                    }
                }
            }
            if (onDelete != null) item(key = "delete") {
                HoldToConfirmButton("Hold to delete workout", onHold = { onDelete(); onBack() }, Modifier.padding(top = 12.dp))
            }
        }
        StatusBarScrim()
    }
}

@Composable
private fun RecordsCelebration(prs: List<PersonalRecord>) {
    Panel(title = "New records", theme = CardThemes.goals, trailing = {
        Atom(size = 28.dp, color = AtomColor.LEMON, expression = AtomExpression.EXCITED, motion = AtomMotion.CELEBRATE, appear = false)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            prs.forEach { pr ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(ExerciseLibrary.find(pr.exerciseId)?.name ?: pr.exerciseId, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text(pr.kind.label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(pr.valueText(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        pr.previous?.let { Text("was ${pr.copy(value = it).valueText()}", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted) }
                    }
                }
            }
        }
    }
}

/** Saved workout recap with persistent actions when there is room. */
@Composable
internal fun FinishedScreen(
    summary: FinishedSummary,
    source: Routine?,
    onUpdate: (Long?, String, List<RoutineExercise>) -> Unit,
    onDone: () -> Unit,
) {
    val s = summary.session
    val celebrated = rememberSaveable(s.id) { mutableStateOf(false) }
    var reviewing by rememberSaveable(s.id) { mutableStateOf(false) }
    var editing by rememberSaveable(s.id) { mutableStateOf(false) }
    val template = source?.takeIf { it.id == s.routineId }
    if (reviewing) {
        SessionDetail(s, summary.records, onBack = { reviewing = false })
        return
    }
    if (editing) {
        val draft = remember(template, summary) {
            summary.templateDraft ?: template?.withCompletedSets(summary.exercises) ?: summary.completedTemplate()
        }
        RoutineEditor(draft, onBack = { editing = false }, onSave = { name, items ->
            onUpdate(template?.id, name, items)
        }, onDelete = null)
        return
    }
    BackHandler { if (!summary.savingTemplate) onDone() }
    val groups = remember(s.sets) { s.sets.filter { it.done }.groupBy { it.position to it.exerciseId }.values.toList() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        val scale = LocalDensity.current.fontScale
        val scrolling = androidx.compose.foundation.lazy.rememberLazyListState()
        val failed = summary.templateDraft != null && !summary.savingTemplate && !summary.templateSaved
        val pin = maxHeight >= (if (failed) 394.dp else 312.dp) * scale
        val actions = @Composable {
            Column(Modifier.fillMaxWidth().padding(start = if (pin) 16.dp else 0.dp, end = if (pin) 16.dp else 0.dp,
                top = 8.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!summary.savingTemplate) PillButton("Done", onDone, Modifier.ownRow().heightIn(min = 42.dp))
                if (failed) {
                    Text("Couldn’t save. Your edits are still here.", style = MaterialTheme.typography.bodyMedium,
                        color = Palette.textSecondary)
                }
                RecapLinks(
                    templateLabel = when {
                        summary.savingTemplate -> "Saving template…"
                        summary.templateSaved -> "Template saved"
                        template == null -> "Save as template"
                        else -> "Update template"
                    },
                    onTemplate = if (summary.savingTemplate || summary.templateSaved) null else ({ editing = true }),
                    onView = { reviewing = true },
                )
            }
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (pin) -WorkoutActionOverlap else 0.dp)) {
            LazyColumn(
                state = scrolling,
                modifier = Modifier.weight(1f).fillMaxWidth().then(if (pin) Modifier.workoutListEdge(scrolling) else Modifier),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp,
                    bottom = if (pin) WorkoutActionOverlap + 12.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "title:${s.id}") {
                    Applause(celebrated)
                    Text(s.name, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    val start = s.start.atZone(ZoneId.systemDefault())
                    Text("Started · ${dayFormat.format(start)} · ${start.format(DateTimeFormatter.ofPattern("h:mm a"))}",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    summary.watchConfirmed?.let { confirmed ->
                        Text(if (confirmed) "Saved on phone · Watch confirmed"
                            else "Saved on phone · Watch unconfirmed",
                            style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
                item(key = "stats") {
                    SoftCard {
                        val elapsed = s.totalDuration?.let(::clock) ?: "–"
                        val active = s.activeDuration?.let(::clock) ?: "–"
                        Row(Modifier.fillMaxWidth()) {
                            DurationCell(elapsed, "Total time", Modifier.weight(1f))
                            DurationCell(active, "Active time", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(15.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            listOf("Sets" to summary.completedSets.toString(), "Reps" to summary.reps.toString(),
                                "Volume" to "${kg(s.volumeKg)} kg").forEach { (label, value) ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(value, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                                }
                            }
                        }
                        val notes = listOfNotNull(
                            s.effort?.takeIf { it in 1..10 }?.let { "Effort $it/10 · ${effortWords[it - 1]}" },
                            s.totalDuration?.let { total -> s.activeDuration?.takeIf { it < total }?.let { "Paused ${clock(total.minus(it))}" } },
                            summary.skippedSets.takeIf { it > 0 }?.let { "$it skipped" },
                        )
                        if (notes.isNotEmpty()) Text(notes.joinToString(" · "), Modifier.align(Alignment.CenterHorizontally)
                            .padding(top = 12.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                    }
                }
                if (summary.records.isNotEmpty()) item(key = "prs") { RecordsCelebration(summary.records) }
                groups.forEachIndexed { index, sets ->
                    item(key = "completed:$index") {
                        val exercise = ExerciseLibrary.find(sets.first().exerciseId)
                        SoftCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ExerciseThumb(exercise, 38.dp)
                                Text(exercise?.name ?: "Unavailable exercise", style = MaterialTheme.typography.titleSmall,
                                    color = Palette.textPrimary)
                            }
                            CompletedSets(sets, exercise?.measure)
                        }
                    }
                }
                if (!pin) item(key = "actions") { actions() }
            }
            if (pin) actions()
        }
    }
}

private fun optionalLoad(load: Double): String = if (load > 0) "${kg(load)} kg · " else ""
