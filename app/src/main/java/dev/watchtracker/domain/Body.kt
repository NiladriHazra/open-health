package dev.watchtracker.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.pow

/** One body-composition measure: the latest reading, its change over [Body.TREND_DAYS] and its history. */
data class BodyMeasure(
    val latest: Double,
    val at: Instant,
    /** Latest minus the reading closest to [Body.TREND_DAYS] days earlier; null without an older reading. */
    val change: Double?,
    /** One value per day (the last reading that day), oldest first. */
    val history: List<Pair<LocalDate, Double>>,
)

/** Body composition as the scale or watch reports it, plus a few derived figures. */
data class BodySummary(
    val weightKg: BodyMeasure?,
    val bodyFatPct: BodyMeasure?,
    /** Fat-free mass. */
    val leanMassKg: BodyMeasure?,
    val boneMassKg: BodyMeasure?,
    val bodyWaterKg: BodyMeasure?,
    val bmrKcal: BodyMeasure?,
    /** Skeletal muscle mass, from the watch's own body composition reading. */
    val skeletalMuscleKg: BodyMeasure? = null,
    val heightM: Double?,
    val bmi: Double?,
    val fatMassKg: Double?,
    /** Lean mass divided by height squared: muscle-and-organ mass adjusted for frame, kg/m². */
    val leanMassIndex: Double?,
    /** Body water as a share of weight, in percent. */
    val bodyWaterPct: Double?,
) {
    val isEmpty: Boolean
        get() = weightKg == null && bodyFatPct == null && leanMassKg == null && boneMassKg == null &&
            bodyWaterKg == null && bmrKcal == null && skeletalMuscleKg == null
}

enum class BmiBand(val label: String) { UNDER("Under"), HEALTHY("Healthy"), OVER("Over"), OBESE("High") }

object Body {
    const val TREND_DAYS = 30L

    fun summarise(raw: RawHealthData): BodySummary {
        val zone = raw.zone
        val weight = measure(raw.weightKg, zone)
        val fat = measure(raw.bodyFatPct, zone)
        // When the scale reports fat % but not lean mass, lean = weight × (1 − fat %).
        val lean = measure(raw.leanMassKg, zone) ?: if (weight != null && fat != null) {
            BodyMeasure(weight.latest * (1 - fat.latest / 100), weight.at, null, emptyList())
        } else {
            null
        }
        val water = measure(raw.bodyWaterKg, zone)
        val height = raw.heightM.maxByOrNull { it.time }?.value?.takeIf { it in 0.5..2.6 }
        return BodySummary(
            weightKg = weight,
            bodyFatPct = fat,
            leanMassKg = lean,
            boneMassKg = measure(raw.boneMassKg, zone),
            bodyWaterKg = water,
            bmrKcal = measure(raw.bmrKcal, zone),
            skeletalMuscleKg = measure(raw.skeletalMuscleKg, zone),
            heightM = height,
            bmi = if (weight != null && height != null) weight.latest / height.pow(2) else null,
            fatMassKg = if (weight != null && fat != null) weight.latest * fat.latest / 100 else null,
            leanMassIndex = if (lean != null && height != null) lean.latest / height.pow(2) else null,
            bodyWaterPct = if (water != null && weight != null && weight.latest > 0) water.latest / weight.latest * 100 else null,
        )
    }

    fun bmiBand(bmi: Double): BmiBand = when {
        bmi < 18.5 -> BmiBand.UNDER
        bmi < 25 -> BmiBand.HEALTHY
        bmi < 30 -> BmiBand.OVER
        else -> BmiBand.OBESE
    }

    private fun measure(values: List<TimedValue>, zone: ZoneId): BodyMeasure? {
        if (values.isEmpty()) return null
        val sorted = values.sortedBy { it.time }
        val latest = sorted.last()
        val daily = sorted.groupBy { it.time.atZone(zone).toLocalDate() }
            .map { (date, readings) -> date to readings.last().value }
            .sortedBy { it.first }
        val target = latest.time.atZone(zone).toLocalDate().minusDays(TREND_DAYS)
        // Compare with the reading nearest the start of the trend window, ignoring readings from the last week.
        val baseline = daily
            .filter { it.first <= latest.time.atZone(zone).toLocalDate().minusDays(7) }
            .minByOrNull { kotlin.math.abs(it.first.toEpochDay() - target.toEpochDay()) }
        return BodyMeasure(latest.value, latest.time, baseline?.let { latest.value - it.second }, daily)
    }
}
