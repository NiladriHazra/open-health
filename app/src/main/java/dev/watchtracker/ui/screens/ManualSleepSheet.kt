package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.ManualSleepStore
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.ManualSleep
import dev.watchtracker.domain.ManualSleepKind
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.countsTowardNight
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Debug previews can supply their own in-memory log without touching the phone’s records. */
internal val LocalSleepLog = staticCompositionLocalOf<dev.watchtracker.data.SleepLog?> { null }

internal enum class SleepEntryPanel { ADD, NAP, EDIT }

@Composable
internal fun SleepEntries(
    day: DayMetrics, zone: ZoneId, records: List<SleepSession>, onChanged: (() -> Unit)?,
    raw: RawHealthData? = null, initialPanel: SleepEntryPanel? = null,
) {
    val context = LocalContext.current
    val store = LocalSleepLog.current ?: remember(context) { ManualSleepStore(context) }
    var revision by remember { mutableIntStateOf(0) }
    val entries = remember(revision, records, day.date, zone) {
        val manual = if (onChanged != null) store.entries() else records.filter { it.manual != null }
        (manual + records.filter { it.manual == null && !it.countsTowardNight(zone) })
            .filter { it.end.atZone(zone).toLocalDate() == day.date }.sortedByDescending { it.end }
    }
    var editing by remember(day.date) {
        mutableStateOf(entries.firstOrNull { initialPanel == SleepEntryPanel.EDIT && it.manual != null })
    }
    var nap by remember(day.date) {
        mutableStateOf(entries.firstOrNull { initialPanel == SleepEntryPanel.NAP && it.manual != ManualSleepKind.PRIMARY })
    }
    var show by remember(day.date) { mutableStateOf(initialPanel == SleepEntryPanel.ADD || editing != null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NightLabel("Timeline")
            Spacer(Modifier.weight(1f))
            if (onChanged != null) GlassIconButton(onClick = { editing = null; show = true }) {
                Icon(Icons.Outlined.Add, "Add manual sleep", Modifier.size(20.dp))
            }
        }
        for (entry in entries) {
            val editable = entry.manual != null && onChanged != null
            val primary = entry.manual == ManualSleepKind.PRIMARY
            val active = entry in records
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(SleepInk.surface)
                .clickable(enabled = !primary || editable, role = Role.Button) {
                    if (primary) { editing = entry; show = true } else nap = entry
                }
                .padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(if (primary) Icons.Outlined.Bedtime else Icons.Outlined.WbSunny, null, tint = SleepInk.accent)
                Column(Modifier.weight(1f)) {
                    Text(if (primary) "Primary sleep" else "Nap", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Text("${entry.start.formatTime(zone)} – ${entry.end.formatTime(zone)}", color = SleepInk.textMuted, style = MaterialTheme.typography.bodySmall)
                    if (editable) Text(if (active) "Manual" else "Manual · Excluded from totals",
                        color = SleepInk.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Text(entry.duration.formatHm(), color = Color.White)
                if (!primary) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = SleepInk.textMuted)
                else if (editable) Icon(Icons.Outlined.Edit, "Edit manual sleep", Modifier.size(18.dp), tint = SleepInk.textMuted)
            }
        }
    }
    nap?.takeIf { it in entries }?.let { entry ->
        NapDetails(
            entry, zone, raw?.heartRate ?: day.hrSamples, active = entry in records,
            edit = if (entry.manual != null && onChanged != null) ({
                nap = null
                editing = entry
                show = true
            }) else null,
            close = { nap = null },
        )
    }
    if (show && onChanged != null) {
        val existing = editing
        val others = remember(existing, records, revision) { records.filter { it.manual == null } + store.entries().filter { it != existing } }
        ManualSleepSheet(day.date, zone, existing, others, onDismiss = { show = false }) { replacement ->
            store.replace(existing, replacement)
            revision++
            show = false
            onChanged()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualSleepSheet(
    date: LocalDate,
    zone: ZoneId,
    existing: SleepSession?,
    others: List<SleepSession>,
    onDismiss: () -> Unit,
    onSave: (SleepSession?) -> Unit,
) {
    val context = LocalContext.current
    val hasNight = others.any { it.countsTowardNight(zone) && it.end.atZone(zone).toLocalDate() == date }
    var kind by rememberSaveable { mutableStateOf(existing?.manual ?: if (hasNight) ManualSleepKind.NAP else ManualSleepKind.PRIMARY) }
    val defaultEnd = if (kind == ManualSleepKind.NAP) LocalTime.of(15, 0) else LocalTime.of(7, 0)
    var endTime by rememberSaveable { mutableStateOf(existing?.end?.atZone(zone)?.toLocalTime() ?:
        if (date == LocalDate.now(zone)) minOf(defaultEnd, LocalTime.now(zone).withSecond(0).withNano(0)) else defaultEnd) }
    var startTime by rememberSaveable { mutableStateOf(existing?.start?.atZone(zone)?.toLocalTime() ?:
        endTime.minusHours(if (kind == ManualSleepKind.NAP) 1 else 8)) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val starts = (if (startTime > endTime) date.minusDays(1) else date).atTime(startTime)
    val ends = date.atTime(endTime)
    val candidate = SleepSession(starts.atZone(zone).toInstant(), ends.atZone(zone).toInstant(), emptyList(), kind)
    val error = when {
        zone.rules.getValidOffsets(starts).isEmpty() || zone.rules.getValidOffsets(ends).isEmpty() -> "Choose a time outside the daylight saving change."
        else -> ManualSleep.problem(candidate, others, zone, Instant.now())
    }
    val dateFormat = remember { DateTimeFormatter.ofPattern("MMM d") }
    val use24 = DateFormat.is24HourFormat(context)
    val timeFormat = remember(use24) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a") }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = SleepInk.surfaceHigh, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (existing == null) "Add manual sleep" else "Edit manual sleep", Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
            Text("Activity", color = SleepInk.textMuted, style = MaterialTheme.typography.bodyMedium)
            RubberSegment(ManualSleepKind.entries.map { if (it == ManualSleepKind.PRIMARY) "Primary sleep" else "Nap" },
                kind.ordinal, { kind = ManualSleepKind.entries[it] })
            Text("Time", color = SleepInk.textMuted, style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.clip(RoundedCornerShape(16.dp)), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(starts, ends).forEachIndexed { index, value ->
                    val pickTime = dev.watchtracker.ui.components.timePickerAction(value.toLocalTime(), use24) {
                        if (index == 0) startTime = it else endTime = it
                    }
                    Row(Modifier.fillMaxWidth().background(SleepInk.surface).clickable(role = Role.Button, onClick = pickTime).padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (index == 0) "Starts" else "Ends", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("${value.format(dateFormat)} · ${value.format(timeFormat)}", style = MaterialTheme.typography.bodyMedium)
                        Icon(Icons.Outlined.ChevronRight, null, tint = SleepInk.textMuted)
                    }
                }
            }
            val note = if (kind == ManualSleepKind.NAP) "Night score unchanged."
                else "Counts toward your night score."
            Text(error ?: "${candidate.duration.formatHm()} · $note", style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) Color(0xFFFFC4AE) else SleepInk.textSecondary)
            Button(onClick = { onSave(candidate) }, enabled = error == null && candidate != existing,
                modifier = Modifier.ownRow().heightIn(min = 42.dp), tint = Color.White, ink = SleepInk.surfaceHigh) {
                Text("Save", style = MaterialTheme.typography.titleMedium)
            }
            if (existing != null) TextButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Delete entry", color = Color(0xFFFFC4AE))
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Delete manual sleep?") },
        text = { Text("This removes your entry from Open Health. Watch records stay unchanged.") },
        confirmButton = { TextButton(onClick = { onSave(null) }, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}
