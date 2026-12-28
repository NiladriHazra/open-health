package dev.watchtracker.ui.buddies

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.Routine
import dev.watchtracker.ui.components.DeleteButton
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.*
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun CheckInHeader(title: String, close: () -> Unit, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(close) {
            Icon(Icons.Filled.Close, "Cancel", tint = Palette.textPrimary)
        }
        Text(title, Modifier.weight(1f).padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium,
            color = Palette.textPrimary, fontSize = 17.sp, textAlign = TextAlign.Center)
        Box(Modifier.size(48.dp)) { action() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CheckInEditor(
    initial: Routine, editing: Boolean, owner: Buddy, buddies: List<Buddy>, calendarDate: LocalDate?,
    close: () -> Unit, remove: () -> Unit, save: (Buddy, Routine) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(if (editing) initial.title else initial.name) }
    var task by rememberSaveable { mutableStateOf(initial.task) }
    var time by rememberSaveable { mutableStateOf(initial.time) }
    var end by rememberSaveable { mutableStateOf(initial.endDate) }
    var dayMask by rememberSaveable { mutableIntStateOf(initial.days.sumOf { 1 shl it.ordinal }) }
    var selectedId by rememberSaveable { mutableStateOf(owner.id) }
    var frequency by rememberSaveable { mutableStateOf(false) }
    var chooseBuddy by remember { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(calendarDate) }
    val selected = buddies.firstOrNull { it.id == selectedId } ?: owner
    val focus = LocalFocusManager.current
    val all = DayOfWeek.entries.toSet()
    val weekdays = all - setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    val days = all.filterTo(linkedSetOf()) { dayMask and (1 shl it.ordinal) != 0 }
    val candidate = initial.copy(name = name.trim(), task = task.trim().ifBlank { name.trim() }, time = time, days = days, endDate = end)
    val possible = !candidate.enabled || candidate.nextRun(LocalDateTime.now()) != null
    val valid = name.isNotBlank() && days.isNotEmpty() && possible
    val shape = RoundedCornerShape(16.dp)
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CheckInHeader(if (editing) "Edit check-in" else "Create check-in", close) {
                GlassIconButton({ save(selected, candidate) }, enabled = valid, prominent = true) {
                    Icon(Icons.Filled.Check, "Save check-in")
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(name, { if (it.length <= 80) name = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Name of check-in", color = Palette.textSecondary) })
                Text("Instructions", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                TextField(task, { if (it.length <= 1600) task = it }, Modifier.fillMaxWidth(), minLines = 6, maxLines = 8, placeholder = { Text("What should I ask?", color = Palette.textSecondary) })
                Text("Schedule", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Column(Modifier.fillMaxWidth().shadow(2.dp, shape).background(Palette.surface).easeHeight(tween(180))) {
                    if (!editing && buddies.size > 1) {
                        Box {
                            ScheduleRow("Buddy", selected.name) { focus.clearFocus(); chooseBuddy = true }
                            GlassMenu(chooseBuddy, { chooseBuddy = false }) {
                                buddies.forEach { buddy ->
                                    GlassMenuItem(buddy.name, { selectedId = buddy.id; chooseBuddy = false }, selected = buddy.id == selectedId)
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.divider)
                    }
                    ScheduleRow("Frequency", when (days) {
                        all -> "Daily"
                        weekdays -> "Weekdays"
                        all - weekdays -> "Weekend"
                        else -> if (days.isEmpty()) "Select days" else candidate.describe().substringBefore(" at ")
                    }) { focus.clearFocus(); frequency = !frequency }
                    if (frequency) {
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Daily" to all, "Weekdays" to weekdays, "Weekend" to (all - weekdays)).forEach { (label, selection) ->
                                FilterChip(days == selection, { dayMask = selection.sumOf { 1 shl it.ordinal } }, label = { Text(label) })
                            }
                        }
                        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DayOfWeek.entries.forEach { d ->
                                FilterChip(d in days, { dayMask = dayMask xor (1 shl d.ordinal) },
                                    label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.getDefault())) })
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Palette.divider)
                    val pickTime = dev.watchtracker.ui.components.timePickerAction(time) { time = it }
                    ScheduleRow("Time", time.format(checkTime)) {
                        focus.clearFocus()
                        pickTime()
                    }
                }
                Box(Modifier.fillMaxWidth().shadow(2.dp, shape).background(Palette.surface)) {
                    ScheduleRow("End date", end?.format(checkDate) ?: "Never") {
                        focus.clearFocus()
                        calendar = maxOf(LocalDate.now(), end ?: LocalDate.now())
                    }
                }
                if (days.isEmpty() || !possible) {
                    Text(if (days.isEmpty()) "Choose at least one day." else "Choose a later end date or an earlier check-in.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Text("Android may delay check-ins.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                if (editing) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Delete check-in", Modifier.weight(1f), color = Palette.textPrimary)
                    DeleteButton(onConfirm = remove)
                }
            }
        }
    }
    calendar?.let { date ->
        CheckInCalendar(date, { calendar = null }) { end = it; calendar = null }
    }
}

@Composable
private fun ScheduleRow(title: String, value: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = action).heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium, fontSize = 16.sp)
        Text(value, Modifier.weight(1.4f), color = Palette.textSecondary, textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.Outlined.ChevronRight, null, tint = Palette.textSecondary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckInCalendar(initial: LocalDate, close: () -> Unit, save: (LocalDate?) -> Unit) {
    val today = LocalDate.now()
    val first = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    var date by rememberSaveable { mutableStateOf(maxOf(today, initial)) }
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(horizontal = 14.dp)) { CheckInHeader("End date", close) }
            dev.watchtracker.ui.components.PlatformCalendarInput(
                date, today, LocalDate.of(maxOf(today.year + 100, initial.year), 12, 31), change = { date = it })
            Text(date.format(checkDate), Modifier.padding(bottom = 10.dp), color = Palette.textPrimary,
                style = MaterialTheme.typography.labelLarge)
            Button({ save(date) }, Modifier.ownRow().padding(horizontal = 16.dp).heightIn(min = 42.dp), enabled = date >= today) {
                Text("Save")
            }
            TextButton({ save(null) }) { Text("Clear", color = Palette.textSecondary) }
        }
    }
}
