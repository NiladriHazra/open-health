package dev.watchtracker.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.platform.LocalDensity
import dev.watchtracker.ui.components.rememberReduceMotion
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.theme.Heading
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** One clear colour per stage: warm for awake, cool and deepening toward deep sleep. */
private fun ink(stage: SleepStage): Color = when (stage) {
    SleepStage.AWAKE -> Color(0xFFFF8A6B)
    SleepStage.REM -> Color(0xFF6CCBF5)
    SleepStage.LIGHT -> Color(0xFF96B4FF)
    SleepStage.SLEEPING -> SleepInk.textMuted
    SleepStage.DEEP -> Color(0xFFB9A3FF)
}

/** "3 hr 39 min", "52 min". */
private fun Duration.spoken(): String {
    val m = toMinutes()
    return when {
        m < 60 -> "$m min"
        m % 60 == 0L -> "${m / 60} hr"
        else -> "${m / 60} hr ${m % 60} min"
    }
}

private val rows = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)

@Composable
internal fun SleepStagesView(sleep: SleepSummary, zone: ZoneId = ZoneId.systemDefault(), inspectStage: Boolean = false) {
    val shape = RoundedCornerShape(24.dp)
    val totals = sleep.stageTotals
    val asleep = sleep.asleep
    Column(Modifier.fillMaxWidth().clip(shape).background(SleepInk.surface).padding(16.dp)) {
        val restorative = (totals[SleepStage.DEEP] ?: Duration.ZERO) + (totals[SleepStage.REM] ?: Duration.ZERO)
        val accent = SleepInk.accent
        Text("Sleep stages", style = MaterialTheme.typography.titleMedium, color = SleepInk.textPrimary)
        Spacer(Modifier.height(4.dp))
        // The two numbers that matter, bold in the accent colour, in one line.
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                val strong = androidx.compose.ui.text.SpanStyle(color = accent, fontWeight = FontWeight.Bold)
                withStyle(strong) { append(asleep.spoken()) }
                append(" asleep")
                if (restorative > Duration.ZERO) {
                    append(", ")
                    withStyle(strong) { append(restorative.spoken()) }
                    append(" deep + REM")
                }
            },
            style = MaterialTheme.typography.bodyLarge,
            color = SleepInk.textSecondary,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(18.dp))
        if (sleep.stages.none { it.stage != SleepStage.SLEEPING }) {
            Text("Your watch didn't record stages for this night.", style = MaterialTheme.typography.bodyMedium, color = SleepInk.textSecondary)
        } else {
            StageChart(sleep, zone, inspectStage)
        }
        val shown = (rows + SleepStage.SLEEPING).filter { (totals[it] ?: Duration.ZERO) > Duration.ZERO }
        if (shown.isEmpty() || shown == listOf(SleepStage.SLEEPING)) return@Column
        val seconds = shown.associateWith { totals.getValue(it).seconds }
        val total = seconds.values.sum().coerceAtLeast(1)
        Spacer(Modifier.height(20.dp))
        SplitBar(shown.map { it to seconds.getValue(it) }, total)
        Spacer(Modifier.height(12.dp))
        val count = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            shown.chunked(count).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { st -> StageTile(st, seconds.getValue(st), total, Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The whole night as one bar, split by stage in order, growing in from the left. */
@Composable
private fun SplitBar(parts: List<Pair<SleepStage, Long>>, total: Long) {
    val reduced = rememberReduceMotion()
    val grow = remember(total, reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(grow) { if (!reduced) grow.animateTo(1f, tween(400)) }
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val gap = 3.dp.toPx()
        val usable = size.width - gap * (parts.size - 1)
        var x = 0f
        parts.forEach { (st, m) ->
            val w = (usable * m / total.toFloat()).coerceAtLeast(3.dp.toPx())
            val shown = (x + w).coerceAtMost(size.width * grow.value) - x
            if (shown > 0f) drawRoundRect(ink(st), Offset(x, 0f), Size(shown, size.height), CornerRadius(size.height / 2))
            x += w + gap
        }
    }
}

@Composable
private fun StageTile(stage: SleepStage, seconds: Long, total: Long, modifier: Modifier) {
    val share = seconds.toFloat() / total
    val tint = ink(stage)
    val reduced = rememberReduceMotion()
    val grow = remember(share, reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(grow) { if (!reduced) grow.animateTo(1f, tween(480)) }
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(SleepInk.surfaceHigh).padding(10.dp)) {
        Text(if (stage == SleepStage.SLEEPING) "Unstaged" else stage.label,
            style = MaterialTheme.typography.labelMedium, color = SleepInk.textSecondary)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(
                    "%d:%02d:%02d".format(java.util.Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60),
                    style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, color = Color.White),
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 21.sp), maxLines = 1,
                )
                Text("${(share * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = tint)
            }
            Spacer(Modifier.width(4.dp))
            Canvas(Modifier.size(30.dp)) {
                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                drawArc(SleepInk.track, 0f, 360f, false, style = stroke)
                drawArc(tint, -90f, 360f * share * grow.value, false, style = stroke)
            }
        }
    }
}

