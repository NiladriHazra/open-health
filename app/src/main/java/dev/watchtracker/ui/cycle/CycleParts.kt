package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.ui.platform.LocalContext
import dev.watchtracker.domain.cycle.CycleEntry
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassButton
import java.time.LocalTime
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.Confidence
import dev.watchtracker.domain.cycle.CycleLog
import dev.watchtracker.domain.cycle.CycleMath
import dev.watchtracker.domain.cycle.CycleOutlook
import dev.watchtracker.domain.cycle.CyclePhase
import dev.watchtracker.domain.cycle.DayLog
import dev.watchtracker.domain.cycle.DayMark
import dev.watchtracker.domain.cycle.Flow
import dev.watchtracker.domain.cycle.ForecastCycle
import dev.watchtracker.domain.cycle.Mood
import dev.watchtracker.domain.cycle.Symptom
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Cycle colours, all drawn from the blush health palette plus lavender for the fertile days. */
internal object CycleColors {
    val period = CardThemes.health.deep
    val periodSoft = CardThemes.health.fill
    val fertile = CardThemes.sleep.fill
    val ovulation = CardThemes.sleep.deep
    val ink = CardThemes.health.ink

    fun phase(phase: CyclePhase): Color = when (phase) {
        CyclePhase.MENSTRUAL -> period
        CyclePhase.FOLLICULAR -> Color(0xFFF7CFDF)
        CyclePhase.FERTILE -> fertile
        CyclePhase.LUTEAL -> Color(0xFFC98BA8)
    }
}

internal val dayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
internal val weekdayDayMonth: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

internal fun Confidence.caption(): String = when (this) {
    Confidence.HIGH -> "High confidence"
    Confidence.MEDIUM -> "Medium confidence"
    Confidence.LOW -> "Low confidence, still learning"
}

/** Phase of each day of the current cycle, for the ring; empty without a logged period. */
internal fun ringDays(outlook: CycleOutlook): List<CyclePhase> {
    val start = outlook.cycleStart ?: return emptyList()
    val ovulation = outlook.ovulation ?: return emptyList()
    val current = outlook.periods.lastOrNull { it.start == start }
    val periodEnd = current?.end ?: maxOf(outlook.today, start.plusDays(outlook.stats.periodLength - 1L))
    val length = maxOf(outlook.stats.cycleLength, outlook.cycleDay ?: 0)
    return (0 until length).map { CycleMath.phaseOn(start.plusDays(it.toLong()), periodEnd, ovulation) }
}

/**
 * The cycle as a ring of one segment per day, coloured by phase. Days already lived are solid,
 * the rest faint, and today's segment is thicker with a dot on it.
 */
@Composable
internal fun CycleRing(
    days: List<CyclePhase>,
    today: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    stroke: Dp = 18.dp,
    track: Color = Palette.track,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val inset = w / 2 + w * 0.3f
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            if (days.isEmpty()) {
                drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
                return@Canvas
            }
            val per = 360f / days.size
            val gap = (per * 0.22f).coerceAtMost(2.4f)
            days.forEachIndexed { i, phase ->
                val lived = today != null && i < today
                val isToday = today != null && i == today - 1
                drawArc(
                    color = CycleColors.phase(phase).copy(alpha = if (lived) 1f else 0.32f),
                    startAngle = -90f + i * per + gap / 2,
                    sweepAngle = per - gap,
                    useCenter = false,
                    topLeft = if (isToday) topLeft - Offset(w * 0.2f, w * 0.2f) else topLeft,
                    size = if (isToday) Size(arcSize.width + w * 0.4f, arcSize.height + w * 0.4f) else arcSize,
                    style = Stroke(if (isToday) w * 1.4f else w, cap = StrokeCap.Butt),
                )
            }
            if (today != null && today in 1..days.size) {
                val angle = Math.toRadians((-90.0 + (today - 0.5) * per))
                val r = arcSize.width / 2
                val c = Offset(this.size.width / 2 + (r * Math.cos(angle)).toFloat(), this.size.height / 2 + (r * Math.sin(angle)).toFloat())
                drawCircle(Color.White, radius = w * 0.42f, center = c)
                drawCircle(CycleColors.phase(days[today - 1]), radius = w * 0.26f, center = c)
            }
        }
        content()
    }
}

