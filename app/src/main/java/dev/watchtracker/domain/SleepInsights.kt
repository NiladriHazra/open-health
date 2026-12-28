package dev.watchtracker.domain

import java.time.Duration
import java.time.LocalDate
import kotlin.math.roundToLong

/** Count only sleeping intervals inside the nap, merging overlapping device stages. */
internal fun SleepSession.napAsleep(): Duration {
    if (stages.isEmpty()) return duration
    var cursor = start
    var total = Duration.ZERO
    for (stage in stages.sortedBy { it.start }) {
        if (stage.stage == SleepStage.AWAKE) continue
        val from = maxOf(stage.start, cursor)
        val until = minOf(stage.end, end)
        if (until > from) {
            total += Duration.between(from, until)
            cursor = until
        }
    }
    return total
}

internal data class SleepChange(val days: Int, val delta: Long?)

/** Compare trailing seven-night means at calendar offsets. Missing days never count as zero. */
internal fun sleepChanges(observations: Map<LocalDate, Long>, date: LocalDate): List<SleepChange> {
    fun average(end: LocalDate): Double? = (0L..6L).mapNotNull { observations[end.minusDays(it)] }
        .takeIf { it.size >= 4 }?.average()
    val recent = average(date)
    return listOf(3, 7, 14, 30, 90).map { offset ->
        val previous = average(date.minusDays(offset.toLong()))
        SleepChange(offset, if (recent != null && previous != null) (recent - previous).roundToLong() else null)
    }
}

/** Keep the visible boundary values in the middle band. Missing nights are never passed as zero. */
internal fun sleepScoreBands(scores: Collection<Long>): List<Int> =
    listOf(scores.count { it < 70 }, scores.count { it in 70L..85L }, scores.count { it > 85 })
