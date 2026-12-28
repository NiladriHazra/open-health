package dev.watchtracker.data.notes

import dev.watchtracker.domain.notes.Block
import dev.watchtracker.domain.notes.BlockType
import dev.watchtracker.domain.notes.NoteDoc
import dev.watchtracker.domain.notes.NoteTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class NoteMigrationTest {
    /** A version 1 file as the old app wrote it: one daily log, one free-form page, Atom's facts for both. */
    private val v1 = """
        {"version": 1,
         "docs": [
           {"id": "day-2026-10-07", "title": "", "date": "2026-10-07", "updatedAt": 1791400000000,
            "blocks": [{"id": "b1", "type": "PARAGRAPH", "text": "Slept badly, two coffees after 3pm", "checked": false},
                       {"id": "b2", "type": "CHECKLIST", "text": "Bed by 11", "checked": true}]},
           {"id": "page-1", "title": "Marathon plan", "date": null, "updatedAt": 1791500000000,
            "blocks": [{"id": "b3", "type": "HEADING1", "text": "Week 1", "checked": false},
                       {"id": "b4", "type": "BULLET", "text": "Easy 5k", "checked": false}]},
           {"id": "page-2", "date": null, "updatedAt": 1791500000001, "blocks": []}
         ],
         "pending": {"day-2026-10-07": {"facts": {"mood": 2, "moodWords": ["tired"], "energy": null, "stress": null, "habits": [],
                                                  "exercises": [], "intake": [], "symptoms": [], "sleepNotes": "slept badly", "summary": "Rough night."},
                                        "hash": 42, "dismissed": ["sleep"], "confirmed": true}},
         "confirmed": [{"noteId": "day-2026-10-07", "date": "2026-10-07", "at": 1791400000500,
                        "facts": {"mood": 2, "moodWords": [], "energy": null, "stress": null, "habits": [], "exercises": [],
                                  "intake": [], "symptoms": [], "sleepNotes": null, "summary": "Rough night."}}]}
    """.trimIndent()

    @Test
    fun `daily logs and pages become one list of pages`() {
        val s = NoteJson.decode(v1)
        assertEquals(3, s.docs.size)

        val day = s.docs.first { it.id == "day-2026-10-07" }
        assertEquals("Wednesday, 7 October 2026", day.title)
        assertEquals(LocalDate.of(2026, 10, 7), day.date)
        assertTrue(day.isDaily)
        assertEquals(listOf("b1", "b2"), day.blocks.map { it.id })
        assertTrue(day.blocks[1].checked)
        assertEquals(1791400000000, day.updatedAt)
        assertFalse(day.pinned)

        val page = s.docs.first { it.id == "page-1" }
        assertEquals("Marathon plan", page.title)
        assertFalse(page.isDaily)
        val expectedDay = java.time.Instant.ofEpochMilli(1791500000000).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(expectedDay, page.date)
        assertEquals(BlockType.HEADING1, page.blocks[0].type)

        // A page with no blocks still opens with one empty block.
        assertEquals(1, s.docs.first { it.id == "page-2" }.blocks.size)
    }

    @Test
    fun `atom facts stay linked to the migrated pages`() {
        val s = NoteJson.decode(v1)
        val p = s.pending.getValue("day-2026-10-07")
        assertEquals(2, p.facts.mood)
        assertEquals(setOf("sleep"), p.dismissed)
        assertTrue(p.confirmed)
        assertEquals(1, s.confirmed.size)
        assertEquals("day-2026-10-07", s.confirmed[0].noteId)
    }

    @Test
    fun `migrated state round trips through the new format unchanged`() {
        val migrated = NoteJson.decode(v1)
        val text = NoteJson.encode(migrated)
        assertEquals(NoteJson.VERSION, NoteJson.version(text))
        assertEquals(migrated, NoteJson.decode(text))
    }

    @Test
    fun `old files without a version number are treated as version 1`() {
        val noVersion = v1.replace("\"version\": 1,", "")
        assertEquals(1, NoteJson.version(noVersion))
        assertEquals("Wednesday, 7 October 2026", NoteJson.decode(noVersion).docs.first().title)
    }

    @Test
    fun `new fields survive a round trip`() {
        val doc = NoteDoc(
            id = "x",
            title = "Headache",
            date = LocalDate.of(2026, 10, 9),
            blocks = listOf(Block(id = "m", type = BlockType.MOOD, text = "meh", value = 2), Block(id = "s", type = BlockType.SYMPTOM, text = "headache", value = 3)),
            createdAt = 10,
            updatedAt = 20,
            pinned = true,
        )
        val back = NoteJson.decode(NoteJson.encode(NotesState(docs = listOf(doc)))).docs.single()
        assertEquals(doc, back)
        assertTrue(back.plainText().contains("Mood: Low (2/5). meh"))
        assertTrue(back.plainText().contains("Symptom: headache (severe)"))
    }

    @Test
    fun `an untouched day page is empty and a template fills an untitled page`() {
        val today = NoteDoc.daily(LocalDate.of(2026, 10, 9))
        assertTrue(today.isEmpty)
        val filled = NoteTemplate.SYMPTOM_LOG.applyTo(NoteDoc(title = ""))
        assertEquals("Symptom log", filled.title)
        assertEquals(BlockType.SYMPTOM, filled.blocks.first().type)
        // A day page keeps its date as the title.
        assertEquals(today.title, NoteTemplate.DAILY_REFLECTION.applyTo(today).title)
    }

    @Test
    fun `an untouched template page counts as empty and previews skip headings`() {
        val page = NoteTemplate.SYMPTOM_LOG.applyTo(NoteDoc())
        assertTrue(page.isEmpty)
        val written = page.copy(blocks = page.blocks.map { if (it.type == BlockType.PARAGRAPH) it.copy(text = "Lower back stiffness") else it })
        assertFalse(written.isEmpty)
        assertEquals("Lower back stiffness", written.preview)
    }
}
