package dev.watchtracker.ui.social

import dev.watchtracker.ui.components.ShareGlyph
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.data.social.SocialState
import dev.watchtracker.domain.social.ChallengeRules
import dev.watchtracker.domain.social.Cheers
import dev.watchtracker.domain.social.Friend
import dev.watchtracker.domain.social.FriendRequest
import dev.watchtracker.domain.social.Nudge
import dev.watchtracker.domain.social.SocialOverview
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.buddies.CircleIcon
import dev.watchtracker.ui.components.pressSquish
import dev.watchtracker.ui.profile.Sparkline
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Friends: compete, see each other's day and nudge each other. Challenges sit on top, then
 * nudges and requests, then each friend with today's rings and their week. Everything comes from
 * the `social` function; a friend's numbers are only what they chose to share with you.
 *
 * [signIn] runs Google sign-in (MainViewModel.signInWithGoogle); null when this build has none.
 */
@Composable
fun FriendsScreen(onClose: () -> Unit, signIn: (suspend () -> Result<Any>)? = null) {
    val context = LocalContext.current
    val repo = remember { SocialRepository.get(context) }
    val state by repo.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    val say: (String) -> Unit = { notice = it }
    // Fresh on open, then every minute while the screen is up (nudges arrive this way too).
    LaunchedEffect(Unit) {
        while (true) {
            repo.refresh()
            delay(60_000)
        }
    }
    LaunchedEffect(notice) { if (notice != null) { delay(2600); notice = null } }
    LaunchedEffect(state.error) { state.error?.let { if (state.overview != null) { notice = it; repo.clearError() } } }

    val overview = state.overview
    Box(Modifier.fillMaxSize().background(Palette.background)) {
        when {
            overview == null && state.error == null -> Waiting(onClose)
            overview == null -> Unreachable(state.error, onClose) { scope.launch { repo.refresh() } }
            !overview.signedIn -> SignInNeeded(onClose, signIn) { scope.launch { repo.refresh() } }
            overview.me == null -> UsernameSetup(overview.suggestion, onClose, onDone = { scope.launch { repo.refresh() } })
            else -> FriendsHome(overview, state, repo, onClose, say)
        }
        AnimatedVisibility(
            notice != null,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            Text(
                notice.orEmpty(),
                Modifier.shadow(8.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(Palette.textPrimary).padding(horizontal = 18.dp, vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge, color = Palette.background, maxLines = 2,
            )
        }
    }
}

// ---- States before the list ---------------------------------------------------------------------

@Composable
private fun TopBar(title: String, onBack: () -> Unit, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp, letterSpacing = (-0.6).sp), color = Palette.textPrimary, maxLines = 1)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
private fun CenterState(onBack: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        TopBar("Friends", onBack)
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            content()
            Spacer(Modifier.height(80.dp))
        }
    }
}

@Composable
private fun Waiting(onBack: () -> Unit) = CenterState(onBack) {
    PersonAtom("SKY", 72.dp, expression = AtomExpression.THINKING, motion = AtomMotion.LOOK_AROUND)
    Spacer(Modifier.height(14.dp))
    Text("Finding your friends", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
}

@Composable
private fun Unreachable(error: String?, onBack: () -> Unit, onRetry: () -> Unit) = CenterState(onBack) {
    PersonAtom("SLATE", 72.dp, expression = AtomExpression.WORRIED)
    Spacer(Modifier.height(14.dp))
    Text("Friends are out of reach", style = MaterialTheme.typography.titleLarge, color = Palette.textPrimary, textAlign = TextAlign.Center)
    Text(error ?: "Check your connection and try again", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center, maxLines = 2)
    Spacer(Modifier.height(18.dp))
    PillButton("Try again", onClick = onRetry)
}

@Composable
private fun SignInNeeded(onBack: () -> Unit, signIn: (suspend () -> Result<Any>)?, onSignedIn: () -> Unit) = CenterState(onBack) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
        PersonAtom("MINT", 64.dp, expression = AtomExpression.GLANCE)
        PersonAtom("PEACH", 64.dp, expression = AtomExpression.HAPPY)
        PersonAtom("SKY", 64.dp, expression = AtomExpression.EXCITED)
    }
    Spacer(Modifier.height(18.dp))
    Text("Compete with friends", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 28.sp), color = Palette.textPrimary, textAlign = TextAlign.Center)
    Text("Sign in so friends can find you and you can see each other's progress", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary, textAlign = TextAlign.Center)
    Spacer(Modifier.height(20.dp))
    if (signIn != null) {
        PillButton("Continue with Google", busy = busy) {
            busy = true
            error = null
            scope.launch {
                signIn().onSuccess { delay(400); onSignedIn() }.onFailure { error = it.message ?: "Sign-in did not finish" }
                busy = false
            }
        }
    } else {
        Text("Sign in from Profile first", style = MaterialTheme.typography.labelLarge, color = Palette.textSecondary)
    }
    error?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.critical, textAlign = TextAlign.Center) }
}

