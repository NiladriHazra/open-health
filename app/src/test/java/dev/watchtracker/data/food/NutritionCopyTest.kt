package dev.watchtracker.data.food

import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Metadata
import dev.watchtracker.BuildConfig
import dev.watchtracker.data.SourceMetric
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.data.db.CacheAssembler
import dev.watchtracker.data.db.DailyActivityEntity
import dev.watchtracker.data.externalFoodOrigins
import dev.watchtracker.data.sourceDatesOf
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class NutritionCopyTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val food = FoodEntry(
        id = "814f18d5-d91b-4721-b540-5e3390ebbe56",
        time = Instant.parse("2026-01-02T03:04:05.420Z"),
        meal = Meal.BREAKFAST, name = "Sample cereal", portion = "One bowl", photo = "meal.jpg",
        barcode = "123", kcal = 322.0, protein = 12.34567, carbs = 44.0, fat = 9.2, sodiumMg = 140.0,
        additionalNutrients = mapOf(Nutrient.CALCIUM to 90.0, Nutrient.VITAMIN_B12 to 2.5,
            Nutrient.CAFFEINE to 60.0, Nutrient.WATER to 150.0),
    )
    private val both = CopyOptions(enabled = true, macros = true, micros = true)

    @Test fun noConsentEmptySelectionMissingValuesAndMalformedIdsCannotProduceRecords() {
        assertNull(food.nutritionCopy(CopyOptions()))
        assertNull(food.nutritionCopy(both.copy(macros = false, micros = false)))
        assertNull(food.copy(additionalNutrients = emptyMap(), sodiumMg = 0.0).nutritionCopy(both.copy(macros = false)))
        for (id in listOf("", "ingredient", "1-2-3-4-5", "another:1", "a".repeat(36))) {
            assertNull(food.copy(id = id).nutritionCopy(both))
        }
    }

    @Test fun caloriesAndMacrosUseOnlyTheRoundedValuesShownToTheUser() {
        val copy = food.nutritionCopy(both.copy(micros = false))!!
        assertEquals(listOf(322.0, 12.346, 44.0, 9.2), copy.amounts.map { it.value })
        val record = copy.record(7, zone)
        assertEquals(copy.clientId, record.metadata.clientRecordId)
        assertFalse(copy.clientId.contains(food.id))
        assertEquals(7L, record.metadata.clientRecordVersion)
        assertEquals(Metadata.RECORDING_METHOD_MANUAL_ENTRY, record.metadata.recordingMethod)
        assertEquals(MealType.MEAL_TYPE_BREAKFAST, record.mealType)
        assertEquals(food.time, record.startTime)
        assertEquals(food.time.plusMillis(1), record.endTime)
        assertEquals(ZoneOffset.ofHoursMinutes(5, 30), record.startZoneOffset)
        assertEquals(record.startZoneOffset, record.endZoneOffset)
        assertEquals(322.0, record.energy!!.inKilocalories, 1e-8)
        assertEquals(12.346, record.protein!!.inGrams, 1e-8)
        assertEquals(44.0, record.totalCarbohydrate!!.inGrams, 1e-8)
        assertEquals(9.2, record.totalFat!!.inGrams, 1e-8)
        assertNull(record.sodium)
        assertNull(record.calcium)
        assertNull(record.name)
        assertFalse(copy.toString().contains("Sample cereal"))
        assertFalse(copy.toString().contains("meal.jpg"))
    }

    @Test fun mineralsAndVitaminsUseLabelUnitsAndCanBeCopiedAlone() {
        val copy = food.nutritionCopy(both.copy(macros = false))!!
        assertEquals(listOf("Sodium", "Calcium", "Vitamin B12"), copy.amounts.map { it.label })
        val record = copy.record(1, zone)
        assertNull(record.energy)
        assertNull(record.protein)
        assertNull(record.totalFat)
        assertNull(record.totalCarbohydrate)
        assertNull(record.caffeine)
        assertEquals(0.140, record.sodium!!.inGrams, 1e-10)
        assertEquals(0.090, record.calcium!!.inGrams, 1e-10)
        assertEquals(0.0000025, record.vitaminB12!!.inGrams, 1e-10)
    }

    @Test fun unknownZeroNegativeOversizedAndNonfiniteAmountsAreOmitted() {
        val invalid = food.copy(protein = Double.NaN, fat = -0.5, carbs = 0.0, sodiumMg = 100_001.0,
            additionalNutrients = mapOf(Nutrient.CHROMIUM to 100_000_001.0, Nutrient.IRON to Double.POSITIVE_INFINITY,
                Nutrient.SELENIUM to 0.00001))
        val copy = invalid.nutritionCopy(both)!!
        assertEquals(listOf(CopyAmount("Calories", 322.0, "kcal")), copy.amounts)
        assertNull(invalid.copy(kcal = 100_001.0).nutritionCopy(both))
        assertNull(copy.record(1, zone).totalCarbohydrate)
    }

    @Test fun revisionsAlwaysAdvanceAndOnlyTheSameLoggedItemReusesItsClientId() {
        val first = food.nutritionCopy(both)!!
        val next = food.copy(kcal = 450.0, time = food.time.plusSeconds(30)).nutritionCopy(both)!!
        val other = food.copy(id = "4104c9b4-4591-4327-949f-61978d140ac0").nutritionCopy(both)!!
        val pending = CopyReceipt().next(150)
        val retry = CopyReceipt.read(pending.encode("device"), "device").next(100)
        assertTrue(retry.pending)
        assertEquals(151L, retry.version)
        assertEquals(first.record(pending.version, zone).metadata.clientRecordId,
            next.record(retry.version, zone).metadata.clientRecordId)
        assertNotEquals(first.clientId, other.clientId)
    }

    @Test fun interruptedWritesRemainRemovableOnlyToTheOriginalProfile() {
        val saved = CopyReceipt().next(100).encode("alice")
        assertTrue(CopyReceipt.read(saved, "alice").canRemove)
        assertFalse(CopyReceipt.read(null, "alice").canRemove)
        for (receipt in listOf(CopyReceipt.read(saved, "bob"), CopyReceipt.read("broken", "alice"))) {
            assertTrue(receipt.blocked)
            assertFalse(receipt.canRemove)
            assertTrue(runCatching { receipt.next(101) }.isFailure)
        }
    }

    @Test fun staleDuplicatedOrDeletedFoodCannotBeSubmitted() {
        assertTrue(listOf(food).matchesReviewedFood(food))
        assertFalse(listOf(food, food).matchesReviewedFood(food))
        assertFalse(listOf(food.copy(kcal = 80.0)).matchesReviewedFood(food))
        assertFalse(emptyList<FoodEntry>().matchesReviewedFood(food))
    }

    @Test fun missingOrSelfOnlyWritersMustNeverTurnIntoUnrestrictedReads() {
        val app = DataOrigin("dev.watchtracker")
        val external = DataOrigin("example.food")
        assertNull(externalFoodOrigins(emptySet(), app.packageName))
        assertNull(externalFoodOrigins(setOf(app), app.packageName))
        assertEquals(setOf(external), externalFoodOrigins(setOf(app, external), app.packageName))
    }

    @Test fun cachedSelfNutritionCannotWinAnAggregateOrAppearAsAnExternalFoodSource() {
        val own = DailyActivityEntity(1, 311L, null, null, origin = BuildConfig.APPLICATION_ID,
            nutritionKcal = 99.0, proteinG = 3.0)
        val other = own.copy(origin = "other.food", steps = null, nutritionKcal = 415.0, proteinG = 7.0)
        val rows = listOf(own, other)
        val result = CacheAssembler.dailyTotals(rows, SourcePolicy.Policy()).values.single()
        assertEquals(415.0, result.nutritionKcal!!, 1e-8)
        assertEquals(7.0, result.proteinG!!, 1e-8)
        assertEquals(311L, result.steps!!)
        assertNull(CacheAssembler.dailyTotals(listOf(own), SourcePolicy.Policy()).values.single().nutritionKcal)
        val dates = sourceDatesOf(emptyList(), rows, emptySet(), setOf(SourceMetric.NUTRITION.permission), zone)
        assertEquals(setOf(other.origin), dates.getValue(SourceMetric.NUTRITION).keys)
    }
}
