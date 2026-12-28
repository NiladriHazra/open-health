package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.RangeInk
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.RubberSegment
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.TrackChanges
import androidx.compose.ui.draw.rotate
import dev.watchtracker.ui.components.HrZoneColors
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.FavoriteBorder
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.CardioLoad
import dev.watchtracker.domain.DayContribution
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.LoadPoint
import dev.watchtracker.domain.LoadStatus
import dev.watchtracker.ui.components.LocalEnsureDays
import dev.watchtracker.ui.components.activityStyle
import dev.watchtracker.ui.components.drawChartPill
import dev.watchtracker.ui.components.chartPillWidth
import dev.watchtracker.ui.components.fadingEdges
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Cardio load: the Home card, its gauge and trend, and the full sheet.
// ---------------------------------------------------------------------------------------------

/** The load line wherever it's drawn. */
private val loadLine = Color(0xFF8B7CF6)

/** The optimal range: soft green, the same in both themes. */
private val optimal = Color(0xFF2BC48A)

/** The chronic (usual) load's pill. */
private val usualInk = Color(0xFF6E7787)

/** A status as text: its colour, deepened on light backgrounds so it stays readable. */
internal fun LoadStatus.ink(): Color = if (Palette.isDark) tint() else when (this) {
    LoadStatus.DETRAINING -> Color(0xFF1F84C6)
    LoadStatus.RECOVERY -> Color(0xFFC27512)
    LoadStatus.MAINTAINING -> Color(0xFF6D5CE6)
    LoadStatus.PRODUCTIVE -> Color(0xFF139A68)
    LoadStatus.OVERREACHING -> Color(0xFFD9502F)
}

private val optimalText get() = if (Palette.isDark) optimal else Color(0xFF139A68)

private val dayFmt = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)
private val shortFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** Max heart rate as the rest of the app works it out: the user's override, else from age and sex. */
@Composable
private fun rememberMaxHr(): Int? {
    val context = LocalContext.current
    return remember {
        runCatching {
            val sex = dev.watchtracker.data.ProfileStore(context).profile().sex
            dev.watchtracker.data.SettingsStore(context).settings().copy(sex = sex).maxHr
        }.getOrNull()
    }
}

/**
 * The Home card: the 7-day load big with its status word, change from last week and a 30-day
 * trend, a tick gauge with the optimal range lit and a knob at today's load, and one line on what
 * it means. Before a week of heart rate: one line with the days so far.
 */
@Composable
internal fun CardioLoadHomeCard(days: List<DayMetrics>, maxHr: Int?) {
    val series = remember(days) { CardioLoad.series(days) }
    val last = series.lastOrNull()
    var open by remember { mutableStateOf(false) }
    val shape = dev.watchtracker.ui.components.CardShape
    val tap = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxWidth()
            .then(if (last != null) Modifier.pressSquish(0.98f) else Modifier)
            .cardSurface(shape)
            .clickable(interactionSource = tap, indication = androidx.compose.material3.ripple(), enabled = last != null, role = Role.Button, onClickLabel = "Open cardio load") { open = true }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Cardio Load", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(
                    if (last != null) "Your last 7 days against your usual" else "Appears after a week of heart rate",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (last != null) {
                dev.watchtracker.ui.components.CardArrow()
            }
        }
        if (last == null) {
            Spacer(Modifier.height(14.dp))
            WeekProgress(CardioLoad.daysTracked(days))
            return@Column
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${last.load}",
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 46.sp, letterSpacing = (-1.2).sp),
                color = Palette.textPrimary,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(bottom = 7.dp)) {
                Text(last.status.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = last.status.ink(), maxLines = 1)
                Text(weekChangeText(CardioLoad.weekChange(series)), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 4.dp)) {
                LoadTrend(series.takeLast(30), Modifier.width(108.dp).height(42.dp))
                Spacer(Modifier.height(2.dp))
                Text("30 days", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
            }
        }
        Spacer(Modifier.height(10.dp))
        LoadGauge(last, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        LoadInsight(last)
    }
    if (open) CardioLoadSheet(series, days, maxHr ?: rememberMaxHr()) { open = false }
}

private fun weekChangeText(change: Int?): String = when {
    change == null -> "7-day load"
    change > 0 -> "Up $change from last week"
    change < 0 -> "Down ${-change} from last week"
    else -> "Same as last week"
}

