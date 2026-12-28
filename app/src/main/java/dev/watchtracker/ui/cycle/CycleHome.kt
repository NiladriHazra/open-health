package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.easeHeight
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.inProgress
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.cycle.Contraceptive
import dev.watchtracker.domain.cycle.CycleSetup
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.CycleBand
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.CycleTrends
import dev.watchtracker.domain.cycle.Symptom
import dev.watchtracker.domain.cycle.DayMark
import dev.watchtracker.domain.cycle.DeviationMetric
import dev.watchtracker.domain.cycle.DeviationSeries
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.ThinkingDots
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Phase colours, shared by the scroller, the bands and every cycle chart. */
internal object PhaseInk {
    val period = Color(0xFFF2559A)
    val follicular = Color(0xFFA493F0)
    val ovulatory = Color(0xFF34B6EA)
    val luteal = Color(0xFF3FC1A6)
    val today = Color(0xFF6E7BF2)

    fun of(band: CycleBand?): Color = when (band) {
        CycleBand.PERIOD -> period
        CycleBand.FOLLICULAR -> follicular
        CycleBand.OVULATORY -> ovulatory
        CycleBand.LUTEAL -> luteal
        null -> Palette.textMuted
    }
}

private val longDate = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
private val shortDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

private const val PAST_DAYS = 120L
internal const val FUTURE_DAYS = 45L
private val PILL_W = 58.dp

internal fun variabilityLabel(sd: Double?): String = when {
    sd == null -> "—"
    sd == 0.0 -> "0 days"
    sd < 1.0 -> "<1 day"
    sd.roundToInt() == 1 -> "±1 day"
    else -> "±${sd.roundToInt()} days"
}

