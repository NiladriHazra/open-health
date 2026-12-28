package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.Confidence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleMathTest {
    private val today = LocalDate.of(2026, 10, 8)

    /** Periods of [bleed] days starting every [length] days, the last one starting [lastStart]. */
    private fun regular(count: Int, length: Int, lastStart: LocalDate, bleed: Int = 5): List<PeriodSpan> =
        (count - 1 downTo 0).map { i ->
            val s = lastStart.minusDays(i.toLong() * length)
            PeriodSpan(s, s.plusDays(bleed - 1L))
        }

    @Test
    fun `flow days and spans merge into periods, spotting alone does not`() {
        val data = CycleData(
            periods = listOf(PeriodSpan(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 3))),
            flow = mapOf(
                LocalDate.of(2026, 9, 5) to Flow.LIGHT, // one-day gap: same period
                LocalDate.of(2026, 9, 20) to Flow.SPOTTING, // ignored
                LocalDate.of(2026, 9, 29) to Flow.HEAVY,
                LocalDate.of(2026, 9, 30) to Flow.MEDIUM,
            ),
        )
        val periods = CycleMath.periods(data, today)
        assertEquals(listOf(PeriodSpan(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 5)), PeriodSpan(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30))), periods)
    }

    @Test
    fun `open period stays open while recent`() {
        val data = CycleData(periods = listOf(PeriodSpan(today.minusDays(2), null)))
        val periods = CycleMath.periods(data, today)
        assertEquals(listOf(PeriodSpan(today.minusDays(2), null)), periods)
        assertEquals(3, periods.single().length(today))
    }

    @Test
    fun `stats use median and flag regular cycles`() {
        val periods = regular(7, 29, today.minusDays(10))
        val stats = CycleMath.stats(periods)
        assertEquals(29, stats.cycleLength)
        assertEquals(5, stats.periodLength)
        assertEquals(6, stats.cyclesUsed)
        assertEquals(true, stats.regular)
        assertEquals(Confidence.HIGH, CycleMath.confidence(stats))
    }

    @Test
    fun `implausible gaps are treated as missed logs`() {
        val starts = listOf(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 29), LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 29))
        val stats = CycleMath.stats(starts.map { PeriodSpan(it, it.plusDays(4)) })
        assertEquals(2, stats.cyclesUsed)
        assertEquals(28, stats.cycleLength)
        assertEquals(null, stats.regular)
    }

    @Test
    fun `defaults without history`() {
        val stats = CycleMath.stats(emptyList())
        assertEquals(CycleMath.DEFAULT_CYCLE, stats.cycleLength)
        assertEquals(CycleMath.DEFAULT_PERIOD, stats.periodLength)
        assertEquals(Confidence.LOW, CycleMath.confidence(stats))
    }

    @Test
    fun `variable cycles are not regular`() {
        val starts = listOf(0, 24, 58, 82, 120).map { LocalDate.of(2026, 1, 1).plusDays(it.toLong()) }
        val stats = CycleMath.stats(starts.map { PeriodSpan(it, it.plusDays(4)) })
        assertEquals(false, stats.regular)
        assertEquals(Confidence.LOW, CycleMath.confidence(stats))
    }

    @Test
    fun `phase by cycle day on a 28-day cycle`() {
        val start = LocalDate.of(2026, 9, 1)
        val periodEnd = start.plusDays(4)
        val ovulation = CycleMath.estimatedOvulation(start, 28)
        assertEquals(start.plusDays(13), ovulation) // day 14
        assertEquals(CyclePhase.MENSTRUAL, CycleMath.phaseOn(start.plusDays(2), periodEnd, ovulation))
        assertEquals(CyclePhase.FOLLICULAR, CycleMath.phaseOn(start.plusDays(6), periodEnd, ovulation))
        assertEquals(CyclePhase.FERTILE, CycleMath.phaseOn(start.plusDays(8), periodEnd, ovulation)) // day 9, window opens
        assertEquals(CyclePhase.FERTILE, CycleMath.phaseOn(start.plusDays(14), periodEnd, ovulation)) // day 15, day after ovulation
        assertEquals(CyclePhase.LUTEAL, CycleMath.phaseOn(start.plusDays(15), periodEnd, ovulation))
    }

    @Test
    fun `outlook predicts next period and fertile window`() {
        val lastStart = today.minusDays(9) // cycle day 10
        val data = CycleData(periods = regular(4, 30, lastStart))
        val o = CycleMath.outlook(data, today)
        assertEquals(10, o.cycleDay)
        assertEquals(CyclePhase.FOLLICULAR, o.phase)
        assertEquals(lastStart.plusDays(30), o.nextPeriod!!.date)
        assertEquals(lastStart.plusDays(15), o.ovulation) // day 16 on a 30-day cycle
        assertEquals(Window(lastStart.plusDays(10), lastStart.plusDays(16)), o.fertileWindow)
        assertEquals(Confidence.MEDIUM, o.nextPeriod!!.confidence)
        assertEquals(0, o.daysLate)
        assertTrue(o.nextPeriod!!.earliest <= o.nextPeriod!!.date && o.nextPeriod!!.latest >= o.nextPeriod!!.date)
    }

    @Test
    fun `fertile window moves to the next cycle once passed`() {
        val lastStart = today.minusDays(20)
        val o = CycleMath.outlook(CycleData(periods = regular(3, 28, lastStart)), today)
        assertEquals(CyclePhase.LUTEAL, o.phase)
        val next = lastStart.plusDays(28)
        assertEquals(Window(next.plusDays(8), next.plusDays(14)), o.fertileWindow)
    }

    @Test
    fun `late period is counted`() {
        val lastStart = today.minusDays(32)
        val o = CycleMath.outlook(CycleData(periods = regular(3, 28, lastStart)), today)
        assertEquals(4, o.daysLate)
        assertEquals(CyclePhase.LUTEAL, o.phase)
    }

    @Test
    fun `long silence stops predicting`() {
        val o = CycleMath.outlook(CycleData(periods = listOf(PeriodSpan(today.minusDays(100), today.minusDays(96)))), today)
        assertNull(o.phase)
        assertNull(o.nextPeriod)
    }

    @Test
    fun `no periods gives an empty outlook`() {
        val o = CycleMath.outlook(CycleData(), today)
        assertNull(o.cycleStart)
        assertNull(o.nextPeriod)
        assertTrue(CycleMath.forecast(o).isEmpty())
    }

    @Test
    fun `positive LH test pins ovulation and the next period`() {
        val lastStart = today.minusDays(19)
        val lh = lastStart.plusDays(17) // positive on day 18
        val data = CycleData(periods = regular(3, 28, lastStart), ovulationTests = mapOf(lh to OvulationResult.POSITIVE, lastStart.plusDays(12) to OvulationResult.NEGATIVE))
        val o = CycleMath.outlook(data, today)
        assertEquals(OvulationSignal.LH_TEST, o.ovulationSignal)
        assertEquals(lh.plusDays(1), o.ovulation)
        assertEquals(lh.plusDays(1 + 15), o.nextPeriod!!.date)
        assertEquals(CyclePhase.FERTILE, o.phase)
    }

    @Test
    fun `three over six temperature shift`() {
        val start = LocalDate.of(2026, 9, 1)
        val temps = (0 until 20).associate { i ->
            val d = start.plusDays(i.toLong())
            d to if (i < 14) 36.3 + (i % 3) * 0.05 else 36.75
        }
        assertEquals(start.plusDays(13), CycleMath.temperatureShift(temps))
        // A rise of less than 0.2 °C on the third day isn't a shift.
        val flat = temps.mapValues { (d, v) -> if (d >= start.plusDays(14)) 36.45 else v }
        assertNull(CycleMath.temperatureShift(flat))
    }

    @Test
    fun `forecast and day marks`() {
        val lastStart = today.minusDays(9)
        val o = CycleMath.outlook(CycleData(periods = regular(3, 28, lastStart)), today)
        val forecast = CycleMath.forecast(o, 2)
        assertEquals(2, forecast.size)
        assertEquals(lastStart.plusDays(28), forecast[0].start)
        assertEquals(lastStart.plusDays(56), forecast[1].start)
        assertEquals(DayMark.PERIOD, CycleMath.dayMark(lastStart.plusDays(1), o, forecast))
        assertEquals(DayMark.OVULATION, CycleMath.dayMark(lastStart.plusDays(13), o, forecast))
        assertEquals(DayMark.FERTILE, CycleMath.dayMark(lastStart.plusDays(10), o, forecast))
        assertEquals(DayMark.PREDICTED_PERIOD, CycleMath.dayMark(lastStart.plusDays(29), o, forecast))
        assertEquals(DayMark.NONE, CycleMath.dayMark(lastStart.plusDays(20), o, forecast))
    }

    @Test
    fun `phase of past days uses the actual next period`() {
        val periods = listOf(PeriodSpan(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 5)), PeriodSpan(LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 6)))
        val stats = CycleMath.stats(periods)
        val data = CycleData(periods = periods)
        // 32-day cycle: ovulation 15 days before Sept 2, on Aug 18.
        assertEquals(CyclePhase.FOLLICULAR, CycleMath.phaseOf(LocalDate.of(2026, 8, 10), periods, stats, data, today))
        assertEquals(CyclePhase.FERTILE, CycleMath.phaseOf(LocalDate.of(2026, 8, 18), periods, stats, data, today))
        assertEquals(CyclePhase.LUTEAL, CycleMath.phaseOf(LocalDate.of(2026, 8, 25), periods, stats, data, today))
        assertNull(CycleMath.phaseOf(LocalDate.of(2026, 7, 25), periods, stats, data, today))
    }

    @Test
    fun `manual log merges over imported data`() {
        val imported = CycleData(flow = mapOf(LocalDate.of(2026, 9, 1) to Flow.LIGHT))
        val log = CycleLog(
            periods = listOf(PeriodSpan(LocalDate.of(2026, 10, 1), null)),
            days = mapOf(LocalDate.of(2026, 9, 1) to DayLog(LocalDate.of(2026, 9, 1), flow = Flow.HEAVY, symptoms = setOf(Symptom.CRAMPS))),
        )
        val merged = imported.with(log)
        assertEquals(Flow.HEAVY, merged.flow[LocalDate.of(2026, 9, 1)])
        assertNotNull(merged.logs[LocalDate.of(2026, 9, 1)])
        assertEquals(1, merged.periods.size)
    }
}
