package dev.watchtracker.ui.screens

import dev.watchtracker.data.cloud.SupportRequest
import dev.watchtracker.data.cloud.cleanSupportJpeg

import android.service.chooser.ChooserResult
import dev.watchtracker.domain.NightWindow
import dev.watchtracker.domain.UserSettings
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime

class SupportReportTest {
    @Test fun shareRequiresAnAppChoiceForTheCurrentReport() {
        val chosen = ChooserResult.CHOOSER_RESULT_SELECTED_COMPONENT
        assertTrue(selectedReportDestination("a", "a", null, true)) // Legacy component callback.
        assertTrue(selectedReportDestination("a", "a", chosen, true))
        assertFalse(selectedReportDestination(null, null, chosen, true))
        assertFalse(selectedReportDestination(null, "a", chosen, true))
        assertFalse(selectedReportDestination("b", "a", chosen, true))
        assertFalse(selectedReportDestination("a", "a", chosen, false))
        assertFalse(selectedReportDestination("a", "a", null, false))
    }

    @Test fun copyEditAndUnknownResultsCannotConfirmAHandoff() {
        for (type in listOf(ChooserResult.CHOOSER_RESULT_COPY, ChooserResult.CHOOSER_RESULT_EDIT,
                ChooserResult.CHOOSER_RESULT_UNKNOWN, 99)) {
            assertFalse(selectedReportDestination("a", "a", type, true))
        }
    }

    @Test fun requireDescriptionEvenWithVersion() {
        assertNull(reportText(ReportType.TEMPLATE, " \n ", "1.2.3"))
        assertNull(reportText(ReportType.BUG, "bad\u0000text", null))
        assertNull(reportText(ReportType.FEATURE, "x".repeat(2001), null))
        assertNotNull(reportText(ReportType.BUG, "x".repeat(2000), null))
    }

    @Test fun reportIsExactlyTheReviewedTextAndOptionalVersion() {
        val plain = "Open Health · Report a template issue\n\nRows overlap."
        assertEquals(plain, reportText(ReportType.TEMPLATE, "  Rows overlap.  ", null))
        assertEquals("$plain\n\nApp version 1.2.3", reportText(ReportType.TEMPLATE, "Rows overlap.", "1.2.3"))
    }

    @Test fun editingReviewedContentChangesRetryIdentityButOpeningTheEditorDoesNot() {
        val first = reportRevision(ReportType.BUG, "A row wraps.", null, "review-a.jpg")
        assertEquals(first, reportRevision(ReportType.BUG, " A row wraps. ", null, "review-a.jpg"))
        assertNotEquals(first, reportRevision(ReportType.FEATURE, "A row wraps.", null, "review-a.jpg"))
        assertNotEquals(first, reportRevision(ReportType.BUG, "A row wraps.", "1.0", "review-a.jpg"))
        assertNotEquals(first, reportRevision(ReportType.BUG, "A row wraps.", null, null))
        assertNotEquals(first, reportRevision(ReportType.BUG, "A row wraps.", null, "review-b.jpg"))
        assertNotEquals(first, reportRevision(ReportType.BUG, "Two rows.", null, "review-a.jpg"))
    }

    @Test fun supportPhotoStripsAllMetadataEvenWhenTheScanContainsAnEscapedMarker() {
        // Structural baseline fixture. The scan contains a stuffed 0xff byte and a restart.
        fun bytes(vararg input: Int) = ByteArray(input.size) { input[it].toByte() }
        val start = bytes(0xff, 0xd8)
        val frame = bytes(0xff, 0xc0, 0, 11, 8, 0, 2, 0, 2, 1, 1, 0x11, 0)
        val scan = bytes(0xff, 0xda, 0, 8, 1, 1, 0, 0, 63, 0, 0x10, 0xff, 0, 0xe1, 0xff, 0xd0, 0xff, 0xd9)
        val clean = start + frame + scan
        val id = "5d20b6a6-0f08-41e3-af6c-56100e97a333"
        val payload = SupportRequest(id, "feature", "Large type", "1.0.2", clean).payload()
        assertEquals(setOf("reportId", "type", "description", "appVersion", "screenshotJpegBase64"),
            payload.keys().asSequence().toSet())
        assertEquals("1.0.2", payload.getString("appVersion"))
        assertEquals(java.util.Base64.getEncoder().encodeToString(clean), payload.getString("screenshotJpegBase64"))
        for (marker in (0xe0..0xef) + 0xfe) {
            val metadata = bytes(0xff, marker, 0, 5, 1, 2, 3)
            assertArrayEquals(clean, cleanSupportJpeg(start + metadata + frame + metadata + scan))
            val original = SupportRequest(id, "bug", "Label", null, start + metadata + frame + scan)
            assertTrue(runCatching { original.payload() }.isFailure)
        }
        for (malformed in listOf(clean + bytes(1), clean.copyOf(clean.size - 1),
            start + frame.copyOf().apply { this[1] = 0xc2.toByte() } + scan,
            start + frame.copyOf().apply { this[5] = 0x10 } + scan,
            start + bytes(0xff, 0xe1, 0xff, 0xff) + frame + scan)) {
            assertTrue(runCatching { cleanSupportJpeg(malformed) }.isFailure)
        }
    }

    private val settings = UserSettings(age = 41, bedtime = LocalTime.of(23, 15), sleepGoalFromHistory = true,
        sleepNeedHours = 7.5, maxHrOverride = 189)

    @Test fun changingHeartRateDoesNotChangeSleepSourceOrProfile() {
        assertEquals(settings.copy(maxHrOverride = 0), calculationChanges(settings, 0, 450))
        assertEquals(settings.copy(maxHrOverride = 175), calculationChanges(settings, 175, 450))
    }

    @Test fun changingAReadingWindowPreservesTheSleepGoalAndOtherSettings() {
        val choices = settings.calculations.copy(hrvWindow = NightWindow.SESSION)
        val updated = calculationChanges(settings, 189, 450, choices)
        assertEquals(settings.copy(calculations = choices), updated)
        assertEquals(choices, calculationChanges(updated, 175, 480).calculations)
    }

    @Test fun changingSleepMakesTheNewGoalManual() {
        assertEquals(settings.copy(sleepNeedHours = 8.25, sleepGoalFromHistory = false), calculationChanges(settings, 189, 495))
    }

    @Test(expected = IllegalArgumentException::class) fun rejectImpossibleSleepDuration() {
        calculationChanges(settings, 0, -1)
    }
}
