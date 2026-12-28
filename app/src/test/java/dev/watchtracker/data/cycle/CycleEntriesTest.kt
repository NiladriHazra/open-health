package dev.watchtracker.data.cycle

import dev.watchtracker.domain.cycle.*
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class CycleEntriesTest {
    private val today = LocalDate.of(2026, 11, 8)

    @Test fun latestFlowDoesNotEraseEarlierBleeding() {
        val entries = listOf(CycleEntry(LocalTime.NOON, Flow.HEAVY), CycleEntry(LocalTime.of(16, 20), Flow.NONE),
            CycleEntry(LocalTime.of(14, 45), symptoms = setOf(Symptom.SPOTTING, Symptom.CHILLS)))
        val day = DayLog(today, mood = Mood.CALM).withEntries(entries)
        assertEquals(Flow.NONE, day.flow)
        assertEquals(entries[2].symptoms, day.symptoms)
        val log = CycleLog(days = mapOf(today to day), setup = CycleSetup(null, 6, true),
            methods = listOf(Contraceptive("Patch", today, null)))
        assertEquals(log, CycleLogCodec.decode(CycleLogCodec.encode(log)))
        assertEquals(today, CycleMath.periods(CycleData().with(log), today).single().start)
        val noBleeding = day.withEntries(entries.drop(1))
        assertTrue(CycleMath.periods(CycleData().with(CycleLog(days = mapOf(today to noBleeding))), today).isEmpty())
    }

    @Test fun legacyEntriesDoNotInventTimes() {
        val raw = """{"v":1,"days":[{"date":"$today","flow":"LIGHT","symptoms":["CRAMPS"]}]}"""
        val log = CycleLogCodec.decode(raw).days.getValue(today)
        assertEquals(2, log.timeline().size)
        assertTrue(log.timeline().all { it.time == null })
        assertTrue(log.withEntries(emptyList()).isEmpty)
    }

    @Test fun setupCoalescesPastDatesAndPreservesHistory() {
        val start = today.minusDays(8)
        val setup = CycleSetup(31, 6)
        val selected = setOf(start, start.plusDays(1), today.plusDays(1))
        val log = CycleLogCodec.configure(CycleLog(), setup, selected, today)
        assertEquals(listOf(PeriodSpan(start, start.plusDays(1))), log.periods)
        assertEquals(log, CycleLogCodec.configure(log, setup, selected, today))
        val outlook = CycleMath.outlook(CycleData().with(log), today)
        assertEquals(31, outlook.stats.cycleLength)
        assertEquals(2, outlook.stats.periodLength)
        assertEquals(6, CycleMath.stats(emptyList(), setup).periodLength)
    }

    @Test fun validatesDatesBeforeSavingMethods() {
        assertFalse(Contraceptive("Pill", today, today.minusDays(1)).valid(today))
        assertFalse(Contraceptive("Patch", today.plusDays(1), null).valid(today))
        assertTrue(Contraceptive("Pill", today, null).valid(today))
        assertTrue(Contraceptive("Patch", null, today).valid(today))
    }

    @Test fun endingImportedPeriodCannotExtendEarlierManualPeriod() {
        val closed = PeriodSpan(today.minusDays(30), today.minusDays(26))
        val previous = CycleLog(periods = listOf(closed))
        assertEquals(previous, CycleLogCodec.endPeriod(previous, today))
        val expired = CycleLog(periods = listOf(closed.copy(end = null)))
        assertEquals(expired, CycleLogCodec.endPeriod(expired, today))
        val shortened = CycleLogCodec.endPeriod(previous, today.minusDays(28))
        assertEquals(today.minusDays(28), shortened.periods.single().end)
    }
}
