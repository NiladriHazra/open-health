package dev.watchtracker.data

import org.junit.Assert.*
import org.junit.Test

class PhotoSelectionTest {
    private val first = CoachAttachment("a", listOf(byteArrayOf(1)), false)
    private val second = CoachAttachment("b", listOf(byteArrayOf(2)), false)

    @Test fun keepsOrderAndRemovesTheChosenPhoto() {
        val pair = combinePhotos(listOf(first, second))
        assertEquals("2 images", pair.label)
        assertSame(first.pages.single(), pair.pages.first())
        val last = requireNotNull(pair.withoutPhoto(0))
        assertEquals("Image", last.label)
        assertSame(second.pages.single(), last.pages.single())
        assertNull(last.withoutPhoto(0))
        assertEquals(2, pair.pages.size)
    }

    @Test fun rejectsMixedFilesAndOversizeSelections() {
        val pdf = first.copy(pdf = true)
        assertEquals("PDF · 1 page", pdf.label)
        assertTrue(runCatching { combinePhotos(listOf(first, pdf)) }.isFailure)
        assertTrue(runCatching { combinePhotos(List(11) { first }) }.isFailure)
        val larger = first.copy(pages = listOf(ByteArray(1024 * 1024)))
        assertTrue(runCatching { combinePhotos(List(9) { larger }) }.isFailure)
        assertEquals(10, combinePhotos(List(10) { first }).pages.size)
    }
}
