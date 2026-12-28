package dev.watchtracker.ui.social

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Whatshot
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.watchtracker.data.social.SocialRepository
import dev.watchtracker.domain.social.ChallengePhase
import dev.watchtracker.domain.social.ChallengeRules
import dev.watchtracker.domain.social.Cheers
import dev.watchtracker.domain.social.Friend
import dev.watchtracker.domain.social.ShareCategory
import dev.watchtracker.domain.social.SocialDay
import dev.watchtracker.domain.social.SocialOverview
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import dev.watchtracker.ui.buddies.CircleIcon
import dev.watchtracker.ui.components.DeleteButton
import dev.watchtracker.ui.components.SquircleRing
import dev.watchtracker.ui.components.activityStyle
import dev.watchtracker.ui.components.hairline
import dev.watchtracker.ui.liquid.GlassCapsule
import dev.watchtracker.ui.theme.Heading
import dev.watchtracker.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val weekday = DateTimeFormatter.ofPattern("EEE", Locale.US)

private fun dayLabel(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> weekday.format(d)
}

/**
 * A friend, in full: a lively Atom, where they stand (streak, record against you, last active),
 * what they share, then today and this week head to head with you, their workouts, the races you
 * share, and what you share back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FriendPage(
    friend: Friend,
    overview: SocialOverview,
    myDays: List<SocialDay>,
    repo: SocialRepository,
    onBack: () -> Unit,
    onNudge: () -> Unit,
    onChallenge: () -> Unit,
    onOpenChallenge: (String) -> Unit,
    say: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val today = LocalDate.now()
    val name = friend.person.name
    val tint = tintOf(friend.person.color)
    val myId = overview.me?.person?.userId.orEmpty()
    val mine = remember(myDays) { myDays.associateBy { it.date } }
    var cheering by rememberSaveable { mutableStateOf(false) }
    var metricOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var sharing by remember(friend.person.userId, friend.iShare) { mutableStateOf(friend.iShare) }
    var confirmBlock by remember { mutableStateOf(false) }
    val visible = !friend.paused && friend.sharesWithMe.isNotEmpty()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp

    Box(Modifier.fillMaxSize().background(Palette.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = bottom)) {
            // ---- Hero
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                LivelyFriend(friend.person.color, tint)
                Text(name, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 32.sp, letterSpacing = (-0.8).sp), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${friend.person.username}", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    streakPill(friend)?.let { StatPill(Icons.Outlined.Whatshot, it) }
                    StatPill(Icons.Outlined.EmojiEvents, record(overview, friend.person.userId, myId, name))
                    ago(friend.updatedAt)?.let { StatPill(Icons.Outlined.Schedule, "Active $it") }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(13.dp), tint = Palette.textMuted)
                    Spacer(Modifier.width(6.dp))
                    Text(privacyLine(friend), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            // ---- Actions
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionPill("Nudge", Icons.Outlined.NotificationsActive, primary = true, Modifier.weight(1f)) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onNudge() }
                ActionPill("Cheer", Icons.Outlined.Celebration, primary = false, Modifier.weight(1f), active = cheering) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); cheering = !cheering }
                ActionPill("Challenge", Icons.Outlined.EmojiEvents, primary = false, Modifier.weight(1f)) { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onChallenge() }
            }
            AnimatedVisibility(cheering, enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 500f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                val cheerDate = friend.day(today)?.date ?: friend.latest()?.date ?: today
                Column {
                    Spacer(Modifier.height(10.dp))
                    SoftCard {
                        Text("Cheer ${dayLabel(cheerDate, today).lowercase()}", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Cheers.all.forEach { (key, label) ->
                                val sent = friend.cheered.any { it.first == cheerDate && it.second == key }
                                CheerChoice(cheerIcon(key), label, sent) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch { repo.cheer(friend.person.userId, key, cheerDate).onSuccess { if (it) say("Cheer sent to $name") }.onFailure { say(friendlyError(it, name)) } }
                                }
                            }
                        }
                    }
                }
            }

            // ---- Today, head to head
            if (visible) {
                val theirDay = friend.day(today)
                val myDay = mine[today]
                SectionTitle("Today") { ago(friend.updatedAt)?.let { Text("Updated $it", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted) } }
                SoftCard(padding = 14.dp) {
                    Row(Modifier.fillMaxWidth()) {
                        Metrics.rings.forEach { m ->
                            RingCell(m, if (m.category in friend.sharesWithMe) theirDay?.let(m.value) else null, myDay?.let(m.value), m.category in friend.sharesWithMe, tint, Modifier.weight(1f)) { metricOpen = m.key }
                        }
                    }
                }

                // ---- This week, head to head
                val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
                val cards = Metrics.weekly.filter { m -> m.category in friend.sharesWithMe && week.any { d -> friend.day(d)?.let(m.value) != null } }
                if (cards.isNotEmpty()) {
                    SectionTitle("This week") { Text("You vs $name", style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, maxLines = 1) }
                    if (myDays.isEmpty()) {
                        Text("Your side fills in once your watch has synced", Modifier.padding(start = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    cards.forEach { m ->
                        HeadToHeadCard(m, name, tint, week.map { d -> friend.day(d)?.let(m.value) }, week.map { d -> mine[d]?.let(m.value) }) { metricOpen = m.key }
                        Spacer(Modifier.height(10.dp))
                    }
                }

                // ---- Their workouts
                val workouts = week.reversed().flatMap { d -> friend.day(d)?.workoutList.orEmpty().map { d to it } }.take(5)
                if (ShareCategory.ACTIVITY in friend.sharesWithMe && workouts.isNotEmpty()) {
                    SectionTitle("Workouts")
                    SoftCard(padding = 8.dp) {
                        workouts.forEachIndexed { i, (d, w) ->
                            val style = activityStyle(w.type)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconDisc(style.icon, style.color, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(w.title ?: style.label, style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${dayLabel(d, today)}, ${durationText(w.minutes)}", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                                }
                                w.strain?.let {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(oneDecimal(it).orEmpty(), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 18.sp), color = Palette.textPrimary)
                                        Text("strain", style = MaterialTheme.typography.labelSmall, color = Palette.textSecondary)
                                    }
                                }
                            }
                            if (i < workouts.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 60.dp).height(1.dp).background(Palette.divider))
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(16.dp))
                SoftCard {
                    Text(if (friend.paused) "$name paused sharing for now" else "$name isn't sharing anything with you yet", style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
                }
            }

            // ---- Races with this friend
            val together = overview.challenges.filter { c -> (c.joined || c.invited) && c.phase != ChallengePhase.ENDED && (c.standings.any { it.person.userId == friend.person.userId } || c.creator.userId == friend.person.userId) }
            SectionTitle("Challenges")
            if (together.isEmpty()) {
                SoftCard(onClick = onChallenge) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconDisc(Icons.Outlined.EmojiEvents, CheerGold, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Challenge $name", style = MaterialTheme.typography.titleSmall, color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Steps, sleep, recovery or workouts", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1)
                        }
                    }
                }
            } else {
                together.forEach { c ->
                    if (c.invited) ChallengeInvite(c, onJoin = { scope.launch { repo.respondChallenge(c.id, true).onSuccess { say("You're in") } } }, onDecline = { scope.launch { repo.respondChallenge(c.id, false) } })
                    else ChallengeCard(ChallengeRules.live(c, myId, myDays, today), myId, today) { onOpenChallenge(c.id) }
                    Spacer(Modifier.height(10.dp))
                }
            }

            // ---- What you share back
            SectionTitle("What you share with $name")
            Text("They see only what is on; notes and journal never leave your phone", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            CategoryToggles(sharing) { next ->
                sharing = next
                scope.launch { repo.share(friend.person.userId, next).onFailure { sharing = friend.iShare; say(friendlyError(it, name)) } }
            }
            Spacer(Modifier.height(22.dp))
            SoftCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Remove friend", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text("Stops sharing both ways", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
                    }
                    DeleteButton(onConfirm = { scope.launch { repo.remove(friend.person.userId).onSuccess { say("Removed $name") } }; onBack() })
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Block", style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary)
                        Text("They can't find you or send requests", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (confirmBlock) {
                        PillButton("Block $name", tint = Palette.critical, icon = Icons.Outlined.Block) {
                            scope.launch { repo.block(friend.person.userId).onSuccess { say("Blocked $name") } }
                            onBack()
                        }
                    } else {
                        PillButton("Block", filled = false) { confirmBlock = true }
                    }
                }
            }
        }
        Box(Modifier.statusBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) { CircleIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack) }
    }

    Metrics.weekly.firstOrNull { it.key == metricOpen }?.let { m ->
        MetricSheet(m, friend, mine, tint, today) { metricOpen = null }
    }
}

// ---- Hero pieces ----------------------------------------------------------------------------------

/** Their Atom on a soft halo in their colour, changing expression now and then. */
@Composable
private fun LivelyFriend(color: String, tint: Color) {
    var mood by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(3200)
            mood = (mood + 1) % 4
        }
    }
    val (expression, motion) = when (mood) {
        0 -> AtomExpression.HAPPY to AtomMotion.IDLE
        1 -> AtomExpression.GLANCE to AtomMotion.LOOK_AROUND
        2 -> AtomExpression.WINK to AtomMotion.BOB
        else -> AtomExpression.EXCITED to AtomMotion.BOUNCE
    }
    Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(150.dp)) {
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.55f), tint.copy(alpha = 0.22f), Color.Transparent)))
        }
        PersonAtom(color, 104.dp, expression = expression, motion = motion)
    }
}

