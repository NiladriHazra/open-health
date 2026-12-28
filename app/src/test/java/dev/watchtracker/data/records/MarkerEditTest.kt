package dev.watchtracker.data.records

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MarkerEditTest {
    private val marker = LabMarker("Sample", 7.5, "u", 1.0, 10.0, "Other")
    private val date = LocalDate.of(2026, 12, 14)
    private val first = LabReport("a", date, "A", listOf(marker))
    private val second = LabReport("b", date, "B", listOf(marker, marker.copy(name = "Other")))
    private val reports = listOf(first, second)

    @Test fun editsOnlyTheSourceEvenOnIdenticalDatesAndValues() {
        val replacement = marker.copy(value = 0.003, low = null, high = null, unit = "mg")
        val result = MarkerEdit(second, 0).apply(reports, replacement)
        assertEquals(first, result[0])
        assertEquals(second.copy(markers = listOf(replacement, second.markers[1])), result[1])
    }

    @Test fun removingLatestRevealsEarlierValueAndPreservesOtherResults() {
        val result = reports.latestMarkers().first().apply(reports, null)
        assertEquals(listOf(second), result)
        assertEquals(second, result.latestMarkers().first().report)
        assertEquals(listOf(second.markers.last()), MarkerEdit(second, 0).apply(result, null).single().markers)
    }

    @Test fun appendAndUpdateValidateInputAndRejectStaleEdits() {
        val change = MarkerEdit(first, null)
        val appended = change.apply(reports, marker.copy(name = "Extra"))
        assertEquals(2, appended.first().markers.size)
        assertTrue(runCatching { change.apply(reports, marker.copy(name = "SAMPLE")) }.isFailure)
        assertTrue(runCatching { MarkerEdit(first, 0).apply(appended, null) }.isFailure)
        assertTrue(runCatching { MarkerEdit(first, 0).apply(reports, marker.copy(value = Double.NaN)) }.isFailure)
        assertTrue(runCatching { MarkerEdit(first, 0).apply(reports, marker.copy(low = 11.0)) }.isFailure)
    }

    @Test fun batchIsAtomicAndRejectsStaleOrReorderedInputs() {
        val changed = second.markers.map { it.copy(value = 8.25, high = null) }
        val result = reports.updateValues(second, changed)
        assertEquals(listOf(first, second.copy(markers = changed)), result)
        assertTrue(runCatching { result.updateValues(second, changed) }.isFailure)
        assertTrue(runCatching { reports.updateValues(second, changed.reversed()) }.isFailure)
        assertTrue(runCatching { reports.updateValues(second, changed.take(1)) }.isFailure)
        val badLast = changed.last().copy(value = Double.POSITIVE_INFINITY)
        assertTrue(runCatching { reports.updateValues(second, listOf(changed.first(), badLast)) }.isFailure)
        assertEquals(7.5, reports.last().markers.first().value, 0.0)
    }

    @Test fun orderedPinsFollowNewReadingsAndRestorePreviousResultAfterDelete() {
        val store = HealthRecordStore.preview()
        store.add(second)
        store.pin(listOf("Other", "Sample"))
        store.add(first.copy(date = date.plusDays(1), markers = listOf(marker.copy(name = "sample"))))
        assertEquals(listOf("Other", "sample"), store.reports.value.pinnedLabels())
        store.delete(first.id)
        assertEquals(listOf("Other", "Sample"), store.reports.value.pinnedLabels())
        store.pin(emptyList())
        assertTrue(store.reports.value.pinnedLabels().isEmpty())
    }
}
