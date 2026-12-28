package dev.watchtracker.ui.food

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal data class NetDay(val date: LocalDate, val food: Double, val burn: Double) {
    val net get() = food - burn
}
internal fun netDays(date: LocalDate, food: Map<LocalDate, Double>, burn: (LocalDate) -> Double?): List<NetDay> =
    food.mapNotNull { (day, intake) ->
        if (day > date || day <= date.minusDays(90) || !intake.isFinite() || intake < 0) return@mapNotNull null
        burn(day)?.takeIf { it.isFinite() && it > 0 }?.let { NetDay(day, intake, it) }
    }.sortedBy { it.date }

internal fun netWindow(data: List<NetDay>, date: LocalDate, days: Int): List<NetDay> {
    val start = date.minusDays(days.toLong())
    return data.filter { it.date > start && it.date <= date }
}

private fun List<NetDay>.netValue(total: Boolean): Double? =
    if (isEmpty()) null else sumOf { it.net } / if (total) 1 else size

internal fun netForPeriod(data: List<NetDay>, date: LocalDate, days: Int, total: Boolean): Double? =
    netWindow(data, date, days).netValue(total)

private fun balanceLabel(net: Double?) = when {
    net == null -> "No paired data"
    net.roundToInt() < 0 -> "Deficit"
    net.roundToInt() > 0 -> "Surplus"
    else -> "Even"
}

private fun netText(value: Double?) = value?.let { (if (it.roundToInt() > 0) "+" else "") + kcalText(it) + " kcal" } ?: "—"

/** Keep missing days in their calendar slots. The readout and bars use this same projection. */
internal fun netSlots(data: List<NetDay>, date: LocalDate, days: Int): List<NetDay?> {
    val byDate = data.associateBy { it.date }
    val start = date.minusDays(days - 1L)
    return List(days) { index -> byDate[start.plusDays(index.toLong())] }
}

@Composable
internal fun NetEnergyCard(data: List<NetDay>, date: LocalDate, open: () -> Unit) {
    val net = data.firstOrNull { it.date == date }?.net
    Row(Modifier.fillMaxWidth().softCard().clickable(role = Role.Button, onClick = open)
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Net energy", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Text(netText(net), style = HeadingNumber.copy(fontSize = 21.sp), color = Palette.textPrimary)
            Text(if (net != null) balanceLabel(net) else "No paired data this day",
                color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        EnergyBars(remember(data, date) { netSlots(data, date, 7) }, date, Modifier.width(90.dp).height(44.dp))
        Chevron()
    }
}

@Composable
private fun EnergyBars(
    values: List<NetDay?>, date: LocalDate, modifier: Modifier,
    cursor: MutableIntState? = null, latest: Int = -1,
) {
    val days = values.size
    val start = date.minusDays(days - 1L)
    val peak = remember(values) {
        values.filterNotNull().maxOfOrNull { maxOf(it.burn, it.food) }?.coerceAtLeast(1.0) ?: 1.0
    }
    val track = Palette.divider
    val pointer = remember(values, cursor) { mutableFloatStateOf(Float.NaN) }
    val interactive = if (cursor == null) Modifier else Modifier
        .semantics {
            val focus = cursor.intValue.takeIf { it in values.indices } ?: latest
            val reading = values[focus]
            contentDescription = "Daily net energy"
            stateDescription = "${start.plusDays(focus.toLong())}, " + (reading?.let { netText(it.net) } ?: "No paired data")
            progressBarRangeInfo = ProgressBarRangeInfo(focus.toFloat(), 0f..values.lastIndex.toFloat(), days - 2)
            setProgress { target ->
                val next = target.roundToInt().coerceIn(values.indices)
                if (next != focus) cursor.intValue = next
                next != focus
            }
        }
        .pointerInput(days, date, cursor) {
            detectTapGestures { tap ->
                macroIndexAt(tap.x, size.width, days)?.let { cursor.intValue = it }
            }
        }
        .trackBarDrag(pointer) { x, width ->
            macroIndexAt(x, width, days)?.let { cursor.intValue = it }
        }
    val detailed = cursor != null
    val plot = Modifier.drawWithCache {
        val step = size.width / days
        val width = minOf(step * .34f, 13.dp.toPx())
        val sheen = barSheen(width)
        onDrawBehind {
            val baseline = size.height
            if (detailed) {
                for (line in 0..2) {
                    val y = baseline * line / 3f
                    drawLine(track, Offset(0f, y), Offset(size.width, y), .5.dp.toPx())
                }
            }
            drawLine(track, Offset(0f, baseline), Offset(size.width, baseline), .75.dp.toPx())
            values.forEachIndexed { i, value ->
                val x = step * (i + .5f)
                if (value != null && width < 2.dp.toPx()) {
                    val foodX = x - .62f * width
                    val burnX = x + .62f * width
                    if (value.food > 0) drawLine(FatColor, Offset(foodX, baseline),
                        Offset(foodX, baseline * (1 - value.food / peak).toFloat()), width)
                    drawLine(CarbColor, Offset(burnX, baseline),
                        Offset(burnX, baseline * (1 - value.burn / peak).toFloat()), width)
                } else if (value != null) {
                    nutritionBar(x - 1.12f * width, width, baseline * (value.food / peak).toFloat(), FatColor, sheen)
                    nutritionBar(x + .12f * width, width, baseline * (value.burn / peak).toFloat(), CarbColor, sheen)
                }
            }
        }
    }
    if (cursor == null) {
        Spacer(modifier.then(plot))
        return
    }
    val axis = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current
    val textHeight = rememberTextMeasurer().measure("0", axis).size.height
    val dates = remember(date, days, density.fontScale) {
        if (density.fontScale > 1.35f) listOf(start, date) else listOf(start, date.minusDays(days / 2L), date)
    }
    val formatter = remember { DateTimeFormatter.ofPattern("d MMM") }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            NutritionBarPlot(
                Modifier.fillMaxWidth().weight(1f).padding(vertical = with(density) { textHeight.toDp() / 2 })
                    .then(interactive),
                plot, days, cursor, pointer, latest, Palette.textSecondary.copy(.22f),
                Palette.surface.copy(if (Palette.isDark) .08f else .13f),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                dates.forEach { Text(it.format(formatter), style = axis, color = Palette.textSecondary) }
            }
        }
        Column(Modifier.fillMaxHeight().padding(bottom = with(density) { textHeight.toDp() }),
            verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            for (i in 3 downTo 0) {
                Text(kcalText(peak * i / 3), color = Palette.textSecondary, style = axis)
            }
        }
    }
}

