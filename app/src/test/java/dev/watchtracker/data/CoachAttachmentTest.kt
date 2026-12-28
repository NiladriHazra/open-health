package dev.watchtracker.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachAttachmentTest {
    @Test fun scalesByLongestEdgeWithoutEnlargingSmallPhotos() {
        assertEquals(1280 to 960, coachDimensions(4000, 3000, false))
        assertEquals(960 to 1280, coachDimensions(3000, 4000, false))
        assertEquals(320 to 240, coachDimensions(320, 240, false))
        assertEquals(960 to 1280, coachDimensions(600, 800, true))
        assertEquals(1 to 1280, coachDimensions(1, 30000, true))
    }

    @Test fun rejectsInvalidOrExcessiveDimensions() {
        rejects { coachDimensions(0, 12, true) }
        rejects { coachDimensions(12000, 12000, false) }
        rejects { coachDimensions(Int.MAX_VALUE, Int.MAX_VALUE, false) }
    }

    @Test fun acceptsExactLimitsButNeverTruncates() {
        checkCoachPages(10)
        rejects { checkCoachPages(11) }
        rejects { checkCoachPages(0) }
        checkCoachFileSize(20L * 1024 * 1024)
        rejects { checkCoachFileSize(20L * 1024 * 1024 + 1) }
        rejects { checkCoachFileSize(0) }
    }

    private fun rejects(block: () -> Unit) {
        val failure = runCatching(block).exceptionOrNull()
        assertTrue(failure is IllegalArgumentException && !failure.message.isNullOrBlank())
    }
}
