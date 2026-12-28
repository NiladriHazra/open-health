package dev.watchtracker.data.agent

import dev.watchtracker.domain.ATOM_VISUAL_GUIDE
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.data.buddy.BuddyStore
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Buddy
import dev.watchtracker.domain.buddy.GroupGoal
import dev.watchtracker.domain.buddy.Routine
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.Locale
import java.util.UUID

/**
 * The agent harness every buddy runs on, after the OpenAI Agents SDK (an agent is instructions
 * plus tools plus who it can hand work to, driven by a run loop) and AutoGen's SelectorGroupChat
 * (in a group, a selector picks who speaks next toward a shared goal):
 *
 * - [reply] runs one buddy: its persona and focus on top of the shared user context, only the tool
 *   groups it was given, plus harness tools to message another buddy and manage its routines. The
 *   loop runs tools until the model answers, up to [MAX_ROUNDS], reporting every step as an [Event].
 * - [groupTurn] runs a group: the selector picks one to three members, each answers in turn seeing
 *   the others' replies, all working toward the group's [GroupGoal].
 */
class AgentHarness(
    private val ai: AiGatewayClient,
    private val tools: AtomTools,
    private val store: BuddyStore,
    /** Shared context: user data, memory, rules. Rebuilt on every run so it's always current. */
    private val context: () -> String,
    /** What's still unknown about the user; added in one-to-one chats only, so a group doesn't ask three questions at once. */
    private val curiosity: () -> String = { "" },
    private val actionRules: String = "",
) {
    /** One line of a conversation: who said it (a buddy id, or null for the user) and what. */
    data class Turn(val author: String?, val text: String)

    sealed interface Event {
        /** A progress line for the thinking trace. */
        data class Step(val text: String) : Event
        /** Something that changed in the app. */
        data class Action(val text: String) : Event
        /** This buddy messaged another one, and got [answer] back. */
        data class Delegated(val to: Buddy, val question: String, val answer: String) : Event
    }

    suspend fun reply(buddy: Buddy, transcript: List<Turn>, goal: GroupGoal? = null, members: List<Buddy> = emptyList(), depth: Int = 0, visualOnly: Boolean = false, onEvent: (Event) -> Unit): String {
        val others = store.buddies.value.filter { it.id != buddy.id }
        val allowed = replyTools(buddy.allowedTools(), visualOnly,
            canDelegate = goal == null && depth == 0 && others.isNotEmpty())
        val defs = JSONArray()
        for (i in 0 until tools.definitions.length()) {
            val d = tools.definitions.getJSONObject(i)
            if (d.getJSONObject("function").getString("name") in allowed) defs.put(d)
        }
        if ("ask_buddy" in allowed) defs.put(askBuddyTool(others))
        ROUTINE_TOOLS.forEach {
            if (it.getJSONObject("function").getString("name") in allowed) defs.put(it)
        }

        val messages = JSONArray()
        buddy.personality.customPreference().takeIf { it.isNotEmpty() }?.let { preference ->
            messages.put(JSONObject().put("role", "user").put("content", preference))
        }
        transcript.takeLast(30).forEach { t ->
            val mine = t.author == buddy.id
            val who = t.author?.let { store.buddy(it)?.name }
            messages.put(JSONObject().put("role", if (mine) "assistant" else "user").put("content", if (!mine && who != null) "[$who]: ${t.text}" else t.text.ifBlank { " " }))
        }
        val system = buildString {
            append(context())
            if (!visualOnly && actionRules.isNotBlank()) append("\n\n").append(actionRules)
            if (!visualOnly && goal == null) append(curiosity())
            append("\n\nYOU ARE ").append(buddy.name.uppercase(Locale.US)).append(" (").append(buddy.role).append("). ").append(buddy.instructions)
            append("\n").append(buddy.personality.prompt(includeCustom = false))
            append("\nYou focus on: ").append(buddy.focus.joinToString("; ") { "${it.label} (${it.metrics})" }).append('.')
            if (!visualOnly && buddy.id != Buddies.ATOM) append(" Stay in your lane; for anything outside it, say which buddy is better placed or ask them with ask_buddy.")
            if (!visualOnly && buddy.routines.isNotEmpty()) append("\nYour routines: ").append(buddy.routines.joinToString("; ") { "${it.id}: ${it.describe()}, ${it.task}" }).append('.')
            if (goal == null) {
                append("\nFor the phone screen, answer directly in one or two short sentences first. Separate paragraphs with a blank line. Keep simple answers conversational.")
                append(" For several points, use a short list with one point per line and **bold lead-ins**. Use numbered steps for sequences. Reserve ### section headings for longer plans.")
                append(" Keep numbers beside their units and identify the date or period for comparisons. Only use recorded values and distinguish estimates from readings. If data is missing, say so. End with one useful next step or focused question when appropriate.")
            }
            if (goal != null) {
                append("\n\n").append(goal.brief())
                append("\nYou're in a group chat with ").append(members.filter { it.id != buddy.id }.joinToString(", ") { "${it.name} (${it.role})" })
                append(". Messages from teammates start with their name in brackets. Build on what they said, don't repeat it, keep to your part, and stay under 60 words, no headings or long lists. Tie advice back to the goal and its numbers.")
            }
            if (depth == 0 && (goal == null || visualOnly)) append(ATOM_VISUAL_GUIDE)
            if (visualOnly) {
                append("\nThis is a read-only visual request. Use permitted lookups for exact data and draw the requested visual when possible.")
                append(" Never log, change settings or goals, or claim to have changed anything. If asked to do both, explain that changes need a separate message.")
            }
        }
        var answer = ""
        for (round in 0 until MAX_ROUNDS) {
            val step = ai.agentStep(system, messages, defs)
            if (step.toolCalls.isEmpty()) { answer = step.content; break }
            messages.put(step.message)
            for (call in step.toolCalls) {
                val result = when {
                    call.name !in allowed -> """{"ok":false,"error":"Tool unavailable for this reply"}"""
                    call.name == "ask_buddy" -> askBuddy(buddy, call.arguments, depth, onEvent)
                    call.name in routineToolNames -> routine(buddy.id, call.name, call.arguments, onEvent)
                    else -> tools.run(call.name, call.arguments).also { r ->
                        onEvent(Event.Step(r.step)); r.action?.let { onEvent(Event.Action(it)) }
                    }.json
                }
                messages.put(JSONObject().put("role", "tool").put("tool_call_id", call.id).put("content", result))
            }
            if (round == MAX_ROUNDS - 1) answer = step.content
        }
        // Models sometimes copy the transcript's "[Name]:" prefix onto their own reply.
        return answer.trim().replace(Regex("^\\[${Regex.escape(buddy.name)}]:?\\s*", RegexOption.IGNORE_CASE), "").trim()
    }

    /**
     * One group turn: the selector picks who should speak (one to three members, in order), then
     * each replies seeing the user's message and the replies before theirs.
     */
    suspend fun groupTurn(goal: GroupGoal, members: List<Buddy>, transcript: List<Turn>, everyone: Boolean = false, visualOnly: Boolean = false, onEvent: (Event) -> Unit, onReply: suspend (Buddy, String) -> Unit) {
        val speakers = if (everyone || members.size == 1) members.take(4) else select(goal, members, transcript)
        onEvent(Event.Step(if (speakers.size == 1) "${speakers[0].name} is taking this" else speakers.joinToString(", ") { it.name } + " are on it"))
        val running = transcript.toMutableList()
        for (b in speakers) {
            val text = reply(b, running, goal, members, visualOnly = visualOnly) { onEvent(it) }
            if (text.isNotBlank()) {
                onReply(b, text)
                running += Turn(b.id, text)
            }
        }
    }

    private suspend fun select(goal: GroupGoal, members: List<Buddy>, transcript: List<Turn>): List<Buddy> {
        val recent = transcript.takeLast(8).joinToString("\n") { t -> (t.author?.let { store.buddy(it)?.name } ?: "USER") + ": " + t.text.take(400) }
        val prompt = buildString {
            append(goal.brief()).append("\n\nMEMBERS:\n")
            members.forEach { append("- ").append(it.id).append(": ").append(it.name).append(", ").append(it.role).append(". Focus: ").append(it.focus.joinToString { f -> f.label }).append('\n') }
            append("\nRECENT:\n").append(recent)
            append("\n\nPick who should reply to the latest message, in speaking order: the member whose focus fits best first, then at most two others only if each adds something distinct. Ids only.")
        }
        val json = runCatching { ai.generateJson("You route messages in a team of health coaches. Output only JSON.", prompt, "speakers", SELECTOR_SCHEMA) }.getOrDefault("")
        val ids = Buddies.parseSpeakers(json, members.map { it.id })
        return ids.mapNotNull { id -> members.firstOrNull { it.id == id } }
    }

    private suspend fun askBuddy(caller: Buddy, arguments: String, depth: Int, onEvent: (Event) -> Unit): String {
        val a = runCatching { JSONObject(arguments) }.getOrDefault(JSONObject())
        val target = store.buddy(a.optString("buddy_id")) ?: return """{"ok":false,"error":"No buddy with that id"}"""
        val question = a.optString("message")
        onEvent(Event.Step("Asking ${target.name}"))
        val answer = reply(target, listOf(Turn(null, "Message from ${caller.name}: $question")), depth = depth + 1) { e -> if (e !is Event.Step) onEvent(e) }
        onEvent(Event.Delegated(target, question, answer))
        return JSONObject().put("ok", true).put("from", target.name).put("reply", answer).toString()
    }

    private fun routine(buddyId: String, name: String, arguments: String, onEvent: (Event) -> Unit): String = runCatching {
        val a = runCatching { JSONObject(arguments) }.getOrDefault(JSONObject())
        val b = store.buddy(buddyId) ?: error("No buddy")
        when (name) {
            "create_routine" -> {
                val time = LocalTime.parse(a.getString("time").take(5))
                val days = a.optJSONArray("days")?.let { d -> (0 until d.length()).map { DayOfWeek.valueOf(d.getString(it).uppercase(Locale.US)) }.toSet() }?.takeIf { it.isNotEmpty() } ?: DayOfWeek.entries.toSet()
                val r = Routine("r_" + UUID.randomUUID().toString().take(8), time, days, a.getString("task"))
                store.saveBuddy(b.copy(routines = b.routines + r))
                onEvent(Event.Step("Setting up a routine"))
                onEvent(Event.Action("Routine: ${r.describe()}, ${r.task.take(60)}"))
                JSONObject().put("ok", true).put("id", r.id).toString()
            }
            "delete_routine" -> {
                val id = a.getString("id")
                val gone = b.routines.firstOrNull { it.id == id } ?: error("No routine with that id")
                store.saveBuddy(b.copy(routines = b.routines - gone))
                onEvent(Event.Action("Removed routine: ${gone.describe()}"))
                JSONObject().put("ok", true).toString()
            }
            else -> JSONObject().put("ok", true).put("routines", JSONArray(b.routines.map { JSONObject().put("id", it.id).put("when", it.describe()).put("task", it.task).put("enabled", it.enabled) })).toString()
        }
    }.getOrElse { JSONObject().put("ok", false).put("error", it.message ?: "Failed").toString() }

    private fun askBuddyTool(others: List<Buddy>) = JSONObject().put("type", "function").put(
        "function",
        JSONObject().put("name", "ask_buddy")
            .put("description", "Message another buddy for their expertise and get their reply. Buddies: " + others.joinToString("; ") { "${it.id} = ${it.name} (${it.role})" })
            .put("parameters", JSONObject().put("type", "object").put("required", JSONArray(listOf("buddy_id", "message")))
                .put("properties", JSONObject()
                    .put("buddy_id", JSONObject().put("type", "string").put("enum", JSONArray(others.map { it.id })))
                    .put("message", JSONObject().put("type", "string").put("description", "What you need from them, with the relevant context")))),
    )

    companion object {
        const val MAX_ROUNDS = 6

        private val SELECTOR_SCHEMA = JSONObject(
            """{"type":"object","additionalProperties":false,"required":["speakers"],"properties":{"speakers":{"type":"array","items":{"type":"string"}}}}""",
        )

        private fun fn(name: String, description: String, properties: JSONObject, vararg required: String) = JSONObject().put("type", "function").put(
            "function",
            JSONObject().put("name", name).put("description", description)
                .put("parameters", JSONObject().put("type", "object").put("properties", properties).put("required", JSONArray(required.toList()))),
        )

        private val ROUTINE_TOOLS = listOf(
            fn(
                "create_routine", "Set up a recurring task you'll run on your own and message the user about (e.g. a morning sleep review, an evening wind-down nudge, a weekly progress check).",
                JSONObject()
                    .put("time", JSONObject().put("type", "string").put("description", "HH:mm 24-hour"))
                    .put("days", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string").put("enum", JSONArray(DayOfWeek.entries.map { it.name.lowercase() }))))
                    .put("task", JSONObject().put("type", "string").put("description", "What to do each time, written as an instruction to yourself")),
                "time", "task",
            ),
            fn("list_routines", "Your recurring tasks.", JSONObject()),
            fn("delete_routine", "Stop one of your recurring tasks.", JSONObject().put("id", JSONObject().put("type", "string")), "id"),
        )
    }
}
