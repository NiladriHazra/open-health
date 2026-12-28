package dev.watchtracker.domain

import dev.watchtracker.data.samsung.SamsungCodec
import dev.watchtracker.data.samsung.SamsungHealthSource
import dev.watchtracker.data.samsung.SamsungStatus
import com.samsung.android.sdk.health.data.error.ErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SamsungDirectTest {
    private val today = LocalDate.of(2026, 10, 9)

    private fun day(date: LocalDate, skin: Double? = null) = DayMetrics(
        date = date,
        recovery = null,
        recoveryDetail = null,
        strain = null,
        zoneMinutes = List(5) { 0.0 },
        sleep = null,
        restingHr = null,
        restingHrEstimated = false,
        hrv = null,
        respiratoryRate = null,
        spo2 = null,
        steps = null,
        activeKcal = null,
        avgHr = null,
        peakHr = null,
        hrSamples = emptyList(),
        workouts = emptyList(),
        skinTempDeltaC = skin,
    )

    private fun nights(vararg temps: Double): Map<LocalDate, SamsungDay> =
        temps.withIndex().associate { (i, t) ->
            val date = today.minusDays((temps.size - 1 - i).toLong())
            date to SamsungDay(date, skinTempC = t)
        }

    @Test
    fun `skin temperature becomes a deviation from the median of earlier nights`() {
        val deltas = SamsungMerge.skinTempDeltas(nights(33.0, 33.4, 33.2, 33.9))
        // Baseline for the last night is the median of 33.0, 33.4, 33.2 = 33.2.
        assertEquals(0.7, deltas.getValue(today), 1e-9)
        // Earlier nights lack three nights of history, so they get no deviation.
        assertEquals(setOf(today), deltas.keys)
    }

    @Test
    fun `implausible skin readings are ignored`() {
        val deltas = SamsungMerge.skinTempDeltas(nights(33.0, 0.0, 33.2, 33.4, 33.6))
        // 0.0 is dropped: baseline for the last night is the median of 33.0, 33.2, 33.4.
        assertEquals(0.4, deltas.getValue(today), 1e-9)
    }

    @Test
    fun `health connect skin temperature wins, samsung only fills gaps`() {
        val samsung = SamsungDirectData(nights(33.0, 33.0, 33.0, 33.5, 33.6))
        val days = listOf(day(today.minusDays(1), skin = 0.2), day(today))
        val merged = SamsungMerge.apply(days, samsung)
        assertEquals(0.2, merged[0].skinTempDeltaC!!, 1e-9)
        assertEquals(0.6, merged[1].skinTempDeltaC!!, 1e-9)
    }

    @Test
    fun `samsung scores are attached and out of range values dropped`() {
        val samsung = SamsungDirectData(
            mapOf(
                today to SamsungDay(today, energyScore = 82, sleepScore = 77),
                today.minusDays(1) to SamsungDay(today.minusDays(1), energyScore = 140, sleepScore = -3),
            ),
        )
        val merged = SamsungMerge.apply(listOf(day(today.minusDays(1)), day(today)), samsung)
        assertNull(merged[0].samsungEnergyScore)
        assertNull(merged[0].samsungSleepScore)
        assertEquals(82, merged[1].samsungEnergyScore)
        assertEquals(77, merged[1].samsungSleepScore)
    }

    @Test
    fun `samsung energy replaces the estimate and keeps its breakdown`() {
        val ours = EnergyScore(today, 61, listOf(EnergyComponent("Sleep", 70, 0.4, "7h")))
        val days = listOf(day(today).copy(samsungEnergyScore = 84))
        val energy = SamsungMerge.energy(ours, days, today)!!
        assertEquals(84, energy.score)
        assertEquals(EnergySource.SAMSUNG, energy.source)
        assertEquals(ours.components, energy.components)
    }

    @Test
    fun `without a samsung score the estimate is used as is`() {
        val ours = EnergyScore(today, 61, emptyList())
        assertSame(ours, SamsungMerge.energy(ours, listOf(day(today)), today))
        assertNull(SamsungMerge.energy(null, listOf(day(today)), today))
    }

    @Test
    fun `apply leaves days untouched when there is no samsung data`() {
        val days = listOf(day(today, skin = 0.1))
        assertSame(days, SamsungMerge.apply(days, SamsungDirectData()))
    }

    @Test
    fun `evening readings belong to the next morning`() {
        assertEquals(today, SamsungHealthSource.nightOf(LocalDateTime.of(today.minusDays(1), LocalTime.of(23, 30))))
        assertEquals(today, SamsungHealthSource.nightOf(LocalDateTime.of(today, LocalTime.of(5, 10))))
        assertEquals(today, SamsungHealthSource.nightOf(LocalDateTime.of(today, LocalTime.of(14, 0))))
    }

    @Test
    fun `codec round trips and survives junk`() {
        val data = SamsungDirectData(
            mapOf(
                today to SamsungDay(today, energyScore = 70, sleepScore = 81, skinTempC = 33.25, bedtimeGoal = LocalTime.of(23, 0), wakeGoal = LocalTime.of(7, 0)),
                today.minusDays(1) to SamsungDay(today.minusDays(1), energyScore = 55),
            ),
            syncedAt = Instant.ofEpochMilli(1_791_480_000_000),
        )
        assertEquals(data, SamsungCodec.decode(SamsungCodec.encode(data)))
        val junk = """{"v":1,"days":[{"date":"nope"},{"date":"2026-10-09","energy":60,"bed":"25:99"}]}"""
        val decoded = SamsungCodec.decode(junk)
        assertEquals(1, decoded.days.size)
        assertEquals(60, decoded.days.getValue(today).energyScore)
        assertNull(decoded.days.getValue(today).bedtimeGoal)
    }

    @Test
    fun `latest goals and window filtering`() {
        val data = SamsungDirectData(
            mapOf(
                today.minusDays(5) to SamsungDay(today.minusDays(5), bedtimeGoal = LocalTime.of(22, 30), wakeGoal = LocalTime.of(6, 30)),
                today to SamsungDay(today, bedtimeGoal = LocalTime.of(23, 0), wakeGoal = LocalTime.of(7, 0)),
            ),
        )
        assertEquals(LocalTime.of(23, 0) to LocalTime.of(7, 0), data.latestGoals)
        assertEquals(setOf(today), data.window(today.minusDays(2), today).days.keys)
    }

    @Test
    fun `sdk error codes map to actionable states`() {
        assertEquals(SamsungStatus.NOT_INSTALLED, SamsungStatus.fromErrorCode(ErrorCode.ERR_PLATFORM_NOT_INSTALLED))
        assertEquals(SamsungStatus.UPDATE_REQUIRED, SamsungStatus.fromErrorCode(ErrorCode.ERR_OLD_VERSION_PLATFORM))
        assertEquals(SamsungStatus.NOT_READY, SamsungStatus.fromErrorCode(ErrorCode.ERR_PLATFORM_NOT_INITIALIZED))
        assertEquals(SamsungStatus.DEVELOPER_MODE_OFF, SamsungStatus.fromErrorCode(ErrorCode.ERR_INVALID_PLATFORM_SIGNATURE))
        assertEquals(SamsungStatus.DEVELOPER_MODE_OFF, SamsungStatus.fromErrorCode(ErrorCode.ERR_ACCESS_CONTROL))
        assertEquals(SamsungStatus.NO_PERMISSION, SamsungStatus.fromErrorCode(ErrorCode.ERR_NO_USER_PERMISSION))
        assertEquals(SamsungStatus.UNAVAILABLE, SamsungStatus.fromErrorCode(ErrorCode.ERR_CONNECTION_TIMEOUT))
        assertEquals(SamsungStatus.UNAVAILABLE, SamsungStatus.fromErrorCode(null))
    }
}
