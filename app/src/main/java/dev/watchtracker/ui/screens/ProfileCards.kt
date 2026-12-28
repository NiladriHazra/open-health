package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.lineShadow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.endPoint
import androidx.compose.ui.graphics.drawscope.clipPath
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import dev.watchtracker.ui.components.Segmented
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import dev.watchtracker.domain.DailyActivity
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pixelPattern
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val day = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val longDay = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val CardShape = RoundedCornerShape(22.dp)
private val BigNumber = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, letterSpacing = (-0.5).sp)

/** The Biology tab's card: white, a soft lift and a hairline, pressable when it opens something. */
@Composable
private fun Modifier.bioCard(onClick: (() -> Unit)?): Modifier = this
    .fillMaxWidth()
    .cardSurface(CardShape)
    .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick).pressSquish(0.98f) else Modifier)

/** A body measurement as the Profile shows it. [history] is one reading a day, oldest first. */
internal data class BodyLine(
    val label: String,
    val value: Double,
    val unit: String,
    val at: LocalDate,
    val history: List<Pair<LocalDate, Double>>,
    val color: Color,
    val format: (Double) -> String,
)

/** Share the reading layout between measured values and editable profile settings. */
@Composable
internal fun MiniTile(
    label: String, value: String, unit: String, sub: String?, modifier: Modifier = Modifier,
    reading: BodyLine? = null, wide: Boolean = false, onClick: (() -> Unit)? = null,
) {
    val recent = remember(reading?.history) { reading?.history.orEmpty().takeLast(14) }
    val points = remember(recent) { recent.map { it.second } }
    val dates = remember(recent) { recent.map { it.first } }
    val large = LocalDensity.current.fontScale > 1.25f
    val graph = reading != null && points.size > 1
    val side = wide && graph && !large
    val secondary = if (Palette.isDark) Palette.textPrimary.copy(alpha = .74f) else Palette.textSecondary
    Column(modifier.bioCard(onClick).padding(horizontal = 15.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = secondary)
            if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = secondary)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(if (side) 1.35f else 1f)) {
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    append(value)
                    if (unit.isNotBlank()) {
                        val start = length
                        append(if (unit == "%") "%" else " $unit")
                        addStyle(androidx.compose.ui.text.SpanStyle(color = secondary, fontSize = 14.sp), start, length)
                    }
                }, style = BigNumber.copy(fontSize = if (wide) 30.sp else 24.sp), color = Palette.textPrimary)
                if (!sub.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = secondary)
                }
            }
            if (side) Trend(points, requireNotNull(reading).color, null, Modifier.weight(1f).height(50.dp), dates)
        }
        if (graph && !side) {
            Spacer(Modifier.height(8.dp))
            Trend(points, requireNotNull(reading).color, null, Modifier.height(36.dp), dates)
        }
    }
}

@Composable
internal fun ProfilePair(left: @Composable (Modifier) -> Unit, right: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 330.dp || LocalDensity.current.fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                left(Modifier.fillMaxWidth())
                right(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                left(Modifier.weight(1f).fillMaxHeight())
                right(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
internal fun BodyReadings(items: List<MapItem>, lines: List<BodyLine>) {
    val byName = lines.associateBy { it.label }
    val weight = items.firstOrNull { it.label == "Weight" }
    val rest = items.filterNot { it == weight }.sortedBy {
        when (it.label) {
            "Lean mass" -> 0
            "Body fat" -> 1
            else -> 2
        }
    }
    @Composable fun tile(item: MapItem, modifier: Modifier, wide: Boolean = false) {
        val line = byName[item.label]
        MiniTile(item.label, item.value, item.unit, item.sub ?: line?.at?.let(day::format),
            modifier, line, wide, item.onClick)
    }
    weight?.let { tile(it, Modifier.fillMaxWidth(), wide = true) }
    rest.chunked(2).forEach { pair ->
        if (pair.size == 1) tile(pair.first(), Modifier.fillMaxWidth(), wide = true)
        else ProfilePair({ tile(pair[0], it) }, { tile(pair[1], it) })
    }
}

/** A small fact in the same style, two to a row: label, number, one quiet line. */
@Composable
internal fun FactCard(label: String, value: String, unit: String, hint: String?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Column(modifier.bioCard(onClick).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
            if (onClick != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(15.dp), tint = Palette.textMuted)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = BigNumber.copy(fontSize = 26.sp), color = Palette.textPrimary, maxLines = 1)
            if (unit.isNotEmpty()) Text(" $unit", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        }
        hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1) }
    }
}

