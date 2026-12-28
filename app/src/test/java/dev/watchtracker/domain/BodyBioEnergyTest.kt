package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class BodyBioEnergyTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 10, 8)

    private fun empty() = RawHealthData(zone, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())

    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant()

    private fun sleep(date: LocalDate, hours: Double, wakeHour: Int = 7): SleepSummary {
        val end = at(date, wakeHour)
        val asleep = Duration.ofMinutes((hours * 60).toLong())
        return SleepSummary(
            start = end.minus(asleep),
            end = end,
            inBed = asleep,
            asleep = asleep,
            need = Duration.ofHours(8),
            stageTotals = emptyMap(),
            stages = emptyList(),
            efficiency = 1.0,
            performance = (hours / 8 * 100).toInt().coerceAtMost(100),
        )
    }

    private fun day(date: LocalDate, rhr: Int? = 58, hrv: Double? = 55.0, hours: Double? = 7.5, steps: Long? = 9000, strain: Double? = 10.0, wake: Int = 7) = DayMetrics(
        date = date,
        recovery = null,
        recoveryDetail = null,
        strain = strain,
        zoneMinutes = List(5) { 0.0 },
        sleep = hours?.let { sleep(date, it, wake) },
        restingHr = rhr,
        restingHrEstimated = false,
        hrv = hrv,
        respiratoryRate = null,
        spo2 = null,
        steps = steps,
        activeKcal = null,
        avgHr = null,
        peakHr = null,
        hrSamples = emptyList(),
        workouts = emptyList(),
    )

    private fun month(build: (LocalDate) -> DayMetrics) = (29 downTo 0).map { build(today.minusDays(it.toLong())) }

    @Test
    fun `body summary derives bmi, fat mass and 30 day change`() {
        val raw = empty().copy(
            weightKg = listOf(TimedValue(at(today.minusDays(31), 8), 80.0), TimedValue(at(today, 8), 78.0)),
            bodyFatPct = listOf(TimedValue(at(today, 8), 20.0)),
            heightM = listOf(TimedValue(at(today.minusDays(300), 8), 1.80)),
        )
        val body = Body.summarise(raw)
        assertEquals(-2.0, body.weightKg!!.change!!, 0.001)
        assertEquals(24.07, body.bmi!!, 0.01)
        assertEquals(15.6, body.fatMassKg!!, 0.001)
        assertEquals(62.4, body.leanMassKg!!.latest, 0.001)
        assertEquals(BmiBand.HEALTHY, Body.bmiBand(body.bmi!!))
    }

    @Test
    fun `fit, well-rested habits read younger than poor ones`() {
        val fit = BioAgeModel.estimate(month { day(it, rhr = 50, hrv = 75.0, hours = 8.0, steps = 12000) }, empty(), 30)!!
        val unfit = BioAgeModel.estimate(month { day(it, rhr = 78, hrv = 25.0, hours = 5.5, steps = 3000) }, empty(), 30)!!
        assertTrue("fit ${fit.biological}", fit.biological < 30)
        assertTrue("unfit ${unfit.biological}", unfit.biological > 30)
        assertEquals(Confidence.HIGH, fit.confidence)
        assertTrue(fit.factors.any { it.estimated && it.name == "Cardio fitness" })
    }

    @Test
    fun `measured vo2 max is used and resting hr counted separately`() {
        val raw = empty().copy(vo2max = listOf(TimedValue(at(today, 9), 52.0)))
        val bio = BioAgeModel.estimate(month { day(it) }, raw, 30)!!
        val cardio = bio.factors.first { it.name == "Cardio fitness" }
        assertTrue(!cardio.estimated)
        assertTrue(bio.factors.any { it.name == "Resting heart rate" })
    }

    @Test
    fun `no data gives no biological age`() {
        assertNull(BioAgeModel.estimate(emptyList(), empty(), 30))
    }

    @Test
    fun `energy is high after a long night with good hrv and low after a short one`() {
        val history = month { day(it, rhr = 58, hrv = 55.0, hours = 7.5) }.dropLast(1)
        val good = EnergyModel.forDay(history + day(today, rhr = 54, hrv = 70.0, hours = 8.5), today, zone)!!
        val bad = EnergyModel.forDay(history + day(today, rhr = 66, hrv = 35.0, hours = 4.5), today, zone)!!
        assertTrue("good ${good.score}", good.score >= 75)
        assertTrue("bad ${bad.score}", bad.score <= 45)
        assertEquals(setOf("Sleep", "Consistency", "HRV", "Resting HR", "Yesterday's load"), good.components.map { it.name }.toSet())
    }

    @Test
    fun `energy works without hrv`() {
        val days = month { day(it, hrv = null) }
        val energy = EnergyModel.forDay(days, today, zone)
        assertNotNull(energy)
        assertTrue(energy!!.components.none { it.name == "HRV" })
    }

    @Test fun newestEligibleLabWinsRegardlessOfImportOrder() {
        val older = BioAgeReports.Lab("Glucose", 5.0, "mmol/L", 4.0, 6.0, today.minusMonths(2))
        val latest = older.copy(name = " glucose ", date = today, value = 5.5)
        val labs = listOf(older, latest, older.copy(date = today.plusDays(1)), older.copy(name = "LDL", date = today.minusYears(1)))
        for (order in listOf(labs, labs.reversed())) {
            val report = requireNotNull(BioAgeReports.build(month { day(it) }, empty(), 36, labs = order))
            assertEquals(5.5, report.markers.single { it.group == AgeGroup.BLOOD }.value, 0.001)
        }
    }

    @Test fun coverageUsesCalendarDaysAndCapsMeasureCredit() {
        val labs = listOf("Glucose", "LDL", "HDL", "Triglycerides", "CRP", "Vitamin D", "HbA1c", "Cholesterol")
            .map { BioAgeReports.Lab(it, 1.0, "units", 0.0, 2.0, today) }
        val days = month { day(it) }.takeLast(20)
        val report = requireNotNull(BioAgeReports.build(days + days.last(), empty(), 36, labs = labs))
        assertTrue(report.markers.size > 9)
        assertEquals(listOf(20, 20, 20, 9), report.coverage.map { it.have })
        assertEquals(75, report.confidence)
    }
}