/**
 * Cycle: a scroller of day pills with each day's flow drawn as a glowing dot and the
 * phases as a band underneath, then the selected day's log, Atom's read on it, the next-period
 * prediction, the cycle summary, contraception, and how temperature, HRV, resting heart rate and
 * recovery move against the user's own baseline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CycleScreen(onBack: () -> Unit, days: List<DayMetrics> = emptyList()) {
    BackHandler(onBack = onBack)
    val vm: CycleViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val insights by vm.insight.collectAsState()
    LaunchedEffect(days) { vm.ensureLoaded(days) }
    val grant = androidx.activity.compose.rememberLauncherForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) { vm.refresh() }

    CycleDetail(
        state, insights, onBack, vm::loadInsight, vm::startPeriod, vm::endPeriod, vm::deletePeriod, vm::saveDay,
        onConnect = { if (state.healthConnect && state.missing.isNotEmpty()) grant.launch(state.missing) },
        onConfigure = vm::configure, onMethods = vm::saveMethods,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CycleDetail(
    state: CycleUiState,
    insights: Map<LocalDate, CycleInsightText>,
    onBack: () -> Unit,
    loadInsight: (LocalDate) -> Unit,
    startPeriod: (LocalDate) -> Unit,
    endPeriod: (LocalDate) -> Unit,
    deletePeriod: (LocalDate) -> Unit,
    saveDay: (DayLog) -> Unit,
    onConnect: () -> Unit,
    onConfigure: suspend (CycleSetup, Set<LocalDate>, Boolean) -> Unit,
    onMethods: suspend (List<Contraceptive>) -> Unit,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
) {
    val today = state.outlook?.today ?: LocalDate.now()
    // A calendar jump can land years outside the initial strip. Keep the list bounded.
    var anchor by rememberSaveable(today) { mutableStateOf(today) }
    var jump by remember { mutableStateOf(0) }
    val dates = remember(anchor, today) {
        val end = minOf(FUTURE_DAYS, java.time.temporal.ChronoUnit.DAYS.between(anchor, today.plusDays(FUTURE_DAYS)))
        (-PAST_DAYS..end).map { anchor.plusDays(it) }
    }
    var selected by rememberSaveable { mutableStateOf(today.toString()) }
    val selectedDate = LocalDate.parse(selected)
    var logDate by rememberSaveable { mutableStateOf<String?>(null) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var openTrend by rememberSaveable { mutableStateOf<String?>(null) }
    var setupOpen by rememberSaveable { mutableStateOf(false) }
    var methodEditor by rememberSaveable { mutableStateOf<Int?>(null) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selectedDate, state.bands, state.cycleConsent) { loadInsight(selectedDate) }

    val outlook = state.outlook
    val density = LocalDensity.current
    // 0 while the big title is on screen, 1 once it has scrolled under the bar.
    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / with(density) { 64.dp.toPx() }).coerceIn(0f, 1f)
        }
    }
    val barHeight = 60.dp
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        // Soft pink and lavender wash behind the top of the screen.
        Box(
            Modifier.fillMaxWidth().height(420.dp).background(
                Brush.verticalGradient(
                    listOf(PhaseInk.period.copy(alpha = if (Palette.isDark) 0.16f else 0.14f), PhaseInk.follicular.copy(alpha = 0.08f), Color.Transparent),
                ),
            ),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Fade the list out as it slides under the pinned bar.
                    val solid = (statusTop + barHeight * 0.55f).toPx()
                    val clear = (statusTop + barHeight + 22.dp).toPx()
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, solid / size.height to Color.Transparent, clear / size.height to Color.Black, 1f to Color.Black),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                    )
                },
            contentPadding = PaddingValues(
                top = statusTop + barHeight,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                Column(
                    Modifier.fillMaxWidth().graphicsLayer {
                        alpha = 1f - collapse
                        val k = 1f - 0.12f * collapse
                        scaleX = k; scaleY = k
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Cycle", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp), color = Palette.textPrimary)
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).clickable { calendarOpen = true }.padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (selectedDate == today) "Today, ${selectedDate.format(dayMonth)}" else selectedDate.format(longDate), style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
                        Icon(Icons.Filled.KeyboardArrowDown, "Pick a date", Modifier.size(18.dp), tint = Palette.textSecondary)
                    }
                }
            }
            item(key = "dayline") {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                    val dayTitle = if (selectedDate == today && outlook?.cycleStart != null && !outlook.onPeriod) {
                        buildAnnotatedString { append(headline(outlook)) }
                    } else dayLine(selectedDate, state.bands)
                    Text(dayTitle, Modifier.padding(horizontal = 40.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, textAlign = TextAlign.Center)
                    Box(Modifier.align(Alignment.CenterEnd)) {
                        if (selectedDate <= today) RoundButton(Icons.AutoMirrored.Filled.ArrowForward, "Log this day", { logDate = selected }, size = 34.dp)
                    }
                }
            }
            item(key = "scroller") {
                DayScroller(
                    dates = dates,
                    jump = jump,
                    startIndex = dates.indexOf(selectedDate).coerceAtLeast(0),
                    today = today,
                    mark = { d -> outlook?.let { CycleMath.dayMark(d, it, state.forecast) } ?: DayMark.NONE },
                    band = { state.bands[it] },
                    onSelect = { selected = it.toString() },
                )
            }
            if (selectedDate <= today) item(key = "day") {
                DayCard(
                    date = selectedDate,
                    flow = state.data.flow[selectedDate]?.label ?: if (outlook?.periods?.any { it.contains(selectedDate, today) } == true) "Period" else null,
                    symptoms = state.data.logs[selectedDate]?.symptoms.orEmpty(),
                    onLog = { logDate = selected },
                )
            }
            if (state.bands[selectedDate] != null) item(key = "insight") { InsightCard(insights[selectedDate], state.bands[selectedDate]) }
            if ((outlook?.cycleStart == null || state.log.setup == null) && !state.loading) {
                item(key = "start") { StartCard(state.log.setup == null) { if (state.log.setup == null) setupOpen = true else logDate = today.toString() } }
            }
            outlook?.nextPeriod?.let { next -> item(key = "prediction") { PredictionCard(next.date, next.earliest, next.latest) } }
            if (outlook?.cycleStart != null) item(key = "summary") { SummaryCard(state) }
            if (state.log.days.isNotEmpty()) item(key = "history") {
                Card(Modifier.clickable { historyOpen = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Drop(PhaseInk.period, Modifier.size(22.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text("Log history", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            Text(loggedDaysLabel(state.log.days.size), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        }
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = Palette.textMuted)
                    }
                }
            }
            item(key = "contra") {
                val latest = state.methods.withIndex().maxByOrNull { it.value.start ?: LocalDate.MIN }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionTitle("Contraception")
                    if (latest != null) {
                        Row(Modifier.clip(CircleShape).clickable(role = Role.Button) { methodEditor = METHOD_HISTORY }
                            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("See all", color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textSecondary)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (latest != null) {
                    ContraceptionCard(latest.value, today) { methodEditor = latest.index }
                    Spacer(Modifier.height(8.dp))
                }
                ContraceptionCard(null, today) { methodEditor = NEW_METHOD }
            }
            if (!state.loading) {
                item(key = "trends") { SectionTitle("Trends") }
                state.trends.forEach { s ->
                    item(key = "trend_${s.metric.name}") {
                        TrendCard(s) { openTrend = s.metric.name }
                    }
                }
            }
            item(key = "disclaimer") {
                Text(CYCLE_DISCLAIMER, Modifier.fillMaxWidth().padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, textAlign = TextAlign.Center)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = statusTop).height(barHeight).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                // The small title only appears once the big one has scrolled away.
                Column(
                    Modifier.graphicsLayer { alpha = ((collapse - 0.55f) / 0.45f).coerceIn(0f, 1f); translationY = (1f - collapse) * 10.dp.toPx() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Cycle", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                }
            }
            Row(
                Modifier.shadow(2.dp, RoundedCornerShape(50), ambientColor = Color.Black.copy(alpha = 0.08f)).clip(RoundedCornerShape(50)).background(Palette.surface),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTap(Icons.Outlined.Info, "About cycle tracking") { aboutOpen = true }
                IconTap(Icons.Outlined.Tune, "Cycle settings") { setupOpen = true }
            }
        }
    }

    if (historyOpen && outlook != null) {
        CycleHistorySheet(state.log.days.values, editing = logDate != null, onEdit = { logDate = it.toString() }) { historyOpen = false }
    }
    logDate?.let(LocalDate::parse)?.let { d ->
        if (outlook != null) LogSheet(d, outlook, state.log, state.data.logs[d], startPeriod, endPeriod, deletePeriod, saveDay) { logDate = null }
    }
    openTrend?.let { name ->
        DeviationSheet(
            series = state.trends,
            initial = DeviationMetric.valueOf(name),
            cycleStart = outlook?.cycleStart,
            onDismiss = { openTrend = null },
        )
    }
    if (setupOpen) CycleSetupSheet(state, onConnect = onConnect, onSave = onConfigure, onComplete = { setup ->
        setupOpen = false
        if (setup.usesContraception && state.methods.isEmpty()) methodEditor = NEW_METHOD
    }) { setupOpen = false }
    methodEditor?.let { index ->
        ContraceptionSheet(state.methods, onSave = onMethods, initialEditor = index) { methodEditor = null }
    }
    if (calendarOpen && outlook != null) CalendarSheet(outlook, state.forecast, selectedDate, state.log.days.keys, onPick = {
        anchor = it
        jump++
        selected = it.toString()
        calendarOpen = false
    }) { calendarOpen = false }
    if (aboutOpen) AboutSheet { aboutOpen = false }
}

/** "Day 3 of period", "Day 9 of follicular phase"; counts days since the phase began. */
private fun dayLine(date: LocalDate, bands: Map<LocalDate, CycleBand>): androidx.compose.ui.text.AnnotatedString {
    val band = bands[date] ?: return buildAnnotatedString { append("Log your period to see your phase") }
    val n = generateSequence(date) { it.minusDays(1) }.takeWhile { bands[it] == band }.take(60).count()
    return buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Day $n") }
        withStyle(SpanStyle(color = Palette.textSecondary)) { append(if (band == CycleBand.PERIOD) " of period" else " of ${band.label.lowercase()} phase") }
    }
}

