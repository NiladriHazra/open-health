package dev.watchtracker.ui.atom

/** What the face says. Mostly the eyes; the body only ever leans. */
enum class AtomExpression {
    NEUTRAL, HAPPY, EXCITED, CURIOUS, THINKING, SURPRISED, CONFUSED, SLEEPY, SQUINT, LOVE, ERROR,
    /** One eye closed in a smile. */
    WINK,
    /** Narrowed, slanted eyes: locked in on a task. */
    FOCUSED,
    /** Lids half down, glancing aside, pleased with itself. */
    SMUG,
    /** Soft eyes looking down, a small heart. */
    SHY,
    /** Droopy eyes sloping outward. */
    SAD,
    /** Wide eyes sloping inward, leaning back. */
    WORRIED,
    /** Both eyes looking to the side, as if at a friend. */
    GLANCE,
    /** Soft, half-closed and calm. */
    DREAMY,
}

/** Small marks that float off the head. */
internal enum class AtomAccent { HEART, SPARK, BURST, QUESTION, ERROR, SLEEP }

/** How an expression idles when it wants more than a breath. */
internal enum class AtomMood { BOB, BOUNCE, DOZE }

/**
 * Eye shapes in the LEFT eye's local frame: +x toward the middle of the face, +y down, viewBox
 * units. The right eye is the mirror image.
 */
internal sealed interface EyeShape {
    /** Half width and half height; [egg] > 0 makes the lower half fuller. */
    data class Oval(val w: Double, val h: Double, val egg: Double = 0.0) : EyeShape

    /** A closed lid: [span] is half the distance between the round ends, [rise] bends it up. */
    data class Arc(val span: Double, val rise: Double, val thick: Double) : EyeShape

    /** Squeezed shut; [pointIn] points at the nose (the > < feeling). */
    data class Chevron(val span: Double, val open: Double, val thick: Double, val pointIn: Boolean) : EyeShape
}

/** A shape placed relative to the eye's home; [rotate] is mirrored for the right eye. */
internal data class EyeState(
    val shape: EyeShape,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val rotate: Double = 0.0,
    val scale: Double = 1.0,
)

internal data class ExpressionPreset(
    val left: EyeState,
    val right: EyeState,
    /** Resting lean in degrees. */
    val lean: Double = 0.0,
    val accent: AtomAccent? = null,
    /** Closed-eye expressions skip blinking. */
    val blinks: Boolean = false,
    /** Replaces the plain idle breath while this expression holds. */
    val mood: AtomMood? = null,
)

/** Body geometry and named eye poses, in a 100-unit viewBox. */
internal object AtomFace {
    const val CX = 50f
    const val CY = 51f
    const val RX = 47f
    const val RY = 44f
    const val GROUND_Y = 95f

    /** The light comes from the upper right. */
    const val LIGHT_SIDE = 1f
    val LEFT_HOME = 36.0 to 47.0
    val RIGHT_HOME = 64.0 to 47.0

    private val openShape = EyeShape.Oval(10.0, 18.2, 0.07)

    val OPEN = EyeState(openShape)
    val SOFT = EyeState(EyeShape.Oval(9.9, 14.2, 0.1), y = 2.6)
    val WIDE = EyeState(EyeShape.Oval(11.2, 20.4, 0.05), y = -1.4)
    val HAPPY = EyeState(EyeShape.Arc(9.8, 6.8, 5.6), y = 0.5)
    val SQUINT_IN = EyeState(EyeShape.Chevron(6.8, 8.2, 6.0, pointIn = true), y = 1.0)
    val SQUINT_OUT = EyeState(EyeShape.Chevron(6.8, 8.2, 6.0, pointIn = false), y = 1.0)
    val BLINK = EyeState(EyeShape.Arc(9.8, -1.4, 4.8), y = 5.0)
    val SLEEPY = EyeState(EyeShape.Arc(9.4, -5.2, 5.0), y = 6.0)

    val ALL_POSES = listOf(OPEN, SOFT, WIDE, HAPPY, SQUINT_IN, SQUINT_OUT, BLINK, SLEEPY)

    private fun both(pose: EyeState) = pose to pose

    private fun preset(
        eyes: Pair<EyeState, EyeState>,
        lean: Double = 0.0,
        accent: AtomAccent? = null,
        blinks: Boolean = false,
        mood: AtomMood? = null,
    ) = ExpressionPreset(eyes.first, eyes.second, lean, accent, blinks, mood)

