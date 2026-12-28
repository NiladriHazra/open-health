package dev.watchtracker.ui.workout

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.compose.material.icons.filled.Close
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import dev.watchtracker.domain.workout.Exercise
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.ui.components.ActionPair
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.PairAction
import dev.watchtracker.ui.components.PillButton
import dev.watchtracker.ui.components.StatusBarScrim
import dev.watchtracker.ui.components.grain
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassNotice
import dev.watchtracker.ui.liquid.IconButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette

/** Full-screen header: title on the left, close on the right. [action] shares one capsule with close; [trailing] sits beside it. */
@Composable
internal fun ScreenHeader(title: String, onBack: () -> Unit, subtitle: String? = null, action: (@Composable () -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    // Title on the left, actions and a close button on the right.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            val headline = MaterialTheme.typography.headlineMedium
            Text(title, style = headline, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = headline.fontSize, stepSize = 1.sp))
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
        Spacer(Modifier.width(8.dp))
        if (action == null) RoundIcon(androidx.compose.material.icons.Icons.Filled.Close, "Close", onBack, size = 48.dp)
        else ActionPair {
            action()
            PairAction("Close", onBack) { Icon(androidx.compose.material.icons.Icons.Filled.Close, null, Modifier.size(23.dp), tint = Palette.textPrimary) }
        }
    }
}

/** Search field with the hairline rim. */
@Composable
internal fun SearchField(query: String, onQuery: (String) -> Unit, placeholder: String) = TextField(
    query, onQuery, Modifier.fillMaxWidth(), singleLine = true,
    placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)) },
)

@Composable
internal fun ExerciseRow(ex: Exercise, onClick: () -> Unit, trailing: @Composable () -> Unit = { Chevron(tint = Palette.textSecondary) }) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .cardSurface(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExerciseThumb(ex, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(ex.name, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${ex.primary.label} · ${ex.equipmentLabel}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        trailing()
    }
}

internal enum class ManageExercise { INFO, EDIT, REMOVE }

@Composable
private fun LibraryRow(ex: Exercise, open: (Exercise) -> Unit, manage: (Exercise) -> Unit) {
    if (ex.id.startsWith("custom:")) {
        ExerciseBrowserRow(ex, { open(ex) }) {
            IconButton({ manage(ex) }) {
                Icon(Icons.Outlined.Info, "Manage ${ex.name}", tint = Palette.textSecondary)
            }
        }
    } else ExerciseBrowserRow(ex, { open(ex) }) { Chevron(tint = Palette.textSecondary) }
}

/**
 * Searchable exercise library. In pick mode tapping adds the exercise; otherwise it opens the
 * exercise's progress.
 */
@Composable
internal fun LibraryScreen(
    title: String, onBack: () -> Unit, sample: Exercise? = null,
    reviewCreate: (() -> Unit)? = null,
    initialPanel: ManageExercise? = null, initialNotice: String? = null, onPick: (Exercise) -> Unit,
) {
    BackHandler(onBack = onBack)
    val preview = LocalManualActivityPreview.current
    val context = LocalContext.current
    var previewExercise by remember(sample) { mutableStateOf(sample) }
    var panel by rememberSaveable { mutableStateOf(initialPanel) }
    var selected by rememberSaveable { mutableStateOf(sample?.id) }
    var notice by remember { mutableStateOf(initialNotice) }
    val messages = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        notice?.let { messages.showSnackbar(it) }
        notice = null
    }
    val catalog = if (preview) ExerciseLibrary.builtIns + listOfNotNull(previewExercise) else ExerciseLibrary.all
    val manage: (Exercise) -> Unit = { selected = it.id; panel = ManageExercise.INFO }
    Box(Modifier.fillMaxSize().background(Palette.background).imePadding()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp).padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ScreenHeader(title, onBack)
            ExerciseBrowser(catalog, Modifier.weight(1f), bottomInset = 102.dp,
                create = { query -> CustomExerciseButton(query, reviewCreate, onPick) },
            ) { LibraryRow(it, onPick, manage) }
        }
        StatusBarScrim()
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 94.dp)) { GlassNotice(it.visuals.message) }
    }
    val entry = catalog.firstOrNull { it.id == selected } ?: return
    val dismiss = { panel = null }
    when (panel) {
        ManageExercise.INFO -> FitnessSheet(entry.name, dismiss) {
            SoftCard { ExerciseAbout(entry) }
            PillButton("Edit exercise", { panel = ManageExercise.EDIT }, Modifier.ownRow())
        }
        ManageExercise.EDIT, ManageExercise.REMOVE -> {
            CustomExerciseSheet(entry.name, dismiss, sample = if (preview) "edit" else null,
                editing = entry, remove = { panel = ManageExercise.REMOVE }) { updated ->
                if (preview) previewExercise = updated else CustomExercises.update(context, updated)
                notice = "Saved ${updated.name}"
                dismiss()
            }
            if (panel == ManageExercise.REMOVE) {
                val cancel = { panel = ManageExercise.EDIT }
                AlertDialog(onDismissRequest = cancel,
                    title = { Text("Delete this exercise?", color = Palette.textPrimary) },
                    text = { Text("Remove ${entry.name} from your library. Saved workouts and templates will keep it.",
                        color = Palette.textSecondary) },
                    dismissButton = { TextButton(cancel) { Text("Cancel") } },
                    confirmButton = {
                        TextButton({
                            if (preview) previewExercise = null else CustomExercises.archive(context, entry)
                            notice = "${entry.name} deleted"
                            dismiss()
                        }, destructive = true) { Text("Delete") }
                    })
            }
        }
        null -> Unit
    }
}
