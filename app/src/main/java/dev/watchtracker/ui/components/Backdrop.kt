package dev.watchtracker.ui.components

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Generated background artwork. SKY and PIXEL have light and dark versions; the others work in both. */
enum class BackdropArt { SKY, PIXEL, SLEEP, RECOVERY, STRAIN }

/** Time-of-day sky (bg_sky_dawn, bg_sky_morning, …) when that artwork is bundled. */
@Composable
private fun phaseSky(dark: Boolean): Int? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val phase = dev.watchtracker.ui.theme.Palette.phase
    // In a forced theme that disagrees with the clock, use a sky that matches the theme instead.
    val name = when {
        dark == phase.dark -> phase.art
        dark -> dev.watchtracker.domain.DayPhase.NIGHT.art
        else -> dev.watchtracker.domain.DayPhase.MORNING.art
    }
    @Suppress("DiscouragedApi")
    val id = remember(name) { context.resources.getIdentifier(name, "drawable", context.packageName) }
    return id.takeIf { it != 0 }
}

internal fun BackdropArt.drawable(dark: Boolean): Int = when (this) {
    BackdropArt.SKY -> if (dark) R.drawable.bg_sky_dark else R.drawable.bg_sky_light
    BackdropArt.PIXEL -> if (dark) R.drawable.bg_pixel_dark else R.drawable.bg_pixel_light
    BackdropArt.STRAIN -> R.drawable.bg_strain
    BackdropArt.SLEEP -> R.drawable.bg_sleep
    BackdropArt.RECOVERY -> R.drawable.bg_recovery
}

internal sealed interface ResourceBitmap {
    data object Loading : ResourceBitmap
    data object Fallback : ResourceBitmap
    data class Ready(val bitmap: ImageBitmap) : ResourceBitmap
}

private object PreparedBitmaps {
    private val cache = object : LruCache<Long, ImageBitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private fun key(resources: Resources, @DrawableRes id: Int): Long =
        (resources.configuration.densityDpi.toLong() shl 32) or (id.toLong() and 0xFFFFFFFFL)

    fun get(resources: Resources, @DrawableRes id: Int): ImageBitmap? =
        if (id == 0) null else cache.get(key(resources, id))

    fun decode(resources: Resources, @DrawableRes id: Int): ImageBitmap? {
        if (id == 0) return null
        val k = key(resources, id)
        return cache.get(k) ?: BitmapFactory.decodeResource(resources, id)
            ?.apply { prepareToDraw() }
            ?.asImageBitmap()
            ?.also { cache.put(k, it) }
    }
}

@Composable
internal fun rememberResourceBitmap(@DrawableRes id: Int): ResourceBitmap {
    if (LocalInspectionMode.current) return ResourceBitmap.Fallback
    val resources = LocalContext.current.resources
    return key(id, resources) {
        val cached = remember { PreparedBitmaps.get(resources, id) }
        if (cached != null) {
            ResourceBitmap.Ready(cached)
        } else {
            produceState<ResourceBitmap>(ResourceBitmap.Loading) {
                val decoded = withContext(Dispatchers.Default) { PreparedBitmaps.decode(resources, id) }
                value = decoded?.let(ResourceBitmap::Ready) ?: ResourceBitmap.Fallback
            }.value
        }
    }
}

/** Full-bleed generated artwork behind a screen's top area, fading into [fadeTo] at the bottom. */
@Composable
fun Backdrop(
    art: BackdropArt,
    dark: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 420.dp,
    fadeTo: Color,
) {
    val id = (if (art == BackdropArt.SKY) phaseSky(dark) else null) ?: art.drawable(dark)
    val image = rememberResourceBitmap(id)
    val veil = remember(fadeTo) {
        Brush.verticalGradient(
            // A gentle veil over the whole art so text on it always reads.
            0f to fadeTo.copy(alpha = 0.38f),
            0.55f to fadeTo.copy(alpha = 0.3f),
            0.8f to fadeTo.copy(alpha = 0.7f),
            1f to fadeTo,
        )
    }
    Box(modifier.fillMaxWidth().height(height)) {
        when (image) {
            is ResourceBitmap.Ready -> Image(
                bitmap = image.bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            ResourceBitmap.Fallback -> Image(
                painter = painterResource(id),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            ResourceBitmap.Loading -> Unit
        }
        // Blend the bottom ~45% into the screen colour so content below sits on a clean surface.
        Box(Modifier.fillMaxSize().background(veil))
    }
}
