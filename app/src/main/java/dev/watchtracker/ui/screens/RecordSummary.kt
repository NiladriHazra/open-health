package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.records.RecordKind
import dev.watchtracker.ui.theme.Palette

/** Style printed labels only. Never parse, normalize or calculate a dose from an excerpt. */
internal fun recordLabelEnd(line: String): Int {
    val separator = line.indexOf(':')
    if (separator !in 1..64 || !line.take(separator).any { it.isLetter() }) return 0
    if (line.getOrNull(separator + 1)?.isWhitespace() == false) return 0
    return separator + 1
}

@Composable
internal fun RecordSummary(kind: RecordKind, summary: String) {
    Text("Summary", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium,
        color = Palette.textPrimary)
    SelectionContainer {
        if (kind != RecordKind.MEDICATION) {
            Text(summary, style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in summary.lines()) {
                if (line.isBlank()) {
                    Spacer(Modifier.height(2.dp))
                    continue
                }
                val end = recordLabelEnd(line)
                val bullet = line.trimStart().let { it.startsWith("•") || it.startsWith("- ") || it.startsWith("* ") }
                val heading = end == line.trimEnd().length
                val label = SpanStyle(fontWeight = FontWeight.SemiBold, color = Palette.textPrimary)
                Text(buildAnnotatedString {
                    append(line)
                    if (end > 0) addStyle(label, 0, end)
                }, if (heading) Modifier.padding(top = 6.dp) else Modifier,
                    style = when {
                        heading -> MaterialTheme.typography.titleMedium
                        bullet -> MaterialTheme.typography.bodyLarge.copy(textIndent = TextIndent(restLine = 14.sp))
                        else -> MaterialTheme.typography.bodyLarge
                    }, color = Palette.textPrimary)
            }
        }
    }
}
