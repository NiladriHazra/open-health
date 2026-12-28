package dev.watchtracker.ui.workout

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.connectors.ComposioClient
import dev.watchtracker.data.connectors.ConnectorStore
import dev.watchtracker.data.strava.StravaClient
import dev.watchtracker.data.workout.CardioRepository
import dev.watchtracker.data.workout.StrengthRepository
import dev.watchtracker.domain.workout.CardioSession
import dev.watchtracker.domain.workout.CardioSource
import dev.watchtracker.domain.workout.ExerciseLibrary
import dev.watchtracker.domain.workout.Measure
import dev.watchtracker.domain.workout.PersonalRecord
import dev.watchtracker.domain.workout.Routine
import dev.watchtracker.domain.workout.RoutineExercise
import dev.watchtracker.domain.workout.SetTarget
import dev.watchtracker.domain.workout.StrengthMath
import dev.watchtracker.domain.workout.StrengthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import dev.watchtracker.domain.workout.SetType

/** One set row in the live logger. */
data class LiveSet(val weightKg: Double, val reps: Int, val done: Boolean = false, val warmup: Boolean = false,
    val type: SetType = if (warmup) SetType.WARM_UP else SetType.NORMAL,
    val startedAtActiveMs: Long? = null,
    val timedRestSec: Int? = null,
    val restSec: Int? = null,
)

data class LiveExercise(
    val exerciseId: String, val targetReps: Int, val restSec: Int, val sets: List<LiveSet>,
    val supersetId: Int? = null,
    val disabledRestSec: Int? = null,
)

internal fun LiveExercise.restAfter(index: Int) = if (restSec == 0) 0 else sets.getOrNull(index)?.restSec ?: restSec

internal fun LiveExercise.withTargets(item: RoutineExercise): LiveExercise = copy(
    supersetId = item.supersetId,
    sets = sets.mapIndexed { index, set ->
        val target = item.targets.getOrNull(index)
        if (target == null) set.copy(reps = item.reps)
        else {
            val load = when {
                target.weightKg > 0 -> target.weightKg
                target.type == SetType.WARM_UP || target.type == SetType.DROP || target.type == SetType.COOL_DOWN -> 0.0
                else -> set.weightKg
            }
            LiveSet(load, target.reps, warmup = target.type == SetType.WARM_UP, type = target.type, restSec = target.restSec)
        }
    },
)

internal fun LiveExercise.toggleSetAt(index: Int, autofill: Boolean): LiveExercise {
    val source = sets.getOrNull(index) ?: return this
    return copy(sets = sets.mapIndexed { i, row ->
        when {
            i == index -> row.copy(done = !row.done, startedAtActiveMs = null, timedRestSec = null)
            autofill && !source.done && i > index && row.type == source.type && !row.done && row.startedAtActiveMs == null ->
                row.copy(weightKg = source.weightKg, reps = source.reps)
            else -> row
        }
    })
}

internal fun LiveExercise.withDuplicateSet(index: Int): LiveExercise {
    val set = sets.getOrNull(index) ?: return this
    return copy(sets = sets.toMutableList().apply { add(index + 1, set.copy(done = false, startedAtActiveMs = null, timedRestSec = null)) })
}

internal fun LiveExercise.withoutSet(index: Int): LiveExercise {
    if (sets.size <= 1 || index !in sets.indices) return this
    return copy(sets = sets.filterIndexed { i, _ -> i != index })
}


/** The workout in progress. Rest timer runs between [restStartMs] and [restEndMs]. */
data class LiveSession(
    val name: String,
    val routineId: Long?,
    val start: Instant,
    val exercises: List<LiveExercise>,
    val restStartMs: Long? = null,
    val restEndMs: Long? = null,
    val pausedAtMs: Long? = null,
    val pausedMs: Long = 0L,
    val reviewAtMs: Long? = null,
    val resumeOnCancel: Boolean = false,
    val effort: Int? = null,
    val confirmingFinish: Boolean = false,
    // The completed row, independent of the next exercise and the current set order.
    val restOwner: Pair<Int, Int>? = null,
) {
    val totalSets: Int get() = exercises.sumOf { it.sets.size }
    val paused: Boolean get() = pausedAtMs != null
    val doneSets: Int get() = exercises.sumOf { e -> e.sets.count { it.done } }
    val volumeKg: Double get() = exercises.sumOf { e ->
        if (ExerciseLibrary.find(e.exerciseId)?.measure == Measure.SECONDS) 0.0
        else e.sets.filter { it.done && it.type.working }.sumOf { it.weightKg * it.reps }
    }
}

/** A permutation of positions preserves repeated movements, working sets and timer state. */
internal fun LiveSession.reordered(order: List<Int>): LiveSession {
    if (reviewAtMs != null || order.size != exercises.size || order.any { it !in exercises.indices } ||
        order.distinct().size != order.size || order == exercises.indices.toList()) return this
    return copy(exercises = order.map { exercises[it] }, restOwner = restOwner?.let { order.indexOf(it.first) to it.second })
}

internal fun LiveSession.endRest() = copy(restStartMs = null, restEndMs = null, restOwner = null)

