package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.Confidence
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Calendar-based cycle maths. Predictions follow the textbook model: the luteal phase is close
 * to 14 days, so ovulation sits 14 days before the next period, and the fertile window is the
 * five days before ovulation plus the day after (Wilcox et al., NEJM 1995). A positive LH test
 * or a basal temperature shift in the current cycle overrides the calendar estimate.
 *
 * These are estimates for awareness only. They are not a method of contraception and not a
 * diagnosis; the UI must say so wherever a prediction is shown.
 */
object CycleMath {
    const val DEFAULT_CYCLE = 28
    const val DEFAULT_PERIOD = 5
    const val LUTEAL_DAYS = 14

    /** Cycle lengths outside this range are treated as missed logs, not real cycles. */
    val PLAUSIBLE_CYCLE = 18..50

    /** Bleeding days at most this many days apart belong to the same period. */
    const val MERGE_GAP = 2

    /** An open period with no end logged is assumed over after this many days. */
    const val MAX_OPEN_PERIOD = 10

    /** Past this many days without a new period, predictions stop and the user is asked to log. */
    const val STALE_DAYS = 70

    private fun days(from: LocalDate, to: LocalDate): Int = ChronoUnit.DAYS.between(from, to).toInt()

    /**
     * Periods from every source, merged: explicit spans plus any day with real flow (spotting
     * alone doesn't start a period). The latest span keeps a null end while it's still open.
     */
    fun periods(data: CycleData, today: LocalDate): List<PeriodSpan> {
        val bleeding = sortedSetOf<LocalDate>()
        var openStart: LocalDate? = null
        for (p in data.periods) {
            if (p.start.isAfter(today)) continue
            val cap = p.start.plusDays(MAX_OPEN_PERIOD - 1L)
            val end = minOf(p.end ?: minOf(today, cap), today)
            if (p.end == null && !today.isAfter(cap) && (openStart == null || p.start.isAfter(openStart))) openStart = p.start
            var d = p.start
            while (!d.isAfter(end)) {
                bleeding += d
                d = d.plusDays(1)
            }
        }
        data.flow.forEach { (d, f) -> if (f != Flow.NONE && f != Flow.SPOTTING && !d.isAfter(today)) bleeding += d }

        data.logs.forEach { (date, log) ->
            if (date <= today && log.entries.any { it.flow != null && it.flow != Flow.NONE && it.flow != Flow.SPOTTING }) bleeding += date
        }

        val spans = mutableListOf<PeriodSpan>()
        var start: LocalDate? = null
        var last: LocalDate? = null
        for (d in bleeding) {
            if (last != null && days(last, d) <= MERGE_GAP) {
                last = d
            } else {
                if (start != null) spans += PeriodSpan(start, last)
                start = d
                last = d
            }
        }
        if (start != null) spans += PeriodSpan(start, last)
        val open = openStart ?: return spans
        return spans.map { if (it.contains(open, today) && it == spans.last()) it.copy(end = null) else it }
    }

    /** Days between consecutive period starts, oldest first. */
    fun cycleLengths(periods: List<PeriodSpan>): List<Int> =
        periods.sortedBy { it.start }.zipWithNext { a, b -> days(a.start, b.start) }

    /**
     * Typical cycle and period length: the median of the last six plausible cycles (robust to
     * one odd month), spread from the last twelve. Defaults to 28 and 5 days without history.
     */
    fun stats(periods: List<PeriodSpan>, setup: CycleSetup? = null): CycleStats {
        val lengths = cycleLengths(periods).filter { it in PLAUSIBLE_CYCLE }.takeLast(12)
        val recent = lengths.takeLast(6)
        // A one-day span is usually a period still being logged, so it doesn't set the length.
        val bled = periods.sortedBy { it.start }.mapNotNull { p -> p.end?.let { days(p.start, it) + 1 } }.filter { it in 2..12 }.takeLast(6)
        return CycleStats(
            cycleLength = if (recent.isEmpty()) setup?.cycleDays ?: DEFAULT_CYCLE else median(recent).roundToInt(),
            periodLength = if (bled.isEmpty()) setup?.periodDays ?: DEFAULT_PERIOD else median(bled).roundToInt().coerceIn(2, 10),
            cycleSd = if (lengths.size >= 2) sd(lengths) else null,
            cyclesUsed = lengths.size,
            shortest = lengths.minOrNull(),
            longest = lengths.maxOrNull(),
        )
    }

