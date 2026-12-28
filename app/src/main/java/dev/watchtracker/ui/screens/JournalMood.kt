package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import dev.watchtracker.data.journal.MoodPlacement
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.tween
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.pow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.journal.JournalDay
import dev.watchtracker.data.journal.MoodLog
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.Slider
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

private val moodLabels = listOf("Very unpleasant", "Unpleasant", "Neutral", "Pleasant", "Very pleasant")
private val moodColors = listOf(0xFF7357CF, 0xFF4579D7, 0xFF598FA7, 0xFF14A884, 0xFFE7961A).map { Color(it) }
private val positive = "Amazed Amused Brave Calm Confident Content Excited Grateful Happy Hopeful Joyful Passionate Peaceful Proud Relieved Satisfied Surprised".split(" ")
private val negative = "Angry Annoyed Anxious Ashamed Disappointed Discouraged Embarrassed Frustrated Guilty Hopeless Lonely Overwhelmed Sad Scared Stressed Tired Worried".split(" ")
private val causes = listOf(
    "Community" to Icons.Outlined.Groups, "News" to Icons.Outlined.Newspaper, "Dating" to Icons.Outlined.Favorite,
    "Education" to Icons.Outlined.School, "Family" to Icons.Outlined.Home, "Fitness" to Icons.Outlined.DirectionsRun,
    "Friends" to Icons.Outlined.People, "Health" to Icons.Outlined.MonitorHeart, "Hobbies" to Icons.Outlined.Handyman,
    "Identity" to Icons.Outlined.Person, "Money" to Icons.Outlined.Payments, "Partner" to Icons.Outlined.FavoriteBorder,
    "Sleep" to Icons.Outlined.Bedtime, "Weather" to Icons.Outlined.WbSunny, "Work" to Icons.Outlined.Work,
)
private val timeLabel = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private fun List<String>.toggle(label: String) = if (label in this) this - label else this + label