/** Month grid marked with logged and predicted periods and the fertile window. */
@Composable
internal fun CycleCalendar(
    outlook: CycleOutlook,
    forecast: List<ForecastCycle>,
    onDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    selection: Set<LocalDate>? = null,
    focusDate: LocalDate = outlook.today,
    logged: Set<LocalDate> = emptySet(),
) {
    var month by rememberSaveable(focusDate) { mutableStateOf(YearMonth.from(focusDate)) }
    val lastDate = if (selection == null) outlook.today.plusDays(FUTURE_DAYS) else outlook.today
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NavArrow(left = true) { month = month.minusMonths(1) }
            Text(
                month.month.getDisplayName(TextStyle.FULL, Locale.US) + " " + month.year,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = Palette.textPrimary,
                textAlign = TextAlign.Center,
            )
            NavArrow(left = false, enabled = month < YearMonth.from(lastDate)) { month = month.plusMonths(1) }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { dow ->
                Text(
                    dow.getDisplayName(TextStyle.NARROW, Locale.US),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = Palette.textMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val cells = lead + month.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val index = r * 7 + c - lead
                    if (index < 0 || index >= month.lengthOfMonth()) {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                    } else {
                        val date = first.plusDays(index.toLong())
                        val mark = when {
                            selection == null -> CycleMath.dayMark(date, outlook, forecast)
                            date in selection || outlook.periods.any { it.contains(date, outlook.today) } -> DayMark.PERIOD
                            else -> DayMark.NONE
                        }
                        val stored = selection != null && outlook.periods.any { it.contains(date, outlook.today) }
                        val focused = if (selection == null) date == focusDate else date in selection
                        CalendarDay(date, mark, focused, date in logged, date <= lastDate && !stored,
                            Modifier.weight(1f), stored) { onDay(date) }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (selection == null) FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Legend(CycleColors.period, "Period", filled = true)
            Legend(CycleColors.period, "Predicted", filled = false)
            Legend(CycleColors.fertile, "Fertile window", filled = true)
            Legend(CycleColors.ovulation, "Ovulation", filled = true)
            if (logged.isNotEmpty()) Legend(Palette.textPrimary, "Logged", filled = true)
        }
    }
}

@Composable
private fun NavArrow(left: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = if (left) "Previous month" else "Next month", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            if (left) "Previous month" else "Next month",
            tint = if (enabled) Palette.textPrimary else Palette.textMuted.copy(alpha = .35f),
        )
    }
}

@Composable
private fun CalendarDay(
    date: LocalDate,
    mark: DayMark,
    focused: Boolean,
    logged: Boolean,
    loggable: Boolean,
    modifier: Modifier,
    stored: Boolean,
    onClick: () -> Unit,
) {
    val label = when (mark) {
        DayMark.PERIOD -> "period"
        DayMark.PREDICTED_PERIOD -> "predicted period"
        DayMark.FERTILE -> "fertile window"
        DayMark.OVULATION -> "predicted ovulation"
        DayMark.NONE -> ""
    }
    Box(
        modifier
            .aspectRatio(1f)
            .padding(3.dp)
            .clip(CircleShape)
            .then(if (loggable) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics {
                selected = focused
                contentDescription = listOfNotNull(date.format(weekdayDayMonth), label.takeIf { it.isNotEmpty() },
                    "Logged".takeIf { logged || stored }).joinToString(", ")
            },
        contentAlignment = Alignment.Center,
    ) {
        val (fill, border, text) = when (mark) {
            DayMark.PERIOD -> if (stored) Triple(CycleColors.period.copy(alpha = .18f), null, Palette.textSecondary)
                else Triple(CycleColors.period, null, CycleColors.ink)
            DayMark.PREDICTED_PERIOD -> Triple(CycleColors.period.copy(alpha = 0.14f), CycleColors.period, Palette.textPrimary)
            DayMark.FERTILE -> Triple(CycleColors.fertile.copy(alpha = 0.32f), null, Palette.textPrimary)
            DayMark.OVULATION -> Triple(CycleColors.ovulation, null, Color.White)
            DayMark.NONE -> Triple(Color.Transparent, null, if (loggable) Palette.textPrimary else Palette.textSecondary)
        }
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(fill)
                .then(if (border != null) Modifier.border(1.5.dp, border, CircleShape) else Modifier)
                .then(if (focused) Modifier.border(2.dp, Palette.textPrimary, CircleShape) else Modifier),
        )
        Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge, color = text)
        if (logged) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(4.dp).background(text, CircleShape))
    }
}

