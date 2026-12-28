package dev.watchtracker.ui.food

import dev.watchtracker.data.MAX_COACH_PHOTOS
import dev.watchtracker.data.appendCoachPhotos
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.data.food.GoalKind
import dev.watchtracker.data.food.Nutrient
import dev.watchtracker.data.food.NutrientGoal
import dev.watchtracker.data.replacePhoto
import org.junit.Assert.*
import org.junit.Test

class CaptureFlowTest {
    private val batch = appendCoachPhotos(null, List(MAX_COACH_PHOTOS) { byteArrayOf(it.toByte()) })
    private val limit = NutrientGoal(Nutrient.CHOLESTEROL, GoalKind.LIMIT, 300.0, 50.0)

    @Test fun retakeReplacesOnlyThatSlotAtCapacity() {
        val replacement = byteArrayOf(40)
        val updated = batch.replacePhoto(4, replacement)
        assertEquals(MAX_COACH_PHOTOS, updated.pages.size)
        assertEquals(4, newPhotoIndex(batch.pages, updated.pages))
        updated.pages.forEachIndexed { i, page ->
            assertSame(if (i == 4) replacement else batch.pages[i], page)
        }
        assertArrayEquals(byteArrayOf(4), batch.pages[4])
    }

    @Test fun invalidRetakeDoesNotChangeAnExistingDraft() {
        val original = batch.pages.toList()
        assertTrue(runCatching { batch.replacePhoto(0, byteArrayOf()) }.isFailure)
        assertTrue(runCatching { batch.replacePhoto(0, ByteArray(8 * 1024 * 1024)) }.isFailure)
        assertTrue(runCatching { batch.replacePhoto(-1, byteArrayOf(7)) }.isFailure)
        assertTrue(runCatching { batch.copy(pdf = true).replacePhoto(0, byteArrayOf(7)) }.isFailure)
        assertEquals(original, batch.pages)
    }

    @Test fun removingOrRecomposingDoesNotReopenTheViewer() {
        val reduced = requireNotNull(batch.withoutPhoto(2))
        assertNull(newPhotoIndex(batch.pages, reduced.pages))
        assertNull(newPhotoIndex(batch.pages, batch.pages.toList()))
        val restored = appendCoachPhotos(reduced, listOf(byteArrayOf(2)))
        assertEquals(MAX_COACH_PHOTOS - 1, newPhotoIndex(reduced.pages, restored.pages))
    }

    @Test fun meterRoundsDisplayedPercentageWithoutRoundingAmounts() {
        val point = limit.meter(256.7)
        assertEquals(86L, point.percentage)
        assertEquals("43.3 mg left", point.balance)
        assertEquals(256.7f / 300f, point.fill, .00001f)
    }

    @Test fun meterCapsPaintOnlyAndDistinguishesTargetsAndLimits() {
        assertEquals("At limit", limit.meter(300.0).balance)
        assertEquals(NutrientMeterState(1f, 125, "75 mg over limit"), limit.meter(375.0))
        val target = limit.copy(kind = GoalKind.TARGET)
        assertEquals("Target met", target.meter(300.0).balance)
        assertEquals("75 mg above target", target.meter(375.0).balance)
        assertEquals(0f, target.meter(0.0).fill, 0f)
    }

    @Test fun batchWeightReflectsEditsWithoutGuessingMissingIngredientGrams() {
        val part = Ingredient("Tomatoes", "1 large", FoodTotals(27.0, 1.5, 6.0, 0.0, 2.0, 4.0, 7.5),
            quarters = 6, grams = 150.0)
        assertEquals(300.0, requireNotNull(recipeBatchGrams(listOf(part, part.copy(quarters = 2)))), 0.0)
        assertNull(recipeBatchGrams(listOf(part, part.copy(grams = null))))
        assertNull(recipeBatchGrams(emptyList()))
    }
}
