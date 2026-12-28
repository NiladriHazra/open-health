package dev.watchtracker.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The one share symbol in the app: an open box with an arrow rising out of it, as on iOS. */
internal val ShareGlyph: ImageVector by lazy {
    ImageVector.Builder("Share", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(8.6f, 9f); lineTo(7f, 9f)
            curveTo(5.6f, 9f, 4.75f, 9.85f, 4.75f, 11.25f)
            lineTo(4.75f, 18.75f)
            curveTo(4.75f, 20.15f, 5.6f, 21f, 7f, 21f)
            lineTo(17f, 21f)
            curveTo(18.4f, 21f, 19.25f, 20.15f, 19.25f, 18.75f)
            lineTo(19.25f, 11.25f)
            curveTo(19.25f, 9.85f, 18.4f, 9f, 17f, 9f)
            lineTo(15.4f, 9f)
            moveTo(12f, 14.6f); lineTo(12f, 2.9f)
            moveTo(8.4f, 6.3f); lineTo(12f, 2.75f); lineTo(15.6f, 6.3f)
        }
    }.build()
}
