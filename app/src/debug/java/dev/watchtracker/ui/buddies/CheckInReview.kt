package dev.watchtracker.ui.buddies

import androidx.compose.runtime.*
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Routine
import java.time.LocalDate
import java.time.LocalTime

/** Uses the live sheet and editor. Neither the buddy store nor sort preferences are touched. */
@Composable
internal fun CheckInReview(section: String, close: () -> Unit) {
    key(section) {
        val today = remember { LocalDate.now() }
        val exercise = remember {
            Routine("exercise", LocalTime.of(9, 0), name = "Exercise reminder", task = "Daily exercise", endDate = today.plusDays(2))
        }
        var atom by remember {
            val enabled = section != "OFF"
            val now = LocalTime.now().withSecond(0).withNano(0)
            val routines = buildList {
                add(Routine("phone", now.plusHours(1), task = "Remind me to put my phone down.", name = "Phone Down Reminder", enabled = enabled))
                add(Routine("water", now.plusHours(17), task = "Ask how much water I drank.", name = "Hydration Check-in", enabled = enabled))
                if (section in setOf("CREATED", "EDIT")) add(exercise)
            }
            mutableStateOf(Buddies.builtIns.first { it.id == Buddies.ATOM }.copy(routines = routines))
        }
        val start = remember {
            CheckInStart(
                alphabetical = section == "ALPHA",
                pendingSort = when (section) {
                    "SORT" -> false
                    "SORT_ALPHA" -> true
                    else -> null
                },
                draft = when (section) {
                    "CREATE" -> exercise.copy(name = "", task = "", endDate = null)
                    "DATE", "DATE_SELECTED" -> exercise.copy(endDate = null)
                    "FILLED", "EDIT" -> exercise
                    else -> null
                },
                calendarDate = when (section) {
                    "DATE" -> today
                    "DATE_SELECTED" -> today.plusDays(2)
                    else -> null
                },
            )
        }
        CheckInSheet(listOf(atom), consent = true, defaultBuddy = atom.id, save = { atom = it },
            persistSort = false, start = start, close = close)
    }
}
