package dev.watchtracker.ui.social

import dev.watchtracker.ui.liquid.ownRow
import dev.watchtracker.ui.components.cardSurface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.EmojiEvents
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.domain.social.Challenge
import dev.watchtracker.domain.social.ChallengeMetric
import dev.watchtracker.domain.social.ChallengePhase
import dev.watchtracker.domain.social.ChallengeRules
import dev.watchtracker.domain.social.Friend
import dev.watchtracker.domain.social.Standing
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.buddies.CircleIcon
import dev.watchtracker.ui.buddies.PickChip
import dev.watchtracker.ui.components.DeleteButton
import dev.watchtracker.ui.theme.Condensed
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Gold = Color(0xFFD4A23A)
private val dayFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

private fun Challenge.who(myId: String): String {
    val others = standings.filter { it.person.userId != myId }.map { it.person.name } + pending.filter { it.userId != myId }.map { it.name }
    return when {
        others.isEmpty() -> "Waiting for friends to join"
        others.size == 1 -> "1:1 with ${others[0]}"
        else -> "You and ${others.size} friends"
    }
}

/** Someone challenged you: what, who, how long, Join or Decline. */
@Composable
internal fun ChallengeInvite(c: Challenge, onJoin: () -> Unit, onDecline: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonAtom(c.creator, 42.dp, expression = AtomExpression.SMUG)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${c.creator.name} challenged you", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${c.displayTitle}  ·  ${c.lengthDays} days from ${dayFmt.format(c.start)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Joining shares your ${c.metric.category.label.lowercase()} score with everyone in it", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Join", icon = Icons.Filled.Check, busy = busy, tint = c.metric.tint()) { busy = true; onJoin() }
            PillButton("Decline", filled = false, onClick = onDecline)
        }
    }
}

/** A running or finished challenge with its top of the leaderboard. */
@Composable
internal fun ChallengeCard(c: Challenge, myId: String, today: LocalDate, onOpen: () -> Unit) {
    SoftCard(onClick = onOpen) {
        ChallengeHeader(c, myId, today)
        Spacer(Modifier.height(12.dp))
        val top = c.standings.take(if (c.standings.size <= 4) 4 else 3)
        val best = c.standings.mapNotNull { it.score }.maxOrNull()?.takeIf { it > 0 }
        top.forEach { s -> LeaderRow(s, c, myId, best) }
        if (c.standings.size > top.size) {
            val mine = c.standings.firstOrNull { it.person.userId == myId }
            if (mine != null && mine !in top) LeaderRow(mine, c, myId, best)
            Text("+${c.standings.size - top.size} more", Modifier.padding(top = 4.dp, start = 4.dp), style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
        }
        if (c.phase == ChallengePhase.ENDED && c.winners.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            val names = c.standings.filter { it.person.userId in c.winners }.map { if (it.person.userId == myId) "You" else it.person.name }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.EmojiEvents, null, Modifier.size(18.dp), tint = Gold)
                Spacer(Modifier.width(6.dp))
                Text(names.joinToString(" and ") + if (c.final) " won" else " won, results final tomorrow", style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary)
            }
        }
    }
}

@Composable
private fun ChallengeHeader(c: Challenge, myId: String, today: LocalDate) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconDisc(c.metric.icon(), c.metric.tint(), 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.displayTitle, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(c.who(myId), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Tag(
            ChallengeRules.timeLeft(c, today),
            if (c.phase == ChallengePhase.ACTIVE) c.metric.tint() else Palette.textSecondary,
            if (c.phase == ChallengePhase.ACTIVE) c.metric.tint().copy(alpha = 0.12f) else Palette.surfaceHigh,
        )
    }
}

/** Rank, Atom, name, a bar against the leader, and the score. */
@Composable
private fun LeaderRow(s: Standing, c: Challenge, myId: String, best: Double?) {
    val me = s.person.userId == myId
    val target = if (best != null && s.score != null) (s.score / best).toFloat().coerceIn(0.02f, 1f) else 0f
    val fill = remember { Animatable(0f) }
    LaunchedEffect(target) { fill.animateTo(target, tween(800, easing = FastOutSlowInEasing)) }
    val tint = c.metric.tint()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (me) tint.copy(alpha = 0.08f) else Color.Transparent).padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            s.rank?.toString() ?: "-",
            Modifier.width(22.dp),
            style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
            color = if (s.rank == 1) Gold else Palette.textSecondary,
        )
        PersonAtom(s.person, 30.dp, expression = if (s.rank == 1) AtomExpression.EXCITED else AtomExpression.HAPPY)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (me) "You" else s.person.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (s.person.userId in c.winners && c.phase == ChallengePhase.ENDED) {
                    Spacer(Modifier.width(4.dp)); Icon(Icons.Outlined.EmojiEvents, "Winner", Modifier.size(14.dp), tint = Gold)
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Palette.track)) {
                Box(Modifier.fillMaxWidth(fill.value).height(6.dp).clip(RoundedCornerShape(50)).background(tint))
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            if (s.paused) "Paused" else c.metric.format(s.score),
            style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 15.sp),
            color = if (s.score == null) Palette.textMuted else Palette.textPrimary, maxLines = 1,
        )
    }
}

