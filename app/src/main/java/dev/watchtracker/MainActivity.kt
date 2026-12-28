package dev.watchtracker

import dev.watchtracker.ui.components.PushStack
import dev.watchtracker.ui.components.LocalGlassBackdrop
import dev.watchtracker.ui.components.LocalPageBackdrop
import dev.watchtracker.ui.components.LocalPageBackdropOwned
import dev.watchtracker.ui.components.ProvideBlurBackdrop
import dev.watchtracker.ui.components.dockSource
import dev.watchtracker.ui.components.recordGlassBackdrop
import dev.watchtracker.ui.components.rememberGlassBackdrop
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.outlined.Close
import dev.watchtracker.ui.components.handoffAtomSplash
import dev.watchtracker.ui.workout.WorkoutShortcut
import dev.watchtracker.ui.workout.ResumeBar
import dev.watchtracker.ui.workout.WorkoutViewModel
import dev.watchtracker.ui.workout.workoutBarInset
import dev.watchtracker.ui.components.QuickAction
import dev.watchtracker.ui.components.QuickAddSheet
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.CompositionLocalProvider
import dev.watchtracker.ui.components.GlidingNavBar
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.watchtracker.data.ThemeMode
import dev.watchtracker.domain.DayPhase
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.ui.components.BottomBar
import dev.watchtracker.ui.components.CalendarSheet
import dev.watchtracker.ui.components.NavItem
import dev.watchtracker.ui.screens.BreathingMode
import dev.watchtracker.ui.screens.BreathingScreen
import dev.watchtracker.ui.screens.CoachScreen
import dev.watchtracker.ui.screens.Detail
import dev.watchtracker.ui.screens.DetailScreen
import dev.watchtracker.ui.screens.HomeScreen
import dev.watchtracker.ui.screens.JournalScreen
import dev.watchtracker.ui.screens.OnboardingScreen
import dev.watchtracker.ui.screens.SettingsScreen
import dev.watchtracker.ui.screens.TrendsScreen
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.theme.WatchTrackerTheme

