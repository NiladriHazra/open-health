package dev.watchtracker.ui.screens

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import dev.watchtracker.ui.components.cardSurface
import android.content.Context
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.calendar.calendarKey
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.ui.buddies.BuddyAvatar
import dev.watchtracker.ui.components.CardPill
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.ZoneId

/** Share the account's existing one-hour pause with the forecast sheet. */
internal class AtomSnooze(val key: String, private val prefs: android.content.SharedPreferences?) {
    var until by mutableLongStateOf(prefs?.getLong(key, 0L) ?: 0L)
        private set

    fun pause(end: Long) {
        until = end
        prefs?.edit()?.putLong(key, end)?.apply()
    }
}

@Composable
internal fun rememberAtomSnooze(account: String?, preview: Boolean): AtomSnooze {
    val context = LocalContext.current
    return remember(context, account, preview) {
        val prefs = if (preview) null else context.getSharedPreferences("atom_intelligence", Context.MODE_PRIVATE)
        AtomSnooze("later_" + calendarKey(account ?: "on_device"), prefs)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AtomTodayCard(
    state: UiState,
    onOpen: (Detail) -> Unit,
    onJournal: () -> Unit,
    forecast: dev.watchtracker.data.weather.WeatherForecast? = null,
    weatherArea: String? = null,
    onSchedule: () -> Unit,
) {
    if (!state.ai.ready || !rememberAtomFollowUps()) return
    val context = LocalContext.current
    val sample = LocalCalendarSample.current
    val preview = isAtomPreview() || LocalTodayPreview.current != null || sample != null
    val now = if (sample != null) java.time.ZonedDateTime.now(sample.clock)
        else rememberMinuteTicker().atZone(ZoneId.systemDefault())
    val today = now.toLocalDate()
    if (today != state.selectedDate) return
    val snooze = rememberAtomSnooze(state.account?.sub, preview)
    val snoozeKey = snooze.key
    if (now.toEpochSecond() < snooze.until) return
    val version by ActivityStatusStore.version.collectAsState()
    val status = remember(context, preview, version, today) {
        if (preview) ActivityStatus.ACTIVE else ActivityStatusStore.schedule(context, today).status
    }
    val use24h = DateFormat.is24HourFormat(context)
    val plan = remember(now, status, use24h, state, forecast) { atomTodayPlan(state, now, status, use24h, forecast) } ?: return
    val buddy = state.ai.buddy(Buddies.ATOM) ?: return
    var why by rememberSaveable(snoozeKey, today, plan.action, plan.heading) { mutableStateOf(false) }
    var showSteps by rememberSaveable(snoozeKey, today) { mutableStateOf(false) }
    var showCalendar by rememberSaveable(snoozeKey, today) { mutableStateOf(false) }
    // Keep calendar access behind a tap. The existing sheet rechecks permission and selected sources.
    val link = if (plan.canPlanTime || showCalendar) rememberCalendarLink(preview) else null
    val calendar = plan.canPlanTime && link != null && link.allowed && link.selected.isNotEmpty()
    if (showCalendar && link != null) AtomCalendarSheet(link, CalendarPage.FREE_TIME, { showCalendar = false })
    if (showSteps) ReadingHistory(stepCount, state.days, today) { showSteps = false }
    val open: () -> Unit = {
        when (plan.action) {
            TodayAction.SCHEDULE -> onSchedule()
            TodayAction.JOURNAL -> onJournal()
            TodayAction.ACTIVITY -> onOpen(Detail.ACTIVITIES)
            TodayAction.SLEEP -> onOpen(Detail.SLEEP)
            TodayAction.RECOVERY -> onOpen(Detail.RECOVERY)
            TodayAction.WEEK -> onOpen(Detail.WEEKLY)
            TodayAction.STEPS -> if (calendar) showCalendar = true else showSteps = true
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).cardSurface()) {
        Row(Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = if (why) "Hide the reason" else "Why this suggestion") { why = !why }
            .semantics { stateDescription = if (why) "Expanded" else "Collapsed" }
            .padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BuddyAvatar(buddy, 28.dp)
            Column(Modifier.weight(1f)) {
                val heading = if (plan.weather != null && weatherArea != null) weatherArea else plan.heading
                Text(heading, color = Palette.textSecondary, style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(plan.title, color = Palette.textPrimary, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            CardPill(if (calendar) "Find time" else plan.action.label, open, quiet = true)
        }
        AnimatedVisibility(why) {
            Column(Modifier.padding(start = 54.dp, end = 12.dp, bottom = 4.dp)) {
                Text(plan.reason, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                TextButton(onClick = {
                    snooze.pause(now.plusHours(1).toEpochSecond())
                    Toast.makeText(context, "Suggestions paused for an hour", Toast.LENGTH_SHORT).show()
                }, contentPadding = PaddingValues(vertical = 8.dp)) { Text("Pause for an hour", color = Palette.textPrimary) }
            }
        }
    }
}