/**
 * A smooth line through [values] with a soft fill fading to nothing; [mark] rings one point
 * (the one being read), otherwise the latest gets a small ring.
 */
@Composable
private fun Trend(values: List<Double>, color: Color, mark: Int?, modifier: Modifier = Modifier, dates: List<LocalDate>? = null) {
    Canvas(modifier.fillMaxWidth().fillMaxHeight()) {
        if (values.size < 2) return@Canvas
        val lo = values.min()
        val spread = values.max() - lo
        val pad = 6.dp.toPx()
        // A ruled time line along the foot, with a longer mark at each end and halfway.
        val foot = if (dates == null) 0f else 9.dp.toPx()
        if (foot > 0f) {
            val dots = ((size.width - pad * 2) / 5.dp.toPx()).toInt().coerceAtLeast(2)
            for (i in 0..dots) {
                val at = Offset(pad + (size.width - pad * 2) * i / dots, size.height - 2.dp.toPx())
                if (i == 0 || i == dots || i == dots / 2) drawLine(Palette.textMuted.copy(alpha = .6f), at - Offset(0f, 2.dp.toPx()), at + Offset(0f, 2.dp.toPx()), 1.5.dp.toPx())
                else drawLine(Palette.track, at - Offset(0f, 1.dp.toPx()), at + Offset(0f, 1.dp.toPx()), 1.dp.toPx())
            }
        }
        val pts = values.mapIndexed { i, v ->
            val fraction = if (dates == null) i.toFloat() / values.lastIndex else dayFraction(dates.first(), dates.last(), dates[i])
            Offset(pad + fraction * (size.width - pad * 2), (pad + (if (spread == 0.0) 0.5 else 1 - (v - lo) / spread) * (size.height - foot - pad * 2)).toFloat())
        }
        // Straight runs between real readings. A curve would dip and swell where nothing was measured.
        val line = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (k in 1 until pts.size) lineTo(pts[k].x, pts[k].y)
        }
        val area = Path().apply {
            addPath(line)
            lineTo(pts.last().x, size.height - foot)
            lineTo(pts.first().x, size.height - foot)
            close()
        }
        // Upright threads that thin out towards the foot.
        clipPath(area) {
            val gap = 4.dp.toPx()
            var x = pts.first().x
            val fade = Brush.verticalGradient(listOf(color.copy(alpha = .34f), color.copy(alpha = 0f)), endY = size.height - foot)
            while (x <= pts.last().x) { drawLine(fade, Offset(x, 0f), Offset(x, size.height - foot), 1.dp.toPx()); x += gap }
        }
        lineShadow(line)
        drawPath(line, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val p = pts[(mark ?: pts.lastIndex).coerceIn(0, pts.lastIndex)]
        if (mark != null) {
            drawLine(color.copy(alpha = 0.35f), Offset(p.x, 0f), Offset(p.x, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
        }
        endPoint(color, p, if (size.height < 70.dp.toPx()) .85f else 1.1f)
    }
}

/** Recent readings of one measurement, spaced by date. */
@Composable
internal fun ReadingTrace(line: BodyLine) {
    val recent = remember(line.history) { line.history.takeLast(14) }
    Trend(recent.map { it.second }, line.color, null, dates = recent.map { it.first })
}

/**
 * The whole history of one measurement: drag across the chart to read any day, with the first
 * and latest readings and the change between them underneath.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BodyHistorySheet(line: BodyLine, activity: Map<LocalDate, DailyActivity>, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    var at by remember(line) { mutableStateOf<Int?>(null) }
    val spans = listOf("1M", "3M", "6M", "1Y", "All")
    var period by androidx.compose.runtime.saveable.rememberSaveable(line.label) { mutableStateOf(4) }
    var page by androidx.compose.runtime.saveable.rememberSaveable(line.label) { mutableStateOf(0) }
    val pages = remember(line.history, period) {
        readingPages(line.history, listOf(1L, 3L, 6L, 12L, 0L)[period])
    }
    val current = page.coerceIn(pages.indices)
    val points = pages[current]
    val i = at?.takeIf { it in points.indices }
    val (shownDate, shownValue) = i?.let { points[it] } ?: points.lastOrNull() ?: (line.at to line.value)
    val energy = remember(points, activity, line.label) {
        if (line.label == "Weight" && points.size > 1) dailyEnergy(activity, points.first().first, points.last().first)
        else emptyMap()
    }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(line.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(line.format(shownValue), style = BigNumber.copy(fontSize = 40.sp), color = Palette.textPrimary)
                if (line.unit.isNotEmpty()) Text(" ${line.unit}", Modifier.padding(bottom = 7.dp), style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
            }
            Text(longDay.format(shownDate), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Spacer(Modifier.height(18.dp))
            if (points.size >= 2) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .pointerInput(points) {
                            fun pick(x: Float) {
                                val n = nearestReading(points, x, size.width.toFloat(), 6.dp.toPx())
                                if (n != at) {
                                    at = n
                                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                            }
                            detectHorizontalDragGestures(onDragStart = { pick(it.x) }, onDragEnd = {}, onDragCancel = { at = null }) { change, _ -> pick(change.position.x) }
                        }
                        .pointerInput(points) { detectTapGestures {
                            val index = nearestReading(points, it.x, size.width.toFloat(), 6.dp.toPx())
                            at = if (at == index) null else index
                        } },
                ) {
                    Trend(points.map { it.second }, line.color, i, dates = points.map { it.first })
                }
                if (energy.isNotEmpty()) EnergyStrip(energy, points.first().first, points.last().first, shownDate)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text(day.format(points.first().first), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                    Spacer(Modifier.weight(1f))
                    Text("Tap or drag", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                    Spacer(Modifier.weight(1f))
                    Text(day.format(points.last().first), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                }
                Spacer(Modifier.height(18.dp))
            }
            if (line.history.size > 1) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (pages.size > 1) IconButton({ page = current + 1; at = null }, enabled = current < pages.lastIndex) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Older readings")
                    }
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.Center) {
                        Segmented(spans, period, { period = it; page = 0; at = null })
                    }
                    if (pages.size > 1) IconButton({ page = current - 1; at = null }, enabled = current > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Newer readings")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            if (points.size >= 2) {
                val first = points.first().second
                val d = points.last().second - first
                ProfilePair(
                    { FactCard("First", line.format(first), line.unit, day.format(points.first().first), it) },
                    { FactCard("Change", line.delta(d), line.changeUnit(), "${points.size} readings", it) },
                )
                BodyComparisons(line, points)
            } else {
                Text(if (line.history.size > 1) "Only one reading in this range." else "Another reading will show your trend.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
    }
}

/** Count back from the same anchor for each period so month ends don't drift.
 *  A page must contain at least one reading. An estimate can have no history. */
internal fun readingPages(history: List<Pair<LocalDate, Double>>, months: Long): List<List<Pair<LocalDate, Double>>> {
    if (history.isEmpty() || months <= 0) return listOf(history)
    val last = history.last().first
    // For a month-end anchor, a reading exactly on the prior boundary is in the older page.
    return history.groupBy { (date, _) ->
        val distance = (last.year - date.year) * 12L + last.monthValue - date.monthValue
        val candidate = distance / months
        if (candidate > 0 && date > last.minusMonths(candidate * months)) candidate - 1 else candidate
    }.values.toList().asReversed()
}

internal fun dailyEnergy(activity: Map<LocalDate, DailyActivity>, from: LocalDate, to: LocalDate): Map<LocalDate, Double> =
    activity.mapNotNull { (date, day) ->
        val total = day.totalKcal
        if (date in from..to && total != null && total.isFinite() && total > 0.0) date to total else null
    }.toMap()

@Composable
private fun EnergyStrip(totals: Map<LocalDate, Double>, from: LocalDate, to: LocalDate, shown: LocalDate) {
    val orange = if (Palette.isDark) Color(0xFFFFAB6D) else Color(0xFFE1722F)
    val max = remember(totals) { totals.values.max() }
    val label = totals[shown]?.let { "${it.roundToInt()} kcal" } ?: "No reading"
    Spacer(Modifier.height(10.dp))
    Canvas(Modifier.fillMaxWidth().height(44.dp)) {
        val pad = 6.dp.toPx()
        val width = (size.width - pad * 2).coerceAtLeast(1f)
        val spacing = width / (to.toEpochDay() - from.toEpochDay()).coerceAtLeast(1)
        val stroke = (spacing * .72f).coerceIn(1f, 9.dp.toPx())
        totals.forEach { (date, value) ->
            val x = pad + dayFraction(from, to, date) * width
            val top = (size.height * (1 - value / max)).toFloat()
            drawRoundRect(if (date == shown) orange else orange.copy(alpha = .55f),
                Offset(x - stroke / 2, top), androidx.compose.ui.geometry.Size(stroke, size.height - top),
                androidx.compose.ui.geometry.CornerRadius(stroke * .3f))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(orange))
        Text("Total energy", Modifier.weight(1f).padding(start = 6.dp),
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
    }
}

private fun BodyLine.changeUnit() = if (unit == "%") "pp" else unit

private fun BodyLine.delta(value: Double): String {
    val amount = format(abs(value))
    return when {
        amount == format(0.0) -> amount
        value > 0 -> "+$amount"
        else -> "−$amount"
    }
}

// A window includes its last calendar day. Skip sparse duplicates instead of suggesting
// a longer trend than was measured. Callers pass the selected range, oldest first.
internal fun comparisonWindows(points: List<Pair<LocalDate, Double>>): List<Pair<Int, List<Pair<LocalDate, Double>>>> {
    val latest = points.lastOrNull()?.first ?: return emptyList()
    return listOf(3, 7, 14, 30, 90).mapNotNull { days ->
        val from = latest.minusDays(days - 1L)
        if (from < points.first().first) return@mapNotNull null
        val window = points.dropWhile { it.first < from }
        if (window.size > 1) days to window else null
    }.distinctBy { it.second.first().first }
}

@Composable
private fun BodyComparisons(line: BodyLine, points: List<Pair<LocalDate, Double>>) {
    val windows = remember(points) { comparisonWindows(points) }
    if (windows.isEmpty()) return
    val large = LocalDensity.current.fontScale > 1.2f
    Spacer(Modifier.height(20.dp))
    Text("Trends", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
    Spacer(Modifier.height(8.dp))
    Column(Modifier.bioCard(null).padding(horizontal = 16.dp, vertical = 6.dp)) {
        windows.forEach { (days, samples) ->
            val delta = samples.last().second - samples.first().second
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$days days", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                Text("${line.delta(delta)} ${line.changeUnit()}".trim(), Modifier.weight(1.25f),
                    style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                if (!large) Trend(samples.map { it.second }, line.color, null,
                    Modifier.weight(1f).height(32.dp), samples.map { it.first })
            }
        }
    }
    if (line.unit == "%") Text("Changes are in percentage points (pp).", Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
}

internal fun dayFraction(first: LocalDate, last: LocalDate, date: LocalDate): Float =
    (date.toEpochDay() - first.toEpochDay()).toFloat() / (last.toEpochDay() - first.toEpochDay()).coerceAtLeast(1L)

internal fun nearestReading(points: List<Pair<LocalDate, Double>>, x: Float, width: Float, pad: Float): Int {
    val fraction = ((x - pad) / (width - 2 * pad).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return points.indices.minByOrNull {
        abs(dayFraction(points.first().first, points.last().first, points[it].first) - fraction)
    } ?: 0
}

/** A point on the body figure, as fractions of its width and height. */
internal data class BodyAnchor(val x: Float, val y: Float)

/** Where each measurement points on the figure. */
internal fun anchorFor(label: String): BodyAnchor = when (label) {
    "Height" -> BodyAnchor(0.50f, 0.035f)
    "VO2 max" -> BodyAnchor(0.56f, 0.22f)
    "Body water" -> BodyAnchor(0.64f, 0.30f)
    "Skeletal muscle" -> BodyAnchor(0.82f, 0.33f)
    "BMR" -> BodyAnchor(0.50f, 0.38f)
    "Body fat" -> BodyAnchor(0.57f, 0.45f)
    "BMI" -> BodyAnchor(0.52f, 0.53f)
    "Bone mass" -> BodyAnchor(0.58f, 0.78f)
    "Lean mass" -> BodyAnchor(0.62f, 0.64f)
    else -> BodyAnchor(0.68f, 0.93f) // Weight: the whole body, from the feet up
}

/** One line of the body map: what it is, its value, a short second line, and what tapping does. */
internal data class MapItem(val label: String, val value: String, val unit: String, val sub: String?, val onClick: (() -> Unit)?)

/** The figure's width over its height, from the artwork. */
private const val FIGURE_RATIO = 517f / 1200f

/** Keep the existing silhouette and its highlights, in graphite on light and silver on dark. */
private fun figureFilter(dark: Boolean): ColorFilter {
    // The blue channel of the original is nearly saturated. Its green channel retains the contours.
    val bias = if (dark) -191f else -240f
    return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        .23f, 1.44f, .10f, 0f, bias,
        .23f, 1.44f, .10f, 0f, bias + 3f,
        .23f, 1.44f, .10f, 0f, bias + 6f,
        0f, 0f, 0f, 1f, 0f,
    )))
}

@Composable
internal fun BodyMap(items: List<MapItem>) {
    if (items.isEmpty()) return
    val sorted = remember(items) { items.sortedBy { anchorFor(it.label).y } }
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val draw = rememberReveal(items.size)
    LaunchedEffect(draw) { if (!reduced) draw.animateTo(1f, tween(540, easing = FastOutSlowInEasing)) }
    var lit by remember { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current
    val dark = Palette.isDark
    val filter = remember(dark) { figureFilter(dark) }
    val line = Palette.ink.copy(alpha = 0.35f)
    val accent = Palette.textPrimary
    val surface = Palette.surface
    val density = LocalDensity.current
    val mapHeight = maxOf(248.dp, (84.dp * density.fontScale.coerceAtLeast(1f)) * sorted.size)
    if (density.fontScale > 1.25f || sorted.size > 5) {
        // Don't squash a large-font or long set of readings into fixed-height callouts.
        Column(Modifier.bioCard(null).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(dev.watchtracker.R.drawable.profile_body), null,
                Modifier.align(Alignment.CenterHorizontally).height(182.dp), colorFilter = filter,
            )
            sorted.forEach { item ->
                Column(Modifier.fillMaxWidth().then(item.onClick?.let { action ->
                    Modifier.clickable(role = Role.Button, onClick = action)
                } ?: Modifier).padding(vertical = 8.dp)) {
                    Text(item.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(if (item.unit == "%") "${item.value}%" else "${item.value} ${item.unit}".trim(), style = BigNumber.copy(fontSize = 22.sp), color = Palette.textPrimary)
                    item.sub?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary) }
                }
            }
        }
        return
    }
    BoxWithConstraints(Modifier.bioCard(null).padding(horizontal = 14.dp, vertical = 12.dp).height(mapHeight)) {
        val figW = minOf(mapHeight * FIGURE_RATIO, maxWidth * .35f)
        val figH = figW / FIGURE_RATIO
        val listStart = figW + 18.dp
        val step = mapHeight / sorted.size
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(dev.watchtracker.R.drawable.profile_body),
            contentDescription = null,
            colorFilter = filter,
            modifier = Modifier.align(Alignment.CenterStart).size(figW, figH).graphicsLayer {
                alpha = draw.value.coerceIn(0f, 1f)
            },
        )
        // The joining lines, drawn in as the map arrives.
        Canvas(Modifier.matchParentSize()) {
            val fw = figW.toPx()
            val fh = figH.toPx()
            val x0 = listStart.toPx() - 6.dp.toPx()
            sorted.forEachIndexed { i, item ->
                val a = anchorFor(item.label)
                val ax = a.x * fw
                val ay = (size.height - fh) / 2 + a.y * fh
                val ry = (step.toPx() * (i + 0.5f))
                val p = (draw.value * sorted.size - i * 0.5f).coerceIn(0f, 1f)
                if (p <= 0f) return@forEachIndexed
                val on = lit == item.label
                val path = Path().apply {
                    moveTo(x0, ry)
                    val mid = (x0 + ax) / 2
                    cubicTo(mid, ry, mid, ay, ax, ay)
                }
                val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
                val part = Path()
                measure.getSegment(0f, measure.length * p, part, true)
                drawPath(part, if (on) accent else line, style = Stroke((if (on) 1.8f else 1f).dp.toPx(), cap = StrokeCap.Round))
                if (p >= 1f) {
                    drawCircle(surface, (if (on) 5f else 3.5f).dp.toPx(), Offset(ax, ay))
                    drawCircle(if (on) accent else Palette.ink.copy(alpha = 0.45f), (if (on) 5f else 3.5f).dp.toPx(), Offset(ax, ay), style = Stroke(1.4.dp.toPx()))
                }
            }
        }
        Column(Modifier.padding(start = listStart).fillMaxWidth()) {
            sorted.forEachIndexed { i, item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(step)
                        .graphicsLayer { alpha = (draw.value * sorted.size - i * 0.5f).coerceIn(0f, 1f) }
                        .clip(RoundedCornerShape(12.dp))
                        .then(
                            if (item.onClick != null) {
                                Modifier.clickable(role = Role.Button, onClickLabel = "Open ${item.label}") {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    lit = item.label
                                    item.onClick.invoke()
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(if (item.unit == "%") "${item.value}%" else "${item.value} ${item.unit}".trim(), style = BigNumber.copy(fontSize = 21.sp), color = Palette.textPrimary)
                        item.sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary.copy(alpha = .76f)) }
                    }
                    if (item.onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textSecondary)
                }
            }
        }
    }
}

