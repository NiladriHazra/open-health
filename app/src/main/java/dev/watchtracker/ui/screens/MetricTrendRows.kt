package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.ArrowCircleUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.MetricHistory
import dev.watchtracker.ui.components.MetricSpec
import dev.watchtracker.ui.components.MetricSpecs
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.grouped
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.LocalDate
import kotlin.math.roundToLong
import kotlin.math.sqrt

internal data class DetailTrend(val spec: MetricSpec, val icon: ImageVector, val ink: List<Color>)

private val orange = listOf(Color(0xFFFF8A43), Color(0xFFFF8A43))
private val green = listOf(Color(0xFF59B660), Color(0xFF87CF57))
private val exercise = MetricSpec("Exercise duration", "", { day ->
    day.workouts.takeIf { it.isNotEmpty() }?.sumOf { it.duration.seconds }?.div(60.0)
}, orange, format = { Duration.ofMinutes(it.roundToLong().coerceAtLeast(0L)).formatHm() })
private val oxygen = MetricSpec("Oxygen saturation", "%", { it.spo2 }, green, { it.oneDecimal() })
private val temperature = MetricSpec("Skin temperature change", "°C", { it.skinTempDeltaC }, green, { it.oneDecimal() })

internal val recoveryTrendRows = listOf(
    DetailTrend(MetricSpecs.recovery, Icons.Outlined.Spa, MetricSpecs.recovery.colors),
    DetailTrend(MetricSpecs.hrv, Icons.Outlined.MonitorHeart, green),
    DetailTrend(MetricSpecs.restingHr, Icons.Filled.Favorite, green),
    DetailTrend(MetricSpecs.breathing.copy(label = "Respiratory rate"), Icons.Outlined.Air, green),
    DetailTrend(oxygen, Icons.Outlined.Bloodtype, green),
    DetailTrend(temperature, Icons.Outlined.Thermostat, green),
    DetailTrend(MetricSpecs.sleepScore, Icons.Outlined.Bedtime, green),
)

@Composable
private fun rememberStrainTrends(state: UiState, selected: LocalDate): List<DetailTrend> {
    val activity = state.raw?.activity
    val display = state.settings.calculations.caloriesDisplay
    return remember(display, activity, selected) {
        // Pick one consistent measure per series. Never compare active calories to total calories.
        val energy = MetricSpecs.dailyEnergy(display, preferTotal = (activity?.get(selected)?.totalKcal ?: 0.0) > 0.0)
        buildList {
            add(DetailTrend(MetricSpecs.strain, Icons.Outlined.Speed, MetricSpecs.strain.colors))
            add(DetailTrend(exercise, Icons.Outlined.Timer, orange))
            add(DetailTrend(MetricSpecs.avgHr.copy(label = "Average HR"), Icons.Filled.Favorite, orange))
            add(DetailTrend(energy, Icons.Filled.LocalFireDepartment, orange))
            add(DetailTrend(MetricSpecs.steps.copy(label = "Step count", format = { it.roundToLong().grouped() }),
                Icons.AutoMirrored.Filled.DirectionsWalk, orange))
        }
    }
}

private data class DetailSeries(val trend: DetailTrend, val readings: List<Double?>) {
    val value = readings.last()
    private val previous = readings.dropLast(1).filterNotNull()
    private val mean = previous.takeIf { it.size >= 3 }?.average()
    val band = mean?.let { middle ->
        val deviation = sqrt(previous.sumOf { (it - middle) * (it - middle) } / (previous.size - 1))
        (middle - deviation)..(middle + deviation)
    }
}

@Composable
internal fun rememberTrendRows(detail: Detail, state: UiState, selected: LocalDate): List<DetailTrend> {
    val rows = when (detail) {
        Detail.RECOVERY -> recoveryTrendRows
        Detail.STRAIN -> rememberStrainTrends(state, selected)
        Detail.STRESS -> stressTrends
        else -> return emptyList()
    }
    return remember(rows, state.days, selected) {
        // Keep older metrics accessible through history, even with no recent samples.
        rows.filter { row ->
            state.days.asReversed().any { day -> day.date <= selected && row.spec.pick(day)?.isFinite() == true }
        }
    }
}

