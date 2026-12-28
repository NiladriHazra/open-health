package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CoachTurnRepliesTest {
    private val replies = listOf("Better sleep", "More energy", "Lose weight", "General health")

    @Test
    fun inlineListIsCutBackToTheQuestion() {
        val msg = "Welcome. What matters most to you right now: better sleep, more energy, lose weight or general health?"
        assertEquals("Welcome. What matters most to you right now?", CoachTurn.withoutListedReplies(msg, replies))
    }

    @Test
    fun bulletOptionsAreRemoved() {
        val msg = "What should we focus on?\n- Better sleep\n- More energy\n- **Lose weight**"
        assertEquals("What should we focus on?", CoachTurn.withoutListedReplies(msg, replies))
    }

    @Test
    fun singleMentionStays() {
        val msg = "Better sleep starts with a fixed wake time."
        assertEquals(msg, CoachTurn.withoutListedReplies(msg, replies))
    }
}