internal fun LiveSession.toggleTimerAt(index: Int, defaultRest: Int, now: Long = System.currentTimeMillis()): LiveSession {
    val exercise = exercises.getOrNull(index) ?: return this
    val disabling = exercise.restSec > 0
    val replacement = if (disabling) exercise.copy(restSec = 0, disabledRestSec = exercise.restSec)
        else exercise.copy(restSec = exercise.disabledRestSec ?: defaultRest, disabledRestSec = null)
    val updated = copy(exercises = exercises.toMutableList().apply { set(index, replacement) })
    return if (disabling && restOwner?.first == index) updated.finishRestAt(now) else updated
}

internal fun LiveSession.toggleDoneAt(index: Int, row: Int, controls: WorkoutControls, now: Long): LiveSession {
    if (paused) return this
    val exercise = exercises.getOrNull(index) ?: return this
    val set = exercise.sets.getOrNull(row) ?: return this
    if (controls.confirm && !set.done && set.startedAtActiveMs == null) return this
    val settled = finishRestAt(now)
    val changed = settled.exercises[index].toggleSetAt(row, controls.autofill)
    val updated = settled.copy(exercises = settled.exercises.toMutableList().apply { this[index] = changed })
    val rest = exercise.restAfter(row)
    return if (!set.done && rest > 0 && updated.doneSets < updated.totalSets && updated.roundComplete(index, row)) {
        updated.copy(restStartMs = now, restEndMs = now + rest * 1000L, restOwner = index to row)
    } else updated
}

internal fun LiveSession.editSetCount(index: Int, row: Int, duplicate: Boolean): LiveSession {
    val exercise = exercises.getOrNull(index) ?: return this
    val changed = if (duplicate) exercise.withDuplicateSet(row) else exercise.withoutSet(row)
    if (changed === exercise) return this
    val updated = copy(exercises = exercises.toMutableList().apply { set(index, changed) })
    val owner = restOwner ?: return updated
    if (owner.first != index || owner.second < row) return updated
    if (owner.second == row) return if (duplicate) updated else updated.endRest()
    return updated.copy(restOwner = index to (owner.second + if (duplicate) 1 else -1))
}

data class CardioState(
    val sessions: List<CardioSession> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val missingPermissions: Set<String> = emptySet(),
    val loaded: Boolean = false,
    /** Routes load without asking per session (Android 15+ all-routes access granted). */
    val allRoutes: Boolean = false,
    /** Whether all-routes access exists on this phone to ask for. */
    val canAskAllRoutes: Boolean = false,
    /** VO2 max readings from the watch, oldest first. */
    val vo2: List<Pair<Instant, Double>> = emptyList(),
)

/** PRs from one finished session, shown on the summary screen. */
data class FinishedSummary(
    val session: StrengthSession,
    val records: List<PersonalRecord>,
    val exercises: List<LiveExercise> = emptyList(),
    val templateDraft: Routine? = null,
    val savingTemplate: Boolean = false,
    val templateSaved: Boolean = false,
    /** null means phone-only. Only an exact response to this session can make it true. */
    val watchConfirmed: Boolean? = null,
) {
    val completedSets: Int get() = session.sets.count { it.done }
    val skippedSets: Int get() = (exercises.sumOf { it.sets.size } - completedSets).coerceAtLeast(0)
    val reps: Int get() = session.sets.sumOf {
        val measure = ExerciseLibrary.find(it.exerciseId)?.measure
        if (it.done && (measure == Measure.WEIGHT_REPS || measure == Measure.REPS)) it.reps else 0
    }

    /** A session without a source template becomes a new routine only after explicit review. */
    internal fun completedTemplate(): Routine {
        val logged = exercises.filter { e -> e.sets.any { it.done } }
        val links = normalizedLinks(logged.map { it.supersetId })
        return Routine(0, session.name, logged.mapIndexed { index, e ->
            val rows = e.sets.filter { it.done }.map { SetTarget(it.weightKg, it.reps, it.type, it.restSec) }
            RoutineExercise(e.exerciseId, rows.size, rows.first().reps, e.restSec, supersetId = links[index]).withTargets(rows)
        })
    }
}

/** Keep the original row positions, including skipped rows lost from the saved session. */
internal fun Routine.withCompletedSets(completed: List<LiveExercise>): Routine {
    val byId = completed.groupBy { it.exerciseId }
    val occurrences = exercises.groupingBy { it.exerciseId }.eachCount()
    return copy(exercises = exercises.map { entry ->
        val logged = byId[entry.exerciseId]?.singleOrNull() ?: return@map entry
        if (occurrences[entry.exerciseId] != 1 || logged.sets.none { it.done }) return@map entry
        val extra = logged.sets.drop(entry.sets).takeWhile { it.done }.size
        val targets = List(entry.sets + extra) { i ->
            val row = logged.sets.getOrNull(i)
            if (row?.done == true) SetTarget(row.weightKg, row.reps, row.type, row.restSec)
            else entry.target(i)
        }
        if (targets.isEmpty()) entry else entry.withTargets(targets)
    })
}

class WorkoutViewModel @JvmOverloads constructor(app: Application, private val preview: Boolean = false) : AndroidViewModel(app) {
    // Resolve custom IDs before restoring the live workout or computing records.
    init { if (!preview) CustomExercises.restore(app) }

