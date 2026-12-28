package dev.watchtracker.ui.atom

import android.graphics.Bitmap
import android.graphics.RadialGradient
import android.util.LruCache
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Draws one atom in a 100-unit viewBox: ground shadow, body (wash + contact + matte grain), eyes,
 * and accents. Brushes and paths are built once per colour and reused every frame.
 */
private data class AtomBodyKey(
    val paletteArgb: Int,
    val tier: Int,
    val sizeBucket: Int,
    val densityMilli: Int,
    val seedBucket: Int,
)

private class CachedAtomBody(
    val bitmap: ImageBitmap,
    val viewScale: Float,
    val dstLeft: Float,
    val dstTop: Float,
    val tier: Int,
    val densityMilli: Int,
)

internal class AtomRenderer(private val palette: AtomPalette, private val textureSeed: Int) {
    private val wash by lazy {
        Brush.linearGradient(
            *Array(palette.formOffsets.size) { palette.formOffsets[it] to palette.formColors[it] },
            start = Offset(AtomFace.CX + 14 * AtomFace.LIGHT_SIDE, AtomFace.CY - AtomFace.RY),
            end = Offset(AtomFace.CX - 10 * AtomFace.LIGHT_SIDE, AtomFace.CY + AtomFace.RY),
        )
    }
    private val contact by lazy {
        Brush.radialGradient(
            0.76f to palette.contact.copy(alpha = 0f),
            0.9f to palette.contact.copy(alpha = 0.26f),
            1f to palette.contact.copy(alpha = 0.62f),
            center = Offset(AtomFace.CX + 3 * AtomFace.LIGHT_SIDE, AtomFace.CY - 18),
            radius = AtomFace.RY + 20,
        )
    }
    private var lastBody: CachedAtomBody? = null

    /** A soft radial falloff, (1 - t)^power, so pools have a dense middle and an even tail. */
    private fun eased(color: Color, peak: Float, power: Float, center: Offset, radius: Float): Brush =
        Brush.radialGradient(
            *Array(11) { i ->
                val t = i / 10f
                t to color.copy(alpha = (peak * (1 - t).pow(power)).coerceIn(0f, 1f))
            },
            center = center,
            radius = radius,
        )

    // Shadow pools in viewBox units, for a light on the right.
    private class Pool(val center: Offset, val rx: Float, val ry: Float, val brush: Brush)

    private val shadowPools = listOf(
        Pool(Offset(30f, 96.5f), 50f, 11f, eased(palette.glow, 0.5f, 1.6f, Offset(30f, 96.5f), 50f)),
        Pool(Offset(40f, 96f), 34f, 7f, eased(palette.glow, 0.45f, 1.6f, Offset(40f, 96f), 34f)),
        Pool(Offset(44f, 96f), 34f, 6.4f, eased(palette.ground, 0.55f, 1.5f, Offset(44f, 96f), 34f)),
        Pool(Offset(49f, 95.2f), 24f, 3.4f, eased(palette.ground, 0.95f, 1.5f, Offset(49f, 95.2f), 24f)),
        Pool(
            Offset(49f, 95.2f), 24f, 4f,
            Brush.radialGradient(
                0f to palette.contact.copy(alpha = 0.85f), 1f to palette.contact.copy(alpha = 0f),
                center = Offset(49f, 95.2f), radius = 24f,
            ),
        ),
    )

    // Eyes: a faint lift toward the light inside each eye, in the eye's own bounding box.
    private fun eyeShader() = RadialGradient(
        0.5f + 0.16f * AtomFace.LIGHT_SIDE, 0.34f, 0.75f,
        intArrayOf(palette.eyeLift.toArgb(), palette.eye.toArgb(), palette.eye.toArgb()),
        floatArrayOf(0f, 0.7f, 1f),
        android.graphics.Shader.TileMode.CLAMP,
    )

    private class FixedShaderBrush(val shader: Shader) : ShaderBrush() {
        override fun createShader(size: Size): Shader = shader
    }

    /** Eyes are drawn in their own unit box, so one fixed gradient serves every pose and frame. */
    private val eyeBrush = FixedShaderBrush(eyeShader())
    private val eyePath = Path()
    private val unitPoints = FloatArray(AtomEyes.FLOATS)

