package dev.watchtracker.data.workout

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ManualActivityLogTest {
    @get:Rule val temp = TemporaryFolder()
    private val now = Instant.parse("2026-03-20T20:00:00Z")
    private val walk = ManualActivity("a", "Indoor Walk", "Walk home", now.minusSeconds(1800), 30, 200.0, false, 5.0, false, 7)

    @Test fun savesEditsAndDeletesAcrossLaunches() = runBlocking {
        val file = File(temp.root, "workouts.json")
        ManualActivityLog(file).save(walk, now)
        val log = ManualActivityLog(file)
        log.load()
        assertEquals(walk, log.entries.value.single())
        assertEquals(360.0, requireNotNull(walk.paceSeconds), .001)
        val updated = walk.copy(distance = 2.5, kilojoules = true, miles = true, effort = null)
        log.save(updated, now)
        val reopened = ManualActivityLog(file)
        reopened.load()
        assertEquals(updated, reopened.entries.value.single())
        reopened.delete(updated.id)
        val empty = ManualActivityLog(file)
        empty.load()
        assertTrue(empty.entries.value.isEmpty())
    }

    @Test fun rejectsDuplicatesFutureTimesAndInvalidValues() = runBlocking {
        val log = ManualActivityLog(null)
        log.save(walk, now)
        assertTrue(runCatching { log.save(walk.copy(id = "b"), now) }.isFailure)
        assertTrue(runCatching { log.save(walk.copy(minutes = 31), now) }.isFailure)
        assertTrue(runCatching { walk.copy(minutes = 0) }.isFailure)
        assertTrue(runCatching { walk.copy(energy = Double.NaN) }.isFailure)
        assertTrue(runCatching { walk.copy(distance = -1.0) }.isFailure)
        assertTrue(runCatching { walk.copy(effort = 11) }.isFailure)
        assertEquals(walk, log.entries.value.single())
    }

    @Test fun previewRemainsInMemoryAndDoesNotInferScoresOrEffort() = runBlocking {
        val log = ManualActivityLog(null)
        val earlier = walk.copy(id = "b", start = now.minusSeconds(9000), energy = null, distance = null, effort = null)
        log.save(earlier, now)
        log.save(walk, now)
        assertEquals(listOf(walk, earlier), log.entries.value)
        assertNull(earlier.paceSeconds)
        assertNull(earlier.effort)
        assertTrue(ManualActivityLog(null).entries.value.isEmpty())
    }

    @Test fun refusingInvalidExistingDataDoesNotOverwriteIt() = runBlocking {
        val file = File(temp.root, "corrupt.json").apply { writeText("incomplete") }
        val log = ManualActivityLog(file)
        assertTrue(runCatching { log.save(walk, now) }.isFailure)
        assertEquals("incomplete", file.readText())
        assertTrue(log.entries.value.isEmpty())
    }

    @Test fun clockChangesRejectGapsAndKeepRepeatedHourWhenEditing() {
        val zone = ZoneId.of("America/New_York")
        val gap = LocalDateTime.parse("2026-03-08T02:30")
        assertTrue(runCatching { activityInstant(gap, zone, null) }.isFailure)
        val repeated = LocalDateTime.parse("2026-11-01T01:30")
        val second = Instant.parse("2026-11-01T06:30:00Z")
        assertEquals(second, activityInstant(repeated, zone, second))
    }
}
