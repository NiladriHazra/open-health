package dev.watchtracker.data.workout

import android.content.Context
import dev.watchtracker.domain.workout.LoggedSet
import dev.watchtracker.domain.workout.SetType
import dev.watchtracker.domain.workout.SetTarget
import org.json.JSONArray
import org.json.JSONObject
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.StrengthSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant

/** Routines and logged strength sessions, stored on the phone. */
class StrengthRepository(context: Context) {
    private val dao = WorkoutDatabase.get(context).dao()

    val routines: Flow<List<Routine>> = combine(dao.routines(), dao.routineItems()) { routines, items ->
        val byRoutine = items.groupBy { it.routineId }
        routines.map { r ->
            Routine(r.id, r.name, byRoutine[r.id].orEmpty().sortedBy { it.position }.map { RoutineExercise(it.exerciseId, it.sets, it.reps, it.restSec, it.weightKg, it.supersetId, decodeTargets(it.targets)) }, r.notes)
        }
    }

    val sessions: Flow<List<StrengthSession>> = combine(dao.sessions(), dao.sets()) { sessions, sets ->
        val bySession = sets.groupBy { it.sessionId }
        sessions.map { s ->
            StrengthSession(
                id = s.id,
                name = s.name,
                start = Instant.ofEpochMilli(s.startMs),
                end = s.endMs?.let(Instant::ofEpochMilli),
                routineId = s.routineId,
                sets = bySession[s.id].orEmpty().map { LoggedSet(it.exerciseId, it.setIndex, it.weightKg, it.reps, it.rpe, it.warmup, it.done, it.supersetId, it.position, SetType.parse(it.setType, it.warmup), it.timedRestSec) },
                notes = s.notes,
                activeMs = s.activeMs,
                effort = s.effort,
            )
        }
    }

    suspend fun saveRoutine(id: Long?, name: String, exercises: List<RoutineExercise>): Long {
        val items = { routineId: Long ->
            exercises.mapIndexed { i, e -> RoutineItemEntity(routineId, i, e.exerciseId, e.sets, e.reps, e.restSec, e.weightKg, e.supersetId, encodeTargets(e.targets)) }
        }
        if (id == null) {
            return dao.createRoutine(RoutineEntity(name = name, createdAt = System.currentTimeMillis()), items(0L))
        }
        dao.replaceRoutine(id, name, items(id))
        return id
    }

    suspend fun deleteRoutine(id: Long) = dao.deleteRoutine(id)

    /** Saves a finished session; sets keep the order exercises were performed in. */
    suspend fun saveSession(name: String, start: Instant, end: Instant, routineId: Long?, sets: List<LoggedSet>, notes: String = "", activeMs: Long? = null, effort: Int? = null): Long {
        val order = sets.map { it.exerciseId }.distinct()
        return dao.saveSession(
            SessionEntity(name = name, startMs = start.toEpochMilli(), endMs = end.toEpochMilli(), routineId = routineId, notes = notes, activeMs = activeMs, effort = effort),
            sets.map { SetEntity(sessionId = 0, exerciseId = it.exerciseId, position = it.position ?: order.indexOf(it.exerciseId), setIndex = it.setIndex, weightKg = it.weightKg, reps = it.reps, rpe = it.rpe, warmup = it.warmup, done = it.done, supersetId = it.supersetId, setType = it.type.name, timedRestSec = it.timedRestSec) },
        )
    }

    suspend fun deleteSession(id: Long) = dao.deleteSession(id)
}

internal fun encodeTargets(targets: List<SetTarget>): String? = if (targets.isEmpty()) null else JSONArray().apply {
    targets.forEach { put(JSONObject().put("kg", it.weightKg).put("reps", it.reps).put("type", it.type.name).put("rest", it.restSec)) }
}.toString()

internal fun decodeTargets(text: String?): List<SetTarget> = runCatching {
    if (text == null) return emptyList()
    val rows = JSONArray(text)
    List(rows.length()) { i ->
        val row = rows.getJSONObject(i)
        SetTarget(row.getDouble("kg"), row.getInt("reps"), SetType.parse(row.optString("type")),
            row.optInt("rest", -1).takeIf { it in 1..86400 })
    }
}.getOrDefault(emptyList())
