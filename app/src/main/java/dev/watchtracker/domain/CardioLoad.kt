package dev.watchtracker.domain

import java.time.Duration
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.roundToInt

/** Where training load sits against what the user is used to. */
enum class LoadStatus(val label: String, val detail: String) {
    DETRAINING("Detraining", "Load well below your usual. Fitness slowly fades."),
    RECOVERY("Recovering", "A lighter stretch, good after hard weeks."),
    MAINTAINING("Maintaining", "Load in line with your usual. Fitness holds steady."),
    PRODUCTIVE("Productive", "Load a little above your usual. Fitness builds."),
    OVERREACHING("Overreaching", "Load far above your usual. Injury and illness risk rise."),
}

/**
 * One day of cardio load. [load] is the 7-day (acute) load, [low] to [high] the optimal range.
 * [chronic] is the 28-day load the range comes from, [ratio] acute over chronic (what decides
 * [status]) and [day] that day's own load before smoothing.
 */
data class LoadPoint(
    val date: LocalDate,
    val load: Int,
    val low: Int,
    val high: Int,
    val status: LoadStatus,
    val chronic: Double = 0.0,
    val ratio: Double = 1.0,
    val day: Double = 0.0,
)

/** What a workout added to its day's load. */
data class WorkoutLoad(val workout: WorkoutSummary, val load: Double)

/** One day of the last week and what it added: its workouts and the rest of the day. */
data class DayContribution(
    val date: LocalDate,
    val load: Double,
    val zoneMinutes: List<Double>,
    val workouts: List<WorkoutLoad>,
    /** Load outside workouts: walking about, stairs, a busy day. */
    val rest: Double,
    /** This day's part of the week's total, 0 to 1. */
    val share: Double,
)

/**
 * Cardio load: each day's heart-rate zone minutes weighted by intensity (zone 1 x1 up
 * to zone 5 x5), smoothed over 7 days (acute). The optimal range is 80% to 130% of the 28-day
 * load (chronic), the band where acute-to-chronic ratio research places productive training.
 */
object CardioLoad {
    /** Days of heart rate needed before the first load shows. */
    const val DAYS_NEEDED = 7

    /** Optimal range as a share of the 28-day load. */
    const val OPTIMAL_LOW = 0.8
    const val OPTIMAL_HIGH = 1.3

    /** Longest gap between heart-rate samples that still counts as continuous, like Scoring. */
    private const val MAX_GAP_MIN = 10.0

    /** A day's own load, or null when the watch didn't record enough heart rate that day. */
    fun dayLoad(d: DayMetrics): Double? {
        if (d.zoneMinutes.size < 5 || d.hrSamples.size < 30) return null
        return d.zoneMinutes.mapIndexed { i, m -> m * (i + 1) }.sum() / 3.0
    }

    /** Days with enough heart rate to count toward the first load, capped at [DAYS_NEEDED]. */
    fun daysTracked(days: List<DayMetrics>): Int = days.count { dayLoad(it) != null }.coerceAtMost(DAYS_NEEDED)

    /** Acute-to-chronic ratio bounds of each status: (from, until), null for open ends. */
    fun bounds(s: LoadStatus): Pair<Double?, Double?> = when (s) {
        LoadStatus.DETRAINING -> null to 0.6
        LoadStatus.RECOVERY -> 0.6 to 0.8
        LoadStatus.MAINTAINING -> 0.8 to 1.1
        LoadStatus.PRODUCTIVE -> 1.1 to 1.5
        LoadStatus.OVERREACHING -> 1.5 to null
    }

    fun statusOf(ratio: Double): LoadStatus = when {
        ratio > 1.5 -> LoadStatus.OVERREACHING
        ratio > 1.1 -> LoadStatus.PRODUCTIVE
        ratio >= 0.8 -> LoadStatus.MAINTAINING
        ratio >= 0.6 -> LoadStatus.RECOVERY
        else -> LoadStatus.DETRAINING
    }

    fun series(days: List<DayMetrics>): List<LoadPoint> {
        val sorted = days.sortedBy { it.date }
        if (sorted.isEmpty()) return emptyList()
        var acute = 0.0
        var chronic = 0.0
        var seen = 0
        val kA = 1 - exp(-1.0 / 7)
        val kC = 1 - exp(-1.0 / 28)
        val out = mutableListOf<LoadPoint>()
        for (d in sorted) {
            val own = dayLoad(d)
            val l = own ?: 0.0
            if (own != null) seen++
            acute += (l - acute) * kA
            chronic += (l - chronic) * kC
            if (seen < DAYS_NEEDED) continue
            val ratio = if (chronic > 0.5) acute / chronic else 1.0
            out += LoadPoint(
                d.date, acute.roundToInt(), (chronic * OPTIMAL_LOW).roundToInt(), (chronic * OPTIMAL_HIGH).roundToInt().coerceAtLeast(1),
                statusOf(ratio), chronic = chronic, ratio = ratio, day = l,
            )
        }
        return out
    }

    /** Load [point] minus the load a week before it, or null without a point that old. */
    fun weekChange(series: List<LoadPoint>, point: LoadPoint = series.last()): Int? =
        series.firstOrNull { it.date == point.date.minusDays(7) }?.let { point.load - it.load }

    /**
     * What one workout added: the same weighting as [dayLoad] over the heart-rate samples inside
     * it, using the same boundaries as the day. Never more than the day itself.
     */
    fun workoutLoad(day: DayMetrics, w: WorkoutSummary, maxHr: Int): Double {
        val zones = day.heartZones ?: HeartZones.maximum(maxHr)
        val samples = day.hrSamples.sortedBy { it.time }
        var weighted = 0.0
        samples.forEachIndexed { i, s ->
            if (s.time.isBefore(w.start) || !s.time.isBefore(w.end)) return@forEachIndexed
            val next = samples.getOrNull(i + 1)
            val minutes = if (next == null) 1.0 else (Duration.between(s.time, next.time).seconds / 60.0).coerceIn(0.0, MAX_GAP_MIN)
            val zone = zones.index(s.bpm) ?: return@forEachIndexed
            weighted += minutes * (zone + 1)
        }
        return (weighted / 3.0).coerceAtMost(dayLoad(day) ?: Double.MAX_VALUE)
    }

    /**
     * The [window] days ending on [end] that added load, biggest first, each split into its
     * workouts (when [maxHr] is known) and the rest of the day. Days without enough heart rate
     * or with no load are left out.
     */
    fun contributions(days: List<DayMetrics>, end: LocalDate, maxHr: Int?, window: Int = 7): List<DayContribution> {
        val start = end.minusDays(window - 1L)
        val inWeek = days.filter { it.date in start..end }.mapNotNull { d -> dayLoad(d)?.let { d to it } }
        val total = inWeek.sumOf { it.second }
        if (total <= 0.0) return emptyList()
        return inWeek.filter { it.second >= 0.5 }.map { (d, load) ->
            val ws = if (maxHr == null || maxHr <= 0) emptyList()
            else d.workouts.map { WorkoutLoad(it, workoutLoad(d, it, maxHr)) }.filter { it.load >= 0.5 }.sortedByDescending { it.load }
            val rest = (load - ws.sumOf { it.load }).coerceAtLeast(0.0)
            DayContribution(d.date, load, d.zoneMinutes, ws, rest, load / total)
        }.sortedByDescending { it.load }
    }
}
