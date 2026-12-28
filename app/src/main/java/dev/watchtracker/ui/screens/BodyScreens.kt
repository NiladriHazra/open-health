package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.StatTiles
import dev.watchtracker.ui.components.Stat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.WaterDrop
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.AgeFactor
import dev.watchtracker.domain.BioAge
import dev.watchtracker.domain.Body
import dev.watchtracker.domain.BodyMeasure
import dev.watchtracker.domain.EnergyScore
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.DetailScaffold
import dev.watchtracker.ui.components.MetricRow
import dev.watchtracker.ui.components.MetricThemes
import dev.watchtracker.ui.components.Panel
import dev.watchtracker.ui.components.SquircleRing
import dev.watchtracker.ui.components.ThemedTile
import dev.watchtracker.ui.components.TrendLine
import dev.watchtracker.ui.components.oneDecimal
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.US)

/**
 * Body composition from the watch's BIA sensor or a smart scale: latest readings, 30-day
 * changes and trend charts, plus biological age and today's energy when they're available.
 */
@Composable
fun BodyScreen(
    raw: RawHealthData,
    bioAge: BioAge?,
    energy: EnergyScore?,
    onBack: () -> Unit,
) {
    val body = remember(raw) { Body.summarise(raw) }
    var selected by remember { mutableStateOf(LocalDate.now(raw.zone)) }
    val watch = watchStatus()
    DetailScaffold(title = "Body", date = null, onBack = onBack) {
        if (energy != null) item { EnergyCard(energy) }
        if (bioAge != null) item { BioAgeCard(bioAge) }
        if (body.isEmpty) {
            item {
                Panel(title = "No body composition yet", theme = CardThemes.health) {
                    Text(
                        "Measure on your watch or a smart scale.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.textSecondary,
                    )
                    if (watch?.canBodyComposition == true) {
                        Spacer(Modifier.height(12.dp))
                        MeasureOnWatchRow(WatchMeasureKind.BODY)
                    }
                }
            }
            return@DetailScaffold
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTiles(listOfNotNull(
                    body.weightKg?.let { m -> Stat(Icons.Outlined.MonitorWeight, "Weight", m.latest.oneDecimal(), "kg", changeText(m, "kg", lowerIsBetter = null)) },
                    body.bodyFatPct?.let { m -> Stat(Icons.Outlined.LocalFireDepartment, "Body fat", m.latest.oneDecimal(), "%", changeText(m, "%", lowerIsBetter = true)) },
                    body.leanMassKg?.let { m -> Stat(Icons.Outlined.FitnessCenter, "Lean mass", m.latest.oneDecimal(), "kg", changeText(m, "kg", lowerIsBetter = false)) },
                    body.skeletalMuscleKg?.let { m -> Stat(Icons.Outlined.FitnessCenter, "Skeletal muscle", m.latest.oneDecimal(), "kg", changeText(m, "kg", lowerIsBetter = false)) },
                    body.bodyWaterKg?.let { m -> Stat(Icons.Outlined.WaterDrop, "Body water", m.latest.oneDecimal(), "kg",
                        body.bodyWaterPct?.let { "${it.roundToInt()}% of body weight" } ?: changeText(m, "kg", lowerIsBetter = null)) },
                    body.boneMassKg?.let { m -> Stat(Icons.Outlined.Straighten, "Bone mass", m.latest.oneDecimal(), "kg", changeText(m, "kg", lowerIsBetter = null)) },
                    body.bmrKcal?.let { m -> Stat(Icons.Outlined.Bloodtype, "Resting burn", "%,d".format(Locale.US, m.latest.roundToInt()), "kcal", "Burned at rest per day") },
                ))
                if (watch?.canBodyComposition == true) MeasureOnWatchRow(WatchMeasureKind.BODY)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                body.bmi?.let { bmi -> DerivedTile("BMI", bmi.oneDecimal(), Body.bmiBand(bmi).label, Modifier.weight(1f)) }
                body.fatMassKg?.let { DerivedTile("Fat mass", "${it.oneDecimal()} kg", "From weight and fat %", Modifier.weight(1f)) }
                body.leanMassIndex?.let { DerivedTile("Lean index", it.oneDecimal(), "kg per m²", Modifier.weight(1f)) }
            }
        }
        listOfNotNull(
            body.weightKg?.let { Triple("Weight", it, CardThemes.strain) },
            body.bodyFatPct?.let { Triple("Body fat", it, MetricThemes.calories) },
            body.leanMassKg?.takeIf { it.history.size >= 2 }?.let { Triple("Lean mass", it, CardThemes.recovery) },
        ).filter { it.second.history.size >= 2 }.forEach { (title, measure, theme) ->
            item {
                val history = remember(measure) { measure.history.takeLast(30) }
                val (date, value) = history.firstOrNull { it.first == selected } ?: history.last()
                val unit = if (title == "Body fat") "%" else "kg"
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${value.oneDecimal()} $unit", style = MaterialTheme.typography.headlineLarge.copy(fontFamily = Heading),
                                color = Palette.textPrimary)
                            Text(shortDate.format(date), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Average", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                            Text("${history.map { it.second }.average().oneDecimal()} $unit",
                                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        }
                    }
                    TrendLine(values = history, selected = date, onSelect = { selected = it }, color = theme.fill,
                        format = { it.oneDecimal() }, unit = unit, summary = false)
                }
            }
        }
    }
}

