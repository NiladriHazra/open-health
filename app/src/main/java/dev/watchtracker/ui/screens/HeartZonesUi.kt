package dev.watchtracker.ui.screens

import dev.watchtracker.domain.HeartZones
import dev.watchtracker.ui.components.description
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.rememberReduceMotion
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.HrZoneColors
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal val zoneNames = listOf("Easy", "Fat burn", "Aerobic", "Threshold", "Max")

private val zoneMeaning = listOf(
    "Light movement and recovery pace.",
    "Steady effort that builds your base.",
    "Cardio fitness, talking in short sentences.",
    "Hard tempo effort that lifts your ceiling.",
    "All-out bursts, best kept short.",
)

/** Zone ink for text and numbers: the zone colour, deepened on light backgrounds so it reads. */
private fun zoneInk(i: Int): Color = if (Palette.isDark) HrZoneColors[i] else lerp(HrZoneColors[i], Color.Black, 0.32f)

private fun mins(m: Double): String = Duration.ofMinutes(m.roundToInt().toLong()).formatHm()

/**
 * Heart-rate zones for a day: time in zones with the hard part called out, the five zones as
 * columns over a faint column for your usual day, and when through the day each zone happened.
 * [usualDays] are earlier days; fewer than three with zone data and the usual isn't shown.
 */
