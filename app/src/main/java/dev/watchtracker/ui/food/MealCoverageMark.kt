package dev.watchtracker.ui.food

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.ui.components.ObjectArt
import dev.watchtracker.ui.theme.Palette

/** A bowl inside a grooved ring. The ring shows logging progress or reading coverage, never glucose level. */
@Composable
internal fun MealCoverageMark(covered: Int, meals: Int, tint: Color, diameter: Dp = 98.dp) {
    val dark = Palette.isDark
    Box(Modifier.size(diameter).drawWithCache {
        val wide = size.minDimension * .062f
        val inset = wide / 2 + 1.dp.toPx()
        val box = Size(size.width - inset * 2, size.height - inset * 2)
        val fraction = if (meals > 0) (covered.toFloat() / meals).coerceIn(0f, 1f) else 0f
        val round = Stroke(wide, cap = StrokeCap.Round)
        onDrawBehind {
            drawCircle(if (dark) Color.Black.copy(alpha = .5f) else Color(0xFFD9DBE1), box.width / 2, style = Stroke(wide + 1.5.dp.toPx()))
            drawCircle(if (dark) Color(0xFF2A2B30) else Color(0xFFECEDF0), box.width / 2, style = Stroke(wide))
            if (fraction > 0f) {
                drawArc(lerp(tint, Color.Black, .2f), -90f, fraction * 360f, false, Offset(inset, inset + .8.dp.toPx()), box, style = round)
                drawArc(tint, -90f, fraction * 360f, false, Offset(inset, inset), box, style = round)
            }
        }
    }, contentAlignment = Alignment.Center) { ObjectArt(R.drawable.art_meals, diameter * .66f) }
}
