package dev.watchtracker.ui.screens

import androidx.compose.material.icons.filled.Check
import dev.watchtracker.ui.components.LocalPageBackdrop
import dev.watchtracker.ui.components.recordGlassBackdrop
import dev.watchtracker.ui.components.rememberGlassBackdrop
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.ActionPair
import dev.watchtracker.ui.components.PairAction
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.layout.fillMaxHeight
import dev.watchtracker.ui.components.ThinkingDots
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import dev.watchtracker.ui.components.dayTitle
import dev.watchtracker.ui.components.TitleAction
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.components.grain
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.data.workout.ManualActivity
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.workout.ManualActivitySheet
import dev.watchtracker.ui.workout.manualActivityModel
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import dev.watchtracker.domain.napAsleep
import dev.watchtracker.domain.SleepSession
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import dev.watchtracker.ui.theme.Heading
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.PlanState
import dev.watchtracker.UiState
import dev.watchtracker.domain.AiPlan
import dev.watchtracker.domain.Coach
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.Goals
import dev.watchtracker.domain.HealthMonitor
import dev.watchtracker.domain.RecoveryZone
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.StressLevel
import dev.watchtracker.domain.VitalStatus
import dev.watchtracker.ui.components.TopBanner
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.buddies.BuddyAvatar
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.ui.components.emphasized
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.SectionHeader
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.domain.Readiness
import dev.watchtracker.ui.components.PatternCard
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.grouped
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

