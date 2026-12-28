package dev.watchtracker.ui.food

import dev.watchtracker.data.food.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MealDetailTest {
    private val zone = ZoneId.of("America/New_York")
    private val original = Instant.parse("2026-11-01T06:30:16.008Z")
    private val item = FoodEntry(id = "a", name = "Toast", meal = Meal.BREAKFAST, portion = "1 slice",
        time = original, kcal = 112.5, iconKey = "bread", photo = "shared.jpg", source = FoodSource.PHOTO,
        additionalNutrients = mapOf(Nutrient.POTASSIUM to 78.0))

    @Test fun preservesExactGroupTimestampAndRepeatedHourOffsetButRejectsMissingHour() {
        val day = LocalDate.of(2026, 11, 1)
        assertEquals(original, mealInstant(original, day, 1, 30, zone))
        assertEquals(Instant.parse("2026-11-01T06:39:00Z"), mealInstant(original, day, 1, 39, zone))
        assertNull(mealInstant(original, LocalDate.of(2026, 3, 8), 2, 30, zone))
    }

    @Test fun batchUsesSelectedTimeEvenAcrossMidnightAndKeepsMealAndDistinctRows() {
        val date = LocalDate.of(2026, 11, 1)
        val earlier = mealInstant(original, date.minusDays(1), 23, 45, zone)!!
        val logged = mealEntries(listOf(item, item), Meal.DINNER, date, zone, original, earlier)
        assertEquals(2, logged.map { it.id }.distinct().size)
        assertTrue(logged.all { it.meal == Meal.DINNER && it.time == earlier && it.id != item.id })
        assertEquals(date.minusDays(1), logged.first().time.atZone(zone).toLocalDate())
        assertTrue(logged.first().loggedTogether(logged).single() == logged.last())
    }

    @Test fun timeChangesKeepServingPhotoAndNutrientPrecision() {
        val later = original.plusSeconds(2400)
        val changed = editedMeal(item, Portion.of(item).entry(Meal.LUNCH), later)
        assertEquals(item.copy(meal = Meal.LUNCH, time = later), changed)
        assertEquals(item, editedMeal(item, Portion.of(item).entry(item.meal), null))
        assertEquals(item.copy(kcal = 125.0), editedMeal(item, item.copy(kcal = 125.0), null))
    }

    @Test fun replacingAndRemovingPhotoNeverAltersAnotherItemOrRestoresAStaleVersion() {
        val other = item.copy(id = "b")
        val pair = listOf(item, other)
        val changed = pair.withMealPhoto(item.id, item.photo, "new.jpg")!!
        assertEquals(listOf(item.copy(photo = "new.jpg"), other), changed)
        assertNull(changed.withMealPhoto(item.id, item.photo, null))
        assertNull(changed.withMealPhoto("deleted", null, "new.jpg"))
        assertEquals(listOf(item.copy(photo = null), other), changed.withMealPhoto(item.id, "new.jpg", null))
        assertEquals(listOf(item, other), pair)
    }
}
