package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.rememberReveal
import androidx.compose.foundation.layout.PaddingValues
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import dev.watchtracker.ui.components.rememberReduceMotion
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.HrSample
import dev.watchtracker.domain.StressContext
import dev.watchtracker.domain.StressLevel
import dev.watchtracker.domain.StressPoint
import dev.watchtracker.domain.StressSummary
import dev.watchtracker.ui.components.LocalEnsureDays
import dev.watchtracker.ui.components.chartPillWidth
import dev.watchtracker.ui.components.drawChartPill
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// The numbers behind the stress screen. Pure, so they're unit tested.
// ---------------------------------------------------------------------------------------------

/**
 * The four words the screen uses, on the same 0 to 3 scale as [StressLevel]: Calm is the domain's
 * low (under 1), High is its high (2 and up), and the domain's medium splits into Balanced and
 * Elevated at 1.5 so the middle of the day reads with more nuance.
 */
internal enum class StressBand(val label: String, val lo: Double, val hi: Double) {
    CALM("Calm", 0.0, 1.0),
    BALANCED("Balanced", 1.0, 1.5),
    ELEVATED("Elevated", 1.5, 2.0),
    HIGH("High", 2.0, 3.0);

    val mid: Double get() = (lo + hi) / 2

    companion object {
        fun of(v: Double): StressBand = when {
            v < 1.0 -> CALM
            v < 1.5 -> BALANCED
            v < 2.0 -> ELEVATED
            else -> HIGH
        }
    }
}

/** A stretch of time, start to end inclusive of the last reading's minute. */
internal data class Stretch(val start: Instant, val end: Instant) {
    val length: Duration get() = Duration.between(start, end)
}

/** One slice of the day's line: the average level of every reading in a few minutes. */
internal data class StressBucket(val time: Instant, val level: Double, val context: StressContext)

/** The user's usual day average: the mean, the middle half of their days, and what it's drawn from. */
internal data class UsualStress(val mean: Double, val low: Double, val high: Double, val weekday: Boolean, val days: Int)

/** Parts of the day, in the order the tiles show them. */
internal enum class DayPart(val label: String, val startHour: Int, val endHour: Int) {
    MORNING("Morning", 6, 12),
    AFTERNOON("Afternoon", 12, 18),
    EVENING("Evening", 18, 24),
    NIGHT("Night", 0, 6);

    fun start(date: LocalDate, zone: ZoneId): Instant = date.atTime(startHour, 0).atZone(zone).toInstant()
    fun end(date: LocalDate, zone: ZoneId): Instant =
        if (endHour == 24) date.plusDays(1).atStartOfDay(zone).toInstant() else date.atTime(endHour, 0).atZone(zone).toInstant()

    companion object {
        fun at(hour: Int): DayPart = entries.first { hour >= it.startHour && hour < it.endHour }
    }
}

/** One part of the day: its average outside workouts, the peak, minutes measured and a sparkline. */
internal data class PartView(
    val part: DayPart,
    val average: Double,
    val peakTime: Instant,
    val peakLevel: Double,
    val minutes: Double,
    val spark: List<StressBucket>,
)

/** A headline: the [lead] in bold, then the [rest]; [band] colours the lead when set. */
internal data class Headline(val lead: String, val rest: String, val band: StressBand? = null, val up: Boolean? = null)

internal object StressMath {
    private const val MAX_HOLD_MIN = 10.0

    /**
     * Averages readings into [minutes]-long slices so a day of samples draws as one calm line. Each
     * slice sits at its middle, but never past its newest reading: the latest, still filling slice
     * is placed at the latest reading rather than minutes into the future.
     */
    fun buckets(points: List<StressPoint>, minutes: Long = 10): List<StressBucket> {
        if (points.isEmpty()) return emptyList()
        val width = minutes * 60
        return points.groupBy { it.time.epochSecond / width }.toSortedMap().map { (slot, list) ->
            val context = list.groupingBy { it.context }.eachCount().maxBy { it.value }.key
            val mid = Instant.ofEpochSecond(slot * width + width / 2)
            val first = list.minOf { it.time }
            val last = list.maxOf { it.time }
            val at = if (mid > last) last else if (mid < first) first else mid
            StressBucket(at, list.map { it.level }.average(), context)
        }
    }

    /** Splits the line wherever the watch was off for longer than [maxGapMinutes]. */
    fun segments(buckets: List<StressBucket>, maxGapMinutes: Long = 45): List<List<StressBucket>> {
        val out = mutableListOf<MutableList<StressBucket>>()
        buckets.forEach { b ->
            val last = out.lastOrNull()?.lastOrNull()
            if (last == null || Duration.between(last.time, b.time).toMinutes() > maxGapMinutes) out += mutableListOf(b) else out.last() += b
        }
        return out
    }

    /** The drawn line: workouts are left out (stress isn't read there), so the line breaks around them. */
    fun lineSegments(buckets: List<StressBucket>, maxGapMinutes: Long = 45): List<List<StressBucket>> {
        val out = mutableListOf<MutableList<StressBucket>>()
        var broken = true
        buckets.forEach { b ->
            if (b.context == StressContext.ACTIVITY) { broken = true; return@forEach }
            val last = out.lastOrNull()?.lastOrNull()
            if (broken || last == null || Duration.between(last.time, b.time).toMinutes() > maxGapMinutes) out += mutableListOf(b) else out.last() += b
            broken = false
        }
        return out
    }

    /** Runs of buckets in [context], joined across gaps up to [maxGapMinutes]. */
    fun contextRuns(buckets: List<StressBucket>, context: StressContext, maxGapMinutes: Long = 30): List<Stretch> {
        val out = mutableListOf<Stretch>()
        var start: Instant? = null
        var end: Instant? = null
        buckets.filter { it.context == context }.forEach { b ->
            if (end != null && Duration.between(end, b.time).toMinutes() <= maxGapMinutes) {
                end = b.time
            } else {
                if (start != null) out += Stretch(start!!, end!!)
                start = b.time
                end = b.time
            }
        }
        if (start != null) out += Stretch(start!!, end!!)
        return out
    }

    /**
     * Longest unbroken run at [level] while in [context] (gaps up to 15 minutes still count as
     * one run), measured the same way as the summary's longest high stretch.
     */
    fun longestRun(points: List<StressPoint>, level: StressLevel, context: StressContext = StressContext.OTHER, maxGap: Duration = Duration.ofMinutes(15)): Stretch? {
        var best: Stretch? = null
        var runStart: Instant? = null
        var runEnd: Instant? = null
        for (p in points.filter { it.context == context }.sortedBy { it.time }) {
            val hit = StressLevel.of(p.level) == level
            val continues = runEnd != null && Duration.between(runEnd, p.time) <= maxGap
            when {
                hit && continues -> runEnd = p.time
                hit -> { runStart = p.time; runEnd = p.time }
                else -> { runStart = null; runEnd = null }
            }
            if (runStart != null && runEnd != null) {
                val s = Stretch(runStart, runEnd.plus(Duration.ofMinutes(1)))
                if (best == null || s.length > best.length) best = s
            }
        }
        return best
    }

    /** How long a reading counts for: until the next one, at most ten minutes; the newest counts one. */
    private fun held(sorted: List<StressPoint>, i: Int): Double {
        val next = sorted.getOrNull(i + 1) ?: return 1.0
        return (Duration.between(sorted[i].time, next.time).seconds / 60.0).coerceIn(0.0, MAX_HOLD_MIN)
    }

    /**
     * Minutes at each level from readings before [cutoff] (time of day), counted the way the
     * summary counts them: each reading holds until the next, at most ten minutes.
     */
    fun minutesBefore(s: StressSummary, context: StressContext?, cutoff: LocalTime, zone: ZoneId): Map<StressLevel, Double> {
        val pts = s.points.sortedBy { it.time }
        val out = StressLevel.entries.associateWith { 0.0 }.toMutableMap()
        pts.forEachIndexed { i, p ->
            if (!p.time.atZone(zone).toLocalTime().isBefore(cutoff)) return@forEachIndexed
            if (context != null && p.context != context) return@forEachIndexed
            out.merge(StressLevel.of(p.level), held(pts, i)) { a, b -> a + b }
        }
        return out
    }

    /** Waking minutes (outside sleep and workouts) in each band, from readings before [until]. */
    fun bandMinutes(s: StressSummary, until: Instant? = null): Map<StressBand, Double> {
        val pts = s.points.sortedBy { it.time }
        val out = StressBand.entries.associateWith { 0.0 }.toMutableMap()
        pts.forEachIndexed { i, p ->
            if (p.context != StressContext.OTHER) return@forEachIndexed
            if (until != null && !p.time.isBefore(until)) return@forEachIndexed
            out.merge(StressBand.of(p.level), held(pts, i)) { a, b -> a + b }
        }
        return out
    }

    /** The days a day is held against: the 30 before it, the same weekday when there are three of those. */
    private fun basis(days: List<DayMetrics>, date: LocalDate): Pair<List<DayMetrics>, Boolean> {
        val before = days.filter { it.date < date && it.date >= date.minusDays(30) && it.stress != null }
        val same = before.filter { it.date.dayOfWeek == date.dayOfWeek }
        return if (same.size >= 3) same to true else before to false
    }

    /** Time of day on another date, as an instant (for "by now" comparisons). */
    private fun sameTimeOn(date: LocalDate, cutoff: LocalTime?, zone: ZoneId): Instant? = cutoff?.let { date.atTime(it).atZone(zone).toInstant() }