@Composable
private fun EnergyBalance(net: Double) {
    val tint = when {
        net.roundToInt() > 0 -> FatInk
        net.roundToInt() < 0 -> CarbInk
        else -> Palette.textSecondary
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (net.roundToInt() != 0) Icon(
            if (net > 0) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null,
            Modifier.size(14.dp), tint = tint)
        Text(balanceLabel(net), color = tint, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun NetEnergySheet(data: List<NetDay>, date: LocalDate, close: () -> Unit, startTotal: Boolean = false) {
    dev.watchtracker.ui.screens.MetricDetailSheet("Net energy", close, bodyModifier = Modifier.nutritionChartViewport()) {
        NetEnergyHistory(data, date, startTotal)
    }
}

@Composable
internal fun NetEnergyHistory(
    data: List<NetDay>, date: LocalDate, startTotal: Boolean = false,
    meals: Map<LocalDate, FoodTotals> = emptyMap(), open: ((LocalDate) -> Unit)? = null,
) {
    var total by rememberSaveable { mutableStateOf(startTotal) }
    var period by rememberSaveable { mutableIntStateOf(1) }
    val days = listOf(7,30,90)[period]
    val dateFormat = remember { DateTimeFormatter.ofPattern("d MMM") }
    val ensure = LocalEnsureDays.current
    LaunchedEffect(date) { ensure(historyDaysNeeded(date.minusDays(89), LocalDate.now())) }
    Column {
        val values = remember(data, date, days) { netSlots(data, date, days) }
        val latest = remember(values) { values.indexOfLast { it != null } }
        if (latest < 0) {
            val logged = remember(meals, date, days) {
                meals.entries.filter { (day, totals) ->
                    day <= date && day > date.minusDays(days.toLong()) && totals.kcal.isFinite() && totals.kcal >= 0
                }.sortedByDescending { it.key }
            }
            if (logged.isEmpty()) {
                Text("No paired days", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                Text("Log meals and sync energy for the same day.", color = Palette.textSecondary)
            } else {
                val last = logged.first()
                Text("Energy eaten · ${last.key.format(dateFormat)}", style = MaterialTheme.typography.labelLarge,
                    color = Palette.textSecondary)
                Text(kcalText(last.value.kcal) + " kcal", style = HeadingNumber.copy(fontSize = 36.sp),
                    color = Palette.textPrimary)
                Text("Sync calories burned to see net energy.", color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                val intake = remember(meals, days, date) {
                    (days - 1 downTo 0).map { offset ->
                        val day = date.minusDays(offset.toLong())
                        day to meals[day]?.kcal?.takeIf { it.isFinite() && it >= 0 }
                    }
                }
                TrendBars(intake, 1.0, last.key, { day -> if (meals.containsKey(day)) open?.invoke(day) },
                    { FatColor }, format = ::kcalText, unit = "kcal", summary = false)
            }
            Spacer(Modifier.height(16.dp))
        } else {
            EnergySelection(values, date, latest)
        }
        PillTabs(listOf("7D", "1M", "3M"), period, { period = it })
        val windows = remember(date, data) {
            listOf(3, 7, 14, 30, 90).mapNotNull { span ->
                netWindow(data, date, span).takeIf { it.isNotEmpty() }?.let { span to it }
            }
        }
        if (windows.isEmpty()) {
            NetEnergyExplanation()
            return@Column
        }
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Trends", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                val last = windows.last().second.maxOf { it.date }
                Text("Last paired · ${last.format(dateFormat)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            PillTabs(listOf("Avg", "Total"), if (total) 1 else 0, { total = it == 1 }, Modifier.width(158.dp))
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(Modifier.fillMaxWidth().softCard().padding(14.dp)) {
            val compact = maxWidth / LocalDensity.current.fontScale < 276.dp
            Column {
                windows.forEachIndexed { index, (span, window) ->
                    val net = window.netValue(total)
                    val count = window.size
                    if (index > 0) HorizontalDivider(color = Palette.divider)
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("$span days", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                            Text("$count paired", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        Column(Modifier.weight(1.45f), horizontalAlignment = if (compact) Alignment.End else Alignment.Start) {
                            Text(netText(net), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                            if (compact && net != null) EnergyBalance(net)
                        }
                        if (!compact && net != null) EnergyBalance(net)
                    }
                }
            }
        }
        NetEnergyExplanation()
    }
}

private data class EnergyReading(
    val date: String, val net: Double?, val total: String, val eaten: String, val burned: String,
)

// Only the two text rows observe the cursor in composition.
@Composable
private fun EnergySelection(values: List<NetDay?>, date: LocalDate, latest: Int) {
    val cursor = rememberSaveable(date, values.size) { mutableIntStateOf(-1) }
    val reading = remember(values, date, latest, cursor) {
        val formatter = DateTimeFormatter.ofPattern("d MMM yyyy")
        barReading(values.size, cursor, latest) { index ->
            val day = values[index]
            val selected = date.minusDays((values.lastIndex - index).toLong())
            EnergyReading(
                selected.format(formatter), day?.net, netText(day?.net),
                "Eaten  " + (day?.let { kcalText(it.food) } ?: "—"),
                "Burned  " + (day?.let { kcalText(it.burn) } ?: "—"),
            )
        }
    }
    EnergyReadingHeader(reading)
    Spacer(Modifier.height(14.dp))
    EnergyBars(values, date, Modifier.fillMaxWidth().height(220.dp), cursor, latest)
    EnergyReadingAmounts(reading)
}

@Composable
private fun EnergyReadingHeader(reading: State<EnergyReading>) {
    val selected = reading.value
    Row(Modifier.fillMaxWidth().graphicsLayer(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(selected.total, style = HeadingNumber.copy(fontSize = 34.sp), color = Palette.textPrimary)
            Text(selected.date, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        }
        if (selected.net != null) EnergyBalance(selected.net)
        else Text("No paired data", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}

@Composable
private fun EnergyReadingAmounts(reading: State<EnergyReading>) {
    val selected = reading.value
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).graphicsLayer(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(selected.eaten, Modifier.weight(1f), color = FatInk, style = MaterialTheme.typography.labelLarge)
        Text(selected.burned, Modifier.weight(1f), color = CarbInk, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun NetEnergyExplanation() {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Net energy", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text("Calories eaten minus calories burned.", style = MaterialTheme.typography.bodyMedium,
            color = Palette.textSecondary)
        Text("Only days with both readings count. Missed meals can lower the estimate.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
}
