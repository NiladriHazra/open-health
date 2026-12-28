package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.hatch
import dev.watchtracker.ui.components.Better
import dev.watchtracker.ui.components.Standing
import dev.watchtracker.ui.components.RangeInk
import dev.watchtracker.ui.components.dayRuler
import dev.watchtracker.ui.components.CardHeading
import dev.watchtracker.ui.food.softCard
import kotlin.math.abs
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.BarChart
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.StatusText
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.MuscleGroup
import dev.watchtracker.domain.workout.TrainingCalendar
import dev.watchtracker.ui.components.avgLabel
import dev.watchtracker.ui.components.drawChartPill
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.components.TrendSparkline
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The tab's two inks: warm for lifting, cool for cardio, plus the green used for "on track". */
internal object FitInk {
    val strength = Color(0xFFFF7A6B)
    val cardio = Color(0xFF3D8BFD)
    val good = Color(0xFF2BC48A)
    val amber = Color(0xFFF2A33A)

    /** A deeper shade for icons and text on a pale tint in light mode. */
    fun deep(c: Color): Color = if (Palette.isDark) c else lerp(c, Color.Black, 0.28f)
}

internal val HeroNumber = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 56.sp, letterSpacing = (-1.5).sp)

internal fun headingStyle(size: TextUnit, spacing: Float = -0.4f) = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = size, letterSpacing = spacing.sp)

/** The app's card as a column. */
@Composable
internal fun SoftCard(
    modifier: Modifier = Modifier,
    shape: Shape = dev.watchtracker.ui.components.CardShape,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Card title row: the heading, an optional one-line helper and a trailing control. */
@Composable
internal fun CardTitle(title: String, helper: String? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1)
            if (helper != null) Text(helper, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

/**
 * An icon inside a ring, as on Biology's groups: a track, the arc for [progress] (or coloured
 * [segments] that share the circle), and the icon on a pale disc of the same colour.
 */
@Composable
internal fun RingIcon(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 58.dp,
    progress: Float = 1f,
    segments: List<Pair<Color, Float>>? = null,
) {
    // A ring only means something when it is part way round; otherwise it is a plain icon.
    if (segments == null && (progress <= 0f || progress >= 1f)) return GlyphTile(icon, color, size * .84f, modifier)
    val sweep = rememberReveal()
    LaunchedEffect(progress, segments) { sweep.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val track = Palette.track
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = (size.value * 0.086f).dp.toPx()
            val tl = Offset(w / 2, w / 2)
            val sz = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
            val segs = segments?.filter { it.second > 0 }
            if (!segs.isNullOrEmpty()) {
                val total = segs.sumOf { it.second.toDouble() }.toFloat()
                var a = -90f
                val gap = if (segs.size > 1) 10f else 0f
                segs.forEach { (c, v) ->
                    val sw = v / total * 360f * sweep.value
                    if (sw - gap > 0.5f) drawArc(c, a + gap / 2, sw - gap, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                    a += sw
                }
            } else if (progress > 0f) {
                drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f) * sweep.value, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Box(Modifier.size(size * 0.69f).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(size * 0.34f), tint = FitInk.deep(color))
        }
    }
}

/** A labelled number for a stats row: small label over a Heading value and its unit. */
@Composable
internal fun RowScope.StatCell(label: String, value: String, unit: String? = null, accent: Color? = null) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = headingStyle(22.sp), color = accent ?: Palette.textPrimary, maxLines = 1)
            if (unit != null) Text(" $unit", Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
    }
}

/** Hairline between stat cells. */
@Composable
internal fun StatDivider() {
    Box(Modifier.width(1.dp).height(34.dp).background(Palette.divider))
}

/**
 * Muscle balance as a hexagon: one spoke per group, rings at 5 set steps, the 10 to 20 hard sets a
 * week most lifters grow well in shaded, and the user's average week drawn over it.
 */
