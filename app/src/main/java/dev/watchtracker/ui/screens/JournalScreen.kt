package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.HotTub
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Sick
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import dev.watchtracker.UiState
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.data.journal.JournalDay
import dev.watchtracker.data.journal.JournalDetails
import dev.watchtracker.data.journal.JournalDetailStore
import dev.watchtracker.data.journal.IntakeStore
import dev.watchtracker.data.journal.IntakeEntry
import dev.watchtracker.data.journal.IntakeLog
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.HabitGroup
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal val JGood = Color(0xFF2BC48A)
internal val JBad = Color(0xFFF2803A)
internal val JBlue = Color(0xFF3B82F6)

/** Which manual habits show in the journal; the rest live in Customize. */
internal object JournalPrefs {
    private const val KEY = "journal_enabled"
    val DEFAULT = setOf(
        Behavior.ALCOHOL, Behavior.SUGAR, Behavior.SUNLIGHT, Behavior.STRESSFUL_DAY, Behavior.CREATINE,
        Behavior.CAFFEINE_LATE, Behavior.LATE_MEAL, Behavior.SCREEN_IN_BED, Behavior.DEVICE_IN_BED,
    )

    fun load(context: android.content.Context): Set<Behavior> =
        context.getSharedPreferences("journal", android.content.Context.MODE_PRIVATE).getStringSet(KEY, null)
            ?.mapNotNull { runCatching { Behavior.valueOf(it) }.getOrNull() }?.toSet() ?: DEFAULT

    fun save(context: android.content.Context, set: Set<Behavior>) =
        context.getSharedPreferences("journal", android.content.Context.MODE_PRIVATE).edit().putStringSet(KEY, set.map { it.name }.toSet()).apply()

    fun intakeOn(context: android.content.Context, kind: Intake): Boolean =
        context.getSharedPreferences("journal", android.content.Context.MODE_PRIVATE).getBoolean("intake_${kind.name}", true)

    fun setIntake(context: android.content.Context, kind: Intake, on: Boolean) =
        context.getSharedPreferences("journal", android.content.Context.MODE_PRIVATE).edit().putBoolean("intake_${kind.name}", on).apply()
}

internal fun Behavior.icon(): ImageVector = when (this) {
    Behavior.ALCOHOL -> Icons.Outlined.LocalBar
    Behavior.CAFFEINE_LATE -> Icons.Outlined.Coffee
    Behavior.HYDRATED -> Icons.Outlined.WaterDrop
    Behavior.LATE_MEAL, Behavior.SUGAR, Behavior.DAIRY, Behavior.GLUTEN_FREE, Behavior.FASTING -> Icons.Outlined.Restaurant
    Behavior.SCREEN_IN_BED, Behavior.DEVICE_IN_BED, Behavior.WORK_LATE, Behavior.BLUE_LIGHT_GLASSES -> Icons.Outlined.PhoneAndroid
    Behavior.READ_BEFORE_BED -> Icons.Outlined.MenuBook
    Behavior.STRETCH_MEDITATE, Behavior.MEDITATION, Behavior.BREATHING -> Icons.Outlined.SelfImprovement
    Behavior.STRESSFUL_DAY -> Icons.Outlined.Psychology
    Behavior.SICK, Behavior.FEVER, Behavior.HEADACHE, Behavior.CRAMPS -> Icons.Outlined.Sick
    Behavior.TRAVEL -> Icons.Outlined.Flight
    Behavior.SUNLIGHT -> Icons.Outlined.WbSunny
    Behavior.COLD_SHOWER, Behavior.ICE_BATH -> Icons.Outlined.AcUnit
    Behavior.SAUNA, Behavior.HOT_TUB -> Icons.Outlined.HotTub
    Behavior.NAP, Behavior.SLEEP_MASK, Behavior.EAR_PLUGS, Behavior.COOLING_MATTRESS, Behavior.MELATONIN -> Icons.Outlined.Bedtime
    Behavior.LATE_WORKOUT -> Icons.Outlined.FitnessCenter
    Behavior.ANIMAL_IN_BEDROOM -> Icons.Outlined.Pets
    Behavior.INJURY, Behavior.CHIROPRACTOR, Behavior.ACUPUNCTURE, Behavior.COMPRESSION, Behavior.MASSAGE -> Icons.Outlined.Healing
    else -> when (group) {
        HabitGroup.MEDICATION -> Icons.Outlined.Medication
        HabitGroup.RECOVERY -> Icons.Outlined.Spa
        HabitGroup.HEALTH -> Icons.Outlined.Favorite
        else -> Icons.Outlined.AutoAwesome
    }
}

