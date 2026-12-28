package dev.watchtracker.domain

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** The groups biological age is broken into. */
enum class AgeGroup(val label: String) { SLEEP("Sleep"), ACTIVITY("Activity"), FITNESS("Fitness"), LIFESTYLE("Lifestyle"), BLOOD("Blood") }

/**
 * One measure inside a group, with everything the scale needs: the range it's drawn on, the
 * range that counts as good, today's 30-day value and the years it adds (positive) or removes.
 */
data class AgeMarker(
    val key: String,
    val group: AgeGroup,
    val name: String,
    val value: Double,
    val display: String,
    val min: Double,
    val max: Double,
    val minLabel: String,
    val maxLabel: String,
    /** The stretch of the scale that ages you least. */
    val goodFrom: Double,
    val goodTo: Double,
    val years: Double,
    val higherIsBetter: Boolean,
    /** One value per day, for the detail chart. */
    val daily: List<Pair<LocalDate, Double>>,
    val reference: String,
    val estimated: Boolean = false,
)

data class AgeGroupResult(val group: AgeGroup, val markers: List<AgeMarker>) {
    val years: Double get() = markers.sumOf { it.years }
}

/** One kind of data behind the estimate; [days] is true for each of the last 30 days that had it (oldest first). */
data class Coverage(val label: String, val have: Int, val of: Int, val days: List<Boolean> = emptyList())

data class BioAgeReport(
    val chronological: Int,
    val biological: Double,
    val groups: List<AgeGroupResult>,
    /** Biological age a week ago, from the 30 days that ended then. */
    val weekAgo: Double?,
    /** 0 to 100: how much of the last 30 days had the data the estimate needs. */
    val confidence: Int,
    val asOf: LocalDate,
    /** What the estimate had to work with: label, days (or measures) with data, out of how many. */
    val coverage: List<Coverage> = emptyList(),
) {
    val delta: Double get() = biological - chronological
    val markers: List<AgeMarker> get() = groups.flatMap { it.markers }
}

/**
 * Biological age from the user's own last 30 days, grouped into Sleep, Activity, Fitness and
 * Lifestyle. Effect sizes follow large cohort studies on mortality (steps: Paluch 2022; MVPA:
 * WHO 2020 guidance and Lee 2022; VO2 max: Kodama 2009; RHR: Zhang 2016; sleep duration and
 * regularity: Cappuccio 2010, Windred 2024). An educational estimate, not a clinical test.
 */
object BioAgeReports {
    private const val WINDOW = 30

    /** A lab value as the bio age model sees it (kept free of Android types). */
    data class Lab(val name: String, val value: Double, val unit: String, val low: Double?, val high: Double?, val date: LocalDate)

    fun build(days: List<DayMetrics>, raw: RawHealthData, age: Int, sex: Sex = Sex.UNSPECIFIED, labs: List<Lab> = emptyList()): BioAgeReport? {
        val sorted = days.sortedBy { it.date }.filter { it.date <= LocalDate.now(raw.zone) }
        val end = sorted.lastOrNull()?.date ?: return null
        val groups = (groups(sorted, raw, age, end) ?: return null) + listOfNotNull(blood(labs, end))
        val biological = (age + groups.sumOf { it.years }).coerceIn(age - 15.0, age + 15.0)
        val weekAgo = groups(sorted, raw, age, end.minusDays(7))?.let { g ->
            // Labs count the same both weeks, so a new report doesn't read as a weekly change.
            (age + g.sumOf { it.years } + (blood(labs, end)?.years ?: 0.0)).coerceIn(age - 15.0, age + 15.0)
        }
        val recent = sorted.filter { it.date > end.minusDays(WINDOW.toLong()) }
        val window = (0 until WINDOW).map { end.minusDays((WINDOW - 1 - it).toLong()) }
        val byDate = recent.associateBy { it.date }
        fun row(label: String, has: (DayMetrics) -> Boolean): Coverage {
            val flags = window.map { d -> byDate[d]?.let(has) ?: false }
            return Coverage(label, flags.count { it }, WINDOW, flags)
        }
        val used = groups.sumOf { it.markers.size }
        val counts = listOf(
            row("Sleep") { it.sleep != null },
            row("Heart") { it.restingHr != null },
            row("Steps") { (it.steps ?: 0) > 0 },
            Coverage("Measures", used.coerceAtMost(9), 9, (0 until 9).map { it < used }),
        )
        // Use the same unique calendar days and capped measures shown in the sheet.
        val confidence = (counts.map { it.have.toDouble() / it.of }.average() * 100).roundToInt().coerceIn(0, 99)
        return BioAgeReport(age, biological, groups, weekAgo, confidence, end, counts)
    }