/** Seven small capsules, one per day of heart rate so far, and the count. */
@Composable
private fun WeekProgress(have: Int) {
    val grow = rememberReveal()
    LaunchedEffect(have) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val ink = Palette.textPrimary
    val track = Palette.track
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(112.dp).height(6.dp)) {
            val n = CardioLoad.DAYS_NEEDED
            val gap = 4.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val o = Offset(i * (w + gap), 0f)
                drawRoundRect(track, o, Size(w, size.height), CornerRadius(size.height / 2))
                val t = ((grow.value * (n + 2)) - i).coerceIn(0f, 1f)
                if (i < have) drawRoundRect(ink, o, Size(w * t, size.height), CornerRadius(size.height / 2))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)) { append("$have of ${CardioLoad.DAYS_NEEDED} days") }
                append(" of heart rate so far")
            },
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * "3 against your usual 1 to 2: a big jump, keep today easy". [level] 1 and 2 are shorter forms
 * for when it won't fit on one line; both keep the advice.
 */
private fun insight(p: LoadPoint, level: Int): AnnotatedString = buildAnnotatedString {
    val key = SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.accent)
    withStyle(key) { append("${p.load}") }
    append(if (level == 0) " against your usual " else " vs usual ")
    withStyle(key) { append("${p.low} to ${p.high}") }
    val (full, mid, short) = when (p.status) {
        LoadStatus.OVERREACHING -> Triple("a big jump, keep today easy", "keep today easy", "go easy")
        LoadStatus.PRODUCTIVE -> Triple("a steady build, fitness is rising", "fitness is rising", "building")
        LoadStatus.MAINTAINING -> Triple("right on track, fitness holds", "fitness holds", "steady")
        LoadStatus.RECOVERY -> Triple("a lighter stretch to recharge", "a lighter stretch", "lighter")
        LoadStatus.DETRAINING -> Triple("well under, an easy session helps", "add an easy session", "add a session")
    }
    append(": ")
    append(when (level) { 0 -> full; 1 -> mid; else -> short })
}

@Composable
private fun LoadInsight(p: LoadPoint) {
    var level by remember(p) { mutableIntStateOf(0) }
    Text(
        insight(p, level),
        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (it.hasVisualOverflow && level < 2) level++ },
    )
}

/** 1, 2, 2.5 or 5 times a power of ten, the nearest at or above [raw]. */
private fun niceStep(raw: Double): Double {
    if (raw <= 0) return 1.0
    val mag = Math.pow(10.0, floor(kotlin.math.log10(raw)))
    val n = raw / mag
    return mag * when { n <= 1 -> 1.0; n <= 2 -> 2.0; n <= 2.5 -> 2.5; n <= 5 -> 5.0; else -> 10.0 }
}

/**
 * Where the 7-day load sits: a row of small rounded ticks from 0 up, the optimal range lit green
 * with its numbers beneath, and a knob in the status colour that springs to the load.
 */
