package dev.watchtracker.ui.cycle

import dev.watchtracker.ui.components.StatusText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.cycle.CycleInsights
import dev.watchtracker.domain.cycle.CycleOutlook
import dev.watchtracker.domain.cycle.CyclePhase
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.DetailScaffold
import dev.watchtracker.ui.components.Glyph
import dev.watchtracker.ui.components.InsightCard
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.PatternCard
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.PixelGlyph
import dev.watchtracker.ui.components.Stat
import dev.watchtracker.ui.components.ThemedTile
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Shown wherever a prediction is; predictions are awareness, never contraception or diagnosis. */
const val CYCLE_DISCLAIMER =
    "Estimates only. Not contraception or medical advice."

private val health = CardThemes.cycle

/** One line on the hero: where the next period stands. */
internal fun headline(outlook: CycleOutlook): String {
    val today = outlook.today
    val next = outlook.nextPeriod
    return when {
        outlook.cycleStart == null -> "Log your last period to begin"
        outlook.phase == null -> "${outlook.cycleDay} days since your last period"
        outlook.onPeriod -> "Period, day ${outlook.cycleDay}"
        outlook.daysLate == 1 -> "Period is 1 day late"
        outlook.daysLate > 1 -> "Period is ${outlook.daysLate} days late"
        next == null -> "Cycle day ${outlook.cycleDay}"
        else -> when (val n = ChronoUnit.DAYS.between(today, next.date)) {
            0L -> "Period expected today"
            1L -> "Period expected tomorrow"
            else -> "Period in about $n days"
        }
    }
}

internal val LocalCycleCardPreview = staticCompositionLocalOf<CycleUiState?> { null }

/**
 * Cycle at a glance for Home: a mini ring with today's day and phase and when the next period
 * is due. [compact] renders the 168 by 196 pattern card used in the "Your day" carousel.
 */
@Composable
fun CycleCard(onOpen: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val preview = LocalCycleCardPreview.current
    val cycle = if (preview != null) preview else {
        val vm: CycleViewModel = viewModel()
        val state by vm.state.collectAsStateWithLifecycle()
        LaunchedEffect(vm) { vm.ensureLoaded() }
        state
    }
    val outlook = cycle.outlook
    val today = LocalDate.now()
    val logged = cycle.data.flow[today] ?: dev.watchtracker.domain.cycle.Flow.SPOTTING.takeIf {
        today in cycle.data.spotting
    }

    val value = outlook?.cycleDay?.takeIf { outlook.phase != null }?.let { "Day $it" } ?: if (outlook?.cycleStart == null) "Log" else "—"
    val caption = when {
        outlook == null -> "Loading"
        outlook.cycleStart == null -> "Log a period to start"
        else -> headline(outlook)
    }
    if (compact) {
        PatternCard(health, title = outlook?.phase?.label ?: "Cycle", value = value, caption = caption, onClick = onOpen, modifier = modifier, seed = 7)
        return
    }

    val shape = RoundedCornerShape(22.dp)
    val empty = logged == null && outlook != null && outlook.cycleStart == null
    val tint = outlook?.phase?.let(CycleColors::phase) ?: CycleColors.period
    Column(modifier.fillMaxWidth().clip(shape).background(Palette.surface)
        .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0f), tint.copy(alpha = .10f))))
        .clickable(role = Role.Button, onClickLabel = "Open cycle", onClick = onOpen)
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(when {
                    logged != null -> "Flow logged"
                    empty -> "Start cycle tracking"
                    outlook == null -> "Cycle"
                    else -> caption
                }, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                StatusText(when {
                    logged != null -> listOfNotNull(logged.label, outlook?.cycleDay?.let { "Day $it" }).joinToString(" · ")
                    empty -> "Set up your cycle calendar"
                    outlook == null -> "Loading…"
                    outlook.phase == null -> "View cycle history"
                    else -> "${outlook.phase.label} · Day ${outlook.cycleDay}"
                }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            val ring = outlook?.let(::ringDays).orEmpty()
            CycleRing(ring, outlook?.cycleDay?.takeIf { ring.isNotEmpty() }, size = 52.dp, stroke = 6.dp,
                track = tint.copy(alpha = .20f)) {
                if (ring.isEmpty()) Drop(CycleColors.period, Modifier.size(18.dp))
            }
            Spacer(Modifier.width(6.dp))
            Chevron(tint = Palette.textSecondary)
        }
        if (outlook?.phase != null && outlook.cycleDay != null) {
            val progress = (outlook.cycleDay.toFloat() / outlook.stats.cycleLength.coerceAtLeast(1)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(tint.copy(alpha = .18f))) {
                Box(Modifier.fillMaxWidth(progress).height(6.dp).background(tint, RoundedCornerShape(50)))
            }
        }
    }
}
