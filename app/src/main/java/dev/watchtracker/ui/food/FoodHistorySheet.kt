package dev.watchtracker.ui.food

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodHistorySheet(
    week: MealPatterns, tint: Color, close: () -> Unit, review: () -> Unit, log: () -> Unit,
) {
    val date = week.days.last().date.format(DateTimeFormatter.ofPattern("MMM d"))
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    MealCoverageMark(week.foodProgress, FOOD_HISTORY_GOAL, tint, 94.dp)
                    GlassIconButton(close, Modifier.align(Alignment.TopEnd)) {
                        Icon(Icons.Outlined.Close, "Close food history", tint = Palette.textPrimary)
                    }
                }
                Text("Your first $FOOD_HISTORY_GOAL foods", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                Text("Log the same food and portion on different days to compare recorded glucose readings.",
                    textAlign = TextAlign.Center, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Logged through $date", Modifier.weight(1f), color = Palette.textPrimary,
                            style = MaterialTheme.typography.titleSmall)
                        Text("${week.foodProgress}/$FOOD_HISTORY_GOAL", Modifier.clearAndSetSemantics {
                            contentDescription = "${week.foodProgress} of $FOOD_HISTORY_GOAL foods logged"
                        }, color = tint, style = MaterialTheme.typography.titleMedium)
                    }
                    Text("Each saved food counts, even in a shared meal. Manual calorie and macro totals don’t count.",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = review)
                    .heightIn(min = 48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Review the last 7 days", Modifier.weight(1f), color = tint, style = MaterialTheme.typography.titleSmall)
                    Chevron()
                }
            }
            PrimaryButton("Log food · $date", Modifier.fillMaxWidth().padding(vertical = 10.dp),
                icon = Icons.Outlined.Add, onClick = log)
        }
    }
}

/** Align by elapsed time only. Keep the original points for inspection, including gaps. */
@Composable
internal fun ServingComparison(pair: MealComparison, zone: ZoneId, mg: Boolean, tint: Color) {
    var older by remember(pair) { mutableStateOf(false) }
    val active = if (older) pair.previous else pair.recent
    val other = if (older) pair.recent else pair.previous
    val start = active.marker.time
    val window = remember(start) { GlucoseWindow(start, start.plusSeconds(WINDOW_SECONDS)) }
    val aligned = remember(pair, older) {
        other.samples.map { it.copy(time = start.plus(Duration.between(other.marker.time, it.time))) }
    }
    val clock = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    val time = remember(zone, clock) { DateTimeFormatter.ofPattern(clock).withZone(zone) }
    val label = remember(zone, clock) { DateTimeFormatter.ofPattern("MMM d · $clock").withZone(zone) }
    var selected by remember(pair, older) { mutableStateOf<TimedValue?>(null) }
    val point = selected ?: active.samples.singleOrNull()
    val unit = if (mg) "mg/dL" else "mmol/L"
    val range = remember(active, mg) {
        val low = glucoseNumber(active.samples.minOf { it.value }, mg)
        val high = glucoseNumber(active.samples.maxOf { it.value }, mg)
        if (low == high) low else "$low–$high"
    }
    Column(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Two hours after logging", Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text("Select a meal to inspect its readings. Other foods may differ.",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        listOf(pair.recent, pair.previous).forEach { group ->
            val chosen = group === active
            val count = group.samples.size
            Row(Modifier.fillMaxWidth().semantics { this.selected = chosen }
                .clickable(role = Role.RadioButton, onClickLabel = "Inspect this meal") { older = group === pair.previous }
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(9.dp).background(if (chosen) tint else Palette.textSecondary, CircleShape))
                Text(label.format(group.marker.time), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall, color = if (chosen) tint else Palette.textSecondary)
                if (chosen) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint)
                Text(if (count == 1) "1 reading" else "$count readings",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
        val detail = if (point != null) "${glucoseNumber(point.value, mg)} $unit · ${mealReadingTime(start, point.time, time)}"
            else "Recorded range · $range $unit"
        Text(detail,
            style = MaterialTheme.typography.titleMedium, color = tint)
        GlucoseReadingPlot(active.samples, point, window, tint, mg, time, emptyList(), aligned) { selected = it }
    }
}
