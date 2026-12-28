package dev.watchtracker

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.watchtracker.ui.components.AtomLaunchScene
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Sample production drawing code at fixed times, independently of emulator frame drops. */
internal suspend fun Context.renderLaunchFrames(dark: Boolean) = withContext(Dispatchers.Default) {
    val folder = File(requireNotNull(getExternalFilesDir(null)), if (dark) "launch-dark" else "launch-light")
    folder.mkdirs()
    val scene = AtomLaunchScene(resources, dark)
    val bitmap = Bitmap.createBitmap(720, 1600, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap.asImageBitmap())
    val scope = CanvasDrawScope()
    val size = Size(bitmap.width.toFloat(), bitmap.height.toFloat())
    val density = Density(1.75f)
    for (frame in 0..AtomLaunchScene.DURATION * 30 / 1000) {
        ensureActive()
        scope.draw(density, LayoutDirection.Ltr, canvas, size) {
            with(scene) { drawFrame(frame * 1000f / 30) }
        }
        File(folder, "frame-${frame.toString().padStart(2, '0')}.jpg").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it))
        }
    }
}