@Composable
private fun StatPill(icon: ImageVector, text: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Palette.surface).hairline(RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = Palette.textSecondary)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.textPrimary, maxLines = 1)
    }
}

private fun streakPill(f: Friend): String? {
    if (ShareCategory.STREAKS !in f.sharesWithMe || f.paused) return null
    val s = f.streaks ?: return null
    return listOfNotNull(
        s.sleep?.takeIf { it > 0 }?.let { it to "$it night 7h+ streak" },
        s.steps?.takeIf { it > 0 }?.let { it to "$it day 10k streak" },
        s.active?.takeIf { it > 0 }?.let { it to "$it active days" },
    ).maxByOrNull { it.first }?.second
}

/** Finished races you both ran: "You 2, Ben 1", or that there are none yet. */
private fun record(o: SocialOverview, theirId: String, myId: String, name: String): String {
    val shared = o.challenges.filter { c -> c.final && c.standings.any { it.person.userId == theirId } && c.standings.any { it.person.userId == myId } }
    if (shared.isEmpty()) return "No races yet"
    val theirs = shared.count { theirId in it.winners }
    val mine = shared.count { myId in it.winners }
    return "You $mine, $name $theirs"
}

private fun privacyLine(f: Friend): String {
    val name = f.person.name
    if (f.paused) return "$name paused sharing for now"
    val cats = ShareCategory.entries.filter { it in f.sharesWithMe }.map { it.label.lowercase() }
    return when {
        cats.isEmpty() -> "$name isn't sharing with you yet"
        cats.size > 4 -> "$name shares ${cats.size} of ${ShareCategory.entries.size} kinds of data with you"
        cats.size == 1 -> "$name shares ${cats[0]} with you"
        else -> "$name shares ${cats.dropLast(1).joinToString(", ")} and ${cats.last()}"
    }
}

