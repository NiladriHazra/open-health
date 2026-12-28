package dev.watchtracker.data.buddy

import android.content.Context
import dev.watchtracker.data.StoredMessage
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.BuddyThread
import dev.watchtracker.domain.buddy.isInboxFor
import dev.watchtracker.domain.buddy.withoutChatHistory
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import dev.watchtracker.domain.buddy.Cadence
import dev.watchtracker.domain.buddy.Focus
import dev.watchtracker.domain.buddy.GroupGoal
import dev.watchtracker.domain.buddy.Routine
import dev.watchtracker.domain.buddy.ToolGroup
import dev.watchtracker.ui.atom.AtomColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** A message in a buddy thread: who said it (a buddy id, or null for the user) and what. */
data class ThreadMessage(val author: String?, val message: StoredMessage, val note: Boolean = false)

/**
 * Buddies (built-ins with the user's changes, plus their own), and every thread's messages, as
 * JSON in app storage. One instance per process so the chat and the background routines agree.
 */
class BuddyStore private constructor(context: Context) {
    private val buddiesFile = File(context.filesDir, "buddies.json")
    private val threadsFile = File(context.filesDir, "buddy_threads.json")
    private val prefs = context.getSharedPreferences("buddies", Context.MODE_PRIVATE)
    private val _buddies = MutableStateFlow<List<Buddy>>(emptyList())
    private val _threads = MutableStateFlow<List<Pair<BuddyThread, List<ThreadMessage>>>>(emptyList())
    val buddies: StateFlow<List<Buddy>> = _buddies
    val threads: StateFlow<List<Pair<BuddyThread, List<ThreadMessage>>>> = _threads

    init {
        _buddies.value = readBuddies()
        _threads.value = readThreads()
    }

    fun buddy(id: String): Buddy? = _buddies.value.firstOrNull { it.id == id }

    @Synchronized fun saveBuddy(b: Buddy) {
        _buddies.value = if (_buddies.value.any { it.id == b.id }) _buddies.value.map { if (it.id == b.id) b else it } else _buddies.value + b
        writeBuddies()
    }

    /** Custom buddies are deleted (with their thread); built-ins can't be. */
    @Synchronized fun deleteBuddy(id: String) {
        if (_buddies.value.firstOrNull { it.id == id }?.builtIn != false) return
        _buddies.value = _buddies.value.filter { it.id != id }
        _threads.value = _threads.value.filterNot { (t, _) -> t.buddyIds == listOf(id) }
            .map { (t, m) -> t.copy(buddyIds = t.buddyIds - id) to m }
        writeBuddies(); writeThreads()
    }

    /** The one-to-one thread with a buddy, created on first use. */
    @Synchronized fun directThread(buddyId: String): BuddyThread =
        _threads.value.firstOrNull { (t, _) -> t.isInboxFor(buddyId) }?.first
            ?: BuddyThread("dm_$buddyId", listOf(buddyId)).also { _threads.value = _threads.value + (it to emptyList()); writeThreads() }

    fun messages(threadId: String): List<ThreadMessage> = _threads.value.firstOrNull { it.first.id == threadId }?.second.orEmpty()

    fun thread(threadId: String): BuddyThread? = _threads.value.firstOrNull { it.first.id == threadId }?.first

    @Synchronized fun saveThread(thread: BuddyThread, messages: List<ThreadMessage>? = null) {
        val keep = messages ?: messages(thread.id)
        _threads.value = listOf(thread to keep) + _threads.value.filter { it.first.id != thread.id }
        writeThreads()
    }

    @Volatile internal var historyGeneration = 0L
        private set

    /** Resolve only the matching receipt. Never recreate a chat cleared while the file was being saved. */
    @Synchronized internal fun resolveReceipt(id: String, generation: Long, action: String, result: String) {
        if (historyGeneration != generation) return
        val thread = thread(id) ?: return
        val current = messages(id)
        val next = current.map { item ->
            val m = item.message
            if (m.fromUser || action !in m.actions) item
            else item.copy(message = m.copy(actions = m.actions.map { if (it == action) result else it }))
        }
        if (next != current) saveThread(thread.copy(updatedAt = System.currentTimeMillis()), next)
    }

