package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.watchtracker.data.records.pinnedLabels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.data.records.LabMarker
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val recDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
private val inRange = Color(0xFF2BC48A)
private val outRange = Color(0xFFF2A33A)

/** The Biology card: how many lab values are in range, or an invite to add a report. */
@Composable
fun LabResultsCard(onOpen: () -> Unit) {
    val context = LocalContext.current
    val store = LocalLabPreview.current ?: remember { HealthRecordStore.get(context) }
    val reports by store.reports.collectAsState()
    val latest = remember(reports) { store.latest() }
    val pinned = remember(latest) { latest.filter { it.first.pinOrder != null }.sortedBy { it.first.pinOrder } }
    val out = latest.count { it.first.status != 0 }
    val noRange = latest.count { it.first.low == null && it.first.high == null }
    Row(
        Modifier.fillMaxWidth().cardSurface().clickable(role = Role.Button, onClick = onOpen).pressSquish(0.98f).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.watchtracker.ui.components.ObjectArt(dev.watchtracker.R.drawable.art_lab, 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (reports.any { it.markers.isEmpty() }) "Health records" else "Lab results", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text(
                if (reports.isEmpty()) "Upload a report or enter a result"
                else if (latest.isEmpty()) "View saved records"
                else if (noRange > 0) "${latest.size} results · $noRange without a range"
                else if (out == 0) "All ${latest.size} values in range · ${recDate.format(latest.first().second)}"
                else "$out of ${latest.size} outside range · ${recDate.format(latest.first().second)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (latest.isNotEmpty() && out > 0) outRange else Palette.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = Palette.textMuted)
    }
    if (latest.isNotEmpty()) {
        var editing by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (pinned.isEmpty()) "Biomarkers" else "Pinned biomarkers", Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            TextButton({ editing = true }) { Text(if (pinned.isEmpty()) "Choose pins" else "Edit pins", color = Palette.accent) }
        }
        if (editing) RecordPins(store) { editing = false }
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pinned.forEach { (marker, date) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.surface)
                    .clickable(role = Role.Button, onClick = onOpen).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(marker.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(recDate.format(date), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    Text("${labNumber(marker.value)} ${marker.unit}", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                }
            }
        }
    }
}

@Composable
internal fun RecordPins(store: HealthRecordStore, initial: BiomarkerPins? = null, close: () -> Unit) {
    val reports by store.reports.collectAsState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val saved = remember(reports) { BiomarkerPins(reports.pinnedLabels()) }
    val labels = remember(reports) { store.latest().map { it.first.name }.sorted() }
    PinEditor(labels, saved, initial = initial ?: saved, close = { if (!saving) close() }, busy = saving, issue = error) { draft ->
        if (!saving) {
            saving = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.pin(draft.labels) }
                    close()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "Couldn’t save pins. Please try again." }
                finally { saving = false }
            }
        }
    }
}

/** A marker: name and value, then a bar with the reference range lit and a dot at the value. */
@Composable
internal fun MarkerCard(
    m: LabMarker, date: java.time.LocalDate, actions: @Composable () -> Unit = {}, edit: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val ink = if (m.low == null && m.high == null) Palette.textPrimary else if (m.status == 0) inRange else outRange
    val grow = remember { Animatable(0f) }
    LaunchedEffect(m) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val track = Palette.track
    Column(Modifier.fillMaxWidth().cardSurface(shape).clickable(role = Role.Button, onClickLabel = "Edit biomarker", onClick = edit).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            actions()
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(labNumber(m.value), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = ink)
            Text(" ${m.unit}", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        }
        val lo = m.low; val hi = m.high
        if (lo == null && hi == null) {
            Text("No range · " + recDate.format(date), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
        }
        if (lo != null && hi != null && lo >= hi) {
            Text("Check the range against your report", style = MaterialTheme.typography.labelSmall, color = outRange)
        } else if (lo != null || hi != null) {
            Spacer(Modifier.height(10.dp))
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val a = lo ?: minOf(0.0, (hi ?: 0.0) - 1.0, m.value)
                val b = hi ?: maxOf(a + 1.0, a * 2, m.value * 1.2)
                val span = (b - a).coerceAtLeast(1e-6)
                val min = minOf(a - span * 0.5, m.value)
                val max = maxOf(b + span * 0.5, m.value)
                fun x(v: Double) = ((v - min) / (max - min) * size.width).toFloat()
                val h = 6.dp.toPx(); val y = (size.height - h) / 2
                drawRoundRect(track, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
                drawRoundRect(inRange.copy(alpha = 0.6f), Offset(x(a), y), Size((x(b) - x(a)) * grow.value, h), CornerRadius(h / 2))
                val c = Offset(x(m.value), size.height / 2)
                drawCircle(Color.White, 6.dp.toPx(), c)
                drawCircle(ink, 4.5.dp.toPx(), c)
            }
            Spacer(Modifier.height(4.dp))
            Row {
                Text(
                    when { lo != null && hi != null -> "Range ${labNumber(lo)} - ${labNumber(hi)}"; lo != null -> "Above ${labNumber(lo)}"; else -> "Below ${labNumber(hi!!)}" },
                    Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted,
                )
                Text(when (m.status) { -1 -> "Low"; 1 -> "High"; else -> "In range" } + " · " + recDate.format(date), style = MaterialTheme.typography.labelSmall, color = ink)
            }
        }
    }
}

internal fun labNumber(v: Double): String = java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
