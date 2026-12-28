package dev.watchtracker.ui.workout

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import dev.watchtracker.ui.components.PairAction
import dev.watchtracker.ui.components.ShareGlyph
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.watchtracker.domain.workout.CardioType
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.StrengthSession
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Only the preview's title, timestamp and summary metrics leave the app. */
internal data class WorkoutCard(val title: String, val start: Instant, val values: List<Pair<String, String>>,
    val activity: CardioType = CardioType.OTHER,
)

internal fun CardioSession.shareCard(unit: DistanceUnit = DistanceUnit.KM) = WorkoutCard(title, start, listOfNotNull(
    "Duration" to clock(duration),
    calories?.let { "Energy" to "${it.toInt()} kcal" } ?: totalDistanceM.takeIf { it > 0 }?.let { "Distance" to unit.formatKm(it / 1000) },
    avgHr?.let { "Avg. pulse" to "$it bpm" },
), activity = type)

internal fun StrengthSession.shareCard() = WorkoutCard(name, start, listOfNotNull(
    activeDuration?.let { "Duration" to clock(it) },
    "Sets" to workSets.size.toString(),
    "Volume" to tonnage(volumeKg),
))

private fun WorkoutCard.bitmap(dark: Boolean, icon: Painter): Bitmap {
    val bitmap = Bitmap.createBitmap(1080, 690, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val primary = if (dark) 0xfff7f8fa.toInt() else 0xff181a20.toInt()
    val secondary = if (dark) 0xffbdc6d5.toInt() else 0xff585f70.toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    paint.shader = LinearGradient(0f, 0f, 1080f, 690f,
        if (dark) 0xff212b39.toInt() else 0xffe5efff.toInt(),
        if (dark) 0xff14151a.toInt() else 0xffffffff.toInt(), Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader = null
    fun label(value: String, x: Float, y: Float, size: Float, width: Float, strong: Boolean = false) {
        paint.color = if (strong) primary else secondary
        paint.typeface = if (strong) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize = size
        while (paint.measureText(value) > width && paint.textSize > 30f) paint.textSize -= 1f
        val count = paint.breakText(value, true, width, null)
        val text = if (count < value.length) value.take((count - 2).coerceAtLeast(0)) + "…" else value
        canvas.drawText(text, x, y, paint)
    }
    paint.color = if (dark) 0xff33435c.toInt() else 0xffffffff.toInt()
    canvas.drawRoundRect(476f, 38f, 604f, 166f, 38f, 38f, paint)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(canvas), Size(1080f, 690f)) {
        translate(495f, 57f) {
            with(icon) { draw(Size(90f, 90f), colorFilter = ColorFilter.tint(Color(primary))) }
        }
    }
    label("Open Health", 540f, 219f, 36f, 900f)
    label(title, 540f, 318f, 70f, 970f, true)
    label(DateTimeFormatter.ofPattern("d MMMM yyyy · HH:mm").format(start.atZone(ZoneId.systemDefault())), 540f, 387f, 40f, 980f)
    paint.strokeWidth = 2f
    paint.color = 0x357f8393
    canvas.drawLine(64f, 448f, 1016f, 448f, paint)
    val width = 1000f / values.size
    values.forEachIndexed { i, (metric, value) ->
        val x = 40f + width * (i + .5f)
        label(value, x, 551f, 56f, width - 18f, true)
        label(metric, x, 612f, 38f, width - 18f)
    }
    return bitmap
}

internal fun imageUri(context: Context, image: Bitmap): android.net.Uri {
    val dir = File(context.cacheDir, "workout-shares").apply { mkdirs() }
    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach { it.delete() }
    val target = File.createTempFile("activity-", ".png", dir)
    target.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    return FileProvider.getUriForFile(context, "${context.packageName}.workout", target)
}

internal fun imageIntent(context: Context, image: Bitmap, title: String = "Share workout"): Intent {
    val uri = imageUri(context, image)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, title, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return Intent.createChooser(intent, title)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutShare(card: WorkoutCard) {
    var visible by remember { mutableStateOf(false) }
    PairAction("Share workout", { visible = true }) { Icon(ShareGlyph, null, Modifier.size(23.dp), tint = Palette.textPrimary) }
    if (visible) WorkoutShareSheet(card) { visible = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutShareSheet(card: WorkoutCard, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = Palette.isDark
    val icon = rememberVectorPainter(card.activity.icon())
    val image = remember(card, dark, icon) { card.bitmap(dark, icon) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Share your workout", style = MaterialTheme.typography.headlineSmall, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text("Only this image is shared.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            Spacer(Modifier.height(24.dp))
            Image(image.asImageBitmap(), card.title + ". " + card.values.joinToString { "${it.first} ${it.second}" },
                Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)))
            Spacer(Modifier.height(24.dp))
            if (error) Text("Couldn’t open the share sheet. Try again.", color = Palette.critical)
            BigButton("Share", {
                busy = true
                scope.launch {
                    try {
                        val intent = withContext(Dispatchers.IO) { imageIntent(context, image) }
                        context.startActivity(intent)
                        dismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = true
                    } finally {
                        busy = false
                    }
                }
            }, enabled = !busy)
        }
    }
}
