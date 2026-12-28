package dev.watchtracker.data.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceCatalogTest {
    private val strava = Toolkit("strava", "Strava", "https://logo/strava", "Strava is a fitness network", listOf("Fitness"), composioManaged = true, toolsCount = 36)
    private val whoop = Toolkit("whoop", "Whoop", null, "WHOOP", listOf("Health & Fitness"), composioManaged = false, toolsCount = 0)
    private val fitbit = Toolkit("fitbit", "Fitbit", null, "Fitbit", listOf("Other / Miscellaneous"), composioManaged = false, toolsCount = 0)
    private val trails = Toolkit("alltrails_mcp", "AllTrails MCP", null, "Trails", listOf("Fitness"), composioManaged = false, toolsCount = 5)
    private val food = Toolkit("nomnom", "NomNom", null, "Meal planning and recipes. More text", listOf("Food & Nutrition"), composioManaged = true, toolsCount = 4)
    private val mcp = Toolkit("thing_mcp", "Thing MCP", null, "An MCP server for sleep data", listOf("Health"), composioManaged = false, toolsCount = 2)

    private val app = { id: String -> ServiceCatalog.KNOWN.single { it.id == id } }

    @Test
    fun `merge keeps known apps first, adds new ones and leaves out the watch apps`() {
        val merged = ServiceCatalog.merge(listOf(strava, whoop, fitbit, trails, food, mcp))
        assertEquals(ServiceCatalog.KNOWN.map { it.id }, merged.take(ServiceCatalog.KNOWN.size).map { it.id })
        assertEquals(listOf("nomnom", "thing_mcp"), merged.drop(ServiceCatalog.KNOWN.size).map { it.id })
        assertFalse(merged.any { it.id == "fitbit" })
        assertEquals("https://logo/strava", merged.first { it.id == "strava" }.logoUrl)
    }

    @Test
    fun `new services get a plain name, a category and no plumbing words`() {
        val merged = ServiceCatalog.merge(listOf(food, mcp)).associateBy { it.id }
        assertEquals(AppCategory.NUTRITION, merged.getValue("nomnom").category)
        assertEquals("Meal planning and recipes", merged.getValue("nomnom").blurb)
        assertEquals("Thing", merged.getValue("thing_mcp").name)
        assertEquals("Activity and health data", merged.getValue("thing_mcp").blurb)
        assertEquals(AppCategory.SLEEP, merged.getValue("thing_mcp").category)
    }

    @Test
    fun `online sign-in wins when ready`() {
        val t = ServiceCatalog.tile(app("strava"), strava, null, phoneSharing = false)
        assertEquals(ConnectWay.ONLINE to ServiceStatus.AVAILABLE, t.way to t.status)
    }

    @Test
    fun `a signed-in account is connected, a half-finished one is connecting`() {
        val active = ServiceCatalog.tile(app("strava"), strava, ConnectedAccount("a", "strava", "ACTIVE"), phoneSharing = false)
        assertEquals(ServiceStatus.CONNECTED, active.status)
        val pending = ServiceCatalog.tile(app("strava"), strava, ConnectedAccount("a", "strava", "INITIATED"), phoneSharing = false)
        assertEquals(ServiceStatus.CONNECTING, pending.status)
    }

    @Test
    fun `a phone app connects through Health Connect when online is not ready`() {
        val available = ServiceCatalog.tile(app("whoop"), whoop, null, phoneSharing = false)
        assertEquals(ConnectWay.PHONE to ServiceStatus.AVAILABLE, available.way to available.status)
        val sharing = ServiceCatalog.tile(app("whoop"), whoop, null, phoneSharing = true)
        assertEquals(ConnectWay.PHONE to ServiceStatus.CONNECTED, sharing.way to sharing.status)
    }

    @Test
    fun `AllTrails connects through Health Connect, never its trail search`() {
        val t = ServiceCatalog.tile(app("alltrails"), trails, null, phoneSharing = false)
        assertEquals(ConnectWay.PHONE to ServiceStatus.AVAILABLE, t.way to t.status)
        assertFalse(ServiceCatalog.merge(listOf(trails)).any { it.id == "alltrails_mcp" })
        assertTrue(app("alltrails").shareSteps!!.contains("Health Connect"))
    }

    @Test
    fun `Mindbody connects with a key once it has tools, and is coming soon without`() {
        val ready = Toolkit("mindbody", "Mindbody", null, "Studios", listOf("Fitness"), composioManaged = false, toolsCount = 18)
        val t = ServiceCatalog.tile(app("mindbody"), ready, null, phoneSharing = false)
        assertEquals(ConnectWay.KEY to ServiceStatus.AVAILABLE, t.way to t.status)
        val linked = ServiceCatalog.tile(app("mindbody"), ready, ConnectedAccount("a", "mindbody", "ACTIVE"), phoneSharing = false)
        assertEquals(ConnectWay.KEY to ServiceStatus.CONNECTED, linked.way to linked.status)
        val empty = ServiceCatalog.tile(app("mindbody"), ready.copy(toolsCount = 0), null, phoneSharing = false)
        assertEquals(ServiceStatus.COMING_SOON, empty.status)
        assertEquals(listOf("generic_api_key", "generic_id"), app("mindbody").keyFields.map { it.name })
        assertEquals("com.mindbodyonline.connect", app("mindbody").openPkg)
    }

    @Test
    fun `rows group by category in chip order and skip empty ones`() {
        val tiles = listOf(
            ServiceCatalog.tile(app("oura"), null, null, false),
            ServiceCatalog.tile(app("strava"), strava, null, false),
            ServiceCatalog.tile(app("garmin"), null, null, phoneSharing = true),
        )
        val rows = ServiceCatalog.rows(tiles)
        assertEquals(listOf(AppCategory.FITNESS, AppCategory.SLEEP), rows.map { it.first })
        assertEquals(listOf("garmin", "strava"), rows.first().second.map { it.app.id })
    }

    @Test
    fun `a rejected key reads plainly`() {
        assertEquals("That key or site ID wasn't accepted. Check both and try again.", ComposioParse.keyRejection("HTTP 401 Unauthorized"))
        assertEquals("That didn't connect. Check the key and site ID and try again.", ComposioParse.keyRejection(null))
    }

    @Test
    fun `the app's own Strava sign-in counts`() {
        assertEquals(ServiceStatus.AVAILABLE, ServiceCatalog.tile(app("strava"), null, null, false, directReady = true).status)
        assertEquals(ServiceStatus.CONNECTED, ServiceCatalog.tile(app("strava"), null, null, false, directConnected = true).status)
    }

    @Test
    fun `headline counts everything but coming soon`() {
        val tiles = listOf(
            ServiceCatalog.tile(app("strava"), strava, null, false),
            ServiceCatalog.tile(app("oura"), null, null, false),
            ServiceCatalog.tile(app("exist"), null, null, false),
        )
        assertEquals("2 apps available", ServiceCatalog.headline(tiles))
    }

    @Test
    fun `filter by category and search, connected first and coming soon last`() {
        val tiles = listOf(
            ServiceCatalog.tile(app("exist"), null, null, false),
            ServiceCatalog.tile(app("strava"), strava, null, false),
            ServiceCatalog.tile(app("garmin"), null, null, phoneSharing = true),
            ServiceCatalog.tile(app("oura"), null, null, false),
        )
        assertEquals(listOf("garmin", "strava"), ServiceCatalog.filter(tiles, AppCategory.FITNESS, "").map { it.app.id })
        assertEquals(listOf("exist"), ServiceCatalog.filter(tiles, AppCategory.WELLNESS, "").map { it.app.id })
        assertEquals(listOf("oura"), ServiceCatalog.filter(tiles, null, "ring").map { it.app.id })
        assertTrue(ServiceCatalog.filter(tiles, AppCategory.NUTRITION, "").isEmpty())
    }

    @Test
    fun `catalogue round-trips through the cache format`() {
        val back = ComposioParse.toolkits(ComposioParse.toolkitsJson(listOf(strava, whoop)))
        assertEquals(listOf(strava, whoop), back)
    }

    @Test
    fun `known blurbs never mention plumbing`() {
        val words = Regex("composio|api|auth|mcp|local\\.properties", RegexOption.IGNORE_CASE)
        assertTrue(ServiceCatalog.KNOWN.none { words.containsMatchIn(it.name + " " + it.blurb) })
    }
}
