package dev.watchtracker.ui.workout

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutSourceTest {
    private val session = LiveSession("Template", 72L, Instant.EPOCH, emptyList())

    @Test fun onlyExplicitWatchChoiceOpensThePickerForTheNewTemplateSession() {
        assertNull(watchPickerStart(WorkoutCompanion.PHONE, null, session, 72L))
        assertEquals(session.start, watchPickerStart(WorkoutCompanion.WEAR, null, session, 72L))
    }

    @Test fun anOldOrUnrelatedSessionDoesNotInheritThePickerRequest() {
        assertNull(watchPickerStart(WorkoutCompanion.WEAR, session, session, 72L))
        assertNull(watchPickerStart(WorkoutCompanion.WEAR, null, null, 72L))
        assertNull(watchPickerStart(WorkoutCompanion.WEAR, null, session, 99L))
        assertNull(watchPickerStart(WorkoutCompanion.WEAR, null, session.copy(reviewAtMs = 100L), 72L))
    }
}
