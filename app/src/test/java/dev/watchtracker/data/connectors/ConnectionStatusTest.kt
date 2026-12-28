package dev.watchtracker.data.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionStatusTest {
    private val samsung = "com.sec.android.app.shealth"
    private val now = 1_700_000_000_000L

    private fun probe(
        hc: HealthConnectState = HealthConnectState.READY,
        granted: Int = 34,
        core: Boolean = true,
        installed: Boolean = true,
        recent: Map<DataKind, Map<String, Int>> = mapOf(
            DataKind.STEPS to mapOf(samsung to 120),
            DataKind.HEART_RATE to mapOf(samsung to 4_000, "com.google.android.apps.fitness" to 10),
            DataKind.SLEEP to mapOf(samsung to 7),
            DataKind.WORKOUTS to mapOf(samsung to 3),
        ),
        lastSync: Long = now - 5 * 60_000,
    ) = ConnectionProbe(hc, granted, 34, core, installed, setOf(samsung), recent, lastSync)

    private fun ConnectionReport.step(id: StepId) = steps.single { it.id == id }

    @Test
    fun `everything in place reads as connected`() {
        val r = ConnectionStatus.report(probe(), "Samsung Health", now)
        assertTrue(r.connected)
        assertEquals("Samsung Health is connected", r.headline)
        assertNull(r.next)
        assertTrue(r.steps.all { it.state == StepState.DONE })
        assertEquals("Last synced 5 min ago", r.step(StepId.SYNC).detail)
    }

    @Test
    fun `missing Health Connect blocks the rest and offers an install`() {
        val r = ConnectionStatus.report(probe(hc = HealthConnectState.MISSING, granted = 0, recent = emptyMap()), "Samsung Health", now)
        assertEquals(Fix.INSTALL_HEALTH_CONNECT, r.next?.fix)
        assertEquals(StepState.WAITING, r.step(StepId.ACCESS).state)
        assertEquals(StepState.WAITING, r.step(StepId.SHARING).state)
        assertEquals(StepState.WAITING, r.step(StepId.SYNC).state)
        assertFalse(r.connected)
    }

    @Test
    fun `no permissions asks to allow before checking sharing`() {
        val r = ConnectionStatus.report(probe(granted = 0, core = false, recent = emptyMap()), "Samsung Health", now)
        assertEquals(StepId.ACCESS, r.next?.id)
        assertEquals(Fix.GRANT_ACCESS, r.next?.fix)
        assertEquals(StepState.WAITING, r.step(StepId.SHARING).state)
    }

    @Test
    fun `partial permissions without the core ones still need fixing`() {
        val r = ConnectionStatus.report(probe(granted = 10, core = false), "Samsung Health", now)
        assertEquals(StepState.TODO, r.step(StepId.ACCESS).state)
        assertEquals("Allow all", r.step(StepId.ACCESS).fixLabel)
    }

    @Test
    fun `optional permissions missing is fine but offers the rest`() {
        val access = ConnectionStatus.report(probe(granted = 30), "Samsung Health", now).step(StepId.ACCESS)
        assertEquals(StepState.DONE, access.state)
        assertEquals("30 of 34 allowed", access.detail)
        assertEquals(Fix.GRANT_ACCESS, access.fix)
    }

    @Test
    fun `allowed but the watch app wrote nothing points at its sharing switch`() {
        val others = mapOf(DataKind.STEPS to mapOf("com.google.android.apps.fitness" to 50))
        val r = ConnectionStatus.report(probe(recent = others), "Samsung Health", now)
        val sharing = r.step(StepId.SHARING)
        assertEquals(StepState.TODO, sharing.state)
        assertEquals(Fix.TURN_ON_SHARING, sharing.fix)
        assertEquals("Allowed, but nothing sent yet", sharing.detail)
        assertEquals("No data from Samsung Health yet", r.headline)
        assertFalse(r.connected)
    }

    @Test
    fun `old data only says the watch may have stopped syncing`() {
        val p = probe(recent = emptyMap()).copy(sourceLastSeen = now - 9 * 24 * 60 * 60_000L)
        val sharing = ConnectionStatus.report(p, "Samsung Health", now).step(StepId.SHARING)
        assertEquals(StepState.TODO, sharing.state)
        assertTrue(sharing.detail.contains("9 days ago"))
        assertTrue(sharing.detail.contains("may not be syncing"))
    }

    @Test
    fun `a failed read is never shown as no data or connected`() {
        val p = probe(recent = emptyMap()).copy(readFailed = DataKind.entries.toSet())
        val r = ConnectionStatus.report(p, "Samsung Health", now)
        assertEquals(StepState.WAITING, r.step(StepId.SHARING).state)
        assertFalse(r.connected)
        assertFalse(r.step(StepId.SHARING).detail.contains("hasn't sent"))
    }

    @Test
    fun `with no source packages any app but ours counts`() {
        val p = probe(recent = mapOf(DataKind.STEPS to mapOf("com.garmin.android.apps.connectmobile" to 5, ConnectionStatus.OWN_PACKAGE to 9)))
            .copy(sourcePackages = emptySet())
        assertEquals(5, ConnectionStatus.sourceCounts(p)[DataKind.STEPS])
    }

    @Test
    fun `some kinds missing still counts as sharing and names the gap`() {
        val partial = mapOf(DataKind.STEPS to mapOf(samsung to 5), DataKind.HEART_RATE to mapOf(samsung to 9))
        val sharing = ConnectionStatus.report(probe(recent = partial), "Samsung Health", now).step(StepId.SHARING)
        assertEquals(StepState.DONE, sharing.state)
        assertEquals("Steps and heart rate this week", sharing.detail)
        assertEquals("Share more", sharing.fixLabel)
    }

    @Test
    fun `app not installed offers the store`() {
        val r = ConnectionStatus.report(probe(installed = false, recent = emptyMap()), "Samsung Health", now)
        assertEquals(Fix.INSTALL_SOURCE, r.next?.fix)
        assertEquals(StepState.WAITING, r.step(StepId.SHARING).state)
    }

    @Test
    fun `never synced asks to sync`() {
        val sync = ConnectionStatus.report(probe(lastSync = 0), "Samsung Health", now).step(StepId.SYNC)
        assertEquals(StepState.TODO, sync.state)
        assertEquals(Fix.SYNC, sync.fix)
    }

    @Test
    fun `source counts ignore other apps`() {
        val counts = ConnectionStatus.sourceCounts(probe())
        assertEquals(4_000, counts[DataKind.HEART_RATE])
        assertEquals(7, counts[DataKind.SLEEP])
    }

    @Test
    fun `sync summary reads naturally`() {
        assertEquals(
            "Found 7 nights, 12 workouts and 30 days of steps",
            ConnectionStatus.syncSummary(1234, 7, 12, 30, "Samsung Health"),
        )
        assertEquals("Found 1,234 heart rate readings", ConnectionStatus.syncSummary(1234, 0, 0, 0, "Samsung Health"))
        assertEquals("Found 1 night", ConnectionStatus.syncSummary(0, 1, 0, 0, "Samsung Health"))
        assertEquals("Nothing yet. Is Fitbit sharing?", ConnectionStatus.syncSummary(0, 0, 0, 0, "Fitbit"))
    }

    @Test
    fun `relative times`() {
        assertEquals("just now", ConnectionStatus.ago(now - 10_000, now))
        assertEquals("3 h ago", ConnectionStatus.ago(now - 3 * 3_600_000, now))
        assertEquals("3 days ago", ConnectionStatus.ago(now - 3 * 86_400_000L, now))
    }

    @Test
    fun `no em dashes in anything the card says`() {
        val probes = listOf(
            probe(),
            probe(hc = HealthConnectState.NEEDS_UPDATE),
            probe(granted = 0, core = false),
            probe(installed = false),
            probe(recent = emptyMap()),
            probe(lastSync = 0),
        )
        val text = probes.flatMap { p -> ConnectionStatus.report(p, "Samsung Health", now).steps.flatMap { listOf(it.title, it.detail, it.fixLabel.orEmpty()) } }
        assertTrue(text.none { '—' in it })
    }

    @Test
    fun `observed origin can share without declaring its app installed`() {
        val pkg = "example.bridge"
        val raw = probe(installed = false, recent = mapOf(DataKind.SLEEP to mapOf(pkg to 2))).copy(sourcePackages = setOf(pkg))
        val status = ConnectionStatus.report(raw, "Selected bridge", now, originOnly = true)
        assertTrue(status.connected)
        assertEquals("Selected Health Connect source", status.step(StepId.SOURCE_APP).detail)
        val other = raw.copy(recent = mapOf(DataKind.STEPS to mapOf(samsung to 9)))
        assertFalse(ConnectionStatus.report(other, "Selected bridge", now, originOnly = true).connected)
    }
}
