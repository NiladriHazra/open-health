package dev.watchtracker.ui.notes

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.notes.NoteReader
import dev.watchtracker.data.notes.NoteStore
import dev.watchtracker.data.notes.NotesState
import dev.watchtracker.data.notes.PendingFacts
import dev.watchtracker.data.notes.ReaderBlock
import dev.watchtracker.domain.notes.Block
import dev.watchtracker.domain.notes.BlockOps
import dev.watchtracker.domain.notes.BlockType
import dev.watchtracker.domain.notes.EditResult
import dev.watchtracker.domain.notes.NoteDoc
import dev.watchtracker.domain.notes.NoteExtraction
import dev.watchtracker.domain.notes.NoteFacts
import dev.watchtracker.domain.notes.NoteTemplate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Where the AI is with the open note. */
sealed interface ReadStatus {
    data object Idle : ReadStatus
    data object Reading : ReadStatus
    data class Blocked(val reason: ReaderBlock) : ReadStatus
    data class Failed(val message: String) : ReadStatus
}

/** A one-shot request for the editor to focus a block with the cursor at [cursor]. */
data class FocusRequest(val blockId: String, val cursor: Int, val nonce: Long = System.nanoTime())

/** Lets another screen (the journal) ask Notes to open today's page when it next shows. */
object NotesLaunch {
    @Volatile private var today = false

    fun requestToday() {
        today = true
    }

    internal fun consumeToday(): Boolean = today.also { today = false }
}

data class NotesUi(
    val loaded: Boolean = false,
    /** The open page, or null for the list. */
    val openId: String? = null,
    val query: String = "",
    val notes: NotesState = NotesState(),
    val focus: FocusRequest? = null,
    val read: ReadStatus = ReadStatus.Idle,
    val today: LocalDate = LocalDate.now(),
) {
    /** The page being edited; today's page exists here before it is saved. */
    val current: NoteDoc?
        get() = openId?.let { id -> notes.docs.firstOrNull { it.id == id } ?: NoteDoc.daily(today).takeIf { it.id == id } }

    /** Today's page if it has been written in. */
    val todayPage: NoteDoc? get() = notes.docs.firstOrNull { it.id == NoteDoc.dailyId(today) }

    private fun matches(d: NoteDoc) = query.isBlank() || d.plainText().contains(query.trim(), ignoreCase = true)

    /** Pinned pages (today's page is shown on its own row above). */
    val pinned: List<NoteDoc>
        get() = notes.docs.filter { it.pinned && it.id != NoteDoc.dailyId(today) && matches(it) }.sortedByDescending { it.updatedAt }

    /** Everything else, most recently edited first. */
    val recent: List<NoteDoc>
        get() = notes.docs.filter { !it.pinned && it.id != NoteDoc.dailyId(today) && matches(it) }.sortedByDescending { it.updatedAt }

    /** Whether today's row shows: always, unless a search leaves it out. */
    val showToday: Boolean get() = query.isBlank() || todayPage?.let(::matches) == true

    val pending: PendingFacts? get() = current?.let { notes.pending[it.id] }
}

class NotesViewModel(app: Application) : AndroidViewModel(app) {
    private val store = NoteStore.get(app)
    private val reader = NoteReader(app)
    private val _ui = MutableStateFlow(NotesUi())
    val ui: StateFlow<NotesUi> = _ui.asStateFlow()

