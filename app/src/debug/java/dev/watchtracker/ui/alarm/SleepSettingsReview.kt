package dev.watchtracker.ui.alarm

import androidx.compose.runtime.*
import dev.watchtracker.data.alarm.AlarmSettings
import dev.watchtracker.data.alarm.AlarmType
import dev.watchtracker.domain.GoalNight
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.ui.components.GoalPage
import dev.watchtracker.ui.components.LocalEnsureDays
import dev.watchtracker.ui.components.SleepGoalSheet
import java.time.LocalDate
import java.time.LocalTime

/** Only sample history and a memory-only alarm. Never request permissions or pin shortcuts here. */
@Composable
internal fun SleepSettingsReview(section: String, close: () -> Unit) = key(section) {
    if (section in listOf("METHOD", "AUTOMATIC", "ANALYZING", "INSUFFICIENT", "ESTIMATE", "MANUAL")) {
        val history = remember {
            val today = LocalDate.now()
            List(if (section == "INSUFFICIENT") 12 else 90) {
                GoalNight(today.minusDays(it.toLong()), 472L + it % 15, 62 + it % 30)
            }
        }
        var settings by remember { mutableStateOf(UserSettings(sleepNeedHours = 7.5, sleepGoalFromHistory = section == "AUTOMATIC")) }
        val page = when (section) {
            "ANALYZING", "INSUFFICIENT", "ESTIMATE" -> GoalPage.HISTORY
            "MANUAL" -> GoalPage.MANUAL
            else -> GoalPage.METHOD
        }
        CompositionLocalProvider(LocalEnsureDays provides {}) {
            SleepGoalSheet(settings, history, section == "ANALYZING", { settings = it }, close, page)
        }
    } else {
        val saved = remember { mutableStateOf(AlarmSettings(AlarmType.REGULAR, LocalTime.of(5, 0), 30,
            bedtime = LocalTime.of(22, 30), needHours = 7.5)) }
        val draft = remember {
            val initial = saved.value.copy(
                type = when (section) {
                    "SMART" -> AlarmType.SMART
                    "NEEDED" -> AlarmType.SLEEP_NEEDED
                    "OFF" -> AlarmType.OFF
                    else -> AlarmType.REGULAR
                },
                wake = if (section in listOf("TIME_SAVED", "TYPES", "SMART_SELECTED", "SMART")) LocalTime.of(6, 0) else saved.value.wake,
            )
            AlarmDraft(saved.value, initial).apply {
                when (section) {
                    "TIME" -> time = initial.wake
                    "TIME_CHANGED" -> time = LocalTime.of(6, 0)
                    "TYPES" -> type = AlarmType.REGULAR
                    "SMART_SELECTED" -> type = AlarmType.SMART
                    "GUIDE" -> guide = 0
                    "GUIDE_SETUP" -> guide = 1
                    "SHORTCUT" -> guide = 2
                }
            }
        }
        CompositionLocalProvider(LocalAlarmPreview provides saved) { AlarmEditor(draft, close) }
    }
}