    internal val controls = MutableStateFlow(if (preview) WorkoutControls() else WorkoutControls.load(app))
    internal fun changeControls(value: WorkoutControls) {
        controls.value = value
        if (!preview) value.save(getApplication())
    }

    private val strength = StrengthRepository(app)
    var strava = StravaClient(app, preview)
        private set
    private var cardio = CardioRepository(app, strava)
    val heartZones = dev.watchtracker.domain.Personalise.scoringSettings(
        dev.watchtracker.data.ProfileStore(app).profile(), SettingsStore(app).settings(),
    ).heartZones

    private val planner = dev.watchtracker.domain.workout.WorkoutPlanner(
        dev.watchtracker.data.AiGatewayClient.forApp(app),
    )

    /**
     * Atom's session plan. [loading] is a plan being written (it carries on if the sheet is
     * dismissed); [preparing] is whether the "Preparing" sheet is up; [plan] is the plan open
     * for review, with [saved] saying when it was written.
     */
    data class PlanState(
        val loading: Boolean = false,
        val preparing: Boolean = false,
        val plan: dev.watchtracker.domain.workout.WorkoutPlan? = null,
        val saved: dev.watchtracker.data.workout.SavedPlan? = null,
        val error: String? = null,
        val request: String = "",
        val minutes: Int = 60,
        /** Every ask being written right now, by cache key; several can run at once. */
        val writing: Set<String> = emptySet(),
    )

    private val _plan = kotlinx.coroutines.flow.MutableStateFlow(PlanState())
    val plan: StateFlow<PlanState> = _plan

    private val planCache = dev.watchtracker.data.workout.PlanCache(app)
    private val planJobs = mutableMapOf<String, kotlinx.coroutines.Job>()
    private var warmed = false

    /** Every plan written so far, newest first; they stay until the user deletes them. */
    private val _savedPlans = MutableStateFlow<List<dev.watchtracker.data.workout.SavedPlan>>(emptyList())
    val savedPlans: StateFlow<List<dev.watchtracker.data.workout.SavedPlan>> = _savedPlans.asStateFlow()

    private fun refreshSaved() {
        viewModelScope.launch(Dispatchers.IO) { _savedPlans.value = planCache.all() }
    }

    private fun excludedExercises(): Set<String> {
        if (preview) return emptySet()
        val raw = getApplication<Application>().getSharedPreferences("workout_template", 0).getString("setup", null)
        return dev.watchtracker.domain.workout.TemplateSetup.decode(raw)?.excluded.orEmpty()
    }

    /** Reuse a saved plan unless it contains an excluded movement or a refresh was requested. */
    fun planWorkout(request: String, minutes: Int, recovery: Int?, fresh: Boolean = false) {
        if (preview) {
            val split = dev.watchtracker.domain.workout.QuickPlans.forRequest(request)
            val sample = split?.let { dev.watchtracker.domain.workout.QuickPlans.build(it, minutes, recovery) }
            _plan.value = PlanState(plan = sample, request = request, minutes = minutes,
                error = if (sample == null) "Choose a workout type below for a sample plan." else null)
            return
        }
        val key = dev.watchtracker.data.workout.PlanCache.key(request, minutes)
        val excluded = excludedExercises()
        if (!fresh) {
            // The list loads in the background at start; read the small file directly if it hasn't yet.
            val cached = _savedPlans.value.firstOrNull { it.key == key } ?: planCache.get(request, minutes)
            if (cached != null && cached.plan.permits(excluded)) {
                _plan.update { it.copy(plan = cached.plan, saved = cached, request = request, minutes = minutes, error = null, preparing = false, loading = false) }
                return
            }
        }
        if (planJobs[key]?.isActive == true) {
            // Already being written: show its progress instead of starting again.
            _plan.update { it.copy(preparing = true, loading = true, request = request, minutes = minutes, error = null, plan = null, saved = null) }
            return
        }
        _plan.update { it.copy(loading = true, preparing = true, request = request, minutes = minutes, error = null, plan = null, saved = null, writing = it.writing + key) }
        planJobs[key] = viewModelScope.launch {
            try {
                val written = runCatching { kotlinx.coroutines.withTimeout(25_000) { planner.plan(request, recovery, minutes, sessions.value, excluded = excluded) } }
                    .getOrNull()?.takeIf { it.exercises.isNotEmpty() }
                // Atom out of reach: the ready-made splits still get a sensible plan from the library.
                val plan = (written ?: dev.watchtracker.domain.workout.QuickPlans.forRequest(request)?.let {
                    dev.watchtracker.domain.workout.QuickPlans.build(it, minutes, recovery, excluded)
                })?.takeIf { it.permits(excludedExercises()) }
                val waiting = { st: PlanState -> st.preparing && dev.watchtracker.data.workout.PlanCache.key(st.request, st.minutes) == key }
                if (plan == null) {
                    _plan.update { st -> if (waiting(st)) st.copy(loading = false, preparing = false, error = "Atom couldn't build that. Try again or pick a split.") else st }
                    return@launch
                }
                val saved = withContext(Dispatchers.IO) { planCache.put(request, minutes, recovery, plan) }
                refreshSaved()
                _plan.update { st ->
                    // Opens if the user is still waiting on it; otherwise it's simply there next time.
                    if (waiting(st)) st.copy(loading = false, preparing = false, plan = plan, saved = saved, error = null) else st
                }
            } finally {
                planJobs.remove(key)
                _plan.update { st ->
                    val left = st.writing - key
                    st.copy(writing = left, loading = dev.watchtracker.data.workout.PlanCache.key(st.request, st.minutes) in left)
                }
            }
        }
    }

