package dev.watchtracker.domain.cycle

import dev.watchtracker.domain.Confidence
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Flow(val label: String) { NONE("No flow"), SPOTTING("Spotting"), LIGHT("Light"), MEDIUM("Medium"), HEAVY("Heavy") }

enum class Symptom(val label: String) {
    SPOTTING("Spotting"),
    CONSTIPATION("Constipation"),
    DIARRHEA("Diarrhea"),
    CHILLS("Chills"),
    HOT_FLASHES("Hot flashes"),
    APPETITE("Appetite changes"),
    CRAMPS("Cramps"),
    HEADACHE("Headache"),
    BLOATING("Bloating"),
    TENDER_BREASTS("Tender breasts"),
    BACKACHE("Backache"),
    ACNE("Acne"),
    FATIGUE("Fatigue"),
    CRAVINGS("Cravings"),
    NAUSEA("Nausea"),
    POOR_SLEEP("Poor sleep"),
}

enum class Mood(val label: String) {
    CALM("Calm"),
    HAPPY("Happy"),
    ENERGETIC("Energetic"),
    SENSITIVE("Sensitive"),
    IRRITABLE("Irritable"),
    ANXIOUS("Anxious"),
    LOW("Low"),
}

/** Home ovulation (LH) test results, as Health Connect names them. */
enum class OvulationResult(val label: String) { POSITIVE("Positive"), HIGH("High"), NEGATIVE("Negative"), INCONCLUSIVE("Inconclusive") }

enum class MucusType(val label: String) { DRY("Dry"), STICKY("Sticky"), CREAMY("Creamy"), WATERY("Watery"), EGG_WHITE("Egg white"), UNUSUAL("Unusual") }

/** One period, both ends inclusive. A null [end] means it's still going. */
data class PeriodSpan(val start: LocalDate, val end: LocalDate?) {
    fun contains(date: LocalDate, today: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end ?: today)

    /** Days bled so far, counting both ends. */
    fun length(today: LocalDate): Int = ChronoUnit.DAYS.between(start, end ?: today).toInt() + 1
}

/** A missing time is an existing daily entry, not a fabricated midnight observation. */
data class CycleEntry(val time: java.time.LocalTime?, val flow: Flow? = null, val symptoms: Set<Symptom> = emptySet())

data class CycleSetup(
    val cycleDays: Int? = CycleMath.DEFAULT_CYCLE,
    val periodDays: Int? = CycleMath.DEFAULT_PERIOD,
    val usesContraception: Boolean = false,
)

data class Contraceptive(val method: String, val start: LocalDate?, val end: LocalDate?) {
    fun valid(today: LocalDate): Boolean = method.isNotBlank() && (start == null || start <= today) &&
        (end == null || (end <= today && (start == null || end >= start)))
}

/** What the user logged by hand for one day. */
data class DayLog(
    val date: LocalDate,
    val flow: Flow? = null,
    val symptoms: Set<Symptom> = emptySet(),
    val mood: Mood? = null,
    val note: String = "",
    val entries: List<CycleEntry> = emptyList(),
) {
    val isEmpty: Boolean get() = entries.isEmpty() && flow == null && symptoms.isEmpty() && mood == null && note.isBlank()

    fun timeline(): List<CycleEntry> = entries.ifEmpty {
        listOfNotNull(flow?.let { CycleEntry(null, flow = it) }, symptoms.takeIf { it.isNotEmpty() }?.let { CycleEntry(null, symptoms = it) })
    }

    /** The latest observation drives the day card. Earlier bleeding still counts in the calendar. */
    fun withEntries(values: List<CycleEntry>): DayLog {
        val sorted = values.sortedByDescending { it.time }
        return copy(entries = sorted, flow = sorted.firstNotNullOfOrNull { it.flow },
            symptoms = sorted.firstOrNull { it.symptoms.isNotEmpty() }?.symptoms.orEmpty())
    }
}

/** Everything logged on the phone, independent of Health Connect. */
data class CycleLog(
    val periods: List<PeriodSpan> = emptyList(),
    val days: Map<LocalDate, DayLog> = emptyMap(),
    val setup: CycleSetup? = null,
    val methods: List<Contraceptive> = emptyList(),
)