    /**
     * A typical day's waking minutes in each band, up to [cutoff] when the day is still going (else
     * whole days); null without at least two days to go on.
     */
    fun typicalBands(days: List<DayMetrics>, date: LocalDate, cutoff: LocalTime?, zone: ZoneId): Map<StressBand, Double>? {
        val (basis, _) = basis(days, date)
        if (basis.size < 2) return null
        val each = basis.map { bandMinutes(it.stress!!, sameTimeOn(it.date, cutoff, zone)) }
        return StressBand.entries.associateWith { b -> each.map { it[b] ?: 0.0 }.average() }
    }

    /** Average level while awake and outside workouts before [until]; null with fewer than three readings. */
    fun awakeAverage(s: StressSummary, until: Instant? = null): Double? {
        val pts = s.points.filter { it.context == StressContext.OTHER && (until == null || it.time.isBefore(until)) }
        return pts.takeIf { it.size >= 3 }?.map { it.level }?.average()
    }

    /**
     * The usual day average, up to the same time of day when [cutoff] is set: mean and middle half
     * of the basis days. Null with fewer than three days.
     */
    fun usualStress(days: List<DayMetrics>, date: LocalDate, cutoff: LocalTime?, zone: ZoneId): UsualStress? {
        val (basis, weekday) = basis(days, date)
        val values = basis.mapNotNull { d -> awakeAverage(d.stress!!, sameTimeOn(d.date, cutoff, zone)) }.sorted()
        if (values.size < 3) return null
        return UsualStress(values.average(), percentile(values, 0.25), percentile(values, 0.75), weekday, values.size)
    }

    /** Linear-interpolated percentile of an already sorted list. */
    fun percentile(sorted: List<Double>, p: Double): Double {
        if (sorted.size == 1) return sorted[0]
        val pos = p * (sorted.size - 1)
        val i = pos.toInt().coerceIn(0, sorted.size - 2)
        return sorted[i] + (sorted[i + 1] - sorted[i]) * (pos - i)
    }

    /** The user's usual value: the mean of [pick] over the [lookback] days before [date]. */
    fun usual(days: List<DayMetrics>, date: LocalDate, lookback: Long = 30, minDays: Int = 3, pick: (DayMetrics) -> Double?): Double? {
        val values = days.filter { it.date < date && it.date >= date.minusDays(lookback) }.mapNotNull(pick)
        return values.takeIf { it.size >= minDays }?.average()
    }

    /**
     * The level right now: readings in the quarter hour up to the newest one, when that newest one
     * was taken awake and outside a workout. Null while asleep or training.
     */
    fun nowLevel(s: StressSummary): Double? {
        val last = s.points.maxByOrNull { it.time } ?: return null
        if (last.context != StressContext.OTHER) return null
        val from = last.time.minus(Duration.ofMinutes(15))
        return s.points.filter { it.context == StressContext.OTHER && !it.time.isBefore(from) }.map { it.level }.average()
    }

    /** Each part of the day with at least three readings outside workouts. */
    fun parts(s: StressSummary, date: LocalDate, zone: ZoneId): List<PartView> {
        val sorted = s.points.sortedBy { it.time }
        val buckets = buckets(sorted)
        return DayPart.entries.mapNotNull { part ->
            val from = part.start(date, zone)
            val to = part.end(date, zone)
            fun inside(t: Instant) = !t.isBefore(from) && t.isBefore(to)
            val idx = sorted.indices.filter { inside(sorted[it].time) && sorted[it].context != StressContext.ACTIVITY }
            if (idx.size < 3) return@mapNotNull null
            val spark = buckets.filter { inside(it.time) && it.context != StressContext.ACTIVITY }
            val peak = spark.maxByOrNull { it.level } ?: return@mapNotNull null
            PartView(
                part = part,
                average = idx.map { sorted[it].level }.average(),
                peakTime = peak.time,
                peakLevel = peak.level,
                minutes = idx.sumOf { held(sorted, it) },
                spark = spark,
            )
        }
    }

    /** Daily averages over the [count] days ending [end], oldest first, days without stress left out. */
    fun dailyAverages(days: List<DayMetrics>, end: LocalDate, count: Long = 30): List<Pair<LocalDate, Double>> {
        val start = end.minusDays(count - 1)
        return days.filter { it.date in start..end }.mapNotNull { d -> d.stress?.average?.let { d.date to it } }.sortedBy { it.first }
    }

    /** A month as Monday-first weeks; days outside the month are null. */
    fun monthWeeks(month: YearMonth): List<List<LocalDate?>> {
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - DayOfWeek.MONDAY.value
        val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        val padded = cells + List((7 - cells.size % 7) % 7) { null }
        return padded.chunked(7)
    }

    /** "Updated just now", "Updated 4 min ago", "Updated 2h ago". */
    fun updatedLabel(latest: Instant, now: Instant): String {
        val mins = Duration.between(latest, now).toMinutes().coerceAtLeast(0)
        return when {
            mins < 1 -> "Updated just now"
            mins < 60 -> "Updated $mins min ago"
            mins < 24 * 60 -> "Updated ${mins / 60}h ago"
            else -> "Updated ${mins / (24 * 60)}d ago"
        }
    }

    /**
     * The hero's line: today against the usual for this weekday by now (or whole days for a day
     * that's over). Null without a usual.
     */
    fun compareLine(avg: Double, usual: UsualStress?, date: LocalDate, soFar: Boolean): Headline? {
        usual ?: return null
        val who = if (usual.weekday) "usual ${date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.US)}" else "usual"
        val by = if (soFar) " by now" else ""
        val d = avg - usual.mean
        return when {
            abs(d) < 0.1 -> Headline("In line", " with your $who$by")
            d < 0 -> Headline("Lower", " than your $who$by", up = false)
            else -> Headline("Higher", " than your $who$by", up = true)
        }
    }

    /** "62% calm, more than your usual 48%": the biggest share of the waking day against the usual share. */
    fun levelsHeadline(today: Map<StressBand, Double>, typical: Map<StressBand, Double>?, soFar: Boolean): Headline? {
        val total = today.values.sum()
        if (total < 1) return null
        val top = StressBand.entries.maxBy { today[it] ?: 0.0 }
        val pct = ((today[top] ?: 0.0) / total * 100).roundToInt()
        val lead = "$pct% ${top.label.lowercase(Locale.US)}"
        val typicalTotal = typical?.values?.sum()?.takeIf { it >= 1 }
            ?: return Headline(lead, if (soFar) " of your waking day so far" else " of your waking day", top)
        val usualPct = ((typical[top] ?: 0.0) / typicalTotal * 100).roundToInt()
        val rest = when {
            abs(pct - usualPct) < 3 -> ", about your usual $usualPct%"
            pct > usualPct -> ", more than your usual $usualPct%"
            else -> ", less than your usual $usualPct%"
        }
        return Headline(lead, rest, top)
    }

    /**
     * Heart rate change across a breathing session: the mean in the ten minutes before it against
     * the mean from halfway through to five minutes after. Positive means it dropped. Null unless
     * both sides have readings.
     */
    fun breathHrDrop(samples: List<HrSample>, start: Instant, end: Instant): Int? {
        val before = samples.filter { !it.time.isBefore(start.minus(Duration.ofMinutes(10))) && it.time.isBefore(start) }
        val half = start.plus(Duration.between(start, end).dividedBy(2))
        val after = samples.filter { !it.time.isBefore(half) && !it.time.isAfter(end.plus(Duration.ofMinutes(5))) }
        if (before.isEmpty() || after.isEmpty()) return null
        return (before.map { it.bpm }.average() - after.map { it.bpm }.average()).roundToInt()
    }
}

// ---------------------------------------------------------------------------------------------
// Colours and words.
// ---------------------------------------------------------------------------------------------

/**
 * Calm to high as blue, teal, amber, coral: hue and lightness both change from step to step, so
 * the ramp stays apart under protanopia, deuteranopia and tritanopia (checked at a CIELAB distance
 * of 21 or more between every pair).
 */
internal object StressInk {
    fun of(band: StressBand): Color = when (band) {
        StressBand.CALM -> Color(0xFF4C7DF0)
        StressBand.BALANCED -> Color(0xFF34B6A6)
        StressBand.ELEVATED -> Color(0xFFF3B13F)
        StressBand.HIGH -> Color(0xFFE8634F)
    }

    fun of(v: Double): Color = of(StressBand.of(v))

    /** For words: deeper on a light background, lighter on a dark one, so they read at small sizes. */
    fun text(band: StressBand): Color = if (Palette.isDark) when (band) {
        StressBand.CALM -> Color(0xFF86A8F7)
        StressBand.BALANCED -> Color(0xFF5ED3C3)
        StressBand.ELEVATED -> Color(0xFFF6C566)
        StressBand.HIGH -> Color(0xFFF28A78)
    } else when (band) {
        StressBand.CALM -> Color(0xFF2B5FD9)
        StressBand.BALANCED -> Color(0xFF13806F)
        StressBand.ELEVATED -> Color(0xFFA86A00)
        StressBand.HIGH -> Color(0xFFC6432F)
    }

    fun text(v: Double): Color = text(StressBand.of(v))

    /** Fills behind white text (chart pills). */
    fun deep(band: StressBand): Color = when (band) {
        StressBand.CALM -> Color(0xFF2F5FCC)
        StressBand.BALANCED -> Color(0xFF167A6C)
        StressBand.ELEVATED -> Color(0xFF9C6406)
        StressBand.HIGH -> Color(0xFFB8402D)
    }

