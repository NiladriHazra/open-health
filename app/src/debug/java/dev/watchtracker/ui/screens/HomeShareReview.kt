package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.CalendarMetric
import dev.watchtracker.ui.components.CalendarSheet
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/** Static health fixtures. No profile, file, clipboard or device data is used. */
@Composable
internal fun HomeShareReview(route: String, close: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val days = remember(today, zone) {
        (66 downTo 0).map { i ->
            val date = today.minusDays(i.toLong())
            val wake = date.atTime(7, 15).atZone(zone).toInstant()
            val duration = Duration.ofMinutes(390L + i % 75)
            val sleep = SleepSummary(wake.minus(duration), wake, duration, duration.minusMinutes(10),
                Duration.ofHours(8), emptyMap(), emptyList(), .97, 74 + i * 13 % 25)
            DayMetrics(date, 58 + i * 7 % 40, null, 4.1 + i * 11 % 15, emptyList(), sleep, 62, false,
                64.0, 13.0, 98.0, 7421L, 460.0, 92, 145, emptyList(), emptyList(),
                stress = StressSummary(emptyList(), .45 + ((i * 7) % 23) / 10.0, emptyMap(), null))
        }
    }
    if (route.startsWith("calendar")) {
        CalendarSheet(days, if (route == "calendarpicked") today.minusDays(2) else today,
            days.first().date, { close() }, close, initialMetric = when (route) {
                "calendarstress", "calendarpicked" -> CalendarMetric.STRESS
                else -> CalendarMetric.STRAIN
            })
        return
    }
    val entry = remember(today, zone) {
        FoodEntry(time = today.atTime(12, 0).atZone(zone).toInstant(), name = "Sample meal",
            kcal = 1220.0, fat = 80.0, carbs = 74.0, protein = 51.0)
    }
    val cache = androidx.compose.ui.platform.LocalContext.current.cacheDir
    val vertical = route in setOf("sharevertical", "sharefields", "sharefiltered", "shareresult")
    val filtered = route in setOf("sharefiltered", "shareresult")
    CompositionLocalProvider(LocalTimelineSample provides listOf(entry)) {
        DayShareSheet(days.last(), ShareStart(
            tab = if (route == "shareoverview") "Overview" else "Nutrition",
            choices = ShareChoices(dark = vertical, vertical = vertical, hidden = if (filtered) setOf("Fat") else emptySet()),
            editing = route in setOf("sharecustom", "sharevertical", "sharefields", "sharefiltered"),
            lower = route == "sharefields" || route == "sharefiltered",
            sampleSave = if (route != "sharesaved") null else { bitmap ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val file = java.io.File.createTempFile("sample-share-", ".png", cache)
                    try {
                        file.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
                        check(file.length() > 0)
                    } finally { file.delete() }
                    Unit
                }
            },
        ), close)
    }
}
