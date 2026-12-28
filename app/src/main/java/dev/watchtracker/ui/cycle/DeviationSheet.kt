package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.cycle.CycleBand
import dev.watchtracker.domain.cycle.CycleTrends
import dev.watchtracker.domain.cycle.DeviationMetric
import dev.watchtracker.domain.cycle.DeviationPoint
import dev.watchtracker.domain.cycle.DeviationSeries
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val sheetDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val axisDate = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val longSince = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)

private enum class Span(val label: String, val days: Long) { D30("30D", 30), M3("3M", 90), M6("6M", 180) }

/**
 * One cycle trend in full: the value and phase for the scrubbed day, the metric tabs, the chart
 * with each phase shaded behind it, and how the current cycle's phases compare.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviationSheet(
    series: List<DeviationSeries>, initial: DeviationMetric, cycleStart: LocalDate?, onDismiss: () -> Unit,
    startAtExplanation: Boolean = false,
) {
    val usable = series.filter { it.points.size >= 3 }
    var metric by remember { mutableStateOf(initial) }
    val s = usable.firstOrNull { it.metric == metric } ?: usable.firstOrNull() ?: return
    var span by remember { mutableStateOf(Span.D30) }
    var page by remember(span) { mutableIntStateOf(0) }
    var focus by remember(s, span, page) { mutableStateOf<DeviationPoint?>(null) }

    val lastDate = s.points.last().date.minusDays(span.days * page)
    val window = s.points.filter { !it.date.isAfter(lastDate) && it.date.isAfter(lastDate.minusDays(span.days)) }
    val shown = focus ?: window.lastOrNull()
    val scroll = rememberScrollState(if (startAtExplanation) Int.MAX_VALUE else 0)

    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
            Text(s.metric.label, Modifier.align(Alignment.Center).padding(horizontal = 44.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
            GlassIconButton(onDismiss) { Icon(Icons.Filled.Close, "Close", tint = Palette.textPrimary) }
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp)) {
            // Value and phase for the focused day.
            if (shown != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            buildAnnotatedString {
                                append(fmtDev(shown.smooth, s.metric))
                                withStyle(SpanStyle(fontSize = 22.sp)) { append(" " + s.metric.unit) }
                            },
                            style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 40.sp),
                            color = Palette.textPrimary,
                        )
                        Text(shown.date.format(sheetDate), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        shown.band?.let { Text(it.label, style = MaterialTheme.typography.titleMedium, color = PhaseInk.of(it)) }
                        Text(s.status(shown), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(usable, key = { it.metric.name }) { m ->
                    val on = m.metric == s.metric
                    FilterChip(on, { metric = m.metric }, { Text(m.metric.label) })
                }
            }
            Spacer(Modifier.height(10.dp))
            PhaseChart(s, window, span.days, onFocus = { focus = it }, modifier = Modifier.fillMaxWidth().height(290.dp).padding(horizontal = 12.dp))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(16.dp, 8.dp)) {
                    drawLine(Palette.textSecondary, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.4.dp.toPx())
                    drawCircle(Palette.background, 3.dp.toPx(), center)
                    drawCircle(Palette.textSecondary, 3.dp.toPx(), center, style = Stroke(1.4.dp.toPx()))
                }
                Spacer(Modifier.width(6.dp))
                Text("Smoothed average", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                Spacer(Modifier.width(16.dp))
                Canvas(Modifier.size(10.dp, 10.dp)) {
                    for (k in 0..2) drawLine(Palette.textMuted, Offset(k * 4.dp.toPx() + 1, size.height), Offset(k * 4.dp.toPx() + 1, size.height * (0.6f - k * 0.2f)), 1.6.dp.toPx())
                }
                Spacer(Modifier.width(6.dp))
                Text("Actual data", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            Spacer(Modifier.height(12.dp))
            RangeBar(span, onSpan = { span = it }, canBack = !s.points.first().date.isAfter(lastDate.minusDays(span.days)), canForward = page > 0, onBack = { page++ }, onForward = { page-- })
            Spacer(Modifier.height(20.dp))
            CycleAnalysis(s, cycleStart)
            DeviationResources(s)
            if (s.metric == DeviationMetric.TEMPERATURE) TemperatureGuide(startAtExplanation)
        }
    }
}

@Composable
private fun RangeBar(span: Span, onSpan: (Span) -> Unit, canBack: Boolean, canForward: Boolean, onBack: () -> Unit, onForward: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, canBack, onBack)
        Spacer(Modifier.width(8.dp))
        dev.watchtracker.ui.components.RubberSegment(Span.entries.map { it.label }, span.ordinal, { onSpan(Span.entries[it]) },
            Modifier.weight(1f), height = 42.dp)
        Spacer(Modifier.width(8.dp))
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, canForward, onForward)
    }
}

@Composable
private fun Arrow(icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) =
    GlassIconButton(onClick, enabled = enabled, size = 40.dp) { Icon(icon, null, Modifier.size(20.dp)) }

/**
 * The deviation chart: each day's phase as a faint column, actual readings as thin bars from the
 * baseline, the smoothed line coloured by phase with hollow day dots, a dotted baseline, the
 * phase strip along the bottom, and a scrub line that reports the touched day.
 */
