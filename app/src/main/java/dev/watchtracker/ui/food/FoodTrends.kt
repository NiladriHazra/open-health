package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.tile
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.TrendBars
import dev.watchtracker.ui.components.TrendSparkline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Missing days remain gaps. The mean should reflect days the user actually logged. */
internal fun foodHistory(entries: List<FoodEntry>, end: LocalDate, zone: ZoneId, days: Int = 90): Map<LocalDate, FoodTotals> {
    require(days > 0)
    val start = end.minusDays(days - 1L).atStartOfDay(zone).toInstant()
    val until = end.plusDays(1).atStartOfDay(zone).toInstant()
    return entries.asSequence().filter { it.time >= start && it.time < until }
        .groupBy { it.time.atZone(zone).toLocalDate() }
        .mapValues { FoodTotals.of(it.value) }
}

/** A logged zero still belongs on the chart. Check the same seven calendar dates as the bars. */
internal fun hasFoodInTrendWeek(totals: Map<LocalDate, FoodTotals>, end: LocalDate): Boolean =
    (0L..6L).any { end.minusDays(it) in totals }

/** Keep the half-unit tick and small logged portions distinct from zero. */
internal fun foodTrendNumber(amount: Double): String = when {
    !amount.isFinite() -> "—"
    amount > 0.0 && amount < 0.1 -> "<0.1"
    else -> java.math.BigDecimal.valueOf(amount).setScale(1, java.math.RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()
}

internal data class FoodTrendComparison(val span: Int, val change: Double?, val amounts: List<Double?>)

/** The change is in logged daily amounts. Never count a missing date as zero. */
internal fun foodTrendComparisons(totals: Map<LocalDate, Double>, date: LocalDate): List<FoodTrendComparison> =
    listOf(3, 7, 14, 30, 90).map { span ->
        val values = (2 * span - 1 downTo 0).map { offset ->
            totals[date.minusDays(offset.toLong())]?.takeIf { it.isFinite() && it >= 0.0 }
        }
        val full = values.filterNotNull()
        val change = if (full.size == values.size) full.takeLast(span).average() - full.take(span).average() else null
        FoodTrendComparison(span, change, values.takeLast(span))
    }

private enum class FoodMetric(val label: String, val color: Color, val value: (FoodTotals) -> Double) {
    ENERGY("Energy eaten", Color(0xFF8D86EF), FoodTotals::kcal),
    PROTEIN("Protein", ProteinColor, FoodTotals::protein),
    CARBS("Carbs", CarbColor, FoodTotals::carbs),
    FAT("Fat", FatColor, FoodTotals::fat),
    FIBER("Fiber", Color(0xFF46B59C), FoodTotals::fiber),
    SUGAR("Sugar", Color(0xFFDD83AF), FoodTotals::sugar),
    SODIUM("Sodium", Color(0xFF56A3DD), FoodTotals::sodiumMg);

    val unit get() = when (this) {
        ENERGY -> "kcal"
        SODIUM -> "mg"
        else -> "g"
    }

    fun format(amount: Double) = "${foodTrendNumber(amount)} $unit"
}

/** Keep longer histories reachable without composing an empty chart for every nutrient. */
@Composable
private fun FoodHistoryLinks(
    date: LocalDate, showGoals: Boolean, hasPlan: Boolean, metrics: List<FoodMetric>,
    openTab: (NutritionTab) -> Unit, openMetric: (FoodMetric) -> Unit,
) {
    var expanded by rememberSaveable(date) { mutableStateOf(false) }
    val range = remember(date) {
        val format = DateTimeFormatter.ofPattern("MMM d")
        "${date.minusDays(6).format(format)} – ${date.format(format)}"
    }
    Column(Modifier.fillMaxWidth().softCard()) {
        Row(Modifier.fillMaxWidth()
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide food history" else "Show food history") {
                expanded = !expanded
            }.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Food history", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text("No meals logged · $range", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, tint = Palette.textSecondary)
        }
        if (expanded) {
            NutritionTab.entries.forEach { tab ->
                if (tab != NutritionTab.Score || showGoals) {
                    val hint = if (tab == NutritionTab.Score && !hasPlan) "Set macro goals first" else null
                    HistoryLink(tab.title, hint) { openTab(tab) }
                }
            }
            metrics.forEach { metric -> HistoryLink(metric.label) { openMetric(metric) } }
        }
    }
}

