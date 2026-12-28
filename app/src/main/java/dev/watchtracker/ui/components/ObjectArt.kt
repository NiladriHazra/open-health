package dev.watchtracker.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/** One of the porcelain and glass objects. Decorative: the card beside it already says what it is. */
@Composable
internal fun ObjectArt(@DrawableRes art: Int, size: Dp, modifier: Modifier = Modifier) =
    ResourceImage(art, modifier.size(size))

/** A decorative drawable, decoded off the main thread. Vector drawables have no bitmap and are painted directly. */
@Composable
internal fun ResourceImage(@DrawableRes art: Int, modifier: Modifier = Modifier) {
    when (val image = rememberResourceBitmap(art)) {
        is ResourceBitmap.Ready -> Image(image.bitmap, null, modifier)
        ResourceBitmap.Fallback -> Image(painterResource(art), null, modifier)
        ResourceBitmap.Loading -> Spacer(modifier)
    }
}
