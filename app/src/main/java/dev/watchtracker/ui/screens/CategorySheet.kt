package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.tile
import androidx.compose.material.icons.outlined.History
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import dev.watchtracker.UiState
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.food.Macro
import dev.watchtracker.ui.food.kcalText
import dev.watchtracker.ui.food.macroShares
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.*
import kotlin.math.roundToInt
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class Category(
    val title: String, val icon: ImageVector, val color: Color, val open: () -> Unit,
    val readings: List<MetricSpec> = emptyList(),
    val aliases: List<String> = emptyList(),
)
// Use the same reading, unit and formatting for a search result and its history.
internal val categoryReadings = mapOf(
    Detail.STRAIN to listOf(
        MetricSpec("Strain score", "%", { it.strain?.times(100.0 / Scoring.MAX_STRAIN) },
            MetricSpecs.strain.colors, fixed = 0.0..100.0),
        MetricSpec("Exercise duration", "min", { day ->
            day.workouts.takeIf { it.isNotEmpty() }?.sumOf { it.duration.seconds }?.div(60.0)
        }, MetricSpecs.strain.colors),
        stepCount, MetricSpecs.activeKcal,
        MetricSpec("Peak heart rate", "bpm", { it.peakHr?.toDouble() }, MetricSpecs.avgHr.colors),
    ),
    Detail.RECOVERY to listOf(
        MetricSpecs.recovery.copy(label = "Recovery score"),
        MetricSpecs.hrv.copy(label = "Heart rate variability (HRV)"),
        MetricSpecs.restingHr.copy(label = "Resting heart rate"),
    ),
    Detail.SLEEP to listOf(
        MetricSpecs.sleepScore.copy(label = "Sleep performance"),
        MetricSpec("Time in bed", "min", { it.sleep?.inBed?.toMinutes()?.toDouble() }, MetricSpecs.sleepHours.colors),
        MetricSpec("Time asleep", "min", { it.sleep?.asleep?.toMinutes()?.toDouble() }, MetricSpecs.sleepHours.colors),
    ),
    Detail.STRESS to listOf(
        MetricSpec("Average stress", "/ 100", { it.stress?.average?.times(100.0 / 3) },
            MetricSpecs.strain.colors, fixed = 0.0..100.0),
    ),
    Detail.HEALTH to listOf(
        MetricSpecs.breathing.copy(label = "Respiratory rate"),
        MetricSpec("Blood oxygen (SpO₂)", "%", { it.spo2 }, MetricSpecs.breathing.colors, { it.oneDecimal() }),
        MetricSpec("Skin temperature change", "°C", { it.skinTempDeltaC }, MetricSpecs.breathing.colors, { it.oneDecimal() }),
    ),
)

internal fun strainReadings(display: CaloriesDisplay) = categoryReadings.getValue(Detail.STRAIN).map {
    if (it === MetricSpecs.activeKcal) MetricSpecs.dailyEnergy(display) else it
}

private fun MetricSpec.matches(query: String) = label.contains(query, true) ||
    (unit == "kcal" && "Calories".contains(query, true)) ||
    (label == "Respiratory rate" && "Breathing".contains(query, true)) ||
    (label == "Resting heart rate" && "Resting HR".contains(query, true))

@Composable
private fun CategoryLinks(title: String, groups: List<Category>, dismiss: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
        Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(16.dp))) {
            groups.forEachIndexed { index, group ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 54.dp), color = Palette.divider)
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { dismiss(); group.open() }
                    .heightIn(min = 50.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(group.icon, null, Modifier.size(30.dp).background(group.color, RoundedCornerShape(8.dp))
                        .padding(5.dp), tint = Color.White)
                    Text(group.title, Modifier.weight(1f).padding(start = 12.dp),
                        style = MaterialTheme.typography.titleMedium, fontSize = 16.sp, color = Palette.textPrimary)
                    Chevron()
                }
            }
        }
    }
}