/** The whole board, the rules, who hasn't joined yet, and leaving. */
@Composable
internal fun ChallengeSheet(c: Challenge, myId: String, today: LocalDate, repo: SocialRepository, onDismiss: () -> Unit, say: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    Sheet(onDismiss) {
        ChallengeHeader(c, myId, today)
        Spacer(Modifier.height(10.dp))
        Text(
            "${c.metric.blurb}, ${dayFmt.format(c.start)} to ${dayFmt.format(c.end)}",
            style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary,
        )
        Spacer(Modifier.height(14.dp))
        SoftCard(padding = 8.dp) {
            val best = c.standings.mapNotNull { it.score }.maxOrNull()?.takeIf { it > 0 }
            c.standings.forEach { s -> LeaderRow(s, c, myId, best) }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (c.final) "Final results" else "Your row updates live; friends update after their next sync",
            Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textMuted,
        )
        if (c.pending.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Not joined yet", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                c.pending.forEach { p ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PersonAtom(p, 36.dp, expression = AtomExpression.SLEEPY)
                        Text(p.name, style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1)
                    }
                }
            }
        }
        if (c.joined) {
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Leave challenge", style = MaterialTheme.typography.bodyLarge, color = Palette.textPrimary)
                    Text("Your score leaves the board", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                }
                DeleteButton(onConfirm = { scope.launch { repo.leaveChallenge(c.id).onSuccess { say("Left ${c.displayTitle}") } }; onDismiss() })
            }
        }
    }
}

// ---- Starting one -------------------------------------------------------------------------------

private enum class Step(val title: String, val hint: String) {
    WHAT("What's the challenge?", "Pick what you'll compete on"),
    WHO("Who's in?", "One friend for a 1:1, more for a group"),
    WHEN("How long?", "It starts today or tomorrow"),
    NAME("Name it", "Here's how it will look"),
}

private fun ideas(m: ChallengeMetric): List<String> = when (m) {
    ChallengeMetric.STEPS -> listOf("Step Showdown", "Walk Off", "10K Club")
    ChallengeMetric.SLEEP7 -> listOf("Lights Out", "Sleep Squad", "Early Nights")
    ChallengeMetric.RECOVERY -> listOf("Recovery Race", "Green Days", "Fresh Legs")
    ChallengeMetric.WORKOUTS -> listOf("Gym Wars", "Sweat Week", "Show Up Club")
    ChallengeMetric.ACTIVE_KCAL -> listOf("Burn Battle", "Fire Week", "Move More")
}

