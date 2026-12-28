package dev.watchtracker.ui.workout

import dev.watchtracker.ui.components.SkeletonRows
import dev.watchtracker.domain.HeartZones
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.watchtracker.ui.screens.localActivityTitles
import dev.watchtracker.ui.screens.titleKey
import dev.watchtracker.ui.screens.toCardio
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.workout.CardioSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.watchtracker.domain.workout.ExerciseLibrary
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.contracts.ExerciseRouteRequestContract
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.data.workout.CardioRepository
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import java.time.Duration

enum class WorkoutShortcut { GENERATE, TEMPLATES, RESUME }

/** Where the Workouts tab is showing; the tabs list is the root. */
private sealed interface WorkoutRoute {
    data object Home : WorkoutRoute
    data object Live : WorkoutRoute
    data class PickForLive(val replaceIndex: Int? = null) : WorkoutRoute
    data object Browse : WorkoutRoute
    data class History(val page: StrengthHistoryPage) : WorkoutRoute
    data class EditRoutine(val id: Long?) : WorkoutRoute
    data class Preview(val id: Long) : WorkoutRoute
    data class Session(val id: Long) : WorkoutRoute
    data class Exercise(val id: String, val fromSession: Long? = null) : WorkoutRoute
    data class Cardio(val id: String) : WorkoutRoute
    data object Muscles : WorkoutRoute
}

/**
 * Workouts: strength logging with routines, PRs and progress, plus runs and rides from the
 * watch and Strava on a map. Self-contained; give it the space taken by app chrome.
 */
