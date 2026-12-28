package dev.watchtracker.ui.screens

import dev.watchtracker.data.records.HealthRecordStore
import dev.watchtracker.data.records.ReadRecord
import dev.watchtracker.data.records.RecordDraft
import dev.watchtracker.data.records.RecordKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class RecordSourceTest {
    private val imported = Instant.parse("2025-04-12T03:00:00Z").toEpochMilli()
    private fun record(id: String) = ReadRecord(
        RecordDraft(id, "Medication record", null, RecordKind.MEDICATION,
            "• Sample A: 1 tablet at 08:00\nNotes:\nRecorded at handover.", emptyList(), 1, imported),
        listOf(id.toByteArray()),
    )

    @Test fun confirmingADatePreservesImportTimeAndTextAndReleasesDraftPages() {
        val nav = RecordNavigation()
        val read = record("one")
        nav.addDraft(read)
        nav.draftId = "one"
        assertSame(read.previews, nav.pagesFor("one"))
        assertTrue(runCatching { read.draft.confirm() }.isFailure)
        val day = LocalDate.of(2024, 1, 5)
        val store = HealthRecordStore.preview()
        store.add(read.draft.copy(date = day).confirm())
        nav.removeDraft(read.draft.id)
        val saved = store.reports.value.single()
        assertEquals(day, saved.date)
        assertEquals(imported, saved.added)
        assertEquals(read.draft.summary, saved.summary)
        assertEquals(1, saved.pages)
        assertTrue(nav.pagesFor("one").isEmpty())
        assertTrue(nav.drafts.isEmpty())
        assertNull(nav.draftId)
    }

    @Test fun pagesStayWithTheirDraftBoundedToOneBatchAndClearOnExit() {
        val nav = RecordNavigation()
        repeat(RECORD_BATCH_LIMIT) { nav.addDraft(record("$it")) }
        nav.draftId = "0"
        nav.addDraft(record("new"))
        assertEquals("0", nav.pagesFor("0").single().decodeToString())
        assertTrue(nav.pagesFor("1").isEmpty())
        assertEquals("new", nav.pagesFor("new").single().decodeToString())
        assertEquals(RECORD_BATCH_LIMIT + 1, nav.drafts.size)
        nav.removeDraft("new")
        assertTrue(nav.pagesFor("new").isEmpty())
        nav.clearPreviews()
        assertTrue(nav.drafts.all { nav.pagesFor(it.id).isEmpty() })
    }

    @Test fun missingMetadataNeverBecomesAnEpochDateOrAnInventedImport() {
        assertEquals("Import date unavailable", sourceInfo(2, 0L, ZoneOffset.UTC))
        assertEquals("Save date unavailable", sourceInfo(0, 0L, ZoneOffset.UTC))
        assertEquals("Saved Apr 12, 2025", sourceInfo(0, imported, ZoneOffset.UTC))
        assertEquals("Imported Apr 11, 2025", sourceInfo(2, imported, ZoneOffset.ofHours(-5)))
    }

    @Test fun labelsOnlyStyleTextBeforeAnExplicitSeparator() {
        val line = "• Sample A: 1 tablet at 08:00"
        assertEquals("• Sample A:", line.take(recordLabelEnd(line)))
        assertEquals(6, recordLabelEnd("Notes:"))
        assertEquals(0, recordLabelEnd("Taken at 08:00"))
        assertEquals(0, recordLabelEnd("1:10 dilution"))
        assertEquals(0, recordLabelEnd("No dose recorded"))
    }
}
