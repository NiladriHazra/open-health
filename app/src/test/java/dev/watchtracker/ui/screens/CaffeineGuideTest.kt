package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CaffeineGuideTest {
    @Test fun midpointIsRoundedOnlyForTheEditableAmount() {
        val range = CaffeinePortion("Drink", 237, 39, 50)
        assertEquals(45, range.estimate)
        assertEquals("39–50 mg", range.display)
        val single = CaffeinePortion("Coffee", 237, 135)
        assertEquals(135, single.estimate)
        assertEquals("135 mg", single.display)
    }

    @Test fun eachPortionCanBeLogged() {
        val drinks = caffeinePortions.flatMap { it.second }
        assertEquals(drinks.size, drinks.distinctBy { it.name }.size)
        drinks.forEach {
            assertTrue(it.ml > 0 && it.low > 0 && it.estimate in it.low..it.high)
            assertTrue(it.name.length in 1..50)
        }
    }
}
