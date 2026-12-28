package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt
import dev.watchtracker.ui.components.HistoryColors
import dev.watchtracker.ui.components.HistoryPeriod
import dev.watchtracker.ui.components.HistoryPeriodControls
import dev.watchtracker.ui.components.HistorySpan
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.trackBarDrag
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Only logged days contribute to an average. An empty interval is distinct from zero grams. */
internal data class MacroPeriod(val start: LocalDate, val end: LocalDate, val days: Int, val grams: List<Double>) {
    fun values(average: Boolean, percent: Boolean): List<Double>? {
        if (days == 0) return null
        if (!percent) return if (average) grams.map { it / days } else grams
        val energy = grams.mapIndexed { i, g -> g * Macro.entries[i].calories }
        val total = energy.sum()
        return if (total > 0) energy.map { it * 100 / total } else null
    }
}

internal fun macroPeriods(
    totals: Map<LocalDate, FoodTotals>, start: LocalDate, end: LocalDate, weekly: Boolean,
): List<MacroPeriod> = buildList {
    var from = start
    while (from <= end) {
        val to = if (weekly) minOf(end, from.plusDays(7L - from.dayOfWeek.value)) else from
        val meals = (from.toEpochDay()..to.toEpochDay()).mapNotNull { totals[LocalDate.ofEpochDay(it)] }
        add(MacroPeriod(from, to, meals.size, Macro.entries.map { meals.sumOf(it.total) }))
        from = to.plusDays(1)
    }
}

// The plot keeps every week to preserve time gaps. The table only lists recorded weeks.
internal fun loggedMacroWeeks(weekly: List<MacroPeriod>): Map<YearMonth, List<MacroPeriod>> =
    weekly.asReversed().filter { it.days > 0 }.groupBy { YearMonth.from(it.start) }

/** Weight each recorded day equally, even when the first or last week is partial. */
internal fun macroCheckIn(weeks: List<MacroPeriod>): MacroPeriod? {
    val days = weeks.sumOf { it.days }
    if (days == 0) return null
    val grams = Macro.entries.map { macro -> weeks.sumOf { it.grams[macro.ordinal] } }
    return MacroPeriod(weeks.first().start, weeks.last().end, days, grams)
}

private fun macroNumber(value: Double) = java.math.BigDecimal.valueOf(value)
    .setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

internal fun macroIndexAt(x: Float, width: Int, count: Int): Int? =
    if (width <= 0 || count <= 0) null else (x / width * count).toInt().coerceIn(0, count - 1)

/** Shared color stops keep the joins flat even when a nutrient occupies less than one pixel. */
internal fun macroStops(values: List<Double>): List<Pair<Float, Macro>> {
    val total = values.sum()
    if (total <= 0.0) return emptyList()
    var running = 0.0
    return buildList {
        values.forEachIndexed { i, grams ->
            if (grams > 0.0) {
                add((running / total).toFloat() to Macro.entries[i])
                running += grams
                add((running / total).toFloat() to Macro.entries[i])
            }
        }
    }
}

