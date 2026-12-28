package dev.watchtracker.ui.workout

import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Air
import dev.watchtracker.domain.HeartZones
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import dev.watchtracker.R
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.workout.*
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal enum class FocusPanel { HISTORY, FILTER, WALK, FILTERED }

@Composable
internal fun CardioFocus(
    sessions: List<CardioSession>, zoneScale: HeartZones, initial: FocusPanel? = null, modifier: Modifier? = null,
) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val history by produceState(emptyList<CardioZoneTime>(), sessions, zoneScale, zone) {
        value = withContext(Dispatchers.Default) { zoneHistory(sessions, zoneScale, zone) }
    }
    if (history.isEmpty()) return
    val types = remember(history) { history.map { it.type }.distinct().sortedBy { it.label } }
    var open by rememberSaveable { mutableStateOf(initial != null) }
    var picker by rememberSaveable { mutableStateOf(initial == FocusPanel.FILTER || initial == FocusPanel.WALK) }
    var selected by rememberSaveable { mutableStateOf(CardioType.WALK.takeIf { initial == FocusPanel.FILTERED }) }
    val recent = remember(history, today) { history.filter { it.date in today.minusDays(29)..today }.zoneTotals() }
    if (modifier != null) SoftCard(modifier, onClick = { open = true }) {
        val total = recent.sum()
        val peak = recent.indices.maxBy { recent[it] }
        dev.watchtracker.ui.components.CardHeading(androidx.compose.material.icons.Icons.Outlined.MonitorHeart, "Zones")
        Text(if (total > 0) "Zone ${peak + 1}" else "No data", Modifier.padding(top = 6.dp), style = headingStyle(22.sp), color = Palette.textPrimary, maxLines = 1)
        Text(if (total > 0) "${(100 * recent[peak] / total).roundToInt()}% of 30 days" else "No zone time yet",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        Spacer(Modifier.weight(1f).height(12.dp))
        if (total > 0) dev.watchtracker.ui.components.TickBar(recent.mapIndexed { i, v -> zoneColors[i] to v.toFloat() }, Modifier.fillMaxWidth().height(34.dp))
    } else SoftCard(onClick = { open = true }) {
        CardTitle("Cardio focus", "Heart rate zones · 30 days") {
            Icon(Icons.Filled.ChevronRight, null, tint = Palette.textSecondary)
        }
        Spacer(Modifier.height(12.dp))
        ZoneSummary(recent)
    }
    if (open) FitnessSheet("Cardio focus", { open = false }, chart = true) {
        FitnessPeriod(today, history.first().date, details = { range ->
            val totals = history.filter { it.date in range && (selected == null || it.type == selected) }.zoneTotals()
            Text("Time in zones", style = MaterialTheme.typography.titleMedium)
            if (totals.sum() > 0) SoftCard { ZoneRows(totals) }
            else Text("No heart rate samples for this period.", color = Palette.textSecondary)
            ChartNote("Heart rate samples only",
                "Each bar shows time in each heart rate zone that day. Activities without heart rate samples are excluded.")
        }) { range ->
            val window = remember(history, selected, range) {
                history.filter { it.date in range && (selected == null || it.type == selected) }
            }
            val totals = remember(window) { window.zoneTotals() }
            val peak = totals.indices.maxBy { totals[it] }
            val total = totals.sum()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (total > 0) "Zone ${peak + 1}" else "No zone time", style = headingStyle(34.sp, -.8f))
                    Text("${range.start.format(fitDate)} – ${range.endInclusive.format(fitDate)}",
                        style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                }
                if (total > 0) Text("${(100 * totals[peak] / total).roundToInt()}%",
                    Modifier.background(zoneColors[peak].copy(.14f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.titleMedium, color = FitInk.deep(zoneColors[peak]))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassIconButton({ picker = true }) { Icon(Icons.Filled.Tune, "Filter by activity") }
                ChoicePill("All", selected == null, { selected = null })
                types.forEach { type -> ChoicePill(type.label, selected == type, { selected = type }) }
            }
            if (total > 0) {
                val daily = remember(window) { window.groupBy { it.date }.mapValues { it.value.zoneTotals() } }
                DailyZonePlot(daily, range)
            }
        }
        if (picker) {
            var draft by rememberSaveable { mutableStateOf(if (initial == FocusPanel.WALK) CardioType.WALK else selected) }
            var query by rememberSaveable { mutableStateOf("") }
            FitnessSheet("Filter by activity", { picker = false }) {
                SearchField(query, { query = it }, "Search activities")
                val choices = (listOf<CardioType?>(null) + types).filter { (it?.label ?: "All activities").contains(query.trim(), true) }
                if (choices.isEmpty()) Text("No matching activities", color = Palette.textSecondary)
                choices.forEach { type ->
                    SoftCard(onClick = { draft = type }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(type?.icon() ?: Icons.Filled.Tune, null, tint = Palette.textSecondary)
                            Text(type?.label ?: "All activities", Modifier.weight(1f).padding(horizontal = 10.dp))
                            if (type == draft) Icon(Icons.Filled.Check, "Selected", tint = Palette.accent)
                        }
                    }
                }
                dev.watchtracker.ui.onboarding.BigButton("Show ${draft?.label ?: "all activities"}", {
                    selected = draft
                    picker = false
                })
            }
        }
    }
}

