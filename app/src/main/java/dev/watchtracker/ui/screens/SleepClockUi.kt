package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.HistoryColors
import dev.watchtracker.ui.components.LocalHistoryColors
import dev.watchtracker.ui.components.MetricHistory
import dev.watchtracker.ui.components.MetricSpec
import dev.watchtracker.ui.components.MetricSpecs
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.liquid.GlassIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*

internal object SleepInk {
    val surface = Color(0xFF394977)
    val surfaceHigh = Color(0xFF293759)
    val track = Color(0xFF586991)
    val textPrimary = Color.White
    val textSecondary = Color(0xFFD1DBF5)
    val textMuted = Color(0xFFC1CDEE)
    val accent = Color(0xFFAFC9FF)
}

private val nightHistory = HistoryColors(
    surface = SleepInk.surface, surfaceHigh = SleepInk.surfaceHigh, background = Color(0xFF20283C),
    track = SleepInk.track, textPrimary = SleepInk.textPrimary, textSecondary = SleepInk.textSecondary,
    textMuted = SleepInk.textMuted, ink = Color.White,
)

private val nightShape = RoundedCornerShape(17.dp)

@Composable
internal fun NightSheetHeader(title: String, close: () -> Unit, subtitle: String? = null, icon: ImageVector? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (icon != null) Icon(icon, null, tint = SleepInk.accent)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SleepInk.textSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        GlassIconButton(onClick = close) { Icon(Icons.Outlined.Close, "Close $title", tint = Color.White) }
    }
}

@Composable
internal fun SleepClock(coaching: Coaching, settings: UserSettings, showCalculation: Boolean = false) {
    val bed = coaching.bedtime ?: return
    var alarm by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(showCalculation) }
    if (alarm) dev.watchtracker.ui.alarm.SleepAlarmSheet(bed.bedtime, settings.sleepNeedHours) { alarm = false }
    val reasons = coaching.sleepReasons.filter { it.second.isNotBlank() }
    val scheduled = settings.bedtime != null && settings.wakeTime != null
    val source = if (scheduled) "Your schedule" else if (bed.estimate != null) "Estimate" else "Coach"
    val windDown = bed.bedtime.minusMinutes(30)
    Column(Modifier.fillMaxWidth().clip(nightShape).background(SleepInk.surface), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf("Wind down" to windDown, "Target bedtime" to bed.bedtime).forEach { (label, time) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = SleepInk.textMuted)
                    Text(time.formatTime(), style = MaterialTheme.typography.titleLarge, color = Color.White)
                }
            }
        }
        SleepDial(bed)
        Row(Modifier.clip(nightShape).clickable(onClickLabel = "Open sleep alarm") { alarm = true }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Wake up at  ", style = MaterialTheme.typography.bodyLarge, color = SleepInk.textMuted)
            Text(bed.wakeTime.formatTime(), style = MaterialTheme.typography.titleMedium, color = Color.White)
            Icon(Icons.Outlined.ChevronRight, null, tint = SleepInk.textMuted)
        }
        Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .06f)).clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Time in bed tonight", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(bed.timeInBed.formatHm(), style = MaterialTheme.typography.titleSmall, color = Color.White)
            Icon(Icons.Outlined.ChevronRight, null, tint = SleepInk.textMuted)
        }
    }
    if (expanded) SleepCalculationSheet(bed, source, settings, if (scheduled) null else coaching.sleepWhy,
        if (scheduled) emptyList() else reasons) { expanded = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepCalculationSheet(
    bed: Bedtime, source: String, settings: UserSettings, why: String?, reasons: List<Pair<String, String>>, close: () -> Unit,
) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Color(0xFF20283C), contentColor = Color.White,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        val estimate = bed.estimate
        NightSheetHeader(if (estimate != null) "How sleep need is calculated" else source, close)
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth().background(SleepInk.surfaceHigh, nightShape).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (estimate != null) {
                    CalculationLine("Sleep goal", estimate.goal.formatHm())
                    CalculationLine("Catch-up time", "+${estimate.catchUp.formatHm()}")
                    HorizontalDivider(color = SleepInk.track)
                    CalculationLine("Sleep needed", estimate.sleepNeeded.formatHm(), total = true)
                    CalculationLine("Time awake in bed", "+${estimate.awakeTime.formatHm()}")
                } else {
                    CalculationLine("Target bedtime", bed.bedtime.formatTime())
                    CalculationLine("Wake time", bed.wakeTime.formatTime())
                }
                HorizontalDivider(color = SleepInk.track)
                CalculationLine("Time in bed", bed.timeInBed.formatHm(), total = true)
            }
            if (estimate != null) {
                Text(if (bed.sleepDebt.toMinutes() == 0L) "You met your goal on the last recorded night, so there’s no catch-up time."
                    else "Your last recorded night fell ${bed.sleepDebt.formatHm()} short of your goal. Up to 90 minutes of that sleep debt count toward tonight’s target.",
                    color = SleepInk.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Text("The plan allows ${estimate.awakeTime.toMinutes()} minutes for falling asleep and brief wakes. Counting back from ${bed.wakeTime.formatTime()} gives a bedtime of ${bed.bedtime.formatTime()}.",
                    color = SleepInk.textSecondary, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("Time in bed includes any time you spend awake between bedtime and wake-up.", color = SleepInk.textSecondary)
                reasons.forEach { (name, value) -> Text("$name · $value", color = SleepInk.textSecondary) }
                why?.let { Text(it, color = SleepInk.textSecondary) }
            }
            SleepResources(settings)
        }
    }
}