    private fun groups(sorted: List<DayMetrics>, raw: RawHealthData, age: Int, end: LocalDate): List<AgeGroupResult>? {
        val days = sorted.filter { it.date <= end && it.date > end.minusDays(WINDOW.toLong()) }
        if (days.size < 3) return null
        val zone = raw.zone
        val out = ArrayList<AgeMarker>()

        // Sleep -----------------------------------------------------------------------------
        val asleep = days.mapNotNull { d -> d.sleep?.asleep?.toMinutes()?.div(60.0)?.let { d.date to it } }
        if (asleep.size >= 3) {
            val h = asleep.map { it.second }.average()
            val years = when { h < 7 -> (7 - h) * 0.75; h > 9 -> (h - 9) * 0.5; else -> -0.6 + abs(h - 8) * 0.2 }.coerceIn(-0.6, 4.0)
            out += AgeMarker("asleep", AgeGroup.SLEEP, "Time Asleep", h, hm(h), 5.0, 11.0, "5h", "11h", 7.0, 9.0, years, true, asleep, "Best: 7 to 9 hours a night")
        }
        val mids = days.mapNotNull { d -> d.sleep?.let { s -> d.date to midpoint(s, zone) } }
        if (mids.size >= 5) {
            val spread = stdDev(mids.map { it.second })
            // Consistency: 100% when every night's midpoint lands at the same time, 0% at ±2.5 h.
            val consistency = (100 - spread / 150 * 100).coerceIn(0.0, 100.0)
            val years = when { spread < 30 -> -1.6 * (1 - spread / 30) - 0.4; spread < 60 -> 0.0; else -> ((spread - 60) / 30).coerceAtMost(3.0) }
            val daily = mids.map { (d, m) -> d to (100 - abs(m - mids.map { it.second }.average()) / 150 * 100).coerceIn(0.0, 100.0) }
            out += AgeMarker("consistency", AgeGroup.SLEEP, "Sleep Consistency", consistency, "${consistency.roundToInt()}%", 30.0, 100.0, "30%", "", 80.0, 100.0, years, true, daily, "Same sleep timing within 30 minutes")
        }

        // Activity --------------------------------------------------------------------------
        val steps = days.mapNotNull { d -> d.steps?.takeIf { it > 0 }?.let { d.date to it.toDouble() } }
        if (steps.size >= 3) {
            val s = steps.map { it.second }.average()
            val k = (s - 8000) / 1000
            val years = if (k >= 0) (-0.25 * k).coerceAtLeast(-2.0) else (-0.5 * k).coerceAtMost(4.0)
            out += AgeMarker("steps", AgeGroup.ACTIVITY, "Step Count", s, kFmt(s), 0.0, 16000.0, "0", "16k", 8000.0, 16000.0, years, true, steps, "Daily average over the last 30 days")
        }
        val withZones = days.filter { it.zoneMinutes.size >= 5 && it.hrSamples.isNotEmpty() }
        if (withZones.size >= 7) {
            val weeks = withZones.size / 7.0
            val moderate = withZones.sumOf { it.zoneMinutes[1] + it.zoneMinutes[2] } / weeks
            val vigorous = withZones.sumOf { it.zoneMinutes[3] + it.zoneMinutes[4] } / weeks
            val modYears = when { moderate >= 300 -> -1.0; moderate >= 150 -> -0.5 - (moderate - 150) / 300; else -> (150 - moderate) / 150 * 1.5 }
            val vigYears = when { vigorous >= 150 -> -1.2; vigorous >= 75 -> -0.5 - (vigorous - 75) / 150; else -> (75 - vigorous) / 75 * 0.5 - 0.0 }
            out += AgeMarker(
                "z23", AgeGroup.ACTIVITY, "Zones 2-3", moderate, "${moderate.roundToInt()}m", 0.0, 300.0, "0m", "300m", 150.0, 300.0, modYears, true,
                withZones.map { it.date to (it.zoneMinutes[1] + it.zoneMinutes[2]) }, "150 to 300 minutes a week (WHO)",
            )
            out += AgeMarker(
                "z45", AgeGroup.ACTIVITY, "Zones 4-5", vigorous, "${vigorous.roundToInt()}m", 0.0, 150.0, "0m", "150m", 75.0, 150.0, vigYears, true,
                withZones.map { it.date to (it.zoneMinutes[3] + it.zoneMinutes[4]) }, "75 to 150 minutes a week (WHO)",
            )
        }
        val strength = days.flatMap { d -> d.workouts.filter { isStrength(it.type) }.map { d.date to it.duration.toMinutes().toDouble() } }
        if (days.size >= 14) {
            val perWeek = strength.size / (days.size / 7.0)
            val years = when { perWeek >= 2 -> -0.8; perWeek >= 1 -> -0.3; else -> 0.4 }
            out += AgeMarker("strength", AgeGroup.ACTIVITY, "Strength Training", perWeek, "%.1f/wk".format(java.util.Locale.US, perWeek), 0.0, 5.0, "0", "5/wk", 2.0, 5.0, years, true, strength, "Two or more sessions a week")
        }

        // Fitness ---------------------------------------------------------------------------
        val rhrDays = days.mapNotNull { d -> d.restingHr?.takeIf { !d.restingHrEstimated }?.let { d.date to it.toDouble() } }
        val rhr = rhrDays.map { it.second }.averageOrNull()
        val measuredVo2 = raw.vo2max.filter { it.time.atZone(zone).toLocalDate().let { d -> d > end.minusDays(120) && d <= end } }.maxByOrNull { it.time }?.value
        val vo2 = measuredVo2 ?: rhr?.let { 15.3 * (208 - 0.7 * age) / it }
        if (vo2 != null) {
            val norm = 50.0 - 0.35 * (age - 20)
            val years = (-0.45 * (vo2 - norm) * (if (measuredVo2 != null) 1.0 else 0.6)).coerceIn(-8.0, 8.0)
            val daily = if (measuredVo2 != null) raw.vo2max.map { it.time.atZone(zone).toLocalDate() to it.value } else rhrDays.map { (d, r) -> d to 15.3 * (208 - 0.7 * age) / r }
            out += AgeMarker("vo2", AgeGroup.FITNESS, "VO2 Max", vo2, "${vo2.roundToInt()}", 20.0, 65.0, "20", "65", norm, 65.0, years, true, daily, "Typical at $age: ${norm.roundToInt()} ml/kg/min", estimated = measuredVo2 == null)
        }
        if (rhr != null) {
            val years = (0.25 * (rhr - 62)).coerceIn(-3.0, 5.0) * (if (measuredVo2 == null) 0.5 else 1.0)
            out += AgeMarker("rhr", AgeGroup.FITNESS, "Resting Heart Rate", rhr, "${rhr.roundToInt()} bpm", 40.0, 90.0, "40", "90", 40.0, 62.0, years, false, rhrDays, "Lower is better; typical 62 bpm")
        }
        val hrvDays = days.mapNotNull { d -> d.hrv?.let { d.date to it } }
        hrvDays.map { it.second }.averageOrNull()?.let { hrv ->
            val norm = 55.0 * exp(-0.017 * (age - 20))
            val years = (-2.5 * ln(hrv / norm)).coerceIn(-4.0, 4.0)
            out += AgeMarker("hrv", AgeGroup.FITNESS, "HRV", hrv, "${hrv.roundToInt()} ms", 10.0, 120.0, "10", "120", norm, 120.0, years, true, hrvDays, "Typical at $age: ${norm.roundToInt()} ms")
        }

        // Lifestyle -------------------------------------------------------------------------
        raw.bodyFatPct.filter { it.time.atZone(zone).toLocalDate() <= end }.maxByOrNull { it.time }?.value?.let { fat ->
            val years = when { fat > 25 -> ((fat - 25) * 0.3).coerceAtMost(4.0); fat < 8 -> 1.0; else -> -0.3 }
            out += AgeMarker("fat", AgeGroup.LIFESTYLE, "Body Fat", fat, "%.1f%%".format(java.util.Locale.US, fat), 5.0, 40.0, "5%", "40%", 8.0, 25.0, years, false, raw.bodyFatPct.map { it.time.atZone(zone).toLocalDate() to it.value }, "Healthy: 8 to 25%")
        }
        val stressDays = days.mapNotNull { d -> d.stress?.average?.let { d.date to it } }
        stressDays.takeIf { it.size >= 5 }?.map { it.second }?.average()?.let { st ->
            val years = when { st < 1.0 -> -0.5; st < 1.5 -> 0.0; else -> ((st - 1.5) * 1.5).coerceAtMost(2.0) }
            out += AgeMarker("stress", AgeGroup.LIFESTYLE, "Daytime Stress", st, "%.1f".format(java.util.Locale.US, st), 0.0, 3.0, "0", "3", 0.0, 1.0, years, false, stressDays, "Average outside sleep and workouts")
        }

        if (out.isEmpty()) return null
        return AgeGroup.entries.mapNotNull { g -> out.filter { it.group == g }.takeIf { it.isNotEmpty() }?.let { AgeGroupResult(g, it) } }
    }

