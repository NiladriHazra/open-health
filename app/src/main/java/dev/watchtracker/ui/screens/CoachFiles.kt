package dev.watchtracker.ui.screens

import dev.watchtracker.ui.components.LoadingRow
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import androidx.compose.ui.draw.clipToBounds
import dev.watchtracker.data.replacePhoto
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.MAX_COACH_PHOTOS
import dev.watchtracker.data.SentPhotoPreviews
import dev.watchtracker.data.prepareCoachAttachment
import dev.watchtracker.data.prepareCoachPhotos
import dev.watchtracker.ui.components.rememberCameraAction
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.DarkGlass
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

internal class CoachDraft {
    val text = mutableStateOf("")
    var feedback by mutableStateOf<FeedbackDraft?>(null)
    var homeSummary by mutableStateOf<String?>(null)
    var file by mutableStateOf<CoachAttachment?>(null)
    // Share the bounded JPEGs. Decode tiles near display size and only the open photo at full size.
    val previews: List<ByteArray> get() = file?.takeUnless { it.pdf }?.pages.orEmpty()
    var loading by mutableStateOf(false)
    var issue by mutableStateOf<String?>(null)
    var sending by mutableStateOf(false)
        private set
    var revision = 0
        private set

    val remainingPhotos: Int
        get() = file?.let { if (it.pdf) 0 else MAX_COACH_PHOTOS - it.pages.size } ?: MAX_COACH_PHOTOS

    fun remove(index: Int) {
        if (loading) return
        val original = file ?: return
        if (original.pdf) file = null else {
            if (index !in original.pages.indices) return
            file = original.withoutPhoto(index)
        }
        issue = null
    }

    // Keep the entire draft intact until the server acknowledges it. A late callback
    // cannot resurrect deleted photos or put previews into a different conversation.
    fun beginSend(sent: SentPhotoPreviews, threadId: String, ordinal: Int, label: String): (String?) -> Unit {
        val attachment = requireNotNull(file)
        val attempt = ++revision
        sending = true
        loading = true
        issue = null
        return complete@{ error ->
            if (revision != attempt || !sending) return@complete
            if (error == null) {
                if (!attachment.pdf) sent.save(threadId, ordinal, label, attachment.pages)
                reset()
            } else {
                sending = false
                loading = false
                issue = error
            }
        }
    }

    fun reset() {
        revision++
        sending = false
        loading = false
        file = null
        issue = null
        homeSummary = null
        feedback = null
        text.value = ""
    }
}

private data class CameraOutput(val file: File, val uri: Uri)

/** Activity memory only. No file URI or image bytes are ever written to the conversation. */
internal class CoachFileSession : ViewModel() {
    private val drafts = mutableMapOf<String, CoachDraft>()
    val sent = SentPhotoPreviews()
    private var owner: String? = null
    private var pending: CoachDraft? = null
    private var camera: CameraOutput? = null
    private var cleaned = false
    private var compactThread: String? = null
    private var compact = mutableStateOf<Int?>(null)

    /** Survive rotation within this account and thread, without serializing private chat state. */
    fun compactIndex(account: String?, threadId: String, ready: Boolean): MutableState<Int?> {
        if (owner != account) bind(account, consent = true)
        val thread = threadId.takeIf { ready }
        if (compactThread != thread) {
            compactThread = thread
            compact = mutableStateOf(null)
        }
        return compact
    }

    fun bind(account: String?, consent: Boolean) {
        if (!consent || owner != account) clearSession()
        owner = account
    }

    fun draft(account: String?, threadId: String): CoachDraft {
        if (owner != account) bind(account, consent = true)
        return drafts.getOrPut(threadId) { CoachDraft() }
    }

    fun forget(threadId: String) {
        val draft = drafts[threadId]
        if (pending === draft) cancel()
        draft?.reset()
        sent.forget(threadId)
    }

    // Keep any visible composer's state object registered after a user-initiated clear.
    fun clearTranscripts() {
        compact.value = null
        drafts.keys.forEach(::forget)
        cancel()
    }

    fun clearSession() {
        clearTranscripts()
        compactThread = null
        drafts.clear()
    }

    override fun onCleared() = clearSession()

    fun begin(draft: CoachDraft) { pending = draft }

    fun cancel() {
        pending = null
        camera?.file?.delete()
        camera = null
    }

