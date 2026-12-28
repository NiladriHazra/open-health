package dev.watchtracker.domain.workout

import dev.watchtracker.data.AiGatewayClient
import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/** A session Atom planned, before it's started or saved. */
data class PlannedExercise(val exerciseId: String, val sets: Int, val reps: Int, val restSec: Int, val cue: String)

data class WorkoutPlan(val name: String, val summary: String, val exercises: List<PlannedExercise>) {
    fun permits(excluded: Set<String>) = exercises.isNotEmpty() && exercises.none { it.exerciseId in excluded }

    val totalSets: Int get() = exercises.sumOf { it.sets }

    fun asRoutine(): List<RoutineExercise> = exercises.map { RoutineExercise(it.exerciseId, it.sets, it.reps, it.restSec) }
}

/** Ready-made splits offered as chips; anything else can be typed. */
enum class TrainingSplit(val label: String, val ask: String) {
    PUSH("Push", "push day: chest, shoulders, triceps"),
    PULL("Pull", "pull day: back, rear delts, biceps"),
    LEGS("Legs", "leg day: quads, hamstrings, glutes, calves"),
    CHEST_SHOULDERS("Chest & shoulders", "chest and shoulders"),
    BACK_BICEPS("Back & biceps", "back and biceps"),
    UPPER("Upper", "upper body"),
    LOWER("Lower", "lower body"),
    FULL("Full body", "full body"),
}

/**
 * A sensible session for a split built on the phone in an instant, from the library alone. Used
 * when Atom can't be reached, so tapping a split always gives the user something to train.
 */
object QuickPlans {
    private val ORDER: Map<TrainingSplit, List<Muscle>> = mapOf(
        TrainingSplit.PUSH to listOf(Muscle.CHEST, Muscle.FRONT_DELTS, Muscle.CHEST, Muscle.SIDE_DELTS, Muscle.TRICEPS, Muscle.TRICEPS, Muscle.CHEST),
        TrainingSplit.PULL to listOf(Muscle.LATS, Muscle.UPPER_BACK, Muscle.LATS, Muscle.REAR_DELTS, Muscle.BICEPS, Muscle.BICEPS, Muscle.TRAPS),
        TrainingSplit.LEGS to listOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.CALVES, Muscle.ABS),
        TrainingSplit.CHEST_SHOULDERS to listOf(Muscle.CHEST, Muscle.FRONT_DELTS, Muscle.CHEST, Muscle.SIDE_DELTS, Muscle.CHEST, Muscle.REAR_DELTS, Muscle.SIDE_DELTS),
        TrainingSplit.BACK_BICEPS to listOf(Muscle.LATS, Muscle.UPPER_BACK, Muscle.LATS, Muscle.BICEPS, Muscle.UPPER_BACK, Muscle.BICEPS, Muscle.FOREARMS),
        TrainingSplit.UPPER to listOf(Muscle.CHEST, Muscle.UPPER_BACK, Muscle.FRONT_DELTS, Muscle.LATS, Muscle.TRICEPS, Muscle.BICEPS, Muscle.SIDE_DELTS),
        TrainingSplit.LOWER to listOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.QUADS, Muscle.CALVES, Muscle.ABS, Muscle.ADDUCTORS),
        TrainingSplit.FULL to listOf(Muscle.QUADS, Muscle.CHEST, Muscle.UPPER_BACK, Muscle.HAMSTRINGS, Muscle.FRONT_DELTS, Muscle.ABS, Muscle.BICEPS),
    )

    fun forRequest(request: String): TrainingSplit? = TrainingSplit.entries.firstOrNull { it.ask == request }

    fun build(split: TrainingSplit, minutes: Int, recovery: Int?, excluded: Set<String> = emptySet()): WorkoutPlan {
        val count = when { minutes <= 30 -> 4; minutes <= 45 -> 5; minutes <= 60 -> 6; else -> 7 }
        val easy = recovery != null && recovery < 34
        val used = mutableSetOf<String>()
        val picks = ORDER.getValue(split).take(count).mapIndexedNotNull { i, muscle ->
            val pool = ExerciseLibrary.builtIns.filter { it.primary == muscle && it.id !in excluded && it.id !in used && it.pattern != Pattern.CONDITIONING }
            // Compounds first in the session, isolation work after.
            val ex = (if (i < 2) pool.firstOrNull { it.pattern == Pattern.COMPOUND } else pool.firstOrNull { it.pattern == Pattern.ISOLATION })
                ?: pool.firstOrNull() ?: return@mapIndexedNotNull null
            used += ex.id
            val compound = ex.pattern == Pattern.COMPOUND
            PlannedExercise(
                exerciseId = ex.id,
                sets = if (easy) 2 else if (i == 0) 4 else 3,
                reps = if (compound) 8 else 12,
                restSec = if (compound) 120 else 75,
                cue = "",
            )
        }
        val muscles = picks.mapNotNull { ExerciseLibrary.findBuiltIn(it.exerciseId)?.primary?.label?.lowercase() }.distinct().take(3).joinToString(", ")
        return WorkoutPlan(
            "${split.label} session",
            "Hits $muscles with compound lifts first and isolation work after." + if (easy) " Volume is trimmed for your low recovery." else "",
            picks,
        )
    }
}

