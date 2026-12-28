package dev.watchtracker.data.agent

import android.content.Context
import dev.watchtracker.data.MemoryStore
import dev.watchtracker.data.food.FoodAi
import dev.watchtracker.domain.Behavior
import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.JournalEntry
import dev.watchtracker.domain.UserProfile
import dev.watchtracker.domain.UserSettings
import dev.watchtracker.domain.buddy.ToolGroup
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.LocalTime

class AtomToolsTest {
    @get:Rule val folder = TemporaryFolder()

    private val host = object : AtomHost {
        var calls = 0
        var opened = ""
        var entry: JournalEntry? = null
        var currentSettings = UserSettings()
        var currentProfile: UserProfile? = null
        private val store by lazy { MemoryStore(folder.root.resolve("test-memory.json")) }
        override val memories: MemoryStore get() { calls++; return store }
        override val context: Context get() { calls++; error("Unexpected Android access") }
        override val foodAi: FoodAi get() { calls++; error("Unexpected gateway access") }
        override fun days(): List<DayMetrics> {
            calls++
            return listOf(DayMetrics(LocalDate.of(2026, 2, 10), 72, null, 9.0, emptyList(), null,
                56, false, 46.0, 15.0, 98.0, 8123L, 501.0, 80, 148, emptyList(), emptyList()))
        }
        override fun journal(): List<JournalEntry> { calls++; return listOfNotNull(entry) }
        override fun saveJournal(entry: JournalEntry) { calls++; this.entry = entry }
        override fun settings(): UserSettings { calls++; return currentSettings }
        override fun updateSettings(settings: UserSettings) { calls++; currentSettings = settings }
        override fun profile(): UserProfile? { calls++; return currentProfile }
        override fun saveProfile(profile: UserProfile) { calls++; currentProfile = profile }
        override fun open(screen: String) { calls++; opened = screen }
    }

    private val tools = AtomTools(host)
    private val schemas = with(tools.definitions) {
        (0 until length()).map { getJSONObject(it).getJSONObject("function") }
            .associate { it.getString("name") to it.getJSONObject("parameters") }
    }

    private fun rejected(name: String, arguments: String) {
        val result = runBlocking { tools.run(name, arguments) }
        assertEquals("Reached a host service via $name", 0, host.calls)
        assertFalse(name, JSONObject(result.json).getBoolean("ok"))
        assertNull(name, result.action)
    }

    private fun accepted(name: String, arguments: String): JSONObject {
        val result = runBlocking { tools.run(name, arguments) }
        return JSONObject(result.json).also { assertTrue(name, it.getBoolean("ok")) }
    }

    @Test fun everyRegisteredToolRejectsInvalidArgumentsBeforeHostAccess() {
        assertEquals(ToolGroup.entries.flatMap { it.tools }.toSet(), schemas.keys)
        assertEquals(schemas.size, tools.definitions.length())
        schemas.forEach { (name, schema) ->
            rejected(name, "{")
            rejected(name, """{"unexpected":true}""")
            if (schema.getJSONArray("required").length() > 0) rejected(name, "{}")
        }
        rejected("unknown", "{}")
    }

    @Test fun invalidEnumsCannotChangeDataOrReturnTheWrongMetric() {
        rejected("log_intake", """{"kind":"tea","amount":200}""")
        rejected("remove_intake", """{"kind":"water","which":"everything"}""")
        rejected("mark_medicine", """{"name":"Example","state":"later"}""")
        rejected("remove_medicine", """{"name":" "}""")
        rejected("add_medicine", """{"name":"Example","times":["12:00"],"days":["monday","never"]}""")
        rejected("set_alarm", """{"type":"invalid"}""")
        rejected("get_metrics", """{"metric":"unknown"}""")
        rejected("open_screen", """{"screen":"admin"}""")
    }

    @Test fun invalidNestedOrIncompleteWritesCannotReachStores() {
        rejected("edit_food", """{"id":"fixture"}""")
        rejected("remove_food", """{"ids":["one",null]}""")
        rejected("set_journal", """{"answers":[{"habit":"ALCOHOL","yes":false},{"habit":"LATE_MEAL"}]}""")
        rejected("set_journal", """{"answers":[{"habit":"ALCOHOL","yes":"true"}]}""")
        rejected("add_medicine", """{"name":"Example","times":[]}""")
        rejected("update_profile", """{"weight_kg":"72"}""")
        rejected("update_profile", "{}")
        rejected("set_sleep_schedule", "{}")
        rejected("remember", """{"fact":"Missing category"}""")
        rejected("forget", """{"match":null}""")
    }

    @Test fun journalScheduleAndProfileReachTheirHost() {
        accepted("set_journal", """{"answers":[{"habit":"ALCOHOL","yes":false}]}""")
        assertEquals(false, host.entry?.answers?.get(Behavior.ALCOHOL))
        accepted("set_sleep_schedule", """{"bedtime":"23:00","wake_time":"07:00"}""")
        assertEquals(LocalTime.of(23, 0), host.currentSettings.bedtime)
        assertEquals(LocalTime.of(7, 0), host.currentSettings.wakeTime)
        accepted("update_profile", """{"weight_kg":72.5}""")
        assertEquals(72.5, host.currentProfile?.weightKg)
    }

    @Test fun memoryToolsPersistAndForgetInAnIsolatedStore() {
        val args = """{"fact":"Likes morning walks","category":"routine"}"""
        accepted("remember", args)
        assertTrue(accepted("remember", args).getBoolean("already_known"))
        val file = folder.root.resolve("test-memory.json")
        assertEquals("Likes morning walks", MemoryStore(file).load().single().text)
        assertEquals(1, accepted("forget", """{"match":"walks"}""").getInt("forgotten"))
        assertTrue(MemoryStore(file).load().isEmpty())
    }

    @Test fun allScreensReachNavigationAndMetricsRespectDateRange() {
        val screens = schemas.getValue("open_screen").getJSONObject("properties").getJSONObject("screen").getJSONArray("enum")
        for (i in 0 until screens.length()) {
            val screen = screens.getString(i)
            accepted("open_screen", JSONObject().put("screen", screen).toString())
            assertEquals(screen.uppercase(), host.opened)
        }
        val response = accepted("get_metrics", """{"metric":"steps","to":"2026-02-10","from":"2022-01-01"}""")
        assertEquals(8123L, response.getJSONArray("days").getJSONObject(0).getLong("value"))
        assertEquals(LocalDate.of(2026, 2, 10).minusDays(89).toString(), response.getString("from"))
    }
}
