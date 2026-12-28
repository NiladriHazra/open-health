package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.cardSurface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.components.emphasized
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay

/** Notes shown before "Show more". */

/** An AI note made fit for one row: no bullets, no em dashes, no trailing space. */
internal fun cleanNote(note: String): String = note.trim()
    .trimStart('•', '-', '*', '>', ' ')
    .replace(" — ", ", ").replace("—", ", ").replace(" – ", ", ")
    .trim()

/** Notes already opened in Atom's chat, per day, so each one leaves the card once it's been asked about. */
private class SeenNotes(context: android.content.Context) {
    private val prefs = context.applicationContext.getSharedPreferences("atom_seen_notes", android.content.Context.MODE_PRIVATE)

    fun seen(date: java.time.LocalDate): Set<String> = prefs.getStringSet(date.toString(), emptySet()).orEmpty()

    fun add(date: java.time.LocalDate, note: String) {
        val now = seen(date) + note.hashCode().toString()
        // Keep about two weeks of days; older entries can't be shown again anyway.
        val edit = prefs.edit().putStringSet(date.toString(), now)
        prefs.all.keys.filter { runCatching { java.time.LocalDate.parse(it) }.getOrNull()?.isBefore(date.minusDays(14)) == true }.forEach(edit::remove)
        edit.apply()
    }
}

/**
 * What Atom spotted in [date]'s data: Atom's face at the top, then one row per note. Tapping a
 * row opens Atom's chat about that note ([onAsk]) and the note leaves the card; with none left,
 * the card goes too. Rows fade in one after another; past three, the rest fold behind Show more.
 */
@Composable
internal fun AtomNoticedCard(notes: List<String>, date: java.time.LocalDate, onAsk: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { SeenNotes(context) }
    var seen by remember(date) { mutableStateOf(store.seen(date)) }
    val all = remember(notes) { notes.map(::cleanNote).filter { it.isNotBlank() }.distinct() }
    val clean = all.filter { it.hashCode().toString() !in seen }
    AnimatedVisibility(clean.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut(tween(180)) + shrinkVertically(tween(280))) {
        // Keep drawing the last notes while the card leaves.
        var last by remember { mutableStateOf(clean) }
        if (clean.isNotEmpty()) last = clean
        NoticedBody(last) { note ->
            onAsk(note)
            store.add(date, note)
            seen = store.seen(date)
        }
    }
}

@Composable
private fun NoticedBody(clean: List<String>, onAsk: (String) -> Unit) {
    // Press and hold a note to read it whole; tap goes straight to the chat.
    var peek by remember { mutableStateOf<String?>(null) }
    peek?.let { note -> NotePeek(note, onAsk = { peek = null; onAsk(note) }, onDismiss = { peek = null }) }
    val haptics = LocalHapticFeedback.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(260), label = "more")
    Column(Modifier.fillMaxWidth().cardSurface()) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Show less" else "Show what Atom noticed") {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    expanded = !expanded
                }
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Atom(size = 28.dp, color = AtomColor.SKY, expression = AtomExpression.CURIOUS, motion = AtomMotion.LOOK_AROUND, appear = false)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (clean.size == 1) "Atom noticed" else "Atom noticed ${clean.size} things",
                    style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
                Text(if (expanded) "Tap one to talk it through" else clean.first().replace("**", ""),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.textMuted, modifier = Modifier.size(20.dp).rotate(turn))
        }
        AnimatedVisibility(expanded, enter = expandVertically(tween(260)) + fadeIn(tween(200)), exit = shrinkVertically(tween(220)) + fadeOut(tween(120))) {
            Column { clean.forEachIndexed { i, note -> androidx.compose.runtime.key(note) {
                NoteRow(note, number = i + 1, stagger = i, first = false, onLongPress = { peek = note }) { onAsk(note) }
            } } }
        }
    }
}

/** One note: a hairline above (except the first), the note with its bold parts, and a way into the chat. */
@Composable
private fun NoteRow(note: String, number: Int, stagger: Int, first: Boolean, onLongPress: () -> Unit, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val shown = remember(note) { Animatable(0f) }
    LaunchedEffect(note) {
        delay(80L * stagger)
        shown.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
    }
    Column(Modifier.graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 10.dp.toPx() }) {
        if (!first) Box(Modifier.padding(start = 58.dp, end = 14.dp).fillMaxWidth().height(1.dp).background(Palette.ink.copy(alpha = 0.06f)))
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = "Ask Atom about this",
                    onLongClickLabel = "Read the whole note",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongPress()
                    },
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                }
                .pressSquish(0.98f)
                .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The note's number, quiet, where Atom's face sits above, so the notes line up under it.
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(Palette.chip), contentAlignment = Alignment.Center) {
                    Text("$number", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                emphasized(note), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Palette.textMuted, modifier = Modifier.size(18.dp))
        }
    }
}

/** The whole note in a card over the page, with Ask Atom and Close. */
@Composable
private fun NotePeek(note: String, onAsk: () -> Unit, onDismiss: () -> Unit) {
    val appear = remember { Animatable(0.9f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 500f)) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .graphicsLayer { scaleX = appear.value; scaleY = appear.value }
                .fillMaxWidth()
                .cardSurface(shape)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Atom(size = 30.dp, color = AtomColor.SKY, expression = AtomExpression.CURIOUS, motion = AtomMotion.IDLE, appear = false)
                Spacer(Modifier.width(10.dp))
                Text("Atom noticed", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            }
            Spacer(Modifier.height(14.dp))
            Text(emphasized(note), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                GlassButton(onDismiss, Modifier.weight(1f)) { Text("Close") }
                Button(onAsk, Modifier.weight(1f)) { Text("Ask Atom") }
            }
        }
    }
}
