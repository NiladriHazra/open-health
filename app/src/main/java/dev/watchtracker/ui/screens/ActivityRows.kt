package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.SleepStage
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.ui.components.formatCompact
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.time.ZoneId

/** Sleep's accent in rows and cards: the lavender of the sleep tile, deeper on light backgrounds. */
internal val sleepAccent: Color get() = if (Palette.isDark) Color(0xFFA996F5) else Color(0xFF7458DB)

/** Same stage inks as the sleep screen: warm for awake, cool and deepening toward deep sleep. */
private fun stageInk(stage: SleepStage): Color = when (stage) {
    SleepStage.AWAKE -> Color(0xFFFF8A6B)
    SleepStage.REM -> Color(0xFF6CCBF5)
    SleepStage.LIGHT, SleepStage.SLEEPING -> Color(0xFF4F7FF7)
    SleepStage.DEEP -> Color(0xFF7354E6)
}

/**
 * One activity on Home: a tinted icon tile, the name with its time span beneath, and the headline
 * number in the activity's colour. [below] adds a detail under the row, such as sleep's stages.
 */
@Composable
internal fun TodayActivityRow(
    tint: Color,
    icon: ImageVector,
    name: String,
    span: String,
    value: String,
    onClick: () -> Unit,
    below: (@Composable () -> Unit)? = null,
) {
    val shape = dev.watchtracker.ui.components.CardShape
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = "Open $name", onClick = onClick)
            .pressSquish(0.98f)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = if (Palette.isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(span, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(value, style = TextStyle(fontFamily = Heading, fontSize = 20.sp, letterSpacing = (-0.3).sp), color = tint, maxLines = 1)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        }
        if (below != null) {
            Spacer(Modifier.height(10.dp))
            below()
        }
    }
}

/** The night as one thin bar of its stages in time order, so the row shows how it went at a glance. */
@Composable
internal fun SleepStageStrip(sleep: SleepSummary, modifier: Modifier = Modifier, height: Int = 6) {
    val spans = sleep.stages.sortedBy { it.start }
    if (spans.isEmpty()) return
    val from = spans.first().start.toEpochMilli()
    val to = spans.last().end.toEpochMilli()
    if (to <= from) return
    val track = Palette.ink.copy(alpha = 0.06f)
    Canvas(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(50))) {
        drawRect(track)
        val gap = 1.dp.toPx()
        spans.forEach { s ->
            val x0 = (s.start.toEpochMilli() - from).toFloat() / (to - from) * size.width
            val x1 = (s.end.toEpochMilli() - from).toFloat() / (to - from) * size.width
            // Brief wakes and stage flickers join their neighbours instead of fraying the bar.
            val w = (x1 - x0 - if (x1 - x0 > gap * 4) gap else 0f).coerceAtLeast(1f)
            drawRoundRect(stageInk(s.stage), Offset(x0, 0f), Size(w, size.height), CornerRadius(1.5.dp.toPx()))
        }
    }
}

/** Home's sleep row: time asleep in the sleep accent and the night's stages underneath. */
@Composable
internal fun SleepActivityRow(sleep: SleepSummary, zone: ZoneId, onClick: () -> Unit) {
    TodayActivityRow(
        tint = sleepAccent,
        icon = Icons.Outlined.Bedtime,
        name = "Sleep",
        span = "${sleep.start.formatCompact(zone)} to ${sleep.end.formatCompact(zone)}",
        value = sleep.asleep.formatHm(),
        onClick = onClick,
        below = if (sleep.stages.isNotEmpty()) ({ SleepStageStrip(sleep) }) else null,
    )
}

/**
 * Sleep on the full activities screen, in the same card as a workout: time asleep, the stage
 * strip, and the stage totals the watch shared.
 */
@Composable
internal fun SleepActivityCard(sleep: SleepSummary, zone: ZoneId, onClick: () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    val tint = sleepAccent
    Column(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(role = Role.Button, onClickLabel = "Open sleep", onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = if (Palette.isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Bedtime, null, tint = tint, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Sleep", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1)
                Text("${sleep.start.formatCompact(zone)} to ${sleep.end.formatCompact(zone)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
            }
            Text(sleep.asleep.formatHm(), style = TextStyle(fontFamily = Heading, fontSize = 22.sp, letterSpacing = (-0.3).sp), color = tint, maxLines = 1)
        }
        if (sleep.stages.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SleepStageStrip(sleep, height = 8)
        }
        val stats = buildList {
            add("In bed" to sleep.inBed)
            listOf(SleepStage.DEEP, SleepStage.REM, SleepStage.AWAKE).forEach { st ->
                sleep.stageTotals[st]?.takeIf { it > Duration.ZERO }?.let { add(st.label to it) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.forEach { (label, d) ->
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
                    Text(d.formatHm(), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1)
                }
            }
        }
    }
}