@Composable
private fun StageChart(sleep: SleepSummary, zone: ZoneId, inspectStage: Boolean) {
    val spans = remember(sleep.stages) { sleep.stages.sortedBy { it.start } }
    val measurer = rememberTextMeasurer()
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = remember(sleep.start, reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reveal) { if (!reduced) reveal.animateTo(1f, tween(540, easing = FastOutSlowInEasing)) }
    var selected by remember(spans, inspectStage) {
        mutableStateOf(if (inspectStage) spans.indices.filter { spans[it].stage == SleepStage.LIGHT }
            .minByOrNull { kotlin.math.abs(it - spans.size / 2) } else null)
    }
    val hit = selected?.let { spans.getOrNull(it) }
    val duration = hit?.duration?.let { if (it.toMinutes() < 1) "<1m" else it.formatHm() }
    val time = hit?.let { "${it.start.formatTime(zone)} – ${it.end.formatTime(zone)}" }
    val readout = if (hit == null) "${spans.size} stages" else "${hit.stage.label}, $duration, $time"
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val axis = TextStyle(fontSize = 10.sp, color = SleepInk.textMuted)
    val strongAxis = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = SleepInk.textSecondary)
    val surface = SleepInk.surface
    val inkLine = Color.White
    val start = sleep.start
    val end = sleep.end
    val span = Duration.between(start, end).toMillis().toFloat().coerceAtLeast(1f)
    val leading = 14.dp
    val trailing = 4.dp
    Canvas(
        Modifier.fillMaxWidth().height(164.dp + 60.dp * textScale).sleepInspector(
            spans, "Sleep stages", readout, selected, leading, trailing,
            locate = { nightStageAt(spans, start, end, it) }, select = { selected = it },
        ),
    ) {
        val left = leading.toPx()
        val w = (size.width - left - trailing.toPx()).coerceAtLeast(1f)
        val tooltip = hit?.let { stage ->
            measurer.measure(
                androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = ink(stage.stage))) {
                        append("${stage.stage.label} · $duration")
                    }
                    append("\n$time")
                }, TextStyle(fontSize = 11.sp, lineHeight = 14.sp, color = SleepInk.textPrimary),
                constraints = Constraints(maxWidth = (size.width - 18.dp.toPx()).toInt().coerceAtLeast(1)),
            )
        }
        val top = maxOf(54.dp.toPx() * textScale, (tooltip?.size?.height ?: 0) + 24.dp.toPx())
        val bottom = size.height - (14.dp.toPx() + 14.sp.toPx())
        val step = (bottom - top) / (rows.size - 1)
        fun x(t: Instant) = left + Duration.between(start, t).toMillis() / span * w
        fun y(s: SleepStage) = top + step * rows.indexOf(if (s == SleepStage.SLEEPING) SleepStage.LIGHT else s)
        // Levels: a faint dotted guide each, and a dot in the stage colour at the left edge.
        rows.forEach { st ->
            drawLine(inkLine.copy(alpha = 0.08f), Offset(left, y(st)), Offset(left + w, y(st)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())))
            drawCircle(ink(st), 3.5.dp.toPx(), Offset(3.5.dp.toPx(), y(st)))
        }

        // Keep every recorded interval selectable. A missing interval stays blank.
        val band = minOf(18.dp.toPx(), step * .65f)
        clipRect(right = left + w * reveal.value + 2.dp.toPx()) {
            spans.forEachIndexed { i, stage ->
                val x0 = x(stage.start)
                val x1 = x(stage.end)
                val cy = y(stage.stage)
                val previous = spans.getOrNull(i - 1)
                if (previous != null && previous.end == stage.start) {
                    drawLine(SleepInk.textSecondary.copy(.55f), Offset(x0, y(previous.stage)), Offset(x0, cy), 1.dp.toPx())
                }
                val active = selected == null || i == selected
                drawRoundRect(ink(stage.stage).copy(if (active) 1f else .35f),
                    Offset(x0, cy - band / 2), Size((x1 - x0).coerceAtLeast(1f), band), CornerRadius(2.dp.toPx()))
            }
        }

        // Axis: bedtime and wake time bold at the ends, whole hours between where they fit.
        val st0 = measurer.measure(start.formatTime(zone), strongAxis)
        val et = measurer.measure(end.formatTime(zone), strongAxis)
        val pad = 12.dp.toPx()
        drawText(st0, topLeft = Offset(left, bottom + 9.dp.toPx()))
        drawText(et, topLeft = Offset(size.width - et.size.width, bottom + 9.dp.toPx()))
        var hour = start.atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant()
        var lastLabelEnd = left + st0.size.width + pad
        while (hour.isBefore(end)) {
            val hx = x(hour)
            val z = hour.atZone(zone)
            val t = measurer.measure((if (z.hour % 12 == 0) "12" else "${z.hour % 12}") + if (z.hour < 12) " am" else " pm", axis)
            val lx = hx - t.size.width / 2
            drawLine(inkLine.copy(alpha = 0.18f), Offset(hx, bottom + 2.dp.toPx()), Offset(hx, bottom + 5.dp.toPx()), 1.dp.toPx())
            if (lx > lastLabelEnd && lx + t.size.width < size.width - et.size.width - pad) {
                drawText(t, topLeft = Offset(lx, bottom + 9.dp.toPx()))
                lastLabelEnd = lx + t.size.width + pad
            }
            hour = hour.plus(Duration.ofHours(1))
        }

        if (hit != null && tooltip != null) {
            val sx = ((x(hit.start) + x(hit.end)) / 2f).coerceIn(left, left + w)
            val c = ink(hit.stage)
            val pw = tooltip.size.width + 18.dp.toPx()
            val ph = tooltip.size.height + 10.dp.toPx()
            val lx = (sx - pw / 2).coerceIn(0f, (size.width - pw).coerceAtLeast(0f))
            drawLine(inkLine.copy(alpha = .42f), Offset(sx, ph), Offset(sx, bottom), 1.dp.toPx())
            drawCircle(surface, 6.dp.toPx(), Offset(sx, y(hit.stage)))
            drawCircle(c, 4.dp.toPx(), Offset(sx, y(hit.stage)))
            drawRoundRect(SleepInk.surfaceHigh, Offset(lx, 0f), Size(pw, ph), CornerRadius(10.dp.toPx()))
            drawText(tooltip, topLeft = Offset(lx + 9.dp.toPx(), 5.dp.toPx()))
        }
    }
}
