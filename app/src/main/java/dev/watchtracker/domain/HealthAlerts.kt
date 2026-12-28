package dev.watchtracker.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Proactive alerts read from the watch data. Pure rules: given the days, the time and what was
 * already sent, it returns what's worth telling the user now. Each alert carries a stable [id]
 * so the same thing is never sent twice, and a [category] the user can switch off.
 */
object HealthAlerts {

    enum class Category(val label: String, val detail: String, val urgent: Boolean = false) {
        HEART("Heart rate", "High or low heart rate while resting", urgent = true),
        BODY("Body signals", "Resting HR, HRV, breathing, oxygen and temperature off your norm"),
        MORNING("Morning brief", "Recovery and sleep when you wake"),
        ACTIVITY("Activity", "Workouts, step goal and nudges to move"),
        STRESS("Stress", "Long stretches of high stress"),
        SLEEP("Bedtime", "Wind-down reminder before your bedtime"),
        SYNC("Watch sync", "When your watch stops sending data"),
        REPORT("Weekly report", "When your weekly report is ready"),
    }

    data class Alert(
        val id: String,
        val category: Category,
        val title: String,
        val body: String,
        /** Screen to open on tap: recovery, strain, sleep, stress, health, weekly. */
        val open: String? = null,
    )

    /** Step count seen on an earlier check, for spotting long still stretches. */
    data class StepMark(val steps: Long, val at: Instant)

    data class Input(
        val days: List<DayMetrics>,
        val now: Instant,
        val zone: ZoneId,
        val settings: UserSettings,
        val stepGoal: Long = 10_000,
        /** The step count first seen at the current total (null on the first check). */
        val stillSince: StepMark? = null,
    )

    fun evaluate(input: Input): List<Alert> {
        val today = LocalDate.ofInstant(input.now, input.zone)
        val day = input.days.lastOrNull { it.date == today } ?: return listOfNotNull(syncAlert(input, today))
        val history = input.days.filter { it.date < today }.takeLast(30)
        val time = input.now.atZone(input.zone).toLocalTime()
        val out = mutableListOf<Alert>()
        heartAlerts(input, day, history)?.let(out::add)
        out += bodyAlerts(day, history, today)
        morningBrief(day, history, today, input)?.let(out::add)
        out += activityAlerts(input, day, today, time)
        stressAlert(input, day)?.let(out::add)
        bedtimeAlert(input, today, time, day)?.let(out::add)
        syncAlert(input, today)?.let(out::add)
        weeklyAlert(today, time)?.let(out::add)
        return out
    }

    // ---------------------------------------------------------------------------------------
    // Heart rate at rest.
    // ---------------------------------------------------------------------------------------

    private fun heartAlerts(input: Input, day: DayMetrics, history: List<DayMetrics>): Alert? {
        val now = input.now
        val windowStart = now.minus(Duration.ofMinutes(60))
        val busy = day.workouts.map { it.start.minus(Duration.ofMinutes(5)) to it.end.plus(Duration.ofMinutes(15)) }
        val asleep = day.sleep?.let { it.start to it.end }
        val samples = day.hrSamples
            .filter { it.time.isAfter(windowStart) && !it.time.isAfter(now) }
            .filter { s -> busy.none { (a, b) -> !s.time.isBefore(a) && !s.time.isAfter(b) } }
            .sortedBy { it.time }
        val rhr = median(history.mapNotNull { it.restingHr?.toDouble() })
        val high = maxOf(100, ((rhr ?: 60.0) + 50).roundToInt()).coerceAtMost(120)
        longestRun(samples) { it.bpm >= high }?.let { (from, to, peak) ->
            val mins = Duration.between(from, to).toMinutes()
            return Alert(
                id = "hr_high_${hourKey(from, input.zone, 2)}",
                category = Category.HEART,
                title = "Heart rate high at rest",
                body = "$peak bpm for $mins min with no workout logged. Sit down and breathe slowly. If you feel unwell, get help.",
                open = "health",
            )
        }
        val awake = samples.filter { s -> asleep == null || s.time.isBefore(asleep.first) || s.time.isAfter(asleep.second) }
        longestRun(awake) { it.bpm < 40 }?.let { (from, to, _) ->
            val low = awake.filter { !it.time.isBefore(from) && !it.time.isAfter(to) }.minOf { it.bpm }
            return Alert(
                id = "hr_low_${hourKey(from, input.zone, 6)}",
                category = Category.HEART,
                title = "Heart rate low while awake",
                body = "Down to $low bpm for ${Duration.between(from, to).toMinutes()} min. If you feel dizzy or faint, get help.",
                open = "health",
            )
        }
        return null
    }

