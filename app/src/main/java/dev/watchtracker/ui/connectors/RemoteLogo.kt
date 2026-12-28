package dev.watchtracker.ui.connectors

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.hairline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Tiny in-memory logo loader; misses (including SVG logos) fall back to a neutral app mark. */
private object LogoCache {
    private val cache = LruCache<String, ImageBitmap>(48)
    private val failed = HashSet<String>()

    suspend fun get(url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        if (url in failed) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                try {
                    conn.inputStream.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }.also { if (it != null) cache.put(url, it) else failed += url }
    }
}

@Composable
internal fun RemoteLogo(url: String?, name: String, size: Dp = 40.dp) {
    val bitmap by produceState<ImageBitmap?>(null, url) { value = url?.let { LogoCache.get(it) } }
    val image = bitmap ?: return MarkLogo(Icons.Outlined.Apps, name, size)
    val shape = RoundedCornerShape(size * 0.26f)
    Box(Modifier.size(size).clip(shape).background(Color.White).hairline(shape, strength = 0.6f), contentAlignment = Alignment.Center) {
        Image(image, name, Modifier.padding(size * 0.14f))
    }
}
