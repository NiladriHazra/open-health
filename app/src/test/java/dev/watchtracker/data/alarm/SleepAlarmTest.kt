package dev.watchtracker.data.alarm

import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepAlarmTest {
    private val smart = AlarmSettings(AlarmType.SMART, LocalTime.of(0, 10), 30)

    @Test fun savingInsideWindowDoesNotSkipTonightOrRingTwice() {
        val now = ZonedDateTime.parse("2026-02-02T23:59:00Z")
        val (start, end) = smart.nextWindow(now)
        assertEquals(now.toInstant().plusSeconds(1), start)
        assertEquals(Instant.parse("2026-02-03T00:10:00Z"), end)
        assertEquals(Instant.parse("2026-02-03T23:40:00Z"), smart.nextWindow(now, afterRing = true).first)
    }

    @Test fun unsyncedWatchNeverMakesLastCheckRingEarly() {
        val end = Instant.parse("2026-02-03T00:10:00Z")
        assertEquals(end, nextSmartCheck(end.minusSeconds(299), end, null))
        assertEquals(end.minusSeconds(40), nextSmartCheck(end.minusSeconds(340), end, false))
        assertNull(nextSmartCheck(end, end, null))
        assertNull(nextSmartCheck(end.minusSeconds(120), end, true))
    }

    @Test fun mixedHoursAndMinutesStayAccurateAcrossMidnight() {
        val goal = smart.copy(type = AlarmType.SLEEP_NEEDED, needHours = 7.5)
        assertEquals(goal.wake, goal.ringTime())
        assertEquals(LocalTime.of(6, 45), goal.copy(bedtime = LocalTime.of(23, 15)).ringTime())
    }

    @Test fun daylightSavingDoesNotChangeNextValidLocalWakeTime() {
        val now = ZonedDateTime.parse("2026-03-29T08:00:00+02:00[Europe/Berlin]")
        val regular = smart.copy(type = AlarmType.REGULAR, wake = LocalTime.of(2, 30))
        val (start, end) = regular.nextWindow(now)
        assertEquals(Instant.parse("2026-03-30T00:30:00Z"), start)
        assertEquals(start, end)
    }
}
