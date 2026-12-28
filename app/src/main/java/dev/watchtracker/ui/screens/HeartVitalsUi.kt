package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.BloodPressure
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val heartInk = Color(0xFFFF4D67)
private val o2Ink = Color(0xFF4F9DF7)
private val bpInk = Color(0xFFE5484D)
private val hmFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

@Composable
private fun VitalsCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(Modifier.fillMaxWidth().cardSurface(shape).padding(18.dp)) { content() }
}

@Composable
private fun Header(label: String, tint: Color, value: String?, unit: String, sub: String) {
    // The name bold in the vital's colour; no dot.
    Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = tint)
    Spacer(Modifier.height(2.dp))
    // With no reading yet, skip the big number and let the one line say what to do.
    if (value != null) Text(
        buildAnnotatedString {
            append(value)
            withStyle(SpanStyle(fontSize = 15.sp, color = Palette.textSecondary)) { append(" $unit") }
        },
        style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 32.sp),
        color = Palette.textPrimary,
    )
    Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/**
 * Heart rate through the day, Apple style: each 15 minutes as a capsule from its lowest to its
 * highest beat, the resting rate as a dotted line, and a scrub that reads any slice.
 */
@Composable
internal fun HeartRateDayCard(day: DayMetrics, zone: ZoneId = ZoneId.systemDefault()) {
    val samples = day.hrSamples.sortedBy { it.time }
    val dayStart = day.date.atStartOfDay(zone).toInstant()
    val bins = remember(samples) {
        samples.groupBy { ((it.time.epochSecond - dayStart.epochSecond) / 900).toInt().coerceIn(0, 95) }
            .mapValues { (_, v) -> v.minOf { it.bpm } to v.maxOf { it.bpm } }
    }
    val latest = samples.lastOrNull()
    var focus by remember(bins) { mutableStateOf<Int?>(null) }
    val f = focus?.let { bins[it] }
    if (bins.isEmpty()) return
    VitalsCard {
        Header(
            "Heart rate", heartInk,
            if (f != null) "${f.first}–${f.second}" else "${samples.minOf { it.bpm }}–${samples.maxOf { it.bpm }}",
            "bpm",
            if (focus != null) LocalTime.MIN.plusMinutes(focus!! * 15L).let { "${hmFmt.format(it)} to ${hmFmt.format(it.plusMinutes(15))}" }
            else latest?.let { "Latest · ${it.bpm} bpm at ${hmFmt.format(it.time.atZone(zone))}" }.orEmpty(),
        )
        Spacer(Modifier.height(14.dp))
        val measurer = rememberTextMeasurer()
        val haptics = LocalHapticFeedback.current
        val reveal = remember(day.date) { Animatable(0f) }
        LaunchedEffect(day.date) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        val axis = TextStyle(fontSize = 10.sp, color = Palette.textMuted)
        val grid = Palette.ink.copy(alpha = 0.06f)
        val lo = (bins.values.minOf { it.first } - 8).coerceAtLeast(30)
        val hi = bins.values.maxOf { it.second } + 8
        val rhr = day.restingHr
        Canvas(
            Modifier.fillMaxWidth().height(180.dp).pointerInput(bins) {
                awaitEachGesture {
                    fun pick(x: Float) { val i = ((x / (size.width - 34.dp.toPx())) * 96).toInt().coerceIn(0, 95); val near = bins.keys.minByOrNull { kotlin.math.abs(it - i) }; if (near != focus) { focus = near; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
                    pick(awaitFirstDown(requireUnconsumed = false).position.x)
                    while (true) { val c = awaitPointerEvent().changes.firstOrNull() ?: break; if (!c.pressed) break; pick(c.position.x) }
                    focus = null
                }
            },
        ) {
            val w = size.width - 34.dp.toPx()
            val h = size.height - 18.dp.toPx()
            fun y(v: Int) = h - (v - lo).toFloat() / (hi - lo) * h
            listOf(lo + (hi - lo) / 4, lo + (hi - lo) / 2, lo + (hi - lo) * 3 / 4).forEach { g ->
                drawLine(grid, Offset(0f, y(g)), Offset(w, y(g)), 1.dp.toPx())
                // The resting line carries its own number; a grid label right next to it would clash.
                if (rhr != null && abs(y(g) - y(rhr)) < 16.dp.toPx()) return@forEach
                val t = measurer.measure("$g", axis); drawText(t, topLeft = Offset(w + 6.dp.toPx(), y(g) - t.size.height / 2))
            }
            rhr?.let { r ->
                drawLine(heartInk.copy(alpha = 0.5f), Offset(0f, y(r)), Offset(w, y(r)), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 5.dp.toPx())), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val t = measurer.measure("$r", axis.copy(color = heartInk, fontWeight = FontWeight.Bold)); drawText(t, topLeft = Offset(w + 6.dp.toPx(), y(r) - t.size.height / 2))
            }
            val slot = w / 96f
            val bw = (slot * 0.62f).coerceAtLeast(2.dp.toPx())
            bins.forEach { (i, mm) ->
                if (i > 96 * reveal.value) return@forEach
                val cx = i * slot + slot / 2
                // A quarter hour with a single reading still reads as a short bar, never a dot.
                val top = y(mm.second); val bot = y(mm.first).coerceAtLeast(top + maxOf(bw, 6.dp.toPx()))
                val on = focus == null || focus == i
                drawRoundRect(
                    Brush.verticalGradient(listOf(heartInk, heartInk.copy(alpha = 0.7f)), startY = top, endY = bot),
                    Offset(cx - bw / 2, top), Size(bw, bot - top), CornerRadius(bw / 2), alpha = if (on) 1f else 0.3f,
                )
            }
            listOf(0 to "12a", 24 to "6a", 48 to "12p", 72 to "6p").forEach { (i, l) ->
                val t = measurer.measure(l, axis); drawText(t, topLeft = Offset(i * slot, h + 4.dp.toPx()))
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("Resting", day.restingHr?.let { "$it bpm" } ?: "--", Modifier.weight(1f))
            MiniStat("Average", day.avgHr?.let { "$it bpm" } ?: "--", Modifier.weight(1f))
            MiniStat("Highest", day.peakHr?.let { "$it bpm" } ?: "--", Modifier.weight(1f))
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.clip(shape).background(Palette.surfaceHigh.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
    }
}

/**
 * Blood oxygen, straight from Samsung Health. With a few nights recorded: each night a capsule
 * from its lowest reading to its average against the 95% line. Before that: last night itself as
 * a line, so the dips are visible. Nights without a reading are simply left out.
 */
@Composable
internal fun BloodOxygenCard(date: LocalDate, sleep: dev.watchtracker.domain.SleepSummary? = null) {
    val context = LocalContext.current
    val list by key(date) {
        produceState<Map<LocalDate, Pair<Double, Double>>>(emptyMap()) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val src = dev.watchtracker.data.samsung.SamsungHealthSource(context)
                    if (src.status().canRead) src.spo2Nights(date.minusDays(13), date).toSortedMap() else emptyMap()
                }.getOrDefault(emptyMap())
            }
        }
    }
    val latestNight = list.keys.lastOrNull() ?: return
    val last = list.getValue(latestNight)
    // The Samsung source already returns the series in chronological order.
    val overnight: List<Pair<Instant, Double>> = if (sleep == null || list.size >= 3) emptyList() else key(date, sleep.start, sleep.end) {
        val samples by produceState<List<Pair<Instant, Double>>>(emptyList()) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val src = dev.watchtracker.data.samsung.SamsungHealthSource(context)
                    if (src.status().canRead) src.nightVitals(sleep.start, sleep.end).spo2 else emptyList()
                }.getOrDefault(emptyList())
            }
        }
        samples
    }
    val low = remember(overnight) { overnight.minByOrNull { it.second } }
    val measurer = rememberTextMeasurer()
    val axis = TextStyle(fontSize = 10.sp, color = Palette.textMuted)
    val grid = Palette.ink.copy(alpha = 0.06f)
    val warn = Color(0xFFF2A33A)
    VitalsCard {
        Header(
            "Blood oxygen", o2Ink, last.first.roundToInt().toString(), "% avg",
            "Low ${last.second.roundToInt()}% · ${latestNight.format(DateTimeFormatter.ofPattern("MMM d"))}" +
                if (last.second < 90) " · Below 90%" else "",
        )
        Spacer(Modifier.height(14.dp))
        val lo = minOf(85.0, (low?.second ?: 90.0) - 2, last.second - 2); val hi = 100.0
        val guides = listOf(90.0, 95.0, 100.0).filter { it >= lo }
        if (list.size >= 3) {
            Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                val w = size.width - 30.dp.toPx(); val h = size.height - 18.dp.toPx()
                fun y(v: Double) = (h - (v.coerceIn(lo, hi) - lo) / (hi - lo) * h).toFloat()
                guides.forEach { g ->
                    drawLine(if (g == 95.0) o2Ink.copy(alpha = 0.4f) else grid, Offset(0f, y(g)), Offset(w, y(g)), 1.dp.toPx(), pathEffect = if (g == 95.0) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())) else null)
                    val t = measurer.measure("${g.toInt()}", axis); drawText(t, topLeft = Offset(w + 6.dp.toPx(), y(g) - t.size.height / 2))
                }
                val shown = list.entries.toList()
                val slot = w / shown.size
                val bw = (slot * 0.5f).coerceAtMost(14.dp.toPx())
                shown.forEachIndexed { i, (d, n) ->
                    val cx = i * slot + slot / 2
                    val top = y(n.first); val bot = y(n.second).coerceAtLeast(top + bw)
                    drawRoundRect(if (n.second < 90) warn else o2Ink, Offset(cx - bw / 2, top), Size(bw, bot - top), CornerRadius(bw / 2))
                    if (shown.size <= 7 || i % 2 == 0 || i == shown.lastIndex) {
                        val t = measurer.measure(d.dayOfMonth.toString(), axis)
                        drawText(t, topLeft = Offset(cx - t.size.width / 2, h + 4.dp.toPx()))
                    }
                }
            }
            ChartNote("Nightly low to average",
                "Each bar connects the lowest reading that night to its average. Orange marks nights with a reading below 90%.")
        } else if (overnight.size >= 3 && sleep != null && low != null) {
            val reveal = remember(sleep.start, sleep.end) { Animatable(0f) }
            LaunchedEffect(reveal) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
            val surface = Palette.surface
            val zone = ZoneId.systemDefault()
            Spacer(Modifier.fillMaxWidth().height(130.dp).drawWithCache {
                val w = (size.width - 30.dp.toPx()).coerceAtLeast(0f)
                val h = size.height - 18.dp.toPx()
                fun y(v: Double) = (h - (v.coerceIn(lo, hi) - lo) / (hi - lo) * h).toFloat()
                val t0 = sleep.start.epochSecond
                val span = (sleep.end.epochSecond - t0).coerceAtLeast(1)
                fun x(t: Instant) = ((t.epochSecond - t0).toFloat() / span * w).coerceIn(0f, w)
                val line = androidx.compose.ui.graphics.Path()
                overnight.forEachIndexed { i, (time, oxygen) ->
                    if (i == 0) line.moveTo(x(time), y(oxygen)) else line.lineTo(x(time), y(oxygen))
                }
                val area = androidx.compose.ui.graphics.Path().apply {
                    addPath(line)
                    lineTo(x(overnight.last().first), h)
                    lineTo(x(overnight.first().first), h)
                    close()
                }
                val fill = Brush.verticalGradient(listOf(o2Ink.copy(alpha = 0.22f), o2Ink.copy(alpha = 0f)), endY = h)
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round,
                    pathEffect = PathEffect.cornerPathEffect(4.dp.toPx()))
                val lowPoint = Offset(x(low.first), y(low.second))
                val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
                val labels = guides.map { g -> g to measurer.measure(g.toInt().toString(), axis) }
                val startLabel = measurer.measure(hmFmt.format(sleep.start.atZone(zone)), axis)
                val endLabel = measurer.measure(hmFmt.format(sleep.end.atZone(zone)), axis)
                onDrawBehind {
                    labels.forEach { (g, label) ->
                        val row = y(g)
                        drawLine(if (g == 95.0) o2Ink.copy(alpha = 0.4f) else grid, Offset(0f, row),
                            Offset(w, row), 1.dp.toPx(), pathEffect = if (g == 95.0) dash else null)
                        drawText(label, topLeft = Offset(w + 6.dp.toPx(), row - label.size.height / 2))
                    }
                    clipRect(right = w * reveal.value) {
                        drawPath(area, fill)
                        drawPath(line, o2Ink, style = stroke)
                    }
                    drawCircle(surface, 5.dp.toPx(), lowPoint)
                    drawCircle(if (low.second < 90) warn else o2Ink, 3.5.dp.toPx(), lowPoint)
                    drawText(startLabel, topLeft = Offset(0f, h + 4.dp.toPx()))
                    drawText(endLabel, topLeft = Offset(w - endLabel.size.width, h + 4.dp.toPx()))
                }
            })
            ChartNote("Overnight low · ${low.second.roundToInt()}%",
                "The dot marks the lowest blood oxygen reading during this sleep session.")
        }
    }
}

