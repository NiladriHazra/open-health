package dev.watchtracker.domain

/** Aggregates RMSSD records supplied by connected sources, never beat-to-beat intervals. */
enum class HrvAggregation { AVERAGE, MEDIAN }

enum class RestingHrMethod { AUTOMATIC, RECORDED, ESTIMATED }

/** Automatic preserves each metric's original sleep margins and missing-data rules. */
enum class NightWindow { AUTOMATIC, SESSION, LAST_HOUR }

/** A specific source never fills a missing night with another sensor's baseline. */
enum class TemperatureSource { AUTOMATIC, HEALTH_CONNECT, SAMSUNG_HEALTH, OPENWATCH }

/** Applies to daily energy charts only. Automatic retains each chart's existing default. */
enum class CaloriesDisplay { AUTOMATIC, ACTIVE, TOTAL }

data class CalculationPreferences(
    val hrvAggregation: HrvAggregation = HrvAggregation.AVERAGE,
    val hrvWindow: NightWindow = NightWindow.AUTOMATIC,
    val restingMethod: RestingHrMethod = RestingHrMethod.AUTOMATIC,
    val restingWindow: NightWindow = NightWindow.AUTOMATIC,
    val oxygenWindow: NightWindow = NightWindow.AUTOMATIC,
    val breathingWindow: NightWindow = NightWindow.AUTOMATIC,
    val includeManualNights: Boolean = true,
    val temperatureSource: TemperatureSource = TemperatureSource.AUTOMATIC,
    val caloriesDisplay: CaloriesDisplay = CaloriesDisplay.AUTOMATIC,
)
