package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.easeHeight
import androidx.compose.foundation.background
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.GlyphChip
import dev.watchtracker.ui.components.ThemedTile
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.watchtracker.domain.Coach
import dev.watchtracker.domain.Coaching
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.RecoveryZone
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.domain.TargetState
import dev.watchtracker.ui.components.HeartRateChart
import dev.watchtracker.ui.components.Hypnogram
import dev.watchtracker.ui.components.LegendItem
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.ProportionBar
import dev.watchtracker.ui.components.TargetBar
import dev.watchtracker.ui.components.ZoneBars
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.formatTime
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

internal val RecoveryZone.headline: String
    get() = when (this) {
        RecoveryZone.GREEN -> "Primed to perform"
        RecoveryZone.YELLOW -> "Maintaining"
        RecoveryZone.RED -> "Focus on recovery"
    }

/** Today's strain target and tonight's bedtime, as two themed tiles. */
@Composable
internal fun CoachPanel(
    day: DayMetrics,
    coaching: Coaching,
    modifier: Modifier = Modifier,
    onEditBedtime: (() -> Unit)? = null,
    ownSchedule: Boolean = false,
) {
    val big = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 40.sp, letterSpacing = (-1).sp)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Today's guidance", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            SourceBadge(coaching.byAi)
        }
        coaching.strainTarget?.let { target ->
            val strain = day.strain ?: 0.0
            val state = Coach.targetState(strain, target)
            ThemedTile(CardThemes.strain, Modifier.fillMaxWidth(), seed = 2) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphChip(CardThemes.strain, size = 30.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Optimal strain", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        StatusPill(when (state) {
                            TargetState.BUILDING -> "${(target.start - strain).oneDecimal()} to go"
                            TargetState.IN_RANGE -> "In range"
                            TargetState.OVER -> "Above target"
                        }, when (state) {
                            TargetState.BUILDING -> Palette.strain
                            TargetState.IN_RANGE -> Color(0xFF2BC48A)
                            TargetState.OVER -> Color(0xFFFF9330)
                        })
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("${target.start.trimmed()}–${target.endInclusive.trimmed()}", style = big, color = Palette.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    TargetBar(strain, target, Scoring.MAX_STRAIN)
                    Reasons(coaching.strainReasons, coaching.strainWhy, CardThemes.strain)
                }
            }
        }
        coaching.bedtime?.let { bed ->
            ThemedTile(
                CardThemes.sleep,
                Modifier.fillMaxWidth().then(if (onEditBedtime != null) Modifier.clickable(onClickLabel = "Set your sleep schedule", onClick = onEditBedtime) else Modifier),
                seed = 1,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphChip(CardThemes.sleep, size = 30.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Bedtime tonight", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        if (onEditBedtime != null) {
                            StatusPill(if (ownSchedule) "Your schedule" else "Set yours", CardThemes.sleep.deep)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(bed.bedtime.formatTime(), Modifier.weight(1f), style = big, color = Palette.textPrimary)
                        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                            Text("Wake ${bed.wakeTime.formatTime()}", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                            Text("${bed.timeInBed.formatHm()} in bed", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Reasons(
                        coaching.sleepReasons.ifEmpty {
                            if (bed.sleepDebt >= Duration.ofMinutes(10)) listOf("Sleep debt" to bed.sleepDebt.formatHm()) else emptyList()
                        },
                        coaching.sleepWhy,
                        CardThemes.sleep,
                    )
                }
            }
        }
    }
}

/** A card's status: the colour in a light wash, the words in full-strength ink. */
@Composable
private fun StatusPill(text: String, color: Color) = Text(
    text, Modifier.background(color.copy(alpha = if (Palette.isDark) .24f else .13f), RoundedCornerShape(50)).padding(horizontal = 11.dp, vertical = 5.dp),
    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1,
)

/**
 * Key facts as tiles side by side (up to 3 per row): small label over the value. Long values are
 * clipped to two lines; tap a tile to read it in full.
 */
