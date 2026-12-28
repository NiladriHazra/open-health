package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.watch.StillDay
import dev.watchtracker.data.watch.WatchMeasureStore
import dev.watchtracker.data.watch.WatchMeasurement
import dev.watchtracker.data.watch.WatchNight
import dev.watchtracker.data.watch.WatchNightExtras
import dev.watchtracker.data.watch.WatchStatus
import dev.watchtracker.data.watch.WatchStatusStore
import dev.watchtracker.data.watch.WatchVitalsStore
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val ecgInk = Color(0xFFFF4D67)
private val o2Ink = Color(0xFF4F9DF7)
private val whenFmt = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.US)

/** The watch app's last status, or null before it has ever reported. */
@Composable
internal fun watchStatus(): WatchStatus? {
    val context = LocalContext.current
    val status by WatchStatusStore.get(context).status.collectAsState()
    return status
}

@Composable
private fun watchMeasures(): List<WatchMeasurement> {
    val context = LocalContext.current
    val items by WatchMeasureStore.get(context).items.collectAsState()
    return items
}

/** The watch's own extras for one night, from its five-minute windows. */
@Composable
internal fun watchNight(sleep: SleepSummary): WatchNightExtras? {
    val context = LocalContext.current
    val entries by WatchVitalsStore.get(context).entries.collectAsState()
    return remember(entries, sleep.start, sleep.end) { WatchNight.extras(entries, sleep.start, sleep.end) }
}

/** Restless minutes for each of [nights], for the usual-range band. */
@Composable
internal fun watchRestlessHistory(nights: List<SleepSummary>): List<Double> {
    val context = LocalContext.current
    val entries by WatchVitalsStore.get(context).entries.collectAsState()
    return remember(entries, nights.size) {
        nights.mapNotNull { s -> WatchNight.extras(entries, s.start, s.end)?.restlessMinutes?.toDouble() }
    }
}

/** Still minutes on [date] while awake; null without an hour of watch movement data. */
@Composable
internal fun watchStillDay(date: LocalDate, sleeps: List<SleepSession>, zone: ZoneId = ZoneId.systemDefault()): StillDay? {
    val context = LocalContext.current.applicationContext
    // A corrected sleep interval can change still time even when the number of nights is unchanged.
    return key(context, date, zone, sleeps) {
        produceState<StillDay?>(null) {
            val store = withContext(Dispatchers.IO) { WatchVitalsStore.get(context) }
            val from = date.atStartOfDay(zone).toInstant()
            val to = date.plusDays(1).atStartOfDay(zone).toInstant()
            val nights = sleeps.map { it.start to it.end }
            store.entries.collectLatest { entries ->
                value = withContext(Dispatchers.Default) { WatchNight.stillDay(entries, from, to, nights) }
            }
        }.value
    }
}

internal enum class WatchMeasureKind(val action: String, val path: String, val where: String) {
    ECG("Take an ECG on your watch", "ecg", "Open Health"),
    BODY("Measure body composition", "bia", "Samsung Health"),
    SPO2("Check blood oxygen", "spo2", "Samsung Health"),
}

private enum class OpenState { IDLE, OPENING, OPENED, FAILED }

/**
 * Opens the measurement on the watch: Samsung Health's own screen for body composition and blood
 * oxygen (its results come back through Samsung Health), OpenWatch's for ECG.
 */
@Composable
internal fun MeasureOnWatchRow(kind: WatchMeasureKind, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var state by remember { mutableStateOf(OpenState.IDLE) }
    LaunchedEffect(state) {
        if (state == OpenState.OPENED || state == OpenState.FAILED) {
            kotlinx.coroutines.delay(6000)
            state = OpenState.IDLE
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.surfaceHigh.copy(alpha = 0.6f))
            .clickable(role = Role.Button, enabled = state != OpenState.OPENING, onClickLabel = kind.action) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                state = OpenState.OPENING
                scope.launch {
                    val ok = dev.watchtracker.data.watch.WatchLauncher.open(context, kind.path)
                    state = if (ok) OpenState.OPENED else OpenState.FAILED
                    haptics.performHapticFeedback(if (ok) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
                }
            }
            .pressSquish(0.98f)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Palette.surface), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Watch, null, Modifier.size(16.dp), tint = Palette.textPrimary)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(kind.action, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
            androidx.compose.animation.AnimatedContent(state, label = "open") { st ->
                Text(
                    when (st) {
                        OpenState.IDLE -> "Opens ${kind.where} on your watch"
                        OpenState.OPENING -> "Opening on your watch"
                        OpenState.OPENED -> "Check your watch"
                        OpenState.FAILED -> "Couldn't reach your watch. Is it nearby?"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (st == OpenState.FAILED) Palette.critical else Palette.textMuted,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (state == OpenState.OPENING) {
            ActivityIndicator(Modifier.size(18.dp), color = Palette.textSecondary)
        } else {
            Text(
                "Start",
                Modifier.clip(RoundedCornerShape(50)).background(Palette.textPrimary).padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium, color = Palette.background, maxLines = 1,
            )
        }
    }
}

@Composable
private fun WatchCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(modifier.fillMaxWidth().cardSurface(shape).padding(18.dp)) { content() }
}

@Composable
private fun CardHeader(label: String, tint: Color, value: String, unit: String, sub: String) {
    Text(label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = tint)
    Spacer(Modifier.height(2.dp))
    Text(
        buildAnnotatedString {
            append(value)
            withStyle(SpanStyle(fontSize = 15.sp, color = Palette.textSecondary)) { append(" $unit") }
        },
        style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 32.sp),
        color = Palette.textPrimary,
    )
    Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
}

