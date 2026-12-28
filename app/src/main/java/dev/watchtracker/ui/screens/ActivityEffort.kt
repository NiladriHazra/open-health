package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.StatusText
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.watchtracker.data.auth.AccountStore
import dev.watchtracker.data.workout.ActivityEfforts
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.ui.components.Chevron
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.*
import kotlinx.coroutines.*

/** An explicit personal rating, kept separate from the provider record and all derived metrics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityEffort(row: WorkoutSummary, subject: String?, preview: Boolean, initialEditor: Boolean) {
    if (!preview && subject.isNullOrBlank()) return
    val app = LocalContext.current.applicationContext
    val recordKey = remember(row, subject) { row.titleKey(subject) }
    key(recordKey) {
        val store = remember {
            if (preview) null else ActivityEfforts(app.noBackupFilesDir, requireNotNull(subject)) {
                AccountStore(app).load()?.sub
            }
        }
        var saved by remember { mutableStateOf<Int?>(null) }
        var loaded by remember { mutableStateOf(preview) }
        var failed by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf(preview && initialEditor) }
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(store) {
            if (store != null) {
                try {
                    saved = withContext(Dispatchers.IO) { store.read(recordKey) }
                    loaded = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
            }
        }
        SoftCard(onClick = if (loaded) ({ editing = true }) else null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Perceived effort", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    StatusText(when {
                        !loaded && failed -> "Couldn’t read your rating."
                        !loaded -> "Loading…"
                        else -> saved?.let { "$it / 10 · ${effortWords[it - 1]}" } ?: "Rate how this workout felt"
                    }, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
                if (loaded) dev.watchtracker.ui.components.CardArrow()
            }
        }
        if (editing) {
            var draft by remember { mutableStateOf(saved) }
            fun close() {
                if (!saving) {
                    editing = false
                    failed = false
                }
            }
            OpenHealthBottomSheet(onDismissRequest = ::close, containerColor = Palette.background,
                sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true)) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ScreenHeader("Perceived effort", ::close)
                    Text(if (preview) "Sample workout" else "Saved only on this phone.",
                        color = Palette.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    EffortDial(draft, !saving) { draft = it }
                    if (draft != null) TextButton({ draft = null }, enabled = !saving) { Text("Clear rating") }
                    if (failed) Text("Couldn’t save your rating. Try again.", color = Palette.critical)
                    Button({
                        val rating = draft
                        saving = true
                        failed = false
                        scope.launch {
                            try {
                                if (store != null) withContext(Dispatchers.IO) { store.save(recordKey, rating) }
                                saved = rating
                                editing = false
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                failed = true
                            } finally {
                                saving = false
                            }
                        }
                    }, Modifier.ownRow().heightIn(min = 42.dp), enabled = !saving && draft != saved) {
                        StatusText(if (saving) "Saving…" else if (draft == null) "Remove rating" else "Save rating")
                    }
                }
            }
        }
    }
}
