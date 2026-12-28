package dev.watchtracker.data.food

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProductBarcodeTest {
    @Test fun acceptsPrintedSeparatorsAndKeepsLeadingZeroes() {
        assertEquals("036000291452", ProductBarcode.digits("0 36000-29145 2"))
        for (code in listOf("12345670", "0 36000-29145 2", "4006381333931", "00123456789012", "860004246480")) {
            assertTrue(code, ProductBarcode.valid(code))
        }
    }

    @Test fun validatesCompactUpcWithExpandedCheckDigit() {
        assertTrue(ProductBarcode.valid("04252614"))
        assertFalse(ProductBarcode.valid("04252615"))
    }

    @Test fun invalidCodesAreRejectedBeforeAnyLookup() = runBlocking {
        for (code in listOf("", "123", "00000000", "4006381333932", "https://example.com/860004246480",
            "86000424648a0", "123456789", "123456789012345")) {
            assertFalse(code, ProductBarcode.valid(code))
            assertSame(BarcodeResult.Invalid, OpenFoodFacts.find(code))
        }
    }
}