    private var saveJob: Job? = null
    private var readJob: Job? = null
    private val deleted = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            val loaded = store.load()
            _ui.update { it.copy(loaded = true, notes = loaded) }
            store.state.collect { s -> _ui.update { it.copy(notes = merge(it.notes, s)) } }
        }
        if (NotesLaunch.consumeToday()) openToday()
    }

    /** Called when the screen shows, so a request from the journal opens today's page. */
    fun onShown() {
        if (NotesLaunch.consumeToday()) openToday()
        val today = LocalDate.now()
        if (_ui.value.today != today) _ui.update { it.copy(today = today) }
    }

    /** Disk state wins for facts; for notes, whichever copy was edited last wins, so unsaved typing survives. */
    private fun merge(local: NotesState, disk: NotesState): NotesState {
        val byId = disk.docs.associateBy { it.id }.toMutableMap()
        local.docs.forEach { doc ->
            val saved = byId[doc.id]
            if (doc.id !in deleted && (saved == null || doc.updatedAt > saved.updatedAt)) byId[doc.id] = doc
        }
        return disk.copy(docs = byId.values.filter { it.id !in deleted })
    }

    fun setQuery(q: String) = _ui.update { it.copy(query = q) }

    /** Opens today's page, creating it in memory if it doesn't exist yet. */
    fun openToday() {
        val today = LocalDate.now()
        _ui.update { it.copy(today = today, openId = NoteDoc.dailyId(today), read = ReadStatus.Idle, focus = null) }
    }

    /** Starts a blank page, optionally from a template. */
    fun newPage(template: NoteTemplate? = null) {
        val blank = NoteDoc()
        val doc = template?.applyTo(blank) ?: blank
        val focusBlock = doc.blocks.firstOrNull { it.type != BlockType.HEADING2 && it.type != BlockType.DIVIDER } ?: doc.blocks.first()
        _ui.update {
            it.copy(
                openId = doc.id,
                read = ReadStatus.Idle,
                focus = if (template == null) null else FocusRequest(focusBlock.id, 0),
            )
        }
        commit(doc, save = true)
    }

    fun openPage(id: String) = _ui.update { it.copy(openId = id, read = ReadStatus.Idle, focus = null) }

    /** Closes the page; one left empty is removed so the list stays tidy. */
    fun closePage() {
        val doc = _ui.value.current
        _ui.update { it.copy(openId = null, read = ReadStatus.Idle, focus = null) }
        if (doc != null && doc.isEmpty && _ui.value.notes.docs.any { it.id == doc.id }) deletePage(doc.id)
    }

    fun deletePage(id: String) {
        deleted += id
        _ui.update { it.copy(openId = if (it.openId == id) null else it.openId, notes = it.notes.copy(docs = it.notes.docs.filter { d -> d.id != id })) }
        viewModelScope.launch {
            store.update { s -> s.copy(docs = s.docs.filter { it.id != id }, pending = s.pending - id) }
        }
    }

    fun togglePin(id: String) {
        val doc = _ui.value.notes.docs.firstOrNull { it.id == id } ?: _ui.value.current?.takeIf { it.id == id } ?: return
        deleted -= id
        commit(doc.copy(pinned = !doc.pinned, updatedAt = doc.updatedAt + 1), save = true, read = false)
    }

    /** Fills the open page from a template. */
    fun applyTemplate(template: NoteTemplate) {
        val doc = _ui.value.current ?: return
        val next = template.applyTo(doc).copy(updatedAt = System.currentTimeMillis())
        val focusBlock = next.blocks.firstOrNull { it.type != BlockType.HEADING2 && it.type != BlockType.DIVIDER && it.text.isEmpty() }
        commit(next, save = true)
        focusBlock?.let { b -> _ui.update { it.copy(focus = FocusRequest(b.id, 0)) } }
    }

    // ---- Editing --------------------------------------------------------------------------

    fun setTitle(title: String) = edit { it.copy(title = title) }

    /** Plain typing inside a block; applies markdown shortcuts as they're typed. */
    fun setText(index: Int, text: String) = editBlocks { blocks ->
        val updated = blocks[index].copy(text = text)
        val shortcut = BlockOps.markdown(updated)
        val out = blocks.toMutableList().apply { set(index, shortcut ?: updated) }
        if (shortcut?.type == BlockType.DIVIDER) {
            // "---" makes a divider and moves on to a fresh line.
            out.add(index + 1, Block())
            EditResult(out, index + 1, 0)
        } else {
            EditResult(out, -1, 0)
        }
    }

    fun split(index: Int, cursor: Int) = editBlocks { BlockOps.split(it, index, cursor) }

    fun backspaceAtStart(index: Int) = editBlocks { BlockOps.backspaceAtStart(it, index) }

    /** Slash menu choice: clears the "/query" and converts the block. */
    fun applySlash(index: Int, type: BlockType) = editBlocks { blocks ->
        val cleared = blocks.toMutableList().apply { set(index, blocks[index].copy(text = "")) }
        BlockOps.convert(cleared, index, type)
    }

    /** The toolbar's "+": opens the block menu on a fresh line. */
    fun openSlash(index: Int) = editBlocks { BlockOps.openSlash(it, index) }

    /** Toolbar block-type buttons: turn the focused block into [type] (or back into text). */
    fun convert(index: Int, type: BlockType) = editBlocks { blocks ->
        if (index !in blocks.indices) return@editBlocks EditResult(blocks, -1, 0)
        val target = if (blocks[index].type == type && type != BlockType.DIVIDER) BlockType.PARAGRAPH else type
        BlockOps.convert(blocks, index, target)
    }

    fun rate(index: Int, value: Int) = editBlocks { EditResult(BlockOps.rate(it, index, value), -1, 0) }

    fun moveBy(index: Int, delta: Int) = editBlocks { blocks ->
        val to = index + delta
        if (index !in blocks.indices || to !in blocks.indices) EditResult(blocks, -1, 0)
        else EditResult(BlockOps.move(blocks, index, to), to, Int.MAX_VALUE)
    }

    fun toggleChecked(index: Int) = editBlocks { blocks ->
        EditResult(blocks.toMutableList().apply { set(index, blocks[index].copy(checked = !blocks[index].checked)) }, -1, 0)
    }

    fun move(from: Int, to: Int) = editBlocks { EditResult(BlockOps.move(it, from, to), -1, 0) }

    fun deleteBlock(index: Int) = editBlocks { EditResult(BlockOps.delete(it, index), (index - 1).coerceAtLeast(0), Int.MAX_VALUE) }

    /** Enter in the title moves to the first block. */
    fun focusStart() {
        val first = _ui.value.current?.blocks?.firstOrNull() ?: return
        _ui.update { it.copy(focus = FocusRequest(first.id, 0)) }
    }

    /** Focus a block when the user taps empty space below the last one. */
    fun focusEnd() {
        val doc = _ui.value.current ?: return
        val last = doc.blocks.last()
        if (last.type == BlockType.DIVIDER || last.type.rated || last.text.isNotEmpty()) {
            editBlocks { blocks -> EditResult(blocks + Block(), blocks.size, 0) }
        } else {
            _ui.update { it.copy(focus = FocusRequest(last.id, last.text.length)) }
        }
    }

    private fun editBlocks(op: (List<Block>) -> EditResult) {
        val doc = _ui.value.current ?: return
        val result = op(doc.blocks)
        val focus = result.blocks.getOrNull(result.focus)?.let { FocusRequest(it.id, result.cursor.coerceAtMost(it.text.length)) }
        commit(doc.copy(blocks = result.blocks, updatedAt = System.currentTimeMillis()))
        if (focus != null) _ui.update { it.copy(focus = focus) }
    }

    private fun edit(transform: (NoteDoc) -> NoteDoc) {
        val doc = _ui.value.current ?: return
        commit(transform(doc).copy(updatedAt = System.currentTimeMillis()))
    }

    /** Updates the in-memory note at once, then saves after a short pause and schedules an AI read. */
    private fun commit(doc: NoteDoc, save: Boolean = false, read: Boolean = true) {
        deleted -= doc.id
        _ui.update { ui ->
            val docs = ui.notes.docs.filter { it.id != doc.id } + doc
            ui.copy(notes = ui.notes.copy(docs = docs))
        }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            if (!save) delay(SAVE_DEBOUNCE_MS)
            persist(doc.id)
        }
        if (read) scheduleRead(doc.id)
    }

    private suspend fun persist(id: String) {
        val doc = _ui.value.notes.docs.firstOrNull { it.id == id } ?: return
        store.update { s ->
            // An untouched day page isn't worth keeping.
            val docs = s.docs.filter { it.id != id } + listOfNotNull(doc.takeUnless { it.isDaily && it.isEmpty && !it.pinned })
            s.copy(docs = docs)
        }
    }

    // ---- AI understanding ---------------------------------------------------------------

    private fun scheduleRead(id: String) {
        readJob?.cancel()
        readJob = viewModelScope.launch {
            delay(READ_DEBOUNCE_MS)
            readNow(id, force = false)
        }
    }

    /** Reads the open note now (the "Read note" action). */
    fun readCurrent() {
        val id = _ui.value.current?.id ?: return
        readJob?.cancel()
        readJob = viewModelScope.launch { readNow(id, force = true) }
    }

    private suspend fun readNow(id: String, force: Boolean) {
        val doc = _ui.value.notes.docs.firstOrNull { it.id == id } ?: return
        val text = doc.plainText()
        // Template headings and a day's date title aren't writing; wait for real words or a rating.
        val written = doc.blocks.filter { it.type != BlockType.HEADING1 && it.type != BlockType.HEADING2 }.sumOf { it.text.trim().length }
        if (written < MIN_READ_CHARS && doc.blocks.none { it.value > 0 }) return
        val hash = text.hashCode()
        if (!force && _ui.value.notes.pending[id]?.sourceHash == hash) return
        reader.blocked()?.let { reason ->
            _ui.update { it.copy(read = ReadStatus.Blocked(reason)) }
            return
        }
        _ui.update { it.copy(read = ReadStatus.Reading) }
        try {
            val facts = reader.read(doc)
            store.update { s ->
                val previous = s.pending[id]
                s.copy(pending = s.pending + (id to PendingFacts(facts, hash, previous?.dismissed.orEmpty().takeIf { previous?.sourceHash == hash }.orEmpty())))
            }
            _ui.update { it.copy(read = ReadStatus.Idle) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            // A newer edit replaced this read; it isn't a failure.
            _ui.update { it.copy(read = ReadStatus.Idle) }
            throw e
        } catch (e: Exception) {
            _ui.update { it.copy(read = ReadStatus.Failed(e.message ?: "Couldn't read this note.")) }
        }
    }

    /** Toggles whether a found fact will be kept when the user confirms. */
    fun toggleChip(chipId: String) = updatePending { p ->
        p.copy(dismissed = if (chipId in p.dismissed) p.dismissed - chipId else p.dismissed + chipId, confirmed = false)
    }

    /** Edits a 1 to 5 rating the AI found (mood, energy or stress). */
    fun setRating(chipId: String, value: Int) = updatePending { p ->
        val f = p.facts
        val facts = when (chipId) {
            "mood" -> f.copy(mood = value)
            "energy" -> f.copy(energy = value)
            "stress" -> f.copy(stress = value)
            else -> f
        }
        p.copy(facts = facts, dismissed = p.dismissed - chipId, confirmed = false)
    }

    /** Saves the kept facts as a confirmed extraction for this note (replacing any earlier one). */
    fun confirm() {
        val doc = _ui.value.current ?: return
        val pending = _ui.value.notes.pending[doc.id] ?: return
        val kept: NoteFacts = dev.watchtracker.domain.notes.NoteParsing.without(pending.facts, pending.dismissed)
        val date = doc.date
        viewModelScope.launch {
            store.update { s ->
                val confirmed = s.confirmed.filter { it.noteId != doc.id } + listOfNotNull(
                    NoteExtraction(doc.id, date, kept).takeUnless { kept.isEmpty },
                )
                s.copy(confirmed = confirmed, pending = s.pending + (doc.id to pending.copy(confirmed = true)))
            }
        }
    }

    private fun updatePending(transform: (PendingFacts) -> PendingFacts) {
        val id = _ui.value.current?.id ?: return
        viewModelScope.launch {
            store.update { s ->
                val p = s.pending[id] ?: return@update s
                s.copy(pending = s.pending + (id to transform(p)))
            }
        }
    }

    override fun onCleared() {
        // Flush any unsaved edit when the screen goes away.
        val id = _ui.value.current?.id
        if (saveJob?.isActive == true && id != null) {
            kotlinx.coroutines.runBlocking { persist(id) }
        }
        super.onCleared()
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 600L
        const val READ_DEBOUNCE_MS = 2000L
        const val MIN_READ_CHARS = 12
    }
}
