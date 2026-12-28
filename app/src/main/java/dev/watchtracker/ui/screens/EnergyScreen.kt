package dev.watchtracker.ui.screens

import android.graphics.BitmapFactory
import android.util.LruCache
import dev.watchtracker.ui.components.cardSurface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import dev.watchtracker.R
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import dev.watchtracker.data.journal.EnergyCheckIn
import dev.watchtracker.data.journal.EnergyJournal
import dev.watchtracker.data.journal.JournalDetailStore
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.*
import dev.watchtracker.UiState
import dev.watchtracker.domain.*
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.*
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import java.time.format.DateTimeFormatter

@Composable
internal fun EnergyScreen(state: UiState, day: DayMetrics, back: () -> Unit, prev: (() -> Unit)?, next: (() -> Unit)?,
                          calendar: () -> Unit, select: (LocalDate) -> Unit) {
    val score = energyOn(state, day)
    val history = remember(state.days, day.date, state.energy, state.raw?.zone) {
        energyWeek(day.date, state.days.filter { it.date in day.date.minusDays(6)..day.date }
            .mapNotNull { dailyEnergy(state, it.date) })
    }
    val movement = remember(history) { energyMovement(history.mapNotNull { it.score }) }
    val zone = state.raw?.zone ?: ZoneId.systemDefault()
    val events = remember(day, state.raw?.sleep, zone) { energyEvents(day, state.raw?.sleep.orEmpty(), zone) }
    val available = remember(state.days) { state.days.mapTo(mutableSetOf()) { it.date } }
    val tint = energyColor(score?.score)
    val samples = remember(state.days, day.date) {
        state.days.filter { it.date in day.date.minusDays(1)..day.date }.flatMap { it.hrSamples }
    }
    val context = LocalContext.current
    val use24 = android.text.format.DateFormat.is24HourFormat(context)
    val clock = remember(day.date, zone, use24) { EnergyClock(day.date, zone, use24) }
    val owner = state.account?.sub
    val preview = LocalEnergyPreview.current
    val store = remember(context, preview) { if (preview == null) JournalDetailStore(context) else null }
    var local by remember(owner, store) { mutableStateOf(store?.energy(owner) ?: EnergyJournal()) }
    val journal = preview?.value ?: local
    val pairs = remember(journal, events) { events.map { it.checkIns(journal.entries) } }
    val checks = remember(journal, day.date, zone, pairs) {
        val midnight = day.date.atStartOfDay(zone).toInstant()
        val bedtime = pairs.mapNotNull { it?.before }.filter { it.at < midnight }
        (bedtime + journal.on(day.date, zone)).distinctBy { it.at }.sortedBy { it.at }
    }
    var logging by remember(owner, day.date) { mutableStateOf(false) }
    var editing by remember(owner, day.date) { mutableStateOf<EnergyCheckIn?>(null) }
    var about by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = back)
    if (logging) EnergyCheckInSheet(clock, journal, editing, save = { updated ->
        if (preview != null) preview.value = updated else {
            store?.saveEnergy(owner, updated)
            local = updated
        }
        logging = false
    }, close = { logging = false })
    if (about) MetricDetailSheet("Energy Bank", { about = false }) {
        Text(when (score?.source) {
            EnergySource.SAMSUNG -> "Samsung Health supplied this morning’s score."
            EnergySource.ESTIMATE -> "Open Health estimates a morning score from available sleep, heart and prior activity data."
            null -> "A morning score needs sleep or heart data from your watch."
        }, color = Palette.textPrimary)
        Text("Your check-ins show how you felt from 1 (very low) to 5 (very high). They stay on this phone and don’t change the morning score.", color = Palette.textSecondary)
        Text("An activity shows your closest check-ins up to 90 minutes before and after. Other factors can affect how you feel. Heart rate comes from recorded samples.", color = Palette.textSecondary)
    }
    val list = rememberLazyListState()
    val barHeight = with(LocalDensity.current) { 56.dp.roundToPx() }
    val pinned by remember(list, barHeight) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset >= barHeight }
    }
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp,
        ), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "energy", contentType = "energy_header") {
                EnergyHeader(day.date, score, history, prev, next, calendar, back) { about = true }
            }
            item(key = "timeline", contentType = "energy_timeline") {
                Box(Modifier.fillMaxWidth().cardSurface().padding(14.dp)) {
                    EnergyDayTimeline(events, clock, samples, checks) { entry ->
                        editing = entry
                        logging = true
                    }
                }
            }
            if (events.isNotEmpty()) item(key = "events", contentType = "energy_events") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sleep and activity", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            color = Palette.textPrimary)
                        Text(day.date.format(DateTimeFormatter.ofPattern("MMM d")), style = MaterialTheme.typography.bodyMedium,
                            color = Palette.textSecondary)
                    }
                    EnergyGroup {
                        events.forEachIndexed { i, event ->
                            if (i > 0) HorizontalDivider(color = Palette.divider, modifier = Modifier.padding(start = 54.dp))
                            EnergyEventRow(event, clock, samples, state.profile.units, pairs[i])
                        }
                    }
                }
            }
            if (score == null) item(key = "waiting", contentType = "energy_waiting") {
                Text("Sync a night of watch data to see your score.", color = Palette.textSecondary)
            }
            item(key = "mornings", contentType = "energy_mornings") {
                SectionHeader("Last seven mornings")
                Box(Modifier.fillMaxWidth().cardSurface().padding(14.dp)) { EnergyTrend(history, available, select) }
            }
            item(key = "weekly_changes", contentType = "energy_weekly_changes") {
                SectionHeader("Weekly changes")
                EnergyGroup {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(IntrinsicSize.Min)) {
                        EnergyDelta(Modifier.weight(1f), "Gained", movement.gained.takeIf { movement.comparisons > 0 }, true)
                        VerticalDivider(color = Palette.divider)
                        EnergyDelta(Modifier.weight(1f).padding(start = 18.dp), "Lost", movement.lost.takeIf { movement.comparisons > 0 }, false)
                    }
                    Text(if (movement.comparisons > 0) "Consecutive mornings from the same source."
                        else "Sync two consecutive mornings from one source.",
                        Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
            if (score != null && score.components.isNotEmpty()) item(key = "contributors", contentType = "energy_contributors") {
                SectionHeader(if (score.source == EnergySource.SAMSUNG) "Open Health estimates" else "Contributors")
                if (score.source == EnergySource.SAMSUNG) {
                    Text("Open Health calculates these separately from Samsung’s score.",
                        Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                EnergyGroup {
                    score.components.forEach { c ->
                        Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                Text("${c.score} / 100", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            }
                            Text(c.detail, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)).background(Palette.track)) {
                                Box(Modifier.fillMaxWidth(c.score.coerceIn(0, 100) / 100f).fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(tint.copy(.6f), tint)), RoundedCornerShape(50)))
                            }
                        }
                    }
                }
            }
        }
        if (pinned) Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().background(Palette.background).statusBarsPadding()) {
                EnergyBar(back) { about = true }
            }
            Spacer(Modifier.fillMaxWidth().height(12.dp).background(Brush.verticalGradient(
                listOf(Palette.background, Palette.background.copy(alpha = 0f)))))
        }
    }
}

