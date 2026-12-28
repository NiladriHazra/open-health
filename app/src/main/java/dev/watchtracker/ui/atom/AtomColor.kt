package dev.watchtracker.ui.atom

import androidx.compose.ui.graphics.Color
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The crew: each conversation or surface keeps one body colour for life. */
enum class AtomColor(val hex: Long) {
    SKY(0xFF86B5FA),
    LAVENDER(0xFFBAA2DE),
    BLUSH(0xFFE599C1),
    PEACH(0xFFEBB193),
    LEMON(0xFFEED692),
    MINT(0xFF81CEB3),
    SAND(0xFFDAD4CD),
    SLATE(0xFF7E8FAB);

    companion object {
        /** Stable colour for an id (FNV-1a), so a thread always gets the same atom. */
        fun forId(id: String): AtomColor {
            var hash = 2166136261L.toInt()
            for (ch in id.ifEmpty { "chat" }) {
                hash = hash xor ch.code
                hash *= 16777619
            }
            return entries[((hash.toLong() and 0xFFFFFFFFL) % entries.size).toInt()]
        }
    }
}

internal data class Oklch(val l: Double, val c: Double, val h: Double)

/** Every colour on an atom, derived from its one body colour. */
internal class AtomPalette(
    val light: Color,
    val base: Color,
    val shade: Color,
    val deep: Color,
    /** Top-to-bottom body wash: offsets and colours. */
    val formOffsets: FloatArray,
    val formColors: List<Color>,
    val eye: Color,
    val eyeLift: Color,
    val ink: Color,
    val ground: Color,
    val contact: Color,
    val glow: Color,
)

/**
 * Palette derivation in OKLCH, ported from the web mascot: lighter and darker steps look equally
 * far from the base whatever the hue, and shade steps lean toward blue the way real shadows cool.
 */
internal object AtomColors {
    private val cache = HashMap<Long, AtomPalette>()
    private val formStops = doubleArrayOf(0.0, 0.12, 0.25, 0.38, 0.5, 0.62, 0.72, 0.82, 0.92, 1.0)
    private val eyeInk = Oklch(0.22, 0.022, 45.0)

    fun palette(color: AtomColor): AtomPalette = palette(color.hex)

    fun palette(argb: Long): AtomPalette = cache.getOrPut(argb) { derive(argb) }

    private fun clamp(v: Double, lo: Double, hi: Double) = min(hi, max(lo, v))

    private fun toLinear(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun fromLinear(c: Double) = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1 / 2.4) - 0.055

    fun toOklch(argb: Long): Oklch {
        val r = toLinear(((argb shr 16) and 0xFF) / 255.0)
        val g = toLinear(((argb shr 8) and 0xFF) / 255.0)
        val b = toLinear((argb and 0xFF) / 255.0)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val bigL = 0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s
        val a = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
        val bb = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
        val h = Math.toDegrees(atan2(bb, a))
        return Oklch(bigL, hypot(a, bb), if (h < 0) h + 360 else h)
    }