internal fun Intake.symbol() = when (this) { Intake.WATER -> "💧"; Intake.CAFFEINE -> "☕"; Intake.ALCOHOL -> "🍷" }

internal fun Intake.icon(): ImageVector = when (this) {
    Intake.CAFFEINE -> Icons.Outlined.Coffee
    Intake.WATER -> Icons.Outlined.WaterDrop
    Intake.ALCOHOL -> Icons.Outlined.LocalBar
}

internal fun Intake.tint(): Color = when (this) {
    Intake.CAFFEINE -> Color(0xFFB0753F)
    Intake.WATER -> JBlue
    Intake.ALCOHOL -> Color(0xFFC0475A)
}

internal fun fmtAmount(v: Double, kind: Intake): String =
    if (abs(v - v.roundToInt()) < 0.05) String.format(Locale.US, "%,d", v.roundToInt()) else String.format(Locale.US, "%,.1f", v)

/** A check the app answers itself from the day's real data; null when there's nothing to judge. */
private data class AutoCheck(val tag: AutoTag, val icon: ImageVector, val met: Boolean?, val value: String?)

private fun autoChecks(day: dev.watchtracker.domain.DayMetrics?, foodKcal: Double): List<AutoCheck> {
    val zones = day?.takeIf { it.hrSamples.size >= 30 }?.zoneMinutes.orEmpty()
    val cardio = zones.drop(1).sum().takeIf { zones.isNotEmpty() }
    val zone2 = zones.getOrNull(1)
    val sleepH = day?.sleep?.asleep?.toMinutes()?.div(60.0)
    val strengthMin = day?.workouts?.filter { it.type.contains("Strength", true) || it.type.contains("Weight", true) }?.sumOf { it.duration.toMinutes() }
    return listOf(
        AutoCheck(AutoTag.STEPS, Icons.AutoMirrored.Filled.DirectionsWalk, day?.steps?.let { it >= 10_000 }, day?.steps?.let { String.format(Locale.US, "%,d", it) }),
        AutoCheck(AutoTag.CARDIO, Icons.AutoMirrored.Filled.DirectionsRun, cardio?.let { it >= 20 }, cardio?.let { "${it.roundToInt()} min" }),
        AutoCheck(AutoTag.STRENGTH, Icons.Outlined.FitnessCenter, strengthMin?.takeIf { day.workouts.isNotEmpty() }?.let { it >= 20 }, strengthMin?.takeIf { it > 0 }?.let { "$it min" }),
        AutoCheck(AutoTag.ZONE2, Icons.Outlined.MonitorHeart, zone2?.let { it >= 30 }, zone2?.let { "${it.roundToInt()} min" }),
        AutoCheck(AutoTag.SLEEP, Icons.Outlined.Bedtime, sleepH?.let { it >= 7 }, sleepH?.let { String.format(Locale.US, "%.1f h", it) }),
        AutoCheck(AutoTag.FOOD, Icons.Outlined.Restaurant, if (foodKcal > 0) true else null, foodKcal.takeIf { it > 0 }?.let { "${it.roundToInt()} kcal" }),
    )
}

/**
 * Journal: the week across the top, then today's entries in three groups. Daytime
 * holds what you count (alcohol, caffeine, water, each opening its own sheet) and daytime
 * habits; Nighttime holds the evening's habits as a three-way toggle; Automatic is filled from
 * the watch and food log. Insights shows what moves recovery and sleep.
 */
