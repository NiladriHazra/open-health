package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Add
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.usualRange
import dev.watchtracker.ui.components.Better
import dev.watchtracker.ui.components.RangeLine
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BeachAccess
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Sick
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import dev.watchtracker.UiState
import dev.watchtracker.data.food.FoodTotals
import dev.watchtracker.ui.food.FoodTargets
import dev.watchtracker.ui.food.foodTargets
import dev.watchtracker.ui.food.kcalText
import dev.watchtracker.ui.food.nutritionScore
import dev.watchtracker.ui.food.rememberNutritionDisplay
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.LoadStatus
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ---------------------------------------------------------------------------------------------
// Activity status.
// ---------------------------------------------------------------------------------------------

enum class ActivityStatus(val label: String, val detail: String, val tint: Color) {
    ACTIVE("Active", "Staying engaged and healthy", Color(0xFF2BC48A)),
    SICK("Sick", "Resting from illness", Color(0xFFE5B73B)),
    INJURED("Injured", "Recovering from an injury", Color(0xFFE5484D)),
    BREAK("On a break", "Taking time off from training", Color(0xFF3B82F6)),
}

internal fun ActivityStatus.icon(): ImageVector = when (this) {
    ActivityStatus.ACTIVE -> Icons.AutoMirrored.Filled.DirectionsRun
    ActivityStatus.SICK -> Icons.Outlined.Sick
    ActivityStatus.INJURED -> Icons.Outlined.Healing
    ActivityStatus.BREAK -> Icons.Outlined.BeachAccess
}

/** A saved end date is the first local day back to Active. Never roll it forward on reopen. */
internal enum class StatusDuration(val label: String, val days: Long?) {
    UNLIMITED("Until changed", null),
    TOMORROW("Until tomorrow", 1),
    THREE_DAYS("3 days", 3),
    WEEK("7 days", 7),
    FORTNIGHT("14 days", 14),
    CUSTOM("Custom date", null);

    fun end(today: LocalDate): LocalDate? = days?.let { today.plusDays(it) }

    companion object {
        fun restore(until: LocalDate?, today: LocalDate, saved: String?): StatusDuration {
            if (until == null || until <= today) return UNLIMITED
            return entries.firstOrNull { it.name == saved && it != UNLIMITED }
                ?: entries.firstOrNull { it.end(today) == until } ?: CUSTOM
        }
    }
}

internal data class ActivitySchedule(
    val status: ActivityStatus = ActivityStatus.ACTIVE,
    val until: LocalDate? = null,
    val period: StatusDuration = StatusDuration.UNLIMITED,
) {
    fun effective(today: LocalDate): ActivitySchedule = when {
        status == ActivityStatus.ACTIVE || until != null && until <= today -> ActivitySchedule()
        until == null -> copy(period = StatusDuration.UNLIMITED)
        else -> this
    }
}

object ActivityStatusStore {
    private const val PREFS = "activity_status"
    internal fun schedule(context: android.content.Context, today: LocalDate): ActivitySchedule {
        val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val until = p.getString("until", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val status = ActivityStatus.entries.firstOrNull { it.name == p.getString("status", null) } ?: ActivityStatus.ACTIVE
        return ActivitySchedule(status, until, StatusDuration.restore(until, today, p.getString("period", null))).effective(today)
    }

    fun load(context: android.content.Context): Pair<ActivityStatus, LocalDate?> =
        schedule(context, LocalDate.now()).let { it.status to it.until }

    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun save(context: android.content.Context, status: ActivityStatus, until: LocalDate?) {
        save(context, ActivitySchedule(status, until, StatusDuration.restore(until, LocalDate.now(), null)))
    }

    internal fun save(context: android.content.Context, schedule: ActivitySchedule) {
        val value = schedule.effective(LocalDate.now())
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit {
            putString("status", value.status.name)
            putString("until", value.until?.toString())
            putString("period", value.period.name)
        }
        version.value++
    }
}

private val untilFmt = DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT)

/**
 * Status chip. [compact] is the header version: one line, the same height as the round
 * header buttons, with "until" shown only when the status has an end date.
 */
