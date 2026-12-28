package dev.watchtracker.ui.atom

import android.provider.Settings
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.coroutines.delay

/** Fires one-shot reactions (nod, shake, celebrate, bounce) imperatively, e.g. when a reply lands. */
@Stable
class AtomController {
    internal var engine: AtomEngine? = null

    fun react(motion: AtomMotion) {
        engine?.requestReact(motion)
    }
}

@Composable
fun rememberAtomController(): AtomController = remember { AtomController() }

/**
 * Atom: a soft matte ball with two expressive eyes. One body colour derives every shade; the eyes
 * morph between any two expressions; motion is layered (lean, reaction, move, squash, gaze) and
 * pivots where the ball meets the ground. Motion and accents may overflow [size].
 */
@Composable
fun Atom(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    color: AtomColor = AtomColor.SKY,
    expression: AtomExpression = AtomExpression.NEUTRAL,
    motion: AtomMotion = AtomMotion.IDLE,
    appear: Boolean = true,
    blink: Boolean = true,
    shadow: Boolean = false,
    controller: AtomController? = null,
    animated: Boolean = true,
) {
    val context = LocalContext.current
    val reduced = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val engine = remember { AtomEngine(expression, Random.nextInt()) }
    val renderer = remember(color) { AtomRenderer(AtomColors.palette(color), Random.nextInt(0, 0xFFFFFF)) }
    val frame = remember { mutableLongStateOf(0L) }

    SideEffect {
        engine.configure(size.value, reduced, blink)
        if (engine.started) {
            engine.setExpression(expression)
            engine.setMotion(motion)
        } else {
            engine.prime(expression, motion)
        }
        controller?.engine = engine
    }

    // Restarts, and so wakes a resting atom, whenever its mood or motion changes.
    LaunchedEffect(engine, animated, reduced, expression, motion, controller) {
        if (!animated || reduced) return@LaunchedEffect
        val rests = controller == null && motion != AtomMotion.TYPING && motion != AtomMotion.READING && motion != AtomMotion.THINK
        play(engine, frame, appear, if (rests) if (motion == AtomMotion.IDLE) IdleMs else AmbientMs else Double.POSITIVE_INFINITY)
        // A still atom costs nothing. Without this, one in the dock redraws the whole screen on every frame.
        while (true) {
            delay(Random.nextLong(3_500, 7_500))
            if (blink) engine.blinkNow()
            play(engine, frame, appear, BlinkMs)
        }
    }

    Spacer(
        modifier
            .size(size)
            .graphicsLayer()
            .drawBehind {
                val nanos = frame.longValue
                if (!engine.started) {
                    if (appear && animated && !reduced) return@drawBehind
                } else {
                    engine.update(nanos / 1e6)
                }
                with(renderer) { drawAtom(engine, size.value, shadow) }
            },
    )
}

/** An atom whose expression and motion follow an app or conversation [state]. */
@Composable
fun Atom(state: AtomState, modifier: Modifier = Modifier, size: Dp = 48.dp, color: AtomColor = AtomColor.SKY) {
    Atom(modifier = modifier, size = size, color = color, expression = state.expression, motion = state.motion)
}

private const val IdleMs = 4_000.0
private const val AmbientMs = 9_000.0
private const val BlinkMs = 520.0

/** Runs the engine for [ms]. Its clock stands still between plays, so a resting pose resumes where it stopped. */
private suspend fun play(engine: AtomEngine, frame: MutableLongState, appear: Boolean, ms: Double) {
    var first = 0L
    val from = frame.longValue
    while (true) {
        val done = withFrameNanos { nanos ->
            if (first == 0L) first = nanos
            val time = from + (nanos - first)
            if (!engine.started) engine.start(time / 1e6, appear)
            // 60 frames a second is plenty for a face, even on a 120 Hz screen.
            if (time - frame.longValue >= 15_000_000L) frame.longValue = time
            (nanos - first) / 1e6 >= ms
        }
        if (done) return
    }
}

internal val PIVOT = Offset(50f, 95f)
