package dev.watchtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import dev.watchtracker.ui.components.handoffAtomSplash
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.food.Ingredient
import dev.watchtracker.ui.food.Recipe
import dev.watchtracker.ui.food.RecipeEditor
import dev.watchtracker.ui.food.RecipeImportScreen
import dev.watchtracker.ui.food.RecipePreview
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.data.auth.GoogleAuthError
import dev.watchtracker.data.connectors.ConnectionProbe
import dev.watchtracker.data.connectors.DataKind
import dev.watchtracker.data.connectors.FlowStep
import dev.watchtracker.data.connectors.HealthConnectState
import dev.watchtracker.data.connectors.SetupFlow
import dev.watchtracker.data.connectors.WatchApp
import dev.watchtracker.domain.FocusArea
import dev.watchtracker.domain.FocusPriority
import dev.watchtracker.domain.GoalMetric
import dev.watchtracker.domain.Sex
import dev.watchtracker.domain.Units
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.connectors.WatchSetupContent
import dev.watchtracker.ui.connectors.WatchSetupState
import dev.watchtracker.ui.onboarding.IntroTour
import dev.watchtracker.ui.onboarding.ProfileOnboarding
import dev.watchtracker.ui.onboarding.ProfileComplete
import dev.watchtracker.ui.screens.BetaPlanSheet
import dev.watchtracker.ui.screens.BetaPlanStart
import dev.watchtracker.ui.screens.OnboardingScreen
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.theme.WatchTrackerTheme
import java.time.LocalDate

/**
 * adb shell am start -n dev.watchtracker/.OnboardingReviewActivity --es stage profile --es step BODY --ez dark true
 * Uses production layouts with local callbacks. Selecting sign-in advances to the sample profile.
 * Never opens Credential Manager, other apps or permission dialogs. No profile or device writes.
 */
class OnboardingReviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launchReady = handoffAtomSplash()
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", false)
        Palette.isDark = dark
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        val start = intent.getStringExtra("stage")?.lowercase() ?: "tour"
        val step = intent.getStringExtra("step")?.uppercase()
        val provider = WatchApp.entries.find { it.name == intent.getStringExtra("provider") } ?: WatchApp.SAMSUNG
        val page = intent.getIntExtra("page", 0).coerceIn(0, 8)
        val sample = UserProfile(
            name = "Alex", sex = Sex.FEMALE, birthDate = LocalDate.of(1995, 6, 12),
            heightCm = 168.0, weightKg = 65.0, goals = setOf(FocusArea.SLEEP, FocusArea.FITNESS),
            trackCycle = true, units = if (intent.getBooleanExtra("imperial", false)) Units.IMPERIAL else Units.METRIC,
        )
        setContent {
            WatchTrackerTheme {
                var stage by rememberSaveable { mutableStateOf(start) }
                var selected by rememberSaveable { mutableStateOf(provider) }
                val initialStep = step.takeIf { stage == start }
                val close = { finish() }
                when (stage) {
                    "launch-frames" -> androidx.compose.runtime.LaunchedEffect(dark) {
                        renderLaunchFrames(dark)
                        finish()
                    }
                    "launch" -> {
                        // Match MainActivity: compose the tour underneath before the splash fades.
                        var splash by rememberSaveable { mutableStateOf(true) }
                        var showTour by rememberSaveable { mutableStateOf(false) }
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Palette.background)) {
                            if (showTour) {
                                val advance = { stage = "profile" }
                                IntroTour(onFinish = advance, onGoogle = advance)
                            }
                            if (splash) dev.watchtracker.ui.components.SplashIntro(
                                launchReady = launchReady,
                                onShowApp = { showTour = true },
                                dark = dark,
                                onDone = { splash = false },
                            )
                        }
                    }
                    "visuals" -> Column(
                        Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()
                            .verticalScroll(rememberScrollState()).padding(18.dp),
                    ) {
                        dev.watchtracker.ui.screens.AgentMarkdown(
                            """
                            ## Your week in sleep
                            You slept **1½ hours longer** on Friday than on Monday.
                            ```chart
                            {"title":"Sleep this week","type":"line","unit":"h","labels":["Mon","Tue","Wed","Thu","Fri"],"values":[6.5,7,6.8,7.5,8]}
                            ```
                            Here’s a routine you can try tonight.
                            ```sketch
                            {"title":"Wind-down routine","alt":"Read, dim the lights, then sleep.","marks":[{"box":[6,48,84,50]},{"text":"Read","at":[48,73]},{"arrow":[94,73,116,73]},{"box":[120,48,96,50],"ink":"accent"},{"text":"Dim lights","at":[168,73]},{"arrow":[220,73,242,73]},{"oval":[246,48,84,50]},{"text":"Sleep","at":[288,73]}]}
                            ```
                            """.trimIndent(), false,
                        )
                    }
                    "food-icon" -> {
                        var food by remember { mutableStateOf(dev.watchtracker.data.food.FoodEntry(
                            name = "Caprese salad", kcal = 243.0,
                        )) }
                        dev.watchtracker.ui.food.FoodIconPicker(food, close) { key ->
                            food = food.copy(iconKey = key)
                            true
                        }
                    }
                    "macros" -> dev.watchtracker.ui.food.MacroGuide(listOf(90, 185, 70), close)
                    "recipe" -> SampleRecipe(step, close)
                    "account" -> dev.watchtracker.ui.screens.AccountDetails(
                        state = UiState(
                            account = dev.watchtracker.data.auth.GoogleAccount("sample", "alex@example.invalid", "Alex"),
                            settings = dev.watchtracker.domain.UserSettings(age = 31), profile = sample,
                        ),
                        close = close, edit = { stage = "profile" }, logout = close, delete = close, preview = true,
                    )
                    "update" -> dev.watchtracker.ui.screens.HealthAccessUpdateScreen(
                        if (step == "MULTIPLE") listOf("Skin temperature", "Blood oxygen", "Respiratory rate")
                        else listOf("Skin temperature"), review = close, skip = close)
                    "night" -> dev.watchtracker.ui.screens.FirstNightSheet(LocalDate.now(), UiState(phase = Phase.Ready), {}, close,
                        if (step == "ANSWERED") dev.watchtracker.ui.screens.nightQuestions.associateWith { true } else emptyMap())
                    "alerts" -> dev.watchtracker.notify.AlertIntroduction(close, close)
                    "privacy" -> {
                        IntroTour(onFinish = close, onGoogle = close, reviewPage = 8)
                        dev.watchtracker.ui.onboarding.DataUseSheet(DataUseTopic.entries.firstOrNull { it.name == step }, close)
                    }
                    "pricing" -> {
                        IntroTour(onFinish = close, onGoogle = close, reviewPage = 8)
                        BetaPlanSheet(onContinue = { stage = "profile" }, continueLabel = "Continue with Google",
                            initial = BetaPlanStart.entries.firstOrNull { it.name == step } ?: BetaPlanStart.OVERVIEW,
                            onDismiss = close)
                    }
                    "profile" -> ProfileOnboarding(
                        initial = sample.atProfileStep(initialStep),
                        preview = true,
                        previewStep = if (start == "account") "EDIT" else initialStep?.removeSuffix("_EMPTY")?.removeSuffix("_CHECKED"),
                        previewTargets = if (initialStep == "DONE") mapOf(
                            GoalMetric.SLEEP_HOURS to 8.0, GoalMetric.WORKOUTS_PER_WEEK to 3.0,
                        ) else emptyMap(),
                        onDone = { stage = if (start == "account") "account" else "complete" },
                        onClose = { if (start == "profile") finish() else stage = if (start == "account") "account" else "tour" },
                    )
                    "complete" -> ProfileComplete(autoAdvance = start != "complete") { stage = "source" }
                    "source" -> SourceReview(selected, initialStep, onConnect = {
                        selected = it
                        stage = "watch"
                    })
                    "watch" -> WatchReview(selected, initialStep, onClose = close)
                    else -> {
                        val advance = { stage = "profile" }
                        IntroTour(
                            onFinish = advance,
                            onGoogle = advance,
                            googleBusy = step == "BUSY",
                            addAccount = if (step == "NO_ACCOUNT") close else null,
                            googleMessage = when (step) {
                                "ERROR" -> GoogleAuthError.Network(null).userMessage
                                "NO_ACCOUNT" -> GoogleAuthError.NoAccount().userMessage
                                else -> null
                            },
                            reviewPage = page.takeIf { stage == "slides" },
                        )
                    }
                }
            }
        }
    }
}

