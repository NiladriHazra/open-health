package dev.watchtracker.ui.atom

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Everything that moves on one atom, advanced once per frame. Layers never share a transform:
 * pose (expression lean, a spring) → react (expression arriving) → move → shape → body + eyes,
 * with gaze and per-eye scale on the eyes and a ground shadow beside them.
 */
internal class AtomEngine(initial: AtomExpression, seed: Int) {
    private val random = Random(seed)

    var reduced = false
    var blinkEnabled = true
    private var boost = 1.0

    var expression = initial
        private set
    var preset = AtomFace.preset(initial)
        private set

    // ── Output, read by the renderer ────────────────────────────────────────────────────
    var lean = preset.lean.toFloat()
        private set
    val react = TrackValue()
    val move = TrackValue()
    val shape = TrackValue()
    val gaze = TrackValue()
    val eyeScale = TrackValue()
    var shadowX = 0f
        private set
    var shadowScale = 1f
        private set
    var shadowAlpha = 1f
        private set
    val leftEye = FloatArray(AtomEyes.FLOATS)
    val rightEye = FloatArray(AtomEyes.FLOATS)
    var accent: AtomAccent? = null
        private set
    /** Time the current accent appeared, and when it starts leaving (ms). */
    var accentShownAt = 0.0
        private set
    var accentHideAt = 0.0
        private set
    var now = 0.0
        private set

    // ── Pose spring ─────────────────────────────────────────────────────────────────────
    private var leanVelocity = 0.0
    private var leanValue = preset.lean
    private var lastUpdate = -1.0

    // ── Reaction ────────────────────────────────────────────────────────────────────────
    private var reaction: AtomMotions.Reaction? = null
    private var reactionStart = 0.0

    // ── Motion run ──────────────────────────────────────────────────────────────────────
    private inner class Run(
        val spec: MotionSpec,
        val start: Double,
        val cycle: Double,
        val stretch: Double,
        val oneShot: Boolean,
        val onDone: (() -> Unit)?,
    ) {
        val span = spec.durationMs.toFloat() / (spec.durationMs + spec.restMs)
    }

    private var run: Run? = null
    /** What plays now (a one-shot hands this back to IDLE when it finishes). */
    private var declared = AtomMotion.IDLE
    /** The last motion the caller asked for, so an unchanged prop never replays a one-shot. */
    private var motionProp: AtomMotion? = null
    private var appearing = false
    private var pendingReact: AtomMotion? = null

    // Handoff: an interrupted run glides back to rest before the next one starts.
    private val handoffMove = TrackValue()
    private val handoffShape = TrackValue()
    private val handoffGaze = TrackValue()
    private val handoffEyes = TrackValue()
    private var handoffStart = -1.0

    // ── Eyes ────────────────────────────────────────────────────────────────────────────
    private class EyeAnim {
        val from = FloatArray(AtomEyes.FLOATS)
        val to = FloatArray(AtomEyes.FLOATS)
        var start = 0.0
        var duration = 0.0
    }

    private val leftAnim = EyeAnim()
    private val rightAnim = EyeAnim()
    private var borrowed: EyeState? = null
    private var borrowToken = 0
    private var giveBackAt = Double.POSITIVE_INFINITY
    private var giveBackOut = 0
    private var borrowStagger = 0.0

    // ── Blinks and lid cues ─────────────────────────────────────────────────────────────
    private var nextBlinkAt = 0.0
    private var doubleBlinkAt = Double.POSITIVE_INFINITY

    private class PendingCue(var fireAt: Double, val cue: LidCue, val every: Double?)

    private val cues = ArrayList<PendingCue>()

    private val shadowValue = TrackValue()

    fun configure(sizeDp: Float, reduced: Boolean, blink: Boolean) {
        this.reduced = reduced
        this.blinkEnabled = blink
        val nextBoost = AtomFace.lidBoost(sizeDp)
        if (nextBoost != boost) {
            boost = nextBoost
            snapEyes()
        }
    }

    /** Blinks on the next frame, if this face blinks at all. */
    fun blinkNow() { nextBlinkAt = now }

    var started = false
        private set

