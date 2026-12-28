package dev.watchtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class GoalDialTest {
    @Test fun partialAndCompleteUseTheSameScale() {
        assertEquals(DialScale(0f, 1f), dialScale(0.0))
        assertEquals(DialScale(.5f, 1f), dialScale(.5))
        assertEquals(DialScale(1f, 1f), dialScale(1.0))
    }

    @Test fun overflowReservesSpaceProportionalToTheExcess() {
        assertEquals(DialScale(1f, .5f), dialScale(2.0))
        assertEquals((72 / 79.4).toFloat(), dialScale(79.4 / 72).boundary, .0001f)
    }

    @Test fun invalidProgressCannotDrawOutsideTheDial() {
        for (value in listOf(-.5, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(DialScale(0f, 1f), dialScale(value))
        }
    }
}
