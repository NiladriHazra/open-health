package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.easeHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.*
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** One row per measured nutrient. An unreported amount never becomes a measured zero. */
internal data class DailySource(
    val macro: Macro?, val nutrient: Nutrient?, val items: List<Pair<FoodEntry, Double>>,
) {
    val title get() = macro?.label ?: requireNotNull(nutrient).title
    val unit get() = nutrient?.unit ?: "g"
    val total = items.sumOf { it.second }
    val largestShare get() = if (total > 0) items.first().second / total else null
}

internal fun dailySources(foods: List<FoodEntry>): List<DailySource> {
    if (foods.isEmpty()) return emptyList()
    fun collect(value: (FoodEntry) -> Double?) = foods.mapNotNull { food ->
        value(food)?.takeIf { it.isFinite() && it >= 0 }?.let { food to it }
    }.sortedByDescending { it.second }
    return buildList {
        for (macro in Macro.entries.reversed()) {
            val amounts = collect { food ->
                if (food.protein + food.carbs + food.fat > 0) macro.amount(food) else null
            }
            if (amounts.isNotEmpty()) add(DailySource(macro, null, amounts))
        }
        val nutrients = listOf(Nutrient.FIBER, Nutrient.OMEGA3, Nutrient.SODIUM, Nutrient.ADDED_SUGARS, Nutrient.SUGAR) +
            foods.flatMap { it.additionalNutrients.keys }
        for (nutrient in nutrients.distinct()) {
            val amounts = collect { nutrientReported(it, nutrient) }
            if (amounts.isNotEmpty()) add(DailySource(null, nutrient, amounts))
        }
    }
}