@Composable
private fun PhaseChart(series: DeviationSeries, pts: List<DeviationPoint>, spanDays: Long, onFocus: (DeviationPoint?) -> Unit, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(pts.firstOrNull()?.date, series.metric, reduced) {
        reveal.snapTo(if (reduced) 1f else 0f)
        if (!reduced) reveal.animateTo(1f, tween(440, easing = FastOutSlowInEasing))
    }
    var scrub by remember(pts) { mutableStateOf<Int?>(null) }
    val axisStyle = TextStyle(fontSize = 10.sp, color = Palette.textMuted)
    val first = pts.firstOrNull()?.date ?: return
    val last = pts.last().date
    val dayCount = maxOf(1L, java.time.temporal.ChronoUnit.DAYS.between(first, last))

    Canvas(
        modifier
            .pointerInput(pts) {
                fun pick(x: Float) {
                    val right = size.width - 40.dp.toPx()
                    val frac = (x / right).coerceIn(0f, 1f)
                    val target = first.plusDays((frac * dayCount).roundToInt().toLong())
                    val i = pts.indices.minBy { abs(java.time.temporal.ChronoUnit.DAYS.between(pts[it].date, target)) }
                    if (i != scrub) { scrub = i; onFocus(pts[i]); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
                // Let the parent scroll vertically to the table and reading guide.
                detectHorizontalDragGestures(onDragStart = { pick(it.x) }) { change, _ -> pick(change.position.x) }
            }
            .pointerInput(pts) { detectTapGestures { o -> val right = size.width - 40.dp.toPx(); val frac = (o.x / right).coerceIn(0f, 1f); val target = first.plusDays((frac * dayCount).roundToInt().toLong()); val i = pts.indices.minBy { abs(java.time.temporal.ChronoUnit.DAYS.between(pts[it].date, target)) }; scrub = i; onFocus(pts[i]) } },
    ) {
        val gutter = 40.dp.toPx()
        val bottom = 30.dp.toPx()
        val w = size.width - gutter
        val h = size.height - bottom
        val maxAbs = maxOf(pts.maxOf { maxOf(abs(it.actual), abs(it.smooth)) }, series.metric.within)
        val step = niceStep(maxAbs)
        val top = ceil(maxAbs / step) * step
        fun x(d: LocalDate) = (java.time.temporal.ChronoUnit.DAYS.between(first, d).toFloat() / dayCount) * w
        fun y(v: Double) = (h / 2 - (v / top) * (h / 2 - 6.dp.toPx())).toFloat()
        val slot = w / dayCount

        // Phase columns.
        pts.forEach { p -> p.band?.let { b -> drawRect(PhaseInk.of(b).copy(alpha = if (Palette.isDark) 0.10f else 0.08f), Offset(x(p.date) - slot / 2, 0f), Size(slot + 0.5f, h)) } }
        // Axis.
        var v = -top
        while (v <= top + 1e-9) {
            val yy = y(v)
            val label = when { abs(v) < 1e-9 -> "±0"; v > 0 -> "+" + trim(v); else -> trim(v) }
            val t = measurer.measure(label, axisStyle)
            drawText(t, topLeft = Offset(w + 8.dp.toPx(), yy - t.size.height / 2))
            v += step
        }
        // Actual readings.
        val barW = (slot * 0.28f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())
        pts.forEach { p ->
            val y0 = y(0.0)
            val y1 = y(p.actual)
            drawRoundRect(Palette.textMuted.copy(alpha = 0.22f), Offset(x(p.date) - barW / 2, minOf(y0, y1)), Size(barW, abs(y1 - y0).coerceAtLeast(1f)), CornerRadius(barW / 2))
        }
        // Baseline.
        drawLine(Palette.textSecondary.copy(alpha = 0.7f), Offset(0f, y(0.0)), Offset(w, y(0.0)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
        // Smoothed line, coloured by the phase of each stretch.
        clipRect(right = w * reveal.value + 8.dp.toPx()) {
            for (i in 1 until pts.size) {
                val a = Offset(x(pts[i - 1].date), y(pts[i - 1].smooth))
                val b = Offset(x(pts[i].date), y(pts[i].smooth))
                val seg = smoothPath(listOf(a, b))
                drawPath(seg, PhaseInk.of(pts[i].band ?: pts[i - 1].band), style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
            }
            if (pts.size <= 60) pts.forEach { p ->
                val c = Offset(x(p.date), y(p.smooth))
                drawCircle(Palette.background, 3.4.dp.toPx(), c)
                drawCircle(PhaseInk.of(p.band), 3.4.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
            }
        }
        // Phase strip.
        pts.forEach { p -> drawRoundRect(PhaseInk.of(p.band).copy(alpha = 0.55f), Offset(x(p.date) - slot / 2 + 1, h + 4.dp.toPx()), Size((slot - 2).coerceAtLeast(1f), 3.dp.toPx()), CornerRadius(1.5.dp.toPx())) }
        // Dates.
        val labels = 5
        for (k in 0 until labels) {
            val d = first.plusDays(dayCount * k / (labels - 1))
            val t = measurer.measure(d.format(axisDate), axisStyle)
            val cx = x(d).coerceIn(t.size.width / 2f, w - t.size.width / 2f)
            drawText(t, topLeft = Offset(cx - t.size.width / 2, h + 12.dp.toPx()))
        }
        // Today, or the scrubbed day.
        val fi = scrub ?: pts.lastIndex
        val fp = pts[fi]
        val fc = Offset(x(fp.date), y(fp.smooth))
        val ink = PhaseInk.of(fp.band)
        if (scrub != null) {
            drawLine(Palette.textSecondary, Offset(fc.x, 0f), Offset(fc.x, h), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            drawRoundRect(ink, Offset(fc.x - 3.dp.toPx(), h + 3.dp.toPx()), Size(6.dp.toPx(), 5.dp.toPx()), CornerRadius(2.dp.toPx()))
        }
        drawCircle(ink.copy(alpha = 0.22f), 10.dp.toPx(), fc)
        drawCircle(Color.White, 5.dp.toPx(), fc)
        drawCircle(ink, 3.6.dp.toPx(), fc)
    }
}

private fun niceStep(maxAbs: Double): Double {
    val raw = maxAbs / 2
    val mag = Math.pow(10.0, Math.floor(Math.log10(raw)))
    val n = raw / mag
    return mag * when { n <= 1 -> 1.0; n <= 2 -> 2.0; n <= 2.5 -> 2.5; n <= 5 -> 5.0; else -> 10.0 }
}

private fun trim(v: Double): String = if (abs(v - v.roundToInt()) < 1e-6) v.roundToInt().toString() else String.format(Locale.US, "%.1f", v)

@Composable
private fun CycleAnalysis(s: DeviationSeries, cycleStart: LocalDate?) {
    val since = cycleStart ?: s.points.last().date.minusDays(28)
    val rows = CycleTrends.analysis(s, since)
    Column(Modifier.fillMaxWidth().background(Palette.surfaceHigh.copy(alpha = 0.5f)).padding(horizontal = 16.dp, vertical = 16.dp)) {
        Text("Cycle Analysis", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text("Last data point on ${s.points.last().date.format(sheetDate)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Current cycle", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text("Since ${since.format(longSince)}", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
        }
        Spacer(Modifier.height(10.dp))
        val shape = RoundedCornerShape(18.dp)
        Column(Modifier.fillMaxWidth().cardSurface(shape).padding(14.dp)) {
            Row {
                Text("Phase", Modifier.weight(1.3f), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                Text("Average", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, textAlign = TextAlign.End)
                Text("Max deviation", Modifier.weight(1.2f), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, textAlign = TextAlign.End)
            }
            if (rows.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Not enough readings this cycle yet.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            rows.forEach { r ->
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1.3f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(PhaseInk.of(r.band)))
                        Spacer(Modifier.width(8.dp))
                        Text(r.band.label, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                    }
                    Text(fmtDev(r.average, s.metric) + " " + s.metric.unit, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, textAlign = TextAlign.End)
                    Text(fmtDev(r.maxDeviation, s.metric) + " " + s.metric.unit, Modifier.weight(1.2f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, textAlign = TextAlign.End)
                }
            }
        }
        explain(s, rows)?.let { (title, body) ->
            Spacer(Modifier.height(14.dp))
            Box {
                val bubble = RoundedCornerShape(20.dp)
                Column(Modifier.padding(top = 14.dp).fillMaxWidth().clip(bubble).background(Palette.surface).hairline(bubble).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Drop(PhaseInk.of(s.latest?.band ?: CycleBand.PERIOD), Modifier.size(12.dp, 16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary.copy(alpha = 0.86f))
                }
                Atom(Modifier.padding(start = 14.dp), size = 28.dp, color = AtomColor.BLUSH, expression = AtomExpression.HAPPY, motion = AtomMotion.IDLE, appear = true)
            }
        }
    }
}

/** A plain reading of the latest stretch of [s], phrased by metric and phase. */
private fun explain(s: DeviationSeries, rows: List<dev.watchtracker.domain.cycle.PhaseRow>): Pair<String, String>? {
    val last = s.latest ?: return null
    val band = last.band ?: return null
    val v = fmtDev(last.smooth, s.metric) + " " + s.metric.unit
    val phase = rows.firstOrNull { it.band == band } ?: return null
    return "${band.label} · $v" to "Your smoothed change averages ${fmtDev(phase.average, s.metric)} ${s.metric.unit} in this phase. The largest individual deviation is ${fmtDev(phase.maxDeviation, s.metric)} ${s.metric.unit}."
}

@Composable
private fun DeviationResources(series: DeviationSeries) {
    var topic by remember(series.metric) { mutableIntStateOf(0) }
    val topics = listOf("Baseline", "Cycle phases", "Reading the chart")
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Resources", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(topics.size) { index ->
                val tint = PhaseInk.of(CycleBand.entries[index])
                val shape = RoundedCornerShape(16.dp)
                Column(Modifier.width(172.dp).clip(shape).background(tint.copy(if (topic == index) .25f else .09f))
                    .selectable(topic == index, role = Role.Tab) { topic = index }.padding(14.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(54.dp)) {
                        val points = series.points.takeLast(20)
                        val max = points.maxOfOrNull { kotlin.math.abs(it.smooth) }?.coerceAtLeast(.01) ?: 1.0
                        points.forEachIndexed { i, point ->
                            val x = (i + .5f) * size.width / points.size
                            val y = size.height * (.5 - .44 * point.smooth / max).toFloat()
                            val ink = if (index == 1) PhaseInk.of(point.band) else tint
                            if (index == 2) drawLine(ink, Offset(x, center.y), Offset(x,y), 2.dp.toPx())
                            drawCircle(ink, 2.4.dp.toPx(), Offset(x,y))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(topics[index], color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Text(topics[topic], style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text(when (topic) {
            0 -> if (series.metric == DeviationMetric.TEMPERATURE)
                "Zero is your skin temperature baseline. Positive values are warmer and negative values are cooler."
            else "Each day is compared with the median of up to 30 earlier readings. At least seven earlier readings are needed."
            1 -> "Phase colors follow the periods you logged and the app’s estimates. Estimated dates don’t confirm ovulation. The table groups readings for the current cycle."
            else -> "Vertical marks show daily readings. The line averages up to five readings. Tap or slide along it to check a date."
        }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
}
