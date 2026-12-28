package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import dev.watchtracker.ChatMessage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.FilterChip
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal enum class ReplyProblem(val label: String, val request: String) {
    WRONG("Incorrect", "Please check the facts and correct any mistakes."),
    MISSED("Missed my point", "Please address my original question directly."),
    DATA("Wrong data", "Check the dates and sources of the data you used."),
    DETAIL("Too vague", "Give me a concrete example and one next step."),
    LENGTH("Too long", "Give me a shorter answer with the key point first."),
    TONE("Tone", "Please use a more neutral tone."),
    SAFETY("Unsafe advice", "Please revisit the safety of that advice and explain any uncertainties."),
    BIAS("Biased", "Reconsider the assumptions in your answer."),
    PERSONALITY("Personality", "Please follow the personality I chose for this conversation."),
}

internal data class CorrectionInput(val reasons: Set<ReplyProblem> = emptySet(), val detail: String = "")
/** A retained in-memory draft belongs to one reply instance, even if two responses have identical text. */
internal class FeedbackDraft(private val reply: ChatMessage, initial: CorrectionInput = CorrectionInput()) {
    var input by mutableStateOf(initial)
    fun belongsTo(message: ChatMessage) = message === reply
}

internal val LocalCorrection = staticCompositionLocalOf<CorrectionInput?> { null }
internal enum class ReplyPreviewAction { COPY, PREPARE_CORRECTION, SAVE_FEEDBACK }
internal val LocalReplyPreviewAction = staticCompositionLocalOf<ReplyPreviewAction?> { null }

internal fun correctionDraft(draft: String, reasons: Set<ReplyProblem>, note: String): String {
    val message = (reasons.map { it.request } + note.trim()).filter(String::isNotBlank).joinToString(" ")
    if (message.isEmpty()) return draft
    return listOf(draft, message).filter(String::isNotBlank).joinToString("\n\n")
}

/** Include only explicitly selected reasons and a note, never the answer, thread or attached files. */
internal fun CorrectionInput.feedbackBody(): String {
    val labels = reasons.joinToString(" · ") { it.label }
    return listOf(labels, detail.trim().take(600)).filter(String::isNotBlank).joinToString("\n\n")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReplyCorrection(
    tint: Color,
    draft: FeedbackDraft,
    previewSave: Boolean = false,
    close: () -> Unit,
    saved: () -> Unit,
    apply: ((Set<ReplyProblem>, String) -> Unit)?,
) {
    val sample = isAtomPreview()
    val save = rememberReplyWriter()
    val selected = draft.input.reasons
    val note = draft.input.detail
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ink = Palette.textPrimary
    val accent = lerp(tint, ink, .75f)
    val canSave = !saving && (selected.isNotEmpty() || note.isNotBlank())
    fun saveLocal() {
        if (!canSave || saving) return
        val body = draft.input.feedbackBody()
        val title = selected.firstOrNull()?.let { "Reply feedback · ${it.label}" } ?: "Reply feedback"
        saving = true
        failed = false
        scope.launch {
            try {
                save(body, title)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                saving = false
            }
            if (!failed) saved()
        }
    }
    if (sample && previewSave && !failed) {
        LaunchedEffect(Unit) { saveLocal() }
        return
    }
    val dismiss = { if (!saving) close() }
    OpenHealthBottomSheet(onDismissRequest = dismiss, containerColor = Palette.background, contentColor = ink,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !saving })) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(dismiss, enabled = !saving) { Icon(Icons.Filled.Close, "Close") }
                Text("Give feedback", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.width(48.dp))
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    ReplyProblem.entries.forEach { reason ->
                        val active = reason in selected
                        FilterChip(selected = active, enabled = !saving, onClick = {
                            draft.input = draft.input.copy(reasons = if (active) selected - reason else selected + reason)
                        }, label = { Text(reason.label) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                TextField(note, { draft.input = draft.input.copy(detail = it.take(600)) }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
                    enabled = !saving, placeholder = { Text("Add a detail (optional)") })
                Text(if (sample) "Preview only. Nothing is sent or kept after you leave."
                    else "Saved in Files on this phone until you delete it.",
                    Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = TextAlign.Center,
                    color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                if (failed) Text("Couldn’t save feedback. Check your storage and try again.",
                    Modifier.padding(top = 8.dp), color = ink, style = MaterialTheme.typography.bodyMedium)
            }
            Button(::saveLocal, Modifier.ownRow().padding(top = 12.dp).heightIn(min = 42.dp), enabled = canSave, busy = saving, tint = ink) {
                StatusText(if (saving) "Saving…" else "Save feedback")
            }
            if (apply != null) TextButton({ apply(selected, note) }, Modifier.fillMaxWidth(), enabled = canSave) {
                Text("Draft a correction")
            } else Spacer(Modifier.height(12.dp))
        }
    }
}
