package dev.watchtracker.ui.onboarding

import androidx.activity.compose.BackHandler
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.ui.food.FoodTargets
import dev.watchtracker.ui.food.Macro
import dev.watchtracker.ui.food.nutritionScore
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import androidx.compose.runtime.saveable.rememberSaveable
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch

/** An optional detour. Browsing an example never advances setup or edits a goal. */
internal enum class FocusPreview(val area: FocusArea, val sky: Int, val title: String, val detail: String) {
    MEAL_SCAN(FocusArea.WELLBEING, R.drawable.bg_recovery, "Photograph a meal",
        "Check the suggested foods and portions before logging."),
    MEAL_REVIEW(FocusArea.WELLBEING, R.drawable.bg_recovery, "See what’s in a serving",
        "Change the portion to update the energy and nutrients."),
    HABITS(FocusArea.WELLBEING, R.drawable.bg_sky_evening, "Find your patterns",
        "Log a habit and compare it with your sleep over time."),
    READINESS(FocusArea.WELLBEING, R.drawable.bg_recovery, "Check your recovery",
        "See how your resting pulse and sleep compare with recent nights."),
    NIGHT(FocusArea.SLEEP, R.drawable.bg_sleep, "Read your night",
        "See time asleep and the stages your watch recorded."),
    WIND_DOWN_PREVIEW(FocusArea.SLEEP, R.drawable.bg_sky_night, "Explore your evenings",
        "Compare the time it takes to fall asleep with habits you record in Journal."),
    BEDTIME(FocusArea.SLEEP, R.drawable.bg_sky_night, "Plan your bedtime",
        "Set a wake time and work back from your sleep goal."),
    ROUTE(FocusArea.FITNESS, R.drawable.bg_sky_light, "Follow your run",
        "Compare pace and heart rate along a recorded route."),
    EFFORT(FocusArea.FITNESS, R.drawable.bg_strain, "See your effort",
        "Strain builds with time and intensity throughout the day."),
    LIFTS(FocusArea.FITNESS, R.drawable.bg_sky_noon, "Keep track of sets",
        "Log weights and reps, then check your last session before the next set.");

    val action get() = when (area) {
        FocusArea.SLEEP -> "Preview sleep tracking"
        FocusArea.FITNESS -> "Preview workouts"
        else -> "Preview nutrition and habits"
    }

    companion object {
        fun firstFor(area: FocusArea, choices: Set<FocusPriority>) = when {
            area == FocusArea.WELLBEING && FocusPriority.EATING_HABITS !in choices -> HABITS
            area == FocusArea.SLEEP && FocusPriority.FALL_ASLEEP in choices && FocusPriority.SLEEP_QUALITY !in choices -> WIND_DOWN_PREVIEW
            area == FocusArea.FITNESS && FocusPriority.STRENGTH in choices && FocusPriority.CARDIO !in choices -> LIFTS
            else -> entries.firstOrNull { it.area == area }
        }
    }
}

@Composable
internal fun FocusPreviewPager(start: FocusPreview, close: () -> Unit) {
    val pages = remember(start) { FocusPreview.entries.filter { it.area == start.area } }
    val pager = rememberPagerState(initialPage = pages.indexOf(start)) { pages.size }
    val scope = rememberCoroutineScope()
    val page = pager.currentPage
    val goBack: () -> Unit = {
        if (page == 0) close() else scope.launch { pager.animateScrollToPage(page - 1) }
    }
    BackHandler(onBack = goBack)
    val base = Palette.background
    val dark = Palette.isDark
    Box(Modifier.fillMaxSize().background(base), contentAlignment = Alignment.TopCenter) {
        Crossfade(pages[page].sky, animationSpec = tween(320), label = "Focus sky") { sky ->
            Image(painterResource(sky), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to base.copy(.97f), .14f to base.copy(.79f),
            .38f to base.copy(if (dark) .47f else .13f), .68f to base.copy(.94f), .88f to base,
        )).grain(.03f))
        Column(Modifier.widthIn(max = 540.dp).fillMaxSize().safeDrawingPadding().padding(vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(goBack) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
                }
                StepBars(pages.size, page, 1f, Modifier.weight(1f).padding(horizontal = 20.dp))
                GlassTextButton(close) { Text("Close") }
            }
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { index ->
                val item = pages[index]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text("Example · ${index + 1} of ${pages.size}", style = MaterialTheme.typography.labelLarge,
                        color = Palette.textPrimary, modifier = Modifier.background(Palette.surface, RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp))
                    Spacer(Modifier.height(24.dp))
                    PreviewArtwork(item, pager.settledPage == index)
                    Spacer(Modifier.height(36.dp))
                    Column(Modifier.fillMaxWidth().background(base.copy(.92f), RoundedCornerShape(24.dp)).padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(item.title, Modifier.semantics { heading() }, color = Palette.textPrimary, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.headlineSmall.copy(lineBreak = LineBreak.Heading))
                        Spacer(Modifier.height(8.dp))
                        Text(item.detail, color = Palette.textSecondary, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading))
                    }
                }
            }
            BigButton(if (page == pages.lastIndex) "Back to setup" else "Next", {
                if (page == pages.lastIndex) close() else scope.launch { pager.animateScrollToPage(page + 1) }
            }, Modifier.padding(horizontal = 20.dp), enabled = !pager.isScrollInProgress)
        }
    }
}

