package dev.watchtracker.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import java.time.LocalDate

internal const val medicationSample = """Morning and evening entries were signed.

Medicines:
• Sample tablet A: 1 tablet at 08:00
• Sample capsule B: 1 capsule at 20:00

Notes:
Both entries were checked at handover."""

/** A two-page synthetic document, created in memory. No system picker or stored documents. */
internal fun recordSamplePages(medication: Boolean): List<ByteArray> = List(2) { index ->
    val image = Bitmap.createBitmap(800, 1000, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(image)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun line(text: String, y: Int, size: Int, bold: Boolean = false, tint: Int = 0xff25334b.toInt()) {
            paint.textSize = size.toFloat()
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.color = tint
            canvas.drawText(text, 56f, y.toFloat(), paint)
        }
        line("SAMPLE  /  HEALTH RECORD", 90, 24, true, 0xff386395.toInt())
        line(if (medication) "Medication administration" else "Chest X-ray", 169, 42, true)
        line("Report date     ${recDate.format(LocalDate.now().minusDays(4))}", 238, 30)
        canvas.drawRect(56f, 286f, 744f, 288f, paint)
        val body = if (medication) {
            if (index == 0) medicationSample.substringBefore("\n\nNotes:") else "Notes:\nBoth entries were checked at handover."
        } else {
            if (index == 0) "Study details\n\nFrontal and side views of the chest."
            else "Report notes\n\nNo written interpretation is included."
        }
        body.lines().forEachIndexed { i, text -> line(text, 370 + 58 * i, 29, i == 0 || text.endsWith(':')) }
        line("SYNTHETIC DOCUMENT                                  ${index + 1} / 2", 919, 23)
        ByteArrayOutputStream().use { output ->
            check(image.compress(Bitmap.CompressFormat.JPEG, 90, output))
            output.toByteArray()
        }
    } finally {
        image.recycle()
    }
}