@Composable
internal fun SleepResources(settings: UserSettings) {
    var reading by rememberSaveable { mutableStateOf<ScoreArticle?>(null) }
    Text("Resources", style = MaterialTheme.typography.titleMedium)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(ScoreArticle.SLEEP, ScoreArticle.RECOVERY).forEach { article ->
            item(key = article.name) {
                Column(Modifier.fillParentMaxWidth(.72f).clip(nightShape)
                    .clickable(role = Role.Button) { reading = article }, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    ArticleImage(article, Modifier.fillMaxWidth().aspectRatio(1.85f))
                    Text(article.intro, Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = SleepInk.textSecondary)
                }
            }
        }
    }
    reading?.let { HelpResources(HelpPage.SCORES, settings, it, {}, { reading = null }) }
}

@Composable
internal fun CalculationLine(label: String, value: String, total: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), color = if (total) Color.White else SleepInk.textSecondary,
            style = if (total) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
        Text(value, style = if (total) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall)
    }
}

@Composable
internal fun SleepDial(bed: Bedtime) {
    val fraction = remember { Animatable(0f) }
    LaunchedEffect(bed) { fraction.snapTo(0f); fraction.animateTo(1f, tween(850)) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    Canvas(Modifier.padding(top = 14.dp).widthIn(max = 316.dp).fillMaxWidth(.9f).aspectRatio(1f)) {
        val r = size.minDimension / 2
        fun point(hours: Float, radius: Float): Offset {
            val angle = hours * PI / 12
            return center + Offset(sin(angle).toFloat(), -cos(angle).toFloat()) * radius
        }
        drawCircle(SleepInk.surfaceHigh)
        val track = r * .85f
        val width = r * .17f
        drawCircle(Color(0xFF455581), track, style = Stroke(width))
        val start = bed.bedtime.toSecondOfDay() / 3600f
        val sweep = bed.timeInBed.toMinutes() / 4f * fraction.value
        fun arc(angle: Float, span: Float, color: Color) {
            drawArc(color, angle, span, false, center - Offset(track, track), Size(track * 2, track * 2), style = Stroke(width, cap = StrokeCap.Round))
        }
        arc(start * 15 - 97.5f, 7.5f, Color(0xFF6076AC))
        arc(start * 15 - 90, sweep, Color(0xFF819CE4))
        for (i in 0 until 96) {
            val hour = i / 4f
            drawLine(SleepInk.textMuted.copy(alpha = if (i % 4 == 0) .7f else .28f),
                point(hour, r * .716f), point(hour, r * (if (i % 4 == 0) .681f else .701f)), 1.dp.toPx())
            if (i % 8 == 0) {
                val p = point(hour, r * .57f)
                val label = when (i) { 0 -> "12 AM"; 48 -> "12 PM"; else -> (i / 4 % 12).toString() }
                paint.color = (if (i % 24 == 0) Color.White else SleepInk.textMuted).toArgb()
                paint.textSize = r * .082f
                drawContext.canvas.nativeCanvas.drawText(label, p.x, p.y - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
        val moon = point(0f, r * .35f)
        drawCircle(Color.White, r * .038f, moon)
        drawCircle(SleepInk.surfaceHigh, r * .035f, moon + Offset(r * .018f, -r * .012f))
        drawCircle(Color(0xFFFFD765), r * .035f, point(12f, r * .35f))
        listOf(start, start + sweep / 15).forEach { hour ->
            drawCircle(Color.White, r * .048f, point(hour, track))
            drawCircle(Color(0xFF6885D2), r * .025f, point(hour, track))
        }
    }
}

@Composable
internal fun NightLabel(label: String) {
    Text(label, Modifier.padding(top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.titleMedium, color = Color.White)
}

@Composable
internal fun NightTimeline(day: DayMetrics, zone: ZoneId, days: List<DayMetrics>, raw: RawHealthData?, settings: UserSettings) {
    val sleep = day.sleep ?: return
    var open by rememberSaveable(day.date) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(nightShape).background(SleepInk.surface).clickable { open = !open }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Outlined.Bedtime, null, tint = SleepInk.accent)
        Column(Modifier.weight(1f)) {
            Text("Primary sleep", color = Color.White, style = MaterialTheme.typography.titleSmall)
            Text("${sleep.start.formatTime(zone)} – ${sleep.end.formatTime(zone)}", color = SleepInk.textMuted, style = MaterialTheme.typography.bodySmall)
        }
        Text(Duration.between(sleep.start, sleep.end).formatHm(), color = Color.White)
        Icon(Icons.Outlined.ChevronRight, null, tint = SleepInk.textMuted)
    }
    if (open) PrimarySleepSheet(day, days, zone, raw, settings) { open = false }
}

internal data class NightTrend(val icon: ImageVector, val spec: MetricSpec)

internal fun nightTrends(zone: ZoneId, dips: Map<Instant, Double>): List<NightTrend> {
    val colors = MetricSpecs.sleepScore.colors
    val duration: (Double) -> String = { Duration.ofMinutes(it.roundToLong()).formatHm() }
    val clock: (Double) -> String = { LocalTime.MIDNIGHT.plusMinutes(it.roundToLong()).formatTime() }
    // Anchor midnight to the wake date so 11:59 PM and 12:01 AM stay two minutes apart.
    fun minutes(instant: Instant, day: LocalDate) =
        Duration.between(day.atStartOfDay(), instant.atZone(zone).toLocalDateTime()).toMinutes().toDouble()
    return listOf(
        NightTrend(Icons.Outlined.Bedtime, MetricSpecs.sleepScore),
        NightTrend(Icons.Outlined.Bed, MetricSpec("Time asleep", "", { it.sleep?.asleep?.toMinutes()?.toDouble() }, colors, duration, minuteTicks = true)),
        NightTrend(Icons.Outlined.Nightlight, MetricSpec("REM sleep", "", { it.sleep?.stageTotals?.get(SleepStage.REM)?.toMinutes()?.toDouble() }, colors, duration, minuteTicks = true)),
        NightTrend(Icons.Outlined.Bedtime, MetricSpec("Deep sleep", "", { it.sleep?.stageTotals?.get(SleepStage.DEEP)?.toMinutes()?.toDouble() }, colors, duration, minuteTicks = true)),
        NightTrend(Icons.Outlined.MonitorHeart, MetricSpec(SleepFactor.DIP.label, "%", { day ->
            day.sleep?.start?.let(dips::get)
        }, colors)),
        NightTrend(Icons.Outlined.FavoriteBorder, MetricSpecs.restingHr),
        NightTrend(Icons.Outlined.MonitorHeart, MetricSpecs.hrv),
        NightTrend(Icons.Outlined.Bed, MetricSpec("Sleep balance", "", { d -> d.sleep?.let { (it.asleep - it.need).toMinutes().toDouble() } },
            colors, { val rounded = it.roundToLong()
                (if (rounded < 0) "−" else if (rounded > 0) "+" else "") + Duration.ofMinutes(abs(rounded)).formatHm()
            }, minuteTicks = true)),
        NightTrend(Icons.Outlined.Schedule, MetricSpec("Sleep start", "", { d -> d.sleep?.let { minutes(it.start, d.date) } }, colors, clock, minuteTicks = true)),
        NightTrend(Icons.Outlined.Alarm, MetricSpec("Wake time", "", { d -> d.sleep?.let { minutes(it.end, d.date) } }, colors, clock, minuteTicks = true)),
        NightTrend(Icons.Outlined.Schedule, MetricSpec("Time to fall asleep", "", { d ->
            d.sleep?.let { latency(it) }?.toMinutes()?.takeIf { it > 0 }?.toDouble()
        }, colors, duration, higherIsBetter = false, minuteTicks = true)),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NightTrends(
    day: DayMetrics, days: List<DayMetrics>, week: List<DayMetrics>, zone: ZoneId, onDate: (LocalDate) -> Unit,
    initialMetric: String? = null, showAnalysis: Boolean = false, raw: RawHealthData? = null,
) {
    var dips by remember(raw, days, day.date, zone) { mutableStateOf(emptyMap<Instant, Double>()) }
    LaunchedEffect(raw, days, day.date, zone) {
        if (raw != null && raw.heartRate.isNotEmpty()) {
            dips = withContext(Dispatchers.Default) {
                val primary = days.filter { it.date <= day.date }.mapNotNull { it.sleep?.primarySession() }
                sleepDips(primary, raw, zone)
            }
        }
    }
    val trends = remember(zone, dips) { nightTrends(zone, dips) }
    val recentDays = remember(week, day.date) {
        val byDate = week.associateBy { it.date }
        List(7) { byDate[day.date.minusDays(6L - it)] }
    }
    val visible = remember(days, day.date, trends) {
        trends.filter { (_, spec) -> days.any { it.date <= day.date && spec.pick(it) != null } }
    }
    if (visible.isEmpty()) return
    var selected by rememberSaveable(day.date) { mutableStateOf(initialMetric) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NightLabel("Trends")
        visible.forEach { (icon, spec) ->
            val value = spec.pick(day)
            val recent = recentDays.map { it?.let(spec.pick) }
            val prior = recent.dropLast(1).filterNotNull()
            val average = prior.takeIf { it.size >= 3 }?.average()
            val status = when {
                value == null -> "View history"
                spec.label == "Sleep balance" -> if (value < 0) "Below sleep need" else "Sleep need met"
                average == null -> "Building baseline"
                else -> "Recent avg · ${spec.format(average)}${spec.unit}"
            }
            val tint = if (spec.label == "Sleep balance" && value != null && value < 0) Color(0xFFFFB373) else SleepInk.accent
            Row(Modifier.fillMaxWidth().clip(nightShape).background(SleepInk.surface).clickable { selected = spec.label }
                .padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(icon, null, Modifier.size(16.dp), tint = SleepInk.textMuted)
                        Text(spec.label, style = MaterialTheme.typography.labelLarge, color = SleepInk.textMuted)
                    }
                    Text(value?.let { spec.format(it) + spec.unit } ?: "—", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Text(status, style = MaterialTheme.typography.bodySmall, color = tint)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(17.dp), tint = SleepInk.textMuted)
                    Canvas(Modifier.size(82.dp, 54.dp).padding(7.dp)) {
                        val data = recent.filterNotNull()
                        val low = data.minOrNull() ?: return@Canvas
                        val high = data.maxOrNull() ?: return@Canvas
                        var previous: Offset? = null
                        recent.forEachIndexed { i, v ->
                            if (v == null) { previous = null; return@forEachIndexed }
                            val p = Offset(size.width * (1 - (recent.lastIndex - i) / 6f),
                                if (high == low) size.height / 2 else size.height * ((high - v) / (high - low)).toFloat())
                            previous?.let { drawLine(tint, it, p, 1.7.dp.toPx(), StrokeCap.Round) }
                            drawCircle(tint, 1.4.dp.toPx(), p)
                            if (i == recent.lastIndex) {
                                drawCircle(tint.copy(alpha = .22f), 8.dp.toPx(), p)
                                drawCircle(Color.White, 3.5.dp.toPx(), p)
                                drawCircle(tint, 2.dp.toPx(), p)
                            }
                            previous = p
                        }
                    }
                }
            }
        }
    }
    val spec = visible.firstOrNull { it.spec.label == selected }?.spec ?: return
    val visibleDays = remember(days, day.date) { days.filter { it.date <= day.date }.sortedBy { it.date } }
    val score = spec.label == MetricSpecs.sleepScore.label
    val hasAnalysis = score || spec.label == "Time asleep"
    val scroll = key(spec.label) { rememberLazyListState(if (showAnalysis && hasAnalysis && spec.label == initialMetric) 1 else 0) }
    val tabs = rememberLazyListState((visible.indexOfFirst { it.spec == spec } - 1).coerceAtLeast(0))
    OpenHealthBottomSheet(onDismissRequest = { selected = null }, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF20283C), contentColor = Color.White) {
        NightSheetHeader(spec.label, { selected = null })
        LazyRow(Modifier.fillMaxWidth(), state = tabs, horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            items(visible.size) { i ->
                val name = visible[i].spec.label
                Text(name, Modifier.clip(nightShape).background(if (name == selected) SleepInk.track else SleepInk.surfaceHigh)
                    .selectable(name == selected, role = Role.Tab) { selected = name }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
        LazyColumn(state = scroll, modifier = Modifier.fillMaxWidth().weight(1f, fill = false).navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("plot") {
                CompositionLocalProvider(LocalHistoryColors provides nightHistory) {
                    key(spec.label) { MetricHistory(listOf(spec), visibleDays, day.date, card = false) }
                }
                if (spec.label == SleepFactor.DIP.label) {
                    Text("Heart rate during primary sleep compared with the 12 hours before bed. The comparison excludes workouts and the hour after.",
                        style = MaterialTheme.typography.bodyMedium, color = SleepInk.textSecondary)
                }
            }
            if (hasAnalysis) item("analysis") { SleepDistribution(visibleDays, day.date, score, onDate = {
                selected = null
                onDate(it)
            }) }
            item("recent") {
                Text("Recent nights", style = MaterialTheme.typography.titleMedium)
                visibleDays.filter { spec.pick(it) != null }.takeLast(7).asReversed().forEach { record ->
                    Row(Modifier.fillMaxWidth().clickable { selected = null; onDate(record.date) }.padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(record.date.format(DateTimeFormatter.ofPattern("EEE, MMM d")), Modifier.weight(1f), color = SleepInk.textSecondary)
                        Text(spec.format(requireNotNull(spec.pick(record))) + spec.unit, color = Color.White)
                        Icon(Icons.Outlined.ChevronRight, null, tint = SleepInk.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepDistribution(days: List<DayMetrics>, date: LocalDate, score: Boolean, onDate: (LocalDate) -> Unit) {
    val observations = remember(days, score) {
        days.mapNotNull { d -> d.sleep?.let { d.date to if (score) it.performance.toLong() else it.asleep.toMinutes() } }.toMap()
    }
    val week = remember(date) { (6L downTo 0L).map { date.minusDays(it) } }
    val maximum = week.maxOf { observations[it] ?: 0L }.coerceAtLeast(1)
    val changes = remember(observations, date) { sleepChanges(observations, date) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (score) {
            val scores = observations.filterKeys { !it.isBefore(date.minusDays(29)) }.values
            if (scores.isNotEmpty()) ScoreBands(scores)
        } else {
            Text("Weekly sleep distribution", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { night ->
                    val value = observations[night]
                    val label = night.format(DateTimeFormatter.ofPattern("EEE"))
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = value != null, onClickLabel = "View $label, ${value?.let { Duration.ofMinutes(it).formatHm() }.orEmpty()}") { onDate(night) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth().height(48.dp).background(SleepInk.surfaceHigh), contentAlignment = Alignment.BottomCenter) {
                            if (value != null) Box(Modifier.fillMaxWidth().fillMaxHeight(value.toFloat() / maximum).background(Color(0xFFAB9BFF)))
                        }
                        Text(label, style = MaterialTheme.typography.labelSmall, color = SleepInk.textSecondary)
                    }
                }
            }
        }
        Text("Trend analysis", style = MaterialTheme.typography.titleMedium)
        Text("7-night average · Through ${date.format(DateTimeFormatter.ofPattern("MMM d"))}",
            style = MaterialTheme.typography.bodySmall, color = SleepInk.textSecondary)
        Column(Modifier.fillMaxWidth().background(SleepInk.surfaceHigh, nightShape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            changes.forEach { (offset, delta) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$offset days ago", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(when {
                        delta == null -> "—"
                        delta == 0L -> "No change"
                        score -> (if (delta > 0) "+" else "−") + abs(delta) + (if (abs(delta) == 1L) " pt" else " pts")
                        else -> (if (delta > 0) "+" else "−") + Duration.ofMinutes(abs(delta)).formatHm()
                    }, color = if (delta != null && delta < 0) Color(0xFFFFB373) else SleepInk.accent,
                        style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        if (changes.any { it.delta == null }) Text("Minimum 4 nights per week",
            style = MaterialTheme.typography.bodySmall, color = SleepInk.textMuted)
    }
}

@Composable
private fun ScoreBands(scores: Collection<Long>) {
    val ranges = sleepScoreBands(scores)
    val colors = listOf(Color(0xFFFFAE86), Color(0xFFA9B8ED), Color(0xFFB5A0FF))
    val labels = listOf("Under 70%", "70–85%", "Over 85%")
    Text("Sleep scores · last 30 days", style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(8.dp)),
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        ranges.forEachIndexed { index, count ->
            if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(colors[index]))
        }
    }
    ranges.forEachIndexed { index, count ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(colors[index], RoundedCornerShape(50)))
            Text(labels[index], Modifier.weight(1f).padding(start = 9.dp), color = SleepInk.textSecondary)
            Text(if (count == 1) "1 night" else "$count nights")
        }
    }
}
