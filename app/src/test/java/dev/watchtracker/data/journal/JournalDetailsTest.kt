package dev.watchtracker.data.journal

import dev.watchtracker.domain.Behavior
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class JournalDetailsTest {
    private val date = LocalDate.of(2026, 1, 5)
    private val tag = CustomTag("a", "My habit")

    @Test fun changingSectionsKeepsDatesAndOtherOverridesAndRestoresTheDefault() {
        val original = JournalDetails().update(date, JournalDay().answer("a", false)).place(Behavior.SUGAR, true)
        val moved = original.place(Behavior.READ_BEFORE_BED, false)
        assertFalse(moved.night(Behavior.READ_BEFORE_BED))
        assertTrue(moved.night(Behavior.SUGAR))
        assertEquals(original.days, moved.days)
        assertEquals(moved, moved.place(Behavior.READ_BEFORE_BED, false))
        assertEquals(original, moved.place(Behavior.READ_BEFORE_BED, true))
    }

    @Test fun changesRetainStableTagAndMoodIdsAcrossEdits() {
        val log = MoodLog("m", LocalTime.NOON, 4, listOf("Hopeful"), listOf("Friends"))
        val morning = MoodLog("other", LocalTime.of(9, 0), 2)
        val day = JournalDay().withMood(log).withMood(morning).answer("a", false)
        assertEquals(day, JournalDay.decode(day.encode()))
        val moved = day.withMood(log.copy(time = LocalTime.of(7, 0)))
        assertEquals(2, moved.moods.size)
        assertEquals(morning, moved.latest)
        val hidden = JournalDetails().update(tag).update(date, day).update(tag.copy(name = "Changed", enabled = false))
        assertEquals(false, hidden.day(date).answers["a"])
        assertEquals(1, hidden.tags.size)
        assertEquals(day.moods, hidden.remove("a").day(date).moods)
        assertTrue(hidden.remove("a").day(date).answers.isEmpty())
        assertTrue(hidden.update(date, JournalDay()).days.isEmpty())
    }

    @Test fun exactTimeTieUsesNewestEditAndDeletingRestoresPreviousMood() {
        val a = MoodLog("a", LocalTime.NOON, 4, listOf("Calm"), listOf("Health"))
        val b = MoodLog("b", LocalTime.NOON, 1, listOf("Sad"), listOf("Work"))
        val day = JournalDay().answer("habit", true).withMood(a).withMood(b)
        assertEquals(b, JournalDay.decode(day.encode()).latest)
        val changed = day.withMood(a.copy(level = 3))
        assertEquals(3, changed.latest?.level)
        assertEquals(b, changed.withoutMood("a").latest)
        assertEquals(mapOf("habit" to true), changed.withoutMood("a").withoutMood("b").answers)
    }

    @Test fun movingMoodDoesNotChangeJournalHistory() {
        val details = JournalDetails().update(date, JournalDay().withMood(MoodLog(level = 3)))
        MoodPlacement.entries.forEach {
            assertEquals(it, MoodPlacement.fromStored(it.name))
            assertEquals(details.day(date), details.copy(moodPlacement = it).day(date))
        }
        assertEquals(MoodPlacement.DAY, MoodPlacement.fromStored(null))
        assertEquals(MoodPlacement.DAY, MoodPlacement.fromStored("unsupported"))
    }

    @Test fun comparisonsUseOnlyExplicitAnswersAndLatestNonNeutralDays() {
        var logs = JournalDetails().update(tag)
        val scores = mutableMapOf<LocalDate, Double>()
        repeat(4) { offset ->
            val d = date.plusDays(offset.toLong())
            val pleasant = offset < 2
            scores[d] = if (pleasant) 80.0 else 55.0
            val day = JournalDay().answer("a", pleasant)
                .withMood(MoodLog(time = LocalTime.of(8, 0), level = 0))
                .withMood(MoodLog(time = LocalTime.NOON, level = if (pleasant) 3 else 1))
            logs = logs.update(d, day)
            if (offset < 3) assertTrue(logs.comparisons(scores).isEmpty())
        }
        val extra = date.plusDays(4)
        scores[extra] = 100.0
        logs = logs.update(extra, JournalDay().withMood(MoodLog(level = 2)))
        assertEquals(listOf(25.0, 25.0), logs.comparisons(scores).map { it.second })
    }

    @Test fun logTimeChangesGroupingAndLeavesDataIntact() {
        val details = JournalDetails(nightOverrides = setOf(Behavior.NAP.name, Behavior.LATE_MEAL.name))
        assertTrue(details.night(Behavior.NAP))
        assertFalse(details.night(Behavior.LATE_MEAL))
        assertTrue(details.night(Behavior.READ_BEFORE_BED))
    }
}
