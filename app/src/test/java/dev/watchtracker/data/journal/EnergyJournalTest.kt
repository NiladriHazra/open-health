package dev.watchtracker.data.journal

import dev.watchtracker.ui.screens.EnergyEvent
import dev.watchtracker.ui.screens.checkIns
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class EnergyJournalTest {
    private val start = Instant.parse("2026-12-20T23:30:00Z")
    private val end = start.plus(Duration.ofHours(7))
    private val now = end.plusSeconds(90 * 60)
    private val early = EnergyCheckIn(start.minusSeconds(600), 2)
    private val late = EnergyCheckIn(end.plusSeconds(300), 4)
    private val journal = EnergyJournal(listOf(early, late))

    @Test fun accountKeysNeverMixWithAnotherAccountOrTheDeviceProfile() {
        assertNotEquals(energyJournalKey("first"), energyJournalKey("second"))
        assertNotEquals(energyJournalKey(null), energyJournalKey("device"))
        assertEquals(energyJournalKey("same"), energyJournalKey("same"))
        assertFalse(energyJournalKey("personal-id").contains("personal-id"))
    }

    @Test fun savingRejectsCollisionsFutureTimesAndStaleEdits() {
        val replacement = early.copy(level = 5)
        assertEquals(listOf(replacement, late), journal.save(replacement, early, now)?.entries)
        assertNull(journal.save(replacement, null, now))
        assertNull(journal.save(early.copy(at = late.at), early, now))
        assertNull(journal.save(early.copy(at = now.plusSeconds(60)), early, now))
        assertNull(journal.remove(early).save(replacement, early, now))
    }

    @Test fun invalidValuesAreSkippedAndClearingUsesLocalDates() {
        assertEquals(journal, EnergyJournal.decode(journal.encode() + setOf("bad", "17:6", "2000:0", "88:nan")))
        val day = LocalDate.of(2026, 12, 21)
        assertEquals(listOf(early), journal.without(day, ZoneId.of("UTC")).entries)
        assertTrue(journal.without(day, ZoneId.of("Asia/Kolkata")).entries.isEmpty())
        assertEquals(listOf(late), journal.on(day, ZoneId.of("UTC")))
        assertEquals(EnergyJournal(), journal.remove(early).remove(late))
    }

    @Test fun activityUsesOnlyNearestBracketingReportsAndAllowsOvernightSleep() {
        val sleep = EnergyEvent(start, end, "Primary sleep", Duration.between(start, end))
        val before = early.copy(at = start.minusSeconds(5400), level = 1)
        val during = early.copy(at = start.plusSeconds(1800), level = 3)
        val after = late.copy(at = now, level = 5)
        val pair = requireNotNull(sleep.checkIns(listOf(after, early, late, before, during)))
        assertEquals(early, pair.before)
        assertEquals(late, pair.after)
        assertNotNull(sleep.checkIns(listOf(before, after)))
        assertNull(sleep.checkIns(listOf(early, during)))
        assertNull(sleep.checkIns(listOf(before.copy(at = before.at.minusSeconds(1)), late)))
        assertNull(sleep.checkIns(listOf(early, after.copy(at = after.at.plusSeconds(1)))))
    }
}
