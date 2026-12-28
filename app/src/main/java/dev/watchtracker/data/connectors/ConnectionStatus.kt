package dev.watchtracker.data.connectors

import java.util.Locale

/** The kinds of data the setup check looks for from the watch app. */
enum class DataKind(val label: String, val unit: String, val unitOne: String) {
    STEPS("Steps", "step entries", "step entry"),
    HEART_RATE("Heart rate", "readings", "reading"),
    SLEEP("Sleep", "nights", "night"),
    WORKOUTS("Workouts", "workouts", "workout"),
}

/** Whether Health Connect itself can be used on this phone. */
enum class HealthConnectState { READY, NEEDS_UPDATE, MISSING }

/** One-tap fixes the screen knows how to run. */
enum class Fix {
    INSTALL_HEALTH_CONNECT,
    UPDATE_HEALTH_CONNECT,
    GRANT_ACCESS,
    INSTALL_SOURCE,
    TURN_ON_SHARING,
    SYNC,
}

enum class StepState { DONE, TODO, WAITING }

enum class StepId { HEALTH_CONNECT, ACCESS, SOURCE_APP, SHARING, SYNC }

/** One line of the "Your watch" checklist; [fix] is the button that resolves it, if any. */
data class SetupStep(
    val id: StepId,
    val title: String,
    val detail: String,
    val state: StepState,
    val fix: Fix? = null,
    val fixLabel: String? = null,
)

/**
 * Everything the setup check measured. [recent] is record counts per kind per app package over
 * the last week, read straight from Health Connect rather than the cache.
 */
data class ConnectionProbe(
    val healthConnect: HealthConnectState,
    val granted: Int,
    val requestable: Int,
    /** True when steps, heart rate, sleep and workouts can all be read. */
    val coreGranted: Boolean,
    val sourceInstalled: Boolean,
    val sourcePackages: Set<String>,
    val recent: Map<DataKind, Map<String, Int>>,
    val lastSync: Long,
    /** Kinds whose Health Connect read failed; unknown, not empty. */
    val readFailed: Set<DataKind> = emptySet(),
    /** Newest record from the source in the last 30 days, 0 when there is none. */
    val sourceLastSeen: Long = 0,
    /** Null when background reading is unsupported or access could not be verified. */
    val backgroundRead: Boolean? = null,
)

/** Where the watch connection stands, worked out from a [ConnectionProbe]. */
data class ConnectionReport(val steps: List<SetupStep>, val headline: String, val connected: Boolean) {
    /** First step still needing the user, which the card highlights. */
    val next: SetupStep? get() = steps.firstOrNull { it.state == StepState.TODO }
}

/** Pure logic behind the "Your watch" card, kept free of Android so it can be unit tested. */
object ConnectionStatus {

    /** Records [packages] wrote per kind in the probe window; with no packages, any app but ours counts. */
    fun sourceCounts(probe: ConnectionProbe, packages: Set<String> = probe.sourcePackages): Map<DataKind, Int> =
        DataKind.entries.associateWith { kind ->
            probe.recent[kind].orEmpty().filterKeys { if (packages.isEmpty()) it != OWN_PACKAGE else it in packages }.values.sum()
        }

    /** Our own package, never a data source. */
    const val OWN_PACKAGE = "dev.watchtracker"

