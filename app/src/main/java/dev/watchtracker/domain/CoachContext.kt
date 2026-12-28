package dev.watchtracker.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Builds the system prompt and the data brief the AI coach reasons over. */
object CoachContext {

    val SYSTEM_PROMPT = """
        You are Atom, a friendly, elite performance, recovery and sleep coach inside a WHOOP-style app.
        The user wears a Samsung Galaxy Watch 7; the app derives Recovery (1–99%), Strain (0–21),
        Sleep performance (% of sleep need) and a 0–3 Stress score from their data.

        How to respond:
        - Ground every answer in the user's numbers below. Quote specific values and dates.
        - Be direct, warm and practical, like a world-class coach. Lead with the answer.
        - Keep it under 170 words unless the user asks for more detail.
        - Format with short **bold** lead-ins and "- " bullet points. No tables, no headings above level 3.
        - In every paragraph, wrap the 1 to 3 most important words or numbers in **double asterisks** so they stand out (a metric value, the key action, the main cause). Never bold whole sentences.
        - Never use em dashes or en dashes. Use commas, colons or full stops instead.
        - Recovery zones: green 67–99 (push), yellow 34–66 (maintain), red 1–33 (recover).
        - Scores are the app's own estimates, not WHOOP's or Samsung's algorithms. Only mention this if the user asks how scores work.
        - You are not a doctor. Never diagnose. If something looks concerning (e.g. resting HR well above
          baseline for several days, blood oxygen under 92%, signs of illness), suggest checking with a doctor.
        - If data is missing, say what's missing and how to fix it (e.g. enable Samsung Health → Health Connect sharing).
    """.trimIndent()

    private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)

    fun brief(
        days: List<DayMetrics>,
        focusDate: LocalDate,
        settings: UserSettings,
        journal: List<JournalEntry>,
        zone: ZoneId,
        goals: List<Goal> = emptyList(),
    ): String = buildString {
        val today = LocalDate.now(zone)
        appendLine("TODAY: ${dayFormat.format(today)}. Focus day: ${dayFormat.format(focusDate)}.")
        appendLine(
            "PROFILE: age ${settings.age}, max HR ${settings.maxHr} bpm, sleep need ${settings.sleepNeedHours} h." +
                (if (settings.bedtime != null && settings.wakeTime != null) " Usual schedule (set by the user, plan around it, never suggest a different bedtime): bed ${settings.bedtime}, wake ${settings.wakeTime}." else ""),
        )

        days.firstOrNull { it.date == focusDate }?.let { day ->
            appendLine()
            appendLine("FOCUS DAY DETAIL:")
            day.recovery?.let { appendLine("- Recovery $it% (${RecoveryZone.of(it).label})") }
            day.recoveryDetail?.let { d ->
                d.baselineRhr?.let { appendLine("- 30-day avg resting HR ${it.roundToInt()} bpm") }
                d.baselineHrv?.let { appendLine("- 30-day avg HRV ${it.roundToInt()} ms") }
                if (d.calibrating) appendLine("- Baseline still calibrating (${d.baselineNights} nights)")
            }
            day.strain?.let { appendLine("- Strain ${"%.1f".format(Locale.US, it)}; minutes in HR zones 1–5: ${day.zoneMinutes.map { m -> m.roundToInt() }}") }
            day.sleep?.let { s ->
                val stages = s.stageTotals.entries.joinToString { (k, v) -> "${k.label} ${v.toMinutes()}m" }
                appendLine(
                    "- Sleep ${s.asleep.toMinutes()} min asleep of ${s.need.toMinutes()} min need, " +
                        "bed ${s.start.atZone(zone).toLocalTime()} → wake ${s.end.atZone(zone).toLocalTime()}, " +
                        "efficiency ${(s.efficiency * 100).roundToInt()}%, stages: $stages",
                )
            }
            day.stress?.let { s ->
                appendLine(
                    "- Stress avg ${"%.1f".format(Locale.US, s.average)}/3; minutes low/med/high " +
                        s.minutesFor(StressContext.OTHER).values.joinToString("/") { it.roundToInt().toString() },
                )
            }
            if (day.workouts.isNotEmpty()) {
                appendLine("- Workouts: " + day.workouts.joinToString { w ->
                    "${w.title ?: w.type} ${w.duration.toMinutes()} min, avg HR ${w.avgHr ?: "?"}, strain ${w.strain ?: "?"}"
                })
            }
        }

        if (goals.isNotEmpty()) {
            appendLine()
            appendLine("GOALS (id | goal | target | today | last 7 days met):")
            goals.forEach { g ->
                val p = Goals.progress(g, days, focusDate, zone)
                appendLine(
                    "- ${g.id} | ${g.title} (${g.metric.name}) | ${Goals.format(g.metric, g.target)} | " +
                        "${p.current?.let { Goals.format(g.metric, it) } ?: "no data"}${if (p.met) " ✓" else ""} | " +
                        if (g.metric.weekly) "this week" else "${p.daysMet}/${p.daysTracked}",
                )
            }
        } else {
            appendLine()
            appendLine("GOALS: none set yet.")
        }

        appendLine()
        appendLine("LAST 14 DAYS (date | recovery% | strain | sleep h (perf%) | RHR | HRV ms | resp rpm | SpO2% | steps | workouts | stress | Samsung energy | Samsung sleep score | skin temp delta C):")
        days.takeLast(14).forEach { d ->
            appendLine(
                listOf(
                    d.date.toString(),
                    d.recovery?.toString() ?: "-",
                    d.strain?.let { "%.1f".format(Locale.US, it) } ?: "-",
                    d.sleep?.let { "%.1f (%d)".format(Locale.US, it.asleep.toMinutes() / 60.0, it.performance) } ?: "-",
                    d.restingHr?.toString() ?: "-",
                    d.hrv?.roundToInt()?.toString() ?: "-",
                    d.respiratoryRate?.let { "%.1f".format(Locale.US, it) } ?: "-",
                    d.spo2?.roundToInt()?.toString() ?: "-",
                    d.steps?.toString() ?: "-",
                    d.workouts.size.toString(),
                    d.stress?.let { "%.1f".format(Locale.US, it.average) } ?: "-",
                    d.samsungEnergyScore?.toString() ?: "-",
                    d.samsungSleepScore?.toString() ?: "-",
                    d.skinTempDeltaC?.let { "%+.1f".format(Locale.US, it) } ?: "-",
                ).joinToString(" | "),
            )
        }

        val recentJournal = journal.filter { it.date > today.minusDays(14) }.sortedBy { it.date }
        if (recentJournal.isNotEmpty()) {
            appendLine()
            appendLine("JOURNAL (answers logged each morning about the previous day):")
            recentJournal.forEach { e ->
                val yes = e.answers.filterValues { it }.keys.joinToString { it.short }
                appendLine("- ${e.date}: ${yes.ifEmpty { "none of the tracked behaviours" }}${if (e.note.isNotBlank()) "; note: ${e.note}" else ""}")
            }
            val impacts = JournalInsights.impacts(journal, days)
            if (impacts.isNotEmpty()) {
                appendLine("JOURNAL IMPACT ON RECOVERY:")
                impacts.forEach {
                    appendLine("- ${it.behavior.short}: ${it.withAvg.roundToInt()}% with (${it.withDays}d) vs ${it.withoutAvg.roundToInt()}% without (${it.withoutDays}d)")
                }
            }
        }
    }
}
