package dev.watchtracker.ui.screens

import dev.watchtracker.domain.ManualSleepKind
import dev.watchtracker.domain.SleepSession
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class HomeLayoutFlowTest {
    @Test fun customRangeIncludesLastDayAndCrossesTheYear() {
        val today = LocalDate.of(2026, 12, 30)
        val end = statusReturnDate(today, today.plusDays(1))
        assertEquals(LocalDate.of(2027, 1, 1), end)
        assertEquals(today.plusDays(1), statusReturnDate(today, today))
        val schedule = ActivitySchedule(ActivityStatus.SICK, end, StatusDuration.CUSTOM)
        assertEquals(schedule, schedule.effective(today.plusDays(1)))
        assertEquals(ActivitySchedule(), schedule.effective(end))
    }

    @Test(expected = IllegalArgumentException::class) fun cannotSetYesterdayAsLastDay() {
        val today = LocalDate.of(2026, 12, 30)
        statusReturnDate(today, today.minusDays(1))
    }

    @Test fun monthGridHasNoGapsAndRespectsFirstWeekdayAndLeapYear() {
        val leap = YearMonth.of(2028, 2)
        for (first in 1..7) {
            val dates = statusMonthGrid(leap, first)
            assertEquals(0, dates.size % 7)
            assertEquals(first, dates.first().dayOfWeek.value)
            assertEquals(29, dates.count { YearMonth.from(it) == leap })
            assertTrue(dates.zipWithNext().all { (previous, date) -> date == previous.plusDays(1) })
        }
    }

    @Test fun galleryLeadsWithHiddenCardsDoesNotChangeDraftAndAddsOnce() {
        val original = TodayLayout().hide(TodayCard.HEALTH).hide(TodayCard.TRAINING)
        assertEquals(listOf(TodayCard.HEALTH, TodayCard.TRAINING), original.galleryCards.take(2))
        val changed = original.add(TodayCard.TRAINING).add(TodayCard.TRAINING)
        assertEquals(TodayCard.TRAINING, changed.visible.last())
        assertEquals(TodayCard.entries.size, changed.galleryCards.distinct().size)
        assertFalse(TodayCard.TRAINING in original.visible)
    }

    @Test fun timelineGroupsByLocalWakeDateWithoutDuplicatingPrimarySleep() {
        val zone = ZoneId.of("Asia/Kolkata")
        val date = LocalDate.of(2026, 12, 30)
        val start = date.atStartOfDay(zone).toInstant().minusSeconds(600)
        val nap = SleepSession(start, start.plusSeconds(1200), emptyList(), ManualSleepKind.NAP)
        val night = SleepSession(start.plusSeconds(2400), start.plusSeconds(25_000), emptyList(), ManualSleepKind.PRIMARY)
        assertEquals(listOf(nap), timelineNaps(listOf(nap, nap, night), date, zone))
        assertTrue(timelineNaps(listOf(nap), date.minusDays(1), zone).isEmpty())
    }
}
