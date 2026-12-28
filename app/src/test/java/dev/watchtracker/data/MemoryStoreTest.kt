package dev.watchtracker.data

import dev.watchtracker.domain.AtomMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MemoryStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val first = MemoryFact("Morning runs", "routine", 1)
    private val second = MemoryFact("Evening yoga", "routine", 2, 5_000)

    @Test fun clearSurvivesReloadAndRejectsOutstandingExtractionsEvenWhenAlreadyEmpty() {
        val file = folder.root.resolve("facts.json")
        val store = MemoryStore(file) { 100L }
        assertTrue(store.replace(null, first))
        val before = store.snapshot()
        store.clear()
        assertTrue(MemoryStore(file) { 100L }.load().isEmpty())
        assertFalse(store.applyIfCurrent(before, listOf(first)))
        val empty = store.snapshot()
        store.clear()
        assertFalse(store.applyIfCurrent(empty, listOf(second)))
        assertTrue(store.load().isEmpty())
    }

    @Test fun legacyFactsStayPermanentAndNewExpirySurvivesReload() {
        val file = folder.newFile()
        file.writeText("""[{"text":"Morning runs","category":"routine","learnedAt":1}]""")
        val store = MemoryStore(file) { 1_000 }
        assertEquals(listOf(first), store.load())
        assertTrue(store.replace(null, second))
        val reopened = MemoryStore(file) { 2_000 }
        assertEquals(listOf(first, second), reopened.facts.value)
        val afterExpiry = MemoryStore(file) { 5_000 }
        assertEquals(listOf(first), afterExpiry.facts.value)
        afterExpiry.pruneExpired()
        assertFalse(file.readText().contains(second.text))
    }

    @Test fun expiredFactsCannotBeReadOrReintroducedByAnOutstandingRequest() {
        var now = 1_000L
        val store = MemoryStore(folder.newFile()) { now }
        store.replace(null, second)
        val snapshot = store.snapshot()
        now = 5_000L
        assertTrue(store.load().isEmpty())
        assertFalse(store.applyIfCurrent(snapshot, listOf(second.copy(expiresAt = null))))
        store.pruneExpired()
        assertTrue(store.facts.value.isEmpty())
    }

    @Test fun manualChangesAreAtomicAndStaleEditsOrAiResultsAreIgnored() {
        val file = folder.newFile()
        val store = MemoryStore(file) { 1_000 }
        store.replace(null, first)
        val snapshot = store.snapshot()
        store.replace(null, second)
        val edited = first.copy(text = "Walks")
        assertTrue(store.replace(first, edited))
        assertFalse(store.replace(first, null))
        assertFalse(store.applyIfCurrent(snapshot, emptyList()))
        assertEquals(listOf(edited, second), store.facts.value)
        assertEquals(1, store.forget("walks"))
        assertEquals(listOf(second), MemoryStore(file) { 1_000 }.load())
    }

    @Test fun staleSnapshotCannotRestoreADeletedFactEvenIfListReturnsToSameContents() {
        val store = MemoryStore(folder.newFile()) { 1_000 }
        val original = store.snapshot()
        store.replace(null, first)
        store.replace(first, null)
        assertFalse(store.applyIfCurrent(original, listOf(first)))
        assertTrue(store.facts.value.isEmpty())
    }

    @Test fun rewrittenMemoryKeepsItsLocalExpiryAndIgnoresModelRetention() {
        val json = """{"facts":[{"source":1,"text":"Yoga after work","category":"routine","expiresAt":99999999},
            {"source":-1,"text":"New goal","category":"goal","expiresAt":88888}]}"""
        val updated = AtomMemory.parse(json, 1_000, listOf(first, second))
        assertEquals(second.copy(text = "Yoga after work"), updated.first())
        assertEquals(MemoryFact("New goal", "goal", 1_000), updated.last())
        assertEquals(listOf(MemoryFact("New goal", "goal", 5_000)), AtomMemory.parse(json, 5_000, listOf(first, second)))
    }

    @Test fun expiredFactsStayOutOfBothPrompts() {
        assertFalse(AtomMemory.brief(listOf(first, second), emptyList(), emptyList()).contains(second.text))
        val prompt = AtomMemory.updatePrompt(listOf(first, second), "Hello")
        assertFalse(prompt.contains(second.text))
        assertTrue(prompt.contains(first.text))
    }
}
