package dev.watchtracker.domain.workout

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.round

enum class SetType(val label: String, val mark: String, val working: Boolean = true) {
    NORMAL("Normal", ""), WARM_UP("Warm-up", "W", false), COOL_DOWN("Cool-down", "C", false),
    FAILURE("Failure", "F"), DROP("Dropset", "D");

    companion object {
        fun parse(name: String?, warmup: Boolean = false): SetType =
            entries.firstOrNull { it.name == name } ?: if (warmup) WARM_UP else NORMAL
    }
}

data class SetTarget(val weightKg: Double, val reps: Int, val type: SetType = SetType.NORMAL, val restSec: Int? = null)

/** Added load is optional for bodyweight exercises. Timed holds store seconds in [LoggedSet.reps]. */
data class LoggedSet(
    val exerciseId: String,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
    val rpe: Double? = null,
    val warmup: Boolean = false,
    val done: Boolean = true,
    val supersetId: Int? = null,
    val position: Int? = null,
    val type: SetType = if (warmup) SetType.WARM_UP else SetType.NORMAL,
    /** Seconds the rest timer actually ran. Absent if no timer ran or an older session. */
    val timedRestSec: Int? = null,
)

data class StrengthSession(
    val id: Long,
    val name: String,
    val start: Instant,
    val end: Instant?,
    val routineId: Long?,
    val sets: List<LoggedSet>,
    val notes: String = "",
    /** Includes rest intervals, excludes explicit pauses. Older workouts lack pause data. */
    val activeMs: Long? = null,
    val effort: Int? = null,
) {
    val totalDuration: Duration? get() = end?.let { Duration.between(start, it).coerceAtLeast(Duration.ZERO) }
    val activeDuration: Duration? get() = totalDuration?.let { total ->
        activeMs?.let { Duration.ofMillis(it.coerceIn(0L, total.toMillis())) } ?: total
    }

    /** Working sets that were actually completed. */
    val workSets: List<LoggedSet> get() = sets.filter { it.done && it.type.working }
    val exerciseIds: List<String> get() = sets.map { it.exerciseId }.distinct()
    val volumeKg: Double get() = workSets.sumOf { it.volumeKg }
}

/** Time under load is not a count of repetitions. */
internal val LoggedSet.volumeKg: Double
    get() = if (ExerciseLibrary.find(exerciseId)?.measure == Measure.SECONDS) 0.0 else weightKg * reps

/** One exercise in a routine; [weightKg] is the starting weight (0 = let history decide). */
data class RoutineExercise(val exerciseId: String, val sets: Int, val reps: Int, val restSec: Int = 90, val weightKg: Double = 0.0, val supersetId: Int? = null,
    val targets: List<SetTarget> = emptyList(),
) {
    fun target(index: Int) = targets.getOrNull(index) ?: SetTarget(weightKg, reps)
    fun restAfter(index: Int): Int = if (restSec == 0) 0 else targets.getOrNull(index)?.restSec ?: restSec
    fun withTargets(rows: List<SetTarget>): RoutineExercise {
        require(rows.isNotEmpty())
        return copy(sets = rows.size, targets = rows, reps = rows.first().reps, weightKg = rows.first().weightKg)
    }
}

data class Routine(val id: Long, val name: String, val exercises: List<RoutineExercise>, val notes: String = "")

enum class PrKind(val label: String) {
    EST_1RM("Estimated 1RM"),
    HEAVIEST("Heaviest weight"),
    MOST_REPS("Most reps"),
    SESSION_VOLUME("Session volume"),
}

data class PersonalRecord(
    val exerciseId: String,
    val kind: PrKind,
    val value: Double,
    val previous: Double?,
    val sessionId: Long,
    val date: Instant,
)

/** Pure strength math: estimated maxes, PR detection, volume and progression hints. */
object StrengthMath {
    /** Epley estimate; a single is taken at face value and very high reps are capped at 12. */
    fun epley1Rm(weightKg: Double, reps: Int): Double = when {
        weightKg <= 0 || reps <= 0 -> 0.0
        reps == 1 -> weightKg
        else -> weightKg * (1 + reps.coerceAtMost(12) / 30.0)
    }

    /** Rounds to the nearest increment the equipment can actually load. */
    fun roundTo(weightKg: Double, increment: Double): Double =
        if (increment <= 0) weightKg else round(weightKg / increment) * increment

