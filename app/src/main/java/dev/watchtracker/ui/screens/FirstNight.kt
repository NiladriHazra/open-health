package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.Phase
import dev.watchtracker.UiState
import dev.watchtracker.data.journal.JournalDetailStore
import dev.watchtracker.data.journal.JournalDetails
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.formatHm
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.onboarding.BigButton
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate

internal val nightQuestions = listOf(Behavior.DEVICE_IN_BED, Behavior.LATE_MEAL)

/** Use the day the person woke up. Never overwrite answers received during a refresh. */
internal fun firstNightEntry(
    entry: JournalEntry, choices: Map<Behavior, Boolean>, visible: Set<Behavior>,
): JournalEntry? {
    val added = choices.filterKeys { it in nightQuestions && it in visible && it !in entry.answers }
    if (added.isEmpty()) return null
    return entry.copy(answers = entry.answers + added)
}

internal enum class NightSync { READING, COMPLETE }

/** A saved timestamp, partial read or empty day isn't a completed first sync. */
internal fun firstNightSync(state: UiState, date: LocalDate, openedAt: Instant): NightSync? {
    if (state.phase != Phase.Ready) return null
    if (state.refreshing) return NightSync.READING
    val checked = state.lastUpdated ?: return null
    if (state.syncFailed || checked.isBefore(openedAt.minusSeconds(10))) return null
    val day = state.days.firstOrNull { it.date == date } ?: return null
    return NightSync.COMPLETE.takeIf {
        day.sleep != null || day.hrSamples.isNotEmpty() || day.steps != null || day.workouts.isNotEmpty()
    }
}

@Composable
internal fun FirstNightStatus(status: NightSync) {
    val complete = status == NightSync.COMPLETE
    val ink = when {
        !complete -> Palette.textPrimary
        Palette.isDark -> Color(0xff89e8bf)
        else -> Color(0xff07603f)
    }
    val fill = when {
        !complete -> Palette.surface
        Palette.isDark -> Color(0xff13392d)
        else -> Color(0xffdef6eb)
    }
    Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.shadow(5.dp, CircleShape).background(fill, CircleShape)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 17.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (complete) Icon(Icons.Filled.CheckCircle, null, Modifier.size(17.dp), tint = ink)
            StatusText(if (complete) "Sync complete" else "Syncing…",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = Heading), color = ink)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FirstNightSheet(
    date: LocalDate, state: UiState, save: (JournalEntry) -> Unit, close: () -> Unit,
    sample: Map<Behavior, Boolean>? = null,
) {
    val context = LocalContext.current
    val enabled = remember(context, sample) {
        if (sample != null) JournalPrefs.DEFAULT
        else {
            val placement = JournalDetails(nightOverrides = JournalDetailStore(context).nightOverrides())
            JournalPrefs.load(context).filterTo(mutableSetOf(), placement::night)
        }
    }
    val entry = state.journal.firstOrNull { it.date == date } ?: JournalEntry(date, emptyMap())
    val pending = nightQuestions.filter { it in enabled && it !in entry.answers }
    if (pending.isEmpty()) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val asleep = state.days.firstOrNull { it.date == date }?.sleep?.asleep?.takeIf { it.toMinutes() > 0 }
    var choices by rememberSaveable(date) { mutableStateOf(HashMap(sample.orEmpty())) }
    OpenHealthBottomSheet(onDismissRequest = close, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("What happened last night?", Modifier.semantics { heading() }, color = Palette.textPrimary,
                style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text("Skip anything you’re unsure about.",
                Modifier.padding(horizontal = 10.dp).padding(bottom = 16.dp), textAlign = TextAlign.Center,
                color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
            if (asleep != null || state.refreshing) {
                EntryRow(Icons.Outlined.Bedtime, Palette.textPrimary, "Time asleep") {
                    StatusText(asleep?.formatHm() ?: "Checking…", color = Palette.textSecondary,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
            pending.forEach { habit ->
                EntryRow(habit.icon(), Palette.textPrimary, habit.short) {
                    TriToggle(choices[habit]) { value ->
                        choices = HashMap(choices).apply { if (value == null) remove(habit) else put(habit, value) }
                    }
                }
            }
        }
        BigButton("Done", {
            firstNightEntry(entry, choices, enabled)?.let(save)
            close()
        }, Modifier.padding(horizontal = 18.dp).padding(top = 20.dp, bottom = 12.dp))
    }
}
