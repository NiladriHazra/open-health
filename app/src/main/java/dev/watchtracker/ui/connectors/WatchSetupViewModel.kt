package dev.watchtracker.ui.connectors

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.watchtracker.data.DataSource
import dev.watchtracker.data.HealthSync
import dev.watchtracker.data.SettingsStore
import dev.watchtracker.data.connectors.ConnectionChecker
import dev.watchtracker.data.connectors.ConnectionProbe
import dev.watchtracker.data.connectors.ConnectorStore
import dev.watchtracker.data.connectors.FlowStep
import dev.watchtracker.data.connectors.SetupFlow
import dev.watchtracker.data.connectors.WatchApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZoneId

/** Something the flow sent the user off to do; checked when they come back. */
enum class Away { HEALTH_CONNECT, ACCESS, SOURCE_APP, COMPANION, SHARING, SOURCE }

data class WatchSetupState(
    /** Chosen watch app; null until the first screen is confirmed. */
    val app: WatchApp? = null,
    /** Suggested on the first screen, from what's installed. */
    val suggested: WatchApp? = null,
    val origin: String? = null,
    val probe: ConnectionProbe? = null,
    val watchConfirmed: Boolean = false,
    val sharingVisited: Boolean = false,
    val step: FlowStep = FlowStep.PICK,
    /** When the waiting step began, to offer help if nothing arrives. */
    val waitingSince: Long = 0,
    /** A sync into the app once data arrived. */
    val syncing: Boolean = false,
    val syncFailed: Boolean = false,
    val checkFailed: Boolean = false,
)

/** Drives [WatchSetupFlow]: re-checks Health Connect on every resume and every few seconds while it waits. */
class WatchSetupViewModel(app: Application) : AndroidViewModel(app) {
    private val checker = ConnectionChecker(app)
    private val settings = SettingsStore(app)
    private val store = ConnectorStore(app)
    private val sync = HealthSync(app)
    private val zone = ZoneId.systemDefault()

    private val _state = MutableStateFlow(WatchSetupState())
    val state: StateFlow<WatchSetupState> = _state.asStateFlow()

    private var away: Away? = null
    private var poll: Job? = null
    private var checking: Job? = null
    private var synced = false
    private var syncing: Job? = null

    init {
        val samsung = checker.isInstalled(ConnectionChecker.SAMSUNG_HEALTH)
        val fitbit = checker.isInstalled(ConnectionChecker.FITBIT)
        val google = checker.isInstalled(ConnectionChecker.GOOGLE_FIT)
        // Honor the choice the user just made in the access flow, even on multi-app phones.
        val suggested = when (settings.dataSource) {
            DataSource.FITBIT -> WatchApp.FITBIT
            DataSource.GOOGLE_FIT -> WatchApp.GOOGLE_FIT
            DataSource.HEALTH_CONNECT -> WatchApp.OTHER
            DataSource.SAMSUNG_HEALTH -> SetupFlow.preselect(samsung, google, fitbit) ?: WatchApp.SAMSUNG
        }
        _state.update { it.copy(suggested = suggested) }
    }

    fun requestable(): Set<String> = checker.requestable()

    fun isInstalled(pkg: String) = checker.isInstalled(pkg)

    /** Confirms the watch app on the first screen and starts checking. */
    fun pick(app: WatchApp) {
        when (app) {
            WatchApp.SAMSUNG -> settings.dataSource = DataSource.SAMSUNG_HEALTH
            WatchApp.FITBIT -> settings.dataSource = DataSource.FITBIT
            WatchApp.GOOGLE_FIT -> settings.dataSource = DataSource.GOOGLE_FIT
            WatchApp.OTHER -> Unit
        }
        syncing?.cancel()
        synced = false
        _state.update { WatchSetupState(app = app, suggested = it.suggested) }
        recheck()
        startPolling()
    }

    fun chooseOrigin(pkg: String) {
        val state = _state.value
        val probe = state.probe ?: return
        if (state.app != WatchApp.OTHER || state.step != FlowStep.SHARING || pkg !in SetupFlow.availableOrigins(probe)) return
        checking?.cancel()
        settings.chooseWatchOrigin(pkg)
        _state.update { it.copy(origin = pkg, probe = probe.copy(sourcePackages = setOf(pkg))) }
        advance()
    }

    /** Back to the first screen. */
    fun repick() {
        poll?.cancel()
        checking?.cancel()
        syncing?.cancel()
        away = null
        _state.update { WatchSetupState(suggested = it.app ?: it.suggested) }
    }

    /** The user is leaving for another app or screen to do [what]. */
    fun leaving(what: Away) {
        away = what
    }

    /** "It's connected" on the watch step, for when Galaxy Wearable can't be opened or checked. */
    fun confirmWatch() {
        _state.update { it.copy(watchConfirmed = true) }
        advance()
    }

    /** Back in the app: whatever the user went to do counts as tried, then everything is checked again. */
    fun onResume() {
        when (away) {
            // Returning from Galaxy Wearable alone does not establish a connection.
            Away.SHARING, Away.SOURCE -> _state.update { it.copy(sharingVisited = true) }
            else -> Unit
        }
        away = null
        if (_state.value.app != null) {
            recheck()
            startPolling()
        }
    }

    fun recheck() {
        val app = _state.value.app ?: return
        val origin = _state.value.origin
        checking?.cancel()
        checking = viewModelScope.launch {
            val packages = if (origin != null) setOf(origin) else ConnectionChecker.packagesFor(app)
            val probe = try {
                checker.probe(packages, store.healthConnectSyncedAt, zone)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(checkFailed = true) }
                return@launch
            }
            if (!isActive || _state.value.app != app || _state.value.origin != origin) return@launch
            _state.update { it.copy(probe = probe, checkFailed = false) }
            advance()
        }
    }

    private fun advance() {
        val s = _state.value
        val step = SetupFlow.step(s.probe, s.app, s.watchConfirmed, s.sharingVisited)
        _state.update {
            it.copy(
                step = step,
                waitingSince = when {
                    step != FlowStep.WAITING -> 0
                    it.waitingSince == 0L -> System.currentTimeMillis()
                    else -> it.waitingSince
                },
            )
        }
        if (step == FlowStep.DONE) {
            poll?.cancel()
            syncOnce()
        }
    }

    /** While a step waits on something outside the app, look again every few seconds. */
    private fun startPolling() {
        if (poll?.isActive == true) return
        poll = viewModelScope.launch {
            while (isActive) {
                delay(POLL_MS)
                val step = _state.value.step
                if (step == FlowStep.DONE || _state.value.app == null) break
                if (checking?.isActive != true) recheck()
            }
        }
    }

    /** Brings the new data into the app once, so Home fills in straight after. */
    private fun syncOnce() {
        if (synced) return
        synced = true
        _state.update { it.copy(syncing = true, syncFailed = false) }
        syncing = viewModelScope.launch {
            try {
                sync.sync(30, zone, settings.dataSource)
                if (!isActive) return@launch
                store.healthConnectSyncedAt = System.currentTimeMillis()
                _state.update { it.copy(syncing = false) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(syncing = false, syncFailed = true) }
            }
        }
    }

    fun retry() {
        if (_state.value.syncFailed) synced = false
        _state.update { it.copy(checkFailed = false) }
        recheck()
        startPolling()
    }

    fun stop() {
        poll?.cancel()
    }

    private companion object {
        const val POLL_MS = 4_000L
    }
}
