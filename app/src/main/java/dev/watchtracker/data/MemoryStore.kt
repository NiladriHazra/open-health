package dev.watchtracker.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Epoch milliseconds. Existing entries without an expiry remain permanent. */
data class MemoryFact(val text: String, val category: String, val learnedAt: Long, val expiresAt: Long? = null) {
    fun isActive(now: Long = System.currentTimeMillis()): Boolean = expiresAt == null || expiresAt > now
}

/** One writer for the memory editor, foreground chat and scheduled routines. */
class MemoryStore internal constructor(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    private var revision = 0L
    private var cleanupNeeded = false
    private val stored = MutableStateFlow(read().filter { fact ->
        fact.isActive(now()).also { if (!it) cleanupNeeded = true }
    })
    val facts: StateFlow<List<MemoryFact>> = stored.asStateFlow()

    internal data class Snapshot(val revision: Long, val facts: List<MemoryFact>)

    private fun read(): List<MemoryFact> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val expiry = if (o.isNull("expiresAt")) null else o.optLong("expiresAt", 0L)
            MemoryFact(text, o.optString("category", "other"), o.optLong("learnedAt"), expiry)
        }
    }.getOrDefault(emptyList())

    /** Filter on every access, even when Android has suspended the expiry timer. */
    fun load(): List<MemoryFact> {
        val time = now()
        val current = stored.value
        return if (current.all { it.isActive(time) }) current else current.filter { it.isActive(time) }
    }

    @Synchronized
    internal fun snapshot() = Snapshot(revision, load())

    @Synchronized
    internal fun applyIfCurrent(snapshot: Snapshot, updated: List<MemoryFact>): Boolean {
        if (snapshot.revision != revision || snapshot.facts != load()) return false
        commit(updated)
        return true
    }

    /** Compare against the whole original fact. A stale editor cannot overwrite a newer edit. */
    @Synchronized
    fun replace(original: MemoryFact?, replacement: MemoryFact?): Boolean {
        val current = load()
        val index = if (original == null) -1 else current.indexOf(original)
        if (original != null && index == -1) return false
        val next = current.toMutableList()
        if (replacement == null) {
            if (index == -1) return false
            next.removeAt(index)
        } else {
            val fact = replacement.copy(text = replacement.text.trim())
            if (fact.text.isEmpty() || !fact.isActive(now())) return false
            if (current.withIndex().any { (i, other) -> i != index && other.text.equals(fact.text, true) }) return false
            if (index == -1) next.add(fact) else next[index] = fact
        }
        commit(next)
        return true
    }

    /** A reset also invalidates extractions begun against an already empty list. */
    @Synchronized
    fun clear() {
        cleanupNeeded = true
        commit(emptyList())
    }

    @Synchronized
    fun forget(match: String): Int {
        require(match.isNotBlank()) { "Specify a memory to forget." }
        val current = load()
        val kept = current.filterNot { it.text.contains(match, ignoreCase = true) }
        commit(kept)
        return current.size - kept.size
    }

    @Synchronized
    fun pruneExpired() {
        val active = load()
        try {
            commit(active)
        } catch (_: java.io.IOException) {
            // Hide expired text immediately even on a full disk. Retry cleanup on resume.
            cleanupNeeded = true
            revision++
            stored.value = active
        }
    }

    private fun commit(facts: List<MemoryFact>) {
        val time = now()
        val active = facts.filter { it.isActive(time) }
        if (!cleanupNeeded && active == stored.value) return
        val array = JSONArray()
        active.forEach { fact ->
            val row = JSONObject().put("text", fact.text).put("category", fact.category).put("learnedAt", fact.learnedAt)
            fact.expiresAt?.let { row.put("expiresAt", it) }
            array.put(row)
        }
        // Do not leave a half-written memory list if the process exits during a save.
        val pending = File(file.parentFile, "${file.name}.tmp")
        try {
            pending.writeText(array.toString())
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
        cleanupNeeded = false
        revision++
        stored.value = active
    }

    companion object {
        @Volatile private var instance: MemoryStore? = null
        fun get(context: Context): MemoryStore = instance ?: synchronized(this) {
            instance ?: MemoryStore(File(context.applicationContext.filesDir, "atom_memory.json")).also { instance = it }
        }
    }
}
