package dev.watchtracker.ui.food

import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.screens.PhotoViewer

/** Existing bounded JPEGs are shared by reference. Removing a tile must not reopen the viewer. */
internal fun newPhotoIndex(before: List<ByteArray>, after: List<ByteArray>): Int? =
    after.indices.firstOrNull { i -> before.none { it === after[i] } }

/** The platform camera controls the shutter, flash and focus. No analysis starts in this viewer. */
@Composable
internal fun MealPhotoViewer(
    photos: List<ByteArray>, initial: Int, busy: Boolean, issue: String?,
    importPhoto: (() -> Unit)?, retake: ((Int) -> Unit)?, describe: () -> Unit, close: () -> Unit,
) {
    PhotoViewer(photos, initial, footer = { index ->
        Column(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusText(when {
                busy -> "Preparing photo…"
                issue != null -> issue
                retake == null -> "Sample photo · Offline preview"
                else -> "Check your photo"
            }, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = Color.White, style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center))
            Text("Pinch or double-tap to zoom", color = Color.LightGray,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                if (importPhoto != null) GlassTextButton(importPhoto, Modifier.weight(1f), enabled = !busy, prominent = true) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.PhotoLibrary, null, Modifier.size(23.dp))
                        Text("Import", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (retake != null) GlassTextButton({ retake(index) }, Modifier.weight(1f), enabled = !busy) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.CameraAlt, null, Modifier.size(23.dp))
                        Text("Retake", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Button(describe, enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 17.dp, vertical = 14.dp), tint = Color.White, ink = Color.Black) {
                    Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Describe", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }, dismiss = close)
}
