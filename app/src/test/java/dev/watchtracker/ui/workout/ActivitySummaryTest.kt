package dev.watchtracker.ui.workout

import dev.watchtracker.data.workout.ManualActivity
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.ui.components.HistoryPeriod
import dev.watchtracker.ui.components.HistorySpan
import dev.watchtracker.ui.screens.normalizedActivityTitle
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ActivitySummaryTest {
    private val date = LocalDate.of(2024, 2, 29)
    private val row = SummaryRow(SummarySource.CARDIO,"id","Walk","Walk",date.atStartOfDay(),2700L,4200.0)

    @Test fun totalsIncludeBothBoundariesAndRespectMissingElevation() {
        val rows = listOf(row, row.copy(at = row.at.plusDays(1)), row.copy(at = row.at.plusDays(2)))
        assertEquals(listOf(2700.0, 5400.0), accumulated(rows, SummaryMetric.TIME, date, 2))
        assertEquals(listOf(4200.0, 8400.0), accumulated(rows, SummaryMetric.DISTANCE, date, 2))
        assertTrue(accumulated(rows, SummaryMetric.ELEVATION, date, 2).isEmpty())
        assertEquals(listOf(0.0), accumulated(listOf(row.copy(climb = 0.0)), SummaryMetric.ELEVATION, date, 1))
    }

    @Test fun manualDistanceRespectsSourceUnitAndLocalDate() {
        val log = ManualActivity("walk", "Walk", "Evening", date.atStartOfDay().toInstant(ZoneOffset.UTC),
            20, null, false, 1.0, true, null)
        val rows = summaryRows(emptyList(), emptyList(), listOf(log), ZoneOffset.ofHours(-5))
        assertEquals(1609.344, rows.single().distance!!, .001)
        assertEquals(date.minusDays(1), rows.single().at.toLocalDate())
    }

    @Test fun paginationDoesNotOverlapOrExceedLatest() {
        val earliest = date.minusYears(2)
        val window = HistoryPeriod(date, HistorySpan.M1)
        val older = window.step(true, earliest, date)
        assertEquals(window.start.minusDays(1), older.end)
        assertEquals(window, older.step(false, earliest, date))
        assertEquals(window, window.copy(end = date.minusDays(3)).step(false, earliest, date))
    }

    @Test fun synchronizedActivityWinsAgainstDuplicateCachedSession() {
        val at = date.atStartOfDay().toInstant(ZoneOffset.UTC)
        val live = CardioSession("live", CardioSource.STRAVA, CardioType.RUN, "Run", at, at.plusSeconds(600),
            2200.0, null, emptyList(), emptyList())
        val same = live.copy(id = "hc-copy", start = at.plusSeconds(60))
        val older = live.copy(id = "older", start = at.minusSeconds(90000))
        assertEquals(listOf(live, older), withCachedActivities(listOf(live), listOf(same, older, older)))
    }

    @Test fun localActivityTitlesAreBoundedAndSingleLine() {
        assertEquals("Treadmill", normalizedActivityTitle("  Treadmill  "))
        assertNull(normalizedActivityTitle("     "))
        assertNull(normalizedActivityTitle("Walk\nAM"))
        assertNull(normalizedActivityTitle("x".repeat(73)))
    }
}