@Composable
internal fun BalanceRadar(weekly: Map<MuscleGroup, Double>, modifier: Modifier = Modifier) {
    val groups = listOf(MuscleGroup.CHEST, MuscleGroup.BACK, MuscleGroup.SHOULDERS, MuscleGroup.ARMS, MuscleGroup.CORE, MuscleGroup.LEGS)
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 12.sp, color = Palette.textSecondary, fontWeight = FontWeight.Medium)
    val valueStyle = TextStyle(fontSize = 11.sp, color = Palette.textMuted)
    val grid = Palette.track
    val ink = FitInk.strength
    val band = FitInk.good
    val reveal = rememberReveal()
    LaunchedEffect(weekly) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(modifier.fillMaxWidth().height(250.dp)) {
        val c = Offset(size.width / 2, size.height / 2 + 4.dp.toPx())
        val r = minOf(size.width / 2 - 56.dp.toPx(), size.height / 2 - 30.dp.toPx())
        val max = maxOf(24.0, weekly.values.maxOrNull() ?: 0.0)
        fun at(i: Int, v: Double): Offset {
            val a = Math.toRadians(-90.0 + i * 60.0)
            val rr = (v / max).toFloat() * r
            return Offset(c.x + rr * cos(a).toFloat(), c.y + rr * sin(a).toFloat())
        }
        fun poly(v: (Int) -> Double) = Path().apply { for (i in groups.indices) { val p = at(i, v(i)); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
        // Healthy band between 10 and 20 sets.
        val outer = poly { 20.0 }
        val inner = poly { 10.0 }
        val bandPath = Path().apply { op(outer, inner, androidx.compose.ui.graphics.PathOperation.Difference) }
        drawPath(bandPath, band.copy(alpha = 0.12f))
        listOf(5.0, 10.0, 15.0, 20.0).forEach { ring ->
            drawPath(poly { ring }, grid, style = Stroke(1.dp.toPx(), pathEffect = if (ring == 10.0 || ring == 20.0) null else PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))))
        }
        groups.indices.forEach { i -> drawLine(grid, c, at(i, max), 1.dp.toPx()) }
        val shape = poly { (weekly[groups[it]] ?: 0.0) * reveal.value }
        drawPath(shape, ink.copy(alpha = 0.22f))
        drawPath(shape, ink, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        groups.indices.forEach { i ->
            val v = weekly[groups[i]] ?: 0.0
            val p = at(i, v * reveal.value)
            drawCircle(Color.White, 4.5.dp.toPx(), p)
            drawCircle(if (v in 10.0..20.0) band else ink, 3.dp.toPx(), p)
            val name = measurer.measure(groups[i].label, labelStyle)
            val num = measurer.measure(if (v % 1.0 == 0.0) "${v.toInt()} sets" else "%.1f sets".format(Locale.US, v), valueStyle)
            val a = Math.toRadians(-90.0 + i * 60.0)
            val lp = Offset(c.x + (r + 22.dp.toPx()) * cos(a).toFloat(), c.y + (r + 18.dp.toPx()) * sin(a).toFloat())
            val w = maxOf(name.size.width, num.size.width)
            val x = (lp.x - w / 2f).coerceIn(0f, size.width - w)
            val y = lp.y - (name.size.height + num.size.height) / 2f
            drawText(name, topLeft = Offset(x + (w - name.size.width) / 2f, y))
            drawText(num, topLeft = Offset(x + (w - num.size.width) / 2f, y + name.size.height))
        }
    }
}

/** A tiny line for list rows: the shape of a trend, last point marked. */
@Composable
internal fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier) {
    TrendSparkline(values, color, modifier)
}

/**
 * Time in each heart-rate zone, one row a zone: its name and bpm range, a key as long as its share
 * of the time, and the exact time. Without a [scale] the zone's effort name stands in for the range.
 */
@Composable
internal fun ZoneRows(seconds: DoubleArray, modifier: Modifier = Modifier, scale: dev.watchtracker.domain.HeartZones? = null) {
    val total = seconds.sum().takeIf { it > 0 } ?: return
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = rememberReveal()
    LaunchedEffect(reduced) {
        if (reduced) reveal.snapTo(1f) else reveal.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    val bands = remember(scale) { scale?.let { dev.watchtracker.ui.screens.heartZoneBands(it).drop(1) } }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        seconds.forEachIndexed { i, s ->
            val spent = s >= 1
            val time = zoneTime(s)
            val under = bands?.getOrNull(i)?.label ?: dev.watchtracker.ui.screens.zoneNames[i]
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Zone ${i + 1}, $under, $time" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(96.dp)) {
                    Text("Zone ${i + 1}", style = MaterialTheme.typography.titleSmall, color = if (spent) Palette.textPrimary else Palette.textSecondary, maxLines = 1)
                    Text(under, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
                }
                Canvas(Modifier.weight(1f).height(22.dp)) {
                    val tall = size.height - 1.6.dp.toPx()
                    val radius = 7.dp.toPx()
                    with(KeyArt) {
                        slot(Offset.Zero, Size(size.width, tall), radius)
                        // Quarter marks on the floor of the groove, so bars compare without a legend.
                        for (q in 1..3) drawLine(Palette.textMuted.copy(alpha = .28f), Offset(size.width * q / 4, tall * .36f),
                            Offset(size.width * q / 4, tall * .64f), 1.dp.toPx(), StrokeCap.Round)
                        if (spent) raised(zoneColors[i], Offset.Zero,
                            Size((size.width * (s / total).toFloat() * reveal.value).coerceAtLeast(9.dp.toPx()), tall), radius, threads = true)
                    }
                }
                Text(time, Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1,
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (spent) Palette.textPrimary else Palette.textMuted)
            }
        }
    }
}

