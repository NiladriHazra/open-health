package dev.watchtracker.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.records.RecordDraft
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.theme.Palette

internal enum class ImportStatus(val label: String) {
    WAITING("Waiting"), READING("Reading…"), READY("Ready for review"), REVIEWED("Reviewed"), FAILED("Couldn’t read")
}

internal data class ImportRow(val number: Int, val status: ImportStatus, val draft: RecordDraft?)

/** Use the original position, not the number of successful drafts, to identify a failed file. */
internal fun recordImportRows(
    count: Int, reading: Int, completed: Map<Int, String>, drafts: List<RecordDraft>,
): List<ImportRow> = (1..count).map { number ->
    val draft = drafts.firstOrNull { it.id == completed[number] }
    val status = when {
        draft != null -> ImportStatus.READY
        number in completed -> ImportStatus.REVIEWED
        number < reading -> ImportStatus.FAILED
        number == reading -> ImportStatus.READING
        else -> ImportStatus.WAITING
    }
    ImportRow(number, status, draft)
}

@Composable
internal fun RecordImportQueue(rows: List<ImportRow>, review: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val active = rows.firstOrNull { it.status == ImportStatus.READING }
        Text(if (active != null) "Reading file ${active.number} of ${rows.size}" else "Review files",
            Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Palette.surface)) {
            rows.forEachIndexed { index, row ->
                val ready = row.draft
                if (index > 0) HorizontalDivider(Modifier.padding(start = 60.dp), color = Palette.divider)
                val action = if (ready == null) Modifier else Modifier.clickable(role = Role.Button,
                    onClickLabel = "Review file ${row.number}") { review(ready.id) }
                Row(Modifier.fillMaxWidth().then(action).padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(34.dp).background(Palette.surfaceHigh, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center) {
                        if (row.status == ImportStatus.READING) ActivityIndicator(
                            Modifier.size(18.dp).clearAndSetSemantics { }, color = Palette.accent)
                        else Icon(when (row.status) {
                            ImportStatus.READY, ImportStatus.REVIEWED -> Icons.Outlined.CheckCircle
                            ImportStatus.FAILED -> Icons.Outlined.ErrorOutline
                            else -> Icons.Outlined.Schedule
                        }, null, Modifier.size(20.dp), tint = if (row.status == ImportStatus.FAILED) Palette.critical else Palette.textSecondary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(ready?.title ?: "File ${row.number}", style = MaterialTheme.typography.titleSmall,
                            color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(row.status.label, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    if (ready != null) dev.watchtracker.ui.components.CardArrow()
                }
            }
        }
    }
}
