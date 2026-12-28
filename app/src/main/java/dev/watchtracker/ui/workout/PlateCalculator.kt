package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import dev.watchtracker.ui.components.rememberReduceMotion
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.abs
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.Checkbox
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.RadioButton
import dev.watchtracker.ui.liquid.Switch
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

internal val plateSizes = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
private val colors = listOf(0xFFE89572, 0xFF96C7FA, 0xFFF1C164, 0xFF87CFAB, 0xFFA4BCDF, 0xFFB3BACE, 0xFFD0D5DA).map { Color(it) }

/** Find the fewest plates at or below the target, even with sizes disabled. */
internal fun platesFor(total: Double, bar: Double, sides: Int = 2, available: List<Double> = plateSizes): List<Double> {
    if (!total.isFinite() || total !in 0.0..5000.0 || !bar.isFinite() || bar !in 0.0..total || sides !in 1..2) return emptyList()
    // Centikilograms preserve entered custom weights without floating-point drift.
    val values = available.filter { it in 0.1..100.0 }.map { (it * 100).roundToInt() }.distinct().sortedDescending()
    if (values.isEmpty()) return emptyList()
    fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    val step = values.reduce(::gcd)
    val sizes = values.map { it / step }
    val units = (((total - bar) * 100 + 0.000001).toInt() / sides / step).coerceAtMost(40 * sizes.first())
    val counts = IntArray(units + 1) { 9999 }
    val last = IntArray(units + 1)
    counts[0] = 0
    for (i in 1..units) for (size in sizes) {
        if (size <= i && counts[i - size] + 1 < counts[i]) {
            counts[i] = counts[i - size] + 1
            last[i] = size
        }
    }
    var remaining = counts.indexOfLast { it <= 40 }
    return buildList {
        while (remaining > 0) {
            add(last[remaining] * step / 100.0)
            remaining -= last[remaining]
        }
    }
}

internal fun canLoadPlate(currentKg: Double, sides: Int, plateKg: Double, count: Int): Boolean =
    count in 0 until 40 && sides in 1..2 && plateKg in 0.1..100.0 &&
        currentKg >= 0 && currentKg + sides * plateKg <= 5000.000001

internal enum class LoadStep { KEYPAD, PLATES, SETTINGS }

/** Horizontal, like the sleeve in the next view. */
@Composable
private fun BarbellMark() {
    val ink = Palette.textPrimary
    Canvas(Modifier.size(25.dp, 18.dp)) {
        val u = size.width / 24f
        drawRoundRect(ink, Offset(0f, center.y - u), Size(size.width, 2 * u), CornerRadius(u))
        for (x in listOf(1.8f, 5.6f, 15.6f, 19.4f)) {
            val half = (if (x == 1.8f || x == 19.4f) 4.4f else 7f) * u
            drawRoundRect(ink, Offset(x * u, center.y - half), Size(2.8f * u, 2 * half), CornerRadius(u))
        }
    }
}

internal fun updateLoadEntry(draft: String, replace: Boolean, key: Char): String {
    val before = if (replace) "" else draft
    val target = draft.toDoubleOrNull() ?: 0.0
    val next = when (key) {
        '−' -> kg((target - 1.25).coerceAtLeast(0.0))
        '+' -> kg(target + 1.25)
        '⌫' -> draft.dropLast(1)
        'C' -> ""
        '.' -> if (before.contains('.')) before else before.ifBlank { "0" } + "."
        in '0'..'9' -> (if (before == "0") "" else before) + key
        else -> return draft
    }
    return if (next.length <= 7 && next.substringAfter('.', "").length <= 2 &&
        (next.toDoubleOrNull() ?: 0.0) <= 5000) next else draft
}