    fun confidence(stats: CycleStats): Confidence {
        val sd = stats.cycleSd ?: Double.MAX_VALUE
        return when {
            stats.cyclesUsed >= 6 && sd <= 2.0 -> Confidence.HIGH
            stats.cyclesUsed >= 3 && sd <= 4.0 -> Confidence.MEDIUM
            else -> Confidence.LOW
        }
    }

    /** Calendar estimate: ovulation 14 days before the next period, never before cycle day 5. */
    fun estimatedOvulation(cycleStart: LocalDate, cycleLength: Int): LocalDate =
        cycleStart.plusDays((cycleLength - LUTEAL_DAYS - 1).coerceAtLeast(4).toLong())

    fun fertileWindow(ovulation: LocalDate): Window = Window(ovulation.minusDays(5), ovulation.plusDays(1))

    /**
     * Ovulation confirmed by data between [from] and [until] (exclusive): the day after the first
     * positive LH test from cycle day 6, or else the day before a basal temperature shift.
     */
    fun detectOvulation(data: CycleData, from: LocalDate, until: LocalDate): Pair<LocalDate, OvulationSignal>? {
        val lh = data.ovulationTests
            .filter { (d, r) -> r == OvulationResult.POSITIVE && days(from, d) >= 5 && d.isBefore(until) }
            .keys.minOrNull()
        if (lh != null) return lh.plusDays(1) to OvulationSignal.LH_TEST
        val temps = data.basalTempC.filterKeys { !it.isBefore(from) && it.isBefore(until) }
        return temperatureShift(temps)?.let { it to OvulationSignal.TEMPERATURE }
    }

    /**
     * The "three over six" rule: three temperatures on consecutive days all above the highest of
     * the six readings before them, the third at least 0.2 °C above it. Returns the day before the
     * first high reading, when ovulation most likely happened.
     */
    fun temperatureShift(temps: Map<LocalDate, Double>): LocalDate? {
        val sorted = temps.entries.sortedBy { it.key }
        for (i in 6..sorted.size - 3) {
            val cover = sorted.subList(i - 6, i).maxOf { it.value }
            val three = sorted.subList(i, i + 3)
            val consecutive = days(three[0].key, three[1].key) == 1 && days(three[1].key, three[2].key) == 1
            if (consecutive && three.all { it.value > cover } && three[2].value >= cover + 0.2) return three[0].key.minusDays(1)
        }
        return null
    }

    /** Phase on [date] in a cycle whose period ended on [periodEnd] and that ovulates on [ovulation]. */
    fun phaseOn(date: LocalDate, periodEnd: LocalDate, ovulation: LocalDate): CyclePhase = when {
        !date.isAfter(periodEnd) -> CyclePhase.MENSTRUAL
        date in fertileWindow(ovulation) -> CyclePhase.FERTILE
        date.isBefore(ovulation) -> CyclePhase.FOLLICULAR
        else -> CyclePhase.LUTEAL
    }

    /** Where the user is today, with next-period and fertile-window predictions. */
    fun outlook(data: CycleData, today: LocalDate): CycleOutlook {
        val periods = periods(data, today)
        val stats = stats(periods, data.setup)
        val last = periods.lastOrNull { !it.start.isAfter(today) }
            ?: return CycleOutlook(today, stats, periods, null, null, null, false, 0, null, null, null, null, null)

        val start = last.start
        val cycleDay = days(start, today) + 1
        val onPeriod = last.contains(today, today)
        val length = stats.cycleLength
        if (cycleDay > STALE_DAYS) {
            return CycleOutlook(today, stats, periods, start, cycleDay, null, onPeriod, cycleDay - length, null, null, null, null, null)
        }

        val periodEnd = last.end ?: maxOf(today, start.plusDays(stats.periodLength - 1L))
        val detected = detectOvulation(data, start, today.plusDays(1))
        val ovulation = detected?.first ?: estimatedOvulation(start, length)
        val next = if (detected != null) ovulation.plusDays(LUTEAL_DAYS + 1L) else start.plusDays(length.toLong())
        val daysLate = if (today.isAfter(next)) days(next, today) else 0

        var confidence = confidence(stats)
        if (detected != null && confidence == Confidence.LOW) confidence = Confidence.MEDIUM
        val spread = when {
            detected != null -> 2
            stats.cycleSd == null -> 3
            else -> stats.cycleSd.roundToInt().coerceIn(1, 7)
        }

        val thisWindow = fertileWindow(ovulation)
        val passed = today.isAfter(thisWindow.end)
        val window = if (passed) fertileWindow(estimatedOvulation(maxOf(next, today.plusDays(1)), length)) else thisWindow
        val fertileConfidence = when {
            detected != null && !passed -> Confidence.MEDIUM
            else -> Confidence.entries[(confidence.ordinal - 1).coerceAtLeast(0)]
        }

        val phase = when {
            onPeriod -> CyclePhase.MENSTRUAL
            daysLate > 0 -> CyclePhase.LUTEAL
            else -> phaseOn(today, periodEnd, ovulation)
        }
        return CycleOutlook(
            today = today,
            stats = stats,
            periods = periods,
            cycleStart = start,
            cycleDay = cycleDay,
            phase = phase,
            onPeriod = onPeriod,
            daysLate = daysLate,
            nextPeriod = DatePrediction(next, next.minusDays(spread.toLong()), next.plusDays(spread.toLong()), confidence),
            fertileWindow = window,
            fertileConfidence = fertileConfidence,
            ovulation = ovulation,
            ovulationSignal = detected?.second,
        )
    }