// ---------------------------------------------------------------------------------------------
// Day scroller.
// ---------------------------------------------------------------------------------------------

@Composable
private fun DayScroller(
    dates: List<LocalDate>,
    jump: Int,
    startIndex: Int,
    today: LocalDate,
    mark: (LocalDate) -> DayMark,
    band: (LocalDate) -> CycleBand?,
    onSelect: (LocalDate) -> Unit,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val fling = rememberSnapFlingBehavior(list, SnapPosition.Center)
    var centred by remember(dates, jump) { mutableStateOf(startIndex) }
    // Center the new selection before listening to scroll updates from the previous month.
    LaunchedEffect(dates, jump) {
        list.scrollToItem(startIndex)
        snapshotFlow {
            val info = list.layoutInfo
            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - mid) }?.index
        }.collect { i ->
            if (i != null && i != centred) {
                centred = i
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSelect(dates[i])
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val side = ((maxWidth - PILL_W) / 2).coerceAtLeast(0.dp)
        LazyRow(state = list, flingBehavior = fling, modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = side)) {
            itemsIndexed(dates, key = { _, d -> d.toEpochDay() }) { i, d ->
                DayPill(
                    date = d,
                    mark = mark(d),
                    band = band(d),
                    prevBand = dates.getOrNull(i - 1)?.let(band),
                    nextBand = dates.getOrNull(i + 1)?.let(band),
                    showLabel = band(d)?.let { b -> isSegmentMiddle(dates, i, b, band) } == true,
                    isToday = d == today,
                    centred = i == centred,
                    onClick = {
                        scope.launch {
                            list.animateScrollToItem(i)
                        }
                    },
                )
            }
        }
        // The marker over the centre.
        Canvas(Modifier.align(Alignment.TopCenter).size(10.dp, 8.dp)) {
            val p = Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }
            drawPath(p, PhaseInk.period)
        }
    }
}