@Composable
private fun CategoryTiles(metrics: List<MetricSpec>, day: DayMetrics, days: List<DayMetrics?>, color: Color, open: (String) -> Unit) {
    val (measured, empty) = metrics.partition { it.pick(day)?.isFinite() == true }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (measured.isNotEmpty()) dev.watchtracker.ui.components.Tray {
            measured.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { metric ->
                        Column(Modifier.weight(1f).fillMaxHeight().pressSquish(.985f).tile()
                            .clickable(role = Role.Button) { open(metric.label) }.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(metric.label, Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                            TrendSparkline(days.map { it?.let(metric.pick)?.takeIf(Double::isFinite) }, color, Modifier.fillMaxWidth().height(38.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(metric.pick(day)?.let(metric.format) ?: "—", fontFamily = Heading, fontSize = 22.sp, color = Palette.textPrimary, maxLines = 1)
                                if (metric.unit.isNotEmpty()) Text(if (metric.unit == "%") "%" else " ${metric.unit}", Modifier.padding(bottom = 2.dp),
                                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        if (empty.isNotEmpty()) dev.watchtracker.ui.components.MissingReadings(empty.map { it.label }, "No reading this day. See history",
            icon = Icons.Outlined.History) { open(empty.first().label) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategorySheet(state: UiState, day: DayMetrics, dismiss: () -> Unit, open: (Detail) -> Unit,
                           food: () -> Unit, journal: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    var selected by rememberSaveable(day.date) { mutableStateOf<String?>(null) }
    val display = state.settings.calculations.caloriesDisplay
    val strain = remember(display) { strainReadings(display) }
    val main = listOf(
        Category("Strain", Icons.Outlined.Bolt, Color(0xffff9629), { open(Detail.STRAIN) }, strain),
        Category("Recovery", Icons.Outlined.Favorite, Color(0xff30c68a), { open(Detail.RECOVERY) }, categoryReadings.getValue(Detail.RECOVERY)),
        Category("Sleep", Icons.Outlined.Bedtime, Color(0xff8095ff), { open(Detail.SLEEP) }, categoryReadings.getValue(Detail.SLEEP)),
        Category("Stress", Icons.Outlined.Spa, Color(0xff38bbb5), { open(Detail.STRESS) }, categoryReadings.getValue(Detail.STRESS)),
        Category("Energy", Icons.Outlined.BatteryFull, Color(0xff7abb45), { open(Detail.ENERGY) }),
        Category("Nutrition", Icons.Outlined.Restaurant, Color(0xffffad41), food),
    )
    val more = listOf(
        Category("Health Monitor", Icons.Outlined.MonitorHeart, Color(0xffea7f94), { open(Detail.HEALTH) }, categoryReadings.getValue(Detail.HEALTH)),
        Category("Body composition", Icons.Outlined.Person, Color(0xff8e82e4), { open(Detail.BODY) }),
        Category("Activities", Icons.Outlined.FitnessCenter, Color(0xff4fa4e6), { open(Detail.ACTIVITIES) }),
        Category("Journal", Icons.Outlined.Book, Color(0xff9b87be), journal),
        Category("Health reports", Icons.Outlined.CalendarMonth, Color(0xff6f94b7), { open(Detail.WEEKLY) },
            aliases = listOf("Weekly report", "Monthly recap", "Yearly recap", "Year in review")),
    )
    val days = remember(day.date, state.days) {
        val first = day.date.minusDays(13)
        val byDate = state.days.filter { it.date in first..day.date }.associateBy { it.date }
        List(14) { byDate[first.plusDays(it.toLong())] }
    }
    val search = query.trim()
    val groups = main + more
    val visible = groups.filter { g ->
        g.title.contains(search, true) || g.aliases.any { it.contains(search, true) } || g.readings.any { it.matches(search) }
    }
    val primary = visible.filter { it in main }
    val secondary = visible.filter { it in more }
    val scroll = rememberLazyListState()
    LaunchedEffect(search) { scroll.scrollToItem(0) }
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding().imePadding()) {
            Text("All Categories",fontFamily=Heading,fontSize=24.sp,color=Palette.textPrimary)
            TextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical=12.dp),singleLine=true,
                placeholder={ Text("Search categories", color = Palette.textSecondary) },
                leadingIcon={ Icon(Icons.Outlined.Search,null, tint = Palette.textSecondary) },
                trailingIcon={ if (query.isNotEmpty()) IconButton({ query="" }) { Icon(Icons.Outlined.Close,"Clear search") } }, container = Palette.surfaceHigh)
            LazyColumn(state=scroll,contentPadding=PaddingValues(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if (visible.isEmpty()) item { Text("No matching categories",color=Palette.textSecondary) }
                if (primary.isNotEmpty()) item("main") { CategoryLinks("Main", primary, dismiss) }
                if (search.isNotEmpty() && secondary.isNotEmpty()) item("more") { CategoryLinks("More", secondary, dismiss) }
                visible.forEach { g ->
                    val metrics = g.readings.filter { g.title.contains(search,true) || it.matches(search) }
                    if (metrics.isNotEmpty()) item("group-${g.title}") {
                        Text(g.title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge,
                            color = Palette.textSecondary)
                    }
                    // Browsing shows readings as tiles and puts the empty ones on one line; a search lists every match.
                    if (search.isEmpty() && metrics.isNotEmpty()) item("tiles-${g.title}") {
                        CategoryTiles(metrics, day, days, g.color) { selected = it }
                    }
                    if (search.isNotEmpty()) items(metrics,key={ it.label }) { metric ->
                        val x = metric.pick(day)?.takeIf(Double::isFinite)
                        Row(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(14.dp))
                            .pressSquish(.985f).clickable(role = Role.Button) {
                                focus.clearFocus()
                                selected = metric.label
                            }.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(metric.label, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                                val suffix = when (metric.unit) { "", "%" -> metric.unit; else -> " ${metric.unit}" }
                                Text(if (x == null) "No data" else metric.format(x) + suffix,
                                    fontFamily=Heading,fontSize=24.sp,color=Palette.textPrimary)
                            }
                            TrendSparkline(days.map { it?.let(metric.pick)?.takeIf(Double::isFinite) },
                                g.color, Modifier.size(86.dp, 38.dp))
                            Chevron()
                        }
                    }
                }
                if (search.isEmpty()) item("more") { CategoryLinks("More", secondary, dismiss) }
            }
        }
    }
    selected?.let { label ->
        groups.asSequence().flatMap { it.readings.asSequence() }.firstOrNull { it.label == label }?.let { spec ->
            ReadingHistory(spec, state.days, day.date) { selected = null }
        }
    }
}

@Composable
internal fun NutritionSummary(
    totals: FoodTotals, score: Int?, burned: Double?, showGlucose: Boolean, glucose: TimedValue?, mg: Boolean,
) {
    val fraction = score?.let { it / 100.0 } ?: burned?.takeIf { it > 0 }?.let { totals.kcal / it } ?: 0.0
    val reading = score?.toString() ?: if (totals.kcal > 0) kcalText(totals.kcal) else "—"
    val unit = if (score != null) "Score" else "kcal"
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
        if (maxWidth < 260.dp * scale) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FoodDial(reading, unit, fraction)
                MacroColumns(totals, Modifier.fillMaxWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FoodDial(reading, unit, fraction)
                MacroColumns(totals, Modifier.weight(1f))
            }
        }
    }
    if (showGlucose && glucose != null) {
        HorizontalDivider(color = Palette.divider)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Blood glucose", Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            val glucoseUnit = if (mg) "mg/dL" else "mmol/L"
            Text(glucose?.let {
                val time = it.time.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))
                "${dev.watchtracker.ui.food.glucoseNumber(it.value, mg)} $glucoseUnit · $time"
            } ?: "— $glucoseUnit", style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
        }
        if (totals.kcal <= 0 || burned != null) Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun FoodDial(reading: String, unit: String, fraction: Double) {
    val track = Palette.track
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    Box(Modifier.size(80.dp * scale), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val filled = (fraction.coerceIn(0.0, 1.0) * 45).roundToInt()
            repeat(45) { i ->
                val t = i / 44f
                val rad = Math.toRadians(135.0 + 270.0 * t)
                val direction = Offset(kotlin.math.cos(rad).toFloat(), kotlin.math.sin(rad).toFloat())
                val color = if (i < filled) lerp(Color(0xFFE8ADDE), Color(0xFF767CF8), t) else track
                drawLine(color, center + direction * size.width * .415f, center + direction * size.width * .48f,
                    2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(reading, fontFamily = Heading, fontSize = when {
                reading.length > 5 -> 14.sp
                reading.length > 3 -> 17.sp
                else -> 22.sp
            }, color = Palette.textPrimary, maxLines = 1)
            Text(unit, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        }
    }
}

@Composable
private fun MacroColumns(totals: FoodTotals, modifier: Modifier) {
    val shares = remember(totals) { macroShares(totals, percent = true) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (macro in listOf(Macro.FAT, Macro.CARBS, Macro.PROTEIN)) {
            val grams = macro.total(totals).roundToInt()
            Column(Modifier.weight(1f)) {
                Text(macro.label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                Text("$grams g", fontFamily = Heading, fontSize = 15.sp, color = if (grams > 0) macro.ink else Palette.textSecondary)
                dev.watchtracker.ui.workout.ShareKeys(macro.color, shares.getValue(macro).toFloat(), Modifier.fillMaxWidth().padding(top = 7.dp).height(28.dp), keys = 9)
            }
        }
    }
}
