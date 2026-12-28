package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.domain.Scoring
import dev.watchtracker.ui.food.NetDay
import dev.watchtracker.ui.food.NetEnergyCard
import dev.watchtracker.ui.food.NetEnergySheet
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** Uses only the debug host’s synthetic days. No health or nutrition stores are opened. */
@Composable
internal fun MetricFlowsReview(sample: UiState, route: String, close: () -> Unit) {
    var selected by remember(route) {
        val recorded = when (route) {
            "strainzones", "strainhistory" -> sample.days.lastOrNull { it.workouts.isNotEmpty() && it.zoneMinutes.sum() >= 30.0 }
            "stresschart", "stresslevels" -> sample.days.lastOrNull { it.date < sample.selectedDate && it.stress != null }
            else -> null
        }
        mutableStateOf(recorded?.date ?: sample.selectedDate)
    }
    val day = sample.days.firstOrNull { it.date == selected } ?: sample.days.lastOrNull() ?: return
    val date = day.date
    when {
        route.startsWith("recap") -> RecapReview(sample, route, close)
        route in setOf("insightsrecovery", "insightssleep", "insightsunlocked") -> {
            val example = remember(sample, date, route) {
                val sleep = sample.days.lastOrNull { it.sleep != null }?.sleep
                val days = List(7) { i ->
                    day.copy(date = date.minusDays(i.toLong()), recovery = 60 + i * 3,
                        sleep = sleep?.copy(performance = 92 - 2 * i))
                }
                val journal = days.mapIndexed { i, reading ->
                    JournalEntry(reading.date, linkedMapOf(
                        Behavior.HYDRATED to (i > 0),
                        Behavior.CAFFEINE_LATE to (i > 1 || route != "insightsunlocked"),
                        Behavior.ALCOHOL to (i == 0),
                        Behavior.SCREEN_IN_BED to (i > 0),
                        Behavior.READ_BEFORE_BED to (i == 1),
                    ))
                }
                sample.copy(days = days, journal = journal)
            }
            RecoveryInsightsSheet(example, date, initialSleep = route == "insightssleep", onDismiss = close)
        }
        route.startsWith("net") -> {
            val entries = remember(date) {
                List(90) { i -> NetDay(date.minusDays(i.toLong()), 1090.0 + i * 53 % 1200, 2110.0 + i * 127 % 610) }
                    .filterIndexed { i,_ -> i % 8 != 5 }.reversed()
            }
            var open by remember(route) { mutableStateOf(route != "netcard") }
            Column(Modifier.fillMaxWidth().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Trends", color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                NetEnergyCard(entries,date) { open = true }
            }
            if (open) NetEnergySheet(entries, date, { open = false }, startTotal = route == "nettotal")
        }
        else -> {
            val detail = when (route) {
                "stress", "stresschart", "stresslevels" -> Detail.STRESS
                "recovery", "recoverytrends" -> Detail.RECOVERY
                "energy" -> Detail.ENERGY
                else -> Detail.STRAIN
            }
            // Recompute a short history so the sheet and the dial underneath share the same early baseline.
            val preview = remember(sample, date, route) {
                val raw = sample.raw
                if (route == "calibration" && raw != null) {
                    sample.copy(selectedDate = date, days = Scoring.buildDays(raw, sample.settings, date, 3))
                } else sample.copy(selectedDate = date)
            }
            val anchor = when (route) {
                "strainzones", "strainhistory" -> "strain_trends"
                "recoverytrends" -> "recovery_trends"
                "stresschart" -> "stress_day"
                "stresslevels" -> "stress_levels"
                else -> null
            }
            val list = rememberLazyListState()
            if (anchor != null) {
                val top = WindowInsets.statusBars.getTop(LocalDensity.current) + with(LocalDensity.current) { 58.dp.roundToPx() }
                LaunchedEffect(route, list) {
                    // Locate the real item by key, even when the timeline or summary changes height.
                    val count = snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > 0 }
                    var next = 0
                    while (next < count) {
                        val visible = list.layoutInfo.visibleItemsInfo
                        val target = visible.firstOrNull { it.key == anchor }
                        if (target != null) {
                            // The zone chart immediately precedes the Strain trends.
                            val index = if (route == "strainzones") target.index - 1 else target.index
                            list.scrollToItem(index.coerceAtLeast(0), -top)
                            break
                        }
                        next = (visible.lastOrNull()?.index?.plus(1) ?: count).coerceAtLeast(next + 1)
                        if (next < count) list.scrollToItem(next)
                    }
                }
            }
            CompositionLocalProvider(LocalMetricListState provides list) {
                DetailScreen(detail, preview, close, { selected = it }, { _,_ -> }, {}, {}, {})
            }
            if (route == "calibration" || route == "calibrationready") {
                StrainCalibration(preview.selectedDay ?: day, preview.ai.plans[date]?.plan?.strainTarget, startOpen = true)
            }
        }
    }
}
