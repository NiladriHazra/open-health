package dev.watchtracker.ui.workout

import dev.watchtracker.domain.workout.Equipment
import dev.watchtracker.domain.workout.ExerciseLibrary
import org.junit.Assert.*
import org.junit.Test

class ExerciseBrowserTest {
    private val catalog = ExerciseLibrary.builtIns
    private val all = ExerciseIndex(catalog, "", ExerciseFilters())
    private fun ExerciseIndex.rows() = sections.flatMap { it.rows }

    @Test fun everyExerciseAppearsOnceInAlphabeticalSections() {
        assertEquals(ExerciseFilters().search("", catalog).map { it.id }, all.rows().map { it.id })
        assertEquals(catalog.size, all.total)
        val titles = all.sections.map { it.title }
        assertEquals(titles.distinct().sorted(), titles)
        all.sections.forEach { section ->
            assertTrue(section.rows.all { it.name.startsWith(section.title, ignoreCase = true) })
        }
    }

    @Test fun nothingMatchingLeavesNoSections() {
        val none = ExerciseIndex(catalog, "zzzz", ExerciseFilters())
        assertEquals(0, none.total)
        assertTrue(none.sections.isEmpty())
        assertTrue(ExerciseIndex(emptyList(), "", ExerciseFilters()).sections.isEmpty())
    }

    @Test fun searchAndFiltersNarrowTheWholeCatalogue() {
        val lunge = catalog.single { it.name == "Walking Lunge" }
        val results = ExerciseIndex(catalog, "lunge", ExerciseFilters(equipment = setOf(Equipment.DUMBBELL)))
        assertEquals(listOf(lunge), results.sections.single { it.title == "W" }.rows)
        assertTrue(results.rows().all { it.equipment == Equipment.DUMBBELL })
        assertEquals(results.total, results.rows().size)
        assertTrue(results.sections.none { it.title == "A" })
    }

    @Test fun customExercisesComeFirstAndOtherNamesLastWithoutDuplicates() {
        val custom = catalog.first().copy(name = "123 presses", id = "custom:123")
        val numbered = catalog.first().copy(name = "21s curl", id = "numbered")
        val index = ExerciseIndex(catalog + custom + numbered, "", ExerciseFilters())
        assertEquals(ExerciseSection("Custom", listOf(custom)), index.sections.first())
        assertEquals(ExerciseSection("#", listOf(numbered)), index.sections.last())
        assertEquals(catalog.size + 2, index.total)
        assertEquals(index.total, index.rows().map { it.id }.distinct().size)
    }

    @Test fun selectionKeepsTapOrderAndSinglePickReplaces() {
        val first = all.rows().first().id
        val last = all.rows().last().id
        val picked = emptyList<String>().toggleExercise(last).toggleExercise(first)
        assertEquals(listOf(last, first), picked)
        assertEquals(listOf(first), picked.toggleExercise(last))
        assertEquals(listOf(last), listOf(first).toggleExercise(last, single = true))
        assertTrue(listOf(last).toggleExercise(last, single = true).isEmpty())
    }
}