@Composable
private fun StackChart(
    data: List<MacroPeriod>, percent: Boolean, average: Boolean, selection: MutableIntState?,
    modifier: Modifier,
) {
    val values = remember(data, percent, average) { data.map { it.values(average, percent) } }
    val track = Palette.track
    val guide = Palette.divider
    val peak = remember(values, percent) {
        if (percent) 100.0 else values.maxOfOrNull { it?.sum() ?: 0.0 } ?: 0.0
    }
    val surface = Palette.surface
    val dark = Palette.isDark
    val muted = Palette.textSecondary
    val pointer = remember(data, selection) { mutableFloatStateOf(Float.NaN) }
    val control = if (selection == null || data.isEmpty()) Modifier else Modifier
        .semantics {
            val selected = selection.intValue
            contentDescription = "Macro balance"
            val period = data[selected]
            stateDescription = if (period.start == period.end) period.start.toString() else "${period.start} to ${period.end}"
            progressBarRangeInfo = ProgressBarRangeInfo(selected.toFloat(), 0f..data.lastIndex.toFloat(),
                (data.size - 2).coerceAtLeast(0))
            setProgress { target ->
                val next = target.roundToInt().coerceIn(data.indices)
                if (next != selected) selection.intValue = next
                next != selected
            }
        }
        .pointerInput(data, selection) {
            detectTapGestures { macroIndexAt(it.x, size.width, data.size)?.let { index -> selection.intValue = index } }
        }
        .trackBarDrag(pointer) { x, width ->
            macroIndexAt(x, width, data.size)?.let { index -> selection.intValue = index }
        }

    val plot = Modifier.drawWithCache {
        val stride = size.width / data.size.coerceAtLeast(1)
        val width = minOf(stride * .58f, 13.dp.toPx())
        val radius = CornerRadius(width / 2)
        val sheen = barSheen(width)
        val bars = values.mapIndexed { i, stack ->
            val amounts = stack.orEmpty()
            val stops = macroStops(amounts)
            val height = if (stops.isEmpty()) 0f else (size.height * amounts.sum() / peak).toFloat()
            // Place a fine highlight at the top of each segment without rounding its joins.
            val brush = if (height == 0f) null else Brush.verticalGradient(
                *stops.mapIndexed { index, (fraction, m) ->
                    fraction to if (index % 2 == 0) lerp(m.color, Color.White, .16f) else m.color
                }.toTypedArray(), endY = height)
            Triple((i + .5f) * stride - width / 2, Size(width, height), brush)
        }
        onDrawBehind {
            if (selection != null && peak > 0.0) {
                for (i in 0..3) {
                    val y = size.height * i / 3f
                    drawLine(guide, Offset(0f, y), Offset(size.width, y), 0.5.dp.toPx())
                }
            }
            bars.forEach { (left, bounds, ink) ->
                if (ink == null) {
                    val h = 3.dp.toPx()
                    drawRoundRect(track,
                        Offset(left, size.height - h), Size(width, h), radius)
                } else translate(left, size.height - bounds.height) {
                    drawRoundRect(ink, size = bounds, cornerRadius = radius)
                    drawRoundRect(sheen, size = bounds, cornerRadius = radius)
                }
            }
        }
    }
    if (selection == null || data.isEmpty()) {
        Spacer(modifier.then(control).then(plot))
        return
    }
    // Reserve the same right gutter for the plot and its dates.
    val monthDay = remember { DateTimeFormatter.ofPattern("MMM d") }
    val labelStyle = MaterialTheme.typography.labelMedium
    val labelSize = rememberTextMeasurer().measure("Sep 30", labelStyle).size
    val density = LocalDensity.current
    val labelHeight = with(density) { labelSize.height.toDp() }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            NutritionBarPlot(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = labelHeight / 2).then(control),
                plot, data.size, selection, pointer, data.lastIndex, muted.copy(if (dark) .18f else .12f),
                surface.copy(if (dark) .11f else .16f),
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = (maxWidth / (with(density) { labelSize.width.toDp() } + 12.dp)).toInt().coerceIn(2, 4)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    repeat(count) { i ->
                        val period = data[(i.toFloat() / (count - 1) * data.lastIndex).roundToInt()]
                        Text((if (i == count - 1) period.end else period.start).format(monthDay),
                            color = muted, style = labelStyle)
                    }
                }
            }
        }
        if (peak > 0.0) {
            Column(Modifier.fillMaxHeight().padding(bottom = labelHeight),
                verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                for (i in 3 downTo 0) {
                    val value = peak * i / 3
                    val label = if (value >= 10) value.roundToInt().toString() else macroNumber(value)
                    Text(if (percent) "$label%" else label, color = muted, style = labelStyle)
                }
            }
        }
    }
}

@Composable
internal fun MacroHistoryCard(totals: Map<LocalDate, FoodTotals>, date: LocalDate, show: () -> Unit) {
    val week = remember(totals, date) { macroPeriods(totals, date.minusDays(6), date, false) }
    val value = week.last().values(false, false)?.sum()
    Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button, onClick = show)
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Macro balance", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Text(value?.let(::grams) ?: "No data", style = HeadingNumber.copy(fontSize = 21.sp), color = Palette.textPrimary)
        }
        StackChart(week, false, false, null, Modifier.width(90.dp).height(44.dp))
        Chevron()
    }
}

internal enum class NutritionTab(val title: String, val short: String, val icon: ImageVector) {
    Score("Nutrition score", "Score", Icons.Filled.Restaurant),
    Balance("Macro balance", "Balance", Icons.Filled.PieChart),
    Energy("Net energy", "Energy", Icons.Filled.Bolt),
}