    /** The longest stretch of at least 10 minutes (3+ readings, no gap over 8 min) matching [test]. */
    private fun longestRun(samples: List<HrSample>, test: (HrSample) -> Boolean): Triple<Instant, Instant, Int>? {
        var best: Triple<Instant, Instant, Int>? = null
        var run = mutableListOf<HrSample>()
        fun close() {
            if (run.size >= 3) {
                val span = Duration.between(run.first().time, run.last().time)
                if (span >= Duration.ofMinutes(10) && (best == null || span > Duration.between(best!!.first, best!!.second))) {
                    best = Triple(run.first().time, run.last().time, run.maxOf { it.bpm })
                }
            }
            run = mutableListOf()
        }
        for (s in samples) {
            val gap = run.lastOrNull()?.let { Duration.between(it.time, s.time) > Duration.ofMinutes(8) } ?: false
            if (!test(s) || gap) close()
            if (test(s)) run.add(s)
        }
        close()
        return best
    }

    // ---------------------------------------------------------------------------------------
    // Overnight signals against the user's own norm.
    // ---------------------------------------------------------------------------------------

    private fun bodyAlerts(day: DayMetrics, history: List<DayMetrics>, today: LocalDate): List<Alert> {
        if (history.count { it.restingHr != null || it.hrv != null } < 7) return emptyList()
        val signs = mutableListOf<Pair<String, String>>()
        val rhrBase = median(history.mapNotNull { it.restingHr?.toDouble() })
        val rhrUp = if (day.restingHr != null && !day.restingHrEstimated && rhrBase != null) day.restingHr - rhrBase else null
        if (rhrUp != null && rhrUp >= 6) signs += "rhr" to "Resting HR ${day.restingHr} bpm, ${rhrUp.roundToInt()} above your norm"
        val hrvBase = median(history.mapNotNull { it.hrv })
        if (day.hrv != null && hrvBase != null && hrvBase > 0 && day.hrv <= hrvBase * 0.75) {
            signs += "hrv" to "HRV ${day.hrv.roundToInt()} ms, ${((1 - day.hrv / hrvBase) * 100).roundToInt()}% under your norm"
        }
        val respBase = median(history.mapNotNull { it.respiratoryRate })
        if (day.respiratoryRate != null && respBase != null && day.respiratoryRate - respBase >= 2.0) {
            signs += "resp" to "Breathing ${"%.1f".format(day.respiratoryRate)}/min, up from ${"%.1f".format(respBase)}"
        }
        day.skinTempDeltaC?.takeIf { it >= 0.6 }?.let { signs += "temp" to "Skin temperature +${"%.1f".format(it)}°C overnight" }

        val out = mutableListOf<Alert>()
        if (signs.size >= 2) {
            out += Alert(
                id = "body_strain_$today",
                category = Category.BODY,
                title = "Your body may be fighting something",
                body = signs.joinToString(". ") { it.second } + ". Go easy today and keep fluids up.",
                open = "recovery",
            )
        } else signs.firstOrNull()?.let { (key, text) ->
            val (title, tail) = when (key) {
                "rhr" -> "Resting heart rate is up" to "Often stress, alcohol, a late meal or a hard session."
                "hrv" -> "HRV dropped" to "Your nervous system is under load. A lighter day helps."
                "resp" -> "Breathing rate is up" to "This can come before a cold. Watch how you feel."
                else -> "Skin temperature is up" to "This can come before illness or with your cycle."
            }
            out += Alert("body_${key}_$today", Category.BODY, title, "$text. $tail", open = "recovery")
        }
        day.spo2?.takeIf { it in 50.0..92.0 }?.let {
            out += Alert(
                "spo2_$today", Category.BODY, "Blood oxygen was low",
                "Overnight average ${it.roundToInt()}%. One low night is common; if it repeats, talk to a doctor.", open = "health",
            )
        }
        return out
    }

    private fun morningBrief(day: DayMetrics, history: List<DayMetrics>, today: LocalDate, input: Input): Alert? {
        val recovery = day.recovery ?: return null
        val sleep = day.sleep ?: return null
        // Only once the night is over and only in the morning, so it reads as a wake-up brief.
        if (Duration.between(sleep.end, input.now) < Duration.ofMinutes(10)) return null
        val hour = input.now.atZone(input.zone).hour
        if (hour < 4 || hour >= 13) return null
        val zone = when {
            recovery >= 67 -> "Ready to push. A good day for a hard session."
            recovery >= 34 -> "Moderate. Train, but keep it steady."
            else -> "Low. Make today light and get to bed early."
        }
        val slept = sleep.asleep.toMinutes().let { "${it / 60}h ${it % 60}m" }
        val short = sleep.need - sleep.asleep
        val sleepNote = if (short > Duration.ofMinutes(45)) " Slept $slept, ${short.toMinutes()} min short of your need." else " Slept $slept."
        return Alert("morning_$today", Category.MORNING, "Recovery $recovery%", zone + sleepNote, open = "recovery")
    }

    // ---------------------------------------------------------------------------------------
    // Movement and training.
    // ---------------------------------------------------------------------------------------