@Composable
fun WorkoutScreen(
    bottomInset: Dp,
    topInset: Dp = 0.dp,
    recovery: Int? = null,
    onFullScreen: (Boolean) -> Unit = {},
    preview: Boolean = LocalManualActivityPreview.current,
    shortcut: WorkoutShortcut? = null,
    onCloseShortcut: () -> Unit = {},
    onLiveChange: (Boolean) -> Unit = {},
    days: List<DayMetrics> = emptyList(),
    heartZones: HeartZones? = null,
    subject: String? = null,
) {
    val context = LocalContext.current
    val vm: WorkoutViewModel = if (preview) {
        viewModel(key = "fitness-preview") {
            WorkoutViewModel(context.applicationContext as android.app.Application, preview = true)
        }
    } else viewModel()
    val zoneScale = heartZones ?: days.lastOrNull()?.heartZones ?: vm.heartZones
    val routines by vm.routines.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val records by vm.records.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val finished by vm.finished.collectAsStateWithLifecycle()
    val synced by vm.cardioState.collectAsStateWithLifecycle()
    val titles = localActivityTitles()
    val cached by androidx.compose.runtime.produceState<List<Pair<CardioSession, String>>>(
        initialValue = emptyList(), key1 = days, key2 = subject,
    ) {
        value = withContext(Dispatchers.Default) {
            days.flatMap { day -> day.workouts.map { row -> row.toCardio(emptyList()) to row.titleKey(subject) } }
        }
        titles.loadAll(value.map { it.second })
    }
    val cardio = remember(synced, cached, titles.revision) {
        if (cached.isEmpty()) synced else {
            val labels = cached.mapNotNull { (activity, key) -> titles[key]?.let { activity.id to it } }.toMap()
            val sessions = withCachedActivities(synced.sessions, cached.map { it.first })
            synced.copy(sessions = sessions.map { activity ->
                labels[activity.id]?.let { activity.copy(title = it) } ?: activity
            })
        }
    }
    val manual by manualActivityModel(preview).log.entries.collectAsStateWithLifecycle()
    val stravaConnected by vm.stravaConnected.collectAsStateWithLifecycle()
    val planState by vm.plan.collectAsStateWithLifecycle()
    val savedPlans by vm.savedPlans.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(if (preview) 0 else OVERVIEW) }
    var showSavedTemplates by rememberSaveable(shortcut) { mutableStateOf(false) }
    val initialRoute = if (shortcut == WorkoutShortcut.RESUME && live != null) WorkoutRoute.Live else WorkoutRoute.Home
    val routeSaver = androidx.compose.runtime.saveable.Saver<WorkoutRoute, String>(
        save = { route ->
            when (route) {
                is WorkoutRoute.EditRoutine -> route.id?.toString() ?: "new"
                is WorkoutRoute.History -> "history:${route.page.name}"
                else -> null
            }
        },
        restore = { value ->
            if (value.startsWith("history:")) StrengthHistoryPage.entries.firstOrNull {
                it.name == value.substringAfter(':')
            }?.let { WorkoutRoute.History(it) } else WorkoutRoute.EditRoutine(value.toLongOrNull())
        },
    )
    var route by rememberSaveable(stateSaver = routeSaver) { mutableStateOf<WorkoutRoute>(initialRoute) }
    // A one-shot request to show the picker. No device or authorization survives navigation.
    var openWatchFor by remember { mutableStateOf<java.time.Instant?>(null) }
    val listState = rememberLazyListState()
    val lifts = if (tab == 2 || (route as? WorkoutRoute.History)?.page == StrengthHistoryPage.LIFTS) {
        rememberLiftSummaries(sessions, records)
    } else null
    LaunchedEffect(live != null) { onLiveChange(live != null) }
    // A quick action can also arrive while Fitness is already visible. Consume it once.
    LaunchedEffect(shortcut) {
        if (shortcut == WorkoutShortcut.RESUME) {
            if (vm.live.value != null) route = WorkoutRoute.Live
            onCloseShortcut()
        }
    }
    var generatedId by rememberSaveable(shortcut) { mutableStateOf<Long?>(null) }
    // The two Room flows can deliver the header before its exercises.
    LaunchedEffect(generatedId, routines, route) {
        val id = generatedId ?: return@LaunchedEffect
        if (route != WorkoutRoute.Home) generatedId = null
        else if (routines.any { it.id == id && it.exercises.isNotEmpty() }) {
            generatedId = null
            route = WorkoutRoute.Preview(id)
        }
    }
    val routineActions = RoutineActions(
        shelf = rememberRoutineShelf(preview),
        edit = { route = WorkoutRoute.EditRoutine(it.id) },
        duplicate = { vm.saveRoutine(null, it.copyName(routines), it.exercises) },
        delete = { vm.deleteRoutine(it.id) },
    )
    val back = { route = WorkoutRoute.Home }
    // Anything past the tab list (a live workout, the library, a detail) owns the whole screen.
    val fullScreen = finished != null || route != WorkoutRoute.Home || shortcut != null
    LaunchedEffect(fullScreen) { onFullScreen(fullScreen) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    // The entry calendar combines strength and cardio before a tab is selected.
    LaunchedEffect(Unit) { vm.loadCardio() }

    val grant = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { vm.loadCardio(force = true) }
    var consentFor by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
    val routeConsent = rememberLauncherForActivityResult(ExerciseRouteRequestContract()) { result ->
        val id = consentFor ?: return@rememberLauncherForActivityResult
        val session = cardio.sessions.firstOrNull { it.id == id } ?: return@rememberLauncherForActivityResult
        if (result != null) vm.routeAllowed(session, CardioRepository.toPoints(result))
    }

    if (planState.preparing) PreparingPlanSheet(planState.request, recovery, onHide = vm::hidePreparing, onCancel = vm::cancelPlan)
    // Write the ready-made splits ahead so the first tap on one opens straight away.
    LaunchedEffect(tab, recovery, shortcut) { if (tab == 0 && shortcut == null && !preview) vm.warmPlans(recovery) }

    planState.plan?.let { plan ->
        PlanSheet(
            plan,
            planState.saved,
            isTemplate = plan.isTemplateIn(routines),
            onDismiss = vm::closePlan,
            onSave = { vm.savePlan(plan) },
            onStart = { vm.startPlan(plan); route = WorkoutRoute.Live },
            onRegenerate = { vm.regeneratePlan(recovery) },
            onDelete = { planState.saved?.let(vm::deletePlan) ?: vm.closePlan() },
        )
    }

    finished?.let { summary ->
        FinishedScreen(summary, routines.firstOrNull { it.id == summary.session.routineId },
            onUpdate = vm::saveSummaryTemplate,
            onDone = { vm.dismissSummary(); back() })
        return
    }

    val planner: @Composable () -> Unit = {
        PlanWithAtomCard(
            loading = planState.loading,
            writing = planState.writing,
            error = planState.error,
            saved = savedPlans,
            onPlan = { request, minutes -> vm.planWorkout(request, minutes, recovery) },
            onOpenSaved = vm::openSaved,
            onStartEmpty = { vm.startEmpty(); route = WorkoutRoute.Live },
            onBrowse = { route = WorkoutRoute.Browse },
        )
    }

    AnimatedContent(
        targetState = route,
        transitionSpec = {
            if (targetState == WorkoutRoute.Live || initialState == WorkoutRoute.Live) {
                (slideInVertically(tween(320)) { it / 3 } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(260)) { it / 3 } + fadeOut(tween(200)))
            } else {
                (slideInHorizontally(tween(300)) { it / 4 } + fadeIn(tween(220))) togetherWith fadeOut(tween(160))
            }
        },
        label = "workoutRoute",
    ) { current ->
        when (current) {
            WorkoutRoute.Live -> live?.let { session ->
                val showPicker = openWatchFor == session.start
                LaunchedEffect(session.start) { openWatchFor = null }
                LiveSessionScreen(session, sessions, vm, onMinimize = back,
                    onAddExercise = { route = WorkoutRoute.PickForLive() },
                    onReplaceExercise = { route = WorkoutRoute.PickForLive(it) },
                    initialPanel = if (showPicker) LivePanel.WATCH else null)
            } ?: LaunchedEffect(Unit) { route = WorkoutRoute.Home }
            is WorkoutRoute.PickForLive -> LibraryScreen(
                if (current.replaceIndex == null) "Add exercise" else "Replace exercise",
                { route = WorkoutRoute.Live },
            ) { ex ->
                if (current.replaceIndex == null) vm.addExercise(ex.id) else vm.replaceExercise(current.replaceIndex, ex.id)
                route = WorkoutRoute.Live
            }
            WorkoutRoute.Browse -> LibraryScreen("Exercises", back) { ex -> route = WorkoutRoute.Exercise(ex.id) }
            is WorkoutRoute.History -> StrengthHistoryScreen(
                current.page, sessions, records, lifts, close = back, delete = vm::deleteSession,
            )
            is WorkoutRoute.Preview -> routines.firstOrNull { it.id == current.id }?.let { routine ->
                RoutinePreview(routine, back, { route = WorkoutRoute.EditRoutine(current.id) }, vm = vm) { companion ->
                    if (route == current) {
                        val previous = vm.live.value
                        vm.startRoutine(routine)
                        openWatchFor = watchPickerStart(companion, previous, vm.live.value, routine.id)
                        route = WorkoutRoute.Live
                    }
                }
            } ?: LaunchedEffect(Unit) { back() }
            is WorkoutRoute.EditRoutine -> {
                // The routine header and its exercises can arrive in separate Room emissions.
                val routine = routines.firstOrNull { it.id == current.id }
                if (current.id != null && routine?.exercises.isNullOrEmpty()) {
                    androidx.activity.compose.BackHandler(onBack = back)
                    Column(Modifier.fillMaxSize().background(Palette.background)
                        .padding(WindowInsets.safeDrawing.asPaddingValues()).padding(horizontal = 16.dp)) {
                        ScreenHeader("Edit template", back)
                        SkeletonRows(5, "Loading exercises")
                    }
                } else {
                    RoutineEditor(routine, back, { name, items -> vm.persistRoutine(current.id, name, items) },
                        current.id?.let { id -> { vm.deleteRoutine(id) } })
                }
            }
            is WorkoutRoute.Session -> sessions.firstOrNull { it.id == current.id }?.let { s ->
                SessionDetail(s, records, back, onOpenExercise = { route = WorkoutRoute.Exercise(it, s.id) }) { vm.deleteSession(s.id) }
            } ?: LaunchedEffect(Unit) { route = WorkoutRoute.Home }
            is WorkoutRoute.Exercise -> ExerciseProgress(current.id, sessions, records, onBack = {
                route = current.fromSession?.let { WorkoutRoute.Session(it) } ?: WorkoutRoute.Home
            })
            is WorkoutRoute.Cardio -> cardio.sessions.firstOrNull { it.id == current.id }?.let { s ->
                CardioDetail(s, zoneScale, back, vm::loadStravaDetail) { session ->
                    CardioRepository.healthConnectId(session.id)?.let { hcId ->
                        consentFor = session.id
                        routeConsent.launch(hcId)
                    }
                }
            } ?: LaunchedEffect(Unit) { route = WorkoutRoute.Home }
            WorkoutRoute.Muscles -> MuscleGroupsScreen(sessions, cardio.sessions, back) { vm.startEmpty(); route = WorkoutRoute.Live }
            WorkoutRoute.Home -> if (shortcut == WorkoutShortcut.GENERATE && !showSavedTemplates) {
                TemplateBuilder(onCloseShortcut, planner) { name, items ->
                    generatedId = vm.persistRoutine(null, name, items)
                    showSavedTemplates = true
                }
            } else if (shortcut == WorkoutShortcut.TEMPLATES || shortcut == WorkoutShortcut.GENERATE) {
                androidx.activity.compose.BackHandler(onBack = onCloseShortcut)
                Column(Modifier.fillMaxSize().background(Palette.background)
                    .padding(WindowInsets.safeDrawing.asPaddingValues()).imePadding().padding(horizontal = 16.dp)) {
                    ScreenHeader("Templates", onCloseShortcut)
                    LazyColumn(
                        contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        routineRows(
                            routines,
                            onStartRoutine = { vm.startRoutine(it); route = WorkoutRoute.Live },
                            actions = routineActions,
                            onEditRoutine = { route = if (it == null) WorkoutRoute.EditRoutine(null) else WorkoutRoute.Preview(it.id) },
                            preview = preview,
                        )
                    }
                }
            } else Box(Modifier.fillMaxSize().background(Palette.background)) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + topInset + 12.dp,
                        bottom = bottomInset + 24.dp + if (live != null) workoutBarInset() else 0.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "title", contentType = "title") {
                        dev.watchtracker.ui.components.ScreenTitle("Fitness", if (tab == OVERVIEW) "Last 30 days" else null) {
                            dev.watchtracker.ui.components.TitleAction(Icons.Outlined.FitnessCenter, "Muscle groups", { route = WorkoutRoute.Muscles })
                            dev.watchtracker.ui.components.TitleAction(Icons.Filled.Add, if (live == null) "Start workout" else "Resume workout", {
                                if (live == null) vm.startEmpty()
                                route = WorkoutRoute.Live
                            })
                        }
                    }
                    item(key = "tabs", contentType = "tabs") {
                        // Overview is the last stored page but the first shown.
                        dev.watchtracker.ui.components.PillTabs(listOf("Overview", "Strength", "Cardio", "Progress"),
                            (tab + 1) % 4, { tab = (it + 3) % 4 }, Modifier.padding(top = 4.dp, bottom = 4.dp))
                    }
                    if (tab == OVERVIEW) item(key = "training_calendar", contentType = "training_calendar") {
                        TrainingOverview(sessions, cardio, manual, onCardio = { tab = 1 }, preview = preview,
                            days = days) { row ->
                            when (row.source) {
                                SummarySource.LIFT -> route = WorkoutRoute.Session(row.id.toLong())
                                SummarySource.CARDIO -> route = WorkoutRoute.Cardio(row.id)
                                SummarySource.MANUAL -> Unit // Opened in the summary sheet.
                            }
                        }
                    }
                    if (tab == OVERVIEW) item(key = "activity_log", contentType = "activity_log") {
                        ActivityLogCard(manual, preview)
                    }
                    // How each muscle is recovering sits with the rest of your progress.
                    if (tab == 2 && sessions.isNotEmpty()) item(key = "muscles", contentType = "muscles") {
                        MuscleCard(sessions, cardio.sessions) { route = WorkoutRoute.Muscles }
                    }
                    when (tab) {
                        0 -> strengthTab(
                            routines, sessions, records,
                            onStartEmpty = { vm.startEmpty(); route = WorkoutRoute.Live },
                            onStartRoutine = { vm.startRoutine(it); route = WorkoutRoute.Live },
                            actions = routineActions,
                            onEditRoutine = { route = if (it == null) WorkoutRoute.EditRoutine(null) else WorkoutRoute.Preview(it.id) },
                            onOpenSession = { route = WorkoutRoute.Session(it.id) },
                            onHistory = { route = WorkoutRoute.History(StrengthHistoryPage.WORKOUTS) },
                            onBrowse = { route = WorkoutRoute.Browse },
                            onOpenExercise = { route = WorkoutRoute.Exercise(it) },
                            preview = preview,
                            planCard = planner,
                        )
                        1 -> cardioTab(
                            cardio,
                            days,
                            stravaConnected,
                            true,
                            vm.strava.athleteName,
                            onOpen = { route = WorkoutRoute.Cardio(it.id) },
                            zoneScale = zoneScale,
                            onGrant = { grant.launch(vm.cardioPermissions) },
                            onConnectStrava = {
                                vm.connectStrava(
                                    open = { url -> CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, android.net.Uri.parse(url)) },
                                    onError = { msg -> android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show() },
                                )
                            },
                            onDisconnectStrava = vm::disconnectStrava,
                        )
                        2 -> progressTab(
                            sessions, lifts, cardio, zoneScale,
                            onAllLifts = { route = WorkoutRoute.History(StrengthHistoryPage.LIFTS) },
                            onOpenExercise = { route = WorkoutRoute.Exercise(it) },
                            onPlan = { group -> tab = 0; vm.planWorkout(group, 60, recovery) },
                        )
                    }
                }
                StatusBarScrim()
                live?.let { session ->
                    ResumeBar(session, Modifier.align(Alignment.BottomCenter).padding(bottom = bottomInset + 8.dp)) { route = WorkoutRoute.Live }
                }
            }
        }
    }
}

