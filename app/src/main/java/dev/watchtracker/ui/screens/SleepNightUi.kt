package dev.watchtracker.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.rememberReduceMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.samsung.NightVitals
import dev.watchtracker.data.samsung.SamsungHealthSource
import dev.watchtracker.data.watch.WatchNight
import dev.watchtracker.data.watch.WatchVitalsStore
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun latency(sleep: SleepSummary): Duration? {
    val first = sleep.stages.sortedBy { it.start }.firstOrNull { it.stage != SleepStage.AWAKE } ?: return null
    return Duration.between(sleep.start, first.start).takeIf { !it.isNegative }
}

@Composable
internal fun SleepSummaryCard(sleep: SleepSummary, zone: ZoneId, day: DayMetrics) {
    val night = day.sleep ?: return
    val wakeUps = sleep.stages.zipWithNext().count { (a, b) ->
        b.stage == SleepStage.AWAKE && a.stage != SleepStage.AWAKE && b.duration >= Duration.ofMinutes(2)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 338.dp * LocalDensity.current.fontScale
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (LocalDensity.current.fontScale > 1.25f) {
                        Text("${night.performance}%", style = MaterialTheme.typography.titleLarge, color = SleepInk.accent)
                    } else MetricDial(day, Detail.SLEEP, if (compact) 84.dp else 98.dp, night = true)
                    Text("Night score", style = MaterialTheme.typography.labelMedium, color = SleepInk.textSecondary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val duration = @Composable { label: String, value: Duration, modifier: Modifier ->
                        Column(modifier) {
                            Text(label, style = MaterialTheme.typography.bodySmall, color = SleepInk.textSecondary)
                            Text(value.formatHm(), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    if (compact) {
                        duration("Time in bed", sleep.inBed, Modifier)
                        duration("Time asleep", sleep.asleep, Modifier)
                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        duration("Time in bed", sleep.inBed, Modifier.weight(1f))
                        duration("Time asleep", sleep.asleep, Modifier.weight(1f))
                    }
                    Text("${sleep.start.formatTime(zone)} – ${sleep.end.formatTime(zone)}",
                        color = SleepInk.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val extra = listOfNotNull(
            if (sleep.hasCompleteStages)
                "$wakeUps ${if (wakeUps == 1) "wake-up" else "wake-ups"} of 2 min or more" else null,
            day.samsungSleepScore?.let { "Samsung score $it" },
        )
        if (extra.isNotEmpty()) Text(extra.joinToString(" · "), color = SleepInk.textSecondary, style = MaterialTheme.typography.bodySmall)
        Text(sleepScoreNote(night, sleep), style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun sleepReadings(values: List<TimedValue>, sleep: SleepSummary): List<Pair<Instant, Double>> =
    values.asSequence().filter { it.time >= sleep.start && it.time < sleep.end && it.value.isFinite() }
        .sortedBy { it.time }.map { it.time to it.value }.toList()

private data class NightMetric(
    val id: String, val title: String, val unit: String, val tint: Color, val icon: ImageVector,
    val samples: List<Pair<Instant, Double>>, val history: List<Double> = emptyList(),
    val fallback: Double? = null, val note: String? = null, val sampleUnit: String = unit,
)

private fun averagePulse(samples: List<HrSample>, sleep: SleepSummary): Double? =
    samples.filter { it.time >= sleep.start && it.time < sleep.end }.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()

@Composable
internal fun SleepVitalsCard(
    day: DayMetrics, history: List<DayMetrics>, sleep: SleepSummary, zone: ZoneId, raw: RawHealthData?,
    days: List<DayMetrics>, initialSection: String,
) {
    val context = LocalContext.current
    val preview = LocalSleepLog.current != null
    key(sleep.start, sleep.end) {
        val entries = if (preview) emptyList() else remember(context) {
            WatchVitalsStore.get(context)
        }.entries.collectAsState().value
        val samsung by produceState<NightVitals?>(null, preview) {
            if (!preview) value = withContext(Dispatchers.IO) {
                runCatching {
                    val source = SamsungHealthSource(context)
                    if (source.status().canRead) source.nightVitals(sleep.start, sleep.end) else null
                }.getOrNull()
            }
        }
        val metrics by produceState<List<NightMetric>>(emptyList(), day, raw, days, entries, samsung) {
            val device = samsung
            value = withContext(Dispatchers.Default) {
                val watch = WatchNight.extras(entries, sleep.start, sleep.end)
                val pulse = (raw?.heartRate ?: days.flatMap { it.hrSamples }).asSequence()
                    .filter { it.time >= sleep.start && it.time < sleep.end }.sortedBy { it.time }
                    .map { it.time to it.bpm.toDouble() }.toList()
                val hrv = watch?.rmssdSeries.orEmpty().ifEmpty { sleepReadings(raw?.hrv.orEmpty(), sleep) }
                val oxygen = device?.spo2.orEmpty().ifEmpty { sleepReadings(raw?.spo2.orEmpty(), sleep) }
                val resp = sleepReadings(raw?.respiratoryRate.orEmpty(), sleep)
                val skin = device?.skinC.orEmpty().ifEmpty { watch?.skinSeries.orEmpty() }
                buildList {
                    if (pulse.isNotEmpty()) add(NightMetric("HR", "Heart rate", "bpm", Color(0xFFFF86AA),
                        Icons.Outlined.FavoriteBorder, pulse, history.mapNotNull { d ->
                            d.sleep?.let { prior ->
                                averagePulse(days.firstOrNull { it.date == d.date.minusDays(1) }?.hrSamples.orEmpty() + d.hrSamples, prior)
                            }
                        }, note = watch?.lowestHr5?.let { "Lowest 5 minutes ${it.roundToInt()} bpm" }
                            ?: "Lowest ${pulse.minOf { it.second }.roundToInt()} bpm"))
                    if (hrv.isNotEmpty() || day.hrv != null) add(NightMetric("HRV", "Heart rate variability", "ms",
                        Color(0xFF80DFD2), Icons.Outlined.MonitorHeart, hrv, history.mapNotNull { it.hrv }, day.hrv,
                        listOfNotNull(watch?.sdnn?.let { "SDNN ${it.roundToInt()} ms" },
                            watch?.pnn50?.let { "pNN50 ${it.roundToInt()}%" }).joinToString(" · ").ifEmpty { null }))
                    if (resp.isNotEmpty() || day.respiratoryRate != null) add(NightMetric("RR", "Respiratory rate",
                        "breaths/min", Color(0xFFC2A5FF), Icons.Outlined.Air, resp,
                        history.mapNotNull { it.respiratoryRate }, day.respiratoryRate))
                    if (oxygen.isNotEmpty() || day.spo2 != null) add(NightMetric("SPO2", "Blood oxygen", "%",
                        Color(0xFF61CCFF), Icons.Outlined.Bloodtype, oxygen, fallback = day.spo2,
                        note = oxygen.minOfOrNull { it.second }?.let { "Lowest ${it.roundToInt()}%" }))
                    if (skin.isNotEmpty()) add(NightMetric("Skin", "Skin temperature", "°C", Color(0xFFFFB563),
                        Icons.Outlined.Thermostat, skin, note = day.skinTempDeltaC?.let { "%+.1f °C vs baseline".format(Locale.US, it) }))
                    watch?.restlessMinutes?.let { minutes ->
                        add(NightMetric("Motion", "Restlessness", "min moving", Color(0xFFA4B0FF), Icons.Outlined.Waves,
                            watch.movementSeries, history.mapNotNull { d ->
                                d.sleep?.let { WatchNight.extras(entries, it.start, it.end)?.restlessMinutes?.toDouble() }
                            }, fallback = minutes.toDouble(), note = watch.stillShare?.let {
                                "Still for ${(it * 100).roundToInt()}% of the night" }, sampleUnit = "mg"))
                    }
                }
            }
        }
        var selected by rememberSaveable { mutableStateOf(initialSection.removeSuffix("_PRESS")) }
        val metric = metrics.firstOrNull { it.id == selected } ?: metrics.firstOrNull()
        if (metric != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(SleepInk.surfaceHigh).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            key(metric.id) { VitalChart(metric, zone, inspectPoint = initialSection == "${metric.id}_PRESS") }
            Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                metrics.forEach { option ->
                    val active = option.id == metric.id
                    val shape = RoundedCornerShape(12.dp)
                    val ink = if (active) option.tint else SleepInk.textSecondary
                    Column(Modifier.widthIn(min = 60.dp).heightIn(min = 54.dp).clip(shape)
                        .background(if (active) ink.copy(.12f) else SleepInk.surface)
                        .border(1.dp, if (active) ink else Color.Transparent, shape)
                        .selectable(active, role = Role.Tab) { selected = option.id }.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(option.icon, option.title, Modifier.size(18.dp), tint = ink)
                        Text(if (option.id == "SPO2") "SpO₂" else option.id,
                            style = MaterialTheme.typography.labelMedium, color = ink)
                    }
                }
            }
        }
    }
}

internal fun nearestNightSample(samples: List<Pair<Instant, Double>>, fraction: Float): Int {
    if (samples.size < 2) return samples.lastIndex
    val start = samples.first().first.toEpochMilli()
    val span = samples.last().first.toEpochMilli() - start
    val time = start + (span * fraction.coerceIn(0f, 1f)).toLong()
    val i = samples.binarySearchBy(time) { it.first.toEpochMilli() }
    if (i >= 0) return i
    val next = -i - 1
    if (next == 0) return 0
    if (next == samples.size) return samples.lastIndex
    return if (time - samples[next - 1].first.toEpochMilli() <= samples[next].first.toEpochMilli() - time) next - 1 else next
}

@Composable
private fun VitalChart(metric: NightMetric, zone: ZoneId, inspectPoint: Boolean) {
    val samples = metric.samples
    var picked by remember(samples, inspectPoint) {
        mutableStateOf(if (inspectPoint && samples.size > 1) nearestNightSample(samples, .7f) else null)
    }
    val average = remember(samples, metric.fallback) {
        if (samples.isEmpty() || metric.id == "Motion") metric.fallback else samples.map { it.second }.average()
    } ?: return
    val hit = picked?.let { samples.getOrNull(it) } ?: samples.singleOrNull()?.takeUnless { metric.id == "Motion" }
    val shown = hit?.second ?: average
    Text(metric.title, color = Color.White, style = MaterialTheme.typography.titleMedium)
    val reading = "%.1f %s".format(Locale.US, shown, if (hit == null) metric.unit else metric.sampleUnit)
    Text(reading, color = Color.White, style = MaterialTheme.typography.headlineSmall)
    val single = samples.size == 1 && hit != null
    val label = when {
        single -> "One reading at ${hit.first.formatTime(zone)}"
        hit != null -> hit.first.formatTime(zone)
        metric.id == "Motion" -> "Overnight total"
        samples.isNotEmpty() -> "Overnight average"
        else -> "Daily value · No overnight samples"
    }
    if (single) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SleepInk.surface).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(metric.icon, null, Modifier.size(18.dp), tint = metric.tint)
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.titleSmall, color = SleepInk.textPrimary)
            }
            Text("Two readings needed for a trend.",
                style = MaterialTheme.typography.bodySmall, color = SleepInk.textSecondary)
        }
    } else {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SleepInk.textSecondary)
    }
    if (samples.size > 1) {
        val reduced = rememberReduceMotion()
        val reveal = remember(reduced) { Animatable(if (reduced) 1f else 0f) }
        LaunchedEffect(reveal) { if (!reduced) reveal.animateTo(1f, tween(420)) }
        val inset = 8.dp
        val low = remember(samples) { samples.minOf { it.second } }
        val high = remember(samples) { samples.maxOf { it.second } }
        val range = high - low
        val axisStyle = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, color = SleepInk.textSecondary)
        val measurer = rememberTextMeasurer()
        val axes = remember(low, high, axisStyle, measurer) {
            val labels = listOf(high, low + range / 2, low).map { "%.1f".format(Locale.US, it) }
            val ticks = when (labels.distinct().size) {
                1 -> listOf(1)
                2 -> listOf(0, 2)
                else -> listOf(0, 1, 2)
            }
            ticks.map { i -> i to measurer.measure(labels[i], axisStyle) }
        }
        val axisWidth = with(androidx.compose.ui.platform.LocalDensity.current) {
            axes.maxOf { it.second.size.width }.toDp() + 12.dp
        }
        Spacer(Modifier.fillMaxWidth().height(150.dp).sleepInspector(
            samples, "${metric.title} during sleep", "$reading · $label", picked, inset, axisWidth,
            locate = { nearestNightSample(samples, it) }, select = { picked = it },
        ).drawWithCache {
            val start = samples.first().first.toEpochMilli()
            val span = (samples.last().first.toEpochMilli() - start).coerceAtLeast(1L)
            val pad = maxOf(inset.toPx(), axes.maxOf { it.second.size.height } / 2f)
            val left = inset.toPx()
            val right = (size.width - axisWidth.toPx()).coerceAtLeast(left + 1f)
            val coords = samples.map { (time, value) ->
                val x = (time.toEpochMilli() - start).toFloat() / span
                val y = if (range == 0.0) .5f else ((value - low) / range).toFloat()
                Offset(left + x * (right - left), size.height - pad - y * (size.height - 2 * pad))
            }
            val line = Path().apply {
                coords.forEachIndexed { index, point ->
                    if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                }
            }
            onDrawBehind {
                axes.forEach { (i, text) ->
                    val y = pad + i * (size.height - 2 * pad) / 2f
                    drawLine(SleepInk.track.copy(.45f), Offset(left, y), Offset(right, y), 1.dp.toPx())
                    drawText(text, topLeft = Offset(size.width - text.size.width, y - text.size.height / 2f))
                }
                clipRect(right = size.width * reveal.value) {
                    drawPath(line, metric.tint, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
                    if (coords.size < 100) coords.forEach { drawCircle(metric.tint, 2.dp.toPx(), it) }
                }
                picked?.let { index ->
                    val point = coords[index]
                    drawLine(Color.White.copy(.5f), Offset(point.x, 0f), Offset(point.x, size.height), 1.dp.toPx())
                    drawCircle(metric.tint.copy(alpha = .25f), 8.dp.toPx(), point)
                    drawCircle(Color.White, 5.dp.toPx(), point)
                    drawCircle(metric.tint, 3.dp.toPx(), point)
                }
            }
        })
        Row(Modifier.fillMaxWidth()) {
            Text(samples.first().first.formatTime(zone), style = MaterialTheme.typography.labelSmall, color = SleepInk.textSecondary)
            Spacer(Modifier.weight(1f))
            Text(samples.last().first.formatTime(zone), Modifier.padding(end = axisWidth), style = MaterialTheme.typography.labelSmall, color = SleepInk.textSecondary)
        }
    }
    if (!single || metric.id !in setOf("SPO2", "HR")) {
        metric.note?.let { Text(it, color = SleepInk.textSecondary, style = MaterialTheme.typography.bodySmall) }
    }
    if (!single && metric.history.size >= 5) RangeDot(average, metric.history, metric.tint,
        if (picked == null) "" else if (metric.id == "Motion") "Total · " else "Avg · ")
}

/** Your usual range as a band (mean ± 1 SD of past nights) and tonight as a dot on it. */
@Composable
internal fun RangeDot(v: Double?, history: List<Double>, tint: Color, prefix: String, startPadding: Dp = 40.dp) {
    v ?: return
    val m = history.average()
    val sd = kotlin.math.sqrt(history.sumOf { (it - m) * (it - m) } / (history.size - 1)).coerceAtLeast(maxOf(0.001, abs(m) * 0.02))
    val lo = minOf(m - sd * 2.5, v); val hi = maxOf(m + sd * 2.5, v)
    val inRange = abs(v - m) <= sd
    val track = SleepInk.track
    Row(Modifier.padding(start = startPadding), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(10.dp)) {
            fun x(d: Double) = ((d - lo) / (hi - lo) * size.width).toFloat()
            val h = 4.dp.toPx(); val y = (size.height - h) / 2
            drawRoundRect(track, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(tint.copy(alpha = 0.35f), Offset(x(m - sd), y), Size(x(m + sd) - x(m - sd), h), CornerRadius(h / 2))
            drawCircle(Color.White, 5.dp.toPx(), Offset(x(v), size.height / 2))
            drawCircle(if (inRange) tint else Color(0xFFF2A33A), 3.8.dp.toPx(), Offset(x(v), size.height / 2))
        }
        Spacer(Modifier.width(8.dp))
        Text(prefix + when { inRange -> "Typical"; v < m -> "Below usual"; else -> "Above usual" }, style = MaterialTheme.typography.labelSmall, color = if (inRange) SleepInk.textMuted else Color(0xFFF2A33A))
    }
}
