package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.journal.CustomTag
import dev.watchtracker.data.journal.JournalDetails
import dev.watchtracker.domain.Behavior
import dev.watchtracker.ui.components.Segmented
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette

@Composable
internal fun CustomTagRow(tag: CustomTag, answer: Boolean?, onAnswer: (Boolean?) -> Unit) {
    EntryRow(Icons.Outlined.Label, Palette.accent, tag.name, symbol = tag.symbol) { TriToggle(answer, onAnswer) }
}

@Composable
internal fun CustomTagToggle(tag: CustomTag, edit: () -> Unit, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tag.symbol, fontSize = 21.sp)
        Column(Modifier.weight(1f).clickable(onClick = edit).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(tag.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text("Custom tag · " + if (tag.night) "Nighttime" else "Daytime", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        IconButton(edit) { Icon(Icons.Outlined.Settings, "Edit ${tag.name}", tint = Palette.textSecondary) }
        SquishSwitch(tag.enabled, { toggle() })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagEditor(
    initial: CustomTag, details: JournalDetails, fixed: Boolean,
    draftStart: CustomTag? = null, onDelete: () -> Unit, onSave: (CustomTag) -> Unit, onDismiss: () -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(draftStart ?: initial) }
    var choosing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val existing = details.tags.any { it.id == initial.id }
    val conflict = !fixed && (details.tags.any { it.name.equals(draft.name.trim(), true) && it.id != draft.id } ||
        Behavior.entries.any { it.short.equals(draft.name.trim(), true) } ||
        (listOf("Daily mood", "Caffeine", "Water") + AutoTag.entries.map { it.label }).any { it.equals(draft.name.trim(), true) })
    OpenHealthBottomSheet(onDismissRequest = onDismiss, sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (fixed) initial.name else if (existing) "Edit custom tag" else "Add custom tag",
                style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            if (!fixed) {
                TextButton({ choosing = !choosing }, Modifier.semantics { contentDescription = "Choose symbol" }) { Text(draft.symbol, fontSize = 34.sp, lineHeight = 42.sp) }
                if (choosing) {
                    "🙂 😴 💊 🫖 📖 ☕️ 🌿 💧 💪 🏃 🧘 🌙 ☀️ 🍎 🥗 📱 🎨 🐶 🧠 🚲 🫀 🛁 🎵 ⭐️".split(" ").chunked(6).forEach { line ->
                        Row(Modifier.fillMaxWidth()) {
                            line.forEach { symbol ->
                                Text(symbol, Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable { draft = draft.copy(symbol = symbol); choosing = false }.padding(vertical = 10.dp),
                                    textAlign = TextAlign.Center, fontSize = 22.sp)
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    if (draft.name.isEmpty()) Text("e.g. Sleep medication", style = MaterialTheme.typography.titleLarge, color = Palette.textMuted)
                    BasicTextField(draft.name, { if (it.length <= 48) draft = draft.copy(name = it) }, Modifier.fillMaxWidth().semantics { contentDescription = "Tag name" }, singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.Center, color = Palette.textPrimary),
                        cursorBrush = SolidColor(Palette.textPrimary))
                }
                if (conflict) Text("There’s already a tag with that name.", color = MaterialTheme.colorScheme.error)
            } else {
                Text("Log time", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                Text("Choose where this tag appears in your journal. Insights use the same date either way.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            Segmented(listOf("Daytime", "Nighttime"), if (draft.night) 1 else 0, { draft = draft.copy(night = it == 1) })
            TextButton({ draft = draft.copy(pinned = !draft.pinned) }, Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(50)).heightIn(min = 50.dp).semantics { selected = draft.pinned }) {
                Text(if (draft.pinned) "Unpin" else "Pin", color = Palette.textPrimary)
                Spacer(Modifier.width(8.dp))
                Icon(if (draft.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, null, tint = Palette.textPrimary)
            }
            JournalAction("Save", draft.name.isNotBlank() && !conflict && (!(fixed || existing) || draft != initial)) { onSave(draft.copy(name = draft.name.trim())) }
            if (existing) TextButton({ deleting = true }) { Text("Delete tag", color = MaterialTheme.colorScheme.error) }
        }
        if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete ${initial.name}?") },
            text = { Text("This also removes every answer for this tag. Turn the tag off to keep its history.") },
            dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } },
            confirmButton = { TextButton(onDelete, destructive = true) { Text("Delete") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AutomaticTagSheet(tag: AutoTag, pinned: Boolean, dismiss: () -> Unit, save: (Boolean) -> Unit) {
    var draft by remember(tag) { mutableStateOf(pinned) }
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${tag.symbol}  ${tag.label}", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text("Filled from your activity, sleep or food logs. Pin it to see it at the top of your journal.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            TextButton({ draft = !draft }, Modifier.fillMaxWidth().background(Palette.surface, RoundedCornerShape(50))
                .heightIn(min = 50.dp).semantics { selected = draft }) {
                Text(if (draft) "Unpin" else "Pin", color = Palette.textPrimary)
                Spacer(Modifier.width(8.dp))
                Icon(if (draft) Icons.Filled.PushPin else Icons.Outlined.PushPin, null, tint = Palette.textPrimary)
            }
            JournalAction("Save", draft != pinned) { save(draft) }
        }
    }
}
