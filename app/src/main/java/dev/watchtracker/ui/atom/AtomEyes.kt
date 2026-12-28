package dev.watchtracker.ui.atom

import androidx.compose.ui.graphics.Path
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Compiles every eye pose to the SAME path: one move and eight cubic segments, walked in the same
 * order (inner side, top, outer side, bottom). Any pose can then morph into any other by
 * interpolating the numbers, and anchor 2 is always the top, anchor 6 always the bottom, so an
 * open eye closing into a lid looks like a lid closing.
 */
internal object AtomEyes {
    /** Floats in a compiled eye: a move (2) plus eight cubics of three points (8 × 6). */
    const val FLOATS = 50
    const val ANCHORS = 8

    private const val KAPPA = 0.5523
    private const val KAPPA_8 = 0.2652

    private class V(val x: Double, val y: Double) {
        operator fun plus(o: V) = V(x + o.x, y + o.y)
        operator fun minus(o: V) = V(x - o.x, y - o.y)
        operator fun times(k: Double) = V(x * k, y * k)
        fun len() = hypot(x, y)
        fun unit(): V {
            val l = len().takeIf { it != 0.0 } ?: 1.0
            return V(x / l, y / l)
        }
    }

    private class Anchor(val p: V, val ti: V, val to: V, val li: Double, val lo: Double)

    private fun topNormal(f: V) = V(f.y, -f.x)

    private fun smooth(p: V, t: V, li: Double, lo: Double = li) = Anchor(p, t, t, li, lo)

    private fun oval(s: EyeShape.Oval): List<Anchor> = List(8) { k ->
        val th = -k * Math.PI / 4
        val p = V(s.w * cos(th), s.h * sin(th))
        val d = V(s.w * sin(th), -s.h * cos(th))
        val anchor = smooth(p, d.unit(), KAPPA_8 * d.len())
        if (s.egg != 0.0) warpEgg(anchor, s.h, s.egg) else anchor
    }

    /** Widens the lower half and narrows the upper; warping the control points keeps it smooth. */
    private fun warpEgg(a: Anchor, h: Double, egg: Double): Anchor {
        fun warp(q: V) = V(q.x * (1 + egg * q.y / h), q.y)
        val p = warp(a.p)
        val cin = warp(a.p - a.ti * a.li) - p
        val cout = warp(a.p + a.to * a.lo) - p
        return Anchor(p, (cin * -1.0).unit(), cout.unit(), cin.len(), cout.len())
    }

    /** A thick quadratic stroke with round ends, a touch thinner at the ends than the middle. */
    private fun arc(s: EyeShape.Arc, boost: Double): List<Anchor> {
        val thick = s.thick * boost
        val pOut = V(-s.span, 0.0)
        val pIn = V(s.span, 0.0)
        val ctrl = V(0.0, -2 * s.rise)
        val apex = V(0.0, -s.rise)
        val fIn = (pIn - ctrl).unit()
        val fOut = (ctrl - pOut).unit()
        val nIn = topNormal(fIn)
        val nOut = topNormal(fOut)
        val htMid = thick / 2
        val htEnd = htMid * 0.9
        val cap = KAPPA * htEnd
        val curvature = 2 * s.rise / (s.span * s.span)
        val endLen = (pIn - ctrl).len() / 3
        val midLen = s.span / 3
        val topMid = midLen * max(0.25, 1 + htMid * curvature)
        val botMid = midLen * max(0.25, 1 - htMid * curvature)
        val topEnd = endLen * max(0.25, 1 + htEnd * curvature * 0.5)
        val botEnd = endLen * max(0.25, 1 - htEnd * curvature * 0.5)
        return listOf(
            smooth(pIn + fIn * htEnd, nIn, cap),
            Anchor(pIn + nIn * htEnd, fIn * -1.0, fIn * -1.0, cap, topEnd),
            smooth(apex + V(0.0, -htMid), V(-1.0, 0.0), topMid),
            Anchor(pOut + nOut * htEnd, fOut * -1.0, fOut * -1.0, topEnd, cap),
            smooth(pOut - fOut * htEnd, nOut * -1.0, cap),
            Anchor(pOut - nOut * htEnd, fOut, fOut, cap, botEnd),
            smooth(apex + V(0.0, htMid), V(1.0, 0.0), botMid),
            Anchor(pIn - nIn * htEnd, fIn, fIn, botEnd, cap),
        )
    }

