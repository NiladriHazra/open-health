package dev.watchtracker.ui.screens

import dev.watchtracker.data.records.LabMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResultFieldsTest {
    private val marker = LabMarker("Sample", 7.5, "u", -1.0, 11.0, "Other", 2)

    @Test fun manualDecimalsAndMissingBoundsKeepPinAndCategory() {
        assertEquals(marker, ResultFields(marker).parsed(marker))
        assertEquals(marker.copy(value = 5.2, low = null, high = 9.0),
            ResultFields("5,2", " u ", "", "9").parsed(marker))
    }

    @Test fun invalidInputCannotClearOrCorruptAnExistingValue() {
        val input = ResultFields(marker)
        assertNull(input.copy(value = "").parsed(marker))
        assertNull(input.copy(value = "NaN").parsed(marker))
        assertNull(input.copy(high = "Infinity").parsed(marker))
        assertNull(input.copy(low = "11").parsed(marker))
        assertNull(input.copy(low = "not numeric").parsed(marker))
    }
}