/** True for the day that sits in the middle of its run of [b], where the phase name is drawn. */
private fun isSegmentMiddle(dates: List<LocalDate>, i: Int, b: CycleBand, band: (LocalDate) -> CycleBand?): Boolean {
    var s = i
    while (s > 0 && band(dates[s - 1]) == b) s--
    var e = i
    while (e < dates.size - 1 && band(dates[e + 1]) == b) e++
    return i == (s + e) / 2
}

@Composable
private fun DayPill(
    date: LocalDate,
    mark: DayMark,
    band: CycleBand?,
    prevBand: CycleBand?,
    nextBand: CycleBand?,
    showLabel: Boolean,
    isToday: Boolean,
    centred: Boolean,
    onClick: () -> Unit,
) {
    val lift by animateFloatAsState(if (centred) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "lift")
    Column(Modifier.width(PILL_W), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(1.5.dp, 7.dp).background(Palette.textMuted.copy(alpha = 0.5f)))
        Spacer(Modifier.height(8.dp))
        val shape = dev.watchtracker.ui.components.CardShape
        Column(
            Modifier
                .padding(horizontal = 4.dp)
                .fillMaxWidth()
                .height(112.dp)
                .offset(y = (-3 * lift).dp)
                .cardSurface(shape)
                .clickable(role = Role.Button, onClickLabel = "Select ${date.format(shortDate)}", onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            Text(date.dayOfWeek.getDisplayName(DayStyle.NARROW, Locale.US), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
            Text("${date.dayOfMonth}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium), color = Palette.textPrimary)
            Spacer(Modifier.weight(1f))
            DayDot(mark, isToday)
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(10.dp))
        // The phase band: one slice per day, rounded where the phase starts and ends.
        Box(Modifier.fillMaxWidth().height(22.dp), contentAlignment = Alignment.Center) {
            if (band != null) {
                val c = PhaseInk.of(band)
                val startCap = prevBand != band
                val endCap = nextBand != band
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = if (startCap) 4.dp else 0.dp, end = if (endCap) 4.dp else 0.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(topStart = if (startCap) 9.dp else 0.dp, bottomStart = if (startCap) 9.dp else 0.dp, topEnd = if (endCap) 9.dp else 0.dp, bottomEnd = if (endCap) 9.dp else 0.dp))
                        .background(Brush.verticalGradient(listOf(c.copy(alpha = 0.95f), c.copy(alpha = 0.75f)))),
                )
                if (showLabel) {
                    Text(
                        band.label,
                        Modifier.wrapContentWidth(unbounded = true),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The day's flow dot: a glowing pink disc on period days, an outline for predictions, grey otherwise. */
@Composable
private fun DayDot(mark: DayMark, isToday: Boolean) {
    Canvas(Modifier.size(34.dp)) {
        val c = center
        val r = size.minDimension / 2
        val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.6.dp.toPx()))
        val ringColor = if (isToday) PhaseInk.today else Palette.textMuted.copy(alpha = 0.45f)
        drawCircle(ringColor, r - 1.dp.toPx(), c, style = Stroke(1.4.dp.toPx(), pathEffect = dash))
        val inner = r - 5.dp.toPx()
        when (mark) {
            DayMark.PERIOD -> {
                drawCircle(Brush.radialGradient(listOf(PhaseInk.period.copy(alpha = 0.45f), Color.Transparent), c, inner * 1.6f), inner * 1.6f, c)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFF3E8A), Color(0xFFF77DB4), Color(0xFFF7A6CA)), c, inner), inner, c)
            }
            DayMark.PREDICTED_PERIOD -> {
                drawCircle(PhaseInk.period.copy(alpha = 0.16f), inner, c)
                drawCircle(PhaseInk.period.copy(alpha = 0.7f), inner, c, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
            }
            DayMark.OVULATION -> {
                drawCircle(Brush.radialGradient(listOf(PhaseInk.ovulatory.copy(alpha = 0.4f), Color.Transparent), c, inner * 1.5f), inner * 1.5f, c)
                drawCircle(Brush.radialGradient(listOf(Color(0xFF1FA6E0), Color(0xFF8AD6F5)), c, inner), inner, c)
            }
            DayMark.FERTILE -> drawCircle(PhaseInk.ovulatory.copy(alpha = 0.28f), inner, c)
            DayMark.NONE -> drawCircle(Palette.track, inner, c)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Cards.
// ---------------------------------------------------------------------------------------------

@Composable
private fun Card(modifier: Modifier = Modifier, border: Color? = null, content: @Composable () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Column(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .cardSurface(shape)
            .then(if (border != null) Modifier.border(1.5.dp, border, shape) else Modifier.hairline(shape))
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 20.dp, top = 10.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayCard(date: LocalDate, flow: String?, symptoms: Set<Symptom>, onLog: () -> Unit) {
    Card(Modifier.clickable(onClick = onLog)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(date.format(shortDate), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(2.dp))
        AnimatedContent(flow, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "flow") { f ->
            Text(
                when (f) { null -> "No flow logged"; "Period", "No flow", "Spotting" -> f; else -> "$f flow" },
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp),
                color = Palette.textPrimary,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (symptoms.isEmpty()) Text("No symptoms logged", style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium, color = Palette.textSecondary)
                symptoms.forEach { symptom ->
                    Row(Modifier.clip(CircleShape).background(cycleSymptomInk.copy(.10f))
                        .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        SymptomGlyph(symptom, cycleSymptomInk, Modifier.size(16.dp))
                        Text(symptom.label, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                    }
                }
            }
            RoundButton(Icons.Filled.Add, "Log symptoms", onLog, size = 40.dp)
        }
    }
}

@Composable
private fun InsightCard(text: CycleInsightText?, band: CycleBand?) {
    var open by remember { mutableStateOf(false) }
    Card(Modifier.easeHeight().clickable { open = !open }, border = PhaseInk.follicular.copy(alpha = 0.45f)) {
        if (text == null || text.loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Atom(size = 26.dp, color = AtomColor.BLUSH, motion = AtomMotion.THINK, appear = false)
                Spacer(Modifier.width(10.dp))
                ThinkingDots(label = "Atom is reading your cycle", face = false)
            }
            return@Card
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Drop(PhaseInk.of(band ?: CycleBand.PERIOD), Modifier.size(14.dp, 18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text.title.replace("*", ""), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.OpenInFull, if (open) "Collapse" else "Expand", Modifier.size(15.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(6.dp))
        Text(dev.watchtracker.ui.components.emphasized(text.body), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Palette.textPrimary, maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
    }
}

/** A drop shape drawn in [color] (used for period and flow). */
@Composable
internal fun Drop(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w / 2, 0f)
            cubicTo(w * 0.9f, h * 0.38f, w, h * 0.55f, w, h * 0.66f)
            cubicTo(w, h * 0.86f, w * 0.78f, h, w / 2, h)
            cubicTo(w * 0.22f, h, 0f, h * 0.86f, 0f, h * 0.66f)
            cubicTo(0f, h * 0.55f, w * 0.1f, h * 0.38f, w / 2, 0f)
            close()
        }
        drawPath(p, Brush.verticalGradient(listOf(color.copy(alpha = 0.75f), color)))
        drawCircle(Color.White.copy(alpha = 0.55f), w * 0.12f, Offset(w * 0.34f, h * 0.62f))
    }
}

@Composable
private fun StartCard(first: Boolean, onLog: () -> Unit) {
    Card {
        Text(if (first) "Set up cycle tracking" else "Start with your last period", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text("Predictions, phases and trends fill in from there.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(12.dp))
        BlackButton(if (first) "Get started" else "Log a period", onLog)
    }
}

@Composable
private fun PredictionCard(date: LocalDate, earliest: LocalDate, latest: LocalDate) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(16.dp), tint = Palette.textSecondary)
            Spacer(Modifier.width(6.dp))
            Text("Period Prediction", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Spacer(Modifier.height(6.dp))
        Text("Around ${date.format(shortDate)}", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp), color = Palette.textPrimary)
        Text("Estimated start date", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(12.dp))
        // Two weeks, Sunday first, ending with the week of the latest likely start.
        val lastWeek = latest.minusDays((latest.dayOfWeek.value % 7).toLong())
        val firstWeek = minOf(earliest.minusDays((earliest.dayOfWeek.value % 7).toLong()), lastWeek.minusDays(7))
        Row(Modifier.fillMaxWidth()) {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach {
                Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(6.dp))
        var week = firstWeek
        while (!week.isAfter(lastWeek)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                for (i in 0 until 7) {
                    val d = week.plusDays(i.toLong())
                    val inRange = !d.isBefore(earliest) && !d.isAfter(latest)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .then(
                                    when {
                                        d == date -> Modifier.background(PhaseInk.period)
                                        inRange -> Modifier.background(PhaseInk.period.copy(alpha = 0.12f)).border(1.2.dp, PhaseInk.period.copy(alpha = 0.6f), CircleShape)
                                        else -> Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("${d.dayOfMonth}", style = MaterialTheme.typography.bodyMedium, color = when { d == date -> Color.White; inRange -> PhaseInk.period; else -> Palette.textSecondary })
                        }
                    }
                }
            }
            week = week.plusDays(7)
        }
    }
}

@Composable
private fun SummaryCard(state: CycleUiState) {
    val s = state.outlook?.stats ?: return
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(14.dp)) {
                drawCircle(Palette.textSecondary, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))))
            }
            Spacer(Modifier.width(6.dp))
            Text("Cycle Summary", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Spacer(Modifier.height(8.dp))
        SummaryRow("${s.periodLength} days", "Period length", if (CycleTrends.periodLengthOk(s.periodLength)) "Normal" to Palette.good else "Check" to Palette.warning)
        SummaryRow("${s.cycleLength} days", "Cycle length", if (CycleTrends.cycleLengthOk(s.cycleLength)) "Normal" to Palette.good else "Check" to Palette.warning)
        val sd = s.cycleSd
        SummaryRow(
            variabilityLabel(sd),
            "Cycle variability",
            when (s.regular) { true -> "Regular" to Palette.good; false -> "Irregular" to Palette.warning; null -> "After 3 cycles" to Palette.textMuted },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (s.cyclesUsed == 0) "Based on typical cycles until you log a few of your own." else "Based on your last ${s.cyclesUsed} cycle${if (s.cyclesUsed > 1) "s" else ""}.",
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.textMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SummaryRow(value: String, label: String, tag: Pair<String, Color>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 20.sp), color = Palette.textPrimary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Text(tag.first, style = MaterialTheme.typography.labelLarge, color = tag.second)
    }
}

@Composable
private fun ContraceptionCard(method: Contraceptive?, today: LocalDate, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Row(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(shape)
            .then(
                if (method == null) Modifier.drawBehind {
                    drawRoundRect(
                        Palette.textMuted.copy(alpha = 0.6f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx()),
                        style = Stroke(1.3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                    )
                } else Modifier.background(Palette.surface).hairline(shape),
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (method == null) {
            Text("Add contraceptive", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (method.method == "Pill" || method.method.startsWith("Pill (")) PillGlyph(Modifier.size(18.dp))
                    Text(method.method, style = MaterialTheme.typography.labelLarge, color = cycleSymptomInk)
                }
                val days = method.durationDays(today)
                Text(when (days) {
                    null -> if (method.end == null) "Current" else "Ended"
                    1L -> "1 day"
                    else -> "$days days"
                }, style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                Text(method.dateRange(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    color = Palette.textSecondary)
            }
        }
        if (method == null) Icon(Icons.Filled.Add, null,
            Modifier.size(28.dp).background(Palette.surfaceHigh, CircleShape).padding(5.dp), tint = Palette.textPrimary)
        else Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp), tint = Palette.textSecondary)
    }
}

internal fun DeviationMetric.icon(): ImageVector = when (this) {
    DeviationMetric.TEMPERATURE -> Icons.Outlined.Thermostat
    DeviationMetric.HRV -> Icons.Outlined.MonitorHeart
    DeviationMetric.RHR -> Icons.Outlined.FavoriteBorder
    DeviationMetric.RECOVERY -> Icons.Outlined.Bolt
}

internal fun fmtDev(v: Double, m: DeviationMetric): String {
    val r = if (m.decimals == 0) "%+.0f".format(Locale.US, v) else "%+.${m.decimals}f".format(Locale.US, v)
    return if (abs(v) < 0.05) "0.0" else r
}

@Composable
private fun TrendCard(series: DeviationSeries, onOpen: () -> Unit) {
    val last = series.latest?.takeIf { series.points.size >= 3 }
    Card(if (last != null) Modifier.clickable(role = Role.Button, onClick = onOpen) else Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(series.metric.icon(), null, Modifier.size(18.dp), tint = Palette.textSecondary)
            Spacer(Modifier.width(6.dp))
            Text(series.metric.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            if (last != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = Palette.textMuted)
        }
        Spacer(Modifier.height(6.dp))
        if (last == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("No trend yet", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                    Text(if (series.points.isEmpty()) "No deviations available" else "${series.points.size} of 3 readings",
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Palette.textSecondary)
                }
                Canvas(Modifier.fillMaxWidth(.30f).height(32.dp)) {
                    drawLine(Palette.textMuted.copy(alpha = .6f), Offset(0f, center.y), Offset(size.width, center.y),
                        1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
                }
            }
            return@Card
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    buildAnnotatedString {
                        append(fmtDev(last.smooth, series.metric))
                        withStyle(SpanStyle(fontSize = 15.sp, color = Palette.textSecondary)) { append(" " + series.metric.unit) }
                    },
                    style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp),
                    color = Palette.textPrimary,
                )
                Text(series.status(last), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    color = Palette.textSecondary)
            }
            Sparkline(series, Modifier.fillMaxWidth(.38f).height(54.dp))
        }
    }
}

