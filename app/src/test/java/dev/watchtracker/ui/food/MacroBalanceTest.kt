package dev.watchtracker.ui.food

import org.junit.Assert.*
import org.junit.Test

class MacroBalanceTest {
    @Test fun lockedGramTotalsKeepTheirEnergyWhileOthersRebalance() {
        assertEquals(listOf(100, 200, 100), balanceMacros(2100, listOf(100, 100, 50), false, setOf(0)))
        assertNull(balanceMacros(390, listOf(100, 100, 50), false, setOf(0)))
    }

    @Test fun percentagesSumTo100WithoutChangingLocks() {
        assertEquals(listOf(30, 35, 35), balanceMacros(0, listOf(30, 50, 50), true, setOf(0)))
        assertEquals(listOf(34, 33, 33), balanceMacros(0, listOf(1, 1, 1), true))
        assertEquals(listOf(30, 40, 30), macroPercentages(listOf(142, 189, 63)))
    }

    @Test fun blankInputsDoNotInventNutrientTargets() {
        assertNull(macroPercentages(listOf(0, 0, 0)))
        assertNull(balanceMacros(2000, emptyList(), false))
        assertNull(balanceMacros(0, listOf(1, 1, 1), false))
        assertNull(balanceMacros(2500, listOf(30, 30, 40), true, setOf(0, 1, 2)))
    }
}