    /** Ink on a filled calendar day: dark on every level colour (all four clear 4.5:1 against it). */
    val onFill = Color(0xFF0E1218)

    /** More stress than usual. */
    val up: Color get() = text(StressBand.HIGH)
    /** Calmer than usual. */
    val down: Color get() = text(StressBand.CALM)

    /** Where each level sits on 0 to 3, as a fraction, for gradient stops. */
    private fun stops(alpha: (StressBand) -> Float): Array<Pair<Float, Color>> = arrayOf(
        0f to of(StressBand.CALM).copy(alpha = alpha(StressBand.CALM)),
        (0.55f / 3f) to of(StressBand.CALM).copy(alpha = alpha(StressBand.CALM)),
        (1.25f / 3f) to of(StressBand.BALANCED).copy(alpha = alpha(StressBand.BALANCED)),
        (1.75f / 3f) to of(StressBand.ELEVATED).copy(alpha = alpha(StressBand.ELEVATED)),
        (2.45f / 3f) to of(StressBand.HIGH).copy(alpha = alpha(StressBand.HIGH)),
        1f to of(StressBand.HIGH).copy(alpha = alpha(StressBand.HIGH)),
    )

    /** Calm on the left to high on the right, blending between the levels' centres. */
    fun scaleBrush(left: Float, right: Float, alpha: (StressBand) -> Float = { 1f }): Brush =
        Brush.horizontalGradient(*stops(alpha), startX = left, endX = right)

    /** The same ramp upright: [top] is where 3 sits, [bottom] where 0 sits. */
    fun lineBrush(top: Float, bottom: Float, alpha: (StressBand) -> Float = { 1f }): Brush {
        val s = stops(alpha).map { (f, c) -> (1f - f) to c }.reversed().toTypedArray()
        return Brush.verticalGradient(*s, startY = top, endY = bottom)
    }

    /** The soft area under a line: the level colours, fading toward zero. */
    fun fillBrush(top: Float, bottom: Float): Brush = Brush.verticalGradient(
        0f to of(StressBand.HIGH).copy(alpha = 0.30f),
        (1f - 1.75f / 3f) to of(StressBand.ELEVATED).copy(alpha = 0.24f),
        (1f - 1.25f / 3f) to of(StressBand.BALANCED).copy(alpha = 0.18f),
        (1f - 0.5f / 3f) to of(StressBand.CALM).copy(alpha = 0.10f),
        1f to of(StressBand.CALM).copy(alpha = 0.02f),
        startY = top, endY = bottom,
    )
}

internal fun oneDp(v: Double): String = "%.1f".format(Locale.US, v)

/** 45 min, 3h 20m. */
internal fun hm(minutes: Double): String {
    val m = minutes.roundToInt()
    return if (m < 60) "$m min" else "${m / 60}h %02dm".format(Locale.US, m % 60)
}

/** +40m, -1h 05m: a change in minutes, compact. */
internal fun signedShort(minutes: Double): String {
    val m = abs(minutes).roundToInt()
    val body = if (m < 60) "${m}m" else "${m / 60}h %02dm".format(Locale.US, m % 60)
    return (if (minutes < 0) "-" else "+") + body
}

/** Standard card surface: rounded, softly shadowed, with the lit hairline edge. */
internal fun Modifier.stressCard(shape: Shape = RoundedCornerShape(24.dp)): Modifier = this
    .fillMaxWidth()
    .cardSurface(shape)

/** The current instant, ticking over on each new minute so "Now" labels and "ago" times stay true. */
@Composable
internal fun rememberMinuteTicker(): Instant {
    val now by produceState(Instant.now()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
            value = Instant.now()
        }
    }
    return now
}

private val hourFmt = DateTimeFormatter.ofPattern("ha", Locale.US)
private val axisDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val pillDay = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val stressChartDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.US)
private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)

/** "12a", "6p": the chart's hour labels. */
private fun hourLabel(t: java.time.ZonedDateTime): String = hourFmt.format(t).lowercase(Locale.US).removeSuffix("m")

/** A headline as text: the lead bold in its colour, the rest plain. */
private fun headlineText(h: Headline, plain: Color): AnnotatedString = buildAnnotatedString {
    val leadColor = when {
        h.band != null -> StressInk.text(h.band)
        h.up == true -> StressInk.up
        h.up == false -> StressInk.down
        else -> Palette.accent
    }
    withStyle(SpanStyle(color = leadColor, fontWeight = FontWeight.SemiBold)) { append(h.lead) }
    withStyle(SpanStyle(color = plain)) { append(h.rest) }
}

/** A section title between cards, with an optional one-line note. */
@Composable
internal fun StressTitle(text: String, note: AnnotatedString? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 2.dp, start = 4.dp, end = 4.dp)) {
        Text(text, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 20.sp), color = Palette.textPrimary)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A chart pill's text: the first part lighter, the second bold, both white. */
private fun pillLabel(lead: String, value: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.82f), fontWeight = FontWeight.Medium)) { append(lead) }
    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(value) }
}

/** A smooth curve through the points (horizontal-tangent cubics, no overshoot past neighbours). */
private fun smoothPath(pts: List<Offset>): Path = Path().apply {
    if (pts.isEmpty()) return@apply
    moveTo(pts[0].x, pts[0].y)
    for (k in 1 until pts.size) {
        val a = pts[k - 1]
        val b = pts[k]
        val m = (a.x + b.x) / 2
        cubicTo(m, a.y, m, b.y, b.x, b.y)
    }
}

// ---------------------------------------------------------------------------------------------
// Hero: the day on a calm-to-high scale.
// ---------------------------------------------------------------------------------------------

/**
 * The top of the screen: the level word large in its colour, one line against the usual, when it
 * was last updated, then the whole scale with the usual range, today's average and the latest
 * reading, and the change pill that opens what drove it.
 */
@Composable
internal fun StressHero(
    avg: Double?,
    now: Double?,
    usual: UsualStress?,
    line: Headline?,
    updated: String,
    onChange: (() -> Unit)?,
) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Palette.surface)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (avg == null) {
                Text("Not enough yet", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 40.sp, letterSpacing = (-0.8).sp), color = Palette.textSecondary)
                Text("Stress shows after a few hours of wear", style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(20.dp))
                StressScale(null, null, null, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
                return@Column
            }
            Text(
                if (line != null) headlineText(line, Palette.textPrimary) else AnnotatedString("Average while awake, outside workouts"),
                style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            Text(updated, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2)
            Spacer(Modifier.height(18.dp))
            StressScale(avg, now, usual, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
            if (usual != null && onChange != null) {
                Spacer(Modifier.height(14.dp))
                ChangePill(avg - usual.mean, usual.weekday, onChange)
            }
        }
    }
}

@Composable
private fun ChangePill(change: Double, weekday: Boolean, onClick: () -> Unit) {
    GlassCapsule(onClick, minHeight = 40.dp, padding = PaddingValues(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), gap = 0.dp) {
        val steady = abs(change) < 0.05
        if (!steady) {
            ChangeTriangle(up = change > 0, color = if (change > 0) StressInk.up else StressInk.down)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            buildAnnotatedString {
                if (steady) {
                    append("Right at your usual")
                } else {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = if (change > 0) StressInk.up else StressInk.down)) { append(oneDp(abs(change))) }
                    append(if (change > 0) " above" else " below")
                    append(if (weekday) " your usual for today" else " your usual")
                }
                append(", what drove it")
            },
            style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1,
        )
        Spacer(Modifier.width(2.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Palette.textMuted)
    }
}

/** A small rounded triangle, shaded top to bottom, that pops in and settles. */
@Composable
internal fun ChangeTriangle(up: Boolean, color: Color, width: Dp = 11.dp) {
    val pop = rememberReveal(up)
    LaunchedEffect(up) { pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 420f)) }
    Canvas(
        Modifier.size(width, width * 0.9f).graphicsLayer {
            scaleX = pop.value; scaleY = pop.value
            translationY = (1f - pop.value) * (if (up) 4.dp.toPx() else -4.dp.toPx())
        },
    ) {
        val w = size.width
        val h = size.height
        val path = android.graphics.Path().apply {
            if (up) { moveTo(w / 2, 0f); lineTo(w, h); lineTo(0f, h) } else { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w / 2, h) }
            close()
        }
        val top = color.copy(red = (color.red + 0.08f).coerceAtMost(1f), green = (color.green + 0.08f).coerceAtMost(1f))
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.FILL
            pathEffect = android.graphics.CornerPathEffect(2.2.dp.toPx())
            shader = android.graphics.LinearGradient(0f, 0f, 0f, h, top.toArgb(), color.toArgb(), android.graphics.Shader.TileMode.CLAMP)
        }
        drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
    }
}

/**
 * The whole scale, calm to high: a gradient capsule with a tick every 0.1 (longer where the levels
 * change), the level names beneath, the usual range as a soft band around the capsule, today's
 * average as the knob and the latest reading as a small "Now" pin above it.
 */