@Composable
private fun Legend(color: Color, label: String, filled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (filled) color else color.copy(alpha = 0.14f))
                .then(if (filled) Modifier else Modifier.border(1.dp, color, CircleShape)),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
    }
}

/** Selectable pill used for flow, symptoms and mood. */
@Composable
internal fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, tint: Color = CycleColors.period) =
    FilterChip(selected, onClick, { Text(label, maxLines = 1) }, tint = tint)

/**
 * Bottom sheet for one day: start or end a period, flow, symptoms and mood. Imported periods
 * can't be removed here; they belong to the app that wrote them.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun LogSheet(
    date: LocalDate,
    outlook: CycleOutlook,
    log: CycleLog,
    existing: DayLog?,
    onStart: (LocalDate) -> Unit,
    onEnd: (LocalDate) -> Unit,
    onRemove: (LocalDate) -> Unit,
    onSave: (DayLog) -> Unit,
    initialEditor: String? = null,
    onDismiss: () -> Unit,
) {
    val sheet = rememberOpenHealthSheetState(skipPartiallyExpanded = true)
    var entries by remember(date) { mutableStateOf(existing?.timeline().orEmpty()) }
    var editor by remember(date) { mutableStateOf(if (initialEditor == null) null else -1) }
    var flowEditor by remember(date) { mutableStateOf(initialEditor == "flow") }
    val context = LocalContext.current
    var note by rememberSaveable(date) { mutableStateOf(existing?.note.orEmpty()) }
    var mood by rememberSaveable(date) { mutableStateOf(existing?.mood) }
    var details by rememberSaveable(date) { mutableStateOf(false) }
    val inPeriod = outlook.periods.firstOrNull { it.contains(date, outlook.today) }
    val manualPeriod = log.periods.filter {
        it.contains(date, minOf(outlook.today, it.start.plusDays(CycleMath.MAX_OPEN_PERIOD - 1L)))
    }.maxByOrNull { it.start }
    val timeFormat = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    val clock = remember(timeFormat) { DateTimeFormatter.ofPattern(timeFormat) }

    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = Palette.background,
    ) {
        val index = editor
        if (index != null) {
            val entry = entries.getOrNull(index)
            var time by remember(index) { mutableStateOf(entry?.time ?: LocalTime.now().withSecond(0).withNano(0)) }
            var flow by remember(index) { mutableStateOf(entry?.flow) }
            var symptoms by remember(index) { mutableStateOf(entry?.symptoms.orEmpty()) }
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(onClick = { editor = null }) {
                        Icon(Icons.Filled.Close, "Cancel", tint = Palette.textPrimary)
                    }
                    Text(if (flowEditor) "Log flow" else "Log symptoms", Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = Palette.textPrimary)
                    if (entry == null) Spacer(Modifier.width(48.dp))
                    else IconButton(onClick = {
                        entries = entries.filterIndexed { i, _ -> i != index }
                        onSave(DayLog(date, mood = mood, note = note.trim()).withEntries(entries))
                        editor = null
                    }) { Icon(Icons.Filled.DeleteOutline, "Remove entry", tint = Palette.textPrimary) }
                }
                Column(Modifier.fillMaxWidth().weight(1f, fill = !flowEditor).verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(date.format(weekdayDayMonth), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Palette.textSecondary)
                    if (flowEditor) FlowChoices(flow) { flow = it }
                    else SymptomChoices(symptoms) { symptom ->
                        symptoms = if (symptom in symptoms) symptoms - symptom else symptoms + symptom
                    }
                }
                val enabled = if (flowEditor) flow != null else symptoms.isNotEmpty()
                val save: () -> Unit = {
                    val next = CycleEntry(time, flow, symptoms)
                    entries = (if (index < 0) listOf(next) + entries else entries.toMutableList().apply { set(index, next) })
                        .sortedByDescending { it.time }
                    onSave(DayLog(date, mood = mood, note = note.trim()).withEntries(entries))
                    editor = null
                }
                val pickTime = dev.watchtracker.ui.components.timePickerAction(time) { time = it }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    val stack = flowEditor || maxWidth < 312.dp * LocalDensity.current.fontScale
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val action = if (stack) Modifier.fillMaxWidth() else Modifier.weight(1f)
                        GlassButton(pickTime, action.heightIn(min = 42.dp)) {
                            if (stack) Text("Time", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Start)
                            Text(time.format(clock), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Change time", Modifier.size(18.dp), tint = Palette.textSecondary)
                        }
                        Button(save, action.heightIn(min = 42.dp), enabled = enabled) {
                            Text(if (entry == null) "Add to log" else "Update entry", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            return@OpenHealthBottomSheet
        }
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.92f).navigationBarsPadding().imePadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close", tint = Palette.textPrimary) }
                Text("Cycle logs", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary, textAlign = TextAlign.Center)
                Spacer(Modifier.width(48.dp))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (date == outlook.today) "Today’s entries" else date.format(weekdayDayMonth),
                    style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Text(if (entries.isEmpty()) "No entries yet" else "Your latest entries appear on the cycle overview.",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = Palette.textSecondary)
                entries.forEachIndexed { i, item ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.surface)
                        .clickable(role = Role.Button, onClickLabel = "Edit entry") { flowEditor = item.flow != null; editor = i }
                        .padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val accent = if (item.flow != null) cycleFlowInk else cycleSymptomInk
                        val glyph = Modifier.size(36.dp).background(accent.copy(alpha = .10f), CircleShape).padding(8.dp)
                        if (item.flow != null) FlowGlyph(item.flow, accent, glyph)
                        else item.symptoms.firstOrNull()?.let { SymptomGlyph(it, accent, glyph) }
                        Column(Modifier.weight(1f)) {
                            Text(listOfNotNull(item.flow?.let { "Flow" },
                                item.symptoms.joinToString { it.label }.ifBlank { null }).joinToString(" · "),
                                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            item.time?.let { Text(it.format(clock), color = Palette.textSecondary,
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) }
                        }
                        Text(item.flow?.label ?: "Present", color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = Palette.textMuted)
                    }
                }
                val canUpdatePeriod = inPeriod == null || manualPeriod != null
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { details = !details }.padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (canUpdatePeriod) "Period, mood and notes" else "Mood and notes",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
                    Icon(if (details) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        if (details) "Collapse" else "Expand", tint = Palette.textSecondary)
                }
                if (details) {
                    if (canUpdatePeriod) {
                        SheetLabel("Period")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (manualPeriod == null) {
                                PillButton("Period started", { onStart(date); onDismiss() })
                            } else {
                                if (manualPeriod.end != date) PillButton("Period ended", { onEnd(date); onDismiss() })
                                if (manualPeriod.start == date) PillButton("Remove period", { onRemove(date); onDismiss() }, primary = false)
                            }
                        }
                    }
                    SheetLabel("Mood")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Mood.entries.forEach { m -> SelectChip(m.label, mood == m, { mood = if (mood == m) null else m }, CycleColors.fertile) }
                    }

                    TextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Notes") },
                        placeholder = { Text("How did you feel?") },
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    PillButton(
                        "Save",
                        {
                            onSave(DayLog(date, mood = mood, note = note.trim()).withEntries(entries))
                            onDismiss()
                        },
                        Modifier.ownRow(),
                    )
                    Text(
                        "Your log stays on this phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.textMuted,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BlackButton("+ Symptom", { flowEditor = false; editor = -1 }, Modifier.weight(1f))
                BlackButton("+ Flow", { flowEditor = true; editor = -1 }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
}


internal fun symptomGroups(search: String, category: String? = null): Map<String, List<Symptom>> {
    val term = search.trim()
    return Symptom.entries.groupBy {
        when (it) {
            Symptom.SPOTTING -> "Bleeding"
            Symptom.CONSTIPATION, Symptom.DIARRHEA, Symptom.BLOATING, Symptom.NAUSEA -> "Digestion"
            Symptom.CRAVINGS, Symptom.APPETITE -> "Appetite"
            Symptom.FATIGUE, Symptom.POOR_SLEEP -> "Sleep and energy"
            else -> "Body"
        }
    }.filterKeys { category == null || category == it }.mapValues { (section, options) ->
        if (section.contains(term, true)) options else options.filter { it.label.contains(term, true) }
    }.filterValues { it.isNotEmpty() }
}
