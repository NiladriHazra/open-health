package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.StressContext
import dev.watchtracker.domain.SleepSession
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.countsTowardNight
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.EnergyModel
import dev.watchtracker.domain.EnergySource
import dev.watchtracker.domain.SamsungMerge
import dev.watchtracker.ui.components.*
import dev.watchtracker.ui.theme.Palette
import java.time.ZoneId

/** Use the same local wake date, duplicate handling and night classifier as the sleep screen. */
internal fun timelineNaps(records: List<SleepSession>, date: LocalDate, zone: ZoneId): List<SleepSession> =
    Scoring.distinctSleep(records.filter { it.end > it.start && it.end.atZone(zone).toLocalDate() == date })
        .filterNot { it.countsTowardNight(zone) }

internal enum class TodayCard(val title: String) {
    OVERVIEW("Daily overview"), STRESS("Stress & energy"), FOOD("Nutrition"), HEALTH("Health monitor"),
    TRAINING("Cardio load"), SHORTCUTS("Metric shortcuts"), ACTIVITY("Activities"),
    SCHEDULE("Sleep schedule"), DASHBOARD("My dashboard"),
}

internal data class TodayLayout(
    val order: List<TodayCard> = TodayCard.entries,
    val hidden: Set<TodayCard> = emptySet(),
) {
    val visible get() = order.filterNot { it in hidden }
    val galleryCards get() = order.filter { it in hidden } + visible
    fun hide(card: TodayCard) = copy(hidden = hidden + card)
    fun add(card: TodayCard): TodayLayout = if (card !in hidden) this else
        copy(order = (order - card) + card, hidden = hidden - card)

    fun move(card: TodayCard, delta: Int): TodayLayout {
        val cards = visible
        val index = cards.indexOf(card)
        val target = index + delta
        if (index < 0 || target !in cards.indices) return this
        val reordered = cards.toMutableList().apply { removeAt(index); add(target, card) }.iterator()
        return copy(order = order.map { if (it in hidden) it else reordered.next() })
    }

    companion object {
        fun restore(saved: String?, hidden: Set<String>): TodayLayout {
            val known = TodayCard.entries.associateBy { it.name }
            val order = saved.orEmpty().split(',').mapNotNull(known::get)
            // Before the overview was editable, it was always first.
            val migrated = if (TodayCard.OVERVIEW in order) order else listOf(TodayCard.OVERVIEW) + order
            return TodayLayout((migrated + TodayCard.entries).distinct(), hidden.mapNotNull(known::get).toSet())
        }
    }
}

@Composable
internal fun rememberTodayLayout(): MutableState<TodayLayout> {
    LocalTodayPreview.current?.let { return it }
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("today_cards", 0) }
    fun read() = TodayLayout.restore(prefs.getString("order", null), prefs.getStringSet("hidden", null)
        // Shortcuts repeat the rings and cards above them, so they start hidden. Edit Home adds them back.
        ?: setOf(TodayCard.SHORTCUTS.name))
    val layout = remember(prefs) { mutableStateOf(read()) }
    DisposableEffect(prefs) {
        val changed = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "order" || key == "hidden") layout.value = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(changed)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(changed) }
    }
    return layout
}