/**
 * ECG recordings from the watch: the latest with its first seconds drawn like a paper strip, and
 * earlier ones below. Tapping one opens the full 30 seconds. With none recorded, only the inline
 * prompt shows, and only when the watch can record one.
 */
@Composable
internal fun EcgSection(zone: ZoneId = ZoneId.systemDefault()) {
    val ecgs = watchMeasures().filterIsInstance<WatchMeasurement.Ecg>().sortedByDescending { it.t }
    val canRecord = watchStatus()?.canEcg == true
    var open by remember { mutableStateOf<WatchMeasurement.Ecg?>(null) }
    open?.let { e -> EcgSheet(e, zone) { open = null } }
    val latest = ecgs.firstOrNull()
    if (latest == null) {
        if (canRecord) MeasureOnWatchRow(WatchMeasureKind.ECG)
        return
    }
    WatchCard(Modifier.pressSquish().clickable(role = Role.Button) { open = latest }) {
        CardHeader(
            "ECG", ecgInk,
            latest.hr?.toString() ?: "${latest.seconds}", if (latest.hr != null) "bpm avg" else "s recorded",
            "${whenFmt.format(Instant.ofEpochMilli(latest.t).atZone(zone))} · ${latest.seconds} s",
        )
        Spacer(Modifier.height(12.dp))
        EcgStrip(latest, fromS = 0.0, seconds = 6.0, animate = true)
        Spacer(Modifier.height(6.dp))
        Text("Not for diagnosis", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
        val earlier = ecgs.drop(1).take(4)
        if (earlier.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                earlier.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressSquish()
                            .clickable(role = Role.Button) { open = e }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(ecgInk))
                        Spacer(Modifier.width(10.dp))
                        Text(whenFmt.format(Instant.ofEpochMilli(e.t).atZone(zone)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary, maxLines = 1)
                        e.hr?.let { Text("$it bpm", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary) }
                    }
                }
            }
        }
        if (canRecord) {
            Spacer(Modifier.height(12.dp))
            MeasureOnWatchRow(WatchMeasureKind.ECG)
        }
    }
}

/** The full recording, six seconds a row at the paper standard of 25 mm/s and 10 mm/mV. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EcgSheet(ecg: WatchMeasurement.Ecg, zone: ZoneId, onDismiss: () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("ECG", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp), color = Palette.textPrimary)
            Text(
                whenFmt.format(Instant.ofEpochMilli(ecg.t).atZone(zone)) + (ecg.hr?.let { " · $it bpm average" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1,
            )
            Spacer(Modifier.height(14.dp))
            val rows = kotlin.math.ceil(ecg.durationSeconds / ROW_SECONDS).toInt().coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                (0 until rows).forEach { r ->
                    Text("${(r * ROW_SECONDS).roundToInt()} s", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                    EcgStrip(ecg, fromS = r * ROW_SECONDS, seconds = ROW_SECONDS, animate = false)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("25 mm/s · 10 mm/mV · Not for diagnosis", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
        }
    }
}

private const val ROW_SECONDS = 6.0

/**
 * A stretch of the trace on ECG paper: pink 1 mm squares with bolder 5 mm ones, scaled so a
 * second is 25 mm and a millivolt 10 mm, the slow baseline drift taken out.
 */