@Composable
private fun LoadKeypad(onKey: (Char) -> Unit) {
    listOf("123−", "456+", "789C", ".0⌫").forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { key ->
                val label = when (key) {
                    '−' -> "Subtract 1.25 kilograms"
                    '+' -> "Add 1.25 kilograms"
                    '⌫' -> "Delete digit"
                    'C' -> "Clear weight"
                    '.' -> "Decimal point"
                    else -> key.toString()
                }
                val action = key in "−+⌫C"
                Box(Modifier.weight(if (key == '0') 2f else 1f).padding(horizontal = 4.dp).heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp)).background(if (action) Palette.surfaceHigh else Palette.surface)
                    .semantics { contentDescription = label }
                    .clickable(role = Role.Button) { onKey(key) }
                    .padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    if (key == '⌫') Icon(Icons.Filled.Backspace, null, tint = Palette.textPrimary)
                    else Text(key.toString(), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoadSheet(
    weight: Double, machine: Boolean,
    initial: LoadStep = LoadStep.KEYPAD,
    initialSides: Int = if (machine) 1 else 2,
    available: List<Double> = plateSizes,
    onDone: (Double) -> Unit, onDismiss: () -> Unit,
    initialBar: Double = if (machine) 0.0 else 20.0,
    onSettings: (Int, Double, List<Double>) -> Unit = { _, _, _ -> },
    barOptions: List<Double> = listOf(10.0, 15.0, 20.0),
    plateOptions: List<Double> = plateSizes,
    onPreview: (Double) -> Unit = {},
) {
    var page by rememberSaveable { mutableStateOf(initial) }
    var draft by rememberSaveable { mutableStateOf(kg(weight)) }
    var replace by rememberSaveable { mutableStateOf(true) }
    var sides by rememberSaveable { mutableIntStateOf(initialSides) }
    var bar by rememberSaveable { mutableDoubleStateOf(initialBar) }
    var enabled by rememberSaveable { mutableStateOf(ArrayList(available)) }
    var plates by rememberSaveable { mutableStateOf(ArrayList(platesFor(weight, bar, sides, enabled))) }
    var settingsSides by rememberSaveable { mutableIntStateOf(sides) }
    var settingsBar by rememberSaveable { mutableDoubleStateOf(bar) }
    var settingsSizes by rememberSaveable { mutableStateOf(enabled) }
    val target = draft.toDoubleOrNull() ?: 0.0
    val rebalance = page == LoadStep.SETTINGS && (settingsSides != sides || settingsBar != bar ||
        settingsSizes.toSet() != enabled.toSet())
    val preview = if (rebalance) remember(target, settingsBar, settingsSides, settingsSizes) {
        platesFor(target, settingsBar, settingsSides, settingsSizes)
    } else plates
    val shownBar = if (page == LoadStep.SETTINGS) settingsBar else bar
    val multiplier = if (page == LoadStep.SETTINGS) settingsSides else sides
    val actual = kotlin.math.round((shownBar + multiplier * preview.sum()) * 100) / 100.0
    val proposed = if (page == LoadStep.KEYPAD) target else actual
    LaunchedEffect(proposed) { onPreview(proposed) }
    val back: () -> Unit = {
        when (page) {
            LoadStep.KEYPAD -> onDismiss()
            LoadStep.PLATES -> page = LoadStep.KEYPAD
            LoadStep.SETTINGS -> page = LoadStep.PLATES
        }
    }
    val feedback = LocalHapticFeedback.current
    var marked by remember { mutableStateOf<Double?>(null) }
    var addition by remember { mutableIntStateOf(-1) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(revision) {
        if (marked != null) {
            kotlinx.coroutines.delay(620L)
            marked = null
        }
    }
    fun setLoad(next: List<Double>, added: Int = -1) {
        marked = next.getOrNull(added)
        addition = added
        revision++
        feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        plates = ArrayList(next)
        draft = kg(bar + sides * next.sum())
        replace = true
    }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        BackHandler(page != LoadStep.KEYPAD, back)
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = if (page == LoadStep.KEYPAD) Alignment.Top else Alignment.CenterVertically) {
                GlassIconButton(back) {
                    if (page == LoadStep.PLATES) Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back to keypad", tint = Palette.textPrimary)
                    else Icon(Icons.Filled.Close, "Cancel", tint = Palette.textPrimary)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val typing = page == LoadStep.KEYPAD
                    if (typing) {
                        Row(Modifier.clip(RoundedCornerShape(18.dp))
                            .clickable(role = Role.Button, onClickLabel = "Choose plates") {
                                addition = -1
                                plates = ArrayList(platesFor(target, bar, sides, enabled))
                                page = LoadStep.PLATES
                            }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BarbellMark()
                            val style = MaterialTheme.typography.titleSmall
                            val title = "Plate calculator"
                            val width = rememberTextMeasurer().measure(title, style).size.width
                            BoxWithConstraints {
                                Text(if (width <= constraints.maxWidth) title else "Plates",
                                    Modifier.semantics { contentDescription = title }, textAlign = TextAlign.Center,
                                    style = style, color = Palette.textPrimary)
                            }
                        }
                    }
                    val amount = if (typing) draft.ifBlank { "0" } else kg(actual)
                    Text("$amount kg", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        textAlign = TextAlign.Center, style = if (typing) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        color = if (typing) Palette.textSecondary else Palette.textPrimary)
                }
                if (page == LoadStep.PLATES) GlassIconButton({
                    addition = -1
                    settingsSides = sides
                    settingsBar = bar
                    settingsSizes = enabled
                    page = LoadStep.SETTINGS
                }) { Icon(Icons.Filled.Settings, "Plate settings", tint = Palette.textPrimary) }
                else Spacer(Modifier.width(48.dp))
            }
            key(page) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (page == LoadStep.KEYPAD) {
                        LoadKeypad { key ->
                            draft = updateLoadEntry(draft, replace, key)
                            replace = key == '−' || key == '+'
                        }
                    } else {
                        val adjusting = page == LoadStep.PLATES
                        if (adjusting) {
                            val stack = if (multiplier == 2) "Per side" else "Single stack"
                            val perStack = preview.sum()
                            Text(if (preview.isEmpty() || (multiplier == 1 && shownBar == 0.0)) stack else "$stack · ${kg(perStack)} kg",
                                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                        }
                        LoadedBar(shownBar, preview, adjusting, addition, revision) { index ->
                            setLoad(plates.filterIndexed { i, _ -> index != i })
                        }
                        if (abs(actual - target) >= 0.005) Text("Target ${kg(target)} kg · Available ${kg(actual)} kg",
                            color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                        if (page == LoadStep.SETTINGS) {
                            if (machine) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.surface).toggleable(settingsSides == 2, role = Role.Switch) {
                                settingsSides = if (it) 2 else 1
                            }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Double-sided machine", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                    Text(if (settingsSides == 2) "Same plates on each side" else "One stack of plates",
                                        style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                }
                                Switch(settingsSides == 2, null)
                            } else {
                                Text("Bar weight", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                ChoiceChips(barOptions.sorted(), { it == settingsBar }, { "${kg(it)} kg" }, single = true) { settingsBar = it }
                            }
                            Text("Available plates", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                            ChoiceChips(plateOptions.sorted(), { it in settingsSizes }, { "${kg(it)} kg" }) {
                                settingsSizes = ArrayList(if (it in settingsSizes) settingsSizes - it else settingsSizes + it)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (plates.isEmpty()) "Choose a plate below" else "Tap a plate to remove",
                                    Modifier.weight(1f), color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                                TextButton({ setLoad(emptyList()) }, enabled = plates.isNotEmpty()) { Text("Clear") }
                            }
                            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                val diameter = plateLabelWidth(enabled, 16)
                                val capacity = ((maxWidth + 6.dp) / (diameter + 6.dp)).toInt().coerceAtLeast(1)
                                val rows = ((enabled.size + capacity - 1) / capacity).coerceAtLeast(1)
                                val columns = ((enabled.size + rows - 1) / rows).coerceAtLeast(1)
                                val gap = ((maxWidth - diameter * columns) / (columns - 1).coerceAtLeast(1))
                                    .coerceIn(6.dp, 16.dp)
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    enabled.sorted().chunked(columns).forEach { line ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
                                            line.forEach { load ->
                                                val canAdd = canLoadPlate(actual, sides, load, plates.size)
                                                val active = marked == load
                                                Box(Modifier.size(diameter).shadow(1.dp, CircleShape)
                                                    .background(if (active) Palette.textPrimary else Palette.surface, CircleShape)
                                                    .semantics { contentDescription = "${kg(load)} kilograms" }
                                                    .border(1.dp, Palette.hairline, CircleShape).clip(CircleShape)
                                                    .clickable(enabled = canAdd, role = Role.Button, onClickLabel = "Add ${kg(load)} kg") {
                                                        val next = (plates + load).sortedDescending()
                                                        setLoad(next, next.lastIndexOf(load))
                                                    }, contentAlignment = Alignment.Center) {
                                                    if (active) Icon(Icons.Filled.Check, null, tint = Palette.background)
                                                    else Text(kg(load), style = MaterialTheme.typography.labelLarge,
                                                        color = if (canAdd) Palette.textPrimary else Palette.textMuted)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Button({
                when (page) {
                    LoadStep.SETTINGS -> {
                        sides = settingsSides
                        bar = settingsBar
                        enabled = settingsSizes
                        onSettings(sides, bar, enabled)
                        plates = ArrayList(preview)
                        page = LoadStep.PLATES
                    }
                    LoadStep.PLATES -> onDone(actual)
                    LoadStep.KEYPAD -> onDone(target)
                }
            }, enabled = if (page == LoadStep.SETTINGS) settingsSizes.isNotEmpty() else draft.isNotBlank() || page == LoadStep.PLATES,
                modifier = Modifier.ownRow().padding(top = 6.dp).heightIn(min = 42.dp)) {
                Text(if (page == LoadStep.SETTINGS) "Save" else "Apply")
            }
        }
    }
}

/** Keep decimal labels on a single line at the device's text size. */
@Composable
private fun plateLabelWidth(values: List<Double>, padding: Int): androidx.compose.ui.unit.Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val widest = remember(values, measurer, style) {
        values.distinct().maxOfOrNull { measurer.measure(kg(it), style).size.width } ?: 0
    }
    return with(LocalDensity.current) { maxOf(48.dp, widest.toDp() + padding.dp, 36.dp * fontScale) }
}

/** The sleeve, collar and grip have independent heights. A long stack scrolls as one unit. */
@Composable
private fun LoadedBar(bar: Double, plates: List<Double>, editable: Boolean, added: Int, revision: Int, remove: (Int) -> Unit) {
    val density = LocalDensity.current
    val barLabel = "${kg(bar)} kg"
    val barMeasurer = rememberTextMeasurer()
    val barStyle = MaterialTheme.typography.labelMedium
    val barText = remember(barLabel, barMeasurer, barStyle) { barMeasurer.measure(barLabel, barStyle) }
    val inset = with(density) { maxOf(64.dp, barText.size.width.toDp() + 22.dp) }
    val diameter = plateLabelWidth(plates, 14)
    val shaft = with(density) { maxOf(32.dp, barText.size.height.toDp() + 4.dp) }
    val compact = density.fontScale > 1.15f
    val reduceMotion = rememberReduceMotion()
    val reveal = remember { BringIntoViewRequester() }
    val arrival = remember { Animatable(1f) }
    LaunchedEffect(revision, reduceMotion) {
        if (added in plates.indices && editable) {
            if (!reduceMotion) arrival.snapTo(0f)
            reveal.bringIntoView()
            if (!reduceMotion) arrival.animateTo(1f, tween(180))
        }
    }
    val rim = RoundedCornerShape(6.dp)
    val steel = listOf(Color(0xFF979AA0), Color(0xFFE8EBEF), Color(0xFFC6C9CF), Color(0xFF888D96))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val span = maxWidth
        Row(Modifier.horizontalScroll(rememberScrollState()).widthIn(min = span)
            .height(if (compact) 150.dp else 198.dp).drawBehind {
                val start = inset.toPx()
                fun metal(x: Float, width: Float, height: Float) {
                    val y = center.y - height / 2
                    drawRoundRect(Brush.verticalGradient(steel, startY = y, endY = y + height),
                        Offset(x, y), Size(width, height), CornerRadius(3.dp.toPx()))
                }
                metal(0f, start, shaft.toPx())
                if (bar == 0.0) {
                    // Etched grip on a machine pin. There is no bar weight to add.
                    for (mark in 0..2) {
                        val x = 2.dp.toPx() + mark * 2.dp.toPx()
                        drawLine(Color.Black.copy(.12f), Offset(x, center.y - 11.dp.toPx()),
                            Offset(x, center.y + 11.dp.toPx()), .8.dp.toPx())
                    }
                }
                metal(start, size.width - start - 2.dp.toPx(), (shaft + 2.dp).toPx())
                metal(start - 8.dp.toPx(), 10.dp.toPx(), (shaft + 11.dp).toPx())
            }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(inset).padding(end = 8.dp), contentAlignment = Alignment.Center) {
                Text(barLabel, color = Color(0xFF18202B), style = MaterialTheme.typography.labelMedium)
            }
            plates.forEachIndexed { index, load ->
                val rank = plateSizes.indexOfFirst { it <= load }.let { if (it < 0) plateSizes.lastIndex else it }
                val color = colors[rank]
                val face = Brush.verticalGradient(listOf(lerp(color, Color.White, .21f), color,
                    lerp(color, Color.Black, .06f), lerp(color, Color.Black, .16f)))
                val bevel = Brush.horizontalGradient(0f to Color.Black.copy(.20f), .09f to Color.White.copy(.10f),
                    .25f to Color.Transparent, .91f to Color.Transparent, 1f to Color.Black.copy(.22f))
                Box(Modifier.width(diameter).height(if (compact) (136 - rank * 11).dp else (166 - rank * 14).dp)
                    .semantics { contentDescription = "Plate ${index + 1} of ${plates.size}, ${kg(load)} kilograms" }
                    .then(if (index == added) Modifier.bringIntoViewRequester(reveal).graphicsLayer {
                        translationX = if (reduceMotion) 0f else (1f - arrival.value) * 18.dp.toPx()
                    } else Modifier)
                    .then(if (editable) Modifier.clickable(role = Role.Button, onClickLabel = "Remove ${kg(load)} kg") { remove(index) } else Modifier)
                    .padding(horizontal = 2.dp).shadow(2.dp, rim).clip(rim)
                    .background(face).background(bevel).border(1.dp, Color.Black.copy(.14f), rim),
                    contentAlignment = Alignment.Center) {
                    Text(kg(load), color = Color(0xFF18202B), style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.width(44.dp))
        }
    }
}