// ---- The list -----------------------------------------------------------------------------------

@Composable
private fun FriendsHome(overview: SocialOverview, state: SocialState, repo: SocialRepository, onClose: () -> Unit, say: (String) -> Unit) {
    val me = overview.me ?: return
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val today = LocalDate.now()
    var openFriend by rememberSaveable { mutableStateOf<String?>(null) }
    var nudging by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var privacy by rememberSaveable { mutableStateOf(false) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var createWith by rememberSaveable { mutableStateOf<String?>(null) }
    var openChallenge by rememberSaveable { mutableStateOf<String?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    val pendingAdd by repo.pendingUsername.collectAsStateWithLifecycle()
    LaunchedEffect(pendingAdd) { if (pendingAdd != null) adding = true }

    BackHandler(enabled = !creating && openFriend == null) { onClose() }

    // Seen is read: unread nudges are marked read a moment after they show.
    val unreadIds = overview.nudges.filter { !it.read }.map { it.id }
    LaunchedEffect(unreadIds) { if (unreadIds.isNotEmpty()) { delay(2500); repo.markRead(unreadIds) } }

    val challenges = overview.challenges.map { ChallengeRules.live(it, me.person.userId, state.myDays, today) }
    val inbox = inboxOrder(overview.nudges)
    val shownNudges = inbox.filter { n -> !n.read || n.at?.let { java.time.Duration.between(it, java.time.Instant.now()).toDays() < 3 } == true }.take(3)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp

    Column(Modifier.fillMaxSize()) {
        TopBar(
            "Friends", onClose,
            subtitle = "@${me.person.username}" + if (me.paused) ", sharing paused" else "",
        ) {
            CircleIcon(Icons.Outlined.Shield, "Sharing and privacy") { privacy = true }
            CircleIcon(Icons.Outlined.PersonAdd, "Add friends") { adding = true }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottom),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (me.paused) {
                item {
                    SoftCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Sharing is paused", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                Text("Friends see nothing new until you resume", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(10.dp))
                            PillButton("Resume") { scope.launch { repo.setPaused(false) } }
                        }
                    }
                }
            }

            // Challenges first: the reason most people open this screen.
            item {
                SectionTitle("Challenges") {
                    if (overview.friends.isNotEmpty()) PillButton("New", filled = false, icon = Icons.Outlined.EmojiEvents) { createWith = null; creating = true }
                }
            }
            val invites = challenges.filter { it.invited }
            invites.forEach { c ->
                item(key = "inv_" + c.id) {
                    ChallengeInvite(c, onJoin = { scope.launch { repo.respondChallenge(c.id, true).onSuccess { say("You're in") } } }, onDecline = { scope.launch { repo.respondChallenge(c.id, false) } })
                }
            }
            val running = challenges.filter { it.joined }
            running.forEach { c -> item(key = "ch_" + c.id) { ChallengeCard(c, me.person.userId, today) { openChallenge = c.id } } }
            if (running.isEmpty() && invites.isEmpty()) {
                item {
                    SoftCard(onClick = { if (overview.friends.isEmpty()) adding = true else { createWith = null; creating = true } }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconDisc(Icons.Outlined.EmojiEvents, CheerGold, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Start a challenge", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                Text(
                                    if (overview.friends.isEmpty()) "Add a friend first, then race them" else "Steps, sleep, recovery or workouts",
                                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Nudges: a short inbox; nothing at all when there are none.
            if (shownNudges.isNotEmpty()) {
                item {
                    SectionTitle("Nudges") {
                        if (inbox.size > shownNudges.size) PillButton("See all ${inbox.size}", filled = false) { history = true }
                    }
                }
                shownNudges.forEach { n ->
                    item(key = "n_" + n.id) {
                        NudgeCard(n, overview.friends.any { it.person.userId == n.from.userId }, repo, onNudgeBack = { nudging = n.from.userId }, say = say)
                    }
                }
            }

            if (overview.incoming.isNotEmpty() || overview.outgoing.isNotEmpty()) {
                item { SectionTitle("Requests") }
                overview.incoming.forEach { r ->
                    item(key = "in_" + r.person.userId) {
                        RequestRow(r, incoming = true,
                            onAccept = { scope.launch { repo.respond(r.person.userId, true).onSuccess { haptics.performHapticFeedback(HapticFeedbackType.LongPress); say("You and ${r.person.name} are friends") } } },
                            onDecline = { scope.launch { repo.respond(r.person.userId, false) } })
                    }
                }
                overview.outgoing.forEach { r ->
                    item(key = "out_" + r.person.userId) { RequestRow(r, incoming = false, onAccept = {}, onDecline = { scope.launch { repo.remove(r.person.userId) } }) }
                }
            }

            item { SectionTitle(if (overview.friends.isEmpty()) "Friends" else "Friends  ${overview.friends.size}") }
            if (overview.friends.isEmpty()) {
                item { NoFriendsYet { adding = true } }
            }
            overview.friends.sortedByDescending { it.updatedAt }.forEach { f ->
                item(key = "f_" + f.person.userId) { FriendCard(f, today) { openFriend = f.person.userId } }
            }
        }
    }

    overview.friends.firstOrNull { it.person.userId == nudging }?.let { f ->
        NudgeComposer(f, me, repo, onDismiss = { nudging = null }, say = say)
    }
    if (history) NudgeHistorySheet(inbox, overview.friends, repo, onNudgeBack = { history = false; nudging = it }, onDismiss = { history = false }, say = say)
    if (adding) AddFriendSheet(me, repo, initial = pendingAdd, onDismiss = { adding = false; repo.pendingUsername.value = null }, say = say)
    if (privacy) PrivacySheet(overview, repo, onDismiss = { privacy = false }, say = say)
    challenges.firstOrNull { it.id == openChallenge }?.let { c ->
        ChallengeSheet(c, me.person.userId, today, repo, onDismiss = { openChallenge = null }, say = say)
    }
    val friend = overview.friends.firstOrNull { it.person.userId == openFriend }
    AnimatedVisibility(
        friend != null,
        enter = slideInHorizontally(tween(320)) { it } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)),
    ) {
        // Keep the last friend on screen while the page slides away.
        val shown = remember { mutableStateOf<Friend?>(null) }
        if (friend != null) shown.value = friend
        shown.value?.let { f ->
            FriendPage(
                friend = f, overview = overview, myDays = state.myDays, repo = repo,
                onBack = { openFriend = null },
                onNudge = { nudging = f.person.userId },
                onChallenge = { createWith = f.person.userId; creating = true },
                onOpenChallenge = { openChallenge = it },
                say = say,
            )
        }
    }
    AnimatedVisibility(
        creating,
        enter = slideInHorizontally(tween(320)) { it } + fadeIn(tween(200)),
        exit = slideOutHorizontally(tween(260)) { it } + fadeOut(tween(200)),
    ) {
        CreateChallengeFlow(
            friends = overview.friends,
            preselected = createWith,
            repo = repo,
            onDismiss = { creating = false },
            onCreated = { creating = false; say("Challenge sent") },
        )
    }
}

@Composable
private fun NoFriendsYet(onAdd: () -> Unit) {
    SoftCard(padding = 18.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
                PersonAtom("LAVENDER", 52.dp, expression = AtomExpression.CURIOUS)
                PersonAtom("LEMON", 52.dp, expression = AtomExpression.EXCITED)
            }
            Spacer(Modifier.height(10.dp))
            Text("Add your first friend", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Text("Find them by username, from contacts, or send an invite", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Search", icon = Icons.Outlined.Search, onClick = onAdd)
                PillButton("Contacts", filled = false, icon = Icons.Outlined.Contacts, onClick = onAdd)
                PillButton("Invite", filled = false, icon = ShareGlyph, onClick = onAdd)
            }
        }
    }
}

