package dev.watchtracker

import android.app.Application
import android.os.SystemClock
import dev.watchtracker.data.HealthRefresh
import dev.watchtracker.data.HealthReadPermissionRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import dev.watchtracker.domain.cycle.band
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.AiGatewayClient
import dev.watchtracker.data.agent.ChatRoute
import dev.watchtracker.data.agent.chatRoute
import dev.watchtracker.data.HealthConnectSource
import dev.watchtracker.data.HealthSync
import dev.watchtracker.data.GoalStore
import dev.watchtracker.data.JournalStore
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.HistoryWindow
import dev.watchtracker.domain.AiPlan
import dev.watchtracker.domain.CoachContext
import dev.watchtracker.domain.AtomMemory
import dev.watchtracker.data.MemoryFact
import dev.watchtracker.data.MemoryStore
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collectLatest
import dev.watchtracker.domain.CoachTurn
import dev.watchtracker.domain.cleanAi
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.buddy.isConversation
import dev.watchtracker.domain.buddy.conversationThread
import dev.watchtracker.domain.buddy.conversationTitle
import dev.watchtracker.domain.JournalEntry
import kotlinx.coroutines.Job
import dev.watchtracker.domain.RawHealthData
import dev.watchtracker.domain.Scoring
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.widget.WidgetHealthAccess
import dev.watchtracker.widget.WidgetSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

sealed interface Phase {
    data object Loading : Phase

    /** Health Connect is missing or needs an update; [canInstall] is false on unsupported devices. */
    data class NeedsHealthConnect(val canInstall: Boolean) : Phase
    data object NeedsPermission : Phase
    data object Ready : Phase
    data class Error(val message: String) : Phase
}

data class UiState(
    val phase: Phase = Phase.Loading,
    // StateFlow and Compose compare states on the UI thread. During sync, check these
    // inexpensive fields before walking months of samples inside days and raw.
    val refreshing: Boolean = false,
    val reloadMessage: String? = null,
    /** The latest health check failed or returned only some readings. */
    val syncFailed: Boolean = false,
    val deletingAccount: Boolean = false,
    val deletionIssue: String? = null,
    val lastUpdated: Instant? = null,
    val days: List<DayMetrics> = emptyList(),
    val selectedDate: LocalDate = LocalDate.now(),
    val settings: UserSettings = UserSettings(),
    val missingTypes: Set<String> = emptySet(),
    val journal: List<JournalEntry> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val ai: AiState = AiState(),
    /** Latest raw readings (body composition, vitals) for the Body screen. */
    val raw: RawHealthData? = null,
    val bioAge: dev.watchtracker.domain.BioAge? = null,
    /** The full biological age report (groups, labs, coverage); [bioAge] carries the same number. */
    val bioReport: dev.watchtracker.domain.BioAgeReport? = null,
    val energy: dev.watchtracker.domain.EnergyScore? = null,
    val dataSource: DataSource = DataSource.SAMSUNG_HEALTH,
    val themeMode: dev.watchtracker.data.ThemeMode = dev.watchtracker.data.ThemeMode.AUTO,
    /** Sources that have written recent data to Health Connect (may include ones not selected). */
    val sourcesWithData: Set<DataSource> = emptySet(),
    val profile: dev.watchtracker.domain.UserProfile = dev.watchtracker.domain.UserProfile(),
    /** False until the user finishes the profile questions. */
    val profileDone: Boolean = true,
    /** The guided watch setup is open (after first onboarding with no data, or from Home). */
    val watchSetup: Boolean = false,
    /** The signed-in Google account, or null when the app is used without one. */
    val account: dev.watchtracker.data.auth.GoogleAccount? = null,
    val historyWindow: HistoryWindow = HistoryWindow.RECENT,
    val newHealthReads: Map<String, String> = emptyMap(),
) {
    val selectedDay: DayMetrics? get() = days.firstOrNull { it.date == selectedDate }
}

data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    val isError: Boolean = false,
    /** Tap-to-send answers offered under a coach message. */
    val quickReplies: List<String> = emptyList(),
    /** What Atom read before answering, built from the user's real data, one line each. */
    val steps: List<String> = emptyList(),
    /** Where that data came from, numbered under the reply. */
    val sources: List<String> = emptyList(),
    /** How long Atom thought before the first words; null while it's still thinking. */
    val thoughtMs: Long? = null,
    /** What Atom changed in the app for this reply ("Logged dal to Lunch, 220 kcal"). */
    val actions: List<String> = emptyList(),
    /** The buddy who wrote it (null for Atom's own replies or the user). */
    val author: String? = null,
    /** A small centred line between messages ("Messaged Diet Buddy"), not a reply. */
    val note: Boolean = false,
)

/** A single generated block of text (daily outlook, weekly summary). */
data class AiText(val text: String = "", val loading: Boolean = false, val error: String? = null)

internal enum class AtomData { CHATS, FILES, MEMORIES }

data class AiState(
    val configured: Boolean = false,
    val consent: Boolean = false,
    val chat: List<ChatMessage> = emptyList(),
    val replying: Boolean = false,
    val weekly: Map<LocalDate, AiText> = emptyMap(),
    val plans: Map<LocalDate, PlanState> = emptyMap(),
    val interviewDone: Boolean = false,
    /** Saved conversations, newest first; the open one is [conversationId]. */
    val conversations: List<dev.watchtracker.data.Conversation> = emptyList(),
    val conversationId: String? = null,
    /** Every buddy, built-in and the user's own. */
    val buddies: List<dev.watchtracker.domain.buddy.Buddy> = emptyList(),
    /** One continuous thread per buddy and per group, pinned first then most recent. */
    val threads: List<dev.watchtracker.domain.buddy.BuddyThread> = emptyList(),
    /** The open thread; [chat] holds its messages. */
    val threadId: String = "dm_atom",
    /** Last line of each thread, for the sidebar. */
    val previews: Map<String, String> = emptyMap(),
    /** The latest thing Atom learned about the user ("Overheard"). */
    val overheard: String? = null,
) {
    val thread: dev.watchtracker.domain.buddy.BuddyThread? get() = threads.firstOrNull { it.id == threadId }
    fun buddy(id: String?): dev.watchtracker.domain.buddy.Buddy? = buddies.firstOrNull { it.id == id }
    val ready: Boolean get() = consent && configured
}

/** The AI's structured plan for a day, as it loads. */
data class PlanState(val plan: AiPlan? = null, val loading: Boolean = false, val error: String? = null, val key: String = "")

class MainViewModel(app: Application) : AndroidViewModel(app), dev.watchtracker.ui.buddies.BuddyActions {

    private val store = SettingsStore(app)
    private val profileStore = dev.watchtracker.data.ProfileStore(app)
    private val accountStore = dev.watchtracker.data.auth.AccountStore(app)
    private val googleAuth = dev.watchtracker.data.auth.GoogleAuth()
    private val accountBackend: dev.watchtracker.data.auth.AccountBackend = dev.watchtracker.data.cloud.CloudAccountBackend(app)
    private val healthConnect = HealthConnectSource(app)
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private var raw: RawHealthData? = null
    // A profile or calculation edit does not turn a cache or partial read into a live sync.
    private var rawIsLive = false
    private var glucoseAllowed = false
    private val journalStore = JournalStore(app)
    private val goalStore = GoalStore(app)
    private val sync = HealthSync(app)
    private val chatStore = dev.watchtracker.data.ChatStore(app)
    private val memoryStore = MemoryStore.get(app)
    val localMemories: StateFlow<List<MemoryFact>> = memoryStore.facts
    private val memory get() = memoryStore.load()
    private var noteInsights: List<dev.watchtracker.domain.notes.NoteExtraction> = emptyList()
    private var lastMemoryUpdate = 0L
    private var memoryJob: Job? = null
    /** Shared with screens that call Atom directly (food estimates, workout plans). */
    val aiClient get() = ai

    private val ai = AiGatewayClient.forApp(app)
    private var chatJob: Job? = null

    /** Screens Atom asked to open; MainActivity follows them. */
    private val _navigation = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    val navigation: kotlinx.coroutines.flow.SharedFlow<String> = _navigation

    private val atomHost = object : dev.watchtracker.data.agent.AtomHost {
        override val context: android.content.Context get() = getApplication()
        override val foodAi = dev.watchtracker.data.food.FoodAi(ai)
        override fun days() = _state.value.days
        override fun journal() = _state.value.journal
        override fun saveJournal(entry: JournalEntry) = this@MainViewModel.saveJournal(entry)
        override fun settings() = _state.value.settings
        override fun updateSettings(settings: UserSettings) = this@MainViewModel.updateSettings(settings)
        override fun profile() = _state.value.profile
        override fun saveProfile(profile: dev.watchtracker.domain.UserProfile) = saveAccountProfile(profile)
        override fun open(screen: String) { _navigation.tryEmit(screen) }
    }
    private val atomTools by lazy { dev.watchtracker.data.agent.AtomTools(atomHost, zone) }
    private val buddyStore = dev.watchtracker.data.buddy.BuddyStore.get(app)
    private val harness by lazy {
        dev.watchtracker.data.agent.AgentHarness(ai, atomTools, buddyStore, context = { systemPrompt() }, curiosity = { gettingToKnow() }, actionRules = AGENT_RULES)
    }

    /** True once the user picks a date themselves; until then Home follows HomeDay.auto. */
    private var datePicked = false

    /** The automatic day was chosen from synced data this session, so refreshes can't flip it back. */
    private var daySettled = false