private val sources = mapOf(
    WatchApp.SAMSUNG to DataSource.SAMSUNG_HEALTH,
    WatchApp.FITBIT to DataSource.FITBIT,
    WatchApp.GOOGLE_FIT to DataSource.GOOGLE_FIT,
    WatchApp.OTHER to DataSource.HEALTH_CONNECT,
)

private fun UserProfile.atProfileStep(step: String?): UserProfile = when (step) {
    "DONE" -> copy(priorities = setOf(FocusPriority.SLEEP_QUALITY, FocusPriority.CARDIO))
    "NAME_EMPTY" -> copy(name = "")
    "BIRTH_EMPTY" -> copy(birthDate = null)
    "EXTRA_FITNESS" -> copy(goals = setOf(FocusArea.WELLBEING, FocusArea.SLEEP, FocusArea.FITNESS))
    "EXTRA_FOCUS_CHECKED" -> copy(goals = setOf(FocusArea.WELLBEING, FocusArea.SLEEP))
    "FOCUS_EMPTY" -> copy(goals = emptySet())
    "FOCUS", "EXTRA_FOCUS" -> copy(goals = setOf(FocusArea.WELLBEING))
    "WELLBEING_BARRIERS_CHECKED" -> copy(goals = setOf(FocusArea.WELLBEING),
        priorities = setOf(FocusPriority.EATING_HABITS, FocusPriority.DAILY_ROUTINE))
    "SLEEP_PRIORITIES_CHECKED" -> copy(goals = setOf(FocusArea.SLEEP),
        priorities = setOf(FocusPriority.SLEEP_QUALITY, FocusPriority.FALL_ASLEEP))
    "FITNESS_PRIORITIES_CHECKED" -> copy(goals = setOf(FocusArea.FITNESS),
        priorities = setOf(FocusPriority.CARDIO))
    else -> this
}

@Composable
private fun SourceReview(provider: WatchApp, initialStep: String?, onConnect: (WatchApp) -> Unit) {
    var selected by rememberSaveable { mutableStateOf(sources.getValue(provider)) }
    var step by rememberSaveable { mutableStateOf(initialStep) }
    OnboardingScreen(
        phase = when (step) {
            "LOADING" -> Phase.Loading
            "INSTALL" -> Phase.NeedsHealthConnect(true)
            "MISSING" -> Phase.NeedsHealthConnect(false)
            "READY" -> Phase.Ready
            "ERROR" -> Phase.Error("Health Connect did not respond.")
            else -> Phase.NeedsPermission
        },
        source = selected,
        installedSources = setOf(sources.getValue(provider)),
        onSelectSource = { selected = it },
        onConnect = { onConnect(sources.entries.first { it.value == selected }.key) },
        onInstall = { step = "ACCESS" },
        onRetry = { step = "ACCESS" },
    )
}