@Composable
private fun DailyZonePlot(daily: Map<LocalDate, DoubleArray>, range: ClosedRange<LocalDate>) {
    val peak = daily.values.maxOfOrNull { it.sum() }?.takeIf { it > 0 } ?: return
    val unit = if (peak >= 60) 60 else 1
    val step = kotlin.math.ceil(peak / (unit * 3)).toInt()
    val ceiling = step * unit * 3.0
    val days = (range.endInclusive.toEpochDay() - range.start.toEpochDay() + 1).toFloat()
    val axis = remember { DateTimeFormatter.ofPattern("MMM d") }
    val grid = Palette.grid
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.weight(1f).height(216.dp).padding(vertical = 9.dp).semantics {
            contentDescription = "Daily time by heart rate zone for ${daily.size} days"
        }) {
            val slot = size.width / days
            val width = if (slot < 2.dp.toPx()) slot else minOf(slot * .68f, 14.dp.toPx())
            for (i in 0..3) {
                val y = i * size.height / 3
                drawLine(grid, Offset(0f, y), Offset(size.width, y), .8.dp.toPx())
            }
            val outline = Path()
            daily.forEach { (date, seconds) ->
                val x = (date.toEpochDay() - range.start.toEpochDay()) * slot + (slot - width) / 2
                val top = size.height * (1 - seconds.sum() / ceiling).toFloat()
                if (top >= size.height) return@forEach
                val sheen = Brush.horizontalGradient(listOf(Color.White.copy(.19f), Color.Transparent,
                    Color.Black.copy(.08f)), x, x + width)
                outline.reset()
                outline.addRoundRect(RoundRect(Rect(x, top, x + width, size.height), CornerRadius(width / 2)))
                clipPath(outline) {
                    var bottom = size.height
                    seconds.forEachIndexed { i, value ->
                        val h = size.height * (value / ceiling).toFloat()
                        bottom -= h
                        if (h > 0f) drawRect(zoneColors[i], Offset(x, bottom), Size(width, h))
                    }
                    drawRect(sheen, Offset(x, top), Size(width, size.height - top))
                }
            }
        }
        Column(Modifier.height(216.dp), verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End) {
            for (i in 3 downTo 0) Text(if (i == 3) "${i * step}${if (unit == 60) "m" else "s"}" else "${i * step}",
                style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(range.start.format(axis), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Text(range.endInclusive.format(axis), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}

@Composable
private fun ZoneSummary(seconds: DoubleArray) {
    val total = seconds.sum()
    if (total == 0.0) {
        Text("No zone time recorded", color = Palette.textSecondary)
        return
    }
    val peak = seconds.indices.maxBy { seconds[it] }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Zone ${peak + 1}", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
        Text("${(100 * seconds[peak] / total).roundToInt()}%", color = FitInk.deep(zoneColors[peak]))
    }
    Spacer(Modifier.height(12.dp))
    ZoneRows(seconds)
}

internal enum class OxygenPanel { HISTORY, RANGE, ANALYSIS, GUIDE }
internal fun oxygenText(value: Double) = "%.1f".format(Locale.US, value)

@Composable
internal fun CardioFitnessCard(cardio: CardioState, maxHr: Int, initial: OxygenPanel? = null) {
    val zone = ZoneId.systemDefault()
    val measured = remember(cardio.vo2, zone) { dailyReadings(cardio.vo2, zone) }
    val readings = remember(measured, cardio.sessions, maxHr, zone) {
        measured.ifEmpty {
            dailyReadings(cardio.sessions.mapNotNull { s ->
                CardioFitness.estimateVo2Max(s, maxHr)?.let { s.start to it }
            }, zone)
        }
    }
    var open by rememberSaveable { mutableStateOf(initial != null) }
    val title = if (measured.isEmpty()) "Estimated VO₂ max" else "VO₂ max"
    val source = if (measured.isEmpty()) "Run pace and heart rate" else "Device readings"
    val latest = readings.lastOrNull()
    if (latest == null) {
        dev.watchtracker.ui.components.MissingReadings(listOf("VO₂ max"), if (cardio.loaded) "Appears after a tracked run" else "Reading workouts…",
            icon = androidx.compose.material.icons.Icons.Outlined.Air)
        return
    }
    SoftCard(onClick = { open = true }) {
        CardTitle(title, source) { Icon(Icons.Filled.ChevronRight, null, tint = Palette.textSecondary) }
        FitnessValue(oxygenText(latest.second), "ml/kg/min", latest.first.format(fitDate))
        if (readings.size > 1) HistoryLine(readings, FitInk.good, ::oxygenText, readings.first().first..latest.first)
    }
    if (open) OxygenHistorySheet(readings, measured.isEmpty(), initial) { open = false }
}

@Composable
internal fun OxygenHistorySheet(
    readings: List<Pair<LocalDate, Double>>, estimated: Boolean = false,
    initial: OxygenPanel? = null, close: () -> Unit,
) {
    val latest = readings.lastOrNull() ?: return
    var range by rememberSaveable { mutableStateOf(initial == OxygenPanel.RANGE) }
    var guide by rememberSaveable { mutableStateOf(initial == OxygenPanel.GUIDE) }
    FitnessSheet(if (estimated) "Estimated VO₂ max" else "VO₂ max", close,
        scrollToEnd = initial == OxygenPanel.ANALYSIS || initial == OxygenPanel.GUIDE, chart = true) {
        FitnessPeriod(latest.first, readings.first().first, details = { period ->
            val points = remember(period, readings) { readings.filter { it.first in period } }
            if (points.isNotEmpty()) {
                SoftCard(onClick = { range = true }, shape = RoundedCornerShape(18.dp)) {
                    OxygenRange(points, estimated)
                }
                OxygenTrends(points.last(), readings)
                if (range) OxygenRangesSheet(points, estimated) { range = false }
            }
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClickLabel = "Open VO₂ max guide") { guide = true }) {
                Image(painterResource(R.drawable.bg_sky_dusk), null, Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop)
                Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(
                    listOf(Color(0xD8162036), Color(0x95233750)))).padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.AutoMirrored.Filled.DirectionsRun, null, Modifier.size(32.dp), tint = Color.White)
                    Column(Modifier.weight(1f)) {
                        Text("Reading your VO₂ max", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text("Units, sources and trends", style = MaterialTheme.typography.bodySmall, color = Color.White)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = Color.White)
                }
            }
            if (guide) OxygenGuide(estimated, points.lastOrNull()) { guide = false }
        }) { period ->
            val points = remember(period, readings) { readings.filter { it.first in period } }
            var inspected by remember(points) { mutableIntStateOf(points.lastIndex) }
            val point = points.getOrNull(inspected)
            if (point == null) {
                Text("No readings", style = MaterialTheme.typography.headlineMedium)
                Text("${period.start.format(fitDate)} – ${period.endInclusive.format(fitDate)}", color = Palette.textSecondary)
            } else {
                FitnessValue(oxygenText(point.second), "ml/kg/min", point.first.format(fitDate),
                    if (estimated) "Run estimate" else "Device reading")
                HistoryLine(points, FitInk.good, ::oxygenText, period, inspected) { inspected = it }
            }
        }
    }
}

