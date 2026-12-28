package dev.watchtracker.ui.screens

import dev.watchtracker.AtomData
import org.junit.Assert.*
import org.junit.Test

class AtomResetTest {
    @Test fun eachActionOnlyTargetsTheAdvertisedLocalStore() {
        assertEquals(listOf(AtomData.CHATS), AtomReset.CHATS.pending(emptySet()))
        assertEquals(listOf(AtomData.FILES), AtomReset.FILES.pending(emptySet()))
        assertEquals(listOf(AtomData.MEMORIES), AtomReset.MEMORIES.pending(emptySet()))
        assertEquals(listOf(AtomData.CHATS, AtomData.MEMORIES, AtomData.FILES),
            AtomReset.ALL.pending(emptySet()))
    }

    @Test fun writingAReplyBlocksTranscriptAndMemoryErasure() {
        assertFalse(AtomReset.CHATS.available(emptySet(), replying = true))
        assertFalse(AtomReset.MEMORIES.available(emptySet(), replying = true))
        assertFalse(AtomReset.ALL.available(emptySet(), replying = true))
        assertTrue(AtomReset.FILES.available(emptySet(), replying = true))
    }

    @Test fun aRetryOnlyAttemptsOutstandingStores() {
        val partial = setOf(AtomData.CHATS)
        assertFalse(AtomReset.CHATS.available(partial, replying = false))
        assertEquals(listOf(AtomData.MEMORIES, AtomData.FILES), AtomReset.ALL.pending(partial))
        val all = partial + AtomData.MEMORIES + AtomData.FILES
        assertTrue(AtomReset.ALL.pending(all).isEmpty())
        assertFalse(AtomReset.ALL.available(all, replying = false))
    }
}