enum class Detail { RECOVERY, STRAIN, SLEEP, STRESS, HEALTH, WEEKLY, BODY, ACTIVITIES, ENERGY }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: UiState,
    onSelectDate: (LocalDate) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (Detail) -> Unit,
    onOpenJournal: () -> Unit,
    onOpenCoach: () -> Unit,
    onOpenProfile: () -> Unit,
    onPlan: (LocalDate, Boolean) -> Unit,
    onOpenCalendar: () -> Unit,
    bottomInset: Dp,
    onOpenCycle: () -> Unit = {},
    onOpenSetup: () -> Unit = onRefresh,
    onSettingsChange: (dev.watchtracker.domain.UserSettings) -> Unit = {},
    onOpenFood: () -> Unit = onOpenJournal,
    checkInDate: LocalDate? = null,
    /** Opens Atom's chat with this message already sent. */
    onAskAtom: (String) -> Unit = { onOpenCoach() },
) {
    var layout by rememberTodayLayout()
    val openEditor = LocalOpenEditor.current
    var editing by rememberSaveable { mutableStateOf(openEditor) }
    if (editing) TodayEditor(state, layout, { layout = it }, { editing = false })
    var editSchedule by rememberSaveable { mutableStateOf(false) }
    if (editSchedule) {
        dev.watchtracker.ui.components.SleepScheduleSheet(state.settings, onSettingsChange) { editSchedule = false }
    }
    val day = state.selectedDay ?: return
    var categories by rememberSaveable { mutableStateOf(false) }
    if (categories) CategorySheet(state, day, { categories = false }, onOpen, onOpenFood, onOpenJournal)
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var activityPromptDismissed by rememberSaveable(today) { mutableStateOf(false) }
    var shareActivity by rememberSaveable(day.date) { mutableStateOf(false) }
    if (shareActivity) DayShareSheet(day, initial = ShareStart(tab = "Activity")) { shareActivity = false }
    val dates = remember(state.days) { state.days.map { it.date } }
    val index = dates.indexOf(day.date)
    val noData = remember(state.days) { state.days.none { it.hrSamples.isNotEmpty() || it.sleep != null || it.steps != null } }
    val emptyOverview = remember(state.days) { noData && emptyBetaOverview(state.days) }
    val betaPreview = LocalHomeBetaPreview.current
    var betaOpen by rememberSaveable(state.account?.sub) { mutableStateOf(betaPreview?.showPlan == true) }
    if (betaOpen) BetaPlanSheet { betaOpen = false }
    val aiReady = state.ai.ready
    val weather = rememberHomeWeather(day.date == today, state)
    var reviewOpen by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(day.date, aiReady, day.recovery, day.sleep?.asleep, day.strain, day.workouts.size) { if (aiReady) onPlan(day.date, false) }

        var bannerDismissed by rememberSaveable { mutableStateOf(false) }
        // Wait for the first sync to finish, then stay put through later background syncs.
        var firstSyncDone by remember { mutableStateOf(false) }
        if (!state.refreshing) firstSyncDone = true
    val swipeHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val datesNow by rememberUpdatedState(dates)
    val selectedNow by rememberUpdatedState(day.date)
    val selectNow by rememberUpdatedState(onSelectDate)
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Allow for the watch icon, action, margins and the two side-by-side header controls.
    val compactHeader = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp <
        172 + 150 * density.fontScale
    // Reserve the collapsed header on first layout, before onSizeChanged reports its exact
    // height. Starting at zero would compose a screenful of extra cards only to discard them.
    val statusTop = WindowInsets.safeDrawing.getTop(density)
    var headerPx by remember {
        mutableIntStateOf(statusTop + with(density) { (128.dp + HEADER_FADE).roundToPx() })
    }
    // Scrolling up slides the header away; any scroll down brings it straight back, and a
    // half-hidden header settles one way or the other when the scroll stops.
    var headerShift by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    suspend fun settleHeader(to: Float) {
        if (headerShift == to) return
        androidx.compose.animation.core.animate(headerShift, to, animationSpec = androidx.compose.animation.core.spring(stiffness = 500f)) { v, _ -> headerShift = v }
    }
    val headerScroll = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                val dy = available.y
                if (dy != 0f && headerPx > 0) headerShift = (headerShift + dy).coerceIn(-headerPx.toFloat(), 0f)
                return androidx.compose.ui.geometry.Offset.Zero
            }

            override suspend fun onPostFling(consumed: androidx.compose.ui.unit.Velocity, available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                val v = headerShift
                if (v < 0f && v > -headerPx) settleHeader(if (v < -headerPx / 2f) -headerPx.toFloat() else 0f)
                return super.onPostFling(consumed, available)
            }
        }
    }

    val headerHeight = with(density) { headerPx.toDp() }

    // One button in both headers, the same size as Share beside it.
    val profileButton: @Composable () -> Unit = {
            val photo by dev.watchtracker.ui.components.rememberProfilePhoto(state.account)
            PairAction("Profile", onOpenProfile) { Box(Modifier.size(36.dp).clip(CircleShape).background(Palette.accent.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                val p = photo
                if (p != null) {
                    androidx.compose.foundation.Image(
                        p,
                        null,
                        Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    )
                } else {
                    Text(
                        state.profile.name.trim().firstOrNull()?.uppercase() ?: "Y",
                        style = MaterialTheme.typography.labelLarge,
                        color = Palette.textPrimary,
                    )
                }
            } }
    }

    // Days are pages: yesterday sits to the left of today, so a swipe right goes back a day and
    // the page you're going to slides in beside the one you're leaving. A new pager starts when
    // older days are loaded in front, so a page number never points at a different day.
    key(dates.firstOrNull()) {
        val pageBlur = remember { PageBlurCache() }
        val pager = rememberPagerState(initialPage = index.coerceAtLeast(0)) { dates.size }
        val shownDate = dates.getOrNull(pager.currentPage) ?: day.date
        LaunchedEffect(pager) {
            snapshotFlow { pager.settledPage }.collect { p ->
                datesNow.getOrNull(p)?.let { d -> if (d != selectedNow) selectNow(d) }
            }
        }
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.drop(1).collect {
                swipeHaptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                // A new day starts at its top, so its dates come back into view.
                settleHeader(0f)
            }
        }
        // A day picked on the week strip or calendar glides there; a far jump goes straight.
        LaunchedEffect(index) {
            if (index < 0 || index == pager.currentPage || pager.isScrollInProgress) return@LaunchedEffect
            if (kotlin.math.abs(index - pager.currentPage) <= 14) {
                pager.animateScrollToPage(index, animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 300f))
            } else {
                pager.scrollToPage(index)
            }
        }
        Box(Modifier.fillMaxSize().background(Palette.background)) {
            // The header's glass samples the pages alone, never itself.
            val under = LocalPageBackdrop.current ?: rememberGlassBackdrop(true)
            Box(Modifier.fillMaxSize().recordGlassBackdrop(under).background(Palette.background)) {
            HomeAppearanceBackdrop()

            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().nestedScroll(headerScroll),
                // Let the pager prefetch in the swipe direction. Keeping adjacent pages alive
                // also runs their chart animations and food collectors on a vertical scroll.
                beyondViewportPageCount = 0,
                key = { datesNow.getOrNull(it) ?: it },
            ) { p ->
                val pageDay = state.days.getOrNull(p) ?: return@HorizontalPager
                Box(Modifier.fillMaxSize().graphicsLayer { dayPageDepth(pager.currentPage - p + pager.currentPageOffsetFraction, pageBlur) }) {
                    HomeDayPage(
                        day = pageDay,
                        current = p == pager.settledPage,
                        state = state,
                        today = today,
                        zone = zone,
                        headerHeight = headerHeight,
                        bottomInset = bottomInset,
                        noData = noData,
                        bannerDismissed = bannerDismissed,
                        onDismissBanner = { bannerDismissed = true },
                        firstSyncDone = firstSyncDone,
                        compactHeader = compactHeader,
                        onOpenSetup = onOpenSetup,
                        layout = layout,
                        activityPromptDismissed = activityPromptDismissed,
                        onDismissActivityPrompt = { activityPromptDismissed = true },
                        onShareActivity = { shareActivity = true },
                        emptyOverview = emptyOverview,
                        onOpenBeta = { betaOpen = true },
                        aiReady = aiReady,
                        forecast = weather.forecast,
                        weatherArea = weather.area,
                        onEditSchedule = { editSchedule = true },
                        onOpen = onOpen,
                        onOpenCycle = onOpenCycle,
                        onOpenFood = onOpenFood,
                        onOpenCoach = onOpenCoach,
                        onOpenJournal = onOpenJournal,
                        onAskAtom = onAskAtom,
                        reviewOpen = reviewOpen,
                        onToggleReview = { reviewOpen = !reviewOpen },
                        onPlan = onPlan,
                        onOpenEditor = { editing = true },
                        onOpenCategories = { categories = true },
                    )
                }
            }
            }
            StatusBarScrim()
            androidx.compose.runtime.CompositionLocalProvider(
                io.github.neoruaa.glasmio.glass.LocalGlassBackdrop provides (under?.layer ?: io.github.neoruaa.glasmio.glass.LocalGlassBackdrop.current)) {
            // Feather scrolling cards under the pinned date.
            Box(Modifier.fillMaxWidth().onSizeChanged { headerPx = it.height }.graphicsLayer { translationY = headerShift }) {
                // The mask covered only a solid fill. Draw that fade directly, without an
                // offscreen texture or a destination-in blend on every header movement.
                val background = Palette.background
                Box(Modifier.matchParentSize().drawWithCache {
                    val fill = Brush.verticalGradient(
                        colors = listOf(background, background.copy(alpha = 0f)),
                        startY = (size.height - HEADER_FADE.toPx()).coerceAtLeast(0f),
                        endY = size.height.coerceAtLeast(1f),
                    )
                    onDrawBehind { drawRect(fill) }
                })
                Column(
                    Modifier
                        .padding(horizontal = 16.dp)
                        .padding(top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + 10.dp, bottom = HEADER_FADE + 4.dp),
                ) {
                    val nightStatus = checkInDate?.let { date ->
                        val openedAt = remember(date) { Instant.now() }
                        firstNightSync(state, date, openedAt)
                    }
                    if (nightStatus != null) FirstNightStatus(nightStatus)
                    var weekOpen by rememberSaveable { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.weight(1f).height(48.dp).pressSquish().combinedClickable(
                            role = Role.Button, onClickLabel = "Open calendar", onClick = onOpenCalendar,
                            onLongClickLabel = "Toggle week", onLongClick = { weekOpen = !weekOpen }),
                            verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                                val compact = maxWidth.value / density.fontScale < 208f
                                val label = remember(shownDate, today, compact) {
                                    when {
                                        !compact && shownDate.year == today.year -> metricDate(shownDate)
                                        shownDate == today -> "Today"
                                        else -> shownDate.format(java.time.format.DateTimeFormatter.ofPattern(
                                            if (shownDate.year == today.year) "d MMM" else "d MMM yy"))
                                    }
                                }
                                Text(label, fontFamily = Heading, fontSize = if (compact) 18.sp else 22.sp, letterSpacing = (-.4).sp,
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = Palette.textPrimary)
                            }
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = Palette.textSecondary)
                        }
                        ActionPair {
                            state.days.getOrNull(pager.currentPage)?.takeIf { it.date == shownDate }?.let { shown ->
                                DayShare(shown)
                            }
                            profileButton()
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(shownDate == today) {
                        Box(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            weather.chip()
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(weekOpen) {
                        Column {
                            Row(Modifier.fillMaxWidth().clickable(onClick = onOpenCalendar).padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center) {
                                Icon(Icons.Outlined.CalendarMonth, null, tint = Palette.textPrimary)
                                Text("  Open calendar", color = Palette.textPrimary)
                            }
                    val byDate = remember(state.days) { state.days.associateBy { it.date } }
                    HomeWeekStrip(
                        shown = shownDate,
                        today = today,
                        drift = { pager.currentPageOffsetFraction },
                        recovery = { d -> byDate[d]?.recovery?.let { r -> r / 100f to Palette.recovery(r) } },
                        hasData = { d -> byDate[d]?.let { it.hrSamples.isNotEmpty() || it.sleep != null || (it.steps ?: 0) > 0 } == true },
                        onSelect = onSelectDate,
                    )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            val compact by remember { androidx.compose.runtime.derivedStateOf { headerPx > 0 && headerShift <= -.85f * headerPx } }
            androidx.compose.animation.AnimatedVisibility(compact, enter = androidx.compose.animation.fadeIn(tween(140)),
                exit = androidx.compose.animation.fadeOut(tween(100))) {
                val base = Palette.background
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(base, base, base.copy(alpha = .92f), base.copy(alpha = 0f))))
                    .padding(top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding(), bottom = 14.dp)
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // As wide as the capsule opposite, so the title sits in the middle of the screen.
                    Box(Modifier.width(100.dp)) { TitleAction(Icons.Outlined.CalendarMonth, "Open calendar", onOpenCalendar) }
                    Text(if (shownDate == today) "Today" else shownDate.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")),
                        Modifier.weight(1f).clickable(role = Role.Button, onClick = onOpenCalendar).padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontFamily = Heading,
                        color = Palette.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    ActionPair {
                        state.days.getOrNull(pager.currentPage)?.let { DayShare(it) }
                        profileButton()
                    }
                }
            }
            }
        }
    }
}

