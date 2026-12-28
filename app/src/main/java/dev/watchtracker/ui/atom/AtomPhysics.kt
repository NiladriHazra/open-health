package dev.watchtracker.ui.atom

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Baked physics for jumps: the body is a point under gravity, the squash a damped spring
 * (crouch, stretch on take-off, impact squash, wobble out, volume kept with sx = 1/√sy), and the
 * eyes a softer spring pushed by the body's acceleration. Sampled at 60fps into ordinary frames.
 * Units are viewBox units and seconds.
 */
internal object AtomPhysics {
    data class Hop(val height: Double, val spin: Double = 0.0)

    class Jump(val durationMs: Int, val move: List<Frame>, val shape: List<Frame>, val gaze: List<Frame>, val combined: List<Frame>)

    private const val DT = 1.0 / 480
    private const val SAMPLE = 1.0 / 60

    private class Sample(val t: Double, val y: Double, val s: Double, val e: Double, val r: Double)

    fun simulateJump(
        hops: List<Hop>,
        rise: Double = 0.24,
        crouch: Double = 0.2,
        crouchTime: Double = 0.09,
        bounce: Double = 0.16,
        wobble: Double = 6.5,
        damping: Double = 0.38,
        impact: Double = 0.36,
    ): Jump {
        val omega = 2 * PI * wobble
        val k = omega * omega
        val c = 2 * damping * omega
        val refHeight = hops[0].height
        val g = 2 * refHeight / (rise * rise)
        val refSpeed = sqrt(2 * g * refHeight)
        val coupling = impact * omega / refSpeed
        val airStretch = 0.1 / refSpeed

        val eyeOmega = 2 * PI * 4.2
        val eyeK = eyeOmega * eyeOmega
        val eyeC = 2 * 0.45 * eyeOmega
        val eyeMass = 6 * eyeOmega / (refSpeed * (1 + bounce))

        var y = 0.0
        var vy = 0.0
        var s = 0.0
        var vs = 0.0
        var e = 0.0
        var ve = 0.0
        var t = 0.0
        var hopIndex = 0
        var phase = 0 // 0 crouch, 1 air, 2 ground
        var phaseStart = 0.0
        var launchedAt = 0.0
        var airTime = 0.0
        var bounced = 0
        var speedAtImpact = 0.0
        val samples = ArrayList<Sample>()
        var nextSample = 0.0
        var prevVy = 0.0
        val contact = 0.045
        var impactLeft = 0.0

        fun deformTarget(): Double = when (phase) {
            0 -> crouch * min(1.0, (t - phaseStart) / crouchTime)
            1 -> {
                val stretch = -min(0.14, abs(vy) * airStretch)
                val nearGround = if (vy < 0) 0.5 + 0.5 * min(1.0, y / (0.18 * refHeight)) else 1.0
                stretch * nearGround
            }
            else -> 0.0
        }

        for (guard in 0 until 20000) {
            if (phase == 0 && t - phaseStart >= crouchTime) {
                vy = sqrt(2 * g * hops[hopIndex].height)
                airTime = 2 * vy / g
                launchedAt = t
                phase = 1
            }
            if (phase == 1) {
                vy -= g * DT
                y += vy * DT
                if (y <= 0 && vy < 0) {
                    val speed = -vy
                    speedAtImpact = speed
                    y = 0.0
                    impactLeft += speed * coupling
                    if (bounced == 0 && speed * bounce > refSpeed * 0.08) {
                        vy = speed * bounce
                        airTime = 2 * vy / g
                        launchedAt = t
                        bounced++
                    } else {
                        vy = 0.0
                        bounced = 0
                        hopIndex++
                        phase = if (hopIndex < hops.size) 0 else 2
                        phaseStart = t
                    }
                }
            }
            if (impactLeft > 0) {
                val dose = min(impactLeft, (if (speedAtImpact != 0.0) speedAtImpact else refSpeed) * coupling * DT / contact)
                vs += dose
                impactLeft -= dose
            }
            val accS = -k * (s - deformTarget()) - c * vs
            vs += accS * DT
            s += vs * DT

            val bodyAccel = (vy - prevVy) / DT
            prevVy = vy
            val accE = -eyeK * e - eyeC * ve + bodyAccel * eyeMass
            ve += accE * DT
            e += ve * DT

            val spin = if (phase == 1 && bounced == 0) hops.getOrNull(hopIndex)?.spin ?: 0.0 else 0.0
            val r = if (spin != 0.0) spin * sin(PI * min(1.0, (t - launchedAt) / airTime)) else 0.0

            if (t >= nextSample) {
                samples += Sample(t, y, s, e, r)
                nextSample += SAMPLE
            }
            t += DT
            val settled = phase == 2 && abs(s) < 0.004 && abs(vs) < 0.06 && abs(e) < 0.08 && abs(ve) < 1
            if (settled && t - phaseStart > 0.12) break
        }
        samples += Sample(t, 0.0, 0.0, 0.0, 0.0)

        val end = samples.last().t
        fun at(time: Double) = (time / end).toFloat()
        fun sy(sq: Double) = (1 - sq).toFloat()
        fun sx(sq: Double) = (1 / sqrt(1 - sq)).toFloat()
        val move = samples.map { Frame(at(it.t), y = (-it.y).toFloat(), r = it.r.toFloat()) }.toMutableList()
        val shape = samples.map { Frame(at(it.t), sx = sx(it.s), sy = sy(it.s)) }.toMutableList()
        val gaze = samples.map { Frame(at(it.t), y = it.e.toFloat()) }.toMutableList()
        val combined = samples.map { Frame(at(it.t), y = (-it.y).toFloat(), r = it.r.toFloat(), sx = sx(it.s), sy = sy(it.s)) }.toMutableList()
        for (track in listOf(move, shape, gaze, combined)) {
            track[0] = Frame(0f)
            track[track.lastIndex] = Frame(1f)
        }
        return Jump((end * 1000).let { kotlin.math.round(it).toInt() }, move, shape, gaze, combined)
    }
}