@Composable
fun JournalScreen(state: UiState, onSave: (JournalEntry) -> Unit, bottomInset: Dp, onOpenNotes: () -> Unit = {}) {
    JournalContent(state, onSave, bottomInset, onOpenNotes, null)
}

internal data class JournalStart(
    val enabled: Set<Behavior>, val options: JournalOptions, val details: JournalDetails,
    val intake: List<IntakeEntry>, val menu: Boolean = false, val editing: JournalEdit? = null,
    val customize: CustomizeStart? = null, val firstItem: Int = 0,
)

/** Supplying an in-memory journal bypasses the device's personal data stores. */
@Composable
internal fun JournalContent(
    state: UiState, onSave: (JournalEntry) -> Unit, bottomInset: Dp, onOpenNotes: () -> Unit, start: JournalStart?,
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var date by rememberSaveable { mutableStateOf(today) }
    var enabled by remember { mutableStateOf(start?.enabled ?: JournalPrefs.load(context)) }
    var intakeOn by remember { mutableStateOf(Intake.entries.filter { start != null || JournalPrefs.intakeOn(context, it) }.toSet()) }
    var options by remember { mutableStateOf(start?.options ?: JournalOptions.load(context)) }
    val detailStore = remember(context) { if (start == null) JournalDetailStore(context) else null }
    var details by remember(detailStore) { mutableStateOf(start?.details ?: requireNotNull(detailStore).load()) }
    val detail = details.day(date)
    val custom = details.tags.filter { it.enabled }.let { tags -> if (options.alphabetical) tags.sortedBy { it.name } else tags }
    var moodOpen by rememberSaveable { mutableStateOf(false) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    fun saveDetails(value: JournalDetails) { detailStore?.save(details, value); details = value }
    fun saveDay(day: JournalDay) = saveDetails(details.update(date, day))
    var customizing by rememberSaveable { mutableStateOf(start?.customize != null) }
    var customizeStart by remember { mutableStateOf(start?.customize) }
    var editing by rememberSaveable { mutableStateOf(start?.editing) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var insightsOpen by rememberSaveable { mutableStateOf(false) }
    var intakeSheet by rememberSaveable { mutableStateOf<Intake?>(null) }
    val intake = remember { if (start == null) IntakeStore.get(context) else null }
    var localEntries by remember { mutableStateOf(start?.intake.orEmpty()) }
    val intakeEntries = intake?.entries?.collectAsState()?.value ?: localEntries
    val zone = java.time.ZoneId.systemDefault()
    var drinkOptions by remember(context) {
        mutableStateOf(Intake.entries.associateWith { if (start == null) DrinkOptions.load(context, it) else DrinkOptions(it.quick) })
    }
    val entry = state.journal.firstOrNull { it.date == date } ?: JournalEntry(date, emptyMap())
    val covered = buildSet {
        if (Intake.ALCOHOL in intakeOn) add(Behavior.ALCOHOL)
        if (Intake.WATER in intakeOn) add(Behavior.HYDRATED)
    }
    val habits = Behavior.entries.filter { it in enabled && it !in covered }.sortedBy { details.night(it) }
    val ordered = options.ordered(habits)
    val suggestions = options.suggestions(habits, entry.answers)
    val customDefaults = custom.filter { it.id !in detail.answers && it.default != null }
        .associateWith { requireNotNull(it.default) }
    val day = state.days.firstOrNull { it.date == date }
    val food = remember(date) { if (start != null) 0.0 else dev.watchtracker.data.food.FoodStore(context).forDay(date).sumOf { it.kcal } }
    val checks = autoChecks(day, food).filterNot { it.tag in options.hiddenAuto }
    val (pinnedChecks, unpinnedChecks) = checks.partition { it.tag in options.pinnedAuto }
    val hcWater = (state.raw?.activity?.get(date)?.hydrationL ?: 0.0) * 1000
    val waterGoal = IntakeStore.waterGoal(state.profile.weightKg)
    val intakeToday = remember(intakeEntries, date) {
        intakeEntries.filter { it.time.atZone(zone).toLocalDate() == date }.groupBy { it.kind }
    }

    val drinkDefaults = drinkSuggestions(drinkOptions, intakeOn, intakeToday.keys, hcWater)

    fun setAnswer(b: Behavior, v: Boolean?) {
        val answers = if (v == null) entry.answers - b else entry.answers + (b to v)
        onSave(entry.copy(answers = answers))
    }

    val logged = remember(state.journal, intakeEntries, details.days) {
        buildSet {
            state.journal.filter { it.answers.isNotEmpty() || it.note.isNotBlank() }.forEach { add(it.date) }
            addAll(details.days.keys)
            intakeEntries.forEach { add(it.time.atZone(zone).toLocalDate()) }
        }
    }
    val habitCount = habits.size + custom.size
    val complete = remember(state.journal, habits, custom, details.days) {
        val byDate = state.journal.associateBy { it.date }
        (byDate.keys + details.days.keys).filterTo(mutableSetOf()) { d ->
            habitCount > 0 && byDate[d]?.answers.orEmpty().keys.containsAll(habits) &&
                custom.all { it.id in details.day(d).answers }
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(date) { listState.scrollToItem(if (date == today) start?.firstItem ?: 0 else 0) }
    Column(Modifier.fillMaxSize().background(if (Palette.isDark) Palette.background else Color(0xFFF7F7FB))) {
        JournalHeader(date, today, logged, complete, { date = it }, { insightsOpen = true },
            { historyOpen = true }, onOpenNotes, { customizing = true }, { editing = it }, openMenu = start?.menu == true)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 24.dp, bottom = bottomInset + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                val answered = habits.count { it in entry.answers } + custom.count { it.id in detail.answers }
                Text(
                    if (date == today) "Today's Entries" else DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US).format(date),
                    style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary,
                )
                Text(
                    when {
                        habitCount == 0 -> "Choose habits in Customize journal to start tracking."
                        answered == 0 -> "Log your habits to see how they relate to your sleep and recovery."
                        answered == habitCount -> "All habits logged. Open Insights to explore your patterns."
                        else -> "$answered of $habitCount habits logged. Leave any you’re unsure about blank."
                    },
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = Palette.textSecondary,
                )
            }
            if (suggestions.isNotEmpty() || customDefaults.isNotEmpty() || drinkDefaults.isNotEmpty()) {
                item(key = "defaults_$date") {
                    CopyHabitAnswers(date, suggestions, defaults = true, custom = customDefaults, drinks = drinkDefaults) {
                        if (suggestions.isNotEmpty()) onSave(entry.copy(answers = entry.answers + suggestions))
                        if (customDefaults.isNotEmpty()) saveDay(detail.copy(answers = detail.answers + customDefaults.mapKeys { it.key.id }))
                        if (drinkDefaults.isNotEmpty()) {
                            if (intake != null) intake.logDefaults(date, drinkDefaults)
                            else localEntries = IntakeLog.fillMissing(localEntries, drinkDefaults, date, zone, java.time.Instant.now())
                        }
                    }
                }
            }
            fun androidx.compose.foundation.lazy.LazyListScope.tags(pinned: Boolean, night: Boolean = false) {
                custom.filter { it.pinned == pinned && (pinned || it.night == night) }.forEach { tag ->
                    item(key = "tag_" + tag.id) {
                        CustomTagRow(tag, detail.answers[tag.id]) { saveDay(detail.answer(tag.id, it)) }
                    }
                }
            }
            val moodGroup = if (details.moodEnabled) DrinkGroup.valueOf(details.moodPlacement.name) else null
            fun androidx.compose.foundation.lazy.LazyListScope.drinks(group: DrinkGroup) {
                listOf(Intake.ALCOHOL, Intake.CAFFEINE, Intake.WATER).forEach { kind ->
                    if (group == moodGroup && kind == Intake.WATER) {
                        item(key = "mood") { MoodRow(detail) { moodOpen = true } }
                    }
                    if (kind !in intakeOn || drinkOptions.getValue(kind).group != group) return@forEach
                    item(key = "intake_${kind.name}") {
                        val rows = intakeToday[kind].orEmpty()
                        val total = rows.sumOf { it.amount } + if (kind == Intake.WATER) hcWater else 0.0
                        val goal = if (kind == Intake.WATER) waterGoal else kind.goal
                        val ok = when {
                            rows.isEmpty() && total == 0.0 -> null
                            kind == Intake.ALCOHOL -> drinkOptions.getValue(kind).overAlcoholLimit(total)?.not()
                            kind.isLimit -> total <= goal
                            else -> total >= goal
                        }
                        IntakeRow(kind, total, goal, ok, logged = rows.isNotEmpty() || total > 0.0) { intakeSheet = kind }
                    }
                }
            }
            val drinkGroups = intakeOn.map { drinkOptions.getValue(it).group } + listOfNotNull(moodGroup)
            val pinned = ordered.filter { it in options.pins }
            if (pinnedChecks.isNotEmpty() || DrinkGroup.PIN in drinkGroups || pinned.isNotEmpty() || custom.any { it.pinned }) {
                item { GroupLabel("Pinned") }
                pinnedChecks.forEach { c -> item(key = "auto_${c.tag.name}") { AutoRow(c) } }
                drinks(DrinkGroup.PIN)
                tags(pinned = true)
                pinned.forEach { b ->
                    item(key = "habit_${b.name}") { HabitRow(b, entry.answers[b], details.night(b)) { setAnswer(b, it) } }
                }
            }


            // Daytime: counted intake first, then daytime habits.
            // Habits that the counted rows already cover are not shown twice.
            val dayHabits = ordered.filterNot { details.night(it) || it in pinned }
            if (dayHabits.isNotEmpty() || DrinkGroup.DAY in drinkGroups || custom.any { !it.night && !it.pinned }) item { GroupLabel("Daytime") }
            if (!options.alphabetical && Behavior.SUGAR in dayHabits) item(key = "habit_SUGAR") {
                HabitRow(Behavior.SUGAR, entry.answers[Behavior.SUGAR], night = false) { setAnswer(Behavior.SUGAR, it) }
            }
            drinks(DrinkGroup.DAY)
            dayHabits.filterNot { !options.alphabetical && it == Behavior.SUGAR }.forEach { b ->
                item(key = "habit_${b.name}") { HabitRow(b, entry.answers[b], details.night(b)) { setAnswer(b, it) } }
            }

            tags(pinned = false)
            val nightHabits = ordered.filter { details.night(it) && it !in pinned }
            if (DrinkGroup.NIGHT in drinkGroups || nightHabits.isNotEmpty() || custom.any { it.night && !it.pinned }) {
                item {
                    Row(verticalAlignment = Alignment.Bottom) {
                        GroupLabel("Nighttime", Modifier.weight(1f))
                        val f = DateTimeFormatter.ofPattern("MMM d", Locale.US)
                        Text("${f.format(date.minusDays(1))} - ${f.format(date)}", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
                    }
                }
                drinks(DrinkGroup.NIGHT)
                tags(pinned = false, night = true)
                nightHabits.forEach { b -> item(key = "habit_${b.name}") { HabitRow(b, entry.answers[b], details.night(b)) { setAnswer(b, it) } } }
            }

            if (start == null) item(key = "meds") { MedicinesSection(date) }
            if (unpinnedChecks.isNotEmpty()) item { GroupLabel("Automatic") }
            unpinnedChecks.forEach { c -> item(key = "auto_${c.tag.name}") { AutoRow(c) } }

            val previous = state.journal.firstOrNull { it.date == date.minusDays(1) }
            val missing = previous?.answers.orEmpty().filterKeys { it in habits && it !in entry.answers }
            val yesterday = details.day(date.minusDays(1)).answers
            val missingTags = custom.filter { it.id !in detail.answers && it.id in yesterday }.associateWith { yesterday.getValue(it.id) }
            if (missing.isNotEmpty() || missingTags.isNotEmpty()) {
                item(key = "copy_${date}") {
                    CopyHabitAnswers(date, missing, custom = missingTags) {
                        if (missing.isNotEmpty()) onSave(entry.copy(answers = entry.answers + missing))
                        saveDay(detail.copy(answers = detail.answers + missingTags.mapKeys { it.key.id }))
                    }
                }
            }

            item {
                GlassButton({ clearing = true }, Modifier.ownRow().padding(top = 10.dp)) { Text("Clear manual entries for day") }
            }
            item {
                NoteField(entry, onOpenToday = if (date == today && start == null) {
                    {
                        dev.watchtracker.ui.notes.NotesLaunch.requestToday()
                        onOpenNotes()
                    }
                } else null) { onSave(entry.copy(note = it)) }
            }
        }
    }

    intakeSheet?.let { kind ->
        val goal = if (kind == Intake.WATER) waterGoal else kind.goal
        val source = if (kind == Intake.WATER) hcWater else 0.0
        val update: (DrinkOptions) -> Unit = { option ->
            if (start == null) option.save(context, kind)
            drinkOptions = drinkOptions + (kind to option)
        }
        if (intake != null) {
            IntakeSheet(kind, date, goal, source, intake, drinkOptions.getValue(kind), update) { intakeSheet = null }
        } else {
            val put: (IntakeEntry) -> Unit = { localEntries = IntakeLog.put(localEntries, it, zone) }
            IntakePanel(kind, date, goal, source, localEntries, drinkOptions.getValue(kind), update, put, put,
                remove = { id -> localEntries = localEntries.filterNot { it.id == id } }, onDismiss = { intakeSheet = null })
        }
    }
    if (clearing) AlertDialog(onDismissRequest = { clearing = false },
        title = { Text("Clear entries for " + date.format(DateTimeFormatter.ofPattern("MMM d")) + "?") },
        text = { Text("This removes manual habits, moods, energy check-ins and intake for this day. Notes, medications and watch data stay.") },
        confirmButton = { TextButton({
            onSave(entry.copy(answers = emptyMap()))
            if (intake != null) intake.clearDay(date) else localEntries = localEntries.filterNot { it.time.atZone(zone).toLocalDate() == date }
            detailStore?.let { store ->
                val owner = state.account?.sub
                store.saveEnergy(owner, store.energy(owner).without(date, zone))
            }
            saveDay(JournalDay())
            clearing = false
        }, destructive = true) { Text("Clear entries") } },
        dismissButton = { TextButton({ clearing = false }) { Text("Cancel") } })
    if (moodOpen) MoodSheet(date, detail, ::saveDay, details.moodPlacement, { placement ->
        saveDetails(details.copy(moodPlacement = placement))
    }) { moodOpen = false }
    if (customizing) CustomizeJournalSheet(enabled, intakeOn, details, options, ::saveDetails, { options = it; if (start == null) it.save(context) }, start = customizeStart, onToggle = { b ->
        enabled = if (b in enabled) enabled - b else enabled + b
        if (start == null) JournalPrefs.save(context, enabled)
    }, onToggleIntake = { k ->
        val on = k !in intakeOn
        intakeOn = if (on) intakeOn + k else intakeOn - k
        if (start == null) JournalPrefs.setIntake(context, k, on)
    }) { customizing = false; customizeStart = null }
    editing?.let { mode ->
        JournalOptionsSheet(mode, options, habits, details.tags, drinkOptions.filterKeys { it in intakeOn },
            onSave = { updated, tags, changed ->
                if (start == null) {
                    updated.save(context)
                    changed.forEach { (kind, value) -> value.save(context, kind) }
                }
                options = updated
                drinkOptions = drinkOptions + changed
                saveDetails(details.copy(tags = tags))
                editing = null
            }, close = { editing = null })
    }
    if (historyOpen) HabitHistorySheet(
        date, today, habits, state.journal, details,
        onSelect = { date = it; historyOpen = false },
        onDismiss = { historyOpen = false },
    )
    if (insightsOpen) JournalInsightsSheet(state, details, date) { insightsOpen = false }
}

@Composable
private fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(top = 14.dp, bottom = 2.dp, start = 2.dp), style = MaterialTheme.typography.titleSmall, color = Palette.textSecondary)
}