    // Only one visible refresh consumer. Signals wake it without queuing stale timer ticks.
    private val refreshClock = HealthRefresh()
    private val wakeRefresh = Channel<Unit>(Channel.CONFLATED)
    private var widgetAccess: WidgetHealthAccess.Grant? = null
    private var resumePending = false
    private var inspectNewReads = true

    /** How many days are loaded; grows when the user picks an older date in the calendar. */
    private var windowDays = store.historyWindow.days

    private val _state = MutableStateFlow(
        UiState(
            settings = dev.watchtracker.domain.Personalise.scoringSettings(profileStore.profile(), store.settings()),
            profile = profileStore.profile(),
            profileDone = profileStore.onboarded,
            account = accountStore.load(),
            // publish() reads the journal on IO before the first Ready state.
            goals = goalStore.load(),
            dataSource = store.dataSource,
            themeMode = store.themeMode,
            historyWindow = store.historyWindow,
            ai = AiState(
                configured = ai.isConfigured,
                consent = store.aiConsent,
                interviewDone = store.interviewDone,
                conversations = chatStore.load(),
            ),
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        // Import the old single chat only on first creation. An intentionally cleared inbox must stay empty.
        val firstInbox = buddyStore.thread("dm_${dev.watchtracker.domain.buddy.Buddies.ATOM}") == null
        val atomThread = buddyStore.directThread(dev.watchtracker.domain.buddy.Buddies.ATOM)
        if (firstInbox && buddyStore.messages(atomThread.id).isEmpty()) {
            _state.value.ai.conversations.firstOrNull()?.let { c ->
                buddyStore.saveThread(atomThread, c.messages.map { dev.watchtracker.data.buddy.ThreadMessage(null, it) })
            }
        }
        updateAi { it.copy(threadId = atomThread.id, chat = threadChat(atomThread.id)) }
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(buddyStore.buddies, buddyStore.threads) { b, t -> b to t }.collect { (buddies, threads) ->
                updateAi { a ->
                    val ordered = threads.map { it.first }.sortedWith(compareByDescending<dev.watchtracker.domain.buddy.BuddyThread> { it.pinned }.thenByDescending { it.updatedAt })
                    val previews = threads.associate { (t, m) -> t.id to (m.lastOrNull { !it.note }?.let { x -> (if (x.message.fromUser) "You: " else "") + x.message.text.replace("**", "").replace(Regex("^\\s*\\[[^]]{1,40}]:?\\s*"), "").lineSequence().firstOrNull().orEmpty() } ?: "") }
                    // A routine wrote into the open thread from the background: show it.
                    val stored = threads.firstOrNull { it.first.id == a.threadId }?.second
                    val chat = if (!a.replying && stored != null && stored.size > a.chat.size) stored.map(::toChat) else a.chat
                    a.copy(buddies = buddies, threads = ordered, previews = previews, chat = chat)
                }
            }
        }
        // Re-arm the timer after any edit, including changes made by scheduled routines.
        viewModelScope.launch {
            localMemories.collectLatest { facts ->
                val latest = facts.filter { it.isActive() }.maxByOrNull { it.learnedAt }
                updateAi { it.copy(overheard = latest?.text?.replace(Regex("^\\[[^]]*]\\s*"), "")) }
                val next = facts.mapNotNull { it.expiresAt }.minOrNull() ?: return@collectLatest
                kotlinx.coroutines.delay((next - System.currentTimeMillis()).coerceAtLeast(0L))
                withContext(Dispatchers.IO) { memoryStore.pruneExpired() }
            }
        }
        viewModelScope.launch(Dispatchers.Default) { dev.watchtracker.ui.atom.AtomTexture.warmUp() }
        // New lab results move biological age: recompute it everywhere at once.
        viewModelScope.launch {
            // First access reads and parses the local records. Keep collection on Main.
            val records = withContext(Dispatchers.IO) { dev.watchtracker.data.records.HealthRecordStore.get(app) }
            records.reports.collect {
                val data = raw ?: return@collect
                val s = _state.value
                if (s.days.isEmpty()) return@collect
                val (bio, report) = withContext(Dispatchers.Default) { bioAgeOf(s.days, data, s.settings) }
                if (raw !== data || s.settings != _state.value.settings) return@collect
                _state.update { it.copy(bioAge = bio, bioReport = report) }
            }
        }
        // Track changes while stopped, but never start a provider read from this collector.
        viewModelScope.launch {
            val vitals = withContext(Dispatchers.IO) { dev.watchtracker.data.watch.WatchVitalsStore.get(app) }
            vitals.entries.drop(1).collect {
                refreshClock.watchPending = true
                wakeRefresh.trySend(Unit)
            }
        }
        viewModelScope.launch { dev.watchtracker.data.notes.NoteInsights.observe(app).collect { noteInsights = it } }
        viewModelScope.launch { profileStore.changes.collect { p -> p?.let(::applyProfile) } }
        viewModelScope.launch {
            accountStore.account.collect { account ->
                _state.update { it.copy(account = account, deletionIssue = null, ai = it.ai.copy(configured = ai.isConfigured)) }
            }
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            dev.watchtracker.data.food.FoodStore(app).entries.drop(1).collect {
                WidgetSync.refreshNutrition(app)
            }
        }
    }

