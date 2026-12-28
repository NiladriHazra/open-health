package dev.watchtracker.data.notes

import android.content.Context
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.notes.Block
import dev.watchtracker.domain.notes.BlockType
import dev.watchtracker.domain.notes.IntakeKind
import dev.watchtracker.domain.notes.LoggedExercise
import dev.watchtracker.domain.notes.LoggedIntake
import dev.watchtracker.domain.notes.NoteDoc
import dev.watchtracker.domain.notes.NoteExtraction
import dev.watchtracker.domain.notes.NoteFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** AI facts for a note awaiting review: what was found, and which chips the user dismissed. */
data class PendingFacts(
    val facts: NoteFacts,
    /** Hash of the note text the facts were read from, so edits trigger a fresh read. */
    val sourceHash: Int,
    val dismissed: Set<String> = emptySet(),
    val confirmed: Boolean = false,
)

/** Everything the notes feature persists. */
data class NotesState(
    val docs: List<NoteDoc> = emptyList(),
    val pending: Map<String, PendingFacts> = emptyMap(),
    val confirmed: List<NoteExtraction> = emptyList(),
)

/**
 * Notes, pending AI facts and confirmed extractions, kept in one JSON file in app-private
 * storage and shared through a process-wide [StateFlow].
 */
class NoteStore private constructor(private val file: File) {
    private val _state = MutableStateFlow(NotesState())
    val state: StateFlow<NotesState> = _state.asStateFlow()
    private var loaded = false

    suspend fun load(): NotesState = withContext(Dispatchers.IO) {
        if (!loaded) {
            _state.value = runCatching {
                if (!file.exists()) return@runCatching NotesState()
                val text = file.readText()
                // Before the first write in the new format, keep a copy of the old file.
                if (NoteJson.version(text) < NoteJson.VERSION) {
                    val backup = File(file.parentFile, "notes.v${NoteJson.version(text)}.json")
                    if (!backup.exists()) file.copyTo(backup)
                }
                NoteJson.decode(text)
            }.getOrDefault(NotesState())
            loaded = true
        }
        _state.value
    }

    /** Applies [transform] and writes the result to disk. */
    suspend fun update(transform: (NotesState) -> NotesState) {
        load()
        _state.update(transform)
        val snapshot = _state.value
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(NoteJson.encode(snapshot))
            tmp.renameTo(file)
        }
    }

    companion object {
        @Volatile private var instance: NoteStore? = null

        fun get(context: Context): NoteStore = instance ?: synchronized(this) {
            instance ?: NoteStore(File(context.applicationContext.filesDir, "notes.json")).also { instance = it }
        }
    }
}

/** Confirmed note facts for the rest of the app (journal, goals, workouts). */
object NoteInsights {
    /** Emits every confirmed extraction, newest first, and again whenever the user confirms more. */
    fun observe(context: Context): Flow<List<NoteExtraction>> {
        val store = NoteStore.get(context)
        return store.state.map { s -> s.confirmed.sortedByDescending { it.date } }
    }

    /** One-off read (loads from disk if needed). */
    suspend fun all(context: Context): List<NoteExtraction> =
        NoteStore.get(context).load().confirmed.sortedByDescending { it.date }
}

/**
 * JSON encoding for [NotesState]; hand-written so the file format is stable and readable.
 *
 * Version 1 had two kinds of note: daily logs (a `date`, usually no title, id `day-<date>`) and
 * free-form pages (`date` null). Version 2 has one: every note is a page with a title, the day it
 * belongs to, created and updated times and a pinned flag. Decoding a version 1 file migrates it:
 * a daily log becomes a page titled with its date (it keeps its id, so Atom's facts stay linked),
 * and a page gets the day it was last edited. Nothing is dropped.
 */
internal object NoteJson {
    const val VERSION = 2

    /** The format version of a stored file (1 when the file predates versioning). */
    fun version(text: String): Int = runCatching { JSONObject(text).optInt("version", 1) }.getOrDefault(1)

    fun encode(s: NotesState): String = JSONObject()
        .put("version", VERSION)
        .put("docs", JSONArray().apply { s.docs.forEach { put(doc(it)) } })
        .put(
            "pending",
            JSONObject().apply {
                s.pending.forEach { (id, p) ->
                    put(
                        id,
                        JSONObject()
                            .put("facts", facts(p.facts))
                            .put("hash", p.sourceHash)
                            .put("dismissed", JSONArray(p.dismissed.toList()))
                            .put("confirmed", p.confirmed),
                    )
                }
            },
        )
        .put(
            "confirmed",
            JSONArray().apply {
                s.confirmed.forEach {
                    put(JSONObject().put("noteId", it.noteId).put("date", it.date.toString()).put("facts", facts(it.facts)).put("at", it.confirmedAt))
                }
            },
        )
        .toString()

    fun decode(text: String): NotesState {
        val o = JSONObject(text)
        val version = o.optInt("version", 1)
        val docs = o.optJSONArray("docs")?.let { a ->
            (0 until a.length()).map { i -> a.getJSONObject(i).let { if (version < 2) migrateDoc(it) else readDoc(it) } }
        }.orEmpty()
        val pending = buildMap {
            val p = o.optJSONObject("pending") ?: JSONObject()
            p.keys().forEach { id ->
                val e = p.getJSONObject(id)
                val dismissed = e.optJSONArray("dismissed")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
                put(id, PendingFacts(readFacts(e.getJSONObject("facts")), e.optInt("hash"), dismissed, e.optBoolean("confirmed")))
            }
        }
        val confirmed = o.optJSONArray("confirmed")?.let { a ->
            (0 until a.length()).map { i ->
                val e = a.getJSONObject(i)
                NoteExtraction(e.getString("noteId"), LocalDate.parse(e.getString("date")), readFacts(e.getJSONObject("facts")), e.optLong("at"))
            }
        }.orEmpty()
        return NotesState(docs, pending, confirmed)
    }

