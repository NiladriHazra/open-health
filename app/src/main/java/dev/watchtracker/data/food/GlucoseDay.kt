package dev.watchtracker.data.food

import dev.watchtracker.domain.TimedValue
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** A local calendar day, including 23- and 25-hour days. Times stay in absolute order. */
internal class GlucoseDay(
    val date: LocalDate,
    zone: ZoneId,
    all: List<TimedValue>,
    foods: List<FoodEntry>,
    allowed: Boolean,
) {
    companion object {
        private fun valid(reading: TimedValue) = reading.value.isFinite() && reading.value >= 0.0

        // Setup describes the whole import window, independently of the selected meal date.
        fun latestReading(all: List<TimedValue>, allowed: Boolean): TimedValue? =
            if (allowed) all.asSequence().filter(::valid).maxByOrNull { it.time } else null
    }

    private val start = date.atStartOfDay(zone).toInstant()
    private val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    private val span = Duration.between(start, end).toMillis().coerceAtLeast(1L)
    private fun contains(time: Instant) = time >= start && time < end

    val gridPositions = listOf(0L, 6L, 12L, 18L, 24L).map { hour ->
        position(date.atStartOfDay().plusHours(hour).atZone(zone).toInstant())
    }

    val readings = if (!allowed) emptyList() else all.asSequence()
        .filter { contains(it.time) && valid(it) }
        .distinct().sortedBy { it.time }.toList()

    data class Marker(val meal: Meal, val time: Instant, val foods: List<String>)

    // One photo can produce multiple items with the same log time. Draw one marker for the meal.
    val markers = if (!allowed) emptyList() else foods.filter { contains(it.time) }
        .groupBy { it.meal to it.time }
        .map { (slot, items) -> Marker(slot.first, slot.second, items.map { it.name }) }
        .sortedBy { it.time }

    fun position(time: Instant): Float =
        (Duration.between(start, time).toMillis().toDouble() / span).toFloat().coerceIn(0f, 1f)

    fun nearest(position: Float): TimedValue? =
        readings.minByOrNull { abs(this.position(it.time) - position) }
}