/**
 * Cycle records from Health Connect (any app that writes them: Samsung Health, Fitbit, Flo,
 * Clue, Natural Cycles) merged with [CycleLog] entries. Dates are local calendar days.
 */
data class CycleData(
    val periods: List<PeriodSpan> = emptyList(),
    val flow: Map<LocalDate, Flow> = emptyMap(),
    val ovulationTests: Map<LocalDate, OvulationResult> = emptyMap(),
    val mucus: Map<LocalDate, MucusType> = emptyMap(),
    /** Basal body temperature in °C, the first reading of each morning. */
    val basalTempC: Map<LocalDate, Double> = emptyMap(),
    val spotting: Set<LocalDate> = emptySet(),
    val intimacy: Set<LocalDate> = emptySet(),
    val logs: Map<LocalDate, DayLog> = emptyMap(),
    /** Package names that wrote any of the above, for "from Samsung Health" style captions. */
    val origins: Set<String> = emptySet(),
    val setup: CycleSetup? = null,
) {
    val isEmpty: Boolean get() = periods.isEmpty() && flow.isEmpty() && logs.values.all { it.flow == null }

    /** Adds the user's own logs on top; a manual flow wins over an imported one for the same day. */
    fun with(log: CycleLog): CycleData = copy(
        periods = periods + log.periods,
        flow = flow + log.days.values.mapNotNull { d -> d.flow?.let { d.date to it } },
        logs = logs + log.days,
        setup = log.setup,
    )
}

enum class CyclePhase(val label: String, val blurb: String) {
    MENSTRUAL("Period", "Energy can dip. Go gentle, eat iron."),
    FOLLICULAR("Follicular", "Energy rises. Good time to push."),
    FERTILE("Ovulation window", "Most fertile days of your cycle."),
    LUTEAL("Luteal", "HR and temperature edge up. Rest more."),
}

/** How a predicted ovulation was pinned down. */
enum class OvulationSignal(val label: String) { LH_TEST("Positive LH test"), TEMPERATURE("Temperature shift") }

/** A predicted date with the range it most likely falls in. */
data class DatePrediction(val date: LocalDate, val earliest: LocalDate, val latest: LocalDate, val confidence: Confidence)

data class Window(val start: LocalDate, val end: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

/** Averages over the user's recent complete cycles. */
data class CycleStats(
    val cycleLength: Int,
    val periodLength: Int,
    /** Standard deviation of cycle length in days; null with fewer than two cycles. */
    val cycleSd: Double?,
    /** Complete cycles behind the averages; 0 means the defaults are used. */
    val cyclesUsed: Int,
    val shortest: Int?,
    val longest: Int?,
) {
    /** Null until three cycles are known. Regular means the longest and shortest differ by 7 days or less (FIGO 2018). */
    val regular: Boolean? get() = if (cyclesUsed >= 3 && shortest != null && longest != null) longest - shortest <= 7 else null
}

/** Where the user is today and what comes next. */
data class CycleOutlook(
    val today: LocalDate,
    val stats: CycleStats,
    val periods: List<PeriodSpan>,
    /** Start of the current cycle; null when no period was ever logged. */
    val cycleStart: LocalDate?,
    val cycleDay: Int?,
    val phase: CyclePhase?,
    val onPeriod: Boolean,
    /** Days past the predicted start with no new period logged. */
    val daysLate: Int,
    val nextPeriod: DatePrediction?,
    /** This cycle's fertile window, or the next one once it has passed. */
    val fertileWindow: Window?,
    val fertileConfidence: Confidence?,
    val ovulation: LocalDate?,
    /** Set when ovulation this cycle was confirmed by a test or temperature shift. */
    val ovulationSignal: OvulationSignal?,
)

/** One predicted future cycle for the calendar. */
data class ForecastCycle(val start: LocalDate, val periodEnd: LocalDate, val fertile: Window, val ovulation: LocalDate)

/** How a calendar day should be drawn. */
enum class DayMark { PERIOD, PREDICTED_PERIOD, FERTILE, OVULATION, NONE }
