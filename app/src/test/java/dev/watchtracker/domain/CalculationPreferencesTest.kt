package dev.watchtracker.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CalculationPreferencesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 10, 9)
    private val wake = date.atTime(7, 0).atZone(zone).toInstant()
    private val night = SleepSession(wake.minusSeconds(8 * 3600L), wake, emptyList())
    private val raw = RawHealthData(zone, emptyList(), emptyList(), emptyList(), listOf(night),
        emptyList(), emptyList(), emptyList(), emptyMap())
    private val defaults = CalculationPreferences()

    private fun score(data: RawHealthData, choices: CalculationPreferences = defaults) =
        Scoring.buildDays(data, UserSettings(calculations = choices), date, 1).single()

    @Test fun automaticKeepsBothMarginsAndExplicitWindowsExcludeWakeUp() {
        val data = raw.copy(hrv = listOf(
            TimedValue(night.start.minusSeconds(1800), 20.0), TimedValue(night.start, 40.0),
            TimedValue(wake.minusSeconds(3600), 60.0), TimedValue(wake, 80.0),
            TimedValue(wake.plusSeconds(1800), 100.0), TimedValue(wake.plusSeconds(1801), 120.0),
        ))
        assertEquals(60.0, score(data).hrv!!, .001)
        assertEquals(50.0, score(data, defaults.copy(hrvWindow = NightWindow.SESSION)).hrv!!, .001)
        assertEquals(60.0, score(data, defaults.copy(hrvWindow = NightWindow.LAST_HOUR)).hrv!!, .001)
        val short = data.copy(sleep = listOf(night.copy(start = wake.minusSeconds(1800))))
        assertNull(score(short, defaults.copy(hrvWindow = NightWindow.LAST_HOUR)).hrv)
    }

    @Test fun medianUsesOnlyTheSelectedRmssdSamples() {
        val samples = listOf(20.0, 100.0, 30.0, 40.0).mapIndexed { i, value -> TimedValue(wake.minusSeconds(i + 1L), value) }
        val data = raw.copy(hrv = samples)
        val choices = defaults.copy(hrvAggregation = HrvAggregation.MEDIAN)
        assertEquals(47.5, score(data).hrv!!, .001)
        assertEquals(35.0, score(data, choices).hrv!!, .001)
        assertEquals(30.0, score(data.copy(hrv = samples.take(3)), choices).hrv!!, .001)
        assertNull(score(raw, choices).hrv)
    }

    @Test fun explicitWindowsNeverSubstituteDaytimeReadings() {
        val afternoon = wake.plusSeconds(6 * 3600L)
        val data = raw.copy(hrv = listOf(TimedValue(afternoon, 42.0)), spo2 = listOf(TimedValue(afternoon, 98.0)),
            respiratoryRate = listOf(TimedValue(afternoon, 13.0)))
        assertNull(score(data).hrv)
        assertEquals(42.0, score(data.copy(sleep = emptyList())).hrv!!, .001)
        assertEquals(98.0, score(data).spo2!!, .001)
        assertEquals(13.0, score(data).respiratoryRate!!, .001)
        for (input in listOf(data, data.copy(sleep = emptyList()))) {
            val day = score(input, defaults.copy(hrvWindow = NightWindow.SESSION,
                oxygenWindow = NightWindow.LAST_HOUR, breathingWindow = NightWindow.SESSION))
            assertNull(day.hrv)
            assertNull(day.spo2)
            assertNull(day.respiratoryRate)
        }
    }

    @Test fun oxygenAndBreathingWindowsAreIndependent() {
        val data = raw.copy(spo2 = listOf(TimedValue(night.start, 96.0), TimedValue(wake.minusSeconds(10), 98.0)),
            respiratoryRate = listOf(TimedValue(night.start, 12.0), TimedValue(wake.minusSeconds(10), 16.0)))
        val day = score(data, defaults.copy(oxygenWindow = NightWindow.LAST_HOUR, breathingWindow = NightWindow.SESSION))
        assertEquals(98.0, day.spo2!!, .001)
        assertEquals(14.0, day.respiratoryRate!!, .001)
    }

    @Test fun temperatureUsesOneSensorWithoutHidingSamsungScores() {
        val sleeps = (0L..3L).map { offset ->
            night.copy(start = night.start.minusSeconds(offset * 86400), end = wake.minusSeconds(offset * 86400))
        }
        val samsung = SamsungDirectData((0L..3L).associate { offset ->
            val day = date.minusDays(offset)
            day to SamsungDay(day, energyScore = 72, sleepScore = 81, skinTempC = if (offset == 0L) 34.5 else 34.0)
        })
        val data = raw.copy(sleep = sleeps, samsung = samsung,
            skinTempDeltaC = listOf(TimedValue(wake.minusSeconds(60), .2)),
            watchSkinC = sleeps.map { TimedValue(it.end.minusSeconds(60), if (it.end == wake) 33.0 else 34.0) })
        fun result(source: TemperatureSource, input: RawHealthData = data): DayMetrics =
            Scoring.buildDays(input, UserSettings(calculations = defaults.copy(temperatureSource = source)), date, 4).last()
        val noConnect = data.copy(skinTempDeltaC = emptyList())
        val watchOnly = noConnect.copy(samsung = SamsungDirectData())
        assertEquals(.2, result(TemperatureSource.AUTOMATIC).skinTempDeltaC!!, .001)
        assertEquals(.5, result(TemperatureSource.AUTOMATIC, noConnect).skinTempDeltaC!!, .001)
        assertEquals(-1.0, result(TemperatureSource.AUTOMATIC, watchOnly).skinTempDeltaC!!, .001)
        assertEquals(.2, result(TemperatureSource.HEALTH_CONNECT).skinTempDeltaC!!, .001)
        assertEquals(.5, result(TemperatureSource.SAMSUNG_HEALTH).skinTempDeltaC!!, .001)
        val watch = result(TemperatureSource.OPENWATCH)
        assertEquals(-1.0, watch.skinTempDeltaC!!, .001)
        assertEquals(72, watch.samsungEnergyScore)
        assertEquals(81, watch.samsungSleepScore)
        assertNull(result(TemperatureSource.HEALTH_CONNECT, noConnect).skinTempDeltaC)
        assertNull(result(TemperatureSource.SAMSUNG_HEALTH, watchOnly).skinTempDeltaC)
        assertNull(result(TemperatureSource.OPENWATCH, data.copy(sleep = listOf(night))).skinTempDeltaC)
    }

    @Test fun dailyCaloriesStaySeparateFromActivityAndScores() {
        val data = raw.copy(activity = mapOf(date to DailyActivity(null, 310.0, 1850.0)))
        val normal = score(data)
        assertEquals(310.0, normal.activeKcal!!, .001)
        assertEquals(1850.0, normal.totalKcal!!, .001)
        assertEquals(normal, score(data, defaults.copy(caloriesDisplay = CaloriesDisplay.TOTAL)))
        assertNull(score(data.copy(activity = mapOf(date to DailyActivity(null, 310.0, null)))).totalKcal)
    }

    @Test fun recordedAndEstimatedRestingRatesKeepTheirProvenance() {
        val pulses = (0..4).map { HrSample(night.start.plusSeconds(it * 60L), 50 + it) } +
            listOf(HrSample(wake.minusSeconds(60), 61), HrSample(wake.minusSeconds(120), 64))
        val data = raw.copy(heartRate = pulses, restingHr = listOf(TimedValue(wake, 65.0)))
        val measured = score(data)
        assertEquals(65, measured.restingHr)
        assertFalse(measured.restingHrEstimated)
        val estimate = defaults.copy(restingMethod = RestingHrMethod.ESTIMATED)
        assertEquals(52, score(data, estimate).restingHr)
        assertTrue(score(data, estimate).restingHrEstimated)
        assertEquals(61, score(data, estimate.copy(restingWindow = NightWindow.LAST_HOUR)).restingHr)
        val noRecord = data.copy(restingHr = emptyList())
        assertEquals(52, score(noRecord).restingHr)
        assertNull(score(noRecord, defaults.copy(restingMethod = RestingHrMethod.RECORDED)).restingHr)
        assertNull(score(data.copy(sleep = emptyList()), estimate).restingHr)
    }

    @Test fun disablingLoggedNightsKeepsEntriesAndDoesNotAffectMeasuredSleep() {
        val logged = raw.copy(sleep = listOf(night.copy(manual = ManualSleepKind.PRIMARY)))
        val watchOnly = defaults.copy(includeManualNights = false)
        assertNull(score(logged, watchOnly).sleep)
        assertEquals(night.start, score(logged).sleep?.start)
        assertEquals(score(raw).sleep, score(raw, watchOnly).sleep)
    }

    @Test fun changingTheWindowRecomputesPriorNightsInTheSameRecoveryBaseline() {
        val nights = (0L..4L).map { offset ->
            night.copy(start = night.start.minusSeconds(offset * 86400), end = night.end.minusSeconds(offset * 86400))
        }
        val data = raw.copy(sleep = nights, hrv = nights.flatMap {
            listOf(TimedValue(it.start, 40.0), TimedValue(it.end.minusSeconds(60), 80.0))
        })
        fun result(choices: CalculationPreferences) =
            Scoring.buildDays(data, UserSettings(calculations = choices), date, 5).last()
        val before = result(defaults)
        val after = result(defaults.copy(hrvWindow = NightWindow.LAST_HOUR))
        assertEquals(60.0, before.recoveryDetail!!.baselineHrv!!, .001)
        assertEquals(80.0, after.recoveryDetail!!.baselineHrv!!, .001)
        assertEquals(80.0, after.hrv!!, .001)
    }
}
