package dev.watchtracker.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.domain.Behavior
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.GlassMenuSeparator
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.theme.Palette
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

@Composable
internal fun JournalHeader(
    date: LocalDate, today: LocalDate, logged: Set<LocalDate>, complete: Set<LocalDate>,
    select: (LocalDate) -> Unit, insights: () -> Unit, history: () -> Unit,
    notes: () -> Unit, customize: () -> Unit, edit: (JournalEdit) -> Unit, openMenu: Boolean = false,
) {
    var more by remember { mutableStateOf(openMenu) }
    val start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
    val week = List(7) { start.plusDays(it.toLong()) }
    val line = Palette.hairline.copy(alpha = 0.7f)
    val surface = if (Palette.isDark) Palette.surface else Color(0xFFFCFCFD)
    Column(Modifier.fillMaxWidth().background(surface).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClickLabel = "Habit history", onClick = history)) {
                Text("Journal", style = MaterialTheme.typography.headlineSmall, fontSize = 24.sp, color = Palette.textPrimary)
                Text(date.format(DateTimeFormatter.ofPattern("MMM yyyy")), style = MaterialTheme.typography.titleMedium, color = Palette.textSecondary)
            }
            GlassTextButton(insights) {
                Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Insights")
            }
            Box {
                GlassIconButton({ more = true }) { Icon(Icons.Filled.MoreHoriz, "More journal actions") }
                GlassMenu(more, { more = false }) {
                    GlassMenuItem("Customize journal", { more = false; customize() }, icon = Icons.Outlined.Settings)
                    GlassMenuItem("Set default entries", { more = false; edit(JournalEdit.DEFAULTS) }, icon = Icons.Filled.Add)
                    GlassMenuItem("Pinned tags", { more = false; edit(JournalEdit.PINS) }, icon = Icons.Outlined.PushPin)
                    GlassMenuSeparator()
                    GlassMenuItem("Habit history", { more = false; history() })
                    GlassMenuItem("Notes", { more = false; notes() })
                    if (date != today) GlassMenuItem("Today", { more = false; select(today) })
                }
            }
        }
        HorizontalDivider(color = line)
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            week.forEach { day ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(day.format(DateTimeFormatter.ofPattern("EEE")), style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary)
                }
            }
        }
        HorizontalDivider(color = line)
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp)) {
            week.forEach { day ->
                val current = day == date
                val future = day > today
                val done = !future && day in complete
                val partial = !future && day in logged
                val tint by animateColorAsState(when {
                    done -> JGood
                    partial -> Color(0xFFFFBB2D)
                    else -> Color.Transparent
                }, label = "Journal progress")
                val state = when {
                    future -> "Future"
                    done -> "All habits answered"
                    partial -> "Entries recorded"
                    else -> "No entries"
                }
                Box(Modifier.weight(1f).semantics { contentDescription = "$day, $state" }
                    .selectable(current, enabled = !future, role = Role.Tab) { select(day) }, contentAlignment = Alignment.Center) {
                    Column(Modifier.width(38.dp).shadow(if (current) 6.dp else 0.dp, CircleShape)
                        .background(if (current) Palette.surface else Color.Transparent, CircleShape).padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium, color = when {
                            current -> Palette.accent
                            future -> Palette.textMuted
                            else -> Palette.textPrimary
                        })
                        Box(Modifier.size(24.dp).background(
                            Brush.radialGradient(listOf(tint, tint.copy(alpha = tint.alpha * 0.36f))), CircleShape,
                        ).border(1.dp, if (done || partial) tint else line, CircleShape), contentAlignment = Alignment.Center) {
                            if (done || partial) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Color.White)
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = line)
    }
}

internal fun Behavior.symbol(): String = when (this) {
    Behavior.CAFFEINE_LATE -> "☕"
    Behavior.ALCOHOL -> "🍷"
    Behavior.HYDRATED -> "💧"
    Behavior.LATE_MEAL -> "🍽️"
    Behavior.SCREEN_IN_BED, Behavior.DEVICE_IN_BED -> "📱"
    Behavior.READ_BEFORE_BED -> "📖"
    Behavior.SEXUAL_ACTIVITY -> "❣️"
    Behavior.MASTURBATION -> "🙋"
    Behavior.TOBACCO -> "🚬"
    Behavior.MARIJUANA -> "🌲"
    Behavior.KETO_DIET -> "🥑"
    Behavior.LOW_CARBS -> "🥖"
    Behavior.CBD -> "🪴"
    Behavior.STRETCH_MEDITATE, Behavior.MEDITATION -> "🧘"
    Behavior.STRESSFUL_DAY -> "😓"
    Behavior.SICK, Behavior.FEVER -> "🤒"
    Behavior.TRAVEL -> "✈️"
    Behavior.SUNLIGHT, Behavior.VITAMIN_D -> "☀️"
    Behavior.COLD_SHOWER -> "🚿"
    Behavior.NAP -> "😴"
    Behavior.LATE_WORKOUT -> "🏋️"
    Behavior.SUGAR -> "🍬"
    Behavior.SAUNA -> "🧖"
    Behavior.ANIMAL_IN_BEDROOM -> "🐾"
    Behavior.BLUE_LIGHT_GLASSES -> "👓"
    Behavior.BREATHING -> "🌬️"
    Behavior.COOLING_MATTRESS, Behavior.SLEEP_MASK -> "🛏️"
    Behavior.DAIRY -> "🥛"
    Behavior.EAR_PLUGS -> "👂"
    Behavior.FISH_OIL -> "🐟"
    Behavior.GLUTEN_FREE -> "🌾"
    Behavior.HOT_TUB -> "🛁"
    Behavior.ICE_BATH -> "🧊"
    Behavior.FASTING -> "⏳"
    Behavior.HEADACHE, Behavior.CRAMPS -> "🤕"
    Behavior.MASSAGE, Behavior.CHIROPRACTOR -> "💆"
    Behavior.WORK_LATE -> "💻"
    Behavior.ACUPUNCTURE, Behavior.COMPRESSION, Behavior.INJURY -> "🩹"
    else -> "💊"
}
