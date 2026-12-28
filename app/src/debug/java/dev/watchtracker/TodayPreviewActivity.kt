package dev.watchtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.watchtracker.domain.buddy.withoutChatHistory
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.saveable.rememberSaveable
import dev.watchtracker.data.food.FoodEntry
import dev.watchtracker.data.journal.EnergyCheckIn
import dev.watchtracker.data.journal.EnergyJournal
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.food.MealCard
import dev.watchtracker.ui.food.QuickFoodReview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.ui.workout.ResumeBar
import dev.watchtracker.ui.workout.WorkoutShortcut
import dev.watchtracker.ui.workout.WorkoutViewModel
import dev.watchtracker.ui.workout.reviewFullBody
import dev.watchtracker.ui.workout.workoutBarInset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.PushStack
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.screens.*
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.theme.WatchTrackerTheme
import java.time.*
import kotlin.math.sin

/** Debug review of the actual composables. Never writes generated samples to Health Connect or the cache. */
class TodayPreviewActivity : ComponentActivity() {
    @OptIn(ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val lightBars = !intent.getBooleanExtra("dark", false)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightBars && !intent.hasExtra("reviewSleepFlow")
            isAppearanceLightNavigationBars = lightBars
        }
        setContent {
            val reviewCycle = intent.getStringExtra("reviewCycle")
            val barcode = intent.getBooleanExtra("barcode", false)
            val alcohol = intent.getBooleanExtra("alcoholOptions", false)
            val mood = intent.getStringExtra("reviewMood")
            val targets = intent.getStringExtra("reviewGoals")
            val food = intent.getStringExtra("reviewFood")
            val workout = intent.getStringExtra("reviewWorkout")
            val tags = intent.getStringExtra("reviewTags")
            val intake = intent.getStringExtra("reviewIntake")
            val builder = intent.getStringExtra("reviewBuilder")
            if (intent.getBooleanExtra("reviewLoaders", false)) {
                Palette.isDark = !lightBars
                WatchTrackerTheme { Box(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()) { LoadersReview() } }
                return@setContent
            }
            if (tags != null || intake != null || builder != null || food != null || workout != null || reviewCycle != null || barcode || alcohol || mood != null || targets != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    // Workout screens place themselves around the system bars, as they do in the app.
                    Box(Modifier.fillMaxSize().background(Palette.background).then(if (workout == null) Modifier.safeDrawingPadding() else Modifier)) {
                        if (tags != null) TagsReview(tags) { finish() }
                        else if (intake != null) IntakeReview(intake) { finish() }
                        else if (builder != null) dev.watchtracker.ui.workout.TemplateBuilderReview(builder) { finish() }
                        else if (food == "food-photos") dev.watchtracker.ui.food.MealPhotoReview { finish() }
                        else if (food?.startsWith("food-goal-") == true) dev.watchtracker.ui.food.NutrientFlowReview(food) { finish() }
                        else if (food?.startsWith("food-detail-") == true) dev.watchtracker.ui.food.NutritionDetailReview(food) { finish() }
                        else if (food?.startsWith("food-catalog-") == true) dev.watchtracker.ui.food.CatalogReview(food) { finish() }
                        else if (food?.startsWith("food-estimate-") == true) dev.watchtracker.ui.food.NutritionEstimateReview(food) { finish() }
                        else if (food?.startsWith("food-plan-") == true) dev.watchtracker.ui.food.NutritionPlanReview(food) { finish() }
                        else if (food != null) dev.watchtracker.ui.food.FoodFlowReview(food) { finish() }
                        else if (workout?.startsWith("detail-") == true) dev.watchtracker.ui.workout.WorkoutDetailsReview(workout.removePrefix("detail-")) { finish() }
                        else if (workout != null) dev.watchtracker.ui.workout.WorkoutReview(workout) { finish() }
                        else if (mood != null) MoodReview(mood) { finish() }
                        else if (targets != null) dev.watchtracker.ui.food.GoalReview(withTargets = targets == "set", close = { finish() })
                        else if (alcohol) DrinkSettings(dev.watchtracker.data.journal.Intake.ALCOHOL, DrinkOptions(1.0), { finish() }, { finish() })
                        else if (reviewCycle != null) dev.watchtracker.ui.cycle.CycleReview(reviewCycle) { finish() }
                        else dev.watchtracker.ui.food.BarcodeEntrySheet("", false, { finish() }, { finish() }, { finish() })
                    }
                }
                return@setContent
            }
            val catalog = intent.getStringExtra("catalog")
            if (catalog != null) {
                Palette.isDark = intent.getBooleanExtra("dark", false)
                val items = remember {
                    listOf(
                        FoodEntry(name = "Plain yogurt", portion = "1 cup", kcal = 140.0, protein = 10.0,
                            additionalNutrients = mapOf(dev.watchtracker.data.food.Nutrient.CALCIUM to 220.0)),
                        FoodEntry(name = "Strawberries", portion = "100 g", kcal = 32.0, fiber = 2.0),
                        FoodEntry(name = "Rolled oats", portion = "40 g", kcal = 150.0, fiber = 4.0),
                    )
                }
                var logged by remember { mutableStateOf(if (catalog == "facts") items else emptyList()) }
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding()) {
                        Text("Sample data", Modifier.padding(16.dp), color = Palette.textSecondary)
                        if (logged.isEmpty()) dev.watchtracker.ui.food.FoodSearchSheet(items, LocalDate.now(), { finish() }) { foods, _ ->
                            logged = foods
                        } else dev.watchtracker.ui.food.NutritionLabel("Sample meal", logged) { finish() }
                    }
                }
                return@setContent
            }
            val sourceReview = intent.getStringExtra("reviewSource")
            val templateReview = intent.getStringExtra("reviewTemplate")
            val records = intent.getStringExtra("reviewRecords")
            val fitness = intent.getStringExtra("reviewFitness")
            val activityReview = intent.getStringExtra("reviewActivity")
            val sleepSettings = intent.getStringExtra("reviewSleepSettings")
            if (records != null || fitness != null || activityReview != null || sleepSettings != null ||
                sourceReview != null || templateReview != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        if (templateReview != null) dev.watchtracker.ui.workout.TemplateOptionsReview(templateReview) { finish() }
                        else if (sourceReview != null) dev.watchtracker.ui.connectors.SourceReview(sourceReview) { finish() }
                        else if (activityReview != null) ActivityFlowReview(activityReview) { finish() }
                        else if (sleepSettings != null) dev.watchtracker.ui.alarm.SleepSettingsReview(sleepSettings) { finish() }
                        else if (records != null) RecordsReview(records) { finish() }
                        else if (fitness != null) dev.watchtracker.ui.workout.FitnessReview(fitness) { finish() }
                    }
                }
                return@setContent
            }
            val glucose = intent.getStringExtra("glucose")
            if (glucose != null) {
                Palette.isDark = intent.getBooleanExtra("dark", false)
                WatchTrackerTheme {
                    if (glucose.startsWith("cgm-")) {
                        dev.watchtracker.ui.food.GlucoseReview(glucose) { finish() }
                        return@WatchTrackerTheme
                    }
                    val zone = ZoneId.systemDefault()
                    val date = LocalDate.now(zone).minusDays(1)
                    val morning = date.atTime(8, 0).atZone(zone).toInstant()
                    val readings = if (glucose == "readings") List(96) { i ->
                        TimedValue(morning.plusSeconds(300L * i), 5.0 + .4 * sin(i * .25))
                    } else emptyList()
                    LazyColumn(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(horizontal = 18.dp),
                        contentPadding = PaddingValues(vertical = 32.dp)) {
                        item {
                            Text("Sample data", Modifier.padding(bottom = 12.dp), color = Palette.textSecondary)
                            dev.watchtracker.ui.food.GlucoseTimeline(date, zone, readings,
                                listOf(FoodEntry(time = morning.plusSeconds(14400L), meal = Meal.LUNCH, name = "Rice bowl", kcal = 285.0)),
                                allowed = glucose != "setup", refreshing = false, failed = glucose == "failed",
                                settings = null, refresh = null)
                        }
                    }
                }
                return@setContent
            }
            val loaded by produceState<UiState?>(null) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { sampleState() }
            }
            val sample = loaded ?: return@setContent
            val biology = intent.getStringExtra("reviewBiology")
            val share = intent.getStringExtra("reviewShare")
            val transfer = intent.getStringExtra("reviewTransfer")
            if (biology != null || share != null || transfer != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        if (biology != null) BiologyReview(sample, biology) { finish() }
                        else if (share != null) HomeShareReview(share) { finish() }
                        else if (transfer != null) dev.watchtracker.ui.workout.TransferReview(transfer) { finish() }
                    }
                }
                return@setContent
            }
            val metricRoute = intent.getStringExtra("reviewMetric")
            val homeRoute = intent.getStringExtra("reviewHomeLayout")
            val homeLayout = homeRoute?.takeUnless { it == "homefoodquick" }
            val startQuick = homeRoute == "homefoodquick" || intent.getBooleanExtra("quick", false)
            val atomSetup = intent.getStringExtra("reviewAtomSetup")
            val support = intent.getStringExtra("reviewSupport")
            val mealDetail = intent.getStringExtra("reviewMeal")
            if (support != null || mealDetail != null || homeLayout != null || atomSetup != null || metricRoute != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        if (metricRoute != null && metricRoute.startsWith("energy")) {
                            val fixture = remember(sample, metricRoute) {
                                if (metricRoute == "energy") sample else energyExample(sample, metricRoute)
                            }
                            val journal = remember(fixture, metricRoute) {
                                val day = fixture.selectedDate
                                val zone = requireNotNull(fixture.raw).zone
                                fun point(date: LocalDate, hour: Int, minute: Int, level: Int) =
                                    EnergyCheckIn(date.atTime(hour, minute).atZone(zone).toInstant(), level)
                                mutableStateOf(if (metricRoute == "energylogged") EnergyJournal(listOf(
                                    point(day.minusDays(1), 23, 15, 2), point(day, 7, 10, 4),
                                    point(day, 8, 5, 5), point(day, 9, 20, 4), point(day, 12, 50, 2),
                                    point(day, 14, 0, 4), point(day, 16, 50, 3), point(day, 18, 5, 3),
                                    point(day, 21, 35, 2),
                                )) else EnergyJournal())
                            }
                            CompositionLocalProvider(LocalEnergyPreview provides journal) {
                                MetricFlowsReview(fixture, "energy") { finish() }
                            }
                        } else if (metricRoute != null) MetricFlowsReview(sample, metricRoute) { finish() }
                        else if (homeLayout != null) HomeLayoutReview(sample, homeLayout) { finish() }
                        else if (atomSetup != null) AtomSetupReview(atomSetup) { finish() }
                        else if (support != null) SupportReview(support) { finish() }
                        else if (mealDetail != null) dev.watchtracker.ui.food.MealDetailReview(mealDetail) { finish() }
                    }
                }
                return@setContent
            }
            val settingsReview = intent.getStringExtra("reviewSettings")
            if (settingsReview != null) {
                Palette.isDark = !lightBars
                SettingsReview(sample, settingsReview) { finish() }
                return@setContent
            }
            val sleepFlow = intent.getStringExtra("reviewSleepFlow")
            if (sleepFlow != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        SleepFlowReview(sleepFlow) { finish() }
                    }
                }
                return@setContent
            }
            val checkIn = intent.getStringExtra("reviewCheckIn")
            if (checkIn != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        dev.watchtracker.ui.buddies.CheckInReview(checkIn) { finish() }
                    }
                }
                return@setContent
            }
            val sleepSection = intent.getStringExtra("reviewNight")
            if (sleepSection != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        CompositionLocalProvider(LocalSleepLog provides remember { PreviewSleepLog() }) {
                            NightReview(sample, sleepSection) { finish() }
                        }
                    }
                }
                return@setContent
            }
            val guidePage = intent.getIntExtra("reviewAge", -1)
            if (guidePage in 0..4) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    dev.watchtracker.ui.screens.BioAgeGuide(requireNotNull(sample.bioReport), guidePage) { finish() }
                }
                return@setContent
            }
            val confidence = intent.getStringExtra("reviewConfidence")
            if (confidence != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    Box(Modifier.fillMaxSize().background(Palette.background)) {
                        ConfidenceSheet(requireNotNull(sample.bioReport), onLabs = { finish() },
                            initialInfo = confidence == "info") { finish() }
                    }
                }
                return@setContent
            }
            val section = intent.getStringExtra("bodyReview")
            if (section != null) {
                Palette.isDark = !lightBars
                WatchTrackerTheme {
                    LazyColumn(Modifier.fillMaxSize().background(Palette.background).safeDrawingPadding().padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(vertical = 22.dp)) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Your body", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                                BodySection(sample, { finish() }, initialMap = section == "map")
                                Text("Sample data", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                            }
                        }
                    }
                }
                return@setContent
            }
            var date by rememberSaveable { mutableStateOf(if (intent.getBooleanExtra("pastDay", false)) sample.selectedDate.minusDays(1) else sample.selectedDate) }
            // Store photographs: the real Food tab, with a day of sample meals in this emulator's own diary.
            if (intent.getBooleanExtra("seedMeals", false)) remember {
                val store = dev.watchtracker.data.food.FoodStore(this@TodayPreviewActivity)
                // Never touch a diary that already has something in it.
                if (store.all().isNotEmpty()) return@remember
                fun at(h: Int, m: Int) = LocalDate.now().atTime(h, m).atZone(ZoneId.systemDefault()).toInstant()
                fun eat(h: Int, m: Int, meal: dev.watchtracker.data.food.Meal, name: String, kcal: Int, p: Int, c: Int, f: Int, fiber: Int, sodium: Int) =
                    store.add(dev.watchtracker.data.food.FoodEntry(time = at(h, m), meal = meal, name = name, kcal = kcal.toDouble(), protein = p.toDouble(),
                        carbs = c.toDouble(), fat = f.toDouble(), fiber = fiber.toDouble(), sugar = 4.0, sodiumMg = sodium.toDouble()))
                eat(8, 10, dev.watchtracker.data.food.Meal.BREAKFAST, "Avocado toast", 285, 8, 33, 14, 7, 320)
                eat(8, 15, dev.watchtracker.data.food.Meal.BREAKFAST, "Yogurt", 81, 5, 12, 2, 0, 60)
                eat(13, 15, dev.watchtracker.data.food.Meal.LUNCH, "Chicken curry", 242, 13, 12, 13, 3, 540)
                eat(13, 16, dev.watchtracker.data.food.Meal.LUNCH, "Rice", 233, 3, 54, 1, 1, 4)
            }
            val timelineSample = remember {
                if (!intent.getBooleanExtra("sampleMeals", false)) {
                    if (startQuick) emptyList<FoodEntry>() else null
                } else {
                    val fixtureDate = if (intent.getBooleanExtra("pastDay", false)) sample.selectedDate.minusDays(1) else sample.selectedDate
                    val lunch = fixtureDate.atTime(13, 15).atZone(ZoneId.systemDefault()).toInstant()
                    listOf("Rice bowl" to 285.0, "Chicken curry" to 242.0, "Cucumber salad" to 64.0,
                        "Yogurt" to 81.0, "Coffee" to 15.0).mapIndexed { i, item ->
                        dev.watchtracker.data.food.FoodEntry(time = lunch.plusSeconds(if (i < 4) i.toLong() else -7200L),
                            meal = if (i < 4) dev.watchtracker.data.food.Meal.LUNCH else dev.watchtracker.data.food.Meal.SNACK,
                            name = item.first, kcal = item.second)
                    }
                }
            }
            var dark by remember { mutableStateOf(intent.getBooleanExtra("dark", false)) }
            var tab by rememberSaveable { mutableIntStateOf(intent.getIntExtra("tab", 0)) }
            var detail by remember { mutableStateOf(Detail.entries.find { it.name == intent.getStringExtra("detail") }) }
            var calendar by remember { mutableStateOf(false) }
            var setup by remember { mutableStateOf(intent.getBooleanExtra("setup", false)) }
            var journal by remember {
                mutableStateOf((1L..14L).map { offset ->
                    JournalEntry(sample.selectedDate.minusDays(offset), Behavior.entries.take(7).associateWith { (it.ordinal + offset) % 3L == 0L })
                })
            }
            var schedule by remember { mutableStateOf(sample.settings) }
            var profile by remember { mutableStateOf(sample.profile) }
            var editProfile by remember { mutableStateOf(false) }
            var tour by remember { mutableStateOf(intent.getBooleanExtra("tour", false)) }
            var notes by remember { mutableStateOf(false) }
            val previewSleep = remember { PreviewSleepLog() }
            val previewAlarm = remember { mutableStateOf(dev.watchtracker.data.alarm.AlarmSettings()) }
            val edited = remember(sample, previewSleep.entries(), schedule) {
                val input = sample.raw ?: return@remember sample
                if (previewSleep.entries().isEmpty()) return@remember sample
                val raw = input.copy(sleep = ManualSleep.merge(input.sleep, previewSleep.entries(), input.zone, Instant.now()))
                val days = Scoring.buildDays(raw, schedule, sample.selectedDate, sample.days.size)
                sample.copy(raw = raw, days = days, energy = EnergyModel.forDay(days, sample.selectedDate, raw.zone))
            }
            val state = edited.copy(selectedDate = date, journal = journal, settings = schedule, profile = profile,
                themeMode = if (dark) dev.watchtracker.data.ThemeMode.DARK else dev.watchtracker.data.ThemeMode.LIGHT)
            var loggingActivity by remember { mutableStateOf(intent.getBooleanExtra("manualActivity", false)) }
            var quick by rememberSaveable { mutableStateOf(startQuick) }
            var quickFood by remember { mutableStateOf<QuickFoodAction?>(null) }
            var sampleNutrition by rememberSaveable { mutableStateOf(false) }
            fun openFoodShortcut(action: QuickFoodAction?) {
                quick = false
                sampleNutrition = true
                quickFood = action
                tab = 1
            }
            var sleep by remember { mutableStateOf(false) }
            var friends by remember { mutableStateOf(false) }
            var recordsOpen by remember { mutableStateOf(false) }
            val atomReview = intent.getStringExtra("reviewAtom")
            var coach by remember { mutableStateOf(intent.getBooleanExtra("coach",false) || atomReview in conversationCases || atomReview in setOf("FRIEND","GUARDIAN","WELCOME","THREAD","GHOST")) }
            val sidebar = intent.getBooleanExtra("sidebar", false)
            val buddies = remember {
                PreviewBuddies().apply {
                    if (atomReview == "FRIEND") members = members.map { member ->
                        if (member.id == dev.watchtracker.domain.buddy.Buddies.ATOM)
                            member.copy(personality = member.personality.copy(persona = dev.watchtracker.domain.buddy.BuddyPersona.FRIEND))
                        else member
                    }
                    if (atomReview != null && atomReview in conversationCases) chats[current] = conversationSample(atomReview, state)
                    if (atomReview in setOf("THREAD", "ADVANCED", "DATA", "DATA_BUSY")) chats[current] = listOf(
                        ChatMessage(true, "What can I do to sleep better?"),
                        ChatMessage(false, "**Start with your evening routine**\n\n- Choose a regular bedtime.\n- Give yourself time to wind down.\n\nWould you like a reminder?"))
                    if (sidebar) {
                        val at = System.currentTimeMillis()
                        members = members.mapIndexed { i, member ->
                            if (i % 2 == 0) member.copy(routines = listOf(dev.watchtracker.domain.buddy.Routine(
                                "demo-$i", LocalTime.of(9, 0), task = "Review my sleep",
                            ))) else member
                        }
                        threads = threads.mapIndexed { i, thread ->
                            chats[thread.id] = listOf(if (i % 2 == 0) ChatMessage(false, "Your sleep check-in is ready.")
                                else ChatMessage(true, "Plan a short run for tomorrow."))
                            thread.copy(updatedAt = at - (i + 1L) * 3600000L)
                        }
                    }
                    if (atomReview != null) seedHistory(atomReview)
                }
            }
            val reviewData = atomReview in setOf("DATA", "DATA_BUSY")
            val reviewAdvanced = reviewData || atomReview == "ADVANCED"
            val savedReplies = remember {
                mutableStateListOf<dev.watchtracker.data.ReplyFile>().apply {
                    if (reviewAdvanced) add(dev.watchtracker.data.ReplyFile("sample", "Evening routine",
                        System.currentTimeMillis(), "Wind down with a short walk and a quiet evening."))
                }
            }
            var intelligence by remember { mutableStateOf(intent.getBooleanExtra("intelligence", false) ||
                reviewAdvanced || atomReview in setOf("ON", "OFF")) }
            var memories by remember { mutableStateOf(intent.getBooleanExtra("memories", false)) }
            var consent by remember { mutableStateOf(atomReview != "OFF") }
            val facts = remember { mutableStateListOf(dev.watchtracker.data.MemoryFact(
                "Prefers morning walks.", "routine", System.currentTimeMillis()),
                dev.watchtracker.data.MemoryFact("Training for a 5K.", "goal", System.currentTimeMillis() - 1000L),
                dev.watchtracker.data.MemoryFact("Works late this week.", "schedule", System.currentTimeMillis() - 2000L,
                    System.currentTimeMillis() + 604800000L)) }
            val id = buddies.current
            val chat = buddies.chats[id].orEmpty()
            var replying by remember(id) { mutableStateOf(atomReview in setOf(
                "STEPS", "QUICK_WAIT", "QUICK_TRACE", "CONTEXT_WAIT", "QUICK_SENT", "DATA_BUSY")) }
            if (coach && atomReview == "REPLY" && replying) {
                LaunchedEffect(id) {
                    replayWeeklyPreview(state) { response ->
                        buddies.chats[id] = buddies.chats[id].orEmpty().dropLast(1) + response
                    }
                    replying = false
                }
            }
            val previewAi = AiState(configured = true, consent = consent, replying = replying, chat = chat, buddies = buddies.members,
                threads = buddies.threads, threadId = id, previews = buddies.chats.mapValues { entry ->
                    entry.value.lastOrNull()?.let { (if (it.fromUser) "You: " else "") + it.text }.orEmpty()
                })
            var breathing by remember { mutableStateOf<BreathingMode?>(null) }
            var workoutShortcut by rememberSaveable {
                mutableStateOf(dev.watchtracker.ui.workout.WorkoutShortcut.entries.firstOrNull { it.name == intent.getStringExtra("workoutShortcut") })
            }
            val workoutPreview = intent.getStringExtra("reviewOngoing")
            val ongoing = if (workoutPreview != null) {
                val vm: WorkoutViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "fitness-preview") {
                    WorkoutViewModel(this@TodayPreviewActivity.application, preview = true).apply {
                        startRoutine(reviewFullBody())
                        loadPreview(requireNotNull(live.value).copy(start = Instant.now().minusSeconds(27)))
                        startNextSet()
                        if (workoutPreview == "paused") pause()
                    }
                }
                vm.live.collectAsStateWithLifecycle().value
            } else null
            val openWorkout = {
                quick = false
                workoutShortcut = WorkoutShortcut.RESUME
                tab = 2
            }
            var full by remember(tab) { mutableStateOf(false) }
            var scrolled by remember(tab) { mutableFloatStateOf(0f) }
            val dockFolded by remember(tab) { androidx.compose.runtime.derivedStateOf { scrolled > 120f } }
            val scrollWatch = remember(tab) {
                object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
                        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                        scrolled = if (available.y > 0f) 0f else (scrolled - consumed.y).coerceIn(0f, 200f)
                        return androidx.compose.ui.geometry.Offset.Zero
                    }
                }
            }
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val bottom = 114.dp + navInset
            val select: (LocalDate) -> Unit = { if (it in sample.days.first().date..sample.selectedDate) date = it }
            val items = remember { listOf(NavItem("Home", Icons.Outlined.Home), NavItem("Food", Icons.Outlined.Restaurant),
                NavItem("Fitness", Icons.Outlined.FitnessCenter), NavItem("Biology", Icons.Outlined.FavoriteBorder)) }
            val ai = remember { AiGatewayClient({ "" }, "") }
            Palette.isDark = dark
            LaunchedEffect(dark, detail) {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
                    !dark && detail != Detail.SLEEP
            }
            BackHandler(detail != null || tab != 0 || setup || friends || coach || breathing != null || editProfile || tour || notes) {
                when { editProfile -> editProfile = false; tour -> tour = false; notes -> notes = false; friends -> friends = false; coach -> coach = false; breathing != null -> breathing = null; setup -> setup = false; detail != null -> detail = null; else -> tab = 0 }
            }
            WatchTrackerTheme {
                dev.watchtracker.ui.screens.AtomIntelligencePreview {
                Box(Modifier.fillMaxSize().background(Palette.background)) {
                    CompositionLocalProvider(
                        LocalEnergyPreview provides remember { mutableStateOf(EnergyJournal()) },
                        dev.watchtracker.ui.screens.LocalTodayPreview provides remember { mutableStateOf(dev.watchtracker.ui.screens.TodayLayout()) },
                        dev.watchtracker.ui.screens.LocalOpenEditor provides intent.getBooleanExtra("editor", false),
                        dev.watchtracker.ui.screens.LocalTimelineSample provides timelineSample, dev.watchtracker.ui.workout.LocalManualActivityPreview provides true, dev.watchtracker.ui.alarm.LocalAlarmPreview provides previewAlarm, LocalSleepLog provides previewSleep, LocalLabPreview provides remember { dev.watchtracker.data.records.HealthRecordStore.preview() }, LocalPressureLog provides remember { dev.watchtracker.data.ManualPressureStore(null) }, ) {
                        // Full-screen previews must not expose the underlying Home list to TalkBack.
                        if ((!coach || atomReview?.startsWith("QUICK_") == true) && !friends && !setup && !editProfile && !tour && breathing == null)
                            PushStack(detail) { d ->
                                if (d != null) Box(Modifier.fillMaxSize().background(Palette.background)) {
                                    DetailScreen(d, state, { detail = null }, select, { _, _ -> }, { coach = true }, { breathing = it }, { calendar = true }, onSleepChanged = {})
                                } else Box(Modifier.fillMaxSize().nestedScroll(scrollWatch)) {
                                    val dockBackdrop = rememberGlassBackdrop(!full)
                                    Box(Modifier.fillMaxSize().dockSource(dockBackdrop)) {
                                        when (tab) {
                                            0 -> HomeScreen(state, select, { setup = true }, { detail = it },
                                                { tab = 4 }, { coach = true }, { tab = 5 }, { _, _ -> },
                                                { calendar = true }, if (ongoing != null) navInset + 82.dp + workoutBarInset() else bottom, onSettingsChange = { schedule = it }, onOpenSetup = { setup = true }, onOpenFood = { tab = 1 })
                                            1 -> if (timelineSample != null || sampleNutrition) {
                                                SampleMealTimeline(date, timelineSample.orEmpty(), bottom)
                                            } else dev.watchtracker.ui.food.NutritionScreen(state.selectedDay, state.profile, ai, null,
                                                state.raw?.activity?.get(date), bottom, onAskAtom = { coach = true }, dayFor = { day -> state.days.find { it.date == day } },
                                                activityFor = { state.raw?.activity?.get(it) })
                                            2 -> dev.watchtracker.ui.workout.WorkoutScreen(preview = true, bottomInset = bottom, shortcut = workoutShortcut, onCloseShortcut = { workoutShortcut = null }, onFullScreen = { full = it }, recovery = state.selectedDay?.recovery)
                                            3 -> TrendsScreen(state, select, {}, bottom, onOpenSetup = { setup = true }, onFullScreen = { full = it })
                                            4 -> if (notes) dev.watchtracker.ui.notes.NotesScreen(bottomInset = bottom) else JournalScreen(state, { entry -> journal = journal.filterNot { it.date == entry.date } + entry }, bottom, onOpenNotes = { notes = true })
                                            5 -> SettingsScreen(state.copy(account = dev.watchtracker.data.auth.GoogleAccount("sample", "alex@example.invalid", "Alex")), { schedule = it }, { setup = true }, {}, {}, {},
                                                { dark = it == dev.watchtracker.data.ThemeMode.DARK }, { setup = true }, { setup = true },
                                                bottom, onEditProfile = { editProfile = true }, onOpenCoach = { coach = true }, onOpenBiology = { tab = 3 }, onOpenIntelligence = { intelligence = true },
                                                preview = true, onSaveProfile = { profile = it }, onDeleteCloud = {}, onSignOut = {})
                                        }
                                    }
                                    if (!full) {
                                        if (ongoing == null && !intent.getBooleanExtra("clean", false)) Text("Sample data  ·  ${if (dark) "Light" else "Dark"} mode", Modifier.align(Alignment.BottomCenter)
                                            .padding(bottom = navInset + 78.dp)
                                            .background(Palette.surface, androidx.compose.foundation.shape.CircleShape)
                                            .clickable { dark = !dark }.padding(horizontal = 14.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                                        CompositionLocalProvider(LocalGlassBackdrop provides dockBackdrop) {
                                            Dock(items, tab, { tab = it }, { coach = true }, { quick = true },
                                                Modifier.align(Alignment.BottomCenter), collapsed = dockFolded, onExpand = { scrolled = 0f })
                                        }
                                        if (tab == 0 && !quick && ongoing != null) {
                                            ResumeBar(ongoing, Modifier.align(Alignment.BottomCenter).padding(bottom = navInset + 82.dp), openWorkout)
                                        }
                                    }
                                }
                            }
                        if (loggingActivity) dev.watchtracker.ui.workout.ManualActivitySheet(
                            onDismiss = { loggingActivity = false }, preview = true,
                        )
                        quickFood?.let { action -> QuickFoodReview(action, date) { quickFood = null } }
                        if (quick) QuickAddSheet(false, { quick = false }, onFood = { openFoodShortcut(null) },
                            onQuickFood = ::openFoodShortcut,
                            workout = { ongoing?.let { ResumeBar(it, onOpen = openWorkout) } }) { action ->
                            quick = false
                            when (action) {
                                QuickAction.ACTIVITY -> loggingActivity = true
                                QuickAction.RECORDS -> recordsOpen = true
                                QuickAction.BREATHE -> breathing = BreathingMode.BOX
                                QuickAction.JOURNAL -> tab = 4
                                QuickAction.WORKOUT -> tab = 2
                                QuickAction.GENERATE -> { workoutShortcut = dev.watchtracker.ui.workout.WorkoutShortcut.GENERATE; tab = 2 }
                                QuickAction.TEMPLATES -> { workoutShortcut = dev.watchtracker.ui.workout.WorkoutShortcut.TEMPLATES; tab = 2 }
                                QuickAction.ASK -> coach = true
                                QuickAction.FRIENDS -> friends = true
                                QuickAction.SLEEP -> sleep = true
                                QuickAction.PERIOD -> Unit
                            }
                        }
                        if (sleep) SleepScheduleSheet(schedule, { schedule = it }) { sleep = false }
                        breathing?.let { mode -> BreathingScreen(mode) { breathing = null } }
                        if (friends) dev.watchtracker.ui.social.FriendsScreen(onClose = { friends = false })
                        if (atomReview == "PERSONALITY") {
                            previewAi.buddy(dev.watchtracker.domain.buddy.Buddies.ATOM)?.let {
                                dev.watchtracker.ui.buddies.BuddyPersonalitySheet(it, buddies) { finish() }
                            }
                        }
                        if (recordsOpen) dev.watchtracker.ui.screens.HealthRecordsSheet { recordsOpen = false }
                        if (coach && atomReview == "GHOST") {
                            val buddy = previewAi.buddy(dev.watchtracker.domain.buddy.Buddies.ATOM)
                            TemporaryCoach(null, "Atom", buddy,
                                androidx.compose.ui.graphics.Color((buddy?.color ?: dev.watchtracker.ui.atom.AtomColor.SKY).hex)) { coach = false }
                        } else if (coach) {
                            if (atomReview != null && atomReview in conversationCases) ReviewComposer(atomReview, state.account?.sub, id, state)
                            ReviewControls(atomReview, savedReplies) {
                                CoachScreen(previewAi, intelligence = { intelligence = true }, initialAttachmentsOpen = atomReview in setOf("ATTACH", "CONTEXT_MENU", "QUICK_MENU"),
                                    compactStart = if (atomReview?.startsWith("QUICK_") == true) 0 else null, onExpand = { finish() },
                                    previewSetup = intent.getBooleanExtra("personality", false) || atomReview in setOf("FRIEND", "GUARDIAN"), initialHistoryOpen = sidebar || atomReview in setOf("EMPTY_SIDEBAR", "SEARCH_REMINDER", "CHECK_INS"),
                                    overview = state, buddyActions = buddies,
                                    settings = { coach = false; tab = 5 }, records = { coach = false; recordsOpen = true },
                                    sendFile = { _, text, file, finish ->
                                        buddies.chats[id] = chat + ChatMessage(true, text.ifBlank { "Review attachment" }) +
                                            ChatMessage(false, "**Offline preview**\nPrepared ${file.pages.size} page(s) locally. No upload was made.")
                                        finish(null)
                                    },
                                    onSend = {
                                        val interview = reviewInterviewReply(atomReview, it)
                                        if (interview != null && chat.size == 1) {
                                            buddies.chats[id] = chat + ChatMessage(true, it) + interview
                                        } else if (isReviewPrompt(atomReview, it)) {
                                            buddies.chats[id] = chat + ChatMessage(true, it) + ChatMessage(false, "")
                                            replying = true
                                        } else buddies.chats[id] = chat + ChatMessage(true, it) + ChatMessage(false,
                                        "**Sample data · offline preview**\n\n## Your day\n- Sleep: **${state.selectedDay?.sleep?.asleep?.formatHm() ?: "—"}**\n- Steps: **${state.selectedDay?.steps ?: "—"}**\n\nOpen the regular app to chat with ${previewAi.buddy(previewAi.thread?.buddyIds?.firstOrNull())?.name ?: "Atom"}.") },
                                    onStop = {
                                        replying = false
                                        if (chat.lastOrNull()?.let { !it.fromUser && it.text.isBlank() } == true) {
                                            buddies.chats[id] = chat.dropLast(1)
                                        }
                                    }, onNewChat = { replying = false; buddies.chats.remove(id) }, onOpenChat = buddies::openThread, onDeleteChat = buddies::deleteThread, onConsent = { consent = true },
                                    onSaveKey = {}, onOpened = {}, onClose = { coach = false })
                            }
                        }
                        if (calendar) CalendarSheet(state.days, date, state.days.first().date, { select(it); calendar = false }, { calendar = false })
                        if (editProfile || tour) Box(Modifier.fillMaxSize().background(Palette.background)) {
                            dev.watchtracker.ui.onboarding.ProfileOnboarding(
                                onDone = { profile = it; editProfile = false; tour = false },
                                initial = if (tour) null else profile, preview = true, previewStep = if (tour) null else "EDIT", onClose = { editProfile = false; tour = false })
                        }
                        if (intelligence) androidx.compose.runtime.CompositionLocalProvider(
                            dev.watchtracker.ui.screens.LocalPreviewFiles provides savedReplies,
                        ) {
                            dev.watchtracker.ui.screens.AtomIntelligenceSheet(
                                previewAi, buddies, { consent = it }, {}, { memories = true },
                                { intelligence = false }, preview = true,
                                initialAdvanced = reviewAdvanced, initialData = reviewData,
                                onClearData = { target ->
                                    when (target) {
                                        AtomData.FILES -> savedReplies.clear()
                                        AtomData.MEMORIES -> facts.clear()
                                        AtomData.CHATS -> {
                                            buddies.chats.clear()
                                            buddies.threads = buddies.threads.withoutChatHistory()
                                            buddies.current = "dm_atom"
                                        }
                                    }
                                },
                            )
                            if (memories) dev.watchtracker.ui.screens.AtomMemoriesSheet(facts.toList(), { before, after ->
                                before?.let { facts.remove(it) }
                                after?.let { facts.add(it) }
                            }) { memories = false }
                        }
                        if (setup) WatchReview(onClose = { setup = false })
                    }
                }
                }
            }
        }
    }

    /** The same meal cards as Nutrition, without a file-backed log or add, edit and delete actions. */
    @Composable
    private fun SampleMealTimeline(date: LocalDate, sample: List<FoodEntry>, bottom: androidx.compose.ui.unit.Dp) {
        val zone = ZoneId.systemDefault()
        val meals = remember(sample, date, zone) {
            sample.filter { it.time.atZone(zone).toLocalDate() == date }.sortedBy { it.time }.groupBy { it.meal }
        }
        LazyColumn(Modifier.fillMaxSize().background(Palette.background).statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Nutrition", color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
                Text("Sample meals · Read only", color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(18.dp))
                Text("Timeline · " + date.format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy")),
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
            }
            if (meals.isEmpty()) item { Text("No sample meals for this day", color = Palette.textSecondary) }
            Meal.entries.forEach { meal ->
                val rows = meals[meal] ?: return@forEach
                item(key = meal.name) {
                    MealCard(meal, rows, photos = null, zone = zone, fresh = emptySet(), pulse = 0,
                        onOpen = null, onRemove = null, onAdd = null, showMacros = false)
                }
            }
        }
    }

    /** A complete synthetic day, a gap in recording, or sleep and workouts without pulse data. */
    private fun energyExample(sample: UiState, route: String): UiState {
        val raw = requireNotNull(sample.raw)
        val today = sample.days.last().date
        val day = today.minusDays(1)
        fun at(hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(raw.zone).toInstant()
        val morning = at(8, 20)
        val evening = at(17, 10)
        val fixture = raw.copy(
            heartRate = raw.heartRate.filterNot {
                when (route) {
                    "energyevents" -> it.time >= day.minusDays(1).atStartOfDay(raw.zone).toInstant()
                    "energygaps" -> it.time >= at(10) && it.time < at(15)
                    else -> false
                }
            },
            sleep = raw.sleep + SleepSession(at(13, 10), at(13, 37), emptyList(), ManualSleepKind.NAP),
            workouts = raw.workouts.filterNot { it.start.atZone(raw.zone).toLocalDate() == day } + listOf(
                Workout(morning, at(9), "Running", "Morning run", distanceM = 5200.0, totalKcal = 334.0),
                Workout(evening, at(17, 46), "Walking", "Evening walk", distanceM = 2500.0, totalKcal = 127.0),
            ),
        )
        return sample.copy(raw = fixture, selectedDate = day, energy = null,
            days = Scoring.buildDays(fixture, sample.settings, today, sample.days.size))
    }

    private fun sampleState(): UiState {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val metric = intent.getStringExtra("reviewMetric")
        val strain = metric in setOf("strain", "strainhistory", "strainzones")
        val history = if (metric == "strainhistory") 119L else 59L
        val dates = (history downTo 0L).map { today.minusDays(it) }
        val nights = dates.filterNot { it == today && intent.getBooleanExtra("missingSleep", false) }
        fun LocalDate.at(hour: Int) = atTime(hour, 0).atZone(zone).toInstant()
        fun values(base: Double, spread: Double) = dates.map { TimedValue(it.at(6), base + spread * sin(it.dayOfYear.toDouble())) }
        val raw = RawHealthData(zone,
            heartRate = dates.flatMap { day ->
                // Vary actual pulse samples so charts, zone totals and the 0–21 score agree.
                val exercise = when {
                    !strain -> 142
                    day.dayOfYear % 3 == 0 -> 71
                    else -> 141 + (18 * sin(day.toEpochDay() * .82)).toInt()
                }
                (0 until 288).map { i ->
                    val bpm = when (i) { in 0..81 -> 54; in 100..108 -> exercise; else -> 71 }
                    HrSample(day.at(0).plusSeconds(i * 300L), bpm + (8 * sin(i * 0.29) + 5 * sin(i * 0.12)).toInt())
                }.filter { it.time <= Instant.now() }
            },
            restingHr = values(57.0, 4.0), hrv = values(62.0, 8.0),
            skinTempDeltaC = if (metric in setOf("recovery", "recoverytrends") && nights.size >= 4)
                nights.map { TimedValue(it.at(6), .26 * sin(it.toEpochDay() * .83)) } else emptyList(),
            sleep = nights.map { day ->
                val end = day.at(7)
                val start = end.minusSeconds(27000)
                val stages = listOf(SleepStage.LIGHT, SleepStage.DEEP, SleepStage.LIGHT, SleepStage.REM, SleepStage.LIGHT)
                SleepSession(start, end, (0 until 15).map { i ->
                    StageSpan(start.plusSeconds(i * 1800L), start.plusSeconds((i + 1) * 1800L), stages[i % stages.size])
                })
            },
            workouts = dates.filter { it.dayOfYear % 3 != 0 }.map { Workout(it.at(8).plusSeconds(1200), it.at(9), "Running", "Morning run", distanceM = 5200.0) },
            spo2 = values(97.0, 1.0), respiratoryRate = values(15.0, 1.5),
            activity = dates.associateWith { DailyActivity(6212L + it.dayOfYear % 7 * 605, 425.0, 1890.0, 6100.0) },
            weightKg = values(70.0, 1.0), bodyFatPct = values(19.0, 0.6))
        val days = Scoring.buildDays(raw, UserSettings(), today, dates.size)
        return UiState(phase = Phase.Ready, days = days, raw = raw, energy = EnergyModel.forDay(days, today, zone),
            bioReport = BioAgeReports.build(days, raw, UserSettings().age),
            profile = UserProfile(name = "Sample"), lastUpdated = Instant.now())
    }
}

private class PreviewSleepLog : dev.watchtracker.data.SleepLog {
    private var entries by mutableStateOf<List<SleepSession>>(emptyList())
    override fun entries() = entries
    override fun replace(previous: SleepSession?, current: SleepSession?) {
        entries = entries.filterNot { it == previous } + listOfNotNull(current)
    }
}
