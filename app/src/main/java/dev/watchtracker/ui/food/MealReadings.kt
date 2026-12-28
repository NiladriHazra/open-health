package dev.watchtracker.ui.food

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

internal const val WINDOW_SECONDS = 7200L
internal const val INTERVAL_SECONDS = 600L
internal const val MEAL_INTERVALS = (WINDOW_SECONDS / INTERVAL_SECONDS).toInt()

internal fun mealReadings(at: Instant, readings: List<TimedValue>): List<TimedValue> {
    val end = at.plusSeconds(WINDOW_SECONDS)
    return readings.asSequence().filter { it.time in at..end && it.value.isFinite() && it.value >= 0 }
        // Sources can return equal timestamps in either order. Preserve both values in a stable order.
        .distinct().sortedWith(compareBy(TimedValue::time, TimedValue::value)).toList()
}

/** Compare only non-overlapping logs for the same product and portion. No inferred values in gaps. */
internal fun previousMealWindow(entry: FoodEntry, history: List<FoodEntry>, readings: List<TimedValue>): Instant? {
    if (readings.isEmpty() || entry.portion.isBlank() || entry.name.isBlank()) return null
    val before = entry.time.minusSeconds(WINDOW_SECONDS)
    val matches = history.asSequence().filter {
        it.id != entry.id && it.time < before && it.name.trim().equals(entry.name.trim(), ignoreCase = true) &&
            it.portion.trim().equals(entry.portion.trim(), ignoreCase = true) &&
            it.barcode?.let(::barcodeKey) == entry.barcode?.let(::barcodeKey)
    }.map { it.time }.distinct().sortedDescending().toList()
    if (matches.isEmpty()) return null
    val times = readings.asSequence().filter { it.value.isFinite() && it.value >= 0 }.map { it.time }.sorted().toList()
    return matches.firstOrNull { time ->
        val index = times.binarySearch(time)
        index >= 0 || times.getOrNull(-index - 1)?.let { it <= time.plusSeconds(WINDOW_SECONDS) } == true
    }
}

internal fun readingChange(points: List<TimedValue>): Double? {
    if (points.size < 2 || points.first().time == points.last().time) return null
    // Two devices can report conflicting values at the same instant. Don't pick one arbitrarily.
    if (points[1].time == points.first().time || points[points.lastIndex - 1].time == points.last().time) return null
    return points.last().value - points.first().value
}

/** Only the final interval includes its right endpoint. No interpolation between observations. */
internal fun readingInterval(at: Instant, sample: TimedValue): Int? {
    if (!sample.value.isFinite() || sample.value < 0 || sample.time !in at..at.plusSeconds(WINDOW_SECONDS)) return null
    return (Duration.between(at, sample.time).seconds / INTERVAL_SECONDS).toInt().coerceAtMost(MEAL_INTERVALS - 1)
}

internal fun readingSlots(at: Instant, points: List<TimedValue>): List<Boolean> =
    MutableList(MEAL_INTERVALS) { false }.also { slots ->
        points.forEach { sample -> readingInterval(at, sample)?.let { slots[it] = true } }
    }

internal fun mealReadingTime(at: Instant, time: Instant, fmt: DateTimeFormatter): String {
    val tomorrow = time.atZone(fmt.zone).toLocalDate() > at.atZone(fmt.zone).toLocalDate()
    return fmt.format(time) + if (tomorrow) " next day" else ""
}

@Composable
internal fun ReadingCoverage(points: List<TimedValue>, at: Instant, open: () -> Unit) {
    val slots = remember(at, points) { readingSlots(at, points) }
    val count = slots.count { it }
    val accent = if (Palette.isDark) Color(0xFFBAAEFF) else Color(0xFF7561C8)
    val action = if (count == 0) "Check meal time" else "View intervals"
    Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button, onClickLabel = action, onClick = open)
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("Glucose coverage", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            Text(if (count == 0) "No readings in the next 2 hours" else "$count of ${slots.size} intervals · 2 hours",
                color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            if (count > 0) ReadingIntervals(slots, accent)
            Text(action, color = accent, style = MaterialTheme.typography.labelLarge)
        }
        MealCoverageMark(count, slots.size, accent, diameter = 70.dp)
        Chevron()
    }
}

@Composable
internal fun ReadingIntervals(slots: List<Boolean>, accent: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        val fill = Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(accent, Color.White, .20f), accent))
        slots.forEach { recorded ->
            val bar = Modifier.weight(1f).height(8.dp)
            Spacer(if (recorded) bar.background(fill, CircleShape) else bar.background(Palette.track, CircleShape))
        }
    }
}