@Composable
private fun Reasons(all: List<Pair<String, String>>, why: String?, theme: dev.watchtracker.ui.components.CardTheme) {
    // Drop tiles the model filled with a shrug ("unknown", "no data"); they say nothing.
    val blank = Regex("^(unknown|no data|n/?a|none|null|-+|—|tbd|not available)$", RegexOption.IGNORE_CASE)
    val reasons = all.filterNot { blank.matches(it.second.trim()) }
    if (reasons.isEmpty()) {
        why?.let { Text(dev.watchtracker.ui.components.emphasized(it), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2) }
        return
    }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(reasons) { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    val perRow = if (reasons.size == 2) 2 else 3
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        reasons.withIndex().chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (index, reason) ->
                    val open = expanded == index
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (open) theme.fill.copy(alpha = .16f) else Palette.surfaceHigh)
                            .clickable(role = androidx.compose.ui.semantics.Role.Button) { expanded = if (open) null else index }
                            .easeHeight()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(reason.first.replace("*", ""), style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            dev.watchtracker.ui.components.emphasized(reason.second),
                            style = MaterialTheme.typography.labelLarge,
                            color = Palette.textPrimary,
                            maxLines = if (open) Int.MAX_VALUE else 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun Double.trimmed(): String = if (this % 1.0 == 0.0) toInt().toString() else oneDecimal()

/** A tiny Atom marks what the AI decided; "Estimate" marks the built-in fallback. */
@Composable
internal fun SourceBadge(byAi: Boolean, color: dev.watchtracker.ui.atom.AtomColor = dev.watchtracker.ui.atom.AtomColor.SKY) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (byAi) {
            dev.watchtracker.ui.atom.Atom(size = 22.dp, color = color, expression = dev.watchtracker.ui.atom.AtomExpression.HAPPY, appear = false)
        } else {
            Text(
                "Estimate",
                Modifier.clip(RoundedCornerShape(50)).background(Palette.chip).padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Palette.textSecondary,
            )
        }
    }
}

/** Compact metric tile used in 2-up grids. */
@Composable
internal fun Tile(label: String, value: String, detail: String?, modifier: Modifier = Modifier, detailColor: Color = Palette.textSecondary) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Palette.chip)
            .padding(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text(detail ?: " ", style = MaterialTheme.typography.bodySmall, color = detailColor)
    }
}

@Composable
internal fun TileGrid(tiles: List<Triple<String, String, String?>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value, detail) -> Tile(label, value, detail, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** "▲ 4 vs avg" style comparison; arrows plus words, never colour alone. */
internal fun delta(value: Double?, baseline: Double?, unit: String): String? {
    if (value == null || baseline == null) return null
    val d = value - baseline
    if (abs(d) < 0.5) return "Same as avg"
    return "${if (d > 0) "▲" else "▼"} ${abs(d).roundToInt()}$unit vs avg"
}

/** Day heart-rate chart with workouts shaded. */
@Composable
internal fun HeartRateCard(day: DayMetrics, zone: ZoneId) {
    Panel(title = "Heart rate", theme = dev.watchtracker.ui.components.MetricThemes.heartRate) {
        val dayStart = day.date.atStartOfDay(zone).toInstant()
        val dayEnd = minOf(day.date.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now())
        HeartRateChart(day.hrSamples, day.workouts, dayStart, dayEnd, restingHr = day.restingHr,
            zoneScale = day.heartZones ?: dev.watchtracker.domain.HeartZones.maximum(190))
    }
}

@Composable
internal fun ZonesCard(day: DayMetrics, maxHr: Int, usualDays: List<DayMetrics> = emptyList()) = HeartZonesCard(day, maxHr, usualDays)

private val stageOrder = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP, SleepStage.SLEEPING)

/** Hypnogram plus the time spent in each stage. */
@Composable
internal fun SleepStagesCard(sleep: SleepSummary) = SleepStagesView(sleep)