    fun cameraUri(context: Context): Uri {
        val folder = File(context.cacheDir, "workout-shares/coach-camera").apply { mkdirs() }
        if (!cleaned) {
            // Clean up an interrupted capture after process death.
            folder.listFiles()?.filter { it.name.startsWith("shot-") }?.forEach { it.delete() }
            cleaned = true
        }
        val target = File.createTempFile("shot-", ".jpg", folder)
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.workout", target)
            camera = CameraOutput(target, uri)
            uri
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    fun cameraResult(context: Context, ok: Boolean, replacing: Int? = null) {
        val output = camera
        camera = null
        if (!ok || output == null) {
            output?.file?.delete()
            cancel()
            return
        }
        prepare(output.file) { old ->
            if (replacing == null) prepareCoachPhotos(context, listOf(output.uri), old)
            else requireNotNull(old).replacePhoto(replacing, prepareCoachPhotos(context, listOf(output.uri)).pages.single())
        }
    }

    fun prepare(temporary: File? = null, read: suspend (CoachAttachment?) -> CoachAttachment) {
        val target = pending
        pending = null
        if (target == null) {
            temporary?.delete()
            return
        }
        val revision = target.revision
        target.loading = true
        target.issue = null
        viewModelScope.launch {
            try {
                val before = target.file
                val next = read(before)
                ensureActive()
                if (target.revision != revision) return@launch
                val others = drafts.values.filterNot { it === target }
                val otherBytes = others.sumOf { it.file?.pages?.sumOf { bytes -> bytes.size } ?: 0 }
                require(otherBytes + next.pages.sumOf { it.size } <= 24 * 1024 * 1024) {
                    "Send or remove a pending attachment from another chat first."
                }
                target.file = next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (target.revision != revision) return@launch
                target.issue = (e as? IllegalArgumentException)?.message ?: "Couldn’t prepare this file. Try a different one."
            } finally {
                temporary?.delete()
                if (target.revision == revision) target.loading = false
            }
        }
    }
}

@Composable
internal fun rememberCoachPicker(
    session: CoachFileSession, draft: CoachDraft, replaceIndex: () -> Int? = { null },
): (String) -> Unit {
    val app = LocalContext.current.applicationContext
    val pdf = rememberLauncherForActivityResult(remember { ActivityResultContracts.GetContent() }) { uri ->
        if (uri == null) session.cancel() else session.prepare { previous ->
            require(previous == null) { "Remove the existing attachment before adding a PDF." }
            prepareCoachAttachment(app, uri).also { require(it.pdf) { "Choose a PDF document." } }
        }
    }
    val remaining = draft.remainingPhotos
    val one = rememberLauncherForActivityResult(remember { ActivityResultContracts.PickVisualMedia() }) { uri ->
        if (uri == null) session.cancel() else session.prepare { previous -> prepareCoachPhotos(app, listOf(uri), previous) }
    }
    val multiple = remember(remaining) { ActivityResultContracts.PickMultipleVisualMedia(remaining.coerceAtLeast(2)) }
    val photos = rememberLauncherForActivityResult(multiple) { uris ->
        if (uris.isEmpty()) session.cancel() else session.prepare { previous -> prepareCoachPhotos(app, uris, previous) }
    }
    val camera = rememberLauncherForActivityResult(remember { ActivityResultContracts.TakePicture() }) { ok -> session.cameraResult(app, ok, replaceIndex()) }
    fun pick(type: String) {
        if (!draft.loading) {
            session.begin(draft)
            try {
                when (type) {
                    "camera" -> camera.launch(session.cameraUri(app))
                    "application/pdf" -> pdf.launch(type)
                    else -> {
                        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        if (remaining == 1) one.launch(request) else photos.launch(request)
                    }
                }
            } catch (_: Exception) {
                session.cancel()
                draft.issue = if (type == "camera") "Couldn’t open the camera. Choose a photo instead." else "Couldn’t open the file picker."
            }
        }
    }
    val takePhoto = rememberCameraAction(enabled = !draft.loading, owner = draft, onDenied = { draft.issue = it }) {
        pick("camera")
    }
    return { type -> if (type == "camera") takePhoto() else pick(type) }
}

@Composable
internal fun CoachAttachments(draft: CoachDraft, tint: Color, animateAddition: Boolean = true) {
    val file = draft.file
    if (file != null) {
        if (file.pdf) {
            var preview by remember(file) { mutableStateOf(false) }
            if (preview) PhotoViewer(file.pages, 0, pdf = true) { preview = false }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tint.copy(.11f)).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.PictureAsPdf, null, tint = Palette.textPrimary)
                Column(Modifier.weight(1f).clickable(onClickLabel = "Preview PDF") { preview = true }
                    .heightIn(min = 48.dp).padding(10.dp)) {
                    Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                    Text("${file.label} · Preview", color = Palette.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
                IconButton({ draft.remove(0) }, enabled = !draft.loading) { Icon(Icons.Outlined.Close, "Remove PDF", tint = Palette.textPrimary) }
            }
        } else {
            val list = rememberLazyListState()
            val photos = file.pages
            val count = photos.size
            val tile = if (count == 1) 104.dp else 92.dp
            val animate = animateAddition && !dev.watchtracker.ui.components.rememberReduceMotion()
            var previousCount by remember { mutableIntStateOf(0) }
            LaunchedEffect(count) {
                val added = count > previousCount
                previousCount = count
                if (added && count > 1) {
                    if (animate) list.animateScrollToItem(count - 1) else list.scrollToItem(count - 1)
                }
            }
            LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(count) { i ->
                    Box(Modifier.size(tile)) {
                        PreviewImage(photos, i, tile - 8.dp, Modifier.fillMaxSize().padding(4.dp))
                        IconButton({ draft.remove(i) }, Modifier.align(Alignment.TopEnd).size(44.dp), enabled = !draft.loading) {
                            Icon(Icons.Outlined.Close, "Remove photo ${i + 1}", tint = Color.White,
                                modifier = Modifier.size(22.dp).background(Color.Black.copy(alpha = .72f), CircleShape).padding(4.dp))
                        }
                    }
                }
            }
        }
        val countLabel = if (!file.pdf && file.pages.size > 1) "${file.pages.size}/$MAX_COACH_PHOTOS · " else ""
        Text("${countLabel}Shared with Atom’s AI provider on send.", Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary)
    }
    if (draft.loading) LoadingRow("Adding attachment…")
    draft.issue?.let { issue ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(issue, Modifier.weight(1f).padding(start = 5.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textPrimary)
            IconButton({ draft.issue = null }) { Icon(Icons.Outlined.Close, "Dismiss attachment error", tint = Palette.textSecondary) }
        }
    }
}

