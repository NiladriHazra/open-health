package dev.watchtracker.domain.notes

import dev.watchtracker.domain.Behavior
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/** One exercise the user wrote about: strength (sets/reps/weight) or cardio (duration/distance). */
data class LoggedExercise(
    val name: String,
    val sets: Int? = null,
    val reps: Int? = null,
    val weightKg: Double? = null,
    val durationMin: Double? = null,
    val distanceKm: Double? = null,
) {
    /** "Bench press 3x8 @ 60kg", "Run 5.2 km in 28 min". */
    fun summary(): String = buildString {
        append(name)
        if (sets != null && reps != null) append(" ${sets}x$reps") else if (reps != null) append(" x$reps")
        weightKg?.let { append(" @ ${fmt(it)}kg") }
        distanceKm?.let { append(" ${fmt(it)} km") }
        durationMin?.let { append(if (distanceKm != null) " in ${fmt(it)} min" else " ${fmt(it)} min") }
    }
}

/** A food, drink or substance mentioned (caffeine and alcohol are tracked for recovery). */
data class LoggedIntake(val item: String, val kind: IntakeKind, val time: String? = null)

enum class IntakeKind { FOOD, CAFFEINE, ALCOHOL, WATER, SUPPLEMENT, OTHER }

/** What a note says, as structured data. Every field is optional: notes rarely mention all of it. */
data class NoteFacts(
    val mood: Int? = null,
    val moodWords: List<String> = emptyList(),
    val energy: Int? = null,
    val stress: Int? = null,
    val habits: Map<Behavior, Boolean> = emptyMap(),
    val exercises: List<LoggedExercise> = emptyList(),
    val intake: List<LoggedIntake> = emptyList(),
    val symptoms: List<String> = emptyList(),
    val sleepNotes: String? = null,
    val summary: String = "",
) {
    val isEmpty: Boolean
        get() = mood == null && energy == null && stress == null && habits.isEmpty() && exercises.isEmpty() &&
            intake.isEmpty() && symptoms.isEmpty() && sleepNotes.isNullOrBlank()
}

/** A single tappable chip under a note; the user confirms, edits or dismisses each one. */
data class FactChip(val id: String, val kind: ChipKind, val label: String)

enum class ChipKind { MOOD, ENERGY, STRESS, HABIT, WORKOUT, INTAKE, SYMPTOM, SLEEP }

/** Confirmed facts from one note, ready for journal, goals and workouts. */
data class NoteExtraction(
    val noteId: String,
    val date: LocalDate,
    val facts: NoteFacts,
    val confirmedAt: Long = System.currentTimeMillis(),
)

object NoteParsing {
    const val SYSTEM_PROMPT = """You read a person's health and fitness journal note and extract only what it actually says.
Rules:
- Never invent facts. If something isn't mentioned, use null or an empty list.
- mood, energy and stress are 1 (very low) to 5 (very high), only when the note clearly implies them.
- habits: set a habit true only if the note says it happened, false only if it says it did not.
- exercises: one entry per exercise; weights in kg (convert lb), distance in km (convert miles), duration in minutes.
- intake: foods, drinks, caffeine, alcohol, water, supplements, with a time if given.
- summary: one short plain sentence. Do not use em dashes."""