/** AHA categories, with the colour used for each. */
private fun bpCategory(sys: Double, dia: Double): Pair<String, Color> = when {
    sys >= 180 || dia >= 120 -> "Hypertensive crisis" to Color(0xFFB4232F)
    sys >= 140 || dia >= 90 -> "High, stage 2" to Color(0xFFE5484D)
    sys >= 130 || dia >= 80 -> "High, stage 1" to Color(0xFFF2803A)
    sys >= 120 -> "Elevated" to Color(0xFFE0A33A)
    else -> "Normal" to Color(0xFF2BC48A)
}

/**
 * Blood pressure: the latest reading with its AHA category on a segmented scale, then recent
 * readings. Shown only from real readings (Samsung's calibrated BP or a connected cuff).
 */
@Composable
internal fun BloodPressureCard(readings: List<BloodPressure>, zone: ZoneId = ZoneId.systemDefault()) {
    val sorted = readings.sortedByDescending { it.time }
    val last = sorted.firstOrNull() ?: return
    VitalsCard {
        Header(
            "Blood pressure", bpInk, "${last.systolic.roundToInt()}/${last.diastolic.roundToInt()}", "mmHg",
            "${bpCategory(last.systolic, last.diastolic).first} · ${DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US).format(last.time.atZone(zone))}",
        )
        Spacer(Modifier.height(14.dp))
        // The five AHA bands as a segmented bar, with the reading marked.
        val bands = listOf("Normal" to Color(0xFF2BC48A), "Elevated" to Color(0xFFE0A33A), "Stage 1" to Color(0xFFF2803A), "Stage 2" to Color(0xFFE5484D), "Crisis" to Color(0xFFB4232F))
        val idx = when (bpCategory(last.systolic, last.diastolic).first) { "Normal" -> 0; "Elevated" -> 1; "High, stage 1" -> 2; "High, stage 2" -> 3; else -> 4 }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            bands.forEachIndexed { i, (name, c) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(if (i == idx) 10.dp else 6.dp).clip(RoundedCornerShape(50)).background(if (i == idx) c else c.copy(alpha = 0.3f)))
                    Spacer(Modifier.height(4.dp))
                    Text(name, style = MaterialTheme.typography.labelSmall, color = if (i == idx) Palette.textPrimary else Palette.textMuted, maxLines = 1)
                }
            }
        }
        if (sorted.size > 1) {
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sorted.take(5).forEach { r ->
                    val (cat, c) = bpCategory(r.systolic, r.diastolic)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                        Spacer(Modifier.width(8.dp))
                        Text("${r.systolic.roundToInt()}/${r.diastolic.roundToInt()}", Modifier.width(70.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(cat, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        Text(DateTimeFormatter.ofPattern("MMM d", Locale.US).format(r.time.atZone(zone)), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                    }
                }
            }
        }
    }
}
