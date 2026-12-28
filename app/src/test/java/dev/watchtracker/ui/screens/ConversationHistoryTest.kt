package dev.watchtracker.ui.screens

import dev.watchtracker.AiState
import dev.watchtracker.ChatMessage
import dev.watchtracker.domain.buddy.*
import org.junit.Assert.*
import org.junit.Test

class ConversationHistoryTest {
    private val inbox = BuddyThread("dm_atom", listOf("atom"), updatedAt = 1)
    private val chat = conversationThread("atom", "xyz").copy(updatedAt = 2)

    @Test fun primaryInboxAndIndependentChatStayDistinct() {
        assertTrue(inbox.isInboxFor("atom"))
        assertFalse(inbox.isConversation)
        assertFalse(chat.isInboxFor("atom"))
        assertTrue(chat.isConversation)
        assertFalse(inbox.isInboxFor("sleep"))
    }

    @Test fun historyExcludesGroupsAndClearedInboxes() {
        val group = BuddyThread("group", listOf("atom", "sleep"))
        val state = AiState(buddies = Buddies.builtIns, threads = listOf(inbox, group, chat))
        assertEquals(listOf(chat), state.savedChats())
        assertEquals(listOf(chat, inbox), state.copy(previews = mapOf("dm_atom" to "Question")).savedChats())
        assertEquals(listOf(chat, inbox), state.copy(chat = listOf(ChatMessage(true, "Q"))).savedChats())
        assertTrue(state.copy(buddies = emptyList()).savedChats().isEmpty())
    }

    @Test fun titleKeepsEditedValueAndUsesOnlyFirstLineAsFallback() {
        assertEquals("Walking", conversationTitle(" Walking ", "My question", "New chat"))
        assertEquals("My question", conversationTitle("", "\n My question\nOther details", "New chat"))
        assertEquals("New chat", conversationTitle("", null, "New chat"))
        assertEquals(80, conversationTitle("a".repeat(81), null, "").length)
    }
}
