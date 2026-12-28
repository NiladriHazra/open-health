package dev.watchtracker.ui.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.workout.CardioType
import dev.watchtracker.domain.workout.MuscleGroup
import dev.watchtracker.ui.components.CardTheme
import dev.watchtracker.ui.components.CardThemes
import dev.watchtracker.ui.components.Glyph
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.theme.Palette
import java.time.Duration
import java.util.Locale

/** Colour and pixel glyph per muscle group, so lists scan by body part at a glance. */
internal fun MuscleGroup.theme(): CardTheme = when (this) {
    MuscleGroup.CHEST -> CardThemes.strain.copy(glyph = Glyph.PLUS)
    MuscleGroup.BACK -> CardThemes.recovery.copy(glyph = Glyph.STAIRS)
    MuscleGroup.SHOULDERS -> CardThemes.sleep.copy(glyph = Glyph.CORNER)
    MuscleGroup.ARMS -> CardThemes.stress.copy(glyph = Glyph.BOLT)
    MuscleGroup.CORE -> CardThemes.goals.copy(glyph = Glyph.TARGET)
    MuscleGroup.LEGS -> CardThemes.health.copy(glyph = Glyph.CROSS)
    MuscleGroup.CONDITIONING -> CardThemes.atom.copy(glyph = Glyph.WAVE)
}

internal fun CardioType.theme(): CardTheme = when (this) {
    CardioType.RUN -> CardThemes.stress.copy(glyph = Glyph.BOLT)
    CardioType.WALK, CardioType.HIKE -> CardThemes.recovery.copy(glyph = Glyph.STAIRS)
    CardioType.RIDE -> CardThemes.strain.copy(glyph = Glyph.WAVE)
    CardioType.SWIM, CardioType.ROW -> CardThemes.atom.copy(glyph = Glyph.WAVE)
    CardioType.OTHER -> CardThemes.goals.copy(glyph = Glyph.SPARK)
}

/** Weights without trailing zeros: "62.5", "60", "0". */
internal fun kg(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.2f".format(Locale.US, v).trimEnd('0').trimEnd('.')

internal fun tonnage(kg: Double): String = when {
    kg >= 10_000 -> "%.1f t".format(Locale.US, kg / 1000)
    else -> "%,d kg".format(Locale.US, kg.toInt())
}

internal fun clock(d: Duration): String {
    val s = d.seconds.coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(Locale.US, s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(Locale.US, s / 60, s % 60)
}

internal fun km(meters: Double): String = "%.2f".format(Locale.US, meters / 1000)

/** Compact numeric input that commits on every edit; [decimal] allows a decimal point. */
@Composable
internal fun NumberField(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    decimal: Boolean = false, enabled: Boolean = true, bare: Boolean = false,
    color: androidx.compose.ui.graphics.Color = Palette.textPrimary,
    unit: String = "", unitColor: androidx.compose.ui.graphics.Color = Palette.textSecondary,
) {
    var text by remember { mutableStateOf(value) }
    // Only adopt outside changes that differ numerically, so "62." isn't snapped back to "62" mid-typing.
    androidx.compose.runtime.LaunchedEffect(value) {
        if (text.toDoubleOrNull() != value.toDoubleOrNull()) text = value
    }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val style = (if (bare) headingStyle(18.sp) else MaterialTheme.typography.titleSmall)
        .copy(color = color, textAlign = TextAlign.Center)
    val unitStyle = headingStyle(16.sp).copy(color = unitColor)
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val digits = with(density) { measure.measure(text.ifEmpty { "0" }, style).size.width.toDp() + 4.dp }
    val suffix = with(density) { measure.measure(unit, unitStyle).size.width.toDp() }
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (bare) androidx.compose.ui.graphics.Color.Transparent else if (focused) Palette.ink.copy(alpha = 0.08f) else Palette.ink.copy(alpha = 0.04f))
            .padding(vertical = if (bare) 4.dp else 8.dp, horizontal = if (bare) 2.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val inline = digits + suffix + 3.dp <= maxWidth
        BasicTextField(
            text,
            { raw ->
                val cleaned = raw.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) }.replace(',', '.')
                if (cleaned.count { it == '.' } <= 1 && cleaned.length <= 6) {
                    text = cleaned
                    onChange(cleaned)
                }
            },
            enabled = enabled,
            singleLine = true,
            textStyle = style,
            decorationBox = { input ->
                if (unit.isEmpty()) input()
                else if (inline) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        Box(Modifier.width(digits)) { input() }
                        Spacer(Modifier.width(2.dp))
                        Text(unit, style = unitStyle)
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        input()
                        Text(unit, style = unitStyle)
                    }
                }
            },
            cursorBrush = SolidColor(Palette.textPrimary),
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.onFocusChanged { focused = it.isFocused },
        )
    }
}

/** Round icon button with the hairline rim. */
@Composable
internal fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 40.dp, filled: Boolean = false) =
    GlassIconButton(onClick, modifier, prominent = filled, size = size) { Icon(icon, label, Modifier.size(size * 0.48f)) }

/** Small rounded label, e.g. "PR" or "Strava". */
@Composable
internal fun Tag(text: String, theme: CardTheme, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(theme.fill.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.watchtracker.ui.components.PixelGlyph(theme.glyph, theme.fill, size = 9.dp)
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = theme.fill)
    }
}
