package dev.watchtracker.data.connectors

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupFlowTest {
    private val samsung = "com.sec.android.app.shealth"
    private val now = 1_700_000_000_000L

    private fun probe(
        hc: HealthConnectState = HealthConnectState.READY,
        granted: Int = 34,
        core: Boolean = true,
        installed: Boolean = true,
        recent: Map<DataKind, Map<String, Int>> = emptyMap(),
        lastSeen: Long = 0,
        packages: Set<String> = setOf(samsung),
    ) = ConnectionProbe(hc, granted, 34, core, installed, packages, recent, 0, sourceLastSeen = lastSeen)

    private fun step(p: ConnectionProbe?, app: WatchApp? = WatchApp.SAMSUNG, watch: Boolean = false, sharing: Boolean = false) =
        SetupFlow.step(p, app, watch, sharing, now)

    @Test
    fun `starts by picking the watch app`() {
        assertEquals(FlowStep.PICK, step(probe(), app = null))
    }

    @Test
    fun `walks Health Connect, access and the app in order`() {
        assertEquals(FlowStep.HEALTH_CONNECT, step(probe(hc = HealthConnectState.MISSING)))
        assertEquals(FlowStep.HEALTH_CONNECT, step(probe(hc = HealthConnectState.NEEDS_UPDATE)))
        assertEquals(FlowStep.ACCESS, step(probe(granted = 0)))
        assertEquals(FlowStep.ACCESS, step(probe(core = false)))
        assertEquals(FlowStep.SOURCE_APP, step(probe(installed = false)))
    }

    @Test
    fun `Samsung asks about the watch, then sharing, then waits`() {
        assertEquals(FlowStep.WATCH, step(probe()))
        assertEquals(FlowStep.SHARING, step(probe(), watch = true))
        assertEquals(FlowStep.WAITING, step(probe(), watch = true, sharing = true))
    }

    @Test
    fun `fresh data from the watch app skips the watch question`() {
        assertEquals(FlowStep.SHARING, step(probe(lastSeen = now - 60 * 60_000)))
        assertEquals(FlowStep.WATCH, step(probe(lastSeen = now - 5 * 24 * 60 * 60_000L)))
    }

    @Test
    fun `real data finishes from any step past access`() {
        val data = mapOf(DataKind.STEPS to mapOf(samsung to 12))
        assertEquals(FlowStep.DONE, step(probe(recent = data)))
        val other = mapOf(DataKind.STEPS to mapOf("com.whoop.android" to 3))
        assertEquals(FlowStep.WATCH, step(probe(recent = other)))
    }

    @Test
    fun `other watches require the user to choose a writer that actually sent records`() {
        val p = probe(installed = false, packages = emptySet())
        assertEquals(FlowStep.SHARING, step(p, app = WatchApp.OTHER))
        val data = probe(packages = emptySet(), recent = mapOf(DataKind.HEART_RATE to mapOf("com.garmin.android.apps.connectmobile" to 40)))
        assertEquals(FlowStep.SHARING, step(data, app = WatchApp.OTHER))
        val selected = data.copy(sourcePackages = setOf("com.garmin.android.apps.connectmobile"))
        assertEquals(FlowStep.DONE, step(selected, app = WatchApp.OTHER))
        assertEquals(FlowStep.SHARING, step(data.copy(sourcePackages = setOf("fi.polar.polarflow")), WatchApp.OTHER))
    }

    @Test
    fun `only external writers with positive records are candidates and totals do not mix`() {
        val bridge = "example.bridge"
        val polar = "fi.polar.polarflow"
        val data = probe(packages = setOf(bridge), recent = mapOf(
            DataKind.STEPS to mapOf("android" to 4, "com.android.healthconnect.phone.abc" to 9,
                ConnectionStatus.OWN_PACKAGE to 21, "com.google.android.apps.healthdata" to 7,
                "com.xiaomi.wearable" to 0, polar to 26, bridge to 3),
            DataKind.SLEEP to mapOf(bridge to 2, polar to 5),
        ))
        assertEquals(listOf(bridge, polar), SetupFlow.availableOrigins(data))
        assertEquals(listOf(DataKind.STEPS to 3, DataKind.SLEEP to 2), SetupFlow.arrived(data))
        assertEquals(FlowStep.SHARING, step(data.copy(sourcePackages = setOf("android")), WatchApp.OTHER))
        assertEquals(FlowStep.ACCESS, step(data.copy(coreGranted = false), WatchApp.OTHER))
    }

    @Test
    fun `preselects what's installed`() {
        assertEquals(WatchApp.SAMSUNG, SetupFlow.preselect(samsungInstalled = true, googleInstalled = true))
        assertEquals(WatchApp.GOOGLE_FIT, SetupFlow.preselect(samsungInstalled = false, googleInstalled = true))
        assertEquals(null, SetupFlow.preselect(samsungInstalled = false, googleInstalled = false))
    }

    @Test
    fun `progress steps fit the app`() {
        assertEquals(FlowStep.entries, SetupFlow.stepsFor(WatchApp.SAMSUNG))
        assertEquals(false, FlowStep.WATCH in SetupFlow.stepsFor(WatchApp.GOOGLE_FIT))
        assertEquals(false, FlowStep.SOURCE_APP in SetupFlow.stepsFor(WatchApp.OTHER))
    }

    @Test
    fun `Google Fit and Fitbit require records from the selected provider`() {
        val fitbit = ConnectionChecker.FITBIT
        val googleFit = ConnectionChecker.GOOGLE_FIT
        for ((app, pkg) in listOf(WatchApp.FITBIT to fitbit, WatchApp.GOOGLE_FIT to googleFit)) {
            val origins = ConnectionChecker.packagesFor(app)
            assertEquals(setOf(pkg), origins)
            val other = if (pkg == fitbit) googleFit else fitbit
            val wrong = probe(packages = origins, recent = mapOf(DataKind.STEPS to mapOf(other to 120)))
            assertEquals(FlowStep.SHARING, step(wrong, app))
            val right = probe(packages = origins, recent = mapOf(DataKind.STEPS to mapOf(pkg to 10, other to 120)))
            assertEquals(FlowStep.DONE, step(right, app))
            assertEquals(10, ConnectionStatus.sourceCounts(right)[DataKind.STEPS])
        }
        assertEquals(WatchApp.FITBIT, SetupFlow.preselect(false, true, true))
    }
}
