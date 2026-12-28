package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.workout.ManualActivity
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.roundToInt

/** Shown only after the local log accepts a new entry. Opening history never replays this receipt. */
@Composable
internal fun ActivityCompletion(
    row: ManualActivity, zone: ZoneId, savedAt: Long, preview: Boolean,
    enabled: Boolean, view: () -> Unit, discard: () -> Unit,
) {
    val saved = Instant.ofEpochMilli(savedAt).atZone(zone)
    val start = row.start.atZone(zone)
    val day = when (start.toLocalDate()) {
        LocalDate.now(zone) -> "Today"
        else -> start.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    }
    val stamp = saved.format(DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a"))
    val success = if (Palette.isDark) Color(0xFF72D8B0) else Color(0xFF156A4F)
    val danger = if (Palette.isDark) Color(0xFFFF9079) else Color(0xFFB83D27)
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale
        val compact = maxWidth < 290.dp * fontScale
        val pin = maxHeight >= 240.dp * fontScale
        Column(if (pin) Modifier.fillMaxSize() else Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(
                if (pin) Modifier.weight(1f).fillMaxWidth().workoutListEdge(scroll).verticalScroll(scroll) else Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().background(success.copy(alpha = .10f), RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, Modifier.size(19.dp), tint = success)
                    Text(if (preview) "Sample log · $stamp" else "Saved · $stamp",
                        style = MaterialTheme.typography.labelLarge, color = success)
                }
                Applause()
                Text(row.title, Modifier.semantics { heading() }, style = headingStyle(25.sp),
                    textAlign = TextAlign.Center, color = Palette.textPrimary)
                Text("$day · ${start.format(DateTimeFormatter.ofPattern("h:mm a"))}",
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = Palette.textSecondary)
                Spacer(Modifier.height(22.dp))
                val duration = "${row.minutes / 60}:${(row.minutes % 60).toString().padStart(2, '0')}:00"
                // A manual log has no pause samples. Elapsed time cannot establish active duration.
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                    DurationCell(duration, "Total duration", Modifier.weight(1f))
                    VerticalDivider(Modifier.padding(vertical = 4.dp), color = Palette.hairline)
                    val finish = start.plusMinutes(row.minutes.toLong())
                    DurationCell(finish.format(DateTimeFormatter.ofPattern("h:mm a")), "Finished", Modifier.weight(1f))
                }
                Spacer(Modifier.height(20.dp))
                row.effort?.let { effort ->
                    SoftCard(shape = RoundedCornerShape(22.dp), padding = 15.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Perceived effort", Modifier.weight(1f), color = Palette.textPrimary,
                                style = MaterialTheme.typography.titleSmall)
                            Text(if (compact) "$effort / 10" else "${effortWords[effort - 1]} · $effort / 10",
                                color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                row.distance?.let { distance ->
                    val unit = if (row.miles) "mi" else "km"
                    val amount = BigDecimal.valueOf(distance).stripTrailingZeros().toPlainString() + " $unit"
                    val seconds = (row.minutes * 60.0 / distance).roundToInt()
                    val pace = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} /$unit"
                    if (compact || amount.length > 11 || pace.length > 11) {
                        CompletionTile(Icons.Outlined.LocationOn, "Distance", amount)
                        Spacer(Modifier.height(8.dp))
                        CompletionTile(Icons.Outlined.Timer, "Pace", pace)
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompletionTile(Icons.Outlined.LocationOn, "Distance", amount, Modifier.weight(1f))
                            CompletionTile(Icons.Outlined.Timer, "Pace", pace, Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                row.energy?.let { energy ->
                    val value = BigDecimal.valueOf(energy).stripTrailingZeros().toPlainString()
                    CompletionTile(Icons.Outlined.LocalFireDepartment, "Active energy", "$value " + if (row.kilojoules) "kJ" else "kcal")
                }
                Spacer(Modifier.height(16.dp))
            }
            Button(view, Modifier.ownRow().padding(top = 8.dp).heightIn(min = 42.dp), enabled = enabled) {
                Text("View activity")
            }
            GlassTextButton(discard, Modifier.ownRow().padding(vertical = 5.dp).heightIn(min = 42.dp), enabled = enabled, ink = danger) {
                Text("Discard", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun DurationCell(value: String, title: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(value, style = headingStyle(30.sp).copy(color = Palette.textPrimary), maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 15.sp, maxFontSize = 30.sp))
        Text(title, color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CompletionTile(icon: ImageVector, title: String, value: String, modifier: Modifier = Modifier) {
    SoftCard(modifier, shape = RoundedCornerShape(17.dp), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).border(1.dp, Palette.divider, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(20.dp), tint = Palette.textSecondary)
            }
            Column(Modifier.weight(1f)) {
                BasicText(value, style = headingStyle(18.sp).copy(color = Palette.textPrimary), maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 18.sp))
                Text(title, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
        }
    }
}

/** Two offset palms meet twice. Confetti settles once and never runs in the background. */
@Composable
internal fun Applause(played: androidx.compose.runtime.MutableState<Boolean> = rememberSaveable { mutableStateOf(false) }) {
    val reduced = rememberReduceMotion()
    val motion = remember(reduced) { Animatable(if (reduced || played.value) 1f else 0f) }
    LaunchedEffect(motion) {
        played.value = true
        if (!reduced && motion.value < 1f) motion.animateTo(1f, tween(1350, easing = LinearEasing))
    }
    Spacer(Modifier.fillMaxWidth().height(102.dp).drawWithCache {
        // Artwork in a 72-unit square. A single outline keeps each finger joint continuous at any density.
        val palm = Path().apply {
            moveTo(20f, 35f)
            lineTo(20f, 18f)
            cubicTo(20f, 12f, 27f, 12f, 27f, 18f)
            lineTo(27f, 31f)
            lineTo(28f, 13f)
            cubicTo(28f, 7f, 35f, 7f, 35f, 13f)
            lineTo(35f, 30f)
            lineTo(36f, 16f)
            cubicTo(36f, 10f, 43f, 10f, 43f, 16f)
            lineTo(43f, 32f)
            lineTo(44f, 22f)
            cubicTo(44f, 17f, 51f, 17f, 51f, 22f)
            lineTo(51f, 43f)
            cubicTo(51f, 64f, 30f, 69f, 19f, 54f)
            lineTo(9f, 39f)
            cubicTo(5f, 32f, 12f, 29f, 16f, 34f)
            lineTo(20f, 39f)
            close()
        }
        val face = Brush.verticalGradient(listOf(Color(0xFFFFFDF5), Color(0xFFFFE5A7)), 14f, 64f)
        val gold = Brush.linearGradient(listOf(Color(0xFFF2C56D), Color(0xFFBE7C20), Color(0xFFF3C160)),
            Offset(17f, 12f), Offset(44f, 66f))
        val edge = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val scaleFactor = 75.dp.toPx() / 72f
        val confetti = listOf(Color(0xFFE6AB41), Color(0xFF9D83D2), Color(0xFF55AF93), Color(0xFFE8826F))
        val opacity = if (Palette.isDark) .56f else .38f
        onDrawBehind {
            val p = motion.value
            val spread = (1f - p) * (1f + cos(p * 17f)) * .5f
            repeat(24) { i ->
                val fraction = ((i * 47 + 11) % 113) / 113f
                val x = center.x + (if (i % 2 == 0) 1f else -1f) *
                    (48.dp.toPx() + fraction * (center.x - 52.dp.toPx()))
                val y = size.height * (.1f + ((i * 11) % 25) / 31f - (1f - p) * .58f)
                if (y > 4.dp.toPx()) {
                    val pos = Offset(x, y)
                    rotate(i * 37f + p * 155f, pos) {
                        drawRoundRect(confetti[i % 4].copy(alpha = opacity), pos,
                            Size(2.dp.toPx(), (3 + i % 5).dp.toPx()))
                    }
                }
            }
            translate(center.x - 36f * scaleFactor, center.y - 34f * scaleFactor) {
                scale(scaleFactor, scaleFactor, Offset.Zero) {
                    translate(10f + 5f * spread, 0f) {
                        rotate(12f + spread * 9f, Offset(33f, 57f)) {
                            drawPath(palm, Color(0xFFFFD782))
                            drawPath(palm, gold, style = edge)
                        }
                    }
                    translate(3f - 6f * spread, 1f) {
                        rotate(-35f - spread * 15f, Offset(35f, 39f)) {
                            drawPath(palm, face)
                            drawPath(palm, gold, style = edge)
                        }
                    }
                    for (i in -1..1) {
                        rotate(i * 25f, Offset(39f, 21f)) {
                            drawLine(gold, Offset(39f, 1f), Offset(39f, 5f), 2.4f, cap = StrokeCap.Round)
                        }
                    }
                }
            }
        }
    })
}