@Composable
internal fun DailyFoodSources(rows: List<DailySource>, foodCount: Int, date: LocalDate, initialExpanded: Boolean = false) {
    if (rows.isEmpty()) return
    val zone = ZoneId.systemDefault()
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val clock = remember(zone, use24) { DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a").withZone(zone) }
    var more by rememberSaveable(date) { mutableStateOf(false) }
    var opened by rememberSaveable(date) { mutableStateOf(rows.first().title.takeIf { initialExpanded }) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stack = maxWidth / LocalDensity.current.fontScale < 296.dp
        Column(Modifier.fillMaxWidth().easeHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Food contributors", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text("Bars show the largest food’s share.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Column(Modifier.fillMaxWidth().softCard(dev.watchtracker.ui.components.CardShape, 1.dp).padding(horizontal = 14.dp)) {
                rows.take(if (more) rows.size else 6).forEachIndexed { index, row ->
                    if (index != 0) HorizontalDivider(color = Palette.divider)
                    val expanded = opened == row.title
                    val ink = row.macro?.ink ?: if (row.nutrient == Nutrient.SODIUM) CarbInk else Palette.good
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button,
                        onClickLabel = if (expanded) "Hide foods" else "Show foods") {
                        opened = if (expanded) null else row.title
                    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(row.macro?.goalSymbol ?: requireNotNull(row.nutrient).goalSymbol, null, Modifier.size(18.dp), ink)
                        val value = "${amountText(row.total)} ${row.unit}"
                        val share = row.largestShare
                        if (stack || value.length > 12) {
                            Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(row.title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                Text(value, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                                if (share != null) SourceShare(share, ink, Modifier.fillMaxWidth())
                            }
                        } else {
                            Text(row.title, Modifier.weight(1.35f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            if (share != null) SourceShare(share, ink, Modifier.weight(.8f))
                            Text(value, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        }
                        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null,
                            Modifier.size(16.dp), Palette.textSecondary)
                    }
                    if (expanded) {
                        row.items.forEach { (food, amount) ->
                            val portion = if (row.total > 0) " · ${(amount / row.total * 100).roundToInt()}%" else ""
                            val detail = "${amountText(amount)} ${row.unit}$portion"
                            val stacked = stack || detail.length > 16
                            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                FoodThumb(food, photos = null, compact = true, fallbackMacro = row.macro)
                                Column(Modifier.weight(1f)) {
                                    Text(food.name, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                                    Text("${food.meal.label} · ${clock.format(food.time)}",
                                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                    if (stacked) Text(detail, style = MaterialTheme.typography.bodyMedium, color = ink)
                                }
                                if (!stacked) Text(detail, style = MaterialTheme.typography.bodyMedium, color = ink)
                            }
                        }
                        if (row.items.size < foodCount) Text("${row.items.size} of $foodCount foods reported ${row.title.lowercase()}.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (rows.size > 6) {
                    HorizontalDivider(color = Palette.divider)
                    TextButton({ more = !more }, Modifier.fillMaxWidth()) {
                        Text(if (more) "Show less" else "Show ${rows.size - 6} more", color = Palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceShare(share: Double, ink: Color, modifier: Modifier) {
    Box(modifier.height(5.dp).background(Palette.track, CircleShape)) {
        Spacer(Modifier.fillMaxHeight().fillMaxWidth(share.toFloat())
            .background(Brush.horizontalGradient(listOf(ink.copy(alpha = .38f), ink)), CircleShape))
    }
}

internal class MealGlucoseOverview(
    val date: LocalDate, val zone: ZoneId, val groups: List<MealReadingGroup>, val syncFailed: Boolean,
) {
    val covered = groups.count { it.samples.isNotEmpty() }
    // Equal-length windows are ordered by meal time. A shared observation is shown only once.
    val focus = groups.lastOrNull { it.samples.isNotEmpty() }
    val latest = focus?.lastReadings?.singleOrNull()
    val shared = latest != null && groups.count { it.samples.lastOrNull() == latest } > 1
}

/** A missing permission has no denominator. An empty import still has logged meals. */
internal fun mealGlucoseOverview(
    date: LocalDate, zone: ZoneId, entries: List<FoodEntry>, readings: List<TimedValue>?,
    now: Instant, syncFailed: Boolean = false,
): MealGlucoseOverview? {
    if (readings == null) return null
    val day = GlucoseDay(date, zone, emptyList(), entries.filter { it.time <= now }, allowed = true)
    return MealGlucoseOverview(date, zone, glucoseMealGroups(day, readings, through = now), syncFailed)
}

@Composable
internal fun MealGlucoseOverview.readingTime(): String {
    val time = latest?.time ?: return ""
    val use24 = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val clock = DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a").withZone(zone)
    return clock.format(time) + if (time.atZone(zone).toLocalDate() != date) " next day" else ""
}

@Composable
internal fun NutritionHighlights(
    entries: List<FoodEntry>, score: Int?, eaten: Double, overview: MealGlucoseOverview?,
    showReading: Boolean, mg: Boolean, openFoods: () -> Unit, openGlucose: () -> Unit,
) {
    var details by remember(overview?.date, showReading) { mutableStateOf(false) }
    val tint = if (Palette.isDark) Color(0xFFC0B6FF) else Color(0xFF6754BD)
    val focus = overview?.focus?.takeIf { showReading }
    if (details && overview != null && focus != null) {
        MealCoverageSheet(overview.date, overview.zone, overview.groups, mg, tint, focus.marker) { details = false }
    }
    val food: @Composable (Modifier) -> Unit = { mod ->
        Highlight(mod, Icons.Outlined.Restaurant, if (score == null) "Food log" else "Goal match",
            score?.toString() ?: if (entries.isEmpty()) "—" else "${kcalText(eaten)} kcal",
            when {
                entries.isEmpty() -> "No meals logged"
                score != null -> "${kcalText(eaten)} kcal eaten"
                entries.size == 1 -> "1 food"
                else -> "${entries.size} foods"
            }, FatInk, openFoods)
    }
    val glucose: @Composable (Modifier) -> Unit = { mod ->
        if (overview != null && focus != null) {
            val latest = overview.latest
            val note = when {
                latest == null -> "Compare values"
                overview.syncFailed -> "Sync incomplete"
                overview.shared -> "Shared by meals"
                focus.samples.size == 1 -> "One reading"
                focus.slots.any { !it } -> "${focus.slots.count { it }} of ${focus.slots.size} intervals"
                else -> focus.marker.meal.label
            }
            Highlight(mod, Icons.Outlined.WaterDrop, "Meal glucose",
                latest?.let { glucoseNumber(it.value, mg) } ?: "—",
                when {
                    latest == null -> "Same timestamp"
                    overview.syncFailed -> "Saved · ${overview.readingTime()}"
                    else -> "Latest · ${overview.readingTime()}"
                }, tint, { details = true },
                unit = if (latest == null) null else if (mg) "mg/dL" else "mmol/L", note = note)
        } else {
            Highlight(mod, Icons.Outlined.WaterDrop, "Meal glucose",
                if (overview == null || overview.groups.isEmpty() || showReading) "—"
                else "${overview.covered} / ${overview.groups.size}",
                when {
                    overview == null -> "Connect CGM"
                    overview.groups.isEmpty() -> "No meals logged"
                    overview.syncFailed -> "Sync incomplete"
                    overview.covered == 0 -> "No readings"
                    else -> "With readings"
                }, tint, openGlucose)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 300.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                food(Modifier.fillMaxWidth())
                glucose(Modifier.fillMaxWidth())
            }
        } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            food(Modifier.weight(1f).fillMaxHeight())
            glucose(Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Highlight(
    modifier: Modifier, icon: ImageVector, title: String, amount: String, caption: String, tint: Color, open: () -> Unit,
    unit: String? = null, note: String? = null,
) {
    Column(modifier.softCard(dev.watchtracker.ui.components.CardShape, 1.dp).clickable(role = Role.Button, onClick = open)
        .padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, Modifier.size(15.dp), tint)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Chevron(size = 14.dp, tint = Palette.textMuted)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(amount, Modifier.alignByBaseline(),
                style = HeadingNumber.copy(fontSize = if (amount.length > 5) 19.sp else 23.sp), color = Palette.textPrimary)
            if (unit != null) Text(unit, Modifier.alignByBaseline(), style = MaterialTheme.typography.labelMedium,
                color = Palette.textSecondary)
        }
        Text(caption, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}
