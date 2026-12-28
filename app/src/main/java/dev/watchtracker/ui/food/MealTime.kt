package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Portion
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.WheelColumn
import dev.watchtracker.ui.components.WheelPicker
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.*
import java.time.format.DateTimeFormatter

/** Preserve sub-minute precision and the original offset of grouped items when wheels are unchanged. */
internal fun mealInstant(original: Instant, day: LocalDate, hour: Int, minute: Int, zone: ZoneId): Instant? {
    val prior = original.atZone(zone)
    val local = day.atTime(hour, minute)
    if (prior.toLocalDateTime().withSecond(0).withNano(0) == local) return original
    val offsets = zone.rules.getValidOffsets(local)
    val offset = offsets.firstOrNull { it == prior.offset } ?: offsets.firstOrNull() ?: return null
    return local.toInstant(offset)
}

internal fun editedMeal(existing: FoodEntry, edited: FoodEntry, selected: Instant?): FoodEntry {
    val samePortion = edited.copy(iconKey = existing.iconKey) == Portion.of(existing).entry(edited.meal)
    val result = if (samePortion) existing.copy(meal = edited.meal, iconKey = edited.iconKey) else edited
    return result.copy(id = existing.id, time = selected ?: existing.time)
}

@Composable
internal fun MealTimeRow(initial: Instant, startPicker: Instant?, change: (Instant) -> Unit) {
    val zone = ZoneId.systemDefault()
    val at = initial.atZone(zone)
    val today = LocalDate.now(zone)
    val day = if (at.toLocalDate() == today) "Today" else at.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    val time = DateFormat.getTimeFormat(LocalContext.current).format(java.util.Date.from(initial))
    var open by rememberSaveable { mutableStateOf(startPicker != null) }
    var start by rememberSaveable { mutableStateOf(startPicker) }
    if (open) MealTimeSheet(initial, start ?: initial, today, zone, close = { open = false; start = null }, save = change)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Change log date and time") { open = true }
        .heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CalendarToday, null, Modifier.size(18.dp), tint = Palette.textSecondary)
        Text("Date", color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
        Text("$day · $time", Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End, color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
        Chevron()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MealTimeSheet(
    original: Instant, start: Instant, today: LocalDate, zone: ZoneId, close: () -> Unit, save: (Instant) -> Unit,
) {
    val context = LocalContext.current
    val use24 = DateFormat.is24HourFormat(context)
    val initial = start.atZone(zone)
    var anchor by rememberSaveable { mutableStateOf(initial.toLocalDate().coerceAtMost(today)) }
    var date by rememberSaveable { mutableStateOf(anchor) }
    var hour by rememberSaveable(use24) { mutableIntStateOf(if (use24) initial.hour else (initial.hour + 11) % 12) }
    var minute by rememberSaveable { mutableIntStateOf(initial.minute) }
    var pm by rememberSaveable { mutableStateOf(initial.hour >= 12) }
    val hours = remember(use24) { if (use24) (0..23).map { it.toString().padStart(2, '0') } else (1..12).map { it.toString() } }
    val minutes = remember { (0..59).map { it.toString().padStart(2, '0') } }
    val days = remember(anchor, today) { (-30L..30L).map { anchor.plusDays(it) }.filter { it <= today } }
    val locale = java.util.Locale.getDefault()
    val labels = remember(days, today, locale) {
        val format = DateTimeFormatter.ofPattern("EEE MMM d", locale)
        days.map { if (it == today) "Today" else it.format(format) }
    }
    val selectedHour = if (use24) hour else (hour + 1) % 12 + (if (pm) 12 else 0)
    val value = mealInstant(original, date, selectedHour, minute, zone)
    val row = maxOf(48.dp, with(LocalDensity.current) { 30.sp.toDp() + 10.dp })
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Cancel date change", tint = Palette.textPrimary) }
                Spacer(Modifier.weight(1f))
                TextButton(dev.watchtracker.ui.components.datePickerAction(date, maximum = today) {
                    date = it
                    anchor = it
                }) {
                    Icon(Icons.Outlined.CalendarToday, null, Modifier.size(18.dp), tint = Palette.textPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(date.format(DateTimeFormatter.ofPattern("MMM d, yyyy")), color = Palette.textPrimary)
                }
            }
            key(anchor) {
                WheelPicker(buildList {
                    add(WheelColumn(labels, days.indexOf(date), "Date", 3.5f) { date = days[it] })
                    add(WheelColumn(hours, hour, "Hours") { hour = it })
                    add(WheelColumn(minutes, minute, "Minutes") { minute = it })
                    if (!use24) add(WheelColumn(listOf("AM", "PM"), if (pm) 1 else 0, "AM or PM", 1.4f) { pm = it == 1 })
                }, row, compact = true)
            }
            if (value == null) Text("The clocks change at this time. Choose a different time.", color = Palette.critical)
            PrimaryButton("Done", Modifier.fillMaxWidth(), enabled = value != null) {
                if (value != null) {
                    save(value)
                    close()
                }
            }
        }
    }
}
