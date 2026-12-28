package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.saveable.rememberSaveable
import dev.watchtracker.ui.components.WheelColumn
import dev.watchtracker.ui.components.WheelPicker
import dev.watchtracker.ui.liquid.FilterChip
import java.time.YearMonth
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.MemoryFact
import dev.watchtracker.domain.AtomMemory
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val categories = listOf("goal", "health", "injury", "routine", "preference", "lifestyle", "schedule", "other")
private val memoryDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun Long.localDay() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
private fun LocalDate.endOfDay() = plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1

private enum class MemoryFilter(val label: String) {
    ALL("All"), CORE("Core memory"), TEMPORARY("Short-term memory");

    fun accepts(fact: MemoryFact) = this == ALL || (this == CORE) == (fact.expiresAt == null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtomMemoriesSheet(
    facts: List<MemoryFact>,
    replace: (MemoryFact?, MemoryFact?) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf(MemoryFilter.ALL) }
    var editing by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf<MemoryFact?>(null) }
    var deleting by remember { mutableStateOf<MemoryFact?>(null) }
    var changeExpiration by remember { mutableStateOf<MemoryFact?>(null) }
    val visible = remember(facts, filter) { facts.filter(filter::accepts).sortedByDescending { it.learnedAt } }
    fun save(before: MemoryFact?, after: MemoryFact) {
        replace(before, after)
        if (!filter.accepts(after)) filter = MemoryFilter.ALL
    }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close memories", tint = Palette.textPrimary) }
                Text("Manage memory", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassIconButton(onClick = { original = null; editing = true }, enabled = facts.size < AtomMemory.MAX_FACTS) {
                    Icon(Icons.Filled.Add, "Add memory")
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MemoryFilter.entries.forEach { option ->
                    MemoryChip(option.label, filter == option) { filter = option }
                }
            }
            if (facts.size >= AtomMemory.MAX_FACTS) {
                Text("Memory is full. Remove a memory to add another.", Modifier.padding(horizontal = 18.dp),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (visible.isEmpty()) item {
                    Text(if (facts.isEmpty()) "No saved memories yet. Tap + to add one." else "No memories in this group.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                items(visible) { fact ->
                    MemoryCard(fact, edit = { original = fact; editing = true },
                        expiry = { changeExpiration = fact }, delete = { deleting = fact })
                }
            }
        }
    }
    if (editing) {
        MemoryEditor(original, facts, onDismiss = { editing = false }) { updated ->
            save(original, updated)
            editing = false
        }
    }
    changeExpiration?.let { fact ->
        MemoryDatePicker(fact.expiresAt, { changeExpiration = null }) { time ->
            if (fact in facts) save(fact, fact.copy(expiresAt = time))
        }
    }
    deleting?.let { fact ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this memory?") },
            text = { Text("This removes the saved memory from this phone. Your chat messages will stay.") },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    if (fact in facts) replace(fact, null)
                    deleting = null
                }, destructive = true) { Text("Delete") }
            })
    }
}