@Composable
internal fun StressEnergy(state: UiState, day: DayMetrics, open: (Detail) -> Unit, current: Boolean, showTitle: Boolean = true) {
    val stress = day.stress
    val samples = remember(stress) { stress?.points.orEmpty().filter { it.context == StressContext.OTHER } }
    val average = remember(stress) { stress?.let { StressMath.awakeAverage(it) ?: it.average } }
    val latest = remember(samples) { samples.maxByOrNull { it.time } }
    val highest = remember(samples) { samples.maxOfOrNull { it.level } }
    val lowest = remember(samples) { samples.minOfOrNull { it.level } }
    val zone = state.raw?.zone ?: ZoneId.systemDefault()
    val updated = remember(latest, zone) { latest?.time?.atZone(zone)?.format(DateTimeFormatter.ofPattern("h:mm a")) }
    val energy = energyOn(state, day)
    val card = dev.watchtracker.ui.components.CardShape
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) SectionHeader("Stress & Energy")
        if (latest == null && average == null && energy?.score == null) {
            dev.watchtracker.ui.components.MissingReadings(listOf("Stress", "Energy"),
                if (day.date == LocalDate.now(zone)) "Waiting for heart rate from your watch" else "No heart rate this day",
                icon = Icons.Outlined.Bolt, onClick = { open(Detail.STRESS) })
            return@Column
        }
        Panel(
            modifier = Modifier.pressSquish(),
            onClick = { open(Detail.STRESS) },
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth.value / androidx.compose.ui.platform.LocalDensity.current.fontScale < 282f
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(if (day.date == LocalDate.now(zone)) "Today’s stress" else "Daily stress",
                                    style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                            }
                            Text(updated?.let { "Last reading at $it" } ?: "Waiting for heart rate",
                                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                            if (!stacked) {
                                Spacer(Modifier.height(10.dp))
                                StressStats(highest, lowest, average)
                            }
                        }
                        StressDial(day.stressReading())
                    }
                    if (stacked) StressStats(highest, lowest, average)
                }
            }
        }
        val source = when (energy?.source) {
            EnergySource.SAMSUNG -> "Samsung Health"
            EnergySource.ESTIMATE -> "Estimated"
            null -> "Needs more data"
        }
        Row(Modifier.pressSquish()
            .fillMaxWidth().cardSurface(card)
            .clickable(onClick = { open(Detail.ENERGY) })
            .padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(Icons.Outlined.Bolt, "Energy · $source", Modifier.size(21.dp), tint = Palette.good)
            val progress = animateFloatAsState((energy?.score ?: 0) / 100f, tween(450), label = "Energy")
            val track = Palette.track
            val bars = remember {
                List(42) { i -> lerp(Color(0xFF93D91C), Color(0xFF00C74C), i / 42f) }
            }
            Canvas(Modifier.weight(1f).height(16.dp)) {
                val step = size.width / bars.size
                val lit = (progress.value * bars.size + 0.5f).toInt()
                val bar = Size(step * 0.56f, size.height)
                val corner = CornerRadius(step / 4)
                bars.forEachIndexed { i, green ->
                    drawRoundRect(if (i < lit) green else track, Offset(step * i, 0f), bar, corner)
                }
            }
            Text(energy?.score?.let { "$it%" } ?: "No data", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
        }
    }
}

@Composable
private fun StressStats(highest: Double?, lowest: Double?, average: Double?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StressStat("Highest", highest)
        VerticalDivider(Modifier.height(34.dp), color = Palette.divider)
        StressStat("Lowest", lowest)
        VerticalDivider(Modifier.height(34.dp), color = Palette.divider)
        StressStat("Average", average)
    }
}

@Composable
private fun RowScope.StressStat(label: String, value: Double?) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value?.let { (it * 100 / 3).roundToInt().toString() } ?: "—", style = MaterialTheme.typography.titleLarge,
            color = value?.let { StressInk.text(it) } ?: Palette.textMuted)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
    }
}

/** Last awake reading, using the same 0–3 scale and bands as the detail page. */
@Composable
private fun StressDial(value: Double?) {
    val progress = animateFloatAsState((value?.toFloat() ?: 0f) / 3f, tween(480), label = "Last stress")
    val surface = Palette.surface
    val rim = Palette.surfaceHigh
    val track = Palette.track
    val face = remember(surface, rim) { Brush.radialGradient(0f to surface, 0.62f to surface, 1f to rim) }
    val ticks = remember {
        List(45) { i ->
            val radians = Math.toRadians(140.0 + 260.0 * (i / 44f))
            Offset(cos(radians).toFloat(), sin(radians).toFloat())
        }
    }
    val colors = remember { List(45) { StressInk.of((it / 44f) * 3.0) } }
    Box(Modifier.size(84.dp).shadow(7.dp, CircleShape, ambientColor = Color.Black.copy(0.18f), spotColor = Color.Black.copy(0.18f))
        .background(face)
        .semantics { contentDescription = value?.let { "Stress ${it.oneDecimal()} of 3" } ?: "No awake readings" },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val position = progress.value
            ticks.forEachIndexed { i, unit ->
                val color = if (value == null) track else colors[i].copy(alpha = if (i / 44f <= position) 1f else 0.19f)
                drawLine(color, center + unit * (size.width * 0.38f), center + unit * (size.width * 0.44f),
                    2.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value?.let { (it * 100 / 3).roundToInt().toString() } ?: "—", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Text(value?.let { StressBand.of(it).label } ?: "No data", style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = value?.let { StressInk.text(it) } ?: Palette.textMuted)
        }
    }
}

@Composable
internal fun energyOn(state: UiState, day: DayMetrics) =
    remember(state.energy, state.days, day.date, state.raw?.zone) { dailyEnergy(state, day.date) }

internal fun dailyEnergy(state: UiState, date: LocalDate) =
    state.energy?.takeIf { it.date == date } ?: SamsungMerge.energy(
        EnergyModel.forDay(state.days, date, state.raw?.zone ?: ZoneId.systemDefault()), state.days, date,
    )
