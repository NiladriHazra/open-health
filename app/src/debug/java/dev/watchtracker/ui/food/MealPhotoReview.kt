package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.food.Meal
import dev.watchtracker.ui.theme.Palette

/** Synthetic tiles for offline removal and draft review. Never submits to the gateway. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MealPhotoReview(close: () -> Unit) {
    val sample = remember {
        val pages = listOf("🥑", "🍞", "🍪").map { food ->
            val tile = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            try {
                Canvas(tile).apply {
                    drawColor(0xFFF7EEE2.toInt())
                    drawText(food, 128f, 186f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textAlign = Paint.Align.CENTER
                        textSize = 164f
                    })
                }
                jpeg(tile)
            } finally { tile.recycle() }
        }
        Capture.Words("Avocado toast with cookies", submit = false, photos = CoachAttachment("Sample", pages, false))
    }
    var count by remember { mutableStateOf<Int?>(null) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Text("Offline preview", Modifier.padding(horizontal = 20.dp), color = Palette.textSecondary)
        if (count == null) DescribeInput(sample, emptyList(), Meal.BREAKFAST, {}) { _, photos ->
            count = photos?.pages?.size ?: 0
        } else Text("$count photos selected · Nothing sent", Modifier.padding(20.dp), color = Palette.textPrimary)
    }
}