/** Nutrition's place among the tabs: its own dock tab after Profile (5). */
private const val FOOD_TAB = 6

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val requestPermissions = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) { granted -> viewModel.onPermissionsResult(granted) }

    // The result only covers the requested subset. Re-read all grants, including prior choices.
    private val reviewHealthReads = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract(),
    ) {
        viewModel.dismissHealthUpdate()
        viewModel.start()
    }

    private val glucoseAccessSettings = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.start() }

    private fun openGlucoseAccess() {
        val launched = HealthConnectSource.manageAppIntents(this, packageName).any { intent ->
            runCatching { glucoseAccessSettings.launch(intent) }.isSuccess
        }
        if (!launched) android.widget.Toast.makeText(this, "Open Health Connect to review blood glucose access.",
            android.widget.Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val launchReady = handoffAtomSplash()
        // The app is always dark, so always use light system-bar icons.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Cancellation at STOP also cancels pending retries and foreground reads.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                viewModel.syncWhileStarted()
            }
        }
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            // Remove attachment data on sign-out or consent withdrawal even when chat is closed.
            val coachFiles: dev.watchtracker.ui.screens.CoachFileSession = androidx.lifecycle.viewmodel.compose.viewModel()
            LaunchedEffect(state.account?.sub, state.ai.consent) {
                coachFiles.bind(state.account?.sub, state.ai.consent)
            }
            var firstNight by rememberSaveable(state.account?.sub) { mutableStateOf<java.time.LocalDate?>(null) }
            var setupSource by rememberSaveable { mutableStateOf<dev.watchtracker.data.DataSource?>(null) }
            LaunchedEffect(state.watchSetup) { if (!state.watchSetup) setupSource = null }
            val systemDark = isSystemInDarkTheme()
            // Re-check the time of day every minute so the sky and Auto theme follow the clock.
            val phase by produceState(DayPhase.at(java.time.LocalTime.now())) {
                while (true) {
                    value = DayPhase.at(java.time.LocalTime.now())
                    kotlinx.coroutines.delay(60_000)
                }
            }
            Palette.phase = phase
            val dark = when (state.themeMode) {
                ThemeMode.AUTO -> phase.dark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> systemDark
            }
            Palette.isDark = dark
            // System bar icons follow the theme: light icons on dark, dark icons on light.
            LaunchedEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                )
            }
            // Cold start only: rotations and restores skip it. The app itself is held back until
            // Atom has settled, so composing it can't stall the animation.
            var splash by rememberSaveable { mutableStateOf(true) }
            var appShown by rememberSaveable { mutableStateOf(false) }
            // A transient first-run acknowledgment. Restores and profile edits go straight through.
            var setupComplete by remember(state.account?.sub) { mutableStateOf(false) }
            val appVisible = !(splash && !appShown) &&
                !(!state.profileDone || (state.account == null && viewModel.googleSignInAvailable)) &&
                !setupComplete &&
                !(state.phase == Phase.Ready && !state.watchSetup && state.newHealthReads.isNotEmpty()) &&
                state.phase == Phase.Ready && state.days.isNotEmpty()
            CompositionLocalProvider(LocalPageBackdropOwned provides appVisible) {
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        if (splash && !appShown) {
                            // Nothing yet; the splash covers the screen.
                        } else if (!state.profileDone || (state.account == null && viewModel.googleSignInAvailable)) {
                            // Returning users already have a profile. Sign-in takes them straight back in.
                            dev.watchtracker.ui.onboarding.ProfileOnboarding(
                                returningUser = state.profileDone,
                                onDone = { profile ->
                                    val firstSetup = !state.profileDone
                                    if (firstSetup && profile.goals.any { it == dev.watchtracker.domain.FocusArea.SLEEP ||
                                            it == dev.watchtracker.domain.FocusArea.WELLBEING }) {
                                        firstNight = java.time.LocalDate.now()
                                    }
                                    viewModel.profileFinished(profile)
                                    setupComplete = firstSetup
                                },
                                googleSignIn = if (viewModel.googleSignInAvailable) ({ viewModel.signInWithGoogle(this@MainActivity) }) else null,
                            )
                        } else if (setupComplete) {
                            dev.watchtracker.ui.onboarding.ProfileComplete { setupComplete = false }
                        } else if (state.phase == Phase.Ready && !state.watchSetup && state.newHealthReads.isNotEmpty()) {
                            dev.watchtracker.ui.screens.HealthAccessUpdateScreen(
                                readings = state.newHealthReads.values,
                                review = { reviewHealthReads.launch(state.newHealthReads.keys.toSet()) },
                                skip = viewModel::dismissHealthUpdate,
                            )
                        } else if (state.phase == Phase.Ready && state.days.isNotEmpty()) {
                            val journalDate = firstNight?.takeIf { !state.watchSetup && !splash && it == java.time.LocalDate.now() }
                            App(state, setupSource, journalDate) {
                                if (journalDate != null) {
                                    dev.watchtracker.ui.screens.FirstNightSheet(journalDate, state, viewModel::saveJournal,
                                        close = { firstNight = null })
                                } else if (!state.watchSetup && !splash) dev.watchtracker.notify.AlertPermissionPrompt()
                            }
                        } else {
                            OnboardingScreen(
                                phase = state.phase,
                                source = state.dataSource,
                                onSelectSource = viewModel::selectDataSource,
                                onConnect = {
                                    if (state.watchSetup) setupSource = state.dataSource
                                    requestPermissions.launch(HealthConnectSource(this@MainActivity).requestablePermissions())
                                },
                                onInstall = { startActivity(HealthConnectSource.installIntent()) },
                                onRetry = viewModel::start,
                            )
                        }
                        if (splash) dev.watchtracker.ui.components.SplashIntro(
                            onShowApp = { appShown = true },
                            onDone = { splash = false },
                            dark = dark,
                            launchReady = launchReady,
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    /** Dock tabs: Home, Food, Fitness, Biology. Journal opens from the +, Atom and Profile from elsewhere. */
    private val dockTabs = listOf(0, FOOD_TAB, 3, 1)
    private val dockItems = listOf(
        NavItem("Home", Icons.Outlined.Home),
        NavItem("Food", Icons.Outlined.Restaurant),
        NavItem("Fitness", Icons.Outlined.FitnessCenter),
        NavItem("Biology", Icons.Outlined.FavoriteBorder),
    )

    private val tabs = listOf(
        NavItem("Home", Icons.Outlined.Home),
        NavItem("Trends", Icons.Outlined.FavoriteBorder),
        NavItem("Atom", Icons.Outlined.Groups, atom = true),
        NavItem("Workouts", Icons.Outlined.FitnessCenter),
        NavItem("Journal", Icons.Outlined.Menu),
        NavItem("Profile", Icons.Outlined.Person),
    )

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun App(
        state: UiState,
        setupSource: dev.watchtracker.data.DataSource?,
        checkInDate: java.time.LocalDate?,
        prompt: @Composable () -> Unit = {},
    ) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var reloadedAt by remember { mutableStateOf<java.time.Instant?>(null) }
        // A historical Home meal opens that day once. Dock, Atom and quick add still start today.
        var homeFoodDate by rememberSaveable { mutableStateOf<java.time.LocalDate?>(null) }
        var detail by rememberSaveable { mutableStateOf<Detail?>(null) }
        var friendsOpen by rememberSaveable { mutableStateOf(false) }
        var recordsOpen by rememberSaveable { mutableStateOf(false) }
        if (recordsOpen) dev.watchtracker.ui.screens.HealthRecordsSheet { recordsOpen = false }
        var shortcutAlarm by rememberSaveable { mutableStateOf(false) }
        if (shortcutAlarm) {
            dev.watchtracker.ui.alarm.SleepAlarmSheet(state.settings.bedtime, state.settings.sleepNeedHours) {
                shortcutAlarm = false
            }
        }
        var quickAdd by rememberSaveable { mutableStateOf(false) }
        var quickFood by rememberSaveable { mutableStateOf<dev.watchtracker.ui.components.QuickFoodAction?>(null) }
        var quickFoodFromHome by rememberSaveable { mutableStateOf(false) }
        // Notification and widget intents are consumed once, including warm starts.
        androidx.compose.runtime.DisposableEffect(Unit) {
            fun open(intent: android.content.Intent?) {
                val target = intent?.getStringExtra(dev.watchtracker.notify.AlertNotifier.EXTRA_OPEN) ?: return
                intent.removeExtra(dev.watchtracker.notify.AlertNotifier.EXTRA_OPEN)
                if (target == dev.watchtracker.ui.alarm.OPEN_SLEEP_ALARM) {
                    shortcutAlarm = true
                    return
                }
                if (target == dev.watchtracker.data.social.SocialNotifier.OPEN_FRIENDS) { detail = null; friendsOpen = true; return }
                val meal = dev.watchtracker.widget.mealShortcut(intent.component?.className, target)
                if (target == "NUTRITION" || meal != null) {
                    quickAdd = false
                    quickFoodFromHome = false
                    quickFood = meal
                    detail = null
                    homeFoodDate = java.time.LocalDate.now()
                    tab = FOOD_TAB
                    return
                }
                if (target.equals("ATOM", ignoreCase = true)) {
                    intent.getStringExtra(dev.watchtracker.data.agent.RoutineRunner.EXTRA_THREAD)?.let { viewModel.openThread(it) }
                    detail = null; tab = 2; return
                }
                Detail.entries.firstOrNull { it.name.equals(target, ignoreCase = true) }?.let { tab = 0; detail = it }
            }
            open(this@MainActivity.intent)
            val listener = androidx.core.util.Consumer<android.content.Intent> { open(it) }
            addOnNewIntentListener(listener)
            onDispose { removeOnNewIntentListener(listener) }
        }
        var breathing by rememberSaveable { mutableStateOf<BreathingMode?>(null) }
        var calendarOpen by rememberSaveable { mutableStateOf(false) }
        var connectorsOpen by rememberSaveable { mutableStateOf(false) }
        var lastTab by rememberSaveable { mutableIntStateOf(0) }
        // Back from any other tab returns Home before it leaves the app. Declared first, so every open page or sheet wins.
        androidx.activity.compose.BackHandler(enabled = tab != 0 && tab != 2) { tab = 0 }
        var loggingActivity by rememberSaveable { mutableStateOf(false) }
        val activeCoachFiles = androidx.lifecycle.viewmodel.compose.viewModel<dev.watchtracker.ui.screens.CoachFileSession>()
        var compactStart by activeCoachFiles.compactIndex(state.account?.sub, state.ai.threadId, state.ai.ready)
        var foodLogged by remember { mutableStateOf(false) }
        var workoutShortcut by rememberSaveable { mutableStateOf<WorkoutShortcut?>(null) }
        var workoutFull by remember { mutableStateOf(false) }
        // On cold launch, only load Fitness repositories if a saved workout exists.
        var workoutInProgress by rememberSaveable { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(workoutInProgress) {
            if (workoutInProgress == null) {
                val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    dev.watchtracker.ui.workout.liveWorkoutFile(this@MainActivity.application).isFile
                }
                if (workoutInProgress == null) workoutInProgress = saved
            }
        }
        val ongoing = if (workoutInProgress == true && (tab == 0 || quickAdd)) {
            androidx.lifecycle.viewmodel.compose.viewModel<WorkoutViewModel>().live.collectAsStateWithLifecycle().value
        } else null
        val openWorkout = {
            quickAdd = false
            workoutShortcut = WorkoutShortcut.RESUME
            tab = 3
        }
        var biologyFull by remember { mutableStateOf(false) }
        var editingSchedule by rememberSaveable { mutableStateOf(false) }
        var cycleOpen by rememberSaveable { mutableStateOf(false) }
        var editingProfile by rememberSaveable { mutableStateOf(false) }
        // Screens Atom opens for the user ("show me my sleep").
        LaunchedEffect(Unit) {
            viewModel.navigation.collect { screen ->
                compactStart = null
                when (screen) {
                    "NUTRITION" -> { detail = null; tab = FOOD_TAB }
                    "CYCLE" -> cycleOpen = true
                    "FRIENDS" -> friendsOpen = true
                    else -> Detail.entries.firstOrNull { it.name == screen }?.let { tab = 0; detail = it }
                }
            }
        }
        val openCalendar = { calendarOpen = true }
        val navHeight = 82.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val imeVisible = WindowInsets.isImeVisible
        val openCoach = { if (tab != 2) lastTab = tab; tab = 2 }
        var intelligence by rememberSaveable { mutableStateOf(false) }
        var memories by rememberSaveable { mutableStateOf(false) }
        val openDetail: (Detail) -> Unit = { detail = it }
        val tabsState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

        @Composable
        fun Chat(start: Int?) {
            CoachScreen(
                ai = state.ai,
                onSend = viewModel::sendToCoach,
                onStop = viewModel::stopReply,
                onNewChat = viewModel::newChat,
                onOpenChat = viewModel::openChat,
                onDeleteChat = viewModel::deleteChat,
                onConsent = { viewModel.setAiConsent(true) },
                onSaveKey = viewModel::setAiKey,
                onOpened = viewModel::onCoachOpened,
                onClose = { if (start == null) tab = lastTab else compactStart = null },
                compactStart = start,
                onExpand = { compactStart = null; openCoach() },
                buddyActions = viewModel,
                overview = state, ghostClient = viewModel.aiClient,
                sendFile = viewModel::sendAttachment,
                settings = { tab = 5 }, intelligence = { intelligence = true },
                records = { recordsOpen = true },
                // On Coach the tab bar moves to the top, so the composer owns the bottom.
            )
        }

        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            dev.watchtracker.ui.components.LocalEnsureDays provides viewModel::ensureDays,
            dev.watchtracker.ui.screens.LocalMealDecision provides
                (if (state.ai.ready && !state.ai.replying) viewModel::resolveMealReview else null),
        ) {
        // Recent downward travel, capped, so the dock folds going down and opens on a short scroll back up.
        var scrolled by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(tab) { scrolled = 0f }
        val scrollWatch = remember {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    scrolled = (scrolled - consumed.y).coerceIn(0f, 200f)
                    if (available.y > 0f) scrolled = 0f // pulled past the top
                    return androidx.compose.ui.geometry.Offset.Zero
                }
            }
        }
        val dockFolded by remember { androidx.compose.runtime.derivedStateOf { scrolled > 120f } }
        // Each tab and detail owns a separate handle so crossfades and pushes never fight over
        // one layer, while only the active screen attaches a recorder when settled.
        val tabBackdrops = List(7) { rememberGlassBackdrop(true) }
        val detailBackdrop = rememberGlassBackdrop(true)
        val activeTabBackdrop = tabBackdrops.getOrElse(tab) { tabBackdrops[5] }
        ProvideBlurBackdrop(if (detail != null) detailBackdrop else activeTabBackdrop) {
        Box(Modifier.fillMaxSize().nestedScroll(scrollWatch)) {
            val onAtom = tab == 2
            val navVisible = compactStart == null && detail == null && !onAtom && !(tab == 3 && workoutFull) && !(tab == 1 && biologyFull) && !connectorsOpen && !cycleOpen && !editingProfile && !state.watchSetup && !imeVisible && !friendsOpen
            PushStack(detail) { current ->
            if (current != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .recordGlassBackdrop(detailBackdrop)
                        .background(Palette.background),
                ) {
                    DetailScreen(
                        detail = current,
                        state = state,
                        onBack = { detail = null },
                        onSelectDate = viewModel::selectDate,
                        onWeekly = viewModel::loadWeeklySummary,
                        onOpenCoach = { detail = null; tab = 2 },
                        onBreathe = { breathing = it },
                        onOpenCalendar = openCalendar,
                        onEnsureDays = viewModel::ensureDays,
                        onSleepChanged = viewModel::refresh,
                    )
                }
            } else tabsState.SaveableStateProvider("tabs") {
            AnimatedContent(
                targetState = tab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "tab",
            ) { current ->
                val tabBackdrop = tabBackdrops.getOrElse(current) { tabBackdrops[5] }
                when (current) {
                    0 -> CompositionLocalProvider(LocalPageBackdrop provides tabBackdrop) {
                        HomeScreen(
                            state = state,
                            checkInDate = checkInDate,
                            onSelectDate = viewModel::selectDate,
                            onRefresh = viewModel::refresh,
                            onOpen = openDetail,
                            onOpenJournal = { tab = 4 },
                            onOpenCoach = openCoach,
                            onOpenProfile = { tab = 5 },
                            onPlan = viewModel::loadPlan,
                            onOpenCalendar = openCalendar,
                            bottomInset = navHeight + if (ongoing != null) workoutBarInset() else 0.dp,
                            onOpenCycle = { cycleOpen = true },
                            onOpenSetup = viewModel::openWatchSetup,
                            onSettingsChange = viewModel::updateSettings,
                            onOpenFood = { homeFoodDate = state.selectedDate; tab = FOOD_TAB },
                            onAskAtom = { text -> viewModel.openBuddy(dev.watchtracker.domain.buddy.Buddies.ATOM); lastTab = tab; tab = 2; viewModel.sendToCoach(text) },
                        )
                    }
                    2 -> CompositionLocalProvider(LocalPageBackdrop provides tabBackdrop) {
                        Chat(null)
                    }
                    else -> Box(Modifier.dockSource(tabBackdrop)) {
                        when (current) {
                            1 -> TrendsScreen(state, viewModel::selectDate, viewModel::ensureDays, navHeight, onOpenSetup = viewModel::openWatchSetup, onFullScreen = { biologyFull = it })
                            3 -> dev.watchtracker.ui.workout.WorkoutScreen(days = state.days, heartZones = state.settings.heartZones, subject = state.account?.sub, shortcut = workoutShortcut, onCloseShortcut = { workoutShortcut = null }, onLiveChange = { workoutInProgress = it }, bottomInset = navHeight, onFullScreen = { workoutFull = it }, recovery = state.days.lastOrNull { it.recovery != null && !it.date.isBefore(java.time.LocalDate.now().minusDays(1)) }?.recovery)
                            4 -> {
                                // The tracker is the journal; notes open from its title bar.
                                var notesOpen by rememberSaveable { mutableStateOf(false) }
                                Box(Modifier.fillMaxSize()) {
                                    if (notesOpen) {
                                        dev.watchtracker.ui.notes.NotesScreen(bottomInset = navHeight)
                                        dev.watchtracker.ui.components.Segmented(
                                            listOf("Journal", "Notes"),
                                            1,
                                            { if (it == 0) notesOpen = false },
                                            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 14.dp, end = 16.dp),
                                        )
                                        androidx.activity.compose.BackHandler { notesOpen = false }
                                    } else {
                                        JournalScreen(state, viewModel::saveJournal, navHeight, onOpenNotes = { notesOpen = true })
                                    }
                                }
                            }
                            FOOD_TAB -> {
                                val today = java.time.LocalDate.now()
                                val requestedDate = homeFoodDate
                                if (requestedDate != null) LaunchedEffect(requestedDate) { homeFoodDate = null }
                                dev.watchtracker.ui.food.NutritionScreen(
                                    state.days.firstOrNull { it.date == today }, state.profile, viewModel.aiClient,
                                    onClose = null,
                                    activity = state.raw?.activity?.get(today),
                                    bottomInset = navHeight,
                                    onAskAtom = { text -> viewModel.openBuddy(dev.watchtracker.domain.buddy.Buddies.ATOM); lastTab = tab; tab = 2; viewModel.sendToCoach(text) },
                                    dayFor = { d -> state.days.firstOrNull { it.date == d } },
                                    activityFor = { d -> state.raw?.activity?.get(d) },
                                    homeDate = requestedDate,
                                    quickAction = quickFood,
                                    consumeQuickAction = { quickFood = null },
                                    onQuickLog = { date ->
                                        val returnHome = quickFoodFromHome && tab == FOOD_TAB && state.days.any { it.date == date }
                                        quickFoodFromHome = false
                                        if (returnHome) {
                                            if (date != state.selectedDate) viewModel.selectDate(date)
                                            foodLogged = true
                                            tab = 0
                                        }
                                        returnHome
                                    },
                                    bloodGlucose = state.raw?.bloodGlucose.orEmpty(),
                                    glucoseAccess = "Blood glucose" !in state.missingTypes,
                                    openGlucoseSettings = ::openGlucoseAccess,
                                    refreshGlucose = viewModel::refresh,
                                    ensureGlucoseDays = viewModel::ensureDays,
                                    glucoseRefreshing = state.refreshing,
                                    glucoseSyncFailed = state.syncFailed,
                                )
                            }
                            else -> SettingsScreen(
                                state = state,
                                onSettingsChange = viewModel::updateSettings,
                                onOpenHealthConnect = { startActivity(HealthConnectSource.settingsIntent()) },
                                onSelectSource = viewModel::selectDataSource,
                                onAiConsent = viewModel::setAiConsent,
                                onSaveAiKey = viewModel::setAiKey,
                                onThemeMode = viewModel::setThemeMode,
                                onHistoryWindow = viewModel::setHistoryWindow,
                                onSync = viewModel::refresh,
                                onOpenConnectors = { connectorsOpen = true },
                                bottomInset = navHeight,
                                onEditProfile = { editingProfile = true },
                                onOpenCoach = openCoach,
                                onOpenIntelligence = { intelligence = true },
                                onSignOut = { viewModel.signOut(this@MainActivity) },
                                onDeleteCloud = { viewModel.deleteCloudAccount(this@MainActivity) },
                                onSaveProfile = viewModel::saveAccountProfile,
                                onReload = viewModel::reloadHealthData,
                                onReloaded = { checked -> reloadedAt = checked; tab = 0 },
                                onSignIn = if (viewModel.googleSignInAvailable) ({ lifecycleScope.launch { viewModel.signInWithGoogle(this@MainActivity) } }) else null,
                                onOpenBiology = { tab = 1 },
                            )
                        }
                    }
                }
            }
            }
            }

            if (foodLogged) {
                if (tab == 0 && detail == null) dev.watchtracker.ui.screens.FoodLoggedBanner { foodLogged = false }
                else LaunchedEffect(Unit) { foodLogged = false }
            }
            reloadedAt?.let { checked ->
                if (tab == 0 && detail == null) dev.watchtracker.ui.screens.ReloadBanner(checked) { reloadedAt = null }
                else LaunchedEffect(checked) { reloadedAt = null }
            }
            // Dock: Ask Atom above the tab pill and a + for quick logging. Atom itself
            // opens full screen with a close button, like a sheet.
            AnimatedVisibility(
                visible = navVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
            ) {
                Box {
                    CompositionLocalProvider(LocalGlassBackdrop provides activeTabBackdrop) {
                        dev.watchtracker.ui.components.Dock(
                            items = dockItems,
                            selected = dockTabs.indexOf(tab),
                            onSelect = { i -> tab = dockTabs[i]; detail = null },
                            onAsk = { lastTab = tab; tab = 2 },
                            onPlus = { quickAdd = true },
                            collapsed = dockFolded,
                            onExpand = { scrolled = 0f },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    if (tab == 0 && !quickAdd && ongoing != null) {
                        ResumeBar(ongoing, Modifier.align(Alignment.BottomCenter).padding(bottom = navHeight), openWorkout)
                    }
                }
            }
            compactStart?.let { start ->
                if (onAtom || detail != null || friendsOpen) LaunchedEffect(Unit) { compactStart = null }
                else Chat(start)
            }
            if (onAtom) androidx.activity.compose.BackHandler { tab = lastTab }
            if (intelligence) androidx.compose.runtime.key(state.account) {
                dev.watchtracker.ui.screens.AtomIntelligenceSheet(
                    ai = state.ai, actions = viewModel, onAiConsent = viewModel::setAiConsent,
                    onServerMemory = viewModel::setAtomServerMemory,
                    onClearData = { target ->
                        // A confirmed multi-step erase cannot continue into another profile.
                        check(!viewModel.state.value.deletingAccount && viewModel.state.value.account == state.account)
                        viewModel.clearAtomData(target)
                        if (target == AtomData.CHATS) activeCoachFiles.clearTranscripts()
                    },
                    onMemories = { memories = true }, onDismiss = { intelligence = false },
                )
                if (memories) {
                    val facts by viewModel.localMemories.collectAsStateWithLifecycle()
                    dev.watchtracker.ui.screens.AtomMemoriesSheet(facts, viewModel::replaceMemory) { memories = false }
                }
            }
            if (loggingActivity) {
                dev.watchtracker.ui.workout.ManualActivitySheet(onDismiss = { loggingActivity = false })
            }
            if (quickAdd) {
                QuickAddSheet(
                    cycle = state.profile.cycleEnabled,
                    onDismiss = { quickAdd = false },
                    onFood = { quickAdd = false; tab = FOOD_TAB },
                    onQuickFood = { action ->
                        quickAdd = false
                        quickFoodFromHome = tab == 0
                        if (quickFoodFromHome) homeFoodDate = state.selectedDate
                        quickFood = action
                        tab = FOOD_TAB
                    },
                    workout = { ongoing?.let { ResumeBar(it, onOpen = openWorkout) } },
                    onPick = { action ->
                        quickAdd = false
                        when (action) {
                            QuickAction.ACTIVITY -> loggingActivity = true
                            QuickAction.RECORDS -> recordsOpen = true
                            QuickAction.BREATHE -> breathing = BreathingMode.BOX
                            QuickAction.JOURNAL -> tab = 4
                            QuickAction.WORKOUT -> { workoutShortcut = null; tab = 3 }
                            QuickAction.GENERATE -> { workoutShortcut = WorkoutShortcut.GENERATE; tab = 3 }
                            QuickAction.TEMPLATES -> { workoutShortcut = WorkoutShortcut.TEMPLATES; tab = 3 }
                            QuickAction.PERIOD -> cycleOpen = true
                            QuickAction.ASK -> {
                                if (state.ai.ready && !state.ai.replying && state.ai.thread?.isGroup != true) {
                                    compactStart = state.ai.chat.count { !it.isError }
                                } else openCoach()
                            }
                            QuickAction.FRIENDS -> friendsOpen = true
                            QuickAction.SLEEP -> editingSchedule = true
                        }
                    },
                )
            }

            if (editingSchedule) {
                dev.watchtracker.ui.components.SleepScheduleSheet(state.settings, viewModel::updateSettings) { editingSchedule = false }
            }

            breathing?.let { mode -> OverlayBackdropHost { BreathingScreen(mode) { breathing = null } } }

            androidx.compose.animation.AnimatedVisibility(
                visible = connectorsOpen,
                enter = slideInHorizontally(tween(320)) { it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)),
            ) {
                OverlayBackdropHost {
                    dev.watchtracker.ui.connectors.ConnectorsScreen(onBack = {
                        connectorsOpen = false
                        viewModel.refresh()
                    })
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = friendsOpen,
                enter = slideInHorizontally(tween(320)) { it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)),
            ) {
                OverlayBackdropHost {
                    dev.watchtracker.ui.social.FriendsScreen(onClose = { friendsOpen = false }, signIn = if (viewModel.googleSignInAvailable) ({ viewModel.signInWithGoogle(this@MainActivity) }) else null)
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = cycleOpen,
                enter = slideInHorizontally(tween(320)) { it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)),
            ) {
                OverlayBackdropHost {
                    androidx.activity.compose.BackHandler { cycleOpen = false }
                    dev.watchtracker.ui.cycle.CycleScreen(onBack = { cycleOpen = false }, days = state.days)
                }
            }

            if (editingProfile) {
                OverlayBackdropHost {
                    androidx.activity.compose.BackHandler { editingProfile = false }
                    dev.watchtracker.ui.onboarding.ProfileOnboarding(
                        onDone = { viewModel.profileFinished(it); editingProfile = false },
                        initial = state.profile,
                        onClose = { editingProfile = false },
                    )
                }
            }

            if (state.watchSetup) {
                OverlayBackdropHost {
                    dev.watchtracker.ui.connectors.WatchSetupFlow(
                        onDone = viewModel::closeWatchSetup,
                        onSkip = viewModel::closeWatchSetup,
                        initialSource = setupSource,
                    )
                }
            }

            if (calendarOpen) {
                CalendarSheet(
                    days = state.days,
                    selected = state.selectedDate,
                    earliest = java.time.LocalDate.now().minusDays(maxOf(MainViewModel.MAX_DAYS, state.historyWindow.days) - 1L),
                    onSelect = viewModel::selectDate,
                    onDismiss = { calendarOpen = false },
                )
            }
            prompt()
        }
        }
        }
        }
    }

    @Composable
    private fun OverlayBackdropHost(content: @Composable () -> Unit) {
        val backdrop = rememberGlassBackdrop(true)
        ProvideBlurBackdrop(backdrop) {
            Box(Modifier.fillMaxSize().recordGlassBackdrop(backdrop).background(Palette.background)) {
                content()
            }
        }
    }
}