/** "−0.4 kg since 2 Jun": the change from the reading before the latest, dated, so it never reads as this month. */
internal fun BodyLine.changeLine(): String? = history.lastOrNull { it.first < at }?.let { earlier ->
    val d = value - earlier.second
    if (format(abs(d)) == format(0.0)) "Same as ${day.format(earlier.first)}"
    else "${delta(d)} ${changeUnit()} since ${day.format(earlier.first)}"
}

/**
 * Biological age on its glass orb, which turns into place and rests, with the comparison beside it set
 * as type: a small label, the years apart large in the younger or older colour, then your real
 * age and the week's change. No card: it's the hero of the section.
 */
@Composable
internal fun AgeOrb(report: BioAgeReport, onOpen: (() -> Unit)?) {
    val reveal = rememberReveal()
    LaunchedEffect(report.biological) { reveal.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val spin = remember { Animatable(-70f) }
    LaunchedEffect(Unit) { spin.animateTo(0f, tween(5_000, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
    val delta = report.delta
    val deep = if (delta <= 0) AgeInk.youngerDeep else AgeInk.olderDeep
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .then(if (onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open Biology", onClick = onOpen) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(dev.watchtracker.R.drawable.profile_age_orb),
                contentDescription = null,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    rotationZ = spin.value
                    alpha = 0.35f + 0.65f * reveal.value
                    scaleX = 0.92f + 0.08f * reveal.value
                    scaleY = 0.92f + 0.08f * reveal.value
                },
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%.1f".format(Locale.US, report.chronological + delta * reveal.value), style = BigNumber.copy(fontSize = 34.sp, color = Color(0xFF14202B)))
                Text("years", style = MaterialTheme.typography.labelSmall, color = Color(0xFF14202B).copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text("BIOLOGICAL AGE", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp, fontWeight = FontWeight.SemiBold), color = Palette.textMuted)
            Spacer(Modifier.height(6.dp))
            if (abs(delta) < 0.05) {
                Text("Right at your age", style = BigNumber.copy(fontSize = 24.sp), color = Palette.textPrimary)
            } else {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%.1f".format(Locale.US, abs(delta)), style = BigNumber.copy(fontSize = 34.sp, letterSpacing = (-0.8).sp), color = deep)
                    Text(" years", Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.titleSmall, color = deep)
                }
                Text(if (delta < 0) "younger than you are" else "older than you are", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Real age", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                    Text("${report.chronological}", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                }
                report.weekAgo?.let { before ->
                    val change = report.biological - before
                    Column(Modifier.weight(1f)) {
                        Text("This week", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
                        Text(
                            if (abs(change) < 0.05) "Steady" else "%s%.1f".format(Locale.US, if (change > 0) "+" else "\u2212", abs(change)),
                            style = MaterialTheme.typography.titleSmall,
                            color = when {
                                abs(change) < 0.05 -> Palette.textPrimary
                                change < 0 -> AgeInk.youngerDeep
                                else -> AgeInk.olderDeep
                            },
                        )
                    }
                }
                if (onOpen != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, "Open Biology", Modifier.size(18.dp), tint = Palette.textMuted)
            }
        }
    }
}

/**
 * The member card, on the app's Atom pattern: a still Atom among the pixel tiles, your photo in a
 * white ring, your name large with your facts beneath, your focus as frosted chips, and a frosted
 * strip of what you've built up (streak, nights, member since). Tap anywhere to edit.
 */
@Composable
internal fun MemberCard(
    name: String,
    photo: androidx.compose.ui.graphics.ImageBitmap?,
    facts: List<String>,
    chips: List<String>,
    stats: List<Pair<String, String>>,
    onEdit: () -> Unit,
) {
    val theme = dev.watchtracker.ui.components.CardThemes.atom
    val ink = theme.ink
    val shape = dev.watchtracker.ui.components.CardShape
    val frost = Color.White.copy(alpha = 0.3f)
    Box(
        Modifier
            .fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = theme.fill.copy(alpha = 0.45f), spotColor = theme.fill.copy(alpha = 0.55f))
            .clip(shape)
            .background(theme.fill)
            .grain(0.12f)
            .clickable(role = Role.Button, onClickLabel = "Edit profile", onClick = onEdit)
            .pressSquish(0.985f),
    ) {
        Canvas(Modifier.matchParentSize()) { pixelPattern(theme, 1) }
        // Soft light from the top left gives the flat colour some depth.
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.2f), Color.Transparent), start = Offset.Zero, end = Offset(800f, 800f))))
        dev.watchtracker.ui.atom.Atom(
            Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 18.dp),
            size = 64.dp,
            color = dev.watchtracker.ui.atom.AtomColor.LEMON,
            expression = dev.watchtracker.ui.atom.AtomExpression.HAPPY,
            motion = dev.watchtracker.ui.atom.AtomMotion.IDLE,
            appear = false,
        )
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Box(
                Modifier.size(62.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.65f)).padding(3.dp)
                    .clip(RoundedCornerShape(17.dp)).background(ink),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null) {
                    androidx.compose.foundation.Image(photo, null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                } else {
                    Text(name.trim().firstOrNull()?.uppercase() ?: "Y", style = BigNumber.copy(fontSize = 26.sp), color = theme.fill)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(name, style = BigNumber.copy(fontSize = 32.sp, letterSpacing = (-0.8).sp), color = ink, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(
                facts.joinToString("  \u00B7  ").ifEmpty { "Tap to tell Atom about you" },
                style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = 0.7f), maxLines = 1,
            )
            if (chips.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chips.take(3).forEach { chip ->
                        Text(
                            chip,
                            Modifier.clip(RoundedCornerShape(50)).background(frost).padding(horizontal = 11.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1,
                        )
                    }
                }
            }
            if (stats.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(frost).padding(horizontal = 4.dp, vertical = 12.dp)) {
                    stats.forEachIndexed { i, (value, label) ->
                        if (i > 0) Box(Modifier.width(1.dp).height(34.dp).background(ink.copy(alpha = 0.12f)).align(Alignment.CenterVertically))
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(value, style = BigNumber.copy(fontSize = 22.sp, letterSpacing = (-0.3).sp), color = ink, maxLines = 1)
                            Text(label, style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.62f), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