@Composable
internal fun SentPhotos(photos: List<ByteArray>) {
    if (photos.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.CenterEnd) {
        val columns = photos.size.coerceAtMost(3)
        val gap = 6.dp
        val tile = minOf(if (columns == 1) 166.dp else 148.dp,
            (maxWidth - gap * (columns - 1)) / columns)
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(gap)) {
            photos.indices.chunked(columns).forEach { indices ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    indices.forEach { i -> PreviewImage(photos, i, tile, Modifier.size(tile)) }
                }
            }
        }
    }
}

private val tileDecoder = Dispatchers.Default.limitedParallelism(2)

/** Match ContentScale.Crop without retaining the offscreen portion of every JPEG. */
internal data class ChatTile(val width: Int, val height: Int, val side: Int) {
    val left get() = (width - side) / 2
    val top get() = (height - side) / 2
}

internal fun chatTile(width: Int, height: Int, edge: Int): ChatTile {
    val small = minOf(width, height)
    require(small > 0 && edge > 0)
    val side = minOf(small, edge)
    fun scaled(px: Int) = ((px.toLong() * side + small / 2) / small).toInt()
    return ChatTile(scaled(width), scaled(height), side)
}

private fun decodeTile(data: ByteArray, edge: Int): ImageBitmap? = try {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data))) { decoder, info, _ ->
        val tile = chatTile(info.size.width, info.size.height, edge)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize(tile.width, tile.height)
        decoder.crop = Rect(tile.left, tile.top, tile.left + tile.side, tile.top + tile.side)
    }.asImageBitmap()
} catch (_: IOException) {
    null
}

