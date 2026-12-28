package dev.watchtracker.ui.cycle

import dev.watchtracker.data.cycle.CycleLogCodec
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.CycleSetup
import dev.watchtracker.domain.cycle.PeriodSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleSetupChoicesTest {
    private val today = LocalDate.of(2026, 3, 4)

    @Test fun fillsTypicalLengthAcrossMonthsAndAllowsIndividualCorrections() {
        val start = today.minusDays(5)
        val selected = togglePeriodDays(emptySet(), start, 5, today, emptyList())
        assertEquals((1L..5L).map { today.minusDays(it) }.toSet(), selected)
        val corrected = togglePeriodDays(selected, today.minusDays(4), 5, today, emptyList())
        assertEquals(selected - today.minusDays(4), corrected)
        assertEquals(listOf(start to start, today.minusDays(3) to today.minusDays(1)), periodRanges(corrected))
        assertEquals(selected, togglePeriodDays(corrected, today.minusDays(4), 1, today, emptyList()))
    }

    @Test fun doesNotFillFutureDatesOrOverwriteExistingEntries() {
        val existing = listOf(PeriodSpan(today.minusDays(2), today.minusDays(1)))
        assertEquals(setOf(today), togglePeriodDays(emptySet(), today, 6, today, existing))
        assertTrue(togglePeriodDays(emptySet(), today.plusDays(1), 6, today, existing).isEmpty())
        assertTrue(togglePeriodDays(emptySet(), today.minusDays(1), 6, today, existing).isEmpty())
        assertEquals(setOf(today.minusDays(3)), togglePeriodDays(emptySet(), today.minusDays(3), 6, today, existing))
    }

    @Test fun selectedDaysAndCustomizedLengthsSurviveSaveAndReload() {
        val setup = CycleSetup(29, 6, true)
        val start = today.minusDays(8)
        val selected = togglePeriodDays(emptySet(), start, 6, today, emptyList())
        val configured = CycleLogCodec.configure(CycleLog(), setup, selected, today)
        val loaded = CycleLogCodec.decode(CycleLogCodec.encode(configured))
        assertEquals(setup, loaded.setup)
        assertEquals(listOf(PeriodSpan(start, start.plusDays(5))), loaded.periods)
        assertEquals(loaded, CycleLogCodec.configure(loaded, setup, selected, today))
    }

    @Test fun invalidAndVariableDurationsStayUnknownAfterSave() {
        listOf(CycleSetup(null, null), CycleSetup(17, 0), CycleSetup(51, 13)).forEach {
            val log = CycleLogCodec.configure(CycleLog(), it, emptySet(), today)
            assertEquals(CycleSetup(null, null), log.setup)
            assertEquals(log, CycleLogCodec.decode(CycleLogCodec.encode(log)))
        }
    }
}
