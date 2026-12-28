@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.watchtracker.ui.liquid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import dev.liquiddroid.compose.LiquidSegments
import dev.watchtracker.ui.theme.Palette
import io.github.neoruaa.glasmio.core.LocalGlassColors

/**
 * A filled iOS field. The label sits above the box and stays readable while typing. A field
 * with a leading icon and no label is a search field, so it takes the capsule shape.
 */
@Composable
internal fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    container: Color = Color.Unspecified,
    outline: Color? = null,
) {
    // Colors come from the glass theme, which sheets with their own dark palette also set.
    val glass = LocalGlassColors.current
    val ink = textStyle.color.takeOrElse { glass.content }
    val muted = glass.content.copy(alpha = .62f)
    val fill = container.takeOrElse { Color(0xFF767680).copy(alpha = if (glass.isDark) .24f else .12f) }
    val search = singleLine && leadingIcon != null && label == null
    val shape: Shape = if (search) Capsule() else RoundedCornerShape(14.dp)
    val style = MaterialTheme.typography.bodyLarge.merge(textStyle).copy(color = if (enabled) ink else muted)
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier.defaultMinSize(minWidth = 280.dp).semantics { if (isError) error("Invalid input") },
        enabled = enabled, readOnly = readOnly, textStyle = style, keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions, singleLine = singleLine, maxLines = maxLines, minLines = minLines,
        visualTransformation = visualTransformation, interactionSource = interactionSource,
        cursorBrush = SolidColor(if (isError) Palette.critical else Palette.accent),
    ) { input ->
        Column {
            if (label != null) Box(Modifier.padding(start = 4.dp, bottom = 6.dp)) {
                Slot(if (isError) Palette.critical else muted, MaterialTheme.typography.labelLarge, label)
            }
            Row(
                Modifier.fillMaxWidth().clip(shape).background(fill)
                    .then((if (isError) Palette.critical else outline)?.let { Modifier.border(1.5.dp, it, shape) } ?: Modifier)
                    .defaultMinSize(minHeight = if (search) 44.dp else 50.dp)
                    .padding(start = if (leadingIcon != null) 12.dp else 16.dp, end = if (trailingIcon != null) 2.dp else 16.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (leadingIcon != null) Slot(muted, style, leadingIcon)
                if (prefix != null) Slot(muted, style, prefix)
                Box(Modifier.weight(1f).padding(vertical = if (singleLine) 10.dp else 13.dp), propagateMinConstraints = true) {
                    if (value.isEmpty() && placeholder != null) Slot(muted, style.copy(color = muted), placeholder)
                    input()
                }
                if (suffix != null) Box(Modifier.align(Alignment.CenterVertically)) { Slot(muted, MaterialTheme.typography.bodyMedium, suffix) }
                if (trailingIcon != null) Box(Modifier.align(Alignment.CenterVertically)) { Slot(muted, style, trailingIcon) }
            }
            if (supportingText != null) Box(Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp)) {
                Slot(if (isError) Palette.critical else muted, MaterialTheme.typography.bodySmall, supportingText)
            }
        }
    }
}

@Composable
private fun Slot(color: Color, style: TextStyle, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides color) { ProvideTextStyle(style, content) }

/** Typed hours and minutes, for anyone who finds the wheels slow. */
@Composable
internal fun TimeInput(state: TimePickerState, modifier: Modifier = Modifier) {
    var hour by rememberSaveable { mutableStateOf(displayHour(state).toString()) }
    var minute by rememberSaveable { mutableStateOf("%02d".format(state.minute)) }
    val hours = if (state.is24hour) 0..23 else 1..12
    val digits = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center)
    val options = KeyboardOptions(keyboardType = KeyboardType.Number)
    Column(modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(hour, { text ->
                if (text.length <= 2 && text.all(Char::isDigit)) {
                    hour = text
                    text.toIntOrNull()?.takeIf { it in hours }?.let { state.hour = if (state.is24hour) it else it % 12 + if (state.hour >= 12) 12 else 0 }
                }
            }, Modifier.width(92.dp).semantics { contentDescription = "Hour" }, textStyle = digits,
                keyboardOptions = options, singleLine = true, isError = hour.toIntOrNull() !in hours)
            Text(":", style = digits, color = LocalGlassColors.current.content)
            TextField(minute, { text ->
                if (text.length <= 2 && text.all(Char::isDigit)) {
                    minute = text
                    text.toIntOrNull()?.takeIf { it in 0..59 }?.let { state.minute = it }
                }
            }, Modifier.width(92.dp).semantics { contentDescription = "Minute" }, textStyle = digits,
                keyboardOptions = options, singleLine = true, isError = minute.toIntOrNull() !in 0..59)
        }
        if (!state.is24hour) LiquidSegments(
            listOf(false to "AM", true to "PM"), state.hour >= 12,
            { pm -> state.hour = state.hour % 12 + if (pm) 12 else 0 }, Modifier.width(192.dp), height = 36.dp,
        )
    }
}

private fun displayHour(state: TimePickerState) =
    if (state.is24hour) state.hour else (state.hour % 12).let { if (it == 0) 12 else it }
