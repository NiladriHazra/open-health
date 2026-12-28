package dev.watchtracker.data.calendar

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class AtomCalendarsTest {
    private val day = LocalDate.of(2026, 6, 15)
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(zone).toInstant()

    @Test fun mergesOverlapsAndExcludesShortGapsAndPastMinutes() {
        val blocked = listOf(BusyTime(at(9, 40), at(11)), BusyTime(at(9, 30), at(10)),
            BusyTime(at(11, 25), at(12)), BusyTime(at(13), at(22)))
        assertEquals(listOf(OpenTime(LocalTime.NOON, LocalTime.of(13, 0))),
            freeTimes(day, zone, at(9).plusSeconds(1), blocked))
    }

    @Test fun todayRoundsUpAndTomorrowStartsAtEight() {
        assertEquals(LocalTime.of(9, 15), freeTimes(day, zone, at(9, 1), emptyList()).single().start)
        assertTrue(freeTimes(day, zone, at(20, 31), emptyList()).isEmpty())
        assertTrue(freeTimes(day.minusDays(1), zone, at(9), emptyList()).isEmpty())
        val next = freeTimes(day.plusDays(1), zone, at(23), emptyList())
        assertEquals(listOf(OpenTime(LocalTime.of(8, 0), LocalTime.of(21, 0))), next)
    }

    @Test fun allDayUsesUtcDatesAndAnExclusiveEndEvenOnWestCoast() {
        val otherZone = ZoneId.of("America/Los_Angeles")
        val begin = day.atStartOfDay(ZoneOffset.UTC).toInstant()
        val busy = listOf(BusyTime(begin, begin.plusSeconds(86400), true))
        assertTrue(freeTimes(day, otherZone, begin, busy).isEmpty())
        assertFalse(freeTimes(day.plusDays(1), otherZone, begin, busy).isEmpty())
    }

    @Test fun meetingsAcrossMidnightAreClippedToTheSelectedDay() {
        val windows = freeTimes(day, zone, at(5), listOf(BusyTime(at(0).minusSeconds(600), at(9, 15)),
            BusyTime(at(16), at(0).plusSeconds(90000))))
        assertEquals(listOf(OpenTime(LocalTime.of(9, 15), LocalTime.of(16, 0))), windows)
    }

    @Test fun savedIdentifiersAreOpaqueAndProviderSpecific() {
        assertNotEquals(calendarKey("work:1:Home"), calendarKey("local:1:Home"))
        assertTrue(calendarKey("work:1:Home").matches(Regex("[0-9a-f]{64}")))
    }
}
