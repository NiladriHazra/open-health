package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.Equipment
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.theme.Palette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StackLoggingHelp(equipment: Equipment) {
    var show by rememberSaveable(equipment) { mutableStateOf(false) }
    GlassButton(
        onClick = { show = true }, modifier = Modifier.ownRow().heightIn(min = 42.dp)) {
        Icon(Icons.Outlined.Lightbulb, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("How to log", style = MaterialTheme.typography.titleSmall)
    }
    if (!show) return
    OpenHealthBottomSheet(
        onDismissRequest = { show = false }, containerColor = Palette.surface,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Logging " + if (equipment == Equipment.CABLE) "cable exercises" else "machine exercises",
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Text("Enter the total load in kg. For this stack, enter 90.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = Palette.textSecondary)
            Spacer(Modifier.height(16.dp))
            StackExample()
        }
    }
}

@Composable
private fun StackExample() {
    val surface = Palette.surface
    val steel = Color(0xff36383d)
    Box(Modifier.widthIn(max = 298.dp).fillMaxWidth().height(208.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)).clearAndSetSemantics {}) {
        Canvas(Modifier.matchParentSize()) {
            val pitch = size.height / 8
            val center = size.width / 2
            val pin = Offset(center, 3.5f * pitch)
            val plate = Brush.horizontalGradient(listOf(Color(0xff242529), Color(0xff45484b), steel, Color(0xff222327)))
            repeat(8) { index ->
                val y = index * pitch
                drawRoundRect(plate, Offset(0f, y), Size(size.width, pitch - 1.dp.toPx()), CornerRadius(3.dp.toPx()))
                drawLine(Color.White.copy(alpha = .26f), Offset(3.dp.toPx(), y), Offset(size.width - 3.dp.toPx(), y), 1.dp.toPx())
                drawCircle(Color.White.copy(alpha = .23f), pitch * .2f, Offset(center, y + .55f * pitch))
                drawCircle(Color(0xff18191b), pitch * .2f, Offset(center, y + .5f * pitch))
            }
            val cord = Path().apply {
                moveTo(center - pitch, 0f)
                cubicTo(center - 3 * pitch, 1.8f * pitch, center - 2.5f * pitch, pin.y + pitch, pin.x, pin.y)
            }
            drawPath(cord, Color.Black.copy(alpha = .68f), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(Color.Black.copy(alpha = .35f), pitch * .75f, pin + Offset(0f, 3.dp.toPx()))
            drawCircle(Brush.radialGradient(listOf(Color(0xffffeea6), Color(0xfff6aa33), Color(0xffbf671b)),
                pin - Offset(pitch * .2f, pitch * .3f), pitch), pitch * .65f, pin)
            drawCircle(Color.White.copy(alpha = .5f), pitch * .61f, pin, style = Stroke(1.dp.toPx()))
            drawCircle(Color(0xff343137), pitch * .36f, pin)
            drawCircle(Color.White.copy(alpha = .26f), pitch * .33f, pin, style = Stroke(1.dp.toPx()))
        }
        Column(Modifier.fillMaxSize()) {
            repeat(8) { i ->
                Box(Modifier.fillMaxWidth().weight(1f).padding(start = 74.dp), contentAlignment = Alignment.Center) {
                    if (i == 3) {
                        Text("90", Modifier.background(Color(0xffffc767), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp),
                            color = Color(0xff251606), fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp)
                    } else {
                        Text((60 + 10 * i).toString(), color = Color.White.copy(alpha = .85f), fontSize = 14.sp,
                            lineHeight = 18.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to surface, .22f to surface.copy(0f), .75f to surface.copy(0f), 1f to surface,
        )))
    }
}