@Composable
internal fun MoodRow(day: JournalDay, open: () -> Unit) {
    EntryRow(Icons.Outlined.Spa, moodColors[day.latest?.level ?: 2], "Daily mood", open) {
        Text(day.latest?.let { moodLabels[it.level] } ?: "–", color = Palette.textSecondary, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.widthIn(max = 125.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted)
    }
}

@Composable
internal fun JournalAction(text: String, enabled: Boolean = true, action: () -> Unit) {
    Button(action, Modifier.ownRow().heightIn(min = 42.dp), enabled = enabled) { Text(text, fontSize = 16.sp) }
}

private val moodSaver = Saver<MoodLog, String>(
    save = { JournalDay(moods = listOf(it)).encode() },
    restore = { JournalDay.decode(it).latest },
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MoodSheet(
    date: LocalDate,
    day: JournalDay,
    onSave: (JournalDay) -> Unit,
    placement: MoodPlacement,
    onPlace: (MoodPlacement) -> Unit,
    initialPage: Int = 0,
    initialLog: MoodLog? = null,
    close: () -> Unit,
) {
    var page by rememberSaveable(date) { mutableIntStateOf(initialPage) }
    var log by rememberSaveable(date, stateSaver = moodSaver) { mutableStateOf(initialLog ?: MoodLog()) }
    var confirmDelete by rememberSaveable(date) { mutableStateOf(false) }
    var group by rememberSaveable(date) { mutableIntStateOf(if (log.level < 2) 1 else 0) }
    var section by rememberSaveable(date) { mutableStateOf(placement) }
    val existing = day.moods.any { it.id == log.id }
    val haptics = LocalHapticFeedback.current
    val field by animateColorAsState(when {
        page == 0 || page == 4 -> Palette.background
        Palette.isDark -> lerp(Palette.background, moodColors[log.level], .12f)
        log.level == 2 -> Color(0xFFECF0F6)
        log.level == 3 -> Color(0xFFEDF8F4)
        else -> lerp(Color.White, moodColors[log.level], .09f)
    }, label = "mood field")
    val back: () -> Unit = { when (page) {
        0 -> close()
        4 -> page = 0
        else -> page--
    } }
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = field) {
        BackHandler(page != 0, back)
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.93f)
                // Only the colored mood pages paint over the sheet's own glass.
                .then(if (field == Palette.background) Modifier else Modifier.background(Brush.verticalGradient(listOf(field, lerp(field, Palette.surface, .32f), field))))
            .navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().heightIn(min = 50.dp), contentAlignment = Alignment.Center) {
                GlassIconButton(back, Modifier.align(Alignment.CenterStart)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Palette.textPrimary) }
                Text(when {
                    page == 0 -> "Daily mood"
                    page == 4 -> "Mood settings"
                    existing -> "Edit daily mood"
                    else -> "Log daily mood"
                }, modifier = Modifier.padding(horizontal = 48.dp), textAlign = TextAlign.Center,
                    color = Palette.textPrimary, style = MaterialTheme.typography.titleMedium)
                if (page == 0) GlassIconButton({ section = placement; page = 4 }, Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Settings, "Mood settings", tint = Palette.textPrimary)
                }
                if (existing && page in 1..3) GlassIconButton({ confirmDelete = true }, Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Delete, "Delete mood", tint = Palette.textSecondary)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                // Reserve the controls first. Keep scrolling available for unusually large text.
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val compact = maxHeight < 510.dp || scale > 1.2f
                val controls = if (compact) 132.dp + 110.dp * scale else 198.dp + 110.dp * scale
                val formSize = (maxHeight - controls).coerceIn(84.dp, 242.dp)
                AnimatedContent(page, Modifier.fillMaxSize(), transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (fadeIn() + slideInHorizontally { direction * it / 6 }) togetherWith
                        (fadeOut() + slideOutHorizontally { -direction * it / 6 })
                }, label = "mood page") { step ->
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = if (compact && step == 1) 4.dp else 16.dp),
                        horizontalAlignment = if (step == 0) Alignment.Start else Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (compact && step == 1) 5.dp else 12.dp)) {
                        Text(when (step) {
                            0 -> if (date == LocalDate.now()) "Today’s entries" else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                            1 -> "How do you feel?"
                            2 -> "What describes this feeling?"
                            3 -> "What’s influencing your mood?"
                            else -> "Where should daily mood appear?"
                        }, color = Palette.textPrimary, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        when (step) {
                            0 -> {
                                Text("Insights uses your last mood of the day. Neutral moods are skipped.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                                if (day.moods.isEmpty()) Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("No logs yet", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                        Text("Add a mood to see it here.", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                                    }
                                }
                                day.moods.forEach { item ->
                                    val shape = RoundedCornerShape(18.dp)
                                    Row(Modifier.fillMaxWidth().cardSurface(shape).clickable {
                                        log = item
                                        group = if (item.feelings.any { it in negative } || item.level < 2) 1 else 0
                                        page = 1
                                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        MoodForm(item.level, Modifier.size(48.dp))
                                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                            Text(moodLabels[item.level], style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                                            Text((listOf(item.time.format(timeLabel)) + item.feelings + item.causes).joinToString(" · "),
                                                color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                                        }
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Edit mood", tint = Palette.textSecondary)
                                    }
                                }
                            }
                            1 -> {
                                MoodForm(log.level, Modifier.size(formSize))
                                Text(moodLabels[log.level], color = Palette.textPrimary, style = MaterialTheme.typography.headlineSmall)
                                Slider(log.level.toFloat(), { value ->
                                    if (value.roundToInt() != log.level) {
                                        log = log.copy(level = value.roundToInt())
                                        if (log.feelings.isEmpty()) group = if (log.level < 2) 1 else 0
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }, Modifier.semantics { contentDescription = "Mood"; stateDescription = moodLabels[log.level] },
                                    valueRange = 0f..4f, steps = 3)

                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(moodLabels.first(), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                                    Text(moodLabels.last(), Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
                                }
                                TextButton(dev.watchtracker.ui.components.timePickerAction(log.time) {
                                    log = log.copy(time = it)
                                }) { Text("Log time · " + log.time.format(timeLabel), color = Palette.textPrimary) }
                            }
                            2 -> {
                                Segmented(listOf("Positive", "Negative"), group, { group = it })
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                                    (if (group == 0) positive else negative).forEach { word ->
                                        val selected = word in log.feelings
                                        FilterChip(selected, { log = log.copy(feelings = log.feelings.toggle(word)) },
                                            label = { Text(word) })
                                    }
                                }
                            }
                            4 -> {
                                Segmented(MoodPlacement.entries.map { it.label }, section.ordinal, { section = MoodPlacement.entries[it] })
                                Text("This moves the row in your journal. Your saved entries stay on their original dates.",
                                    color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            }
                            else -> causes.chunked(3).forEach { line ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    line.forEach { (word, icon) ->
                                        val checked = word in log.causes
                                        val shape = RoundedCornerShape(16.dp)
                                        Column(Modifier.weight(1f).clip(shape)
                                            .toggleable(checked, role = Role.Checkbox) { log = log.copy(causes = log.causes.toggle(word)) }.padding(4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(Modifier.size(58.dp).clip(shape).background(Palette.surface)
                                                .border(1.dp, Palette.textPrimary.copy(alpha = if (checked) 1f else 0.08f), shape),
                                                contentAlignment = Alignment.Center) { Icon(icon, null, tint = Palette.textPrimary) }
                                            Text(word, Modifier.padding(top = 6.dp), color = Palette.textPrimary, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (page in 1..2) Button({ page += 1 }, Modifier.ownRow().heightIn(min = 42.dp), tint = Palette.textPrimary.copy(alpha = .06f), ink = Palette.textPrimary) {
                Text(if (page == 1) "Add details" else "Continue", fontSize = 16.sp)
            }
            Spacer(Modifier.height(10.dp))
            when (page) {
                0 -> JournalAction("Add log  +") { log = MoodLog(); group = 0; page = 1 }
                4 -> JournalAction("Save") { onPlace(section); page = 0 }
                else -> JournalAction(if (existing) "Save changes" else "Add to journal") {
                    onSave(day.withMood(log))
                    page = 0
                }
            }
        }
        if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this mood?") },
            confirmButton = { TextButton({ onSave(day.withoutMood(log.id)); confirmDelete = false; page = 0 }, destructive = true) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } })
    }
}

// Sample the five silhouettes once. Adjacent contours share vertices so that even a
// quick drag across several stops interpolates continuously without restarting a loop.
private const val samples = 240
private const val layers = 8
private val highlights = listOf(0xFFDB9BFF, 0xFF8FBCFF, 0xFFABE4ED, 0xFFB2EF90, 0xFFFFE873).map { Color(it) }
private val contours by lazy {
    Array(5) { level ->
        Array(layers) { layer ->
            val depth = layer.toDouble() / (layers - 1)
            Array(samples) { index ->
                val theta = 2 * PI * index / samples
                val a = theta - PI / 2
                val turn = theta + depth * .45
                val shape = when (level) {
                    0 -> .67 + .33 * ((1 + cos(12 * turn)) / 2).pow(2.5)
                    1 -> .84 + .16 * cos(7 * turn)
                    2 -> .94 + .035 * cos(3 * theta + depth * PI)
                    3 -> .875 + .125 * cos(5 * turn)
                    else -> .65 + .35 * ((1 + cos(9 * turn)) / 2).pow(.65)
                }
                val r = .49 * (1.0 - depth * .72) * (shape + (.95 - shape) * depth * depth)
                Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat())
            }
        }
    }
}

@Composable
private fun MoodForm(level: Int, modifier: Modifier) {
    val position by animateFloatAsState(level.toFloat(), tween(340), label = "mood shape")
    val outline = remember { Path() }
    val dark = Palette.isDark
    Canvas(modifier) {
        val from = position.toInt().coerceIn(0, 3)
        val mix = position - from
        val base = lerp(moodColors[from], moodColors[from + 1], mix)
        val light = lerp(highlights[from], highlights[from + 1], mix)
        val d = size.minDimension
        val edge = lerp(base, Color.Black, if (dark) .08f else .18f)
        val pigment = Brush.linearGradient(
            listOf(light, base, edge), center - Offset(.32f, .34f) * d, center + Offset(.22f, .34f) * d,
        )
        val sheen = Brush.linearGradient(
            listOf(Color.White.copy(alpha = .88f), Color.White.copy(alpha = .09f), light.copy(alpha = .50f)),
            center - Offset(.12f, .32f) * d, center + Offset(.19f, .33f) * d,
        )
        val hairline = Stroke(width = (.003f * d).coerceAtLeast(1f))
        val forms = contours
        for (layer in 0 until layers step if (d < 80.dp.toPx()) 2 else 1) {
            outline.rewind()
            val start = forms[from][layer]
            val end = forms[from + 1][layer]
            for (i in start.indices) {
                val point = center + androidx.compose.ui.geometry.lerp(start[i], end[i], mix) * d
                if (i == 0) outline.moveTo(point.x, point.y) else outline.lineTo(point.x, point.y)
            }
            outline.close()
            drawPath(outline, pigment, alpha = if (layer == 0) .32f else .22f)
            drawPath(outline, sheen, style = hairline)
        }
    }
}