@Composable
internal fun HeartZonesCard(day: DayMetrics, maxHr: Int, usualDays: List<DayMetrics>, zone: ZoneId = ZoneId.systemDefault()) {
    val zoneScale = day.heartZones ?: HeartZones.maximum(maxHr)
    val minutes = day.zoneMinutes.take(5)
    val total = minutes.sum()
    val viewport = remember { BringIntoViewRequester() }
    Panel(Modifier.bringIntoViewRequester(viewport), title = "Heart rate zones", theme = CardThemes.strain) {
        if (minutes.size < 5 || total < 1) {
            Text("Waiting for heart rate data", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
            return@Panel
        }
        val usual = remember(usualDays) {
            val withData = usualDays.filter { it.zoneMinutes.size >= 5 && it.zoneMinutes.sum() >= 30 }
            if (withData.size < 3) null else (0 until 5).map { i -> withData.map { it.zoneMinutes[i] }.average() }
        }
        val reduceMotion = rememberReduceMotion()
        val reveal = remember(day.date) { Animatable(if (reduceMotion) 1f else 0f) }
        LaunchedEffect(day.date, reduceMotion) {
            if (reduceMotion) reveal.snapTo(1f)
            else reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        }

        val hard = minutes.drop(2).sum()
        Text(mins(total), style = TextStyle(fontFamily = Heading, fontSize = 34.sp, letterSpacing = (-0.6).sp), color = Palette.textPrimary)
        Text(
            buildAnnotatedString {
                if (hard >= 1) {
                    withStyle(SpanStyle(color = Palette.accent, fontWeight = FontWeight.Bold)) { append(mins(hard)) }
                    append(" in zone 3 and up")
                } else {
                    append("Mostly ")
                    withStyle(SpanStyle(color = Palette.accent, fontWeight = FontWeight.Bold)) { append("easy effort") }
                    append(" so far")
                }
            },
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1,
        )

        Spacer(Modifier.height(18.dp))
        val bands = remember(zoneScale) { heartZoneBands(zoneScale).drop(1) }
        var picked by rememberSaveable(day.date) { mutableStateOf<Int?>(null) }
        var revealSelection by remember(day.date) { mutableStateOf(false) }
        ZoneColumns(minutes, usual, bands, { reveal.value }, picked) {
            picked = if (picked == it) null else it
            revealSelection = picked != null
        }

        // What the picked zone is, or how to read the chart.
        Spacer(Modifier.height(12.dp))
        androidx.compose.animation.AnimatedContent(picked, label = "zoneInfo") { i ->
            if (i == null) {
                ChartNote(if (usual != null) "Tap a zone for bpm · Faint bars show average" else "Tap a zone for its bpm range",
                    if (usual != null) "Faint bars average earlier days with at least 30 minutes in zones. Tap a bar to compare times and see the heart rate range."
                    else "Tap a bar to see its heart rate range and effort level. A comparison appears after three earlier days with at least 30 minutes in zones.")
            } else {
                if (revealSelection && picked == i && transition.currentState == EnterExitState.Visible) {
                    LaunchedEffect(i) {
                        viewport.bringIntoView()
                        revealSelection = false
                    }
                }
                val band = bands.getOrNull(i)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.chip).padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = zoneInk(i), fontWeight = FontWeight.Bold)) { append("Zone ${i + 1}, ${zoneNames[i]}") }
                            if (band != null) append("  ${band.label}")
                        },
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
                    )
                    val vsUsual = usual?.get(i)?.let { u ->
                        val d = minutes[i] - u
                        when {
                            abs(d) < 3 -> "About your usual."
                            d > 0 -> "${mins(d)} more than usual."
                            else -> "${mins(-d)} less than usual."
                        }
                    }
                    Text(zoneMeaning[i], style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    if (vsUsual != null) Text(vsUsual, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("Through the day", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
        ZoneTimeline(day, zoneScale, zone) { reveal.value }
        Text(zoneScale.description, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
    }
}

/**
 * The five zones side by side: minutes above each column, the column in its zone colour, a faint
 * column behind it for your usual day, and the zone's name below. Tap a column to read it.
 */
@Composable
private fun ZoneColumns(
    minutes: List<Double>, usual: List<Double>?, bands: List<HeartZoneBand>,
    reveal: () -> Float, picked: Int?, onPick: (Int) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val longest = maxOf(minutes.max(), usual?.max() ?: 0.0, 1.0)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        minutes.forEachIndexed { i, m ->
            val dim = picked != null && picked != i
            val opacity = animateFloatAsState(if (dim) 0.35f else 1f, label = "zoneDim")
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .background(if (picked == i) zoneInk(i).copy(alpha = .10f) else Color.Transparent)
                    .semantics {
                        selected = picked == i
                        bands.getOrNull(i)?.let { stateDescription = it.label }
                    }
                    .clickable(role = Role.Button, onClickLabel = if (picked == i) "Hide zone details" else "Show zone details") {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onPick(i)
                    }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (m >= 1) mins(m) else "0m",
                    style = TextStyle(fontFamily = Heading, fontSize = 15.sp, letterSpacing = (-0.2).sp),
                    color = (if (m >= 1) zoneInk(i) else Palette.textMuted), maxLines = 1,
                )
                Spacer(Modifier.height(6.dp))
                val color = HrZoneColors[i]
                Canvas(Modifier.fillMaxWidth(0.56f).height(120.dp).graphicsLayer {
                    alpha = opacity.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }) {
                    val r = CornerRadius(minOf(size.width / 2, 8.dp.toPx()))
                    usual?.get(i)?.let { u ->
                        val uh = (u / longest).toFloat() * size.height
                        if (uh > 0f) drawRoundRect(color.copy(alpha = 0.16f), Offset(0f, size.height - uh), Size(size.width, uh), r)
                    }
                    val h = ((m / longest).toFloat() * size.height * reveal()).let { if (m >= 1) it.coerceAtLeast(5.dp.toPx()) else it }
                    if (h > 0f) drawRoundRect(color, Offset(0f, size.height - h), Size(size.width, h), r)
                    else drawRoundRect(color.copy(alpha = 0.25f), Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                }
                Spacer(Modifier.height(8.dp))
                Text("Zone ${i + 1}", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
                Text(zoneNames[i], style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary, maxLines = 1)
            }
        }
    }
}

/**
 * When each zone happened: the day in 10-minute columns, each as tall as the hardest zone reached
 * in it and in that zone's colour. Press and drag to read a column.
 */
@Composable
private fun ZoneTimeline(day: DayMetrics, zoneScale: HeartZones, zone: ZoneId, reveal: () -> Float) {
    val dayStart = day.date.atStartOfDay(zone).toInstant()
    val bins = remember(day.hrSamples, zoneScale, dayStart) {
        val out = arrayOfNulls<Pair<Int, Int>>(144) // zone to peak bpm
        day.hrSamples.forEach { s ->
            val i = ((s.time.epochSecond - dayStart.epochSecond) / 600).toInt()
            if (i !in 0 until 144) return@forEach
            val z = zoneScale.index(s.bpm) ?: return@forEach
            val cur = out[i]
            if (cur == null || s.bpm > cur.second) out[i] = maxOf(z, cur?.first ?: 0) to s.bpm
        }
        out.toList()
    }
    val recorded = remember(bins) { bins.indices.filter { bins[it] != null } }
    if (recorded.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    var focus by remember(day.date) { mutableStateOf<Int?>(null) }
    val axis = TextStyle(fontSize = 10.sp, color = Palette.textMuted)
    val track = Palette.ink.copy(alpha = 0.10f)
    val pillBg = Palette.surfaceHigh
    val pillInk = Palette.textPrimary
    val timeFmt = DateTimeFormatter.ofPattern("h:mma", Locale.US)
    Canvas(
        Modifier.fillMaxWidth().height(66.dp).pointerInput(bins) {
            awaitEachGesture {
                fun pick(x: Float) {
                    val raw = ((x / size.width) * 144).toInt().coerceIn(0, 143)
                    val near = recorded.minByOrNull { abs(it - raw) }
                    if (near != focus) { focus = near; haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
                }
                pick(awaitFirstDown(requireUnconsumed = false).position.x)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull() ?: break
                    if (!c.pressed) break
                    pick(c.position.x)
                    c.consume()
                }
                focus = null
            }
        },
    ) {
        val top = 20.dp.toPx()
        val bottom = size.height - 16.dp.toPx()
        val h = bottom - top
        val w = size.width / 144f
        drawLine(track, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())
        val progress = reveal()
        bins.forEachIndexed { i, b ->
            b ?: return@forEachIndexed
            val bh = h * (0.28f + 0.72f * b.first / 4f) * progress
            val dim = focus != null && focus != i
            drawRoundRect(
                HrZoneColors[b.first].copy(alpha = if (dim) 0.35f else 1f),
                Offset(i * w + w * 0.12f, bottom - bh), Size((w * 0.76f).coerceAtLeast(1f), bh), CornerRadius(minOf(w * 0.38f, 2.dp.toPx())),
            )
        }
        listOf(0 to "12am", 36 to "6am", 72 to "12pm", 108 to "6pm").forEach { (i, label) ->
            val t = measurer.measure(label, axis)
            drawText(t, topLeft = Offset((i * w).coerceAtMost(size.width - t.size.width), bottom + 3.dp.toPx()))
        }
        focus?.let { i ->
            val b = bins[i] ?: return@let
            val at = Instant.ofEpochSecond(dayStart.epochSecond + i * 600L).atZone(zone)
            val label = "${timeFmt.format(at).lowercase(Locale.US)}  Zone ${b.first + 1}, ${b.second} bpm"
            val t = measurer.measure(label, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = pillInk))
            val pw = t.size.width + 16.dp.toPx()
            val ph = t.size.height + 6.dp.toPx()
            val cx = (i * w + w / 2).coerceIn(pw / 2, size.width - pw / 2)
            drawRoundRect(pillBg, Offset(cx - pw / 2, 0f), Size(pw, ph), CornerRadius(ph / 2))
            drawText(t, topLeft = Offset(cx - t.size.width / 2, 3.dp.toPx()))
        }
    }
}
