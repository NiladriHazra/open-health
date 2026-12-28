package dev.watchtracker.data.db

import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.domain.SourceCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * Daily totals as Health Connect really hands them over. Its total-calories aggregate fills every
 * day with a resting estimate, even for an app that wrote nothing, so a "total" alone is not data.
 */
class DailyTotalsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val samsung = SourcePolicy.SAMSUNG
    private val phone = "com.android.healthconnect.phone.test"
    private val day = LocalDate.of(2026, 10, 8)
    private val policy = SourcePolicy.detected(mapOf(SourceCategory.ACTIVITY to setOf(samsung, phone)))
    private fun ms(date: LocalDate, hour: Int, minute: Int = 0) = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `an estimated total never presents as measured`() {
        // Same shape as the real cache: Samsung shares steps but no calories, and Health Connect
        // still reports a 1,715 kcal "total" (its default resting estimate plus another app's activity).
        val rows = listOf(
            DailyActivityEntity(day.toEpochDay(), 3994, null, 1715.0, origin = samsung),
            DailyActivityEntity(day.toEpochDay(), 1501, 150.0, 1715.0, origin = phone, distanceM = 946.0),
        )
        val totals = CacheAssembler.dailyTotals(rows, policy).getValue(day)
        assertEquals(3994L, totals.steps)
        assertNull(totals.totalKcal)
    }

    @Test
    fun `an app with only an estimated total can't hide another app's steps`() {
        // A day the watch recorded nothing: Samsung's row is the 1,565 kcal fill-in only.
        val rows = listOf(
            DailyActivityEntity(day.toEpochDay(), null, null, 1565.0, origin = samsung),
            DailyActivityEntity(day.toEpochDay(), 2100, 90.0, 1565.0, origin = phone, distanceM = 1400.0),
        )
        val totals = CacheAssembler.dailyTotals(rows, policy).getValue(day)
        assertEquals(2100L, totals.steps)
        assertEquals(1400.0, totals.distanceM!!, 0.0)
        assertNull(totals.totalKcal)
    }

    @Test
    fun `a day with nothing but estimates has no activity at all`() {
        val rows = listOf(
            DailyActivityEntity(day.toEpochDay(), null, null, 1565.0, origin = samsung),
            DailyActivityEntity(day.toEpochDay(), null, null, 1565.0, origin = phone),
        )
        assertTrue(CacheAssembler.dailyTotals(rows, policy).isEmpty())
    }

    @Test
    fun `a total backed by the app's own all-day records is kept`() {
        val intervals = (0 until 24).map { h ->
            IntervalEntity("t$h", IntervalKind.TOTAL_KCAL, ms(day, h), ms(day, h) + 3_600_000, 95.0, samsung)
        }
        val measured = CacheAssembler.measuredTotalDays(intervals, zone, now = ms(day.plusDays(1), 9))
        val rows = listOf(DailyActivityEntity(day.toEpochDay(), 9000, 400.0, 2280.0, origin = samsung))
        assertEquals(2280.0, CacheAssembler.dailyTotals(rows, policy, measured).getValue(day).totalKcal!!, 0.0)
    }

    @Test
    fun `calories written only for workouts don't make a day total`() {
        // Oct 4 in the real cache: Samsung wrote total calories for its three workouts (64 minutes)
        // and Health Connect turned that into a 1,776 kcal "day total".
        val intervals = listOf(
            IntervalEntity("w1", IntervalKind.TOTAL_KCAL, ms(day, 10, 23), ms(day, 10, 36), 86.0, samsung),
            IntervalEntity("w2", IntervalKind.TOTAL_KCAL, ms(day, 10, 36), ms(day, 11, 16), 150.0, samsung),
            IntervalEntity("w3", IntervalKind.TOTAL_KCAL, ms(day, 21, 47), ms(day, 21, 58), 44.0, samsung),
        )
        assertTrue(CacheAssembler.measuredTotalDays(intervals, zone, now = ms(day.plusDays(1), 9)).isEmpty())
    }

    @Test
    fun `today's total is judged against the hours so far, and a record written twice covers once`() {
        val morning = (0 until 9).flatMap { h ->
            listOf("a", "b").map { copy -> IntervalEntity("$copy$h", IntervalKind.TOTAL_KCAL, ms(day, h), ms(day, h) + 3_600_000, 80.0, samsung) }
        }
        // 9 hours covered by 10:00 counts; the duplicate copies don't push 4 hours over half of 10.
        assertEquals(setOf(day.toEpochDay() to samsung), CacheAssembler.measuredTotalDays(morning, zone, now = ms(day, 10)))
        val four = morning.filter { it.startMs < ms(day, 4) }
        assertTrue(CacheAssembler.measuredTotalDays(four, zone, now = ms(day, 10)).isEmpty())
    }

    @Test
    fun `assembled raw data carries the honest totals`() {
        val raw = CacheAssembler.assemble(
            zone, emptyList(), emptyList(), emptyList(), emptyList(),
            activity = listOf(DailyActivityEntity(day.toEpochDay(), 3994, null, 1715.0, origin = samsung)),
            missingTypes = emptySet(), originsWithData = emptySet(), policy = policy,
            now = ms(day, 22),
        )
        val totals = raw.activity.getValue(day)
        assertEquals(3994L, totals.steps)
        assertNull(totals.totalKcal)
    }
}
