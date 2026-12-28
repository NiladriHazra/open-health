package dev.watchtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class QuickAddOrderTest {
    private val actions = listOf("food_SCAN", "ASK", "ACTIVITY", "food_SEARCH")

    @Test fun restorePreservesKnownActionsAndAppendsNewOnesExactlyOnce() {
        assertEquals(actions, quickOrder(actions, ""))
        assertEquals(listOf("ACTIVITY", "ASK", "food_SCAN", "food_SEARCH"),
            quickOrder(actions, "retired,ACTIVITY,ACTIVITY,ASK"))
    }

    @Test fun swappingWithAMoreShortcutIsReversibleAndDoesNotMutateTheOriginal() {
        val changed = swapShortcuts(actions, "food_SCAN", "food_SEARCH")
        assertEquals(listOf("food_SEARCH", "ASK", "ACTIVITY", "food_SCAN"), changed)
        assertEquals(actions, swapShortcuts(changed, "food_SCAN", "food_SEARCH"))
        assertEquals("food_SCAN", actions.first())
        assertEquals(changed, quickOrder(actions, changed.joinToString(",")))
    }

    @Test fun staleOrRepeatedPositionsAreHarmless() {
        assertSame(actions, swapShortcuts(actions, "ASK", "ASK"))
        assertSame(actions, swapShortcuts(actions, "retired", "food_SCAN"))
    }
}
