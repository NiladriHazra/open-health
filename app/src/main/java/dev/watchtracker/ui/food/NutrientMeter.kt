package dev.watchtracker.ui.food

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.food.GoalKind
import dev.watchtracker.data.food.NutrientGoal
import dev.watchtracker.data.food.amountText
import dev.watchtracker.ui.theme.Palette
import kotlin.math.abs
import kotlin.math.roundToLong

internal data class NutrientMeterState(val fill: Float, val percentage: Long, val balance: String)

/** Only the paint is bounded. Keep the actual percentage and any excess visible. */
internal fun NutrientGoal.meter(value: Double): NutrientMeterState {
    val fraction = value / daily
    val difference = value - daily
    val balance = when {
        abs(difference) < .0005 -> if (kind == GoalKind.LIMIT) "At limit" else "Target met"
        difference < 0 -> "${amount(-difference)} left"
        kind == GoalKind.LIMIT -> "${amount(difference)} over limit"
        else -> "${amount(difference)} above target"
    }
    return NutrientMeterState(fraction.coerceIn(0.0, 1.0).toFloat(), (100 * fraction).roundToLong(), balance)
}

@Composable
internal fun NutrientMeter(goal: NutrientGoal, value: Double, color: Color) {
    val state = goal.meter(value)
    val track = Palette.track
    val surface = Palette.surface
    val percentage = "${state.percentage}%"
    val alert = goal.kind == GoalKind.LIMIT && value - goal.daily >= .0005
    Column(Modifier.fillMaxWidth().softCard().clearAndSetSemantics {
        contentDescription = "${goal.amount(value)} of ${goal.amount(goal.daily)}, $percentage. ${state.balance}"
    }.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${amountText(value)} / ${goal.amount(goal.daily)}", Modifier.weight(1f),
                color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            Text(percentage, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        }
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val h = 10.dp.toPx()
            val radius = h / 2f
            val trackSize = Size(size.width, h)
            val top = Offset(0f, center.y - radius)
            val corners = CornerRadius(radius)
            drawRoundRect(track, top, trackSize, corners)
            if (state.fill > 0f) {
                val edge = radius + (size.width - h) * state.fill
                val filled = Size(edge + radius, h)
                drawRoundRect(Brush.horizontalGradient(listOf(color.copy(alpha = .65f), color), endX = edge),
                    top, filled, corners)
                drawRoundRect(barSheen(edge), top, filled, corners)
                val marker = Offset(edge, center.y)
                drawCircle(Color.Black.copy(.09f), 8.dp.toPx(), marker + Offset(0f, 1.dp.toPx()))
                drawCircle(surface, 7.dp.toPx(), marker)
                drawCircle(color, 4.dp.toPx(), marker)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("0", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(state.balance, style = MaterialTheme.typography.titleSmall,
                    color = if (alert && Palette.isDark) Color(0xFFFFB5A6)
                        else if (alert) Color(0xFF9A311F) else Palette.textPrimary)
            }
            Text(amountText(goal.daily), color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}