@Composable
private fun LoadGauge(p: LoadPoint, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val lowV = p.chronic * CardioLoad.OPTIMAL_LOW
    val highV = (p.chronic * CardioLoad.OPTIMAL_HIGH).coerceAtLeast(1.0)
    val top = maxOf(p.chronic * 2.0, p.load * 1.15, highV * 1.45, 4.0)
    val hi = ceil(top / niceStep(top / 4)) * niceStep(top / 4)
    val pos = dev.watchtracker.ui.components.rememberTravel(p.load.toFloat(), ((lowV + highV) / 2).toFloat())
    val grow = rememberReveal()
    LaunchedEffect(p.load) { pos.animateTo(p.load.toFloat(), spring(dampingRatio = 0.62f, stiffness = 110f)) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val track = Palette.track
    val dark = Palette.isDark
    val ring = p.status.tint()
    val endStyle = TextStyle(fontSize = 11.sp, color = Palette.textMuted)
    val bandStyle = TextStyle(fontSize = 12.sp, color = Palette.textSecondary, fontWeight = FontWeight.SemiBold)
    val optStyle = TextStyle(fontSize = 11.sp, color = optimalText, fontWeight = FontWeight.Medium)
    Canvas(modifier.height(52.dp)) {
        val knobR = 10.dp.toPx()
        val left = knobR
        val right = size.width - knobR
        fun x(v: Double) = left + ((v / hi).coerceIn(0.0, 1.0)).toFloat() * (right - left)
        val tickTop = 4.dp.toPx()
        val tickH = 18.dp.toPx()
        val n = ((right - left) / 6.dp.toPx()).toInt().coerceAtLeast(12)
        for (i in 0..n) {
            val v = hi * i / n
            val tx = left + (right - left) * i / n
            val inBand = v >= lowV && v <= highV
            val c = if (inBand) optimal.copy(alpha = (0.35f + 0.6f * grow.value)) else track
            val major = i % 5 == 0
            val h = if (major || inBand) tickH else tickH * 0.72f
            drawRoundRect(c, Offset(tx - 1.5.dp.toPx(), tickTop + (tickH - h) / 2), Size(3.dp.toPx(), h), CornerRadius(1.5.dp.toPx()))
        }
        // Labels under the ticks: 0, the band's ends with "Optimal" between when there's room, the top.
        val ly = tickTop + tickH + 7.dp.toPx()
        val lo = measurer.measure("${p.low}", bandStyle)
        val hiT = measurer.measure("${p.high}", bandStyle)
        val loX = (x(lowV) - lo.size.width / 2).coerceIn(0f, size.width - lo.size.width)
        val hiX = maxOf(x(highV) - hiT.size.width / 2, loX + lo.size.width + 4.dp.toPx()).coerceAtMost(size.width - hiT.size.width)
        val zero = measurer.measure("0", endStyle)
        if (zero.size.width + 6.dp.toPx() < loX) drawText(zero, topLeft = Offset(0f, ly))
        val end = measurer.measure("${hi.roundToInt()}", endStyle)
        if (hiX + hiT.size.width + 6.dp.toPx() < size.width - end.size.width) drawText(end, topLeft = Offset(size.width - end.size.width, ly))
        drawText(lo, topLeft = Offset(loX, ly))
        drawText(hiT, topLeft = Offset(hiX, ly))
        val opt = measurer.measure("Optimal", optStyle)
        val room = hiX - (loX + lo.size.width)
        if (room > opt.size.width + 10.dp.toPx()) {
            drawText(opt, topLeft = Offset((loX + lo.size.width + hiX) / 2 - opt.size.width / 2, ly + 0.5.dp.toPx()))
        }
        // Knob: soft shadow, white face, the status ring and a small centre.
        val c = Offset(x(pos.value.toDouble()), tickTop + tickH / 2)
        drawCircle(Color.Black.copy(alpha = if (dark) 0.40f else 0.14f), knobR, c + Offset(0f, 1.5.dp.toPx()))
        drawCircle(if (dark) Color(0xFFF4F5F7) else Color.White, knobR, c)
        drawCircle(ring, knobR - 1.4.dp.toPx(), c, style = Stroke(2.8.dp.toPx()))
        drawCircle(ring, 2.4.dp.toPx(), c)
    }
}

/** A smooth curve through the points (horizontal-tangent cubics, no overshoot). */
private fun smooth(pts: List<Offset>, into: Path = Path(), move: Boolean = true): Path = into.apply {
    if (pts.isEmpty()) return@apply
    if (move) moveTo(pts[0].x, pts[0].y) else lineTo(pts[0].x, pts[0].y)
    for (k in 1 until pts.size) {
        val a = pts[k - 1]
        val b = pts[k]
        val m = (a.x + b.x) / 2
        cubicTo(m, a.y, m, b.y, b.x, b.y)
    }
}

/** The card's 30-day trend: the optimal range as a soft band, the load as a smooth line, today's dot. */
@Composable
private fun LoadTrend(pts: List<LoadPoint>, modifier: Modifier) {
    val reveal = rememberReveal()
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val surface = Palette.surface
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val pad = 5.dp.toPx()
        val hi = (pts.maxOf { maxOf(it.chronic * CardioLoad.OPTIMAL_HIGH, it.load.toDouble()) } * 1.12).coerceAtLeast(1.0)
        fun x(i: Int) = pad + (size.width - pad * 2) * i / (pts.size - 1)
        fun y(v: Double) = (size.height - pad) - (v / hi).toFloat() * (size.height - pad * 2)
        val upper = pts.indices.map { Offset(x(it), y(it.let { i -> pts[i].chronic * CardioLoad.OPTIMAL_HIGH })) }
        val lower = pts.indices.reversed().map { Offset(x(it), y(pts[it].chronic * CardioLoad.OPTIMAL_LOW)) }
        val band = smooth(lower, smooth(upper), move = false).apply { close() }
        drawPath(band, optimal.copy(alpha = 0.16f))
        val line = pts.indices.map { Offset(x(it), y(pts[it].load.toDouble())) }
        clipRect(right = size.width * reveal.value + pad) {
            drawPath(smooth(line), loadLine, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        val e = line.last()
        drawCircle(surface, 5.dp.toPx() * reveal.value, e)
        drawCircle(pts.last().status.tint(), 3.4.dp.toPx() * reveal.value, e)
    }
}

private enum class LoadSpan(val label: String, val days: Int) { M1("1M", 30), M3("3M", 90), M6("6M", 180), Y1("1Y", 365) }

/**
 * Everything about cardio load: the touched day's load, date and status; the chart (smooth line,
 * optimal band, dotted usual load, scrub with a pill); a range control; where the load sits; the
 * days and workouts that drove it; the five statuses; and how it's worked out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardioLoadSheet(series: List<LoadPoint>, days: List<DayMetrics>, maxHr: Int?, onDismiss: () -> Unit) {
    var span by remember { mutableIntStateOf(0) }
    val ensure = LocalEnsureDays.current
    LaunchedEffect(span) { ensure(LoadSpan.entries[span].days + 35) }
    val latest = series.lastOrNull() ?: return
    val pts = remember(series, span) {
        val from = latest.date.minusDays(LoadSpan.entries[span].days - 1L)
        series.filter { !it.date.isBefore(from) }
    }
    var scrub by remember(pts) { mutableStateOf<Int?>(null) }
    val shown = scrub?.let { pts.getOrNull(it) } ?: latest
    val drivers = remember(days, latest, maxHr) { CardioLoad.contributions(days, latest.date, maxHr) }
    val scroll = rememberScrollState()
    var info by remember { mutableStateOf(false) }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fadingEdges(scroll).verticalScroll(scroll).navigationBarsPadding().padding(bottom = 24.dp)) {
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                Text("Cardio Load", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
                GlassIconButton({ info = true }, Modifier.align(Alignment.CenterEnd)) { Icon(Icons.Outlined.Info, "About cardio load", Modifier.size(18.dp), tint = Palette.textPrimary) }
            }
            // Hero.
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("${shown.load}", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 48.sp, letterSpacing = (-1.2).sp), color = Palette.textPrimary)
                    Text(dayFmt.format(shown.date), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(shown.status.label, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = shown.status.ink())
                    Text(
                        buildAnnotatedString {
                            append("Optimal ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)) { append("${shown.low} to ${shown.high}") }
                        },
                        style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (pts.size >= 2) {
                LoadChart(pts, scrub, Modifier.padding(horizontal = 16.dp)) { scrub = it }
            } else {
                Text(
                    "The trend line starts once a second day syncs",
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surfaceHigh.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1,
                )
            }
            Spacer(Modifier.height(12.dp))
            SpanControl(span, Modifier.padding(horizontal = 16.dp)) { span = it }

            Spacer(Modifier.height(20.dp))
            SheetCard(Modifier.padding(horizontal = 16.dp)) {
                Text("Where it sits", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                Spacer(Modifier.height(10.dp))
                LoadGauge(shown, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                LoadInsight(shown)
            }

            Spacer(Modifier.height(24.dp))
            SectionHead("What drove it", "Your last 7 days, biggest first")
            Spacer(Modifier.height(10.dp))
            val shownDrivers = drivers.filter { it.load >= 1.0 }.take(5)
            if (shownDrivers.isEmpty()) {
                Text(
                    "No load in the last 7 days",
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.surfaceHigh.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1,
                )
            } else {
                val top = shownDrivers.maxOf { it.load }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    shownDrivers.forEachIndexed { i, c -> DayCard(c, top, biggest = i == 0) }
                }
            }

            Spacer(Modifier.height(20.dp))
            AboutRow(Modifier.padding(horizontal = 16.dp)) { info = true }
        }
    }
    if (info) CardioLoadInfoSheet(latest) { info = false }
}

@Composable
private fun SectionHead(title: String, sub: String?) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SheetCard(modifier: Modifier, vertical: androidx.compose.ui.unit.Dp = 16.dp, content: @Composable () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Column(
        modifier.fillMaxWidth()
            .cardSurface(shape)
            .padding(horizontal = 16.dp, vertical = vertical),
    ) { content() }
}

/** 1M, 3M, 6M, 1Y with a pill that slides to the chosen one. */
@Composable
private fun SpanControl(selected: Int, modifier: Modifier, onSelect: (Int) -> Unit) =
    RubberSegment(LoadSpan.entries.map { it.label }, selected, onSelect, modifier, height = 40.dp)

/**
 * The load over the chosen range: the optimal range softly filled, the usual (28-day) load as a
 * dotted line with its pill, the 7-day load as a smooth line with a fading fill, a thin status
 * strip, and a knob in the status colour. Drag or tap to read any day; a pill shows its date and
 * load, with a tick as it moves.
 */
@Composable
private fun LoadChart(pts: List<LoadPoint>, scrub: Int?, modifier: Modifier, onScrub: (Int?) -> Unit) {
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val reveal = remember(pts) { Animatable(0f) }
    LaunchedEffect(pts) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val axis = TextStyle(color = Palette.textMuted, fontSize = 11.sp)
    val surface = Palette.surface
    val ink = Palette.ink
    val dark = Palette.isDark
    val start = pts.first().date
    val total = ChronoUnit.DAYS.between(start, pts.last().date).coerceAtLeast(1).toFloat()
    val gutter = 40.dp
    var lastTick by remember { mutableIntStateOf(-1) }
    val current by androidx.compose.runtime.rememberUpdatedState(scrub)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(256.dp)
            .pointerInput(pts) {
                val g = gutter.toPx()
                val inset = 6.dp.toPx()
                fun nearest(x: Float): Int {
                    val w = size.width - g - inset * 2
                    return pts.indices.minBy { abs(inset + ChronoUnit.DAYS.between(start, pts[it].date) / total * w - x) }
                }
                detectHorizontalDragGestures(
                    onDragStart = { val i = nearest(it.x); lastTick = i; onScrub(i) },
                    onDragEnd = { onScrub(null) },
                    onDragCancel = { onScrub(null) },
                    onHorizontalDrag = { change, _ ->
                        val i = nearest(change.position.x)
                        if (i != lastTick) { lastTick = i; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        onScrub(i)
                    },
                )
            }
            .pointerInput(pts) {
                val g = gutter.toPx()
                val inset = 6.dp.toPx()
                detectTapGestures(onTap = { o ->
                    val w = size.width - g - inset * 2
                    val i = pts.indices.minBy { abs(inset + ChronoUnit.DAYS.between(start, pts[it].date) / total * w - o.x) }
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onScrub(if (current == i) null else i)
                })
            },
    ) {
        val plotR = size.width - gutter.toPx()
        val inset = 6.dp.toPx()
        val top = 34.dp.toPx()
        val bottom = size.height - 34.dp.toPx()
        val peak = pts.maxOf { maxOf(it.chronic * CardioLoad.OPTIMAL_HIGH, it.load.toDouble()) } * 1.12
        val step = niceStep(peak.coerceAtLeast(3.0) / 3)
        val hi = ceil(peak.coerceAtLeast(3.0) / step) * step
        fun x(d: LocalDate) = inset + ChronoUnit.DAYS.between(start, d) / total * (plotR - inset * 2)
        fun y(v: Double) = bottom - (v / hi).toFloat().coerceIn(0f, 1f) * (bottom - top)

        // Round numbers down the right with faint guides.
        generateSequence(0.0) { it + step }.takeWhile { it <= hi + 1e-9 }.forEach { g ->
            val t = measurer.measure("%,d".format(Locale.US, g.roundToInt()), axis)
            drawText(t, topLeft = Offset(plotR + 10.dp.toPx(), y(g) - t.size.height / 2))
            drawLine(ink.copy(alpha = if (g == 0.0) 0.10f else 0.05f), Offset(0f, y(g)), Offset(plotR, y(g)), 1.dp.toPx())
        }

        // Optimal range: a soft green band with faint edges.
        val upper = pts.map { Offset(x(it.date), y(it.chronic * CardioLoad.OPTIMAL_HIGH)) }
        val lower = pts.reversed().map { Offset(x(it.date), y(it.chronic * CardioLoad.OPTIMAL_LOW)) }
        val band = smooth(lower, smooth(upper), move = false).apply { close() }
        drawPath(band, optimal.copy(alpha = if (dark) 0.13f else 0.12f))
        drawPath(smooth(upper), optimal.copy(alpha = 0.35f), style = Stroke(1.dp.toPx()))
        drawPath(smooth(lower.reversed()), optimal.copy(alpha = 0.35f), style = Stroke(1.dp.toPx()))

        // Usual load: a fine dotted line.
        val usual = pts.map { Offset(x(it.date), y(it.chronic)) }
        drawPath(smooth(usual), ink.copy(alpha = 0.38f), style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.5.dp.toPx()))))

        // 7-day load: smooth line drawing itself in, a fading fill beneath.
        val line = pts.map { Offset(x(it.date), y(it.load.toDouble())) }
        clipRect(right = inset + (plotR - inset) * reveal.value + 8.dp.toPx()) {
            val path = smooth(line)
            val area = Path().apply { addPath(path); lineTo(line.last().x, bottom); lineTo(line.first().x, bottom); close() }
            drawPath(area, Brush.verticalGradient(listOf(loadLine.copy(alpha = 0.22f), loadLine.copy(alpha = 0f)), startY = line.minOf { it.y }, endY = bottom))
            drawPath(path, loadLine, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (pts.size <= 31) line.forEachIndexed { k, o ->
                if (k == (scrub ?: pts.lastIndex)) return@forEachIndexed
                drawCircle(surface, 3.2.dp.toPx(), o)
                drawCircle(loadLine, 3.2.dp.toPx(), o, style = Stroke(1.5.dp.toPx()))
            }
        }

        // Usual pill where the line is furthest from it, on the latest usual value.
        val uy = usual.last().y
        val label = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.82f), fontWeight = FontWeight.Medium)) { append("Usual ") }
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append("${pts.last().chronic.roundToInt()}") }
        }
        val pw = chartPillWidth(measurer, label)
        val px = (1..8).map { k -> plotR * k / 10f - pw / 2 }.filter { it >= 0f && it + pw <= plotR }.maxByOrNull { left ->
            line.filter { it.x in (left - 8.dp.toPx())..(left + pw + 8.dp.toPx()) }.minOfOrNull { abs(it.y - uy) } ?: Float.MAX_VALUE
        } ?: (plotR / 2 - pw / 2)
        if (scrub == null) drawChartPill(measurer, label, px, uy.coerceIn(top, bottom), usualInk)

        // Status strip: a thin capsule per day in its status colour.
        val stripY = bottom + 6.dp.toPx()
        val seg = ((plotR - inset * 2) / (total + 1) - 1.5.dp.toPx()).coerceAtLeast(1.2.dp.toPx())
        pts.forEach { p ->
            drawRoundRect(p.status.tint().copy(alpha = 0.75f), Offset(x(p.date) - seg / 2, stripY), Size(seg, 3.dp.toPx()), CornerRadius(1.5.dp.toPx()))
        }

        // Dates along the bottom.
        val n = if (total < 4) total.toInt() else 4
        for (i in 0..n) {
            val d = start.plusDays((total * i / n.coerceAtLeast(1)).roundToInt().toLong())
            val t = measurer.measure(shortFmt.format(d), axis)
            drawText(t, topLeft = Offset((x(d) - t.size.width / 2).coerceIn(0f, plotR - t.size.width), stripY + 9.dp.toPx()))
        }

        // Focus: dotted scrub line, the knob in the status colour, and the date and load in a pill.
        val fi = scrub ?: pts.lastIndex
        val f = line[fi]
        val tint = pts[fi].status.tint()
        if (scrub != null) {
            drawLine(ink.copy(alpha = 0.45f), Offset(f.x, top - 6.dp.toPx()), Offset(f.x, bottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            drawCircle(tint.copy(alpha = 0.22f), 13.dp.toPx(), f)
        }
        drawCircle(Color.Black.copy(alpha = if (dark) 0.35f else 0.12f), 7.5.dp.toPx(), f.copy(y = f.y + 1.5.dp.toPx()))
        drawCircle(Color.White, 7.5.dp.toPx(), f)
        drawCircle(tint, 5.dp.toPx(), f)
        if (scrub != null) {
            val tip = buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)) { append(shortFmt.format(pts[fi].date) + "  ") }
                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append("${pts[fi].load}") }
            }
            val tw = chartPillWidth(measurer, tip)
            drawChartPill(measurer, tip, (f.x - tw / 2).coerceIn(0f, size.width - tw), 13.dp.toPx(), tint)
        }
    }
}