    /** Called by the activity for exactly the STARTED interval, including multi-window use. */
    internal suspend fun syncWhileStarted() {
        HealthRefresh.foreground.incrementAndGet()
        refreshClock.checkAccess = true
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val now = java.time.ZonedDateTime.now(zone)
                val today = now.toLocalDate()
                val delay = refreshClock.delayMs(SystemClock.elapsedRealtime(), today, now.zone, resumePending)
                if (!refreshClock.checkAccess && delay > 0) {
                    if (refreshClock.blocked) wakeRefresh.receive()
                    else {
                        val midnight = today.plusDays(1).atStartOfDay(now.zone)
                        val rollover = java.time.Duration.between(now, midnight).toMillis() + 1_000L
                        withTimeoutOrNull(minOf(delay, rollover)) { wakeRefresh.receive() }
                    }
                    continue
                }
                val resume = resumePending
                resumePending = false
                refreshClock.checkAccess = false
                refreshOnce(resume, today, now.zone)
            }
        } finally {
            HealthRefresh.foreground.decrementAndGet()
            _state.update { it.copy(refreshing = false) }
        }
    }

    /** Re-evaluate setup and retry after an explicit permission or provider action. */
    fun start() {
        inspectNewReads = true
        refreshClock.checkAccess = true
        load()
    }

    private fun widgetPermission(allowed: Boolean) {
        try {
            WidgetSync.backgroundAccess(getApplication(), allowed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Background scheduling is optional. Retry on the next foreground grant check.
        }
    }

    private fun clearReadings(phase: Phase) {
        dev.watchtracker.data.social.SocialSync.clearReadings(getApplication())
        raw = null
        rawIsLive = false
        widgetAccess = null
        _state.update { it.copy(phase = phase, days = emptyList(), raw = null, bioAge = null, bioReport = null,
            energy = null, lastUpdated = null, sourcesWithData = emptySet(), refreshing = false, syncFailed = false,
            reloadMessage = null) }
    }

    private suspend fun needsAccess() {
        widgetPermission(false)
        refreshClock.denied()
        updateGlucoseAccess(emptySet())
        clearReadings(Phase.NeedsPermission)
        WidgetSync.observeAccess(getApplication(), null)
    }

    private fun reviewAccess(granted: Set<String>) {
        if (!inspectNewReads) return
        val current = _state.value
        val previous = store.knownHealthReads
        val update = dev.watchtracker.data.healthAccessUpdate(
            previous, healthConnect.supportedReads(), granted,
            if (current.profileDone) current.profile.goals else emptySet(),
        )
        if (previous != update.known) store.knownHealthReads = update.known
        _state.update { it.copy(newHealthReads = update.offered) }
        inspectNewReads = false
    }

    // The cached permission list predates a trip to Health Connect. Hide old readings
    // immediately on revocation, even when a refresh fails or a previous load is in flight.
    private fun updateGlucoseAccess(granted: Set<String>) {
        glucoseAllowed = androidx.health.connect.client.permission.HealthPermission.getReadPermission(
            androidx.health.connect.client.records.BloodGlucoseRecord::class) in granted
        if (!glucoseAllowed) {
            _state.update { it.copy(raw = it.raw?.withoutGlucose(), missingTypes = it.missingTypes + "Blood glucose") }
        }
    }

    private fun RawHealthData.withoutGlucose() =
        if (bloodGlucose.isEmpty() && "Blood glucose" in missingTypes) this
        else copy(bloodGlucose = emptyList(), missingTypes = missingTypes + "Blood glucose")

    /** Re-checks setup after the user returns from Samsung Health / Health Connect, and keeps data fresh. */
    fun onResume() {
        // Wall-clock expiry may have passed while the phone was asleep.
        viewModelScope.launch(Dispatchers.IO) { memoryStore.pruneExpired() }
        if (_state.value.lastUpdated?.isBefore(Instant.now().minusSeconds(30 * 60)) == true) daySettled = false
        resumePending = true
        refreshClock.checkAccess = true
        wakeRefresh.trySend(Unit)
    }

    fun dismissHealthUpdate() {
        _state.update { it.copy(newHealthReads = emptyMap()) }
    }

    fun onPermissionsResult(granted: Set<String>) {
        updateGlucoseAccess(granted)
        // The result may describe just the requested subset. Always inspect all current grants.
        start()
    }

    fun refresh() {
        if (_state.value.phase == Phase.Ready) load()
    }

    fun setThemeMode(mode: dev.watchtracker.data.ThemeMode) {
        store.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setHistoryWindow(window: HistoryWindow) {
        if (window == _state.value.historyWindow) return
        store.historyWindow = window
        val today = LocalDate.now(zone)
        val first = today.minusDays(window.days - 1L)
        _state.update { it.copy(historyWindow = window,
            selectedDate = if (it.selectedDate < first) today else it.selectedDate) }
        if (windowDays != window.days) {
            windowDays = window.days
            load()
        }
    }

    /** Makes sure at least [days] days are loaded (Trends 90D / 1Y), reading older history if needed. */
    fun ensureDays(days: Int) {
        val wanted = days.coerceIn(DAYS, maxOf(MAX_DAYS, _state.value.historyWindow.days))
        if (wanted <= windowDays) return
        windowDays = wanted
        load()
    }

    /** Switches the single active data source and re-reads everything from it. */
    fun selectDataSource(source: DataSource) {
        if (source == _state.value.dataSource) return
        store.dataSource = source
        _state.update { it.copy(dataSource = source) }
        refresh()
    }

    /**
     * Selects a day. Picking one older than what's loaded widens the window (up to a year) and
     * re-reads Health Connect, keeping 30 extra days before it so recovery has a baseline.
     */
    fun selectDate(date: LocalDate) {
        datePicked = true
        _state.update { it.copy(selectedDate = date) }
        // The extra month in days is a scoring baseline, not a fully covered display window.
        val needed = java.time.temporal.ChronoUnit.DAYS.between(date, LocalDate.now(zone)).toInt() + 1
        ensureDays(needed)
    }

    /** Profile saved (onboarding or edit): age and sex feed scoring, so days are rebuilt. */
    fun saveAccountProfile(profile: dev.watchtracker.domain.UserProfile) {
        profileStore.save(profile)
        applyProfile(profile)
    }

    private fun applyProfile(profile: dev.watchtracker.domain.UserProfile) {
        val current = _state.value
        val settings = dev.watchtracker.domain.Personalise.scoringSettings(profile, store.settings())
        if (settings.age != current.settings.age) store.save(settings)
        // ProfileStore emits before onboarding has finished saving goals and preferences.
        // Only profileFinished should dismiss setup and decide whether to start watch pairing.
        _state.update { it.copy(profile = profile, settings = settings) }
        if (settings != current.settings) raw?.let { data -> viewModelScope.launch { publish(data, live = rawIsLive) } }
    }

    /** True when this build has a Google OAuth client ID, so "Continue with Google" can show. */
    val googleSignInAvailable: Boolean get() = googleAuth.isConfigured

    /**
     * Runs Google sign-in from [activity] and keeps the account on success. The ID token goes to
     * [accountBackend] once and is then dropped. Failures come back as [GoogleAuthError].
     */
    suspend fun signInWithGoogle(activity: android.content.Context): Result<dev.watchtracker.data.auth.GoogleAccount> =
        googleAuth.signIn(activity).mapCatching { signIn ->
            accountBackend.exchange(signIn.idToken).exceptionOrNull()?.let { failure ->
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                throw dev.watchtracker.data.auth.GoogleAuthError.Unknown(failure)
            }
            accountStore.save(signIn.account)
            signIn.account
        }

    fun deleteCloudAccount(context: android.content.Context) {
        if (_state.value.deletingAccount) return
        val current = accountStore.load() ?: return
        _state.update { it.copy(deletingAccount = true, deletionIssue = null) }
        // The sheet can disappear on rotation or as soon as Cloud clears the account.
        // Keep the request and the credential cleanup together outside its composition.
        viewModelScope.launch {
            val app = getApplication<Application>()
            try {
                val confirmation = googleAuth.signIn(context).getOrThrow()
                check(current.sub == confirmation.account.sub && current.sub == accountStore.load()?.sub)
                dev.watchtracker.data.cloud.Cloud.get(app).deleteAccount(confirmation.idToken)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { dev.watchtracker.data.workout.ActivityEfforts.clear(app.noBackupFilesDir, current.sub) }
                    runCatching { dev.watchtracker.ui.components.ProfilePhoto.save(app, current, null) }
                }
                googleAuth.signOut(app)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: dev.watchtracker.data.auth.GoogleAuthError.Cancelled) {
                _state.update { it.copy(deletionIssue = "Verification canceled. Nothing was deleted.") }
            } catch (_: Exception) {
                _state.update { it.copy(deletionIssue = "Couldn’t confirm deletion. Check your connection and verify the same Google account.") }
            } finally {
                _state.update { it.copy(deletingAccount = false) }
            }
        }
    }

    fun signOut(context: android.content.Context) {
        viewModelScope.launch {
            googleAuth.signOut(context)
            store.atomServerMemory = false
            accountStore.clear()
            // Friends belong to the account: forget them on this phone and end the cloud session.
            dev.watchtracker.data.social.SocialRepository.get(context).forget()
            runCatching { (accountBackend as? dev.watchtracker.data.cloud.CloudAccountBackend)?.signOut() }
            // With no account the app goes back to the tour and Google sign-in; health data stays.
            _state.update { it.copy(account = null) }
        }
    }

    fun profileFinished(profile: dev.watchtracker.domain.UserProfile) {
        val firstTime = !_state.value.profileDone
        val noData = _state.value.days.none { it.hrSamples.isNotEmpty() || it.sleep != null || it.steps != null }
        _state.update { it.copy(profileDone = true, watchSetup = it.watchSetup || (firstTime && noData)) }
        applyProfile(profile)
        viewModelScope.launch {
            val selectedGoals = withContext(Dispatchers.IO) { goalStore.load() }
            _state.update { it.copy(goals = selectedGoals) }
        }
    }

    fun openWatchSetup() = _state.update { it.copy(watchSetup = true) }

    fun closeWatchSetup() {
        _state.update { it.copy(watchSetup = false, dataSource = store.dataSource) }
        refresh()
    }

    fun updateSettings(settings: UserSettings) {
        store.save(settings)
        _state.update { it.copy(settings = settings) }
        raw?.let { data -> viewModelScope.launch { publish(data, live = rawIsLive) } }
    }

    fun reloadHealthData() = load(fullRead = true)

    private fun load(fullRead: Boolean = false) {
        // An explicit change while a pass is in flight must run afterwards. Multiple changes
        // coalesce into the latest source, day and window; a full rebuild flag survives too.
        refreshClock.request(fullRead)
        wakeRefresh.trySend(Unit)
    }

    private suspend fun refreshOnce(resume: Boolean, today: LocalDate, area: ZoneId) {
        val request = refreshClock.takeRequest()
        val fullRead = request.fullRead
        var checkedGrants = false
        try {
            val status = HealthConnectSource.sdkStatus(getApplication())
            if (status != HealthConnectClient.SDK_AVAILABLE) {
                // An unavailable or updating provider cannot confirm revocation. Keep the periodic
                // work armed, hide unverified readings and recheck the provider with backoff.
                refreshClock.failed(SystemClock.elapsedRealtime(), request)
                updateGlucoseAccess(emptySet())
                clearReadings(Phase.NeedsHealthConnect(status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED))
                WidgetSync.observeAccess(getApplication(), null)
                return
            }
            val granted = healthConnect.grantedPermissions()
            checkedGrants = true
            updateGlucoseAccess(granted)
            reviewAccess(granted)
            val scope = healthConnect.grantScope(granted)
            if (scope == null) {
                needsAccess()
                return
            }
            widgetPermission(healthConnect.backgroundGranted(granted))
            val changed = widgetAccess?.let { it.scope != scope } == true
            refreshClock.granted(changed)
            if (changed) clearReadings(Phase.Loading)
            widgetAccess = WidgetSync.observeAccess(getApplication(), scope)
            if (!changed && !request.explicit &&
                refreshClock.delayMs(SystemClock.elapsedRealtime(), today, area, resume) > 0) {
                // A grant-only check during backoff must preserve a failed full reload.
                refreshClock.defer(request)
                return
            }
            refreshClock.watchPending = false
            val window = windowDays + BASELINE_DAYS
            val source = store.dataSource
            val previous = _state.value
            val selected = previous.selectedDate.takeIf { datePicked }
            _state.update { it.copy(refreshing = true, dataSource = source, reloadMessage = null,
                phase = if (it.days.isEmpty()) Phase.Loading else it.phase) }
            // Avoid reassembling and rescoring the same cache before every automatic poll.
            fun outdated() = area != zone || today != LocalDate.now(area) || source != store.dataSource ||
                window != windowDays + BASELINE_DAYS
            if (request.explicit || raw?.zone != area || previous.dataSource != source || previous.days.lastOrNull()?.date != today) {
                sync.cached(window, area, source, scope)?.let { cached ->
                    if (outdated()) {
                        load(fullRead)
                        return
                    }
                    rawIsLive = false
                    raw = cached
                    publish(cached, live = false, window = window)
                }
            }
            if (outdated()) {
                load(fullRead)
                return
            }
            var partial = false
            val data = sync.sync(window, area, source, fullRead = fullRead, selectedDate = selected,
                automatic = !request.explicit, expectedScope = scope) { partial = true }
            if (outdated()) {
                load(fullRead && partial)
                return
            }
            // Keep a complete display and all downstream snapshots through incomplete reads.
            if (!partial || raw == null || previous.lastUpdated == null) {
                rawIsLive = !partial
                raw = data
                publish(data, live = !partial, window = window)
            }
            val checked = Instant.now()
            _state.update {
                it.copy(refreshing = false, syncFailed = partial,
                    lastUpdated = if (partial) it.lastUpdated else checked,
                    reloadMessage = when {
                        partial -> "Some readings are missing. Retrying automatically."
                        fullRead -> "Health Connect data reloaded"
                        else -> null
                    })
            }
            if (partial) refreshClock.failed(SystemClock.elapsedRealtime(), request)
            else {
                daySettled = true
                refreshClock.success(SystemClock.elapsedRealtime(), today, area)
            }
        } catch (cancelled: CancellationException) {
            // A permission dialog or activity switch can stop us mid-read. Keep the latest request.
            refreshClock.interrupted(request)
            throw cancelled
        } catch (_: HealthReadPermissionRequired) {
            currentCoroutineContext().ensureActive()
            needsAccess()
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            refreshClock.failed(SystemClock.elapsedRealtime(), request)
            if (!checkedGrants || failure is SecurityException) {
                updateGlucoseAccess(emptySet())
                clearReadings(Phase.Error("Couldn’t verify Health Connect access. Retrying automatically."))
                WidgetSync.observeAccess(getApplication(), null)
                if (checkedGrants) refreshClock.checkAccess = true
                return
            }
            _state.update {
                if (it.days.isNotEmpty()) {
                    it.copy(phase = Phase.Ready, refreshing = false, syncFailed = true,
                        reloadMessage = "Showing saved readings. Retrying automatically.")
                } else it.copy(phase = Phase.Error("Couldn’t read Health Connect. Retrying automatically."),
                    refreshing = false, syncFailed = true)
            }
        }
    }

    private suspend fun publish(
        data: RawHealthData,
        live: Boolean,
        window: Int = windowDays + BASELINE_DAYS,
    ) {
        val previous = _state.value
        val settings = previous.settings
        val access = widgetAccess
        // A settings save can rescore while a cached or live read is still being processed.
        // Only the current pair of inputs may publish scores or trigger downstream work.
        fun superseded() = raw !== data || _state.value.settings != settings
        val today = LocalDate.now(zone)
        val (days, publishedData) = withContext(Dispatchers.Default) {
            // Cached and live reads commonly return equal lists in different instances.
            // Compare here once so unchanged data keeps its identity through recompositions.
            val scored = Scoring.buildDays(data, settings, today, window)
            val retainedDays = if (previous.days == scored) previous.days else scored
            retainedDays to (previous.raw?.takeIf { it == data } ?: data)
        }
        if (superseded()) return
        val journal = withContext(Dispatchers.IO) { journalStore.load() }
        val (bioPair, energy) = withContext(Dispatchers.Default) {
            bioAgeOf(days, data, settings) to
                dev.watchtracker.domain.SamsungMerge.energy(
                    runCatching { dev.watchtracker.domain.EnergyModel.forDay(days, today, zone) }.getOrNull(),
                    days,
                    today,
                )
        }
        if (superseded()) return
        val visibleData = if (glucoseAllowed) publishedData else publishedData.withoutGlucose()
        _state.update {
            it.copy(
                phase = Phase.Ready,
                days = days,
                // A journal edit made during scoring takes precedence over the disk snapshot.
                journal = if (it.journal === previous.journal) journal else it.journal,
                raw = visibleData,
                bioAge = bioPair.first,
                bioReport = bioPair.second,
                energy = energy,
                missingTypes = visibleData.missingTypes,
                sourcesWithData = data.originsWithData.mapNotNull(DataSource::ofPackage).toSet(),
                selectedDate = dev.watchtracker.domain.HomeDay.select(it.selectedDate, datePicked, daySettled, days, today, java.time.LocalTime.now(zone).hour),
            )
        }
        if (live) {
            refreshCycleBrief(days)
            val app = getApplication<Application>()
            viewModelScope.launch(Dispatchers.Default) { runCatching { dev.watchtracker.notify.AlertNotifier.check(app, days, settings) } }
            viewModelScope.launch(Dispatchers.IO) { runCatching { dev.watchtracker.data.agent.RoutineRunner.run(app, days, zone) } }
        }
        // Widgets always show real, fully synced data, never the debug QA preview.
        if (live && access != null) withContext(Dispatchers.IO) {
            WidgetSync.publish(getApplication(), access,
                WidgetSync.snapshotOf(days, today, data.activity[today], data.zone), bioPair.second)
        }
        if (superseded()) return
        if (live && store.atomServerMemory) uploadToCloud(days, bioPair.first, energy)
        // Friends: today's shared summary (only what the user shares with someone; throttled, in the background).
        if (live && access != null) dev.watchtracker.data.social.SocialSync.onDays(getApplication(), days, access.scope)
    }

    /** Turns the server memory path on or off; switching on uploads what's loaded right away. */
    fun setAtomServerMemory(on: Boolean) {
        store.atomServerMemory = on
        val s = _state.value
        if (on && s.days.isNotEmpty()) uploadToCloud(s.days, s.bioAge, s.energy)
    }

    /** Sends the day summaries and profile card Atom's server memory reads. Failures only log. */
    private fun uploadToCloud(days: List<DayMetrics>, bio: dev.watchtracker.domain.BioAge?, energy: dev.watchtracker.domain.EnergyScore?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (_state.value.account == null || !store.atomServerMemory) return@launch
                val cloud = dev.watchtracker.data.cloud.CloudSync(getApplication())
                cloud.uploadProfile(_state.value.profile, _state.value.settings)
                cloud.uploadDays(days, bio, energy)
            }.onFailure { android.util.Log.w("CloudSync", "upload failed", it) }
        }
    }

    // ---- Journal ---------------------------------------------------------------------------

    fun saveJournal(entry: JournalEntry) {
        val updated = _state.value.journal.filter { it.date != entry.date } + entry
        _state.update { it.copy(journal = updated.sortedBy { e -> e.date }) }
        viewModelScope.launch(Dispatchers.IO) { journalStore.save(updated) }
    }

    // ---- AI coach --------------------------------------------------------------------------

    fun setAiConsent(consent: Boolean) {
        store.aiConsent = consent
        updateAi { it.copy(consent = consent) }
    }

    fun setAiKey(key: String) {
        store.aiKey = key
        updateAi { it.copy(configured = ai.isConfigured) }
    }

    /**
     * Existing chats can open with a daily check-in. A new thread waits for the first message.
     */
    fun onCoachOpened() {
        val s = _state.value
        if (!s.ai.ready || s.ai.replying || s.phase != Phase.Ready) return
        val date = LocalDate.now(zone)
        val atom = s.ai.buddy(dev.watchtracker.domain.buddy.Buddies.ATOM) ?: return
        if (atom.routines.none { it.enabled && date.dayOfWeek in it.days && it.endDate?.isBefore(date) != true }) return
        val today = date.toString()
        when {
            // The interview and the daily check-in belong to Atom's own thread only.
            s.ai.threadId != "dm_${dev.watchtracker.domain.buddy.Buddies.ATOM}" -> Unit
            s.ai.chat.isEmpty() -> Unit
            s.ai.interviewDone && store.lastCheckIn != today && s.ai.threadId == "dm_${dev.watchtracker.domain.buddy.Buddies.ATOM}" -> {
                store.lastCheckIn = today
                coachTurn(null)
            }
        }
    }

    /** Re-runs the interview so the user can rethink their goals from scratch. */
    fun restartInterview() {
        store.interviewDone = false
        saveConversation()
        buddyStore.thread("dm_${dev.watchtracker.domain.buddy.Buddies.ATOM}")?.let { buddyStore.saveThread(it, emptyList()) }
        updateAi { it.copy(interviewDone = false, chat = emptyList(), threadId = "dm_${dev.watchtracker.domain.buddy.Buddies.ATOM}") }
        coachTurn(null)
    }

    fun deleteGoal(id: String) {
        val goals = _state.value.goals.filter { it.id != id }
        _state.update { it.copy(goals = goals) }
        viewModelScope.launch(Dispatchers.IO) { goalStore.save(goals) }
    }

    /**
     * What Atom actually reads for a reply, as short lines from the user's own data, and the
     * sources behind them. Only lines with real values are included.
     */
    private fun readTrace(): Pair<List<String>, List<String>> {
        val s = _state.value
        val today = LocalDate.now(zone)
        val recent = s.days.filter { it.date > today.minusDays(14) && it.date <= today }
        val steps = mutableListOf<String>()
        val sources = linkedSetOf<String>()
        val watch = s.sourcesWithData.firstOrNull()?.title ?: "Health Connect"
        val nights = recent.count { it.sleep != null }
        steps += if (nights > 0) "Read $nights of the last 14 nights of sleep" else "Checked the last 14 nights, no sleep tracked yet"
        if (nights > 0 || recent.isNotEmpty()) sources += watch
        recent.lastOrNull { it.sleep != null }?.sleep?.let { sl ->
            val m = sl.asleep.toMinutes(); steps += "Last night: ${m / 60}h ${m % 60}m asleep, ${sl.performance}% of need"
        }
        recent.lastOrNull { it.recovery != null }?.let { d ->
            val avg = recent.mapNotNull { it.recovery }.average().roundToInt()
            steps += "Recovery ${d.recovery}% vs your ${avg}% average"
        }
        recent.lastOrNull { it.restingHr != null || it.hrv != null }?.let { d ->
            steps += listOfNotNull(d.restingHr?.let { "resting HR $it bpm" }, d.hrv?.let { "HRV ${it.roundToInt()} ms" }).joinToString(", ").replaceFirstChar { it.uppercase() }
        }
        recent.lastOrNull { it.strain != null }?.strain?.let { steps += "Strain ${"%.1f".format(java.util.Locale.US, it)} on the latest day" }
        s.days.lastOrNull { it.date == today }?.steps?.takeIf { it > 0 }?.let { steps += "%,d steps so far today".format(java.util.Locale.US, it) }
        val workouts = recent.filter { it.date > today.minusDays(7) }.sumOf { it.workouts.size }
        if (workouts > 0) steps += "$workouts workout${if (workouts > 1) "s" else ""} this week"
        runCatching {
            val entries = dev.watchtracker.data.food.FoodStore(getApplication()).forDay(today, zone)
            if (entries.isNotEmpty()) {
                val t = dev.watchtracker.data.food.FoodTotals.of(entries)
                steps += "Today's food: ${t.kcal.roundToInt()} kcal, ${t.protein.roundToInt()} g protein"
                sources += "Food log"
            }
        }
        if (canUseCycleBrief() && cycleBrief.isNotBlank()) {
            cycleBrief.lines().firstOrNull { it.startsWith("Cycle day") }?.let { steps += it.trimEnd('.') }
            sources += "Cycle log"
        }
        if (s.journal.isNotEmpty()) sources += "Journal"
        if (s.goals.isNotEmpty()) { steps += "Checked ${s.goals.size} goal${if (s.goals.size > 1) "s" else ""}"; sources += "Goals" }
        if (memory.isNotEmpty()) { steps += "Recalled ${memory.size} thing${if (memory.size > 1) "s" else ""} you told me"; sources += "Atom memory" }
        return steps.take(8) to sources.toList()
    }

    /** Puts an empty reply in place and reveals the trace a line at a time while Atom thinks. */
    private fun startThinking(history: List<ChatMessage>): Pair<Long, Pair<List<String>, List<String>>> {
        val started = System.currentTimeMillis()
        val trace = readTrace()
        updateAi { it.copy(chat = history + ChatMessage(false, "", sources = trace.second), replying = true) }
        viewModelScope.launch {
            for (i in trace.first.indices) {
                kotlinx.coroutines.delay(if (i == 0) 150L else 420L)
                val last = _state.value.ai.chat.lastOrNull() ?: break
                if (last.fromUser || last.thoughtMs != null || last.text.isNotEmpty()) break
                updateAi { a -> a.copy(chat = a.chat.dropLast(1) + last.copy(steps = trace.first.take(i + 1))) }
            }
        }
        return started to trace
    }

    /** One structured coach turn (interview or check-in): message, quick replies, goal changes. */
    private fun coachTurn(userText: String?) {
        val history = _state.value.ai.chat.withQuestion(userText)
        val (started, trace) = startThinking(history)
        chatJob = viewModelScope.launch {
            try {
                val rules = if (_state.value.ai.interviewDone) CoachTurn.CHECKIN_RULES else CoachTurn.INTERVIEW_RULES
                val transcript = history.joinToString("\n") { (if (it.fromUser) "USER: " else "COACH: ") + it.text }
                val prompt = if (transcript.isBlank()) "Begin." else "CONVERSATION SO FAR:\n$transcript\n\nReply as COACH."
                val style = buddyStore.buddy(dev.watchtracker.domain.buddy.Buddies.ATOM)?.personality
                val system = systemPrompt() + "\n\n" + style?.prompt(includeCustom = false).orEmpty() + "\n\n" + rules.trimIndent()
                val preference = style?.customPreference().orEmpty()
                val json = ai.generateJson(system, if (preference.isBlank()) prompt else "$preference\n\n$prompt", "coach_turn", CoachTurn.SCHEMA)
                val turn = CoachTurn.parse(json, LocalDate.now(zone), _state.value.goals)
                applyGoals(turn)
                if (turn.interviewDone && !_state.value.ai.interviewDone) {
                    store.interviewDone = true
                    store.lastCheckIn = LocalDate.now(zone).toString()
                }
                updateAi { a ->
                    a.copy(
                        chat = a.chat.dropLast(1) + ChatMessage(
                            false, turn.message.cleanAi(), quickReplies = turn.quickReplies.map { it.cleanAi() },
                            steps = trace.first, sources = trace.second, thoughtMs = System.currentTimeMillis() - started,
                        ),
                        interviewDone = a.interviewDone || turn.interviewDone,
                    )
                }
            } catch (e: Exception) {
                updateAi { a -> a.copy(chat = a.chat.dropLast(1) + ChatMessage(false, e.message ?: "Atom is unavailable.", isError = true)) }
            } finally {
                updateAi { it.copy(replying = false) }
                saveConversation()
                updateMemory()
            }
        }
    }

    private fun applyGoals(turn: CoachTurn) {
        if (turn.goals.isEmpty() && turn.removeGoalIds.isEmpty()) return
        val updated = (_state.value.goals.filter { g -> g.id !in turn.removeGoalIds && turn.goals.none { it.id == g.id } } + turn.goals)
        _state.update { it.copy(goals = updated) }
        viewModelScope.launch(Dispatchers.IO) { goalStore.save(updated) }
    }

    fun sendAttachment(
        threadId: String,
        text: String,
        file: dev.watchtracker.data.CoachAttachment,
        finish: (String?) -> Unit,
    ) {
        val current = _state.value.ai
        if (current.threadId != threadId || !current.ready || current.replying || current.thread?.isGroup == true) {
            finish("File not sent. Return to this chat to try again.")
            return
        }
        val buddyId = current.thread?.buddyIds?.singleOrNull() ?: current.threadId.removePrefix("dm_")
        val prompt = text.trim().ifBlank { "Summarize the important details in this file." }
        val previous = current.chat.filterNot { it.isError }
        val started = System.currentTimeMillis()
        val step = "Reading " + if (file.pdf) "PDF" else "image"
        // A blank placeholder is excluded from saved conversations. Only insert the
        // user's actual turn once review succeeds, so a retry cannot duplicate it.
        val pending = ChatMessage(false, "", steps = listOf(step))
        val turn = ChatMessage(true, "${file.label}\n$prompt")
        updateAi { it.copy(chat = previous + pending, replying = true) }
        chatJob = viewModelScope.launch {
            var accepted = false
            var error = "Sending stopped. Your attachment is ready to retry."
            try {
                val style = buddyStore.buddy(buddyId)?.personality
                val answer = ai.reviewAttachment(style?.prompt(includeCustom = false).orEmpty() + "\n\n" + prompt, file)
                val active = _state.value.ai
                if (active.threadId != threadId || active.chat.lastOrNull() !== pending) return@launch
                accepted = true
                finish(null)
                updateAi { it.copy(chat = previous + turn + pending) }
                reveal(answer.cleanAi(), started, listOf(step), emptyList(), author = buddyId)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = (failure as? dev.watchtracker.data.AiException)?.message
                    ?: "Couldn’t send the file. Check your connection and try again."
            } finally {
                val active = _state.value.ai
                if (!accepted) {
                    if (active.threadId == threadId && active.chat.lastOrNull() === pending) {
                        updateAi { it.copy(chat = previous, replying = false) }
                    }
                    finish(error)
                } else if (active.threadId == threadId && active.chat.getOrNull(previous.size) === turn) {
                    updateAi { it.copy(replying = false) }
                    saveConversation()
                }
            }
        }
    }

    fun sendToCoach(text: String) {
        val message = text.trim()
        if (message.isEmpty() || _state.value.ai.replying) return
        val current = _state.value.ai
        val thread = current.thread
        val buddyId = thread?.buddyIds?.singleOrNull() ?: dev.watchtracker.domain.buddy.Buddies.ATOM
        val route = chatRoute(message, current.interviewDone, atom = buddyId == dev.watchtracker.domain.buddy.Buddies.ATOM)
        val history = current.chat.withQuestion(message)
        when {
            thread?.isGroup == true -> groupReply(history, visualOnly = route == ChatRoute.VISUAL)
            route == ChatRoute.INTERVIEW -> coachTurn(message)
            else -> agentReply(history, buddyId, visualOnly = route == ChatRoute.VISUAL)
        }
    }

    /**
     * Atom as an agent: the model may call [dev.watchtracker.data.agent.AtomTools] (log food,
     * water, caffeine, journal, medicines, status, schedule, alarm, profile, memory, read data,
     * open screens) as many times as it needs, up to [MAX_TOOL_ROUNDS], before answering. Each
     * tool run shows up live in the thinking trace, and whatever changed is listed under the reply.
     */
    private fun agentReply(history: List<ChatMessage>, buddyId: String, visualOnly: Boolean) {
        val buddy = buddyStore.buddy(buddyId) ?: return
        val (started, trace) = startThinking(history)
        chatJob = viewModelScope.launch {
            val actions = mutableListOf<String>()
            val liveSteps = trace.first.toMutableList()
            try {
                val transcript = history.filterNot { it.note }.map { dev.watchtracker.data.agent.AgentHarness.Turn(if (it.fromUser) null else it.author ?: buddyId, it.text) }
                val answer = harness.reply(buddy, transcript, visualOnly = visualOnly) { e -> onAgentEvent(e, liveSteps, actions) }
                    .ifBlank { if (actions.isNotEmpty()) "Done." else "I couldn't finish that. Try asking another way." }
                reveal(answer.cleanAi(), started, liveSteps, actions, author = buddyId.takeIf { it != dev.watchtracker.domain.buddy.Buddies.ATOM })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                updateAi { a -> a.copy(chat = a.chat.dropLast(1) + ChatMessage(false, e.message ?: "Atom is unavailable.", isError = actions.isEmpty(), actions = actions.toList())) }
            } finally {
                updateAi { it.copy(replying = false) }
                saveConversation()
                if (!visualOnly) updateMemory()
            }
        }
    }

    /**
     * A group turn: the harness's selector picks who answers, and each buddy's reply lands as its
     * own message, in order, while the next one thinks.
     */
    private fun groupReply(history: List<ChatMessage>, everyone: Boolean = false, visualOnly: Boolean = false) {
        val thread = _state.value.ai.thread ?: return
        val members = thread.buddyIds.mapNotNull { buddyStore.buddy(it) }.ifEmpty { return }
        val goal = thread.goal ?: dev.watchtracker.domain.buddy.GroupGoal(thread.title.ifBlank { "Help me stay healthy" })
        val (started, trace) = startThinking(history)
        chatJob = viewModelScope.launch {
            val actions = mutableListOf<String>()
            val liveSteps = trace.first.toMutableList()
            try {
                val transcript = history.filterNot { it.note }.map { dev.watchtracker.data.agent.AgentHarness.Turn(if (it.fromUser) null else it.author, it.text) }
                harness.groupTurn(goal, members, transcript, everyone, visualOnly = visualOnly, onEvent = { e -> onAgentEvent(e, liveSteps, actions) }) { b, text ->
                    reveal(text.cleanAi(), started, liveSteps, actions, author = b.id)
                    // The next speaker gets a fresh placeholder.
                    actions.clear(); liveSteps.clear()
                    updateAi { a -> a.copy(chat = a.chat + ChatMessage(false, "", author = null)) }
                }
                // Drop the trailing empty placeholder.
                updateAi { a -> a.copy(chat = if (a.chat.lastOrNull()?.let { !it.fromUser && it.text.isEmpty() } == true) a.chat.dropLast(1) else a.chat) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                updateAi { a -> a.copy(chat = a.chat.dropLast(1) + ChatMessage(false, e.message ?: "The group is unavailable.", isError = actions.isEmpty(), actions = actions.toList())) }
            } finally {
                updateAi { it.copy(replying = false) }
                saveConversation()
                if (!visualOnly) updateMemory()
            }
        }
    }

    /** Harness events onto the message being written: steps, actions, and buddy-to-buddy messages. */
    private fun onAgentEvent(e: dev.watchtracker.data.agent.AgentHarness.Event, liveSteps: MutableList<String>, actions: MutableList<String>) {
        when (e) {
            is dev.watchtracker.data.agent.AgentHarness.Event.Step -> liveSteps += e.text
            is dev.watchtracker.data.agent.AgentHarness.Event.Action -> actions += e.text
            is dev.watchtracker.data.agent.AgentHarness.Event.Delegated -> {
                // Shown like a group chat: "Messaged Diet Buddy", then Diet Buddy's reply, then ours.
                updateAi { a ->
                    val pending = a.chat.last()
                    a.copy(chat = a.chat.dropLast(1) + ChatMessage(false, "Messaged ${e.to.name}", note = true, author = e.to.id) + ChatMessage(false, e.answer.cleanAi(), author = e.to.id) + pending)
                }
                return
            }
        }
        updateAi { a ->
            val last = a.chat.last()
            a.copy(chat = a.chat.dropLast(1) + last.copy(steps = liveSteps.toList(), actions = actions.toList()))
        }
    }

    /** The answer arrives a few words at a time, like a stream. */
    private suspend fun reveal(text: String, started: Long, liveSteps: List<String>, actions: List<String>, author: String?) {
        val words = text.split(" ")
        var shown = ""
        for ((i, w) in words.withIndex()) {
            shown = if (i == 0) w else "$shown $w"
            if (i % 3 == 2 || i == words.lastIndex) {
                val now = shown
                updateAi { a ->
                    val last = a.chat.last()
                    val settled = if (last.thoughtMs == null) last.copy(steps = liveSteps.toList(), thoughtMs = System.currentTimeMillis() - started) else last
                    a.copy(chat = a.chat.dropLast(1) + settled.copy(text = now, actions = actions.toList(), author = author))
                }
                kotlinx.coroutines.delay(14)
            }
        }
    }

    /**
     * What Atom doesn't know about the user yet, so it can ask like a curious friend would: one
     * thing at a time, when it fits.
     */
    private fun gettingToKnow(): String {
        val known = memory.joinToString(" ") { it.text.lowercase() }
        val p = _state.value.profile
        fun unknown(vararg keys: String) = keys.none { known.contains(it) }
        val gaps = buildList {
            if (p?.heightCm == null) add("their height (save with update_profile)")
            if (p?.weightKg == null) add("their weight (save with update_profile)")
            if (unknown("work", "job", "student", "study", "office", "shift")) add("what they do for work or study and their daily schedule")
            if (unknown("diet", "vegetarian", "vegan", "eat ", "meals", "cook")) add("how they usually eat (diet style, typical meals)")
            if (unknown("coffee", "tea", "caffeine")) add("their coffee or tea habit")
            if (unknown("gym", "run", "train", "sport", "workout", "lift", "cricket", "football", "yoga")) add("what exercise or sport they do or enjoy")
            if (unknown("stress", "anxious", "pressure")) add("what tends to stress them")
            if (unknown("bed", "room", "sleep environment", "late night", "night owl", "early bird")) add("their sleep habits (screens, room, night owl or early bird)")
            if (unknown("why", "because", "motivat")) add("why their goals matter to them")
        }
        if (gaps.isEmpty()) return ""
        return "\n\nGETTING TO KNOW THEM. You don't know yet: " + gaps.joinToString("; ") +
            ". Like a thoughtful friend, when it fits naturally (not mid-task, not every reply), end with ONE short personal question about one of these. When they answer, save it with remember (or update_profile)."
    }

    /** Stops the reply being streamed; keeps whatever text already arrived. */
    fun stopReply() {
        chatJob?.cancel()
        updateAi { ai ->
            val last = ai.chat.lastOrNull()
            val chat = if (last != null && !last.fromUser && last.text.isBlank()) ai.chat.dropLast(1) else ai.chat
            ai.copy(chat = chat, replying = false)
        }
    }

    fun newChat() {
        startConversation(_state.value.ai.thread?.buddyIds?.singleOrNull() ?: dev.watchtracker.domain.buddy.Buddies.ATOM)
    }

    override fun startConversation(buddyId: String) {
        if (_state.value.ai.replying || buddyStore.buddy(buddyId) == null) return
        val thread = conversationThread(buddyId)
        buddyStore.saveThread(thread, emptyList())
        openThread(thread.id)
    }

    override fun renameConversation(id: String, title: String) {
        val thread = buddyStore.thread(id) ?: return
        if (thread.isGroup || title.isBlank()) return
        buddyStore.saveThread(thread.copy(title = conversationTitle(title, null, "")))
    }

    fun openChat(id: String) = openThread(id)

    fun deleteChat(id: String) = deleteThread(id)

    /** Runs only after the matching device-local confirmation in Atom settings. */
    internal suspend fun clearAtomData(target: AtomData) {
        val app = getApplication<Application>()
        if (target == AtomData.FILES) {
            val subject = _state.value.account?.sub
            withContext(Dispatchers.IO) {
                check(dev.watchtracker.data.auth.AccountStore(app).load()?.sub == subject)
                dev.watchtracker.data.ReplyFiles(java.io.File(app.noBackupFilesDir, "reply_files"), subject).clear()
            }
            return
        }
        check(!_state.value.ai.replying)
        memoryJob?.cancel()
        if (target == AtomData.MEMORIES) {
            withContext(Dispatchers.IO) { memoryStore.clear() }
            updateAi { it.copy(overheard = null) }
            return
        }
        // No prompt may write into the inbox after confirming a bulk erase.
        chatJob?.cancel()
        val previous = buddyStore.threads.value.map { it.first.id }
        withContext(Dispatchers.IO) {
            chatStore.clear()
            buddyStore.clearHistory()
            val notifications = androidx.core.app.NotificationManagerCompat.from(app)
            previous.forEach { id -> runCatching { notifications.cancel(id.hashCode()) } }
            val reads = app.getSharedPreferences("buddy_reads", 0).edit()
            previous.forEach { reads.remove(it) }
            reads.apply()
        }
        updateAi { it.copy(threadId = "dm_${dev.watchtracker.domain.buddy.Buddies.ATOM}", chat = emptyList(),
            conversationId = null, conversations = emptyList(), previews = emptyMap(), replying = false) }
    }

    /** Null original adds a fact. Null replacement deletes just the supplied original. */
    fun replaceMemory(original: MemoryFact?, replacement: MemoryFact?) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                memoryStore.replace(original, replacement)
            } catch (_: java.io.IOException) {
                // The observable list still reflects the last successful write. Never log fact contents.
                android.util.Log.w("MemoryStore", "Could not save the memory change")
            }
        }
    }

    /** After a chat, folds any new durable facts about the user into Atom's long-term memory. */
    private fun updateMemory() {
        val ai = _state.value.ai
        if (!ai.ready || System.currentTimeMillis() - lastMemoryUpdate < 60_000) return
        val recent = ai.chat.filterNot { it.isError || it.text.isBlank() }.takeLast(6)
        if (recent.none { it.fromUser }) return
        lastMemoryUpdate = System.currentTimeMillis()
        val exchange = recent.joinToString("\n") { (if (it.fromUser) "USER: " else "ATOM: ") + it.text }
        memoryJob?.cancel()
        memoryJob = viewModelScope.launch {
            runCatching {
                val snapshot = memoryStore.snapshot()
                val json = this@MainViewModel.ai.generateJson(
                    "You extract durable facts about a user for long-term memory. Output only JSON.",
                    AtomMemory.updatePrompt(snapshot.facts, exchange),
                    "atom_memory",
                    AtomMemory.SCHEMA,
                )
                withContext(Dispatchers.IO) {
                    val updated = AtomMemory.parse(json, System.currentTimeMillis(), snapshot.facts)
                    if (_state.value.ai.ready) memoryStore.applyIfCurrent(snapshot, updated)
                }
            }
        }
    }

    private var resolvingMeal = false

    /** Approval belongs to one completed tool receipt, even if a new conversation opens during I/O. */
    internal suspend fun resolveMealReview(action: String, choices: List<dev.watchtracker.data.food.Portion?>?): Boolean {
        val ai = _state.value.ai
        if (!ai.ready || ai.replying || resolvingMeal || buddyStore.thread(ai.threadId) == null) return false
        if (ai.chat.count { !it.fromUser && !it.isError && action in it.actions } != 1) return false
        val entries = dev.watchtracker.data.agent.mealReviewEntries(action) ?: return false
        val selected = choices?.let { dev.watchtracker.data.agent.reviewedMeal(entries, it) }
        if (selected != null && selected.isEmpty()) return false
        val result = selected?.let { dev.watchtracker.data.agent.loggedMealReceipt(it) } ?: "Discarded meal estimate"
        val generation = buddyStore.historyGeneration
        // Rotation may remove the sheet while we are committing. Finish the approved write in this view model.
        return viewModelScope.async {
            if (resolvingMeal) return@async false
            resolvingMeal = true
            try {
                withContext(Dispatchers.IO) {
                    if (selected != null) {
                        dev.watchtracker.data.food.FoodStore(getApplication()).addReviewedMeal(entries, selected)
                    }
                    buddyStore.resolveReceipt(ai.threadId, generation, action, result)
                }
                updateAi { current ->
                    if (current.threadId != ai.threadId || generation != buddyStore.historyGeneration) current
                    else current.copy(chat = current.chat.map { message ->
                        if (message.fromUser || action !in message.actions) message
                        else message.copy(actions = message.actions.map { if (it == action) result else it })
                    })
                }
                true
            } finally {
                resolvingMeal = false
            }
        }.await()
    }

    /** Writes the open chat into its buddy thread. */
    private fun saveConversation() {
        val ai = _state.value.ai
        val thread = buddyStore.thread(ai.threadId) ?: return
        val messages = ai.chat.filterNot { it.isError || (it.text.isBlank() && it.actions.isEmpty()) }
        val stored = messages.map {
            dev.watchtracker.data.buddy.ThreadMessage(it.author, dev.watchtracker.data.StoredMessage(
                it.fromUser, it.text, it.quickReplies, it.steps, it.sources, it.thoughtMs, it.actions), it.note)
        }
        if (stored == buddyStore.messages(thread.id)) return
        val title = if (thread.isConversation) conversationTitle(thread.title,
            messages.firstOrNull { it.fromUser }?.text, "") else thread.title
        buddyStore.saveThread(thread.copy(updatedAt = System.currentTimeMillis(), title = title), stored)
    }

    private fun toChat(m: dev.watchtracker.data.buddy.ThreadMessage) =
        ChatMessage(m.message.fromUser, m.message.text, quickReplies = m.message.quickReplies, steps = m.message.steps, sources = m.message.sources, thoughtMs = m.message.thoughtMs, actions = m.message.actions, author = m.author, note = m.note)

    private fun threadChat(id: String) = buddyStore.messages(id).map(::toChat)

    // ---- Buddies and groups ---------------------------------------------------------------------

    /** Opens a buddy's one-to-one thread (created on first use). */
    override fun openBuddy(buddyId: String) = openThread(buddyStore.directThread(buddyId).id)

    override fun openThread(id: String) {
        if (id == _state.value.ai.threadId) return
        chatJob?.cancel()
        saveConversation()
        updateAi { it.copy(threadId = id, chat = threadChat(id), replying = false) }
        onCoachOpened()
    }

    override fun saveBuddy(buddy: dev.watchtracker.domain.buddy.Buddy) = buddyStore.saveBuddy(buddy)

    override fun deleteBuddy(id: String) {
        val open = _state.value.ai.thread
        buddyStore.deleteBuddy(id)
        if (open != null && id in open.buddyIds && !open.isGroup) openBuddy(dev.watchtracker.domain.buddy.Buddies.ATOM)
    }

    override fun pinThread(id: String, pinned: Boolean) {
        buddyStore.thread(id)?.let { buddyStore.saveThread(it.copy(pinned = pinned)) }
    }

    override fun deleteThread(id: String) {
        val t = buddyStore.thread(id) ?: return
        if (t.isConversation) {
            if (_state.value.ai.threadId == id) {
                if (_state.value.ai.replying) stopReply()
                val inbox = buddyStore.directThread(t.buddyIds.single())
                updateAi { it.copy(threadId = inbox.id, chat = threadChat(inbox.id), replying = false) }
            }
            buddyStore.deleteThread(id)
            return
        }
        if (!t.isGroup) {
            // Stop streaming before clearing. A pending reply must not write into an empty chat.
            if (_state.value.ai.threadId == id && _state.value.ai.replying) stopReply()
            // A buddy's thread is cleared, not removed: the buddy stays.
            buddyStore.saveThread(t.copy(title = ""), emptyList())
            if (_state.value.ai.threadId == id) updateAi { it.copy(chat = emptyList()) }
            return
        }
        buddyStore.deleteThread(id)
        if (_state.value.ai.threadId == id) openBuddy(dev.watchtracker.domain.buddy.Buddies.ATOM)
    }

    /** A new group of buddies around a goal; every member says what they'll own to kick it off. */
    override fun createGroup(title: String, memberIds: List<String>, goal: dev.watchtracker.domain.buddy.GroupGoal) {
        val t = dev.watchtracker.domain.buddy.BuddyThread("g_" + java.util.UUID.randomUUID().toString().take(8), memberIds, title.ifBlank { goal.objective.take(40) }, goal)
        buddyStore.saveThread(t, emptyList())
        openThread(t.id)
        if (_state.value.ai.ready) {
            groupReply(listOf(ChatMessage(true, "Let's start. Our goal: ${goal.objective}. Each of you, say what you'll own and the first step.")), everyone = true)
        }
    }

    override fun updateGroup(thread: dev.watchtracker.domain.buddy.BuddyThread) = buddyStore.saveThread(thread)

    override fun goalProgress(metric: String): Double? {
        val pick: (DayMetrics) -> Double? = when (metric) {
            "sleep_hours" -> { d -> d.sleep?.asleep?.toMinutes()?.div(60.0) }
            "steps" -> { d -> d.steps?.toDouble() }
            "recovery" -> { d -> d.recovery?.toDouble() }
            "strain" -> { d -> d.strain }
            "resting_hr" -> { d -> d.restingHr?.toDouble() }
            "hrv" -> { d -> d.hrv }
            "active_kcal" -> { d -> d.activeKcal }
            "stress" -> { d -> d.stress?.average }
            else -> { _ -> null }
        }
        return _state.value.days.sortedByDescending { it.date }.mapNotNull(pick).take(7).takeIf { it.isNotEmpty() }?.average()
    }

    /** Atom's weekly report as structured highlights (JSON parsed by [dev.watchtracker.domain.WeeklyBrief]). */
    fun loadWeeklySummary(endDate: LocalDate, force: Boolean = false) {
        val key = "weekly2_$endDate"
        val current = _state.value.ai.weekly[endDate]
        if (current?.loading == true) return
        if (!force) {
            if (current != null && current.error == null) return
            store.cachedAi(key)?.takeIf { dev.watchtracker.domain.WeeklyBrief.parse(it) != null && !dev.watchtracker.domain.WeeklyBrief.repeats(it) }?.let { cached ->
                updateAi { it.copy(weekly = it.weekly + (endDate to AiText(cached))) }
                return
            }
        }
        if (!_state.value.ai.consent || !ai.isConfigured) return
        updateAi { it.copy(weekly = it.weekly + (endDate to AiText(loading = true))) }
        viewModelScope.launch {
            val result = runCatching {
                var json = ""
                repeat(2) {
                    if (dev.watchtracker.domain.WeeklyBrief.parse(json) == null || dev.watchtracker.domain.WeeklyBrief.repeats(json)) {
                        json = ai.generateJson(
                            systemPrompt(endDate) + dev.watchtracker.domain.WeeklyBrief.SYSTEM_SUFFIX,
                            dev.watchtracker.domain.WeeklyBrief.prompt(endDate),
                            "weekly_report",
                            dev.watchtracker.domain.WeeklyBrief.SCHEMA,
                        )
                    }
                }
                json.takeIf { dev.watchtracker.domain.WeeklyBrief.parse(it) != null } ?: error("Atom couldn't write the report. Try again.")
            }
            result.onSuccess { json -> store.cacheAi(key, json) }
            updateAi {
                it.copy(weekly = it.weekly + (endDate to result.fold({ json -> AiText(json) }, { e -> AiText(error = e.message ?: "Atom is unavailable.") })))
            }
        }
    }

    /**
     * Asks the AI to analyse the data and decide the day's plan (strain target, bedtime, insights).
     * Cached per day; [force] re-runs the analysis.
     */
    fun loadPlan(date: LocalDate, force: Boolean = false) {
        val current = _state.value.ai.plans[date]
        if (current?.loading == true || !_state.value.ai.ready || _state.value.days.none { it.date == date }) return
        // Keyed by the day's key numbers too, so new watch data (a synced night, a workout) re-triggers analysis.
        val day = _state.value.days.first { it.date == date }
        val cacheKey = "plan2_${date}_${day.recovery}_${day.sleep?.asleep?.toMinutes()}_${day.strain?.roundToInt()}_${day.workouts.size}_${_state.value.settings.bedtime}_${_state.value.settings.wakeTime}"
        if (!force) {
            if (current?.plan != null && current.key == cacheKey) return
            store.cachedAi(cacheKey)?.let { cached ->
                runCatching { AiPlan.parse(cached) }.getOrNull()?.takeUnless(AiPlan::echoesPrompt)?.let { plan ->
                    updateAi { it.copy(plans = it.plans + (date to PlanState(plan, key = cacheKey))) }
                    return
                }
            }
        }
        updateAi { it.copy(plans = it.plans + (date to PlanState(current?.plan, loading = true))) }
        viewModelScope.launch {
            try {
                suspend fun generate() = AiPlan.parse(ai.generateJson(systemPrompt(date), AiPlan.PROMPT, "daily_plan", AiPlan.SCHEMA))
                // Models occasionally parrot the request into the headline; ask once more, then drop it.
                val plan = generate().let { first -> if (AiPlan.echoesPrompt(first)) generate() else first }
                    .let { if (AiPlan.echoesPrompt(it)) it.copy(headline = "") else it }
                store.cacheAi(cacheKey, plan.toJson())
                updateAi { it.copy(plans = it.plans + (date to PlanState(plan, key = cacheKey))) }
            } catch (e: Exception) {
                updateAi { it.copy(plans = it.plans + (date to PlanState(current?.plan, error = e.message ?: "Atom is unavailable."))) }
            }
        }
    }

    private fun systemPrompt(focus: LocalDate = _state.value.selectedDate): String {
        val s = _state.value
        val brief = CoachContext.brief(s.days, focus, s.settings, s.journal, zone, s.goals)
        val (status, until) = dev.watchtracker.ui.screens.ActivityStatusStore.load(getApplication())
        val statusLine = if (status == dev.watchtracker.ui.screens.ActivityStatus.ACTIVE) "" else
            "\n\nACTIVITY STATUS: ${status.label} (${status.detail.lowercase()})${until?.let { " until $it" } ?: ""}. Lower strain targets and favour rest and recovery advice accordingly."
        return CoachContext.SYSTEM_PROMPT + "\n\nUSER DATA:\n" + brief + AtomMemory.brief(memory, noteInsights, s.days) + foodBrief() + (if (canUseCycleBrief()) cycleBrief else "") + statusLine
    }

    /**
     * Biological age from one model everywhere: the full report (wearable groups plus any lab
     * results) decides the number, and the summary shown on Home, Profile and Body carries that
     * same number with the older model's factors and pace for its explanations.
     */
    private fun bioAgeOf(days: List<DayMetrics>, data: RawHealthData, settings: UserSettings): Pair<dev.watchtracker.domain.BioAge?, dev.watchtracker.domain.BioAgeReport?> {
        val labs = dev.watchtracker.data.records.HealthRecordStore.get(getApplication()).reports.value.flatMap { r ->
            r.markers.map { dev.watchtracker.domain.BioAgeReports.Lab(it.name, it.value, it.unit, it.low, it.high, r.date) }
        }
        val report = runCatching { dev.watchtracker.domain.BioAgeReports.build(days, data, settings.age, settings.sex, labs) }.getOrNull()
        val summary = runCatching { dev.watchtracker.domain.BioAgeModel.estimate(days, data, settings.age) }.getOrNull()
        val bio = when {
            report == null -> summary
            summary != null -> summary.copy(biological = report.biological, chronological = report.chronological)
            else -> dev.watchtracker.domain.BioAge(
                report.chronological, report.biological, emptyList(),
                when { report.confidence >= 70 -> dev.watchtracker.domain.Confidence.HIGH; report.confidence >= 40 -> dev.watchtracker.domain.Confidence.MEDIUM; else -> dev.watchtracker.domain.Confidence.LOW },
                null,
            )
        }
        return bio to report
    }

    /** Where the user is in their cycle, so every answer and insight can take the phase into account. */
    @Volatile private var cycleBrief = ""

    private fun canUseCycleBrief() = _state.value.profile?.cycleEnabled == true && store.cycleAiConsent

    private fun refreshCycleBrief(days: List<DayMetrics>) {
        if (!canUseCycleBrief()) { cycleBrief = ""; return }
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            cycleBrief = runCatching {
                val today = LocalDate.now(zone)
                val imported = runCatching { dev.watchtracker.data.cycle.CycleSource(app).load(zone) }.getOrDefault(dev.watchtracker.domain.cycle.CycleData())
                val data = imported.with(dev.watchtracker.data.cycle.CycleStore(app).load())
                val o = dev.watchtracker.domain.cycle.CycleMath.outlook(data, today)
                if (o.cycleStart == null) return@runCatching ""
                val lines = listOfNotNull(
                    o.cycleDay?.let { "Cycle day $it of about ${o.stats.cycleLength}." },
                    o.phase?.let { "Phase: ${it.band().label}." },
                    o.nextPeriod?.let { "Next period expected around ${it.date}." },
                    o.daysLate.takeIf { it > 0 }?.let { "Period is $it days late." },
                    dev.watchtracker.domain.cycle.CycleInsights.compare(days, data, today).mapNotNull(dev.watchtracker.domain.cycle.CycleInsights::describe).joinToString(". ").ifBlank { null },
                )
                "\n\nCYCLE (factor the phase into training, recovery and food advice when relevant):\n" + lines.joinToString("\n")
            }.getOrDefault("")
        }
    }

    /** Last 3 days of logged food, so Atom can coach on what was actually eaten. */
    private fun foodBrief(): String {
        val store = dev.watchtracker.data.food.FoodStore(getApplication())
        val today = LocalDate.now(zone)
        val lines = (0L..2L).mapNotNull { back ->
            val date = today.minusDays(back)
            val entries = store.forDay(date, zone).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val t = dev.watchtracker.data.food.FoodTotals.of(entries)
            "$date: ${t.kcal.roundToInt()} kcal, P ${t.protein.roundToInt()} g, C ${t.carbs.roundToInt()} g, F ${t.fat.roundToInt()} g (" +
                entries.joinToString("; ") { "${it.meal.label.lowercase()}: ${it.name} ${it.portion}" } + ")"
        }
        val intake = dev.watchtracker.data.journal.IntakeStore.get(getApplication())
        val drinks = dev.watchtracker.data.journal.Intake.entries.mapNotNull { k ->
            intake.total(today, k, zone).takeIf { it > 0 }?.let { "${k.label.lowercase()} ${it.roundToInt()} ${k.unit}" }
        }
        val meds = dev.watchtracker.data.meds.MedicineStore.get(getApplication())
        val medLine = meds.medicines.value.takeIf { it.isNotEmpty() }?.let { list ->
            val (taken, due) = meds.adherence()
            val todayDoses = meds.doses(today).joinToString { d -> "${d.medicine.name} ${d.time} ${meds.state(d)?.name?.lowercase() ?: "not marked"}" }
            "\n\nMEDICINES: ${list.joinToString { it.name + if (it.dose.isNotBlank()) " (${it.dose})" else "" }}. Taken $taken of $due doses this week. Today: $todayDoses."
        }.orEmpty()
        val labs = dev.watchtracker.data.records.HealthRecordStore.get(getApplication()).latest()
        val labLine = if (labs.isEmpty()) "" else "\n\nLAB RESULTS (latest, with lab range): " + labs.take(25).joinToString("; ") { (m, d) ->
            "${m.name} ${m.value} ${m.unit}${if (m.low != null || m.high != null) " (range ${m.low ?: ""}-${m.high ?: ""})" else ""}${when (m.status) { -1 -> " LOW"; 1 -> " HIGH"; else -> "" }} on $d"
        }
        val drinkLine = medLine + labLine + if (drinks.isEmpty()) "" else "\n\nLOGGED TODAY IN THE JOURNAL: " + drinks.joinToString(", ") + " (caffeine limit 400 mg)."
        return (if (lines.isEmpty()) "" else "\n\nFOOD LOG (logged in the app):\n" + lines.joinToString("\n")) + drinkLine
    }

    private fun updateAi(transform: (AiState) -> AiState) = _state.update { it.copy(ai = transform(it.ai)) }

    companion object {
        /** Default window; Health Connect gives new apps ~30 days unless "past data" is allowed. */
        const val DAYS = 30

        /** Messages that should update goals rather than just chat. */
        private const val MAX_TOOL_ROUNDS = 6
        private const val AGENT_RULES = """ACTING IN THE APP. You can change things in the app with tools, and you should, without asking for permission first:
- For an explicit request to log food, use log_food with review_first=false. For a meal report without a logging request, a meal review or an estimate, use review_first=true. Estimate sensible portions if needed. A pending_review result is not logged. Tell them to review portions and tap Log. Never include it in daily totals or call log_food again for an existing pending meal.
- Use log_intake for water, coffee, tea and alcohol. A milky coffee has both food and caffeine. Never log anything for a preview or hypothetical meal.
- Corrections ("it was 2 not 3", "remove that", "I didn't have the coke"): list_food or list_intake, then edit or remove.
- Medicines taken or skipped, habits for the journal (late caffeine, alcohol, screens in bed...), being sick or injured, bedtime, wake time, alarms, weight and height: use the matching tool.
- Use get_metrics for exact numbers beyond the summary. Never invent data.
- Save durable facts they reveal about themselves with remember.
- After acting, confirm in one or two short sentences with the key numbers (e.g. today's total). Don't repeat the full list of what you logged; the app shows it under your reply.
- Use open_screen only when they ask to see something."""

        /** Furthest back the calendar can go. */
        const val MAX_DAYS = 365

        /** Extra days read before the window so the earliest shown day still has a baseline. */
        const val BASELINE_DAYS = dev.watchtracker.data.SCORING_BASELINE
    }
}