@Composable
internal fun StressScale(value: Double?, now: Double?, usual: UsualStress?, modifier: Modifier, compact: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val knob by animateFloatAsState((value ?: 0.0).toFloat(), spring(dampingRatio = 0.75f, stiffness = 120f), label = "knob")
    val pin by animateFloatAsState((now ?: value ?: 0.0).toFloat(), spring(dampingRatio = 0.8f, stiffness = 140f), label = "pin")
    val appear = rememberReveal()
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val ink = Palette.ink
    val muted = Palette.textMuted
    val secondary = Palette.textSecondary
    val dark = Palette.isDark
    val surface = Palette.surface
    val track = Palette.track
    val current = value?.let { StressBand.of(it) }
    val bandText = StressBand.entries.associateWith { StressInk.text(it) }
    Canvas(modifier.height(if (compact) 64.dp else 86.dp)) {
        val pad = 14.dp.toPx()
        val left = pad
        val right = size.width - pad
        fun x(v: Double) = left + (v / 3.0).toFloat().coerceIn(0f, 1f) * (right - left)
        val capH = 14.dp.toPx()
        val cy = (if (compact) 24.dp else 30.dp).toPx()
        val top = cy - capH / 2

        // The usual range: a soft halo around the capsule, named above.
        var usedLabels = mutableListOf<ClosedFloatingPointRange<Float>>()
        if (usual != null) {
            val ul = x(usual.low) - 6.dp.toPx()
            val ur = maxOf(x(usual.high) + 6.dp.toPx(), ul + 14.dp.toPx())
            val h = capH + 14.dp.toPx()
            drawRoundRect(ink.copy(alpha = if (dark) 0.10f else 0.07f), Offset(ul, cy - h / 2), Size(ur - ul, h), CornerRadius(h / 2))
            drawRoundRect(ink.copy(alpha = if (dark) 0.22f else 0.16f), Offset(ul, cy - h / 2), Size(ur - ul, h), CornerRadius(h / 2), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))))
        }

        // The capsule, lit like a pressable button.
        drawRoundRect(Color.Black.copy(alpha = if (dark) 0.35f else 0.08f), Offset(left, top + 1.5.dp.toPx()), Size(right - left, capH), CornerRadius(capH / 2))
        if (value == null) {
            drawRoundRect(track, Offset(left, top), Size(right - left, capH), CornerRadius(capH / 2))
        } else {
            drawRoundRect(StressInk.scaleBrush(left, right) { 0.35f + 0.65f * appear.value }, Offset(left, top), Size(right - left, capH), CornerRadius(capH / 2))
        }
        drawRoundRect(Color.White.copy(alpha = if (dark) 0.18f else 0.35f), Offset(left + capH / 2, top + 1.5.dp.toPx()), Size(right - left - capH, 1.2.dp.toPx()), CornerRadius(1.dp.toPx()))

        // Ticks beneath: every 0.1, longer where a level begins.
        val tickTop = top + capH + 5.dp.toPx()
        for (k in 0..30) {
            val v = k / 10.0
            val edge = k == 0 || k == 10 || k == 15 || k == 20 || k == 30
            val len = (if (edge) 7.0 else 3.5).dp.toPx()
            drawLine(muted.copy(alpha = if (edge) 0.7f else 0.35f), Offset(x(v), tickTop), Offset(x(v), tickTop + len), (if (edge) 1.3.dp.toPx() else 1.dp.toPx()), cap = StrokeCap.Round)
        }

        // Level names, the current one bold in its colour.
        if (!compact) {
            StressBand.entries.forEach { b ->
                val on = b == current
                val tl = measurer.measure(b.label, TextStyle(fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) bandText.getValue(b) else secondary))
                val cx = x(b.mid).coerceIn(left + tl.size.width / 2f, right - tl.size.width / 2f)
                drawText(tl, topLeft = Offset(cx - tl.size.width / 2, tickTop + 10.dp.toPx()))
            }
        }

        if (value == null) return@Canvas

        // Now: a small pin above the capsule at the latest reading.
        if (now != null) {
            val px = x(pin.toDouble())
            val tipY = top - 3.dp.toPx()
            val w = 5.dp.toPx()
            val tri = Path().apply { moveTo(px, tipY); lineTo(px - w, tipY - 7.dp.toPx()); lineTo(px + w, tipY - 7.dp.toPx()); close() }
            drawPath(tri, ink.copy(alpha = 0.85f))
            val tl = measurer.measure("Now", TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = ink.copy(alpha = 0.85f)))
            val lx = (px - tl.size.width / 2).coerceIn(0f, size.width - tl.size.width)
            val ly = tipY - 8.dp.toPx() - tl.size.height
            drawText(tl, topLeft = Offset(lx, ly))
            usedLabels += lx..(lx + tl.size.width)
        }
        if (usual != null) {
            val tl = measurer.measure("Your usual", TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = secondary))
            val mid = (x(usual.low) + x(usual.high)) / 2
            val y = cy - (capH + 14.dp.toPx()) / 2 - 3.dp.toPx() - tl.size.height
            val tries = listOf(mid - tl.size.width / 2, x(usual.low) - 6.dp.toPx() - tl.size.width - 4.dp.toPx(), x(usual.high) + 10.dp.toPx())
            val free = tries.map { it.coerceIn(0f, size.width - tl.size.width) }.firstOrNull { l ->
                usedLabels.none { r -> l < r.endInclusive + 6.dp.toPx() && l + tl.size.width > r.start - 6.dp.toPx() }
            }
            if (free != null) drawText(tl, topLeft = Offset(free, y))
        }

        // Today's average: a ringed knob on the capsule.
        val kx = x(knob.toDouble())
        val k = Offset(kx, cy)
        val kc = StressInk.of(knob.toDouble())
        drawCircle(Color.Black.copy(alpha = if (dark) 0.40f else 0.14f), 12.dp.toPx(), k.copy(y = k.y + 1.5.dp.toPx()))
        drawCircle(if (dark) Color.White else surface, 12.dp.toPx(), k)
        drawCircle(kc, 8.dp.toPx(), k)
        drawCircle(Color.White.copy(alpha = 0.45f), 2.dp.toPx(), Offset(k.x - 2.5.dp.toPx(), k.y - 2.5.dp.toPx()))
    }
}

// ---------------------------------------------------------------------------------------------
// Through the day: the line, then the parts of the day.
// ---------------------------------------------------------------------------------------------

/**
 * The day as one smooth area coloured by level, from midnight to the latest reading: sleep as a
 * soft band with a moon, workouts hatched (stress isn't read there), a pulsing point at the
 * newest reading and a scrub that reports the time and level. [part] zooms to a part of the day.
 */
