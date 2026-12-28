package dev.watchtracker.ui.components

import android.app.Activity
import android.content.res.Resources
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.ui.atom.*
import kotlin.math.roundToInt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The system icon is also Atom. Let the first app frame replace it before the jump.
internal fun Activity.handoffAtomSplash(): () -> Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return { true }
    var released = false
    splashScreen.setOnExitAnimationListener {
        it.remove()
        released = true
    }
    return { released }
}

@Composable
fun SplashIntro(onShowApp: () -> Unit, onDone: () -> Unit, dark: Boolean, launchReady: () -> Boolean) {
    val resources = LocalContext.current.resources
    val reduced = !android.animation.ValueAnimator.areAnimatorsEnabled()
    val scene = remember(resources, dark, reduced) { if (reduced) null else AtomLaunchScene(resources, dark) }
    val time = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    val show = rememberUpdatedState(onShowApp)
    val finish = rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        if (scene == null) {
            show.value()
            finish.value()
            return@LaunchedEffect
        }
        // Some warm launches have no system splash and never deliver an exit callback.
        // Bound the wait in frames so a slow first draw cannot consume the jump.
        for (frame in 1..6) {
            withFrameNanos { }
            if (launchReady()) break
        }
        time.animateTo(AtomLaunchScene.DURATION.toFloat(), tween(AtomLaunchScene.DURATION, easing = LinearEasing))
        show.value()
        withFrameNanos { }
        fade.animateTo(1f, tween(180))
        finish.value()
    }
    if (scene == null) return
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - fade.value },
        contentDescription = stringResource(R.string.app_name)) {
        with(scene) { drawFrame(time.value) }
    }
}

internal class AtomLaunchScene(resources: Resources, private val dark: Boolean) {
    companion object {
        const val DURATION = 900
    }

    private val sky = ImageBitmap.imageResource(resources,
        if (dark) R.drawable.bg_sky_night else R.drawable.bg_sky_morning)
    private val surface = Color(resources.getColor(R.color.launch_surface, null))
    private val veil = Brush.verticalGradient(
        0f to if (dark) Color(0xB50C1A37) else Color(0x144F86E8),
        .4f to if (dark) Color(0x8D142449) else Color(0x0C659DFA),
        .89f to if (dark) Color(0xFF0F0F0F) else Color(0xFFF7F7FC))
    private val engine = AtomEngine(AtomExpression.HAPPY, 17).apply {
        configure(134f, reduced = false, blink = false)
        prime(AtomExpression.HAPPY, AtomMotion.NOD)
        start(0.0, appear = false)
    }
    private val artist = AtomRenderer(AtomColors.palette(AtomColor.SKY), 17)

    fun DrawScope.drawFrame(ms: Float) {
        engine.update(ms.toDouble())
        val unit = minOf(1.dp.toPx(), size.height / 440f, size.width / 250f)
        val reveal = smooth(ms / 480f)
        val lift = smooth((ms - 80f) / 450f)
        if (reveal > 0f) {
            val w = maxOf(size.width, size.height * sky.width / sky.height).roundToInt()
            val h = (w.toFloat() * sky.height / sky.width).roundToInt()
            drawImage(sky, dstOffset = IntOffset(((size.width - w) / 2).roundToInt(),
                ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w, h))
            drawRect(veil)
        }
        if (reveal < 1f) drawRect(surface, alpha = 1f - reveal)

        // Grow out of the Android icon into the dial on the first welcome page.
        val axis = center.y - (3.5f + 105f * lift) * unit
        val radius = (74f + 27f * lift) * unit
        if (ms > 160f) {
            inset(center.x - radius, axis - radius, center.x - radius, size.height - axis - radius) {
                drawWelcomeDial(((ms - 160f) / 660f).coerceIn(0f, 1f))
            }
        }
        val half = (46.5f + 20.5f * lift) * unit
        inset(center.x - half, axis - half, center.x - half, size.height - axis - half) {
            with(artist) { drawAtom(engine, half * 2f / density, shadow = true) }
        }
    }

    private fun smooth(fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

// The last launch frame and first tour page use the same watch face.
internal fun DrawScope.drawWelcomeDial(progress: Float = 1f) {
    val radius = size.minDimension / 2f
    val shine = Brush.linearGradient(listOf(Color.White.copy(.85f), Color.White.copy(.06f), Color.White.copy(.65f)))
    drawCircle(shine, radius - 1.dp.toPx(), alpha = progress, style = Stroke(1.dp.toPx()))
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(.1f), Color.White.copy(.36f))), radius * .85f, alpha = progress)
    drawCircle(shine, radius * .85f, alpha = progress, style = Stroke(1.4.dp.toPx()))
    repeat(60) { i ->
        val age = progress * 68f - i
        if (age <= 0f) return@repeat
        val a = i * PI / 30
        val vector = Offset(sin(a).toFloat(), -cos(a).toFloat())
        val major = i % 5 == 0
        val peak = (1f - kotlin.math.abs(age - 2f) / 6f).coerceIn(0f, 1f)
        val alpha = (if (major) .94f else .5f) * age.coerceAtMost(1f)
        val tint = lerp(Color.White.copy(alpha), Color(0xFF4796F7).copy(age.coerceAtMost(1f)), peak)
        drawLine(tint, center + vector * (radius * (.91f - .035f * peak)),
            center + vector * (radius * if (major) .97f else .94f), (1.25f + peak).dp.toPx(), cap = StrokeCap.Round)
    }
}