    /** Before the first frame: take the props as they are, with no reaction or glide. */
    fun prime(initialExpression: AtomExpression, motion: AtomMotion) {
        if (initialExpression != expression) {
            expression = initialExpression
            preset = AtomFace.preset(initialExpression)
            leanValue = preset.lean
            lean = leanValue.toFloat()
        }
        declared = motion
        motionProp = motion
        snapEyes()
    }

    /** First frame: the entrance (or straight into the motion). */
    fun start(time: Double, appear: Boolean) {
        started = true
        now = time
        lastUpdate = time
        snapEyes()
        if (appear) {
            val entrance = if (reduced) AtomMotions.APPEAR.reduced else AtomMotions.APPEAR
            if (entrance != null) {
                appearing = true
                begin(entrance, oneShot = true) {
                    appearing = false
                    playDeclared()
                }
                return
            }
        }
        playDeclared()
    }

    private fun snapEyes() {
        compileEyes(borrowed, leftAnim.to, rightAnim.to)
        leftAnim.to.copyInto(leftAnim.from)
        rightAnim.to.copyInto(rightAnim.from)
        leftAnim.duration = 0.0
        rightAnim.duration = 0.0
        leftAnim.to.copyInto(leftEye)
        rightAnim.to.copyInto(rightEye)
    }

    private fun compileEyes(pose: EyeState?, left: FloatArray, right: FloatArray) {
        val l = if (pose != null) AtomFace.overlay(preset.left, pose) else preset.left
        val r = if (pose != null) AtomFace.overlay(preset.right, pose) else preset.right
        AtomEyes.compile(l, right = false, boost = boost, out = left)
        AtomEyes.compile(r, right = true, boost = boost, out = right)
    }

    private fun glide(pose: EyeState?, ms: Double, stagger: Double = 0.0) {
        leftEye.copyInto(leftAnim.from)
        rightEye.copyInto(rightAnim.from)
        compileEyes(pose, leftAnim.to, rightAnim.to)
        leftAnim.start = now
        leftAnim.duration = ms
        rightAnim.start = now + stagger
        rightAnim.duration = ms
    }

    private fun borrow(pose: EyeState, inMs: Int, holdMs: Double, outMs: Int, stagger: Double = 0.0) {
        borrowToken++
        borrowed = pose
        borrowStagger = stagger
        glide(pose, inMs.toDouble(), stagger)
        giveBackAt = if (holdMs.isFinite()) now + inMs + holdMs else Double.POSITIVE_INFINITY
        giveBackOut = outMs
    }

    private fun giveBack(ms: Double) {
        if (borrowed == null) return
        borrowed = null
        giveBackAt = Double.POSITIVE_INFINITY
        glide(null, ms, borrowStagger)
    }

    private fun blink() = borrow(AtomFace.BLINK, 70, 10.0, 90, stagger = 16.0)

    fun setExpression(next: AtomExpression) {
        if (next == expression) return
        val moodBefore = preset.mood
        expression = next
        preset = AtomFace.preset(next)
        if (reduced) {
            leanValue = preset.lean
            leanVelocity = 0.0
        }
        val busy = run?.let { it.oneShot && AtomMotions.isBodyOneShot(it.spec) } == true
        if (!busy && !reduced) {
            reaction = AtomMotions.REACTIONS[next]
            reactionStart = now
        }
        glide(borrowed, if (reduced) 120.0 else 280.0)
        showAccent(run?.spec?.accent ?: preset.accent)
        val idling = !appearing && run?.oneShot == false && declared == AtomMotion.IDLE
        if (idling && moodBefore != preset.mood) playDeclared()
    }

    fun setMotion(next: AtomMotion) {
        if (next == motionProp) return
        motionProp = next
        declared = next
        if (!appearing) playDeclared()
    }

    /** One-shot reaction requested by a controller; resumes the declared motion afterwards. */
    fun requestReact(motion: AtomMotion) {
        pendingReact = motion
    }

    private fun playDeclared() {
        val spec = AtomMotions.resolve(declared, reduced, preset.mood)
        if (spec == null) {
            stopRun()
            return
        }
        if (spec.loop) {
            begin(spec, oneShot = false, onDone = null)
        } else {
            begin(spec, oneShot = true) {
                // A one-shot motion settles into the idle once it has played.
                declared = AtomMotion.IDLE
                AtomMotions.resolve(AtomMotion.IDLE, reduced, preset.mood)?.let { begin(it, oneShot = false, onDone = null) } ?: stopRun()
            }
        }
        showAccent(spec.accent ?: preset.accent)
    }