    val EXPRESSIONS: Map<AtomExpression, ExpressionPreset> = mapOf(
        AtomExpression.NEUTRAL to preset(both(OPEN), blinks = true),
        AtomExpression.HAPPY to preset(both(HAPPY), mood = AtomMood.BOB),
        AtomExpression.EXCITED to preset(
            both(EyeState(EyeShape.Arc(8.8, 9.2, 5.8), scale = 1.08)),
            mood = AtomMood.BOUNCE,
            accent = AtomAccent.SPARK,
        ),
        AtomExpression.CURIOUS to preset(
            EyeState(openShape, x = 6.0, y = -1.6, scale = 0.94) to EyeState(openShape, x = 6.0, y = -2.2, scale = 1.08),
            lean = 11.0,
            blinks = true,
        ),
        AtomExpression.THINKING to preset(
            EyeState(EyeShape.Oval(9.8, 11.6, -0.06), x = -5.0, y = -4.6) to EyeState(openShape, x = -5.0, y = -6.5),
            lean = -9.0,
            blinks = true,
        ),
        AtomExpression.SURPRISED to preset(both(WIDE), blinks = true),
        AtomExpression.CONFUSED to preset(
            EyeState(EyeShape.Oval(8.8, 14.4, 0.08), y = 2.2, rotate = -6.0) to WIDE.copy(y = -2.4, rotate = 6.0),
            lean = -13.0,
            accent = AtomAccent.QUESTION,
            blinks = true,
        ),
        AtomExpression.SLEEPY to preset(both(SLEEPY), mood = AtomMood.DOZE, accent = AtomAccent.SLEEP),
        AtomExpression.SQUINT to preset(both(SQUINT_IN)),
        AtomExpression.LOVE to preset(
            both(EyeState(EyeShape.Arc(9.4, 7.8, 5.8), scale = 1.03)),
            mood = AtomMood.BOB,
            accent = AtomAccent.HEART,
        ),
        AtomExpression.WINK to preset(HAPPY.copy(scale = 1.04) to OPEN.copy(y = -0.8), lean = 5.0, mood = AtomMood.BOB),
        AtomExpression.FOCUSED to preset(
            both(EyeState(EyeShape.Oval(9.6, 10.4, 0.0), y = 2.0, rotate = 10.0)),
            lean = 3.0,
            blinks = true,
        ),
        AtomExpression.SMUG to preset(
            both(EyeState(EyeShape.Oval(9.4, 8.6, -0.2), x = 4.5, y = 3.6)),
            lean = 7.0,
            blinks = true,
        ),
        AtomExpression.SHY to preset(
            both(EyeState(EyeShape.Oval(8.6, 12.0, 0.1), x = -2.0, y = 5.2, scale = 0.94)),
            lean = -6.0,
            accent = AtomAccent.HEART,
            blinks = true,
        ),
        AtomExpression.SAD to preset(
            both(EyeState(EyeShape.Oval(9.2, 12.6, 0.12), y = 4.2, rotate = -12.0)),
            lean = -4.0,
            blinks = true,
        ),
        AtomExpression.WORRIED to preset(
            both(EyeState(EyeShape.Oval(10.4, 17.0, 0.04), y = -0.6, rotate = 9.0)),
            lean = -7.0,
            blinks = true,
        ),
        AtomExpression.GLANCE to preset(both(EyeState(openShape, x = 7.0, y = -0.6)), lean = 6.0, blinks = true),
        AtomExpression.DREAMY to preset(both(EyeState(EyeShape.Arc(9.0, 2.6, 5.0), y = 3.0)), mood = AtomMood.BOB),
        AtomExpression.ERROR to preset(
            both(EyeState(EyeShape.Chevron(5.6, 6.0, 5.2, pointIn = true), y = 2.4, rotate = 9.0)),
            accent = AtomAccent.ERROR,
        ),
    )

    fun preset(expression: AtomExpression): ExpressionPreset = EXPRESSIONS.getValue(expression)

    /** A pose borrowed for a moment (a blink, a squint) keeps the eye's own offset. */
    fun overlay(base: EyeState, pose: EyeState) = base.copy(shape = pose.shape, x = base.x + pose.x, y = base.y + pose.y)

    /** Closed lids drawn at 1px vanish, so below 48dp they thicken a little. */
    fun lidBoost(sizeDp: Float): Double =
        if (sizeDp >= 48f) 1.0 else 1 + ((48 - maxOf(16f, sizeDp)) / 48.0) * 0.55
}