    /**
     * Records set by [session] compared with everything in [history] before it. One record per
     * exercise and kind, the best of the session.
     */
    fun detectPrs(session: StrengthSession, history: List<StrengthSession>): List<PersonalRecord> {
        val earlier = history.filter { it.id != session.id && it.start < session.start }
        val records = mutableListOf<PersonalRecord>()
        session.workSets.groupBy { it.exerciseId }.forEach { (exerciseId, sets) ->
            val past = earlier.flatMap { s -> s.workSets.filter { it.exerciseId == exerciseId } }
            val measure = ExerciseLibrary.find(exerciseId)?.measure ?: Measure.WEIGHT_REPS

            fun check(kind: PrKind, now: Double, before: Double?) {
                if (now <= 0) return
                if (before == null || now > before + 1e-6) {
                    records += PersonalRecord(exerciseId, kind, now, before, session.id, session.start)
                }
            }

            if (measure == Measure.WEIGHT_REPS) {
                check(PrKind.EST_1RM, sets.maxOf { epley1Rm(it.weightKg, it.reps) }, past.maxOfOrNull { epley1Rm(it.weightKg, it.reps) })
                check(PrKind.HEAVIEST, sets.maxOf { it.weightKg }, past.maxOfOrNull { it.weightKg })
                val pastVolumes = earlier.map { s -> s.workSets.filter { it.exerciseId == exerciseId }.sumOf { it.weightKg * it.reps } }.filter { it > 0 }
                check(PrKind.SESSION_VOLUME, sets.sumOf { it.weightKg * it.reps }, pastVolumes.maxOrNull())
            } else {
                check(PrKind.MOST_REPS, sets.maxOf { it.reps }.toDouble(), past.maxOfOrNull { it.reps.toDouble() })
            }
        }
        // A first-ever log isn't a record worth celebrating.
        return records.filter { it.previous != null }
    }

    /** Completed work sets split by primary muscle. Count each set once, even if the exercise is gone. */
    fun primaryMuscles(session: StrengthSession): List<Pair<Muscle?, Int>> =
        session.workSets.groupingBy { ExerciseLibrary.find(it.exerciseId)?.primary }
            .eachCount().toList().sortedByDescending { it.second }

    /** Hard sets per muscle group: primary muscle counts 1, each secondary 0.5. */
    fun setsByGroup(sessions: List<StrengthSession>): Map<MuscleGroup, Double> {
        val out = mutableMapOf<MuscleGroup, Double>()
        sessions.flatMap { it.workSets }.forEach { set ->
            val ex = ExerciseLibrary.find(set.exerciseId) ?: return@forEach
            out.merge(ex.primary.group, 1.0, Double::plus)
            ex.secondary.map { it.group }.distinct().filter { it != ex.primary.group }.forEach { out.merge(it, 0.5, Double::plus) }
        }
        return out
    }

    /** Tonnage (kg × reps) per ISO week, keyed by the week's Monday. */
    fun weeklyVolume(sessions: List<StrengthSession>, zone: ZoneId): Map<LocalDate, Double> =
        sessions.groupBy { it.start.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)) }
            .mapValues { (_, list) -> list.sumOf { it.volumeKg } }

    /** Best estimated 1RM per day for one exercise, for its progress chart. */
    fun e1RmHistory(exerciseId: String, sessions: List<StrengthSession>, zone: ZoneId): List<Pair<LocalDate, Double>> =
        sessions.mapNotNull { s ->
            val best = s.workSets.filter { it.exerciseId == exerciseId }.maxOfOrNull { epley1Rm(it.weightKg, it.reps) } ?: return@mapNotNull null
            s.start.atZone(zone).toLocalDate() to best
        }.groupBy { it.first }.map { (d, v) -> d to v.maxOf { it.second } }.sortedBy { it.first }

    /** The most recent completed sets for an exercise, used as "last time" hints. */
    fun lastSets(exerciseId: String, sessions: List<StrengthSession>, before: Instant = Instant.MAX): List<LoggedSet> =
        sessions.filter { it.start < before }.sortedByDescending { it.start }
            .firstOrNull { s -> s.workSets.any { it.exerciseId == exerciseId } }
            ?.workSets?.filter { it.exerciseId == exerciseId }.orEmpty()

    /**
     * Double progression: if every set last time reached [targetReps], add one equipment increment;
     * otherwise repeat the weight. Returns null with no history.
     */
    fun suggestWeight(exercise: Exercise, targetReps: Int, last: List<LoggedSet>): Double? {
        if (last.isEmpty() || exercise.measure != Measure.WEIGHT_REPS) return null
        val top = last.maxOf { it.weightKg }
        val hitAll = last.filter { it.weightKg >= top - 1e-6 }.all { it.reps >= targetReps }
        return if (hitAll) roundTo(top + exercise.incrementKg, exercise.equipment.incrementKg.takeIf { it > 0 } ?: 0.5) else top
    }
}
