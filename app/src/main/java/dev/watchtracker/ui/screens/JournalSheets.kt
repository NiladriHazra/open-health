package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.components.GoalDial
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalDensity
import dev.watchtracker.ui.components.WheelColumn
import dev.watchtracker.ui.components.WheelPicker
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.UiState
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.CustomTag
import dev.watchtracker.data.journal.JournalDetails
import androidx.compose.material.icons.outlined.Mood
import dev.watchtracker.data.journal.IntakeLog
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import dev.watchtracker.data.journal.IntakeEntry
import dev.watchtracker.data.journal.IntakeStore
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.HabitGroup
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

@Composable
private fun intakeClock(): DateTimeFormatter {
    val use24Hours = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    return remember(use24Hours) { DateTimeFormatter.ofPattern(if (use24Hours) "HH:mm" else "h:mm a", Locale.getDefault()) }
}

// ---------------------------------------------------------------------------------------------
// Caffeine, hydration and alcohol.
// ---------------------------------------------------------------------------------------------

/**
 * One counted intake: progress against the day's limit or goal, today's entries, a quick add of
 * the usual amount, and a custom add with a stepper (a filling glass for water) and a time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IntakeSheet(kind: Intake, date: LocalDate, goal: Double, fromHealthConnect: Double, store: IntakeStore, options: DrinkOptions, onOptions: (DrinkOptions) -> Unit, onDismiss: () -> Unit) {
    val all by store.entries.collectAsState()
    IntakePanel(kind, date, goal, fromHealthConnect, all, options, onOptions, store::add, store::edit, store::remove,
        onDismiss = onDismiss)
}

internal enum class IntakePage { LOG, CUSTOM, GUIDE, TIME, EDIT, SETTINGS, INTENT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IntakePanel(
    kind: Intake, date: LocalDate, goal: Double, fromHealthConnect: Double, all: List<IntakeEntry>,
    options: DrinkOptions, onOptions: (DrinkOptions) -> Unit,
    add: (IntakeEntry) -> Unit, edit: (IntakeEntry) -> Unit, remove: (String) -> Unit,
    initialPage: IntakePage = IntakePage.LOG, initialAmount: Double = options.quick,
    initialOptions: DrinkOptions = options, initialTime: LocalTime? = null,
    initialExpanded: Boolean = true, editDailyAmount: Boolean = false, onDismiss: () -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val timeFmt = intakeClock()
    val entries = remember(all, kind, date, zone) {
        all.filter { it.kind == kind && it.time.atZone(zone).toLocalDate() == date }.sortedByDescending { it.time }
    }
    val total = entries.sumOf { it.amount } + fromHealthConnect
    val empty = entries.isEmpty() && fromHealthConnect <= 0
    val reference = if (kind == Intake.ALCOHOL) options.alcoholLimit ?: options.alcoholTarget else goal
    var expanded by rememberSaveable(kind, date) { mutableStateOf(initialExpanded) }
    var page by rememberSaveable(kind, date) { mutableStateOf(initialPage) }
    var editingId by rememberSaveable(kind, date) { mutableStateOf(entries.firstOrNull()?.id.takeIf { initialPage == IntakePage.EDIT }) }
    val editing = entries.firstOrNull { it.id == editingId }
    val haptics = LocalHapticFeedback.current
    val today = date == LocalDate.now(zone)
    fun timeFor(t: LocalTime?) = (t ?: if (today) LocalTime.now(zone) else LocalTime.NOON).atDate(date).atZone(zone).toInstant()
    fun closeOverlay() { editingId = null; page = IntakePage.LOG }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.95f).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(onDismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, "Close ${kind.label} log", tint = Palette.textPrimary)
                }
                Text(kind.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassIconButton({ page = IntakePage.SETTINGS }, Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Settings, "Edit ${kind.label} settings", tint = Palette.textPrimary)
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val canExpand = !empty && reference != null && reference > 0.0
                if (canExpand && reference != null) item {
                    androidx.compose.animation.AnimatedVisibility(visible = expanded) {
                        ProgressCard(kind, total, reference, if (kind == Intake.ALCOHOL) options.intent == TrackingIntent.LIMIT else kind.isLimit)
                    }
                }
                if (reference == 0.0) item {
                    Text("Daily ${options.intent.label.lowercase()} · 0 drinks",
                        color = if (options.overAlcoholLimit(total) == true) JBad else Palette.textSecondary)
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (today) "Today’s entries" else date.format(DateTimeFormatter.ofPattern("MMM d, yyyy")),
                            Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text(if (empty) "— ${kind.unit}" else quickLabel(kind, total),
                            style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                        if (canExpand) IconButton({ expanded = !expanded }) {
                            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                if (expanded) "Hide progress" else "Show progress", tint = Palette.textSecondary)
                        }
                    }
                }
                if (fromHealthConnect > 0) item { EntryLine(kind, "From Health Connect", fromHealthConnect, null) }
                items(entries, key = { it.id }) { entry ->
                    if (entry.amount == 0.0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Logged ${quickLabel(kind, 0.0)}", Modifier.weight(1f), color = Palette.textPrimary)
                            TextButton({ remove(entry.id) }) { Text("Undo") }
                        }
                    } else {
                        EntryLine(kind, timeFmt.format(entry.time.atZone(zone)), entry.amount, {
                            editingId = entry.id
                            page = IntakePage.EDIT
                        }, entry.drink)
                    }
                }
                if (empty) item {
                    Column(Modifier.fillMaxWidth().fillParentMaxHeight(.85f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center) {
                        Text("No logs yet", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Text("Your entries will appear here.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    }
                }
            }
            if (empty) {
                val label = when (kind) {
                    Intake.CAFFEINE -> "I had no caffeine"
                    Intake.WATER -> "I drank no water"
                    Intake.ALCOHOL -> "I had no alcohol"
                }
                TextButton({ add(IntakeEntry(kind = kind, amount = 0.0, time = timeFor(null))) },
                    Modifier.fillMaxWidth().clip(CircleShape).background(Palette.surface)) {
                    Text(if (today) "$label today" else "$label that day", color = Palette.textPrimary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetButton(quickLabel(kind, options.quick), primary = true, modifier = Modifier.weight(1f)) {
                    add(IntakeEntry(kind = kind, amount = options.quick, time = timeFor(null)))
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                SheetButton("Add custom", primary = false, modifier = Modifier.weight(1f)) { page = IntakePage.CUSTOM }
            }
        }
        when (page) {
            IntakePage.SETTINGS, IntakePage.INTENT -> DrinkSettings(kind, options, onOptions,
                if (page == initialPage) initialOptions else options, page == IntakePage.INTENT, ::closeOverlay, editDailyAmount)
            IntakePage.CUSTOM, IntakePage.GUIDE, IntakePage.TIME, IntakePage.EDIT -> {
                if (page == IntakePage.EDIT && editing == null) {
                    LaunchedEffect(Unit) { closeOverlay() }
                } else {
                    OpenHealthBottomSheet(onDismissRequest = ::closeOverlay, containerColor = Palette.background,
                        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                        CustomAdd(kind, if (page == initialPage) initialAmount else options.quick, date, editing,
                            remember(all, kind) { IntakeLog.recentDrinks(all, kind) }, page == IntakePage.TIME, page == IntakePage.GUIDE, initialTime,
                            onBack = ::closeOverlay, onDelete = { id -> remove(id); closeOverlay() }) { amount, t, name ->
                            if (editing == null) add(IntakeEntry(kind = kind, amount = amount, time = timeFor(t), drink = name))
                            else edit(editing.copy(amount = amount, time = timeFor(t), drink = name))
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            closeOverlay()
                        }
                    }
                }
            }
            IntakePage.LOG -> Unit
        }
    }
}

internal fun quickLabel(kind: Intake, amount: Double): String {
    val unit = if (kind == Intake.ALCOHOL) {
        if (amount == 1.0) "drink" else "drinks"
    } else kind.unit
    return "${fmtAmount(amount, kind)} $unit"
}

@Composable
private fun EntryLine(kind: Intake, time: String, amount: Double, onClick: (() -> Unit)?, drink: String = "") {
    EntryRow(kind.icon(), kind.tint(), drink.ifBlank { kind.label }, onClick) {
        Column(horizontalAlignment = Alignment.End) {
            Text("+${quickLabel(kind, amount)}", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            Text(time, style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
        }
        Spacer(Modifier.width(6.dp))
        if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Edit entry", Modifier.size(18.dp), tint = Palette.textMuted)
    }
}

@Composable
private fun SheetButton(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    GlassCapsule(onClick, modifier, tint = if (primary) Palette.textPrimary else null, gap = 6.dp) {
        Icon(Icons.Filled.Add, "Add", Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.titleSmall)
    }

@Composable
private fun ProgressCard(kind: Intake, total: Double, goal: Double, limit: Boolean) {
    val fraction = total / goal
    val color = when (kind) {
        Intake.WATER -> Color(0xFF3386ED)
        Intake.ALCOHOL -> Color(0xFFE47F62)
        Intake.CAFFEINE -> Color(0xFFF08A41)
    }
    val shape = RoundedCornerShape(20.dp)
    GoalDial(
        ratio = fraction.takeIf { goal > 0 },
        summary = "${fmtAmount(total, kind)} / ${quickLabel(kind, goal)}",
        amount = quickLabel(kind, if (goal > 0) abs(goal - total) else total),
        label = if (goal > 0) intakeComparison(total, goal, limit) else "logged",
        ink = color, alert = limit && fraction > 1,
        modifier = Modifier.fillMaxWidth().cardSurface(shape).padding(14.dp),
    )
}

internal fun intakeComparison(total: Double, reference: Double, limit: Boolean): String = when {
    abs(total - reference) < 0.05 -> if (limit) "left" else "difference"
    total > reference -> if (limit) "over limit" else "above target"
    else -> if (limit) "left" else "below target"
}

internal fun drinkTime(hourIndex: Int, minute: Int, pm: Boolean, use24Hours: Boolean): LocalTime {
    val hour = if (use24Hours) hourIndex else (hourIndex + 1) % 12 + if (pm) 12 else 0
    return LocalTime.of(hour, minute)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrinkTimeSheet(initial: LocalTime, apply: (LocalTime) -> Unit, close: () -> Unit) {
    val use24Hours = android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    var hour by rememberSaveable { mutableIntStateOf(if (use24Hours) initial.hour else (initial.hour + 11) % 12) }
    var minute by rememberSaveable { mutableIntStateOf(initial.minute) }
    var pm by rememberSaveable { mutableStateOf(initial.hour >= 12) }
    val hours = remember(use24Hours) { if (use24Hours) (0..23).map { it.toString().padStart(2, '0') } else (1..12).map { it.toString() } }
    val minutes = remember { (0..59).map { it.toString().padStart(2, '0') } }
    val rowHeight = maxOf(48.dp, with(LocalDensity.current) { 30.sp.toDp() + 10.dp })
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Log time", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassIconButton(close) { Icon(Icons.Outlined.Close, "Cancel time change", tint = Palette.textPrimary) }
            }
            WheelPicker(buildList {
                add(WheelColumn(hours, hour, "Hours") { hour = it })
                add(WheelColumn(minutes, minute, "Minutes") { minute = it })
                if (!use24Hours) add(WheelColumn(listOf("AM", "PM"), if (pm) 1 else 0, "AM or PM") { pm = it == 1 })
            }, rowHeight)
            Spacer(Modifier.height(18.dp))
            Button({ apply(drinkTime(hour, minute, pm, use24Hours)); close() }, Modifier.ownRow()) { Text("Done") }
        }
    }
}

/** Custom amount: a stepper (water gets a glass that fills as you go), a time, and add. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomAdd(
    kind: Intake, quick: Double, date: LocalDate, editing: IntakeEntry?, recent: List<IntakeEntry>, startWithTime: Boolean, startWithGuide: Boolean, initialTime: LocalTime?,
    onBack: () -> Unit, onDelete: (String) -> Unit, onAdd: (Double, LocalTime?, String) -> Unit,
) {
    var amount by rememberSaveable(editing?.id) { mutableDoubleStateOf(editing?.amount ?: quick) }
    var time by rememberSaveable(editing?.id) { mutableStateOf(editing?.time?.atZone(ZoneId.systemDefault())?.toLocalTime()
        ?: initialTime ?: if (date == LocalDate.now()) LocalTime.now().withSecond(0).withNano(0) else LocalTime.NOON) }
    var drink by rememberSaveable(editing?.id) { mutableStateOf(editing?.drink.orEmpty()) }
    var typing by rememberSaveable(editing?.id) { mutableStateOf(false) }
    var deleting by rememberSaveable(editing?.id) { mutableStateOf(false) }
    if (typing) DrinkAmountDialog(kind, amount, { amount = it }) { typing = false }
    if (deleting && editing != null) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Delete this entry?") },
        confirmButton = { TextButton({ deleting = false; onDelete(editing.id) }, destructive = true) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
    var guide by rememberSaveable(editing?.id) { mutableStateOf(startWithGuide) }
    var picking by rememberSaveable(editing?.id) { mutableStateOf(startWithTime) }
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth()) {
            GlassIconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(18.dp), tint = Palette.textPrimary)
            }
            Text(if (editing != null) "Edit ${kind.label.lowercase()}" else kind.label,
                Modifier.align(Alignment.Center).padding(horizontal = 48.dp), style = MaterialTheme.typography.titleMedium,
                color = Palette.textPrimary, textAlign = TextAlign.Center)
            if (editing != null) GlassIconButton({ deleting = true }, Modifier.align(Alignment.CenterEnd)) {
                Icon(Icons.Outlined.Delete, "Delete entry", tint = Palette.critical)
            }
        }
        Spacer(Modifier.height(18.dp))
        if (kind != Intake.WATER) {
            DrinkStepper(kind, amount) {
                amount = it
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            Spacer(Modifier.height(12.dp))
        } else {
            Row(Modifier.clip(RoundedCornerShape(18.dp)).clickable { typing = true }.padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(quickLabel(kind, amount), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 34.sp), color = Palette.textPrimary)
                Icon(Icons.Outlined.Edit, "Edit amount", Modifier.size(18.dp), tint = Palette.textSecondary)
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepButton(Icons.Filled.Remove) { amount = IntakeLog.step(kind, amount, false); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                Spacer(Modifier.width(24.dp))
                Glass(amount)
                Spacer(Modifier.width(24.dp))
                StepButton(Icons.Filled.Add) { amount = IntakeLog.step(kind, amount, true); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            }
        }
        var details by rememberSaveable(editing?.id) { mutableStateOf(drink.isNotBlank()) }
        if (kind != Intake.WATER) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                if (kind == Intake.CAFFEINE) TextButton({ guide = true }, Modifier.weight(1f, fill = false)) {
                    Text("Caffeine by drink", color = Palette.accent, textAlign = TextAlign.Center)
                }
                if (!details) TextButton({ details = true }, Modifier.weight(1f, fill = false)) {
                    Text(if (recent.isEmpty()) "Add drink name" else "Recent drinks", color = Palette.textSecondary, textAlign = TextAlign.Center)
                }
            }
            if (kind == Intake.CAFFEINE && guide) CaffeineGuide(onPick = {
                drink = it.name
                amount = it.estimate.toDouble()
                details = true
                guide = false
            }) { guide = false }
        }
        if (kind != Intake.WATER && details) {
            TextField(drink, { drink = it.take(50) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Drink name (optional)") })
            if (recent.isNotEmpty()) {
                Text("Your recent drinks", Modifier.fillMaxWidth().padding(top = 12.dp), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    recent.forEach { item ->
                        TextButton({ drink = item.drink; amount = item.amount }) {
                            Text("${item.drink} · ${quickLabel(kind, item.amount)}", color = Palette.textPrimary)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier.fillMaxWidth().cardSurface(shape).clickable { picking = !picking }.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Time", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
            Text(intakeClock().format(time), style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted)
        }
        if (picking) {
            DrinkTimeSheet(time, { time = it }) { picking = false }
        }
        Spacer(Modifier.height(18.dp))
        Button({ onAdd(amount, time, drink.trim()) }, Modifier.ownRow()) {
            Text(if (editing == null) "Add to journal" else "Save changes")
        }
    }
}

@Composable
internal fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) =
    GlassIconButton(onClick, size = 46.dp) {
        Icon(icon, if (icon == Icons.Filled.Add) "Increase amount" else "Decrease amount", Modifier.size(20.dp))
    }

/** A tumbler drawn in glass blue; the water level rises (with a little slosh) with the amount. */
@Composable
private fun Glass(amount: Double) {
    val level by animateFloatAsState((amount / 1000.0).toFloat().coerceIn(0.06f, 1f), spring(dampingRatio = 0.45f, stiffness = 160f), label = "level")
    Canvas(Modifier.size(110.dp, 140.dp)) {
        val topW = size.width
        val botW = size.width * 0.72f
        val glass = Path().apply {
            moveTo(0f, 0f); lineTo(topW, 0f)
            lineTo((topW + botW) / 2, size.height); lineTo((topW - botW) / 2, size.height); close()
        }
        drawPath(glass, Color(0xFF3B82F6).copy(alpha = 0.08f))
        val y = size.height * (1 - level)
        val inset = (topW - botW) / 2 * (1 - (size.height - y) / size.height)
        val water = Path().apply {
            moveTo(inset + 2, y)
            quadraticTo(topW / 2, y - 6.dp.toPx() * (1 - level), topW - inset - 2, y)
            lineTo((topW + botW) / 2 - 2, size.height - 2); lineTo((topW - botW) / 2 + 2, size.height - 2); close()
        }
        drawPath(water, Brush.verticalGradient(listOf(Color(0xFF8CC8FF), Color(0xFF2563EB)), startY = y, endY = size.height))
        drawPath(glass, Color(0xFF3B82F6).copy(alpha = 0.45f), style = Stroke(2.dp.toPx()))
        drawLine(Color.White.copy(alpha = 0.6f), Offset(topW * 0.2f, size.height * 0.12f), Offset(topW * 0.27f, size.height * 0.8f), 3.dp.toPx())
    }
}

