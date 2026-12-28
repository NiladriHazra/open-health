package dev.watchtracker.data

import dev.watchtracker.data.cycle.CycleLogCodec
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.Units
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.Mood
import dev.watchtracker.domain.cycle.PeriodSpan
import dev.watchtracker.domain.cycle.Symptom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ProfileAndCycleStoreTest {
    private val today = LocalDate.of(2026, 10, 8)

    @Test
    fun `profile round trips`() {
        val p = UserProfile(
            name = "Ria",
            sex = Sex.FEMALE,
            birthDate = LocalDate.of(1994, 3, 12),
            heightCm = 165.5,
            weightKg = 61.2,
            goals = setOf(FocusArea.SLEEP, FocusArea.CYCLE),
            trackCycle = true,
            units = Units.IMPERIAL,
        )
        assertEquals(p, ProfileCodec.decode(ProfileCodec.encode(p)))
    }

    @Test
    fun `empty profile round trips with nulls`() {
        val p = UserProfile()
        assertEquals(p, ProfileCodec.decode(ProfileCodec.encode(p)))
    }

    @Test
    fun `broken profile values fall back to defaults`() {
        val p = ProfileCodec.decode("""{"name":"Sam","sex":"ROBOT","birthDate":"not a date","goals":["SLEEP","FLYING"],"units":"?"}""")!!
        assertEquals("Sam", p.name)
        assertEquals(Sex.UNSPECIFIED, p.sex)
        assertNull(p.birthDate)
        assertEquals(setOf(FocusArea.SLEEP), p.goals)
        assertEquals(Units.METRIC, p.units)
        assertNull(ProfileCodec.decode("not json"))
    }

    @Test
    fun `profile derived values`() {
        val p = UserProfile(sex = Sex.MALE, birthDate = LocalDate.of(1990, 10, 9), heightCm = 180.0, weightKg = 81.0, trackCycle = true)
        assertEquals(35, p.age(today))
        assertEquals(25.0, p.bmi!!, 0.01)
        assertEquals(false, p.cycleEnabled)
    }

    @Test
    fun `cycle log round trips`() {
        val log = CycleLog(
            periods = listOf(PeriodSpan(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 5)), PeriodSpan(LocalDate.of(2026, 10, 1), null)),
            days = mapOf(
                LocalDate.of(2026, 9, 2) to DayLog(LocalDate.of(2026, 9, 2), Flow.HEAVY, setOf(Symptom.CRAMPS, Symptom.FATIGUE), Mood.LOW, "rough"),
                LocalDate.of(2026, 9, 15) to DayLog(LocalDate.of(2026, 9, 15), mood = Mood.ENERGETIC),
            ),
        )
        assertEquals(log, CycleLogCodec.decode(CycleLogCodec.encode(log)))
        assertEquals(CycleLog(), CycleLogCodec.decode("{oops"))
    }

    @Test
    fun `starting a period closes the open one and ignores duplicates`() {
        var log = CycleLog(periods = listOf(PeriodSpan(LocalDate.of(2026, 9, 10), null)))
        log = CycleLogCodec.startPeriod(log, LocalDate.of(2026, 10, 7), today)
        assertEquals(listOf(PeriodSpan(LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 19)), PeriodSpan(LocalDate.of(2026, 10, 7), null)), log.periods)
        assertEquals(log, CycleLogCodec.startPeriod(log, LocalDate.of(2026, 10, 8), today))
        log = CycleLogCodec.endPeriod(log, LocalDate.of(2026, 10, 11))
        assertEquals(PeriodSpan(LocalDate.of(2026, 10, 7), LocalDate.of(2026, 10, 11)), log.periods.last())
    }

    @Test
    fun `backdated period gets a default length`() {
        val log = CycleLogCodec.startPeriod(CycleLog(), LocalDate.of(2026, 8, 1), today)
        assertEquals(PeriodSpan(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 5)), log.periods.single())
    }
}