    /**
     * Blood: the key markers from a lab report in the last year. In range takes a little off,
     * outside adds a little, scaled by how far out it is (capped so labs can't dominate).
     */
    private fun blood(labs: List<Lab>, end: LocalDate): AgeGroupResult? {
        val keys = listOf("hba1c", "glucose", "ldl", "hdl", "triglycer", "crp", "vitamin d", "cholesterol")
        val recent = labs.filter { it.date <= end && it.date > end.minusYears(1) && keys.any { k -> it.name.lowercase().contains(k) } && (it.low != null || it.high != null) }
        if (recent.isEmpty()) return null
        val markers = recent.sortedByDescending { it.date }.distinctBy { it.name.trim().lowercase() }.map { l ->
            val lo = l.low; val hi = l.high
            val span = ((hi ?: (lo ?: 0.0) * 2) - (lo ?: 0.0)).coerceAtLeast(1e-6)
            val out = when { lo != null && l.value < lo -> (lo - l.value) / span; hi != null && l.value > hi -> (l.value - hi) / span; else -> 0.0 }
            val years = if (out == 0.0) -0.3 else (0.4 + out * 1.2).coerceAtMost(1.5)
            val min = minOf((lo ?: 0.0) - span * 0.5, l.value); val max = maxOf((hi ?: (lo ?: 0.0) + span) + span * 0.5, l.value)
            AgeMarker(
                "lab_" + l.name.trim().lowercase(), AgeGroup.BLOOD, l.name, l.value, "${trimNum(l.value)} ${l.unit}".trim(), min, max,
                trimNum(min), trimNum(max), lo ?: min, hi ?: max, years, true, listOf(l.date to l.value),
                "Lab range ${lo?.let { trimNum(it) } ?: ""}${if (lo != null && hi != null) " - " else ""}${hi?.let { trimNum(it) } ?: ""} ${l.unit}".trim(),
            )
        }
        return AgeGroupResult(AgeGroup.BLOOD, markers)
    }

    private fun trimNum(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else "%.1f".format(java.util.Locale.US, v)

    private fun isStrength(type: String): Boolean {
        val t = type.lowercase()
        return listOf("strength", "weight", "lifting", "crossfit", "calisthenics", "circuit").any { it in t }
    }

    private fun midpoint(s: SleepSummary, zone: ZoneId): Double {
        val mid = s.start.plusSeconds(java.time.Duration.between(s.start, s.end).seconds / 2).atZone(zone).toLocalTime()
        return ((mid.hour * 60 + mid.minute - 18 * 60 + 1440) % 1440).toDouble()
    }

    private fun hm(h: Double): String {
        val m = (h * 60).roundToInt()
        return "${m / 60}h ${m % 60}m"
    }

    private fun kFmt(v: Double) = if (v >= 1000) "%.2fk".format(java.util.Locale.US, v / 1000).replace(".00k", "k") else "${v.roundToInt()}"

    private fun List<Double>.averageOrNull() = if (isEmpty()) null else average()

    private fun stdDev(v: List<Double>): Double {
        val m = v.average()
        return kotlin.math.sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }
}
