package dev.watchtracker.ui.buddies

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import dev.watchtracker.ChatMessage
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.ui.atom.Atom
import dev.watchtracker.ui.atom.AtomColor
import dev.watchtracker.ui.atom.AtomExpression
import dev.watchtracker.ui.atom.AtomMotion
import kotlinx.coroutines.delay
import kotlin.random.Random

/** What a buddy is doing right now, which decides its face and how it moves. */
enum class BuddyActivity {
    /** Nothing happening: its own resting personality, with the odd fidget. */
    REST,
    /** Just asked, nothing read yet. */
    THINKING,
    /** Going through your data (the trace is filling in). */
    READING,
    /** Running a tool: logging food, setting an alarm. */
    ACTING,
    /** Messaging another buddy. */
    ASKING,
    /** Words arriving. */
    WRITING,
    /** Finished after changing something for you. */
    DONE,
    /** Finished with good news. */
    CHEERING,
    /** Finished with something worth a gentle flag. */
    CONCERNED,
    ERROR,
}

/** Each buddy's resting self: Sleep dozes, Fitness is locked in, Heart is all heart. */
fun Buddy?.restingFace(): AtomExpression = when (this?.id) {
    null, Buddies.ATOM -> AtomExpression.HAPPY
    "sleep" -> AtomExpression.SLEEPY
    "diet" -> AtomExpression.SMUG
    "fitness" -> AtomExpression.FOCUSED
    "mind" -> AtomExpression.DREAMY
    "heart" -> AtomExpression.LOVE
    // The user's own buddies get a stable personality from their id.
    else -> listOf(AtomExpression.HAPPY, AtomExpression.WINK, AtomExpression.CURIOUS, AtomExpression.SMUG, AtomExpression.DREAMY)[(id.hashCode() and 0x7fffffff) % 5]
}

private fun Buddy?.restingMotion(): AtomMotion = when (this?.id) {
    "sleep" -> AtomMotion.DOZE
    "fitness" -> AtomMotion.BOB
    else -> AtomMotion.IDLE
}

/** Face and motion for what the buddy is doing. */
fun faceFor(buddy: Buddy?, activity: BuddyActivity): Pair<AtomExpression, AtomMotion> = when (activity) {
    BuddyActivity.REST -> buddy.restingFace() to buddy.restingMotion()
    BuddyActivity.THINKING -> AtomExpression.NEUTRAL to AtomMotion.THINK
    BuddyActivity.READING -> AtomExpression.CURIOUS to AtomMotion.READING
    BuddyActivity.ACTING -> AtomExpression.FOCUSED to AtomMotion.TYPING
    BuddyActivity.ASKING -> AtomExpression.GLANCE to AtomMotion.LOOK_AROUND
    BuddyActivity.WRITING -> AtomExpression.NEUTRAL to AtomMotion.TYPING
    BuddyActivity.DONE -> AtomExpression.WINK to AtomMotion.NOD
    BuddyActivity.CHEERING -> AtomExpression.EXCITED to AtomMotion.CELEBRATE
    BuddyActivity.CONCERNED -> AtomExpression.WORRIED to AtomMotion.IDLE
    BuddyActivity.ERROR -> AtomExpression.ERROR to AtomMotion.SHAKE
}

private val GOOD = Regex("\\b(great|nice|well done|nailed|crushed|proud|personal best|record|improv|better than|on track|smashed)\\w*", RegexOption.IGNORE_CASE)
private val FLAG = Regex("\\b(dipped|below|low|worse|missed|poor|concern|careful|high stress|too little|short)\\w*", RegexOption.IGNORE_CASE)

/** Reads a chat message for what its author is doing (or just did). */
fun activityOf(message: ChatMessage, streaming: Boolean): BuddyActivity = when {
    message.isError -> BuddyActivity.ERROR
    streaming && message.text.isEmpty() && message.steps.lastOrNull()?.startsWith("Asking ") == true -> BuddyActivity.ASKING
    streaming && message.text.isEmpty() && message.actions.isNotEmpty() -> BuddyActivity.ACTING
    streaming && message.text.isEmpty() && message.steps.size > 1 -> BuddyActivity.READING
    streaming && message.text.isEmpty() -> BuddyActivity.THINKING
    streaming -> BuddyActivity.WRITING
    GOOD.containsMatchIn(message.text) && !FLAG.containsMatchIn(message.text) -> BuddyActivity.CHEERING
    message.actions.isNotEmpty() -> BuddyActivity.DONE
    FLAG.containsMatchIn(message.text) -> BuddyActivity.CONCERNED
    else -> BuddyActivity.REST
}

/** The composer suspends decorative motion in the conversation while a draft has focus. */
internal val LocalBuddyMotion = androidx.compose.runtime.compositionLocalOf { true }

/**
 * A buddy that looks alive: the face and motion for [activity], and when resting, a little fidget
 * every so often (a glance, a wink, a nod, a curious tilt), timed at random per buddy so a list
 * of them never moves in sync. A finished state holds for a moment, then eases back to rest.
 */
@Composable
fun LivelyBuddy(buddy: Buddy?, size: Dp, activity: BuddyActivity, modifier: Modifier = Modifier) {
    if (!LocalBuddyMotion.current || dev.watchtracker.ui.components.rememberReduceMotion()) {
        Atom(modifier = modifier, size = size, color = buddy?.color ?: AtomColor.SKY,
            expression = buddy.restingFace(), appear = false, animated = false)
        return
    }
    var fidget by remember { mutableStateOf<Pair<AtomExpression, AtomMotion>?>(null) }
    var settled by remember(activity) { mutableStateOf(false) }
    LaunchedEffect(activity) {
        // One-off reactions play, then the buddy goes back to being itself.
        if (activity in setOf(BuddyActivity.DONE, BuddyActivity.CHEERING, BuddyActivity.CONCERNED)) {
            delay(4200); settled = true
        }
    }
    val resting = activity == BuddyActivity.REST || settled
    LaunchedEffect(resting, buddy?.id) {
        if (!resting) { fidget = null; return@LaunchedEffect }
        val rnd = Random(buddy?.id.hashCode() xor System.nanoTime().toInt())
        delay(rnd.nextLong(2500, 9000))
        while (true) {
            fidget = listOf(
                AtomExpression.GLANCE to AtomMotion.LOOK_AROUND,
                AtomExpression.WINK to AtomMotion.NOD,
                AtomExpression.CURIOUS to AtomMotion.IDLE,
                AtomExpression.HAPPY to AtomMotion.BOB,
                AtomExpression.SURPRISED to AtomMotion.IDLE,
                AtomExpression.SMUG to AtomMotion.IDLE,
            ).random(rnd)
            delay(rnd.nextLong(1400, 2400))
            fidget = null
            delay(rnd.nextLong(6000, 16000))
        }
    }
    val (expression, motion) = when {
        resting -> fidget ?: faceFor(buddy, BuddyActivity.REST)
        else -> faceFor(buddy, activity)
    }
    Atom(modifier = modifier, size = size, color = buddy?.color ?: AtomColor.SKY, expression = expression, motion = motion, appear = false)
}