/** One day's page: everything under the header, for [day]. */
@Composable
private fun HomeDayPage(
    day: DayMetrics,
    current: Boolean,
    state: UiState,
    today: LocalDate,
    zone: ZoneId,
    headerHeight: Dp,
    bottomInset: Dp,
    noData: Boolean,
    bannerDismissed: Boolean,
    onDismissBanner: () -> Unit,
    firstSyncDone: Boolean,
    compactHeader: Boolean,
    onOpenSetup: () -> Unit,
    layout: TodayLayout,
    activityPromptDismissed: Boolean,
    onDismissActivityPrompt: () -> Unit,
    onShareActivity: () -> Unit,
    emptyOverview: Boolean,
    onOpenBeta: () -> Unit,
    aiReady: Boolean,
    forecast: dev.watchtracker.data.weather.WeatherForecast?,
    weatherArea: String?,
    onEditSchedule: () -> Unit,
    onOpen: (Detail) -> Unit,
    onOpenCycle: () -> Unit,
    onOpenFood: () -> Unit,
    onOpenCoach: () -> Unit,
    onOpenJournal: () -> Unit,
    onAskAtom: (String) -> Unit,
    reviewOpen: Boolean,
    onToggleReview: () -> Unit,
    onPlan: (LocalDate, Boolean) -> Unit,
    onOpenEditor: () -> Unit,
    onOpenCategories: () -> Unit,
) {
    val planState = state.ai.plans[day.date]
    // The day's scores lead. What Atom noticed about them comes after, never above.
    fun androidx.compose.foundation.lazy.LazyListScope.noticed() {
        planState?.plan?.healthFlags?.takeIf { it.isNotEmpty() }?.let { flags ->
            item(key = "noticed", contentType = "noticed") {
                AtomNoticedCard(flags, day.date) { note ->
                    onAskAtom("You noticed this in my data for ${dayTitle(day.date, today).lowercase()}: \"${note.replace("**", "")}\". Look at my numbers behind it, explain what it means, and tell me what to do about it.")
                }
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = (headerHeight - HEADER_FADE).coerceAtLeast(0.dp),
            bottom = bottomInset + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "top_banner", contentType = "top_banner") {
            TopBanner(
                visible = noData && !bannerDismissed && firstSyncDone,
                title = if (compactHeader) "Watch setup" else "Connect your watch",
                message = if (compactHeader) "Tap to connect." else "Tap to set it up.",
                onTap = onOpenSetup,
                onDismiss = onDismissBanner,
                leading = { WatchGlyph() },
                autoDismissMillis = null,
            )
        }
        if (TodayCard.OVERVIEW in layout.hidden) noticed()
        layout.order.filterNot { it in layout.hidden }.forEach { card ->
            when (card) {
                TodayCard.OVERVIEW -> item(key = card.name, contentType = card.name) {
                    Column {
                        Rings(day, onOpen)
                        if (day.date == today && !noData && !state.syncFailed && !state.refreshing &&
                            day.workouts.isNotEmpty()) {
                            val completed = remember(day.workouts, state.lastUpdated) {
                                val now = Instant.now()
                                day.workouts.any { it.end > it.start && it.end <= now && it.end.atZone(zone).toLocalDate() == today }
                            }
                            AnimatedVisibility(completed && !activityPromptDismissed) {
                                WorkoutSharePrompt(
                                    preview = { if (current) onShareActivity() },
                                    dismiss = onDismissActivityPrompt,
                                )
                            }
                        }
                        if (current && day.date == today && homeBetaEligible(state, emptyOverview)) {
                            HomeBetaEntry(state.account?.sub, onOpenBeta)
                        }
                        if (day.date == today && current && aiReady) {
                            AtomTodayCard(state, onOpen, onOpenJournal, forecast = forecast,
                                weatherArea = weatherArea, onSchedule = onEditSchedule)
                        }
                        if (day.date == today && !noData) HomeRecords(state, today, zone)
                    }
                }.also { noticed() }
                TodayCard.STRESS -> item(key = card.name, contentType = card.name) { StressEnergy(state, day, onOpen, current) }
                TodayCard.HEALTH -> {
                    item(key = card.name, contentType = card.name) { HealthMonitorCard(state, day) { onOpen(Detail.HEALTH) } }
                    if (state.profile.cycleEnabled && day.date == today) item(key = "cycle-overview", contentType = "cycle-overview") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader("Cycle")
                            dev.watchtracker.ui.cycle.CycleCard(onOpenCycle)
                        }
                    }
                }
                TodayCard.FOOD -> item(key = card.name, contentType = card.name) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader("Nutrition")
                        EnergyBalanceCard(state, day, onOpenFood)
                    }
                }
                TodayCard.TRAINING -> item(key = card.name, contentType = card.name) {
                    CardioLoadCard(remember(state.days, day.date) { state.days.filter { it.date <= day.date } }, state.settings.maxHr)
                }
                TodayCard.SHORTCUTS -> item(key = card.name, contentType = card.name) { YourDay(state, day, onOpen, onOpenCoach, onOpenCycle, showCycle = TodayCard.HEALTH in layout.hidden) }
                TodayCard.ACTIVITY -> item(key = card.name, contentType = card.name) { ActivitiesCard(day, zone, onOpen, onOpenJournal, onOpenCoach, onOpenFood, state.raw) }
                TodayCard.SCHEDULE -> if (day.date == today || day.recovery != null) {
                    item(key = card.name, contentType = card.name) { GuidanceCard(state, day, zone, planState?.plan, onEditSchedule) }
                }
                TodayCard.DASHBOARD -> item(key = card.name, contentType = card.name) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader("My dashboard")
                        // The night's vitals already have a card when Health Monitor is on Home.
                        Dashboard(state, day, vitals = TodayCard.HEALTH in layout.hidden, onOpen = onOpen)
                    }
                }
            }
        }
        item(key = "my_day_header", contentType = "section_header") {
            SectionHeader("My Day") {
                TitleAction(Icons.Filled.Add, "Log journal", onOpenJournal)
            }
        }
        item(key = "my_day_review", contentType = "my_day_review") {
            val buddy = state.ai.buddy(state.ai.thread?.buddyIds?.firstOrNull() ?: Buddies.ATOM)
            val tint by androidx.compose.animation.animateColorAsState(
                Color((buddy?.color ?: AtomColor.SKY).hex), tween(380), label = "Review color",
            )
            Column(
                Modifier.fillMaxWidth().cardSurface(),
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .semantics { stateDescription = if (reviewOpen) "Expanded" else "Collapsed" }
                        .clickable(role = Role.Button, onClick = onToggleReview)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BuddyAvatar(buddy, 32.dp, thinking = aiReady && planState?.loading == true)
                    Spacer(Modifier.width(10.dp))
                    Text("Your day in review", Modifier.weight(1f), fontFamily = Heading,
                        fontSize = 16.sp, color = Palette.textPrimary)
                    val rotation = androidx.compose.animation.core.animateFloatAsState(
                        if (reviewOpen) 180f else 0f, tween(200), label = "Day review chevron",
                    )
                    Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp)
                        .graphicsLayer { rotationZ = rotation.value }, tint = Palette.textSecondary)
                }
                AnimatedVisibility(reviewOpen) {
                    DayReview(day, zone, planState, aiReady, tint, { onPlan(day.date, true) }, onOpenCoach)
                }
            }
        }
        item(key = "home_actions", contentType = "home_actions") {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                dev.watchtracker.ui.components.CardPill("Edit Home", onOpenEditor, quiet = true)
                dev.watchtracker.ui.components.CardPill("All categories", onOpenCategories, quiet = true)
            }
        }
    }
}