@Composable
private fun EnergyGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().cardSurface()
        .padding(horizontal = 14.dp, vertical = 3.dp), content = content)
}

internal val EnergyEvent.icon: ImageVector get() = workout?.let { exercise ->
    activityStyle(exercise.type).takeUnless { it.label == "Workout" }?.icon ?: activityStyle(label).icon
} ?: Icons.Outlined.Bedtime

private fun energyColor(score: Int?) = when {
    score == null -> Palette.textMuted
    score >= 60 -> if (Palette.isDark) Color(0xff94dc70) else Color(0xff357927)
    else -> if (Palette.isDark) Color(0xffffc459) else Color(0xff91530b)
}

internal val EnergyEvent.ink get() = if (sleep) {
    if (Palette.isDark) Color(0xffb6a6ff) else Color(0xff7154cc)
} else if (Palette.isDark) Color(0xffffb473) else Color(0xffa1490b)

@Composable
private fun EnergyBar(back: () -> Unit, info: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(back) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Back", Modifier.size(30.dp), tint = Palette.textPrimary)
        }
        Text("Energy Bank", Modifier.weight(1f).semantics { heading() }, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
        GlassIconButton(info) { Icon(Icons.Outlined.Info, "About Energy Bank", tint = Palette.textPrimary) }
    }
}

private val energyBackdropCache = LruCache<Int, ImageBitmap>(2)