@Composable
internal fun NutritionTabs(tab: NutritionTab, change: (NutritionTab) -> Unit, showScore: Boolean = true) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth.value / LocalDensity.current.fontScale < 338f
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NutritionTab.entries.forEach { item ->
                if (!showScore && item == NutritionTab.Score) return@forEach
                val active = item == tab
                val shade by androidx.compose.animation.animateColorAsState(
                    if (active) Palette.textPrimary else Palette.chip, label = "nutritionTab")
                Box(Modifier.weight(1f).heightIn(min = 44.dp).selectable(active, role = Role.Tab) { change(item) },
                    contentAlignment = Alignment.Center) {
                    Text(if (compact) item.short else item.title,
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(shade).padding(vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                        color = if (active) Palette.surface else Palette.textSecondary)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MacroHistory(
    totals: Map<LocalDate, FoodTotals>, date: LocalDate, open: (LocalDate) -> Unit,
    close: () -> Unit, initialWindow: Int = 0, startAverage: Boolean = true,
    scores: Map<LocalDate, NutritionScore> = emptyMap(), hasPlan: Boolean = false,
    energy: List<NetDay> = emptyList(),
    initialTab: NutritionTab = NutritionTab.Balance, showScore: Boolean = true,
) {
    var selected by rememberSaveable(date) { mutableStateOf(initialTab) }
    val tab = if (!showScore && selected == NutritionTab.Score) NutritionTab.Balance else selected
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().semantics { heading() }.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(tab.icon, null, tint = Palette.textSecondary, modifier = Modifier.size(21.dp))
            Text(tab.title, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        }
        saved.SaveableStateProvider(tab.name) {
            if (tab == NutritionTab.Score) {
                ScoreHistory(scores, date, hasPlan, open) { selected = it }
            } else if (tab == NutritionTab.Balance) {
                BalancePlot(totals, date, open, initialWindow, startAverage, showScore) { selected = it }
            } else {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().nutritionChartViewport().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    NutritionTabs(tab, { selected = it }, showScore)
                    Spacer(Modifier.height(16.dp))
                    NetEnergyHistory(energy, date, meals = totals, open = open)
                }
            }
        }
    }
}

// Keep a display list for the bounded viewport. Only the static plot needs a texture.
// A forced full-sheet buffer would have to be repainted for every cursor movement.
internal fun Modifier.nutritionChartViewport(): Modifier = graphicsLayer()

@Composable
private fun BalancePlot(
    totals: Map<LocalDate, FoodTotals>, date: LocalDate, open: (LocalDate) -> Unit,
    initialWindow: Int, startAverage: Boolean, showScore: Boolean, change: (NutritionTab) -> Unit,
) {
    var window by rememberSaveable(date) { mutableIntStateOf(initialWindow) }
    var average by rememberSaveable { mutableStateOf(startAverage) }
    var percent by rememberSaveable { mutableStateOf(false) }
    var end by rememberSaveable(date) { mutableStateOf(date) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    val period = HistoryPeriod(end, HistorySpan.entries[window])
    val start = period.start
    val earliest = remember(totals, date, end) { minOf(end, date, totals.keys.minOrNull() ?: date) }
    val weekly = remember(totals, start, end) { macroPeriods(totals, start, end, true) }
    val chart = if (window == 0) remember(totals, start, end) { macroPeriods(totals, start, end, false) } else weekly
    val selection = rememberSaveable(end, window) { mutableIntStateOf(chart.lastIndex) }
    val monthDay = remember { DateTimeFormatter.ofPattern("MMM d") }
    val daily = window == 0
    val reading = remember(chart, selection, totals, daily, average, percent) {
        val formatter = if (daily) DateTimeFormatter.ofPattern("d MMM yyyy") else monthDay
        // Capture mode values now. Unvisited slots are formatted lazily.
        val byDay = !daily && average
        val shares = percent
        barReading(chart.size, selection, chart.lastIndex) { index ->
            macroReading(chart[index], totals, formatter, daily, byDay, shares)
        }
    }
    val months = remember(weekly) { loggedMacroWeeks(weekly) }
    LazyColumn(Modifier.fillMaxWidth().nutritionChartViewport().background(Palette.background).navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Palette.surface).padding(horizontal = 18.dp)
                .padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MacroReadingHeader(reading, open, Modifier.weight(1f))
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        GlassButton({ menu = true },
                            contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Text(if (percent) "Calories %" else "Grams", color = Palette.textPrimary)
                            Icon(Icons.Filled.UnfoldMore, "Change units", Modifier.size(17.dp), tint = Palette.textSecondary)
                        }
                        GlassMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            listOf("Grams", "Calories %").forEachIndexed { i, label ->
                                GlassMenuItem(label, { percent = i == 1; menu = false })
                            }
                        }
                    }
                }
                NutritionTabs(NutritionTab.Balance, change, showScore)
                MacroAmounts(reading)
                StackChart(chart, percent, average, selection, Modifier.fillMaxWidth().height(256.dp))
                HistoryPeriodControls(period, earliest, maxOf(date, LocalDate.now()), HistoryColors(), onCalendar = { calendar = true }) {
                    window = it.span.ordinal
                    end = it.end
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Weekly history", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                if (months.isNotEmpty()) Segmented(listOf("Avg", "Total"), if (average) 0 else 1, { average = it == 0 })
            }
        }
        if (months.isEmpty()) {
            item {
                Text("No meals logged in this period", Modifier.padding(horizontal = 18.dp),
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        items(months.keys.toList(), key = { it.toString() }) { month ->
            Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy")), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                val minTableWidth = 264.dp * LocalDensity.current.fontScale
                BoxWithConstraints(Modifier.fillMaxWidth().softCard().padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Column(Modifier.horizontalScroll(rememberScrollState()).width(maxOf(maxWidth, minTableWidth))) {
                        Row {
                            Text(if (average) "Avg (g)" else "Total (g)", Modifier.weight(1.3f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                            Macro.entries.reversed().forEach { m ->
                                Text(m.label, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelMedium, color = m.ink)
                            }
                        }
                        months.getValue(month).forEach { row ->
                            HorizontalDivider(Modifier.padding(top = 2.dp), thickness = .5.dp, color = Palette.divider)
                            val numbers = row.values(average, false)
                            Row(Modifier.fillMaxWidth().heightIn(min = 34.dp).padding(vertical = 4.dp)
                                .semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                                Text(row.start.format(monthDay), Modifier.weight(1.3f), color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                                Macro.entries.reversed().forEach { m ->
                                    Text(numbers?.let { macroNumber(it[m.ordinal]) } ?: "—", Modifier.weight(1f), textAlign = TextAlign.End,
                                        style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            val checkIn = remember(weekly) { macroCheckIn(weekly) }
            Column(Modifier.fillMaxWidth().background(Palette.surface).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Macro balance", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text("Grams show weight. Percentages show each macro’s share of calories.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                if (checkIn != null) MacroCheckIn(checkIn)
            }
        }
    }
    if (calendar) FoodCalendarSheet(end, maxOf(date, LocalDate.now()), totals.mapValues { it.value.kcal },
        onPick = { end = it; calendar = false }, onDismiss = { calendar = false })
}

@OptIn(ExperimentalLayoutApi::class)
private data class MacroReading(
    val latest: LocalDate?, val date: String, val total: AnnotatedString, val amounts: List<String>?,
)

private fun macroReading(
    selected: MacroPeriod, totals: Map<LocalDate, FoodTotals>, formatter: DateTimeFormatter,
    daily: Boolean, average: Boolean, percent: Boolean,
): MacroReading {
    val summary = selected.values(average, false)
    val amount = summary?.sum()?.let(::grams)
    val total = buildAnnotatedString {
        append(amount?.removeSuffix(" g") ?: "No data")
        if (amount != null) {
            pushStyle(SpanStyle(fontSize = 24.sp))
            append("g")
            pop()
        }
    }
    val latest = (selected.end.toEpochDay() downTo selected.start.toEpochDay()).firstNotNullOfOrNull {
        LocalDate.ofEpochDay(it).takeIf(totals::containsKey)
    }
    val dateLabel = if (daily) selected.start.format(formatter)
        else "${selected.start.format(formatter)} – ${selected.end.format(formatter)}"
    val values = if (percent) selected.values(false, true) else summary
    return MacroReading(latest, dateLabel, total, values?.map { macroNumber(it) + if (percent) "%" else " g" })
}

// Keep the controls, menu and measured axes out of a drag update.
@Composable
private fun MacroReadingHeader(reading: State<MacroReading>, open: (LocalDate) -> Unit, modifier: Modifier) {
    val selected = reading.value
    val latest = selected.latest
    Column(modifier.graphicsLayer().clickable(enabled = latest != null, role = Role.Button,
        onClickLabel = "Open food log") { latest?.let(open) }) {
        Text(selected.total, style = HeadingNumber.copy(fontSize = if (latest == null) 30.sp else 39.sp,
            fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(selected.date, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            if (latest != null) Chevron()
        }
    }
}

@Composable
private fun MacroAmounts(reading: State<MacroReading>) {
    val selectedValues = reading.value.amounts
    Row(Modifier.fillMaxWidth().graphicsLayer(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Macro.entries.reversed().forEach { m ->
            Column(Modifier.weight(1f)) {
                Text(m.label, color = m.ink, style = MaterialTheme.typography.labelLarge)
                Text(selectedValues?.get(m.ordinal) ?: "—",
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MacroCheckIn(period: MacroPeriod) {
    val daily = period.values(average = true, percent = false) ?: return
    val shares = period.values(average = true, percent = true)
    var percent by rememberSaveable(period.start, period.end) { mutableStateOf(false) }
    HorizontalDivider(Modifier.padding(top = 6.dp), color = Palette.divider)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Macro check-in", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            Text(if (period.days == 1) "1 logged day" else "Daily average · ${period.days} logged days",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        if (shares != null) Segmented(listOf("g", "%"), if (percent) 1 else 0, { percent = it == 1 })
    }
    MacroSplit(daily[0], daily[1], daily[2], legend = !percent || shares == null)
    if (percent && shares != null) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Macro.entries.forEach { macro ->
                Text("${macroNumber(shares[macro.ordinal])}% ${macro.label}", color = macro.ink,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