@Composable
private fun PreviewImage(photos: List<ByteArray>, index: Int, tile: Dp, modifier: Modifier) {
    val data = photos.getOrNull(index) ?: return
    key(data) {
        val edge = with(androidx.compose.ui.platform.LocalDensity.current) { tile.roundToPx().coerceAtLeast(1) }
        val image by produceState<ImageBitmap?>(null, data, edge) {
            value = withContext(tileDecoder) { decodeTile(data, edge) }
        }
        var open by remember { mutableStateOf(false) }
        val photo = image
        Box(modifier.clip(RoundedCornerShape(15.dp)).background(Palette.chip)
            .clickable(enabled = photo != null, onClickLabel = "View photo") { open = true }) {
            if (photo != null) Image(photo, "Photo ${index + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (open && photo != null) PhotoViewer(photos, index) { open = false }
    }
}

@Composable
internal fun PhotoViewer(
    photos: List<ByteArray>, initial: Int, pdf: Boolean = false,
    footer: (@Composable (Int) -> Unit)? = null, privateDocument: Boolean = false, dismiss: () -> Unit,
) {
    var index by remember(photos, initial) { mutableIntStateOf(initial) }
    val data = photos.getOrNull(index) ?: return
    key(data) {
        FullPhoto(data, index, photos.size, { index = it }, dismiss, pdf, footer, privateDocument)
    }
}

@Composable
private fun FullPhoto(
    data: ByteArray, index: Int, count: Int, move: (Int) -> Unit, dismiss: () -> Unit, pdf: Boolean,
    footer: (@Composable (Int) -> Unit)?, privateDocument: Boolean,
) {
    val item = if (pdf) "page" else "photo"
    var failed by remember(data) { mutableStateOf(false) }
    val full by produceState<ImageBitmap?>(null, data) {
        value = withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap()
        }
        failed = value == null
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
        securePolicy = if (privateDocument) androidx.compose.ui.window.SecureFlagPolicy.SecureOn
            else androidx.compose.ui.window.SecureFlagPolicy.Inherit,
    )) {
        DarkGlass(Color.Black) { PhotoFrame(index, footer) {
            val photo = full
            if (photo != null) {
                var zoom by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                fun toggleZoom() {
                    zoom = if (zoom > 1f) 1f else 2f
                    offset = Offset.Zero
                }
                Image(photo, "${item.replaceFirstChar { it.uppercase() }} ${index + 1}", Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { toggleZoom() })
                    }
                    .pointerInput(photo) {
                        val fit = minOf(size.width.toFloat() / photo.width, size.height.toFloat() / photo.height)
                        detectTransformGestures { center, pan, factor, _ ->
                            val next = (zoom * factor).coerceIn(1f, 5f)
                            val delta = center - Offset(size.width / 2f, size.height / 2f)
                            val moved = delta + (offset - delta) * (next / zoom) + pan
                            val x = ((photo.width * fit * next - size.width) / 2f).coerceAtLeast(0f)
                            val y = ((photo.height * fit * next - size.height) / 2f).coerceAtLeast(0f)
                            offset = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
                            zoom = next
                        }
                    }.graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = offset.x
                        translationY = offset.y
                    }, contentScale = ContentScale.Fit)
                if (footer != null) GlassIconButton(::toggleZoom, Modifier.align(Alignment.TopStart).padding(8.dp)) {
                    Icon(if (zoom > 1f) Icons.Outlined.ZoomOut else Icons.Outlined.ZoomIn,
                        if (zoom > 1f) "Fit entire photo" else "Zoom in", Modifier.size(22.dp))
                }
            } else if (failed) {
                Text("Couldn’t load this $item.", Modifier.align(Alignment.Center), color = Color.White)
            } else {
                ActivityIndicator(Modifier.align(Alignment.Center), color = Color.White)
            }
            if (count > 1) {
                Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)
                    .background(Color.Black.copy(.76f), CircleShape), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton({ move(index - 1) }, enabled = index > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous $item",
                            tint = Color.White.copy(if (index > 0) 1f else .32f))
                    }
                    Text("${index + 1} of $count", color = Color.White)
                    GlassIconButton({ move(index + 1) }, enabled = index < count - 1) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next $item",
                            tint = Color.White.copy(if (index < count - 1) 1f else .32f))
                    }
                }
            }
            if (footer != null) GlassTextButton(dismiss, Modifier.align(Alignment.TopEnd).padding(8.dp), prominent = true) {
                Text("Done")
            } else GlassIconButton(dismiss, Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Outlined.Close, if (pdf) "Close PDF" else "Close photo", Modifier.size(22.dp))
            }
        } }
    }
}

@Composable
private fun PhotoFrame(index: Int, footer: (@Composable (Int) -> Unit)?, content: @Composable BoxScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds(), content = content)
        footer?.invoke(index)
    }
}