@Composable
private fun ActionPill(label: String, icon: ImageVector, primary: Boolean, modifier: Modifier, active: Boolean = false, onClick: () -> Unit) =
    GlassCapsule(onClick, modifier, tint = if (primary || active) Palette.textPrimary else null, padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp), gap = 6.dp) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(label, maxLines = 1)
    }

@Composable
private fun CheerChoice(icon: ImageVector, label: String, sent: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(enabled = !sent, role = Role.Button, onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(50.dp).clip(CircleShape).background(if (sent) CheerGold else CheerGold.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, Modifier.size(22.dp), tint = if (sent) Color.White else CheerGold) }
        Spacer(Modifier.height(6.dp))
        Text(if (sent) "Sent" else label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
    }
}

// ---- Today rings ----------------------------------------------------------------------------------

private fun ringText(m: MetricDef, v: Double): String = when (m.key) {
    "sleep" -> "${v.roundToInt() / 60}h${"%02d".format(Locale.US, v.roundToInt() % 60)}"
    "steps" -> if (v >= 1000) String.format(Locale.US, "%.1fk", v / 1000) else v.roundToInt().toString()
    else -> m.format(v)
}

/** Their ring with a Heading number, the status word, and a thin bar against yours underneath. */
@Composable
private fun RingCell(m: MetricDef, theirs: Double?, mine: Double?, shared: Boolean, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).clickable(enabled = shared, role = Role.Button, onClickLabel = "${m.label} by day", onClick = onClick).padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SquircleRing(((theirs ?: 0.0) / (m.ringMax ?: 1.0)).toFloat(), m.color, size = 66.dp, stroke = 6.dp) {
            Text(
                if (!shared) "Off" else theirs?.let { ringText(m, it) } ?: "0",
                style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = (-0.3).sp),
                color = if (shared && theirs != null) Palette.textPrimary else Palette.textMuted, maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(m.label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
        val status = if (shared && theirs != null) m.status(theirs) else (if (shared) "Not yet" else "Not shared") to Palette.textMuted
        Text(status.first, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = status.second, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        HeadToHeadBar(if (shared) theirs else null, mine, m.lowerIsBetter, tint, Modifier.width(56.dp))
        Spacer(Modifier.height(4.dp))
        Text(mine?.let { "You ${ringText(m, it)}" } ?: "You, no data", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted, maxLines = 1)
    }
}

/** A thin split bar: their share in their colour, yours in ink. */
@Composable
private fun HeadToHeadBar(theirs: Double?, mine: Double?, lowerIsBetter: Boolean, tint: Color, modifier: Modifier) {
    val track = Palette.track
    val ink = Palette.ink.copy(alpha = 0.32f)
    Canvas(modifier.height(5.dp)) {
        val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val a = theirs ?: return@Canvas
        val b = mine ?: return@Canvas
        val (x, y) = if (lowerIsBetter) (1 / a.coerceAtLeast(0.01)) to (1 / b.coerceAtLeast(0.01)) else a to b
        val share = if (x + y <= 0) 0.5f else (x / (x + y)).toFloat()
        drawRoundRect(ink, cornerRadius = r)
        drawRoundRect(tint, size = size.copy(width = size.width * share), cornerRadius = r)
    }
}

// ---- This week ------------------------------------------------------------------------------------

private fun avg(v: List<Double?>): Double? = v.filterNotNull().takeIf { it.isNotEmpty() }?.average()

/** Who leads and by how much, in one line. */
private fun leadLine(m: MetricDef, name: String, theirs: Double?, mine: Double?): String {
    if (theirs == null) return "$name has nothing shared this week"
    if (mine == null) return "Your numbers show up after your next sync"
    val diff = abs(theirs - mine)
    val tiny = when (m.key) { "steps" -> diff < 50; "sleep" -> diff < 3; "kcal" -> diff < 5; else -> diff < 0.5 }
    if (tiny) return "Dead level with $name"
    val theyLead = if (m.lowerIsBetter) theirs < mine else theirs > mine
    val by = m.format(diff) + if (m.key == "steps") " steps" else ""
    return if (theyLead) "$name leads by $by a day" else "You lead by $by a day"
}

/**
 * One measure for the week: both 7-day averages side by side (the leader in the measure's colour),
 * their line solid and yours dotted over a dotted average, and who's ahead.
 */
@Composable
private fun HeadToHeadCard(m: MetricDef, name: String, tint: Color, theirs: List<Double?>, mine: List<Double?>, onClick: () -> Unit) {
    val a = avg(theirs)
    val b = avg(mine)
    val theyLead = a != null && (b == null || if (m.lowerIsBetter) a < b else a > b)
    val youLead = b != null && a != null && !theyLead && a != b
    SoftCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(m.icon, m.color, 32.dp)
            Spacer(Modifier.width(10.dp))
            Text(m.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = Palette.textPrimary, maxLines = 1)
            Text("7-day average", style = MaterialTheme.typography.labelSmall, color = Palette.textMuted)
        }
        Spacer(Modifier.height(12.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text(a?.let(m.format) ?: "None", style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp, letterSpacing = (-0.4).sp), color = if (theyLead) m.color else Palette.textPrimary, maxLines = 1)
                Text(name, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (theyLead) FontWeight.Bold else FontWeight.Medium), color = if (theyLead) Palette.textPrimary else Palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                if (b != null) Text(m.format(b), style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 24.sp, letterSpacing = (-0.4).sp), color = if (youLead) m.color else Palette.textPrimary, maxLines = 1)
                else Text("No data yet", Modifier.padding(top = 8.dp, bottom = 3.dp), style = MaterialTheme.typography.titleMedium, color = Palette.textMuted, maxLines = 1)
                Text("You", style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (youLead) FontWeight.Bold else FontWeight.Medium), color = if (youLead) Palette.textPrimary else Palette.textSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        DualSpark(theirs, mine, m.color, Modifier.fillMaxWidth().height(54.dp))
        if (a != null && b != null) {
            Spacer(Modifier.height(8.dp))
            Text(leadLine(m, name, a, b), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = Palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Their week as a solid line, yours dotted, their average as a dotted rule. */
@Composable
private fun DualSpark(theirs: List<Double?>, mine: List<Double?>, color: Color, modifier: Modifier) {
    val ink = Palette.ink.copy(alpha = 0.45f)
    Canvas(modifier) {
        val all = (theirs + mine).filterNotNull()
        if (all.isEmpty()) return@Canvas
        val lo = all.min()
        val hi = all.max().takeIf { it > lo } ?: (lo + 1)
        val pad = 4.dp.toPx()
        fun y(v: Double) = (pad + (1 - (v - lo) / (hi - lo)) * (size.height - pad * 2)).toFloat()
        fun x(i: Int, n: Int) = if (n <= 1) size.width / 2 else i * size.width / (n - 1)
        fun path(values: List<Double?>): Path? {
            val pts = values.mapIndexedNotNull { i, v -> v?.let { Offset(x(i, values.size), y(it)) } }
            if (pts.size < 2) return null
            return Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (k in 1 until pts.size) {
                    val p = pts[k - 1]; val q = pts[k]; val mid = (p.x + q.x) / 2
                    cubicTo(mid, p.y, mid, q.y, q.x, q.y)
                }
            }
        }
        avg(theirs)?.let { a ->
            drawLine(color.copy(alpha = 0.45f), Offset(0f, y(a)), Offset(size.width, y(a)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())))
        }
        path(mine)?.let { drawPath(it, ink, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 4.dp.toPx())))) }
        path(theirs)?.let { drawPath(it, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)) }
        theirs.indexOfLast { it != null }.takeIf { it >= 0 }?.let { i -> drawCircle(color, 3.dp.toPx(), Offset(x(i, theirs.size), y(theirs[i]!!))) }
    }
}