@Composable
private fun PreviewArtwork(item: FocusPreview, active: Boolean) {
    if (item == FocusPreview.MEAL_SCAN) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(CardThemes.recovery.fill).padding(18.dp)) {
            FoodTourArt(active)
        }
        return
    }
    if (item == FocusPreview.MEAL_REVIEW || item == FocusPreview.WIND_DOWN_PREVIEW) {
        Column(Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(24.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (item == FocusPreview.MEAL_REVIEW) {
                var count by rememberSaveable { mutableIntStateOf(1) }
                val toast = remember(count) {
                    FoodEntry(name = "Avocado toast with egg", kcal = 280.0 * count, protein = 10.0 * count,
                        carbs = 24.0 * count, fat = 16.0 * count)
                }
                val score = remember(toast) {
                    val example = FoodTargets(mapOf(Macro.PROTEIN to 110, Macro.CARBS to 230, Macro.FAT to 60))
                    nutritionScore(listOf(toast), example)?.value
                }
                if (score != null) dev.watchtracker.ui.components.RingScore(
                    score.toDouble(), score / 100f, Palette.accent, "Sample plan match",
                    Modifier.align(Alignment.CenterHorizontally), size = 106.dp,
                )
                Text("${toast.name} · ${toast.kcal.toInt()} kcal", style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary, modifier = Modifier.align(Alignment.CenterHorizontally))
                dev.watchtracker.ui.food.MacroSplit(toast.protein, toast.carbs, toast.fat)
                dev.watchtracker.ui.components.RubberSegment(listOf("1 serving", "2 servings"), count - 1, { count = it + 1 })
            } else {
                var second by rememberSaveable { mutableStateOf(false) }
                Text("Time to fall asleep", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(if (second) "18 min" else "11 min", style = MaterialTheme.typography.headlineLarge, color = Palette.textPrimary)
                Text(if (second) "Device in bed · Late meal" else "Read in bed · No late meal",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                dev.watchtracker.ui.components.RubberSegment(listOf("Monday", "Tuesday"), if (second) 1 else 0, { second = it == 1 })
            }
        }
        return
    }
    if (item == FocusPreview.BEDTIME) {
        val night = remember { dev.watchtracker.domain.Bedtime(java.time.LocalTime.of(22, 30),
            java.time.LocalTime.of(6, 30), java.time.Duration.ofHours(8), java.time.Duration.ZERO) }
        Column(Modifier.widthIn(max = 308.dp).clip(RoundedCornerShape(28.dp))
            .background(dev.watchtracker.ui.screens.SleepInk.surfaceHigh).padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            dev.watchtracker.ui.screens.SleepDial(night)
            Text("10:30 PM – 6:30 AM", Modifier.padding(vertical = 12.dp),
                color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium)
        }
        return
    }
    val dial = when (item) {
        FocusPreview.READINESS -> GuidePage.RECOVERY
        FocusPreview.EFFORT -> GuidePage.STRAIN
        else -> null
    }
    if (dial != null) {
        Column(Modifier.clip(RoundedCornerShape(28.dp)).background(Palette.surface.copy(.94f)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            ExampleDial(dial.colors, requireNotNull(dial.example))
        }
        return
    }
    val theme = when (item) {
        FocusPreview.HABITS -> CardThemes.goals
        FocusPreview.ROUTE -> CardThemes.stress
        else -> CardThemes.strain
    }
    when (item) {
        FocusPreview.NIGHT -> SleepArt(active)
        else -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(theme.fill).padding(14.dp)) {
            when (item) {
                FocusPreview.HABITS -> NotesArt(theme, active)
                FocusPreview.ROUTE -> TrainArt(theme, active)
                FocusPreview.LIFTS -> StrengthArt(theme, active)
                else -> Unit
            }
        }
    }
}
