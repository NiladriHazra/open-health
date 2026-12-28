package dev.watchtracker.ui.food

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.watchtracker.data.CoachAttachment
import dev.watchtracker.data.MAX_COACH_PHOTOS
import dev.watchtracker.data.prepareCoachPhotos
import dev.watchtracker.data.replacePhoto
import dev.watchtracker.ui.screens.CoachAttachments
import dev.watchtracker.ui.screens.CoachDraft
import dev.watchtracker.ui.screens.CoachFileSession
import dev.watchtracker.ui.screens.SentPhotos
import dev.watchtracker.ui.screens.rememberCoachPicker
import dev.watchtracker.ui.theme.Palette

internal enum class MealPicker { CAMERA, GALLERY }

/** A dedicated picker session. No access to a conversation, chat history, or PDFs. */
@Composable
internal fun MealPhotoPicker(
    draft: CoachDraft, initial: MealPicker?, enabled: Boolean = true, describe: () -> Unit,
) {
    val session: CoachFileSession = viewModel(key = "meal-photos")
    var replaceIndex by remember(draft) { mutableStateOf<Int?>(null) }
    var viewing by remember(draft) { mutableStateOf<Int?>(null) }
    var previous by remember(draft) { mutableStateOf(draft.previews) }
    var camera by remember(draft) { mutableStateOf(false) }
    var openedInitial by rememberSaveable { mutableStateOf(false) }
    val app = LocalContext.current.applicationContext
    val open = rememberCoachPicker(session, draft)
    val replaceFromPhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val index = replaceIndex
        if (uri == null || index == null) session.cancel()
        else session.prepare { old ->
            requireNotNull(old).replacePhoto(index, prepareCoachPhotos(app, listOf(uri)).pages.single())
        }
    }
    val focus = LocalFocusManager.current
    DisposableEffect(draft) {
        onDispose {
            session.cancel()
            draft.reset()
        }
    }
    fun pick(source: MealPicker, replace: Int? = null) {
        if (!enabled || draft.loading || (replace == null && draft.remainingPhotos == 0)) return
        replaceIndex = replace
        focus.clearFocus()
        when {
            source == MealPicker.CAMERA -> camera = true
            replace == null -> open("image/*")
            else -> {
                // Import during a retake replaces the chosen slot even at the photo limit.
                session.begin(draft)
                runCatching {
                    replaceFromPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.onFailure {
                    session.cancel()
                    draft.issue = "Couldn’t open your photos."
                }
            }
        }
    }
    LaunchedEffect(initial) {
        if (initial != null && !openedInitial) {
            openedInitial = true
            pick(initial)
        }
    }
    LaunchedEffect(draft.file) {
        val current = draft.previews
        newPhotoIndex(previous, current)?.let { viewing = it }
        previous = current
    }
    if (camera && enabled) {
        MealCamera(session, draft, replaceIndex,
            onImport = {
                camera = false
                pick(MealPicker.GALLERY, replaceIndex)
            },
            describe = {
                camera = false
                viewing = null
                describe()
            },
            close = { camera = false },
        )
    } else viewing?.let { index ->
        MealPhotoViewer(draft.previews, index, draft.loading, draft.issue,
            importPhoto = if (draft.remainingPhotos > 0) ({ pick(MealPicker.GALLERY) }) else null,
            retake = { pick(MealPicker.CAMERA, it) }, describe = {
                viewing = null
                describe()
            }, close = { viewing = null })
    }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CoachAttachments(draft, Palette.accent)
        if (enabled && !draft.loading) {
            if (draft.remainingPhotos == 0) {
                Text("$MAX_COACH_PHOTOS photos added. Remove one to add another.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SecondaryButton("Camera", Icons.Outlined.CameraAlt, Modifier.weight(1f)) { pick(MealPicker.CAMERA) }
                    SecondaryButton("Photos", Icons.Outlined.PhotoLibrary, Modifier.weight(1f)) { pick(MealPicker.GALLERY) }
                }
            }
        }
    }
}

/** Reuse the zoomable, downsampled tiles during processing and review. */
@Composable
internal fun MealPhotoStrip(photos: CoachAttachment) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(photos.pages.size) { index ->
            Box(Modifier.width(if (photos.pages.size == 1) 160.dp else 100.dp)) {
                SentPhotos(listOf(photos.pages[index]))
            }
        }
    }
}