    /** A bent stroke whose point faces the nose; the outer corner is rounded, the notch crisp. */
    private fun chevron(s: EyeShape.Chevron, boost: Double): List<Anchor> {
        val thick = s.thick * boost
        val pTop = V(-s.span, -s.open)
        val pApex = V(s.span, 0.0)
        val pBot = V(-s.span, s.open)
        val d1 = (pApex - pTop).unit()
        val d2 = (pBot - pApex).unit()
        val n1 = topNormal(d1)
        val n2 = topNormal(d2)
        val ht = thick / 2
        val htEnd = ht * 0.92
        val cap = KAPPA * htEnd
        val bis = (n1 + n2).unit()
        val miter = ht / max(0.2, n1.x * bis.x + n1.y * bis.y)
        val corner = pApex + bis * (ht + (miter - ht) * 0.4)
        val notch = pApex - bis * (miter * 0.92)
        val tipTopOut = pTop + n1 * htEnd
        val tipTopIn = pTop - n1 * htEnd
        val tipBotIn = pBot - n2 * htEnd
        val tipBotOut = pBot + n2 * htEnd
        fun third(a: V, b: V) = (a - b).len() / 3
        val round = ht * 0.55
        val back = ((d1 + d2) * -1.0).unit()
        val anchors = listOf(
            Anchor(corner, back, back, round, round),
            Anchor(tipTopOut, d1 * -1.0, d1 * -1.0, third(corner, tipTopOut), cap),
            smooth(pTop - d1 * htEnd, n1 * -1.0, cap),
            Anchor(tipTopIn, d1, d1, cap, third(tipTopIn, notch)),
            smooth(notch, (d1 + d2).unit(), ht * 0.3),
            Anchor(tipBotIn, d2, d2, third(notch, tipBotIn), cap),
            smooth(pBot + d2 * htEnd, n2, cap),
            Anchor(tipBotOut, d2 * -1.0, d2 * -1.0, cap, third(tipBotOut, corner)),
        )
        if (s.pointIn) return anchors
        // Pointing outward is the same stroke turned half a turn; starting four anchors later
        // keeps anchor 2 on top.
        val turned = anchors.map { Anchor(it.p * -1.0, it.ti * -1.0, it.to * -1.0, it.li, it.lo) }
        return turned.subList(4, 8) + turned.subList(0, 4)
    }

    private fun anchors(shape: EyeShape, boost: Double): List<Anchor> = when (shape) {
        is EyeShape.Oval -> oval(shape)
        is EyeShape.Arc -> arc(shape, boost)
        is EyeShape.Chevron -> chevron(shape, boost)
    }

    /** Anchor count for a pose; equal for every pose by construction. */
    fun anchorCount(shape: EyeShape): Int = anchors(shape, 1.0).size

    /** Compiles an eye state into viewBox coordinates: [FLOATS] numbers, written into [out]. */
    fun compile(state: EyeState, right: Boolean, boost: Double, out: FloatArray = FloatArray(FLOATS)): FloatArray {
        val mirror = if (right) -1.0 else 1.0
        val rad = Math.toRadians(state.rotate)
        val c = cos(rad)
        val s = sin(rad)
        val home = if (right) AtomFace.RIGHT_HOME else AtomFace.LEFT_HOME
        val ox = home.first + state.x
        val oy = home.second + state.y
        var i = 0
        fun place(q: V) {
            val sx = q.x * state.scale
            val sy = q.y * state.scale
            out[i++] = (ox + (sx * c - sy * s) * mirror).toFloat()
            out[i++] = (oy + sx * s + sy * c).toFloat()
        }
        val a = anchors(state.shape, boost)
        place(a[0].p)
        for (k in a.indices) {
            val from = a[k]
            val to = a[(k + 1) % a.size]
            place(from.p + from.to * from.lo)
            place(to.p - to.ti * to.li)
            place(to.p)
        }
        return out
    }

    /** Writes `a + (b - a) * t` into [out]. */
    fun lerp(a: FloatArray, b: FloatArray, t: Float, out: FloatArray) {
        for (k in 0 until FLOATS) out[k] = a[k] + (b[k] - a[k]) * t
    }

    /** Rebuilds [path] from compiled points without allocating. */
    fun toPath(points: FloatArray, path: Path) {
        path.rewind()
        path.moveTo(points[0], points[1])
        var k = 2
        repeat(ANCHORS) {
            path.cubicTo(points[k], points[k + 1], points[k + 2], points[k + 3], points[k + 4], points[k + 5])
            k += 6
        }
        path.close()
    }
}