/**
 * One day of the last week as a card: its name and date, the load it added in bold, a bar as
 * long as its share (the week's biggest day runs full width) split by heart-rate zone, and chips
 * for its workouts and the rest of the day. Tap for minutes in each zone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayCard(c: DayContribution, top: Double, biggest: Boolean) {
    var open by remember(c.date) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f), label = "chev")
    val shape = dev.watchtracker.ui.components.CardShape
    val today = LocalDate.now()
    val dayName = when (c.date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> c.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.US)
    }
    Column(
        Modifier.fillMaxWidth()
            .pressSquish(0.985f)
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = if (open) "Hide zone minutes" else "Show zone minutes") { open = !open }
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dayName, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
                    if (biggest) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Biggest day",
                            Modifier.clip(RoundedCornerShape(50)).background(loadLine.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (Palette.isDark) Color(0xFFB3A8FA) else Color(0xFF6D5CE6), maxLines = 1,
                        )
                    }
                }
                Text(
                    "${shortFmt.format(c.date)}, ${(c.share * 100).roundToInt()}% of your week",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1,
                )
            }
            Text("+${c.load.roundToInt()}", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp).rotate(turn), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(12.dp))
        ZoneMixBar(c, (c.load / top).toFloat(), Modifier.fillMaxWidth().height(10.dp))
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            c.workouts.forEach { w ->
                val style = activityStyle(w.workout.title ?: w.workout.type)
                LoadChip(style.icon, style.color, "${style.label} ${minutes(w.workout.duration)}", w.load, muted = false)
            }
            if (c.rest >= 0.5) {
                LoadChip(Icons.Outlined.FavoriteBorder, Palette.textMuted, if (c.workouts.isEmpty()) "Everyday movement" else "Rest of the day", c.rest, muted = true)
            }
        }
        AnimatedVisibility(open, enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            ZoneMinutes(c.zoneMinutes)
        }
    }
}

/** The day's bar: its length against the biggest day, split by how much each zone added. */
@Composable
private fun ZoneMixBar(c: DayContribution, fraction: Float, modifier: Modifier) {
    val grow = rememberReveal()
    LaunchedEffect(c.date) { grow.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val track = Palette.track
    Canvas(modifier) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, Offset.Zero, size, r)
        val full = size.width * fraction.coerceIn(0f, 1f) * grow.value
        if (full <= 0f) return@Canvas
        val weights = c.zoneMinutes.take(5).mapIndexed { i, m -> m * (i + 1) }
        val sum = weights.sum().takeIf { it > 0 } ?: return@Canvas
        val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, full, size.height, r)) }
        clipPath(clip) {
            var x = 0f
            val gap = 2.dp.toPx()
            weights.forEachIndexed { i, w ->
                if (w <= 0) return@forEachIndexed
                val wpx = (full * (w / sum)).toFloat()
                drawRect(HrZoneColors[i], Offset(x, 0f), Size((wpx - gap).coerceAtLeast(1f), size.height))
                x += wpx
            }
        }
    }
}