/** How far the header's bottom edge fades as cards scroll up under it. */
private val HEADER_FADE = 18.dp

/**
 * A page's depth while it moves: [offset] is how many pages it sits from the centre. Off-centre
 * pages sink back a little, dim and soften, so the day you're arriving at comes into focus.
 */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.dayPageDepth(offset: Float, cache: PageBlurCache) {
    val o = kotlin.math.abs(offset).coerceIn(0f, 1f)
    alpha = 1f - o * 0.45f
    val scale = 1f - o * 0.06f
    scaleX = scale
    scaleY = scale
    // Once the page has left the viewport there is nothing left to blur.
    renderEffect = if (o >= 1f) null else cache.effect(o * 22f)
}

/** Reuse the native effect across both sides of a swipe, at quarter-pixel intervals. */
private class PageBlurCache {
    private val effects = arrayOfNulls<androidx.compose.ui.graphics.RenderEffect>(22 * 4 + 1)

    fun effect(radius: Float): androidx.compose.ui.graphics.RenderEffect? {
        if (radius <= 0.6f || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return null
        val index = (radius * 4f).roundToInt()
        val r = index / 4f
        return effects[index] ?: androidx.compose.ui.graphics.BlurEffect(
            r, r, androidx.compose.ui.graphics.TileMode.Decal,
        ).also { effects[index] = it }
    }
}

/** Opens the editable activity preview. Export always requires a second, explicit action. */
@Composable
private fun WorkoutSharePrompt(preview: () -> Unit, dismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).cardSurface().padding(start = 14.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        dev.watchtracker.ui.workout.GlyphTile(Icons.Filled.Check, Color(0xFF2BC48A), 28.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("Workout logged", color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
            Text("Turn it into a picture", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        dev.watchtracker.ui.components.CardPill("Share", preview, quiet = true)
        IconButton(onClick = dismiss) {
            Icon(Icons.Outlined.Close, "Dismiss share suggestion", Modifier.size(18.dp), tint = Palette.textMuted)
        }
    }
}

/** Watch mark on a soft tile with an amber "waiting" dot, for the connect banner. */
@Composable
private fun WatchGlyph() {
    Box(Modifier.size(38.dp)) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(CardThemes.atom.fill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Watch, null, tint = CardThemes.atom.ink, modifier = Modifier.size(20.dp))
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 3.dp, y = (-3).dp)
                .size(11.dp)
                .clip(CircleShape)
                .background(Palette.surfaceHigh)
                .padding(2.dp)
                .clip(CircleShape)
                .background(Color(0xFFF2B33D)),
        )
    }
}

