package dev.watchtracker.data.cloud

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Atom's reply from the server, built from the user's memory graph and synced summaries. */
data class AtomReply(val text: String, val model: String, val conversationId: String, val memoriesUsed: Int)

/**
 * Talks to the `atom-chat` function. The server picks what Atom sees (profile card, latest days,
 * the most relevant memories, recent turns and a rolling summary), so each request is small
 * however long the user has used the app. Memory updates happen on the server after the reply.
 */
class AtomCloud(context: Context) {
    private val cloud = Cloud.get(context)

    suspend fun chat(conversationId: String, message: String, noteSnippets: List<String> = emptyList()): Result<AtomReply> = runCatching {
        cloud.ensureUser()
        val body = JSONObject()
            .put("conversationId", conversationId)
            .put("message", message)
            .put("notes", JSONArray(noteSnippets.take(10)))
        val execution = cloud.execute(Cloud.ATOM_CHAT, body)
        parseReply(execution.status, execution.body)
    }

    companion object {
        /** Conversation ID format is 36 chars, no leading symbol. */
        fun conversationId(localId: String): String =
            ("c" + localId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }).take(36)

        internal fun parseReply(status: Int, body: String): AtomReply {
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (status !in 200..299 || json == null || json.has("error")) {
                throw IllegalStateException(json?.optString("error")?.ifBlank { null } ?: "Atom is unavailable (HTTP $status)")
            }
            return AtomReply(
                text = json.getString("reply"),
                model = json.optString("model"),
                conversationId = json.optString("conversationId"),
                memoriesUsed = json.optInt("memoriesUsed"),
            )
        }
    }
}