    fun DrawScope.drawAtom(engine: AtomEngine, sizeDp: Float, shadow: Boolean) {
        val unit = size.minDimension / 100f
        withTransform({ scale(unit, unit, Offset.Zero) }) {
            if (shadow) drawShadow(engine)
            withTransform({
                rotate(engine.lean, PIVOT)
                val r = engine.react
                translate(r.x, r.y)
                rotate(r.r, PIVOT)
                scale(r.sx, r.sy, PIVOT)
                val m = engine.move
                translate(m.x, m.y)
                rotate(m.r, PIVOT)
            }) {
                withTransform({ scale(engine.shape.sx, engine.shape.sy, PIVOT) }) {
                    drawBody(engine.shape.o, sizeDp, unit)
                    drawEyes(engine)
                }
                drawAccent(engine)
            }
        }
    }

    private fun DrawScope.drawShadow(engine: AtomEngine) {
        val alpha = engine.shadowAlpha.coerceIn(0f, 1f)
        if (alpha <= 0f) return
        withTransform({
            translate(engine.shadowX, 0f)
            scale(engine.shadowScale, engine.shadowScale, Offset(49f, AtomFace.GROUND_Y))
        }) {
            for (pool in shadowPools) {
                withTransform({ scale(1f, pool.ry / pool.rx, pool.center) }) {
                    drawCircle(pool.brush, pool.rx, pool.center, alpha)
                }
            }
        }
    }

    private fun DrawScope.drawBody(alpha: Float, sizeDp: Float, unit: Float) {
        val a = alpha.coerceIn(0f, 1f)
        if (a <= 0f || unit <= 0f) return
        val cached = bodyFor(sizeDp, unit)
        withTransform({
            translate(cached.dstLeft, cached.dstTop)
            scale(1f / cached.viewScale, 1f / cached.viewScale, Offset.Zero)
        }) {
            drawImage(cached.bitmap, alpha = a)
        }
    }

    private fun DrawScope.bodyFor(sizeDp: Float, unit: Float): CachedAtomBody {
        val tier = when {
            sizeDp >= 48f -> 2
            sizeDp >= 30f -> 1
            else -> 0
        }
        val densityMilli = (density * 1000f).roundToInt()
        val existing = lastBody
        if (existing != null &&
            existing.tier == tier &&
            existing.densityMilli == densityMilli &&
            existing.viewScale >= unit * 1.05f &&
            existing.viewScale <= unit * 2.2f
        ) {
            return existing
        }
        val seedBucket = if (tier == 0) 0 else textureSeed and 3
        val key = AtomBodyKey(
            paletteArgb = palette.base.toArgb(),
            tier = tier,
            sizeBucket = (unit * 100f / density).roundToInt().coerceAtLeast(1),
            densityMilli = densityMilli,
            seedBucket = seedBucket,
        )
        val cached = bodyCache.get(key) ?: renderBody(tier, sizeDp, unit, densityMilli, seedBucket).also {
            bodyCache.put(key, it)
        }
        lastBody = cached
        return cached
    }

    private fun DrawScope.renderBody(
        tier: Int,
        sizeDp: Float,
        unit: Float,
        densityMilli: Int,
        seedBucket: Int,
    ): CachedAtomBody {
        val supersample = if (sizeDp <= 64f) 2f else 1.6f
        val maxExtent = max(bodyRect.width, bodyRect.height)
        val viewScale = min(unit * supersample, (MAX_BODY_PX - BODY_PAD * 2) / maxExtent)
        val widthPx = max(1, ceil(bodyRect.width * viewScale).toInt() + BODY_PAD * 2)
        val heightPx = max(1, ceil(bodyRect.height * viewScale).toInt() + BODY_PAD * 2)
        val padView = BODY_PAD / viewScale
        val dstLeft = bodyRect.left - padView
        val dstTop = bodyRect.top - padView

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val image = bitmap.asImageBitmap()
        val detail = when (tier) {
            2 -> 0.55f
            1 -> 0.42f
            else -> 0f
        }
        CanvasDrawScope().draw(
            density = this,
            layoutDirection = layoutDirection,
            canvas = Canvas(image),
            size = Size(widthPx.toFloat(), heightPx.toFloat()),
        ) {
            withTransform({
                scale(viewScale, viewScale, Offset.Zero)
                translate(-dstLeft, -dstTop)
            }) {
                drawOval(wash, bodyRect.topLeft, bodyRect.size)
                drawOval(contact, bodyRect.topLeft, bodyRect.size)
                if (detail > 0f) {
                    // Texture pixels are dp-sized like the web's CSS px, whatever the atom's size.
                    val k = density / unit
                    val mottleOx = (seedBucket * 53) % AtomTexture.MOTTLE_TILE
                    val mottleOy = (seedBucket * 97) % AtomTexture.MOTTLE_TILE
                    val grainOx = (seedBucket * 37) % AtomTexture.GRAIN_TILE
                    val grainOy = (seedBucket * 71) % AtomTexture.GRAIN_TILE
                    clipPath(bodyPath) {
                        texture(mottleBrush, k, mottleOx, mottleOy, detail)
                        texture(grainBrush, k, grainOx, grainOy, detail)
                    }
                }
            }
        }
        bitmap.prepareToDraw()
        return CachedAtomBody(image, viewScale, dstLeft, dstTop, tier, densityMilli)
    }