    /** Opens a plan from the saved list. */
    fun openSaved(saved: dev.watchtracker.data.workout.SavedPlan) {
        _plan.update { it.copy(plan = saved.plan, saved = saved, request = saved.request, minutes = saved.minutes, error = null, preparing = false, loading = false) }
    }

    /** Hides the preparing sheet; the plan keeps being written and is saved when done. */
    fun hidePreparing() = _plan.update { it.copy(preparing = false) }

    /** Stops writing the plan altogether. */
    fun cancelPlan() {
        val st = _plan.value
        planJobs[dev.watchtracker.data.workout.PlanCache.key(st.request, st.minutes)]?.cancel()
        _plan.update { it.copy(loading = false, preparing = false) }
    }

    /** Closes the plan sheet; the plan stays saved. */
    fun closePlan() = _plan.update { it.copy(plan = null, saved = null, error = null) }

    /** Writes a new plan for the open one's ask; the old one stays until the new one is ready. */
    fun regeneratePlan(recovery: Int?) {
        val st = _plan.value
        _plan.update { it.copy(plan = null, saved = null) }
        planWorkout(st.request, st.minutes, recovery, fresh = true)
    }

    fun deletePlan(saved: dev.watchtracker.data.workout.SavedPlan) {
        viewModelScope.launch(Dispatchers.IO) {
            planCache.delete(saved.request, saved.minutes)
            _savedPlans.value = planCache.all()
        }
        _plan.update { if (it.saved?.key == saved.key) it.copy(plan = null, saved = null) else it }
    }

    /**
     * Writes the ready-made splits ahead of time (quietly, one by one) so the first tap on any of
     * them opens straight away. Anything already written is left exactly as it is.
     */
    fun warmPlans(recovery: Int?, minutes: Int = 60) {
        if (warmed || !SettingsStore(getApplication()).aiConsent) return
        warmed = true
        viewModelScope.launch {
            for (split in dev.watchtracker.domain.workout.TrainingSplit.entries) {
                if (withContext(Dispatchers.IO) { planCache.get(split.ask, minutes) } != null) continue
                // Leave the network to a plan the user is actually waiting on.
                while (_plan.value.writing.isNotEmpty()) kotlinx.coroutines.delay(1_000)
                if (withContext(Dispatchers.IO) { planCache.get(split.ask, minutes) } != null) continue
                val plan = runCatching { kotlinx.coroutines.withTimeout(30_000) { planner.plan(split.ask, recovery, minutes, sessions.value, excluded = excludedExercises()) } }.getOrNull()
                if (plan == null || !plan.permits(excludedExercises())) break
                withContext(Dispatchers.IO) { if (planCache.get(split.ask, minutes) == null) planCache.put(split.ask, minutes, recovery, plan) }
                refreshSaved()
            }
        }
    }

    fun startPlan(plan: dev.watchtracker.domain.workout.WorkoutPlan) {
        if (_live.value != null) { closePlan(); return }
        val history = sessions.value
        _live.value = LiveSession(plan.name, null, Instant.now(), plan.exercises.map { prefill(it.exerciseId, it.sets, it.reps, it.restSec, history) })
        closePlan()
    }

    fun savePlan(plan: dev.watchtracker.domain.workout.WorkoutPlan) {
        if (!plan.isTemplateIn(routines.value)) saveRoutine(null, plan.name, plan.asRoutine())
    }

