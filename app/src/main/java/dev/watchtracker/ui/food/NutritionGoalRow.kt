package dev.watchtracker.ui.food

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.*
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.rememberReduceMotion
import dev.watchtracker.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.roundToLong

/** Material has no salt icon: a tilted cap over a tapered body, drawn at the same 24 dp weight as the rest. */
private val SaltShaker: ImageVector by lazy {
    ImageVector.Builder("SaltShaker", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(8f, 9f); lineTo(16f, 9f); lineTo(17.4f, 19f); curveTo(17.5f, 20.2f, 16.8f, 21f, 15.6f, 21f)
            lineTo(8.4f, 21f); curveTo(7.2f, 21f, 6.5f, 20.2f, 6.6f, 19f); close()
            moveTo(8f, 9f); curveTo(8f, 5.2f, 9.6f, 3f, 12f, 3f); curveTo(14.4f, 3f, 16f, 5.2f, 16f, 9f)
            moveTo(9.4f, 15f); lineTo(14.6f, 15f)
        }
    }.build()
}

internal val Nutrient.goalSymbol: ImageVector get() = when (this) {
    Nutrient.CAFFEINE -> Icons.Outlined.LocalCafe
    Nutrient.ALCOHOL -> Icons.Outlined.WineBar
    Nutrient.WATER -> Icons.Outlined.WaterDrop
    Nutrient.FIBER -> Icons.Outlined.Eco
    Nutrient.ADDED_SUGARS, Nutrient.SUGAR -> Icons.Outlined.Icecream
    Nutrient.SODIUM -> SaltShaker
    Nutrient.CHOLESTEROL -> Icons.Outlined.Egg
    else -> if (group == NutrientGroup.FATS) Icons.Outlined.WaterDrop else Icons.Outlined.Science
}

internal val Macro.goalSymbol: ImageVector get() = when (this) {
    Macro.FAT -> Icons.Outlined.WaterDrop
    Macro.CARBS -> Icons.Outlined.BakeryDining
    Macro.PROTEIN -> Icons.Outlined.Egg
}

// Do not assign progress to an unset goal or a day with no reported macro totals.
internal fun macroGoalSummary(value: Double?, target: Int): String {
    if (target <= 0) return value?.let { "${amountText(it)} g · No target" } ?: "No target"
    if (value == null) return "No logs · $target g goal"
    val delta = value - target
    return when {
        abs(delta) < .0005 -> "Goal reached"
        else -> "${amountText(abs(delta))} g ${if (delta > 0) "over" else "left"}"
    }
}

@Composable
internal fun NutritionGoalRow(
    title: String, icon: ImageVector, tint: Color, ratio: Double?, status: String, card: Boolean = true, open: () -> Unit,
) {
    val fraction = ratio?.coerceIn(0.0, 1.0)?.toFloat() ?: 0f
    val progress = animateFloatAsState(fraction, tween(if (rememberReduceMotion()) 0 else 320), label = "Daily intake")
    val track = lerp(Palette.track, tint, .09f)
    val ink = lerp(tint, Palette.textPrimary, if (Palette.isDark) .13f else .24f)
    val description = if (ratio == null) status else "${(ratio * 100).roundToLong()}% · $status"
    Row(Modifier.fillMaxWidth().then(if (card) Modifier.softCard(dev.watchtracker.ui.components.CardShape, 1.dp) else Modifier)
        .clickable(role = Role.Button, onClickLabel = "View $title") { open() }
        .heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                val pad = Offset(stroke.width, stroke.width)
                val bounds = Size(size.width - pad.x * 2, size.height - pad.y * 2)
                drawArc(track, 135f, 270f, false, pad, bounds, style = stroke)
                if (progress.value > 0f) drawArc(
                    Brush.horizontalGradient(listOf(lerp(tint, Color.White, .26f), tint, ink)),
                    135f, progress.value * 270f, false, pad, bounds, style = stroke,
                )
            }
            Icon(icon, null, Modifier.size(18.dp), tint = ink)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
        }
        Chevron(size = 18.dp, tint = Palette.textSecondary)
    }
}