@Composable
private fun HistoryLink(label: String, hint: String? = null, open: () -> Unit) {
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = Palette.divider)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open)
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        dev.watchtracker.ui.components.CardArrow()
    }
}

/** One nutrient's week: a bar for each day, then the average over the days with food logged. */
@Composable
private fun MetricTile(metric: FoodMetric, values: List<Double?>, modifier: Modifier, open: () -> Unit) {
    val active = values.filterNotNull()
    Column(modifier.pressSquish().tile().clickable(role = Role.Button, onClick = open).padding(14.dp)) {
        Text(metric.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = Palette.textSecondary, maxLines = 1)
        val track = Palette.track
        Spacer(Modifier.padding(top = 12.dp, bottom = 10.dp).fillMaxWidth().height(46.dp).drawWithCache {
            val peak = active.maxOrNull() ?: 0.0
            val step = size.width / values.size
            val width = step * .62f
            val sheen = barSheen(width)
            onDrawBehind {
                values.forEachIndexed { index, amount ->
                    val x = step * (index + .5f) - width / 2
                    if (amount == null || amount == 0.0) {
                        val h = 3.dp.toPx()
                        drawRoundRect(if (amount == null) track else metric.color, Offset(x, size.height - h), Size(width, h), CornerRadius(h / 2))
                    } else if (peak > 0.0) nutritionBar(x, width, (amount / peak * size.height).toFloat(), metric.color, sheen)
                }
            }
        })
        Text(if (active.isEmpty()) "No data" else metric.format(active.average()),
            style = HeadingNumber.copy(fontSize = 21.sp), color = Palette.textPrimary, maxLines = 1)
        Text(if (active.isEmpty()) "No meals this week" else "Average, ${active.size} of 7 days",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FoodTrends(
    entries: List<FoodEntry>, date: LocalDate, zone: ZoneId, liveGoals: Boolean = false, showGoals: Boolean = true,
    burn: (LocalDate) -> Double? = { null }, startEnergy: Boolean = false,
    previewTargets: FoodTargets? = null, initialTab: NutritionTab? = null,
    glucoseTrends: @Composable () -> Unit = {}, onDate: (LocalDate) -> Unit,
) {
    val totals = remember(entries, date, zone) { foodHistory(entries, date, zone) }
    val hasMeals = remember(totals, date) { hasFoodInTrendWeek(totals, date) }
    val metrics = remember(totals) {
        FoodMetric.entries.filter { metric ->
            metric.ordinal <= FoodMetric.FAT.ordinal || totals.values.any { metric.value(it) > 0 }
        }
    }
    var selected by rememberSaveable(date) { mutableStateOf<FoodMetric?>(if (startEnergy) FoodMetric.ENERGY else null) }
    var historyTab by rememberSaveable(date) { mutableStateOf(initialTab) }
    val targets = previewTargets ?: foodTargets(liveGoals && showGoals)
    val scores = remember(entries, zone, targets, date, historyTab != null) {
        val start = if (historyTab == null) date.minusDays(6).atStartOfDay(zone).toInstant() else null
        if (!targets.hasMacroPlan() || (start != null && !hasMeals)) emptyMap() else entries.asSequence()
            .filter { start == null || it.time >= start }
            .groupBy { it.time.atZone(zone).toLocalDate() }
            .mapNotNull { (day, foods) -> nutritionScore(foods, targets)?.let { day to it } }.toMap()
    }
    val paired = if (!hasMeals && historyTab == null) emptyList() else remember(totals, date, burn) {
        netDays(date, totals.mapValues { it.value.kcal }, burn)
    }
    historyTab?.let { tab ->
        val history = remember(entries, zone) {
            entries.groupBy { it.time.atZone(zone).toLocalDate() }.mapValues { FoodTotals.of(it.value) }
        }
        MacroHistory(history, date, open = { historyTab = null; onDate(it) }, close = { historyTab = null },
            scores = scores, hasPlan = targets.hasMacroPlan(), energy = paired, initialTab = tab, showScore = showGoals)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Trends", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        if (hasMeals) {
            if (showGoals) ScoreCard(scores, date, targets.hasMacroPlan()) { historyTab = NutritionTab.Score }
            MacroHistoryCard(totals, date) { historyTab = NutritionTab.Balance }
            NetEnergyCard(paired, date) { historyTab = NutritionTab.Energy }
        } else {
            FoodHistoryLinks(date, showGoals, targets.hasMacroPlan(), metrics,
                openTab = { historyTab = it }, openMetric = { selected = it })
        }
        glucoseTrends()
        if (showGoals) MacroGoalCard(totals, date, targets.macros)
        if (hasMeals) metrics.chunked(2).forEach { pair ->
            dev.watchtracker.ui.components.Tray {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { metric ->
                        val values = remember(totals, date, metric) { (6L downTo 0L).map { totals[date.minusDays(it)]?.let(metric.value) } }
                        MetricTile(metric, values, Modifier.weight(1f)) { selected = metric }
                    }
                }
            }
        }
    }
    selected?.let { metric ->
        var window by rememberSaveable { mutableIntStateOf(if (startEnergy) 1 else 0) }
        val comparison = remember(entries, date, zone, metric) {
            // Optional label fields have no reliable zero-vs-missing distinction in old entries.
            if (metric.ordinal > FoodMetric.FAT.ordinal) emptyList() else {
                val values = foodHistory(entries, date, zone, days = 180).mapValues { metric.value(it.value) }
                foodTrendComparisons(values, date)
            }
        }
        val count = listOf(7, 30, 90)[window]
        val points = remember(window, totals, date, metric) {
            (count - 1 downTo 0).map { offset ->
                val day = date.minusDays(offset.toLong())
                day to totals[day]?.let(metric.value)
            }
        }
        val logged = points.mapNotNull { (day, value) -> value?.let { day to it } }.reversed()
        fun open(day: LocalDate) { selected = null; onDate(day) }
        OpenHealthBottomSheet(onDismissRequest = { selected = null }, containerColor = Palette.surface,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Text(metric.label, Modifier.fillMaxWidth().padding(vertical = 12.dp),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 18.dp)
                        .padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (logged.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(foodTrendNumber(logged.map { it.second }.average()), Modifier.alignByBaseline(),
                                    style = HeadingNumber.copy(fontSize = 38.sp), color = Palette.textPrimary)
                                Text(metric.unit, Modifier.padding(start = 6.dp).alignByBaseline(),
                                    style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                            }
                            ChartNote("Average · ${logged.size} of $count days",
                                "Only days with a food log count. Missing foods or nutrients can lower the daily total.")
                            TrendBars(points, 1.0, date, { open(it) }, { metric.color },
                                format = ::foodTrendNumber, unit = metric.unit, summary = false)
                        } else Text("No meals logged", style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Segmented(listOf("7D", "1M", "3M"), window, { window = it }, ground = Palette.surface)
                        }
                    }
                }
                if (logged.isNotEmpty() && comparison.isNotEmpty()) item {
                    Text("Trend analysis", Modifier.padding(18.dp),
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChartNote("Daily average through ${date.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))}",
                            "Change from the previous period of the same length. Both periods need a log each day. Partial logs can lower the average.")
                        comparison.forEach { row ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${row.span} days", Modifier.weight(1f), color = Palette.textSecondary,
                                    style = MaterialTheme.typography.bodyMedium)
                                val value = row.change?.let {
                                    val sign = if (it < 0.0) "−" else if (it > 0.0) "+" else ""
                                    sign + metric.format(kotlin.math.abs(it))
                                }
                                Text(value ?: "—", Modifier.weight(1.5f), color = Palette.textPrimary,
                                    style = MaterialTheme.typography.titleSmall)
                                TrendSparkline(row.amounts, metric.color, Modifier.weight(1f).height(30.dp))
                            }
                        }
                    }
                }
                if (logged.isNotEmpty()) item {
                    Text("Daily history", Modifier.padding(18.dp),
                        style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                }
                items(logged, key = { it.first.toEpochDay() }) { (day, amount) ->
                    Row(Modifier.fillMaxWidth().background(Palette.surface)
                        .clickable(role = Role.Button) { open(day) }.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(day.format(DateTimeFormatter.ofPattern("EEE, MMM d")), Modifier.weight(1f), color = Palette.textSecondary)
                        Text(metric.format(amount), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        dev.watchtracker.ui.components.CardArrow()
                    }
                    if (day != logged.last().first) HorizontalDivider(Modifier.padding(start = 18.dp), color = Palette.divider)
                }
            }
        }
    }
}