    private val previewRoutines = MutableStateFlow<List<Routine>>(emptyList())
    val routines: StateFlow<List<Routine>> = if (preview) previewRoutines else strength.routines.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val sessions: StateFlow<List<StrengthSession>> = if (preview) MutableStateFlow(emptyList<StrengthSession>()) else strength.sessions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Every record ever set, newest first; recomputed off the main thread when history changes. */
    val records: StateFlow<List<PersonalRecord>> = sessions
        .map { list ->
            val ordered = list.sortedBy { it.start }
            ordered.flatMap { StrengthMath.detectPrs(it, ordered) }.sortedByDescending { it.date }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val liveFile = liveWorkoutFile(app)

    /** The session in progress; kept on disk so it survives the app closing mid-workout. */
    private val _live = MutableStateFlow(if (preview) null else LiveSessionCodec.read(liveFile))
    val live: StateFlow<LiveSession?> = _live.asStateFlow()
    private val _saveState = MutableStateFlow(WorkoutSaveState.IDLE)
    internal val saveState = _saveState.asStateFlow()

    internal fun applyWatchSet(before: LiveSession, after: LiveSession) =
        !preview && _live.value === before && _live.compareAndSet(before, after)

    init {
        if (!preview) viewModelScope.launch(Dispatchers.IO) {
            // Keep one ordered writer. The review stays on screen pending a receipt,
            // but a committed session must no longer be offered as a resumable draft.
            _live.combine(_saveState) { draft, state ->
                draft.takeUnless { state == WorkoutSaveState.SAVED_ON_PHONE }
            }.distinctUntilChanged().collect { draft ->
                if (draft == null || draft === _live.value) LiveSessionCodec.write(liveFile, draft)
            }
        }
        if (!preview) refreshSaved()
    }

    private val _finished = MutableStateFlow<FinishedSummary?>(null)
    val finished: StateFlow<FinishedSummary?> = _finished.asStateFlow()

    private val _cardio = MutableStateFlow(CardioState())
    val cardioState: StateFlow<CardioState> = _cardio.asStateFlow()

    private val _strava = MutableStateFlow(strava.isConnected)
    val stravaConnected: StateFlow<Boolean> = _strava.asStateFlow()

    val cardioPermissions: Set<String> get() = cardio.requestPermissions

    /** Keeps a route allowed from its screen and shows it everywhere straight away. */
    fun routeAllowed(session: CardioSession, route: List<dev.watchtracker.domain.workout.RoutePoint>) {
        if (route.size < 2) return
        replaceCardio(session.copy(route = route, routeNeedsConsent = false))
        viewModelScope.launch(Dispatchers.IO) { cardio.rememberRoute(session.id, route) }
    }

    // ---- Live session --------------------------------------------------------------------

    fun startEmpty() {
        if (_live.value != null) return
        _live.value = LiveSession("Workout", null, Instant.now(), emptyList())
    }

    /** Starts a routine, prefilling each exercise with last time's weights and progression. */
    fun startRoutine(routine: Routine) {
        if (_live.value != null) return
        val history = sessions.value
        _live.value = LiveSession(
            name = routine.name,
            routineId = routine.id,
            start = Instant.now(),
            exercises = routine.exercises.map { item ->
                prefill(item.exerciseId, item.sets, item.reps, item.restSec, history, if (item.targets.isEmpty()) item.weightKg else 0.0).withTargets(item)
            },
        )
    }

    /** Last time's progression first; the routine's own starting weight when there's no history. */
    private fun prefill(exerciseId: String, sets: Int, reps: Int, restSec: Int, history: List<StrengthSession>, startKg: Double = 0.0): LiveExercise {
        val ex = ExerciseLibrary.find(exerciseId)
        val last = StrengthMath.lastSets(exerciseId, history)
        val weight = if (last.isEmpty()) startKg else ex?.let { StrengthMath.suggestWeight(it, reps, last) } ?: last.first().weightKg
        val defaultReps = if (ex?.measure == Measure.SECONDS) last.firstOrNull()?.reps ?: reps else reps
        return LiveExercise(exerciseId, reps, restSec, List(sets.coerceAtLeast(1)) { LiveSet(weight, defaultReps) })
    }

    fun addExercise(exerciseId: String) = _live.update { s ->
        s?.copy(exercises = s.exercises + prefill(exerciseId, 3, if (ExerciseLibrary.find(exerciseId)?.measure == Measure.SECONDS) 30 else 10, controls.value.rest, sessions.value))
    }

    fun replaceExercise(index: Int, exerciseId: String) = editExercise(index) { e ->
        // Never discard logged sets or carry an unrelated lift's load into a new movement.
        if (e.exerciseId == exerciseId || e.sets.any { it.done }) e
        else {
            val target = if (ExerciseLibrary.find(e.exerciseId)?.measure == Measure.SECONDS) 10 else e.targetReps
            prefill(exerciseId, e.sets.size, target, e.restSec, sessions.value).copy(supersetId = e.supersetId)
        }
    }

    internal fun reorderExercises(order: List<Int>) = _live.update { it?.reordered(order) }

    fun removeExercise(index: Int) = _live.update { s ->
        s ?: return@update null
        if (index !in s.exercises.indices) return@update s
        val remaining = s.exercises.filterIndexed { i, _ -> i != index }
        val links = normalizedLinks(remaining.map { it.supersetId })
        val updated = s.copy(exercises = remaining.mapIndexed { i, e -> e.copy(supersetId = links[i]) })
        val owner = s.restOwner ?: return@update updated
        when {
            owner.first == index -> updated.endRest()
            owner.first > index -> updated.copy(restOwner = (owner.first - 1) to owner.second)
            else -> updated
        }
    }

    fun setSuperset(index: Int, peers: Set<Int>) = _live.update { s ->
        s ?: return@update null
        val links = supersetLinks(s.exercises.map { it.supersetId }, index, peers)
        s.copy(exercises = s.exercises.mapIndexed { i, e -> e.copy(supersetId = links[i]) })
    }

    fun addSet(exIndex: Int) = editExercise(exIndex) { e ->
        val template = e.sets.lastOrNull() ?: LiveSet(0.0, e.targetReps)
        e.copy(sets = e.sets + template.copy(done = false, warmup = false, type = SetType.NORMAL, startedAtActiveMs = null, timedRestSec = null))
    }

    fun removeSet(exIndex: Int, setIndex: Int) = _live.update { it?.editSetCount(exIndex, setIndex, duplicate = false) }

    fun duplicateSet(exIndex: Int, setIndex: Int) = _live.update { it?.editSetCount(exIndex, setIndex, duplicate = true) }

    fun updateSet(exIndex: Int, setIndex: Int, weightKg: Double? = null, reps: Int? = null, type: SetType? = null) = editExercise(exIndex) { e ->
        e.copy(sets = e.sets.mapIndexed { i, s ->
            if (i != setIndex) s else s.copy(weightKg = weightKg?.coerceAtLeast(0.0) ?: s.weightKg, reps = reps?.coerceAtLeast(0) ?: s.reps, warmup = (type ?: s.type) == SetType.WARM_UP, type = type ?: s.type)
        })
    }

    internal fun loadPreview(session: LiveSession) {
        check(preview)
        _live.value = session
    }

    internal fun startNextSet() = _live.update { it?.startNextSetAt(System.currentTimeMillis()) }

    /** Ticks a set off and starts the rest timer; unticking clears the timer. */
    fun toggleDone(exIndex: Int, setIndex: Int) = _live.update {
        it?.toggleDoneAt(exIndex, setIndex, controls.value, System.currentTimeMillis())
    }

    fun toggleTimer(index: Int) = _live.update { it?.toggleTimerAt(index, controls.value.rest) }

    fun adjustRest(deltaSec: Int) = _live.update { s ->
        if (s?.restEndMs == null || s.paused) s else s.copy(restEndMs = (s.restEndMs + deltaSec * 1000L).coerceAtLeast(System.currentTimeMillis()))
    }

    fun skipRest() = _live.update { if (it?.paused == true) it else it?.finishRestAt(System.currentTimeMillis()) }

    fun rename(name: String) = _live.update { it?.copy(name = name) }

    fun discard() {
        if (_saveState.value.busy) return
        _live.value = null
    }

    fun pause() = _live.update { it?.pauseAt(System.currentTimeMillis()) }
    fun resume() = _live.update { it?.resumeAt(System.currentTimeMillis()) }

    fun requestFinish() {
        if (_saveState.value.busy) return
        _live.update { it?.requestFinishAt(System.currentTimeMillis()) }
    }

    fun reviewFinish() {
        if (_saveState.value.busy) return
        _saveState.value = WorkoutSaveState.IDLE
        _live.update { it?.reviewAt(System.currentTimeMillis())?.copy(confirmingFinish = false) }
    }

    fun cancelFinish() {
        if (_saveState.value.busy) return
        _saveState.value = WorkoutSaveState.IDLE
        _live.update { it?.cancelReviewAt(System.currentTimeMillis()) }
    }

    fun rateEffort(value: Int?) {
        if (_saveState.value.busy) return
        _live.update { it?.copy(effort = value?.coerceIn(1, 10)) }
    }

    /** Keep the draft until the session and sets have been committed together. */
    fun finish() = finishWithReceipt(null)

    internal fun finishWithReceipt(notifySaved: (suspend (LiveSession) -> Boolean)?) {
        if (_saveState.value.busy) return
        val snapshot = _live.value ?: return
        val pending = snapshot.finishedSession() ?: return
        _saveState.value = WorkoutSaveState.SAVING
        viewModelScope.launch {
            val id = try {
                if (preview) -1L else strength.saveSession(pending.name, pending.start, requireNotNull(pending.end), pending.routineId, pending.sets,
                    activeMs = pending.activeMs, effort = pending.effort)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _saveState.value = WorkoutSaveState.FAILED
                return@launch
            }
            val saved = pending.copy(id = id)
            // No save retry or rollback for a missing watch. This is strictly after the Room transaction.
            val confirmed = if (preview || notifySaved == null) null else {
                _saveState.value = WorkoutSaveState.SAVED_ON_PHONE
                try {
                    kotlinx.coroutines.withTimeoutOrNull(900L) { notifySaved(snapshot) } == true
                } catch (_: Exception) {
                    coroutineContext.ensureActive()
                    false
                }
            }
            // A record calculation failure after the DB commit must never invite a second save.
            val prs = try {
                withContext(Dispatchers.Default) { StrengthMath.detectPrs(saved, sessions.value) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            _finished.value = FinishedSummary(saved, prs, snapshot.exercises, watchConfirmed = confirmed)
            _live.value = null
            _saveState.value = WorkoutSaveState.IDLE
        }
    }

    fun saveSummaryTemplate(id: Long?, name: String, items: List<RoutineExercise>) {
        val summary = _finished.value ?: return
        if (summary.savingTemplate || summary.templateSaved || items.isEmpty()) return
        if (id != null && id != summary.session.routineId) return
        val draft = Routine(id ?: 0L, name, items)
        val updating = summary.copy(templateDraft = draft, savingTemplate = true)
        _finished.value = updating
        viewModelScope.launch {
            val saved = try {
                persistRoutine(id, name, items)
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            _finished.compareAndSet(updating, updating.copy(savingTemplate = false, templateSaved = saved))
        }
    }

    fun dismissSummary() {
        if (_finished.value?.savingTemplate != true) _finished.value = null
    }

    private fun editExercise(index: Int, transform: (LiveExercise) -> LiveExercise) = _live.update { s ->
        s?.copy(exercises = s.exercises.mapIndexed { i, e -> if (i == index) transform(e) else e })
    }

    // ---- Routines & history --------------------------------------------------------------

    internal suspend fun persistRoutine(id: Long?, name: String, exercises: List<RoutineExercise>): Long {
        require(exercises.isNotEmpty())
        if (preview) {
            val savedId = id ?: ((previewRoutines.value.maxOfOrNull { it.id } ?: 0L) + 1)
            previewRoutines.update { list ->
                val routine = Routine(savedId, name.ifBlank { "Routine" }, exercises)
                listOf(routine) + list.filterNot { it.id == routine.id }
            }
            return savedId
        }
        return strength.saveRoutine(id, name.ifBlank { "Routine" }, exercises)
    }

    fun saveRoutine(id: Long?, name: String, exercises: List<RoutineExercise>) {
        viewModelScope.launch {
            if (!commitRoutine { persistRoutine(id, name, exercises) }) {
                android.widget.Toast.makeText(getApplication<Application>(), "Couldn’t save template. Try again.",
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun deleteRoutine(id: Long) {
        if (preview) previewRoutines.update { it.filterNot { r -> r.id == id } }
        else viewModelScope.launch { strength.deleteRoutine(id) }
    }

    fun deleteSession(id: Long) {
        viewModelScope.launch { strength.deleteSession(id) }
    }

    // ---- Cardio --------------------------------------------------------------------------

    fun loadCardio(force: Boolean = false) {
        if (preview) return
        val current = _cardio.value
        if (current.loading || (current.loaded && !force)) return
        _cardio.update { it.copy(loading = true, error = null) }
        _strava.value = strava.isConnected || stravaOnline
        val repository = cardio
        viewModelScope.launch {
            val missing = repository.missingPermissions()
            val allRoutes = repository.allRoutesAllowed()
            val vo2 = repository.vo2Max()
            runCatching { repository.load().map { if (it.source == CardioSource.STRAVA) it.copy(routeTimed = false) else it } }
                .onSuccess { list -> if (repository === cardio) _cardio.value = CardioState(list, false, null, missing, true, allRoutes, cardio.routePermission != null, vo2) }
                .onFailure { e -> if (repository === cardio) _cardio.update { it.copy(loading = false, error = e.message, missingPermissions = missing, loaded = true, vo2 = vo2) } }
        }
    }

    /** Swaps in a richer copy of one session (full Strava streams, or a just-consented route). */
    fun replaceCardio(session: CardioSession) = _cardio.update { st ->
        st.copy(sessions = st.sessions.map { if (it.id == session.id) session else it })
    }

    fun loadStravaDetail(session: CardioSession) {
        if (!strava.isConnected) return
        val client = strava
        viewModelScope.launch {
            runCatching { client.detail(session) }.onSuccess { if (client === strava) replaceCardio(it.copy(routeTimed = true)) }
        }
    }

    private val cloud by lazy { Cloud.get(app) }
    private var stravaOnline = false
    private var refreshLink: kotlinx.coroutines.Job? = null

    init {
        if (!preview) {
            var owner = cloud.connectorScope.value
            viewModelScope.launch {
                cloud.connectorScope.collect { session ->
                    if (owner !== session) {
                        owner = session
                        refreshLink?.cancel()
                        stravaOnline = false
                        strava = StravaClient(app)
                        cardio = CardioRepository(app, strava)
                        _strava.value = strava.isConnected
                        _cardio.value = CardioState()
                    }
                }
            }
        }
    }

    fun disconnectStrava() {
        if (preview) return
        refreshLink?.cancel()
        val online = ComposioClient(cloud)
        val store = ConnectorStore(getApplication())
        val client = strava
        viewModelScope.launch {
            if (stravaOnline && online.signedIn) {
                val result = runCatching {
                    online.accounts().filter { it.toolkitSlug == "strava" }.forEach { online.disconnect(it.id) }
                }
                if (!online.current) return@launch
                if (result.isFailure) {
                    _cardio.update { it.copy(error = "Couldn’t disconnect Strava. Try again.") }
                    return@launch
                }
            }
            if (client !== strava || !online.current) return@launch
            client.disconnect()
            _strava.value = false
            stravaOnline = false
            withContext(Dispatchers.IO) { store.clear("strava") }
            if (!online.current) return@launch
            // Invalidate any previous in-flight result as well as the visible imported sessions.
            cardio = CardioRepository(getApplication(), strava)
            _cardio.value = CardioState()
            loadCardio(force = true)
        }
    }

    fun connectStrava(open: (String) -> Unit, onError: (String) -> Unit) {
        if (preview) return
        val online = ComposioClient(cloud)
        val client = strava
        viewModelScope.launch {
            val link = if (online.signedIn) runCatching {
                if (online.healthToolkits().any { it.slug == "strava" && it.ready }) online.link("strava").redirectUrl else null
            }.getOrNull() else null
            if (!online.current || client !== strava) return@launch
            when {
                link != null -> open(link)
                client.hasCredentials -> open(client.authorizeUri().toString())
                else -> onError("Strava sign-in is unavailable. Use Health Connect to share workouts.")
            }
        }
    }

    fun onResume() {
        if (preview) return
        refreshLink?.cancel()
        val online = ComposioClient(cloud)
        val store = ConnectorStore(getApplication())
        refreshLink = viewModelScope.launch {
            val account = if (!online.signedIn) null else runCatching {
                online.accounts().firstOrNull { it.toolkitSlug == "strava" && it.active }
            }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                if (online.current && _strava.value != (strava.isConnected || stravaOnline)) loadCardio(force = true)
                return@launch
            }
            if (!online.current) return@launch
            stravaOnline = account != null
            val now = strava.isConnected || stravaOnline
            val grant = if (strava.isConnected) "direct" else account?.id
            var changed = withContext(Dispatchers.IO) { store.bind("strava", grant) }
            if (!online.current) return@launch
            val stale = System.currentTimeMillis() - store.fetchedAt("strava") > 15 * 60_000L
            if (account != null && !strava.isConnected && stale) {
                runCatching {
                    val (_, json) = online.fetchLatest("strava", account.id)
                    withContext(Dispatchers.IO) {
                        val sessions = dev.watchtracker.data.connectors.ActivityNormalizer.normalize("strava", json)
                        if (online.current) {
                            store.put("strava", account.id, sessions)
                        }
                    }
                    changed = true
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            }
            if (online.current && (_strava.value != now || changed)) {
                _strava.value = now
                loadCardio(force = true)
            }
        }
    }
}


internal fun liveWorkoutFile(app: Application) = java.io.File(app.filesDir, "live_workout.json")

/** JSON form of a [LiveSession] for the in-progress file. */
internal object LiveSessionCodec {
    fun read(file: java.io.File): LiveSession? = runCatching {
        if (!file.exists()) return null
        val o = org.json.JSONObject(file.readText())
        val ex = o.getJSONArray("exercises")
        LiveSession(
            name = o.getString("name"),
            routineId = if (o.has("routineId")) o.getLong("routineId") else null,
            start = Instant.ofEpochMilli(o.getLong("start")),
            exercises = (0 until ex.length()).map { i ->
                val e = ex.getJSONObject(i)
                val sets = e.getJSONArray("sets")
                LiveExercise(
                    e.getString("id"), e.getInt("target"), e.getInt("rest"),
                    (0 until sets.length()).map { j ->
                        val t = sets.getJSONObject(j)
                        LiveSet(t.getDouble("w"), t.getInt("r"), t.optBoolean("d"), t.optBoolean("wu"), SetType.parse(t.optString("type"), t.optBoolean("wu")),
                            timedRestSec = t.optInt("timedRest", -1).takeIf { it >= 0 && t.optBoolean("d") },
                            restSec = t.optInt("setRest", -1).takeIf { it in 1..86400 },
                            startedAtActiveMs = t.optLong("activeSet", -1L).takeIf { it >= 0 && !t.optBoolean("d") })
                    },
                    supersetId = e.optInt("supersetId", 0).takeIf { it > 0 },
                    disabledRestSec = e.optInt("disabledRest").takeIf { it > 0 },
                )
            },
            restStartMs = if (o.has("restStart")) o.getLong("restStart") else null,
            restEndMs = if (o.has("restEnd")) o.getLong("restEnd") else null,
            restOwner = if (o.has("restExercise") && o.has("restRow")) o.getInt("restExercise") to o.getInt("restRow") else null,
            pausedAtMs = if (o.has("pausedAt")) o.getLong("pausedAt") else null,
            pausedMs = o.optLong("pausedMs", 0L).coerceAtLeast(0L),
            reviewAtMs = if (o.has("reviewAt")) o.getLong("reviewAt") else null,
            resumeOnCancel = o.optBoolean("resumeOnCancel"),
            confirmingFinish = o.has("reviewAt") && o.optBoolean("confirming"),
            effort = o.optInt("effort", 0).takeIf { it in 1..10 },
        )
    }.getOrNull()

    fun write(file: java.io.File, s: LiveSession?) {
        if (s == null) { file.delete(); return }
        val o = org.json.JSONObject()
            .put("name", s.name)
            .put("start", s.start.toEpochMilli())
            .put("exercises", org.json.JSONArray().apply {
                s.exercises.forEach { e ->
                    put(org.json.JSONObject().put("id", e.exerciseId).put("supersetId", e.supersetId).put("target", e.targetReps).put("rest", e.restSec).put("disabledRest", e.disabledRestSec).put("sets", org.json.JSONArray().apply {
                        e.sets.forEach { t -> put(org.json.JSONObject().put("w", t.weightKg).put("r", t.reps).put("d", t.done).put("wu", t.warmup).put("type", t.type.name).put("timedRest", t.timedRestSec).put("setRest", t.restSec).put("activeSet", t.startedAtActiveMs ?: -1L)) }
                    }))
                }
            })
        s.routineId?.let { o.put("routineId", it) }
        s.restStartMs?.let { o.put("restStart", it) }
        s.restEndMs?.let { o.put("restEnd", it) }
        s.restOwner?.let { o.put("restExercise", it.first).put("restRow", it.second) }
        s.pausedAtMs?.let { o.put("pausedAt", it) }
        o.put("pausedMs", s.pausedMs)
        s.reviewAtMs?.let { o.put("reviewAt", it) }
        o.put("resumeOnCancel", s.resumeOnCancel)
        o.put("confirming", s.confirmingFinish)
        s.effort?.let { o.put("effort", it) }
        val tmp = java.io.File(file.parentFile, file.name + ".tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }
}
