package dev.watchtracker.domain.buddy

/** The primary inbox receives scheduled check-ins. Separate chats never replace it. */
internal fun BuddyThread.isInboxFor(buddyId: String) =
    id == "dm_$buddyId" && !isGroup && buddyIds.singleOrNull() == buddyId

internal val BuddyThread.isConversation: Boolean
    get() = id.startsWith("chat_") && !isGroup && buddyIds.size == 1

/** Clear transcripts and user-written conversation titles, preserving buddies and shared goals. */
internal fun List<BuddyThread>.withoutChatHistory(): List<BuddyThread> = mapNotNull { thread ->
    when {
        thread.isConversation -> null
        thread.isGroup -> thread
        else -> thread.copy(title = "")
    }
}

internal fun conversationThread(buddyId: String, key: String = java.util.UUID.randomUUID().toString()) =
    BuddyThread("chat_$key", listOf(buddyId))

internal fun conversationTitle(title: String, question: String?, fallback: String): String =
    title.trim().ifBlank {
        question.orEmpty().lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() }.orEmpty()
    }.ifBlank { fallback }.take(80)