@Composable
fun ActivityStatusChip(modifier: Modifier = Modifier, compact: Boolean = false) {
    val context = LocalContext.current
    // Re-read whenever the status changes anywhere (this sheet, or Atom setting it from a chat).
    val version by ActivityStatusStore.version.collectAsState()
    val today = rememberMinuteTicker().atZone(ZoneId.systemDefault()).toLocalDate()
    val preview = isAtomPreview() || LocalTodayPreview.current != null
    var sample by remember { mutableStateOf(ActivitySchedule()) }
    val state = if (preview) sample.effective(today) else remember(version, today, context) {
        ActivityStatusStore.schedule(context, today)
    }
    var open by rememberSaveable { mutableStateOf(false) }
    val (status, until) = state
    val shape = RoundedCornerShape(50)
    Row(
        modifier.then(if (compact) Modifier.height(38.dp) else Modifier)
            .clip(shape).background(Palette.surface.copy(alpha = if (compact) 0.9f else 1f)).hairline(shape)
            .clickable(role = Role.Button, onClickLabel = "Change activity status") { open = true }.pressSquish()
            .padding(start = 4.dp, end = if (compact) 8.dp else 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (compact) 28.dp else 36.dp).shadow(4.dp, CircleShape).background(status.tint), contentAlignment = Alignment.Center) {
            Icon(status.icon(), null, Modifier.size(18.dp), tint = Color.White)
        }
        Spacer(Modifier.width(6.dp))
        if (compact) {
            Column {
                Text(status.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1)
                until?.let { Text("Until ${untilFmt.format(it)}", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp), color = Palette.textSecondary, maxLines = 1) }
            }
        } else {
            Column(Modifier.weight(1f)) {
                Text(status.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
                Text(until?.let { "Until ${untilFmt.format(it)}" } ?: "Until changed", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
            }
        }
        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(16.dp), tint = Palette.textMuted)
    }
    if (open) ActivityStatusSheet(state, today, onSave = { value ->
        if (preview) sample = value else ActivityStatusStore.save(context, value)
        open = false
    }) { open = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityStatusSheet(
    current: ActivitySchedule,
    today: LocalDate,
    showPeriod: Boolean = false,
    showCalendar: Boolean = false,
    onSave: (ActivitySchedule) -> Unit,
    onDismiss: () -> Unit,
) {
    var pick by rememberSaveable(current.status) { mutableStateOf(current.status) }
    var period by rememberSaveable(current.until, current.period) { mutableStateOf(current.period) }
    var until by rememberSaveable(current.until) { mutableStateOf(current.until) }
    var choosing by rememberSaveable { mutableStateOf(showPeriod) }
    var chosePeriod by rememberSaveable { mutableStateOf(false) }
    val dismiss = { if (choosing) choosing = false else onDismiss() }
    OpenHealthBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        if (choosing) {
            BackHandler(onBack = dismiss)
            KeepStatusPicker(today, period, until, showCalendar, dismiss) { selected, date ->
                period = selected
                chosePeriod = true
                until = date
                choosing = false
            }
            return@OpenHealthBottomSheet
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 18.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Activity status", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                dev.watchtracker.ui.components.CardPill("Done", { onSave(ActivitySchedule(pick, until, period).effective(today)) },
                    Modifier.align(Alignment.CenterEnd))
            }
            Text("Atom plans your training around this.", Modifier.fillMaxWidth().padding(bottom = 14.dp),
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Column(Modifier.fillMaxWidth().cardSurface(RoundedCornerShape(24.dp)).selectableGroup()) {
                ActivityStatus.entries.forEachIndexed { i, s ->
                    val on = s == pick
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 62.dp), color = Palette.divider)
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = on, role = Role.RadioButton, onClick = {
                            if (!chosePeriod && pick == ActivityStatus.ACTIVE && s != ActivityStatus.ACTIVE &&
                                current.status == ActivityStatus.ACTIVE && period == StatusDuration.UNLIMITED && until == null) {
                                period = StatusDuration.WEEK
                                until = period.end(today)
                            }
                            pick = s
                        }).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dev.watchtracker.ui.workout.GlyphTile(s.icon(), s.tint, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.label, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Text(s.detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                        if (on) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = Palette.textPrimary)
                    }
                }
            }
            // Active has no end date, so there is nothing to keep it until.
            AnimatedVisibility(pick != ActivityStatus.ACTIVE) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).cardSurface(RoundedCornerShape(20.dp))
                    .clickable(role = Role.Button) { choosing = true }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Back to Active", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text(until?.let { untilFmt.format(it) } ?: "When I change it",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.padding(start = 4.dp).size(18.dp), tint = Palette.textMuted)
                }
            }
        }
    }
}

