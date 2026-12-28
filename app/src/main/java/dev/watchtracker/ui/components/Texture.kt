package dev.watchtracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.random.Random

// ---------------------------------------------------------------------------------------------
// Grain: a tiny tileable noise bitmap overlaid on surfaces so flat cards read as matte paper.
// ---------------------------------------------------------------------------------------------

private val grainTile: ImageBitmap by lazy {
    val size = 128
    val random = Random(11)
    val pixels = IntArray(size * size) {
        val v = (128 + (random.nextFloat() - 0.5f) * 110).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
        .apply { prepareToDraw() }
        .asImageBitmap()
}

private val grainOverTile: ImageBitmap by lazy {
    val size = 128
    val random = Random(11)
    val pixels = IntArray(size * size) {
        val delta = (random.nextFloat() - 0.5f) * 110f
        val a = (abs(delta) * 2f).toInt().coerceIn(0, 255)
        if (delta >= 0f) (a shl 24) or 0x00FFFFFF else (a shl 24)
    }
    android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
        .apply { prepareToDraw() }
        .asImageBitmap()
}

private val grainOverlayBrush: ShaderBrush by lazy {
    ShaderBrush(ImageShader(grainTile, TileMode.Repeated, TileMode.Repeated))
}

private val grainOverBrush: ShaderBrush by lazy {
    ShaderBrush(ImageShader(grainOverTile, TileMode.Repeated, TileMode.Repeated))
}

private fun overlayFactor(color: Color): Float {
    val r = 2f * minOf(color.red, 1f - color.red)
    val g = 2f * minOf(color.green, 1f - color.green)
    val b = 2f * minOf(color.blue, 1f - color.blue)
    return (r + g + b) / 3f
}

/**
 * Overlays fine monochrome grain. [strength] ~0.04–0.1 reads as texture without looking dirty.
 * Pass [over] when the surface underneath is a known flat colour.
 */
fun Modifier.grain(strength: Float = 0.06f, over: Color? = null): Modifier {
    if (over != null) {
        val scaled = overlayFactor(over) * strength
        if (scaled < 1f / 255f) return this
        val alpha = scaled.coerceIn(0f, 1f)
        return drawWithCache {
            onDrawWithContent {
                drawContent()
                drawRect(grainOverBrush, alpha = alpha)
            }
        }
    }
    return drawWithCache {
        onDrawWithContent {
            drawContent()
            drawRect(grainOverlayBrush, alpha = strength, blendMode = BlendMode.Overlay)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pixel glyphs: small icons built from a square grid, like the pixel-art marks in the reference.
// ---------------------------------------------------------------------------------------------

/**
 * A pixel-art glyph. Each row is a string; '#' is a full-strength pixel, '+' a mid tint and
 * '.' a light tint of [color]; spaces are empty.
 */
enum class Glyph(val rows: List<String>) {
    SPARK(listOf(" + ", "+#+", " + ")),
    PLUS(listOf(" # ", "#+#", " # ")),
    STAIRS(listOf("  #", " +#", "+##")),
    CORNER(listOf("##.", "#  ", ". #")),
    MOON(listOf(" ##", "#. ", " ##")),
    HEART(listOf("#.#", "###", " # ")),
    BOLT(listOf(" ##", "## ", "#  ")),
    WAVE(listOf("#  ", " # ", "  #")),
    CROSS(listOf("#.#", ".#.", "#.#")),
    TARGET(listOf("+#+", "# #", "+#+")),
}

@Composable
fun PixelGlyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) { drawGlyph(glyph, color) }
}

fun DrawScope.drawGlyph(glyph: Glyph, color: Color, origin: Offset = Offset.Zero, extent: Float = size.minDimension) {
    val n = glyph.rows.size
    val cell = extent / n
    val gap = cell * 0.08f
    glyph.rows.forEachIndexed { r, row ->
        row.forEachIndexed { c, ch ->
            val alpha = when (ch) {
                '#' -> 1f
                '+' -> 0.6f
                '.' -> 0.32f
                else -> return@forEachIndexed
            }
            val tl = Offset(origin.x + c * cell + gap / 2, origin.y + r * cell + gap / 2)
            val s = Size(cell - gap, cell - gap)
            drawRoundRect(color.copy(alpha = alpha), tl, s, CornerRadius(cell * 0.12f))
            // Top-left highlight gives each pixel a little glassy bevel.
            drawRect(Color.White.copy(alpha = 0.18f * alpha), tl, Size(s.width, s.height * 0.22f))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Glass cubes: translucent tiles used as quiet geometric accents on cards and headers.
// ---------------------------------------------------------------------------------------------

/** One glass tile: gradient fill, bright rim, soft inner highlight. Outline-only when [hollow]. */
fun DrawScope.glassTile(topLeft: Offset, side: Float, tint: Color, hollow: Boolean = false, alpha: Float = 1f) {
    val radius = CornerRadius(side * 0.12f)
    val s = Size(side, side)
    if (!hollow) {
        drawRoundRect(
            Brush.linearGradient(
                listOf(tint.copy(alpha = 0.55f * alpha), tint.copy(alpha = 0.95f * alpha)),
                start = topLeft,
                end = Offset(topLeft.x + side, topLeft.y + side),
            ),
            topLeft,
            s,
            radius,
        )
        drawRoundRect(Color.White.copy(alpha = 0.22f * alpha), Offset(topLeft.x + side * 0.1f, topLeft.y + side * 0.08f), Size(side * 0.8f, side * 0.18f), CornerRadius(side * 0.08f))
    } else {
        drawRoundRect(Color.White.copy(alpha = 0.05f * alpha), topLeft, s, radius)
    }
    drawRoundRect(Color.White.copy(alpha = (if (hollow) 0.35f else 0.5f) * alpha), topLeft, s, radius, style = Stroke(side * 0.045f))
}

/** Three-tile cluster (two filled, one hollow) placed in a corner, as in the reference layouts. */
@Composable
fun GlassCubes(tint: Color, modifier: Modifier = Modifier, tile: Dp = 16.dp, alpha: Float = 1f) {
    Canvas(modifier.size(tile * 2.2f, tile * 2.2f)) {
        val t = tile.toPx()
        val gap = t * 0.2f
        glassTile(Offset(0f, t + gap), t, tint, hollow = true, alpha = alpha)
        glassTile(Offset(0f, 0f), t, tint, alpha = alpha * 0.7f)
        glassTile(Offset(t + gap, t + gap), t, tint, alpha = alpha)
    }
}

/** Decorative glass tiles + grain behind a card's content. */
@Composable
fun CardDecor(tint: Color, modifier: Modifier = Modifier) {
    Box(modifier) { GlassCubes(tint, tile = 12.dp, alpha = 0.55f) }
}

// ---------------------------------------------------------------------------------------------
// Hairline: Klipeo's lit-glass edge. A 1px ring whose gradient is brightest at the top-left.
// ---------------------------------------------------------------------------------------------

/** Draws a 1px gradient rim around [shape] (white on dark, ink on light), like Klipeo's glass rim. */
fun Modifier.hairline(shape: androidx.compose.ui.graphics.Shape, strength: Float = 1f): Modifier = drawWithCache {
    val px = 1.dp.toPx()
    val stroke = Stroke(px)
    val outline = shape.createOutline(Size(size.width - px, size.height - px), layoutDirection, this)
    if (dev.watchtracker.ui.theme.Palette.isDark) {
        // Dark mode, Klipeo style: an even, crisp rim all the way round, plus a lit line just
        // inside the top edge, as if the surface catches light from above.
        val k = strength.coerceIn(0.5f, 2f)
        val rim = Color.White.copy(alpha = 0.085f * k)
        val inner = shape.createOutline(Size(size.width - px * 3, size.height - px * 3), layoutDirection, this)
        val lit = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.075f * k), 1f to Color.Transparent, startY = 0f, endY = 6.dp.toPx())
        onDrawWithContent {
            drawContent()
            translate(px / 2, px / 2) { drawOutline(outline, rim, style = stroke) }
            translate(px * 1.5f, px * 1.5f) { drawOutline(inner, lit, style = stroke) }
        }
    } else {
        val c = Color(0xFF0B0D12)
        val k = strength * 0.75f
        val brush = Brush.linearGradient(
            0f to c.copy(alpha = 0.16f * k),
            0.4f to c.copy(alpha = 0.07f * k),
            0.7f to c.copy(alpha = 0.03f * k),
            1f to c.copy(alpha = 0.06f * k),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        )
        onDrawWithContent {
            drawContent()
            translate(px / 2, px / 2) { drawOutline(outline, brush, style = stroke) }
        }
    }
}
