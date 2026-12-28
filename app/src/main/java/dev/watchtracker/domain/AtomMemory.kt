package dev.watchtracker.domain

import dev.watchtracker.data.MemoryFact
import dev.watchtracker.domain.notes.NoteExtraction
import org.json.JSONObject
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToInt

/** What Atom remembers beyond the last 14 days: learned facts, note insights and monthly history. */
object AtomMemory {
    const val MAX_FACTS = 80

    val SCHEMA: JSONObject = JSONObject(
        """
        {"type":"object","additionalProperties":false,
         "properties":{"facts":{"type":"array","items":{"type":"object","additionalProperties":false,
           "properties":{"source":{"type":"integer"},"text":{"type":"string"},"category":{"type":"string","enum":["goal","health","injury","routine","preference","lifestyle","schedule","other"]}},
           "required":["source","text","category"]}}},
         "required":["facts"]}
        """.trimIndent(),
    )

    /** Prompt asking the model to merge new durable facts from an exchange into the memory list. */
    fun updatePrompt(existing: List<MemoryFact>, exchange: String): String = buildString {
        appendLine("You maintain a long-term memory about the user for a health coach.")
        appendLine("Return the FULL updated list of durable facts (max $MAX_FACTS): keep existing ones, update or remove any that the conversation contradicts, add new durable facts.")
        appendLine("Durable = stays true for weeks (goals, injuries, conditions, routines, schedule, preferences, equipment, diet). Skip one-off chatter and anything derived from the metrics themselves.")
        appendLine("Each fact: one short sentence in third person, no dashes.")
        appendLine("For source, copy the numbered ID of the existing fact you kept or reworded. Use -1 only for a new fact.")
        appendLine()
        appendLine("CURRENT MEMORY:")
        val now = System.currentTimeMillis()
        if (existing.none { it.isActive(now) }) appendLine("(empty)")
        existing.forEachIndexed { index, fact ->
            if (fact.isActive(now)) appendLine("$index [${fact.category}] ${fact.text}")
        }
        appendLine()
        appendLine("NEW CONVERSATION:")
        append(exchange)
    }

    fun parse(json: String, now: Long, existing: List<MemoryFact>): List<MemoryFact> {
        val array = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```")).optJSONArray("facts")
            ?: return existing.filter { it.isActive(now) }
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val text = o.optString("text").trim().cleanAi().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            // The model may rewrite words, but only the local editor controls retention.
            val prior = existing.firstOrNull { it.text.trim().cleanAi().equals(text, ignoreCase = true) }
                ?: existing.getOrNull(o.optInt("source", -1))
            if (prior != null && !prior.isActive(now)) return@mapNotNull null
            MemoryFact(text, o.optString("category", "other"), prior?.learnedAt ?: now, prior?.expiresAt)
        }.distinctBy { it.text.lowercase(Locale.US) }.take(MAX_FACTS)
    }

    /** Memory, recent note insights and month-by-month history, ready to append to the coach brief. */
    fun brief(facts: List<MemoryFact>, notes: List<NoteExtraction>, days: List<DayMetrics>): String = buildString {
        val now = System.currentTimeMillis()
        val active = facts.filter { it.isActive(now) }
        if (active.isNotEmpty()) {
            appendLine()
            appendLine("WHAT YOU KNOW ABOUT THE USER (long-term memory, use naturally, don't recite):")
            active.groupBy { it.category }.forEach { (cat, list) -> list.forEach { appendLine("- [$cat] ${it.text}") } }
        }
        val recentNotes = notes.sortedByDescending { it.date }.take(14)
        if (recentNotes.isNotEmpty()) {
            appendLine()
            appendLine("FROM THE USER'S NOTES (confirmed):")
            recentNotes.forEach { n ->
                val f = n.facts
                val bits = buildList {
                    f.mood?.let { add("mood $it/5") }
                    f.energy?.let { add("energy $it/5") }
                    f.stress?.let { add("stress $it/5") }
                    if (f.exercises.isNotEmpty()) add("did " + f.exercises.joinToString { it.summary() })
                    if (f.intake.isNotEmpty()) add("had " + f.intake.joinToString { it.item })
                    if (f.symptoms.isNotEmpty()) add("symptoms " + f.symptoms.joinToString())
                    f.sleepNotes?.let { add("sleep: $it") }
                }
                appendLine("- ${n.date}: ${bits.joinToString("; ").ifEmpty { f.summary }}")
            }
        }
        val months = days.groupBy { YearMonth.from(it.date) }.toSortedMap()
        if (months.size >= 2) {
            appendLine()
            appendLine("LONG-TERM HISTORY (monthly averages: recovery% | strain | sleep h | RHR | HRV | steps):")
            months.forEach { (m, list) ->
                fun avg(pick: (DayMetrics) -> Double?) = list.mapNotNull(pick).takeIf { it.isNotEmpty() }?.average()
                appendLine(
                    "$m: " + listOf(
                        avg { it.recovery?.toDouble() }?.roundToInt()?.toString(),
                        avg { it.strain }?.let { "%.1f".format(Locale.US, it) },
                        avg { d -> d.sleep?.asleep?.toMinutes()?.div(60.0) }?.let { "%.1f".format(Locale.US, it) },
                        avg { it.restingHr?.toDouble() }?.roundToInt()?.toString(),
                        avg { it.hrv }?.roundToInt()?.toString(),
                        avg { it.steps?.toDouble() }?.roundToInt()?.toString(),
                    ).joinToString(" | ") { it ?: "-" },
                )
            }
        }
    }
}
