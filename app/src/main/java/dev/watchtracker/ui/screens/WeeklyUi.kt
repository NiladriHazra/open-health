package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Timer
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.RecoveryZone
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.ui.components.ChartNote
import dev.watchtracker.ui.components.activityStyle
import dev.watchtracker.ui.components.chartPillWidth
import dev.watchtracker.ui.components.drawChartPill
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// The numbers behind the weekly report. Pure, so they're unit tested.
// ---------------------------------------------------------------------------------------------

/** Which way is good for a metric; strain is neither, more just means a bigger week. */
internal enum class Better { HIGHER, LOWER, NEITHER }

/** A metric the weekly report compares, with how to read it from a day and how to write it. */
internal enum class WeekMetric(val label: String, val better: Better, val total: Boolean = false) {
    RECOVERY("Recovery", Better.HIGHER),
    STRAIN("Strain", Better.NEITHER),
    SLEEP("Sleep", Better.HIGHER),
    RESTING_HR("Resting HR", Better.LOWER),
    HRV("HRV", Better.HIGHER),
    STEPS("Steps", Better.HIGHER),
    WORKOUTS("Workouts", Better.HIGHER, total = true),
    STRESS("Stress", Better.LOWER),
    CALORIES("Active calories", Better.HIGHER);

    fun pick(d: DayMetrics): Double? = when (this) {
        RECOVERY -> d.recovery?.toDouble()
        STRAIN -> d.strain
        SLEEP -> d.sleep?.asleep?.toMinutes()?.div(60.0)
        RESTING_HR -> d.restingHr?.toDouble()
        HRV -> d.hrv
        STEPS -> d.steps?.toDouble()
        WORKOUTS -> d.workouts.size.toDouble()
        STRESS -> d.stress?.average
        CALORIES -> d.activeKcal
    }

    /** Unit written after the number; "%" sits tight, words get a space. */
    val unit: String get() = when (this) {
        RECOVERY -> "%"
        RESTING_HR -> "bpm"
        HRV -> "ms"
        CALORIES -> "kcal"
        else -> ""
    }

    /** The number alone, as it reads in a big heading. */
    fun number(v: Double): String = when (this) {
        SLEEP -> hoursMinutes(v * 60)
        STRAIN, STRESS -> "%.1f".format(Locale.US, v)
        STEPS, CALORIES -> "%,d".format(Locale.US, v.roundToInt())
        WORKOUTS -> if (abs(v - v.roundToInt()) < 0.05) "${v.roundToInt()}" else "%.1f".format(Locale.US, v)
        else -> "${v.roundToInt()}"
    }

    /** Number and unit together: 64%, 52 bpm, 7h 12m. */
    fun full(v: Double): String = when (unit) {
        "" -> number(v)
        "%" -> number(v) + "%"
        else -> number(v) + " " + unit
    }

    /** A signed change: +6%, -2 bpm, +25m, +1.2k. */
    fun delta(d: Double): String {
        val sign = if (d < 0) "-" else "+"
        val a = abs(d)
        val body = when (this) {
            SLEEP -> hoursMinutes(a * 60)
            STEPS -> if (a >= 1000) "%.1fk".format(Locale.US, a / 1000) else "${a.roundToInt()}"
            else -> full(a)
        }
        return sign + body
    }

    /** The smallest change worth calling a change. */
    val same: Double get() = when (this) {
        RECOVERY, RESTING_HR, HRV -> 1.0
        STRAIN -> 0.1
        SLEEP -> 5 / 60.0
        STEPS -> 100.0
        WORKOUTS -> 0.5
        STRESS -> 0.05
        CALORIES -> 10.0
    }
}

/** 45m, 7h 12m, 1h 05m. */
internal fun hoursMinutes(minutes: Double): String {
    val m = minutes.roundToInt()
    return if (m < 60) "${m}m" else "${m / 60}h %02dm".format(Locale.US, m % 60)
}

internal object WeekMath {
    /** The seven dates ending [end], [weeksBack] weeks earlier, oldest first. */
    fun dates(end: LocalDate, weeksBack: Int = 0): List<LocalDate> = (6 downTo 0).map { end.minusDays(it + 7L * weeksBack) }

    /** One value per date; null where there's no day or the day has no reading. */
    fun series(days: List<DayMetrics>, dates: List<LocalDate>, pick: (DayMetrics) -> Double?): List<Double?> {
        val byDate = days.associateBy { it.date }
        return dates.map { d -> byDate[d]?.let(pick) }
    }

    /** The week in one number: the average of the days with a reading, or their sum for totals. */
    fun summary(values: List<Double?>, total: Boolean = false): Double? {
        val have = values.filterNotNull()
        if (have.isEmpty()) return null
        return if (total) have.sum() else have.average()
    }

    enum class Verdict { BETTER, WORSE, SAME, CHANGED }

    /** Whether this week beat the last, for the metric's direction; null without both weeks. */
    fun verdict(metric: WeekMetric, now: Double?, before: Double?): Verdict? {
        if (now == null || before == null) return null
        val d = now - before
        if (abs(d) < metric.same) return Verdict.SAME
        return when (metric.better) {
            Better.NEITHER -> Verdict.CHANGED
            Better.HIGHER -> if (d > 0) Verdict.BETTER else Verdict.WORSE
            Better.LOWER -> if (d < 0) Verdict.BETTER else Verdict.WORSE
        }
    }