@Composable
private fun KeepStatusPicker(
    today: LocalDate,
    current: StatusDuration,
    originalEnd: LocalDate?,
    showCalendar: Boolean,
    onBack: () -> Unit,
    onSave: (StatusDuration, LocalDate?) -> Unit,
) {
    var calendar by rememberSaveable(today) { mutableStateOf(showCalendar) }
    var picked by rememberSaveable(current, today) { mutableStateOf(current) }
    var end by rememberSaveable(originalEnd, today) { mutableStateOf(originalEnd) }
    var custom by rememberSaveable(originalEnd, today) { mutableStateOf(originalEnd.takeIf { current == StatusDuration.CUSTOM }) }
    if (calendar) {
        KeepStatusCalendar(today, custom ?: end, close = { calendar = false }) { date ->
            custom = date
            end = date
            picked = StatusDuration.CUSTOM
            calendar = false
        }
        return
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            dev.watchtracker.ui.liquid.GlassIconButton(onBack, Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Palette.textPrimary)
            }
            Text("Back to Active", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.surface).selectableGroup()) {
            StatusDuration.entries.forEach { option ->
                val selected = picked == option
                val date = if (selected) end else if (option == StatusDuration.CUSTOM) custom else option.end(today)
                Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton) {
                    if (option == StatusDuration.CUSTOM) {
                        calendar = true
                    } else {
                        picked = option
                        end = option.end(today)
                    }
                }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(option.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                    date?.let {
                        Text(untilFmt.format(it), Modifier.padding(horizontal = 8.dp),
                            style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                    }
                    RadioButton(selected, onClick = null)
                }
            }
        }
        Text(end?.let { "Your status returns to Active on ${untilFmt.format(it)}." }
            ?: "Your status stays the same until you change it.",
            color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        StatusButton("Save") { onSave(picked, end) }
    }
}

@Composable
private fun StatusButton(label: String, onClick: () -> Unit) =
    GlassCapsule(onClick, Modifier.ownRow(), tint = Palette.textPrimary, minHeight = 42.dp) {
        Text(label, style = MaterialTheme.typography.titleSmall)
    }

// ---------------------------------------------------------------------------------------------
// Health monitor.
// ---------------------------------------------------------------------------------------------

private data class Vital(
    val label: String,
    val unit: String,
    val icon: ImageVector,
    val tint: Color,
    val value: Double?,
    val history: List<Double>,
    val decimals: Int,
    /** The healthy adult range, used until there are 5 nights of your own. */
    val healthy: ClosedFloatingPointRange<Double>?,
    /** The gauge's full scale. */
    val scale: ClosedFloatingPointRange<Double>,
)

/** The band a vital is judged against: yours (30-day mean plus or minus 1.5 SD) once you have 5 nights, else the healthy adult range. */
private data class Band(val low: Double, val high: Double, val personal: Boolean)

private fun Vital.band(): Band? {
    if (value == null) return null
    if (history.size >= 5) {
        val m = history.average()
        val spread = (1.5 * sd(history)).coerceAtLeast(abs(m) * 0.03).coerceAtLeast(0.05)
        return Band(m - spread, m + spread, personal = true)
    }
    return healthy?.let { Band(it.start, it.endInclusive, personal = false) }
}

/** -1 below the band, 0 inside, 1 above; null when there's nothing to judge against. */
private fun Vital.side(): Int? = band()?.let { b -> when { value!! < b.low -> -1; value > b.high -> 1; else -> 0 } }

private fun Vital.status(): String = when (side()) {
    null -> "Calibrating"
    0 -> if (band()!!.personal) "Usual" else "In range"
    -1 -> if (band()!!.personal) "Below usual" else "Low"
    else -> if (band()!!.personal) "Above usual" else "High"
}

/**
 * Last night’s vitals, including explicit placeholders for unrecorded readings:
 * each with its name, a capsule showing the range it's judged against (yours after 5 nights, the
 * healthy adult range before that), a knob at the real value, and the value with a one-word read.
 */
