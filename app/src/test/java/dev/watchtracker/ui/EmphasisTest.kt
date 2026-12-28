package dev.watchtracker.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import dev.watchtracker.ui.components.emphasized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EmphasisTest {
    @Test
    fun markersBecomeBoldAndDisappear() {
        val s = emphasized("Get **10 minutes** of daylight", Color.Black)
        assertEquals("Get 10 minutes of daylight", s.text)
        val bold = s.spanStyles.single()
        assertEquals(FontWeight.SemiBold, bold.item.fontWeight)
        assertEquals("10 minutes", s.text.substring(bold.start, bold.end))
    }

    @Test
    fun strayMarkersNeverShow() {
        val s = emphasized("Recovery **72% and *rising", Color.Black)
        assertFalse(s.text.contains("*"))
    }
}