    /** Nights at or above [share] of the sleep needed, out of nights recorded. */
    fun nightsMet(days: List<DayMetrics>, dates: List<LocalDate>, share: Double = 0.95): Pair<Int, Int> {
        val nights = days.filter { it.date in dates }.mapNotNull { it.sleep }
        return nights.count { it.need.toMinutes() > 0 && it.asleep.toMinutes() >= it.need.toMinutes() * share } to nights.size
    }
}

// ---------------------------------------------------------------------------------------------
// Colours, icons and words.
// ---------------------------------------------------------------------------------------------

internal object WeekInk {
    /** Change for the better: green, deeper on a light background so it reads as text. */
    val better: Color get() = if (Palette.isDark) Color(0xFF3FCB93) else Color(0xFF1F8A63)
    /** Change for the worse: amber, deeper on light. */
    val worse: Color get() = if (Palette.isDark) Color(0xFFF2A33A) else Color(0xFFB86E12)

    fun of(v: WeekMath.Verdict?): Color = when (v) {
        WeekMath.Verdict.BETTER -> better
        WeekMath.Verdict.WORSE -> worse
        WeekMath.Verdict.CHANGED -> Palette.accent
        else -> Palette.textSecondary
    }

    /** Recovery zone colours for words, legible in both themes. */
    fun zoneText(z: RecoveryZone): Color = if (Palette.isDark) zone(z) else when (z) {
        RecoveryZone.GREEN -> Color(0xFF1F8A63)
        RecoveryZone.YELLOW -> Color(0xFFA27718)
        RecoveryZone.RED -> Color(0xFFB2452F)
    }

    fun zone(z: RecoveryZone): Color = when (z) {
        RecoveryZone.GREEN -> Palette.good
        RecoveryZone.YELLOW -> Palette.warning
        RecoveryZone.RED -> Palette.critical
    }

    /** Strain by how hard the day was, lighter blue for easy days and deeper as it climbs. */
    fun strain(v: Double): Color = when {
        v < 10 -> Color(0xFF7FA8EE)
        v < 14 -> Color(0xFF4A86E6)
        v < 18 -> Palette.strain
        else -> Color(0xFF2A5BC0)
    }

    fun strainWord(v: Double): String = when {
        v < 10 -> "light"
        v < 14 -> "moderate"
        v < 18 -> "high"
        else -> "all out"
    }

    /** The metric's own colour, for icons, sparklines and its bars. */
    fun metric(m: WeekMetric): Color = when (m) {
        WeekMetric.RECOVERY -> Palette.recovery
        WeekMetric.STRAIN, WeekMetric.WORKOUTS -> Palette.strain
        WeekMetric.SLEEP -> sleepAccent
        WeekMetric.RESTING_HR -> Color(0xFFE5675A)
        WeekMetric.HRV -> Color(0xFF2FA88A)
        WeekMetric.STEPS -> Color(0xFF4FA3E0)
        WeekMetric.STRESS -> Color(0xFF2E8C6B)
        WeekMetric.CALORIES -> Color(0xFFE08A3C)
    }

    /** A day's bar colour: recovery by zone, strain by intensity, sleep by whether it met the need. */
    fun bar(m: WeekMetric, v: Double, need: Double? = null): Color = when (m) {
        WeekMetric.RECOVERY -> Palette.recovery(v.roundToInt())
        WeekMetric.STRAIN -> strain(v)
        WeekMetric.SLEEP -> if (need != null && need > 0 && v < need * 0.85) worse else sleepAccent
        else -> metric(m)
    }
}

internal fun WeekMetric.icon(): ImageVector = when (this) {
    WeekMetric.RECOVERY -> Icons.Outlined.BatteryChargingFull
    WeekMetric.STRAIN -> Icons.Outlined.Bolt
    WeekMetric.SLEEP -> Icons.Outlined.Bedtime
    WeekMetric.RESTING_HR -> Icons.Outlined.FavoriteBorder
    WeekMetric.HRV -> Icons.Outlined.MonitorHeart
    WeekMetric.STEPS -> Icons.AutoMirrored.Outlined.DirectionsWalk
    WeekMetric.WORKOUTS -> Icons.Outlined.FitnessCenter
    WeekMetric.STRESS -> Icons.Outlined.Spa
    WeekMetric.CALORIES -> Icons.Outlined.LocalFireDepartment
}

/** A screen's name as the app writes it. */
internal fun Detail.title(): String = when (this) {
    Detail.RECOVERY -> "Recovery"
    Detail.STRAIN -> "Strain"
    Detail.SLEEP -> "Sleep"
    Detail.STRESS -> "Stress"
    Detail.HEALTH -> "Health"
    Detail.WEEKLY -> "Weekly report"
    Detail.BODY -> "Body"
    Detail.ENERGY -> "Energy"
    Detail.ACTIVITIES -> "Activities"
}

/** The screen that shows a metric for one day. */
internal fun WeekMetric.detail(): Detail = when (this) {
    WeekMetric.RECOVERY, WeekMetric.RESTING_HR, WeekMetric.HRV -> Detail.RECOVERY
    WeekMetric.STRAIN, WeekMetric.STEPS, WeekMetric.CALORIES -> Detail.STRAIN
    WeekMetric.SLEEP -> Detail.SLEEP
    WeekMetric.WORKOUTS -> Detail.ACTIVITIES
    WeekMetric.STRESS -> Detail.STRESS
}