/** The white row every entry sits in: icon, name, then whatever the entry needs on the right. */
@Composable
internal fun EntryRow(icon: ImageVector, tint: Color, label: String, onClick: (() -> Unit)? = null, symbol: String? = null, trailing: @Composable () -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp)
            .then(if (onClick != null) Modifier.pressSquish(0.985f) else Modifier)
            .cardSurface(shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (symbol != null) Text(symbol, fontSize = 19.sp, lineHeight = 22.sp,
                modifier = Modifier.semantics { contentDescription = "" })
            else Icon(icon, null, Modifier.size(20.dp), tint = tint)
        }
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

/** Counted intake: the day's amount (green when on target, orange when not), a status mark and an arrow into its sheet. */
@Composable
private fun IntakeRow(kind: Intake, total: Double, goal: Double, ok: Boolean?, logged: Boolean, onOpen: () -> Unit) {
    val symbol = kind.symbol()
    EntryRow(kind.icon(), kind.tint(), kind.label, onOpen, symbol) {
        val color = when {
            ok == true -> JGood
            ok == false && kind.isLimit -> JBad
            else -> Palette.textPrimary
        }
        if (ok == null) {
            Text(if (logged) quickLabel(kind, total) else "— ${kind.unit}",
                style = MaterialTheme.typography.labelLarge, color = if (logged) Palette.textPrimary else Palette.textSecondary)
        } else if (kind == Intake.WATER) {
            Text(quickLabel(kind, total), style = MaterialTheme.typography.labelLarge, color = color)
            Spacer(Modifier.width(8.dp))
            ProgressRing((total / goal).toFloat(), JGood)
        } else {
            Text(quickLabel(kind, total), style = MaterialTheme.typography.labelLarge, color = color)
            Spacer(Modifier.width(8.dp))
            StatusMark(ok)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(36.dp).border(1.dp, Palette.hairline.copy(alpha = 0.75f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, "Open ${kind.label}", Modifier.size(16.dp), tint = Palette.textPrimary)
        }
    }
}

@Composable
internal fun ProgressRing(fraction: Float, color: Color) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "ring")
    val track = Palette.track
    Canvas(Modifier.size(22.dp)) {
        val w = 3.dp.toPx()
        drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w))
        drawArc(color, -90f, 360f * f, false, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** A filled green tick, an orange cross, or an empty ring. */
@Composable
internal fun StatusMark(ok: Boolean?) {
    val bg by animateColorAsState(when (ok) { true -> JGood; false -> JBad; null -> Color.Transparent }, label = "mark")
    val pop = remember { Animatable(1f) }
    LaunchedEffect(ok) { if (ok != null) { pop.snapTo(0.7f); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f)) } }
    Box(
        Modifier.size(22.dp).androidxScale(pop.value).clip(CircleShape)
            .background(Brush.radialGradient(listOf(bg, bg.copy(alpha = bg.alpha * 0.44f))))
            .border(1.dp, if (ok == null) Palette.track else bg, CircleShape)
            .semantics { contentDescription = when (ok) { true -> "Met"; false -> "Not met"; null -> "Not recorded" } },
        contentAlignment = Alignment.Center,
    ) {
        when (ok) {
            true -> Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = Color.White)
            false -> Icon(Icons.Filled.Close, null, Modifier.size(13.dp), tint = Color.White)
            null -> Unit
        }
    }
}

