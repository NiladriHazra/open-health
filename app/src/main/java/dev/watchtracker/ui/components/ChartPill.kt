package dev.watchtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "Avg." in a lighter weight, the value bold, both white, for [drawChartPill]. */
fun avgLabel(value: String): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(color = Color.White.copy(alpha = 0.82f), fontWeight = FontWeight.Medium)) { append("Avg. ") }
    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(value) }
}

/** Width a [drawChartPill] with this [label] takes. */
fun DrawScope.chartPillWidth(measurer: TextMeasurer, label: AnnotatedString): Float =
    measurer.measure(label, TextStyle(fontSize = 12.sp)).size.width + 20.dp.toPx()

/**
 * A crisp value pill for charts, styled like a pressable button: a solid fill, a 1dp inset
 * highlight along the top edge and a small, tight drop shadow. No glow.
 */
fun DrawScope.drawChartPill(measurer: TextMeasurer, label: AnnotatedString, left: Float, centerY: Float, fill: Color) {
    val text = measurer.measure(label, TextStyle(fontSize = 12.sp))
    val w = text.size.width + 20.dp.toPx()
    val h = text.size.height + 9.dp.toPx()
    val top = centerY - h / 2
    val radius = CornerRadius(h / 2)
    // Tight shadow: two thin passes, offset down.
    drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(left, top + 2.dp.toPx()), Size(w, h), radius)
    drawRoundRect(Color.Black.copy(alpha = 0.14f), Offset(left, top + 1.dp.toPx()), Size(w, h), radius)
    drawRoundRect(fill, Offset(left, top), Size(w, h), radius)
    // Inset highlight along the top edge, kept inside the pill.
    val shape = androidx.compose.ui.graphics.Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, left + w, top + h, radius))
    }
    clipPath(shape) {
        drawRect(Color.White.copy(alpha = 0.30f), Offset(left, top), Size(w, 1.2.dp.toPx()))
    }
    drawText(text, topLeft = Offset(left + 10.dp.toPx(), centerY - text.size.height / 2))
}

/** The grab bar on top of every sheet: drag up for more, down to dismiss. */
@androidx.compose.runtime.Composable
fun SheetGrabber() {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .size(width = 40.dp, height = 5.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .background(dev.watchtracker.ui.theme.Palette.textMuted.copy(alpha = 0.45f)),
    )
}
