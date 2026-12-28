package dev.watchtracker.ui.screens

import dev.watchtracker.domain.DayMetrics
import dev.watchtracker.domain.Goal
import dev.watchtracker.domain.GoalMetric
import dev.watchtracker.domain.SleepSummary
import dev.watchtracker.domain.WorkoutSummary
import dev.watchtracker.domain.buddy.Buddies
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

class AtomProactiveTest {
    private val date = LocalDate.of(2026, 10, 14)
    private val goal = Goal("id", "PRIVATE", GoalMetric.STEPS, 7000.0, "PRIVATE", date)
    private fun day(offset: Long = 0, steps: Long? = null, score: Int? = null, asleep: Long? = null) =
        DayMetrics(
            date = date.plusDays(offset), recovery = score, recoveryDetail = null, strain = null,
            zoneMinutes = emptyList(), restingHr = null, restingHrEstimated = false, hrv = null,
            respiratoryRate = null, spo2 = null, steps = steps, activeKcal = null, avgHr = null,
            peakHr = null, hrSamples = emptyList(), workouts = emptyList(),
            sleep = asleep?.let {
                val duration = Duration.ofMinutes(it)
                SleepSummary(Instant.EPOCH, Instant.EPOCH.plus(duration), duration, duration, Duration.ofHours(8),
                    emptyMap(), emptyList(), 1.0, 90)
            },
        )

    @Test fun absentReadingsDoNotBecomeZerosOrReuseOtherDates() {
        val brief = atomBrief(date, listOf(day(-1, steps = 1000)), listOf(goal), date)
        assertFalse(brief.note.any { it.isDigit() })
        assertEquals(3, brief.starters.map { it.draft }.distinct().size)
        assertTrue(brief.starters.first().draft.contains("watch"))
    }

    @Test fun stepGoalIsDatedAndPrivateTextIsNotCopied() {
        val brief = atomBrief(date, listOf(day(steps = 7000)), listOf(goal), date.plusDays(1))
        assertTrue(brief.note.contains("goal reached"))
        assertFalse(brief.toString().contains("PRIVATE"))
        assertTrue(brief.starters.first().draft.contains(date.toString()))
        val older = atomBrief(date, listOf(day(steps = 7000)), listOf(goal.copy(createdOn = date.plusDays(1))), date)
        assertFalse(older.note.contains("goal"))
    }

    @Test fun comparesOnlyRecordedNightsInThePreviousWeek() {
        val days = listOf(day(asleep = 450), day(-1, asleep = 480), day(-3, asleep = 480),
            day(-7, asleep = 480), day(-8, asleep = 300), day(1, asleep = 300))
        val brief = atomBrief(date, days, emptyList(), date)
        assertTrue(brief.note.contains("30 min less"))
        assertFalse(atomBrief(date, days.take(3), emptyList(), date).note.contains("average"))
    }

    @Test fun workoutsOnlyIncludePositiveDurationsAndDoNotLeakTitles() {
        val workout = WorkoutSummary(Instant.EPOCH, Instant.EPOCH.plusSeconds(1800), "run", "PRIVATE", null, null, null)
        val entry = day(score = 75, steps = 20).copy(workouts = listOf(workout, workout.copy(end = Instant.EPOCH)))
        val brief = atomBrief(date, listOf(entry), emptyList(), date)
        assertTrue(brief.note.contains("1 workout"))
        assertTrue(brief.note.contains("30 min"))
        assertFalse(brief.toString().contains("PRIVATE"))
        assertEquals(3, brief.starters.size)
    }

    @Test fun recoveryComparisonIgnoresOutOfRangeScores() {
        val days = listOf(day(score = 87), day(-1, score = 50), day(-2, score = 60), day(-3, score = 70), day(-4, score = 120))
        assertTrue(atomBrief(date, days, emptyList(), date).note.contains("averaged 60%"))
    }

    @Test fun visibleSuggestionsReflectBuddyDataAndTime() {
        val state = dev.watchtracker.UiState(days = listOf(day(asleep = 450)), selectedDate = date)
        val buddies = dev.watchtracker.domain.buddy.Buddies.builtIns
        val sleep = buddies.first { it.id == "sleep" }
        val diet = buddies.first { it.id == "diet" }
        assertEquals("7h 30m asleep", buddySuggestions(state, sleep, null, date, 8).first().second)
        assertEquals("Get ready for bed", buddySuggestions(state, sleep, null, date, 20).first().first)
        assertEquals("Plan my next meal", buddySuggestions(state, diet, null, date, 8).first().first)
    }

    @Test fun followUpDoesNotRepeatPromptOrExposeConversationText() {
        val options = buddySuggestions(null, null, "sleep PRIVATE", date, 10)
        assertTrue(options.first().first.contains("wind-down"))
        assertTrue(options.none { it.toString().contains("PRIVATE") })
        assertTrue(buddySuggestions(null, null, options.first().third, date, 10).none { it.third == options.first().third })
    }

    @Test fun todayDraftUsesRealReadingsAndDoesNotCopyReminderOrGoalText() {
        val atom = Buddies.builtIns.first { it.id == Buddies.ATOM }
        val privateRoutine = atom.routines.first().copy(name = "PRIVATE", task = "PRIVATE")
        val buddy = atom.copy(routines = listOf(privateRoutine))
        val state = dev.watchtracker.UiState(days = listOf(day(steps = 6970, asleep = 450)),
            selectedDate = date, goals = listOf(goal))
        fun first(hour: Int) = buddySuggestions(state, buddy, null, date, hour, offerToday = true).first()
        assertEquals("7h 30m asleep", first(8).second)
        assertEquals("30 steps to goal", first(14).second)
        assertFalse(first(14).toString().contains("PRIVATE"))
        assertEquals("Wrap up today", first(21).first)
        assertNotEquals(first(14), buddySuggestions(state, buddy, null, date, 14, offerToday = false).first())
        assertNotEquals(first(14), buddySuggestions(state, buddy, "sleep", date, 14, offerToday = true).first())
    }

    @Test fun todayDraftRespectsDisabledAndOutOfScheduleRemindersAndStaleData() {
        val atom = Buddies.builtIns.first { it.id == Buddies.ATOM }
        val routine = atom.routines.first()
        val state = dev.watchtracker.UiState(days = listOf(day(asleep = 450)), selectedDate = date)
        assertNotNull(todayStarter(state, atom, date, 9))
        for (invalid in listOf(routine.copy(enabled = false), routine.copy(endDate = date.minusDays(1)),
            routine.copy(days = setOf(date.plusDays(1).dayOfWeek)))) {
            assertNull(todayStarter(state, atom.copy(routines = listOf(invalid)), date, 9))
        }
        assertNull(todayStarter(state.copy(syncFailed = true), atom, date, 9))
        assertNull(todayStarter(state.copy(refreshing = true), atom, date, 9))
        assertNull(todayStarter(state, atom, date.plusDays(1), 9))
        assertNull(todayStarter(state.copy(days = emptyList()), atom, date, 9))
    }
}
