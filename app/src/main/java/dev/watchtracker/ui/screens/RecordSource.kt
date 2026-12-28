package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.StatusText
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.prepareCoachAttachment
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The debug review can supply synthetic pages without opening the system picker. */
internal class SourceSample(val pages: List<ByteArray>, val open: Boolean)
internal val LocalSourceSample = staticCompositionLocalOf<SourceSample?> { null }

private object CompareDocument : ActivityResultContracts.GetContent() {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "image/*"))
}

internal fun sourceInfo(pages: Int, added: Long, zone: ZoneId): String {
    if (added <= 0L) return if (pages > 0) "Import date unavailable" else "Save date unavailable"
    val date = Instant.ofEpochMilli(added).atZone(zone).toLocalDate()
    return (if (pages > 0) "Imported " else "Saved ") + recDate.format(date)
}

@Composable
internal fun RecordSource(
    pages: Int, added: Long, previews: List<ByteArray>? = null,
    pickDate: (() -> Unit)? = null, reportDate: LocalDate? = null,
) {
    val context = LocalContext.current.applicationContext
    val preview = LocalLabPreview.current != null
    val sample = LocalSourceSample.current.takeIf { preview }
    val scope = rememberCoroutineScope()
    val canReview = !previews.isNullOrEmpty()
    var showing by remember { mutableStateOf(canReview && sample?.open == true) }
    var comparison by remember { mutableStateOf(sample?.takeIf { !canReview && it.open }?.pages) }
    var loading by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(CompareDocument) { uri ->
        if (uri == null || preview) return@rememberLauncherForActivityResult
        loading = true
        scope.launch {
            try {
                require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                // A separate local rendering only. No extraction, URI lease, record mutation or upload.
                comparison = prepareCoachAttachment(context, uri).pages
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                issue = "Couldn’t open this file. Try an image or a PDF of up to 10 pages."
            } finally {
                loading = false
            }
        }
    }
    val count = when {
        pages <= 0 -> "No source attached"
        pages == 1 -> "1 source page"
        else -> "$pages source pages"
    }
    val shape = RoundedCornerShape(18.dp)
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(shape).background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button,
            onClickLabel = if (canReview) "Review source pages" else "Source details") {
            if (canReview) showing = true else expanded = !expanded
        }.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                if (pages > 1) Box(Modifier.size(28.dp, 35.dp).rotate(-12f)
                    .background(Palette.track, RoundedCornerShape(5.dp)))
                Icon(Icons.Outlined.Description, null, Modifier.size(29.dp, 36.dp).rotate(6f)
                    .background(Palette.surfaceHigh, RoundedCornerShape(5.dp)).padding(3.dp), tint = Palette.textSecondary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (canReview) "Review $count" else count, style = MaterialTheme.typography.titleSmall,
                    color = Palette.textPrimary)
                Text(sourceInfo(pages, added, ZoneId.systemDefault()), style = MaterialTheme.typography.bodySmall,
                    color = Palette.textSecondary)
                if (pages > 0 && !canReview) Text(if (previews == null) "Original file not saved" else "Preview no longer available",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            Icon(when {
                canReview -> Icons.Outlined.ChevronRight
                expanded -> Icons.Outlined.KeyboardArrowUp
                else -> Icons.Outlined.KeyboardArrowDown
            }, null, tint = Palette.textSecondary)
        }
        if (expanded && !canReview) Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Compare a PDF or image on this phone. It won’t be saved or sent to Atom.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            issue?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.critical) }
            TextButton({
                issue = null
                if (preview) comparison = sample?.pages
                else try { picker.launch("*/*") } catch (_: Exception) { issue = "Couldn’t open the file picker." }
            }, enabled = !loading && (!preview || sample != null)) {
                StatusText(if (loading) "Opening…" else if (preview) "Compare sample" else "Choose file to compare")
            }
        }
    }
    val viewed = if (showing) previews else comparison
    if (!viewed.isNullOrEmpty()) {
        fun close() {
            showing = false
            comparison = null
        }
        PhotoViewer(viewed, 0, pdf = true, privateDocument = !preview, footer = {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when {
                    comparison != null -> "Comparison only · File not attached"
                    reportDate == null -> "Find the report date"
                    else -> "Report date · ${recDate.format(reportDate)}"
                }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Color.White)
                if (pickDate != null) Button({ close(); pickDate() }) {
                    Text(if (reportDate == null) "Add date" else "Edit date")
                }
            }
        }, dismiss = ::close)
    }
}
