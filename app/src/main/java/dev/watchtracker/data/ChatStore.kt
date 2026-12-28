package dev.watchtracker.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A saved conversation with Atom. */
data class Conversation(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messages: List<StoredMessage>,
)

data class StoredMessage(
    val fromUser: Boolean,
    val text: String,
    val quickReplies: List<String> = emptyList(),
    /** What Atom read before answering, one line each. */
    val steps: List<String> = emptyList(),
    val sources: List<String> = emptyList(),
    val thoughtMs: Long? = null,
    /** What Atom changed in the app for this reply. */
    val actions: List<String> = emptyList(),
)

/** Conversations as JSON in app-private storage, newest first. */
class ChatStore(context: Context) {
    private val file = File(context.filesDir, "chats.json")

    internal fun clear() {
        java.nio.file.Files.deleteIfExists(file.toPath())
    }

    fun load(): List<Conversation> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val msgs = o.getJSONArray("messages")
            Conversation(
                id = o.getString("id"),
                title = o.getString("title"),
                updatedAt = o.getLong("updatedAt"),
                messages = (0 until msgs.length()).map { k ->
                    val m = msgs.getJSONObject(k)
                    val replies = m.optJSONArray("replies")
                    fun strings(key: String) = m.optJSONArray(key)?.let { r -> (0 until r.length()).map { r.getString(it) } }.orEmpty()
                    StoredMessage(
                        m.getBoolean("user"), m.getString("text"), replies?.let { r -> (0 until r.length()).map { r.getString(it) } }.orEmpty(),
                        strings("steps"), strings("sources"), m.optLong("thoughtMs", -1).takeIf { it >= 0 }, strings("actions"),
                    )
                },
            )
        }.sortedByDescending { it.updatedAt }
    }.getOrDefault(emptyList())

    fun save(conversations: List<Conversation>) {
        val array = JSONArray()
        conversations.forEach { c ->
            array.put(
                JSONObject()
                    .put("id", c.id).put("title", c.title).put("updatedAt", c.updatedAt)
                    .put(
                        "messages",
                        JSONArray().apply {
                            c.messages.forEach { m ->
                                put(
                                    JSONObject().put("user", m.fromUser).put("text", m.text).put("replies", JSONArray(m.quickReplies))
                                        .put("steps", JSONArray(m.steps)).put("sources", JSONArray(m.sources)).put("actions", JSONArray(m.actions))
                                        .apply { m.thoughtMs?.let { put("thoughtMs", it) } },
                                )
                            }
                        },
                    ),
            )
        }
        file.writeText(array.toString())
    }
}