    private fun stopRun() {
        captureHandoff()
        run = null
        cues.clear()
    }

    private fun captureHandoff() {
        if (run == null) return
        val atRest = move.x == 0f && move.y == 0f && move.r == 0f && shape.sx == 1f && shape.sy == 1f &&
            shape.o == 1f && gaze.x == 0f && gaze.y == 0f && eyeScale.sx == 1f && eyeScale.sy == 1f && eyeScale.o == 1f
        if (atRest) {
            handoffStart = -1.0
            return
        }
        copy(move, handoffMove)
        copy(shape, handoffShape)
        copy(gaze, handoffGaze)
        copy(eyeScale, handoffEyes)
        handoffStart = now
    }

    private fun copy(from: TrackValue, to: TrackValue) {
        to.x = from.x; to.y = from.y; to.r = from.r; to.sx = from.sx; to.sy = from.sy; to.o = from.o
    }

    private fun begin(spec: MotionSpec, oneShot: Boolean, onDone: (() -> Unit)?) {
        captureHandoff()
        if (borrowed != null) giveBack(120.0)
        cues.clear()
        if (oneShot && AtomMotions.isBodyOneShot(spec)) reaction = null
        val lead = if (handoffStart >= 0) HANDOFF_MS else 0.0
        val stretch = if (spec.jitter > 0) 1 + (random.nextDouble() * 2 - 1) * spec.jitter else 1.0
        val cycle = (spec.durationMs + spec.restMs) * stretch
        val reactionLeft = reaction?.let { max(0.0, reactionStart + it.durationMs - now) } ?: 0.0
        val wait = if (spec.loop) reactionLeft else 0.0
        val stagger = if (spec.loop && spec.jitter > 0 && wait == 0.0) random.nextDouble() * cycle * 0.6 else 0.0
        val start = now + lead + wait + stagger
        run = Run(spec, start, cycle, stretch, oneShot || !spec.loop, onDone)
        for (cue in spec.lids) {
            if (spec.loop) {
                cues += PendingCue(start + cue.at * spec.durationMs * stretch, cue, cycle)
            } else {
                cues += PendingCue(start + cue.at * spec.durationMs, cue, null)
            }
        }
        nextBlinkAt = now + 2400 + random.nextDouble() * 4200
        doubleBlinkAt = Double.POSITIVE_INFINITY
    }

    private fun showAccent(kind: AtomAccent?) {
        if (kind == null) {
            if (accent != null && accentHideAt > now) accentHideAt = now
            return
        }
        accent = kind
        accentShownAt = now
        accentHideAt = now + if (kind == AtomAccent.SLEEP) 3600 else 2200
    }

