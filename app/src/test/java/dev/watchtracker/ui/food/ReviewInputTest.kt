package dev.watchtracker.ui.food

import dev.watchtracker.data.food.BarcodeResult
import org.junit.Assert.*
import org.junit.Test

class ReviewInputTest {
    @Test fun paddedAndFormattedVersionsDoNotCreateDuplicateProducts() {
        assertEquals(barcodeKey("036000291452"), barcodeKey("0 036000 291452"))
        assertEquals(barcodeKey("036000291452"), barcodeKey("00-036000291452"))
        assertNotEquals(barcodeKey("036000291452"), barcodeKey("860004246480"))
    }

    @Test fun distinguishesNetworkErrorsFromAnUnlistedProduct() {
        val code = "860004246480"
        assertNotEquals(BarcodeResult.Offline(code).problem(), BarcodeResult.NotFound(code).problem())
        assertNotEquals(BarcodeResult.Invalid.problem(), BarcodeResult.NoNutrition(code, null, null, null).problem())
    }

    @Test fun editingAnotherFieldDoesNotRoundNutrientValues() {
        listOf(0.0, 0.0005, 17.695, 12.75089, 191.7777).forEach { amount ->
            assertEquals(amount, editedAmount(reviewAmount(amount), amount)!!, 0.0)
        }
        assertEquals(12.5, editedAmount("12,5", 10.0)!!, 0.0)
        assertEquals(0.0, editedAmount("0", 10.0)!!, 0.0)
    }

    @Test fun invalidNumbersAreRejectedInsteadOfBeingCoercedOrConcatenated() {
        listOf("", "1-2", "57mg", "1.2.3", "Infinity", "-5", "NaN", "2e5").forEach {
            assertNull(editedAmount(it, 7.0))
        }
    }
}
