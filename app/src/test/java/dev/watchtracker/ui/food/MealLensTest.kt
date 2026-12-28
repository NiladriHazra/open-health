package dev.watchtracker.ui.food

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MealLensTest {
    @Test fun controlsRespectActualZoomLimits() {
        assertEquals(listOf(.5f, 1f, 2f), mealZoomStops(.5f, 8f))
        assertEquals(listOf(.7f, 1f), mealZoomStops(.7f, 1.6f))
        assertEquals(listOf(1f, 2f), mealZoomStops(1f, 2f))
        assertTrue(mealZoomStops(1f, 1f).isEmpty())
    }

    @Test fun unknownOrBrokenRangesNeverOfferAControl() {
        assertTrue(mealZoomStops(Float.NaN, 2f).isEmpty())
        assertTrue(mealZoomStops(0f, 8f).isEmpty())
        assertTrue(mealZoomStops(1f, Float.POSITIVE_INFINITY).isEmpty())
        assertTrue(mealZoomStops(2f, .5f).isEmpty())
    }
}
