package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.GlucoseDay
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class MealReadingGroup(val marker: GlucoseDay.Marker, val samples: List<TimedValue>) {
    val slots = readingSlots(marker.time, samples)
    // Distinct readings at the same time need inspection, never an arbitrary tie break.
    val lastReadings = samples.takeLastWhile { it.time == samples.last().time }
}

/** Group photo items by meal time, then use the same inclusive window as meal details, including midnight. */
internal fun glucoseMealGroups(
    day: GlucoseDay, readings: List<TimedValue>, through: Instant = Instant.MAX,
): List<MealReadingGroup> {
    if (day.markers.isEmpty()) return emptyList()
    val start = day.markers.first().time
    val end = minOf(through, day.markers.last().time.plusSeconds(7200))
    val nearby = readings.filter { it.time in start..end }
    return day.markers.map { marker -> MealReadingGroup(marker, mealReadings(marker.time, nearby)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealGlucoseCoverage(
    day: GlucoseDay, zone: ZoneId, readings: List<TimedValue>, mg: Boolean, tint: Color,
    expanded: Boolean, onExpand: (Boolean) -> Unit, log: (() -> Unit)?,
    focus: GlucoseDay.Marker? = null,
) {
    val groups = remember(day, readings) { glucoseMealGroups(day, readings) }
    val count = groups.count { it.samples.isNotEmpty() }
    val label = if (groups.isEmpty()) "No meals logged" else "$count of ${groups.size} with readings"
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "View meal readings") { onExpand(true) }
        .heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Meals and glucose", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        MealCoverageMark(count, groups.size, tint, diameter = 48.dp)
        dev.watchtracker.ui.components.CardArrow()
    }
    if (expanded) MealCoverageSheet(day.date, zone, groups, mg, tint, focus, log) { onExpand(false) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealCoverageSheet(
    date: LocalDate, zone: ZoneId, groups: List<MealReadingGroup>, mg: Boolean, tint: Color,
    focus: GlucoseDay.Marker?, log: (() -> Unit)? = null, close: () -> Unit,
) {
    val count = groups.count { it.samples.isNotEmpty() }
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val fmt = remember(zone, use24) {
        DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a").withZone(zone)
    }
    val shared = remember(groups) { hasSharedReadings(groups) }
    val ordered = remember(groups, focus) { groups.asReversed().sortedByDescending { it.marker == focus } }
    OpenHealthBottomSheet(onDismissRequest = close,
        containerColor = Palette.background, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MealCoverageMark(count, groups.size, tint)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(date.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                    style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Text("Meals and glucose", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                Text(when {
                    groups.isEmpty() -> "Log food to match it with readings."
                    groups.size == 1 && count == 0 -> "No readings in the next 2 hours."
                    groups.size == 1 -> "Readings in the 2 hours after eating."
                    else -> "$count of ${groups.size} meals with readings in 2h"
                }, textAlign = TextAlign.Center, color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (groups.isNotEmpty()) Column(Modifier.fillMaxWidth().softCard()) {
                ordered.forEachIndexed { index, group ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 58.dp), color = Palette.divider)
                    key(group.marker.meal, group.marker.time) {
                        MealCoverageRow(group, fmt, tint, mg, initiallyExpanded = group.marker == focus)
                    }
                }
            }
            if (shared) Text("Nearby meals share some readings.", color = Palette.textSecondary,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        if (log != null) PrimaryButton("Log food", modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            icon = Icons.Outlined.Add) {
            close()
            log()
        }
    }
}

/** Samples are deduplicated within each group by mealReadings. Warn only for readings shared across meals. */
internal fun hasSharedReadings(groups: List<MealReadingGroup>): Boolean {
    val seen = mutableSetOf<TimedValue>()
    return groups.any { group -> group.samples.any { !seen.add(it) } }
}

@Composable
private fun MealCoverageRow(
    group: MealReadingGroup, fmt: DateTimeFormatter, tint: Color, mg: Boolean, initiallyExpanded: Boolean,
) {
    val (marker, samples) = group
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val unit = if (mg) "mg/dL" else "mmol/L"
    fun time(at: java.time.Instant): String {
        val nextDay = at.atZone(fmt.zone).toLocalDate() != marker.time.atZone(fmt.zone).toLocalDate()
        return fmt.format(at) + if (nextDay) " next day" else ""
    }
    val info = when (samples.size) {
        0 -> "No readings"
        1 -> "${glucoseNumber(samples.first().value, mg)} $unit at ${time(samples.first().time)}"
        else -> if (group.lastReadings.size > 1) "${group.lastReadings.size} values at ${time(samples.last().time)}"
            else "${glucoseNumber(samples.map { it.value }.average(), mg)} $unit avg · ${samples.size} readings"
    }
    Row(Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
        .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide meal details" else "View meal details") {
            expanded = !expanded
        }.padding(horizontal = 12.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(marker.meal.tint().copy(.13f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(marker.meal.icon(), null, tint = marker.meal.tint(), modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("${marker.meal.label} · ${fmt.format(marker.time)}", style = MaterialTheme.typography.titleSmall,
                color = Palette.textPrimary)
            Text(info, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            if (samples.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                ReadingIntervals(group.slots, tint)
                Text("${group.slots.count { it }} of ${group.slots.size} ten-minute intervals",
                    style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
        }
        Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
            null, tint = Palette.textSecondary)
    }
    AnimatedVisibility(expanded) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (marker.foods.isNotEmpty()) {
                Text(remember(marker) { marker.foods.joinToString() },
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            val window = GlucoseWindow(marker.time, marker.time.plusSeconds(7200))
            if (samples.isEmpty()) {
                Text("No readings from ${time(window.from)} to ${time(window.to)}.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            } else {
                var selected by remember(samples) { mutableStateOf(samples.last()) }
                val values = samples.filter { it.time == selected.time }.joinToString { glucoseNumber(it.value, mg) }
                Text("${time(selected.time)} · $values $unit",
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                GlucoseReadingPlot(samples, selected, window, tint, mg, fmt, emptyList()) { selected = it }
            }
        }
    }
}
