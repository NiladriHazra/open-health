package dev.watchtracker.data.connectors

import java.util.Locale

/** The filter chips over the app grid. */
enum class AppCategory(val label: String) {
    FITNESS("Fitness"),
    HEALTH("Health"),
    NUTRITION("Nutrition"),
    SLEEP("Sleep"),
    WELLNESS("Wellness"),
}

/**
 * How a tile connects: signing in online, the app on this phone sharing through Health Connect,
 * or pasting the service's own API key.
 */
enum class ConnectWay { ONLINE, PHONE, KEY, NONE }

/** What a tile shows. */
enum class ServiceStatus { CONNECTED, CONNECTING, AVAILABLE, COMING_SOON }

/** One value a key-based service needs, e.g. an API key or a site ID. [name] is the provider's field. */
data class KeyField(val name: String, val label: String, val secret: Boolean = false)

/**
 * One app in the catalogue. [pkg] is its Android package when it shares through Health Connect;
 * [online] is its id with the online connection provider when it can be signed in to directly.
 * [launchPkg] is an app that can only be opened, not read. [shareSteps] is where in the app its
 * Health Connect switch lives. [keyFields] describes a key-based connection.
 */
data class CatalogApp(
    val id: String,
    val name: String,
    val blurb: String,
    val category: AppCategory,
    val pkg: String? = null,
    val online: String? = null,
    val logoUrl: String? = null,
    val launchPkg: String? = null,
    val shareSteps: String? = null,
    val keyFields: List<KeyField> = emptyList(),
    /** Shown on the connect sheet of a key-based service, so people know what they're linking. */
    val keyNote: String? = null,
) {
    /** The app to open from its sheet, if any. */
    val openPkg: String? get() = pkg ?: launchPkg
}

data class CatalogTile(val app: CatalogApp, val way: ConnectWay, val status: ServiceStatus)

/** Everything a user can connect, merged from the phone apps we know and the online catalogue. */
object ServiceCatalog {

    /** Apps we know, in display order. Phone apps all write to Health Connect, which we read. */
    val KNOWN = listOf(
        CatalogApp("strava", "Strava", "Recent workouts", AppCategory.FITNESS, pkg = "com.strava", online = "strava"),
        CatalogApp(
            "whoop", "WHOOP", "Recovery, strain and sleep", AppCategory.FITNESS, pkg = "com.whoop.android", online = "whoop",
            shareSteps = "More › Integrations › Health Connect",
        ),
        CatalogApp("garmin", "Garmin Connect", "Workouts and stress", AppCategory.FITNESS, pkg = "com.garmin.android.apps.connectmobile", online = "garmin"),
        CatalogApp("polar", "Polar Flow", "Training load and runs", AppCategory.FITNESS, pkg = "fi.polar.polarflow"),
        CatalogApp("peloton", "Peloton", "Rides and classes", AppCategory.FITNESS, pkg = "com.onepeloton.callisto"),
        CatalogApp("nike_run_club", "Nike Run Club", "Guided runs and pace", AppCategory.FITNESS, pkg = "com.nike.plusgps"),
        CatalogApp("suunto", "Suunto", "Outdoor sports watches", AppCategory.FITNESS, pkg = "com.stt.android.suunto"),
        CatalogApp("zepp", "Zepp", "Amazfit watch data", AppCategory.FITNESS, pkg = "com.huami.watch.hmwatchmanager"),
        CatalogApp("mi_fitness", "Mi Fitness", "Xiaomi band and watch", AppCategory.FITNESS, pkg = "com.xiaomi.wearable"),
        CatalogApp(
            "alltrails", "AllTrails", "Hikes and trail runs", AppCategory.FITNESS, pkg = "com.alltrails.alltrails",
            shareSteps = "Profile › Settings › Health Connect",
        ),
        CatalogApp("withings", "Withings", "Scales and BP", AppCategory.HEALTH, pkg = "com.withings.wiscale2", online = "withings"),
        CatalogApp("omron", "OMRON connect", "Blood pressure", AppCategory.HEALTH, pkg = "jp.co.omron.healthcare.omron_connect"),
        CatalogApp("myfitnesspal", "MyFitnessPal", "Meals and calories", AppCategory.NUTRITION, pkg = "com.myfitnesspal.android", online = "myfitnesspal"),
        CatalogApp("cronometer", "Cronometer", "Nutrients and macros", AppCategory.NUTRITION, pkg = "com.cronometer.android.gold", online = "cronometer"),
        CatalogApp("loseit", "Lose It!", "Calorie counting", AppCategory.NUTRITION, pkg = "com.fitnow.loseit"),
        CatalogApp("oura", "Oura", "Ring sleep, readiness", AppCategory.SLEEP, pkg = "com.ouraring.oura", online = "oura"),
        CatalogApp("ultrahuman", "Ultrahuman", "Ring sleep, recovery", AppCategory.SLEEP, pkg = "com.ultrahuman.android"),
        CatalogApp("sleep_as_android", "Sleep as Android", "Smart alarm", AppCategory.SLEEP, pkg = "com.urbandroid.sleep"),
        CatalogApp("sleep_cycle", "Sleep Cycle", "Sleep sounds", AppCategory.SLEEP, pkg = "com.northcube.sleepcycle"),
        CatalogApp("exist", "Exist", "Activity and workouts", AppCategory.WELLNESS, online = "exist"),
        CatalogApp(
            "mindbody", "Mindbody", "Studio access", AppCategory.WELLNESS, online = "mindbody",
            launchPkg = "com.mindbodyonline.connect",
            keyFields = listOf(KeyField("generic_api_key", "API key", secret = true), KeyField("generic_id", "Site ID")),
            keyNote = "For studios. Needs an API key and site ID.",
        ),
    )