/** "Down 1.2 kg since 8 Sep" style change line; null when there's no earlier reading. */
private fun changeText(m: BodyMeasure, unit: String, lowerIsBetter: Boolean?): String? {
    val change = m.change ?: return "Measured ${shortDate.format(m.history.lastOrNull()?.first ?: return null)}"
    if (abs(change) < 0.05) return "Steady over 30 days"
    val direction = if (change > 0) "Up" else "Down"
    val verdict = when {
        lowerIsBetter == null -> ""
        (change < 0) == lowerIsBetter -> ", nice"
        else -> ""
    }
    return "$direction ${abs(change).oneDecimal()} $unit in 30 days$verdict"
}

@Composable
private fun DerivedTile(label: String, value: String, caption: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.surface)
            .padding(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
        Text(value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 22.sp), color = Palette.textPrimary)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = Palette.textMuted, maxLines = 1)
    }
}

/** Biological age next to calendar age, the factors that moved it, and how sure the estimate is. */
@Composable
fun BioAgeCard(bio: BioAge, modifier: Modifier = Modifier) {
    val younger = bio.delta < 0
    val theme = if (younger) CardThemes.recovery else CardThemes.stress
    ThemedTile(theme, modifier.fillMaxWidth(), seed = 3) {
        Column(Modifier.padding(16.dp)) {
            Text("Biological age", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(bio.biological.oneDecimal(), style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 52.sp), color = Palette.textPrimary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.padding(bottom = 10.dp)) {
                    Text(
                        when {
                            abs(bio.delta) < 0.5 -> "Same as your age"
                            younger -> "${abs(bio.delta).oneDecimal()} years younger"
                            else -> "${bio.delta.oneDecimal()} years older"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = theme.fill,
                    )
                    Text("Calendar age ${bio.chronological}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
            }
            bio.paceOfAging?.let { pace ->
                Text(
                    "Pace of ageing ${"%.2f".format(Locale.US, pace)}x " + if (pace < 1) "(slowing)" else if (pace > 1.05) "(speeding up)" else "(steady)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary,
                )
            }
            Spacer(Modifier.height(14.dp))
            bio.factors.forEach { FactorRow(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                "${bio.confidence.label} confidence. Not a medical test.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.textMuted,
            )
        }
    }
}

@Composable
private fun FactorRow(f: AgeFactor) {
    val good = f.years < 0
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(f.name + if (f.estimated) " (estimated)" else "", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            Text("${f.value} · ${f.reference}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Text(
            (if (f.years > 0) "+" else "") + f.years.oneDecimal() + " y",
            Modifier
                .clip(RoundedCornerShape(50))
                .background((if (good) CardThemes.recovery.fill else CardThemes.stress.fill).copy(alpha = 0.16f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (good) CardThemes.recovery.fill else CardThemes.stress.fill,
        )
    }
}

/** Morning energy as a ring with the components that made it. */
@Composable
fun EnergyCard(energy: EnergyScore, modifier: Modifier = Modifier) {
    val theme: CardTheme = CardThemes.goals
    ThemedTile(theme, modifier.fillMaxWidth(), seed = 1) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquircleRing(energy.score / 100f, theme.fill, size = 88.dp, stroke = 8.dp) {
                    Text("${energy.score}", style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 30.sp), color = Palette.textPrimary)
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        if (energy.source == dev.watchtracker.domain.EnergySource.SAMSUNG) "Samsung Energy Score" else "Energy",
                        style = MaterialTheme.typography.titleMedium,
                        color = Palette.textPrimary,
                    )
                    Text(energy.label, style = MaterialTheme.typography.headlineSmall, color = theme.fill)
                }
            }
            Spacer(Modifier.height(14.dp))
            energy.components.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
                        Text(c.detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    Box(Modifier.width(72.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.track)) {
                        Box(Modifier.fillMaxWidth(c.score / 100f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(theme.fill))
                    }
                    Text("${c.score}", Modifier.width(36.dp).padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary)
                }
            }
        }
    }
}
