package dev.watchtracker.ui.screens

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import dev.watchtracker.ui.components.StatusText
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.UiState
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.cloud.SessionCheck
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.ui.components.ProfilePhoto
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.components.rememberProfilePhoto
import dev.watchtracker.ui.liquid.ActivityIndicator
import dev.watchtracker.ui.liquid.AlertDialog
import dev.watchtracker.ui.liquid.Button
import dev.watchtracker.ui.liquid.GlassButton
import dev.watchtracker.ui.liquid.GlassIconButton
import dev.watchtracker.ui.liquid.GlassTextButton
import dev.watchtracker.ui.liquid.TextButton
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountDetails(
    state: UiState,
    close: () -> Unit,
    edit: () -> Unit,
    logout: () -> Unit,
    delete: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit = {},
    preview: Boolean = false,
    onPreviewExit: (() -> Unit)? = null,
    startDeleting: Boolean = false,
    openSyncSettings: (() -> Unit)? = null,
) {
    val account = state.account ?: return
    val profile = state.profile
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val original = remember(account.sub) {
        profile.name.trim().ifEmpty { account.displayName?.trim().orEmpty().ifBlank { account.firstName.orEmpty() } }
    }
    var first by rememberSaveable(account.sub) { mutableStateOf(original.substringBefore(' ')) }
    var last by rememberSaveable(account.sub) { mutableStateOf(original.substringAfter(' ', "").trim()) }
    var birthday by rememberSaveable(account.sub) { mutableStateOf(profile.birthDate) }
    var choosingPhoto by rememberSaveable(account.sub) { mutableStateOf(false) }
    var photoUri by rememberSaveable(account.sub) { mutableStateOf<String?>(null) }
    var reset by rememberSaveable(account.sub) { mutableStateOf(false) }
    var draftPhoto by remember(account.sub) { mutableStateOf<Bitmap?>(null) }
    var photoError by remember(account.sub) { mutableStateOf<String?>(null) }
    var saving by remember(account.sub) { mutableStateOf(false) }
    val allowActions = !preview || onPreviewExit != null
    var confirmDelete by rememberSaveable(account.sub) { mutableStateOf(preview && allowActions && startDeleting) }
    var discardTo by remember(account.sub) { mutableStateOf<(() -> Unit)?>(null) }
    val current by rememberProfilePhoto(account, preview)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photoError = null
            draftPhoto = null
            reset = false
            photoUri = uri.toString()
        }
    }
    LaunchedEffect(photoUri, account.sub) {
        if (preview) return@LaunchedEffect
        val uri = photoUri ?: return@LaunchedEffect
        try {
            draftPhoto = withContext(Dispatchers.IO) { ProfilePhoto.decode(context.applicationContext, Uri.parse(uri)) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            photoError = "Couldn’t read this image. Try another photo."
            photoUri = null
        }
    }
    val name = listOf(first.trim(), last.trim()).filter { it.isNotBlank() }.joinToString(" ")
    val updated = profile.copy(name = name, birthDate = birthday)
    val age = updated.age(today)
    val photo = if (reset) null else draftPhoto?.asImageBitmap() ?: current
    val changed = name != original || birthday != profile.birthDate || reset || photoUri != null
    val reading = photoUri != null && draftPhoto == null
    val busy = state.deletingAccount || saving
    val valid = first.isNotBlank() && name.length <= maxOf(40, original.length)
    val canSave = changed && valid && !busy && !reading
    fun leave(destination: () -> Unit) {
        if (busy) return
        focus.clearFocus()
        if (changed) discardTo = destination else destination()
    }
    fun save() {
        if (!canSave) return
        focus.clearFocus()
        if (preview) { close(); return }
        saving = true
        photoError = null
        scope.launch {
            try {
                if (reset || draftPhoto != null) {
                    val chosen = draftPhoto
                    withContext(Dispatchers.IO) { ProfilePhoto.save(context.applicationContext, account, chosen) }
                }
                onSaveProfile(updated)
                close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                photoError = "Couldn’t save your changes. Please try again."
            } finally {
                saving = false
            }
        }
    }
    val blockDismiss by rememberUpdatedState(busy || changed)
    val scroll = rememberScrollState()
    LaunchedEffect(state.deletionIssue) {
        if (state.deletionIssue != null) scroll.scrollTo(Int.MAX_VALUE)
    }
    OpenHealthBottomSheet(
        onDismissRequest = { leave(close) },
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !blockDismiss }),
        containerColor = Palette.background,
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            GlassIconButton({ leave(close) }, Modifier.align(Alignment.CenterStart), enabled = !busy) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = Palette.textPrimary)
            }
            Text("Account details", Modifier.padding(horizontal = 70.dp), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, color = Palette.textPrimary)
            GlassTextButton(::save, Modifier.align(Alignment.CenterEnd), enabled = canSave, prominent = true) {
                if (saving) ActivityIndicator(Modifier.size(18.dp)) else Text("Save")
            }
        }
        HorizontalDivider(color = Palette.divider)
        Column(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding().imePadding()
            .verticalScroll(scroll).padding(horizontal = 18.dp).padding(top = 22.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !preview && !busy && !reading, role = Role.Button, onClickLabel = "Edit photo") {
                    focus.clearFocus()
                    choosingPhoto = true
                }.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(80.dp).clip(CircleShape).background(if (Palette.isDark) Color(0xff284858) else Color(0xffc7e3ef)),
                    contentAlignment = Alignment.Center) {
                    when {
                        reading -> ActivityIndicator(Modifier.size(24.dp))
                        photo != null -> Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else -> Text(name.ifBlank { account.email }.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium,
                            color = if (Palette.isDark) Color(0xffc7e3ef) else Color(0xff456471))
                    }
                }
                Text(name.ifBlank { "Your name" }, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = Palette.textPrimary, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Edit photo", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
            }
            if (reset) Text(if (account.photoUrl == null) "Save to use your initial." else "Save to restore your Google photo.",
                style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            if (draftPhoto != null) Text("This photo stays on this device.", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            photoError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(16.dp))
            AccountCard {
                AccountNameField("First name", first, !busy, ImeAction.Next) { first = it }
                AccountDivider()
                AccountNameField("Last name", last, !busy, ImeAction.Done) { last = it }
                AccountDivider()
                val pickBirthday = dev.watchtracker.ui.components.datePickerAction(
                    initial = birthday ?: today.minusYears(30),
                    minimum = today.minusYears(110).withDayOfYear(1), maximum = today.minusYears(13),
                    clear = if (birthday != null) ({ birthday = null }) else null,
                ) { birthday = it }
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy, role = Role.Button) {
                    focus.clearFocus()
                    pickBirthday()
                }.heightIn(min = 54.dp).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Birthday", color = Palette.textPrimary, style = MaterialTheme.typography.bodyLarge)
                    Text(birthday?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) ?: "Not set", Modifier.weight(1f).padding(start = 10.dp),
                        textAlign = TextAlign.End, color = Palette.textPrimary, style = MaterialTheme.typography.bodyLarge)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textMuted)
                }
                AccountDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Age", Modifier.weight(1f), color = Palette.textPrimary, style = MaterialTheme.typography.bodyLarge)
                    Text(age?.let { "$it years old" } ?: "Not set", color = Palette.textSecondary, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (!valid) Text(if (first.isBlank()) "Enter a first name." else "Use up to ${maxOf(40, original.length)} characters.",
                Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(14.dp))
            AccountCard {
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy, role = Role.Button) { leave(edit) }
                    .heightIn(min = 54.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Edit profile", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                    Text(profile.units.label, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textMuted)
                }
                AccountDivider()
                key(account.sub) {
                    CloudSessionRow(account.email, preview, enabled = !busy && !changed)
                }
                AccountDivider()
                val uploads = remember(account.sub, preview) { if (preview) null else SettingsStore(context).atomServerMemory }
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy && openSyncSettings != null, role = Role.Button) {
                    openSyncSettings?.let { leave(it) }
                }.heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Health summary uploads", style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                        Text("Manage in Atom Intelligence", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    if (uploads != null) Text(if (uploads) "On" else "Off", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    if (openSyncSettings != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Palette.textMuted)
                }
            }
            Spacer(Modifier.height(22.dp))
            GlassButton({ leave(logout) }, Modifier.ownRow().heightIn(min = 42.dp), enabled = !busy && allowActions) {
                Text("Sign out")
            }
            Spacer(Modifier.height(10.dp))
            Button({ focus.clearFocus(); confirmDelete = true }, Modifier.ownRow().heightIn(min = 42.dp), enabled = !busy && allowActions, tint = Palette.critical.copy(.12f), ink = Palette.critical) {
                StatusText(if (state.deletingAccount) "Verifying your account…" else "Delete cloud account")
            }
            state.deletionIssue?.let { Text(it, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = Palette.textPrimary) }
        }
        if (choosingPhoto && !preview) AlertDialog(onDismissRequest = { choosingPhoto = false },
            title = { Text("Edit photo") },
            text = {
                Column {
                    Text("Your picture stays on this device and appears on Today and your profile.")
                    TextButton({
                        choosingPhoto = false
                        try {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        } catch (_: Exception) {
                            photoError = "Couldn’t open your photos."
                        }
                    }) {
                        Icon(Icons.Outlined.PhotoLibrary, null)
                        Spacer(Modifier.width(10.dp))
                        Text("Choose photo")
                    }
                    TextButton({ choosingPhoto = false; draftPhoto = null; photoUri = null; reset = true; photoError = null }) {
                        Icon(Icons.Outlined.RestartAlt, null)
                        Spacer(Modifier.width(10.dp))
                        Text(if (account.photoUrl != null) "Restore Google photo" else "Use my initial")
                    }
                }
            }, confirmButton = { TextButton({ choosingPhoto = false }) { Text("Cancel") } })
        discardTo?.let { destination ->
            AlertDialog(onDismissRequest = { discardTo = null }, title = { Text("Discard your changes?") },
                text = { Text("Your saved details will stay the same.") },
                dismissButton = { TextButton({ discardTo = null }) { Text("Keep editing") } },
                confirmButton = { TextButton({ discardTo = null; destination() }, destructive = true) { Text("Discard") } })
        }
        if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete your cloud account?") },
            text = { Text("Verify ${account.email} to permanently delete synced summaries, cloud memories and your Friends profile. You’ll sign out everywhere. Records and chats on this phone will stay.") },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
            confirmButton = { TextButton({
                confirmDelete = false
                if (!busy) { if (preview) onPreviewExit?.invoke() else delete() }
            }, destructive = true) { Text("Verify and delete") } })
    }
}

