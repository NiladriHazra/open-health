package dev.watchtracker.ui.screens

import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RecapMathTest {
    private val today = LocalDate.of(2028, 3, 30)
    private fun day(date: LocalDate, steps: Long?, hrv: Double? = null) = DayMetrics(
        date, null, null, null, emptyList(), null, null, false, hrv, null, null,
        steps, null, null, null, emptyList(), emptyList(),
    )

    @Test fun sleepDifferenceMatchesTheTwoVisibleRoundedAverages() {
        val range = ReportDates(today.minusDays(2), today)
        fun readings(minutes: Double) = RecapReadings(range, range.dates.associateWith { minutes / 60 })
        val series = RecapSeries(WeekMetric.SLEEP, readings(451.4), readings(436.6), emptyList())
        assertEquals("14m longer than October", series.changeLabel("October"))
        assertEquals("14m shorter than November",
            series.copy(current = series.prior, prior = series.current).changeLabel("November"))
    }

    @Test fun completedMonthsUseWholePeriodsAndOpenMonthsMatchElapsedDays() {
        val feb = recapWindow(ReportPeriod.MONTH, today.minusMonths(1), today)
        assertEquals(29, feb.current.size)
        assertEquals(31, feb.prior.size)
        assertEquals(LocalDate.of(2028, 1, 31), feb.prior.to)
        val march = recapWindow(ReportPeriod.MONTH, today, today)
        assertEquals(30, march.current.size)
        assertEquals(29, march.prior.size)
        val mid = LocalDate.of(2028, 1, 12)
        val january = recapWindow(ReportPeriod.MONTH, mid, mid)
        assertEquals(12, january.prior.size)
        assertEquals(LocalDate.of(2027, 12, 12), january.prior.to)
    }

    @Test fun leapYearIsComparedThroughTheCorrespondingCalendarDate() {
        val date = LocalDate.of(2028, 2, 29)
        val window = recapWindow(ReportPeriod.YEAR, date, date)
        assertEquals(LocalDate.of(2027, 2, 28), window.prior.to)
        assertEquals(60, window.current.size)
        assertEquals(59, window.prior.size)
        val full = recapWindow(ReportPeriod.YEAR, date, date.plusYears(1))
        assertEquals(366, full.current.size)
        assertEquals(365, full.prior.size)
    }

    @Test fun yearIsWeightedByReadingsNotMonthsAndFutureDataIsIgnored() {
        val window = recapWindow(ReportPeriod.YEAR, today, today)
        val data = listOf(
            day(LocalDate.of(2028, 1, 5), 0),
            day(LocalDate.of(2028, 1, 7), 1000),
            day(LocalDate.of(2028, 2, 2), null, Double.NaN),
            day(LocalDate.of(2028, 3, 9), 8000),
            day(today.plusDays(1), 60000),
        )
        val report = recapSeries(data, window).single()
        assertEquals(3, report.current.count)
        assertEquals(3000.0, requireNotNull(report.current.average), .0001)
        assertEquals(listOf(500.0, null, 8000.0), report.points.map { it.average })
        assertNull(report.difference)
        assertTrue(recapSeries(listOf(day(today, null)), window).isEmpty())
    }

    @Test fun comparisonsRespectCoverageAndFocusFallsBackToRealData() {
        val window = recapWindow(ReportPeriod.MONTH, today, today)
        val days = window.current.dates.map { day(it, 8500, 47.0).copy(recovery = if (it == today) 78 else null) } +
            window.prior.dates.map { day(it, 8000, 42.0) }
        val series = recapSeries(days, window)
        val steps = series.first { it.metric == WeekMetric.STEPS }
        assertEquals(500.0, requireNotNull(steps.difference), .01)
        assertEquals(WeekMetric.STEPS, initialRecapMetric(series, setOf(FocusArea.FITNESS)))
        assertEquals(WeekMetric.STEPS, initialRecapMetric(series, setOf(FocusArea.WELLBEING)))
        val sparse = recapSeries(days.take(35), window).first { it.metric == WeekMetric.STEPS }
        assertNull(sparse.difference)
    }

    @Test fun goalsStartOnTheCreationDateAndZeroIsAReading() {
        val window = recapWindow(ReportPeriod.MONTH, today, today)
        val data = listOf(day(today.minusDays(4), 7000), day(today.minusDays(1), 0), day(today, 8000))
        val report = recapSeries(data, window).single()
        val goal = Goal("steps", "Steps", GoalMetric.STEPS, 8000.0, "", today.minusDays(2))
        assertTrue(requireNotNull(report.goalLine(listOf(goal), data)).contains("1 of 2"))
        assertNull(report.goalLine(listOf(goal.copy(createdOn = today.plusDays(1))), data))
    }
}