/** Day by day for one measure: their bar and yours each day, both averages, who leads. */
@Composable
private fun MetricSheet(m: MetricDef, friend: Friend, mine: Map<LocalDate, SocialDay>, tint: Color, today: LocalDate, onDismiss: () -> Unit) {
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val theirs = days.map { d -> friend.day(d)?.let(m.value) }
    val yours = days.map { d -> mine[d]?.let(m.value) }
    val name = friend.person.name
    Sheet(onDismiss) {
        Text(m.label, style = TextStyle(fontFamily = Heading, fontWeight = FontWeight.Medium, fontSize = 26.sp, letterSpacing = (-0.5).sp), color = Palette.textPrimary)
        Text("$name and you, day by day this week", style = MaterialTheme.typography.bodySmall, color = Palette.textSecondary)
        Spacer(Modifier.height(16.dp))
        SoftCard {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendLine(m.color, name, dotted = false)
                LegendLine(Palette.ink.copy(alpha = 0.45f), "You", dotted = true)
            }
            Spacer(Modifier.height(14.dp))
            PairBars(theirs, yours, m.color, Modifier.fillMaxWidth().height(150.dp))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                days.forEach { d -> Text(weekday.format(d).take(2), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = if (d == today) Palette.textPrimary else Palette.textMuted, textAlign = TextAlign.Center) }
            }
        }
        Spacer(Modifier.height(12.dp))
        SoftCard(padding = 8.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text("Day", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted)
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("You", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = Palette.textMuted, textAlign = TextAlign.End)
            }
            days.indices.reversed().forEach { i ->
                val a = theirs[i]; val b = yours[i]
                val theyLead = a != null && b != null && (if (m.lowerIsBetter) a < b else a > b)
                val youLead = a != null && b != null && !theyLead && a != b
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                    Text(dayLabel(days[i], today), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = Palette.textPrimary)
                    Text(a?.let(m.format) ?: "None", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (theyLead) FontWeight.Bold else FontWeight.Normal), color = if (theyLead) m.color else if (a == null) Palette.textMuted else Palette.textPrimary, textAlign = TextAlign.End)
                    Text(b?.let(m.format) ?: "None", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (youLead) FontWeight.Bold else FontWeight.Normal), color = if (youLead) m.color else if (b == null) Palette.textMuted else Palette.textPrimary, textAlign = TextAlign.End)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(leadLine(m, name, avg(theirs), avg(yours)), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = Palette.textSecondary)
    }
}

