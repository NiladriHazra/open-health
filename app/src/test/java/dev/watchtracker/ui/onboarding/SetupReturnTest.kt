package dev.watchtracker.ui.onboarding

import dev.watchtracker.data.auth.GoogleAuthError
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.ui.screens.firstNightEntry
import dev.watchtracker.ui.screens.nightQuestions
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SetupReturnTest {
    private val date = LocalDate.of(2026, 2, 14)
    private val entry = JournalEntry(date, mapOf(Behavior.SUGAR to true, Behavior.LATE_MEAL to false), "note")

    @Test fun lastNightSavesOnlyUnansweredVisibleChoicesOnTheWakeDate() {
        val choices = mapOf(Behavior.DEVICE_IN_BED to false, Behavior.LATE_MEAL to true, Behavior.HYDRATED to true)
        val saved = firstNightEntry(entry, choices, Behavior.entries.toSet())
        assertEquals(entry.copy(answers = entry.answers + (Behavior.DEVICE_IN_BED to false)), saved)
        assertNull(firstNightEntry(entry, choices, setOf(Behavior.LATE_MEAL)))
        assertNull(firstNightEntry(entry, emptyMap(), nightQuestions.toSet()))
        assertNull(firstNightEntry(requireNotNull(saved), choices, nightQuestions.toSet()))
    }

    @Test fun loginCancellationHasNoErrorAndUnexpectedMessagesAreSuppressed() {
        assertNull(signInIssue(GoogleAuthError.Cancelled()))
        val missing = GoogleAuthError.NoAccount()
        assertEquals(missing.userMessage, signInIssue(missing))
        assertFalse(signInIssue(IllegalStateException("private failure"))!!.contains("private"))
    }

    @Test fun selectedPrioritiesDetermineWhichExamplesAppearFirst() {
        val goals = setOf(FocusPriority.EATING_HABITS, FocusPriority.FALL_ASLEEP, FocusPriority.STRENGTH)
        assertEquals(FocusPreview.MEAL_SCAN, FocusPreview.firstFor(FocusArea.WELLBEING, goals))
        assertEquals(FocusPreview.WIND_DOWN_PREVIEW, FocusPreview.firstFor(FocusArea.SLEEP, goals))
        assertEquals(FocusPreview.LIFTS, FocusPreview.firstFor(FocusArea.FITNESS, goals))
        assertEquals(FocusPreview.HABITS, FocusPreview.firstFor(FocusArea.WELLBEING, emptySet()))
    }
}