    /** A scheduled check-in may finish after the user has erased the transcript it read. */
    @Synchronized fun append(threadId: String, message: ThreadMessage, generation: Long = historyGeneration): Boolean {
        if (generation != historyGeneration) return false
        val t = thread(threadId) ?: return false
        saveThread(t.copy(updatedAt = System.currentTimeMillis()), messages(threadId) + message)
        return true
    }

    @Synchronized fun deleteThread(threadId: String) {
        _threads.value = _threads.value.filter { it.first.id != threadId }
        writeThreads()
    }

    // ---- JSON --------------------------------------------------------------------------------

    private fun readBuddies(): List<Buddy> {
        val saved = runCatching {
            if (!buddiesFile.exists()) emptyList() else JSONArray(buddiesFile.readText()).let { a -> (0 until a.length()).map { decodeBuddy(a.getJSONObject(it)) } }
        }.getOrDefault(emptyList())
        // Built-ins always exist; the saved copy keeps the user's changes (pin, label, routines).
        // Default routines added in a later version are seeded once, so buddies speak up on their own.
        val seed = prefs.getInt("seed", 0)
        val builtIns = Buddies.builtIns.map { b ->
            val mine = saved.firstOrNull { it.id == b.id }?.copy(builtIn = true) ?: return@map b
            if (seed >= SEED) mine else mine.copy(routines = mine.routines + b.routines.filter { r -> mine.routines.none { it.id == r.id } })
        }
        if (seed < SEED) prefs.edit().putInt("seed", SEED).apply()
        return builtIns + saved.filter { s -> Buddies.builtIns.none { it.id == s.id } }
    }

    private fun writeBuddies() = runCatching { buddiesFile.writeText(JSONArray(_buddies.value.map(::encodeBuddy)).toString()) }

    private fun readThreads(): List<Pair<BuddyThread, List<ThreadMessage>>> = runCatching {
        if (!threadsFile.exists()) return emptyList()
        val a = JSONArray(threadsFile.readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val msgs = o.optJSONArray("messages") ?: JSONArray()
            decodeThread(o) to (0 until msgs.length()).map { decodeMessage(msgs.getJSONObject(it)) }
        }
    }.getOrDefault(emptyList())