    private fun DrawScope.texture(brush: Brush, k: Float, ox: Int, oy: Int, alpha: Float) {
        withTransform({
            scale(k, k, Offset.Zero)
            translate(ox.toFloat(), oy.toFloat())
        }) {
            drawRect(
                brush,
                topLeft = Offset(bodyRect.left / k - ox, bodyRect.top / k - oy),
                size = Size(bodyRect.width / k, bodyRect.height / k),
                alpha = alpha,
                blendMode = BlendMode.Overlay,
            )
        }
    }

    private fun DrawScope.drawEyes(engine: AtomEngine) {
        val alpha = (engine.shape.o * engine.eyeScale.o).coerceIn(0f, 1f)
        if (alpha <= 0f) return
        withTransform({ translate(engine.gaze.x, engine.gaze.y) }) {
            drawEye(engine.leftEye, engine, alpha)
            drawEye(engine.rightEye, engine, alpha)
        }
    }

    private fun DrawScope.drawEye(points: FloatArray, engine: AtomEngine, alpha: Float) {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var i = 0
        while (i < AtomEyes.FLOATS) {
            minX = min(minX, points[i]); maxX = max(maxX, points[i])
            minY = min(minY, points[i + 1]); maxY = max(maxY, points[i + 1])
            i += 2
        }
        val w = max(0.01f, maxX - minX)
        val h = max(0.01f, maxY - minY)
        i = 0
        while (i < AtomEyes.FLOATS) {
            unitPoints[i] = (points[i] - minX) / w
            unitPoints[i + 1] = (points[i + 1] - minY) / h
            i += 2
        }
        AtomEyes.toPath(unitPoints, eyePath)
        val center = Offset((minX + maxX) / 2, (minY + maxY) / 2)
        withTransform({
            scale(engine.eyeScale.sx, engine.eyeScale.sy, center)
            translate(minX, minY)
            scale(w, h, Offset.Zero)
        }) {
            drawPath(eyePath, eyeBrush, alpha)
        }
    }

    // ── Accents ─────────────────────────────────────────────────────────────────────────

    private val segment = Path()
    private val measure = PathMeasure()

    private fun DrawScope.drawAccent(engine: AtomEngine) {
        val kind = engine.accent ?: return
        val now = engine.now
        val t = now - engine.accentShownAt
        if (t < 0) return
        val exit = if (now >= engine.accentHideAt) ((now - engine.accentHideAt) / 200.0).toFloat() else 0f
        if (exit >= 1f) return
        val exitEased = EASE_IN.transform(exit.coerceIn(0f, 1f))
        val enter = if (engine.reduced) (t / 200.0).toFloat().coerceIn(0f, 1f) else AtomGlyphs.springAt(t)
        val opacity = (enter.coerceIn(0f, 1f) * (1 - exitEased)).coerceIn(0f, 1f)
        if (opacity <= 0f) return
        val scale = if (engine.reduced) 1f else (0.35f + 0.65f * enter) * (1 - 0.1f * exitEased)
        val shiftY = if (engine.reduced) 0f else BOX * 0.4f * (1 - enter) - BOX * 0.14f * exitEased
        val turn = if (engine.reduced) 0f else -12f * (1 - enter)

        val marks = if (kind == AtomAccent.BURST) listOf(AtomGlyphs.place(kind) to false, Offset(-12f, -20f) to true) else listOf(AtomGlyphs.place(kind) to false)
        for ((place, mirrored) in marks) {
            withTransform({
                translate(place.x, place.y + shiftY)
                val c = Offset(BOX / 2, BOX / 2)
                rotate(turn, c)
                scale(scale, scale, c)
                settle(kind, t, engine.reduced, c)
                scale(BOX / 24f, BOX / 24f, Offset.Zero)
                if (mirrored) scale(-1f, 1f, Offset(12f, 12f))
            }) {
                drawGlyph(kind, t, opacity)
            }
        }
    }

