package dev.watchtracker.ui.connectors

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.HealthSync
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.SourcePolicy
import dev.watchtracker.data.SourceMetric
import dev.watchtracker.data.connectors.ActivityNormalizer
import dev.watchtracker.data.connectors.CatalogApp
import dev.watchtracker.data.connectors.CatalogTile
import dev.watchtracker.data.connectors.ComposioClient
import dev.watchtracker.data.cloud.Cloud
import dev.watchtracker.data.connectors.connectorPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.watchtracker.data.connectors.ConnectedAccount
import dev.watchtracker.data.connectors.ConnectionChecker
import dev.watchtracker.data.connectors.ConnectionReport
import dev.watchtracker.data.connectors.ConnectionStatus
import dev.watchtracker.data.connectors.ConnectorStore
import dev.watchtracker.data.connectors.DataKind
import dev.watchtracker.data.connectors.ConnectionProbe
import dev.watchtracker.data.connectors.ExternalActivity
import dev.watchtracker.data.connectors.ServiceCatalog
import dev.watchtracker.data.connectors.Toolkit
import dev.watchtracker.data.strava.StravaClient
import dev.watchtracker.domain.SourceCategory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId

/** An app on this phone that writes to Health Connect. */
data class PhoneApp(val pkg: String, val label: String, val installed: Boolean, val categories: Set<SourceCategory>, val enabled: Boolean)

/** One app's share of a data kind in the last week, for the connection details. */
data class OriginCount(val pkg: String, val label: String, val count: Int)

/** What was last pulled in from an online service. */
data class Fetched(val count: Int, val at: Long)

data class ConnectorsState(
    val source: DataSource = DataSource.SAMSUNG_HEALTH,
    val sourceName: String = DataSource.SAMSUNG_HEALTH.title,
    /** Package to open, install or manage for the watch app. */
    val sourcePackage: String = SourcePolicy.SAMSUNG,
    val probe: ConnectionProbe? = null,
    val report: ConnectionReport? = null,
    val details: Map<DataKind, List<OriginCount>> = emptyMap(),
    val apps: List<PhoneApp> = emptyList(),
    val policy: SourcePolicy.Policy = SourcePolicy.Policy(),
    val dataSources: Map<SourceMetric, List<SourceWriter>>? = null,
    val sourceError: Boolean = false,
    val origins: Map<SourceCategory, Set<String>> = emptyMap(),
    val syncing: Boolean = false,
    val syncResult: String? = null,
    val syncedAt: Long = 0,
    val catalogue: List<CatalogTile> = emptyList(),
    val fetched: Map<String, Fetched> = emptyMap(),
    val loadingCatalogue: Boolean = false,
    val sessionRevision: Long = 0,
    val dexcomLinkCount: Int = 0,
    val dexcomRevision: Long = 0,
    val previews: Map<String, String> = emptyMap(),
    val onlineNotice: String? = null,
    /** App id with a request in flight. */
    val busy: String? = null,
    val message: String? = null,
)

internal fun sameDexcomLinks(previous: List<ConnectedAccount>, current: List<ConnectedAccount>): Boolean =
    previous.size == current.size && previous.distinctBy { it.id }.size == previous.size &&
        previous.toSet() == current.toSet()

class ConnectorsViewModel(app: Application) : AndroidViewModel(app) {
    private val sync = HealthSync(app)
    private val checker = ConnectionChecker(app)
    private val settings = SettingsStore(app)
    private val cloud = Cloud.get(app)
    private var store = ConnectorStore(app)
    private var strava = StravaClient(app)
    private var online = ComposioClient(cloud)
    private var catalogueJob: Job? = null
    private val zone = ZoneId.systemDefault()

    private var toolkits: List<Toolkit> = emptyList()
    private var accounts: Map<String, ConnectedAccount> = emptyMap()
    private var dexcomRevision = 0L
    private var dexcomPreviewRevision = 0L
    private var dexcomLinks = emptyList<ConnectedAccount>()
        set(value) {
            field = value
            dexcomRevision++
        }
    private var probeJob: Job? = null

