package dev.watchtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.saveable.rememberSaveable
import dev.watchtracker.domain.StressLevel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.Scoring
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.US)
private val longDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US)

enum class CalendarMetric(val label: String) {
    STRAIN("Strain"), RECOVERY("Recovery"), SLEEP("Sleep"), STRESS("Stress"), ALL("All");

    internal fun fraction(day: DayMetrics?): Float? = when (this) {
        STRAIN -> day?.strain?.let { (it / Scoring.MAX_STRAIN).toFloat() }
        RECOVERY -> day?.recovery?.let { it / 100f }
        SLEEP -> day?.sleep?.let { it.performance / 100f }
        STRESS -> day?.stress?.let { (it.average / 3).toFloat() }
        ALL -> null
    }?.coerceIn(0f, 1f)

    internal fun tint(day: DayMetrics?): Color = when (this) {
        STRAIN -> Palette.strain
        RECOVERY -> day?.recovery?.let { Palette.recovery(it) } ?: Palette.recovery
        SLEEP -> Palette.sleep
        STRESS -> day?.stress?.let { Palette.stress(StressLevel.of(it.average)) } ?: Palette.critical
        ALL -> Palette.textPrimary
    }

    internal fun reading(day: DayMetrics?): String? = when (this) {
        STRAIN -> day?.strain?.oneDecimal()
        RECOVERY -> day?.recovery?.let { "$it percent" }
        SLEEP -> day?.sleep?.let { "${it.performance} percent" }
        STRESS -> day?.stress?.average?.oneDecimal()
        ALL -> null
    }
}