/** Last 30 days of the smoothed deviation, pink, with the baseline dotted and today ringed. */
@Composable
private fun Sparkline(series: DeviationSeries, modifier: Modifier) {
    val pts = series.points.takeLast(30)
    val reveal = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(series) { reveal.animateTo(1f, androidx.compose.animation.core.tween(700)) }
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val maxAbs = maxOf(pts.maxOf { abs(it.smooth) }, series.metric.within * 0.6)
        val pad = 6.dp.toPx()
        fun x(i: Int) = pad + (size.width - pad * 2) * i / (pts.size - 1)
        fun y(v: Double) = (size.height / 2 - (v / maxAbs) * (size.height / 2 - pad)).toFloat()
        drawLine(Palette.textMuted.copy(alpha = 0.6f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
        val path = smoothPath(pts.indices.map { Offset(x(it), y(pts[it].smooth)) })
        val fill = Path().apply { addPath(path); lineTo(x(pts.size - 1), size.height / 2); lineTo(x(0), size.height / 2); close() }
        clipRect(right = size.width * reveal.value) {
            drawPath(fill, Brush.verticalGradient(listOf(PhaseInk.period.copy(alpha = 0.22f), PhaseInk.period.copy(alpha = 0.02f))))
            drawPath(path, PhaseInk.period, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        }
        val end = Offset(x(pts.size - 1), y(pts.last().smooth))
        drawCircle(PhaseInk.period.copy(alpha = 0.22f * reveal.value), 7.dp.toPx(), end)
        drawCircle(Color.White, 3.6.dp.toPx(), end)
        drawCircle(PhaseInk.period, 2.6.dp.toPx(), end)
    }
}

/** A smooth curve through [points] (monotone-ish cubic). */
internal fun smoothPath(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
        val p0 = points[i - 1]
        val p1 = points[i]
        val dx = (p1.x - p0.x) / 2
        cubicTo(p0.x + dx, p0.y, p1.x - dx, p1.y, p1.x, p1.y)
    }
}

// ---------------------------------------------------------------------------------------------
// Small parts.
// ---------------------------------------------------------------------------------------------

@Composable
internal fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit, size: Dp = 44.dp) =
    GlassIconButton(onClick, size = size) { Icon(icon, label, Modifier.size(size * 0.45f)) }