/** Minutes and seconds up to an hour, then hours and minutes. */
private fun zoneTime(seconds: Double): String {
    val s = seconds.roundToInt()
    return if (s < 3600) "%d:%02d".format(Locale.US, s / 60, s % 60) else "${s / 3600}h ${s / 60 % 60}m"
}

/**
 * A line over time with a soft fill, dots on each reading, a dashed average with its pill and
 * the first and last values labelled; [invert] puts lower values higher (pace).
 */
@Composable
internal fun LineChart(
    points: List<Pair<Double, Double>>,
    color: Color,
    modifier: Modifier = Modifier,
    xLabel: (Double) -> String,
    yLabel: (Double) -> String,
    invert: Boolean = false,
    dots: Boolean = true,
    average: Boolean = true,
    zoneColor: ((Double) -> Color)? = null,
    periodDays: Int? = null,
    selected: Int = points.lastIndex,
    select: ((Int) -> Unit)? = null,
) {
    if (points.isEmpty()) return
    val history = periodDays != null
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val axis = MaterialTheme.typography.labelMedium.copy(color = Palette.textSecondary, fontFeatureSettings = "tnum")
    val gridColor = Palette.grid
    val bg = Palette.surface
    val reduced = dev.watchtracker.ui.components.rememberReduceMotion()
    val reveal = remember { Animatable(1f) }
    LaunchedEffect(points, reduced) {
        if (points.size > 1 && !reduced) {
            reveal.snapTo(0f)
            reveal.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
        } else reveal.snapTo(1f)
    }
    val x0 = if (history) 0.0 else points.first().first
    val x1 = periodDays?.let { (it - 1).coerceAtLeast(1).toDouble() }
        ?: points.last().first.takeIf { it > x0 } ?: (x0 + 1.0)
    val lo = points.minOf { it.second }
    val hi = points.maxOf { it.second }
    val pad = if (lo == hi) (lo * .20).coerceAtLeast(1.0) else (hi - lo) * .18
    val y0 = if (lo >= 0) (lo - pad).coerceAtLeast(0.0) else lo - pad
    val y1 = hi + pad
    val labels = (0..3).map { i -> measurer.measure(yLabel(y0 + (y1 - y0) * i / 3), axis) }
    val gutter = labels.maxOf { it.size.width } + with(density) { 8.dp.toPx() }
    val left = with(density) { 8.dp.toPx() }
    val description = if (points.size == 1) "One reading, ${yLabel(points.first().second)}"
        else "${points.size} readings, ${yLabel(lo)} to ${yLabel(hi)}"
    fun inspect(x: Float, width: Int) {
        val fraction = ((x - left) / (width - gutter - left).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val date = x0 + fraction * (x1 - x0)
        select?.invoke(points.indices.minBy { kotlin.math.abs(points[it].first - date) })
    }
    val input = if (select != null && points.size > 1) Modifier
        .pointerInput(points, x1, gutter) {
            detectTapGestures { inspect(it.x, size.width) }
        }.pointerInput(points, x1, gutter) {
            detectHorizontalDragGestures { change, _ -> inspect(change.position.x, size.width) }
        } else Modifier
    Spacer(modifier.fillMaxWidth().height(if (history && select != null) 280.dp else 170.dp)
        .semantics { contentDescription = description }.then(input).drawWithCache {
        val top = labels.first().size.height / 2f
        val w = (size.width - gutter - left).coerceAtLeast(1f)
        val h = (size.height - top * 4 - 6.dp.toPx()).coerceAtLeast(1f)
        fun x(v: Double) = left + ((v - x0) / (x1 - x0)).toFloat() * w
        fun y(v: Double): Float {
            val f = ((v - y0) / (y1 - y0)).toFloat()
            return top + if (invert) f * h else h - f * h
        }
        val ticks = if (history) minOf(periodDays!!, (w / (68.dp.toPx() * fontScale)).toInt().coerceIn(2, 5)) else 2
        val dates = List(ticks) { i ->
            val value = if (ticks == 1) x0 else x0 + (x1 - x0) * i / (ticks - 1)
            val label = measurer.measure(xLabel(value), axis)
            x(value) to label
        }
        val line = Path().apply { points.forEachIndexed { i, (a, b) -> if (i == 0) moveTo(x(a), y(b)) else lineTo(x(a), y(b)) } }
        val area = Path().apply { addPath(line); lineTo(x(points.last().first), top + h); lineTo(x(points.first().first), top + h); close() }
        val wash = Brush.verticalGradient(listOf(color.copy(.22f), color.copy(.04f), color.copy(0f)), top, top + h)
        // Cache a fine diagonal screen under the trace, never across the grid or labels.
        val hatch = if (history && points.size > 1) Path().apply {
            var start = left - h
            while (start < left + w) {
                moveTo(start, top + h)
                lineTo(start + h, top)
                start += 6.dp.toPx()
            }
        } else null
        val hatchInk = Brush.verticalGradient(listOf(color.copy(.15f), color.copy(0f)), top, top + h)
        val mean = if (average) points.map { it.second }.average() else null
        val point = points.getOrNull(selected) ?: points.last()
        val marker = Offset(x(point.first), y(point.second))
        val radius = if (history) 17.dp.toPx() else 14.dp.toPx()
        val halo = Brush.radialGradient(listOf(color.copy(.62f), color.copy(.28f), color.copy(0f)), marker, radius)
        onDrawBehind {
            for ((i, label) in labels.withIndex()) {
                val yy = y(y0 + (y1 - y0) * i / 3)
                drawLine(gridColor, Offset(left, yy), Offset(left + w, yy), .8.dp.toPx())
                drawText(label, topLeft = Offset(size.width - label.size.width, yy - label.size.height / 2))
            }
            for ((xx, label) in dates) {
                val origin = (xx - label.size.width / 2f).coerceIn(0f, (left + w - label.size.width).coerceAtLeast(0f))
                drawText(label, topLeft = Offset(origin, top + h + 6.dp.toPx()))
            }
            if (points.size > 1) clipRect(right = left + w * reveal.value + 6.dp.toPx()) {
                drawPath(area, wash)
                if (hatch != null) clipPath(area) {
                    drawPath(hatch, hatchInk, style = Stroke(.7.dp.toPx()))
                }
                if (zoneColor != null) {
                    for (i in 1 until points.size) {
                        val a = Offset(x(points[i - 1].first), y(points[i - 1].second))
                        val b = Offset(x(points[i].first), y(points[i].second))
                        drawLine(zoneColor(points[i].second), a, b, 2.2.dp.toPx(), cap = StrokeCap.Round)
                    }
                } else {
                    drawPath(line, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                if (dots && points.size <= 40) points.forEach { (a, b) ->
                    val p = Offset(x(a), y(b))
                    drawCircle(bg, 3.6.dp.toPx(), p)
                    drawCircle(color, 3.6.dp.toPx(), p, style = Stroke(1.6.dp.toPx()))
                }
            }
            if (mean != null) {
                val avg = mean
                val ay = y(avg)
                drawLine(color.copy(alpha = 0.8f), Offset(left, ay), Offset(left + w, ay), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                drawChartPill(measurer, avgLabel(yLabel(avg)), w * 0.06f, ay, color)
            }
            if (selected != points.lastIndex) {
                drawLine(color.copy(.35f), Offset(marker.x, top), Offset(marker.x, top + h), 1.dp.toPx())
            }
            if (marker.x <= left + w * reveal.value + 1f) {
                drawCircle(halo, radius, marker)
                drawCircle(if (history) Color.White else bg, if (history) 6.5.dp.toPx() else 5.5.dp.toPx(), marker)
                drawCircle(color, if (history) 4.5.dp.toPx() else 4.dp.toPx(), marker)
            }
        }
    })
}

/** Short muted line used for empty states inside cards, with a ring icon beside it. */
@Composable
internal fun EmptyCardRow(icon: ImageVector, color: Color, title: String, helper: String, art: Int? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (art != null) dev.watchtracker.ui.components.ObjectArt(art, 60.dp)
        else RingIcon(icon, color, size = 50.dp, progress = 0f)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
            Text(helper, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Pill-shaped choice used for small filters and toggles. */
@Composable
internal fun ChoicePill(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) =
    FilterChip(on, onClick, { Text(label, maxLines = 1) }, modifier)

/** Counts are recorded sessions, not a proxy for intensity. Dates outside the window stay unfilled. */
@Composable
internal fun TrainingOverview(
    strength: List<dev.watchtracker.domain.workout.StrengthSession>,
    cardio: CardioState,
    manual: List<dev.watchtracker.data.workout.ManualActivity>,
    onCardio: () -> Unit,
    preview: Boolean,
    days: List<dev.watchtracker.domain.DayMetrics>,
    onSession: (SummaryRow) -> Unit,
) {
    val zone = java.time.ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val start = today.minusDays(29)
    val rows = remember(strength, cardio.sessions, manual, zone) { summaryRows(strength, cardio.sessions, manual, zone) }
    val entries = remember(rows, start) { rows.filter { it.at.toLocalDate() in start..today }.groupBy { it.at.toLocalDate() } }
    val cumulative = remember(rows, start) { accumulated(rows, SummaryMetric.TIME, start, 30) }
    val previous = remember(rows, start) { accumulated(rows, SummaryMetric.TIME, start.minusDays(30), 30) }
    val summary = rememberSaveable { mutableStateOf(false) }
    val manualId = rememberSaveable { mutableStateOf<String?>(null) }
    manualId.value?.let { ManualActivitySheet(onDismiss = { manualId.value = null }, preview = preview, selectedId = it) }
    if (summary.value) ActivitySummarySheet(rows, today, { summary.value = false }, { summary.value = false; onSession(it) }, preview, firstSynced = days.minOfOrNull { it.date })
    val count = entries.values.sumOf { it.size }
    val minutes = (cumulative.lastOrNull()?.toLong() ?: 0L) / 60
    val needsCardio = cardio.missingPermissions.isNotEmpty() || cardio.error != null
    // Only compare with the month before when the watch was already syncing back then.
    val comparable = days.minOfOrNull { it.date }?.let { it <= start.minusDays(30) } == true && (previous.lastOrNull() ?: 0.0) > 0
    val gained = (((cumulative.lastOrNull() ?: 0.0) - (previous.lastOrNull() ?: 0.0)) / 60).toLong()
    TrainingMonth(rows, today) { row -> if (row.source == SummarySource.MANUAL) manualId.value = row.id else onSession(row) }
    Spacer(Modifier.height(10.dp))
    Column(
        Modifier.fillMaxWidth().softCard()
            .clickable(role = Role.Button) { if (needsCardio && count == 0) onCardio() else summary.value = true }.padding(16.dp),
    ) {
        CardHeading(androidx.compose.material.icons.Icons.Outlined.BarChart, "Activity summary") { dev.watchtracker.ui.components.CardArrow() }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                StatusText(when {
                    count > 0 -> "${minutes / 60}h ${minutes % 60}m"
                    cardio.loading -> "Syncing…"
                    else -> "No workouts"
                }, style = headingStyle(32.sp), color = Palette.textPrimary)
                Text(when {
                    needsCardio && count == 0 -> "Check cardio sync"
                    count > 0 -> "$count " + (if (count == 1) "activity" else "activities") + " on ${entries.size} " + if (entries.size == 1) "day" else "days"
                    else -> "No sessions logged"
                }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            if (count == 0) RingIcon(androidx.compose.material.icons.Icons.Outlined.FitnessCenter, FitInk.strength, size = 48.dp)
            else if (comparable && !cardio.loading) Column(horizontalAlignment = Alignment.End) {
                val more = gained >= 0
                Text((if (more) "+" else "−") + (abs(gained) / 60).let { h -> if (h > 0) "${h}h " else "" } + "${abs(gained) % 60}m",
                    style = headingStyle(17.sp), color = if (more) RangeInk.text(Standing.WITHIN, Better.HIGHER) else Palette.textPrimary)
                Text("vs month before", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
        }
        if (count > 0) {
            // The scale is in whole hours unless the whole month is shorter than that.
            SummaryGraph(cumulative, previous, Modifier.fillMaxWidth().height(150.dp).padding(top = 6.dp)) { seconds ->
                if (seconds == 0.0) "0" else if (seconds < 7200) "${(seconds / 60).toInt()}m" else String.format(Locale.US, "%.1fh", seconds / 3600).replace(".0h", "h")
            }
            Spacer(Modifier.fillMaxWidth().padding(top = 4.dp, end = 34.dp).height(7.dp).dayRuler(30))
            Row(Modifier.fillMaxWidth().padding(top = 3.dp, end = 34.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(start, start.plusDays(15), today).forEach {
                    Text(it.format(java.time.format.DateTimeFormatter.ofPattern("d MMM")), color = Palette.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (needsCardio) TextButton(onCardio) { Text("Check cardio sync") }
        }
    }
    Spacer(Modifier.height(10.dp))
    TrainingStrain(days, today)
}
