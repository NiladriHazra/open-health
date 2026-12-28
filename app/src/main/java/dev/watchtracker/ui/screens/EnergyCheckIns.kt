package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.journal.EnergyCheckIn
import dev.watchtracker.data.journal.EnergyJournal
import dev.watchtracker.data.workout.activityInstant
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.timePickerAction
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

internal val LocalEnergyPreview = staticCompositionLocalOf<MutableState<EnergyJournal>?> { null }
internal val energyLevels = listOf("Very low", "Low", "Moderate", "High", "Very high")
internal fun energyLevelColor(level: Int) = when (level) {
    1, 2 -> if (Palette.isDark) Color(0xfffdbc7c) else Color(0xffa64a14)
    3 -> if (Palette.isDark) Color(0xffefda72) else Color(0xff866100)
    else -> if (Palette.isDark) Color(0xff8edb9b) else Color(0xff237043)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EnergyCheckInSheet(
    clock: EnergyClock, journal: EnergyJournal, initial: EnergyCheckIn?,
    save: (EnergyJournal) -> Unit, close: () -> Unit,
) {
    val date = clock.day
    val zone = clock.zone
    var editing by remember { mutableStateOf(initial) }
    val day = editing?.at?.atZone(zone)?.toLocalDate() ?: date
    val checks = remember(date, zone, journal) { journal.on(date, zone).asReversed() }
    var level by remember(editing) { mutableStateOf(editing?.level) }
    var time by remember(editing) {
        mutableStateOf(editing?.at?.atZone(zone)?.toLocalTime()
            ?: LocalTime.now(zone).truncatedTo(ChronoUnit.MINUTES).takeIf { date == LocalDate.now(zone) })
    }
    var issue by remember(editing) { mutableStateOf<String?>(null) }
    var confirm by remember(editing) { mutableStateOf(false) }
    val chooseTime = timePickerAction(time ?: LocalTime.NOON) { time = it; issue = null }
    val scroll = rememberScrollState()
    LaunchedEffect(editing) { if (editing != null) scroll.scrollTo(0) }
    OpenHealthBottomSheet(close, Palette.background, rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll)
            .padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing == null) "Energy check-in" else "Edit check-in",
                    Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Close", tint = Palette.textPrimary) }
            }
            Text("How did you feel?", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (number in 1..5) {
                    val active = level == number
                    Box(Modifier.weight(1f).heightIn(min = 54.dp).clip(RoundedCornerShape(15.dp))
                        .background(if (active) Palette.textPrimary else Palette.surface)
                        .selectable(active, role = Role.RadioButton) { level = number }
                        .semantics { contentDescription = energyLevels[number - 1] }, contentAlignment = Alignment.Center) {
                        Text(number.toString(), color = if (active) Palette.background else energyLevelColor(number),
                            style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Very low", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                Text("Very high", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            val shape = RoundedCornerShape(16.dp)
            val missing = time == null
            val accent = if (Palette.isDark) Palette.accent else Color(0xff135eb6)
            Row(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)
                .then(if (missing) Modifier.background(accent.copy(.07f)).border(1.dp, accent.copy(.52f), shape) else Modifier)
                .clickable(role = Role.Button, onClickLabel = if (missing) "Choose time" else "Change time", onClick = chooseTime)
                .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Schedule, null, tint = accent)
                Column(Modifier.weight(1f)) {
                    Text(day.format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")),
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    Text(time?.let { clock.time(it) } ?: "Time required", style = MaterialTheme.typography.titleMedium,
                        color = if (missing) accent else Palette.textPrimary)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = accent)
            }
            if (editing == null && checks.isNotEmpty()) {
                Text("Edit a check-in", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                checks.forEach { entry ->
                    Row(Modifier.fillMaxWidth().clip(CircleShape).clickable(role = Role.Button) { editing = entry }
                        .padding(horizontal = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(clock.time(entry.at), Modifier.weight(1f), color = Palette.textPrimary)
                        Text("${energyLevels[entry.level - 1]} · ${entry.level}/5", color = energyLevelColor(entry.level))
                    }
                }
            } else if (editing != null) {
                TextButton({ confirm = true }, Modifier.align(Alignment.CenterHorizontally), destructive = true) {
                    Text("Delete check-in")
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            issue?.let {
                Text(it, Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center, color = Palette.critical, style = MaterialTheme.typography.bodyMedium)
            }
            if (time == null) {
                JournalAction("Choose time", action = chooseTime)
            } else if (level == null) {
                Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
                    Text("Select a rating to save", textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                }
            } else JournalAction(if (editing == null) "Save check-in" else "Save changes") {
                val timestamp = runCatching { activityInstant(day.atTime(requireNotNull(time)), zone, editing?.at) }.getOrNull()
                val now = Instant.now()
                when {
                    timestamp == null -> issue = "Choose a time that exists on this date."
                    timestamp > now -> issue = "Choose a time that has already passed."
                    else -> {
                        val updated = journal.save(EnergyCheckIn(timestamp, requireNotNull(level)), editing, now)
                        if (updated == null) issue = "A check-in already exists at that time."
                        else save(updated)
                    }
                }
            }
            Text("Only on this phone", Modifier.padding(top = 6.dp), color = Palette.textSecondary,
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete this check-in?") },
        confirmButton = { TextButton({ save(journal.remove(requireNotNull(editing))) }, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
}