/** A workout (or the rest of the day) and what it added. */
@Composable
private fun LoadChip(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, label: String, load: Double, muted: Boolean) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape)
            .then(if (muted) Modifier.border(1.dp, Palette.hairline.copy(alpha = 0.8f), shape) else Modifier.background(Palette.surfaceHigh))
            .padding(start = 8.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = tint)
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (muted) Palette.textSecondary else Palette.textPrimary, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text("+${load.roundToInt()}", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = if (muted) Palette.textSecondary else Palette.textPrimary)
    }
}

/** Minutes in each zone, a capsule of the zone's colour over each. */
@Composable
private fun ZoneMinutes(zones: List<Double>) {
    Column {
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            zones.take(5).forEachIndexed { i, m ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.width(22.dp).height(4.dp).clip(RoundedCornerShape(50)).background(HrZoneColors[i]))
                    Spacer(Modifier.height(6.dp))
                    Text("${m.roundToInt()} min", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1)
                    Text("Zone ${i + 1}", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
                }
            }
        }
    }
}

private fun minutes(d: Duration): String {
    val m = d.toMinutes().coerceAtLeast(1)
    return if (m >= 60) "${m / 60}h ${m % 60}m" else "$m min"
}

/** The way into the info sheet, at the foot of the main one. */
@Composable
private fun AboutRow(modifier: Modifier, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Row(
        modifier.fillMaxWidth().pressSquish(0.98f)
            .cardSurface(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = Palette.textPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("About cardio load", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text("The five statuses and how it's worked out", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Palette.textMuted)
    }
}

private fun LoadStatus.meaning(): String = when (this) {
    LoadStatus.DETRAINING -> "Well under your usual, fitness slowly fades"
    LoadStatus.RECOVERY -> "A lighter stretch, good after hard weeks"
    LoadStatus.MAINTAINING -> "In line with your usual, fitness holds"
    LoadStatus.PRODUCTIVE -> "A little above your usual, fitness builds"
    LoadStatus.OVERREACHING -> "Far above your usual, ease off to stay well"
}

private fun LoadStatus.range(): String {
    val (from, until) = CardioLoad.bounds(this)
    fun pct(r: Double) = (r * 100).roundToInt()
    return when {
        from == null -> "Under ${pct(until!!)}%"
        until == null -> "Over ${pct(from)}%"
        else -> "${pct(from)} to ${pct(until)}%"
    }
}

/** The statuses as a scale with today marked, each status in a line, then the three steps behind the number. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardioLoadInfoSheet(now: LoadPoint, onDismiss: () -> Unit) {
    val scroll = rememberScrollState()
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fadingEdges(scroll).verticalScroll(scroll).navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text("About cardio load", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp), color = Palette.textPrimary)
                Text("Your 7-day load against your 4-week usual", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(16.dp))
            SheetCard(Modifier) {
                StatusScale(now, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            SheetCard(Modifier, vertical = 4.dp) {
                LoadStatus.entries.forEachIndexed { i, s ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(s.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = s.ink())
                                if (s == now.status) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        "Now",
                                        Modifier.clip(RoundedCornerShape(50)).border(1.dp, Palette.hairline, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary,
                                    )
                                }
                            }
                            Text(s.meaning(), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(s.range(), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            Text("How it's worked out", Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            SheetCard(Modifier) {
                StepRow(Icons.Outlined.MonitorHeart, "Each day", "harder zones count up to 5x")
                Spacer(Modifier.height(12.dp))
                StepRow(Icons.Outlined.Timeline, "Load", "blends 7 days, recent ones count most")
                Spacer(Modifier.height(12.dp))
                StepRow(Icons.Outlined.TrackChanges, "Optimal", "80% to 130% of your 4-week usual")
            }
        }
    }
}

/**
 * The five statuses as one segmented capsule along the 7-day to 4-week ratio, today's segment
 * full colour and the rest soft, a knob at today's ratio with its percentage above, and the
 * boundaries beneath.
 */
@Composable
private fun StatusScale(now: LoadPoint, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val lo = 0.3
    val hi = 1.9
    val pos = remember { Animatable(1f) }
    LaunchedEffect(now.ratio) { pos.animateTo(now.ratio.toFloat(), spring(dampingRatio = 0.62f, stiffness = 110f)) }
    val dark = Palette.isDark
    val edge = TextStyle(fontSize = 11.sp, color = Palette.textMuted)
    val nowStyle = TextStyle(fontSize = 12.sp, color = now.status.ink(), fontWeight = FontWeight.SemiBold)
    Canvas(modifier.height(58.dp)) {
        val knobR = 10.dp.toPx()
        val left = knobR
        val right = size.width - knobR
        fun x(r: Double) = left + ((r - lo) / (hi - lo)).coerceIn(0.0, 1.0).toFloat() * (right - left)
        val barTop = 24.dp.toPx()
        val barH = 12.dp.toPx()
        val gap = 3.dp.toPx()
        LoadStatus.entries.forEach { s ->
            val (from, until) = CardioLoad.bounds(s)
            val x0 = if (from == null) 0f else x(from) + gap / 2
            val x1 = if (until == null) size.width else x(until) - gap / 2
            val on = s == now.status
            drawRoundRect(s.tint().copy(alpha = if (on) 1f else 0.30f), Offset(x0, barTop), Size(x1 - x0, barH), CornerRadius(barH / 2))
        }
        listOf(0.6, 0.8, 1.1, 1.5).forEach { b ->
            val t = measurer.measure("${(b * 100).roundToInt()}%", edge)
            drawText(t, topLeft = Offset(x(b) - t.size.width / 2, barTop + barH + 8.dp.toPx()))
        }
        val c = Offset(x(pos.value.toDouble()), barTop + barH / 2)
        val label = measurer.measure("Now ${(now.ratio * 100).roundToInt()}%", nowStyle)
        drawText(label, topLeft = Offset((c.x - label.size.width / 2).coerceIn(0f, size.width - label.size.width), 0f))
        drawCircle(Color.Black.copy(alpha = if (dark) 0.40f else 0.14f), knobR, c + Offset(0f, 1.5.dp.toPx()))
        drawCircle(if (dark) Color(0xFFF4F5F7) else Color.White, knobR, c)
        drawCircle(now.status.tint(), knobR - 1.4.dp.toPx(), c, style = Stroke(2.8.dp.toPx()))
        drawCircle(now.status.tint(), 2.4.dp.toPx(), c)
    }
}

@Composable
private fun StepRow(icon: androidx.compose.ui.graphics.vector.ImageVector, lead: String, body: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Palette.surfaceHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = Palette.textPrimary)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)) { append(lead) }
                append(" ")
                append(body)
            },
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