@Composable
fun HealthMonitorCard(state: UiState, day: DayMetrics, showTitle: Boolean = true, onOpen: () -> Unit) {
    val vitals = remember(day, state.days) {
        val hist = state.days.filter { it.date < day.date }.takeLast(30)
        listOf(
            Vital("Resting heart rate", "bpm", Icons.Outlined.FavoriteBorder, Color(0xFFFF5A6E), day.restingHr?.toDouble(), hist.mapNotNull { it.restingHr?.toDouble() }, 0, 50.0..80.0, 35.0..100.0),
            Vital("Heart rate variability", "ms", Icons.Outlined.MonitorHeart, Color(0xFF8B7CF6), day.hrv, hist.mapNotNull { it.hrv }, 0, null, 10.0..150.0),
            Vital("Blood oxygen", "%", Icons.Outlined.Bloodtype, Color(0xFF4F9DF7), day.spo2, hist.mapNotNull { it.spo2 }, 0, 95.0..100.0, 85.0..100.0),
            Vital("Respiratory rate", "/min", Icons.Outlined.Air, Color(0xFF34C3A0), day.respiratoryRate, hist.mapNotNull { it.respiratoryRate }, 1, 12.0..20.0, 8.0..26.0),
            Vital("Skin temperature change", "°C", Icons.Outlined.Thermostat, Color(0xFFFF9F43), day.skinTempDeltaC, hist.mapNotNull { it.skinTempDeltaC }, 1, -0.5..0.5, -2.0..2.0),
            Vital("Sleep", "h", Icons.Outlined.Bedtime, Color(0xFF6C7BF5), day.sleep?.asleep?.toMinutes()?.div(60.0), hist.mapNotNull { it.sleep?.asleep?.toMinutes()?.div(60.0) }, 1, 7.0..9.0, 3.0..11.0),
        ).map { vital ->
            vital.copy(value = vital.value?.takeIf(Double::isFinite), history = vital.history.filter(Double::isFinite))
        }
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val usable = maxWidth.value / androidx.compose.ui.platform.LocalDensity.current.fontScale
        val columns = if (usable < 292f) 1 else 2
        val numberSize = if (columns == 2 && usable < 322f) 23.sp else 25.sp
        val labels = listOf("RHR", "HRV", "SpO₂", "RR", "Temp Δ", "Sleep")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (showTitle) dev.watchtracker.ui.components.SectionHeader("Health Monitor")
            val (read, missing) = listOf(3, 0, 1, 2, 4, 5).partition { vitals[it].value != null }
            read.chunked(columns).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { index ->
                        val v = vitals[index]
                        val shape = dev.watchtracker.ui.components.CardShape
                        val dark = Palette.isDark
                        val side = v.side()
                        // High HRV, oxygen and sleep are good news, so only their lows are amber.
                        val toned = if (index in listOf(1, 2, 5)) side?.let { -it } else side
                        val tint = when (toned) {
                            -1 -> Color(0xff4791f8)
                            1 -> Color(0xffed8e38)
                            0 -> Color(0xff16ba88)
                            else -> Palette.textMuted
                        }
                        val statusInk = when (toned) {
                            -1 -> if (dark) Color(0xFF90C1FF) else Color(0xFF215C9F)
                            1 -> if (dark) Color(0xFFFFBE82) else Color(0xFF904211)
                            0 -> if (dark) Color(0xFF61D9AD) else Color(0xFF087653)
                            else -> Palette.textSecondary
                        }
                        Row(Modifier.weight(1f).pressSquish()
                            .cardSurface(shape).hairline(shape, .45f)
                            .clickable(role = Role.Button, onClickLabel = "Open Health Monitor", onClick = onOpen)
                            .heightIn(min = 108.dp).padding(start = 13.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(v.icon, null, Modifier.size(18.dp), tint = Palette.textSecondary)
                                    Text(labels[index], Modifier.clearAndSetSemantics { contentDescription = v.label },
                                        fontFamily = Heading, fontSize = 16.sp, lineHeight = 20.sp, color = Palette.textSecondary)
                                }
                                val value = v.value
                                if (value != null) {
                                    val suffix = androidx.compose.ui.text.SpanStyle(fontSize = 13.sp, color = Palette.textSecondary)
                                    Text(androidx.compose.ui.text.buildAnnotatedString {
                                        if (index == 5) {
                                            val minutes = day.sleep?.asleep?.toMinutes() ?: 0L
                                            if (minutes >= 60) {
                                                append((minutes / 60).toString())
                                                withStyle(suffix) { append("h ") }
                                            }
                                            append((minutes % 60).toString())
                                            withStyle(suffix) { append("m") }
                                        } else {
                                            append(v.format(value))
                                            withStyle(suffix) {
                                                if (v.unit != "%" && v.unit != "°C") append(" ")
                                                append(v.unit)
                                            }
                                        }
                                    }, fontFamily = Heading, fontSize = numberSize, lineHeight = 30.sp, color = Palette.textPrimary)
                                    Text(v.status(), style = MaterialTheme.typography.labelLarge, color = statusInk)
                                }
                            }
                            // A reading on its own has the room to show the month behind it.
                            if (pair.size == 1 && columns == 2 && v.value != null && v.history.size >= 3) {
                                RangeLine(v.history + v.value, usualRange(v.history),
                                    when (index) { 1, 2, 5 -> Better.HIGHER; 0 -> Better.LOWER; else -> Better.NEITHER },
                                    Modifier.weight(1.25f).height(64.dp).padding(end = 12.dp))
                            }
                            val gauge = Modifier.width(26.dp).height(76.dp)
                            if (v.value != null) VitalKnob(v.copy(tint = tint), gauge)
                        }
                    }
                }
            }
            dev.watchtracker.ui.components.MissingReadings(
                missing.map { labels[it] },
                if (day.date == LocalDate.now()) "Measured while you sleep" else "No reading for this night",
                onClick = onOpen,
            )
        }
    }
}

