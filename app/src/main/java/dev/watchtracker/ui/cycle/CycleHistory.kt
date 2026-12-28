package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.Symptom
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal fun loggedDaysLabel(count: Int) = if (count == 1) "1 day logged" else "$count days logged"

private val historyDate = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy")

private fun DayLog.description() = buildList {
    timeline().forEach { item ->
        item.flow?.let { add(if (it == dev.watchtracker.domain.cycle.Flow.NONE) it.label else "${it.label} flow") }
        addAll(item.symptoms.map { it.label })
    }
    mood?.let { add(it.label) }
}.joinToString(" · ")

/** Count a symptom once per day, including observations earlier than the latest log. */
internal fun symptomDays(days: Collection<DayLog>): Map<Symptom, Int> =
    days.flatMap { day -> day.timeline().flatMap { it.symptoms }.distinct() }
        .groupingBy { it }.eachCount()

internal fun cycleHistory(days: Collection<DayLog>, query: String, symptom: Symptom?): List<DayLog> {
    val term = query.trim()
    return days.filter { day ->
        !day.isEmpty && (symptom == null || day.timeline().any { symptom in it.symptoms }) &&
            (term.isEmpty() || day.description().contains(term, ignoreCase = true) ||
                day.note.contains(term, ignoreCase = true) || day.date.format(historyDate).contains(term, ignoreCase = true))
    }.sortedByDescending { it.date }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CycleHistorySheet(
    days: Collection<DayLog>,
    editing: Boolean,
    onEdit: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var symptom by rememberSaveable { mutableStateOf<Symptom?>(null) }
    val scroll = rememberLazyListState()
    LaunchedEffect(query, symptom) { scroll.scrollToItem(0) }
    // Keep filters and scroll position while the day editor temporarily replaces this sheet.
    if (editing) return
    val matches = remember(days, query, symptom) { cycleHistory(days, query, symptom) }
    val counts = remember(days) { symptomDays(days) }
    LaunchedEffect(counts) { symptom = symptom?.takeIf { it in counts } }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Log history", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                GlassIconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close history", tint = Palette.textPrimary) }
            }
            TextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search symptoms, mood or notes") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear search") }
                })
            if (counts.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { SelectChip("All", symptom == null, { symptom = null }) }
                items(counts.keys.sortedByDescending { counts[it] }, key = { it.name }) { item ->
                    SelectChip("${item.label} · ${counts[item]}", symptom == item, { symptom = if (symptom == item) null else item })
                }
            }
            Text(if (matches.isEmpty()) "No matching days" else loggedDaysLabel(matches.size),
                style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(matches, key = { it.date.toEpochDay() }) { day ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.surface)
                            .clickable(onClickLabel = "Edit log") { onEdit(day.date) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(day.date.format(historyDate), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            val summary = day.description()
                            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                            if (day.note.isNotBlank()) Text(day.note, style = MaterialTheme.typography.bodySmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis, color = Palette.textSecondary)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = Palette.textMuted)
                    }
                }
            }
        }
    }
}
