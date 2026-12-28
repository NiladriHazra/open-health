package dev.watchtracker.ui.buddies

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.domain.buddy.*
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

internal val checkDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
internal val checkTime = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

internal data class CheckInStart(
    val alphabetical: Boolean = false,
    val pendingSort: Boolean? = null,
    val draft: Routine? = null,
    val calendarDate: LocalDate? = null,
)

@Composable
internal fun ScheduledCheckIns(buddy: Buddy, tint: Color, actions: BuddyActions) {
    val context = LocalContext.current
    val preview = dev.watchtracker.ui.screens.isAtomPreview()
    val consent = remember(context, preview) { !preview && SettingsStore(context).aiConsent }
    Column { CheckInPanel(listOf(buddy), consent, buddy.id, actions::saveBuddy, !preview, CheckInStart(), tint, null) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CheckInSheet(
    buddies: List<Buddy>, consent: Boolean, defaultBuddy: String, save: (Buddy) -> Unit,
    persistSort: Boolean = true, start: CheckInStart = CheckInStart(), close: () -> Unit,
) {
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
            CheckInPanel(buddies, consent, defaultBuddy, save, persistSort, start, null, close)
        }
    }
}

@Composable
private fun ColumnScope.CheckInPanel(
    buddies: List<Buddy>, consent: Boolean, defaultBuddy: String, save: (Buddy) -> Unit,
    persistSort: Boolean, start: CheckInStart, tint: Color?, close: (() -> Unit)?,
) {
    val context = LocalContext.current
    val prefs = remember(context, persistSort) {
        if (persistSort) context.getSharedPreferences("check_ins", Context.MODE_PRIVATE) else null
    }
    var alphabetical by rememberSaveable { mutableStateOf(prefs?.getBoolean("alphabetical", false) ?: start.alphabetical) }
    var pendingSort by rememberSaveable { mutableStateOf(start.pendingSort) }
    var search by rememberSaveable { mutableStateOf("") }
    var ownerId by rememberSaveable { mutableStateOf(defaultBuddy) }
    var editorId by rememberSaveable { mutableStateOf(start.draft?.id) }
    var resume by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(LocalDateTime.now(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val time = LocalDateTime.now()
                value = time
                // Align upcoming labels with the clock, including after resuming the app.
                kotlinx.coroutines.delay(60_000L - time.second * 1000L - time.nano / 1_000_000L)
            }
        }
    }
    val sorted = remember(buddies, now, search, alphabetical) { scheduledRoutines(buddies, now, search, alphabetical) }
    fun edit(owner: Buddy, routine: Routine, enable: Boolean = false) {
        ownerId = owner.id
        editorId = routine.id
        resume = enable
    }
    val default = buddies.firstOrNull { it.id == defaultBuddy } ?: buddies.firstOrNull()
    Box(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        if (close != null) {
            GlassIconButton(close) {
                Icon(Icons.Filled.Close, "Close check-ins", tint = Palette.textPrimary)
            }
        }
        Text(if (close == null) "Schedule" else "Check-ins",
            Modifier.align(if (close == null) Alignment.CenterStart else Alignment.Center)
                .padding(start = if (close == null) 0.dp else 96.dp, end = 96.dp),
            color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp,
            textAlign = TextAlign.Center)
        Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassIconButton({ pendingSort = alphabetical }) {
                Icon(Icons.Outlined.Sort, "Sort check-ins", tint = Palette.textPrimary)
            }
            GlassIconButton({
                default?.let { edit(it, Routine("r_" + UUID.randomUUID(), LocalTime.of(9, 0), task = "")) }
            }, enabled = default != null) {
                Icon(Icons.Filled.Add, "Create check-in", tint = Palette.textPrimary)
            }
        }
    }
    if (!consent) Text("Check-ins need Atom Intelligence.", Modifier.padding(bottom = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    val card: @Composable (ScheduledRoutine) -> Unit = { entry ->
        val (owner, routine, _) = entry
        CheckInCard(entry, now, buddies.size > 1, tint ?: Palette.good, consent,
            edit = { edit(owner, routine) }, toggle = { on ->
                val revised = routine.copy(enabled = on)
                if (on && revised.nextRun(LocalDateTime.now()) == null) edit(owner, routine, enable = true)
                else save(owner.savingRoutine(revised))
            })
    }
    val empty = if (search.isBlank()) "No check-ins yet" else "No matching check-ins"
    if (close != null) {
        val reduced = rememberReduceMotion()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)) {
            if (sorted.isEmpty()) item {
                Text(empty, Modifier.fillMaxWidth().padding(vertical = 32.dp), textAlign = TextAlign.Center, color = Palette.textSecondary)
            }
            items(sorted, key = { "${it.owner.id}:${it.routine.id}" }) { entry ->
                Box(if (reduced) Modifier else Modifier.animateItem()) { card(entry) }
            }
        }
        Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) { CheckInSearch(search) { search = it } }
    } else if (buddies.any { it.routines.isNotEmpty() }) {
        CheckInSearch(search) { search = it }
        if (sorted.isEmpty()) Text(empty, Modifier.padding(vertical = 16.dp), color = Palette.textSecondary)
        sorted.forEach { entry ->
            Spacer(Modifier.height(10.dp))
            key(entry.owner.id, entry.routine.id) { card(entry) }
        }
    }
    pendingSort?.let { choice ->
        CheckInSort(choice, { pendingSort = it }, { pendingSort = null }) {
            alphabetical = choice
            prefs?.edit()?.putBoolean("alphabetical", choice)?.apply()
            pendingSort = null
        }
    }
    editorId?.let { id ->
        val owner = buddies.firstOrNull { it.id == ownerId } ?: return@let
        val original = owner.routines.find { it.id == id }
        val seed = start.draft?.takeIf { it.id == id }
        val draft = original ?: seed ?: Routine(id, LocalTime.of(9, 0), task = "")
        key(id) {
            CheckInEditor(if (resume) draft.copy(enabled = true) else draft, original != null, owner, buddies,
                calendarDate = if (seed != null) start.calendarDate else null,
                close = { editorId = null },
                remove = {
                    save(owner.copy(routines = owner.routines.filterNot { it.id == id }))
                    editorId = null
                },
                save = { selected, revised ->
                    save(selected.savingRoutine(revised))
                    search = ""
                    editorId = null
                })
        }
    }
}

