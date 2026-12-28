package dev.watchtracker.ui.cycle

import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.CycleEntry
import java.time.LocalTime
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.Mood
import dev.watchtracker.domain.cycle.Symptom
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CycleHistoryTest {
    private val date = LocalDate.of(2026, 4, 5)
    private val first = DayLog(date, Flow.LIGHT, setOf(Symptom.CRAVINGS), Mood.CALM)
    private val second = DayLog(date.plusDays(1), symptoms = setOf(Symptom.HEADACHE), note = "After lunch")
    private val days = listOf(first, DayLog(date.minusDays(1)), second)

    @Test fun newestFirstIgnoringBlankEntries() {
        assertEquals(listOf(second, first), cycleHistory(days, " ", null))
    }

    @Test fun searchMatchesLabelsAndNotesAndRespectsSelectedSymptom() {
        listOf("light", "cALm", "craving").forEach { assertEquals(listOf(first), cycleHistory(days, it, null)) }
        assertEquals(listOf(second), cycleHistory(days, " LUNCH ", Symptom.HEADACHE))
        assertEquals(emptyList<DayLog>(), cycleHistory(days, "lunch", Symptom.CRAVINGS))
    }

    @Test fun filtersIncludeEarlierSymptomsAndCountEachDayOnce() {
        val log = DayLog(date).withEntries(listOf(
            CycleEntry(LocalTime.NOON, symptoms = setOf(Symptom.SPOTTING)),
            CycleEntry(LocalTime.of(13, 0), symptoms = setOf(Symptom.SPOTTING)),
            CycleEntry(LocalTime.of(16, 0), symptoms = setOf(Symptom.HEADACHE)),
        ))
        val history = listOf(log, second)
        assertEquals(mapOf(Symptom.HEADACHE to 2, Symptom.SPOTTING to 1), symptomDays(history))
        assertEquals(listOf(log), cycleHistory(history, "", Symptom.SPOTTING))
    }

    @Test fun groupsCoverEverySymptomAndSupportLabelsAndSections() {
        val all = symptomGroups("").values.flatten()
        assertEquals(Symptom.entries.size, all.size)
        assertEquals(Symptom.entries.toSet(), all.toSet())
        assertEquals(listOf(Symptom.SPOTTING), symptomGroups(" bleeding ").values.flatten())
        assertEquals(listOf(Symptom.CRAVINGS), symptomGroups("CRAV").values.flatten())
        assertEquals(true, symptomGroups("missing").isEmpty())
    }

    @Test fun categoryAndTextFilterComposeAndClearingRestoresAllChoices() {
        assertEquals(listOf(Symptom.BLOATING), symptomGroups(" bloat ", "Digestion").values.flatten())
        assertEquals(emptyList<Symptom>(), symptomGroups("bloat", "Sleep and energy").values.flatten())
        assertEquals(setOf("Digestion"), symptomGroups("", "Digestion").keys)
        assertEquals(Symptom.entries.toSet(), symptomGroups("", null).values.flatten().toSet())
    }
}