    private fun doc(d: NoteDoc) = JSONObject()
        .put("id", d.id)
        .put("title", d.title)
        .put("date", d.date.toString())
        .put("createdAt", d.createdAt)
        .put("updatedAt", d.updatedAt)
        .put("pinned", d.pinned)
        .put(
            "blocks",
            JSONArray().apply {
                d.blocks.forEach { b ->
                    put(JSONObject().put("id", b.id).put("type", b.type.name).put("text", b.text).put("checked", b.checked).put("value", b.value))
                }
            },
        )

    private fun readBlocks(o: JSONObject): List<Block> = o.optJSONArray("blocks")?.let { a ->
        (0 until a.length()).map { i ->
            val b = a.getJSONObject(i)
            Block(
                id = b.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                type = runCatching { BlockType.valueOf(b.getString("type")) }.getOrDefault(BlockType.PARAGRAPH),
                text = b.optString("text"),
                checked = b.optBoolean("checked"),
                value = b.optInt("value"),
            )
        }
    }.orEmpty().ifEmpty { listOf(Block()) }

    private fun readDoc(o: JSONObject): NoteDoc {
        val updated = o.optLong("updatedAt")
        return NoteDoc(
            id = o.getString("id"),
            title = o.optString("title"),
            date = runCatching { LocalDate.parse(o.getString("date")) }.getOrElse { dayOf(updated) },
            blocks = readBlocks(o),
            createdAt = o.optLong("createdAt", updated),
            updatedAt = updated,
            pinned = o.optBoolean("pinned"),
        )
    }

    /** A version 1 note (daily log or page) as a version 2 page. */
    private fun migrateDoc(o: JSONObject): NoteDoc {
        val updated = o.optLong("updatedAt")
        val logDate = if (o.isNull("date") || !o.has("date")) null else runCatching { LocalDate.parse(o.getString("date")) }.getOrNull()
        val title = o.optString("title")
        return NoteDoc(
            id = o.getString("id"),
            title = if (logDate != null && title.isBlank()) NoteDoc.dailyTitle(logDate) else title,
            date = logDate ?: dayOf(updated),
            blocks = readBlocks(o),
            createdAt = updated,
            updatedAt = updated,
            pinned = false,
        )
    }

    private fun dayOf(millis: Long): LocalDate =
        if (millis <= 0) LocalDate.now() else java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()

    private fun facts(f: NoteFacts): JSONObject = JSONObject()
        .put("mood", f.mood ?: JSONObject.NULL)
        .put("moodWords", JSONArray(f.moodWords))
        .put("energy", f.energy ?: JSONObject.NULL)
        .put("stress", f.stress ?: JSONObject.NULL)
        .put("habits", JSONArray().apply { f.habits.forEach { (k, v) -> put(JSONObject().put("habit", k.name).put("happened", v)) } })
        .put(
            "exercises",
            JSONArray().apply {
                f.exercises.forEach { e ->
                    put(
                        JSONObject().put("name", e.name).put("sets", e.sets ?: JSONObject.NULL).put("reps", e.reps ?: JSONObject.NULL)
                            .put("weightKg", e.weightKg ?: JSONObject.NULL).put("durationMin", e.durationMin ?: JSONObject.NULL)
                            .put("distanceKm", e.distanceKm ?: JSONObject.NULL),
                    )
                }
            },
        )
        .put("intake", JSONArray().apply { f.intake.forEach { put(JSONObject().put("item", it.item).put("kind", it.kind.name).put("time", it.time ?: JSONObject.NULL)) } })
        .put("symptoms", JSONArray(f.symptoms))
        .put("sleepNotes", f.sleepNotes ?: JSONObject.NULL)
        .put("summary", f.summary)

    private fun readFacts(o: JSONObject): NoteFacts {
        fun nInt(k: String) = if (o.isNull(k)) null else o.optInt(k)
        fun strs(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        return NoteFacts(
            mood = nInt("mood"),
            moodWords = strs("moodWords"),
            energy = nInt("energy"),
            stress = nInt("stress"),
            habits = buildMap {
                val a = o.optJSONArray("habits") ?: JSONArray()
                for (i in 0 until a.length()) {
                    val h = a.getJSONObject(i)
                    runCatching { Behavior.valueOf(h.getString("habit")) }.getOrNull()?.let { put(it, h.optBoolean("happened")) }
                }
            },
            exercises = o.optJSONArray("exercises")?.let { a ->
                (0 until a.length()).map { i ->
                    val e = a.getJSONObject(i)
                    fun d(k: String) = if (e.isNull(k)) null else e.optDouble(k)
                    fun n(k: String) = if (e.isNull(k)) null else e.optInt(k)
                    LoggedExercise(e.getString("name"), n("sets"), n("reps"), d("weightKg"), d("durationMin"), d("distanceKm"))
                }
            }.orEmpty(),
            intake = o.optJSONArray("intake")?.let { a ->
                (0 until a.length()).map { i ->
                    val e = a.getJSONObject(i)
                    LoggedIntake(e.getString("item"), runCatching { IntakeKind.valueOf(e.getString("kind")) }.getOrDefault(IntakeKind.OTHER), if (e.isNull("time")) null else e.getString("time"))
                }
            }.orEmpty(),
            symptoms = strs("symptoms"),
            sleepNotes = if (o.isNull("sleepNotes")) null else o.optString("sleepNotes"),
            summary = o.optString("summary"),
        )
    }
}
