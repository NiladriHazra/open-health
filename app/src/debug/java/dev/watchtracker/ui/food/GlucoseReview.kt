package dev.watchtracker.ui.food

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.Meal
import dev.watchtracker.domain.TimedValue
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.sin

/** Isolated fixtures. Health Connect, camera, catalog and AI actions stay disconnected. */
@Composable
internal fun GlucoseReview(route: String, close: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val date = remember(zone) { LocalDate.now(zone).minusDays(1) }
    val morning = date.atTime(8, 0).atZone(zone).toInstant()
    val tint = if (Palette.isDark) Color(0xFFB8AFFE) else Color(0xFF7560C7)
    Column(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Sample data", color = Palette.textSecondary)
        if (route.startsWith("cgm-patterns")) {
            MealPatternsReview(route, date, zone)
            return@Column
        }
        val coveragePreview = route in setOf("cgm-coverage", "cgm-overlap", "cgm-nodata", "cgm-nofood")
        val mealPreview = route in setOf("cgm-meal", "cgm-gaps", "cgm-overnight")
        if (coveragePreview || mealPreview || route in setOf("cgm-day", "cgm-log", "cgm-meals", "cgm-single",
                "cgm-events", "cgm-cluster", "cgm-contributors", "cgm-trends", "cgm-blank")) {
            val dinner = date.atTime(23, 20).atZone(zone).toInstant()
            val readings = remember(morning, route) {
                fun sample(start: java.time.Instant, i: Int) =
                    TimedValue(start.plusSeconds(300L * i), 5.0 + .3 * sin(i * .18) + .1 * sin(i * .32))
                when (route) {
                    "cgm-nodata", "cgm-blank" -> emptyList()
                    "cgm-single" -> listOf(TimedValue(morning.plusSeconds(23100L), 5.0))
                    "cgm-overnight" -> List(25) { sample(dinner, it) }
                    "cgm-gaps" -> listOf(48, 49, 50, 51, 65, 66, 71).map { sample(morning, it) }
                    "cgm-meals", "cgm-coverage" -> List(36) { sample(morning, it) }
                    "cgm-events" -> List(52) { sample(morning, it) }
                    "cgm-trends" -> listOf(96, 1, 52, 0, 72, 6, 23).flatMapIndexed { offset, size ->
                        val start = date.minusDays(offset.toLong()).atTime(8, 0).atZone(zone).toInstant()
                        List(size) { sample(start, it) }
                    }
                    else -> List(96) { sample(morning, it) }
                }
            }
            val foods = remember(morning, route) {
                val lunch = morning.plusSeconds(when (route) {
                    "cgm-single" -> 22020L
                    "cgm-overlap" -> 7200L
                    else -> 14400L
                })
                when (route) {
                    "cgm-nofood", "cgm-blank" -> emptyList()
                    "cgm-overnight" -> listOf(FoodEntry(time = dinner, meal = Meal.DINNER, name = "Soup", kcal = 170.0))
                    else -> buildList {
                        add(FoodEntry(time = morning.plusSeconds(1800), meal = Meal.BREAKFAST, name = "Toast",
                            kcal = 125.0, protein = 4.0, carbs = 22.0, fat = 2.0, fiber = 2.5))
                        add(FoodEntry(time = lunch, meal = Meal.LUNCH, name = "Rice bowl",
                            kcal = 285.0, protein = 8.0, carbs = 48.0, fat = 7.0, fiber = 3.0))
                        if (route == "cgm-cluster") add(FoodEntry(time = lunch.plusSeconds(300),
                            meal = Meal.SNACK, name = "Apple", kcal = 95.0))
                    }
                }
            }
            var log by rememberSaveable(route) { mutableStateOf(route == "cgm-log") }
            val displayMg = remember { mutableStateOf(route == "cgm-single") }
            var selectedDay by rememberSaveable(route) { mutableStateOf(date) }
            if (route == "cgm-contributors") DailyFoodSources(dailySources(foods), foods.size, date, initialExpanded = true)
            if (route == "cgm-trends") GlucoseTrends(date, zone, readings, displayMg) { selectedDay = it }
            GlucoseTimeline(selectedDay, zone, readings, foods, true, false, false, null, null,
                displayMg = displayMg, initialCoverage = coveragePreview, initialMeal = mealPreview,
                initialHistory = route == "cgm-events", onLog = { log = true })
            if (log) GlucoseMealSheet(date, close = { log = false }) { log = false }
        } else {
            val page = when (route) {
                "cgm-intro", "cgm-sensors" -> GlucosePage.SENSOR
                "cgm-source" -> GlucosePage.SOURCE
                "cgm-dexcom", "cgm-dexcom-offline", "cgm-dexcom-local", "cgm-dexcom-preview", "cgm-dexcom-unavailable",
                "cgm-dexcom-signed-out", "cgm-dexcom-browser", "cgm-dexcom-waiting", "cgm-dexcom-no-browser",
                "cgm-dexcom-missing", "cgm-dexcom-manage", "cgm-dexcom-expired", "cgm-dexcom-disabled",
                "cgm-dexcom-failed" -> GlucosePage.DEXCOM
                "cgm-share" -> GlucosePage.SHARE
                "cgm-instructions" -> GlucosePage.INSTRUCTIONS
                "cgm-access", "cgm-denied", "cgm-empty", "cgm-failed" -> GlucosePage.ACCESS
                else -> GlucosePage.MANAGE
            }
            GlucoseConnectionSheet(
                connection = GlucoseConnection(
                    allowed = route in setOf("cgm-manage", "cgm-empty", "cgm-failed"),
                    latest = if (route == "cgm-manage") "$date · 3:55 PM" else null,
                    refreshing = false, failed = route == "cgm-failed", declined = route == "cgm-denied",
                ),
                tint = tint, initialPage = page,
                initialSensor = if (page >= GlucosePage.SOURCE) "Dexcom G6" else null,
                dexcom = { artwork ->
                    val stage = when (route) {
                        "cgm-dexcom" -> DexcomStage.CHECK
                        "cgm-dexcom-local" -> DexcomStage.LOCAL_ONLY
                        "cgm-dexcom-signed-out" -> DexcomStage.SIGNED_OUT
                        "cgm-dexcom-unavailable" -> DexcomStage.UNAVAILABLE
                        "cgm-dexcom-browser" -> DexcomStage.READY
                        "cgm-dexcom-waiting" -> DexcomStage.WAITING
                        "cgm-dexcom-no-browser" -> DexcomStage.NO_BROWSER
                        "cgm-dexcom-missing" -> DexcomStage.MISSING
                        "cgm-dexcom-manage" -> DexcomStage.MANAGE
                        "cgm-dexcom-expired" -> DexcomStage.EXPIRED
                        "cgm-dexcom-disabled" -> DexcomStage.DISABLED
                        "cgm-dexcom-failed" -> DexcomStage.FAILED
                        "cgm-dexcom-preview" -> DexcomStage.CONNECTED
                        else -> DexcomStage.OFFLINE
                    }
                    DexcomPreviewContent(artwork, stage,
                        preview = if (stage == DexcomStage.CONNECTED) "Sample · 98 mg/dL · 10:15 AM" else null)
                },
                sensorReveal = if (route == "cgm-intro") remember { mutableStateOf(0f) } else null,
                close = close,
            )
        }
    }
}

