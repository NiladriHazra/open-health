package dev.watchtracker

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Wearable
import dev.watchtracker.data.connectors.*
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant

/** Read-only hardware smoke test. Never prints samples, account names, timestamps or node IDs. */
class SourceCheckInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val out = Bundle()
        val screen = startActivitySync(Intent(targetContext, SourceCheckActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val checker = ConnectionChecker(targetContext)
            val probe = runBlocking { checker.probe(emptySet(), lastSync = 0L) }
            out.putString("health", "${probe.healthConnect} core=${probe.coreGranted} failures=${probe.readFailed}")
            for (source in listOf(WatchApp.SAMSUNG, WatchApp.GOOGLE_FIT, WatchApp.FITBIT)) {
                val packages = ConnectionChecker.packagesFor(source)
                val kinds = ConnectionStatus.sourceCounts(probe, packages).filterValues { it > 0 }.keys
                out.putString(source.name, "installed=${packages.any(checker::isInstalled)} recent=${kinds.joinToString()}")
            }
            val recent = System.currentTimeMillis() - 7*86400_000L
            val status = dev.watchtracker.data.watch.WatchStatusStore.get(targetContext).status.value
            val vitals = dev.watchtracker.data.watch.WatchVitalsStore.get(targetContext).entries.value
            out.putString("companion", "recentStatus=${(status?.receivedAt ?: 0L) > recent} recentData=${vitals.any { it.t > recent }}")
            out.putString("watchOrigin", runCatching {
                val records = runBlocking {
                    val now = Instant.now()
                    HealthConnectClient.getOrCreate(targetContext).readRecords(ReadRecordsRequest(
                        HeartRateRecord::class, TimeRangeFilter.between(now.minusSeconds(7*86400L), now),
                        dataOriginFilter = setOf(DataOrigin(ConnectionChecker.SAMSUNG_HEALTH)), ascendingOrder=false, pageSize=100
                    )).records
                }
                val fromWatch = records.any { it.metadata.device?.type == Device.TYPE_WATCH }
                val galaxy = records.any { it.metadata.device?.model?.contains("Galaxy", true) == true }
                "Samsung heart-rate source: watch=$fromWatch galaxyLabel=$galaxy"
            }.getOrElse { "unavailable: ${it.javaClass.simpleName}" })
            out.putString("wear", runCatching {
                val nodes = Tasks.await(Wearable.getNodeClient(targetContext).connectedNodes, 10, TimeUnit.SECONDS)
                "connected=${nodes.isNotEmpty()} nearby=${nodes.any { it.isNearby }} galaxy=${nodes.any { it.displayName.contains("Galaxy", true) }}"
            }.getOrElse { "unavailable: ${it.javaClass.simpleName}" })
        } finally {
            runOnMainSync { screen.finish() }
        }
        finish(Activity.RESULT_OK, out)
    }
}
