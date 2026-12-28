package dev.watchtracker.domain.notes

import dev.watchtracker.domain.Behavior
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteParsingTest {
    private val json = """
        {"mood": 4, "moodWords": ["calm", "focused"], "energy": 9, "stress": null,
         "habits": [{"habit": "ALCOHOL", "happened": false}, {"habit": "NOT_A_HABIT", "happened": true}],
         "exercises": [{"name": "bench press", "sets": 3, "reps": 8, "weightKg": 60, "durationMin": null, "distanceKm": null},
                       {"name": "run", "sets": null, "reps": null, "weightKg": null, "durationMin": 28, "distanceKm": 5.2},
                       {"name": "", "sets": 1, "reps": 1, "weightKg": null, "durationMin": null, "distanceKm": null}],
         "intake": [{"item": "Flat white", "kind": "CAFFEINE", "time": "15:30"}, {"item": "Pasta", "kind": "MYSTERY", "time": null}],
         "symptoms": ["sore legs"], "sleepNotes": "Woke up twice — felt groggy",
         "summary": "Solid gym day — calm mood."}
    """.trimIndent()

    @Test
    fun `parses the model output and drops invalid values`() {
        val f = NoteParsing.parse(json)
        assertEquals(4, f.mood)
        assertNull(f.energy) // 9 is out of the 1..5 range
        assertNull(f.stress)
        assertEquals(mapOf(Behavior.ALCOHOL to false), f.habits)
        assertEquals(2, f.exercises.size)
        assertEquals("Bench press 3x8 @ 60kg", f.exercises[0].summary())
        assertEquals("Run 5.2 km in 28 min", f.exercises[1].summary())
        assertEquals(IntakeKind.OTHER, f.intake[1].kind)
        assertEquals("15:30", f.intake[0].time)
    }

    @Test
    fun `em dashes are replaced in AI text`() {
        val f = NoteParsing.parse(json)
        assertFalse(f.summary.contains('—'))
        assertEquals("Solid gym day, calm mood.", f.summary)
        assertEquals("Woke up twice, felt groggy", f.sleepNotes)
    }

    @Test
    fun `chips cover each fact and dismissing removes them`() {
        val f = NoteParsing.parse(json)
        val chips = NoteParsing.chips(f)
        assertTrue(chips.any { it.id == "mood" && it.label.startsWith("Mood 4/5") })
        assertTrue(chips.any { it.kind == ChipKind.WORKOUT && it.label == "Bench press 3x8 @ 60kg" })
        assertTrue(chips.any { it.label == "No alcohol" })
        val kept = NoteParsing.without(f, setOf("mood", "ex0"))
        assertNull(kept.mood)
        assertEquals(listOf("Run"), kept.exercises.map { it.name })
    }

    @Test
    fun `schema is strict and lists every field`() {
        val schema = NoteParsing.SCHEMA
        assertEquals(false, schema.getBoolean("additionalProperties"))
        val required = schema.getJSONArray("required")
        assertEquals(schema.getJSONObject("properties").length(), required.length())
    }

    @Test
    fun `tolerates fenced json`() {
        val f = NoteParsing.parse("```json\n{\"mood\": 2, \"summary\": \"ok\"}\n```")
        assertEquals(2, f.mood)
        assertTrue(f.exercises.isEmpty())
    }
}
