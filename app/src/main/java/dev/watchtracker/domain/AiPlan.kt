package dev.watchtracker.domain

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime

/**
 * The coach's decisions for one day, produced by the AI from the user's data. When present it
 * replaces the app's fallback heuristics (strain target, bedtime) and adds written insights.
 */
data class AiPlan(
    val headline: String,
    val strainTarget: ClosedFloatingPointRange<Double>?,
    val strainWhy: String?,
    /** Two or three short "label: value" facts behind the strain target. */
    val strainReasons: List<Pair<String, String>> = emptyList(),
    val bedtime: LocalTime?,
    val wakeTime: LocalTime?,
    val sleepWhy: String?,
    val sleepReasons: List<Pair<String, String>> = emptyList(),
    val recoveryInsight: String?,
    val strainInsight: String?,
    val sleepInsight: String?,
    val stressInsight: String?,
    val focus: List<String>,
    val healthFlags: List<String>,
) {
    fun toJson(): String = JSONObject()
        .put("headline", headline)
        .apply {
            fun rs(list: List<Pair<String, String>>) = org.json.JSONArray().apply { list.forEach { (l, v) -> put(JSONObject().put("label", l).put("value", v)) } }
            strainTarget?.let { put("strainTarget", JSONObject().put("min", it.start).put("max", it.endInclusive).put("why", strainWhy).put("reasons", rs(strainReasons))) }
            if (bedtime != null || wakeTime != null) {
                put("sleepPlan", JSONObject().put("bedtime", bedtime?.toString()).put("wakeTime", wakeTime?.toString()).put("why", sleepWhy).put("reasons", rs(sleepReasons)))
            }
            put("recoveryInsight", recoveryInsight)
            put("strainInsight", strainInsight)
            put("sleepInsight", sleepInsight)
            put("stressInsight", stressInsight)
            put("focus", JSONArray(focus))
            put("healthFlags", JSONArray(healthFlags))
        }
        .toString()

    companion object {
        const val PROMPT =
            "Analyse my data and decide today's plan. Keep every 'why' under 10 words and give 2-3 short reasons (label of 1-2 words + value of at most 3 words, mostly numbers) instead of long sentences. Choose my optimal strain range for today from my recovery, " +
                "recent load and sleep debt; choose tonight's bedtime and wake time from my sleep need, debt and usual " +
                "schedule; write one short, specific insight (max 2 sentences, quote my numbers) for recovery, strain, " +
                "sleep and stress; list 3 concrete focus actions for today; list health flags only if something " +
                "genuinely needs attention (otherwise an empty list)."

        /** Strict JSON Schema for the daily plan (OpenAI-compatible structured output). */
        val SCHEMA: JSONObject = JSONObject("""
            {
              "type": "object",
              "additionalProperties": false,
              "properties": {
                "headline": {"type": "string", "description": "One-sentence summary of today, under 14 words"},
                "strainTarget": {
                  "type": "object",
                  "additionalProperties": false,
                  "properties": {
                    "min": {"type": "number", "description": "0-21"},
                    "max": {"type": "number", "description": "0-21, >= min"},
                    "why": {"type": "string", "description": "Max 10 words"},
                    "reasons": {"type": "array", "description": "2-3 key facts", "items": {"type": "object", "additionalProperties": false, "properties": {"label": {"type": "string"}, "value": {"type": "string"}}, "required": ["label", "value"]}}
                  },
                  "required": ["min", "max", "why", "reasons"]
                },
                "sleepPlan": {
                  "type": "object",
                  "additionalProperties": false,
                  "properties": {
                    "bedtime": {"type": "string", "description": "24h HH:mm"},
                    "wakeTime": {"type": "string", "description": "24h HH:mm"},
                    "why": {"type": "string", "description": "Max 10 words"},
                    "reasons": {"type": "array", "description": "2-3 key facts", "items": {"type": "object", "additionalProperties": false, "properties": {"label": {"type": "string"}, "value": {"type": "string"}}, "required": ["label", "value"]}}
                  },
                  "required": ["bedtime", "wakeTime", "why", "reasons"]
                },
                "recoveryInsight": {"type": "string"},
                "strainInsight": {"type": "string"},
                "sleepInsight": {"type": "string"},
                "stressInsight": {"type": "string"},
                "focus": {"type": "array", "items": {"type": "string"}},
                "healthFlags": {"type": "array", "items": {"type": "string"}}
              },
              "required": ["headline", "strainTarget", "sleepPlan", "recoveryInsight", "strainInsight", "sleepInsight", "stressInsight", "focus", "healthFlags"]
            }
        """.trimIndent())

        /** Parses the model's JSON, tolerating missing or out-of-range fields. */
        /** True when the model echoed the request back instead of answering it. */
        fun echoesPrompt(plan: AiPlan): Boolean {
            val h = plan.headline.lowercase()
            return h.startsWith("analyse my data") || "decide today's plan" in h || "keep every 'why'" in h || plan.headline.length > 160
        }

        fun parse(json: String): AiPlan {
            val o = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
            // Models sometimes fill a field with a placeholder word instead of leaving it out.
            val placeholders = setOf("null", "none", "n/a", "na", "-", "unknown", "no data", "nothing")
            fun JSONObject.text(key: String) = optString(key).trim().takeIf { it.isNotBlank() && it.lowercase().trimEnd('.') !in placeholders }?.cleanAi()
            fun JSONObject.time(key: String) = text(key)?.let { runCatching { LocalTime.parse(it.padStart(5, '0')) }.getOrNull() }
            fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank)?.cleanAi() } }.orEmpty()

            val strain = o.optJSONObject("strainTarget")
            val range = strain?.let {
                val min = it.optDouble("min", Double.NaN)
                val max = it.optDouble("max", Double.NaN)
                if (min.isNaN() || max.isNaN()) null else min.coerceIn(0.0, 21.0)..max.coerceIn(min.coerceIn(0.0, 21.0), 21.0)
            }
            val sleep = o.optJSONObject("sleepPlan")
            fun reasons(obj: JSONObject?) = obj?.optJSONArray("reasons")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val r = a.optJSONObject(i) ?: return@mapNotNull null
                    val label = r.text("label") ?: return@mapNotNull null
                    val value = r.text("value") ?: return@mapNotNull null
                    label to value
                }.take(3)
            }.orEmpty()
            return AiPlan(
                headline = o.text("headline") ?: "",
                strainTarget = range,
                strainWhy = strain?.text("why"),
                strainReasons = reasons(strain),
                bedtime = sleep?.time("bedtime"),
                wakeTime = sleep?.time("wakeTime"),
                sleepWhy = sleep?.text("why"),
                sleepReasons = reasons(sleep),
                recoveryInsight = o.text("recoveryInsight"),
                strainInsight = o.text("strainInsight"),
                sleepInsight = o.text("sleepInsight"),
                stressInsight = o.text("stressInsight"),
                focus = list("focus"),
                healthFlags = list("healthFlags"),
            )
        }
    }
}