    /** Advances every layer to [time] (ms, System.nanoTime base). */
    fun update(time: Double) {
        now = time
        val dt = if (lastUpdate < 0) 0.0 else min(0.05, (time - lastUpdate) / 1000)
        lastUpdate = time

        pendingReact?.let { motion ->
            pendingReact = null
            val spec = if (reduced) null else AtomMotions.spec(motion)
            if (spec != null && !appearing) {
                begin(spec, oneShot = true) { playDeclared() }
                showAccent(spec.accent ?: preset.accent)
            }
        }

        // Pose: a spring toward the expression's lean (stiffness 400, damping 17, mass 0.7).
        if (reduced) {
            leanValue = preset.lean
        } else {
            var left = dt
            while (left > 0) {
                val step = min(left, 1.0 / 240)
                val a = (-400 * (leanValue - preset.lean) - 17 * leanVelocity) / 0.7
                leanVelocity += a * step
                leanValue += leanVelocity * step
                left -= step
            }
        }
        lean = leanValue.toFloat()

        // Reaction.
        react.reset()
        reaction?.let { r ->
            val p = ((now - reactionStart) / r.durationMs).toFloat()
            if (p >= 1f) reaction = null else AtomMotions.sample(r.frames, p, 1f, react)
        }

        // Motion.
        move.reset(); shape.reset(); gaze.reset(); eyeScale.reset()
        var explicitShadow: List<Frame>? = null
        var shadowProgress = 0f
        var shadowSpan = 1f
        val current = run
        if (current != null) {
            val elapsed = now - current.start
            if (elapsed >= 0) {
                val p = if (current.oneShot) {
                    (elapsed / current.cycle).toFloat()
                } else {
                    ((elapsed % current.cycle) / current.cycle).toFloat()
                }
                if (current.oneShot && p >= 1f) {
                    run = null
                    current.onDone?.invoke()
                } else {
                    val spec = current.spec
                    spec.move?.let { AtomMotions.sample(it, p, current.span, move) }
                    spec.shape?.let { AtomMotions.sample(it, p, current.span, shape) }
                    spec.gaze?.let { AtomMotions.sample(it, p, current.span, gaze) }
                    spec.eyes?.let { AtomMotions.sample(it, p, current.span, eyeScale) }
                    explicitShadow = spec.shadow
                    shadowProgress = p
                    shadowSpan = current.span
                }
            } else if (handoffStart >= 0) {
                val t = AtomMotions.OUT.transform(((now - handoffStart) / HANDOFF_MS).toFloat().coerceIn(0f, 1f))
                towardRest(handoffMove, t, move)
                towardRest(handoffShape, t, shape)
                towardRest(handoffGaze, t, gaze)
                towardRest(handoffEyes, t, eyeScale)
            }
        }

        // Shadow: stays on the ground, follows sideways motion, tightens and fades as the body rises.
        val shadowFrames = explicitShadow
        if (shadowFrames != null) {
            val v = shadowValue
            AtomMotions.sample(shadowFrames, shadowProgress, shadowSpan, v)
            shadowX = v.x
            shadowScale = v.sx
            shadowAlpha = v.o
        } else {
            val lift = min(0f, move.y + react.y)
            shadowX = move.x + react.x
            shadowScale = max(0.5f, 1 + lift / 50)
            shadowAlpha = max(0.35f, 1 + lift / 34)
        }

        // Lid cues.
        if (cues.isNotEmpty()) {
            for (c in cues) {
                if (now >= c.fireAt) {
                    borrow(c.cue.pose, c.cue.inMs, c.cue.holdMs, c.cue.outMs)
                    c.fireAt = c.every?.let { c.fireAt + it } ?: Double.POSITIVE_INFINITY
                }
            }
        }

        // Natural blinks, now and then a double.
        val blinking = current?.spec?.blinks == true && !reduced && blinkEnabled
        if (blinking) {
            if (now >= nextBlinkAt) {
                if (preset.blinks) {
                    blink()
                    if (random.nextDouble() < 0.14) doubleBlinkAt = now + 260
                }
                nextBlinkAt = now + 2400 + random.nextDouble() * 4200
            }
            if (now >= doubleBlinkAt) {
                doubleBlinkAt = Double.POSITIVE_INFINITY
                if (preset.blinks) blink()
            }
        }

        // Borrowed pose handed back.
        if (borrowed != null && now >= giveBackAt) giveBack(giveBackOut.toDouble())

        // Eye morphs.
        advance(leftAnim, leftEye)
        advance(rightAnim, rightEye)
    }

    private fun towardRest(from: TrackValue, t: Float, out: TrackValue) {
        out.x = from.x * (1 - t)
        out.y = from.y * (1 - t)
        out.r = from.r * (1 - t)
        out.sx = from.sx + (1 - from.sx) * t
        out.sy = from.sy + (1 - from.sy) * t
        out.o = from.o + (1 - from.o) * t
    }

    private fun advance(anim: EyeAnim, out: FloatArray) {
        if (anim.duration <= 0.0) {
            anim.to.copyInto(out)
            return
        }
        val raw = ((now - anim.start) / anim.duration).toFloat()
        when {
            raw <= 0f -> anim.from.copyInto(out)
            raw >= 1f -> anim.to.copyInto(out)
            else -> AtomEyes.lerp(anim.from, anim.to, AtomMotions.MORPH.transform(raw), out)
        }
    }

    private companion object {
        const val HANDOFF_MS = 140.0
    }
}