    private fun activityAlerts(input: Input, day: DayMetrics, today: LocalDate, time: LocalTime): List<Alert> {
        val out = mutableListOf<Alert>()
        day.workouts.filter { Duration.between(it.end, input.now) in Duration.ZERO..Duration.ofHours(3) && it.duration >= Duration.ofMinutes(8) }
            .forEach { w ->
                val parts = listOfNotNull(
                    "${w.duration.toMinutes()} min",
                    w.avgHr?.let { "avg $it bpm" },
                    w.strain?.let { "strain ${"%.1f".format(it)}" },
                )
                out += Alert(
                    "workout_${w.start.epochSecond}", Category.ACTIVITY,
                    "${w.title?.takeIf { it.isNotBlank() } ?: w.type.lowercase().replaceFirstChar { it.uppercase() }} logged",
                    parts.joinToString(", ") + ". Nice work. Refuel and drink some water.", open = "strain",
                )
            }
        val steps = day.steps ?: 0
        if (steps >= input.stepGoal) {
            out += Alert("steps_$today", Category.ACTIVITY, "Step goal hit", "%,d steps today. Every one counts.".format(steps), open = "strain")
        }
        val recovery = day.recovery
        val strain = day.strain
        if (strain != null && recovery != null && recovery < 34 && strain >= 14) {
            out += Alert(
                "strain_low_rec_$today", Category.ACTIVITY, "Big day on low recovery",
                "Strain ${"%.1f".format(strain)} with recovery at $recovery%. Wind down and protect tonight's sleep.", open = "strain",
            )
        }
        // A nudge after two still hours in the day, at most every three hours.
        val still = input.stillSince
        val awakeHours = time.isAfter(LocalTime.of(9, 30)) && time.isBefore(LocalTime.of(20, 30))
        if (still != null && awakeHours && steps < input.stepGoal && Duration.between(still.at, input.now) >= Duration.ofHours(2)) {
            out += Alert(
                "move_${hourKey(input.now, input.zone, 3)}", Category.ACTIVITY, "Time to move",
                "Barely any steps in two hours. A 5 minute walk resets your focus too.", open = "strain",
            )
        }
        return out
    }

    private fun stressAlert(input: Input, day: DayMetrics): Alert? {
        val (start, length) = day.stress?.longestHigh ?: return null
        val end = start.plus(length)
        if (length < Duration.ofMinutes(30) || Duration.between(end, input.now) > Duration.ofMinutes(45)) return null
        return Alert(
            "stress_${hourKey(start, input.zone, 3)}", Category.STRESS, "Stress has been high",
            "${length.toMinutes()} min of high stress. Try two minutes of slow breathing.", open = "stress",
        )
    }

    private fun bedtimeAlert(input: Input, today: LocalDate, time: LocalTime, day: DayMetrics): Alert? {
        val bed = input.settings.bedtime ?: return null
        val minsToBed = Duration.between(time, bed).toMinutes().let { if (it < -12 * 60) it + 24 * 60 else it }
        if (minsToBed !in 15..45) return null
        val strainNote = day.strain?.takeIf { it >= 14 }?.let { " Big day today, so sleep matters more." }.orEmpty()
        return Alert(
            "bed_$today", Category.SLEEP, "Wind down",
            "Bedtime is ${bed.truncatedTo(ChronoUnit.MINUTES)}. Dim the lights and put the phone away soon.$strainNote", open = "sleep",
        )
    }

    private fun syncAlert(input: Input, today: LocalDate): Alert? {
        val time = input.now.atZone(input.zone).toLocalTime()
        if (time.isBefore(LocalTime.of(10, 0)) || time.isAfter(LocalTime.of(22, 0))) return null
        val last = input.days.flatMap { it.hrSamples }.maxByOrNull { it.time }?.time ?: return null
        val gap = Duration.between(last, input.now)
        // Only when the watch was syncing recently, so a user without a watch never sees this.
        if (gap < Duration.ofHours(4) || gap > Duration.ofDays(2)) return null
        val at = last.atZone(input.zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES)
        return Alert(
            "sync_${hourKey(input.now, input.zone, 8)}", Category.SYNC, "Watch hasn't synced",
            "No heart data since $at. Check the watch is on, connected and Samsung Health is syncing.",
        )
    }

    private fun weeklyAlert(today: LocalDate, time: LocalTime): Alert? {
        if (today.dayOfWeek != java.time.DayOfWeek.MONDAY || time.isBefore(LocalTime.of(9, 0))) return null
        return Alert("weekly_$today", Category.REPORT, "Your weekly report is ready", "See how last week went and what to focus on next.", open = "weekly")
    }

    // ---------------------------------------------------------------------------------------

    /** A key that stays the same for [hours]-hour blocks of the day, for repeat-safe ids. */
    private fun hourKey(t: Instant, zone: ZoneId, hours: Int): String {
        val z = t.atZone(zone)
        return "${z.toLocalDate()}_${z.hour / hours}"
    }

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}