/** Consecutive days, ending today, with any sleep or heart-rate data. */
private fun streak(days: List<DayMetrics>, today: LocalDate): Int {
    val withData = days.filter { it.sleep != null || it.hrSamples.isNotEmpty() }.map { it.date }.toSet()
    var count = 0
    var d = today
    if (d !in withData) d = d.minusDays(1)
    while (d in withData) {
        count++
        d = d.minusDays(1)
    }
    return count
}

internal fun syncLabel(last: Instant, now: Instant): String {
    val minutes = Duration.between(last, now).toMinutes()
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 1440 -> "${minutes / 60}h ago"
        else -> "${minutes / 1440}d ago"
    }
}

@Composable
private fun Rings(day: DayMetrics, onOpen: (Detail) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().cardSurface()
            .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Detail.STRAIN, Detail.RECOVERY, Detail.SLEEP).forEachIndexed { index, metric ->
                if (index > 0) Box(Modifier.width(1.dp).height(136.dp).background(Palette.divider))
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).pressSquish().clickable(role = Role.Button) { onOpen(metric) }) {
                    val diameter = (maxWidth - 18.dp).coerceAtMost(106.dp)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        MetricDial(day, metric, diameter, neutral = Palette.isDark)
                        Spacer(Modifier.height(8.dp))
                        Text(metric.name.lowercase().replaceFirstChar { it.uppercase() }, fontFamily = Heading, fontSize = 16.sp, color = Palette.textSecondary)
                    }
                }
            }
        }
        val workout = day.workouts.maxByOrNull { it.end }
        if (workout != null || day.sleep != null) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                onOpen(if (workout != null) Detail.ACTIVITIES else Detail.SLEEP)
            }.padding(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (workout != null) Icons.Outlined.Bolt else Icons.Outlined.Bedtime, null,
                            tint = if (workout != null) Color(0xffff9900) else Color(0xff8279ee), modifier = Modifier.size(19.dp))
                        Text(" " + (workout?.title?.takeIf { it.isNotBlank() } ?: workout?.type ?: "Last sleep"),
                            fontFamily = Heading, fontSize = 16.sp, color = Palette.textPrimary)
                    }
                    val summary = if (workout != null) buildString {
                        append("You logged ${workout.duration.toMinutes()} minutes")
                        workout.avgHr?.let { append(" at an average of $it bpm") }
                        append(".")
                        day.strain?.let { append(" Your total strain reached ${it.oneDecimal()} out of ${Scoring.MAX_STRAIN.toInt()}.") }
                    } else day.sleep?.let { "You slept ${it.asleep.formatHm()}, covering ${it.performance}% of your ${it.need.formatHm()} sleep need." }.orEmpty()
                    Text(summary, fontSize = 16.sp, lineHeight = 23.sp, color = Palette.textPrimary)
                }
                Icon(Icons.Outlined.OpenInFull, null, Modifier.size(16.dp), tint = Palette.textSecondary)
            }
        }
    }
}