/** A friend at a glance: Atom, name, when they last updated, today's rings and their week. */
@Composable
private fun FriendCard(f: Friend, today: LocalDate, onOpen: () -> Unit) {
    val day = f.day(today) ?: f.day(today.minusDays(1))
    SoftCard(onClick = onOpen, modifier = Modifier.pressSquish()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonAtom(f.person, 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.person.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when {
                        f.paused -> "Sharing paused"
                        f.sharesWithMe.isEmpty() -> "Not sharing with you yet"
                        else -> "@${f.person.username}" + (ago(f.updatedAt)?.let { "  ·  $it" } ?: "")
                    },
                    style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (!f.paused && f.sharesWithMe.isNotEmpty()) DayRings(day)
        }
        if (!f.paused && day != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                day.recovery?.let { MiniStat("Recovery", "$it%") }
                sleepText(day.sleepMin)?.let { MiniStat("Sleep", it) }
                grouped(day.steps)?.let { MiniStat("Steps", it) }
                oneDecimal(day.strain)?.let { MiniStat("Strain", it) }
                Spacer(Modifier.weight(1f))
                val week = (6 downTo 0).mapNotNull { back -> f.day(today.minusDays(back.toLong()))?.let { it.steps?.toDouble() ?: it.recovery?.toDouble() ?: it.sleepMin?.toDouble() } }
                if (week.size >= 2) Sparkline(week, if (day.steps != null) StepsColor else if (day.recovery != null) Palette.recovery else SleepColor, Modifier.width(64.dp).height(26.dp))
            }
            f.streaks?.takeIf { it.any }?.let { s ->
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    s.sleep?.takeIf { it > 1 }?.let { Tag("$it nights 7h+", SleepColor, SleepColor.copy(alpha = 0.12f)) }
                    s.steps?.takeIf { it > 1 }?.let { Tag("$it days 10k steps", StepsColor, StepsColor.copy(alpha = 0.12f)) }
                    s.active?.takeIf { it > 1 }?.let { Tag("$it active days", KcalColor, KcalColor.copy(alpha = 0.12f)) }
                }
            }
        } else if (!f.paused && f.sharesWithMe.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Nothing shared for today yet", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String) {
    Column {
        Text(value, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 16.sp), color = Palette.textPrimary, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
    }
}

/** Name and @username, a reason on its own line, then Accept (primary) and a quiet decline. */
@Composable
private fun RequestRow(r: FriendRequest, incoming: Boolean, onAccept: () -> Unit, onDecline: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    SoftCard(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonAtom(r.person, 44.dp, expression = if (incoming) AtomExpression.EXCITED else AtomExpression.CURIOUS)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.person.name, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${r.person.username}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (incoming) {
                PillButton("Accept", busy = busy) { busy = true; onAccept() }
                Spacer(Modifier.width(8.dp))
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Palette.surfaceHigh)
                    .clickable(role = Role.Button, onClickLabel = if (incoming) "Decline" else "Cancel request", onClick = onDecline),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Close, if (incoming) "Decline" else "Cancel", Modifier.size(16.dp), tint = Palette.textSecondary) }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (incoming) r.reason else "Request sent" + (ago(r.at)?.let { " $it" } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Friend requests, unread nudges and challenge invites waiting, for the + menu's Friends tile. */
@Composable
fun rememberFriendsWaiting(): Int {
    val context = LocalContext.current
    val repo = remember { SocialRepository.get(context) }
    val state by repo.state.collectAsStateWithLifecycle()
    return state.overview?.unread ?: 0
}