    /** Strict JSON Schema for the extraction (OpenAI-compatible structured output). */
    val SCHEMA: JSONObject by lazy {
        val nullableInt = JSONObject().put("type", JSONArray().put("integer").put("null"))
        val nullableNum = JSONObject().put("type", JSONArray().put("number").put("null"))
        val nullableStr = JSONObject().put("type", JSONArray().put("string").put("null"))
        val str = JSONObject().put("type", "string")
        fun obj(props: JSONObject) = JSONObject()
            .put("type", "object")
            .put("additionalProperties", false)
            .put("properties", props)
            .put("required", JSONArray(props.keys().asSequence().toList()))
        fun arr(items: JSONObject) = JSONObject().put("type", "array").put("items", items)
        val habit = obj(
            JSONObject()
                .put("habit", JSONObject().put("type", "string").put("enum", JSONArray(Behavior.entries.map { it.name })))
                .put("happened", JSONObject().put("type", "boolean")),
        )
        val exercise = obj(
            JSONObject().put("name", str).put("sets", nullableInt).put("reps", nullableInt)
                .put("weightKg", nullableNum).put("durationMin", nullableNum).put("distanceKm", nullableNum),
        )
        val intake = obj(
            JSONObject().put("item", str)
                .put("kind", JSONObject().put("type", "string").put("enum", JSONArray(IntakeKind.entries.map { it.name })))
                .put("time", nullableStr),
        )
        obj(
            JSONObject()
                .put("mood", nullableInt)
                .put("moodWords", arr(str))
                .put("energy", nullableInt)
                .put("stress", nullableInt)
                .put("habits", arr(habit))
                .put("exercises", arr(exercise))
                .put("intake", arr(intake))
                .put("symptoms", arr(str))
                .put("sleepNotes", nullableStr)
                .put("summary", str),
        )
    }

    fun prompt(date: LocalDate?, text: String): String =
        "Note${date?.let { " for $it" } ?: ""}:\n\"\"\"\n$text\n\"\"\""

    /** Replaces em and en dashes used as punctuation so text reads cleanly. */
    fun clean(text: String): String = text
        .replace(Regex("\\s*[\u2014]\\s*"), ", ")
        .replace(Regex("\\s+[\u2013]\\s+"), ", ")
        .replace(Regex(",\\s*,"), ",")
        .trim()

    /** Parses the model's JSON, dropping out-of-range or unknown values instead of failing. */
    fun parse(json: String): NoteFacts {
        val o = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
        fun JSONObject.intOrNull(key: String): Int? = if (isNull(key) || !has(key)) null else optInt(key).takeIf { it in 1..5 }
        fun JSONObject.numOrNull(key: String): Double? =
            if (isNull(key) || !has(key)) null else optDouble(key).takeIf { !it.isNaN() && it >= 0 }
        fun JSONObject.strOrNull(key: String): String? =
            if (isNull(key) || !has(key)) null else clean(optString(key)).takeIf { it.isNotBlank() }
        fun strings(key: String) = o.optJSONArray(key)?.let { a ->
            (0 until a.length()).mapNotNull { clean(a.optString(it)).takeIf(String::isNotBlank) }
        }.orEmpty()

        val habits = buildMap {
            val a = o.optJSONArray("habits") ?: JSONArray()
            for (i in 0 until a.length()) {
                val h = a.optJSONObject(i) ?: continue
                val behavior = runCatching { Behavior.valueOf(h.optString("habit")) }.getOrNull() ?: continue
                put(behavior, h.optBoolean("happened"))
            }
        }
        val exercises = (o.optJSONArray("exercises") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { i ->
                val e = a.optJSONObject(i) ?: return@mapNotNull null
                val name = e.strOrNull("name") ?: return@mapNotNull null
                LoggedExercise(
                    name = name.replaceFirstChar { it.titlecase(Locale.US) },
                    sets = if (e.isNull("sets")) null else e.optInt("sets").takeIf { it > 0 },
                    reps = if (e.isNull("reps")) null else e.optInt("reps").takeIf { it > 0 },
                    weightKg = e.numOrNull("weightKg"),
                    durationMin = e.numOrNull("durationMin"),
                    distanceKm = e.numOrNull("distanceKm"),
                )
            }
        }
        val intake = (o.optJSONArray("intake") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { i ->
                val e = a.optJSONObject(i) ?: return@mapNotNull null
                val item = e.strOrNull("item") ?: return@mapNotNull null
                val kind = runCatching { IntakeKind.valueOf(e.optString("kind")) }.getOrDefault(IntakeKind.OTHER)
                LoggedIntake(item, kind, e.strOrNull("time"))
            }
        }
        return NoteFacts(
            mood = o.intOrNull("mood"),
            moodWords = strings("moodWords"),
            energy = o.intOrNull("energy"),
            stress = o.intOrNull("stress"),
            habits = habits,
            exercises = exercises,
            intake = intake,
            symptoms = strings("symptoms"),
            sleepNotes = o.strOrNull("sleepNotes"),
            summary = clean(o.optString("summary")),
        )
    }