/** Lets a child ignore the parent's horizontal padding so it runs edge to edge. */
internal fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra, minWidth = constraints.minWidth + extra))
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}

private val CardShape = RoundedCornerShape(22.dp)

/** Swipeable row of vivid category cards, one per area of the day. */
@Composable
private fun YourDay(state: UiState, day: DayMetrics, onOpen: (Detail) -> Unit, onOpenCoach: () -> Unit, onOpenCycle: () -> Unit, showCycle: Boolean = true) {
    val zone = ZoneId.systemDefault()
    val target = (state.ai.plans[day.date]?.plan?.strainTarget ?: day.recovery?.let(Coach::strainTarget))
    val isToday = day.date == LocalDate.now(zone)
    val nightsToGo = remember(state.days) { Readiness.nightsToGo(state.days) }
    Column {
        SectionHeader("Metric shortcuts")
        Spacer(Modifier.height(8.dp))
        // Edge to edge, snapping card by card so a card never rests half cut by the screen edge.
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(
                rowState,
                androidx.compose.foundation.gestures.snapping.SnapPosition.Start,
            ),
            modifier = Modifier.bleed(16.dp),
        ) {
            item(key = "sleep", contentType = "pattern_card") {
                PatternCard(
                    CardThemes.sleep, "Sleep",
                    day.sleep?.asleep?.let { "${it.toHours()}h ${it.toMinutes() % 60}m" } ?: "—",
                    day.sleep?.let { "${it.performance}% of your need" } ?: if (isToday) "After tonight" else "Not tracked",
                    { onOpen(Detail.SLEEP) }, Modifier.pressSquish(), seed = 0,
                )
            }
            item(key = "recovery", contentType = "pattern_card") {
                PatternCard(
                    CardThemes.recovery, "Recovery",
                    day.recovery?.let { "$it%" } ?: "—",
                    day.recovery?.let { RecoveryZone.of(it).headline } ?: "After your first night",
                    { onOpen(Detail.RECOVERY) }, Modifier.pressSquish(), seed = 1,
                )
            }
            item(key = "strain", contentType = "pattern_card") {
                PatternCard(
                    CardThemes.strain, "Strain",
                    day.strain?.oneDecimal() ?: "—",
                    when {
                        target != null -> "Target ${target.start.roundToInt()} to ${target.endInclusive.roundToInt()}"
                        day.strain == null -> if (isToday) "Wear it today" else "No heart rate"
                        else -> "Load from heart rate"
                    },
                    { onOpen(Detail.STRAIN) }, Modifier.pressSquish(), seed = 2,
                )
            }
            item(key = "stress", contentType = "pattern_card") {
                PatternCard(
                    CardThemes.stress, "Stress",
                    day.stress?.let { StressLevel.of(it.average).label } ?: "—",
                    day.stress?.let { "Avg ${it.average.oneDecimal()} of 3" } ?: "Needs heart rate",
                    { onOpen(Detail.STRESS) }, Modifier.pressSquish(), seed = 0,
                )
            }
            if (showCycle && state.profile.cycleEnabled && isToday) item(key = "cycle", contentType = "cycle_card") { dev.watchtracker.ui.cycle.CycleCard(onOpenCycle, compact = true) }
            item(key = "health", contentType = "pattern_card") {
                val measured = remember(state.days, day.date) {
                    HealthMonitor.vitals(state.days, day.date).filter {
                        it.status == VitalStatus.IN_RANGE || it.status == VitalStatus.OUT_OF_RANGE
                    }
                }
                val inRange = measured.count { it.status == VitalStatus.IN_RANGE }
                PatternCard(
                    CardThemes.health, "Health",
                    if (measured.isEmpty()) "—" else "$inRange/${measured.size}",
                    if (measured.isEmpty()) "Needs a night of vitals" else "Vitals in your range",
                    { onOpen(Detail.HEALTH) }, Modifier.pressSquish(), seed = 1,
                )
            }
            item(key = "energy", contentType = "pattern_card") {
                val energy = energyOn(state, day)
                PatternCard(
                    CardThemes.goals, "Energy",
                    energy?.score?.toString() ?: "—",
                    energy?.let { if (it.source == dev.watchtracker.domain.EnergySource.SAMSUNG) "From Samsung Health" else "Estimated score" } ?: nightsToGo,
                    { onOpen(Detail.ENERGY) }, Modifier.pressSquish(), seed = 1,
                )
            }
            item(key = "bio_age", contentType = "pattern_card") {
                PatternCard(
                    CardThemes.recovery, "Bio age",
                    state.bioAge?.biological?.let { "%.1f".format(java.util.Locale.US, it) } ?: "—",
                    state.bioAge?.let { if (it.delta < 0) "Younger than you" else "Older than you" } ?: nightsToGo,
                    { onOpen(Detail.BODY) }, Modifier.pressSquish(), seed = 0,
                )
            }
            item(key = "goals", contentType = "pattern_card") {
                val goals = remember(state.goals, state.days, day.date, zone) {
                    state.goals.map { Goals.progress(it, state.days, day.date, zone) }
                }
                PatternCard(
                    if (goals.isEmpty()) CardThemes.goals.copy(glyph = dev.watchtracker.ui.components.Glyph.PLUS) else CardThemes.goals, "Goals",
                    if (goals.isEmpty()) "—" else "${goals.count { it.met }}/${goals.size}",
                    if (goals.isEmpty()) "Add a goal" else "Met today",
                    onOpenCoach, Modifier.pressSquish(), seed = 2,
                )
            }
        }
    }
}

