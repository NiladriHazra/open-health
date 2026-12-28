package dev.watchtracker.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import dev.watchtracker.notify.AlertNotifier
import dev.watchtracker.ui.components.QuickFoodAction

internal const val MEAL_ACTION_HEIGHT = 48
private const val MEAL_WIDGET_COMPONENT = "dev.watchtracker.widget.MealShortcut"

// Only the app's non-exported alias can open a photo, camera or barcode picker.
internal fun mealShortcut(component: String?, target: String): QuickFoodAction? {
    if (component != MEAL_WIDGET_COMPONENT) return null
    return QuickFoodAction.entries.firstOrNull { target == "FOOD_${it.name}" }
}

private fun mealIntent(context: Context, target: String) = actionStartActivity(
    Intent().setClassName(context, MEAL_WIDGET_COMPONENT)
        .setAction("dev.watchtracker.widget.OPEN_$target")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(AlertNotifier.EXTRA_OPEN, target),
)

/** Every shortcut opens its editor. A tap never submits a meal, takes a photo or sends a request. */
internal enum class MealWidgetAction(val label: String) {
    IMPORT("Choose a meal photo"), CAPTURE("Open meal camera"), SCAN("Scan a food barcode"),
    DESCRIBE("Describe food"), SEARCH("Search food");

    val target: String get() = "FOOD_$name"

    fun draw(canvas: Canvas, x: Float, y: Float, ink: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        canvas.save()
        canvas.translate(x - 12f, y - 12f)
        when (this) {
            IMPORT -> {
                canvas.drawRoundRect(3f, 4f, 21f, 20f, 3f, 3f, p)
                canvas.drawCircle(8f, 9f, 1.5f, p)
                canvas.drawPath(Path().apply {
                    moveTo(4f, 17f); lineTo(9f, 13f); lineTo(12f, 15f); lineTo(16f, 11f); lineTo(21f, 16f)
                }, p)
            }
            CAPTURE -> {
                canvas.drawRoundRect(2.5f, 7f, 21.5f, 20f, 2.5f, 2.5f, p)
                canvas.drawPath(Path().apply {
                    moveTo(7f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(17f, 7f)
                }, p)
                canvas.drawCircle(12f, 13.5f, 3.8f, p)
            }
            SCAN -> {
                repeat(4) {
                    canvas.drawPath(Path().apply { moveTo(3f, 7f); lineTo(3f, 3f); lineTo(7f, 3f) }, p)
                    canvas.rotate(90f, 12f, 12f)
                }
                for (i in listOf(7, 10, 14, 17)) canvas.drawLine(i.toFloat(), 8f, i.toFloat(), 16f, p)
            }
            DESCRIBE -> {
                canvas.drawPath(Path().apply {
                    moveTo(4f, 20f); lineTo(5f, 15f); lineTo(16f, 4f); lineTo(20f, 8f)
                    lineTo(9f, 19f); close()
                }, p)
                canvas.drawLine(13f, 7f, 17f, 11f, p)
                canvas.drawLine(14f, 20f, 21f, 20f, p)
            }
            SEARCH -> {
                canvas.drawCircle(10.5f, 10.5f, 6.5f, p)
                canvas.drawLine(15.5f, 15.5f, 21f, 21f, p)
            }
        }
        canvas.restore()
    }
}

internal fun hasMealActions(width: Float, height: Float) =
    width >= MEAL_ACTION_HEIGHT * MealWidgetAction.entries.size && height >= 140f

@Composable
internal fun MealWidgetActions(context: Context, ink: Int) {
    Row(GlanceModifier.fillMaxWidth().height(MEAL_ACTION_HEIGHT.dp)) {
        MealWidgetAction.entries.forEach { action ->
            // Put actual icons in the five separate launcher targets so RTL mirrors both together.
            val image = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            canvas.scale(3f, 3f)
            action.draw(canvas, 24f, 24f, ink)
            Image(ImageProvider(image), action.label,
                GlanceModifier.defaultWeight().fillMaxHeight().clickable(mealIntent(context, action.target)))
        }
    }
}
