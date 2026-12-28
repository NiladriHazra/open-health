package dev.watchtracker.ui.atom

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Matte surface, generated once rather than shipped: mid-grey fractal noise tiles that an overlay
 * blend only pushes up or down. GRAIN is fine tooth (what reads as matte rather than glossy);
 * MOTTLE is broad uneven tone, like clay. Tile sizes are in dp, like the web's CSS px.
 */
internal object AtomTexture {
    const val GRAIN_TILE = 140
    const val MOTTLE_TILE = 220

    val grain: ImageBitmap by lazy { noise(GRAIN_TILE, 0.7, 2, blur = true, seed = 7, contrast = 1.15) }
    val mottle: ImageBitmap by lazy { noise(MOTTLE_TILE, 0.05, 2, blur = false, seed = 3, contrast = 0.28) }

    /** Builds both tiles ahead of time (call off the main thread) so the first atom draws instantly. */
    fun warmUp() {
        grain
        mottle
    }

    /** Tileable gradient noise summed over octaves (fractalNoise), desaturated, contrast around mid-grey. */
    private fun noise(size: Int, frequency: Double, octaves: Int, blur: Boolean, seed: Int, contrast: Double): ImageBitmap {
        val values = DoubleArray(size * size)
        var amplitude = 1.0
        for (octave in 0 until octaves) {
            val period = max(1, (size * frequency * (1 shl octave)).roundToInt())
            val octaveSeed = seed * 31 + octave * 977
            for (py in 0 until size) {
                val v = py.toDouble() * period / size
                for (px in 0 until size) {
                    val u = px.toDouble() * period / size
                    values[py * size + px] += gradient(u, v, period, octaveSeed) * amplitude
                }
            }
            amplitude *= 0.5
        }
        val smoothed = if (blur) boxBlur(values, size) else values
        val pixels = IntArray(size * size) { i ->
            val raw = (smoothed[i] + 1) / 2
            val g = ((raw * contrast + (1 - contrast) / 2).coerceIn(0.0, 1.0) * 255).roundToInt()
            (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
            .apply { prepareToDraw() }
            .asImageBitmap()
    }

    /** Light 3×3 softening, standing in for the grain's 0.3px Gaussian blur. */
    private fun boxBlur(values: DoubleArray, size: Int): DoubleArray = DoubleArray(values.size) { i ->
        val x = i % size
        val y = i / size
        var sum = values[i] * 4
        var weight = 4.0
        for ((dx, dy) in NEIGHBOURS) {
            sum += values[((y + dy + size) % size) * size + (x + dx + size) % size]
            weight += 1.0
        }
        sum / weight
    }

    private val NEIGHBOURS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)

    private fun hash(x: Int, y: Int, seed: Int): Int {
        var h = seed * 374761393 + x * 668265263 + y * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private fun fade(t: Double) = t * t * t * (t * (t * 6 - 15) + 10)

    private fun dot(ix: Int, iy: Int, period: Int, seed: Int, dx: Double, dy: Double): Double {
        val h = hash(Math.floorMod(ix, period), Math.floorMod(iy, period), seed) and 7
        return when (h) {
            0 -> dx + dy
            1 -> -dx + dy
            2 -> dx - dy
            3 -> -dx - dy
            4 -> dx
            5 -> -dx
            6 -> dy
            else -> -dy
        } * 0.70710678
    }

    /** Perlin-style gradient noise in about [-1, 1], wrapping every [period] cells. */
    private fun gradient(u: Double, v: Double, period: Int, seed: Int): Double {
        val ix = floor(u).toInt()
        val iy = floor(v).toInt()
        val fx = u - ix
        val fy = v - iy
        val a = dot(ix, iy, period, seed, fx, fy)
        val b = dot(ix + 1, iy, period, seed, fx - 1, fy)
        val c = dot(ix, iy + 1, period, seed, fx, fy - 1)
        val d = dot(ix + 1, iy + 1, period, seed, fx - 1, fy - 1)
        val sx = fade(fx)
        val sy = fade(fy)
        val top = a + (b - a) * sx
        val bottom = c + (d - c) * sx
        return (top + (bottom - top) * sy) * 1.4
    }
}
