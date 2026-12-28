package dev.watchtracker.data.records

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class RecordDraftTest {
    private val source = """{"kind":"LAB","lab":"Panel","summary":"Printed excerpt","date":"2020-06-06",
        "markers":[{"name":"Sample","value":7.2,"low":-1,"high":8,"unit":"g","category":"Other"}]}"""

    @Test fun extractionIsNotASavedRecord() {
        val store = HealthRecordStore.preview()
        val draft = LabReader.decode(JSONObject(source), 4)
        assertTrue(store.latest().isEmpty())
        assertNull(draft.markers.single().low)
        store.add(draft.confirm())
        assertEquals(4, store.reports.value.single().pages)
        assertEquals(LocalDate.of(2020, 6, 6), store.latest().single().second)
        assertTrue(store.reports.value.single().matchesRecordQuery("printed"))
    }

    @Test fun missingDateRequiresConfirmationAndNeverDefaultsToToday() {
        for (date in listOf("", "invalid", LocalDate.now().plusDays(1).toString())) {
            val draft = LabReader.decode(JSONObject(source).put("date", date), 1)
            assertNull(draft.date)
            assertTrue(runCatching { draft.confirm() }.isFailure)
            assertEquals(LocalDate.now(), draft.copy(date = LocalDate.now()).confirm().date)
        }
    }

    @Test fun imagingAndMedicationNeverFeedNumericTrends() {
        for (kind in listOf("IMAGING", "MEDICATION", "OTHER")) {
            val draft = LabReader.decode(JSONObject(source).put("kind", kind), 1)
            assertTrue(draft.markers.isEmpty())
            val report = draft.confirm()
            assertTrue(listOf(report).latestMarkers().isEmpty())
            assertTrue(report.matchesRecordQuery(kind))
        }
    }

    @Test fun rejectUnknownRecordsAndAmbiguousMeasurements() {
        val duplicate = JSONObject(source)
        val markers = duplicate.getJSONArray("markers")
        markers.put(markers.getJSONObject(0))
        assertTrue(runCatching { LabReader.decode(duplicate, 1) }.isFailure)
        assertTrue(runCatching { LabReader.decode(JSONObject(source).put("kind", "UNKNOWN"), 1) }.isFailure)
        assertEquals(RecordKind.LAB, RecordKind.fromStorage(""))
    }
}
