package dev.watchtracker.ui.food

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/** One dp per drawing unit, lit from the upper left. All geometry and paints are static. */
internal fun Modifier.nutritionTableware(dark: Boolean) = drawWithCache {
    val unit = minOf(1.dp.toPx(), size.width / 168f).coerceAtLeast(.001f)
    val radius = 84f
    val offset = minOf(size.width / (2 * unit) - 17f, 116f)
    val shadow = if (dark) Color.Black else Color(0xFF544D79)
    val cast = Brush.radialGradient(
        .64f to shadow.copy(if (dark) .62f else .21f),
        .80f to shadow.copy(if (dark) .35f else .13f),
        .92f to shadow.copy(if (dark) .09f else .035f),
        1f to shadow.copy(0f), center = Offset(3f, 9f), radius = 104f,
    )
    fun diagonal(vararg stops: Pair<Float, Color>) = Brush.linearGradient(
        *stops, start = Offset(-58f, -58f), end = Offset(58f, 58f),
    )
    val foot = diagonal(0f to Color.White, .7f to if (dark) Color(0xFF171822) else Color(0xFFBBB9CC),
        1f to if (dark) Color(0xFF232534) else Color(0xFFDAD7E2))
    val glaze = if (dark) diagonal(
        0f to Color(0xFF777888), .04f to Color(0xFF494B5B), .34f to Color(0xFF353747),
        .78f to Color(0xFF252633), .97f to Color(0xFF40414E), 1f to Color(0xFF575666),
    ) else diagonal(
        0f to Color.White, .36f to Color(0xFFFCFCFF), .78f to Color(0xFFEDEDF5),
        .95f to Color(0xFFFAF9FD), 1f to Color.White,
    )
    // Light direction reverses at the concave shoulder of the plate.
    val shoulder = diagonal(0f to shadow.copy(.38f), .39f to shadow.copy(.06f),
        .7f to Color.White.copy(.05f), 1f to Color.White.copy(if (dark) .25f else .95f))
    val porcelain = if (dark) Color(0xFF242633) else Color(0xFFFEFEFF)
    val well = Brush.radialGradient(
        0f to porcelain, .62f to porcelain, .81f to porcelain.copy(.91f),
        .94f to porcelain.copy(.32f), 1f to porcelain.copy(0f),
        center = Offset.Zero, radius = 76f,
    )
    val edge = diagonal(0f to Color.White.copy(.95f), .35f to Color.White.copy(.12f),
        .7f to shadow.copy(.06f), 1f to Color.White.copy(.5f))

    // Both utensils have the same tapered handle, widening gently towards its rounded end.
    fun handle(neck: Float) = Path().apply {
        moveTo(-3.5f, neck)
        cubicTo(-2.3f, 66f, -5f, 98f, -5f, 115f)
        cubicTo(-5f, 122f, 5f, 122f, 5f, 115f)
        cubicTo(5f, 98f, 2.3f, 66f, 3.5f, neck)
        close()
    }
    val forkHandle = handle(45f)
    val knifeHandle = handle(61f)
    val fork = Path().apply {
        moveTo(-3.4f, 46f)
        cubicTo(-3.4f, 35f, -10f, 37f, -10f, 27f)
        for (i in 0..3) {
            val x = (i - 1.5f) * 5.4f
            val tip = if (i == 0 || i == 3) 1f else 0f
            lineTo(x - 1.3f, tip + 1.2f)
            cubicTo(x - 1.3f, tip - .4f, x + 1.3f, tip - .4f, x + 1.3f, tip + 1.2f)
            lineTo(x + 1.9f, 27f)
            if (i < 3) cubicTo(x + 1.9f, 28.7f, x + 3.5f, 28.7f, x + 3.5f, 27f)
        }
        cubicTo(10f, 37f, 3.4f, 35f, 3.4f, 46f)
        close()
    }
    val blade = Path().apply {
        moveTo(3.3f, 62f)
        lineTo(3.3f, 2f)
        cubicTo(3.3f, -2f, -.6f, 0f, -3.8f, 6f)
        cubicTo(-9f, 16f, -10f, 39f, -10f, 53f)
        cubicTo(-10f, 58f, -3.4f, 55f, -3.4f, 62f)
        close()
    }
    val steel = if (dark) Color(0xFF9298AF) else Color(0xFFE6E6EF)
    val light = if (dark) Color(0xFFDEDFEB) else Color.White
    val shade = if (dark) Color(0xFF555A73) else Color(0xFFBFBFCE)
    val stem = Brush.horizontalGradient(0f to steel, .27f to light, .49f to steel,
        .84f to shade, 1f to light, startX = -5f, endX = 5f)
    val head = Brush.verticalGradient(0f to light, .51f to steel, .63f to light, .76f to shade,
        .95f to steel, startY = 0f, endY = 46f)
    val bladeFace = Brush.linearGradient(0f to light, .25f to steel, .5f to light, .94f to steel,
        1f to shade, start = Offset(-11f, 9f), end = Offset(12f, 52f))
    val polish = Stroke(.75f)
    val penumbra = Stroke(4.5f)

    onDrawBehind {
        translate(center.x, center.y) {
            scale(unit, unit, Offset.Zero) {
                drawCircle(cast, 104f, Offset(3f, 9f))
                drawCircle(foot, radius, Offset(0f, 1.8f))
                drawCircle(glaze, radius, Offset.Zero)
                drawCircle(edge, radius - .8f, Offset.Zero, style = polish)
                drawCircle(shoulder, 75f, Offset.Zero)
                drawCircle(well, 76f, Offset.Zero)
                if (offset < radius + 16f) return@scale
                repeat(2) { index ->
                    val isFork = index == 0
                    val grip = if (isFork) forkHandle else knifeHandle
                    translate(if (isFork) -offset else offset, -60f) {
                        val top = if (isFork) fork else blade
                        translate(1.6f, 3f) {
                            drawPath(grip, shadow.copy(.09f), style = penumbra)
                            drawPath(top, shadow.copy(.06f), style = penumbra)
                            drawPath(grip, shadow.copy(.17f))
                            drawPath(top, shadow.copy(.12f))
                        }
                        drawPath(grip, stem)
                        drawPath(top, if (isFork) head else bladeFace)
                        drawPath(top, light.copy(.64f), style = polish)
                        if (isFork) {
                            repeat(4) { i ->
                                val x = (i - 1.5f) * 5.4f - .65f
                                drawLine(light, Offset(x, 2f), Offset(x, 26f), .9f)
                            }
                        } else {
                            drawLine(shade, Offset(2.6f, 2f), Offset(2.6f, 61f), .65f)
                        }
                    }
                }
            }
        }
    }
}
