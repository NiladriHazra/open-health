package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.theme.Palette
import java.text.NumberFormat
import java.util.Locale

private val typeInks = listOf(Color(0xFFF07938), Color(0xFF5386EA), Color(0xFF90949E))
private val muscleInks = listOf(
    0xFF598BEB, 0xFF37BA96, 0xFFE77A48, 0xFFBD7CEC, 0xFFE6A939, 0xFFE86C91, 0xFF489AAA,
    0xFF76BA60, 0xFFC25070, 0xFF7067D8, 0xFFC29273, 0xFF56BFD8, 0xFFACB34A, 0xFFD164BD,
    0xFF427B9E, 0xFF45965A, 0xFFCC633D, 0xFF8C56BA, 0xFF427BBF, 0xFF90949E,
).map { Color(it) }

private fun WorkSetShare.labelPercent(format: NumberFormat, total: Int): String = when {
    percent == 0 && count > 0 -> "<" + format.format(.01)
    percent == 100 && count < total -> ">" + format.format(.99)
    else -> format.format(percent / 100.0)
}

private fun WorkSetShare.setCount(): String = if (count == 1) "1 set" else "$count sets"

@Composable
internal fun SessionMuscles(session: StrengthSession) {
    val data = remember(session.sets) { workSetBreakdown(session) } ?: return
    var explained by rememberSaveable(session.id) { mutableStateOf(false) }
    var expanded by rememberSaveable(session.id) { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val format = remember(locale) { NumberFormat.getPercentInstance(locale) }
    val canExpand = data.targets.size > 5
    val visible = if (canExpand && !expanded) data.targets.take(4) else data.targets
    SoftCard(padding = 0.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = if (explained) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button, onClickLabel = if (explained) "Hide calculation" else "Explain calculation") {
                    explained = !explained
                }, verticalAlignment = Alignment.CenterVertically) {
                Text("Workout breakdown", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    color = Palette.textPrimary)
                Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = Palette.textSecondary)
            }
            if (explained) Text(
                "Each completed work set counts once, regardless of weight or duration. Strength covers compound and isolation exercises. Conditioning includes cardio drills. The ring groups sets by primary target.",
                Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            SetTypeSplit(data, format)
            HorizontalDivider(Modifier.padding(top = 16.dp), color = Palette.divider)
        }
        val toggle = if (!canExpand) Modifier else Modifier
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .clickable(role = Role.Button, onClickLabel = if (expanded) "Show fewer targets" else "Show all targets") {
                expanded = !expanded
            }
        Column(Modifier.fillMaxWidth().then(toggle).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Primary targets", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    color = Palette.textPrimary)
                if (canExpand) Text(if (expanded) "Show less" else "Show all (${data.targets.size})",
                    style = MaterialTheme.typography.labelLarge, color = Palette.accent)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                if (maxWidth >= 300.dp * scale) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = if (expanded) Alignment.Top else Alignment.CenterVertically) {
                        TargetRing(data, Modifier.size(108.dp * scale))
                        TargetList(visible, data.total, format, Modifier.weight(1f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        TargetRing(data, Modifier.size(minOf(118.dp * scale, this@BoxWithConstraints.maxWidth)))
                        TargetList(visible, data.total, format, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun SetTypeSplit(data: WorkSetBreakdown, format: NumberFormat) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 143.dp * data.types.size.toFloat() * LocalDensity.current.fontScale) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                data.types.forEachIndexed { index, share ->
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                        Text(share.labelPercent(format, data.total), style = headingStyle(28.sp), color = Palette.textPrimary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(8.dp).background(typeInks[index], CircleShape))
                            Text("${share.label} · ${share.setCount()}", style = MaterialTheme.typography.bodySmall,
                                color = Palette.textSecondary)
                        }
                    }
                }
            }
        } else {
            TargetList(data.types, data.total, format, Modifier.fillMaxWidth(), typeInks)
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        data.types.forEachIndexed { index, share ->
            if (share.count > 0) Spacer(Modifier.weight(share.count.toFloat()).fillMaxHeight().background(typeInks[index]))
        }
    }
}

@Composable
private fun TargetList(
    rows: List<WorkSetShare>, total: Int, format: NumberFormat, modifier: Modifier, inks: List<Color> = muscleInks,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        rows.forEachIndexed { index, share ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).background(inks[index % inks.size], CircleShape))
                Text(share.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                Text(share.setCount(),
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                Text(share.labelPercent(format, total), Modifier.widthIn(min = 36.dp),
                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End, color = Palette.textPrimary)
            }
        }
    }
}

@Composable
private fun TargetRing(data: WorkSetBreakdown, modifier: Modifier) {
    Box(modifier.drawWithCache {
        val stroke = Stroke(size.minDimension * .09f)
        val side = size.minDimension - stroke.width
        val bounds = Size(side, side)
        val topLeft = Offset((size.width - side) / 2, (size.height - side) / 2)
        val brushes = data.targets.mapIndexed { index, _ ->
            val c = muscleInks[index % muscleInks.size]
            Brush.verticalGradient(listOf(lerp(c, Color.White, .18f), c, lerp(c, Color.Black, .1f)))
        }
        onDrawBehind {
            var angle = -90f
            data.targets.forEachIndexed { index, share ->
                val sweep = 360f * share.count / data.total
                val gap = if (data.targets.size == 1) 0f else minOf(2.6f, sweep * .15f)
                drawArc(brushes[index], angle + gap / 2, sweep - gap, false, topLeft, bounds, style = stroke)
                angle += sweep
            }
        }
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(data.total.toString(), style = headingStyle(27.sp), color = Palette.textPrimary)
            Text(if (data.total == 1) "work set" else "work sets", style = MaterialTheme.typography.labelMedium,
                color = Palette.textSecondary)
        }
    }
}