    /** Online services that aren't personal data (AllTrails' is a trail search), never shown as tiles. */
    val HIDDEN_ONLINE = setOf("alltrails_mcp", "polar")

    /** Handled by the watch card above the grid, so never shown as tiles. */
    val WATCH_APPS = setOf("fitbit", "googlefit", "google_fit", "samsung_health", "com.fitbit.FitbitMobile", "com.google.android.apps.fitness", "com.sec.android.app.shealth")

    /**
     * Known apps (with the online logo filled in) plus every other health, fitness or wellness
     * service the online catalogue offers, ready or not.
     */
    fun merge(toolkits: List<Toolkit>): List<CatalogApp> {
        val bySlug = toolkits.associateBy { it.slug }
        val knownOnline = KNOWN.mapNotNull { it.online }.toSet()
        val known = KNOWN.map { app -> app.copy(logoUrl = app.online?.let { bySlug[it]?.logo }) }
        val extra = toolkits
            .filter { it.slug !in knownOnline && it.slug !in WATCH_APPS && it.slug !in HIDDEN_ONLINE }
            .distinctBy { it.slug }
            .map { t ->
                CatalogApp(
                    id = t.slug,
                    name = when (t.slug) {
                        "google_health" -> "Google Health"
                        "dexcom" -> "Dexcom"
                        else -> t.name.removeSuffix(" MCP")
                    },
                    blurb = when (t.slug) {
                        "google_health" -> "Recent workouts"
                        "dexcom" -> "Recent glucose readings"
                        else -> blurbOf(t.description)
                    },
                    category = when (t.slug) {
                        "google_health" -> AppCategory.FITNESS
                        "dexcom" -> AppCategory.HEALTH
                        else -> categoryOf(t)
                    },
                    online = t.slug,
                    logoUrl = t.logo,
                )
            }
        return known + extra
    }

    /** Best filter chip for an online service, from its categories and description. */
    fun categoryOf(toolkit: Toolkit): AppCategory {
        val text = (toolkit.categories + toolkit.description).joinToString(" ").lowercase(Locale.US)
        return when {
            listOf("nutrition", "food", "diet", "meal", "calorie").any { it in text } -> AppCategory.NUTRITION
            "sleep" in text -> AppCategory.SLEEP
            listOf("fitness", "sport", "workout", "exercise", "running", "cycling").any { it in text } -> AppCategory.FITNESS
            listOf("health", "medical", "clinic", "patient").any { it in text } -> AppCategory.HEALTH
            else -> AppCategory.WELLNESS
        }
    }

    /**
     * Where one app stands. Online sign-in wins when it's possible, since it brings more detail;
     * otherwise an app on the phone connects by sharing through Health Connect.
     */
    fun tile(
        app: CatalogApp,
        toolkit: Toolkit?,
        account: ConnectedAccount?,
        phoneSharing: Boolean,
        directReady: Boolean = false,
        directConnected: Boolean = false,
    ): CatalogTile {
        val onlineReady = toolkit?.ready == true || directReady
        // Key-based services need no sign-in app, only tools to read with.
        val keyReady = app.keyFields.isNotEmpty() && (toolkit?.toolsCount ?: 0) > 0
        val signedIn = if (app.keyFields.isNotEmpty()) ConnectWay.KEY else ConnectWay.ONLINE
        return when {
            account?.active == true || directConnected -> CatalogTile(app, signedIn, ServiceStatus.CONNECTED)
            account?.pending == true -> CatalogTile(app, signedIn, ServiceStatus.CONNECTING)
            app.pkg != null && phoneSharing -> CatalogTile(app, ConnectWay.PHONE, ServiceStatus.CONNECTED)
            keyReady -> CatalogTile(app, ConnectWay.KEY, ServiceStatus.AVAILABLE)
            onlineReady -> CatalogTile(app, ConnectWay.ONLINE, ServiceStatus.AVAILABLE)
            app.pkg != null -> CatalogTile(app, ConnectWay.PHONE, ServiceStatus.AVAILABLE)
            else -> CatalogTile(app, ConnectWay.NONE, ServiceStatus.COMING_SOON)
        }
    }

    /** "21 apps available", counting everything that isn't coming soon. */
    fun headline(tiles: List<CatalogTile>): String {
        val n = tiles.count { it.status != ServiceStatus.COMING_SOON }
        return if (n == 1) "1 app available" else "$n apps available"
    }

    /** Tiles in [category] (all when null) whose name or blurb matches [query]; connected first. */
    fun filter(tiles: List<CatalogTile>, category: AppCategory?, query: String): List<CatalogTile> {
        val q = query.trim()
        return tiles
            .filter { category == null || it.app.category == category }
            .filter { q.isEmpty() || it.app.name.contains(q, ignoreCase = true) || it.app.blurb.contains(q, ignoreCase = true) }
            .sortedBy { if (it.status == ServiceStatus.COMING_SOON) 2 else if (it.status == ServiceStatus.CONNECTED) 0 else 1 }
    }

    /** One row per category that has apps, in chip order, each sorted like [filter]. */
    fun rows(tiles: List<CatalogTile>): List<Pair<AppCategory, List<CatalogTile>>> =
        AppCategory.entries.mapNotNull { c -> filter(tiles, c, "").takeIf { it.isNotEmpty() }?.let { c to it } }

    private val PLUMBING = Regex("\\b(composio|mcp|api|apis|integration|sdk)\\b", RegexOption.IGNORE_CASE)

    private fun blurbOf(description: String): String {
        val first = description.substringBefore(". ").trim().removeSuffix(".")
        val plumbing = PLUMBING.containsMatchIn(first)
        return if (first.isBlank() || first.length > 42 || plumbing) "Activity and health data" else first
    }
}
