package dev.watchtracker.ui.liquid

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.glass.GlassSurface
import com.kyant.shapes.Capsule

/** A brief message floating over the page, in place of a Material snackbar. */
@Composable
internal fun GlassNotice(message: String, modifier: Modifier = Modifier) = GlassSurface(
    modifier.semantics { liveRegion = LiveRegionMode.Polite }, shape = Capsule(),
) {
    Text(message, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = glassInk, style = MaterialTheme.typography.bodyMedium)
}