    fun report(probe: ConnectionProbe, sourceName: String, now: Long = System.currentTimeMillis(), originOnly: Boolean = false): ConnectionReport {
        val steps = mutableListOf<SetupStep>()
        val hcReady = probe.healthConnect == HealthConnectState.READY

        steps += when (probe.healthConnect) {
            HealthConnectState.READY -> SetupStep(StepId.HEALTH_CONNECT, "Health Connect", "Ready on this phone", StepState.DONE)
            HealthConnectState.NEEDS_UPDATE -> SetupStep(
                StepId.HEALTH_CONNECT, "Health Connect", "Needs an update",
                StepState.TODO, Fix.UPDATE_HEALTH_CONNECT, "Update",
            )
            HealthConnectState.MISSING -> SetupStep(
                StepId.HEALTH_CONNECT, "Health Connect", "Free app from Google",
                StepState.TODO, Fix.INSTALL_HEALTH_CONNECT, "Install",
            )
        }

        val granted = probe.granted.coerceAtMost(probe.requestable)
        steps += when {
            !hcReady -> SetupStep(StepId.ACCESS, "Permission to read", "After Health Connect is ready", StepState.WAITING)
            granted == 0 -> SetupStep(
                StepId.ACCESS, "Permission to read", "We can't read anything yet",
                StepState.TODO, Fix.GRANT_ACCESS, "Allow",
            )
            !probe.coreGranted -> SetupStep(
                StepId.ACCESS, "Permission to read", "$granted of ${probe.requestable} allowed, core data off",
                StepState.TODO, Fix.GRANT_ACCESS, "Allow all",
            )
            granted < probe.requestable -> SetupStep(
                StepId.ACCESS, "Permission to read", "$granted of ${probe.requestable} allowed",
                StepState.DONE, Fix.GRANT_ACCESS, "Allow the rest",
            )
            else -> SetupStep(StepId.ACCESS, "Permission to read", "All ${probe.requestable} allowed", StepState.DONE)
        }

        // A bridge can be a valid writer even when Android hides its package from this app.
        steps += if (originOnly) {
            SetupStep(StepId.SOURCE_APP, sourceName, "Selected Health Connect source", StepState.DONE)
        } else if (probe.sourceInstalled) {
            SetupStep(StepId.SOURCE_APP, "$sourceName app", "Installed", StepState.DONE)
        } else {
            SetupStep(StepId.SOURCE_APP, "$sourceName app", "Not on this phone", StepState.TODO, Fix.INSTALL_SOURCE, "Get it")
        }

        val counts = sourceCounts(probe)
        val found = DataKind.entries.filter { (counts[it] ?: 0) > 0 }
        val unreadable = found.isEmpty() && probe.readFailed.isNotEmpty()
        steps += when {
            !probe.sourceInstalled && !originOnly -> SetupStep(StepId.SHARING, "$sourceName is sharing", "After it's installed", StepState.WAITING)
            !hcReady || granted == 0 -> SetupStep(StepId.SHARING, "$sourceName is sharing", "We'll check once we can read", StepState.WAITING)
            // A failed read says nothing about sharing, so don't blame the watch app for it.
            unreadable -> SetupStep(
                StepId.SHARING, "$sourceName is sharing", "No answer from Health Connect",
                StepState.WAITING, Fix.SYNC, "Check again",
            )
            found.isEmpty() && probe.sourceLastSeen > 0 -> SetupStep(
                StepId.SHARING, "$sourceName is sharing",
                "Last data ${ago(probe.sourceLastSeen, now)}, may not be syncing",
                StepState.TODO, Fix.TURN_ON_SHARING, "Fix it",
            )
            found.isEmpty() -> SetupStep(
                StepId.SHARING, "$sourceName is sharing", "Allowed, but nothing sent yet",
                StepState.TODO, Fix.TURN_ON_SHARING, "Fix it",
            )
            else -> SetupStep(
                StepId.SHARING, "$sourceName is sharing",
                "${listPhrase(found.map { it.label.lowercase(Locale.US) }).replaceFirstChar { it.uppercase() }} this week",
                StepState.DONE,
                if (found.size < DataKind.entries.size) Fix.TURN_ON_SHARING else null,
                if (found.size < DataKind.entries.size) "Share more" else null,
            )
        }

        val canSync = hcReady && granted > 0
        steps += when {
            !canSync -> SetupStep(StepId.SYNC, "Synced", "Not yet", StepState.WAITING)
            probe.lastSync <= 0 -> SetupStep(StepId.SYNC, "Synced", "Not yet", StepState.TODO, Fix.SYNC, "Sync now")
            else -> SetupStep(StepId.SYNC, "Synced", "Last synced ${ago(probe.lastSync, now)}", StepState.DONE, Fix.SYNC, "Sync now")
        }

        val todo = steps.count { it.state == StepState.TODO }
        val connected = todo == 0 && found.isNotEmpty()
        val sharingOnly = todo == 1 && steps.single { it.state == StepState.TODO }.id == StepId.SHARING
        val headline = when {
            connected -> "$sourceName is connected"
            sharingOnly -> "No data from $sourceName yet"
            todo == 1 -> "One step left"
            todo > 1 -> "$todo steps left"
            else -> "Almost there"
        }
        return ConnectionReport(steps, headline, connected)
    }

    /** "Found 7 nights, 12 workouts and 30 days of steps", or a nudge when nothing came in. */
    fun syncSummary(heartRate: Int, nights: Int, workouts: Int, stepDays: Int, sourceName: String): String {
        val parts = buildList {
            if (nights > 0) add("$nights ${if (nights == 1) "night" else "nights"}")
            if (workouts > 0) add("$workouts ${if (workouts == 1) "workout" else "workouts"}")
            if (stepDays > 0) add("$stepDays ${if (stepDays == 1) "day" else "days"} of steps")
        }
        if (parts.isEmpty() && heartRate > 0) return "Found ${grouped(heartRate)} heart rate ${if (heartRate == 1) "reading" else "readings"}"
        return if (parts.isEmpty()) "Nothing yet. Is $sourceName sharing?" else "Found ${listPhrase(parts)}"
    }

    /** "a", "a and b", "a, b and c". */
    fun listPhrase(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
    }

    /** Short relative time: "just now", "5 min ago", "3 h ago", "2 days ago". */
    fun ago(then: Long, now: Long): String {
        val minutes = ((now - then) / 60_000).coerceAtLeast(0)
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 48 * 60 -> "${minutes / 60} h ago"
            else -> "${minutes / (24 * 60)} days ago"
        }
    }

    fun grouped(n: Int): String = String.format(Locale.US, "%,d", n)
}
