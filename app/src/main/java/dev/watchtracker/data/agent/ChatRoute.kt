package dev.watchtracker.data.agent

internal enum class ChatRoute { INTERVIEW, AGENT, VISUAL }

private val visuals = Regex(
    """\b(?:draw|drawing|sketch(?:es)?|plots?|graphs?|charts?|diagrams?|visuali[sz](?:e|ations?)|illustrate|infographics?)\b""",
    RegexOption.IGNORE_CASE,
)
private val goals = listOf("goal", "target", "easier", "harder", "looks good")
private val mealReview = Regex("""\b(?:review|estimate|check)\b.*\b(?:meal|food|macros?|calories?|portions?)\b""", RegexOption.IGNORE_CASE)
private val actions = Regex(
    """\b(?:had|ate|eaten|eating|drank|drink|drinking|log|add|remove|delete|undo|took|taken|skipped|coffee|tea|water|beer|wine|alcohol|breakfast|lunch|dinner|snack|sick|injured|alarm|bedtime|weigh|weight|height|remember|forget|medicine|pill|tablet|journal|open|show me)\b""",
    RegexOption.IGNORE_CASE,
)

/** A visual request can mention measurements, meals or targets without reporting a new event. */
internal fun chatRoute(text: String, interviewDone: Boolean, atom: Boolean): ChatRoute = when {
    visuals.containsMatchIn(text) -> ChatRoute.VISUAL
    !atom || actions.containsMatchIn(text) || mealReview.containsMatchIn(text) -> ChatRoute.AGENT
    !interviewDone || goals.any { text.contains(it, ignoreCase = true) } -> ChatRoute.INTERVIEW
    else -> ChatRoute.AGENT
}

private val visualReads = setOf("get_metrics", "list_food", "list_intake", "list_medicines")
internal val routineToolNames = setOf("create_routine", "list_routines", "delete_routine")

/** Used for both the advertised definitions and execution, even if the model invents a call. */
internal fun replyTools(enabled: Set<String>, visualOnly: Boolean, canDelegate: Boolean): Set<String> {
    if (visualOnly) return enabled.intersect(visualReads)
    val allowed = enabled + routineToolNames
    return if (canDelegate) allowed + "ask_buddy" else allowed
}
