package dev.watchtracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MissingReadingsTest {
    @Test fun namesReadAsOneSentence() {
        assertEquals("", listInWords(emptyList()))
        assertEquals("Sleep", listInWords(listOf("Sleep")))
        assertEquals("Sleep and HRV", listInWords(listOf("Sleep", "HRV")))
        assertEquals("Sleep, HRV and Breathing", listInWords(listOf("Sleep", "HRV", "Breathing")))
    }
}
