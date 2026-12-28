package dev.watchtracker.domain

import org.json.JSONObject

/**
 * Atom's weekly report, structured so it reads as highlights rather than a paragraph: a one-line
 * headline, a handful of tagged points each with its number, and one thing to do next week.
 * Key words inside the text are wrapped in `**` so the UI can colour them.
 */
data class WeeklyBrief(
    val headline: String,
    val trend: Trend,
    val points: List<Point>,
    val focus: String,
) {
    enum class Trend(val label: String) { BETTER("Better week"), STEADY("Steady week"), HARDER("Harder week") }

    enum class Kind(val label: String) { WIN("Win"), WATCH("Watch"), SLEEP("Sleep"), TRAINING("Training"), HEART("Heart"), FOOD("Food") }

    data class Point(val kind: Kind, val title: String, val value: String, val detail: String)

    companion object {
        const val SYSTEM_SUFFIX = "\n\nYou are writing a weekly report card. Be specific and brief. Use the real numbers from USER DATA, " +
            "never invent data, and skip anything with no data. Wrap the one or two most important words or numbers in each " +
            "sentence in **double asterisks**. No em dashes, no quotation marks, no filler, and never placeholder or test text."

        fun prompt(end: java.time.LocalDate) =
            "Write my weekly report for the 7 days ending $end, compared with the week before. " +
                "headline: one sentence, max 14 words, the single most important takeaway. " +
                "trend: better, steady or harder vs last week. " +
                "points: 3 to 5 of the most important changes only, each about a different topic, never the same point twice. Each has a kind (sleep for sleep, heart for heart rate, HRV or oxygen, training for workouts, strain or steps, food for eating, win for clear progress, watch for anything else to fix such as missed medicines or missing data), a title of max 3 short words, " +
                "value: the key number with unit or change, max 12 characters (like +8%, 6h 40m, 52 bpm), and detail: one sentence, max 12 words, saying why it matters. " +
                "focus: one concrete action for next week, max 12 words."

        val SCHEMA: JSONObject = JSONObject(
            """
            {"type":"object","properties":{
              "headline":{"type":"string"},
              "trend":{"type":"string","enum":["better","steady","harder"]},
              "points":{"type":"array","items":{"type":"object","properties":{
                "kind":{"type":"string","enum":["win","watch","sleep","training","heart","food"]},
                "title":{"type":"string"},
                "value":{"type":"string"},
                "detail":{"type":"string"}},
                "required":["kind","title","value","detail"],"additionalProperties":false}},
              "focus":{"type":"string"}},
             "required":["headline","trend","points","focus"],"additionalProperties":false}
            """.trimIndent(),
        )

        /**
         * Parses the model's JSON; null when it isn't a usable brief (an old plain-text cache, or
         * a headline that is placeholder junk such as "Test headline", so the report is rewritten).
         * Junk in a point or the focus only blanks that field.
         */
        /** True when the model repeated a highlight, so a saved report is worth writing again. */
        fun repeats(json: String): Boolean = runCatching {
            val arr = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()).optJSONArray("points") ?: return false
            val titles = (0 until arr.length()).map { arr.optJSONObject(it)?.optString("title").orEmpty().lowercase().replace(Regex("[^a-z0-9]"), "") }
            titles.size != titles.toSet().size
        }.getOrDefault(false)

        fun parse(json: String): WeeklyBrief? = runCatching {
            val o = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
            val arr = o.optJSONArray("points")
            val points = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                val p = arr!!.optJSONObject(i) ?: return@mapNotNull null
                val title = p.optString("title").clean().takeUnless { it.isBlank() || isJunk(it) } ?: return@mapNotNull null
                Point(
                    kind = Kind.entries.firstOrNull { it.name.equals(p.optString("kind"), true) } ?: Kind.WIN,
                    title = title,
                    value = p.optString("value").clean().takeUnless { it.isPlaceholder() || isJunk(it) }.orEmpty(),
                    detail = p.optString("detail").clean().takeUnless { isJunk(it) }.orEmpty(),
                )
            }
            val headline = o.optString("headline").clean()
            if (isJunk(headline)) return null
            if (headline.isBlank() && points.isEmpty()) return null
            WeeklyBrief(
                headline = headline,
                trend = Trend.entries.firstOrNull { it.name.equals(o.optString("trend"), true) } ?: Trend.STEADY,
                // The same highlight twice says nothing new: keep the first of each title.
                points = points.distinctBy { it.title.lowercase().replace(Regex("[^a-z0-9]"), "") }.take(5),
                focus = o.optString("focus").clean().takeUnless { isJunk(it) }.orEmpty(),
            )
        }.getOrNull()

        /**
         * What a highlight is about, read the way a person would: its title first (the model's
         * kind can be off, and the detail often mentions a second metric), then its kind, then the
         * unit of its number, then the detail. Null when it isn't about a daily metric.
         */
        fun metricOf(p: Point): Metric? {
            fun keywords(text: String): Metric? {
                val t = text.lowercase()
                fun has(vararg w: String) = w.any { it in t }
                return when {
                    has("sleep", "bedtime", "asleep", "nap") -> Metric.SLEEP
                    has("hrv", "variability") -> Metric.HRV
                    has("resting", "rhr", "heart", "pulse", "bpm") -> Metric.RESTING_HR
                    has("recover") -> Metric.RECOVERY
                    has("step", "walk") -> Metric.STEPS
                    has("stress", "calm") -> Metric.STRESS
                    has("calorie", "kcal", "energy burn") -> Metric.CALORIES
                    has("strain", "workout", "training", "cardio", "session", "exercise", "load", "run", "gym") -> Metric.STRAIN
                    else -> null
                }
            }
            keywords(p.title)?.let { return it }
            when (p.kind) {
                Kind.SLEEP -> return Metric.SLEEP
                Kind.HEART -> return if ("hrv" in p.detail.lowercase()) Metric.HRV else Metric.RESTING_HR
                Kind.TRAINING -> return Metric.STRAIN
                else -> Unit
            }
            val v = p.value.lowercase()
            when {
                "bpm" in v -> return Metric.RESTING_HR
                Regex("""\d\s*ms\b""").containsMatchIn(v) -> return Metric.HRV
                "kcal" in v -> return Metric.CALORIES
                Regex("""\d\s*h\b|\d\s*h\s*\d""").containsMatchIn(v) -> return Metric.SLEEP
            }
            if (p.kind == Kind.FOOD) return null
            return keywords(p.detail)
        }

        /** Words that only ever show up in placeholder or test output, never in a real report. */
        private val HARD_JUNK = Regex("""\b(lorem|ipsum|placeholder|todo|tbd|dummy|foobar|asdf|xxx+)\b""", RegexOption.IGNORE_CASE)

        /**
         * Filler a test string is made of: the schema's own field names, "test", "string",
         * "example" and the like. Text made only of these (e.g. "Test focus string", "headline",
         * "Example detail here") is junk; a real sentence always has other words.
         */
        private val FILLER = setOf(
            "test", "tests", "testing", "string", "strings", "example", "examples", "sample", "text", "dummy", "foo", "bar", "baz",
            "value", "values", "headline", "trend", "points", "point", "kind", "title", "detail", "details", "focus", "field", "fields",
            "required", "type", "object", "array", "enum", "item", "items", "data", "here", "goes", "insert", "your", "my", "the", "a",
            "an", "of", "this", "that", "is", "for", "some", "null", "none", "na",
        )

        /** True for placeholder or test text the model sometimes returns instead of a real line. */
        internal fun isJunk(text: String): Boolean {
            val t = text.replace("**", "").trim()
            if (t.isEmpty()) return false
            if (HARD_JUNK.containsMatchIn(t)) return true
            val words = t.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            return words.isNotEmpty() && words.all { it in FILLER }
        }

        private fun String.clean() = trim().replace("—", ", ").replace("\"", "")
        private fun String.isPlaceholder() = lowercase().trim() in setOf("", "n/a", "na", "none", "null", "-", "unknown", "no data")
    }

    /** The metric a highlight is about, so its sheet charts the right thing. */
    enum class Metric { SLEEP, RECOVERY, HRV, RESTING_HR, STEPS, STRESS, CALORIES, STRAIN }
}