@Composable
private fun EnergyHeader(
    date: LocalDate, score: EnergyScore?, history: List<EnergyMorning>, prev: (() -> Unit)?, next: (() -> Unit)?,
    calendar: () -> Unit, back: () -> Unit, info: () -> Unit,
) {
    val previous = history.getOrNull(history.lastIndex - 1)?.score
    val delta = if (score != null && previous != null && history.last().joinsPrevious) score.score - previous.score else null
    val base = Palette.background
    val art = if (Palette.isDark) R.drawable.bg_sky_dark else R.drawable.bg_sky_dawn
    val resources = LocalContext.current.resources
    val scenery by key(art, resources) {
        produceState(energyBackdropCache.get(art)) {
            if (value != null) return@produceState
            val decoded = withContext(Dispatchers.Default) {
                BitmapFactory.decodeResource(resources, art)?.apply { prepareToDraw() }?.asImageBitmap()
            }
            if (decoded != null) {
                energyBackdropCache.put(art, decoded)
                value = decoded
            }
        }
    }
    Box(Modifier.bleed(16.dp).fillMaxWidth()) {
        scenery?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
        Box(Modifier.matchParentSize().grain(.065f).background(Brush.verticalGradient(
            0f to base.copy(.33f), .55f to base.copy(.22f), .9f to base.copy(.87f), 1f to base)))
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 4.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            EnergyBar(back, info)
            DateNav(date, prev, next, onOpenCalendar = calendar)
            Spacer(Modifier.height(10.dp))
            val large = LocalDensity.current.fontScale > 1.35f
            val size = if (large) 44.sp else 60.sp
            Text(buildAnnotatedString {
                append(score?.score?.toString() ?: "—")
                if (score != null) withStyle(SpanStyle(fontSize = size * .53f)) { append("%") }
            }, fontFamily = Heading, fontWeight = FontWeight.SemiBold, letterSpacing = (-2).sp,
                color = Palette.textPrimary, fontSize = size, lineHeight = size * 1.06f)
            Text(when (score?.source) {
                EnergySource.SAMSUNG -> "Samsung Health · Morning score"
                EnergySource.ESTIMATE -> "Estimated morning energy"
                null -> "No morning score"
            }, Modifier.padding(horizontal = 16.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (delta != null) {
                val change = when {
                    delta == 0 -> "Same as yesterday"
                    delta > 0 -> "+$delta pts since yesterday"
                    else -> "−${-delta} pts since yesterday"
                }
                Text(change, Modifier.padding(top = 3.dp), color = Palette.textSecondary,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EnergyEventRow(event: EnergyEvent, clock: EnergyClock, samples: List<HrSample>, units: Units, ratings: EnergyPair?) {
    var expanded by rememberSaveable(event.start, event.end, event.label) { mutableStateOf(false) }
    val tint = event.ink
    val shape = RoundedCornerShape(12.dp)
    val details = remember(event, samples, units, ratings, clock) {
        val pulse = samples.filter { it.bpm > 0 && it.time >= event.start && it.time < event.end }
        buildList<Pair<String, String>> {
            if (ratings != null) {
                add("Before · ${clock.reading(ratings.before.at)}" to "${ratings.before.level}/5")
                add("After · ${clock.reading(ratings.after.at)}" to "${ratings.after.level}/5")
            }
            if (event.sleep) add("Time in bed" to Duration.between(event.start, event.end).formatHm())
            event.distance?.let {
                val miles = units == Units.IMPERIAL
                add("Distance" to if (miles) "${(it / 1609.344).oneDecimal()} mi" else "${(it / 1000).oneDecimal()} km")
            }
            (event.workout?.avgHr ?: HrMath.timeWeightedAverage(pulse))?.takeIf { it > 0 }?.let {
                add("Average heart rate" to "$it bpm")
            }
            event.workout?.maxHr?.takeIf { it > 0 }?.let { add("Peak heart rate" to "$it bpm") }
            event.workout?.strain?.takeIf { it.isFinite() }?.let { add("Workout strain" to it.oneDecimal()) }
        }
    }
    val action = if (details.isEmpty()) Modifier else Modifier
        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
        .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide details" else "Show details") { expanded = !expanded }
    Column(Modifier.fillMaxWidth().then(action).padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(event.icon, null, Modifier.size(40.dp)
                .background(Brush.verticalGradient(listOf(tint.copy(.05f), tint.copy(.14f))), shape)
                .border(1.dp, tint.copy(.11f), shape).padding(9.dp), tint = tint)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(event.label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    if (details.isNotEmpty()) Icon(Icons.Outlined.KeyboardArrowDown, null,
                        Modifier.size(18.dp).rotate(if (expanded) 180f else 0f), tint = Palette.textSecondary)
                }
                Text(clock.time(event.start) + " – " + clock.time(event.end),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(event.duration.formatHm(), style = MaterialTheme.typography.titleMedium, color = tint)
                if (event.sleep) Text("asleep", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                event.kcal?.let { Text("${it.roundToInt()} kcal", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall) }
            }
        }
        if (ratings != null) {
            val before = ratings.before.level
            val after = ratings.after.level
            Row(Modifier.fillMaxWidth().padding(start = 50.dp, top = 5.dp).clearAndSetSemantics {
                contentDescription = "Your ratings, $before of 5 before and $after of 5 after"
            }, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your ratings", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Text("$before → $after / 5", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            }
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.fillMaxWidth().padding(start = 50.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                details.forEach { (label, value) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        Text(value, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun EnergyDelta(modifier: Modifier, label: String, amount: Int?, gain: Boolean) {
    val tint = energyColor(if (gain) 100 else 0)
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
        val sign = if (amount == 0) "" else if (gain) "+" else "−"
        Text(amount?.let { "$sign$it pts" } ?: "—", fontFamily = Heading, color = tint,
            style = MaterialTheme.typography.titleLarge)
    }
}

/** Only neighboring mornings measured on the same scale share a line. */
@Composable
private fun EnergyTrend(week: List<EnergyMorning>, available: Set<LocalDate>, select: (LocalDate) -> Unit) {
    val reduced = rememberReduceMotion()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val reveal = animateFloatAsState(if (visible || reduced) 1f else 0f, tween(420), label = "Energy trend")
    val grid = Palette.textMuted.copy(.25f)
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 7f), 0f) }
    val background = Palette.surface
    val axis = remember { DateTimeFormatter.ofPattern("EEE") }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 280.dp * LocalDensity.current.fontScale
        val plot = 106.dp
        val inset = 25.dp * LocalDensity.current.fontScale
        Canvas(Modifier.fillMaxWidth().padding(top = inset).height(plot).grain(.045f)) {
            val slot = size.width / week.size
            for (i in 0..4) {
                val y = size.height * i / 4
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
            }
            clipRect(top = -12.dp.toPx(), right = size.width * reveal.value, bottom = size.height + 12.dp.toPx()) {
                week.forEachIndexed { i, morning ->
                    val reading = morning.score ?: return@forEachIndexed
                    val color = energyColor(reading.score)
                    val x = (i + .5f) * slot
                    val y = size.height * (1f - reading.score.coerceIn(0, 100) / 100f)
                    if (morning.joinsPrevious) {
                        val previous = requireNotNull(week[i - 1].score)
                        val prevY = size.height * (1f - previous.score.coerceIn(0, 100) / 100f)
                        val path = Path().apply {
                            moveTo(x - slot, size.height)
                            lineTo(x - slot, prevY)
                            lineTo(x, y)
                            lineTo(x, size.height)
                            close()
                        }
                        drawPath(path, Brush.verticalGradient(listOf(color.copy(.28f), color.copy(.02f)),
                            startY = minOf(prevY, y), endY = maxOf(size.height, y + 1f)))
                        drawLine(Brush.horizontalGradient(listOf(energyColor(previous.score), color), x - slot, x),
                            Offset(x - slot, prevY), Offset(x, y), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
                week.forEachIndexed { i, morning ->
                    val score = morning.score?.score ?: return@forEachIndexed
                    val point = Offset((i + .5f) * slot, size.height * (1f - score.coerceIn(0, 100) / 100f))
                    val ink = energyColor(score)
                    if (i == week.lastIndex) {
                        drawCircle(ink.copy(.18f), 9.dp.toPx(), point)
                        drawCircle(background, 6.dp.toPx(), point)
                        drawCircle(ink, 4.dp.toPx(), point)
                    } else {
                        val half = Offset(0f, 2.5.dp.toPx())
                        drawLine(ink, point - half, point + half, 3.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            week.forEachIndexed { i, morning ->
                val value = morning.score?.score
                val active = i == week.lastIndex
                val relative = 1f - (value ?: 0).coerceIn(0, 100) / 100f
                val reading = value?.let { "$it percent" } ?: "No score"
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .semantics { contentDescription = "${morning.date.format(DateTimeFormatter.ofPattern("EEEE, MMM d"))}, $reading" }
                    .clickable(enabled = morning.date in available, role = Role.Button) { select(morning.date) },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(inset + plot + 12.dp)) {
                        Text(value?.toString() ?: "—", Modifier.offset(y = plot * relative),
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                            color = if (active) energyColor(value) else Palette.textPrimary)
                    }
                    val label = morning.date.format(axis)
                    Text(if (compact) label.take(1) else label, Modifier.fillMaxWidth()
                        .background(if (active) energyColor(value).copy(.12f) else Color.Transparent, RoundedCornerShape(10.dp))
                        .padding(vertical = 5.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                        color = if (active) Palette.textPrimary else Palette.textSecondary)
                }
            }
        }
    }
}
