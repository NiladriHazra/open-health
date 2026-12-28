package dev.watchtracker.ui.alarm

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.alarm.AlarmHaptic
import dev.watchtracker.data.alarm.AlarmSettings
import dev.watchtracker.data.alarm.AlarmType
import dev.watchtracker.data.alarm.SleepAlarm
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TimeInput
import dev.watchtracker.ui.theme.Heading
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Night = Color(0xFF283761)
private val NightCard = Color(0xFF3D4C77)
private val NightLine = Color.White.copy(alpha = 0.15f)
private val Soft = Color(0xFFD6DFF6)
private val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

internal class AlarmDraft(val saved: AlarmSettings, initial: AlarmSettings) {
    var value by mutableStateOf(initial)
    var type by mutableStateOf<AlarmType?>(null)
    var time by mutableStateOf<LocalTime?>(null)
    var guide by mutableStateOf<Int?>(null)
}

@Composable
fun SleepAlarmSheet(bedtime: LocalTime?, needHours: Double, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val preview = LocalAlarmPreview.current
    val draft = remember {
        val saved = preview?.value ?: SleepAlarm.load(context)
        val initial = saved.copy(
            bedtime = if (saved.type == AlarmType.SLEEP_NEEDED) saved.bedtime ?: bedtime else bedtime ?: saved.bedtime,
            needHours = needHours,
            type = if (saved.type == AlarmType.OFF) AlarmType.REGULAR else saved.type)
        AlarmDraft(saved, initial)
    }
    AlarmEditor(draft, onDismiss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlarmEditor(draft: AlarmDraft, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val preview = LocalAlarmPreview.current
    val clock = if (DateFormat.is24HourFormat(context)) DateTimeFormatter.ofPattern("HH:mm") else fmt
    var canSchedule by remember { mutableStateOf(preview != null || SleepAlarm.canSchedule(context)) }
    var error by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        canSchedule = preview != null || SleepAlarm.canSchedule(context)
    }
    val s = draft.value
    val needed = s.type == AlarmType.SLEEP_NEEDED
    val off = s.type == AlarmType.OFF
    val changed = when {
        off -> draft.saved.type != AlarmType.OFF
        !canSchedule -> false
        needed -> s != draft.saved
        else -> s.copy(bedtime = draft.saved.bedtime, needHours = draft.saved.needHours) != draft.saved
    }
    OpenHealthBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Night, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.94f).navigationBarsPadding()
            .background(Brush.verticalGradient(listOf(Night, Color(0xFF4F557B), Night))),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        val rnd = java.util.Random(9)
                        repeat(42) {
                            drawCircle(Color.White.copy(alpha = .15f + rnd.nextFloat() * .35f), .5.dp.toPx() + rnd.nextFloat(),
                                Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height))
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 14.dp)) {
                        Text("Sleep alarm settings", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(18.dp))
                        Icon(Icons.Outlined.Alarm, null, Modifier.size(32.dp))
                        Row(Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = !off,
                            onClickLabel = if (needed) "Change bedtime" else "Change wake-up time") {
                            draft.time = if (needed) s.goalBedtime() else s.wake
                        }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(when (s.type) {
                                AlarmType.SMART -> "${clock.format(s.startTime())} – ${clock.format(s.wake)}"
                                AlarmType.OFF -> "Off"
                                else -> clock.format(s.ringTime())
                            }, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium,
                                fontSize = if (s.type == AlarmType.SMART) 24.sp else 32.sp), textAlign = TextAlign.Center)
                            if (!off) Icon(Icons.Filled.KeyboardArrowDown, null, tint = Soft)
                        }
                        if (!off) Text(if (needed) "Bedtime · ${clock.format(s.goalBedtime())}" else "Wake-up time", color = Soft)
                    }
                }
                Label("Alarm type")
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(NightCard)
                    .clickable { draft.type = s.type }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.type.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Filled.KeyboardArrowDown, "Change alarm type", tint = Soft)
                }
                Text(s.type.detail.replace("your wake-up window", "${clock.format(s.startTime())} – ${clock.format(s.wake)}"),
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 9.dp), color = Soft,
                    style = MaterialTheme.typography.bodySmall)
                if (needed) {
                    val mins = java.time.Duration.between(s.goalBedtime(), s.ringTime()).toMinutes().let { if (it < 0) it + 1440 else it }
                    GlassTextButton({ draft.time = s.goalBedtime() }) {
                        Text("Edit bedtime · ${mins / 60}h ${mins % 60}m until alarm")
                    }
                }
                if (s.type == AlarmType.SMART) {
                    Label("Wake-up window")
                    Options((listOf(10, 15, 20, 30) + s.windowMin).distinct().sorted(), s.windowMin, { "$it mins" }) {
                        draft.value = s.copy(windowMin = it)
                    }
                }
                if (!off) {
                    Label("Alarm haptic")
                    Options(AlarmHaptic.entries, s.haptic, { it.label }) { draft.value = s.copy(haptic = it) }
                    Box(Modifier.padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(NightCard)) {
                        QuietSettings()
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(Night).padding(horizontal = 18.dp).padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton({ draft.guide = 0 }) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(17.dp), tint = Soft)
                    Spacer(Modifier.width(6.dp))
                    Text("How to use the sleep alarm", color = Soft)
                }
                if (error) Text("Couldn’t save the alarm. Check your permissions and retry.", color = Color(0xFFFFD6C5))
                if (!canSchedule && android.os.Build.VERSION.SDK_INT >= 31 && !off) {
                    AlarmButton("Allow alarms in Android settings") {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:" + context.packageName))
                        runCatching { context.startActivity(intent) }.onFailure { error = true }
                    }
                } else AlarmButton(if (off) "Turn off alarm" else "Save alarm", changed) {
                    runCatching {
                        if (preview == null) SleepAlarm.save(context, s) else preview.value = s
                    }.onSuccess { onDismiss() }.onFailure { error = true }
                }
            }
        }
        draft.type?.let { selected ->
            AlarmOverlay("Select alarm type", { draft.type = null }) {
                Options(listOf(AlarmType.SMART, AlarmType.REGULAR, AlarmType.SLEEP_NEEDED, AlarmType.OFF), selected, { it.label }) {
                    draft.type = it
                }
                AlarmButton("Done") {
                    draft.value = s.copy(type = selected)
                    draft.type = null
                }
            }
        }
        draft.time?.let { time ->
            AlarmOverlay(if (needed) "Bedtime" else "Wake-up time", { draft.time = null }) {
                val picker = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(context))
                dev.watchtracker.ui.components.PlatformTimeInput(picker, forceDark = true) {
                    TimeInput(picker)
                }
                AlarmButton("Done") {
                    val selected = LocalTime.of(picker.hour, picker.minute)
                    draft.value = if (needed) s.copy(bedtime = selected) else s.copy(wake = selected)
                    draft.time = null
                }
            }
        }
        draft.guide?.let { page -> AlarmOverlay("Sleep alarms", { draft.guide = null }) { AlarmGuide(page) { draft.guide = null } } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmOverlay(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Night, contentColor = Color.White,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp).padding(bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun AlarmGuide(initial: Int, close: () -> Unit) {
    val pager = rememberPagerState(initialPage = initial, pageCount = { 3 })
    val scope = rememberCoroutineScope()
    HorizontalPager(pager, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
        Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (page == 1) AlarmPhoneIllustration()
            else Icon(if (page == 0) Icons.Outlined.Alarm else Icons.Outlined.Home, null,
                Modifier.size(82.dp).background(NightCard, CircleShape).padding(18.dp))
            Text(listOf("Pick an alarm", "Set it on your phone", "Add a shortcut")[page],
                style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            if (page == 0) {
                AlarmType.entries.forEach { Text("${it.label} • ${it.detail}", Modifier.fillMaxWidth(), color = Soft,
                    style = MaterialTheme.typography.bodyMedium) }
            } else if (page == 1) {
                Text("In Sleep, choose a time and tap Save alarm.",
                    color = Soft, textAlign = TextAlign.Center)
                Text("Allow alarms and notifications. Smart alarms also need heart rate in Health Connect.",
                    color = Soft, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            } else {
                Text("Find this later in Profile → Shortcuts.",
                    color = Soft, textAlign = TextAlign.Center)
                Column(Modifier.clip(RoundedCornerShape(16.dp)).background(NightCard)) {
                    SleepAlarmShortcut()
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = NightLine)
                    QuietSettings()
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        repeat(3) { Box(Modifier.size(7.dp).background(if (pager.currentPage == it) Color.White else NightCard, CircleShape)) }
    }
    AlarmButton(if (pager.currentPage == 2) "Done" else "Continue") {
        if (pager.currentPage == 2) close() else scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(2)) }
    }
}

/** Decorative sample of the phone editor. It never reads the member’s wake-up time. */
@Composable
private fun AlarmPhoneIllustration() {
    val bezel = RoundedCornerShape(24.dp)
    val display = RoundedCornerShape(19.dp)
    val chrome = Brush.linearGradient(listOf(Color(0xFFE1E7F4), Color(0xFF7181A6), Color(0xFFB2BED5)))
    Box(Modifier.fillMaxWidth().height(224.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Brush.radialGradient(listOf(Color(0x557B9FFF), Color.Transparent), radius = size.minDimension * .55f),
                radius = size.minDimension * .55f)
        }
        Box(Modifier.size(116.dp, 210.dp).shadow(14.dp, bezel).background(chrome, bezel).padding(1.dp)
            .background(Color(0xFF0C101C), bezel).padding(4.dp).clip(display)) {
            Image(painterResource(dev.watchtracker.R.drawable.sleep_horizon), null, Modifier.matchParentSize(),
                contentScale = ContentScale.Crop, alignment = BiasAlignment(.5f, 0f))
            Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp).size(6.dp).background(Color.Black, CircleShape))
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Outlined.Alarm, null, Modifier.size(22.dp))
                Text("7:00", style = TextStyle(fontSize = with(LocalDensity.current) { 27.dp.toSp() },
                    fontFamily = Heading, fontWeight = FontWeight.Medium))
                Text("Wake-up time", style = TextStyle(fontSize = with(LocalDensity.current) { 9.dp.toSp() }), color = Soft)
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp).clip(CircleShape)
                .background(Color.White).padding(horizontal = 15.dp, vertical = 5.dp)) {
                Text("Save alarm", style = TextStyle(fontSize = with(LocalDensity.current) { 9.dp.toSp() }), color = Night)
            }
        }
    }
}