private fun sd(v: List<Double>): Double {
    if (v.size < 2) return 0.0
    val m = v.average()
    return sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1))
}

private fun Vital.format(x: Double): String =
    if (decimals == 0) x.roundToInt().toString() else String.format(Locale.US, if (unit == "°C") "%+.1f" else "%.1f", x)

@Composable
private fun VitalKnob(v: Vital, modifier: Modifier) {
    val band = remember(v) { v.band() }
    val value = v.value!!
    val lo = minOf(v.scale.start, value, band?.low ?: value)
    val hi = maxOf(v.scale.endInclusive, value, band?.high ?: value)
    val target = ((value - lo) / (hi - lo)).toFloat()
    val reduced = rememberReduceMotion()
    val pos = dev.watchtracker.ui.components.rememberTravel(target, .5f)
    val grow = rememberReveal()
    LaunchedEffect(target, reduced) {
        if (reduced) pos.snapTo(target) else pos.animateTo(target, tween(410, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(band, reduced) {
        if (reduced) grow.snapTo(1f) else grow.animateTo(1f, tween(330, easing = FastOutSlowInEasing))
    }
    val track = remember(v.tint) { Brush.horizontalGradient(listOf(
        v.tint.copy(.09f), v.tint.copy(.18f), v.tint.copy(.09f),
    )) }
    Canvas(modifier) {
        val radius = 10.dp.toPx()
        val x = center.x
        fun y(fraction: Float) = size.height - radius - fraction * (size.height - 2 * radius)
        fun fraction(reading: Double) = ((reading - lo) / (hi - lo)).toFloat()
        drawRoundRect(track, Offset(x - radius, 0f), Size(2 * radius, size.height), CornerRadius(radius))
        if (band != null) {
            val top = y(fraction(band.high))
            val bottom = y(fraction(band.low))
            val mid = (top + bottom) / 2
            val half = (bottom - top) / 2 * grow.value
            drawLine(v.tint.copy(alpha = if (band.personal) .45f else .36f),
                Offset(x, mid - half), Offset(x, mid + half), 8.dp.toPx(), cap = StrokeCap.Round)
        }
        val c = Offset(x, y(pos.value))
        drawCircle(Color.Black.copy(.09f), radius + 1.dp.toPx(), c + Offset(0f, 1.dp.toPx()))
        drawCircle(Color.White, radius, c)
        drawCircle(v.tint, radius - 1.5.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
        drawCircle(v.tint, 2.4.dp.toPx(), c)
    }
}

// ---------------------------------------------------------------------------------------------
// Cardio load.
// ---------------------------------------------------------------------------------------------

/** Status colours: calm hues that inform rather than alarm; Overreaching is a warm coral, not a siren red. */
internal fun LoadStatus.tint(): Color = when (this) {
    LoadStatus.DETRAINING -> Color(0xFF4AA8E8)
    LoadStatus.RECOVERY -> Color(0xFFF2A33A)
    LoadStatus.MAINTAINING -> Color(0xFF8B7CF6)
    LoadStatus.PRODUCTIVE -> Color(0xFF2BC48A)
    LoadStatus.OVERREACHING -> Color(0xFFEF6A4C)
}

/**
 * The 7-day load against your usual: the number and status, a gauge with the optimal range and a
 * one-line read, a 30-day trend; tap for the full chart, what drove it and the statuses (see
 * CardioLoadUi.kt). [maxHr] splits load between workouts; it's read from settings when not given.
 */
@Composable
fun CardioLoadCard(days: List<DayMetrics>, maxHr: Int? = null) {
    CardioLoadHomeCard(days, maxHr)
}

// ---------------------------------------------------------------------------------------------
// Energy balance.
// ---------------------------------------------------------------------------------------------

internal val LocalHomeFoodTargets = androidx.compose.runtime.staticCompositionLocalOf<FoodTargets?> { null }

/** No fixture in a preview means an empty log. Never fall through to the device's meals. */
@Composable
internal fun homeMealSample(): List<dev.watchtracker.data.food.FoodEntry>? = LocalTimelineSample.current
    ?: if (LocalTodayPreview.current != null) emptyList() else null

/**
 * Today's food against what you've burned so far. With nothing logged it only shows the burn and
 * an invite to log a meal (a net number would just be your burn as a negative). Once food is
 * logged: what you ate, what you burned, and the gap in plain words on the balance bar.
 */
@Composable
fun EnergyBalanceCard(state: UiState, day: DayMetrics, onOpenFood: () -> Unit) {
    val context = LocalContext.current
    val sample = homeMealSample()
    val display by rememberNutritionDisplay(preview = sample != null)
    val mg by dev.watchtracker.ui.food.rememberGlucoseUnit(preview = sample != null)
    val targets = LocalHomeFoodTargets.current ?: foodTargets(live = sample == null && display.goals)
    val all = sample ?: remember(context) {
        dev.watchtracker.data.food.FoodStore(context).entries
    }.collectAsState().value.orEmpty()
    val zone = java.time.ZoneId.systemDefault()
    val entries = remember(all, zone, day.date) { all.filter { it.time.atZone(zone).toLocalDate() == day.date } }
    val glucose = remember(state.raw?.bloodGlucose, zone, day.date, display.glucose, state.missingTypes) {
        if (display.glucose && "Blood glucose" !in state.missingTypes) state.raw?.bloodGlucose.orEmpty().asSequence()
            .filter { it.value.isFinite() && it.value >= 0 && it.time.atZone(zone).toLocalDate() == day.date }.maxByOrNull { it.time }
        else null
    }
    val totals = remember(entries) { FoodTotals.of(entries) }
    val score = remember(entries, targets, display.goals) {
        if (display.goals) nutritionScore(entries, targets)?.value else null
    }
    val eaten = totals.kcal
    val act = state.raw?.activity?.get(day.date)
    val isToday = day.date == LocalDate.now()
    // Samsung Health's own day total (resting plus activity); no formula guesses.
    val budget = dev.watchtracker.domain.EnergyBudget.of(act, day)
    val total = budget.total
    val shape = dev.watchtracker.ui.components.CardShape
    Column(Modifier.fillMaxWidth().cardSurface(shape).clickable(role = Role.Button, onClick = onOpenFood).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Restaurant, null, Modifier.size(15.dp), tint = Palette.textMuted)
            Spacer(Modifier.width(6.dp))
            Text(if (isToday) "Today’s food" else "Food", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (score != null) {
                Text("${kcalText(eaten)} kcal", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                Spacer(Modifier.width(6.dp))
            }
            if (eaten <= 0 && isToday) dev.watchtracker.ui.components.CardPill("Log food", onOpenFood, quiet = true, icon = Icons.Filled.Add)
            else Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(16.dp), tint = Palette.textMuted)
        }
        NutritionSummary(totals, score, total, display.glucose, glucose, mg)
        if (eaten <= 0) {
            if (total != null) Text("Your body uses ${kcalText(total)} kcal ${if (isToday) "today" else "that day"}",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            return@Column
        }
        if (total == null) return@Column
        val gap = total - eaten
        val balance = if (gap >= 0) "left" else "over"
        Text("${kcalText(kotlin.math.abs(gap))} kcal $balance · ${kcalText(total)} burned",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(8.dp))
        val anim = dev.watchtracker.ui.components.rememberTravel((eaten / total).toFloat().coerceIn(0f, 1.25f))
        LaunchedEffect(eaten, total) { anim.animateTo((eaten / total).toFloat().coerceIn(0f, 1.25f), tween(900, easing = FastOutSlowInEasing)) }
        val track = Palette.track
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val h = size.height
            drawRoundRect(track, Offset.Zero, size, CornerRadius(h / 2))
            val f = anim.value
            if (f > 0f) drawRoundRect(Color(0xFF7FA6FF), Offset.Zero, Size(size.width * minOf(f, 1f), h), CornerRadius(h / 2))
            if (f > 1f) drawRoundRect(Color(0xFFF2A33A), Offset(size.width * (2f - f), 0f), Size(size.width * (f - 1f), h), CornerRadius(h / 2))
        }
    }
}