/** One tap opens the chosen day. The All tab retains the previous three-score preview. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSheet(
    days: List<DayMetrics>,
    selected: LocalDate,
    earliest: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    initialMetric: CalendarMetric = CalendarMetric.STRAIN,
) {
    val today = LocalDate.now()
    var metric by rememberSaveable { mutableStateOf(initialMetric) }
    fun open(date: LocalDate) {
        if (date in earliest..today) {
            onSelect(date)
            onDismiss()
        }
    }
    val haptics = LocalHapticFeedback.current
    val byDate = remember(days) { days.associateBy { it.date } }
    val months = remember(earliest, today) {
        generateSequence(YearMonth.from(earliest)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(today) }.toList()
    }
    var preview by rememberSaveable(selected) { mutableStateOf(selected) }
    val sheet = rememberOpenHealthSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = months.indexOf(YearMonth.from(selected)).coerceAtLeast(0))

    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup().padding(horizontal = 12.dp)) {
                CalendarMetric.entries.forEach { option ->
                    val active = metric == option
                    Box(Modifier.padding(horizontal = 3.dp).heightIn(min = 48.dp).selectable(active, remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Tab) { metric = option },
                        contentAlignment = Alignment.Center) {
                        Text(option.label, Modifier.clip(CircleShape).background(if (active) Palette.textPrimary else Palette.track).padding(horizontal = 15.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge, color = if (active) Palette.background else Palette.textSecondary, maxLines = 1)
                    }
                }
            }
            // Weekday header pinned above the scrolling months, Monday first.
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                DayOfWeek.entries.forEach { dow ->
                    Text(
                        dow.getDisplayName(TextStyle.NARROW, Locale.US),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (dow.value >= 6) Palette.textMuted else Palette.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.divider))

            LazyColumn(Modifier.weight(1f), state = listState) {
                items(months, key = { it.toString() }) { month ->
                    MonthGrid(month, byDate, preview, today, earliest, metric) { date ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (metric == CalendarMetric.ALL) preview = date else open(date)
                    }
                }
            }

            if (metric == CalendarMetric.ALL) DayPreview(preview, byDate[preview]) { open(preview) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                GlassTextButton({ open(today) }) { Text("Today") }
                GlassTextButton(datePickerAction(preview, earliest, today, change = ::open)) { Text("Go to date") }
            }
        }
    }
}

private class SingleDayRing(
    val topLeft: Offset,
    val shadowTopLeft: Offset,
    val trackColor: Color,
    val shadowColor: Color,
    val fillColor: Color,
    val sweep: Float,
)

private class MiniDayRing(
    val topLeft: Offset,
    val size: Size,
    val trackColor: Color,
    val fillColor: Color,
    val sweep: Float,
)

@Composable
private fun MonthGrid(
    month: YearMonth,
    byDate: Map<LocalDate, DayMetrics>,
    selected: LocalDate,
    today: LocalDate,
    earliest: LocalDate,
    metric: CalendarMetric,
    onPick: (LocalDate) -> Unit,
) {
    val leading = month.atDay(1).dayOfWeek.value - 1
    val daysInMonth = month.lengthOfMonth()
    val rows = (leading + daysInMonth + 6) / 7
    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(Modifier.padding(start = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
            Text(monthName.format(month), style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
            if (month.year != today.year) {
                Spacer(Modifier.width(8.dp))
                Text(month.year.toString(), Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
            }
        }
        Column(
            Modifier.fillMaxWidth().drawWithCache {
                val colW = size.width / 7f
                val rowH = size.height / rows
                if (metric == CalendarMetric.ALL) {
                    val strokeW = 3.dp.toPx()
                    val trackStroke = Stroke(strokeW)
                    val fillStroke = Stroke(strokeW, cap = StrokeCap.Round)
                    val ringBox = 28.dp.toPx()
                    val halfBox = ringBox / 2f
                    val topPad = 4.dp.toPx()
                    val ringStep = strokeW + 1.dp.toPx()
                    val insets = FloatArray(3) { i -> strokeW / 2f + i * ringStep }
                    val sizes = Array(3) { i -> Size(ringBox - insets[i] * 2f, ringBox - insets[i] * 2f) }
                    val sleepColor = Palette.sleep
                    val strainColor = Palette.strain
                    val rings = ArrayList<MiniDayRing>(daysInMonth * 3)
                    for (index in 0 until daysInMonth) {
                        val cell = index + leading
                        val r = cell / 7
                        val c = cell % 7
                        val date = month.atDay(index + 1)
                        val day = byDate[date]
                        val enabled = date in earliest..today
                        val trackAlpha = if (enabled) 0.18f else 0.06f
                        val ox = (c + 0.5f) * colW - halfBox
                        val oy = r * rowH + topPad
                        val recColor = day?.recovery?.let { Palette.recovery(it) } ?: Palette.recovery
                        val fracs = floatArrayOf(
                            day?.recovery?.let { it / 100f } ?: 0f,
                            (day?.sleep?.performance ?: 0) / 100f,
                            ((day?.strain ?: 0.0) / Scoring.MAX_STRAIN).toFloat(),
                        )
                        val cols = arrayOf(recColor, sleepColor, strainColor)
                        for (i in 0..2) {
                            val inset = insets[i]
                            val f = fracs[i]
                            rings.add(
                                MiniDayRing(
                                    topLeft = Offset(ox + inset, oy + inset),
                                    size = sizes[i],
                                    trackColor = cols[i].copy(alpha = trackAlpha),
                                    fillColor = cols[i],
                                    sweep = if (f > 0f) 360f * f.coerceIn(0.03f, 1f) else 0f,
                                ),
                            )
                        }
                    }
                    // Draw rings after children so the selected day's opaque surface sits behind them.
                    onDrawWithContent {
                        drawContent()
                        rings.forEach { ring ->
                            drawArc(ring.trackColor, 0f, 360f, false, ring.topLeft, ring.size, style = trackStroke)
                            if (ring.sweep > 0f) {
                                drawArc(ring.fillColor, -90f, ring.sweep, false, ring.topLeft, ring.size, style = fillStroke)
                            }
                        }
                    }
                } else {
                    val wide = 4.dp.toPx()
                    val trackStroke = Stroke(wide)
                    val fillStroke = Stroke(wide, cap = StrokeCap.Round)
                    val arcSpan = 41.dp.toPx() - wide
                    val halfArc = arcSpan / 2f
                    val arcBox = Size(arcSpan, arcSpan)
                    // DayCell is top-aligned with 4 dp top padding above the 44 dp ring slot.
                    val centerOffsetY = 26.dp.toPx()
                    val shadowDy = .8.dp.toPx()
                    val rings = ArrayList<SingleDayRing>(daysInMonth)
                    for (index in 0 until daysInMonth) {
                        val date = month.atDay(index + 1)
                        if (date !in earliest..today) continue
                        val day = byDate[date]
                        val progress = metric.fraction(day) ?: continue
                        val cell = index + leading
                        val r = cell / 7
                        val c = cell % 7
                        val cx = (c + 0.5f) * colW
                        val cy = r * rowH + centerOffsetY
                        val at = Offset(cx - halfArc, cy - halfArc)
                        val color = metric.tint(day)
                        rings.add(
                            SingleDayRing(
                                topLeft = at,
                                shadowTopLeft = Offset(at.x, at.y + shadowDy),
                                trackColor = color.copy(alpha = .16f),
                                shadowColor = lerp(color, Color.Black, .22f),
                                fillColor = color,
                                sweep = if (progress > 0f) progress * 360f else 0f,
                            ),
                        )
                    }
                    // Draw rings after children so the selected day's opaque surface sits behind them.
                    onDrawWithContent {
                        drawContent()
                        rings.forEach { ring ->
                            drawArc(ring.trackColor, 0f, 360f, false, ring.topLeft, arcBox, style = trackStroke)
                            if (ring.sweep > 0f) {
                                drawArc(ring.shadowColor, -90f, ring.sweep, false, ring.shadowTopLeft, arcBox, style = fillStroke)
                                drawArc(ring.fillColor, -90f, ring.sweep, false, ring.topLeft, arcBox, style = fillStroke)
                            }
                        }
                    }
                }
            },
        ) {
            repeat(rows) { r ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { c ->
                        val index = r * 7 + c - leading
                        Box(Modifier.weight(1f).heightIn(min = 54.dp), contentAlignment = Alignment.TopCenter) {
                            if (index in 0 until daysInMonth) {
                                val date = month.atDay(index + 1)
                                DayCell(date, byDate[date], date == selected, date == today, date in earliest..today, metric) { onPick(date) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, day: DayMetrics?, isSelected: Boolean, isToday: Boolean, enabled: Boolean, metric: CalendarMetric, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) Palette.surface else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = longDate.format(date) + (metric.reading(day)?.let { ", ${metric.label} $it" } ?: "")
                selected = isSelected
            }
            .padding(vertical = 4.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (metric == CalendarMetric.ALL) {
            Spacer(Modifier.size(28.dp))
            Spacer(Modifier.height(4.dp))
            DayNumber(date, isToday, enabled)
        } else Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            DayNumber(date, isToday, enabled)
        }
    }
}

@Composable
private fun DayNumber(date: LocalDate, isToday: Boolean, enabled: Boolean) =
    Box(Modifier.size(26.dp).background(if (isToday) Palette.textPrimary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
        Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, color = when {
            isToday -> Palette.background
            !enabled -> Palette.textMuted.copy(alpha = 0.4f)
            else -> Palette.textPrimary
        })
    }

/** Selected day: date, three mini score rings and an Open button with the Klipeo hairline. */
@Composable
private fun DayPreview(date: LocalDate, day: DayMetrics?, onOpen: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(12.dp)
            .cardSurface(shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(longDate.format(date), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                Text(
                    if (day == null) "Loads from Health Connect when opened" else "Your scores for this day",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                )
            }
            GlassTextButton(onOpen, prominent = true) {
                Text("Open")
                Spacer(Modifier.width(4.dp))
                androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(15.dp))
            }
        }
        if (day != null) {
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewStat("Recovery", day.recovery?.let { "$it%" } ?: "—", (day.recovery ?: 0) / 100f, day.recovery?.let { Palette.recovery(it) } ?: Palette.recovery, Modifier.weight(1f))
                PreviewStat("Sleep", day.sleep?.let { "${it.performance}%" } ?: "—", (day.sleep?.performance ?: 0) / 100f, Palette.sleep, Modifier.weight(1f))
                PreviewStat("Strain", day.strain?.oneDecimal() ?: "—", ((day.strain ?: 0.0) / Scoring.MAX_STRAIN).toFloat(), Palette.strain, Modifier.weight(1f))
            }
        }
    }
}

/** Score tile: small ring with the value inside and the label under it. */
@Composable
private fun PreviewStat(label: String, value: String, fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.ink.copy(alpha = 0.03f))
            .hairline(RoundedCornerShape(16.dp), strength = 0.7f)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SquircleRing(fraction, color, size = 58.dp, stroke = 5.dp) {
            Text(value, style = MaterialTheme.typography.labelLarge.copy(fontFamily = dev.watchtracker.ui.theme.Condensed, fontSize = 15.sp), color = Palette.textPrimary)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
    }
}
