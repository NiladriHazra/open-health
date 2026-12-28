package dev.watchtracker.domain

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/**
 * One structured coach message: what to say, tap-to-reply options, and any goals the coach
 * set or changed. Used for the onboarding interview and the proactive daily check-in.
 */
data class CoachTurn(
    val message: String,
    val quickReplies: List<String>,
    val goals: List<Goal>,
    /** Goal ids the coach decided to retire. */
    val removeGoalIds: List<String>,
    /** True once the interview has gathered enough to set goals. */
    val interviewDone: Boolean,
) {
    companion object {
        val SCHEMA: JSONObject = JSONObject(
            """
            {
              "type": "object",
              "additionalProperties": false,
              "properties": {
                "message": {"type": "string", "description": "What Atom says now. Markdown allowed. Max ~90 words."},
                "quickReplies": {"type": "array", "items": {"type": "string"}, "description": "2-5 short tap-to-send answers (max 4 words each), or empty. Never also list these options in the message."},
                "goals": {
                  "type": "array",
                  "description": "Goals to create or update (full list of changes this turn); empty if none",
                  "items": {
                    "type": "object",
                    "additionalProperties": false,
                    "properties": {
                      "id": {"type": "string", "description": "Existing goal id to update, or empty for a new goal"},
                      "title": {"type": "string", "description": "Short, e.g. 'Sleep 8 hours'"},
                      "metric": {"type": "string", "enum": [${GoalMetric.entries.joinToString { "\"${it.name}\"" }}]},
                      "target": {"type": "number", "description": "Target in the metric's unit; BEDTIME_BY uses minutes after 18:00 (23:00 = 300)"},
                      "why": {"type": "string"}
                    },
                    "required": ["id", "title", "metric", "target", "why"]
                  }
                },
                "removeGoalIds": {"type": "array", "items": {"type": "string"}},
                "interviewDone": {"type": "boolean"}
              },
              "required": ["message", "quickReplies", "goals", "removeGoalIds", "interviewDone"]
            }
            """.trimIndent(),
        )

        const val INTERVIEW_RULES = """
COACH MODE: ONBOARDING INTERVIEW.
You are meeting the user for the first time. Your job is to learn what they want and set 2-4 goals.
- Open warmly in one line, mention one striking thing from their data, then ask ONE question.
- Wrap the 1 to 3 most important words or numbers in each paragraph in **double asterisks**.
- Ask one question per turn, each with 2-5 quickReplies of at most 4 words. Do not repeat the options as a list in the message; the app shows them as buttons. Cover: main goal (e.g. performance, better sleep, less stress, weight, general health), how they train and how often, their usual wake time / schedule constraints, anything limiting (injury, shifts, kids).
- Keep it to about 4 questions. Use their data to make questions specific ("you're averaging 6.6 h sleep — is that by choice?").
- When you know enough: propose goals that are measurable with the metrics enum, ambitious but realistic versus their current numbers, explain briefly, set interviewDone=true, and ask if they want to adjust (quickReplies like "Looks good", "Make it easier", "Make it harder").
- If they ask to adjust later, return the updated goals with the same ids."""

        const val CHECKIN_RULES = """
COACH MODE: PROACTIVE DAILY CHECK-IN.
Start the conversation yourself. In under 80 words: greet by time of day, give today's single most important insight from their data, report progress on their goals (quote numbers), and recommend one concrete action. End with a question. Offer 2-4 quickReplies (e.g. "Plan my workout", "Why is recovery low?", "Adjust my goals"). Only change goals if the data clearly shows a goal is unrealistic or already mastered, and say why."""

        /**
         * The app shows quick replies as buttons, so the message must not list them too: bullet
         * lines that are just a reply go, and a sentence that names two or more replies is cut
         * back to its question ("What matters most: sleep, energy or weight?" -> "What matters most?").
         */
        fun withoutListedReplies(message: String, replies: List<String>): String {
            if (replies.isEmpty()) return message
            val keys = replies.map { it.lowercase().trim().trimEnd('.', '?', '!') }.filter { it.length >= 3 }
            fun bare(line: String) = line.trim().removePrefix("- ").removePrefix("* ").removePrefix("• ").replace("**", "").trim().trimEnd('.', '?', '!').lowercase()
            return message.lines()
                .filterNot { line -> bare(line).let { b -> b.isNotEmpty() && keys.any { it == b } } }
                .joinToString("\n") { line ->
                    val lower = line.lowercase()
                    val hits = keys.mapNotNull { k -> lower.indexOf(k).takeIf { it >= 0 } }
                    if (hits.size < 2) return@joinToString line
                    val cut = hits.min()
                    val head = line.substring(0, cut).trimEnd().trimEnd(':', ',', '-', '(', ' ').trimEnd()
                    if (head.isBlank()) "" else head.removeSuffix(" like").removeSuffix(" such as").removeSuffix(" e.g.") + if (line.trimEnd().endsWith("?")) "?" else "."
                }
                .replace(Regex("\n{3,}"), "\n\n").trim()
        }

        fun parse(json: String, today: LocalDate, existing: List<Goal>): CoachTurn {
            val o = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
            fun strings(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf(String::isNotEmpty) } }.orEmpty()
            val goals = (o.optJSONArray("goals") ?: JSONArray()).let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val g = a.optJSONObject(i) ?: return@mapNotNull null
                    val metric = GoalMetric.parse(g.optString("metric")) ?: return@mapNotNull null
                    val target = g.optDouble("target", Double.NaN).takeIf { !it.isNaN() && it >= 0 } ?: return@mapNotNull null
                    val id = g.optString("id").takeIf { id -> existing.any { it.id == id } } ?: UUID.randomUUID().toString()
                    Goal(id, g.optString("title").ifBlank { metric.label }, metric, target, g.optString("why"), existing.firstOrNull { it.id == id }?.createdOn ?: today)
                }
            }
            val replies = strings("quickReplies").take(5)
            return CoachTurn(
                message = withoutListedReplies(o.optString("message").trim(), replies),
                quickReplies = replies,
                goals = goals,
                removeGoalIds = strings("removeGoalIds"),
                interviewDone = o.optBoolean("interviewDone"),
            )
        }
    }
}
