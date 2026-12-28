package dev.watchtracker.ui.screens

import dev.watchtracker.UiState
import dev.watchtracker.data.records.RecordDraft
import dev.watchtracker.data.records.RecordKind
import dev.watchtracker.domain.BioAgeReport
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.TimedValue
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BioRecordsTest {
    private val day = LocalDate.of(2026, 4, 2)
    private val today = BioAgeReport(35, 35.1, emptyList(), null, 30, day)
    private val at = day.atStartOfDay(ZoneOffset.UTC).toInstant()
    private val raw = RawHealthData(ZoneOffset.UTC, emptyList(), emptyList(), emptyList(), emptyList(),
        emptyList(), emptyList(), emptyList(), emptyMap())

    @Test fun importMatchesEachFileByIdEvenAfterFailureAndReordering() {
        val result = RecordDraft("file3", "Result", day, RecordKind.OTHER, "Summary", emptyList(), 1)
        val rows = recordImportRows(5, 4, mapOf(1 to "file1", 3 to result.id), listOf(
            result.copy(id = "olderBatch"), result, result.copy(id = "file1")))
        assertEquals(listOf(ImportStatus.READY, ImportStatus.FAILED, ImportStatus.READY, ImportStatus.READING,
            ImportStatus.WAITING), rows.map { it.status })
        assertEquals(listOf("file1", null, "file3", null, null), rows.map { it.draft?.id })
        assertEquals(3, rows[2].number)
    }

    @Test fun alreadyReviewedDraftCannotBeConfusedWithFailure() {
        val rows = recordImportRows(2, 2, mapOf(1 to "removed"), emptyList())
        assertEquals(ImportStatus.REVIEWED, rows.first().status)
        assertNull(rows.first().draft)
    }

    @Test fun comparisonUsesOnlyTheTwoSelectedWeeklyReports() {
        val start = day.minusWeeks(4)
        val history = listOf(start to today.copy(biological = 35.7, asOf = start),
            day.minusWeeks(1) to null, day to today)
        assertEquals(-0.6, requireNotNull(ageComparison(history, day, 4)), .00001)
        assertNull(ageComparison(history, day, 1))
        assertNull(ageComparison(history, day.plusWeeks(1), 1))
        assertNull(ageComparison(history, day, 0))
    }

    @Test fun staleOrNonfiniteReportIsNeverSubstitutedForAMissingWeek() {
        val earlier = day.minusWeeks(1)
        val stale = listOf(earlier to today, day to today)
        assertNull(ageComparison(stale, day, 1))
        val invalid = listOf(earlier to today.copy(asOf = earlier, biological = Double.NaN), day to today)
        assertNull(ageComparison(invalid, day, 1))
    }

    @Test fun leanMassRequiresItsOwnReading() {
        val composition = raw.copy(weightKg = listOf(TimedValue(at, 72.0)), bodyFatPct = listOf(TimedValue(at, 18.0)))
        assertEquals(listOf("Weight", "Body fat"), measuredBiomarkers(UiState(raw = composition)).map { it.label })
        val direct = composition.copy(leanMassKg = listOf(TimedValue(at, 59.3)))
        assertEquals(59.3, measuredBiomarkers(UiState(raw = direct)).single { it.label == "Lean mass" }.value, .00001)
    }

    @Test fun oxygenSeriesUsesLatestValidObservationOnEachLocalDate() {
        val source = raw.copy(zone = ZoneOffset.ofHours(-1), vo2max = listOf(
            TimedValue(at.plusSeconds(7300), 34.4), TimedValue(at.plusSeconds(3700), 34.3),
            TimedValue(at, 34.2), TimedValue(at.plusSeconds(7350), Double.NaN),
            TimedValue(at.plusSeconds(7400), -3.0)))
        val line = measuredBiomarkers(UiState(raw = source)).single()
        assertEquals("VO₂ max", line.label)
        assertEquals(listOf(day.minusDays(1) to 34.2, day to 34.4), line.history)
    }
}
