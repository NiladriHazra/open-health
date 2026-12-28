package dev.watchtracker.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.grain

/** A sample meal, drawn locally. The tour never opens the camera or submits anything to Atom. */
@Composable
internal fun FoodTourArt(active: Boolean) {
    val sweep = remember { Animatable(1f) }
    val review = remember { Animatable(1f) }
    LaunchedEffect(active) {
        if (!active) {
            sweep.snapTo(1f)
            review.snapTo(1f)
            return@LaunchedEffect
        }
        review.snapTo(0f)
        sweep.snapTo(0f)
        sweep.animateTo(1f, tween(1100, delayMillis = 160, easing = LinearEasing))
        review.animateTo(1f, tween(570))
    }
    val ink = CardThemes.recovery.ink
    Box(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
        contentDescription = "Sample meal preview with avocado toast and a fried egg"
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(106.dp))
            Column(Modifier.fillMaxWidth().graphicsLayer {
                alpha = review.value
                translationY = (1f - review.value) * 28.dp.toPx()
            }.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = .8f))
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Review estimate", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = ink)
                    Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp), tint = ink.copy(alpha = .6f))
                }
                MealLine("Avocado toast", "1 slice", Color(0xFF77AC58))
                MealLine("Fried egg", "1 egg", Color(0xFFE8AC41))
            }
        }
        Box(Modifier.align(Alignment.TopCenter).size(180.dp).graphicsLayer {
            val p = review.value
            translationY = (18f - 59f * p).dp.toPx()
            scaleX = 1f - .47f * p
            scaleY = scaleX
            rotationZ = -6f * (1f - p)
        }, contentAlignment = Alignment.Center) {
            ToastPlate()
            Canvas(Modifier.size(180.dp).graphicsLayer { alpha = 1f - review.value }) {
                val side = size.width
                val edge = side * .14f
                val start = Offset(0f, 0f)
                repeat(4) { i ->
                    rotate(i * 90f) {
                        drawLine(ink.copy(.64f), start, Offset(edge, 0f), 2.dp.toPx(), StrokeCap.Round)
                        drawLine(ink.copy(.64f), start, Offset(0f, edge), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
                val y = sweep.value * side
                val beam = Color(0xFF3BC895)
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, beam.copy(.3f)),
                    startY = y - edge, endY = y), Offset(0f, y - edge), Size(side, edge))
                drawLine(beam, Offset(0f, y), Offset(side, y), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun MealLine(name: String, amount: String, tint: Color) {
    val ink = CardThemes.recovery.ink
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.size(8.dp).background(tint, CircleShape))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = ink)
        Text(amount, style = MaterialTheme.typography.bodySmall, color = ink.copy(.72f))
    }
}

@Composable
private fun ToastPlate() {
    val egg = remember {
        Path().apply {
            moveTo(76f, 75f)
            cubicTo(82f, 53f, 117f, 54f, 125f, 75f)
            cubicTo(136f, 92f, 153f, 87f, 144f, 111f)
            cubicTo(138f, 132f, 113f, 123f, 99f, 132f)
            cubicTo(76f, 145f, 53f, 116f, 63f, 99f)
            cubicTo(71f, 88f, 71f, 89f, 76f, 75f)
            close()
        }
    }
    Canvas(Modifier.size(164.dp).shadow(10.dp, CircleShape).clip(CircleShape).grain(.085f)) {
        scale(size.width / 200f, pivot = Offset.Zero) {
            val c = Offset(100f, 100f)
            drawCircle(Brush.linearGradient(listOf(Color.White, Color(0xFFE3E9E3)), Offset.Zero, Offset(160f, 200f)), 100f, c)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFF7F8F3), Color(0xFFDCE3D9)), c, 85f), 83f, c)
            rotate(-18f, c) {
                drawRoundRect(Color(0x260E2A1E), Offset(48f, 51f), Size(110f, 111f), CornerRadius(26f))
                drawRoundRect(Color(0xFFA35429), Offset(45f, 44f), Size(110f, 112f), CornerRadius(24f))
                drawRoundRect(Color(0xFFF3BC68), Offset(50f, 48f), Size(100f, 102f), CornerRadius(21f))
                repeat(8) { i ->
                    val y = 54f + 11f * i
                    drawRoundRect(Color(0xFF58813D), Offset(53f, y), Size(93f, 17f), CornerRadius(9f))
                    drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF82B951), Color(0xFFDCE985), Color(0xFF72A541)),
                        startX = 54f, endX = 145f), Offset(55f, y), Size(89f, 14f), CornerRadius(8f))
                }
            }
            drawPath(egg, Brush.linearGradient(listOf(Color.White, Color(0xFFF6ECDB)), Offset(70f, 60f), Offset(135f, 134f)))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD854), Color(0xFFFFAF15), Color(0xFFE4890E)),
                Offset(98f, 91f), 30f), 23f, Offset(104f, 98f))
            drawOval(Color.White.copy(.55f), Offset(92f, 83f), Size(11f, 6f))
            repeat(22) { i ->
                val point = Offset(60f + (29 * i % 81), 64f + (39 * i % 72))
                if ((point - c).getDistance() > 25f) {
                    drawCircle(if (i % 3 == 0) Color(0xFFBA4933) else Color(0xFF524C2E), if (i % 3 == 0) 1.9f else 1.1f, point)
                }
            }
        }
    }
}
