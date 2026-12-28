package dev.watchtracker.domain

import dev.watchtracker.domain.watch.BedtimeGuide
import dev.watchtracker.domain.watch.NocturnalDip
import dev.watchtracker.domain.watch.WatchParity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class PersonaliseWatchTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 10, 8)

    @Test
    fun `sex-aware max heart rate`() {
        assertEquals(MaxHrEstimate(180, "Gulati"), Personalise.maxHr(Sex.FEMALE, 30))
        assertEquals(MaxHrEstimate(187, "Tanaka"), Personalise.maxHr(Sex.MALE, 30))
        val settings = UserSettings(age = 25, maxHrOverride = 195)
        assertEquals(195, Personalise.maxHr(UserProfile(sex = Sex.FEMALE), settings, today))
    }

    @Test
    fun `settings take age from the birth date`() {
        val p = UserProfile(birthDate = LocalDate.of(1980, 1, 1))
        assertEquals(46, Personalise.userSettings(p, UserSettings(age = 25), today).age)
        assertEquals(25, Personalise.userSettings(UserProfile(), UserSettings(age = 25), today).age)
    }

    @Test
    fun `sleep need by age`() {
        assertEquals(8.0, Personalise.sleepNeed(16).minHours, 0.0)
        assertEquals(9.0, Personalise.sleepNeed(30).maxHours, 0.0)
        assertEquals(8.0, Personalise.sleepNeed(70).maxHours, 0.0)
        assertTrue(Personalise.sleepNeed(30, Sex.FEMALE, trackCycle = true).hint.contains("period"))
    }

    @Test
    fun `body fat bands differ by sex`() {
        assertEquals("Fit", Personalise.bodyFatBand(Sex.FEMALE, 22.0))
        assertEquals("High", Personalise.bodyFatBand(Sex.MALE, 26.0))
        assertEquals("Average", Personalise.bodyFatBand(Sex.UNSPECIFIED, 22.0))
        assertEquals("Below essential", Personalise.bodyFatBand(Sex.FEMALE, 8.0))
    }

    @Test
    fun `bmi notes call out muscle`() {
        val notes = Personalise.bmiNotes(UserProfile(sex = Sex.MALE), 27.0, bodyFatPct = 12.0, today = today)
        assertTrue(notes.first().contains("muscle"))
        assertTrue(notes.none { it.contains("—") })
    }

    @Test
    fun `bedtime works back from the usual wake time`() {
        val sleeps = (1..7).map { i ->
            val wake = today.minusDays(i - 1L).atTime(7, 0).atZone(zone).toInstant()
            SleepSession(wake.minus(Duration.ofHours(7)), wake, emptyList())
        }
        val s = BedtimeGuide.suggest(sleeps, Duration.ofHours(8), zone, today)!!
        assertEquals(LocalTime.of(7, 0), s.wake)
        assertEquals(Duration.ofHours(7), s.debt)
        // Debt of 7 h pays back 45 min at most: 07:00 - 8 h - 15 min - 45 min.
        assertEquals(LocalTime.of(22, 0), s.bedtime)
        assertEquals(LocalTime.of(21, 45), s.windowStart)
        assertNull(BedtimeGuide.suggest(sleeps.take(2), Duration.ofHours(8), zone, today))
    }

    @Test
    fun `circular mean handles midnight`() {
        assertEquals(LocalTime.MIDNIGHT, BedtimeGuide.circularMean(listOf(LocalTime.of(23, 50), LocalTime.of(0, 10))))
    }

    @Test
    fun `nocturnal dip`() {
        val start = today.atTime(23, 0).atZone(zone).toInstant()
        val session = SleepSession(start, start.plus(Duration.ofHours(8)), emptyList())
        val awake = (1..60).map { HrSample(start.minus(Duration.ofMinutes(it * 10L)), 75) }
        val asleep = (1..40).map { HrSample(start.plus(Duration.ofMinutes(it * 10L)), 60) }
        val dip = NocturnalDip.forNight(session, awake + asleep, emptyList(), zone)!!
        assertEquals(20.0, dip.dipPct, 0.01)
        assertFalse(dip.blunted)
        assertNull(NocturnalDip.forNight(session, asleep, emptyList(), zone))
    }

    @Test
    fun `parity catalog never offers regulated features`() {
        val names = WatchParity.features.associateBy { it.name }
        listOf("ECG", "Sleep apnea", "Irregular heart rhythm", "AGEs Index").forEach {
            assertNotNull(it, names[it])
            assertTrue(names.getValue(it).coverage.contains(dev.watchtracker.domain.watch.Coverage.NOT_OFFERED))
        }
        assertTrue(WatchParity.features.none { it.ours.contains("—") })
    }
}
