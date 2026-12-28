package dev.watchtracker.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Day-level guidance derived from scores: how hard to go today and when to sleep tonight. */
data class Coaching(
    val strainTarget: ClosedFloatingPointRange<Double>?,
    val bedtime: Bedtime?,
    /** True when the AI coach chose these from the user's data; false for the built-in estimate. */
    val byAi: Boolean = false,
    val strainWhy: String? = null,
    val sleepWhy: String? = null,
    val strainReasons: List<Pair<String, String>> = emptyList(),
    val sleepReasons: List<Pair<String, String>> = emptyList(),
)

data class Bedtime(
    val bedtime: LocalTime,
    val wakeTime: LocalTime,
    val timeInBed: Duration,
    val sleepDebt: Duration,
    val estimate: SleepEstimate? = null,
)

/** Present only when the built-in model, rather than a schedule or coach plan, set bedtime. */
data class SleepEstimate(val goal: Duration, val catchUp: Duration, val awakeTime: Duration) {
    val sleepNeeded: Duration get() = goal + catchUp
    val total: Duration get() = sleepNeeded + awakeTime
}

enum class TargetState { BUILDING, IN_RANGE, OVER }

object Coach {
    /** Fall-asleep time plus the brief wakes nearly everyone has. */
    private val SLEEP_OVERHEAD: Duration = Duration.ofMinutes(25)

    /** Don't ask for more than this extra to pay back debt in a single night. */
    private val MAX_PAYBACK: Duration = Duration.ofMinutes(90)

    /** The AI's plan when there is one; otherwise the built-in estimate. */
    fun forDay(
        day: DayMetrics,
        history: List<DayMetrics>,
        today: LocalDate,
        zone: ZoneId,
        plan: AiPlan? = null,
        settings: UserSettings? = null,
    ): Coaching {
        // A schedule the user set is the truth; the AI and the estimate only fill in without one.
        val chosen = scheduled(settings, history)
        val estimate = Coaching(
            strainTarget = day.recovery?.let(::strainTarget),
            bedtime = if (day.date == today) chosen ?: bedtime(history, zone) else null,
        )
        if (plan == null) return estimate
        val aiBedtime = if (plan.bedtime != null && plan.wakeTime != null) {
            val inBed = Duration.between(plan.bedtime, plan.wakeTime).let { if (it.isNegative) it.plusDays(1) else it }
            Bedtime(plan.bedtime, plan.wakeTime, inBed, estimate.bedtime?.sleepDebt ?: Duration.ZERO)
        } else {
            null
        }
        return Coaching(
            strainTarget = plan.strainTarget ?: estimate.strainTarget,
            bedtime = if (day.date == today) chosen ?: aiBedtime ?: estimate.bedtime else null,
            byAi = true,
            strainWhy = plan.strainWhy,
            sleepWhy = plan.sleepWhy,
            strainReasons = plan.strainReasons,
            sleepReasons = plan.sleepReasons,
        )
    }

    /** Higher recovery → the body can absorb more load today. */
    fun strainTarget(recovery: Int): ClosedFloatingPointRange<Double> = when (RecoveryZone.of(recovery)) {
        RecoveryZone.GREEN -> 14.0..18.0
        RecoveryZone.YELLOW -> 10.0..14.0
        RecoveryZone.RED -> 4.0..10.0
    }

    fun targetState(strain: Double, target: ClosedFloatingPointRange<Double>): TargetState = when {
        strain < target.start -> TargetState.BUILDING
        strain <= target.endInclusive -> TargetState.IN_RANGE
        else -> TargetState.OVER
    }

    /** The user's own bedtime and wake time, with last night's shortfall noted as debt. */
    private fun scheduled(settings: UserSettings?, history: List<DayMetrics>): Bedtime? {
        val bed = settings?.bedtime ?: return null
        val wake = settings.wakeTime ?: return null
        val inBed = Duration.between(bed, wake).let { if (it.isNegative || it.isZero) it.plusDays(1) else it }
        val last = history.lastOrNull { it.sleep != null }?.sleep
        val debt = last?.let { (it.need - it.asleep).takeIf { d -> !d.isNegative } } ?: Duration.ZERO
        return Bedtime(bed, wake, inBed, debt)
    }

    /**
     * Works back from the user's usual wake time over the last week, adding sleep need plus
     * part of last night's shortfall.
     */
    private fun bedtime(history: List<DayMetrics>, zone: ZoneId): Bedtime? {
        val recent = history.takeLast(7).mapNotNull { it.sleep }
        if (recent.isEmpty()) return null
        val wakeMinutes = recent.map { it.end.atZone(zone).toLocalTime().toSecondOfDay() / 60 }.sorted()
        val usualWake = LocalTime.ofSecondOfDay(wakeMinutes[wakeMinutes.size / 2] * 60L)

        val last = recent.last()
        val debt = (last.need - last.asleep).takeIf { !it.isNegative } ?: Duration.ZERO
        val estimate = SleepEstimate(last.need, minOf(debt, MAX_PAYBACK), SLEEP_OVERHEAD)
        val inBed = estimate.total
        return Bedtime(
            bedtime = usualWake.minus(inBed),
            wakeTime = usualWake,
            timeInBed = inBed,
            sleepDebt = debt,
            estimate = estimate,
        )
    }
}
