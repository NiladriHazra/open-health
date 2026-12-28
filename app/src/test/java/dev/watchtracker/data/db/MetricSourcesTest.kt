package dev.watchtracker.data.db

import dev.watchtracker.data.SourceMetric
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.data.sourceDatesOf
import dev.watchtracker.domain.SourceCategory
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class MetricSourcesTest {
    private val watch = SourcePolicy.SAMSUNG
    private val fit = SourcePolicy.FITBIT
    private val apps = setOf(watch, fit)
    private val base = SourcePolicy.detected(SourceCategory.entries.associateWith { apps })
    private val day = LocalDate.of(2026, 12, 15)
    private val epoch = day.toEpochDay()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val instant = day.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test fun hidingActiveEnergyKeepsStepsAndWater() {
        val policy = base.showing(SourceMetric.ACTIVE, apps, setOf(fit))
        val rows = listOf(
            DailyActivityEntity(epoch, 9300, 200.0, null, watch, hydrationL = 1.4),
            DailyActivityEntity(epoch, 9150, 170.0, null, fit, nutritionKcal = 1500.0, proteinG = 80.0),
        )
        val dayTotals = CacheAssembler.dailyTotals(rows, policy).getValue(day)
        assertEquals(9300L, dayTotals.steps)
        assertEquals(170.0, dayTotals.activeKcal)
        assertEquals(1.4, dayTotals.hydrationL)
        assertEquals(1500.0, dayTotals.nutritionKcal)
        assertEquals(80.0, dayTotals.proteinG)
        assertEquals(200.0, CacheAssembler.dailyTotals(rows, base).getValue(day).activeKcal)
    }

    @Test fun reorderedSleepPreservesOtherOriginsAndSeparateSessions() {
        val ranked = base.reorder(SourceMetric.SLEEP, listOf(fit, watch))
        val sessions = listOf(SleepEntity("a", 1, 100, "", watch), SleepEntity("b", 5, 104, "", fit),
            SleepEntity("nap", 200, 260, "", watch))
        val raw = CacheAssembler.assemble(zone, emptyList(), sessions, emptyList(), emptyList(), emptyList(),
            emptySet(), apps, policy = ranked)
        assertEquals(listOf(5L, 200L), raw.sleep.map { it.start.toEpochMilli() })
        assertEquals(apps, raw.originsWithData)
        assertEquals(watch, ranked.ordered(SourceMetric.HEART, apps).first())
    }

    @Test fun onePointMetricCanBeHiddenWithoutSuppressingOthers() {
        val policy = base.showing(SourceMetric.HRV, apps, emptySet())
        val readings = listOf(PointEntity("a", PointKind.HRV, instant, 64.0, watch),
            PointEntity("b", PointKind.RHR, instant, 58.0, watch))
        val raw = CacheAssembler.assemble(zone, emptyList(), emptyList(), emptyList(), readings,
            emptyList(), emptySet(), apps, policy = policy)
        assertTrue(raw.hrv.isEmpty())
        assertEquals(58.0, raw.restingHr.single().value, 0.0)
        PointKind.entries.forEach { assertEquals(CacheAssembler.categoryOf(it), SourceMetric.valueOf(it.name).category) }
    }

    @Test fun absentAndGloballyBlockedWritersRemainBlockedAfterEditingOthers() {
        val hidden = base.copy(disabled = setOf(watch)).showing(SourceMetric.SLEEP, apps, emptySet())
        val updated = hidden.showing(SourceMetric.SLEEP, setOf(watch), setOf(watch))
        assertFalse(updated.forMetric(SourceMetric.SLEEP).allows(watch))
        assertFalse(updated.forMetric(SourceMetric.SLEEP).allows(fit))
        assertTrue(updated.forMetric(SourceMetric.HRV).allows(fit))
    }

    @Test fun sourceListOnlyShowsMeasuredAuthorizedStreamsAndLatestLocalDate() {
        val rows = listOf(SourceStamp("HEART", fit, instant), SourceStamp("RHR", watch, instant))
        val totals = listOf(DailyActivityEntity(epoch, 0, null, 1550.0, fit),
            DailyActivityEntity(epoch - 1, 500L, null, null, fit))
        val result = sourceDatesOf(rows, totals, emptySet(), setOf("Heart rate", "Steps", "Total calories"), zone)
        assertEquals(setOf(SourceMetric.HEART, SourceMetric.STEPS), result.keys)
        assertEquals(day, result.getValue(SourceMetric.STEPS)[fit])
        assertEquals(day, result.getValue(SourceMetric.HEART)[fit])
    }
}
