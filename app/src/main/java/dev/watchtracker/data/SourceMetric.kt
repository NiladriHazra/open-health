package dev.watchtracker.data

import dev.watchtracker.BuildConfig
import dev.watchtracker.data.db.DailyActivityEntity
import dev.watchtracker.domain.SourceCategory

/** One independently selectable Health Connect stream. Names of point streams match PointKind. */
enum class SourceMetric(val label: String, val category: SourceCategory, val permission: String = label) {
    ACTIVE("Active energy", SourceCategory.ACTIVITY, "Active calories"),
    HEART("Heart rate", SourceCategory.HEART),
    HRV("Heart rate variability", SourceCategory.HEART, "HRV"),
    NUTRITION("Nutrition", SourceCategory.NUTRITION),
    TOTAL("Total energy", SourceCategory.ACTIVITY, "Total calories"),
    RHR("Resting heart rate", SourceCategory.HEART),
    SLEEP("Sleep", SourceCategory.SLEEP),
    STEPS("Steps", SourceCategory.ACTIVITY),
    WORKOUTS("Workouts", SourceCategory.WORKOUTS),
    VO2MAX("VO₂ max", SourceCategory.VITALS, "VO2 max"),
    DISTANCE("Distance", SourceCategory.ACTIVITY),
    FLOORS("Floors climbed", SourceCategory.ACTIVITY),
    ELEVATION("Elevation", SourceCategory.ACTIVITY),
    WATER("Water", SourceCategory.NUTRITION),
    SPO2("Blood oxygen", SourceCategory.VITALS),
    RESP("Respiratory rate", SourceCategory.VITALS),
    WEIGHT("Weight", SourceCategory.BODY),
    BODY_FAT("Body fat", SourceCategory.BODY),
    LEAN_MASS("Lean body mass", SourceCategory.BODY),
    BONE_MASS("Bone mass", SourceCategory.BODY),
    BODY_WATER("Body water", SourceCategory.BODY),
    BMR("Basal metabolic rate", SourceCategory.BODY),
    HEIGHT("Height", SourceCategory.BODY),
    SKIN_TEMP("Skin temperature", SourceCategory.VITALS),
    BLOOD_PRESSURE("Blood pressure", SourceCategory.VITALS),
    GLUCOSE("Blood glucose", SourceCategory.VITALS),
}

/** Keep existing cached copies out of both the source picker and daily nutrition totals. */
internal val DailyActivityEntity.hasExternalNutrition: Boolean
    get() = origin != BuildConfig.APPLICATION_ID &&
        (nutritionKcal != null || proteinG != null || carbsG != null || fatG != null)

internal fun sourceDatesOf(
    stamps: List<dev.watchtracker.data.db.SourceStamp>,
    totals: List<DailyActivityEntity>,
    measured: Set<Pair<Long, String>>,
    allowed: Set<String>,
    zone: java.time.ZoneId,
): Map<SourceMetric, Map<String, java.time.LocalDate>> {
    val dates = mutableMapOf<SourceMetric, MutableMap<String, java.time.LocalDate>>()
    fun seen(metric: SourceMetric, pkg: String, day: java.time.LocalDate) {
        if (metric.permission !in allowed || pkg.isBlank()) return
        val origins = dates.getOrPut(metric) { mutableMapOf() }
        if (origins[pkg]?.let { day <= it } != true) origins[pkg] = day
    }
    stamps.forEach { stamp ->
        val metric = SourceMetric.entries.find { it.name == stamp.stream } ?: return@forEach
        seen(metric, stamp.origin, java.time.Instant.ofEpochMilli(stamp.lastMs).atZone(zone).toLocalDate())
    }
    totals.forEach { row ->
        val day = java.time.LocalDate.ofEpochDay(row.epochDay)
        if (row.steps != null) seen(SourceMetric.STEPS, row.origin, day)
        if (row.activeKcal != null) seen(SourceMetric.ACTIVE, row.origin, day)
        if (row.totalKcal != null && (row.epochDay to row.origin) in measured) seen(SourceMetric.TOTAL, row.origin, day)
        if (row.distanceM != null) seen(SourceMetric.DISTANCE, row.origin, day)
        if (row.floors != null) seen(SourceMetric.FLOORS, row.origin, day)
        if (row.elevationM != null) seen(SourceMetric.ELEVATION, row.origin, day)
        if (row.hydrationL != null) seen(SourceMetric.WATER, row.origin, day)
        if (row.hasExternalNutrition) seen(SourceMetric.NUTRITION, row.origin, day)
    }
    return dates
}
