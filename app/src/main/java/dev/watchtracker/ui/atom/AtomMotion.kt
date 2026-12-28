package dev.watchtracker.ui.atom

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/** What the body is doing. Loops run until changed; one-shots settle back into the idle. */
enum class AtomMotion { IDLE, BOB, BOUNCE, DOZE, TYPING, READING, LOOK_AROUND, THINK, NOD, SHAKE, CELEBRATE }

/** App and conversation states, mapped the way the web mascot maps chat states. */
enum class AtomState(val expression: AtomExpression, val motion: AtomMotion) {
    IDLE(AtomExpression.NEUTRAL, AtomMotion.IDLE),
    NEW_MESSAGE(AtomExpression.EXCITED, AtomMotion.BOUNCE),
    READING(AtomExpression.NEUTRAL, AtomMotion.READING),
    GENERATING(AtomExpression.NEUTRAL, AtomMotion.TYPING),
    SUCCESS(AtomExpression.HAPPY, AtomMotion.NOD),
    WAITING(AtomExpression.CURIOUS, AtomMotion.LOOK_AROUND),
    ERROR(AtomExpression.ERROR, AtomMotion.SHAKE),
    SLEEPING(AtomExpression.SLEEPY, AtomMotion.DOZE),
}

/**
 * One keyframe. Translation is in viewBox units (1 = 1% of the atom), rotation in degrees.
 * [ease] shapes the segment that STARTS at this frame; null is linear.
 */
internal class Frame(
    val at: Float,
    val x: Float = 0f,
    val y: Float = 0f,
    val r: Float = 0f,
    val sx: Float = 1f,
    val sy: Float = 1f,
    val s: Float = 1f,
    val o: Float = 1f,
    val ease: Easing? = null,
)

/** A lid pose borrowed for a moment: close into it, hold, open again. */
internal class LidCue(val at: Float, val pose: EyeState, val inMs: Int, val holdMs: Double, val outMs: Int)

internal class MotionSpec(
    val durationMs: Int,
    val loop: Boolean = false,
    val restMs: Int = 0,
    /** ± fraction of the cycle per instance, plus a random start delay, so atoms never sync. */
    val jitter: Float = 0f,
    val move: List<Frame>? = null,
    val shape: List<Frame>? = null,
    val gaze: List<Frame>? = null,
    val eyes: List<Frame>? = null,
    val shadow: List<Frame>? = null,
    val lids: List<LidCue> = emptyList(),
    val blinks: Boolean = false,
    val accent: AtomAccent? = null,
    /** What plays under reduced motion; null plays nothing. */
    val reduced: MotionSpec? = null,
)

/** Output of sampling a track at one moment. */
internal class TrackValue {
    var x = 0f
    var y = 0f
    var r = 0f
    var sx = 1f
    var sy = 1f
    var o = 1f

    fun reset() {
        x = 0f; y = 0f; r = 0f; sx = 1f; sy = 1f; o = 1f
    }
}