internal fun dev.watchtracker.domain.WeeklyBrief.Metric.week(): WeekMetric = when (this) {
    dev.watchtracker.domain.WeeklyBrief.Metric.SLEEP -> WeekMetric.SLEEP
    dev.watchtracker.domain.WeeklyBrief.Metric.RECOVERY -> WeekMetric.RECOVERY
    dev.watchtracker.domain.WeeklyBrief.Metric.HRV -> WeekMetric.HRV
    dev.watchtracker.domain.WeeklyBrief.Metric.RESTING_HR -> WeekMetric.RESTING_HR
    dev.watchtracker.domain.WeeklyBrief.Metric.STEPS -> WeekMetric.STEPS
    dev.watchtracker.domain.WeeklyBrief.Metric.STRESS -> WeekMetric.STRESS
    dev.watchtracker.domain.WeeklyBrief.Metric.CALORIES -> WeekMetric.CALORIES
    dev.watchtracker.domain.WeeklyBrief.Metric.STRAIN -> WeekMetric.STRAIN
}

internal val weekDay: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val shortDay = DateTimeFormatter.ofPattern("EEE", Locale.US)
private val longDay = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

/** Oct 3 to 9, or Sep 29 to Oct 5 across a month. */
internal fun weekRange(from: LocalDate, to: LocalDate): String =
    if (from.month == to.month) "${from.format(monthDay)} to ${to.dayOfMonth}" else "${from.format(monthDay)} to ${to.format(monthDay)}"

/** Text with the given parts bold in [ink]; the rest plain. */
private fun lit(vararg parts: Pair<String, Boolean>, ink: Color): AnnotatedString = buildAnnotatedString {
    parts.forEach { (text, bold) -> if (bold) withStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold)) { append(text) } else append(text) }
}

/** A chart pill's text: the first part lighter, the second bold, both white. */
private fun pill(lead: String, value: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.82f), fontWeight = FontWeight.Medium)) { append(lead) }
    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(value) }
}

private val big = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 40.sp, letterSpacing = (-1).sp)

// ---------------------------------------------------------------------------------------------
// Header.
// ---------------------------------------------------------------------------------------------

