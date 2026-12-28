package dev.watchtracker.ui.screens

import dev.watchtracker.ChatMessage
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class CoachContextTest {
    private val date = LocalDate.of(2026, 12, 18)

    @Test fun selectedDaySharesOnlyTheVisibleSummary() {
        val day = DayMetrics(date, 62, null, 9.18, emptyList(), null, 56, false,
            41.0, null, null, 7123L, null, null, null, emptyList(), emptyList())
        val state = UiState(selectedDate = date, days = listOf(day, day.copy(date = date.minusDays(1), steps = 42L)))
        assertEquals("Home · 2026-12-18\nStrain 9.2 · Recovery 62% · 7123 steps", homeContext(state))
        assertEquals("Home · 2026-12-19\nNo readings recorded", homeContext(state.copy(selectedDate = date.plusDays(1))))
    }

    @Test fun noContextUnlessAttachedAndRemovedOnReset() {
        val draft = CoachDraft()
        val question = "What stands out?"
        assertEquals(question, questionWithContext(question, draft.homeSummary))
        draft.homeSummary = "Home · $date"
        assertEquals("Home · $date\n\n$question", questionWithContext(question, draft.homeSummary))
        assertEquals("Home · $date\n\nSummarize this day.", questionWithContext(" ", draft.homeSummary))
        draft.reset()
        assertNull(draft.homeSummary)
    }

    @Test fun closingOrSwitchingAccountsDoesNotCarryOverTheSummary() {
        val session = CoachFileSession()
        session.draft("a", "one").homeSummary = "Yesterday"
        assertNull(session.draft("a", "two").homeSummary)
        assertEquals("Yesterday", session.draft("a", "one").homeSummary)
        assertNull(session.draft("b", "one").homeSummary)
        session.draft("b", "one").homeSummary = "Today"
        session.bind("b", consent = false)
        assertNull(session.draft("b", "one").homeSummary)
    }

    @Test fun overlayShowsOnlyNewTurnsAcrossRetries() {
        val older = ChatMessage(false, "Earlier")
        val failed = ChatMessage(false, "Offline", isError = true)
        val user = ChatMessage(true, "Question")
        val answer = ChatMessage(false, "Answer")
        assertTrue(quickTurns(listOf(older, failed), 1).isEmpty())
        assertEquals(listOf(user, failed), quickTurns(listOf(older, user, failed), 1))
        assertEquals(listOf(user, answer), quickTurns(listOf(older, failed, user, answer), 1))
    }

    @Test fun contextPreviewPreservesTheFullQuestionAndAllowsMissingReadings() {
        val question = "Compare this day.\n\nWhat changed?"
        listOf("Strain 12.8 · Recovery 60% · Sleep 7h 30m · 7422 steps", "No readings recorded", "0 steps").forEach {
            val snapshot = "Home · $date\n$it"
            assertEquals(snapshot to question, sentHomeContext(questionWithContext(question, snapshot)))
        }
    }

    @Test fun plainMessagesAndUnknownFormatsAreNeverTruncated() {
        assertNull(sentHomeContext("Home · $date\nNotes\n\nHello"))
        assertNull(sentHomeContext("Home · yesterday\n30 steps\n\nHello"))
        assertNull(sentHomeContext("Home · $date\n30 steps\n\n"))
        assertNull(sentHomeContext("Compare my week"))
    }
}