    /** A little life once arrived: one beat, one wiggle, a slow drift. */
    private fun androidx.compose.ui.graphics.drawscope.DrawTransform.settle(kind: AtomAccent, t: Double, reduced: Boolean, c: Offset) {
        if (reduced) return
        when (kind) {
            AtomAccent.SPARK -> AtomGlyphs.keyframes(floatArrayOf(1f, 1.22f, 1f, 1.12f, 1f), t, 250.0, 700.0).let { scale(it, it, c) }
            AtomAccent.BURST -> AtomGlyphs.keyframes(floatArrayOf(1f, 1.25f, 1f, 1.25f, 1f), t, 250.0, 900.0).let { scale(it, it, c) }
            AtomAccent.HEART -> AtomGlyphs.keyframes(floatArrayOf(1f, 1.14f, 1f, 1.08f, 1f), t, 200.0, 900.0).let { scale(it, it, c) }
            AtomAccent.QUESTION -> rotate(AtomGlyphs.keyframes(floatArrayOf(0f, -10f, 8f, -4f, 0f), t, 150.0, 800.0), c)
            AtomAccent.SLEEP -> translate(0f, AtomGlyphs.keyframes(floatArrayOf(0f, -3f, 0f), t % 2400.0, 0.0, 2400.0) * BOX / 24f)
            AtomAccent.ERROR -> Unit
        }
    }

    private fun DrawScope.drawGlyph(kind: AtomAccent, t: Double, alpha: Float) {
        val ink = palette.ink
        when (kind) {
            AtomAccent.HEART -> {
                drawPath(AtomGlyphs.heart, HEART, alpha)
                drawPath(AtomGlyphs.heartShine, Color.White, alpha * 0.55f, style = stroke(1.4f))
            }
            AtomAccent.SPARK, AtomAccent.BURST -> AtomGlyphs.spark.forEachIndexed { i, line ->
                val p = ((t - 40 - i * 50) / 220.0).toFloat().coerceIn(0f, 1f)
                val drawn = AtomMotions.OUT.transform(p)
                if (drawn <= 0f) return@forEachIndexed
                measure.setPath(line, false)
                segment.rewind()
                measure.getSegment(0f, measure.length * drawn, segment, true)
                drawPath(segment, ink, alpha, style = stroke(2.8f))
            }
            AtomAccent.QUESTION -> {
                drawPath(AtomGlyphs.question, ink, alpha, style = stroke(2.6f))
                drawCircle(ink, 1.7f, Offset(12.4f, 19.2f), alpha)
            }
            AtomAccent.ERROR -> {
                drawCircle(ERROR, 9.5f, Offset(12f, 12f), alpha)
                drawPath(AtomGlyphs.bang, Color.White, alpha, style = stroke(2.6f))
                drawCircle(Color.White, 1.5f, Offset(12f, 16.7f), alpha)
            }
            AtomAccent.SLEEP -> {
                drawPath(AtomGlyphs.zSmall, ink, alpha, style = stroke(2.1f))
                drawPath(AtomGlyphs.zLarge, ink, alpha, style = stroke(2.4f))
            }
        }
    }