@Composable
internal fun WatchReview(
    provider: WatchApp = WatchApp.SAMSUNG,
    initialStep: String? = null,
    onClose: () -> Unit,
) {
    var app by rememberSaveable { mutableStateOf(provider) }
    var screen by rememberSaveable { mutableStateOf(initialStep ?: "PICK") }
    var chosenOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    val steps = SetupFlow.stepsFor(app)
    val step = when (screen) {
        "SYNCING", "SYNC_FAILED" -> FlowStep.DONE
        "WAITING_SLOW", "READ_FAILED" -> FlowStep.WAITING
        "UPDATE" -> FlowStep.HEALTH_CONNECT
        "CHECK_FAILED" -> FlowStep.PICK
        else -> steps.firstOrNull { it.name == screen } ?: FlowStep.PICK
    }
    val state = remember(screen, app, chosenOrigin) {
        val now = System.currentTimeMillis()
        val pkg = sources.getValue(app).packages.firstOrNull() ?: chosenOrigin ?: SourcePolicy.GOOGLE_FIT
        val arrived = step == FlowStep.DONE
        val chooseOrigin = app == WatchApp.OTHER && step == FlowStep.SHARING
        val access = step > FlowStep.ACCESS
        val probe = ConnectionProbe(
            healthConnect = when {
                screen == "UPDATE" -> HealthConnectState.NEEDS_UPDATE
                step == FlowStep.HEALTH_CONNECT -> HealthConnectState.MISSING
                else -> HealthConnectState.READY
            },
            granted = if (access) 4 else 0,
            requestable = 4,
            coreGranted = access,
            sourceInstalled = step > FlowStep.SOURCE_APP,
            sourcePackages = if (chooseOrigin) emptySet() else setOf(pkg),
            recent = when {
                chooseOrigin -> mapOf(DataKind.STEPS to mapOf(SourcePolicy.SAMSUNG to 12, SourcePolicy.GOOGLE_FIT to 6))
                arrived -> mapOf(
                    DataKind.STEPS to mapOf(pkg to 24), DataKind.WORKOUTS to mapOf(pkg to 3),
                    DataKind.SLEEP to mapOf(pkg to 7), DataKind.HEART_RATE to mapOf(pkg to 1226),
                )
                else -> emptyMap()
            },
            readFailed = if (screen == "READ_FAILED") setOf(DataKind.SLEEP) else emptySet(),
            lastSync = if (arrived) now else 0,
            sourceLastSeen = if (arrived) now else 0,
        )
        WatchSetupState(
            app = app.takeUnless { step == FlowStep.PICK },
            suggested = app,
            origin = if (app == WatchApp.OTHER && arrived) pkg else null,
            probe = probe.takeUnless { step == FlowStep.PICK },
            watchConfirmed = step > FlowStep.WATCH,
            sharingVisited = step > FlowStep.SHARING,
            step = step,
            waitingSince = if (screen == "WAITING_SLOW") now - 90_000 else now,
            syncing = screen == "SYNCING",
            syncFailed = screen == "SYNC_FAILED",
            checkFailed = screen == "CHECK_FAILED",
        )
    }
    val back: () -> Unit = {
        if (step == FlowStep.PICK) onClose()
        else screen = steps.getOrNull(steps.indexOf(step) - 1)?.name ?: "PICK"
    }
    val next: () -> Unit = {
        screen = steps.getOrNull(steps.indexOf(step) + 1)?.name ?: "DONE"
    }
    BackHandler(onBack = back)
    WatchSetupContent(
        state = state,
        installedSources = setOf(sources.getValue(app)),
        onBack = back,
        onSkip = onClose,
        onPick = { app = it; chosenOrigin = null; screen = "HEALTH_CONNECT" },
        onDone = onClose,
        onAllow = next,
        onLeaving = { next() },
        onConfirmWatch = next,
        onChooseOrigin = { chosenOrigin = it; screen = "DONE" },
        onRetry = { screen = step.name },
    )
}

@Composable
private fun SampleRecipe(step: String?, close: () -> Unit) {
    val ai = remember { FoodAi(AiGatewayClient({ "" }, "")) }
    val sample = remember {
        val parts = listOf(
            Ingredient("Tomatoes", "2 large", FoodTotals(54.0, 3.0, 12.0, 0.0, 4.0, 8.0, 15.0), grams = 300.0),
            Ingredient("Mozzarella", "1 ball", FoodTotals(350.0, 28.0, 3.0, 25.0, 0.0, 0.0, 520.0), grams = 125.0),
            Ingredient("Basil", "8 leaves", FoodTotals(1.0, 0.1, 0.1, 0.0, 0.1, 0.0, 0.0), grams = 4.0),
            Ingredient("Olive oil", "2 tsp", FoodTotals(80.0, 0.0, 0.0, 9.0, 0.0, 0.0, 0.0), grams = 9.0),
        )
        RecipePreview(step, Recipe("Caprese salad", 2, parts),
            "Caprese salad · serves 2\n\n2 large tomatoes\n1 ball of mozzarella\n8 basil leaves\n2 tsp olive oil\n\nSlice and layer the tomatoes and cheese. Finish with basil and oil.")
    }
    var manual by remember { mutableStateOf(false) }
    androidx.compose.material3.Surface(color = Palette.background, modifier = Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()) {
        if (manual) RecipeEditor(null, emptyList(), { close() }, close, { manual = false })
        else RecipeImportScreen(ai, emptyList(), close, { manual = true }, { close() }, preview = sample)
    }
}
