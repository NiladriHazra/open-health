package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.journal.CustomTag
import dev.watchtracker.data.journal.Intake
import dev.watchtracker.domain.Behavior
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

internal enum class JournalEdit { PINS, DEFAULTS }

internal enum class AutoTag(val label: String, val symbol: String, val question: String) {
    STEPS("10,000+ steps", "👟", "Reached 10,000 steps?"),
    CARDIO("20+ mins of cardio", "🏃", "Spent 20 minutes in zones 2–5?"),
    STRENGTH("20+ mins of strength", "🏋️", "Logged a strength workout?"),
    ZONE2("30+ mins of zone 2", "🟠", "Spent 30 minutes in zone 2?"),
    SLEEP("7+ hours of sleep", "😴", "Slept for at least 7 hours?"),
    FOOD("Logged your food", "🍽️", "Added food to your log?"),
}

internal data class JournalOptions(
    val pins: List<Behavior> = emptyList(),
    val alphabetical: Boolean = false,
    val defaults: Map<Behavior, Boolean> = emptyMap(),
    val hiddenAuto: Set<AutoTag> = emptySet(),
    val pinnedAuto: Set<AutoTag> = emptySet(),
) {
    fun toggleAuto(tag: AutoTag) = if (tag in hiddenAuto) copy(hiddenAuto = hiddenAuto - tag)
        else copy(hiddenAuto = hiddenAuto + tag, pinnedAuto = pinnedAuto - tag)

    fun pinAuto(tag: AutoTag, pin: Boolean) = if (pin) copy(pinnedAuto = pinnedAuto + tag, hiddenAuto = hiddenAuto - tag)
        else copy(pinnedAuto = pinnedAuto - tag)

    fun ordered(active: List<Behavior>): List<Behavior> {
        val remaining = active.filterNot { it in pins }
        return pins.filter { it in active } + if (alphabetical) remaining.sortedBy { it.short } else remaining
    }

    fun move(habit: Behavior, delta: Int): JournalOptions {
        val from = pins.indexOf(habit)
        if (from < 0 || from + delta !in pins.indices) return this
        return copy(pins = pins.toMutableList().apply { add(from + delta, removeAt(from)) })
    }

    fun suggestions(active: List<Behavior>, existing: Map<Behavior, Boolean>) =
        defaults.filterKeys { it in active && it !in existing }

    fun save(context: Context) {
        context.getSharedPreferences("journal", Context.MODE_PRIVATE).edit()
            .putString("pinned", pins.joinToString(",") { it.name })
            .putBoolean("alphabetical", alphabetical)
            .putStringSet("hidden_auto", hiddenAuto.map { it.name }.toSet())
            .putStringSet("pinned_auto", pinnedAuto.map { it.name }.toSet())
            .putStringSet("default_answers", defaults.map { (habit, answer) -> "${habit.name}=$answer" }.toSet())
            .apply()
    }

    companion object {
        fun load(context: Context): JournalOptions {
            val prefs = context.getSharedPreferences("journal", Context.MODE_PRIVATE)
            return decode(prefs.getString("pinned", null), prefs.getBoolean("alphabetical", false),
                prefs.getStringSet("default_answers", null).orEmpty(),
                prefs.getStringSet("hidden_auto", null).orEmpty(), prefs.getStringSet("pinned_auto", null).orEmpty())
        }

        fun decode(pins: String?, alphabetical: Boolean, defaults: Set<String>,
            hidden: Set<String> = emptySet(), autoPins: Set<String> = emptySet()): JournalOptions {
            val known = Behavior.entries.associateBy { it.name }
            return JournalOptions(
                pins.orEmpty().split(',').mapNotNull(known::get).distinct(),
                alphabetical,
                defaults.mapNotNull {
                    val habit = known[it.substringBefore('=')] ?: return@mapNotNull null
                    val value = it.substringAfter('=').toBooleanStrictOrNull() ?: return@mapNotNull null
                    habit to value
                }.toMap(),
                AutoTag.entries.filter { it.name in hidden }.toSet(),
                AutoTag.entries.filter { it.name in autoPins && it.name !in hidden }.toSet(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun JournalOptionsSheet(
    mode: JournalEdit, initial: JournalOptions, habits: List<Behavior>, tags: List<CustomTag>,
    drinks: Map<Intake, DrinkOptions>,
    onSave: (JournalOptions, List<CustomTag>, Map<Intake, DrinkOptions>) -> Unit, close: () -> Unit,
) {
    var draft by remember(initial, habits) { mutableStateOf(initial.copy(pins = initial.pins.filter { it in habits })) }
    var custom by remember(tags) { mutableStateOf(tags) }
    var intake by remember(drinks) { mutableStateOf(drinks) }
    var editing by remember { mutableStateOf<Intake?>(null) }
    editing?.let { kind ->
        val option = intake.getValue(kind)
        DrinkAmountDialog(kind, option.defaultAmount ?: option.quick, { amount ->
            intake = intake + (kind to option.copy(defaultAmount = amount))
        }, forDefault = true) { editing = null }
    }
    val pins = mode == JournalEdit.PINS
    val visible = draft.ordered(habits)
    val pinned = visible.filter { it in draft.pins }
    OpenHealthBottomSheet(onDismissRequest = close, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (pins) "Pinned tags" else "Default entries", Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
                GlassTextButton(close) { Text("Cancel") }
            }
            Text(when {
                habits.isEmpty() && tags.none { it.enabled } && drinks.isEmpty() && (!pins || draft.hiddenAuto.size == AutoTag.entries.size) -> "Enable entries in Customize journal to get started."
                pins -> "Pin entries to the top of your journal. Use the arrows to reorder habits."
                else -> "Choose usual answers. Review and confirm them each day before anything is logged."
            }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            if (pins) Segmented(listOf("Journal order", "A–Z"), if (draft.alphabetical) 1 else 0,
                { draft = draft.copy(alphabetical = it == 1) }, Modifier.padding(top = 12.dp))
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 14.dp)) {
                if (pins) items(AutoTag.entries.filterNot { it in draft.hiddenAuto }, key = { "auto_${it.name}" }) { tag ->
                    val pinnedAuto = tag in draft.pinnedAuto
                    EntryRow(Icons.Outlined.AutoAwesome, Palette.accent, tag.label, symbol = tag.symbol) {
                        IconButton({ draft = draft.pinAuto(tag, !pinnedAuto) }) {
                            if (pinnedAuto) Icon(Icons.Filled.PushPin, "Unpin ${tag.label}", tint = Palette.accent)
                            else Icon(Icons.Outlined.PushPin, "Pin ${tag.label}", tint = Palette.textSecondary)
                        }
                    }
                }
                items(intake.keys.toList(), key = { "intake_${it.name}" }) { kind ->
                    val option = intake.getValue(kind)
                    EntryRow(kind.icon(), kind.tint(), kind.label, symbol = kind.symbol()) {
                        if (pins) {
                            IconButton({ intake = intake + (kind to option.copy(pinned = !option.pinned)) }) {
                                if (option.pinned) Icon(Icons.Filled.PushPin, "Unpin ${kind.label}", tint = Palette.accent)
                                else Icon(Icons.Outlined.PushPin, "Pin ${kind.label}", tint = Palette.textSecondary)
                            }
                        } else {
                            TextButton({ editing = kind }) {
                                Text(option.defaultAmount?.let { quickLabel(kind, it) } ?: "Set amount", color = Palette.accent)
                            }
                            if (option.defaultAmount != null) {
                                IconButton({ intake = intake + (kind to option.copy(defaultAmount = null)) }) {
                                    Icon(Icons.Filled.Close, "Clear ${kind.label} default", tint = Palette.textSecondary)
                                }
                            }
                        }
                    }
                }
                items(custom.filter { it.enabled }, key = { it.id }) { tag ->
                    fun replace(updated: CustomTag) { custom = custom.map { if (it.id == updated.id) updated else it } }
                    if (pins) {
                        EntryRow(Icons.Outlined.PushPin, Palette.accent, tag.name, symbol = tag.symbol) {
                            IconButton({ replace(tag.copy(pinned = !tag.pinned)) }) {
                                if (tag.pinned) Icon(Icons.Filled.PushPin, "Unpin ${tag.name}", tint = Palette.accent)
                                else Icon(Icons.Outlined.PushPin, "Pin ${tag.name}", tint = Palette.textSecondary)
                            }
                        }
                    } else CustomTagRow(tag, tag.default) { replace(tag.copy(default = it)) }
                }
                items(visible, key = { it.name }) { habit ->
                    val position = pinned.indexOf(habit)
                    EntryRow(habit.icon(), Palette.accent, habit.short, symbol = habit.symbol()) {
                        if (pins) {
                            if (position >= 0) {
                                IconButton({ draft = draft.move(habit, -1) }, enabled = position > 0) {
                                    Icon(Icons.Filled.KeyboardArrowUp, "Move ${habit.short} up")
                                }
                                IconButton({ draft = draft.move(habit, 1) }, enabled = position < pinned.lastIndex) {
                                    Icon(Icons.Filled.KeyboardArrowDown, "Move ${habit.short} down")
                                }
                            }
                            IconButton({
                                draft = draft.copy(pins = if (position >= 0) pinned - habit else pinned + habit)
                            }) {
                                if (position >= 0) Icon(Icons.Filled.PushPin, "Unpin ${habit.short}", tint = Palette.accent)
                                else Icon(Icons.Outlined.PushPin, "Pin ${habit.short}", tint = Palette.textSecondary)
                            }
                        } else TriToggle(draft.defaults[habit]) { answer ->
                            draft = draft.copy(defaults = if (answer == null) draft.defaults - habit else draft.defaults + (habit to answer))
                        }
                    }
                }
            }
            Button({
                // A hidden habit can become visible again when its intake tracker is disabled.
                val saved = draft.copy(pins = draft.pins + initial.pins.filterNot { it in habits })
                val changed = intake.filter { (kind, value) -> drinks[kind] != value }
                onSave(saved, custom, changed)
            }, Modifier.ownRow().padding(bottom = 12.dp).height(42.dp)) {
                Text("Save")
            }
        }
    }
}
