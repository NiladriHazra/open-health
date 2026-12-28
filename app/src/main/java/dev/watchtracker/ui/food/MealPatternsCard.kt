package dev.watchtracker.ui.food

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun mealCountLabel(covered: Int, total: Int) = when (total) {
    0 -> "No meals logged"
    1 -> if (covered == 1) "1 meal with readings" else "1 meal without readings"
    else -> "$covered of $total meals with readings"
}

internal enum class MealHistoryView { PROGRESS, WEEK, COMPARE }

@Composable
internal fun MealPatternsCard(
    date: LocalDate, zone: ZoneId, history: List<FoodEntry>, readings: List<TimedValue>,
    onDay: (LocalDate) -> Unit, onLog: () -> Unit,
    displayMg: Boolean = false, initialView: MealHistoryView? = null,
) {
    var result by remember(date, zone, history, readings) { mutableStateOf<MealPatterns?>(null) }
    LaunchedEffect(date, zone, history, readings) {
        result = withContext(Dispatchers.Default) { mealPatterns(date, zone, history, readings, Instant.now()) }
    }
    var view by rememberSaveable(date) { mutableStateOf(initialView) }
    val week = result ?: return
    val building = week.foodProgress < FOOD_HISTORY_GOAL
    val tint = if (Palette.isDark) Color(0xFFC0B6FF) else Color(0xFF6754BD)
    Row(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 2.dp)
        .clickable(role = Role.Button, onClickLabel = if (building) "View food logging progress" else "Review seven days of meals") {
            view = if (building) MealHistoryView.PROGRESS else MealHistoryView.WEEK
        }
        .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (building) "Meal history" else "Meal patterns",
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (building) {
                Text("See glucose readings alongside meals.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                Text("${week.foodProgress} of $FOOD_HISTORY_GOAL foods logged",
                    style = MaterialTheme.typography.labelLarge, color = tint)
            } else {
                Text(mealCountLabel(week.withReadings, week.mealCount),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                val pairs = week.repeated.count { it.comparison != null }
                Text(when {
                    pairs == 1 -> "1 comparison · 7 days"
                    pairs > 1 -> "$pairs comparisons · 7 days"
                    week.repeated.isEmpty() -> "Review 7 days"
                    week.repeated.size == 1 -> "1 food logged again · 7 days"
                    else -> "${week.repeated.size} foods logged again · 7 days"
                }, style = MaterialTheme.typography.labelLarge, color = tint)
            }
        }
        if (building) MealCoverageMark(week.foodProgress, FOOD_HISTORY_GOAL, tint, diameter = 72.dp)
        else MealCoverageMark(week.withReadings, week.mealCount, tint, diameter = 66.dp)
        Chevron()
    }
    if (view == MealHistoryView.PROGRESS && building) {
        FoodHistorySheet(week, tint, close = { view = null },
            review = { view = MealHistoryView.WEEK }, log = { view = null; onLog() })
    } else if (view != null) {
        MealPatternsSheet(week, tint, zone, displayMg, compare = view == MealHistoryView.COMPARE,
            close = { view = null }, openDay = { view = null; onDay(it) }, log = { view = null; onLog() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MealPatternsSheet(
    week: MealPatterns, tint: Color, zone: ZoneId, displayMg: Boolean, compare: Boolean,
    close: () -> Unit, openDay: (LocalDate) -> Unit, log: () -> Unit,
) {
    val first = week.days.first().date
    val last = week.days.last().date
    val short = remember { DateTimeFormatter.ofPattern("MMM d") }
    val full = remember { DateTimeFormatter.ofPattern("MMM d, yyyy") }
    val period = "${first.format(if (first.year == last.year) short else full)} – ${last.format(full)}"
    var filter by rememberSaveable(week.repeated) {
        mutableIntStateOf(if (compare) week.repeated.indexOfFirst { it.comparison != null } else -1)
    }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val selection = week.repeated.getOrNull(filter)
    val scroll = rememberScrollState()
    LaunchedEffect(filter) { if (selection != null) scroll.scrollTo(0) }
    val days = remember(week, selection) {
        if (selection == null) week.days else week.days.map { day ->
            selection.dates.firstOrNull { it.date == day.date } ?: PatternDay(day.date, emptyList())
        }
    }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(close, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, "Close meal patterns", tint = Palette.textPrimary)
                }
                Text("Meal patterns", Modifier.padding(horizontal = 48.dp).semantics { heading() },
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)
                .padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(period, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                    color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                Column(Modifier.fillMaxWidth().softCard().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selection != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${selection.name} · ${selection.portion}", Modifier.weight(1f),
                            color = tint, style = MaterialTheme.typography.titleSmall)
                        TextButton({ filter = -1 }) { Text("All meals", color = tint) }
                    }
                    Text(mealCountLabel(days.sumOf { it.covered }, days.sumOf { it.meals.size }),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Palette.textPrimary,
                        style = MaterialTheme.typography.titleLarge)
                    Text("One glucose reading within 2 hours of logging counts. Coverage can be partial.",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    CoverageWeek(days, tint, openDay)
                    Text("Tap a date to view glucose. A dash means no matching meal.",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (week.shared) Text("Nearby meals can share readings.", color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodySmall)
                selection?.comparison?.let { ServingComparison(it, zone, displayMg, tint) }
                Text("Foods logged again", Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (week.repeated.isEmpty()) {
                    Text("Log the same food and serving size on separate days to see it here.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                } else {
                    Text("Choose a food to filter the week by serving size.",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Column(Modifier.fillMaxWidth().softCard().padding(horizontal = 14.dp)) {
                        week.repeated.take(if (showAll) week.repeated.size else 3).forEachIndexed { index, item ->
                            if (index > 0) HorizontalDivider(color = Palette.divider)
                            val active = filter == index
                            Row(Modifier.fillMaxWidth().semantics { selected = active }
                                .clickable(role = Role.Button, onClickLabel = if (active) "Clear filter" else "Filter week") {
                                    filter = if (active) -1 else index
                                }.heightIn(min = 58.dp).padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(if (active) Icons.Outlined.Check else Icons.Outlined.Repeat, null,
                                    Modifier.size(30.dp).background(tint.copy(.11f), CircleShape).padding(6.dp), tint)
                                Column(Modifier.weight(1f)) {
                                    Text(item.name, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(item.portion, color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${item.dates.size} days", style = MaterialTheme.typography.labelLarge, color = tint)
                                    if (!active && item.comparison != null) Text("Compare",
                                        color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        if (week.repeated.size > 3) TextButton({
                            if (showAll && filter >= 3) filter = -1
                            showAll = !showAll
                        }, Modifier.fillMaxWidth()) {
                            Text(if (showAll) "Show fewer" else "Show all ${week.repeated.size}", color = tint)
                        }
                    }
                }
            }
            PrimaryButton("Log food · ${last.format(short)}", Modifier.fillMaxWidth().padding(vertical = 10.dp),
                icon = Icons.Outlined.Add, onClick = log)
        }
    }
}

@Composable
private fun CoverageWeek(days: List<PatternDay>, tint: Color, openDay: (LocalDate) -> Unit) {
    val name = remember { DateTimeFormatter.ofPattern("EEEE, MMM d") }
    val short = remember { DateTimeFormatter.ofPattern("EEE") }
    val fill = Brush.verticalGradient(listOf(tint.copy(.65f), tint))
    val columnWidth = maxOf(44.dp, 38.dp * LocalDensity.current.fontScale)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(columnWidth, maxWidth / days.size)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(initial = Int.MAX_VALUE))) {
            days.forEach { day ->
                val total = day.meals.size
                val caption = day.date.format(name) + ", " + mealCountLabel(day.covered, total)
                Column(Modifier.width(width).clip(RoundedCornerShape(10.dp)).clickable(
                    role = Role.Button, onClickLabel = "View glucose", onClick = { openDay(day.date) })
                    .semantics { contentDescription = caption }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(day.date.format(short), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                    Text(day.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Box(Modifier.width(14.dp).height(52.dp).clip(CircleShape)
                        .background(if (total == 0) Palette.track.copy(alpha = .4f) else tint.copy(.14f)),
                        contentAlignment = Alignment.BottomCenter) {
                        if (day.covered > 0) Spacer(Modifier.fillMaxWidth().fillMaxHeight(day.covered.toFloat() / total)
                            .background(fill, CircleShape))
                    }
                    Text(if (total == 0) "—" else "${day.covered}/$total",
                        color = Palette.textPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