    /** Linear-light sRGB, possibly out of gamut. */
    private fun toLinearRgb(o: Oklch): DoubleArray {
        val rad = Math.toRadians(o.h)
        val a = o.c * cos(rad)
        val b = o.c * sin(rad)
        val l = (o.l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val m = (o.l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val s = (o.l - 0.0894841775 * a - 1.291485548 * b).pow(3)
        return doubleArrayOf(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
        )
    }

    private fun inGamut(rgb: DoubleArray) = rgb.all { it >= -1e-4 && it <= 1 + 1e-4 }

    /** Out-of-gamut colours keep their lightness and hue and lose chroma. Returns 0xRRGGBB. */
    fun toRgb(o: Oklch): Int {
        var target = Oklch(clamp(o.l, 0.0, 1.0), max(0.0, o.c), o.h)
        if (!inGamut(toLinearRgb(target))) {
            var lo = 0.0
            var hi = target.c
            repeat(20) {
                val mid = (lo + hi) / 2
                if (inGamut(toLinearRgb(target.copy(c = mid)))) lo = mid else hi = mid
            }
            target = target.copy(c = lo)
        }
        val rgb = toLinearRgb(target).map { (clamp(fromLinear(clamp(it, 0.0, 1.0)), 0.0, 1.0) * 255).roundToInt() }
        return (rgb[0] shl 16) or (rgb[1] shl 8) or rgb[2]
    }

    private fun color(o: Oklch) = Color(0xFF000000.toInt() or toRgb(o))

    /** Mixes through OKLab, so two low-chroma colours of distant hues meet in a neutral. */
    private fun mixLab(a: Oklch, b: Oklch, t: Double): Oklch {
        val ra = Math.toRadians(a.h)
        val rb = Math.toRadians(b.h)
        val x = a.c * cos(ra) * (1 - t) + b.c * cos(rb) * t
        val y = a.c * sin(ra) * (1 - t) + b.c * sin(rb) * t
        val h = Math.toDegrees(atan2(y, x))
        return Oklch(a.l + (b.l - a.l) * t, hypot(x, y), if (h < 0) h + 360 else h)
    }

    private fun mix(a: Oklch, b: Oklch, t: Double): Oklch {
        val dh = ((b.h - a.h + 540) % 360) - 180
        return Oklch(a.l + (b.l - a.l) * t, a.c + (b.c - a.c) * t, (a.h + dh * t + 360) % 360)
    }

    /** Turns [h] up to [maxDegrees] toward [toward], the short way round. */
    private fun lean(h: Double, toward: Double, maxDegrees: Double): Double {
        val delta = ((toward - h + 540) % 360) - 180
        return (h + clamp(delta, -maxDegrees, maxDegrees) + 360) % 360
    }

    /** The body wash stops as 0xRRGGBB, exposed for tests. */
    fun formRgb(argb: Long): IntArray {
        val base = toOklch(argb)
        return formKeys(base).let { keys -> formStops.map { toRgb(formAt(keys, it)) }.toIntArray() }
    }

    private fun formKeys(base: Oklch): List<Pair<Double, Oklch>> {
        val (l, c, h) = base
        val tint = clamp(c / 0.04, 0.0, 1.0)
        fun cool(maxDegrees: Double) = lean(h, 268.0, maxDegrees * tint)
        val lightK = Oklch(min(l + 0.06, 0.96), c * 0.86, h)
        val richK = Oklch(l - 0.07, c * 1.16, cool(5.0))
        val bottomK = Oklch(l - 0.19, c * 1.26, cool(9.0))
        return listOf(0.0 to lightK, 0.46 to base, 0.74 to richK, 1.0 to bottomK)
    }

    private fun formAt(keys: List<Pair<Double, Oklch>>, offset: Double): Oklch {
        val found = keys.indices.firstOrNull { k -> k > 0 && offset <= keys[k].first } ?: -1
        val i = max(0, found - 1)
        val (a, ka) = keys[i]
        val (b, kb) = keys[i + 1]
        val t = (offset - a) / (b - a)
        return mix(ka, kb, t * t * (3 - 2 * t))
    }

    private fun derive(argb: Long): AtomPalette {
        val base = toOklch(argb)
        val (l, c, h) = base
        val tint = clamp(c / 0.04, 0.0, 1.0)
        fun cool(maxDegrees: Double) = lean(h, 268.0, maxDegrees * tint)
        val keys = formKeys(base)
        val bodyHue = Oklch(0.24, min(0.08, c * 0.6), cool(6.0))
        return AtomPalette(
            light = color(keys[0].second),
            base = Color(argb.toInt()),
            shade = color(keys[2].second),
            deep = color(keys[3].second),
            formOffsets = FloatArray(formStops.size) { formStops[it].toFloat() },
            formColors = formStops.map { color(formAt(keys, it)) },
            eye = color(mixLab(eyeInk, bodyHue, 0.3)),
            eyeLift = color(mixLab(eyeInk.copy(l = 0.3), bodyHue.copy(l = 0.3), 0.3)),
            ink = color(Oklch(clamp(l - 0.24, 0.42, 0.6), min(0.2, c * 1.25), cool(6.0))),
            ground = color(Oklch(clamp(l - 0.36, 0.28, 0.48), min(0.14, c * 0.95 + 0.01), cool(10.0))),
            contact = color(Oklch(clamp(l - 0.5, 0.16, 0.3), min(0.09, c * 0.7 + 0.01), cool(12.0))),
            glow = color(Oklch(clamp(l - 0.05, 0.55, 0.85), min(0.2, c * 1.35 + 0.01), cool(4.0))),
        )
    }

    /** Eye colours as 0xRRGGBB, exposed for tests. */
    fun eyeRgb(argb: Long): Pair<Int, Int> {
        val (_, c, h) = toOklch(argb)
        val tint = clamp(c / 0.04, 0.0, 1.0)
        val bodyHue = Oklch(0.24, min(0.08, c * 0.6), lean(h, 268.0, 6.0 * tint))
        return toRgb(mixLab(eyeInk, bodyHue, 0.3)) to toRgb(mixLab(eyeInk.copy(l = 0.3), bodyHue.copy(l = 0.3), 0.3))
    }
}
