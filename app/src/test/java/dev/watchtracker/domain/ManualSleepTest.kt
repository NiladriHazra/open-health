package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ManualSleepTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 12)
    private fun time(hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant()
    private val now = time(23)
    private val primary = SleepSession(time(7).minusSeconds(8 * 3600L), time(7), emptyList(), ManualSleepKind.PRIMARY)
    private val nap = SleepSession(time(12), time(13), emptyList(), ManualSleepKind.NAP)
    private val raw = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(),
        emptyList(), emptyList(), emptyList(), emptyMap())

    private fun scored(vararg entries: SleepSession) =
        Scoring.buildDays(raw.copy(sleep = entries.toList()), UserSettings(), date, 1).single().sleep

    @Test fun manualNightScoresOnWakeDateWithoutInventingStages() {
        val sleep = scored(primary)!!
        assertEquals(Duration.ofHours(8), sleep.asleep)
        assertEquals(emptyList<StageSpan>(), sleep.stages)
        assertEquals(primary.end, sleep.end)
        assertNull(scored(nap))
        assertEquals(sleep, scored(primary, nap))
        assertEquals(Duration.ofHours(1), scored(primary.copy(start = time(18), end = time(19)))!!.asleep)
    }

    @Test fun laterWatchRecordWinsAndArchivedManualEntryCanBeRestored() {
        val watch = primary.copy(start = time(1), manual = null)
        assertEquals(listOf(watch, nap), ManualSleep.merge(listOf(watch), listOf(primary, nap), zone, now))
        assertEquals(listOf(primary, nap), ManualSleep.merge(emptyList(), listOf(nap, primary), zone, now))
        assertEquals(Duration.ofHours(6), scored(watch, nap)!!.asleep)
    }

    @Test fun rejectsOverlapDuplicatesFutureAndEmptyRanges() {
        fun problem(entry: SleepSession) = ManualSleep.problem(entry, listOf(primary), zone, now)
        assertNotNull(problem(nap.copy(start = time(6))))
        assertNotNull(problem(nap.copy(manual = ManualSleepKind.PRIMARY)))
        assertNotNull(problem(nap.copy(end = now.plusSeconds(60))))
        assertNotNull(problem(nap.copy(end = nap.start)))
        assertNotNull(problem(nap.copy(start = nap.end.minusSeconds(86460))))
        assertNull(problem(nap.copy(start = primary.end)))
        assertNull(problem(nap))
    }

    @Test fun elapsedHoursAccountForClockChanges() {
        val zone = ZoneId.of("America/New_York")
        val wakeDate = LocalDate.of(2026, 3, 8)
        val start = wakeDate.minusDays(1).atTime(23, 0).atZone(zone).toInstant()
        val end = wakeDate.atTime(7, 0).atZone(zone).toInstant()
        val entry = primary.copy(start = start, end = end)
        val merged = ManualSleep.merge(emptyList(), listOf(entry), zone, Instant.parse("2026-03-09T12:00:00Z"))
        val day = Scoring.buildDays(raw.copy(zone = zone, sleep = merged), UserSettings(), wakeDate, 1).single()
        assertEquals(Duration.ofHours(7), day.sleep!!.asleep)
    }
}
