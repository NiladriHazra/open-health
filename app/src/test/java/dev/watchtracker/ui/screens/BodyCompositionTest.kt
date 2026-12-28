package dev.watchtracker.ui.screens

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BodyCompositionTest {
    private val day = LocalDate.of(2026, 12, 20)
    private fun line(value: Double, at: LocalDate = day, before: Double? = null) = BodyLine("x", value, "kg", at,
        listOfNotNull(before?.let { at.minusDays(30) to it }, at to value), Color.Black) { it.toString() }

    @Test fun oneWeighInSplitsIntoLeanAndFat() {
        val share = bodyShare(line(80.0), line(56.0), line(30.0))!!
        assertEquals(70f, share.lean, .01f)
        assertEquals(30f, share.fat, .01f)
    }

    @Test fun readingsThatDisagreeAreNotCombined() {
        assertNull(bodyShare(line(80.0), line(56.0, day.minusDays(40)), line(30.0)))
        assertNull(bodyShare(line(80.0), line(30.0), line(20.0)))
        assertNull(bodyShare(line(80.0), null, line(30.0)))
    }

    @Test fun onlyAnImplausibleJumpIsFlagged() {
        assertTrue(line(78.0, before = 44.0).suspectChange())
        assertFalse(line(78.0, before = 76.0).suspectChange())
        assertFalse(line(78.0).suspectChange())
    }
}
