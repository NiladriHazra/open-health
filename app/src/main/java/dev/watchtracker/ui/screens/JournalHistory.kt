package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.data.journal.CustomTag
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.JournalDetails
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun CopyHabitAnswers(
    date: LocalDate, answers: Map<Behavior, Boolean>, defaults: Boolean = false,
    custom: Map<CustomTag, Boolean> = emptyMap(), drinks: Map<Intake, Double> = emptyMap(), copy: () -> Unit,
) {
    var preview by rememberSaveable(date) { mutableStateOf(false) }
    val source = date.minusDays(1).format(DateTimeFormatter.ofPattern("MMM d"))
    val title = if (defaults) "Review default entries" else if (date == LocalDate.now()) "Copy entries from yesterday" else "Copy from $source"
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(CircleShape).background(Palette.surface).hairline(CircleShape)
            .clickable(role = Role.Button) { preview = true }.pressSquish().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text(if (defaults) "Confirm before logging for ${date.format(DateTimeFormatter.ofPattern("MMM d"))}" else "Only unanswered habits will be copied", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
    if (preview) AlertDialog(
        onDismissRequest = { preview = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (drinks.isEmpty()) Text("Only unanswered habits will change. Notes and intake stay as they are.")
                else {
                    val at = if (date == LocalDate.now()) "now" else "at noon"
                    Text("Only empty entries will change. Drinks will be logged $at. Edit the time in your journal.")
                    drinks.forEach { (kind, amount) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(kind.label, Modifier.weight(1f))
                            Text(quickLabel(kind, amount), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                (answers.map { it.key.short to it.value } + custom.map { it.key.name to it.value }).forEach { (name, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        Text(if (value) "Yes" else "No", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton({ preview = false; copy() }) { Text(if (defaults) "Log answers" else "Copy answers") } },
        dismissButton = { TextButton({ preview = false }) { Text("Cancel") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HabitHistorySheet(
    selected: LocalDate,
    today: LocalDate,
    habits: List<Behavior>,
    entries: List<JournalEntry>,
    details: JournalDetails,
    onSelect: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val byDate = remember(entries) { entries.associate { it.date to it.answers } }
    var end by rememberSaveable {
        mutableStateOf(today.minusWeeks(java.time.temporal.ChronoUnit.DAYS.between(selected, today).coerceAtLeast(0) / 7))
    }
    val shortDate = DateTimeFormatter.ofPattern("MMM d")
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(72.dp), contentAlignment = Alignment.CenterStart) {
                    GlassIconButton(onDismiss) { Icon(Icons.Filled.Close, "Close habit history", tint = Palette.textPrimary) }
                }
                Text("Habit history", Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassTextButton({ onSelect(today) }, Modifier.width(72.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("Today")
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ end = end.minusWeeks(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous week")
                }
                Text(
                    "${shortDate.format(end.minusDays(6))} – ${shortDate.format(end)}, ${end.year}",
                    Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary,
                )
                IconButton({ end = end.plusWeeks(1) }, enabled = end < today) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next week")
                }
            }
            if (habits.isEmpty() && details.tags.isEmpty() && !details.moodEnabled) {
                Text("Choose habits in Customize.", Modifier.padding(bottom = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            } else ChartNote("Review a day",
                "Tap a date to review or log that day. Checks mean yes, crosses mean no and dots mean no answer.")
            Crossfade(end, modifier = Modifier.weight(1f, fill = false), label = "Journal week") { last ->
                val dates = List(7) { last.minusDays(6L - it) }
                val visible = (habits + dates.flatMap { byDate[it].orEmpty().keys }).distinct()
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.surface)
                        .verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row {
                        dates.forEach { day ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                    .background(if (day == selected) Palette.surfaceHigh else Color.Transparent)
                                    .clickable(role = Role.Button, onClickLabel = "Open $day") { onSelect(day) }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(day.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                                Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            }
                        }
                    }
                    if (details.moodEnabled || dates.any { details.day(it).latest != null }) {
                        Text("Daily mood", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        Row {
                            dates.forEach { d ->
                                val latest = details.day(d).latest
                                Text(latest?.let { listOf("😣", "🙁", "😐", "🙂", "😄")[it.level] } ?: "–",
                                    Modifier.weight(1f).clickable { onSelect(d) }, textAlign = TextAlign.Center, color = Palette.textSecondary)
                            }
                        }
                    }
                    val custom = details.tags.filter { tag -> tag.enabled || dates.any { tag.id in details.day(it).answers } }
                    val rows = visible.map { habit -> habit.short to dates.map { byDate[it]?.get(habit) } } +
                        custom.map { tag -> tag.symbol + " " + tag.name to dates.map { details.day(it).answers[tag.id] } }
                    rows.forEach { (labelName, answers) ->
                        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(labelName, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                            Text("${answers.count { it != null }}/7 logged", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        Row(Modifier.padding(bottom = 4.dp)) {
                            answers.forEachIndexed { index, answer ->
                                val ink = when (answer) {
                                    true -> Palette.accent
                                    false -> Palette.textSecondary
                                    null -> Palette.track
                                }
                                val label = when (answer) { true -> "Yes"; false -> "No"; null -> "Not logged" }
                                Box(Modifier.weight(1f).semantics { contentDescription = "$labelName, ${dates[index]}, $label" }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(if (answer == null) 7.dp else 22.dp)
                                        .background(if (answer == null) ink else ink.copy(alpha = 0.14f), CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        if (answer != null) Icon(if (answer) Icons.Filled.Check else Icons.Filled.Close, null, Modifier.size(15.dp), tint = ink)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