/** Fitness opens on what you have done lately; the other pages are for one kind of training. */
private const val OVERVIEW = 3

/** Leave room for both lines at the current font scale and the gap above the dock. */
@Composable
internal fun workoutBarInset(): Dp = with(LocalDensity.current) { 44.sp.toDp() + 32.dp }

internal fun LiveSession.resumeLabel(): String = when {
    reviewAtMs != null -> "Review workout"
    paused -> "Paused"
    else -> nextSet()?.let { "Set ${it.second + 1}" }
        ?: if (doneSets > 0) "All sets done" else "In progress"
}

/** One tap returns to the existing workout without changing its pause or rest timer. */
@Composable
internal fun ResumeBar(session: LiveSession, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val title = remember(session) {
        val next = session.nextSet()
        next?.let { ExerciseLibrary.find(session.exercises[it.first].exerciseId)?.name } ?: session.name
    }
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier.padding(horizontal = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .shadow(6.dp, shape)
            .background(Palette.surface, shape)
            .grain(0.05f)
            .hairline(shape, strength = 1.1f)
            .clickable(role = Role.Button, onClickLabel = "Open workout", onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Atom(size = 30.dp, color = AtomColor.PEACH, expression = AtomExpression.EXCITED,
            motion = AtomMotion.TYPING, appear = false)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(session.resumeLabel(), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ResumeClock(session)
    }
}

@Composable
private fun ResumeClock(session: LiveSession) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember(session.start, session.pausedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle, session.start, session.paused) {
        if (!session.paused) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        }
    }
    Text(session.resumeTime(now), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
        color = Palette.textPrimary, maxLines = 1)
}

internal fun LiveSession.resumeTime(now: Long): String {
    val remaining = (restEndMs ?: 0) - now
    return if (!paused && remaining > 0) "Rest " + clock(Duration.ofSeconds((remaining + 999) / 1000))
        else clock(elapsed(now))
}
