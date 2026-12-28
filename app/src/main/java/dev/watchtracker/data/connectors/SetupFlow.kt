package dev.watchtracker.data.connectors

/** Which watch app the guided setup connects. OTHER requires the user to identify the actual Health Connect writer. */
enum class WatchApp { SAMSUNG, FITBIT, GOOGLE_FIT, OTHER }

/** The guided setup, one screen at a time, in order. */
enum class FlowStep { PICK, HEALTH_CONNECT, ACCESS, SOURCE_APP, WATCH, SHARING, WAITING, DONE }

/**
 * Where the guided setup stands. Every step after [FlowStep.PICK] completes on its own once its
 * condition shows up in a [ConnectionProbe], so the user never has to say they did it. The two
 * things Health Connect can't tell us (the watch being connected to its companion app, and the
 * user having opened the sharing screen) are remembered as [watchConfirmed] and [sharingVisited],
 * and fresh data from the source skips them anyway.
 */
object SetupFlow {

    /** Data newer than this means the watch is syncing, so its "connected?" step is already done. */
    const val FRESH_MS = 36 * 60 * 60 * 1000L

    fun step(
        probe: ConnectionProbe?,
        app: WatchApp?,
        watchConfirmed: Boolean,
        sharingVisited: Boolean,
        now: Long = System.currentTimeMillis(),
    ): FlowStep {
        if (app == null) return FlowStep.PICK
        probe ?: return FlowStep.HEALTH_CONNECT
        if (probe.healthConnect != HealthConnectState.READY) return FlowStep.HEALTH_CONNECT
        if (probe.granted == 0 || !probe.coreGranted) return FlowStep.ACCESS
        if (app != WatchApp.OTHER && !probe.sourceInstalled) return FlowStep.SOURCE_APP
        // An unrelated phone, scale or second watch may already be writing data.
        if (app == WatchApp.OTHER) {
            val selected = probe.sourcePackages.singleOrNull() ?: return FlowStep.SHARING
            if (selected !in availableOrigins(probe)) return FlowStep.SHARING
        }
        if (hasData(probe)) return FlowStep.DONE
        val fresh = probe.sourceLastSeen > 0 && now - probe.sourceLastSeen < FRESH_MS
        if (app == WatchApp.SAMSUNG && !watchConfirmed && !fresh) return FlowStep.WATCH
        if (!sharingVisited) return FlowStep.SHARING
        return FlowStep.WAITING
    }

    /** Only external apps that supplied at least one measured record in this probe. */
    fun availableOrigins(probe: ConnectionProbe): List<String> =
        probe.recent.values.flatMap { records -> records.filterValues { it > 0 }.keys }
            .filterNot { it.isBlank() || it == ConnectionStatus.OWN_PACKAGE || it == "android" ||
                it.startsWith("com.android.healthconnect.phone") || it in ConnectionChecker.HEALTH_CONNECT_PACKAGES }
            .distinct().sorted()

    /** Real steps, heart rate, sleep or workouts from the source arrived in the probe window. */
    fun hasData(probe: ConnectionProbe): Boolean = ConnectionStatus.sourceCounts(probe).values.any { it > 0 }

    /** The steps shown in the progress bar for [app], in order. */
    fun stepsFor(app: WatchApp?): List<FlowStep> = when (app) {
        WatchApp.SAMSUNG -> FlowStep.entries
        WatchApp.OTHER -> FlowStep.entries - FlowStep.SOURCE_APP - FlowStep.WATCH - FlowStep.WAITING
        else -> FlowStep.entries - FlowStep.WATCH
    }

    /** "1,234 heart rate readings, 7 nights of sleep and 3 workouts", what the success screen lists. */
    fun arrived(probe: ConnectionProbe): List<Pair<DataKind, Int>> =
        ConnectionStatus.sourceCounts(probe).filterValues { it > 0 }.toList()

    /** The app to suggest first: whichever watch app is installed, Samsung Health winning a tie. */
    fun preselect(samsungInstalled: Boolean, googleInstalled: Boolean, fitbitInstalled: Boolean = false): WatchApp? = when {
        samsungInstalled -> WatchApp.SAMSUNG
        fitbitInstalled -> WatchApp.FITBIT
        googleInstalled -> WatchApp.GOOGLE_FIT
        else -> null
    }
}
