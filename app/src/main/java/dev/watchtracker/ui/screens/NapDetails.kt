package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.HrMath
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.napAsleep
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.liquid.GlassButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NapDetails(
    entry: SleepSession, zone: ZoneId, samples: List<HrSample>, active: Boolean,
    edit: (() -> Unit)?, close: () -> Unit,
) {
    val asleep = remember(entry) { entry.napAsleep() }
    val pulse by produceState<List<HrSample>?>(null, entry, samples) {
        value = withContext(Dispatchers.Default) {
            samples.filter { it.time >= entry.start && it.time < entry.end && it.bpm > 0 }.sortedBy { it.time }
        }
    }
    val shape = RoundedCornerShape(16.dp)
    OpenHealthBottomSheet(
        onDismissRequest = close, containerColor = Color(0xFF20283C), contentColor = Color.White,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        NightSheetHeader("Nap", close, entry.start.atZone(zone).format(DateTimeFormatter.ofPattern("EEE, d MMM")) +
            " · " + entry.start.formatTime(zone), Icons.Outlined.Bedtime)
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(Modifier.fillMaxWidth().background(SleepInk.surfaceHigh, shape).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Time asleep", color = SleepInk.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Text(asleep.formatHm(), style = MaterialTheme.typography.headlineMedium)
                Row(Modifier.fillMaxWidth().background(SleepInk.surface, shape).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Sleep period", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("${entry.start.formatTime(zone)} – ${entry.end.formatTime(zone)}", style = MaterialTheme.typography.titleSmall)
                }
                Text(if (entry.manual != null) "Logged manually" else "Imported sleep",
                    color = SleepInk.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Text("Sleep impact", style = MaterialTheme.typography.titleMedium)
            Text(if (active) "Separate from your nightly score" else "Sync conflict · Excluded from totals",
                Modifier.fillMaxWidth().background(SleepInk.surfaceHigh, shape).padding(14.dp),
                style = MaterialTheme.typography.bodyMedium, color = SleepInk.textSecondary)
            Text("Heart rate during nap", style = MaterialTheme.typography.titleMedium)
            pulse?.let { readings ->
                if (readings.isEmpty()) Text("No heart rate samples", color = SleepInk.textSecondary)
                else NapPulse(readings, entry, zone)
            }
            if (edit != null) GlassButton(edit, Modifier.ownRow().heightIn(min = 42.dp)) {
                Text("Edit manual sleep", color = Color.White)
            }
        }
    }
}

@Composable
private fun NapPulse(readings: List<HrSample>, entry: SleepSession, zone: ZoneId) {
    var selected by remember(readings) { mutableStateOf<Int?>(null) }
    val average = remember(readings) { HrMath.timeWeightedAverage(readings) }
    val focus = selected?.let { readings.getOrNull(it) } ?: readings.singleOrNull()
    val value = "${focus?.bpm ?: average} bpm"
    val label = focus?.time?.formatTime(zone) ?: "Average · ${readings.size} readings"
    Text(value, style = MaterialTheme.typography.headlineMedium)
    Text(label, color = SleepInk.textSecondary, style = MaterialTheme.typography.bodyMedium)
    if (readings.size == 1) return
    val min = remember(readings) { readings.minOf { it.bpm } - 2 }
    val max = remember(readings) { readings.maxOf { it.bpm } + 2 }
    val length = entry.duration.toMillis().coerceAtLeast(1)
    val points = remember(readings, entry) {
        readings.map { Offset(Duration.between(entry.start, it.time).toMillis().toFloat() / length, (max - it.bpm).toFloat() / (max - min)) }
    }
    Canvas(Modifier.fillMaxWidth().height(138.dp).padding(horizontal = 8.dp)
        .sleepInspector(readings, "Heart rate during nap", "$value · $label", selected, 0.dp, 0.dp,
            locate = { fraction -> points.indices.minByOrNull { abs(points[it].x - fraction) } },
            select = { selected = it })) {
        val ink = Color(0xFFFF86AA)
        fun point(i: Int) = Offset(points[i].x * size.width, points[i].y * size.height)
        for (i in 0..3) {
            val y = size.height * i / 3
            drawLine(SleepInk.track.copy(alpha = .45f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        points.indices.forEach { i ->
            val p = point(i)
            if (i > 0 && Duration.between(readings[i-1].time, readings[i].time).seconds <= 300)
                drawLine(SleepInk.accent, point(i-1), p, 1.5.dp.toPx(), StrokeCap.Round)
            if (selected == i) drawCircle(Color.White, 6.dp.toPx(), p)
            drawCircle(ink, (if (selected == i) 4 else 2).dp.toPx(), p)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(entry.start.formatTime(zone), color = SleepInk.textMuted, style = MaterialTheme.typography.bodySmall)
        Text(entry.end.formatTime(zone), color = SleepInk.textMuted, style = MaterialTheme.typography.bodySmall)
    }
}