    private fun stroke(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

    private companion object {
        /** Accent box: 38% of the atom. */
        const val BOX = 38f
        const val BODY_PAD = 2
        const val MAX_BODY_PX = 1024
        val HEART = Color(0xFFF0577A)
        val ERROR = Color(0xFFE5484D)
        val EASE_IN = CubicBezierEasing(0.42f, 0f, 1f, 1f)
        val bodyRect = Rect(AtomFace.CX - AtomFace.RX, AtomFace.CY - AtomFace.RY, AtomFace.CX + AtomFace.RX, AtomFace.CY + AtomFace.RY)
        val bodyPath = Path().apply { addOval(bodyRect) }
        val grainBrush by lazy { ShaderBrush(ImageShader(AtomTexture.grain, TileMode.Repeated, TileMode.Repeated)) }
        val mottleBrush by lazy { ShaderBrush(ImageShader(AtomTexture.mottle, TileMode.Repeated, TileMode.Repeated)) }
        val bodyCache = object : LruCache<AtomBodyKey, CachedAtomBody>(6 * 1024 * 1024) {
            override fun sizeOf(key: AtomBodyKey, value: CachedAtomBody): Int =
                value.bitmap.width * value.bitmap.height * 4
        }
    }
}

/** Accent glyphs in a 24-unit box, and their timing helpers. */
internal object AtomGlyphs {
    private fun path(d: String) = PathParser().parsePathString(d).toPath()

    val heart by lazy { path("M12 20.6C6.2 16.6 2.6 13.1 2.6 9.2 2.6 6.4 4.8 4.2 7.4 4.2c1.9 0 3.5 1 4.6 2.6 1.1-1.6 2.7-2.6 4.6-2.6 2.6 0 4.8 2.2 4.8 5 0 3.9-3.6 7.4-9.4 11.4Z") }
    val heartShine by lazy { path("M6.6 7.6c-.9.4-1.5 1.2-1.6 2.2") }
    val spark by lazy { listOf("M3.6 13.1 4.9 5.3", "M8.4 15.6 14 10", "M10.9 20.4 18.7 19").map(::path) }
    val question by lazy { path("M8.4 8.4C8.4 5.8 10.2 4 12.5 4c2.3 0 4 1.6 4 3.7 0 2-1.4 2.9-2.6 3.7-1 .7-1.5 1.5-1.5 3") }
    val bang by lazy { path("M12 7v5.6") }
    val zSmall by lazy { path("M3 13.4h5.6L3 20h5.6") }
    val zLarge by lazy { path("M12.4 3.4h7.8l-7.8 8.8h7.8") }

    /** Where each mark sits relative to the head, in viewBox units (off the upper right). */
    fun place(kind: AtomAccent): Offset = when (kind) {
        AtomAccent.HEART -> Offset(66f, -20f)
        AtomAccent.SPARK, AtomAccent.BURST -> Offset(74f, -20f)
        AtomAccent.QUESTION -> Offset(70f, -18f)
        AtomAccent.ERROR -> Offset(68f, -12f)
        AtomAccent.SLEEP -> Offset(68f, -22f)
    }

    private val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    /** Evenly spaced keyframes after [delay] ms over [duration] ms, ease-in-out per segment. */
    fun keyframes(values: FloatArray, t: Double, delay: Double, duration: Double): Float {
        val p = ((t - delay) / duration).toFloat()
        if (p <= 0f) return values.first()
        if (p >= 1f) return values.last()
        val segments = values.size - 1
        val pos = p * segments
        val i = floor(pos).toInt().coerceAtMost(segments - 1)
        val local = easeInOut.transform(pos - i)
        return values[i] + (values[i + 1] - values[i]) * local
    }

    /** Entry spring (stiffness 620, damping 15, mass 0.6) from 0 to 1, sampled once. */
    private val spring: FloatArray by lazy {
        val samples = ArrayList<Float>()
        var x = 0.0
        var v = 0.0
        val dt = 1.0 / 240
        var settled = 0
        while (samples.size < 480) {
            val a = (-620 * (x - 1) - 15 * v) / 0.6
            v += a * dt
            x += v * dt
            samples += x.toFloat()
            settled = if (kotlin.math.abs(x - 1) < 0.001 && kotlin.math.abs(v) < 0.01) settled + 1 else 0
            if (settled > 12) break
        }
        samples.toFloatArray()
    }

    fun springAt(ms: Double): Float {
        val index = (ms / 1000 * 240).toInt()
        return if (index >= spring.size) 1f else spring[max(0, index)]
    }
}