@Composable
private fun EcgStrip(ecg: WatchMeasurement.Ecg, fromS: Double, seconds: Double, animate: Boolean, height: Dp = 96.dp) {
    val clean = remember(ecg.t) { EcgDisplay.removeBaseline(ecg.uv, ecg.hz) }
    val from = (fromS * ecg.hz).toInt().coerceIn(0, clean.size)
    val to = ((fromS + seconds) * ecg.hz).toInt().coerceIn(from, clean.size)
    val part = clean.subList(from, to)
    val reveal = remember(ecg.t, animate) { Animatable(if (animate) 0f else 1f) }
    if (animate) LaunchedEffect(ecg.t) { reveal.animateTo(1f, tween(1200, easing = FastOutSlowInEasing)) }
    val paper = if (Palette.isDark) Color(0xFF1E1416) else Color(0xFFFFF4F5)
    val grid = ecgInk
    val trace = Palette.ink
    Canvas(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(10.dp)).background(paper)) {
        val mm = size.width / (seconds * 25).toFloat()
        // Minor and major grid.
        var x = 0f; var i = 0
        while (x <= size.width) { drawLine(grid.copy(alpha = if (i % 5 == 0) 0.30f else 0.10f), Offset(x, 0f), Offset(x, size.height), if (i % 5 == 0) 1.2f else 0.8f); x += mm; i++ }
        var y = size.height / 2; var j = 0
        while (y >= 0) { drawLine(grid.copy(alpha = if (j % 5 == 0) 0.30f else 0.10f), Offset(0f, y), Offset(size.width, y), if (j % 5 == 0) 1.2f else 0.8f); y -= mm; j++ }
        y = size.height / 2 + mm; j = 1
        while (y <= size.height) { drawLine(grid.copy(alpha = if (j % 5 == 0) 0.30f else 0.10f), Offset(0f, y), Offset(size.width, y), if (j % 5 == 0) 1.2f else 0.8f); y += mm; j++ }
        if (part.size < 2) return@Canvas
        // 10 mm per millivolt; the trace is in microvolts.
        val perUv = mm * 10 / 1000f
        val mid = size.height / 2
        val path = Path()
        part.forEachIndexed { k, v ->
            val px = k / ecg.hz.toFloat() * 25 * mm
            val py = (mid - v * perUv).coerceIn(1f, size.height - 1f)
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        clipRect(right = size.width * reveal.value) {
            drawPath(path, trace, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Display-only clean-up of the trace. */
internal object EcgDisplay {
    /** Subtracts a moving average over about 0.8 s, which removes breathing drift but keeps every wave. */
    fun removeBaseline(uv: List<Int>, hz: Double): List<Float> {
        if (uv.isEmpty()) return emptyList()
        val half = (0.4 * hz).roundToInt().coerceAtLeast(1)
        val prefix = DoubleArray(uv.size + 1)
        for (i in uv.indices) prefix[i + 1] = prefix[i] + uv[i]
        return uv.indices.map { i ->
            val a = (i - half).coerceAtLeast(0); val b = (i + half + 1).coerceAtMost(uv.size)
            (uv[i] - (prefix[b] - prefix[a]) / (b - a)).toFloat()
        }
    }
}

/**
 * Blood oxygen spot checks taken on the watch: the latest large, then the last few with the heart
 * rate measured alongside. With none yet, only the inline prompt, and only when the watch can.
 */
@Composable
internal fun Spo2SpotSection(zone: ZoneId = ZoneId.systemDefault()) {
    val checks = watchMeasures().filterIsInstance<WatchMeasurement.Spo2>().sortedByDescending { it.t }
    val canCheck = watchStatus()?.canSpo2 == true
    val latest = checks.firstOrNull()
    if (latest == null) {
        if (canCheck) MeasureOnWatchRow(WatchMeasureKind.SPO2)
        return
    }
    val warn = Color(0xFFF2A33A)
    WatchCard {
        CardHeader(
            "Spot checks", o2Ink, "${latest.spo2}", "%",
            "${whenFmt.format(Instant.ofEpochMilli(latest.t).atZone(zone))} · " + if (latest.spo2 >= 95) "healthy is 95 to 100%" else "below the usual 95 to 100%",
        )
        val earlier = checks.drop(1).take(5)
        if (earlier.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                earlier.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (c.spo2 >= 95) o2Ink else warn))
                        Spacer(Modifier.width(8.dp))
                        Text("${c.spo2}%", Modifier.width(52.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(c.hr?.let { "$it bpm" }.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        Text(whenFmt.format(Instant.ofEpochMilli(c.t).atZone(zone)), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
                    }
                }
            }
        }
        if (canCheck) {
            Spacer(Modifier.height(12.dp))
            MeasureOnWatchRow(WatchMeasureKind.SPO2)
        }
    }
}

/**
 * One quiet line when the watch app is set to track but nothing has arrived for over a day;
 * null otherwise.
 */
@Composable
internal fun watchPausedLine(zone: ZoneId = ZoneId.systemDefault()): String? {
    val status = watchStatus() ?: return null
    if (!status.tracking) return null
    val context = LocalContext.current
    val entries by WatchVitalsStore.get(context).entries.collectAsState()
    val last = maxOf(entries.lastOrNull()?.t ?: 0L, status.lastSample ?: 0L)
    if (last == 0L || System.currentTimeMillis() - last < 24 * 3_600_000L) return null
    return "Watch readings paused since ${DateTimeFormatter.ofPattern("EEE d MMM", Locale.US).format(Instant.ofEpochMilli(last).atZone(zone))}"
}
