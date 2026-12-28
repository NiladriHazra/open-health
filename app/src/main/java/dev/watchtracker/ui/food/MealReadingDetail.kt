package dev.watchtracker.ui.food

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.screens.MetricDetailSheet
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Keep conflicting observations visible. Only exact duplicates are removed by mealReadings. */
internal fun mealIntervals(at: Instant, points: List<TimedValue>): List<List<TimedValue>> {
    val intervals = List(MEAL_INTERVALS) { mutableListOf<TimedValue>() }
    points.forEach { point -> readingInterval(at, point)?.let { intervals[it].add(point) } }
    return intervals
}

@Composable
internal fun MealReadingDetail(
    at: Instant, points: List<TimedValue>, initialIndex: Int, zone: ZoneId,
    displayMg: MutableState<Boolean>, close: () -> Unit,
) {
    val intervals = remember(at, points) { mealIntervals(at, points) }
    val initial = points.getOrNull(initialIndex) ?: points.firstOrNull() ?: return
    val start = readingInterval(at, initial) ?: return
    var slot by rememberSaveable(at, initial) { mutableIntStateOf(start) }
    var sample by rememberSaveable(at, initial) { mutableIntStateOf(intervals[start].indexOf(initial)) }
    val samples = intervals[slot]
    val index = sample.coerceIn(0, samples.lastIndex.coerceAtLeast(0))
    val point = samples.getOrNull(index)
    val mg = displayMg.value
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val clock = remember(use24, zone) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a").withZone(zone) }
    fun time(t: Instant) = mealReadingTime(at, t, clock)
    val accent = if (Palette.isDark) Color(0xFFC0B6FF) else Color(0xFF6754BD)
    val from = at.plusSeconds(slot * INTERVAL_SECONDS)
    val count = intervals.count { it.isNotEmpty() }
    val peak = remember(points) { points.maxBy { it.value } }

    MetricDetailSheet("Glucose coverage", close) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("$count of $MEAL_INTERVALS intervals", color = Palette.textPrimary,
                        style = MaterialTheme.typography.titleLarge)
                    Text("${time(at)} – ${time(at.plusSeconds(WINDOW_SECONDS))}",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                MealCoverageMark(count, MEAL_INTERVALS, accent, diameter = 68.dp)
            }
            Text("Minutes after logging · 10 min each", color = Palette.textPrimary,
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = when {
                    maxWidth / LocalDensity.current.fontScale < 165.dp -> 2
                    maxWidth / LocalDensity.current.fontScale < 250.dp -> 3
                    maxWidth >= 320.dp && LocalDensity.current.fontScale <= 1.05f -> 6
                    else -> 4
                }
                Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    intervals.indices.chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { i ->
                                val selectedSlot = i == slot
                                val n = intervals[i].size
                                val minutes = i * INTERVAL_SECONDS / 60
                                val fill = when {
                                    selectedSlot -> accent
                                    n > 0 -> accent.copy(.12f)
                                    else -> Palette.surfaceHigh
                                }
                                val ink = when {
                                    selectedSlot -> if (Palette.isDark) Color.Black else Color.White
                                    n > 0 -> accent
                                    else -> Palette.textSecondary
                                }
                                Column(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                                    .background(fill).selectable(selectedSlot, role = Role.RadioButton) {
                                        slot = i
                                        sample = 0
                                    }.semantics {
                                        contentDescription = "$minutes minutes after logging"
                                        stateDescription = if (n == 1) "1 reading" else "$n readings"
                                    }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("+$minutes", style = MaterialTheme.typography.labelLarge, color = ink)
                                    Text(if (n > 0) n.toString() else "—", style = MaterialTheme.typography.labelSmall, color = ink)
                                }
                            }
                        }
                    }
                }
            }
            Text("Counts show recorded readings. A dash means no data.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            HorizontalDivider(color = Palette.divider)
            Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${time(from)} – ${time(from.plusSeconds(INTERVAL_SECONDS))}",
                    style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                if (point == null) {
                    Text("No readings in this interval.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                } else {
                    val caption = when {
                        points.size == 1 -> "Only reading"
                        point.value == peak.value -> "Highest recorded"
                        else -> "Recorded"
                    }
                    GlucoseReadingHeader(point.value, "$caption · ${time(point.time)}", mg, accent) { displayMg.value = !mg }
                    if (samples.size > 1) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            IconButton({ sample = index - 1 }, enabled = index > 0) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous reading")
                            }
                            Text("${index + 1} of ${samples.size}", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                            IconButton({ sample = index + 1 }, enabled = index < samples.lastIndex) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next reading")
                            }
                        }
                    }
                }
            }
            if (points.size > 1 && readingChange(points) != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("First" to points.first(), "Peak" to peak, "Last" to points.last()).forEach { (label, p) ->
                        TextButton({
                            val target = readingInterval(at, p) ?: return@TextButton
                            slot = target
                            sample = intervals[target].indexOf(p)
                        }, Modifier.weight(1f)) { Text(label, color = accent) }
                    }
                }
            }
        }
    }
}