internal object AtomMotions {
    val OUT = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    val IN_OUT = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    val SINE = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)
    val RISE = CubicBezierEasing(0.33f, 0.67f, 0.67f, 1f)
    val FALL = CubicBezierEasing(0.33f, 0f, 0.67f, 0.33f)
    val MORPH = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val SETTLE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Samples [frames] at cycle progress [p], where frames occupy the first [span] of the cycle. */
    fun sample(frames: List<Frame>, p: Float, span: Float, out: TrackValue) {
        val first = frames.first()
        val last = frames.last()
        val a: Frame
        val b: Frame
        val t: Float
        when {
            p <= first.at * span -> { set(out, first); return }
            p >= last.at * span -> { set(out, last); return }
            else -> {
                var i = 0
                while (i < frames.size - 2 && p >= frames[i + 1].at * span) i++
                a = frames[i]
                b = frames[i + 1]
                val start = a.at * span
                val length = (b.at - a.at) * span
                val raw = if (length <= 0f) 1f else (p - start) / length
                t = a.ease?.transform(raw) ?: raw
            }
        }
        out.x = a.x + (b.x - a.x) * t
        out.y = a.y + (b.y - a.y) * t
        out.r = a.r + (b.r - a.r) * t
        out.sx = a.sx * a.s + (b.sx * b.s - a.sx * a.s) * t
        out.sy = a.sy * a.s + (b.sy * b.s - a.sy * a.s) * t
        out.o = a.o + (b.o - a.o) * t
    }

    private fun set(out: TrackValue, f: Frame) {
        out.x = f.x; out.y = f.y; out.r = f.r
        out.sx = f.sx * f.s; out.sy = f.sy * f.s
        out.o = f.o
    }

    private val bounceJump = AtomPhysics.simulateJump(listOf(AtomPhysics.Hop(42.0)))
    private val celebrateJump = AtomPhysics.simulateJump(
        listOf(AtomPhysics.Hop(38.0, -16.0), AtomPhysics.Hop(24.0, 14.0)),
        rise = 0.25,
    )

    val IDLE = MotionSpec(
        durationMs = 2800,
        loop = true,
        jitter = 0.14f,
        shape = listOf(Frame(0f, ease = SINE), Frame(0.5f, sx = 0.97f, sy = 1.045f, ease = SINE), Frame(1f)),
        blinks = true,
    )

    val LOOK_AROUND = MotionSpec(
        durationMs = 3600,
        loop = true,
        restMs = 900,
        gaze = listOf(
            Frame(0f, ease = OUT), Frame(0.06f, ease = OUT), Frame(0.14f, x = -9f, y = -2f, ease = IN_OUT),
            Frame(0.4f, x = -9f, y = -2f, ease = OUT), Frame(0.48f, ease = IN_OUT), Frame(0.56f, ease = OUT),
            Frame(0.64f, x = 9f, y = -2f, ease = IN_OUT), Frame(0.9f, x = 9f, y = -2f, ease = OUT), Frame(1f),
        ),
        move = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.08f, ease = OUT), Frame(0.2f, x = -2.5f, r = -8f, ease = IN_OUT),
            Frame(0.4f, x = -2.5f, r = -8f, ease = OUT), Frame(0.52f, x = 0.6f, r = 1.5f, ease = IN_OUT),
            Frame(0.58f, ease = OUT), Frame(0.7f, x = 2.5f, r = 8f, ease = IN_OUT),
            Frame(0.9f, x = 2.5f, r = 8f, ease = OUT), Frame(1f),
        ),
        shape = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.08f, ease = OUT), Frame(0.16f, sx = 0.95f, sy = 1.06f, ease = IN_OUT),
            Frame(0.24f), Frame(0.58f, ease = OUT), Frame(0.66f, sx = 0.95f, sy = 1.06f, ease = IN_OUT),
            Frame(0.74f), Frame(1f),
        ),
        blinks = true,
    )

    /** Work in progress: the eyes wander left, right and down while the head follows, and it blinks as it goes. */
    val THINK = MotionSpec(
        durationMs = 5200,
        loop = true,
        gaze = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.08f, x = -9f, y = -3f, ease = OUT), Frame(0.30f, x = -9f, y = -3f, ease = IN_OUT),
            Frame(0.40f, x = 9f, y = -3f, ease = OUT), Frame(0.62f, x = 9f, y = -3f, ease = IN_OUT),
            Frame(0.71f, y = 6f, ease = OUT), Frame(0.88f, y = 6f, ease = IN_OUT), Frame(1f),
        ),
        move = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.12f, x = -2f, r = -8f, ease = OUT), Frame(0.31f, x = -2f, r = -8f, ease = IN_OUT),
            Frame(0.45f, x = 2f, r = 8f, ease = OUT), Frame(0.63f, x = 2f, r = 8f, ease = IN_OUT),
            Frame(0.75f, y = 1.5f, ease = OUT), Frame(0.88f, y = 1.5f, ease = IN_OUT), Frame(1f),
        ),
        shape = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.16f, sx = 0.96f, sy = 1.05f, ease = IN_OUT), Frame(0.35f, sx = 1.04f, sy = 0.96f, ease = IN_OUT),
            Frame(0.50f, sx = 0.96f, sy = 1.05f, ease = IN_OUT), Frame(0.76f, sx = 1.06f, sy = 0.93f, ease = IN_OUT), Frame(1f),
        ),
        lids = listOf(0.05f, 0.36f, 0.67f, 0.93f).map { LidCue(it, AtomFace.BLINK, 60, 20.0, 80) },
        reduced = MotionSpec(
            durationMs = 1800,
            loop = true,
            eyes = listOf(Frame(0f, o = 1f, ease = SINE), Frame(0.5f, o = 0.55f, ease = SINE), Frame(1f, o = 1f)),
        ),
    )

    val TYPING = MotionSpec(
        durationMs = 1150,
        loop = true,
        gaze = listOf(
            Frame(0f, ease = OUT), Frame(0.1f, x = -6.5f, y = -1.5f, ease = IN_OUT),
            Frame(0.32f, x = -6.5f, y = -1.5f, ease = OUT), Frame(0.42f, x = 6.5f, y = -1.5f, ease = IN_OUT),
            Frame(0.62f, x = 6.5f, y = -1.5f, ease = OUT), Frame(0.72f, y = 1.5f, ease = IN_OUT),
            Frame(0.86f, ease = IN_OUT), Frame(1f),
        ),
        move = listOf(
            Frame(0f, ease = OUT), Frame(0.12f, r = -5f, ease = IN_OUT), Frame(0.32f, r = -5f, ease = OUT),
            Frame(0.44f, r = 5f, ease = IN_OUT), Frame(0.62f, r = 5f, ease = OUT), Frame(0.74f, y = 2f, ease = OUT),
            Frame(0.86f, y = -1.5f, ease = IN_OUT), Frame(1f),
        ),
        eyes = listOf(
            Frame(0f), Frame(0.66f, ease = OUT), Frame(0.74f, sx = 1.08f, sy = 0.55f, ease = IN_OUT),
            Frame(0.88f, ease = OUT), Frame(1f),
        ),
        shape = listOf(
            Frame(0f), Frame(0.68f, ease = OUT), Frame(0.76f, sx = 1.1f, sy = 0.88f, ease = IN_OUT),
            Frame(0.88f, sx = 0.96f, sy = 1.05f, ease = IN_OUT), Frame(1f),
        ),
        reduced = MotionSpec(
            durationMs = 1800,
            loop = true,
            eyes = listOf(Frame(0f, o = 1f, ease = SINE), Frame(0.5f, o = 0.55f, ease = SINE), Frame(1f, o = 1f)),
        ),
    )

    val READING = MotionSpec(
        durationMs = 2800,
        loop = true,
        gaze = listOf(
            Frame(0f, y = 2f, ease = IN_OUT), Frame(0.08f, x = -5.5f, y = 3f, ease = OUT),
            Frame(0.13f, x = -1.8f, y = 3f, ease = OUT), Frame(0.24f, x = -1.8f, y = 3f, ease = OUT),
            Frame(0.29f, x = 1.9f, y = 3f, ease = OUT), Frame(0.4f, x = 1.9f, y = 3f, ease = OUT),
            Frame(0.45f, x = 5.5f, y = 3f, ease = OUT), Frame(0.53f, x = 5.5f, y = 3f, ease = IN_OUT),
            Frame(0.6f, x = -5.5f, y = 5.2f, ease = OUT), Frame(0.66f, x = -5.5f, y = 5.2f, ease = OUT),
            Frame(0.71f, x = -1.8f, y = 5.2f, ease = OUT), Frame(0.78f, x = 1.9f, y = 5.2f, ease = OUT),
            Frame(0.85f, x = 5.5f, y = 5.2f, ease = OUT), Frame(0.93f, x = 5.5f, y = 5.2f, ease = IN_OUT),
            Frame(1f, y = 2f),
        ),
        move = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.08f, r = -2.5f, ease = IN_OUT), Frame(0.5f, r = 2.5f, ease = IN_OUT),
            Frame(0.6f, r = -2.5f, ease = IN_OUT), Frame(0.66f, r = -2.5f, ease = IN_OUT),
            Frame(0.93f, r = 2.5f, ease = IN_OUT), Frame(1f),
        ),
        eyes = listOf(
            Frame(0f, ease = OUT),
            Frame(0.08f, sx = 1.05f, sy = 0.82f, ease = OUT), Frame(0.13f, sx = 1.08f, sy = 0.72f, ease = OUT),
            Frame(0.17f, sx = 1.05f, sy = 0.82f, ease = OUT), Frame(0.29f, sx = 1.08f, sy = 0.72f, ease = OUT),
            Frame(0.33f, sx = 1.05f, sy = 0.82f, ease = OUT), Frame(0.45f, sx = 1.08f, sy = 0.72f, ease = OUT),
            Frame(0.49f, sx = 1.05f, sy = 0.82f, ease = IN_OUT), Frame(0.6f, sx = 1.05f, sy = 0.82f, ease = OUT),
            Frame(0.71f, sx = 1.08f, sy = 0.72f, ease = OUT), Frame(0.74f, sx = 1.05f, sy = 0.82f, ease = OUT),
            Frame(0.78f, sx = 1.08f, sy = 0.72f, ease = OUT), Frame(0.81f, sx = 1.05f, sy = 0.82f, ease = OUT),
            Frame(0.85f, sx = 1.08f, sy = 0.72f, ease = OUT), Frame(0.88f, sx = 1.05f, sy = 0.82f, ease = IN_OUT),
            Frame(0.93f, sx = 1.05f, sy = 0.82f, ease = IN_OUT), Frame(1f),
        ),
        lids = listOf(
            LidCue(0.54f, AtomFace.BLINK, 60, 20.0, 80),
            LidCue(0.94f, AtomFace.BLINK, 60, 20.0, 80),
        ),
        reduced = MotionSpec(
            durationMs = 2000,
            loop = true,
            eyes = listOf(Frame(0f, o = 1f, ease = SINE), Frame(0.5f, o = 0.6f, ease = SINE), Frame(1f, o = 1f)),
        ),
    )

    val BOUNCE = MotionSpec(bounceJump.durationMs, move = bounceJump.move, shape = bounceJump.shape, gaze = bounceJump.gaze)

    val NOD = MotionSpec(
        durationMs = 820,
        move = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.2f, y = 7f, r = 6f, ease = IN_OUT), Frame(0.42f, y = -3f, r = -1.5f, ease = IN_OUT),
            Frame(0.62f, y = 4.5f, r = 4f, ease = IN_OUT), Frame(0.82f, y = -1f, ease = IN_OUT), Frame(1f),
        ),
        shape = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.2f, sx = 1.12f, sy = 0.85f, ease = IN_OUT),
            Frame(0.42f, sx = 0.95f, sy = 1.06f, ease = IN_OUT), Frame(0.62f, sx = 1.07f, sy = 0.92f, ease = IN_OUT),
            Frame(0.82f, ease = IN_OUT), Frame(1f),
        ),
        gaze = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.2f, y = 7f, ease = IN_OUT), Frame(0.42f, y = -2f, ease = IN_OUT),
            Frame(0.62f, y = 4.5f, ease = IN_OUT), Frame(0.82f, ease = IN_OUT), Frame(1f),
        ),
    )

    val SHAKE = MotionSpec(
        durationMs = 720,
        move = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.1f, x = -11f, r = -11f, ease = IN_OUT), Frame(0.26f, x = 11f, r = 11f, ease = IN_OUT),
            Frame(0.42f, x = -9f, r = -9f, ease = IN_OUT), Frame(0.58f, x = 7f, r = 7f, ease = IN_OUT),
            Frame(0.74f, x = -4f, r = -4f, ease = IN_OUT), Frame(0.88f, x = 1.5f, r = 1.5f, ease = IN_OUT), Frame(1f),
        ),
        gaze = listOf(
            Frame(0f, ease = IN_OUT), Frame(0.1f, x = 4f, ease = IN_OUT), Frame(0.26f, x = -4f, ease = IN_OUT),
            Frame(0.42f, x = 3.5f, ease = IN_OUT), Frame(0.58f, x = -3f, ease = IN_OUT), Frame(0.74f, x = 1.5f, ease = IN_OUT), Frame(1f),
        ),
        eyes = listOf(
            Frame(0f, ease = OUT), Frame(0.08f, sx = 1.1f, sy = 0.4f), Frame(0.8f, sx = 1.1f, sy = 0.4f, ease = IN_OUT),
            Frame(0.94f), Frame(1f),
        ),
    )

    val APPEAR = MotionSpec(
        durationMs = 640,
        move = listOf(Frame(0f, y = 14f, ease = OUT), Frame(0.38f, y = -14f, ease = FALL), Frame(0.6f, ease = OUT), Frame(1f)),
        shape = listOf(
            Frame(0f, s = 0.4f, sx = 0.8f, sy = 1.25f, o = 0f, ease = OUT),
            Frame(0.24f, sx = 0.82f, sy = 1.22f, o = 1f, ease = IN_OUT),
            Frame(0.38f, sx = 1.02f, sy = 0.98f, o = 1f, ease = IN_OUT),
            Frame(0.6f, sx = 1.25f, sy = 0.78f, o = 1f, ease = OUT),
            Frame(0.76f, sx = 0.94f, sy = 1.07f, o = 1f, ease = IN_OUT),
            Frame(0.9f, sx = 1.03f, sy = 0.97f, o = 1f, ease = IN_OUT),
            Frame(1f, o = 1f),
        ),
        shadow = listOf(
            Frame(0f, s = 0.3f, o = 0f, ease = OUT), Frame(0.38f, s = 0.55f, o = 0.5f, ease = FALL),
            Frame(0.6f, s = 1.12f, o = 1f, ease = OUT), Frame(1f, s = 1f, o = 1f),
        ),
        lids = listOf(LidCue(0f, AtomFace.BLINK, 0, 470.0, 150)),
        reduced = MotionSpec(
            durationMs = 260,
            shape = listOf(Frame(0f, o = 0f, ease = OUT), Frame(1f, o = 1f)),
            shadow = listOf(Frame(0f, o = 0f, ease = OUT), Frame(1f, o = 1f)),
        ),
    )

    val CELEBRATE = MotionSpec(
        durationMs = celebrateJump.durationMs,
        move = celebrateJump.move,
        shape = celebrateJump.shape,
        gaze = celebrateJump.gaze,
        lids = listOf(LidCue(0.04f, AtomFace.HAPPY, 120, maxOf(200, celebrateJump.durationMs - 420).toDouble(), 160)),
        accent = AtomAccent.BURST,
    )

    private fun moodHop(height: Double, rise: Double, rest: Int, blinks: Boolean): MotionSpec {
        val jump = AtomPhysics.simulateJump(listOf(AtomPhysics.Hop(height)), rise = rise, crouch = 0.14)
        return MotionSpec(
            jump.durationMs, loop = true, restMs = rest, jitter = 0.1f,
            move = jump.move, shape = jump.shape, gaze = jump.gaze, blinks = blinks,
        )
    }

    val MOOD_BOB = moodHop(9.0, 0.16, 1100, blinks = true)
    val MOOD_BOUNCE = moodHop(15.0, 0.19, 200, blinks = false)
    val MOOD_DOZE = MotionSpec(
        durationMs = 4200,
        loop = true,
        jitter = 0.1f,
        move = listOf(Frame(0f, ease = SINE), Frame(0.5f, y = 0.8f, ease = SINE), Frame(1f)),
        shape = listOf(Frame(0f, ease = SINE), Frame(0.5f, sx = 1.07f, sy = 0.93f, ease = SINE), Frame(1f)),
    )

    fun mood(mood: AtomMood): MotionSpec = when (mood) {
        AtomMood.BOB -> MOOD_BOB
        AtomMood.BOUNCE -> MOOD_BOUNCE
        AtomMood.DOZE -> MOOD_DOZE
    }

    fun spec(motion: AtomMotion): MotionSpec = when (motion) {
        AtomMotion.IDLE -> IDLE
        AtomMotion.BOB -> MOOD_BOB
        AtomMotion.BOUNCE -> BOUNCE
        AtomMotion.DOZE -> MOOD_DOZE
        AtomMotion.TYPING -> TYPING
        AtomMotion.READING -> READING
        AtomMotion.LOOK_AROUND -> LOOK_AROUND
        AtomMotion.THINK -> THINK
        AtomMotion.NOD -> NOD
        AtomMotion.SHAKE -> SHAKE
        AtomMotion.CELEBRATE -> CELEBRATE
    }

    /** The spec that actually plays: the expression's mood in place of a plain idle; reduced variants. */
    fun resolve(motion: AtomMotion, reduced: Boolean, mood: AtomMood?): MotionSpec? {
        val spec = if (motion == AtomMotion.IDLE && mood != null) mood(mood) else spec(motion)
        return if (reduced) spec.reduced else spec
    }

    /** A one-shot that moves the body: it already IS the body's reaction to a new expression. */
    fun isBodyOneShot(spec: MotionSpec) = !spec.loop && (spec.move != null || spec.shape != null)

    /** What the body does the moment an expression arrives; starts and ends round. */
    class Reaction(val durationMs: Int, val frames: List<Frame>)

    private fun hop(hops: List<AtomPhysics.Hop>, rise: Double = 0.17): Reaction {
        val jump = AtomPhysics.simulateJump(hops, rise = rise, crouch = 0.16)
        return Reaction(jump.durationMs, jump.combined)
    }

    val REACTIONS: Map<AtomExpression, Reaction> by lazy {
        mapOf(
            AtomExpression.NEUTRAL to Reaction(
                420,
                listOf(Frame(0f, ease = OUT), Frame(0.3f, sx = 1.08f, sy = 0.92f, ease = IN_OUT), Frame(0.62f, sx = 0.97f, sy = 1.03f, ease = IN_OUT), Frame(1f)),
            ),
            AtomExpression.HAPPY to hop(listOf(AtomPhysics.Hop(14.0))),
            AtomExpression.EXCITED to hop(listOf(AtomPhysics.Hop(20.0), AtomPhysics.Hop(11.0)), 0.19),
            AtomExpression.LOVE to hop(listOf(AtomPhysics.Hop(10.0, -8.0)), 0.16),
            AtomExpression.SURPRISED to Reaction(
                540,
                listOf(
                    Frame(0f, ease = OUT), Frame(0.14f, y = -3f, sx = 0.84f, sy = 1.2f, ease = OUT), Frame(0.34f, y = -6f, ease = FALL),
                    Frame(0.55f, sx = 1.12f, sy = 0.88f, ease = OUT), Frame(0.76f, sx = 0.97f, sy = 1.03f, ease = IN_OUT), Frame(1f),
                ),
            ),
            AtomExpression.SLEEPY to Reaction(
                900,
                listOf(Frame(0f, ease = IN_OUT), Frame(0.5f, y = 0.5f, sx = 1.12f, sy = 0.88f, ease = IN_OUT), Frame(0.8f, sx = 0.98f, sy = 1.02f, ease = IN_OUT), Frame(1f)),
            ),
            AtomExpression.SQUINT to Reaction(
                480,
                listOf(
                    Frame(0f, ease = OUT), Frame(0.28f, sx = 1.18f, sy = 0.82f, ease = IN_OUT), Frame(0.6f, sx = 0.95f, sy = 1.05f, ease = IN_OUT),
                    Frame(0.82f, sx = 1.02f, sy = 0.98f, ease = IN_OUT), Frame(1f),
                ),
            ),
            AtomExpression.ERROR to Reaction(
                620,
                listOf(
                    Frame(0f, ease = OUT), Frame(0.12f, x = -4f, r = -4f, sx = 1.16f, sy = 0.84f, ease = IN_OUT),
                    Frame(0.28f, x = 4f, r = 4f, sx = 1.05f, sy = 0.95f, ease = IN_OUT), Frame(0.44f, x = -3f, r = -3f, ease = IN_OUT),
                    Frame(0.6f, x = 1.5f, r = 1.5f, ease = IN_OUT), Frame(0.8f, ease = IN_OUT), Frame(1f),
                ),
            ),
            AtomExpression.CURIOUS to Reaction(
                480,
                listOf(
                    Frame(0f, ease = OUT), Frame(0.3f, y = -3f, sx = 0.92f, sy = 1.1f, ease = IN_OUT), Frame(0.6f, sx = 1.04f, sy = 0.96f, ease = IN_OUT),
                    Frame(0.8f, sx = 0.99f, sy = 1.01f, ease = IN_OUT), Frame(1f),
                ),
            ),
            AtomExpression.THINKING to Reaction(
                520,
                listOf(Frame(0f, ease = IN_OUT), Frame(0.35f, sx = 1.06f, sy = 0.94f, ease = IN_OUT), Frame(0.7f, sx = 0.98f, sy = 1.02f, ease = IN_OUT), Frame(1f)),
            ),
            AtomExpression.CONFUSED to Reaction(
                700,
                listOf(Frame(0f, ease = OUT), Frame(0.2f, r = -7f, sx = 1.04f, sy = 0.96f, ease = IN_OUT), Frame(0.45f, r = 6f, ease = IN_OUT), Frame(0.7f, r = -2f, ease = IN_OUT), Frame(1f)),
            ),
        )
    }
}
