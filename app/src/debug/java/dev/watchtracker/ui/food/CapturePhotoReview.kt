package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.LinearGradient
import android.graphics.Shader
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.theme.Palette

/** A locally drawn place setting. Does not request camera access, select files or call an estimator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CapturePhotoReview(close: () -> Unit) {
    val context = LocalContext.current
    val sample = remember(context) {
        val tile = Bitmap.createBitmap(720, 960, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(tile)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 720f, 960f,
                0xFF395864.toInt(), 0xFF172D35.toInt(), Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0x0AFFFFFF
            for (i in 0..720 step 6) canvas.drawLine(i.toFloat(), 0f, i.toFloat(), 960f, paint)
            for (i in 0..960 step 5) canvas.drawLine(0f, i.toFloat(), 720f, i.toFloat(), paint)
            fun plate(x: Float, y: Float, r: Float) {
                paint.color = 0x33000000
                canvas.drawCircle(x + 9f, y + 19f, r, paint)
                paint.color = 0xFFF3E6D6.toInt()
                canvas.drawCircle(x, y, r, paint)
                paint.color = 0xFFE2D4C4.toInt()
                canvas.drawCircle(x, y, r * .90f, paint)
                paint.color = 0xFFFFF6E5.toInt()
                canvas.drawCircle(x, y, r * .88f, paint)
            }
            fun art(resource: Int, x: Int, y: Int, size: Int) {
                context.getDrawable(resource)?.apply {
                    setBounds(x, y, x + size, y + size)
                    draw(canvas)
                }
            }
            plate(348f, 430f, 312f)
            art(R.drawable.food_art_avocado_toast, 101, 172, 500)
            plate(617f, 853f, 155f)
            art(R.drawable.food_art_cookies, 492, 730, 250)
            art(R.drawable.food_art_avocado, -65, 728, 251)
            CoachAttachment("Sample", listOf(jpeg(tile)), false)
        } finally { tile.recycle() }
    }
    var view by remember { mutableStateOf(true) }
    if (view) {
        MealPhotoViewer(sample.pages, 0, busy = false, issue = null, importPhoto = null, retake = null,
            describe = { view = false }, close = { view = false })
    } else {
        OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
            sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
            Text("Offline preview · Nothing sent", Modifier.padding(horizontal = 20.dp), color = Palette.textSecondary)
            DescribeInput(Capture.Words("", photos = sample), emptyList(), Meal.BREAKFAST, {},
                allowPicker = false) { _, _ -> close() }
        }
    }
}