    /** The next [count] cycles as predicted from today, for the calendar. */
    fun forecast(outlook: CycleOutlook, count: Int = 3): List<ForecastCycle> {
        val predicted = outlook.nextPeriod?.date ?: return emptyList()
        val length = outlook.stats.cycleLength
        val first = if (outlook.daysLate > 0) outlook.today.plusDays(1) else predicted
        return (0 until count).map { i ->
            val s = first.plusDays(i.toLong() * length)
            val ov = estimatedOvulation(s, length)
            ForecastCycle(s, s.plusDays(outlook.stats.periodLength - 1L), fertileWindow(ov), ov)
        }
    }

    /** How to draw [date] on the cycle calendar. Logged periods win over predictions. */
    fun dayMark(date: LocalDate, outlook: CycleOutlook, forecast: List<ForecastCycle>): DayMark {
        val today = outlook.today
        if (outlook.periods.any { it.contains(date, today) }) return DayMark.PERIOD
        val start = outlook.cycleStart
        if (start != null && outlook.onPeriod && date.isAfter(today) && !date.isAfter(start.plusDays(outlook.stats.periodLength - 1L))) {
            return DayMark.PREDICTED_PERIOD
        }
        val nextStart = forecast.firstOrNull()?.start
        val ovulation = outlook.ovulation
        if (start != null && ovulation != null && !date.isBefore(start) && (nextStart == null || date.isBefore(nextStart))) {
            if (date == ovulation) return DayMark.OVULATION
            if (date in fertileWindow(ovulation)) return DayMark.FERTILE
        }
        for (c in forecast) {
            if (!date.isBefore(c.start) && !date.isAfter(c.periodEnd)) return DayMark.PREDICTED_PERIOD
            if (date == c.ovulation) return DayMark.OVULATION
            if (date in c.fertile) return DayMark.FERTILE
        }
        return DayMark.NONE
    }

    /**
     * Phase of a past [date], using the actual next period to place ovulation when it's known.
     * Null before the first logged period or when logs are missing around the date.
     */
    fun phaseOf(date: LocalDate, periods: List<PeriodSpan>, stats: CycleStats, data: CycleData, today: LocalDate): CyclePhase? {
        val sorted = periods.sortedBy { it.start }
        val i = sorted.indexOfLast { !it.start.isAfter(date) }
        if (i < 0) return null
        val p = sorted[i]
        val next = sorted.getOrNull(i + 1)?.start
        val actual = next?.let { days(p.start, it) }
        if (actual != null && actual !in PLAUSIBLE_CYCLE) return null
        val length = actual ?: stats.cycleLength
        if (next == null && days(p.start, date) >= length + 7) return null
        val periodEnd = p.end ?: minOf(today, p.start.plusDays(stats.periodLength - 1L))
        val ovulation = detectOvulation(data, p.start, next ?: today.plusDays(1))?.first
            ?: next?.minusDays(LUTEAL_DAYS + 1L)
            ?: estimatedOvulation(p.start, length)
        return phaseOn(date, periodEnd, ovulation)
    }

    private fun median(values: List<Int>): Double {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2].toDouble() else (s[s.size / 2 - 1] + s[s.size / 2]) / 2.0
    }

    private fun sd(values: List<Int>): Double {
        val mean = values.average()
        return sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    }
}
