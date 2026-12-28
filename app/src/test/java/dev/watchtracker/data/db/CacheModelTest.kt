package dev.watchtracker.data.db

import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.StageSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class CacheModelTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val t0 = Instant.parse("2026-10-07T17:30:00Z")

    @Test
    fun `stage codec round trips`() {
        val stages = listOf(
            StageSpan(t0, t0.plusSeconds(600), SleepStage.AWAKE),
            StageSpan(t0.plusSeconds(600), t0.plusSeconds(4200), SleepStage.DEEP),
            StageSpan(t0.plusSeconds(4200), t0.plusSeconds(9000), SleepStage.REM),
        )
        val packed = StageCodec.encode(t0, stages)
        assertEquals("0,600,0;600,3600,3;4200,4800,1", packed)
        assertEquals(stages, StageCodec.decode(t0.toEpochMilli(), packed))
        assertEquals(emptyList<StageSpan>(), StageCodec.decode(t0.toEpochMilli(), ""))
    }

    @Test
    fun `last change per record wins`() {
        val acc = ChangeAccumulator()
        val sleep = SleepEntity("s1", 0, 10, "", "pkg")
        acc.upsert(CachedRecord.Sleep(sleep))
        acc.delete("s1")
        acc.delete("w1")
        acc.upsert(CachedRecord.Exercise(WorkoutEntity("w1", 0, 5, "Running", null, "pkg")))
        acc.upsert(CachedRecord.HeartRate("h1", listOf(HrSampleEntity("h1", 1, 60, 0, 2, "pkg"))))
        acc.upsert(CachedRecord.HeartRate("h1", listOf(HrSampleEntity("h1", 1, 61, 0, 2, "pkg"))))
        val batch = acc.build()
        assertEquals(setOf("s1"), batch.deletedIds)
        assertTrue(batch.sleep.isEmpty())
        assertEquals(setOf("w1"), batch.workouts.keys)
        assertEquals(61, batch.heartRate.getValue("h1").single().bpm)
    }

    @Test
    fun `assembler keeps first sample per instant and routes points`() {
        val hr = listOf(
            HrSampleEntity("a", 1_000, 60, 0, 5_000, "pkg"),
            HrSampleEntity("b", 1_000, 99, 0, 5_000, "pkg"),
            HrSampleEntity("a", 2_000, 62, 0, 5_000, "pkg"),
        )
        val points = listOf(
            PointEntity("r", PointKind.RHR, 1_000, 55.0, "pkg"),
            PointEntity("v", PointKind.HRV, 1_000, 70.0, "pkg"),
            PointEntity("o", PointKind.SPO2, 1_000, 97.0, "pkg"),
            PointEntity("p", PointKind.RESP, 1_000, 14.2, "pkg"),
        )
        val day = LocalDate.of(2026, 10, 8)
        val raw = CacheAssembler.assemble(
            zone = zone,
            heartRate = hr,
            sleep = listOf(SleepEntity("s", t0.toEpochMilli(), t0.plusSeconds(600).toEpochMilli(), "0,600,2", "pkg")),
            workouts = listOf(WorkoutEntity("w", 0, 60_000, "Running", "Morning run", "pkg")),
            points = points,
            activity = listOf(DailyActivityEntity(day.toEpochDay(), 8000, 300.0, 2100.0)),
            missingTypes = setOf("HRV"),
            originsWithData = setOf("pkg"),
        )
        assertEquals(listOf(60, 62), raw.heartRate.map { it.bpm })
        assertEquals(55.0, raw.restingHr.single().value, 0.0)
        assertEquals(70.0, raw.hrv.single().value, 0.0)
        assertEquals(97.0, raw.spo2.single().value, 0.0)
        assertEquals(14.2, raw.respiratoryRate.single().value, 0.0)
        assertEquals(SleepStage.LIGHT, raw.sleep.single().stages.single().stage)
        assertEquals("Morning run", raw.workouts.single().title)
        assertEquals(8000L, raw.activity.getValue(day).steps)
        assertEquals(setOf("HRV"), raw.missingTypes)
        assertEquals(zone, raw.zone)
    }

    @Test
    fun `assembling a 30 day window is fast`() {
        // ~1 reading a minute for 30 days, plus nightly sleep with ~40 stages.
        val hr = (0 until 30 * 1440).map { i -> HrSampleEntity("r${i / 60}", i * 60_000L, 60 + i % 40, 0, Long.MAX_VALUE, "pkg") }
        val stages = (0 until 40).joinToString(";") { "${it * 600},600,${it % 4}" }
        val sleep = (0 until 30).map { d -> SleepEntity("s$d", d * 86_400_000L, d * 86_400_000L + 28_800_000L, stages, "pkg") }
        // Warm up the JIT once so the measurement reflects steady state.
        CacheAssembler.assemble(zone, hr, sleep, emptyList(), emptyList(), emptyList(), emptySet(), emptySet())
        val start = System.nanoTime()
        val raw = CacheAssembler.assemble(zone, hr, sleep, emptyList(), emptyList(), emptyList(), emptySet(), emptySet())
        val ms = (System.nanoTime() - start) / 1_000_000
        println("CacheAssembler: ${hr.size} HR rows + ${sleep.size} nights in $ms ms")
        assertEquals(hr.size, raw.heartRate.size)
        assertTrue("took $ms ms", ms < 250)
    }
}