/** The week's dates large, and what the screen compares, in one line. */
@Composable
internal fun WeekHeader(from: LocalDate, to: LocalDate) {
    val ensure = dev.watchtracker.ui.components.LocalEnsureDays.current
    // Last week is compared too, so make sure both weeks are loaded.
    LaunchedEffect(to) { ensure((java.time.temporal.ChronoUnit.DAYS.between(to, LocalDate.now()).coerceAtLeast(0) + 15).toInt()) }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp)) {
        Text(weekRange(from, to), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp, letterSpacing = (-0.4).sp), color = Palette.textPrimary)
        Text("Seven days against the week before", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A section title between cards, with an optional one-line note. */
@Composable
internal fun WeekTitle(text: String, note: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------------------------------------
// This week against last week: tappable tiles.
// ---------------------------------------------------------------------------------------------

/** The metrics worth a tile, in order, that have readings this week; at most six. */
internal fun compareMetrics(days: List<DayMetrics>, end: LocalDate): List<WeekMetric> {
    val now = WeekMath.dates(end)
    val before = WeekMath.dates(end, 1)
    return listOf(WeekMetric.RECOVERY, WeekMetric.STRAIN, WeekMetric.SLEEP, WeekMetric.RESTING_HR, WeekMetric.STEPS, WeekMetric.WORKOUTS, WeekMetric.HRV)
        .filter { m ->
            val values = WeekMath.series(days, now, m::pick)
            if (m == WeekMetric.WORKOUTS) (values.filterNotNull().sum() + WeekMath.series(days, before, m::pick).filterNotNull().sum()) > 0
            else values.any { it != null }
        }
        .take(6)
}

@Composable
internal fun WeekCompareGrid(days: List<DayMetrics>, end: LocalDate, metrics: List<WeekMetric>, onOpen: (WeekMetric) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        metrics.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { m -> CompareTile(m, days, end, Modifier.weight(1f).fillMaxHeight()) { onOpen(m) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CompareTile(m: WeekMetric, days: List<DayMetrics>, end: LocalDate, modifier: Modifier, onClick: () -> Unit) {
    val nowSeries = remember(days, end, m) { WeekMath.series(days, WeekMath.dates(end), m::pick) }
    val now = WeekMath.summary(nowSeries, m.total)
    val before = remember(days, end, m) { WeekMath.summary(WeekMath.series(days, WeekMath.dates(end, 1), m::pick), m.total) }
    val verdict = WeekMath.verdict(m, now, before)
    val ink = WeekInk.metric(m)
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .pressSquish()
            .stressCard(shape)
            .clickable(role = Role.Button, onClickLabel = "Open ${m.label}", onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(m.icon(), null, Modifier.size(16.dp), tint = ink)
            Spacer(Modifier.width(6.dp))
            Text(
                m.label,
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(8.dp))
        if (now != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(m.number(now), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary, maxLines = 1)
                if (m.unit.isNotEmpty()) {
                    Text(if (m.unit == "%") "%" else " ${m.unit}", Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                }
            }
        }
        if (verdict != null && now != null && before != null) {
            Spacer(Modifier.height(2.dp))
            ChangeLine(m, now - before, verdict, short = true)
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(10.dp))
        Sparkline(nowSeries, ink, Modifier.fillMaxWidth().height(24.dp))
    }
}

/** A triangle and the signed change in the verdict's colour, then "vs last week" quietly. */
@Composable
private fun ChangeLine(m: WeekMetric, diff: Double, verdict: WeekMath.Verdict, short: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (verdict == WeekMath.Verdict.SAME) {
            Text("Same as last week", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
            return@Row
        }
        val ink = WeekInk.of(verdict)
        ChangeTriangle(up = diff > 0, color = ink, width = 9.dp)
        Spacer(Modifier.width(5.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold)) { append(m.delta(diff)) }
                withStyle(SpanStyle(color = Palette.textMuted)) { append(if (short) " vs last" else " vs last week") }
            },
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Seven days as a soft line over a faint fill; days without a reading leave a gap in the line. */
@Composable
private fun Sparkline(values: List<Double?>, ink: Color, modifier: Modifier) {
    val pts = values.withIndex().filter { it.value != null }
    if (pts.size < 2) return
    val reveal = remember(values) { Animatable(0f) }
    LaunchedEffect(values) { reveal.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val lo = pts.minOf { it.value!! }
        val hi = pts.maxOf { it.value!! }
        val span = (hi - lo).takeIf { it > 1e-6 } ?: 1.0
        val pad = 3.dp.toPx()
        fun x(i: Int) = pad + (size.width - pad * 2) * i / 6f
        fun y(v: Double) = (size.height - pad - ((v - lo) / span) * (size.height - pad * 2)).toFloat()
        val offsets = pts.map { Offset(x(it.index), y(it.value!!)) }
        val line = Path().apply {
            moveTo(offsets[0].x, offsets[0].y)
            for (k in 1 until offsets.size) {
                val a = offsets[k - 1]; val b = offsets[k]; val mx = (a.x + b.x) / 2
                cubicTo(mx, a.y, mx, b.y, b.x, b.y)
            }
        }
        val area = Path().apply { addPath(line); lineTo(offsets.last().x, size.height); lineTo(offsets.first().x, size.height); close() }
        clipRect(right = size.width * reveal.value + 2.dp.toPx()) {
            drawPath(area, Brush.verticalGradient(listOf(ink.copy(alpha = 0.22f), ink.copy(alpha = 0f)), startY = 0f, endY = size.height))
            drawPath(line, ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * One metric, this week against last: the week in one number with the change, the days as pairs
 * of bars to scrub, and a way into that metric's own screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeekCompareSheet(
    m: WeekMetric,
    days: List<DayMetrics>,
    end: LocalDate,
    onOpenDay: (Detail, LocalDate) -> Unit,
    onAsk: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dates = WeekMath.dates(end)
    val now = remember(days, end, m) { WeekMath.series(days, dates, m::pick) }
    val before = remember(days, end, m) { WeekMath.series(days, WeekMath.dates(end, 1), m::pick) }
    val nowSum = WeekMath.summary(now, m.total)
    val beforeSum = WeekMath.summary(before, m.total)
    val verdict = WeekMath.verdict(m, nowSum, beforeSum)
    var selected by remember(m) { mutableStateOf<Int?>(null) }
    val ink = WeekInk.metric(m)
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(m.icon(), null, Modifier.size(16.dp), tint = ink)
                }
                Spacer(Modifier.width(10.dp))
                Text(if (m.total) "${m.label} this week" else "${m.label}, daily average", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            }
            if (nowSum != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(m.number(nowSum), style = big.copy(fontSize = 44.sp), color = Palette.textPrimary)
                    if (m.unit.isNotEmpty()) Text(if (m.unit == "%") "%" else " ${m.unit}", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
                }
            }
            if (verdict != null && nowSum != null && beforeSum != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (verdict != WeekMath.Verdict.SAME) {
                        ChangeTriangle(up = nowSum > beforeSum, color = WeekInk.of(verdict), width = 10.dp)
                        Spacer(Modifier.width(7.dp))
                    }
                    Text(
                        if (verdict == WeekMath.Verdict.SAME) lit("Same as last week, " to false, m.full(beforeSum) to true, " then" to false, ink = Palette.textPrimary)
                        else lit(m.delta(nowSum - beforeSum) to true, " vs last week, " to false, m.full(beforeSum) to false, " then" to false, ink = WeekInk.of(verdict)),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(Modifier.stressCard().padding(horizontal = 20.dp, vertical = 16.dp)) {
                val i = selected
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        i?.let { dates[it].format(weekDay) } ?: "Day by day",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1,
                    )
                    if (i != null) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.SemiBold)) { append(now[i]?.let(m::full) ?: "") }
                                before[i]?.let { b -> withStyle(SpanStyle(color = Palette.textMuted)) { append((if (now[i] != null) ", " else "") + "${shortDay.format(dates[i])} before " + m.full(b)) } }
                            },
                            style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                WeekChart(
                    dates = dates, now = now, before = before,
                    colorAt = { _, v -> if (m == WeekMetric.RECOVERY || m == WeekMetric.STRAIN) WeekInk.bar(m, v) else ink },
                    label = m::full,
                    ref = null,
                    maxValue = if (m == WeekMetric.RECOVERY) 100.0 else null,
                    selected = selected, onSelect = { selected = it },
                    onOpen = { idx -> if (now[idx] != null) { onDismiss(); onOpenDay(m.detail(), dates[idx]) } },
                )
                Spacer(Modifier.height(8.dp))
                WeekChartNote(before.any { it != null })
            }
            Spacer(Modifier.height(12.dp))
            val openDate = selected?.let { dates[it] }?.takeIf { d -> now[dates.indexOf(d)] != null } ?: end
            OpenRow(
                "Open ${m.detail().title()} for ${openDate.format(weekDay)}",
                m.icon(), ink,
            ) { onDismiss(); onOpenDay(m.detail(), openDate) }
            Spacer(Modifier.height(12.dp))
            AskAtomAbout(onClick = { onDismiss(); onAsk() })
        }
    }
}

/** "Ask Atom about this": the light pill with Atom himself. */
@Composable
internal fun AskAtomAbout(onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth()) {
    dev.watchtracker.ui.components.PillButton(
        "Ask Atom about this", onClick, modifier, primary = false,
        leading = { dev.watchtracker.ui.atom.Atom(size = 22.dp, appear = false) },
    )
}

/** A full-width row that leads somewhere: tinted icon, label, chevron. */
@Composable
internal fun OpenRow(label: String, icon: ImageVector, ink: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().pressSquish().stressCard(shape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = ink)
        }
        Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Palette.textMuted)
    }
}

// ---------------------------------------------------------------------------------------------
// Recovery, strain and sleep: one card each.
// ---------------------------------------------------------------------------------------------

/**
 * A metric through the week: the average in a heading with the change from last week, rounded
 * bars coloured by zone with a dotted reference line, today lit, days without a reading as faint
 * stubs. Tap or scrub a bar to read that day; tap it again, or the link, to open the day.
 */
@Composable
internal fun WeekMetricCard(
    m: WeekMetric,
    days: List<DayMetrics>,
    end: LocalDate,
    onOpenDay: (Detail, LocalDate) -> Unit,
    onCompare: () -> Unit,
) {
    val dates = WeekMath.dates(end)
    val values = remember(days, end, m) { WeekMath.series(days, dates, m::pick) }
    if (values.all { it == null }) return
    val needs = remember(days, end) { WeekMath.series(days, dates) { d -> d.sleep?.need?.toMinutes()?.div(60.0) } }
    val avg = WeekMath.summary(values)!!
    val before = remember(days, end, m) { WeekMath.summary(WeekMath.series(days, WeekMath.dates(end, 1), m::pick)) }
    val verdict = WeekMath.verdict(m, avg, before)
    var selected by remember(end, m) { mutableStateOf<Int?>(null) }
    val sel = selected?.takeIf { values[it] != null }
    val avgNeed = WeekMath.summary(needs)

    Column(Modifier.stressCard(RoundedCornerShape(26.dp))) {
        // Title row opens the metric's own screen for the last day of the week.
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open ${m.label}") { onOpenDay(m.detail(), end) }
                .padding(start = 20.dp, end = 14.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(m.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(
                    when (m) {
                        WeekMetric.RECOVERY -> "How ready you were each morning"
                        WeekMetric.STRAIN -> "How hard your heart worked each day"
                        WeekMetric.SLEEP -> "Time asleep each night against your need"
                        else -> "Each day this week"
                    },
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Palette.textMuted)
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    val shown = sel?.let { values[it] } ?: avg
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(m.number(shown), style = big, color = Palette.textPrimary, maxLines = 1)
                        if (m.unit.isNotEmpty()) Text(if (m.unit == "%") "%" else " ${m.unit}", Modifier.padding(bottom = 7.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                    }
                    Text(
                        sel?.let { i -> dayCaption(m, values[i]!!, needs[i], dates[i]) } ?: "Daily average",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (sel == null && verdict != null && before != null) {
                    Spacer(Modifier.width(8.dp))
                    WeekChangePill(m, avg - before, verdict, onCompare)
                }
            }
            Spacer(Modifier.height(14.dp))
            WeekChart(
                dates = dates, now = values, before = null,
                colorAt = { i, v -> WeekInk.bar(m, v, needs[i]) },
                label = m::full,
                ref = if (m == WeekMetric.SLEEP && avgNeed != null) avgNeed to pill("Need ", hoursMinutes(avgNeed * 60))
                else avg to pill("Avg. ", m.full(avg)),
                maxValue = when (m) { WeekMetric.RECOVERY -> 100.0; WeekMetric.STRAIN -> maxOf(21.0 * 0.75, values.filterNotNull().maxOrNull() ?: 0.0); else -> null },
                selected = selected, onSelect = { selected = it },
                onOpen = { i -> onOpenDay(m.detail(), dates[i]) },
            )
            when (m) {
                WeekMetric.RECOVERY -> {
                    val zones = values.filterNotNull().map { RecoveryZone.of(it.roundToInt()) }.groupingBy { it }.eachCount()
                    if (zones.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        ZoneMix(zones)
                    }
                }
                WeekMetric.SLEEP -> {
                    val (met, of) = WeekMath.nightsMet(days, dates)
                    if (of > 0) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            lit("Met your need on " to false, "$met" to true, " of $of nights" to false, ink = Palette.accent),
                            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                WeekMetric.STRAIN -> {
                    val hard = values.count { it != null && it >= 14 }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (hard == 0) lit("No day above " to false, "14" to true, ", the high zone" to false, ink = Palette.accent)
                        else lit("$hard ${if (hard == 1) "day" else "days"}" to true, " in the high zone, 14 and up" to false, ink = Palette.accent),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                else -> Unit
            }
            if (sel != null) {
                Spacer(Modifier.height(12.dp))
                OpenRow("Open ${longDay.format(dates[sel])}, ${dates[sel].format(monthDay)}", m.icon(), WeekInk.metric(m)) { onOpenDay(m.detail(), dates[sel]) }
            }
        }
    }
}

/** The one line under the big number when a day is picked: its date and what it meant. */
private fun dayCaption(m: WeekMetric, v: Double, need: Double?, date: LocalDate): String {
    val day = date.format(weekDay)
    return when (m) {
        WeekMetric.RECOVERY -> "$day, ${RecoveryZone.of(v.roundToInt()).label.lowercase(Locale.US)}"
        WeekMetric.STRAIN -> "$day, ${WeekInk.strainWord(v)}"
        WeekMetric.SLEEP -> if (need != null && need > 0) "$day, ${(v / need * 100).roundToInt()}% of your need" else day
        else -> day
    }
}

/** The change from last week in a soft pill that opens the side-by-side week. */
@Composable
private fun WeekChangePill(m: WeekMetric, diff: Double, verdict: WeekMath.Verdict, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .padding(bottom = 4.dp)
            .pressSquish()
            .clip(shape)
            .background(Palette.surface)
            .border(1.dp, Palette.hairline.copy(alpha = 0.6f), shape)
            .clickable(role = Role.Button, onClickLabel = "Compare with last week", onClick = onClick)
            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (verdict == WeekMath.Verdict.SAME) {
            Text("Same as last week", style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
        } else {
            ChangeTriangle(up = diff > 0, color = WeekInk.of(verdict), width = 9.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = WeekInk.of(verdict))) { append(m.delta(diff)) }
                    append(" vs last week")
                },
                style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary, maxLines = 1,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(15.dp), tint = Palette.textMuted)
    }
}

/** Green, yellow and red mornings as one segmented capsule, the counts as coloured words beneath. */
@Composable
private fun ZoneMix(zones: Map<RecoveryZone, Int>) {
    val order = listOf(RecoveryZone.GREEN, RecoveryZone.YELLOW, RecoveryZone.RED).filter { (zones[it] ?: 0) > 0 }
    val total = order.sumOf { zones[it] ?: 0 }.coerceAtLeast(1)
    val grow = remember(zones) { Animatable(0f) }
    LaunchedEffect(zones) { grow.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val inks = order.map { WeekInk.zone(it) }
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val gap = if (order.size > 1) 3.dp.toPx() else 0f
        val usable = (size.width - gap * (order.size - 1)) * grow.value
        var x = 0f
        order.forEachIndexed { k, z ->
            val w = usable * (zones[z] ?: 0) / total
            drawRoundRect(inks[k], Offset(x, 0f), Size(w.coerceAtLeast(size.height), size.height), CornerRadius(size.height / 2))
            x += w + gap
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        buildAnnotatedString {
            order.forEachIndexed { k, z ->
                if (k > 0) append(", ")
                withStyle(SpanStyle(color = WeekInk.zoneText(z), fontWeight = FontWeight.SemiBold)) { append("${zones[z]} ${z.label.lowercase(Locale.US)}") }
            }
            append(if (total == 1) " morning" else " mornings")
        },
        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

// ---------------------------------------------------------------------------------------------
// The chart.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun WeekChartNote(hasPrior: Boolean) {
    ChartNote(if (hasPrior) "Faint bars · Previous week" else "Explore daily values",
        "Tap a bar or drag across the chart to read each day. Tap a selected bar from this week again to open that day.")
}

/**
 * Seven rounded bars, one per day, or pairs with last week's day faint beside this week's. A
 * dotted reference line carries its value in a pill; today gets a soft column and its name in
 * full ink; days without a reading are faint short stubs. Tap or drag across to read a day (a
 * tick on each new day); tap the picked day again to open it.
 */
@Composable
internal fun WeekChart(
    dates: List<LocalDate>,
    now: List<Double?>,
    before: List<Double?>?,
    colorAt: (Int, Double) -> Color,
    label: (Double) -> String,
    ref: Pair<Double, AnnotatedString>?,
    maxValue: Double?,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    onOpen: ((Int) -> Unit)?,
    height: Dp = 188.dp,
) {
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val grow = remember(now) { Animatable(0f) }
    LaunchedEffect(now) { grow.animateTo(1f, tween(850, easing = FastOutSlowInEasing)) }
    val today = LocalDate.now()
    val ink = Palette.ink
    val track = Palette.track
    val muted = Palette.textMuted
    val primary = Palette.textPrimary
    val secondary = Palette.textSecondary
    val grid = Palette.grid
    val current by androidx.compose.runtime.rememberUpdatedState(selected)
    val select by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val open by androidx.compose.runtime.rememberUpdatedState(onOpen)
    fun indexAt(x: Float, width: Int): Int = (x / (width / 7f)).toInt().coerceIn(0, 6)

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(dates, now, before) {
                detectTapGestures { o ->
                    val i = indexAt(o.x, size.width)
                    val has = now[i] != null || before?.get(i) != null
                    if (!has) { select(null); return@detectTapGestures }
                    val go = open
                    if (current == i && go != null && now[i] != null) go(i)
                    else { select(i); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
            }
            .pointerInput(dates, now, before) {
                var last = -1
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        last = indexAt(o.x, size.width)
                        select(last); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                ) { change, _ ->
                    val i = indexAt(change.position.x, size.width)
                    if (i != last) { last = i; select(i); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
            },
    ) {
        val labelH = 22.dp.toPx()
        val top = 30.dp.toPx()
        val bottom = size.height - labelH
        val plotH = bottom - top
        val slot = size.width / 7f
        val all = now.filterNotNull() + before.orEmpty().filterNotNull() + listOfNotNull(ref?.first)
        val max = maxValue ?: ((all.maxOrNull() ?: 1.0) * 1.12).coerceAtLeast(1e-6)
        fun y(v: Double) = bottom - (v / max).toFloat().coerceIn(0f, 1f) * plotH
        val pair = before != null
        val bw = if (pair) (slot * 0.26f).coerceAtMost(13.dp.toPx()) else (slot * 0.44f).coerceAtMost(26.dp.toPx())
        val gap = 3.dp.toPx()
        val axis = TextStyle(fontSize = 11.sp, color = muted)

        // Baseline.
        drawLine(grid, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())

        dates.forEachIndexed { i, d ->
            val cx = slot * i + slot / 2
            if (d == today) {
                drawRoundRect(ink.copy(alpha = 0.05f), Offset(cx - slot / 2 + 3.dp.toPx(), top - 8.dp.toPx()), Size(slot - 6.dp.toPx(), bottom - top + labelH + 8.dp.toPx()), CornerRadius(14.dp.toPx()))
            }
            val dim = selected != null && selected != i
            fun bar(v: Double?, left: Float, color: Color, faint: Boolean) {
                if (v == null) {
                    // No reading: a faint short stub, so the day reads as missing rather than zero.
                    val h = 5.dp.toPx()
                    drawRoundRect(track.copy(alpha = if (dim) 0.5f else 0.9f), Offset(left, bottom - h), Size(bw, h), CornerRadius(h / 2))
                    return
                }
                val h = ((v / max).toFloat().coerceIn(0f, 1f) * plotH * grow.value).coerceAtLeast(4.dp.toPx())
                val alpha = when { faint -> 0.3f; dim -> 0.35f; else -> 1f }
                drawRoundRect(
                    Brush.verticalGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.72f)), startY = bottom - h, endY = bottom),
                    Offset(left, bottom - h), Size(bw, h), CornerRadius(minOf(bw / 2, h / 2)),
                )
            }
            if (pair) {
                bar(before!![i], cx - bw - gap / 2, secondary, faint = true)
                now[i].let { v -> bar(v, cx + gap / 2, v?.let { colorAt(i, it) } ?: muted, faint = false) }
            } else {
                now[i].let { v -> bar(v, cx - bw / 2, v?.let { colorAt(i, it) } ?: muted, faint = false) }
            }
            val word = if (d == today) "Today" else shortDay.format(d)
            val strong = d == today || selected == i
            val style = axis.copy(
                color = when { strong -> primary; now[i] == null -> muted.copy(alpha = 0.6f); else -> muted },
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
            )
            val t = measurer.measure(word, style)
            drawText(t, topLeft = Offset(cx - t.size.width / 2, bottom + 6.dp.toPx()))
        }

        // Reference: a fine dotted line and its pill where the bars are furthest from it.
        if (ref != null && selected == null) {
            val ry = y(ref.first)
            drawLine(ink.copy(alpha = 0.34f), Offset(0f, ry), Offset(size.width, ry), 1.3.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())))
            val pw = chartPillWidth(measurer, ref.second)
            // Bars as spans; the pill goes where the bars under it stay furthest below the line.
            val half = 13.dp.toPx()
            val spans = now.mapIndexed { i, v ->
                val cx = slot * i + slot / 2
                Triple(cx - bw / 2 - 4.dp.toPx(), cx + bw / 2 + 4.dp.toPx(), v?.let { bottom - ((it / max).toFloat().coerceIn(0f, 1f) * plotH) } ?: (bottom - 5.dp.toPx()))
            }
            val left = (0..24).map { k -> (slot * k / 4f + slot / 2 - pw / 2).coerceIn(0f, size.width - pw) }.maxByOrNull { l ->
                spans.filter { it.second > l && it.first < l + pw }.minOfOrNull { it.third - (ry + half) } ?: Float.MAX_VALUE
            } ?: 0f
            drawChartPill(measurer, ref.second, left, ry, Color(0xFF2A2D33))
        }

        // The picked day: its value in a pill above the bar.
        selected?.let { i ->
            val v = now[i] ?: return@let
            val cx = slot * i + slot / 2
            val text = pill(shortDay.format(dates[i]) + "  ", label(v))
            val pw = chartPillWidth(measurer, text)
            val barTop = bottom - ((v / max).toFloat().coerceIn(0f, 1f) * plotH)
            val cy = (barTop - 16.dp.toPx()).coerceAtLeast(12.dp.toPx())
            drawChartPill(measurer, text, (cx - pw / 2).coerceIn(0f, size.width - pw), cy, colorAt(i, v).let { c -> androidx.compose.ui.graphics.lerp(c, Color.Black, 0.18f) })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Highlights: best recovery, hardest day, longest sleep, most steps, training time.
// ---------------------------------------------------------------------------------------------

/** One highlight: a ring with an icon inside, the name and one line of detail, the value large. */
@Composable
internal fun WeekHighlightRow(
    title: String,
    detail: String,
    value: String,
    icon: ImageVector,
    ink: Color,
    fraction: Float,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(40.dp)
    Row(
        Modifier.fillMaxWidth().pressSquish(0.98f).stressCard(shape).clickable(role = Role.Button, onClickLabel = "Open $title", onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ring(fraction, ink, icon, Modifier.size(58.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp, letterSpacing = (-0.4).sp), color = Palette.textPrimary, maxLines = 1)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 2.dp, end = 6.dp).size(20.dp), tint = Palette.textMuted)
    }
}

/** A thin ring filled to [fraction] in [ink] around a tinted disc with the icon. */
@Composable
private fun Ring(fraction: Float, ink: Color, icon: ImageVector, modifier: Modifier) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(fraction) { sweep.animateTo(fraction.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing)) }
    val track = Palette.track
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val w = 5.dp.toPx()
            val tl = Offset(w / 2, w / 2)
            val sz = Size(size.width - w, size.height - w)
            drawArc(track, 0f, 360f, false, tl, sz, style = Stroke(w))
            if (sweep.value > 0.005f) drawArc(ink, -90f, 360f * sweep.value, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
        }
        Box(Modifier.size(40.dp).clip(CircleShape).background(ink.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = ink)
        }
    }
}

/** What the highlights card shows, built from the week's days; only rows with data. */
internal data class WeekHighlight(val key: String, val title: String, val detail: String, val value: String, val metric: WeekMetric?, val fraction: Float, val date: LocalDate?)

internal fun weekHighlights(days: List<DayMetrics>, end: LocalDate): List<WeekHighlight> {
    val dates = WeekMath.dates(end)
    val week = days.filter { it.date in dates }
    val out = mutableListOf<WeekHighlight>()
    week.filter { it.recovery != null }.maxByOrNull { it.recovery!! }?.let { d ->
        val r = d.recovery!!
        out += WeekHighlight("best", "Best recovery", "${d.date.format(weekDay)}, ${RecoveryZone.of(r).label.lowercase(Locale.US)}", "$r%", WeekMetric.RECOVERY, r / 100f, d.date)
    }
    week.filter { it.strain != null }.maxByOrNull { it.strain!! }?.let { d ->
        val s = d.strain!!
        val n = d.workouts.size
        out += WeekHighlight(
            "hardest", "Hardest day",
            d.date.format(weekDay) + if (n > 0) ", $n ${if (n == 1) "workout" else "workouts"}" else ", ${WeekInk.strainWord(s)}",
            "%.1f".format(Locale.US, s), WeekMetric.STRAIN, (s / 21.0).toFloat(), d.date,
        )
    }
    week.filter { it.sleep != null }.maxByOrNull { it.sleep!!.asleep }?.let { d ->
        val sl = d.sleep!!
        val share = if (sl.need.toMinutes() > 0) sl.asleep.toMinutes().toFloat() / sl.need.toMinutes() else 0f
        out += WeekHighlight(
            "sleep", "Longest sleep",
            d.date.format(weekDay) + if (share > 0) ", ${(share * 100).roundToInt()}% of your need" else "",
            hoursMinutes(sl.asleep.toMinutes().toDouble()), WeekMetric.SLEEP, share, d.date,
        )
    }
    week.filter { (it.steps ?: 0) > 0 }.maxByOrNull { it.steps!! }?.let { d ->
        val s = d.steps!!
        out += WeekHighlight("steps", "Most steps", d.date.format(weekDay), "%,d".format(Locale.US, s), WeekMetric.STEPS, (s / 10_000f), d.date)
    }
    val workouts = week.flatMap { it.workouts }
    if (workouts.isNotEmpty()) {
        val time = workouts.fold(Duration.ZERO) { a, w -> a + w.duration }
        val trained = week.count { it.workouts.isNotEmpty() }
        out += WeekHighlight(
            "training", "Training time",
            "${workouts.size} ${if (workouts.size == 1) "workout" else "workouts"} on $trained ${if (trained == 1) "day" else "days"}",
            hoursMinutes(time.toMinutes().toDouble()), WeekMetric.WORKOUTS, trained / 7f, null,
        )
    }
    return out
}

internal fun WeekHighlight.icon(): ImageVector = if (key == "training") Icons.Outlined.Timer else metric?.icon() ?: Icons.Outlined.Bolt

internal fun WeekHighlight.ink(days: List<DayMetrics>): Color = when (key) {
    "best" -> days.firstOrNull { it.date == date }?.recovery?.let { Palette.recovery(it) } ?: Palette.recovery
    "hardest" -> Palette.strain
    "training" -> Palette.strain
    else -> metric?.let(WeekInk::metric) ?: Palette.accent
}

/**
 * Every workout of the week, newest first, as the activity rows on Home; each opens that day's
 * activities with the workout already open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeekTrainingSheet(days: List<DayMetrics>, end: LocalDate, zone: ZoneId, onOpenWorkout: (LocalDate, WorkoutSummary) -> Unit, onDismiss: () -> Unit) {
    val dates = WeekMath.dates(end)
    val week = days.filter { it.date in dates }
    val sessions = week.flatMap { d -> d.workouts.map { d.date to it } }.sortedByDescending { it.second.start }
    val time = sessions.fold(Duration.ZERO) { a, w -> a + w.second.duration }
    val lastWeek = days.filter { it.date in WeekMath.dates(end, 1) }
    val lastTime = lastWeek.flatMap { it.workouts }.fold(Duration.ZERO) { a, w -> a + w.duration }
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Training this week", style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
            Text(hoursMinutes(time.toMinutes().toDouble()), style = big.copy(fontSize = 44.sp), color = Palette.textPrimary)
            val trained = sessions.map { it.first }.distinct().size
            Text(
                if (lastWeek.isNotEmpty() && abs(time.toMinutes() - lastTime.toMinutes()) >= 5) {
                    val d = time.toMinutes() - lastTime.toMinutes()
                    lit(
                        "${sessions.size} ${if (sessions.size == 1) "workout" else "workouts"} on $trained ${if (trained == 1) "day" else "days"}, " to false,
                        (if (d > 0) "+" else "-") + hoursMinutes(abs(d).toDouble()) to true,
                        " vs last week" to false,
                        ink = if (d > 0) WeekInk.better else WeekInk.worse,
                    )
                } else {
                    AnnotatedString("${sessions.size} ${if (sessions.size == 1) "workout" else "workouts"} on $trained ${if (trained == 1) "day" else "days"}")
                },
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sessions.forEach { (date, w) ->
                    val style = activityStyle(w.title ?: w.type)
                    TodayActivityRow(
                        tint = style.color,
                        icon = style.icon,
                        name = w.title ?: style.label,
                        span = "${shortDay.format(date)}, ${w.start.formatCompact(zone)}, ${hoursMinutes(w.duration.toMinutes().toDouble())}",
                        value = w.strain?.let { "%.1f".format(Locale.US, it) } ?: hoursMinutes(w.duration.toMinutes().toDouble()),
                        onClick = { onDismiss(); onOpenWorkout(date, w) },
                    )
                }
            }
        }
    }
}
