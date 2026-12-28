package dev.watchtracker.ui.screens

import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import dev.watchtracker.ui.components.Tray
import dev.watchtracker.ui.components.tile
import dev.watchtracker.ui.components.CardArrow
import kotlin.math.roundToInt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.ui.components.CardHeading
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.TickBar
import dev.watchtracker.ui.components.rememberReveal
import dev.watchtracker.ui.food.softCard
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.headingStyle
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** What a weight is made of, in per cent. Null when the readings can't belong to the same body on the same day. */
internal data class BodyShare(val lean: Float, val fat: Float)

internal fun bodyShare(weight: BodyLine?, lean: BodyLine?, fat: BodyLine?): BodyShare? {
    if (weight == null || lean == null || fat == null || weight.value <= 0) return null
    if (listOf(lean, fat).any { abs(ChronoUnit.DAYS.between(it.at, weight.at)) > 14 }) return null
    val leanShare = lean.value / weight.value * 100
    val total = leanShare + fat.value
    return if (leanShare <= 0 || fat.value <= 0 || total !in 85.0..105.0) null else BodyShare(leanShare.toFloat(), fat.value.toFloat())
}

/** A change this large between two weigh-ins is more likely a wrong entry than a real one. */
internal fun BodyLine.suspectChange(): Boolean {
    val before = history.lastOrNull { it.first < at }?.second ?: return false
    return before > 0 && abs(value - before) / before > .25
}

/** Weight on a wide tile, with what it's made of on two smaller ones beneath, all in one tray. */
@Composable
internal fun BodyComposition(weight: BodyLine, lean: BodyLine, fat: BodyLine, share: BodyShare, sex: dev.watchtracker.domain.Sex, open: (String) -> Unit) {
    val reveal = rememberReveal()
    LaunchedEffect(reveal) { reveal.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    Tray {
        Column(Modifier.fillMaxWidth().tile().clickable(role = Role.Button) { open(weight.label) }.padding(14.dp)) {
            CardHeading(Icons.Outlined.MonitorWeight, "Weight") { CardArrow() }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Reading(weight, 28)
                    Text(if (weight.suspectChange()) "Big jump from the last weigh-in. Check that reading." else weight.changeLine() ?: "One reading",
                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                Box(Modifier.weight(1.1f).height(64.dp)) { ReadingTrace(weight) }
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LeanTile(lean, share, Modifier.weight(1f).fillMaxHeight(), reveal::value, open)
            FatTile(fat, sex, Modifier.weight(1f).fillMaxHeight(), reveal::value, open)
        }
    }
}

private val LeanInk = Color(0xFF2DBE8B)
private val FatInk = Color(0xFFF5A43C)

@Composable
private fun Reading(line: BodyLine, size: Int) {
    Row {
        Text(line.format(line.value), Modifier.alignByBaseline(), style = headingStyle(size.sp), color = Palette.textPrimary)
        Text(if (line.unit == "%") "%" else " ${line.unit}", Modifier.alignByBaseline(),
            style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
    }
}

/** Lean mass: its recent readings, or its share of the weight until there are enough to draw. */
@Composable
private fun LeanTile(line: BodyLine, share: BodyShare, modifier: Modifier, reveal: () -> Float, open: (String) -> Unit) {
    Column(modifier.tile().clickable(role = Role.Button) { open(line.label) }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        CardHeading(Icons.Filled.FitnessCenter, line.label)
        Spacer(Modifier.weight(1f))
        if (line.history.size >= 2 && !line.suspectChange()) Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(44.dp)) { ReadingTrace(line) }
        else TickBar(listOf(LeanInk to share.lean, Palette.track to (100f - share.lean)),
            Modifier.padding(vertical = 10.dp).fillMaxWidth().height(16.dp)
                .semantics { contentDescription = "Lean mass is ${share.lean.roundToInt()} percent of weight" }, reveal)
        Reading(line, 26)
        Text((if (line.suspectChange()) null else line.changeLine()) ?: "${share.lean.roundToInt()}% of weight",
            style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1)
    }
}

/** Body fat on a curved gauge, with the band it falls in filled. */
@Composable
private fun FatTile(line: BodyLine, sex: dev.watchtracker.domain.Sex, modifier: Modifier, reveal: () -> Float, open: (String) -> Unit) {
    val bands = remember(sex) { dev.watchtracker.domain.Personalise.bodyFatBands(sex) }
    val label = remember(sex, line.value) { dev.watchtracker.domain.Personalise.bodyFatBand(sex, line.value) }
    val low = bands.first().from
    val high = bands.last().from + 15
    fun at(v: Double) = ((v - low) / (high - low)).toFloat().coerceIn(0f, 1f)
    val band = bands.firstOrNull { it.label == label }
    val (ink, text) = when (label) {
        "High", "Below essential" -> FatInk to if (Palette.isDark) FatInk else Color(0xFF96500A)
        else -> LeanInk to if (Palette.isDark) LeanInk else Color(0xFF12734F)
    }
    Column(modifier.tile().clickable(role = Role.Button) { open(line.label) }.padding(top = 14.dp)) {
        Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            CardHeading(Icons.Filled.WaterDrop, line.label)
            Spacer(Modifier.height(3.dp))
            Reading(line, 26)
            Text(label, style = MaterialTheme.typography.labelLarge, color = text, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        dev.watchtracker.ui.components.ArcGauge(at(line.value), at(band?.from ?: low), at((band?.until ?: low).coerceAtMost(high)), ink,
            Modifier.padding(top = 8.dp).fillMaxWidth().height(58.dp)
                .semantics { contentDescription = "Body fat ${line.format(line.value)} percent, $label" }, reveal)
    }
}