@Composable
private fun AlarmButton(text: String, enabled: Boolean = true, action: () -> Unit) {
    val bg by animateColorAsState(if (enabled) Color.White else NightCard, label = "alarm-action")
    Button(action, Modifier.ownRow().heightIn(min = 42.dp), enabled = enabled, tint = bg, ink = Night) {
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Label(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp, start = 4.dp),
        style = MaterialTheme.typography.labelLarge, color = Soft)
}

@Composable
private fun <T> Options(items: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = item == selected
            val shape = RoundedCornerShape(14.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = if (on) .12f else .05f))
                .border(1.dp, if (on) Color.White else NightLine, shape)
                .selectable(selected = on, role = Role.RadioButton) { onPick(item) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(label(item), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = Color.White)
                if (on) Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = Color.White)
            }
        }
    }
}

/** A row for the Sleep screen: the alarm's state, tapping opens the settings. */
@Composable
fun SleepAlarmRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    val preview = LocalAlarmPreview.current
    var saved by remember { mutableStateOf(preview?.value ?: SleepAlarm.load(context)) }
    androidx.compose.runtime.DisposableEffect(context, preview) {
        val stop = if (preview == null) SleepAlarm.observe(context) { saved = it } else null
        onDispose { stop?.invoke() }
    }
    val s = preview?.value ?: saved
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(listOf(Night, NightCard))).clickable(role = Role.Button, onClick = onOpen).pressSquish(0.98f).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Alarm, null, Modifier.size(20.dp), tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Sleep alarm", style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = Color.White)
            Text(
                if (s.type == AlarmType.OFF) "Off · set a smart wake-up" else "${s.type.label} · ${if (s.type == AlarmType.SMART) fmt.format(s.wake.minusMinutes(s.windowMin.toLong())) + " - " else ""}${fmt.format(s.ringTime())}",
                style = TextStyle(fontSize = 13.sp), color = Soft,
            )
        }
        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(20.dp).androidRotate(-90f), tint = Soft)
    }
}

private fun Modifier.androidRotate(deg: Float) = this.rotate(deg)