@Composable
internal fun MealReadings(
    entry: FoodEntry, readings: List<TimedValue>, history: List<FoodEntry>, zone: ZoneId,
    displayMg: MutableState<Boolean>, startComparison: Boolean, points: List<TimedValue>,
    inspect: (TimedValue) -> Unit,
) {
    val at = entry.time
    if (points.isEmpty()) return
    val prior = remember(entry, history, readings) { previousMealWindow(entry, history, readings) }
    var compare by rememberSaveable(entry.id, prior) { mutableStateOf(startComparison) }
    val previous = remember(prior, readings, compare) {
        if (compare && prior != null) mealReadings(prior, readings) else emptyList()
    }
    var selected by remember(points) { mutableStateOf<TimedValue?>(null) }
    val mg = displayMg.value
    val unit = if (mg) "mg/dL" else "mmol/L"
    val pattern = if (android.text.format.DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    val fmt = remember(zone, pattern) { DateTimeFormatter.ofPattern(pattern).withZone(zone) }
    val accent = if (Palette.isDark) Color(0xFFC0B6FF) else Color(0xFF6754BD)
    val muted = Palette.textSecondary
    val mean = remember(points) { points.map { it.value }.average() }
    val highest = remember(points) { points.maxBy { it.value } }
    val lowest = remember(points) { points.minBy { it.value } }
    val change = readingChange(points)
    fun amount(value: Double) = "${glucoseNumber(value, mg)} $unit"
    fun time(point: TimedValue) = mealReadingTime(at, point.time, fmt)
    val show = selected
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val subtitle = when {
            show != null -> "Glucose · ${time(show)}"
            points.size == 1 -> "One reading · ${time(points.single())}"
            else -> "Average glucose · ${points.size} readings"
        }
        GlucoseReadingHeader(show?.value ?: mean, subtitle, mg, accent) { displayMg.value = !mg }
        if (prior != null) {
            val date = DateTimeFormatter.ofPattern("MMM d, yyyy · $pattern").withZone(zone).format(prior)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Compare with last serving", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(date, style = MaterialTheme.typography.bodySmall, color = muted)
                }
                Switch(checked = compare, onCheckedChange = { compare = it },
                    modifier = Modifier.semantics { contentDescription = "Compare with $date" })
            }
        }
        val comparison = remember(at, prior, previous) {
            if (prior == null) emptyList() else previous.map {
                it.copy(time = at.plus(Duration.between(prior, it.time)))
            }
        }
        val markers = remember(entry, history) {
            val end = at.plusSeconds(WINDOW_SECONDS)
            (listOf(at to entry.meal) + history.filter { it.time > at && it.time <= end }
                .map { it.time to it.meal }).distinct().sortedBy { it.first }
        }
        val window = remember(points, comparison, markers) {
            glucoseWindow((points + comparison).map { it.time } + markers.map { it.first },
                at, at.plusSeconds(WINDOW_SECONDS), meal = true)
        }
        GlucoseReadingPlot(points, show, window, accent, mg, fmt, markers, comparison) {
            selected = it
        }
        if (show != null && points.size > 1) {
            TextButton({ selected = null }) { Text("Show average", color = accent) }
        }
        if (previous.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(8.dp).background(accent, CircleShape))
                Text("This serving", style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                Spacer(Modifier.size(8.dp).background(muted, CircleShape))
                Text("Previous · ${previous.size} readings", style = MaterialTheme.typography.labelMedium, color = muted)
            }
        }
        Column(Modifier.fillMaxWidth().softCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("After this meal", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
            if (points.size > 1) {
                ReadingRow("Peak · ${time(highest)}", amount(highest.value)) { inspect(highest) }
                ReadingRow("Lowest · ${time(lowest)}", amount(lowest.value)) { inspect(lowest) }
                val delta = change?.let {
                    val number = glucoseNumber(abs(it), mg)
                    val sign = if (number == glucoseNumber(0.0, mg)) "" else if (it < 0) "−" else "+"
                    "$sign$number $unit"
                }
                ReadingRow("First to last", delta ?: "Unavailable") { inspect(points.first()) }
                if (change == null) Text("Readings at the same time disagree.", style = MaterialTheme.typography.bodySmall, color = muted)
            }
            if (points.size == 1) {
                ReadingRow("Recorded · ${time(points.single())}", amount(points.single().value)) { inspect(points.single()) }
            }
            Text("Other foods and activities may overlap.",
                style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

@Composable
private fun ReadingRow(label: String, amount: String, inspect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Inspect readings", onClick = inspect)
        .heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
        Text(amount, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall,
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Chevron()
    }
}
