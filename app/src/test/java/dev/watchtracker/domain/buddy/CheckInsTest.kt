package dev.watchtracker.domain.buddy

import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class CheckInsTest {
    private val monday = LocalDate.of(2026, 1, 5)
    private val plan = Routine("r1", LocalTime.of(9, 0), task = "Hydration: review this morning")

    @Test fun picksTheNextWeekdayIncludingTheFinalDate() {
        val deadline = monday.plusDays(7)
        val weekly = plan.copy(days = setOf(DayOfWeek.MONDAY), endDate = deadline)
        assertEquals(monday.atTime(9, 0), weekly.nextRun(monday.atTime(8, 0)))
        assertEquals(monday.atTime(9, 12), weekly.nextRun(monday.atTime(9, 12)))
        assertEquals(deadline.atTime(9, 0), weekly.copy(lastRun = monday).nextRun(monday.atTime(9, 12)))
        assertEquals(deadline.atTime(9, 0), weekly.nextRun(monday.atTime(12, 0)))
        assertTrue(weekly.isDue(deadline.atTime(9, 15)))
        assertNull(weekly.nextRun(deadline.atTime(13, 0)))
        assertFalse(weekly.isDue(deadline.plusWeeks(1).atTime(9, 15)))
    }

    @Test fun pausedExpiredAndEmptySchedulesNeverRun() {
        val now = monday.atTime(9, 10)
        listOf(plan.copy(enabled = false), plan.copy(endDate = monday.minusDays(1)), plan.copy(days = emptySet())).forEach {
            assertNull(it.nextRun(now))
            assertFalse(it.isDue(now))
        }
    }

    @Test fun derivesReadableNamesForOlderSchedules() {
        assertEquals("Hydration", plan.title)
        assertEquals("Water", plan.copy(name = "Water").title)
        assertEquals("Check-in", plan.copy(task = "").title)
    }

    @Test fun lateEveningWindowDoesNotLeakIntoTheNextDay() {
        val late = plan.copy(time = LocalTime.of(23, 0))
        assertTrue(late.isDue(monday.atTime(23, 30)))
        val next = monday.plusDays(1)
        assertFalse(late.isDue(next.atTime(0, 5)))
        assertEquals(next.atTime(23, 0), late.nextRun(next.atTime(0, 5)))
    }

    @Test fun schedulesAcrossBuddiesSortWithInactiveLastAndSearchByOwnerOrTask() {
        val phone = plan.copy(name = "Phone down", task = "Put away my phone")
        val paused = plan.copy(id = "r2", name = "Bedtime", task = "Read", enabled = false)
        val drink = plan.copy(time = LocalTime.of(14, 0), name = "Afternoon", task = "Drink water")
        val atom = Buddies.builtIns.first().copy(routines = listOf(phone, paused))
        val diet = Buddies.builtIns.first { it.id == "diet" }.copy(routines = listOf(drink))
        val buddies = listOf(atom, diet)
        val now = monday.atTime(8, 0)
        assertEquals(listOf(phone, drink, paused), scheduledRoutines(buddies, now, "", false).map { it.routine })
        assertEquals(listOf(drink, paused, phone), scheduledRoutines(buddies, now, "", true).map { it.routine })
        assertEquals(diet, scheduledRoutines(buddies, now, " DIET ", false).single().owner)
        assertEquals(drink, scheduledRoutines(buddies, now, "waTER", false).single().routine)
        assertEquals(phone, scheduledRoutines(buddies, now, "down", false).single().routine)
    }

    @Test fun editingKeepsTheLastRunAndOtherCheckIns() {
        val fired = plan.copy(lastRun = monday)
        val other = plan.copy(id = "r2", name = "Evening")
        val atom = Buddies.builtIns.first().copy(routines = listOf(fired, other))
        val changed = atom.savingRoutine(plan.copy(name = "Review"))
        assertEquals(listOf(fired.copy(name = "Review"), other), changed.routines)
        assertFalse(changed.routines.first().isDue(monday.atTime(9, 10)))
        val added = plan.copy(id = "r3", name = "Lunch")
        assertEquals(changed.routines + added, changed.savingRoutine(added).routines)
    }
}