@Composable
private fun IconTap(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(21.dp), tint = Palette.textPrimary)
    }
}

@Composable
internal fun BlackButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) =
    GlassCapsule(onClick, modifier.ownRow(), enabled, tint = Palette.textPrimary, minHeight = 42.dp, busy = label.inProgress) {
        StatusText(label, style = MaterialTheme.typography.titleSmall)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarSheet(
    outlook: dev.watchtracker.domain.cycle.CycleOutlook,
    forecast: List<dev.watchtracker.domain.cycle.ForecastCycle>,
    selected: LocalDate,
    logged: Set<LocalDate>,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pick a day", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
                SelectChip("Today", selected == outlook.today, { onPick(outlook.today) })
            }
            Spacer(Modifier.height(12.dp))
            CycleCalendar(outlook, forecast, onDay = onPick, focusDate = selected, logged = logged)
            Spacer(Modifier.height(12.dp))
            Text(CYCLE_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutSheet(onDismiss: () -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("How cycle tracking works", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp), color = Palette.textPrimary)
            listOf(
                PhaseInk.period to "Period: logged days, or predicted from your average period length.",
                PhaseInk.follicular to "Follicular: from the end of your period to the fertile window.",
                PhaseInk.ovulatory to "Ovulatory: the fertile window, about five days before ovulation and the day after.",
                PhaseInk.luteal to "Luteal: after ovulation until your next period. Temperature and resting HR usually rise.",
            ).forEach { (c, t) ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(10.dp))
                    Text(t, style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                }
            }
            Text(CYCLE_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
        }
    }
}