private fun Modifier.androidxScale(s: Float) = this.graphicsLayer { scaleX = s; scaleY = s }

/** A habit with a three-way toggle: did not, not logged, did. */
@Composable
private fun HabitRow(b: Behavior, answer: Boolean?, night: Boolean, onAnswer: (Boolean?) -> Unit) {
    EntryRow(b.icon(), if (b in nightQuestions) Palette.textPrimary else if (night) Color(0xFF7C6CF0) else Color(0xFFE0A33A),
        b.short, symbol = if (b in nightQuestions) null else b.symbol()) {
        TriToggle(answer, onAnswer)
    }
}

@Composable
internal fun TriToggle(answer: Boolean?, onAnswer: (Boolean?) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val index = when (answer) { false -> 0; null -> 1; true -> 2 }
    val x by animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.62f, stiffness = 520f), label = "tri")
    val thumb = when (answer) { true -> JBlue; false -> JBad; null -> Palette.surface }
    val thumbColor by animateColorAsState(thumb, label = "thumb")
    val shape = RoundedCornerShape(50)
    Box(Modifier.size(111.dp, 37.dp).background(Palette.chip, shape).border(1.dp, Palette.hairline, shape)) {
        Box(
            Modifier.offset(x = (x * 37).dp).size(37.dp)
                .shadow(4.dp, shape, ambientColor = thumbColor, spotColor = thumbColor)
                .background(Brush.radialGradient(listOf(thumbColor, androidx.compose.ui.graphics.lerp(thumbColor, Palette.surface, 0.46f))), shape)
                .border(1.dp, if (answer == null) Palette.hairline else thumbColor, shape),
        )
        Row(Modifier.fillMaxSize()) {
            listOf(Triple(false, Icons.Filled.Close, "Did not"), Triple(null, Icons.Filled.Remove, "Not logged"), Triple(true, Icons.Filled.Check, "Did")).forEach { (v, icon, label) ->
                val on = answer == v
                Box(
                    Modifier.weight(1f).fillMaxSize().semantics { selected = on }.clip(shape).clickable(role = Role.RadioButton, onClickLabel = label) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAnswer(v)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, label, Modifier.size(16.dp), tint = if (on && v != null) Color.White else Palette.textMuted)
                }
            }
        }
    }
}

