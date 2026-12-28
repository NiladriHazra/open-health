package dev.watchtracker.data.agent

import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Portion
import java.time.Instant
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MealReviewTest {
    private val first = FoodEntry(id = "rice", time = Instant.parse("2026-01-10T13:00:00Z"), meal = Meal.LUNCH,
        name = "Rice", portion = "2 bowls", kcal = 300.0, protein = 6.0, carbs = 70.0, fat = 1.0)
    private val second = first.copy(id = "d", name = "Dal", portion = "1 bowl", kcal = 120.0,
        protein = 8.0, carbs = 16.0, fat = 3.0)
    private val entries = listOf(first, second)

    @Test fun reviewDefaultsToPendingAndExplicitLoggingRemainsDirect() {
        assertTrue(reviewFoodFirst(JSONObject()))
        assertTrue(reviewFoodFirst(JSONObject().put("review_first", true)))
        assertTrue(reviewFoodFirst(JSONObject().put("review_first", "false")))
        assertFalse(reviewFoodFirst(JSONObject().put("review_first", false)))
        assertEquals(ChatRoute.AGENT, chatRoute("Review my meal", interviewDone = false, atom = true))
        assertEquals(ChatRoute.VISUAL, chatRoute("Draw a chart to review my meal", interviewDone = false, atom = true))
    }

    @Test fun onlyACompletePendingToolReceiptCanBeReviewed() {
        val action = mealReviewAction(entries)
        assertEquals(entries, mealReviewEntries(action))
        assertNull(mealReviewEntries("Review my lunch"))
        assertNull(mealReviewEntries(loggedMealReceipt(entries)))
        assertNull(mealReviewEntries(action.dropLast(1)))
        assertNull(mealReviewEntries(mealReviewAction(listOf(first, first))))
        assertNull(mealReviewEntries(mealReviewAction(listOf(first, second.copy(meal = Meal.DINNER)))))
        assertNull(mealReviewEntries(mealReviewAction(listOf(first.copy(photo = "unexpected.jpg")))))
        assertNull(mealReviewEntries(mealReviewAction(listOf(first.copy(kcal = -1.0)))))
    }

    @Test fun reviewUsesOnlySelectedPortionsAndKeepsTheOriginalMealAndTime() {
        val changed = Portion.of(first).copy(factor = .5)
        val selected = reviewedMeal(entries, listOf(changed, null))
        assertEquals(1, selected.size)
        assertEquals(first.time, selected.single().time)
        assertEquals(first.meal, selected.single().meal)
        assertEquals(first.id, selected.single().id)
        val totals = FoodTotals.of(selected)
        assertEquals(150.0, totals.kcal, .001)
        assertEquals(3.0, totals.protein, .001)
        assertEquals(35.0, totals.carbs, .001)
        assertEquals(.5, totals.fat, .001)
        assertEquals("Logged Rice to Lunch, 150 kcal", loggedMealReceipt(selected))
        assertTrue(reviewedMeal(entries, listOf(null, null)).isEmpty())
        assertEquals(entries, reviewedMeal(entries, entries.map { Portion.of(it) }))
    }

    @Test fun mismatchedEditsCannotReplaceTheOriginalEntries() {
        assertTrue(runCatching { reviewedMeal(entries, listOf(Portion.of(second), null)) }.isFailure)
        assertTrue(runCatching { reviewedMeal(entries, listOf(Portion.of(first))) }.isFailure)
        assertTrue(runCatching { reviewedMeal(entries, listOf(Portion.of(first).copy(factor = Double.NaN), null)) }.isFailure)
        val altered = Portion.of(first.copy(kcal = 1000.0)).copy(factor = 2.0)
        assertEquals(600.0, reviewedMeal(entries, listOf(altered, null)).single().kcal, .001)
    }
}