/**
 * Atom designs a gym session from the app's exercise library, sized to today's recovery and
 * shaped by what was trained recently, so every exercise can be logged set by set.
 */
class WorkoutPlanner(private val ai: AiGatewayClient) {
    suspend fun plan(request: String, recovery: Int?, minutes: Int, history: List<StrengthSession>, now: Instant = Instant.now(),
                     excluded: Set<String> = emptySet()): WorkoutPlan {
        val catalogue = ExerciseLibrary.builtIns.filterNot { it.id in excluded }.joinToString("\n") { "${it.id} | ${it.name} | ${it.primary.label} | ${it.equipment.label}" }
        val recent = history.filter { Duration.between(it.start, now).toDays() <= 7 }
            .joinToString("\n") { s ->
                val names = s.sets.map { it.exerciseId }.distinct().mapNotNull { ExerciseLibrary.findBuiltIn(it)?.name }
                "${Duration.between(s.start, now).toDays()} days ago: ${s.name} (${names.joinToString(", ")})"
            }.ifBlank { "none logged" }
        val prompt = """
            Plan today's gym session: $request.
            Time available: about $minutes minutes.
            Recovery today: ${recovery?.let { "$it%" } ?: "unknown"} (lower recovery means fewer hard sets).
            Training in the last 7 days:
            $recent

            Choose 4 to 7 exercises ONLY from this catalogue, using the exact id (first column):
            $catalogue
        """.trimIndent()
        val json = ai.generateJsonWithImage(SYSTEM, prompt, null, "workout", SCHEMA)
        return parse(json).also { require(it.permits(excluded)) }
    }

    internal fun parse(json: String): WorkoutPlan {
        val o = JSONObject(json.trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
        val list = o.optJSONArray("exercises")
        val exercises = (0 until (list?.length() ?: 0)).mapNotNull { i ->
            val e = list!!.optJSONObject(i) ?: return@mapNotNull null
            val id = resolve(e.optString("exerciseId")) ?: return@mapNotNull null
            PlannedExercise(
                exerciseId = id,
                sets = e.optInt("sets", 3).coerceIn(1, 6),
                reps = e.optInt("reps", 10).coerceIn(1, 30),
                restSec = e.optInt("restSec", 90).coerceIn(30, 300),
                cue = e.optString("cue"),
            )
        }.distinctBy { it.exerciseId }
        return WorkoutPlan(o.optString("name").ifBlank { "Workout" }, o.optString("summary"), exercises)
    }

    /** The model's id if it exists, otherwise the closest library name. */
    private fun resolve(raw: String): String? {
        ExerciseLibrary.findBuiltIn(raw)?.let { return it.id }
        val key = raw.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
        return ExerciseLibrary.builtIns.firstOrNull { it.name.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim() == key }?.id
            ?: ExerciseLibrary.builtIns.firstOrNull { key.isNotBlank() && it.id.contains(key.replace(' ', '_')) }?.id
    }

    private companion object {
        const val SYSTEM = "You are Atom, an expert strength coach. Build safe, effective sessions: compound lifts first, then accessories, " +
            "sensible rest (compounds 120 to 180 s, isolation 60 to 90 s), 2 to 4 working sets each. Keep cues to one short line about form. " +
            "Name the session in 2 to 4 words. Never use em dashes."

        val SCHEMA: JSONObject = JSONObject(
            """
            {
              "type": "object",
              "properties": {
                "name": {"type": "string"},
                "summary": {"type": "string", "description": "Two short sentences: what it hits (name the muscles) and why it suits today"},
                "exercises": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "exerciseId": {"type": "string"},
                      "sets": {"type": "integer"},
                      "reps": {"type": "integer"},
                      "restSec": {"type": "integer"},
                      "cue": {"type": "string"}
                    },
                    "required": ["exerciseId", "sets", "reps", "restSec", "cue"],
                    "additionalProperties": false
                  }
                }
              },
              "required": ["name", "summary", "exercises"],
              "additionalProperties": false
            }
            """.trimIndent(),
        )
    }
}
