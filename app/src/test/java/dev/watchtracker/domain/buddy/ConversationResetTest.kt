package dev.watchtracker.domain.buddy

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationResetTest {
    @Test fun keepsBuddiesAndGroupGoalsWithoutRestoringOldChats() {
        val inbox = BuddyThread("dm_atom", listOf(Buddies.ATOM), "Old personal title", pinned = true)
        val group = BuddyThread("team", listOf("sleep", "diet"), "Team", GroupGoal("Walk after lunch"))
        val chat = conversationThread(Buddies.ATOM, "older").copy(pinned = true)
        val result = listOf(inbox, group, chat).withoutChatHistory()
        assertEquals(listOf(inbox.copy(title = ""), group), result)
        assertEquals(result, result.withoutChatHistory())
    }
}