internal fun LazyListScope.trendCards(
    rows: List<DetailTrend>, days: List<DayMetrics>, selected: LocalDate, onOpen: (String) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = "trend_title") {
        Text("Trends", Modifier.padding(top = 23.dp, bottom = 4.dp), color = Palette.textPrimary,
            fontFamily = Heading, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
    // Share one date index without doing work for charts on the initial screen.
    val lastMonth by lazy {
        val byDate = days.associateBy { it.date }
        List(30) { byDate[selected.minusDays(29L - it)] }
    }
    val (measured, waiting) = rows.partition { it.spec.pick(days.firstOrNull { day -> day.date == selected } ?: return@partition false)?.isFinite() == true }
    items(measured, key = { "trend_${it.spec.label}" }, contentType = { "trend" }) { trend ->
        val series = remember(trend, days, selected) {
            DetailSeries(trend, lastMonth.map { day -> day?.let(trend.spec.pick)?.takeIf(Double::isFinite) })
        }
        DetailTrendCard(series) { onOpen(trend.spec.label) }
    }
    if (waiting.isNotEmpty()) item(key = "trend_waiting") {
        dev.watchtracker.ui.components.MissingReadings(waiting.map { it.spec.label }, "No reading this day. See history",
            icon = Icons.Outlined.History) { onOpen(waiting.first().spec.label) }
    }
}

@Composable
internal fun TrendHistory(
    rows: List<DetailTrend>, label: String?, days: List<DayMetrics>, selected: LocalDate, onDismiss: () -> Unit,
) {
    val current = rows.firstOrNull { it.spec.label == label } ?: return
    val specs = listOf(current.spec) + rows.filterNot { it === current }.map { it.spec }
    MetricDetailSheet("Trends", onDismiss = onDismiss) {
        MetricHistory(specs, days, selected, card = false)
    }
}

@Composable
private fun DetailTrendCard(row: DetailSeries, onOpen: () -> Unit) {
    val spec = row.trend.spec
    val shape = dev.watchtracker.ui.components.CardShape
    val muted = Palette.textSecondary
    val value = row.value
    val band = row.band
    val up = value != null && band != null && value > band.endInclusive
    val down = value != null && band != null && value < band.start
    val (status, badge, tint) = when {
        value == null -> Triple("View history", Icons.Outlined.History, muted)
        band == null -> Triple("Building baseline", Icons.Outlined.Schedule, muted)
        up -> Triple("Above usual", Icons.Filled.ArrowCircleUp, if (Palette.isDark) Color(0xFF82B9FF) else Color(0xFF387AC8))
        down -> Triple("Below usual", Icons.Filled.ArrowCircleDown, if (Palette.isDark) Color(0xFFFFB16F) else Color(0xFFB65D17))
        else -> Triple("Usual range", Icons.Filled.CheckCircle, if (Palette.isDark) Color(0xFF68D2A4) else Color(0xFF27835C))
    }
    Column(
        Modifier.fillMaxWidth().pressSquish(.985f)
            .cardSurface(shape).clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 110.dp).padding(start = 15.dp, end = 17.dp, top = 10.dp, bottom = 11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(row.trend.icon, null, Modifier.size(16.dp), tint = muted.copy(.65f))
            Text(spec.label, Modifier.weight(1f).padding(horizontal = 7.dp), fontFamily = Heading, fontSize = 15.sp,
                lineHeight = 19.sp, color = muted)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = muted)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(value?.let(spec.format) ?: "—", fontFamily = Heading, fontSize = 28.sp,
                        lineHeight = 34.sp, letterSpacing = (-.7).sp, color = Palette.textPrimary, modifier = Modifier.weight(1f, fill = false))
                    if (value != null && spec.unit.isNotBlank()) {
                        Text(spec.unit, Modifier.padding(start = 4.dp, bottom = 2.dp), fontSize = 18.sp,
                            lineHeight = 24.sp, fontFamily = Heading, color = muted)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(badge, null, Modifier.size(15.dp), tint = tint)
                    Text(status, color = tint, fontFamily = Heading, fontSize = 14.sp, lineHeight = 18.sp)
                }
            }
            DetailSparkline(row, Modifier.weight(1f).height(62.dp))
        }
    }
}

/** The same thirty date slots are used across rows. Keep gaps wherever the watch had no reading. */
@Composable
private fun DetailSparkline(row: DetailSeries, modifier: Modifier) {
    val values = row.readings
    val known = remember(values) { values.filterNotNull() }
    if (known.isEmpty()) return
    val reveal = rememberReveal(values.size)
    LaunchedEffect(reveal) { reveal.animateTo(1f, tween(480)) }
    val colors = row.trend.ink
    val low = known.min()
    val high = known.max()
    val last = values.indexOfLast { it != null }
    val outline = Palette.surface
    val dark = Palette.isDark
    Canvas(modifier) {
        val edge = 6.dp.toPx()
        fun x(i: Int) = edge + (size.width - edge * 2) * i / values.lastIndex
        fun y(v: Double) = if (high == low) size.height / 2 else
            edge + (size.height - 2 * edge) * ((high - v) / (high - low)).toFloat()
        val accent = colors[colors.size / 2]
        val line = Brush.verticalGradient(colors.reversed(), startY = edge, endY = size.height - edge)
        clipRect(right = (size.width + edge * 3) * reveal.value, top = -edge * 3, bottom = size.height + edge * 3) {
            row.band?.let { band ->
                val top = y(band.endInclusive).coerceIn(0f, size.height)
                val bottom = y(band.start).coerceIn(0f, size.height)
                drawRect(accent.copy(if (dark) .14f else .085f), Offset(edge, top),
                    Size(size.width - edge * 2, (bottom - top).coerceAtLeast(2.dp.toPx())))
            }
            values.forEachIndexed { i, value ->
                if (value == null) return@forEachIndexed
                val point = Offset(x(i), y(value))
                val previous = values.getOrNull(i - 1)
                if (previous != null) {
                    drawLine(line, Offset(x(i - 1), y(previous)), point, 2.dp.toPx(), StrokeCap.Round)
                } else if (values.getOrNull(i + 1) == null) drawCircle(line, 1.8.dp.toPx(), point)
                if (i == last) {
                    drawCircle(outline, 5.5.dp.toPx(), point)
                    drawCircle(line, 3.5.dp.toPx(), point)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MetricDetailSheet(
    title: String,
    onDismiss: () -> Unit,
    bodyModifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Only the chart inside this sheet can change the header. Other detail sheets keep their own title.
    val metric = remember(title) { mutableStateOf<String?>(null) }
    val heading = metric.value ?: title
    OpenHealthBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center) {
                GlassIconButton(onDismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, "Close $heading", tint = Palette.textPrimary)
                }
                Text(heading, Modifier.padding(horizontal = 48.dp), style = MaterialTheme.typography.titleSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = Palette.textPrimary)
            }
            Column(bodyModifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .then(if (metric.value == null) Modifier.padding(horizontal = 20.dp, vertical = 16.dp) else Modifier)) {
                CompositionLocalProvider(dev.watchtracker.ui.components.LocalHistoryTitle provides metric) {
                    content()
                }
            }
        }
    }
}