/** Use the entered duration, never a synthetic workout score or heart rate. */
@Composable
internal fun ManualActivityTimelineRow(entry: ManualActivity, zone: ZoneId, open: () -> Unit) {
    val style = dev.watchtracker.ui.components.activityStyle(entry.type)
    TodayActivityRow(
        style.color, style.icon, entry.title, "${entry.start.formatCompact(zone)} · Manual",
        Duration.ofMinutes(entry.minutes.toLong()).formatHm(), onClick = open,
    )
}

/** Sleep and workouts as tappable rows with coloured chips, plus quick actions. */
@Composable
private fun ActivitiesCard(
    day: DayMetrics,
    zone: ZoneId,
    onOpen: (Detail) -> Unit,
    onOpenJournal: () -> Unit,
    onOpenCoach: () -> Unit,
    onOpenFood: () -> Unit,
    raw: dev.watchtracker.domain.RawHealthData?,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sample = homeMealSample()
    val store = if (sample == null) remember(context) { dev.watchtracker.data.food.FoodStore(context) } else null
    val photos = remember(store) { store?.let { dev.watchtracker.ui.food.MealPhotos(it) } }
    val foods = sample ?: store?.entries?.collectAsStateWithLifecycle()?.value.orEmpty()
    val meals = remember(foods, day.date, zone) { timelineMeals(foods, day.date, zone) }
    val workouts = remember(day.workouts) { day.workouts.groupBy { it.start } }
    val manual by manualActivityModel().log.entries.collectAsStateWithLifecycle()
    val logged = remember(manual, day.date, zone) {
        manual.filter { it.start.atZone(zone).toLocalDate() == day.date }.groupBy { it.start }
    }
    var selectedLog by rememberSaveable(day.date) { mutableStateOf<String?>(null) }
    selectedLog?.let { id ->
        ManualActivitySheet(onDismiss = { selectedLog = null }, selectedId = id, zone = zone)
    }
    val naps = remember(raw?.sleep, day.date, zone) {
        timelineNaps(raw?.sleep.orEmpty(), day.date, zone).groupBy { it.start }
    }
    var selectedNap by remember(day.date) { mutableStateOf<SleepSession?>(null) }
    selectedNap?.let { nap ->
        NapDetails(nap, zone, raw?.heartRate ?: day.hrSamples, active = true, edit = null, close = { selectedNap = null })
    }
    val times = remember(meals, workouts, logged, naps, day.sleep?.start) {
        (meals.keys + workouts.keys + logged.keys + naps.keys + listOfNotNull(day.sleep?.start)).sortedDescending()
    }
    Column {
        SectionHeader("Timeline") {
            TitleAction(Icons.Outlined.OpenInFull, "All activities", { onOpen(Detail.ACTIVITIES) })
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (times.isEmpty()) Text("Your meals, sleep and workouts will appear here.",color = Palette.textSecondary)
            times.forEach { at ->
                meals[at].orEmpty().forEach { meal -> TimelineMeal(meal, photos, zone, onOpenFood) }
                day.sleep?.takeIf { it.start == at }?.let { SleepActivityRow(it, zone) { onOpen(Detail.SLEEP) } }
                naps[at].orEmpty().forEach { nap ->
                    TodayActivityRow(Palette.sleep, Icons.Outlined.Bedtime, "Nap",
                        "${nap.start.formatCompact(zone)} to ${nap.end.formatCompact(zone)}",
                        nap.napAsleep().formatHm(), onClick = { selectedNap = nap })
                }
                logged[at].orEmpty().forEach { entry ->
                    ManualActivityTimelineRow(entry, zone) { selectedLog = entry.id }
                }
                workouts[at].orEmpty().forEach { w ->
                    val style = dev.watchtracker.ui.components.activityStyle(w.title ?: w.type)
                    TodayActivityRow(style.color, style.icon, w.title ?: w.type,
                        "${w.start.formatCompact(zone)} to ${w.end.formatCompact(zone)}" + (w.strain?.let { " · strain ${it.oneDecimal()}" } ?: ""),
                        w.duration.formatHm(), onClick = {
                            if (sample == null) ActivitySelection.pending = w.start
                            onOpen(Detail.ACTIVITIES)
                        })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Log habits", onOpenJournal, Modifier.weight(1f), primary = false, icon = Icons.Filled.Add)
            PillButton("Ask Atom", onOpenCoach, Modifier.weight(1f), primary = false, leading = { dev.watchtracker.ui.atom.Atom(size = 22.dp, appear = false) })
        }
    }
}

/** Strain target and tonight's bedtime in one card. */
@Composable
private fun GuidanceCard(state: UiState, day: DayMetrics, zone: ZoneId, plan: AiPlan?, onEditBedtime: () -> Unit) {
    val today = LocalDate.now(zone)
    val coaching = remember(day, state.days, today, zone, plan, state.settings) {
        Coach.forDay(day, state.days.filter { it.date <= day.date }, today, zone, plan, state.settings)
    }
    if (coaching.strainTarget == null && coaching.bedtime == null) return
    CoachPanel(day, coaching, onEditBedtime = onEditBedtime, ownSchedule = state.settings.bedtime != null)
}

/** A local summary stays available without consent, while loading and if the plan fails. */
private fun localDayReview(day: DayMetrics, manualMinutes: Long): String {
    val sleep = day.sleep?.let {
        val gap = it.need.toMinutes() - it.asleep.toMinutes()
        val comparison = when {
            it.need.isZero || it.need.isNegative -> ""
            gap > 0 -> ", **${Duration.ofMinutes(gap).formatHm()}** short of your sleep goal"
            else -> " and met your sleep goal"
        }
        "You slept **${it.asleep.formatHm()}**$comparison."
    }
    val movement = when {
        manualMinutes > 0 -> "You logged **${Duration.ofMinutes(manualMinutes).formatHm()}** of activity manually."
        day.workouts.isNotEmpty() -> {
            val count = day.workouts.size
            val elapsed = day.workouts.fold(Duration.ZERO) { total, workout -> total.plus(workout.duration) }
            if (count == 1) "Your workout lasted **${elapsed.formatHm()}**."
            else "Your **$count workouts** totaled **${elapsed.formatHm()}**."
        }
        day.steps != null -> "You took **${day.steps.grouped()} steps**."
        else -> null
    }
    val recovery = day.recovery?.let { "Your recovery was **$it%**." }
    val strain = day.strain?.let { "Your strain was **${it.oneDecimal()}**." }
    val heart = day.restingHr?.let { "Your ${if (day.restingHrEstimated) "estimated " else ""}resting heart rate was **$it bpm**." }
    return listOfNotNull(sleep, movement, recovery, strain, heart).take(2).joinToString(" ")
        .ifBlank { "Log an activity or sync your watch to see a summary for this day." }
}

@Composable
private fun DayReview(
    day: DayMetrics, zone: ZoneId, planState: PlanState?, aiReady: Boolean, tint: Color,
    onRegenerate: () -> Unit, onSetup: () -> Unit,
) {
    val accent = lerp(tint, Palette.textPrimary, if (Palette.isDark) .45f else .60f)
    val plan = planState?.plan?.takeIf { aiReady }
    Column(Modifier.fillMaxWidth().easeHeight(tween(250))
        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        if (plan != null) {
            Text(emphasized(plan.headline, accent), fontFamily = Heading, fontSize = 17.sp,
                lineHeight = 23.sp, color = Palette.textPrimary)
            if (plan.focus.isNotEmpty()) Spacer(Modifier.height(6.dp))
            plan.focus.forEachIndexed { i, action ->
                if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 34.dp).height(1.dp).background(Palette.divider))
                Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(24.dp).background(tint.copy(.18f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontFamily = Heading, fontSize = 13.sp, color = accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(emphasized(action, accent), style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                        color = Palette.textPrimary)
                }
            }
        } else {
            val manual by manualActivityModel().log.entries.collectAsStateWithLifecycle()
            val minutes = remember(manual, day.date, zone) {
                manual.sumOf { if (it.start.atZone(zone).toLocalDate() == day.date) it.minutes.toLong() else 0L }
            }
            val summary = remember(day, minutes) { localDayReview(day, minutes) }
            Text(emphasized(summary, accent), style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp, lineHeight = 21.sp), color = Palette.textPrimary)
            when {
                !aiReady -> ReviewAction("Set up Atom", accent, onSetup)
                planState?.loading == true -> {
                    ThinkingDots(Modifier.padding(top = 10.dp), "Preparing your plan")
                }
                planState?.error != null -> {
                    Text(planState.error, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = Palette.critical)
                    ReviewAction("Try again", accent, onRegenerate)
                }
                else -> ReviewAction("Get daily plan", accent, onRegenerate)
            }
        }
    }
}

