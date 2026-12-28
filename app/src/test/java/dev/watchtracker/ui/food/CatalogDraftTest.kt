package dev.watchtracker.ui.food

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Portion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class CatalogDraftTest {
    private val date = LocalDate.of(2025, 4, 3)
    private val oats = FoodEntry(name = "Oats", portion = "100 g", kcal = 200.0)

    @Test fun failedWriteRetainsEditsAndRetryLogsOnlyOnce() = runBlocking {
        val session = CatalogSession()
        val draft = session.draft(date)
        val edited = Portion.of(oats).copy(factor = 1.5)
        draft.selected[oats.id] = edited
        draft.review = true
        draft.meal = Meal.LUNCH
        draft.save { throw IOException("No space") }

        val restored = session.draft(date)
        assertTrue(restored.failed)
        assertFalse(restored.saving)
        assertNull(restored.saved)
        assertTrue(restored.review)
        assertEquals(edited, restored.selected[oats.id])
        assertEquals(Meal.LUNCH, restored.meal)

        val logged = mutableListOf<FoodEntry>()
        restored.save { logged.addAll(it) }
        restored.save { logged.addAll(it) }
        assertFalse(restored.failed)
        assertEquals(logged, restored.saved)
        assertEquals(300.0, logged.single().kcal, 0.0)
        assertNotEquals(oats.id, logged.single().id)
        session.clearDraft()
        assertTrue(session.draft(date).selected.isEmpty())
    }

    @Test fun entriesShareOneLocalMealTimeAndOnlyTodayUsesTheCurrentInstant() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = Instant.parse("2025-04-03T21:00:00Z")
        val items = listOf(oats, oats.copy(name = "Milk"))
        val previous = mealEntries(items, Meal.LUNCH, date, zone, now)
        assertEquals(2, previous.map { it.id }.distinct().size)
        assertTrue(previous.all { it.meal == Meal.LUNCH && it.time == date.atTime(13, 0).atZone(zone).toInstant() })
        assertTrue(mealEntries(items, Meal.SNACK, date.plusDays(1), zone, now).all { it.time == now })
    }
}