    /** Publish the reset only after the replacement is durable. Keep the inbox for check-ins. */
    @Synchronized
    fun clearHistory() {
        val kept = _threads.value.map { it.first }.withoutChatHistory()
        val temp = File.createTempFile("threads", ".tmp", threadsFile.parentFile)
        try {
            temp.writeText(JSONArray(kept.map { encodeThread(it).put("messages", JSONArray()) }).toString())
            Files.move(temp.toPath(), threadsFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        _threads.value = kept.map { it to emptyList<ThreadMessage>() }
        historyGeneration++
    }

    private fun writeThreads() = runCatching {
        threadsFile.writeText(JSONArray(_threads.value.map { (t, m) -> encodeThread(t).put("messages", JSONArray(m.takeLast(400).map(::encodeMessage))) }).toString())
    }

    private fun strings(a: JSONArray?) = a?.let { (0 until it.length()).map { i -> it.getString(i) } }.orEmpty()

    private fun encodeBuddy(b: Buddy) = JSONObject().put("id", b.id).put("name", b.name).put("role", b.role).put("instructions", b.instructions)
        .put("color", b.color.name).put("focus", JSONArray(b.focus.map { it.name })).put("tools", JSONArray(b.tools.map { it.name }))
        .put("personality", b.personality.toJson())
        .put("label", b.label).put("builtIn", b.builtIn).put("pinned", b.pinned)
        .put("routines", JSONArray(b.routines.map { r ->
            JSONObject().put("id", r.id).put("time", r.time.toString()).put("days", JSONArray(r.days.map { it.name })).put("task", r.task)
                .put("enabled", r.enabled).put("name", r.name).apply {
                    r.lastRun?.let { put("lastRun", it.toString()) }
                    r.endDate?.let { put("endDate", it.toString()) }
                }
        }))

    private fun decodeBuddy(o: JSONObject) = Buddy(
        id = o.getString("id"), name = o.getString("name"), role = o.optString("role"), instructions = o.optString("instructions"),
        color = runCatching { AtomColor.valueOf(o.getString("color")) }.getOrDefault(AtomColor.SKY),
        focus = strings(o.optJSONArray("focus")).mapNotNull { runCatching { Focus.valueOf(it) }.getOrNull() }.toSet(),
        tools = strings(o.optJSONArray("tools")).mapNotNull { runCatching { ToolGroup.valueOf(it) }.getOrNull() }.toSet(),
        label = o.optString("label"), builtIn = o.optBoolean("builtIn"), pinned = o.optBoolean("pinned"),
        personality = decodePersonality(o),
        routines = o.optJSONArray("routines")?.let { a ->
            (0 until a.length()).map { i ->
                val r = a.getJSONObject(i)
                Routine(r.getString("id"), LocalTime.parse(r.getString("time")), strings(r.optJSONArray("days")).map { DayOfWeek.valueOf(it) }.toSet().ifEmpty { DayOfWeek.entries.toSet() },
                    r.getString("task"), r.optString("lastRun").takeIf { it.isNotBlank() }?.let(LocalDate::parse), r.optBoolean("enabled", true),
                    name = r.optString("name"), endDate = r.optString("endDate").takeIf { it.isNotBlank() }?.let(LocalDate::parse))
            }
        }.orEmpty(),
    )

    private fun encodeThread(t: BuddyThread) = JSONObject().put("id", t.id).put("buddyIds", JSONArray(t.buddyIds)).put("title", t.title)
        .put("pinned", t.pinned).put("updatedAt", t.updatedAt)
        .apply {
            t.goal?.let { g ->
                put("goal", JSONObject().put("objective", g.objective).put("why", g.why).put("metric", g.metric).put("start", g.start.toString()).put("cadence", g.cadence.name)
                    .apply { g.target?.let { put("target", it) }; g.deadline?.let { put("deadline", it.toString()) } })
            }
        }

    private fun decodeThread(o: JSONObject) = BuddyThread(
        id = o.getString("id"), buddyIds = strings(o.optJSONArray("buddyIds")), title = o.optString("title"), pinned = o.optBoolean("pinned"),
        updatedAt = o.optLong("updatedAt"),
        goal = o.optJSONObject("goal")?.let { g ->
            GroupGoal(
                g.getString("objective"), g.optString("why"), g.optString("metric"), if (g.has("target")) g.getDouble("target") else null,
                g.optString("start").takeIf { it.isNotBlank() }?.let(LocalDate::parse) ?: LocalDate.now(),
                g.optString("deadline").takeIf { it.isNotBlank() }?.let(LocalDate::parse),
                runCatching { Cadence.valueOf(g.optString("cadence")) }.getOrDefault(Cadence.DAILY),
            )
        },
    )

    private fun encodeMessage(m: ThreadMessage) = JSONObject().put("note", m.note).apply { m.author?.let { put("author", it) } }
        .put("user", m.message.fromUser).put("text", m.message.text).put("replies", JSONArray(m.message.quickReplies))
        .put("steps", JSONArray(m.message.steps)).put("sources", JSONArray(m.message.sources)).put("actions", JSONArray(m.message.actions))
        .apply { m.message.thoughtMs?.let { put("thoughtMs", it) } }

    private fun decodeMessage(o: JSONObject) = ThreadMessage(
        author = o.optString("author").takeIf { it.isNotBlank() },
        message = StoredMessage(o.getBoolean("user"), o.getString("text"), strings(o.optJSONArray("replies")), strings(o.optJSONArray("steps")),
            strings(o.optJSONArray("sources")), o.optLong("thoughtMs", -1).takeIf { it >= 0 }, strings(o.optJSONArray("actions"))),
        note = o.optBoolean("note"),
    )

    companion object {
        /** Bumped when built-in buddies gain default routines. */
        private const val SEED = 2
        @Volatile private var instance: BuddyStore? = null
        fun get(context: Context): BuddyStore = instance ?: synchronized(this) { instance ?: BuddyStore(context.applicationContext).also { instance = it } }
    }
}
