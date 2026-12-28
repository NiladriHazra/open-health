package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class AiPlanTest {
    private val json = """
        {"headline":"Recovered and ready","strainTarget":{"min":12.5,"max":30,"why":"Green recovery"},
         "sleepPlan":{"bedtime":"22:40","wakeTime":"6:50","why":"Repay debt"},
         "recoveryInsight":"HRV up","strainInsight":"","sleepInsight":"Short night","stressInsight":"Calm",
         "focus":["Zone 2 run","Bed by 22:40",""],"healthFlags":[]}
    """.trimIndent()

    @Test
    fun `parses and clamps the model's plan`() {
        val plan = AiPlan.parse(json)
        assertEquals("Recovered and ready", plan.headline)
        assertEquals(12.5..21.0, plan.strainTarget)
        assertEquals(LocalTime.of(22, 40), plan.bedtime)
        assertEquals(LocalTime.of(6, 50), plan.wakeTime)
        assertNull(plan.strainInsight)
        assertEquals(listOf("Zone 2 run", "Bed by 22:40"), plan.focus)
        assertTrue(plan.healthFlags.isEmpty())
    }

    @Test
    fun `round trips through the cache format`() {
        val plan = AiPlan.parse(json)
        assertEquals(plan, AiPlan.parse(plan.toJson()))
    }

    @Test
    fun `coaching uses the AI plan over the estimate`() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.of(2026, 10, 8)
        val day = Scoring.buildDays(dev.watchtracker.data.FakeWatchData.load(30, zone), UserSettings(), today, 30).last()
        val coaching = Coach.forDay(day, listOf(day), today, zone, AiPlan.parse(json))
        assertTrue(coaching.byAi)
        assertEquals(12.5..21.0, coaching.strainTarget)
        assertEquals(LocalTime.of(22, 40), coaching.bedtime?.bedtime)
        assertEquals(8 * 60 + 10L, coaching.bedtime?.timeInBed?.toMinutes())
    }
}