@Composable
internal fun OxygenRange(points: List<Pair<LocalDate, Double>>, estimated: Boolean, expanded: Boolean = false) {
    val distribution = remember(points) { OxygenDistribution(points) }
    val low = distribution.low
    val high = distribution.high
    val latest = distribution.latest
    val accent = FitInk.good
    val lowLabel = oxygenText(low.second)
    val highLabel = oxygenText(high.second)
    val flat = lowLabel == highLabel
    val currentLabel = oxygenText(latest.second)
    val source = if (estimated) "Run estimate" else "Device reading"
    var index by remember(points) { mutableIntStateOf(0) }
    val rows = listOf(
        Triple("Latest", latest.first.format(fitDate), latest.second),
        Triple("Highest", high.first.format(fitDate), high.second),
        Triple("Average", "${points.size} days", distribution.average),
        Triple("Lowest", low.first.format(fitDate), low.second),
    )
    val selected = rows[index]
    if (expanded) {
        FitnessValue(oxygenText(selected.third), "ml/kg/min", selected.second, selected.first)
        Spacer(Modifier.height(12.dp))
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(when {
                    points.size == 1 -> if (estimated) "Run estimate" else "Device reading"
                    estimated -> "Estimated range"
                    else -> "Recorded range"
                }, style = MaterialTheme.typography.titleMedium)
                Text(when {
                    points.size == 1 -> latest.first.format(fitDate)
                    flat -> "${points.size} similar readings"
                    else -> "Latest of ${points.size} readings"
                }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            Text(currentLabel, Modifier.background(accent.copy(.13f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp), style = headingStyle(20.sp),
                color = if (Palette.isDark) accent else lerp(accent, Color.Black, .48f))
            Icon(Icons.Filled.ChevronRight, "View range", tint = Palette.textSecondary)
        }
    }
    if (flat) {
        if (expanded) Text(
            if (points.size == 1) "$source · One day in this period"
            else if (estimated) "Similar run estimates across ${points.size} days"
            else "Similar device readings across ${points.size} days",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        return
    }
    val position = distribution.position(selected.third) ?: return
    if (!expanded) Spacer(Modifier.height(10.dp))
    Canvas(Modifier.fillMaxWidth().height(if (expanded) 42.dp else 24.dp).semantics {
        contentDescription = "${selected.first} ${oxygenText(selected.third)}, minimum $lowLabel, maximum $highLabel"
    }) {
        val edge = 10.dp.toPx()
        val width = (size.width - edge * 2).coerceAtLeast(0f)
        val mark = Offset(edge + position * width, center.y)
        val rail = Brush.horizontalGradient(listOf(FitInk.cardio.copy(.28f), accent.copy(.42f)))
        drawLine(rail, Offset(edge, center.y), Offset(edge + width, center.y),
            8.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        // Only mark observed values. Missing days and population thresholds have no position here.
        for ((_, value) in points) {
            val fraction = distribution.position(value) ?: continue
            val ink = lerp(FitInk.cardio, accent, fraction)
            drawCircle(ink, 3.dp.toPx(), Offset(edge + fraction * width, center.y))
        }
        drawCircle(Brush.radialGradient(listOf(accent.copy(.64f), accent.copy(0f)), mark, 12.dp.toPx()),
            12.dp.toPx(), mark)
        drawCircle(Color.White, 8.dp.toPx(), mark)
        drawCircle(accent, 5.dp.toPx(), mark)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(lowLabel, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
        Text(highLabel, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium)
    }
    if (expanded) {
        Text(if (estimated) "Each dot marks a daily run estimate." else "Each dot marks the last device reading of a day.",
            Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Column(Modifier.selectableGroup()) {
            rows.forEachIndexed { i, (label, date, value) ->
                val active = index == i
                val shape = RoundedCornerShape(14.dp)
                Row(Modifier.fillMaxWidth().clip(shape).background(if (active) accent.copy(.12f) else Color.Transparent)
                    .selectable(active, role = Role.RadioButton) { index = i }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(active, onClick = null, tint = accent)
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.titleSmall)
                        Text(date, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    Text(oxygenText(value), style = headingStyle(22.sp), color = Palette.textPrimary)
                }
            }
        }
    }
}

@Composable
private fun OxygenGuide(estimated: Boolean, latest: Pair<LocalDate, Double>?, close: () -> Unit) {
    FitnessSheet("Reading your VO₂ max", close) {
        if (latest != null) {
            FitnessValue(oxygenText(latest.second), "ml/kg/min", latest.first.format(fitDate))
        }
        Text("What is VO₂ max?", style = MaterialTheme.typography.titleSmall)
        Text("The most oxygen your body can use during intense exercise.", color = Palette.textSecondary)
        Text("Units", style = MaterialTheme.typography.titleSmall)
        Text("Milliliters of oxygen per kilogram of body weight per minute.", color = Palette.textSecondary)
        Text(if (estimated) "Run estimates" else "Device readings", style = MaterialTheme.typography.titleSmall)
        Text(if (estimated) "Open Health estimates this from run pace and heart rate when device readings are unavailable."
            else "The chart shows the last device reading each day. Run estimates are excluded.", color = Palette.textSecondary)
        Text("Compare dates", style = MaterialTheme.typography.titleSmall)
        Text("Select a time range, then tap a point to see its date and value.", color = Palette.textSecondary)
        Text("Trends compare the last reading in the range with earlier readings. Missing days stay blank.",
            color = Palette.textSecondary)
    }
}

@Composable
private fun OxygenTrends(latest: Pair<LocalDate, Double>, readings: List<Pair<LocalDate, Double>>) {
    val periods = remember(readings, latest) {
        listOf(3L, 7L, 14L, 30L, 90L).mapNotNull { days ->
            readings.lastOrNull { it.first <= latest.first.minusDays(days) }
        }.distinctBy { it.first }
    }
    if (periods.isEmpty()) {
        Text("Trends need readings at least 3 days apart.", color = Palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text("Trends analysis", style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 8.dp))
    SoftCard(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth()) {
            listOf("Period", "Change", "Trend").forEach { label ->
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
            }
        }
        for (previous in periods) {
            val offset = latest.first.toEpochDay() - previous.first.toEpochDay()
            val diff = latest.second - previous.second
            val trend = remember(readings, previous, latest) {
                readings.filter { it.first in previous.first..latest.first }.map { it.second }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp), color = Palette.divider)
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$offset days", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(if (kotlin.math.abs(diff) < .05) "0.0" else "%+.1f".format(Locale.US, diff), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                if (trend.size > 1) Sparkline(trend, FitInk.good, Modifier.weight(1f).height(28.dp))
                else HorizontalDivider(Modifier.weight(1f), color = Palette.hairline)
            }
        }
    }
    ChartNote("How changes are calculated",
        "Changes compare the latest reading in this period with earlier readings. Periods show the actual days between readings.")
}