/** Starting a challenge in the group flow's style: what, who, how long, then a name and a preview. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateChallengeFlow(friends: List<Friend>, preselected: String?, repo: SocialRepository, onDismiss: () -> Unit, onCreated: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(Step.WHAT) }
    var forward by remember { mutableStateOf(true) }
    var metric by rememberSaveable { mutableStateOf(ChallengeMetric.STEPS) }
    var team by rememberSaveable(preselected) { mutableStateOf(listOfNotNull(preselected)) }
    var length by rememberSaveable { mutableStateOf(7) }
    var tomorrow by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun go(to: Step) { forward = to.ordinal > step.ordinal; step = to; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    fun back() = if (step == Step.WHAT) onDismiss() else go(Step.entries[step.ordinal - 1])
    BackHandler { back() }
    val canNext = when (step) {
        Step.WHO -> team.isNotEmpty()
        else -> true
    }

    Box(Modifier.fillMaxSize().background(Palette.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back") { back() }
                Row(Modifier.weight(1f).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Step.entries.forEach { s ->
                        val on by animateColorAsState(if (s.ordinal <= step.ordinal) Palette.textPrimary else Palette.track, tween(300), label = "seg")
                        Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(50)).background(on))
                    }
                }
                CircleIcon(Icons.Filled.Close, "Close") { onDismiss() }
            }
            AnimatedContent(
                step, Modifier.weight(1f),
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it / 4 * dir } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 4 * dir } + fadeOut(tween(180)))
                },
                label = "step",
            ) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp)) {
                    Text("Step ${s.ordinal + 1} of ${Step.entries.size}", style = MaterialTheme.typography.labelLarge, color = Palette.textMuted)
                    Spacer(Modifier.height(6.dp))
                    Text(s.title, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp), color = Palette.textPrimary)
                    Text(s.hint, style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                    Spacer(Modifier.height(22.dp))
                    when (s) {
                        Step.WHAT -> ChallengeMetric.entries.forEach { m ->
                            ChoiceCard(m.title, m.blurb, m == metric, m.tint(), { IconDisc(m.icon(), m.tint(), 42.dp, filled = m == metric) }) { metric = m }
                        }
                        Step.WHO -> FriendPicker(friends, team) { id -> team = if (id in team) team - id else if (team.size < ChallengeMetric.MAX_MEMBERS - 1) team + id else team }
                        Step.WHEN -> {
                            ChallengeMetric.LENGTHS.forEach { (days, label) ->
                                ChoiceCard(label, "$days days of ${metric.title.lowercase()}", days == length, metric.tint(), {
                                    Box(Modifier.size(42.dp).clip(CircleShape).background(if (days == length) metric.tint() else metric.tint().copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                                        Text("$days", style = TextStyle(fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 18.sp), color = if (days == length) Color.White else metric.tint())
                                    }
                                }) { length = days }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Starts", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PickChip("Today", !tomorrow) { tomorrow = false }
                                PickChip("Tomorrow", tomorrow) { tomorrow = true }
                            }
                        }
                        Step.NAME -> {
                            SoftField(title, { title = it.take(40) }, metric.title, capitalization = KeyboardCapitalization.Words)
                            Spacer(Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ideas(metric).forEach { PickChip(it, it == title) { title = it } }
                            }
                            Spacer(Modifier.height(22.dp))
                            val start = LocalDate.now().plusDays(if (tomorrow) 1 else 0)
                            SoftCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconDisc(metric.icon(), metric.tint(), 44.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(title.ifBlank { metric.title }, style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                                        Text("${dayFmt.format(start)} to ${dayFmt.format(start.plusDays(length - 1L))}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                                    friends.filter { it.person.userId in team }.forEach { PersonAtom(it.person, 34.dp) }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("Everyone in it sees each other's ${metric.category.label.lowercase()} score", style = MaterialTheme.typography.bodySmall, color = Palette.textMuted)
                            error?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.critical) }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                if (step == Step.NAME) {
                    PillButton("Send challenge", Modifier.ownRow(), icon = Icons.Outlined.EmojiEvents, busy = busy, tint = metric.tint()) {
                        busy = true
                        error = null
                        scope.launch {
                            repo.createChallenge(metric, length, tomorrow, team, title.trim().ifBlank { null })
                                .onSuccess { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onCreated() }
                                .onFailure { error = it.message }
                            busy = false
                        }
                    }
                } else {
                    PillButton("Next", Modifier.ownRow(), enabled = canNext) { go(Step.entries[step.ordinal + 1]) }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(title: String, body: String, on: Boolean, accent: Color, leading: @Composable () -> Unit, onClick: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val cs = dev.watchtracker.ui.components.CardShape
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).cardSurface(cs)
            .border(2.dp, if (on) accent else Color.Transparent, cs)
            .clickable(role = Role.Button) { onClick(); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        }
        Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) Palette.textPrimary else Palette.track), contentAlignment = Alignment.Center) {
            if (on) Icon(Icons.Filled.Check, null, Modifier.size(13.dp), tint = Palette.background)
        }
    }
}

/** Friends as big Atom tiles, three to a row, like picking a group's team. */
@Composable
private fun FriendPicker(friends: List<Friend>, team: List<String>, onToggle: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    friends.chunked(3).forEach { row ->
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { f ->
                val on = f.person.userId in team
                val tint = tintOf(f.person.color)
                val pop by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "pop")
                val shape = dev.watchtracker.ui.components.CardShape
                Column(
                    Modifier.weight(1f).scale(1f + 0.03f * pop).cardSurface(shape).border(2.dp, if (on) tint else Color.Transparent, shape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                            onToggle(f.person.userId); haptics.performHapticFeedback(if (on) HapticFeedbackType.TextHandleMove else HapticFeedbackType.LongPress)
                        }
                        .padding(vertical = 14.dp, horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(60.dp).scale(0.6f + 0.4f * pop).clip(CircleShape).background(tint.copy(alpha = 0.22f * pop)))
                        PersonAtom(f.person, 48.dp, expression = if (on) AtomExpression.EXCITED else AtomExpression.HAPPY)
                        Box(
                            Modifier.align(Alignment.TopEnd).size(22.dp).scale(pop).clip(CircleShape).background(tint).border(2.dp, Palette.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Filled.Check, null, Modifier.size(13.dp), tint = Color.White) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(f.person.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${f.person.username}", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
