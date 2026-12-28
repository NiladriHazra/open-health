package dev.watchtracker.ui.screens

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.IntakeEntry
import dev.watchtracker.data.journal.IntakeLog
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Uses only sample records and in-memory options. No journal file, preference or widget writes. */
@Composable
internal fun IntakeReview(route: String, close: () -> Unit) {
    val kind = Intake.entries.firstOrNull { it.name == route.substringBefore('_').uppercase() } ?: Intake.ALCOHOL
    val stage = route.substringAfter('_').uppercase()
    val date = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val amount = when (kind) {
        Intake.WATER -> 350.0
        Intake.CAFFEINE -> if (stage == "ADJUSTED") 90.0 else 70.0
        Intake.ALCOHOL -> if (stage in setOf("EDIT", "HALF", "PRESET", "PRESET_CHANGED", "HALF_SAVED")) 1.5 else 2.0
    }
    val example = IntakeEntry("preview", kind, amount, date.atTime(if (kind == Intake.CAFFEINE) LocalTime.of(9, 18) else LocalTime.of(13, 17)).atZone(zone).toInstant())
    var encoded by rememberSaveable(route) {
        mutableStateOf(IntakeLog.encode(if (stage in setOf("EMPTY", "ADD", "DOUBLE", "TIME", "TIME_CHANGED", "TIMED", "GUIDE", "ADJUSTED", "HALF")) emptyList() else listOf(example)))
    }
    val entries = remember(encoded) { IntakeLog.decode(encoded) }
    var options by remember(route) {
        mutableStateOf(DrinkOptions(kind.quick, alcoholLimit = if (stage == "PROGRESS") 2.0 else null))
    }
    val initialPage = when (stage) {
        "GUIDE" -> IntakePage.GUIDE
        "ADD", "DOUBLE", "ADJUSTED", "HALF", "TIMED" -> IntakePage.CUSTOM
        "TIME", "TIME_CHANGED" -> IntakePage.TIME
        "EDIT" -> IntakePage.EDIT
        "SETTINGS", "PRESET", "PRESET_CHANGED", "LIMIT", "NIGHT", "TARGET", "LIMIT_EMPTY", "LIMIT_TYPED" -> IntakePage.SETTINGS
        "INTENT" -> IntakePage.INTENT
        else -> IntakePage.LOG
    }
    val draft = when (stage) {
        "PRESET_CHANGED" -> options.copy(quick = 1.5)
        "TARGET" -> options.copy(alcoholTarget = 0.0)
        "LIMIT_EMPTY" -> options.copy(alcoholTarget = 0.0)
        "LIMIT", "NIGHT", "LIMIT_TYPED" -> options.copy(alcoholLimit = 2.0, night = stage == "NIGHT")
        else -> options
    }
    val clock = when (stage) {
        "TIME", "DOUBLE" -> LocalTime.of(14, 17)
        "TIME_CHANGED", "TIMED" -> example.time.atZone(zone).toLocalTime()
        "ADJUSTED" -> LocalTime.of(17, 2)
        else -> null
    }
    val put: (IntakeEntry) -> Unit = { encoded = IntakeLog.encode(IntakeLog.put(entries, it, zone)) }
    IntakePanel(kind, date, kind.goal, 0.0, entries, options, { options = it }, put, put,
        remove = { id -> encoded = IntakeLog.encode(entries.filterNot { it.id == id }) },
        initialPage = initialPage, initialAmount = if (stage in setOf("DOUBLE", "TIME", "TIME_CHANGED", "TIMED", "HALF", "ADJUSTED")) amount else kind.quick,
        initialOptions = draft, initialTime = clock, initialExpanded = stage != "COLLAPSED",
        editDailyAmount = stage == "LIMIT_EMPTY" || stage == "LIMIT_TYPED", onDismiss = close)
}
