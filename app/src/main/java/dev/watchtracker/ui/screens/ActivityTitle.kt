package dev.watchtracker.ui.screens

import androidx.compose.foundation.layout.size
import dev.watchtracker.ui.components.PairAction
import androidx.compose.ui.unit.dp
import dev.watchtracker.ui.components.ShareGlyph
import android.util.AtomicFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.GlassMenu
import dev.watchtracker.ui.liquid.GlassMenuItem
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.liquid.TextField
import dev.watchtracker.ui.theme.Palette
import dev.watchtracker.ui.workout.*
import kotlinx.coroutines.*
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest

internal fun normalizedActivityTitle(input: String) = input.trim().takeIf {
    it.length in 1..72 && it.none(Char::isISOControl)
}

internal fun WorkoutSummary.titleKey(subject: String?): String {
    val key = "${subject.orEmpty()}|${source?.id.orEmpty()}|$start|$end|$type"
    return MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
}

/** A display alias on this phone only. The provider's exercise remains unchanged. */
internal class ActivityTitles(private val root: File?) {
    private val aliases = mutableStateMapOf<String, String>()
    val revision get() = aliases.toMap()
    private val lock = Any()
    operator fun get(key: String): String? = aliases[key]
    suspend fun loadAll(keys: List<String>) {
        if (root == null) return
        val matches = withContext(Dispatchers.IO) {
            val saved = root.list()?.toSet().orEmpty()
            keys.filter { it in saved }
        }
        for (key in matches) load(key)
    }
    suspend fun load(key: String) {
        if (root == null || key in aliases) return
        val text = withContext(Dispatchers.IO) {
            synchronized(lock) {
                try { AtomicFile(File(root, key)).readFully().decodeToString() }
                catch (_: FileNotFoundException) { null }
                catch (_: java.io.IOException) { null }
            }
        }
        if (text != null && key !in aliases) normalizedActivityTitle(text)?.let { aliases[key] = it }
    }
    suspend fun save(key: String, input: String) {
        val title = requireNotNull(normalizedActivityTitle(input))
        if (root != null) withContext(Dispatchers.IO) {
            synchronized(lock) {
                val file = AtomicFile(File(root, key))
                val output = file.startWrite()
                try {
                    output.write(title.toByteArray())
                    file.finishWrite(output)
                } catch (e: Exception) {
                    file.failWrite(output)
                    throw e
                }
            }
        }
        aliases[key] = title
    }
}

@Composable
internal fun localActivityTitles(): ActivityTitles {
    val context = LocalContext.current
    val preview = LocalTodayPreview.current != null || LocalManualActivityPreview.current
    return remember(context, preview) { ActivityTitles(if (preview) null else File(context.noBackupFilesDir, "activity_titles")) }
}

@Composable
internal fun ActivityTitleActions(
    card: WorkoutCard, initial: String?, save: suspend (String) -> Unit,
) {
    var menu by rememberSaveable { mutableStateOf(initial == "titlemenu") }
    var edit by rememberSaveable { mutableStateOf(initial == "titleedit") }
    var share by rememberSaveable { mutableStateOf(initial == "titleshare") }
    Box {
        PairAction("Activity options", { menu = true }) { Icon(Icons.Outlined.MoreHoriz, null, Modifier.size(24.dp), tint = Palette.textPrimary) }
        GlassMenu(menu, { menu = false }) {
            GlassMenuItem("Edit title", { menu = false; edit = true }, icon = Icons.Outlined.Edit)
            GlassMenuItem("Share", { menu = false; share = true }, icon = ShareGlyph)
        }
    }
    if (share) WorkoutShareSheet(card) { share = false }
    if (edit) {
        val scope = rememberCoroutineScope()
        val focus = remember { FocusRequester() }
        var draft by rememberSaveable { mutableStateOf(card.title) }
        var saving by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf(false) }
        val confirm: () -> Unit = {
            val text = normalizedActivityTitle(draft)
            if (text != null && !saving) {
                saving = true
                scope.launch {
                    try {
                        save(text)
                        edit = false
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        error = true
                    } finally {
                        saving = false
                    }
                }
            }
        }
        AlertDialog(onDismissRequest = { if (!saving) edit = false },
            title = { Text("Edit title", color = Palette.textPrimary) },
            text = {
                LaunchedEffect(Unit) { focus.requestFocus() }
                TextField(draft, { if (it.length <= 72) { draft = it; error = false } },
                    Modifier.fillMaxWidth().focusRequester(focus), enabled = !saving, singleLine = true, isError = error,
                    label = { Text("Activity title") },
                    supportingText = { Text(if (error) "Couldn’t save the title. Try again." else "Only on this phone") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { confirm() }))
            },
            dismissButton = { TextButton({ edit = false }, enabled = !saving) { Text("Cancel") } },
            confirmButton = { TextButton(confirm, enabled = !saving && normalizedActivityTitle(draft) != null) { Text("Save") } })
    }
}
