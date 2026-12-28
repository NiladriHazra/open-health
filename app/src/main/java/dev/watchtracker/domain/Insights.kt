package dev.watchtracker.domain

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// Health Monitor: last night's vitals against the user's own normal range.
// ---------------------------------------------------------------------------------------------

enum class VitalStatus { IN_RANGE, OUT_OF_RANGE, NO_BASELINE, NO_DATA }

data class Vital(
    val name: String,
    val unit: String,
    val value: Double?,
    val range: ClosedFloatingPointRange<Double>?,
    val history: List<Pair<LocalDate, Double?>>,
    val decimals: Int,
) {
    val status: VitalStatus
        get() = when {
            value == null -> VitalStatus.NO_DATA
            range == null -> VitalStatus.NO_BASELINE
            value in range -> VitalStatus.IN_RANGE
            else -> VitalStatus.OUT_OF_RANGE
        }
}

object HealthMonitor {
    private const val MIN_NIGHTS = 5

    fun vitals(days: List<DayMetrics>, date: LocalDate): List<Vital> {
        val upTo = days.filter { it.date <= date }
        fun vital(name: String, unit: String, decimals: Int, minSpread: Double, pick: (DayMetrics) -> Double?): Vital {
            val history = upTo.map { it.date to pick(it) }
            val baseline = history.filter { it.first < date }.mapNotNull { it.second }
            // Personal normal range: mean ± 2 SD, with a floor so tiny variation doesn't flag noise.
            val range = if (baseline.size >= MIN_NIGHTS) {
                val mean = baseline.average()
                val sd = max(baseline.stdDev(), minSpread)
                (mean - 2 * sd)..(mean + 2 * sd)
            } else {
                null
            }
            return Vital(name, unit, history.lastOrNull { it.first == date }?.second, range, history, decimals)
        }
        return listOf(
            vital("Resting heart rate", "bpm", 0, 1.5) { it.restingHr?.toDouble() },
            vital("Heart rate variability", "ms", 0, 3.0) { it.hrv },
            vital("Respiratory rate", "rpm", 1, 0.4) { it.respiratoryRate },
            vital("Blood oxygen", "%", 0, 0.7) { it.spo2 },
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Weekly performance report.
// ---------------------------------------------------------------------------------------------

data class WeekStats(
    val avgRecovery: Double?,
    val avgStrain: Double?,
    val avgSleep: Duration?,
    val avgRhr: Double?,
    val avgHrv: Double?,
    val workouts: Int,
    val workoutTime: Duration,
    val steps: Long,
    val zoneDays: Map<RecoveryZone, Int>,
    /** Standard deviation of wake time in minutes; lower = more consistent. */
    val wakeSpreadMinutes: Double?,
)

data class WeeklyReport(
    val from: LocalDate,
    val to: LocalDate,
    val thisWeek: WeekStats,
    val lastWeek: WeekStats?,
    val bestDay: DayMetrics?,
    val toughestDay: DayMetrics?,
    val days: List<DayMetrics>,
)

object Reports {
    fun week(days: List<DayMetrics>, endDate: LocalDate, zone: ZoneId): WeeklyReport {
        val current = days.filter { it.date in endDate.minusDays(6)..endDate }
        val previous = days.filter { it.date in endDate.minusDays(13)..endDate.minusDays(7) }
        return WeeklyReport(
            from = endDate.minusDays(6),
            to = endDate,
            thisWeek = stats(current, zone),
            lastWeek = previous.takeIf { list -> list.count { it.recovery != null } >= 3 }?.let { stats(it, zone) },
            bestDay = current.filter { it.recovery != null }.maxByOrNull { it.recovery!! },
            toughestDay = current.filter { it.strain != null }.maxByOrNull { it.strain!! },
            days = current,
        )
    }

    private fun stats(days: List<DayMetrics>, zone: ZoneId): WeekStats {
        val sleeps = days.mapNotNull { it.sleep }
        val wakes = sleeps.map { it.end.atZone(zone).toLocalTime().toSecondOfDay() / 60.0 }
        return WeekStats(
            avgRecovery = days.mapNotNull { it.recovery?.toDouble() }.averageOrNull(),
            avgStrain = days.mapNotNull { it.strain }.averageOrNull(),
            avgSleep = sleeps.takeIf { it.isNotEmpty() }?.let { list -> Duration.ofMinutes(list.map { it.asleep.toMinutes() }.average().toLong()) },
            avgRhr = days.mapNotNull { it.restingHr?.toDouble() }.averageOrNull(),
            avgHrv = days.mapNotNull { it.hrv }.averageOrNull(),
            workouts = days.sumOf { it.workouts.size },
            workoutTime = days.flatMap { it.workouts }.fold(Duration.ZERO) { acc, w -> acc + w.duration },
            steps = days.sumOf { it.steps ?: 0 },
            zoneDays = days.mapNotNull { it.recovery?.let(RecoveryZone::of) }.groupingBy { it }.eachCount(),
            wakeSpreadMinutes = wakes.takeIf { it.size >= 3 }?.stdDev(),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Journal: daily behaviours and how they relate to next-morning recovery.
// ---------------------------------------------------------------------------------------------

/** Where a habit sits in Customize. */
enum class HabitGroup(val label: String) { HEALTH("Health status"), LIFESTYLE("Lifestyle"), MEDICATION("Medication"), NUTRITION("Nutrition"), RECOVERY("Recovery") }

/**
 * A habit the user can log. [night] ones are about the evening before sleep and show under
 * Nighttime; the rest are daytime. Entries are stored by name, so new ones can be added freely.
 */
enum class Behavior(val question: String, val short: String, val group: HabitGroup = HabitGroup.LIFESTYLE, val night: Boolean = false) {
    CAFFEINE_LATE("Caffeine after 2 PM?", "Late caffeine", HabitGroup.NUTRITION, night = true),
    ALCOHOL("Any alcohol?", "Alcohol", HabitGroup.NUTRITION),
    LATE_MEAL("Ate within 2 hours of bed?", "Late meal", HabitGroup.NUTRITION, night = true),
    SCREEN_IN_BED("Phone or screen in bed?", "Screen in bed", HabitGroup.LIFESTYLE, night = true),
    READ_BEFORE_BED("Read before bed?", "Reading in bed", HabitGroup.LIFESTYLE, night = true),
    STRETCH_MEDITATE("Stretched or meditated?", "Stretch / meditate", HabitGroup.RECOVERY),
    HYDRATED("Drank enough water?", "Hydration", HabitGroup.NUTRITION),
    STRESSFUL_DAY("Felt stressed or anxious?", "Stressful day", HabitGroup.HEALTH),
    SICK("Feeling sick?", "Illness", HabitGroup.HEALTH),
    TRAVEL("Travelled?", "Travel", HabitGroup.LIFESTYLE),
    SUNLIGHT("Morning sunlight?", "Morning sunlight", HabitGroup.LIFESTYLE),
    COLD_SHOWER("Took a cold shower?", "Cold shower", HabitGroup.RECOVERY),
    CREATINE("Took creatine?", "Creatine", HabitGroup.MEDICATION),
    MAGNESIUM("Took magnesium?", "Magnesium", HabitGroup.MEDICATION, night = true),
    NAP("Napped?", "Nap", HabitGroup.LIFESTYLE),
    LATE_WORKOUT("Worked out late in the evening?", "Late workout", HabitGroup.LIFESTYLE, night = true),
    SUGAR("Consumed added sugars?", "Added sugar", HabitGroup.NUTRITION),
    MEDITATION("Meditated?", "Meditation", HabitGroup.RECOVERY),
    SAUNA("Used a sauna?", "Sauna", HabitGroup.RECOVERY),
    DEVICE_IN_BED("Slept with the phone nearby?", "Device in bed", HabitGroup.LIFESTYLE, night = true),
    ACUPUNCTURE("Received acupuncture therapy?", "Acupuncture", HabitGroup.RECOVERY),
    ADHD_MEDICATION("Took ADHD medication?", "ADHD medication", HabitGroup.MEDICATION),
    ANIMAL_IN_BEDROOM("Slept with a pet in the bedroom?", "Animal in bedroom", HabitGroup.LIFESTYLE, night = true),
    ANTI_ANXIETY("Took anti-anxiety medication?", "Anti-anxiety medication", HabitGroup.MEDICATION),
    ASHWAGANDHA("Took ashwagandha?", "Ashwagandha", HabitGroup.MEDICATION),
    BIRTH_CONTROL("Took birth control?", "Birth control", HabitGroup.MEDICATION),
    BLUE_LIGHT_GLASSES("Wore blue light glasses?", "Blue light glasses", HabitGroup.LIFESTYLE, night = true),
    BREATHING("Did breathing exercises?", "Breathing exercises", HabitGroup.RECOVERY),
    CALCIUM("Took calcium?", "Calcium", HabitGroup.MEDICATION),
    CBD("Used CBD in any form?", "CBD", HabitGroup.MEDICATION, night = true),
    CHIROPRACTOR("Saw a chiropractor?", "Chiropractor", HabitGroup.RECOVERY),
    COMPRESSION("Did compression therapy?", "Compression therapy", HabitGroup.RECOVERY),
    COOLING_MATTRESS("Slept on a cooling mattress?", "Cooling mattress", HabitGroup.LIFESTYLE, night = true),
    DAIRY("Consumed dairy?", "Dairy", HabitGroup.NUTRITION),
    EAR_PLUGS("Slept with ear plugs?", "Ear plugs", HabitGroup.LIFESTYLE, night = true),
    FEVER("Have a fever?", "Fever", HabitGroup.HEALTH),
    FISH_OIL("Took fish oil?", "Fish oil", HabitGroup.MEDICATION),
    GLUTEN_FREE("Followed a gluten-free diet?", "Gluten free", HabitGroup.NUTRITION),
    HOT_TUB("Used a hot tub?", "Hot tub", HabitGroup.RECOVERY),
    ICE_BATH("Took an ice bath?", "Ice bath", HabitGroup.RECOVERY),
    INJURY("Have an injury?", "Injury", HabitGroup.HEALTH),
    FASTING("Did intermittent fasting?", "Intermittent fasting", HabitGroup.NUTRITION),
    MELATONIN("Took melatonin?", "Melatonin", HabitGroup.MEDICATION, night = true),
    SLEEP_MASK("Slept with an eye mask?", "Sleep mask", HabitGroup.LIFESTYLE, night = true),
    VITAMIN_D("Took vitamin D?", "Vitamin D", HabitGroup.MEDICATION),
    HEADACHE("Had a headache?", "Headache", HabitGroup.HEALTH),
    CRAMPS("Had abdominal cramps?", "Abdominal cramps", HabitGroup.HEALTH),
    MASSAGE("Had a massage?", "Massage", HabitGroup.RECOVERY),
    WORK_LATE("Worked late on a screen?", "Late work", HabitGroup.LIFESTYLE, night = true),
    SEXUAL_ACTIVITY("Any sexual activity?", "Sexual activity"),
    MASTURBATION("Masturbated?", "Masturbation"),
    TOBACCO("Used tobacco in any form?", "Tobacco"),
    MARIJUANA("Used marijuana?", "Marijuana"),
    KETO_DIET("Followed a keto diet?", "Keto diet", HabitGroup.NUTRITION),
    LOW_CARBS("Had a low-carb day?", "Low carbs", HabitGroup.NUTRITION),
}

/**
 * Answers logged on [date] describe the previous day/evening and are compared with that
 * morning's recovery.
 */
data class JournalEntry(val date: LocalDate, val answers: Map<Behavior, Boolean>, val note: String = "")

data class BehaviorImpact(
    val behavior: Behavior,
    val withAvg: Double,
    val withoutAvg: Double,
    val withDays: Int,
    val withoutDays: Int,
) {
    val difference: Double get() = withAvg - withoutAvg
}

object JournalInsights {
    const val MIN_DAYS_EACH = 2

    fun impacts(entries: List<JournalEntry>, days: List<DayMetrics>, score: (DayMetrics) -> Double? = { it.recovery?.toDouble() }): List<BehaviorImpact> {
        val recoveryByDate = days.mapNotNull { d -> score(d)?.let { d.date to it } }.toMap()
        return Behavior.entries.mapNotNull { behavior ->
            val yes = entries.filter { it.answers[behavior] == true }.mapNotNull { recoveryByDate[it.date] }
            val no = entries.filter { it.answers[behavior] == false }.mapNotNull { recoveryByDate[it.date] }
            if (yes.size < MIN_DAYS_EACH || no.size < MIN_DAYS_EACH) return@mapNotNull null
            BehaviorImpact(behavior, yes.average(), no.average(), yes.size, no.size)
        }.sortedByDescending { abs(it.difference) }
    }
}

internal fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()

internal fun List<Double>.stdDev(): Double {
    if (size < 2) return 0.0
    val mean = average()
    return sqrt(sumOf { (it - mean) * (it - mean) } / (size - 1))
}

// ---------------------------------------------------------------------------------------------
// Stress: today vs a typical day.
// ---------------------------------------------------------------------------------------------

object StressInsights {
    /**
     * Average minutes per stress level on the same weekday in previous weeks, or on all previous
     * days when there aren't at least two matching weekdays yet.
     */
    fun typical(days: List<DayMetrics>, date: LocalDate, context: StressContext?): Map<StressLevel, Double>? {
        val before = days.filter { it.date < date && it.stress != null }
        val sameWeekday = before.filter { it.date.dayOfWeek == date.dayOfWeek }
        val basis = if (sameWeekday.size >= 2) sameWeekday else before
        if (basis.isEmpty()) return null
        return StressLevel.entries.associateWith { level ->
            basis.map { it.stress!!.minutesFor(context)[level] ?: 0.0 }.average()
        }
    }

    /** True when [typical] compared like-for-like weekdays rather than every past day. */
    fun usesWeekday(days: List<DayMetrics>, date: LocalDate): Boolean =
        days.count { it.date < date && it.stress != null && it.date.dayOfWeek == date.dayOfWeek } >= 2
}
