package dev.watchtracker.ui.social

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.ShareGlyph
import dev.watchtracker.ui.components.OpenHealthBottomSheet
import dev.watchtracker.ui.components.rememberOpenHealthSheetState
import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.social.ContactReader
import dev.watchtracker.data.social.SocialApi
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.domain.social.FoundPerson
import dev.watchtracker.domain.social.Me
import dev.watchtracker.domain.social.RelationState
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialOverview
import dev.watchtracker.domain.social.Usernames
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.components.DeleteButton
import dev.watchtracker.ui.components.SquishSwitch
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    OpenHealthBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberOpenHealthSheetState(skipPartiallyExpanded = true),
        containerColor = Palette.background,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) { content() }
    }
}

@Composable
private fun SheetTitle(title: String, hint: String? = null) {
    Text(title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary)
    hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    Spacer(Modifier.height(16.dp))
}

/** One switch per category with its icon and a one-line description. */
@Composable
internal fun CategoryToggles(on: Set<ShareCategory>, onChange: (Set<ShareCategory>) -> Unit) {
    SoftCard(padding = 6.dp) {
        ShareCategory.entries.forEachIndexed { i, c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(role = Role.Switch) { onChange(if (c in on) on - c else on + c) }.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconDisc(c.icon(), c.tint(), 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text(c.detail, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SquishSwitch(c in on, { onChange(if (it) on + c else on - c) })
            }
            if (i < ShareCategory.entries.size - 1) Box(Modifier.fillMaxWidth().padding(start = 58.dp).height(1.dp).background(Palette.divider))
        }
    }
}

// ---- Add friends --------------------------------------------------------------------------------

@Composable
internal fun AddFriendSheet(me: Me, repo: SocialRepository, initial: String?, onDismiss: () -> Unit, say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initial.orEmpty()) }
    var result by remember { mutableStateOf<FoundPerson?>(null) }
    var searched by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<FoundPerson>?>(null) }
    var matching by remember { mutableStateOf(false) }
    var contactsError by remember { mutableStateOf<String?>(null) }
    val normalized = Usernames.normalize(query)

    // Search as they type, once it's a valid username.
    LaunchedEffect(normalized) {
        result = null
        if (Usernames.problem(normalized) != null) { searched = null; return@LaunchedEffect }
        delay(450)
        searching = true
        repo.find(normalized).onSuccess { result = it; searched = normalized }.onFailure { say(it.message ?: "Search failed") }
        searching = false
    }

    fun runMatch() {
        matching = true
        contactsError = null
        scope.launch {
            val (emails, phones) = ContactReader.read(context)
            repo.matchContacts(emails, phones).onSuccess { matches = it }.onFailure { contactsError = it.message }
            matching = false
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) runMatch() else contactsError = "Contacts permission was not given"
    }

    Sheet(onDismiss) {
        SheetTitle("Add friends", "Nothing is shared until you both accept")
        SoftField(query, { query = it.take(24) }, "username", prefix = "@", keyboard = KeyboardType.Email, imeAction = ImeAction.Search)
        val problem = Usernames.problem(normalized)
        Spacer(Modifier.height(10.dp))
        when {
            query.isBlank() -> {}
            problem != null && normalized.length >= 3 -> Hint(Usernames.explain(problem).orEmpty())
            searching -> Hint("Looking")
            result != null -> PersonRow(result!!, repo, say) { updated -> result = updated }
            searched == normalized -> Hint("No one with that username")
        }

        Spacer(Modifier.height(22.dp))
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(Icons.Outlined.Contacts, Palette.accent, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("From your contacts", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text("Hashed on your phone, never stored", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PillButton(if (matches == null) "Find" else "Again", filled = false, busy = matching) {
                    if (ContactReader.granted(context)) runMatch() else permission.launch(Manifest.permission.READ_CONTACTS)
                }
            }
            contactsError?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.critical) }
            matches?.let { list ->
                Spacer(Modifier.height(10.dp))
                if (list.isEmpty()) Hint("None of your contacts are on Open Health yet")
                list.forEach { m -> PersonRow(m, repo, say) { updated -> matches = matches?.map { if (it.person.userId == updated.person.userId) updated else it } } }
            }
        }

        Spacer(Modifier.height(12.dp))
        SoftCard(onClick = {
            val link = SocialApi.INVITE_BASE + me.person.username
            val text = "Let's compete on Open Health. Add me: @${me.person.username}\n$link"
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Invite a friend"))
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconDisc(ShareGlyph, StepsColor, 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Invite a friend", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text("Send a link with your username @${me.person.username}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)

/** A found person with the one action that fits: Add, Accept, Requested or Friends. */
@Composable
private fun PersonRow(found: FoundPerson, repo: SocialRepository, say: (String) -> Unit, onChanged: (FoundPerson) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        PersonAtom(found.person, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(found.person.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@${found.person.username}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
        }
        when (found.state) {
            RelationState.SELF -> Tag("You")
            RelationState.FRIENDS -> Tag("Friends", Palette.good, Palette.good.copy(alpha = 0.12f))
            RelationState.OUTGOING -> Tag("Requested")
            RelationState.BLOCKED -> Tag("Blocked")
            RelationState.INCOMING, RelationState.NONE -> PillButton(if (found.state == RelationState.INCOMING) "Accept" else "Add", icon = if (found.state == RelationState.INCOMING) Icons.Filled.Check else Icons.Outlined.PersonAdd, busy = busy) {
                busy = true
                scope.launch {
                    repo.request(found.person.userId)
                        .onSuccess { st -> onChanged(found.copy(state = st)); say(if (st == RelationState.FRIENDS) "You and ${found.person.name} are friends" else "Request sent to ${found.person.name}") }
                        .onFailure { say(it.message ?: "Could not send") }
                    busy = false
                }
            }
        }
    }
}

// ---- Sharing and privacy ------------------------------------------------------------------------

@Composable
internal fun PrivacySheet(overview: SocialOverview, repo: SocialRepository, onDismiss: () -> Unit, say: (String) -> Unit) {
    val me = overview.me ?: return
    val scope = rememberCoroutineScope()
    var defaults by remember { mutableStateOf(me.defaults) }
    var name by remember { mutableStateOf(me.person.name) }
    var color by remember { mutableStateOf(me.person.color) }
    var username by remember { mutableStateOf(me.person.username) }
    var phone by remember { mutableStateOf("") }
    var savingProfile by remember { mutableStateOf(false) }
    var usernameNote by remember { mutableStateOf<String?>(null) }
    Sheet(onDismiss) {
        SheetTitle("Sharing and privacy", "Health data is shared only with friends you accept")

        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Pause sharing", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                    Text("Friends see nothing from you while paused", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                SquishSwitch(me.paused, { on -> scope.launch { repo.setPaused(on).onSuccess { say(if (on) "Sharing paused" else "Sharing on") } } })
            }
        }

        Spacer(Modifier.height(18.dp))
        Text("Shared with new friends", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Text("Change it for any one friend from their card", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Spacer(Modifier.height(10.dp))
        CategoryToggles(defaults) { next -> defaults = next; scope.launch { repo.setDefaults(next) } }

        Spacer(Modifier.height(18.dp))
        Text("How people find you", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Spacer(Modifier.height(10.dp))
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("By my Google email", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                    Text("Friends with it in their contacts can find you", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SquishSwitch(me.discoverEmail, { on -> scope.launch { repo.setDiscoverEmail(on) } })
            }
            Spacer(Modifier.height(14.dp))
            Text(if (me.phoneSet) "By my phone number (on)" else "By my phone number", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
            Text("Only a salted hash is kept, never the number", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftField(phone, { phone = it.take(20) }, if (me.phoneSet) "Replace number" else "+1 415 555 0100", Modifier.weight(1f), keyboard = KeyboardType.Phone)
                Spacer(Modifier.width(8.dp))
                if (phone.isNotBlank()) {
                    PillButton("Save") { scope.launch { repo.setPhone(phone).onSuccess { phone = ""; say("Phone saved") }.onFailure { say(it.message ?: "Could not save") } } }
                } else if (me.phoneSet) {
                    PillButton("Remove", filled = false) { scope.launch { repo.setPhone(null).onSuccess { say("Phone removed") } } }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text("Your profile", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
        Spacer(Modifier.height(10.dp))
        SoftCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAtom(color, 54.dp)
                Spacer(Modifier.width(12.dp))
                SoftField(name, { name = it.take(40) }, "Your name", Modifier.weight(1f), capitalization = KeyboardCapitalization.Words)
            }
            Spacer(Modifier.height(12.dp))
            ColorPicker(color) { color = it }
            Spacer(Modifier.height(12.dp))
            SoftField(username, { username = it.take(24); usernameNote = null }, "username", prefix = "@", keyboard = KeyboardType.Email)
            usernameNote?.let { Text(it, Modifier.padding(start = 6.dp, top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Palette.critical) }
            Spacer(Modifier.height(12.dp))
            val changedName = name.trim() != me.person.name || color != me.person.color
            val newUsername = Usernames.normalize(username).takeIf { it != me.person.username }
            PillButton("Save profile", Modifier.ownRow(), busy = savingProfile, enabled = changedName || newUsername != null) {
                savingProfile = true
                scope.launch {
                    if (newUsername != null) {
                        Usernames.problem(newUsername)?.let { usernameNote = Usernames.explain(it) }
                        if (usernameNote == null) repo.claim(newUsername, name.trim(), color).onFailure { usernameNote = it.message }
                    } else {
                        repo.updateProfile(name.trim(), color)
                    }
                    if (usernameNote == null) say("Profile saved")
                    savingProfile = false
                }
            }
        }

        if (overview.blocked.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Blocked", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Spacer(Modifier.height(10.dp))
            SoftCard {
                overview.blocked.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PersonAtom(p, 36.dp, expression = AtomExpression.NEUTRAL)
                        Spacer(Modifier.width(10.dp))
                        Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        PillButton("Unblock", filled = false) { scope.launch { repo.unblock(p.userId) } }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Leave Friends", style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                Text("Deletes your username, friends and everything shared", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DeleteButton(onConfirm = { scope.launch { repo.leave().onSuccess { say("You left Friends") } }; onDismiss() })
        }
    }
}

/** The eight Atom colours; the picked one gets a ring. */
@Composable
internal fun ColorPicker(selected: String, onPick: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AtomColor.entries.forEach { c ->
            val on = c.name == selected
            Box(
                Modifier.size(34.dp).clip(CircleShape)
                    .border(if (on) 2.5.dp else 0.dp, if (on) Palette.textPrimary else Color.Transparent, CircleShape)
                    .padding(4.dp).clip(CircleShape).background(Color(c.hex))
                    .clickable(role = Role.RadioButton, onClickLabel = c.name.lowercase()) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onPick(c.name) },
            )
        }
    }
}
