package dev.watchtracker.ui.screens

import dev.watchtracker.domain.buddy.Routine
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplyCardsTest {
    @Test fun onlySuccessfulToolReceiptsBecomeMeals() {
        val event = "Logged Rice, Dal to Lunch, 322 kcal"
        assertEquals(LoggedMeal("Rice, Dal", "Lunch", "322"), loggedMeal(event))
        assertNull(loggedMeal("Logging Rice, Dal"))
        assertNull(loggedMeal("Failed: $event"))
        assertNull(loggedMeal("Logged Rice to Lunch, unknown kcal"))
    }

    @Test fun onlyAnUnambiguousExistingCheckInCanOpenTheEditor() {
        val item = Routine("1", LocalTime.of(14, 0), task = "Ask about water after lunch")
        val event = "Routine: Every day at 14:00, Ask about water after lunch"
        assertEquals(item, checkInForReceipt(event, listOf(item)))
        assertNull(checkInForReceipt(event, listOf(item, item.copy(id = "2"))))
        assertNull(checkInForReceipt(event, listOf(item.copy(task = "Another task"))))
        assertNull(checkInForReceipt(event, emptyList()))
    }

    @Test fun templateRequiresAnExplicitDurationAndFullBodyWorkout() {
        assertEquals(30, fullBodyMinutes("Can you plan a 30-minute full body workout?"))
        assertEquals(45, fullBodyMinutes("Full-body routine, 45 minutes"))
        assertNull(fullBodyMinutes("I want a 45 minute push workout"))
        assertNull(fullBodyMinutes("Plan a full body workout"))
        assertNull(fullBodyMinutes("Full body stretch for 30 minutes"))
        assertNull(fullBodyMinutes("Full body workout for 300 mins"))
    }
}
