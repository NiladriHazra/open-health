package dev.watchtracker

import org.junit.Assert.*
import org.junit.Test

class ChatRetryTest {
    private val question = ChatMessage(true, "Compare this week")
    private val error = ChatMessage(false, "Offline", isError = true)

    @Test fun retryKeepsExactlyOneUserTurn() {
        val failed = listOf(question, error)
        assertEquals(question.text, failed.failedDraft())
        assertEquals(listOf(question), failed.withQuestion(question.text))
        assertEquals(listOf(question), failed.withQuestion(null))
    }

    @Test fun editsAndFreshQuestionsPreserveEarlierQuestions() {
        val failed = listOf(question, error)
        assertEquals(listOf(question, ChatMessage(true, "Compare last week")), failed.withQuestion("Compare last week"))
        val answered = listOf(question, ChatMessage(false, "Answer"))
        assertEquals(answered + question, answered.withQuestion(question.text))
    }

    @Test fun completedActionsAndSystemTurnsCannotBecomeDrafts() {
        assertNull(listOf(question, error.copy(actions = listOf("Updated"))).failedDraft())
        assertNull(listOf(error).failedDraft())
        assertNull(listOf(question, ChatMessage(false, "A reply"), error).failedDraft())
        assertNull(listOf(question.copy(note = true), error).failedDraft())
    }
}