@Composable
private fun ReviewAction(label: String, accent: Color, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) {
        Text(label, fontFamily = Heading, fontSize = 14.sp, color = accent)
        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(-90f), tint = accent)
    }
}

/** Render the same content used by the selected day without allowing navigation from the editor. */
@Composable
internal fun HomeCardPreview(card: TodayCard, state: UiState) {
    val day = state.selectedDay ?: state.days.lastOrNull()
    if (day == null) {
        Text("Sync health data to preview this card.", color = Palette.textSecondary)
        return
    }
    val zone = ZoneId.systemDefault()
    when (card) {
        TodayCard.OVERVIEW -> Rings(day, {})
        TodayCard.STRESS -> StressEnergy(state, day, {}, false, showTitle = false)
        TodayCard.HEALTH -> HealthMonitorCard(state, day, showTitle = false) {}
        TodayCard.FOOD -> EnergyBalanceCard(state, day) {}
        TodayCard.TRAINING -> CardioLoadCard(remember(state.days, day.date) { state.days.filter { it.date <= day.date } }, state.settings.maxHr)
        TodayCard.SHORTCUTS -> YourDay(state, day, {}, {}, {})
        TodayCard.ACTIVITY -> ActivitiesCard(day, zone, {}, {}, {}, {}, state.raw)
        TodayCard.SCHEDULE -> {
            val plan = state.ai.plans[day.date]?.plan
            val coaching = remember(day, state.days, plan, state.settings) {
                Coach.forDay(day, state.days.filter { it.date <= day.date }, LocalDate.now(zone), zone, plan, state.settings)
            }
            if (coaching.strainTarget == null && coaching.bedtime == null) {
                Text("Guidance appears when sleep or recovery data is available.", color = Palette.textSecondary)
            } else CoachPanel(day, coaching, onEditBedtime = {}, ownSchedule = state.settings.bedtime != null)
        }
        TodayCard.DASHBOARD -> Dashboard(state, day) {}
    }
}