@Composable
private fun CloudSessionRow(email: String, preview: Boolean, enabled: Boolean) {
    val context = LocalContext.current
    val cloud = remember(context, preview) { if (preview) null else Cloud.get(context) }
    val session = cloud?.connectorScope?.collectAsStateWithLifecycle()?.value
    // Changing sessions cancels the previous check and drops its status.
    key(session) {
        val scope = rememberCoroutineScope()
        var checking by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<SessionCheck?>(if (session?.signedIn == false) SessionCheck.SignInRequired else null) }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Google account", style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                Text(email, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                StatusText(when {
                    checking -> "Checking cloud session…"
                    result == SessionCheck.Verified -> "Cloud session verified"
                    result == SessionCheck.SignInRequired -> "Sign out and sign in again to reconnect."
                    result == SessionCheck.NetworkError -> "Can’t reach the cloud. Check your connection."
                    result == SessionCheck.Unavailable -> "Couldn’t verify the cloud session. Try again later."
                    else -> "Cloud session not checked"
                }, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            }
            TextButton(enabled = enabled && !checking && session?.signedIn == true, onClick = {
                if (cloud != null && session != null && !checking) {
                    checking = true
                    scope.launch {
                        try { result = cloud.checkSession(session) } finally { checking = false }
                    }
                }
            }) { Text(if (result == SessionCheck.NetworkError || result == SessionCheck.Unavailable) "Retry" else "Check") }
        }
    }
}

@Composable
private fun AccountCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = dev.watchtracker.ui.components.CardShape
    Column(Modifier.fillMaxWidth().cardSurface(shape), content = content)
}

@Composable
private fun AccountDivider() {
    HorizontalDivider(Modifier.padding(start = 16.dp), color = Palette.divider)
}

@Composable
private fun AccountNameField(label: String, value: String, enabled: Boolean, action: ImeAction, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.textPrimary, style = MaterialTheme.typography.bodyLarge)
        BasicTextField(value, { if (it.length <= 80) change(it.replace('\n', ' ')) },
            Modifier.weight(1f).semantics { contentDescription = label }.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
            enabled = enabled, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = Palette.textPrimary, textAlign = TextAlign.End),
            cursorBrush = SolidColor(Palette.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = action),
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Next) }, onDone = { focus.clearFocus() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) Text(if (action == ImeAction.Done) "Optional" else "Required",
                        color = Palette.textMuted, style = MaterialTheme.typography.bodyMedium)
                    inner()
                }
            })
    }
}