@Composable
internal fun StressDayChart(day: DayMetrics, stress: StressSummary, zone: ZoneId, now: Instant, part: DayPart?, onShowAll: () -> Unit) {
    val buckets = remember(stress) { StressMath.buckets(stress.points) }
    if (buckets.size < 2) return
    val segments = remember(buckets) { StressMath.lineSegments(buckets) }
    val sleeps = remember(buckets) { StressMath.contextRuns(buckets, StressContext.SLEEP) }
    val workouts = remember(day.workouts, buckets) {
        day.workouts.map { Stretch(it.start, it.end) }.ifEmpty { StressMath.contextRuns(buckets, StressContext.ACTIVITY) }
    }
    val dayStart = remember(day.date, zone) { day.date.atStartOfDay(zone).toInstant() }
    val daySec = remember(day.date, zone) { Duration.between(dayStart, day.date.plusDays(1).atStartOfDay(zone).toInstant()).seconds.toFloat() }
    val target = part?.let { Duration.between(dayStart, it.start(day.date, zone)).seconds.toFloat() to Duration.between(dayStart, it.end(day.date, zone)).seconds.toFloat() }
        ?: (0f to daySec)
    val fromS = animateFloatAsState(target.first, spring(dampingRatio = 0.9f, stiffness = 220f), label = "from")
    val toS = animateFloatAsState(target.second, spring(dampingRatio = 0.9f, stiffness = 220f), label = "to")
    val isToday = now < dayStart.plusSeconds(daySec.toLong()) && now >= dayStart
    val latest = buckets.last()
    val live = isToday && Duration.between(latest.time, now).toMinutes() <= 45 && latest.context != StressContext.ACTIVITY

    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val reduceMotion = rememberReduceMotion()
    val reveal = rememberReveal(day.date.toEpochDay())
    LaunchedEffect(day.date, reduceMotion) {
        if (reduceMotion) reveal.snapTo(1f)
        else reveal.animateTo(1f, tween(1000, easing = FastOutSlowInEasing))
    }
    var scrub by remember(stress) { mutableStateOf<Int?>(null) }
    val scrubbing by remember(stress) { derivedStateOf { scrub != null } }
    val ink = Palette.ink
    val muted = Palette.textMuted
    val grid = Palette.grid
    val dark = Palette.isDark
    val surface = Palette.surface
    val bandText = StressBand.entries.associateWith { StressInk.text(it) }
    val gutterDp = 50.dp
    val plotTopDp = 34.dp
    val plotBottomDp = 26.dp
    val peak = remember(buckets, part, day.date, zone) {
        val start = part?.start(day.date, zone)
        val end = part?.end(day.date, zone)
        buckets.asSequence().filter { it.context == StressContext.OTHER &&
            (start == null || it.time >= start) && (end == null || it.time < end) }.maxByOrNull { it.level }
    }
    val bucketSeconds = remember(buckets, dayStart) {
        FloatArray(buckets.size) { Duration.between(dayStart, buckets[it].time).seconds.toFloat() }
    }
    val selectable = remember(buckets) { buckets.indices.filter { buckets[it].context != StressContext.ACTIVITY } }
    fun nearest(px: Float, plotW: Float): Int? {
        val start = fromS.value
        val span = (toS.value - start).coerceAtLeast(60f)
        val time = start + px / plotW.coerceAtLeast(1f) * span
        return selectable.minByOrNull { abs(bucketSeconds[it] - time) }
    }

    Column(Modifier.stressCard().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
        if (part == null) Text(day.date.format(stressChartDate), style = MaterialTheme.typography.titleMedium,
            color = Palette.textPrimary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(part?.label ?: if (isToday) "Today’s stress" else "Daily stress", Modifier.weight(1f),
                style = if (part == null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                color = if (part == null) Palette.textSecondary else Palette.textPrimary)
            if (part != null) {
                Text(
                    "Show whole day",
                    Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onShowAll).padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.accent,
                )
            } else if (peak != null) {
                Text(
                    buildAnnotatedString {
                        append("Peak ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = StressInk.text(peak.level))) { append(oneDp(peak.level)) }
                        append(" at ${peak.time.formatCompact(zone)}")
                    },
                    style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(220.dp)) {
            Canvas(
                Modifier.matchParentSize()
                    .pointerInput(buckets, dayStart) {
                        detectHorizontalDragGestures(
                            onDragStart = { scrub = nearest(it.x, size.width - gutterDp.toPx()); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                            onDragEnd = { scrub = null },
                            onDragCancel = { scrub = null },
                            onHorizontalDrag = { change, _ ->
                                val i = nearest(change.position.x, size.width - gutterDp.toPx())
                                if (i != scrub) { scrub = i; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            },
                        )
                    }
                    .pointerInput(buckets, dayStart) {
                        detectTapGestures { o ->
                            val i = nearest(o.x, size.width - gutterDp.toPx())
                            scrub = if (scrub == i) null else i
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
            ) {
                val plotW = size.width - gutterDp.toPx()
                val top = plotTopDp.toPx()
                val bottom = size.height - plotBottomDp.toPx()
                val f0 = fromS.value
                val span = (toS.value - f0).coerceAtLeast(60f)
                fun x(t: Instant) = (Duration.between(dayStart, t).seconds - f0) / span * plotW
                fun y(v: Double) = bottom - (v / 3.0).toFloat().coerceIn(0f, 1f) * (bottom - top)
                val label = TextStyle(fontSize = 10.sp, color = muted)

                // Level boundaries and their names down the right.
                listOf(1.0, 1.5, 2.0).forEach { v -> drawLine(grid, Offset(0f, y(v)), Offset(plotW, y(v)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))) }
                drawLine(grid, Offset(0f, bottom), Offset(plotW, bottom), 1.dp.toPx())
                StressBand.entries.forEach { b ->
                    val tl = measurer.measure(b.label, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, color = bandText.getValue(b).copy(alpha = 0.9f)))
                    drawText(tl, topLeft = Offset(plotW + 8.dp.toPx(), y(b.mid) - tl.size.height / 2))
                }

                clipRect(right = plotW) {
                    // Sleep: a soft band with a moon.
                    val corner = CornerRadius(10.dp.toPx())
                    sleeps.forEach { s ->
                        val x0 = x(s.start) - 4.dp.toPx(); val x1 = x(s.end) + 4.dp.toPx()
                        if (x1 < 0 || x0 > plotW) return@forEach
                        drawRoundRect(StressInk.of(StressBand.CALM).copy(alpha = if (dark) 0.10f else 0.07f), Offset(x0, top - 22.dp.toPx()), Size((x1 - x0).coerceAtLeast(4.dp.toPx()), bottom - top + 22.dp.toPx()), corner)
                        if (x1 - x0 > 22.dp.toPx() && !scrubbing) {
                            val mx = maxOf(x0, 0f) + 12.dp.toPx()
                            drawMoon(Offset(mx, top - 11.dp.toPx()), 5.dp.toPx(), bandText.getValue(StressBand.CALM))
                            val tl = measurer.measure("Sleep", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, color = bandText.getValue(StressBand.CALM)))
                            if (x1 - mx > tl.size.width + 18.dp.toPx()) drawText(tl, topLeft = Offset(mx + 9.dp.toPx(), top - 11.dp.toPx() - tl.size.height / 2))
                        }
                    }
                    // Workouts: hatched blocks, left out of stress.
                    workouts.forEach { w ->
                        val x0 = x(w.start); val x1 = maxOf(x(w.end), x0 + 4.dp.toPx())
                        if (x1 < 0 || x0 > plotW) return@forEach
                        val r = CornerRadius(6.dp.toPx())
                        drawRoundRect(ink.copy(alpha = 0.035f), Offset(x0, top), Size(x1 - x0, bottom - top), r)
                        clipRect(left = x0, top = top, right = x1, bottom = bottom) {
                            val step = 6.dp.toPx()
                            var sx = x0 - (bottom - top)
                            while (sx < x1) {
                                drawLine(ink.copy(alpha = if (dark) 0.16f else 0.11f), Offset(sx, bottom), Offset(sx + (bottom - top), top), 1.dp.toPx())
                                sx += step
                            }
                        }
                        drawRoundRect(ink.copy(alpha = 0.14f), Offset(x0, top), Size(x1 - x0, bottom - top), r, style = Stroke(1.dp.toPx()))
                        if (!scrubbing) {
                            val tl = measurer.measure("Workout", label)
                            if (x1 - x0 > tl.size.width + 4.dp.toPx()) drawText(tl, topLeft = Offset(x0 + 2.dp.toPx(), top - 4.dp.toPx() - tl.size.height))
                        }
                    }

                    // The line and its area, drawing in from the left.
                    clipRect(right = plotW * reveal.value + 8.dp.toPx()) {
                        segments.forEach { seg ->
                            val pts = seg.map { Offset(x(it.time), y(it.level)) }
                            if (pts.size == 1) {
                                drawCircle(StressInk.of(seg[0].level), 2.6.dp.toPx(), pts[0])
                                return@forEach
                            }
                            val line = smoothPath(pts)
                            val area = Path().apply { addPath(line); lineTo(pts.last().x, bottom); lineTo(pts.first().x, bottom); close() }
                            drawPath(area, StressInk.fillBrush(y(3.0), y(0.0)))
                            drawPath(line, StressInk.lineBrush(y(3.0), y(0.0)), style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }

                    // Where today is now; nothing is drawn past it.
                    if (isToday) {
                        val nx = x(now)
                        if (nx in 0f..plotW) drawLine(ink.copy(alpha = 0.18f), Offset(nx, top), Offset(nx, bottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
                    }
                }

                // Hour labels: 12a 6a 12p 6p for the day, every two hours for a part.
                val stepH = if (span <= 7 * 3600f) 2L else 6L
                var tick = day.date.atStartOfDay(zone)
                val end = day.date.plusDays(1).atStartOfDay(zone)
                while (tick < end) {
                    val tx = x(tick.toInstant())
                    if (tick.hour % stepH.toInt() == 0 && tx >= -1f && tx <= plotW - 4.dp.toPx()) {
                        val tl = measurer.measure(hourLabel(tick), label)
                        drawLine(grid, Offset(tx, bottom), Offset(tx, bottom + 4.dp.toPx()), 1.dp.toPx())
                        drawText(tl, topLeft = Offset((tx - tl.size.width / 2).coerceIn(0f, plotW - tl.size.width), bottom + 8.dp.toPx()))
                    }
                    tick = tick.plusHours(1)
                }
            }
            // Only animate the live marker while its point is actually in the visible interval.
            val showPulse by remember(live, reduceMotion, reveal, bucketSeconds, fromS, toS) {
                derivedStateOf {
                    live && !reduceMotion && reveal.value > .98f && bucketSeconds.last() in fromS.value..toS.value
                }
            }
            val ring = remember { Animatable(1f) }
            LaunchedEffect(showPulse && !scrubbing) {
                ring.snapTo(1f)
                if (!showPulse || scrubbing) return@LaunchedEffect
                repeat(3) { ring.snapTo(0f); ring.animateTo(1f, tween(1800, easing = LinearEasing)) }
            }
            // Isolate the marker and scrubber so the paths, labels and gradients below stay recorded.
            Canvas(Modifier.matchParentSize().graphicsLayer()) {
                val plotW = size.width - gutterDp.toPx()
                val top = plotTopDp.toPx()
                val bottom = size.height - plotBottomDp.toPx()
                val f0 = fromS.value
                val span = (toS.value - f0).coerceAtLeast(60f)
                fun x(i: Int) = (bucketSeconds[i] - f0) / span * plotW
                fun y(v: Double) = bottom - (v / 3.0).toFloat().coerceIn(0f, 1f) * (bottom - top)
                val labelRow = 10.dp.toPx()
                // The newest reading: a point that breathes while it's live.
                if (reveal.value > 0.98f) {
                    val p = Offset(x(buckets.lastIndex), y(latest.level))
                    if (p.x in 0f..plotW && latest.context != StressContext.ACTIVITY) {
                        val c = StressInk.of(latest.level)
                        if (live) {
                            ring.value.takeIf { it < 1f }?.let { phase ->
                                drawCircle(c.copy(alpha = 0.35f * (1f - phase)), 6.dp.toPx() + 12.dp.toPx() * phase, p)
                            }
                            if (!scrubbing) {
                                val tl = measurer.measure("Now", TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ink.copy(alpha = 0.8f)))
                                val ly = (p.y - 16.dp.toPx() - tl.size.height).coerceAtLeast(top - 2.dp.toPx())
                                drawText(tl, topLeft = Offset((p.x - tl.size.width / 2).coerceIn(0f, plotW - tl.size.width), ly))
                            }
                        }
                        drawCircle(Color.Black.copy(alpha = 0.14f), 6.5.dp.toPx(), p.copy(y = p.y + 1.dp.toPx()))
                        drawCircle(if (dark) Color.White else surface, 6.5.dp.toPx(), p)
                        drawCircle(c, 4.3.dp.toPx(), p)
                    }
                }

                // Scrubbed slice: a guide line, the point, and the time and level in a pill.
                scrub?.let { i ->
                    val b = buckets[i]
                    val f = Offset(x(i), y(b.level))
                    val band = StressBand.of(b.level)
                    drawLine(ink.copy(alpha = 0.45f), Offset(f.x, top), Offset(f.x, bottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                    drawCircle(Color.Black.copy(alpha = 0.14f), 7.dp.toPx(), f.copy(y = f.y + 1.dp.toPx()))
                    drawCircle(Color.White, 7.dp.toPx(), f)
                    drawCircle(StressInk.of(band), 4.8.dp.toPx(), f)
                    val what = if (b.context == StressContext.SLEEP) "Asleep, ${band.label.lowercase(Locale.US)} " else "${band.label} "
                    val pill = pillLabel(b.time.formatCompact(zone) + "  ", what + oneDp(b.level))
                    val pw = chartPillWidth(measurer, pill)
                    drawChartPill(measurer, pill, (f.x - pw / 2).coerceIn(0f, size.width - pw), labelRow, StressInk.deep(band))
                }
            }
        }
        // A key, only for what's on the chart.
        val hasSleep = sleeps.isNotEmpty()
        val hasWorkout = workouts.isNotEmpty()
        if (hasSleep || hasWorkout) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasSleep) KeyItem("Sleep") { drawRoundRect(StressInk.of(StressBand.CALM).copy(alpha = 0.22f), cornerRadius = CornerRadius(3.dp.toPx())) }
                if (hasWorkout) KeyItem("Workout, not counted") {
                    drawRoundRect(ink.copy(alpha = 0.2f), cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.dp.toPx()))
                    clipRect {
                        var sx = -size.height
                        while (sx < size.width) { drawLine(ink.copy(alpha = 0.3f), Offset(sx, size.height), Offset(sx + size.height, 0f), 1.dp.toPx()); sx += 4.dp.toPx() }
                    }
                }
            }
        }
    }
}

/** A crescent moon: a disc with a smaller one cut out of its upper right. */
private fun DrawScope.drawMoon(center: Offset, r: Float, color: Color) {
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(center.x + r * 0.55f, center.y - r * 0.45f), r * 0.85f)) }
    val moon = Path().apply { op(disc, bite, PathOperation.Difference) }
    drawPath(moon, color)
}

@Composable
private fun KeyItem(label: String, swatch: DrawScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp, 10.dp), onDraw = swatch)
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}

