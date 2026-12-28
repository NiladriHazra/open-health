package dev.watchtracker

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.agent.mealReviewAction
import dev.watchtracker.data.agent.mealReviewEntries
import dev.watchtracker.data.agent.reviewedMeal
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.food.FoodStore
import dev.watchtracker.data.food.Meal
import dev.watchtracker.data.food.Portion
import dev.watchtracker.domain.HrvAggregation
import dev.watchtracker.domain.NightWindow
import dev.watchtracker.domain.RestingHrMethod
import java.io.File
import java.nio.file.Files
import java.time.Instant
import org.json.JSONArray

/** Run alone, in a fresh instrumentation process. FoodStore shares an in-process StateFlow. */
object MealPersistenceCheck {
    @JvmStatic
    fun run(context: Context) {
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "review-").toFile()
        val prefName = folder.name + "-settings"
        val isolated = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = folder
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                check(name == "settings")
                return super.getSharedPreferences(prefName, mode)
            }
        }
        try {
            val settings = SettingsStore(isolated).settings()
            val expected = settings.copy(calculations = settings.calculations.copy(
                hrvAggregation = HrvAggregation.MEDIAN,
                hrvWindow = NightWindow.LAST_HOUR,
                restingMethod = RestingHrMethod.RECORDED,
                restingWindow = NightWindow.SESSION,
                oxygenWindow = NightWindow.SESSION,
                breathingWindow = NightWindow.LAST_HOUR,
                includeManualNights = false,
            ))
            SettingsStore(isolated).save(expected)
            check(isolated.getSharedPreferences("settings", 0).edit().commit())
            check(SettingsStore(isolated).settings() == expected)
            val rice = FoodEntry(id = "first", time = Instant.parse("2026-01-03T10:10:00Z"),
                meal = Meal.LUNCH, name = "Rice", portion = "2 bowls", kcal = 300.0)
            val source = listOf(rice, rice.copy(id = "second", name = "Dal", kcal = 120.0))
            val draft = checkNotNull(mealReviewEntries(mealReviewAction(source)))
            val store = FoodStore(isolated)
            val file = File(folder, "food_log.json")
            check(store.all().isEmpty() && !file.exists())
            val selected = reviewedMeal(draft, listOf(Portion.of(rice).copy(factor = .5), null))
            check(selected.single().kcal == 150.0)
            store.addReviewedMeal(draft, selected)
            FoodStore(isolated).addReviewedMeal(draft, selected)
            check(runCatching { store.addReviewedMeal(draft, draft) }.exceptionOrNull() is IllegalStateException)
            val saved = JSONArray(file.readText())
            check(saved.length() == 1 && FoodStore.decode(saved.getJSONObject(0)) == selected.single())
        } finally {
            context.deleteSharedPreferences(prefName)
            folder.deleteRecursively()
        }
    }
}