/** A week of synthetic logs. The chooser stops at the selected action in this preview. */
@Composable
private fun MealPatternsReview(route: String, date: LocalDate, zone: ZoneId) {
    val reached = route.startsWith("cgm-patterns-reached")
    val entries = remember(route, date, zone) {
        if (route == "cgm-patterns-empty" || route == "cgm-patterns-start") emptyList<FoodEntry>() else buildList {
            // Earlier logs count toward the milestone, never toward this week's coverage.
            if (reached) for (offset in 17L downTo 7L) {
                add(FoodEntry(time = date.minusDays(offset).atTime(14, 0).atZone(zone).toInstant(),
                    meal = Meal.SNACK, name = "Peach", portion = "1 peach", kcal = 62.0))
            }
            for (offset in listOf(6L, 5L, 3L, 2L, 0L)) {
                val day = date.minusDays(offset)
                val time = day.atTime(8, 15).atZone(zone).toInstant()
                add(FoodEntry(time = time, meal = Meal.BREAKFAST, name = "Oatmeal", portion = "1 bowl",
                    kcal = 210.0, protein = 7.0, carbs = 34.0, fat = 5.0))
                if (offset == 2L || offset == 0L) add(FoodEntry(time = time, meal = Meal.BREAKFAST,
                    name = "Banana", portion = "1 medium", kcal = 104.0, carbs = 27.0))
                if (offset == 6L || offset == 0L) add(FoodEntry(time = day.atTime(12, 30).atZone(zone).toInstant(),
                    meal = Meal.LUNCH, name = "Rice bowl", portion = "1 serving", kcal = 310.0,
                    protein = 13.0, fat = 8.0, carbs = 45.0))
            }
        }
    }
    val readings = remember(route, entries) {
        when (route) {
            "cgm-patterns-sparse" -> listOf(TimedValue(entries.last().time.plusSeconds(2700), 5.1))
            "cgm-patterns-reached-blank" -> emptyList()
            else -> entries.filter { it.time.atZone(zone).toLocalDate() >= date.minusDays(6) }
                .distinctBy { it.time }.filterIndexed { i, _ -> i != 1 && i != 3 }.flatMap { item ->
                val latest = item.time.atZone(zone).toLocalDate() == date
                List(13) { i ->
                    val observed = if (latest) 5.2 + .7 * sin(i * .32) else 5.0 + .5 * sin(i * .25)
                    TimedValue(item.time.plusSeconds(i * 600L), observed)
                }
            }
        }
    }
    var selected by rememberSaveable(route) { mutableStateOf(date) }
    var logging by rememberSaveable(route) { mutableStateOf(false) }
    val today = entries.filter { it.time.atZone(zone).toLocalDate() == selected }
    val sources = dailySources(today)
    if (sources.isNotEmpty()) DailyFoodSources(sources, today.size, selected)
    val displayMg = rememberGlucoseUnit(preview = true)
    val start = if (selected != date) null else when (route) {
        "cgm-patterns-progress" -> MealHistoryView.PROGRESS
        "cgm-patterns-open", "cgm-patterns-empty", "cgm-patterns-sparse", "cgm-patterns-reached-open" -> MealHistoryView.WEEK
        "cgm-patterns-reached-compare" -> MealHistoryView.COMPARE
        else -> null
    }
    MealPatternsCard(selected, zone, entries, readings, onDay = { selected = it }, onLog = { logging = true },
        displayMg = displayMg.value, initialView = start)
    GlucoseTimeline(selected, zone, readings, today, true, false, false, null, null,
        displayMg = displayMg, onLog = { logging = true })
    if (logging) GlucoseMealSheet(selected, close = { logging = false }) { logging = false }
}