@Composable
private fun CheckInSearch(search: String, change: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().shadow(4.dp, CircleShape).background(Palette.surface).heightIn(min = 50.dp)
        .padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Search, null, Modifier.size(22.dp), tint = Palette.textPrimary)
        BasicTextField(search, change, Modifier.weight(1f).padding(horizontal = 8.dp)
            .semantics { contentDescription = "Search check-ins" }, singleLine = true,
            cursorBrush = SolidColor(Palette.accent), textStyle = MaterialTheme.typography.bodyMedium.copy(color = Palette.textPrimary),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (search.isEmpty()) Text("Search check-ins", color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    field()
                }
            })
        if (search.isNotEmpty()) IconButton({ change("") }) { Icon(Icons.Filled.Close, "Clear search", tint = Palette.textSecondary) }
    }
}

@Composable
private fun CheckInCard(
    entry: ScheduledRoutine, now: LocalDateTime, showBuddy: Boolean, tint: Color,
    consent: Boolean, edit: () -> Unit, toggle: (Boolean) -> Unit,
) {
    val (owner, routine, next) = entry
    val remaining = next?.let { Duration.between(now.withSecond(0).withNano(0), it).toMinutes() }
    val status = when {
        !routine.enabled -> null
        next == null || remaining == null -> "Ended"
        !consent -> null
        remaining < 1 -> "Due now"
        remaining < 60 -> "Upcoming in $remaining min"
        remaining == 60L -> "Upcoming in 1 hour"
        remaining < 1440 && remaining % 60 == 0L -> "Upcoming in ${remaining / 60} hours"
        remaining < 1440 -> "Upcoming in ${remaining / 60}h ${remaining % 60}m"
        else -> next.format(checkDate) + " · " + next.format(checkTime)
    }
    val shape = RoundedCornerShape(18.dp)
    val schedule = routine.describe().substringBefore(" at ") + " at " + routine.time.format(checkTime)
    val until = routine.endDate?.let { " · Until " + it.format(checkDate) }.orEmpty()
    val buddy = if (showBuddy) " · ${owner.name}" else ""
    Column(Modifier.fillMaxWidth().shadow(2.dp, shape).background(Palette.surface)
        .clickable(role = Role.Button, onClickLabel = "Edit check-in", onClick = edit)
        .easeHeight(tween(180))
        .padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 11.dp, end = 8.dp)) {
                Text(routine.title, color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium,
                    fontSize = 17.sp, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (status != null) Text(status, Modifier.padding(top = 2.dp),
                    color = if (next == null) Palette.textSecondary else Palette.accent,
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            SquishSwitch(next != null, toggle, Modifier.padding(top = 8.dp).semantics { contentDescription = routine.title }, tint)
        }
        Row(Modifier.padding(top = if (status == null) 16.dp else 24.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(19.dp), tint = Palette.textSecondary)
            Text(schedule + until + buddy, Modifier.padding(start = 5.dp),
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckInSort(choice: Boolean, select: (Boolean) -> Unit, close: () -> Unit, apply: () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CheckInHeader("Sort by", close)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "Next up", true to "Alphabetical").forEach { (value, label) ->
                    val shape = RoundedCornerShape(18.dp)
                    val active = choice == value
                    Row(Modifier.fillMaxWidth().shadow(2.dp, shape).background(Palette.surface)
                        .border(1.dp, if (active) Palette.textPrimary else Color.Transparent, shape)
                        .selectable(active, role = Role.RadioButton) { select(value) }.heightIn(min = 58.dp).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                        if (active) Icon(Icons.Filled.Check, null, tint = Palette.textPrimary)
                    }
                }
            }
            Button(apply, Modifier.ownRow().heightIn(min = 42.dp)) {
                Text(if (choice) "Sort by “Alphabetical”" else "Sort by “Next up”")
            }
        }
    }
}