@Composable
private fun LegendLine(color: Color, label: String, dotted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(18.dp).height(4.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.5.dp.toPx(), cap = StrokeCap.Round,
                pathEffect = if (dotted) PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 4.dp.toPx())) else null)
        }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.textSecondary, maxLines = 1)
    }
}

/** Two rounded bars a day: theirs in the measure's colour, yours in ink. */
@Composable
private fun PairBars(theirs: List<Double?>, yours: List<Double?>, color: Color, modifier: Modifier) {
    val ink = Palette.ink.copy(alpha = 0.28f)
    val track = Palette.track
    Canvas(modifier) {
        val hi = (theirs + yours).filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val slot = size.width / theirs.size
        val bar = (slot * 0.26f).coerceAtMost(14.dp.toPx())
        val r = androidx.compose.ui.geometry.CornerRadius(bar / 2)
        theirs.indices.forEach { i ->
            val cx = slot * i + slot / 2
            listOf(theirs[i] to color, yours[i] to ink).forEachIndexed { k, (v, c) ->
                val left = cx - bar - 2.dp.toPx() + k * (bar + 4.dp.toPx())
                drawRoundRect(track, Offset(left, 0f), androidx.compose.ui.geometry.Size(bar, size.height), r)
                if (v != null && v > 0) {
                    val h = (v / hi).toFloat() * size.height
                    drawRoundRect(c, Offset(left, size.height - h), androidx.compose.ui.geometry.Size(bar, h), r)
                }
            }
        }
    }
}

private fun durationText(min: Int): String = if (min >= 60) "${min / 60}h ${"%02d".format(Locale.US, min % 60)}m" else "$min min"