@Composable
private fun MemoryCard(fact: MemoryFact, edit: () -> Unit, expiry: () -> Unit, delete: () -> Unit) {
    var menu by remember(fact) { mutableStateOf(false) }
    val shape = dev.watchtracker.ui.components.CardShape
    val tint = when (fact.category) {
        "health", "injury" -> Palette.critical
        "routine", "lifestyle" -> Palette.good
        else -> Palette.accent
    }
    Column(Modifier.fillMaxWidth().cardSurface(shape)
        .hairline(shape, 0.35f).clickable(role = Role.Button, onClickLabel = "Edit memory", onClick = edit)
        .padding(start = 14.dp, end = 8.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(fact.category.replaceFirstChar { it.uppercase() },
                Modifier.background(tint.copy(alpha = 0.09f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelMedium, color = tint)
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreHoriz, "Memory options", tint = Palette.textSecondary) }
                GlassMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    GlassMenuItem("Edit memory", { menu = false; edit() })
                    GlassMenuItem("Change expiration", { menu = false; expiry() })
                    GlassMenuItem("Delete", { menu = false; delete() }, destructive = true)
                }
            }
        }
        Text(fact.text, Modifier.padding(end = 6.dp), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
        Spacer(Modifier.height(8.dp))
        val expires = fact.expiresAt
        val ink = if (expires == null) Palette.accent else Palette.warning
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (expires == null) Icons.Outlined.Spa else Icons.Outlined.Schedule, null, Modifier.size(15.dp), tint = ink)
            Text(if (expires == null) "Core memory" else "Expires ${memoryDate.format(expires.localDay())}",
                color = ink, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MemoryEditor(original: MemoryFact?, facts: List<MemoryFact>, onDismiss: () -> Unit, save: (MemoryFact) -> Unit) {
    var text by remember { mutableStateOf(original?.text.orEmpty()) }
    var category by remember { mutableStateOf(original?.category ?: "other") }
    var expiry by remember { mutableStateOf(original?.expiresAt) }
    var pickDate by remember { mutableStateOf(false) }
    val trimmed = text.trim()
    val error = when {
        original != null && original !in facts -> "This memory has changed. Close and reopen it."
        original == null && facts.size >= AtomMemory.MAX_FACTS -> "Memory is full."
        facts.any { it != original && it.text.equals(trimmed, ignoreCase = true) } -> "This memory already exists."
        else -> null
    }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (original == null) "Add memory" else "Edit memory", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                GlassIconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Cancel editing") }
            }
            TextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 6,
                label = { Text("What should Atom remember?") }, isError = error != null)
            if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = Palette.critical)
            Text("Category", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val options = if (original != null && original.category !in categories) categories + original.category else categories
                options.forEach { option -> MemoryChip(option.replaceFirstChar { it.uppercase() }, option == category) { category = option } }
            }
            Text("Expiration", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MemoryChip("Never", expiry == null) { expiry = null }
                val presets = listOf(7L, 30L).associateWith { LocalDate.now().plusDays(it).endOfDay() }
                presets.forEach { (days, until) ->
                    MemoryChip("$days days", expiry == until) { expiry = until }
                }
                MemoryChip("Pick date", expiry != null && presets.values.none { it == expiry }) { pickDate = true }
            }
            expiry?.let { Text("Expires ${memoryDate.format(it.localDay())}", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = { save(MemoryFact(trimmed, category, original?.learnedAt ?: System.currentTimeMillis(), expiry)) },
                enabled = trimmed.isNotEmpty() && error == null,
                modifier = Modifier.ownRow().height(42.dp)) { Text("Save") }
        }
    }
    if (pickDate) MemoryDatePicker(expiry, { pickDate = false }) { expiry = it }
}

@Composable
private fun MemoryChip(label: String, selected: Boolean, choose: () -> Unit) = FilterChip(selected, choose, { Text(label, maxLines = 1) })

internal fun expirationDay(today: LocalDate, year: Int, month: Int, day: Int): LocalDate {
    val selected = YearMonth.of(year, month)
    return selected.atDay(day.coerceIn(1, selected.lengthOfMonth())).coerceAtLeast(today)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemoryDatePicker(current: Long?, dismiss: () -> Unit, select: (Long?) -> Unit) {
    val today = LocalDate.now()
    var date by rememberSaveable(current) {
        mutableStateOf(current?.localDay()?.coerceAtLeast(today) ?: today.plusDays(7))
    }
    val years = remember(today, current) {
        (today.year..maxOf(today.year + 100, current?.localDay()?.year ?: today.year)).map(Int::toString)
    }
    val firstMonth = if (date.year == today.year) today.monthValue else 1
    val firstDay = if (date.year == today.year && date.month == today.month) today.dayOfMonth else 1
    val months = remember(firstMonth, Locale.getDefault()) {
        Month.entries.drop(firstMonth - 1).map { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
    }
    val days = remember(firstDay, date.lengthOfMonth()) { (firstDay..date.lengthOfMonth()).map(Int::toString) }
    val row = maxOf(48.dp, with(LocalDensity.current) { 32.sp.toDp() + 12.dp })
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                GlassIconButton(dismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Filled.Close, "Cancel expiration", tint = Palette.textPrimary)
                }
                Text("Set expiration", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            }
            WheelPicker(listOf(
                WheelColumn(days, date.dayOfMonth - firstDay, "Day", .8f) {
                    date = expirationDay(today, date.year, date.monthValue, it + firstDay)
                },
                WheelColumn(months, date.monthValue - firstMonth, "Month") {
                    date = expirationDay(today, date.year, it + firstMonth, date.dayOfMonth)
                },
                WheelColumn(years, date.year - today.year, "Year", 1.15f) {
                    date = expirationDay(today, it + today.year, date.monthValue, date.dayOfMonth)
                },
            ), row)
            if (current != null) {
                TextButton({ dismiss(); select(null) }, Modifier.fillMaxWidth()) {
                    Text("Keep as core memory", color = Palette.accent)
                }
            }
            Button({
                if (date >= LocalDate.now()) {
                    dismiss()
                    select(date.endOfDay())
                } else date = LocalDate.now()
            }, Modifier.ownRow().height(42.dp)) {
                Text("Save")
            }
        }
    }
}
