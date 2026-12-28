package dev.watchtracker.data.workout

import dev.watchtracker.domain.workout.PlannedExercise
import dev.watchtracker.domain.workout.WorkoutPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PlanCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private val push = "push day: chest, shoulders, triceps"
    private fun plan(name: String) = WorkoutPlan(name, "Hits chest.", listOf(PlannedExercise("barbell_bench_press", 4, 8, 120, "Brace")))

    @Test
    fun `a saved plan comes back from a fresh instance, as after a restart`() {
        val file = File(tmp.root, "plans.json")
        PlanCache(file).put(push, 60, 72, plan("Push A"), now = 1_000)
        val reopened = PlanCache(file).get(push, 60)
        assertNotNull(reopened)
        assertEquals("Push A", reopened!!.plan.name)
        assertEquals(72, reopened.recovery)
        assertEquals(1_000, reopened.createdAt)
        assertEquals(1, reopened.plan.exercises.size)
    }

    @Test
    fun `the plan never expires and does not depend on today's recovery`() {
        val file = File(tmp.root, "plans.json")
        // Written long ago on a low-recovery day; still the plan on a good day.
        PlanCache(file).put(push, 60, 20, plan("Push A"), now = 0)
        assertEquals("Push A", PlanCache(file).get(push, 60)?.plan?.name)
    }

    @Test
    fun `keys are the ask and the session length`() {
        val cache = PlanCache(File(tmp.root, "plans.json"))
        cache.put(push, 60, null, plan("Push 60"))
        assertNull(cache.get(push, 45))
        assertEquals("Push 60", cache.get("  PUSH day: chest, shoulders, triceps ", 60)?.plan?.name)
    }

    @Test
    fun `only delete or a new plan replaces it`() {
        val file = File(tmp.root, "plans.json")
        val cache = PlanCache(file)
        cache.put(push, 60, null, plan("Push A"))
        cache.put(push, 60, null, plan("Push B"))
        assertEquals("Push B", PlanCache(file).get(push, 60)?.plan?.name)
        assertEquals(1, cache.all().size)
        cache.delete(push, 60)
        assertNull(PlanCache(file).get(push, 60))
        assertEquals(0, cache.all().size)
    }

    @Test
    fun `plans saved under the old recovery-band key still load and can be deleted`() {
        val file = File(tmp.root, "plans.json")
        val legacyKey = PlanCache.key(push, 60) + "|mid"
        file.writeText(
            org.json.JSONObject().put(legacyKey, org.json.JSONObject().put("at", 5L).put("plan", PlanCache.encode(plan("Old push")))).toString(),
        )
        val cache = PlanCache(file)
        assertEquals("Old push", cache.get(push, 60)?.plan?.name)
        // Listed under the same key a new plan would use, so the split shows it as ready.
        assertEquals(PlanCache.key(push, 60), cache.all().single().key)
        cache.delete(push, 60)
        assertNull(cache.get(push, 60))
    }

    @Test
    fun `all lists newest first and a corrupt file reads as empty`() {
        val file = File(tmp.root, "plans.json")
        val cache = PlanCache(file)
        cache.put("legs", 60, null, plan("Legs"), now = 10)
        cache.put("pull", 60, null, plan("Pull"), now = 20)
        assertEquals(listOf("Pull", "Legs"), cache.all().map { it.plan.name })
        file.writeText("{not json")
        assertEquals(0, PlanCache(file).all().size)
        assertNull(PlanCache(file).get("legs", 60))
    }
}