/** Automatic checks: a sparkle (green when it helped, orange when it didn't) and the mark. */
@Composable
private fun AutoRow(c: AutoCheck) {
    EntryRow(c.icon, Palette.textSecondary, c.tag.label, symbol = c.tag.symbol) {
        if (c.value != null) {
            Text(c.value, style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
            Spacer(Modifier.width(8.dp))
        }
        Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(16.dp), tint = when (c.met) { true -> JGood; false -> JBad; null -> Palette.textMuted.copy(alpha = 0.5f) })
        Spacer(Modifier.width(8.dp))
        StatusMark(c.met)
        Spacer(Modifier.width(4.dp))
    }
}

/** Free-text note, saved shortly after the user stops typing. */
@Composable
private fun NoteField(entry: JournalEntry, onOpenToday: (() -> Unit)?, onSave: (String) -> Unit) {
    var text by remember(entry.date) { mutableStateOf(entry.note) }
    LaunchedEffect(text) {
        if (text != entry.note) {
            delay(600)
            onSave(text)
        }
    }
    val shape = dev.watchtracker.ui.components.CardShape
    Column(Modifier.padding(top = 8.dp)) {
        GroupLabel("Quick note")
        Box(Modifier.fillMaxWidth().cardSurface(shape).padding(14.dp)) {
            BasicTextField(
                text, { text = it },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary),
                cursorBrush = SolidColor(Palette.textPrimary),
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    if (text.isEmpty()) Text("Anything else about today?", style = MaterialTheme.typography.bodyLarge, color = Palette.textMuted)
                    inner()
                },
            )
        }
        if (onOpenToday != null) {
            Row(
                Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onOpenToday)
                    .pressSquish().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp), tint = Palette.textSecondary)
                Spacer(Modifier.width(8.dp))
                Text("Write more in today's page", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary, maxLines = 1)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 6.dp).size(14.dp), tint = Palette.textSecondary)
            }
        }
    }
}
