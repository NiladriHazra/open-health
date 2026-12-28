package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.UiState
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.MAX_COACH_PHOTOS
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import java.util.Locale

/** Only these visible fields can be attached. Never capture the window, account, journal or notifications. */
internal fun homeContext(state: UiState): String {
    val day = state.selectedDay
    val readings = listOfNotNull(
        day?.strain?.let { "Strain " + String.format(Locale.ROOT, "%.1f", it) },
        day?.recovery?.let { "Recovery $it%" },
        day?.sleep?.asleep?.toMinutes()?.let { "Sleep ${it / 60}h ${it % 60}m" },
        day?.steps?.let { "$it steps" },
    )
    return "Home · ${state.selectedDate}\n" + readings.joinToString(" · ").ifEmpty { "No readings recorded" }
}

internal fun questionWithContext(question: String, snapshot: String?): String =
    if (snapshot == null) question else snapshot + "\n\n" + question.trim().ifBlank { "Summarize this day." }

// Reuse the same allowlisted text in the composer and in conversation history.
// Unrecognized content must stay readable as the original message.
private val reading = Regex("""Strain \d+\.\d|Recovery \d+%|Sleep \d+h \d+m|\d+ steps""")

internal fun sentHomeContext(text: String): Pair<String, String>? {
    if (!text.startsWith("Home · ")) return null
    val boundary = text.indexOf("\n\n")
    if (boundary !in 1..160) return null
    val snapshot = text.substring(0, boundary)
    val date = snapshot.substringBefore('\n').removePrefix("Home · ")
    if (runCatching { LocalDate.parse(date) }.isFailure) return null
    val values = snapshot.substringAfter('\n', "")
    if (values != "No readings recorded" && !values.split(" · ").all(reading::matches)) return null
    val question = text.substring(boundary + 2).takeIf { it.isNotBlank() } ?: return null
    return snapshot to question
}

@Composable
internal fun HomeContextPreview(snapshot: String, tint: Color, modifier: Modifier = Modifier, remove: (() -> Unit)? = null) {
    val date = remember(snapshot) {
        val raw = snapshot.substringBefore('\n').removePrefix("Home · ")
        runCatching { LocalDate.parse(raw).format(DateTimeFormatter.ofPattern("d MMM yyyy")) }.getOrDefault(raw)
    }
    val readings = remember(snapshot) { snapshot.substringAfter('\n', "").split(" · ") }
    val base = lerp(Palette.surface, tint, if (Palette.isDark) .14f else .09f)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(base)
        .padding(start = 14.dp, end = 10.dp, bottom = 10.dp)) {
        Row(Modifier.heightIn(min = if (remove == null) 40.dp else 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CropFree, null, Modifier.size(18.dp), tint = Palette.textSecondary)
            Text("Home · $date", Modifier.weight(1f).padding(start = 8.dp),
                style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            if (remove != null) IconButton(onClick = remove) {
                Icon(Icons.Outlined.Close, "Remove screen context", Modifier.size(20.dp), tint = Palette.textPrimary)
            }
        }
        val columns = if (LocalDensity.current.fontScale > 1.2f || readings.size == 1) 1 else 2
        readings.chunked(columns).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { entry ->
                    val marker = when {
                        entry.startsWith("Sleep") -> Color(0xFF9582ED)
                        entry.startsWith("Recovery") -> Palette.recovery
                        entry.startsWith("Strain") -> Palette.strain
                        else -> Palette.textSecondary
                    }
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(marker, RoundedCornerShape(50)))
                        Text(entry, Modifier.padding(start = 7.dp), style = MaterialTheme.typography.bodyMedium,
                            color = Palette.textPrimary)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttachmentChoices(
    file: CoachAttachment?, snapshot: String?, pick: (String) -> Unit,
    attach: (String) -> Unit, dismiss: () -> Unit,
) {
    val allowPhoto = file?.pdf != true && (file?.pages?.size ?: 0) < MAX_COACH_PHOTOS
    OpenHealthBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Text("Attach", Modifier.padding(start = 6.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.surface)) {
                AttachmentChoice("Camera", Icons.Outlined.CameraAlt, allowPhoto) { pick("camera") }
                AttachmentChoice("Upload images", Icons.Outlined.Image, allowPhoto) { pick("image/*") }
                AttachmentChoice("Upload PDF", Icons.Outlined.PictureAsPdf, file == null) { pick("application/pdf") }
            }
            Text(when {
                file?.pdf == true -> "Remove this PDF to attach another file."
                !allowPhoto -> "Remove a photo to add another."
                file != null -> "${file.pages.size} of $MAX_COACH_PHOTOS photos · 20 MB per file"
                else -> "$MAX_COACH_PHOTOS photos or 1 PDF (10 pages) · 20 MB each"
            }, Modifier.padding(horizontal = 8.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            if (snapshot != null && file == null) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Palette.surface)
                    .clickable(role = Role.Button, onClickLabel = "Attach Home summary") { attach(snapshot) }
                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CropFree, null, tint = Palette.textPrimary)
                        Text("Screen context", Modifier.weight(1f).padding(start = 12.dp),
                            style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Icon(Icons.Outlined.Add, null, tint = Palette.textPrimary)
                    }
                    Text(snapshot, color = Palette.textPrimary, style = MaterialTheme.typography.bodyMedium)
                    Text("Only these readings will be attached.", color = Palette.textSecondary,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AttachmentChoice(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val color = if (enabled) Palette.textPrimary else Palette.textMuted
    Row(Modifier.fillMaxWidth().clickable(enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = color)
    }
}
