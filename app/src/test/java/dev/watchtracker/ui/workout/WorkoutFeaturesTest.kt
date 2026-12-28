package dev.watchtracker.ui.workout

import dev.watchtracker.data.workout.decodeTargets
import dev.watchtracker.data.workout.encodeTargets
import dev.watchtracker.domain.workout.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant

class WorkoutFeaturesTest {
    @Test fun templateTargetsSurviveStorageAndInitializeTheLiveSession() {
        val rows = SetType.entries.mapIndexed { i, kind -> SetTarget(10.0 + i, 6 + i, kind) }
        assertEquals(rows, decodeTargets(encodeTargets(rows)))
        assertNull(encodeTargets(emptyList()))
        assertTrue(decodeTargets(null).isEmpty())
        assertTrue(decodeTargets("[corrupt").isEmpty())

        val item = RoutineExercise("bench", 1, 1, supersetId = 2).withTargets(rows)
        val ex = LiveExercise("bench", item.reps, 60, List(item.sets) { LiveSet(22.0, 7) }).withTargets(item)
        assertEquals(rows, ex.sets.map { SetTarget(it.weightKg, it.reps, it.type) })
        assertEquals(item.supersetId, ex.supersetId)
        assertTrue(ex.sets.single { it.type == SetType.WARM_UP }.warmup)
    }

    @Test fun liveDraftKeepsSetTypesAndAcceptsOldWarmups() {
        val file = File.createTempFile("session", ".json")
        try {
            val ex = LiveExercise("bench", 6, 60, listOf(LiveSet(12.0, 5, done = true, type = SetType.DROP)))
            val duplicated = ex.withDuplicateSet(0)
            assertFalse(duplicated.sets.last().done)
            assertEquals(ex, duplicated.withoutSet(1))
            val session = LiveSession("Workout", 1L, Instant.EPOCH, listOf(duplicated))
            LiveSessionCodec.write(file, session)
            assertEquals(session, LiveSessionCodec.read(file))
            file.writeText("""{"name":"Workout","start":0,"exercises":[
                {"id":"bench","rest":60,"target":5,"sets":[{"w":10,"r":5,"wu":true,"d":true}]}]}""")
            val old = requireNotNull(LiveSessionCodec.read(file))
            assertEquals(SetType.WARM_UP, old.exercises.single().sets.single().type)
            assertEquals(0.0, old.volumeKg, 0.0)
        } finally {
            file.delete()
        }
    }

    @Test fun importOnlyAllowsKnownExercisesWithBoundedValues() {
        val seconds = ExerciseLibrary.builtIns.first { it.measure == Measure.SECONDS }.id
        val lifts = ExerciseLibrary.builtIns.first { it.measure == Measure.WEIGHT_REPS }.id
        val exercises = ExerciseImport.parse("""{"exercises":[
            {"id":"invalid-id","sets":4,"reps":9},
            {"id":"$seconds","sets":0,"reps":180},
            {"id":"$lifts","sets":25,"reps":200}
        ]}""")
        assertEquals(listOf(RoutineExercise(seconds, 1, 180), RoutineExercise(lifts, 10, 100)), exercises)
    }

    @Test fun sharePayloadUsesWorkingVolumeAndOmitsNotesRoutesAndSourceIds() {
        val start = Instant.EPOCH
        val end = start.plusSeconds(90)
        val strength = StrengthSession(1L, "Workout", start, end, null, listOf(
            LoggedSet("bench", 0, 10.0, 4),
            LoggedSet("bench", 1, 25.0, 5, type = SetType.COOL_DOWN),
        ), notes = "private note")
        assertEquals(40.0, strength.volumeKg, 0.0)
        assertEquals("1", strength.shareCard().values.toMap()["Sets"])
        assertFalse(strength.shareCard().toString().contains(strength.notes))

        val cardio = CardioSession("private-id", CardioSource.HEALTH_CONNECT, CardioType.RUN, "Run", start,
            end, 200.0, null, listOf(RoutePoint(start, 12.1234, 34.5678, null)), emptyList())
        val shared = cardio.shareCard().toString()
        assertFalse(listOf(cardio.id, "12.1234", "34.5678").any { it in shared })
    }
}
