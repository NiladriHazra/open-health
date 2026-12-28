package dev.watchtracker

/** Only an unanswered user turn can return to the composer. Never replay tools. */
internal fun List<ChatMessage>.failedDraft(): String? {
    val failure = lastOrNull() ?: return null
    if (!failure.isError || failure.actions.isNotEmpty()) return null
    return getOrNull(lastIndex - 1)?.takeIf { it.fromUser && !it.note && !it.isError }?.text?.takeIf { it.isNotBlank() }
}

internal fun List<ChatMessage>.withQuestion(question: String?): List<ChatMessage> {
    val history = filterNot { it.isError }
    if (question == null || question == failedDraft()) return history
    return history + ChatMessage(true, question)
}
