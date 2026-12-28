package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ActivityScheduleTest {
    private val start = LocalDate.of(2026, 12, 31)

    @Test fun tomorrowIsOneDayAndEndsOnTheDisplayedDate() {
        val back = StatusDuration.TOMORROW.end(start)
        val schedule = ActivitySchedule(ActivityStatus.SICK, back, StatusDuration.TOMORROW)
        assertEquals(LocalDate.of(2027, 1, 1), back)
        assertEquals(schedule, schedule.effective(start))
        assertEquals(ActivitySchedule(), schedule.effective(start.plusDays(1)))
        assertEquals(ActivitySchedule(), schedule.effective(start.plusDays(4)))
    }

    @Test fun reopeningAPresetDoesNotRestartItsTimer() {
        for (period in listOf(StatusDuration.THREE_DAYS, StatusDuration.WEEK, StatusDuration.FORTNIGHT)) {
            val end = requireNotNull(period.end(start))
            val tomorrow = start.plusDays(1)
            val restored = StatusDuration.restore(end, tomorrow, period.name)
            assertEquals(period, restored)
            assertEquals(end, ActivitySchedule(ActivityStatus.INJURED, end, restored).effective(tomorrow).until)
        }
    }

    @Test fun preservesCustomDatesAndMigratesOlderStoredDates() {
        val nextWeek = start.plusDays(7)
        assertEquals(StatusDuration.CUSTOM, StatusDuration.restore(nextWeek, start, "CUSTOM"))
        assertEquals(StatusDuration.WEEK, StatusDuration.restore(nextWeek, start, null))
        assertEquals(StatusDuration.CUSTOM, StatusDuration.restore(nextWeek, start.plusDays(1), "unknown"))
        assertEquals(StatusDuration.UNLIMITED, StatusDuration.restore(null, start, "WEEK"))
    }

    @Test fun activeClearsAnyPreviousTimerAndIndefiniteBreakDoesNotExpire() {
        assertEquals(ActivitySchedule(), ActivitySchedule(ActivityStatus.ACTIVE, start.plusDays(7), StatusDuration.WEEK).effective(start))
        assertNull(StatusDuration.UNLIMITED.end(start))
        val pause = ActivitySchedule(ActivityStatus.BREAK)
        assertEquals(pause, pause.effective(start.plusYears(1)))
    }
}