    /** Splits facts into chips for the UI. Ids are stable per fact so dismissals stick. */
    fun chips(facts: NoteFacts): List<FactChip> = buildList {
        facts.mood?.let { add(FactChip("mood", ChipKind.MOOD, "Mood $it/5" + facts.moodWords.take(2).joinToString(", ").let { w -> if (w.isEmpty()) "" else " ($w)" })) }
        facts.energy?.let { add(FactChip("energy", ChipKind.ENERGY, "Energy $it/5")) }
        facts.stress?.let { add(FactChip("stress", ChipKind.STRESS, "Stress $it/5")) }
        facts.exercises.forEachIndexed { i, e -> add(FactChip("ex$i", ChipKind.WORKOUT, e.summary())) }
        facts.habits.forEach { (b, yes) -> add(FactChip("h_${b.name}", ChipKind.HABIT, if (yes) b.short else "No ${b.short.lowercase()}")) }
        facts.intake.forEachIndexed { i, x -> add(FactChip("in$i", ChipKind.INTAKE, x.item + (x.time?.let { " at $it" } ?: ""))) }
        facts.symptoms.forEachIndexed { i, s -> add(FactChip("sy$i", ChipKind.SYMPTOM, s.replaceFirstChar { it.titlecase(Locale.US) })) }
        facts.sleepNotes?.let { add(FactChip("sleep", ChipKind.SLEEP, it)) }
    }

    /** Short topic tags for a page's meta row ("Mood", "Workout", "Sleep"), in a stable order. */
    fun tags(facts: NoteFacts): List<String> = buildList {
        if (facts.mood != null || facts.moodWords.isNotEmpty()) add("Mood")
        if (facts.energy != null) add("Energy")
        if (facts.stress != null) add("Stress")
        if (!facts.sleepNotes.isNullOrBlank()) add("Sleep")
        if (facts.exercises.isNotEmpty()) add("Workout")
        if (facts.intake.any { it.kind == IntakeKind.FOOD }) add("Food")
        if (facts.intake.any { it.kind == IntakeKind.CAFFEINE }) add("Caffeine")
        if (facts.intake.any { it.kind == IntakeKind.ALCOHOL }) add("Alcohol")
        if (facts.symptoms.isNotEmpty()) add("Symptoms")
        if (facts.habits.isNotEmpty()) add("Habits")
    }

    /** Facts with the dismissed chips removed. */
    fun without(facts: NoteFacts, dismissed: Set<String>): NoteFacts {
        if (dismissed.isEmpty()) return facts
        return facts.copy(
            mood = facts.mood.takeIf { "mood" !in dismissed },
            moodWords = if ("mood" in dismissed) emptyList() else facts.moodWords,
            energy = facts.energy.takeIf { "energy" !in dismissed },
            stress = facts.stress.takeIf { "stress" !in dismissed },
            exercises = facts.exercises.filterIndexed { i, _ -> "ex$i" !in dismissed },
            habits = facts.habits.filterKeys { "h_${it.name}" !in dismissed },
            intake = facts.intake.filterIndexed { i, _ -> "in$i" !in dismissed },
            symptoms = facts.symptoms.filterIndexed { i, _ -> "sy$i" !in dismissed },
            sleepNotes = facts.sleepNotes.takeIf { "sleep" !in dismissed },
        )
    }

    fun newId(): String = UUID.randomUUID().toString()
}

private fun fmt(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)