    private val _state = MutableStateFlow(ConnectorsState())
    val state: StateFlow<ConnectorsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            cloud.connectorScope.collect { session ->
                if (online.scope !== session) {
                    catalogueJob?.cancel()
                    online = ComposioClient(cloud)
                    store = ConnectorStore(app)
                    strava = StravaClient(app)
                    accounts = emptyMap()
                    dexcomLinks = emptyList()
                    toolkits = emptyList()
                    _state.update { it.copy(catalogue = emptyList(), previews = emptyMap(), fetched = emptyMap(),
                        busy = null, message = null, onlineNotice = null, loadingCatalogue = false,
                        sessionRevision = it.sessionRevision + 1) }
                    publishCatalogue()
                    loadOnline()
                }
            }
        }
        refresh()
    }

    /** The newest sync time from this screen or the app's own syncs, so it matches Profile. */
    private fun latestSync() {
        viewModelScope.launch {
            val app = runCatching { sync.lastSyncMillis() }.getOrDefault(0L)
            _state.update { it.copy(syncedAt = maxOf(it.syncedAt, app, store.healthConnectSyncedAt)) }
        }
    }

    /** Re-checks everything; also runs whenever the screen resumes, e.g. back from another app. */
    fun refresh() {
        latestSync()
        val source = settings.dataSource
        _state.update {
            it.copy(
                source = source,
                sourceName = sourceName(source),
                sourcePackage = sourcePackage(source),
                syncedAt = store.healthConnectSyncedAt,
            )
        }
        publishCatalogue()
        probeJob?.cancel()
        probeJob = viewModelScope.launch {
            check()
            loadPhoneApps()
            publishCatalogue()
            // Data is flowing but this phone never synced it: bring it in without asking.
            val s = _state.value
            if (s.syncedAt <= 0 && s.probe?.let { p -> ConnectionStatus.sourceCounts(p).values.any { it > 0 } } == true) syncNow()
        }
        loadOnline()
    }

    /** Switches which watch app the card checks, and makes it the main source. */
    fun pickSource(source: DataSource) {
        if (source == settings.dataSource) return
        settings.dataSource = source
        _state.update { it.copy(syncResult = null) }
        refresh()
    }

    /** Permissions to ask Health Connect for. */
    fun requestable(): Set<String> = checker.requestable()

    private suspend fun check() {
        val source = settings.dataSource
        val pkg = sourcePackage(source)
        if (pkg.isBlank()) {
            _state.update { it.copy(probe = null, report = null, details = emptyMap()) }
            return
        }
        val probe = checker.probe(setOf(pkg), store.healthConnectSyncedAt, zone)
        val details = DataKind.entries.associateWith { kind ->
            probe.recent[kind].orEmpty().filterValues { it > 0 }.map { (pkg, n) -> OriginCount(pkg, labelOf(pkg), n) }.sortedByDescending { it.count }
        }
        _state.update { it.copy(probe = probe, report = ConnectionStatus.report(probe, sourceName(source), originOnly = source == DataSource.HEALTH_CONNECT), details = details) }
    }

    private suspend fun loadPhoneApps() {
        val origins = runCatching { sync.originsByCategory() }.getOrDefault(emptyMap())
        val policy = SourcePolicy.effective(getApplication(), origins, settings.dataSource)
        _state.update { it.copy(origins = origins, policy = policy, apps = appsFor(origins, policy)) }
    }

    private fun appsFor(origins: Map<SourceCategory, Set<String>>, policy: SourcePolicy.Policy): List<PhoneApp> {
        val known = listOf(SourcePolicy.SAMSUNG, SourcePolicy.FITBIT, SourcePolicy.GOOGLE_FIT)
        val pkgs = (origins.values.flatten() + known).distinct()
        return pkgs.map { pkg ->
            PhoneApp(
                pkg = pkg,
                label = labelOf(pkg),
                installed = isInstalled(pkg),
                categories = origins.filterValues { pkg in it }.keys,
                enabled = policy.allows(pkg),
            )
        }.filter { it.installed || it.categories.isNotEmpty() }
            .sortedWith(compareBy({ it.categories.isEmpty() }, { it.label }))
    }

    fun syncNow() {
        if (_state.value.syncing) return
        _state.update { it.copy(syncing = true, syncResult = null, message = null) }
        viewModelScope.launch {
            runCatching { sync.sync(30, zone, settings.dataSource) }
                .onSuccess { data ->
                    store.healthConnectSyncedAt = System.currentTimeMillis()
                    val summary = ConnectionStatus.syncSummary(
                        heartRate = data.heartRate.size,
                        nights = data.sleep.size,
                        workouts = data.workouts.size,
                        stepDays = data.activity.values.count { (it.steps ?: 0) > 0 },
                        sourceName = _state.value.sourceName,
                    )
                    _state.update { it.copy(syncResult = summary) }
                }
                .onFailure { _state.update { it.copy(message = "Sync didn't finish. Try again.") } }
            _state.update { it.copy(syncing = false, syncedAt = maxOf(it.syncedAt, store.healthConnectSyncedAt)) }
            latestSync()
            check()
            loadPhoneApps()
            publishCatalogue()
        }
    }

    private var sourceJob: Job? = null

    fun loadDataSources() {
        sourceJob?.cancel()
        _state.update { it.copy(dataSources = null, sourceError = false) }
        sourceJob = viewModelScope.launch {
            try {
                val writers = sync.sourceDates(zone).mapValues { (_, dates) ->
                    dates.map { (pkg, day) -> SourceWriter(pkg, labelOf(pkg), day) }
                }
                val origins = sync.originsByCategory()
                val policy = SourcePolicy.effective(getApplication(), origins, settings.dataSource)
                _state.update { it.copy(dataSources = writers, policy = policy) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(sourceError = true) }
            }
        }
    }

    fun resetPriority() {
        val p = SourcePolicy.detected(_state.value.origins).preferring(settings.dataSource, settings.watchOrigin)
        val saved = _state.value.policy
        save(p.copy(customised = false, hidden = saved.hidden, disabled = saved.disabled))
    }

    fun save(policy: SourcePolicy.Policy) {
        SourcePolicy.save(getApplication(), policy)
        _state.update { it.copy(policy = policy, apps = appsFor(it.origins, policy)) }
    }

    // ---- App catalogue -------------------------------------------------------------------------

    /** Readiness comes from this Worker deployment, never from the old install-wide catalogue. */
    internal fun loadOnline() {
        catalogueJob?.cancel()
        val client = online
        if (!client.signedIn) {
            _state.update { it.copy(onlineNotice = "Sign in to Open Health to link services online.", loadingCatalogue = false) }
            return
        }
        _state.update { it.copy(loadingCatalogue = true, onlineNotice = null) }
        catalogueJob = viewModelScope.launch {
            try {
                val available = client.healthToolkits()
                val linked = if (available.isEmpty()) emptyList() else client.accounts()
                if (!client.current) return@launch
                toolkits = available
                val previous = accounts
                val grouped = linked.groupBy { it.toolkitSlug }
                dexcomLinks = grouped[DEXCOM].orEmpty()
                accounts = grouped.filterKeys { it != DEXCOM || dexcomLinks.size == 1 }
                    .mapValues { (_, rows) -> rows.firstOrNull { it.active } ?: rows.first() }
                if (available.isNotEmpty()) {
                    val cache = store
                    val grant = if (strava.isConnected) "direct" else accounts[STRAVA]?.takeIf { it.active }?.id
                    withContext(Dispatchers.IO) { cache.bind(STRAVA, grant) }
                    if (!client.current) return@launch
                }
                _state.update { state ->
                    state.copy(previews = state.previews.filterKeys { accounts[it]?.active == true && accounts[it]?.id == previous[it]?.id },
                        onlineNotice = if (available.isEmpty()) "Online services are unavailable. Health Connect is still available." else null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!client.current) return@launch
                toolkits = emptyList()
                accounts = emptyMap()
                dexcomLinks = emptyList()
                _state.update { it.copy(previews = emptyMap(), onlineNotice = ComposioClient.message(e)) }
            }
            _state.update { it.copy(loadingCatalogue = false) }
            publishCatalogue()
        }
    }

    /** Apps that wrote anything to Health Connect lately, from the live check and the last sync. */
    private fun sharingPackages(): Set<String> {
        val s = _state.value
        val live = s.probe?.recent?.values?.flatMap { m -> m.filterValues { it > 0 }.keys }.orEmpty()
        return (live + s.origins.values.flatten()).toSet()
    }

    private fun publishCatalogue() {
        if (!online.current) return
        val bySlug = toolkits.associateBy { it.slug }
        val sharing = sharingPackages()
        val tiles = ServiceCatalog.merge(toolkits).map { app ->
            val isStrava = app.online == STRAVA
            ServiceCatalog.tile(
                app = app,
                toolkit = app.online?.let { bySlug[it] },
                account = app.online?.let { accounts[it] },
                phoneSharing = app.pkg != null && app.pkg in sharing,
                directReady = isStrava && strava.hasCredentials,
                directConnected = isStrava && strava.isConnected,
            )
        }
        val fetched = tiles.filter { it.way == dev.watchtracker.data.connectors.ConnectWay.ONLINE &&
            it.status == dev.watchtracker.data.connectors.ServiceStatus.CONNECTED }
            .mapNotNull { t -> t.app.online?.let { slug -> slug to Fetched(store.fetchedCount(slug), store.fetchedAt(slug)) } }.toMap()
        _state.update { it.copy(catalogue = tiles, fetched = fetched,
            dexcomLinkCount = dexcomLinks.size, dexcomRevision = dexcomRevision) }
    }

    /** Never act on a replacement link, or disconnect a link added after the confirmation. */
    private suspend fun verifyDexcom(client: ComposioClient, revision: Long): Boolean {
        if (!client.current || revision != dexcomRevision) return false
        val current = client.accounts().filter { it.toolkitSlug == DEXCOM }
        if (!client.current) return false
        if (revision == dexcomRevision && sameDexcomLinks(dexcomLinks, current)) return true
        _state.update { it.copy(message = "Dexcom links changed. Review them and try again.") }
        loadOnline()
        return false
    }

    /** Ignore delayed results after a session change, including links, form submissions and previews. */
    private fun perform(app: CatalogApp, action: suspend (ComposioClient) -> Unit) {
        val client = online
        if (!client.current || _state.value.busy != null) return
        _state.update { it.copy(busy = app.id, message = null, previews = it.previews - app.id) }
        viewModelScope.launch {
            try {
                action(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (client.current) _state.update { it.copy(message = ComposioClient.message(e)) }
            } finally {
                if (client.current) {
                    _state.update { it.copy(busy = null) }
                    publishCatalogue()
                }
            }
        }
    }

    fun connect(app: CatalogApp, open: (String) -> Unit) {
        val slug = app.online ?: return
        val ready = toolkits.any { it.slug == slug && it.ready }
        perform(app) { client ->
            if (slug == DEXCOM && (dexcomLinks.isNotEmpty() || !verifyDexcom(client, dexcomRevision))) return@perform
            val url = if (client.signedIn && ready) try {
                client.link(slug).redirectUrl
            } catch (e: Exception) {
                if (e is CancellationException || slug != STRAVA || !strava.hasCredentials) throw e
                null
            } else null
            if (!client.current) return@perform
            when {
                url != null && slug == DEXCOM -> try {
                    open(url)
                } catch (error: Exception) {
                    if (error !is ActivityNotFoundException && error !is SecurityException) throw error
                    _state.update { it.copy(message = "Couldn’t open the browser. Check the pending Dexcom link.") }
                    loadOnline()
                }
                url != null -> open(url)
                slug == STRAVA && strava.hasCredentials -> open(strava.authorizeUri().toString())
                else -> _state.update { it.copy(message = "Online linking is unavailable.") }
            }
        }
    }

    fun disconnect(app: CatalogApp, confirmedRevision: Long) {
        val slug = app.online ?: return
        val account = accounts[slug]
        perform(app) { client ->
            if (slug == DEXCOM) {
                if (!verifyDexcom(client, confirmedRevision)) return@perform
                val confirmed = dexcomLinks
                try {
                    for (link in confirmed) {
                        if (!client.current || dexcomRevision != confirmedRevision) return@perform
                        client.disconnect(link.id)
                    }
                    if (!client.current || dexcomRevision != confirmedRevision) return@perform
                    dexcomLinks = emptyList()
                } catch (error: Exception) {
                    if (client.current && error !is CancellationException) loadOnline()
                    throw error
                }
            } else if (account != null) {
                client.accounts().filter { it.toolkitSlug == slug }.forEach { client.disconnect(it.id) }
            }
            if (!client.current) return@perform
            if (slug == STRAVA && strava.isConnected) strava.disconnect()
            accounts = accounts - slug
            _state.update { it.copy(previews = it.previews - slug) }
            val cache = store
            withContext(Dispatchers.IO) { cache.clear(slug) }
        }
    }

    fun connectWithKey(app: CatalogApp, values: Map<String, String>, onDone: () -> Unit) {
        val slug = app.online ?: return
        if (app.keyFields.any { values[it.name].isNullOrBlank() }) {
            _state.update { it.copy(message = "Fill in ${ConnectionStatus.listPhrase(app.keyFields.map { f -> f.label })} first.") }
            return
        }
        perform(app) { client ->
            val id = client.connectWithKey(slug, values)
            if (client.current) {
                accounts = accounts + (slug to ConnectedAccount(id, slug, "ACTIVE"))
                onDone()
            }
        }
    }

    internal fun clearDexcomPreview() {
        dexcomPreviewRevision++
        _state.update { it.copy(previews = it.previews - DEXCOM) }
    }

    fun fetch(app: CatalogApp) {
        val slug = app.online ?: return
        val previewRevision = dexcomPreviewRevision
        val account = accounts[slug]?.takeIf { it.active }
        val direct = strava
        val cache = store
        perform(app) { client ->
            if (slug == STRAVA && direct.isConnected) {
                withContext(Dispatchers.IO) { cache.bind(slug, "direct") }
                val sessions = direct.activities(60).map { s ->
                    ExternalActivity(STRAVA, s.id, s.start, s.duration.toMinutes().toDouble(),
                        s.totalDistanceM.takeIf { it > 0 }, s.avgHr, s.calories,
                        s.type.name.lowercase().replaceFirstChar { it.uppercase() }, s.title)
                }
                withContext(Dispatchers.IO) { cache.put(slug, "direct", sessions) }
                return@perform
            }
            if (account == null) return@perform
            if (slug == DEXCOM && (dexcomLinks.singleOrNull() != account ||
                    !verifyDexcom(client, dexcomRevision) || previewRevision != dexcomPreviewRevision)) return@perform
            if (slug == STRAVA) withContext(Dispatchers.IO) { cache.bind(slug, account.id) }
            val (_, json) = client.fetchLatest(slug, account.id)
            val preview = withContext(Dispatchers.IO) {
                val activities = ActivityNormalizer.normalize(slug, json, zone)
                if (slug == STRAVA) cache.put(slug, account.id, activities)
                connectorPreview(slug, json, activities, zone)
            }
            if (slug == DEXCOM && previewRevision != dexcomPreviewRevision) return@perform
            if (client.current && accounts[slug]?.id == account.id) {
                _state.update { it.copy(previews = it.previews + (slug to preview)) }
            }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    /** Launch intent for [pkg], if it's installed. */
    fun launchIntent(pkg: String): Intent? = getApplication<Application>().packageManager.getLaunchIntentForPackage(pkg)

    fun isInstalled(pkg: String): Boolean = checker.isInstalled(pkg)

    /** The app that pairs the watch, e.g. Galaxy Wearable; null when the watch app does that itself. */
    fun companionPackage(): String? = when (settings.dataSource) {
        DataSource.SAMSUNG_HEALTH -> ConnectionChecker.GALAXY_WEARABLE
        DataSource.FITBIT -> ConnectionChecker.PIXEL_WATCH.takeIf(::isInstalled)
        DataSource.GOOGLE_FIT, DataSource.HEALTH_CONNECT -> null
    }

    // ---- Helpers --------------------------------------------------------------------------------

    private fun sourcePackage(source: DataSource): String = source.packages.singleOrNull() ?: settings.watchOrigin.orEmpty()

    private fun sourceName(source: DataSource): String = sourcePackage(source).takeIf { it.isNotBlank() }?.let(::labelOf) ?: source.title

    private fun labelOf(pkg: String): String = KNOWN_NAMES[pkg]
        ?: "This phone".takeIf { BrandLogos.isPhone(pkg) }
        ?: ServiceCatalog.KNOWN.firstOrNull { it.pkg == pkg }?.name
        ?: runCatching {
            val pm = getApplication<Application>().packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() })

    private companion object {
        const val STRAVA = "strava"
        const val DEXCOM = "dexcom"
        val KNOWN_NAMES = mapOf(
            SourcePolicy.SAMSUNG to "Samsung Health",
            SourcePolicy.FITBIT to "Fitbit",
            SourcePolicy.GOOGLE_FIT to "Google Fit",
            "com.google.android.apps.healthdata" to "Health Connect",
            "com.google.android.healthconnect.controller" to "Health Connect",
            ConnectionChecker.GALAXY_WEARABLE to "Galaxy Wearable",
            "android" to "This phone",
        )
    }
}
