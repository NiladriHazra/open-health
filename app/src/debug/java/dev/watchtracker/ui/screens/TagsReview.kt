package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.journal.*
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.HabitGroup
import dev.watchtracker.domain.JournalEntry
import java.time.LocalDate
import java.time.ZoneId

/** Same journal and sheets, all writes scoped to this preview. */
@Composable
internal fun TagsReview(section: String, close: () -> Unit) {
    key(section) {
        val date = remember { LocalDate.now() }
        val start = remember { tagsStart(section, date) }
        var journal by remember {
            mutableStateOf((0L..5L).map { days ->
                JournalEntry(date.minusDays(days), mapOf(Behavior.SUGAR to true, Behavior.KETO_DIET to false,
                    Behavior.LOW_CARBS to false, Behavior.DEVICE_IN_BED to true, Behavior.LATE_MEAL to false))
            })
        }
        JournalContent(UiState(journal = journal), { updated ->
            journal = journal.filterNot { it.date == updated.date } + updated
        }, 16.dp, close, start)
    }
}

private fun tagsStart(section: String, today: LocalDate): JournalStart {
    val read = Behavior.READ_BEFORE_BED
    val reading = CustomTag(read.name, read.short, read.symbol(), night = true)
    val named = CustomTag("sleep", "Sleep Medication", "😴", enabled = false)
    val fresh = CustomTag("new")
    val enabled = setOf(Behavior.SUGAR, Behavior.KETO_DIET, Behavior.LOW_CARBS, Behavior.DEVICE_IN_BED, Behavior.LATE_MEAL) +
        if (section in setOf("LIFESTYLE", "CUSTOMIZE", "JOURNAL")) emptySet() else setOf(read, Behavior.SEXUAL_ACTIVITY)
    val options = JournalOptions(
        pins = if (section == "PINNED") listOf(read) else emptyList(),
        defaults = if (section == "DEFAULTS_SET") mapOf(Behavior.DEVICE_IN_BED to false, read to true,
            Behavior.SEXUAL_ACTIVITY to false, Behavior.SUGAR to true, Behavior.LATE_MEAL to false, Behavior.LOW_CARBS to false) else emptyMap(),
    )
    val time = today.atTime(10, 30).atZone(ZoneId.systemDefault()).toInstant()
    if (section == "DRINKS") return JournalStart(
        setOf(Behavior.SUGAR), JournalOptions(), JournalDetails(),
        listOf(IntakeEntry("water", Intake.WATER, 725.2, time)),
    )
    return JournalStart(
        enabled, options, JournalDetails(
            nightOverrides = if (section == "DAYTIME_SAVED") setOf(read.name) else emptySet(),
            tags = if (section == "CUSTOM") listOf(named) else emptyList(),
            days = mapOf(today to JournalDay(moods = listOf(MoodLog("mood", time = java.time.LocalTime.of(10, 15), level = 3)))),
        ),
        listOf(IntakeEntry("water", Intake.WATER, 1500.0, time), IntakeEntry("coffee", Intake.CAFFEINE, 90.0, time),
            IntakeEntry("alcohol", Intake.ALCOHOL, 0.0, time)),
        menu = section == "MENU", firstItem = if (section in setOf("ADDED", "DAYTIME_SAVED")) 5 else 0,
        editing = when (section) {
            "PINS" -> JournalEdit.PINS
            "DEFAULTS", "DEFAULTS_SET" -> JournalEdit.DEFAULTS
            else -> null
        },
        customize = when (section) {
            "CUSTOMIZE" -> CustomizeStart()
            "LIFESTYLE", "ENABLED" -> CustomizeStart(group = HabitGroup.LIFESTYLE)
            "NEW" -> CustomizeStart(editing = fresh)
            "SYMBOL" -> CustomizeStart(editing = fresh.copy(symbol = "😴"))
            "NAMED" -> CustomizeStart(editing = fresh.copy(symbol = "😴", name = named.name))
            "CUSTOM" -> CustomizeStart(custom = true)
            "NIGHTTIME", "DAYTIME" -> CustomizeStart(group = HabitGroup.LIFESTYLE, editing = reading, habit = read,
                draft = reading.copy(night = section == "NIGHTTIME"))
            "PIN", "PIN_SELECTED" -> CustomizeStart(group = HabitGroup.LIFESTYLE, editing = reading, habit = read,
                draft = reading.copy(pinned = section == "PIN_SELECTED"))
            else -> null
        },
    )
}
