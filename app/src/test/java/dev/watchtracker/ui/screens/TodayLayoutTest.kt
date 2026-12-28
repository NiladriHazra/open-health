package dev.watchtracker.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class TodayLayoutTest {
    @Test fun restoreKeepsOrderAndAppendsMissingCardsOnce() {
        val layout = TodayLayout.restore("FOOD,removed,HEALTH,FOOD", setOf("HEALTH", "removed"))
        assertEquals(listOf(TodayCard.OVERVIEW, TodayCard.FOOD, TodayCard.HEALTH), layout.order.take(3))
        assertEquals(TodayCard.entries.size, layout.order.size)
        assertEquals(TodayCard.entries.toSet(), layout.order.toSet())
        assertEquals(setOf(TodayCard.HEALTH), layout.hidden)
        assertEquals(layout, layout.move(TodayCard.OVERVIEW, -1))
        assertEquals(layout, layout.move(TodayCard.HEALTH, -1))
    }

    @Test fun reorderingSkipsHiddenCardsAndSurvivesRestore() {
        val layout = TodayLayout().hide(TodayCard.STRESS).move(TodayCard.FOOD, -1)
        assertEquals(listOf(TodayCard.FOOD, TodayCard.OVERVIEW), layout.visible.take(2))
        val restored = TodayLayout.restore(layout.order.joinToString(",") { it.name }, setOf("STRESS"))
        assertEquals(layout, restored)
        assertEquals(restored, restored.move(TodayCard.FOOD, -1))
    }

    @Test fun addingBackAppendsExactlyOnceEvenAfterRemovingAll() {
        val empty = TodayCard.entries.fold(TodayLayout()) { d, card -> d.hide(card) }
        assertEquals(emptyList<TodayCard>(), empty.visible)
        val again = empty.add(TodayCard.HEALTH).add(TodayCard.FOOD).add(TodayCard.HEALTH)
        assertEquals(listOf(TodayCard.HEALTH, TodayCard.FOOD), again.visible)
        assertEquals(TodayCard.entries.size, again.order.size)
        assertEquals(again, again.move(TodayCard.FOOD, 1))
    }
}