/** Morning, afternoon, evening and night as a two by two grid; tap one to zoom the chart to it. */
@Composable
internal fun DayPartTiles(parts: List<PartView>, current: DayPart?, selected: DayPart?, zone: ZoneId, onSelect: (DayPart?) -> Unit) {
    if (parts.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        parts.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // A part on its own takes the full width rather than leaving a gap beside it.
                row.forEach { p ->
                    PartTile(p, p.part == current, p.part == selected, zone, Modifier.weight(1f)) { onSelect(if (selected == p.part) null else p.part) }
                }
            }
        }
    }
}

@Composable
private fun PartTile(v: PartView, isNow: Boolean, selected: Boolean, zone: ZoneId, modifier: Modifier, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    val band = StressBand.of(v.average)
    val ring = Palette.ink
    Column(
        modifier
            .pressSquish(0.97f)
            .stressCard(shape)
            .then(if (selected) Modifier.border(1.5.dp, ring.copy(alpha = 0.55f), shape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = if (selected) "Show whole day" else "Zoom to ${v.part.label.lowercase(Locale.US)}", onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(v.part.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1)
            if (isNow) Text("Now", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Palette.accent)
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(band.label, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 21.sp, letterSpacing = (-0.3).sp), color = StressInk.text(band), maxLines = 1)
            Spacer(Modifier.width(6.dp))
            Text(oneDp(v.average), Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
        }
        Spacer(Modifier.height(6.dp))
        StressSparkline(v.spark, Modifier.fillMaxWidth().height(30.dp))
        Spacer(Modifier.height(6.dp))
        Row {
            Text(
                buildAnnotatedString {
                    append("Peak ")
                    withStyle(SpanStyle(color = Palette.textPrimary, fontWeight = FontWeight.Medium)) { append(v.peakTime.formatCompact(zone)) }
                },
                Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1,
            )
            Text(hm(v.minutes), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1)
        }
    }
}

/** A small area line on a fixed 0 to 3 scale so tiles compare at a glance. */
@Composable
internal fun StressSparkline(buckets: List<StressBucket>, modifier: Modifier) {
    Canvas(modifier) {
        if (buckets.isEmpty()) return@Canvas
        val t0 = buckets.first().time
        val span = Duration.between(t0, buckets.last().time).seconds.toFloat().coerceAtLeast(60f)
        fun y(v: Double) = size.height - (v / 3.0).toFloat().coerceIn(0f, 1f) * (size.height - 3.dp.toPx()) - 1.5.dp.toPx()
        StressMath.segments(buckets).forEach { seg ->
            val pts = seg.map { Offset(Duration.between(t0, it.time).seconds / span * size.width, y(it.level)) }
            if (pts.size == 1) { drawCircle(StressInk.of(seg[0].level), 2.dp.toPx(), pts[0]); return@forEach }
            val line = smoothPath(pts)
            val area = Path().apply { addPath(line); lineTo(pts.last().x, size.height); lineTo(pts.first().x, size.height); close() }
            drawPath(area, StressInk.fillBrush(y(3.0), y(0.0)))
            drawPath(line, StressInk.lineBrush(y(3.0), y(0.0)), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Time in each level: the balance of the waking day.
// ---------------------------------------------------------------------------------------------

/**
 * The waking day as one segmented capsule (calm, balanced, elevated, high), a headline about the
 * biggest share against the usual, then each level with its minutes, share and change from usual.
 */
@Composable
internal fun TimeInLevelsCard(today: Map<StressBand, Double>, typical: Map<StressBand, Double>?, soFar: Boolean, longestHigh: Stretch?, zone: ZoneId) {
    val total = today.values.sum()
    if (total < 1) return
    val grow = rememberReveal()
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val measurer = rememberTextMeasurer()
    val headline = StressMath.levelsHeadline(today, typical, soFar)
    Column(Modifier.stressCard().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp)) {
        Text("Time in each level", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Text(
            if (soFar) "Waking hours so far, outside workouts" else "Waking hours, outside workouts",
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        if (headline != null) {
            Text(
                headlineText(headline, Palette.textPrimary),
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 20.sp, letterSpacing = (-0.2).sp, lineHeight = 26.sp),
                color = Palette.textPrimary,
            )
            Spacer(Modifier.height(12.dp))
        }
        // The balance: one capsule, a segment per level, its share inside when there's room.
        Canvas(Modifier.fillMaxWidth().height(30.dp).semantics { contentDescription = "Share of the waking day in each level" }) {
            val gap = 3.dp.toPx()
            val h = size.height
            val parts = StressBand.entries.map { it to ((today[it] ?: 0.0) / total).toFloat() }.filter { it.second > 0.004f }
            val usable = size.width - gap * (parts.size - 1)
            var x = 0f
            val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width * grow.value, h, CornerRadius(h / 2))) }
            clipPath(clip) {
                parts.forEach { (b, share) ->
                    val w = usable * share
                    drawRoundRect(StressInk.of(b), Offset(x, 0f), Size(w, h), CornerRadius(5.dp.toPx()))
                    drawRect(Color.White.copy(alpha = 0.22f), Offset(x, 0f), Size(w, 1.2.dp.toPx()))
                    val pct = "${(share * 100).roundToInt()}%"
                    val tl = measurer.measure(pct, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = StressInk.onFill))
                    if (w > tl.size.width + 12.dp.toPx() && grow.value > 0.95f) drawText(tl, topLeft = Offset(x + (w - tl.size.width) / 2, (h - tl.size.height) / 2))
                    x += w + gap
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        StressBand.entries.forEachIndexed { i, b ->
            val mins = today[b] ?: 0.0
            val base = typical?.get(b)
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(b.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = StressInk.text(b))
                Text(hm(mins), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 16.sp), color = Palette.textPrimary)
                Text(
                    "${(mins / total * 100).roundToInt()}%",
                    Modifier.width(48.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, textAlign = TextAlign.End,
                )
                if (typical != null) {
                    Spacer(Modifier.width(10.dp))
                    DeltaChip(mins - (base ?: 0.0), b, Modifier.width(76.dp))
                }
            }
        }
        if (typical != null) {
            Text(
                if (soFar) "Change against your typical day by this time" else "Change against your typical day",
                style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (longestHigh != null && longestHigh.length.toMinutes() >= 10) {
            Spacer(Modifier.height(6.dp))
            Text(
                buildAnnotatedString {
                    append("Longest high stretch ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = StressInk.text(StressBand.HIGH))) { append(hm(longestHigh.length.toMinutes().toDouble())) }
                    append(", ${longestHigh.start.formatCompact(zone)} to ${longestHigh.end.formatCompact(zone)}")
                },
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "+40m" against typical: blue when it's calmer than usual, coral when more stressed, quiet when level. */
@Composable
private fun DeltaChip(diff: Double, band: StressBand, modifier: Modifier) {
    val same = abs(diff) < 3
    // More calm is good, more elevated or high is not; balanced is neutral either way.
    val good = when (band) {
        StressBand.CALM -> diff > 0
        StressBand.BALANCED -> null
        else -> diff < 0
    }
    val color = when {
        same || good == null -> Palette.textSecondary
        good -> StressInk.down
        else -> StressInk.up
    }
    Row(modifier, horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (same) {
            Text("Usual", style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
        } else {
            ChangeTriangle(up = diff > 0, color = color, width = 8.dp)
            Spacer(Modifier.width(5.dp))
            Text(signedShort(diff), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Last 30 days: the line, then the month as a calendar.
// ---------------------------------------------------------------------------------------------

/** Day averages for the 30 days up to [selected]: the focused day large, the line with the usual dotted. */
@Composable
internal fun StressHistory(days: List<DayMetrics>, selected: LocalDate) {
    val pts = remember(days, selected) { StressMath.dailyAverages(days, selected) }
    var scrub by remember(pts) { mutableStateOf<Int?>(null) }
    val shown = scrub?.let { pts.getOrNull(it) } ?: pts.lastOrNull()
    val avg = pts.takeIf { it.isNotEmpty() }?.map { it.second }?.average()
    Column(Modifier.stressCard().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                if (shown != null) {
                    val b = StressBand.of(shown.second)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(oneDp(shown.second), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 38.sp, letterSpacing = (-1).sp), color = Palette.textPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(b.label, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = StressInk.text(b))
                    }
                    Text(shown.first.format(pillDay), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                } else {
                    Text("No days yet", style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
                }
            }
            if (avg != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(oneDp(avg), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 20.sp), color = StressInk.text(avg))
                    Text("30-day average", style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (pts.size < 2 || avg == null) {
            Text("The line starts once a second day syncs", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            HistoryLine(pts, avg, selected.minusDays(29), selected, scrub) { scrub = it }
        }
    }
}

@Composable
private fun HistoryLine(pts: List<Pair<LocalDate, Double>>, avg: Double, start: LocalDate, end: LocalDate, scrub: Int?, onScrub: (Int?) -> Unit) {
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val reveal = rememberReveal()
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val total = ChronoUnit.DAYS.between(start, end).coerceAtLeast(1).toFloat()
    val ink = Palette.ink
    val surface = Palette.surface
    val muted = Palette.textMuted
    val grid = Palette.grid
    val dark = Palette.isDark
    val bandText = StressBand.entries.associateWith { StressInk.text(it) }
    val gutter = 50.dp
    var last by remember { mutableStateOf(-1) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(196.dp)
            .pointerInput(pts) {
                val g = gutter.toPx()
                fun nearest(px: Float): Int {
                    val w = size.width - g - 12.dp.toPx()
                    return pts.indices.minBy { abs(6.dp.toPx() + ChronoUnit.DAYS.between(start, pts[it].first) / total * w - px) }
                }
                detectHorizontalDragGestures(
                    onDragStart = { val i = nearest(it.x); last = i; onScrub(i); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
                    onDragEnd = { onScrub(null) },
                    onDragCancel = { onScrub(null) },
                    onHorizontalDrag = { change, _ ->
                        val i = nearest(change.position.x)
                        if (i != last) { last = i; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        onScrub(i)
                    },
                )
            }
            .pointerInput(pts) {
                val g = gutter.toPx()
                detectTapGestures { o ->
                    val w = size.width - g - 12.dp.toPx()
                    val i = pts.indices.minBy { abs(6.dp.toPx() + ChronoUnit.DAYS.between(start, pts[it].first) / total * w - o.x) }
                    onScrub(if (scrub == i) null else i)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
    ) {
        val plotR = size.width - gutter.toPx()
        val top = 34.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val values = pts.map { it.second }
        // Fit the days with some air, at least one level tall, inside 0 to 3.
        val half = maxOf((values.max() - values.min()) * 0.65, 0.5)
        val mid = (values.min() + values.max()) / 2
        val hi = (mid + half).coerceIn(2 * half, 3.0)
        val lo = (hi - 2 * half).coerceAtLeast(0.0)
        fun x(d: LocalDate) = 6.dp.toPx() + ChronoUnit.DAYS.between(start, d) / total * (plotR - 12.dp.toPx())
        fun y(v: Double) = (bottom - ((v - lo) / (hi - lo)) * (bottom - top)).toFloat()
        val axis = TextStyle(color = muted, fontSize = 10.sp)
        listOf(1.0, 1.5, 2.0).filter { it > lo && it < hi }.forEach { v ->
            drawLine(grid, Offset(0f, y(v)), Offset(plotR, y(v)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
        }
        StressBand.entries.forEach { b ->
            val a = maxOf(b.lo, lo)
            val c = minOf(b.hi, hi)
            if (y(a) - y(c) < 13.dp.toPx()) return@forEach
            val tl = measurer.measure(b.label, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, color = bandText.getValue(b).copy(alpha = 0.9f)))
            drawText(tl, topLeft = Offset(plotR + 8.dp.toPx(), y((a + c) / 2) - tl.size.height / 2))
        }
        // The usual: a fine dotted line.
        val ay = y(avg)
        drawLine(ink.copy(alpha = 0.38f), Offset(0f, ay), Offset(plotR, ay), 1.4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())))

        val all = pts.map { Offset(x(it.first), y(it.second)) }
        clipRect(right = all.first().x + (all.last().x - all.first().x) * reveal.value + 6.dp.toPx()) {
            val line = smoothPath(all)
            val area = Path().apply { addPath(line); lineTo(all.last().x, bottom); lineTo(all.first().x, bottom); close() }
            drawPath(area, StressInk.fillBrush(y(3.0), y(0.0)))
            drawPath(line, StressInk.lineBrush(y(3.0), y(0.0)), style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val focus = scrub ?: all.lastIndex
            all.forEachIndexed { k, p ->
                if (k == focus) return@forEachIndexed
                drawCircle(surface, 3.2.dp.toPx(), p)
                drawCircle(StressInk.of(pts[k].second), 3.2.dp.toPx(), p, style = Stroke(1.6.dp.toPx()))
            }
        }
        if (scrub == null) {
            val label = pillLabel("Usual ", oneDp(avg))
            val pw = chartPillWidth(measurer, label)
            val px = (1..9).map { k -> plotR * k / 10f - pw / 2 }.filter { it >= 0f && it + pw <= plotR }.maxByOrNull { left ->
                all.filter { it.x in (left - 8.dp.toPx())..(left + pw + 8.dp.toPx()) }.minOfOrNull { abs(it.y - ay) } ?: Float.MAX_VALUE
            } ?: (plotR / 2 - pw / 2)
            drawChartPill(measurer, label, px, ay, if (dark) Color(0xFF3A3D44) else Color(0xFF4A505B))
        }

        val focus = scrub ?: all.lastIndex
        val f = all[focus]
        val fb = StressBand.of(pts[focus].second)
        if (scrub != null) {
            drawLine(ink.copy(alpha = 0.45f), Offset(f.x, top - 6.dp.toPx()), Offset(f.x, bottom), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
            val pill = pillLabel(pts[focus].first.format(pillDay) + "  ", "${fb.label} ${oneDp(pts[focus].second)}")
            val pw = chartPillWidth(measurer, pill)
            drawChartPill(measurer, pill, (f.x - pw / 2).coerceIn(0f, size.width - pw), 12.dp.toPx(), StressInk.deep(fb))
        }
        drawCircle(Color.Black.copy(alpha = 0.12f), 7.dp.toPx(), f.copy(y = f.y + 1.dp.toPx()))
        drawCircle(Color.White, 7.dp.toPx(), f)
        drawCircle(StressInk.of(fb), 4.8.dp.toPx(), f)

        for (i in 0..3) {
            val d = start.plusDays((total * i / 3).roundToInt().toLong())
            val t = measurer.measure(axisDay.format(d), axis)
            drawText(t, topLeft = Offset((x(d) - t.size.width / 2).coerceIn(0f, plotR - t.size.width), bottom + 8.dp.toPx()))
        }
    }
}

/**
 * A month of days as a calendar: weekday headers, each day a rounded square in its level colour
 * with the date on it, today ringed, the week's average at the end of each row, and a calm to
 * high scale beneath. Tap a day to open it.
 */
@Composable
internal fun StressCalendar(days: List<DayMetrics>, selected: LocalDate, today: LocalDate, onSelectDate: (LocalDate) -> Unit) {
    val byDate = remember(days) { days.mapNotNull { d -> d.stress?.average?.let { d.date to it } }.toMap() }
    var month by rememberSaveable(selected) { mutableStateOf(YearMonth.from(selected)) }
    val haptics = LocalHapticFeedback.current
    val ensure = LocalEnsureDays.current
    LaunchedEffect(month) { ensure((ChronoUnit.DAYS.between(month.atDay(1), today) + 1).toInt().coerceAtLeast(1)) }
    val earliest = YearMonth.from(today.minusDays(365))
    val weeks = remember(month) { StressMath.monthWeeks(month) }
    val ink = Palette.ink
    Column(Modifier.stressCard().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(month.atDay(1).format(monthTitle), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            MonthArrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month", month > earliest) { month = month.minusMonths(1) }
            Spacer(Modifier.width(6.dp))
            MonthArrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month", month < YearMonth.from(today)) { month = month.plusMonths(1) }
        }
        Spacer(Modifier.height(10.dp))
        val gap = 6.dp
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, textAlign = TextAlign.Center)
            }
            Text("Avg", Modifier.width(34.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            weeks.forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                    week.forEach { date ->
                        Box(Modifier.weight(1f).aspectRatio(1f)) {
                            if (date != null) DayCell(date, byDate[date], date == today, date == selected && date != today, date.isAfter(today), ink) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectDate(date)
                            }
                        }
                    }
                    val weekAvg = week.mapNotNull { d -> d?.let { byDate[it] } }.takeIf { it.isNotEmpty() }?.average()
                    Text(
                        weekAvg?.let { oneDp(it) } ?: "",
                        Modifier.width(34.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = weekAvg?.let { StressInk.text(it) } ?: Palette.textMuted, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val inMonth = byDate.filterKeys { YearMonth.from(it) == month }
            val calm = inMonth.values.count { StressBand.of(it) == StressBand.CALM }
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = StressInk.text(StressBand.CALM))) { append("$calm calm ${if (calm == 1) "day" else "days"}") }
                    append(" of ${inMonth.size}")
                },
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1,
            )
            Text("Calm", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
            Spacer(Modifier.width(6.dp))
            StressBand.entries.forEach { b ->
                Box(Modifier.padding(horizontal = 1.5.dp).size(12.dp).clip(RoundedCornerShape(3.5.dp)).background(StressInk.of(b)))
            }
            Spacer(Modifier.width(6.dp))
            Text("High", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
        }
    }
}

@Composable
private fun MonthArrow(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) =
    GlassIconButton(onClick, enabled = enabled, size = 40.dp) { Icon(icon, label, Modifier.size(20.dp)) }

@Composable
private fun DayCell(date: LocalDate, value: Double?, isToday: Boolean, isSelected: Boolean, future: Boolean, ink: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val number = date.dayOfMonth.toString()
    val ring = when {
        isToday -> Modifier.border(2.dp, ink.copy(alpha = 0.85f), RoundedCornerShape(12.dp)).padding(3.dp)
        isSelected -> Modifier.border(1.5.dp, Palette.accent, RoundedCornerShape(12.dp)).padding(3.dp)
        else -> Modifier
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).then(ring)) {
        val cell = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
        when {
            value != null -> Box(
                cell.background(StressInk.of(value)).clickable(role = Role.Button, onClickLabel = "Open ${date.format(pillDay)}", onClick = onClick).pressSquish(0.9f)
                    .semantics { contentDescription = "${date.format(pillDay)}, ${StressBand.of(value).label} ${oneDp(value)}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(number, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = StressInk.onFill)
            }
            future -> Box(cell, contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelMedium, color = Palette.textMuted.copy(alpha = 0.6f))
            }
            else -> Box(cell.border(1.dp, Palette.track, shape), contentAlignment = Alignment.Center) {
                Text(number, style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// What drove it: today against the usual, factor by factor.
// ---------------------------------------------------------------------------------------------

/** One factor in the drivers sheet: where it usually is, where it is today, and which way it pushes. */
internal data class Driver(val name: String, val icon: ImageVector, val usual: String, val today: String, val change: String, val raises: Boolean, val weight: Double)

/** Builds the factors behind the day's stress from the user's own days; only ones that moved. */
internal fun stressDrivers(days: List<DayMetrics>, day: DayMetrics, zone: ZoneId, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now(zone)): List<Driver> {
    val s = day.stress ?: return emptyList()
    val date = day.date
    val out = mutableListOf<Driver>()
    fun rel(today: Double, usual: Double) = if (usual > 0) abs(today - usual) / usual else 0.0
    // A day still in progress is held against other days up to the same time.
    val cutoff = now.toLocalTime().takeIf { now.toLocalDate() == date }
    fun awake(sum: StressSummary): Map<StressLevel, Double> =
        if (cutoff != null) StressMath.minutesBefore(sum, StressContext.OTHER, cutoff, zone) else sum.minutesFor(StressContext.OTHER)

    val highToday = s.minutesFor(StressContext.OTHER)[StressLevel.HIGH] ?: 0.0
    StressMath.usual(days, date) { d -> d.stress?.let { awake(it)[StressLevel.HIGH] } }?.let { u ->
        if (abs(highToday - u) >= 5) out += Driver("High stress while awake", Icons.Outlined.TrendingUp, hm(u), hm(highToday), signedMinutes(highToday - u), highToday > u, rel(highToday, u.coerceAtLeast(10.0)))
    }
    val lowToday = s.minutesFor(StressContext.OTHER)[StressLevel.LOW] ?: 0.0
    StressMath.usual(days, date) { d -> d.stress?.let { awake(it)[StressLevel.LOW] } }?.let { u ->
        if (abs(lowToday - u) >= 10) out += Driver("Calm time while awake", Icons.Outlined.Spa, hm(u), hm(lowToday), signedMinutes(lowToday - u), lowToday < u, rel(lowToday, u.coerceAtLeast(10.0)))
    }
    day.sleep?.asleep?.toMinutes()?.toDouble()?.let { asleep ->
        StressMath.usual(days, date) { it.sleep?.asleep?.toMinutes()?.toDouble() }?.let { u ->
            if (abs(asleep - u) >= 15) out += Driver("Sleep last night", Icons.Outlined.Bedtime, hm(u), hm(asleep), signedMinutes(asleep - u), asleep < u, rel(asleep, u))
        }
    }
    day.avgHr?.toDouble()?.let { hr ->
        StressMath.usual(days, date) { it.avgHr?.toDouble() }?.let { u ->
            if (abs(hr - u) >= 2) out += Driver("Daytime heart rate", Icons.Outlined.FavoriteBorder, "${u.roundToInt()} bpm", "${hr.roundToInt()} bpm", signed((hr - u).roundToInt(), " bpm"), hr > u, rel(hr, u) * 3)
        }
    }
    day.restingHr?.toDouble()?.let { rhr ->
        StressMath.usual(days, date) { it.restingHr?.toDouble() }?.let { u ->
            if (abs(rhr - u) >= 2) out += Driver("Resting heart rate", Icons.Outlined.Speed, "${u.roundToInt()} bpm", "${rhr.roundToInt()} bpm", signed((rhr - u).roundToInt(), " bpm"), rhr > u, rel(rhr, u) * 3)
        }
    }
    // Steps only count up through the day, so they're compared once the day is done.
    day.steps?.toDouble()?.takeIf { cutoff == null }?.let { steps ->
        StressMath.usual(days, date) { it.steps?.toDouble() }?.let { u ->
            if (rel(steps, u) >= 0.15) out += Driver("Steps", Icons.AutoMirrored.Outlined.DirectionsWalk, compactSteps(u), compactSteps(steps), (if (steps >= u) "+" else "-") + compactSteps(abs(steps - u)), steps > u, rel(steps, u) * 0.5)
        }
    }
    return out.sortedByDescending { it.weight }
}

private fun signedMinutes(d: Double): String = (if (d >= 0) "+" else "-") + hm(abs(d))
private fun signed(v: Int, unit: String): String = (if (v >= 0) "+" else "") + v + unit
private fun compactSteps(v: Double): String = if (v >= 1000) "%.1fk".format(Locale.US, v / 1000) else "${v.roundToInt()}"

/**
 * The day against the usual: the change large, the same scale as the hero, then the factors that
 * moved most, each with its usual value, today's, and whether it pushed stress up or eased it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StressDriversSheet(avg: Double, usual: UsualStress, soFar: Boolean, drivers: List<Driver>, onAsk: () -> Unit, onDismiss: () -> Unit) {
    val change = avg - usual.mean
    val band = StressBand.of(avg)
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("What drove it", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.4).sp), color = Palette.textPrimary)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = StressInk.text(band))) { append("${band.label} ${oneDp(avg)}") }
                    append(" against your usual ${oneDp(usual.mean)}${if (soFar) " by now" else ""}")
                },
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Column(Modifier.stressCard(RoundedCornerShape(24.dp)).padding(horizontal = 12.dp, vertical = 14.dp)) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (abs(change) >= 0.05) {
                        ChangeTriangle(up = change > 0, color = if (change > 0) StressInk.up else StressInk.down, width = 13.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        (if (change >= 0.05) "+" else "") + oneDp(change),
                        style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 40.sp, letterSpacing = (-1).sp),
                        color = Palette.textPrimary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when {
                            change >= 0.3 -> "A more stressful day than usual"
                            change >= 0.05 -> "A little above your usual"
                            change <= -0.3 -> "A calmer day than usual"
                            change <= -0.05 -> "A little calmer than usual"
                            else -> "Right at your usual"
                        },
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 2,
                    )
                }
                Spacer(Modifier.height(6.dp))
                StressScale(avg, null, usual, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(18.dp))
            if (drivers.isEmpty()) {
                Text(
                    "Nothing moved far from your usual",
                    Modifier.fillMaxWidth().stressCard(RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, maxLines = 1,
                )
            } else {
                Text("What moved", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.stressCard(RoundedCornerShape(24.dp))) {
                    drivers.take(6).forEachIndexed { i, d ->
                        if (i > 0) Box(Modifier.padding(start = 62.dp).fillMaxWidth().height(1.dp).background(Palette.divider))
                        val ink = if (d.raises) StressInk.up else StressInk.down
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.chip), contentAlignment = Alignment.Center) {
                                Icon(d.icon, null, Modifier.size(17.dp), tint = ink)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(d.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${d.usual} usually, ${d.today} today", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(d.change, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 17.sp), color = ink, maxLines = 1)
                                Text(if (d.raises) "Raised it" else "Eased it", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            AskAtomPill(onAsk, Modifier.fillMaxWidth())
        }
    }
}

/** The way into the coach from this screen: the light pill with Atom himself, as on Home. */
@Composable
internal fun AskAtomPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    dev.watchtracker.ui.components.PillButton(
        "Ask Atom about today", onClick, modifier, primary = false,
        leading = { dev.watchtracker.ui.atom.Atom(size = 22.dp, appear = false) },
    )
}
