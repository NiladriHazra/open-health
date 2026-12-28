package dev.watchtracker.ui.screens

import dev.watchtracker.AiState
import dev.watchtracker.Phase
import dev.watchtracker.UiState
import dev.watchtracker.data.weather.WeatherForecast
import dev.watchtracker.data.weather.WeatherHour
import dev.watchtracker.domain.*
import dev.watchtracker.domain.buddy.Buddies
import dev.watchtracker.domain.buddy.Focus
import dev.watchtracker.domain.buddy.ToolGroup
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class AtomTodayPlanTest {
    private val date = LocalDate.of(2026, 12, 17)
    private val atom = Buddies.builtIns.single { it.id == Buddies.ATOM }
    private val goal = Goal("a", "PRIVATE", GoalMetric.STEPS, 8000.0, "PRIVATE", date)
    private fun at(hour: Int) = date.atTime(hour, 0).atZone(ZoneOffset.UTC)
    private val day = DayMetrics(
        date, null, null, null, emptyList(), null, null, false, null, null, null, 4100,
        null, null, null, emptyList(), emptyList(),
    )
    private val state = UiState(
        phase = Phase.Ready, days = listOf(day), selectedDate = date, goals = listOf(goal),
        ai = AiState(configured = true, consent = true, buddies = listOf(atom)),
    )
    private fun plan(data: UiState = state, hour: Int = 13, status: ActivityStatus = ActivityStatus.ACTIVE) =
        atomTodayPlan(data, at(hour), status, use24h = true)

    private fun rain(hour: Int = 13): WeatherForecast {
        val instant = at(hour).toInstant()
        return WeatherForecast("MET Norway", instant.minusSeconds(60), instant.plusSeconds(900),
            listOf(WeatherHour(instant, 17.0, "rain", 3.0, 1.2)))
    }

    @Test fun aFreshForecastCanAdaptAnExistingWalkWithoutChangingItsActions() {
        val forecast = rain()
        val advice = requireNotNull(weatherAdvice(forecast, at(13), true))
        val suggestion = requireNotNull(atomTodayPlan(state, at(13), ActivityStatus.ACTIVE, true, forecast))
        assertEquals(advice, suggestion.weather)
        assertEquals(advice.title, suggestion.title)
        assertTrue(suggestion.reason.contains(advice.reason))
        assertTrue(suggestion.reason.contains(java.text.NumberFormat.getIntegerInstance().format(4100)))
        assertEquals(TodayAction.STEPS, suggestion.action)
        assertTrue(suggestion.canPlanTime)
        val imperial = state.copy(profile = state.profile.copy(units = Units.IMPERIAL))
        val local = requireNotNull(atomTodayPlan(imperial, at(13), ActivityStatus.ACTIVE, true, forecast))
        assertTrue(local.reason.contains("63°F"))
        assertFalse(local.reason.contains("mm"))
        val expired = forecast.copy(expiresAt = at(13).toInstant())
        assertEquals(plan(), atomTodayPlan(state, at(13), ActivityStatus.ACTIVE, true, expired))
    }

    @Test fun weatherDoesNotBypassConsentRestOrCompetingPriorities() {
        for (status in ActivityStatus.entries - ActivityStatus.ACTIVE) {
            assertEquals(plan(status = status), atomTodayPlan(state, at(13), status, true, rain()))
        }
        val workout = WorkoutSummary(at(10).toInstant(), at(11).toInstant(), "Walk", null, null, null, null)
        for (input in listOf(
            state.copy(ai = state.ai.copy(consent = false)),
            state.copy(ai = state.ai.copy(buddies = listOf(atom.copy(routines = emptyList())))),
            state.copy(ai = state.ai.copy(buddies = listOf(atom.copy(tools = atom.tools - ToolGroup.DATA)))),
            state.copy(ai = state.ai.copy(buddies = listOf(atom.copy(focus = atom.focus - Focus.TRAINING)))),
            state.copy(syncFailed = true),
            state.copy(goals = emptyList()),
            state.copy(days = listOf(day.copy(steps = 8000))),
            state.copy(days = listOf(day.copy(workouts = listOf(workout)))),
        )) assertEquals(plan(input), atomTodayPlan(input, at(13), ActivityStatus.ACTIVE, true, rain()))
        val recovery = state.copy(days = listOf(day.copy(recovery = 73)))
        assertEquals(plan(recovery, 8), atomTodayPlan(recovery, at(8), ActivityStatus.ACTIVE, true, rain(8)))
        assertEquals(plan(hour = 19), atomTodayPlan(state, at(19), ActivityStatus.ACTIVE, true, rain(19)))
    }

    @Test fun consentAndScheduleAreRequired() {
        assertEquals(TodayAction.STEPS, plan()?.action)
        assertNull(plan(state.copy(ai = state.ai.copy(consent = false))))
        assertNull(plan(state.copy(ai = state.ai.copy(configured = false))))
        assertNull(plan(state.copy(phase = Phase.NeedsPermission)))
        assertNull(plan(state.copy(deletingAccount = true)))
        assertNull(plan(state.copy(syncFailed = true)))
        assertNull(plan(state.copy(refreshing = true)))
        assertNull(plan(state.copy(selectedDate = date.minusDays(1))))
        assertNull(plan(hour = 2))
        val routine = atom.routines.first()
        for (buddy in listOf(
            atom.copy(routines = listOf(routine.copy(enabled = false))),
            atom.copy(routines = listOf(routine.copy(days = emptySet()))),
            atom.copy(routines = listOf(routine.copy(endDate = date.minusDays(1)))),
            atom.copy(tools = atom.tools - ToolGroup.DATA),
            atom.copy(focus = atom.focus - Focus.TRAINING),
        )) assertNull(plan(state.copy(ai = state.ai.copy(buddies = listOf(buddy)))))
    }

    @Test fun refersOnlyToAnActiveGoalAndNeverInventsAvailability() {
        val suggestion = requireNotNull(plan())
        assertTrue(suggestion.canPlanTime)
        assertFalse(suggestion.toString().contains("PRIVATE"))
        assertFalse(suggestion.reason.contains("free"))
        assertFalse(requireNotNull(plan(hour = 19)).canPlanTime)
        for (g in listOf(goal.copy(target = Double.NaN), goal.copy(createdOn = date.plusDays(1)))) {
            assertFalse(requireNotNull(plan(state.copy(goals = listOf(g)))).canPlanTime)
        }
        assertNull(plan(state.copy(days = listOf(day.copy(steps = null)))))
    }

    @Test fun restStatusSuppressesTraining() {
        for (status in ActivityStatus.entries - ActivityStatus.ACTIVE) {
            val suggestion = requireNotNull(plan(status = status))
            assertEquals(TodayAction.JOURNAL, suggestion.action)
            assertFalse(suggestion.canPlanTime)
        }
    }

    @Test fun distinguishesCompletedSleepAndSavedBedtime() {
        val duration = Duration.ofMinutes(450)
        val end = at(7).toInstant()
        val sleep = SleepSummary(end.minus(duration), end, duration, duration, Duration.ofHours(8),
            emptyMap(), emptyList(), 1.0, 90)
        val data = state.copy(days = listOf(day.copy(sleep = sleep, recovery = 72)))
        assertEquals(TodayAction.RECOVERY, plan(data, 6)?.action)
        assertEquals(TodayAction.SCHEDULE, plan(data, 8)?.action)
        assertEquals(plan(data, 8), atomTodayPlan(data, at(8), ActivityStatus.ACTIVE, true, rain(8)))
        assertTrue(requireNotNull(plan(data, 8)).reason.contains("30 min"))
        val evening = data.copy(settings = data.settings.copy(bedtime = LocalTime.of(22, 45)))
        assertTrue(requireNotNull(plan(evening, 19)).reason.contains("22:45"))
        val restricted = data.copy(ai = state.ai.copy(buddies = listOf(atom.copy(tools = atom.tools - ToolGroup.SLEEP_SETUP))))
        assertEquals(TodayAction.SLEEP, plan(restricted, 8)?.action)
    }

    @Test fun onlyCompletedWorkoutsCanPreemptTheStepPrompt() {
        val workout = WorkoutSummary(at(12).toInstant(), at(14).toInstant(), "Run", "PRIVATE", null, null, null)
        val data = state.copy(days = listOf(day.copy(workouts = listOf(workout))))
        assertEquals(TodayAction.STEPS, plan(data, 13)?.action)
        val done = requireNotNull(plan(data, 14))
        assertEquals(TodayAction.ACTIVITY, done.action)
        assertFalse(done.reason.contains("PRIVATE"))
    }

    @Test fun weeklyAverageExcludesMissingDuplicateOldAndFutureDays() {
        val met = day.copy(steps = 8100)
        val last = met.copy(date = date.minusDays(1))
        val two = state.copy(days = listOf(met, last, last, day.copy(date = date.minusDays(3), steps = null),
            day.copy(date = date.minusDays(7)), day.copy(date = date.plusDays(1))))
        assertEquals(TodayAction.STEPS, plan(two)?.action)
        val three = two.copy(days = two.days + day.copy(date = date.minusDays(6), steps = 9000))
        val week = requireNotNull(plan(three))
        assertEquals(TodayAction.WEEK, week.action)
        assertTrue(week.reason.contains("3 recorded days"))
        assertTrue(week.reason.contains(java.text.NumberFormat.getIntegerInstance().format(8400)))
    }
}