// ---------------------------------------------------------------------------------------------
// Customize.
// ---------------------------------------------------------------------------------------------

internal data class CustomizeStart(
    val group: HabitGroup? = null,
    val custom: Boolean = false,
    val editing: CustomTag? = null,
    val habit: Behavior? = null,
    val draft: CustomTag? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomizeJournalSheet(
    enabled: Set<Behavior>, intakeOn: Set<Intake>, details: JournalDetails, options: JournalOptions,
    save: (JournalDetails) -> Unit, saveOptions: (JournalOptions) -> Unit, onToggle: (Behavior) -> Unit,
    onToggleIntake: (Intake) -> Unit, start: CustomizeStart? = null, onDismiss: () -> Unit,
) {
    val tabs = listOf("All", "Automatic") + HabitGroup.entries.map { it.label } + "Custom"
    var tab by rememberSaveable { mutableIntStateOf(if (start?.custom == true) tabs.lastIndex else start?.group?.ordinal?.plus(2) ?: 0) }
    var query by rememberSaveable { mutableStateOf("") }
    var edit by remember { mutableStateOf(start?.editing) }
    var habit by remember { mutableStateOf(start?.habit) }
    var previewDraft by remember { mutableStateOf(start?.draft) }
    var auto by remember { mutableStateOf<AutoTag?>(null) }
    val list = rememberLazyListState()
    val tabScroll = rememberScrollState()
    LaunchedEffect(tab, query) { list.scrollToItem(0) }
    LaunchedEffect(tab) {
        if (tab == tabs.lastIndex) tabScroll.scrollTo(tabScroll.maxValue)
    }
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true), containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding().imePadding()) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(onDismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, "Close customization", tint = Palette.textPrimary)
                }
                Text("Customize Journal", Modifier.padding(horizontal = 48.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                GlassIconButton({ habit = null; edit = CustomTag() }, Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Filled.Add, "Add custom tag", tint = Palette.textPrimary)
                }
            }
            Row(Modifier.horizontalScroll(tabScroll).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs.forEachIndexed { i, t ->
                    val on = i == tab
                    FilterChip(on, { tab = i }, { Text(t) })
                }
            }
            Spacer(Modifier.height(10.dp))
            val shape = RoundedCornerShape(14.dp)
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().cardSurface(shape).padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = Palette.textMuted)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                        cursorBrush = SolidColor(Palette.textPrimary), modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search tags" })
                }
                if (query.isNotEmpty()) IconButton({ query = "" }, Modifier.size(24.dp)) {
                    Icon(Icons.Outlined.Close, "Clear search", tint = Palette.textSecondary)
                }
            }
            Spacer(Modifier.height(8.dp))
            val group = HabitGroup.entries.getOrNull(tab - 2)
            val customTab = tab == tabs.lastIndex
            val term = query.trim()
            val lifestyle = group == HabitGroup.LIFESTYLE
            val common = if (lifestyle) setOf(Behavior.CBD, Behavior.DEVICE_IN_BED, Behavior.MARIJUANA,
                Behavior.MASTURBATION, Behavior.READ_BEFORE_BED, Behavior.SEXUAL_ACTIVITY, Behavior.TOBACCO) else emptySet()
            val habits = Behavior.entries
                .filter { tab == 0 || it.group == group || it in common }
                .filterNot { it == Behavior.ALCOHOL && Intake.ALCOHOL in intakeOn || it == Behavior.HYDRATED && Intake.WATER in intakeOn }
                .filter { it.short.contains(term, true) || it.question.contains(term, true) }
                .sortedWith(compareByDescending<Behavior> { it in common }.thenBy { it.short })
            val automatic = AutoTag.entries.filter { (tab == 0 || tab == 1) &&
                (it.label.contains(term, true) || it.question.contains(term, true)) }
            val tags = details.tags.filter { (tab == 0 || customTab) && it.name.contains(term, true) }.sortedBy { it.name.lowercase() }
            val mood = (tab == 0 || group == HabitGroup.HEALTH) && "Daily mood".contains(term, true)
            val drinks = Intake.entries.filter {
                (tab == 0 || group == HabitGroup.NUTRITION || lifestyle && it != Intake.WATER) && it.label.contains(term, true)
            }.sortedBy { it.label }
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                items(automatic, key = { "auto_${it.name}" }) { tag ->
                    ToggleLine(Icons.Outlined.AutoAwesome, Palette.accent, tag.label, tag.question, tag !in options.hiddenAuto,
                        symbol = tag.symbol, edit = { auto = tag }) { saveOptions(options.toggleAuto(tag)) }
                }
                if (tags.isEmpty() && habits.isEmpty() && automatic.isEmpty() && !mood && drinks.isEmpty()) item {
                    Text(if (term.isBlank()) "No custom tags yet" else "No matching tags",
                        Modifier.fillMaxWidth().padding(top = 22.dp), color = Palette.textSecondary, textAlign = TextAlign.Center)
                    TextButton({ habit = null; edit = CustomTag(name = term.take(48)) }, Modifier.fillMaxWidth()) {
                        Text("Add custom tag", color = Palette.textPrimary)
                    }
                }
                items(tags, key = { it.id }) { tag ->
                    CustomTagToggle(tag, { habit = null; edit = tag }) { save(details.update(tag.copy(enabled = !tag.enabled))) }
                }
                if (mood) item(key = "mood") {
                    ToggleLine(Icons.Outlined.Mood, Palette.accent, "Daily mood", "How are you feeling?", details.moodEnabled, symbol = "🙂") {
                        save(details.copy(moodEnabled = !details.moodEnabled))
                    }
                }
                items(drinks, key = { "i_${it.name}" }) { k ->
                    ToggleLine(k.icon(), k.tint(), k.label, "Track ${k.label.lowercase()} in ${k.unit}", k in intakeOn, symbol = k.symbol()) { onToggleIntake(k) }
                }
                items(habits, key = { it.name }) { b ->
                    ToggleLine(b.icon(), if (details.night(b)) Color(0xFF7C6CF0) else Color(0xFFE0A33A), b.short, b.question, b in enabled,
                        symbol = b.symbol(), edit = {
                            habit = b
                            edit = CustomTag(b.name, b.short, b.symbol(), details.night(b), b in options.pins)
                        }) { onToggle(b) }
                }
            }
        }
    }
    auto?.let { tag ->
        AutomaticTagSheet(tag, tag in options.pinnedAuto, { auto = null }) { pinned ->
            saveOptions(options.pinAuto(tag, pinned))
            auto = null
        }
    }
    edit?.let { tag ->
        val fixed = habit
        TagEditor(tag, details, fixed != null, draftStart = previewDraft,
            onDelete = { save(details.remove(tag.id)); edit = null },
            onSave = { value ->
                if (fixed == null) {
                    save(details.update(if (value.pinned) value.copy(enabled = true) else value))
                    query = ""
                    tab = tabs.lastIndex
                } else {
                    save(details.place(fixed, value.night))
                    if (value.pinned && fixed !in enabled) onToggle(fixed)
                    val pins = if (value.pinned) (options.pins + fixed).distinct() else options.pins - fixed
                    saveOptions(options.copy(pins = pins))
                }
                edit = null; previewDraft = null
            }, onDismiss = { edit = null; previewDraft = null })
    }
}

@Composable
private fun ToggleLine(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, sub: String, on: Boolean, symbol: String? = null, edit: (() -> Unit)? = null, onChange: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (symbol != null) Text(symbol, fontSize = 20.sp) else Icon(icon, null, Modifier.size(17.dp), tint = tint)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (edit != null) IconButton(edit) { Icon(Icons.Outlined.Settings, "Edit $title", tint = Palette.textSecondary) }
        SquishSwitch(on, { onChange() })
    }
}

@Composable
internal fun JournalInsightsSheet(
    state: UiState, details: JournalDetails, end: LocalDate = state.selectedDate, onDismiss: () -> Unit,
) {
    RecoveryInsightsSheet(state, end, details = details, onDismiss = onDismiss)
}
