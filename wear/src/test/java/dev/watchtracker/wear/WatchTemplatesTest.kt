package dev.watchtracker.wear

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WatchTemplatesTest {
    @get:Rule val folder = TemporaryFolder()
    private val fixture = "00044f575431002430303030303030302d303030302d303030302d303030302d303030303030303030303031000000010004436f7265000000010005506c616e6b010000002d00000002000000020000000f000000000000000000075761726d2d75700000001e400400000000000000064e6f726d616c"
        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun phoneV2KeepsIndividualRestDurations() {
        val payload = "00044f575432002430303030303030302d303030302d303030302d303030302d303030303030303030303031000000010004436f7265000000010005506c616e6b010000002d00000002000000020000000f000000000000000000075761726d2d75700000012c0000001e400400000000000000064e6f726d616c0000002d"
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val saved = WatchTemplates.replace(folder.root, payload)
        assertEquals(saved, WatchTemplates.read(folder.root))
        assertEquals(listOf(300, 45), saved.routines.single().exercises.single().sets.map { it.rest })
    }

    @Test fun phoneFixtureSurvivesOfflineReadAndExplicitClear() {
        val saved = WatchTemplates.replace(folder.root, fixture)
        assertEquals(saved, WatchTemplates.read(folder.root))
        val exercise = saved.routines.single().exercises.single()
        assertEquals("Core", saved.routines.single().name)
        assertEquals(ExercisePlan("Plank", true, 45, 2, listOf(TargetSet(15, 0.0, "Warm-up"), TargetSet(30, 2.5, "Normal"))), exercise)
        val clear = fixture.copyOf(48).also { it[47] = 0 }
        WatchTemplates.replace(folder.root, clear)
        assertTrue(WatchTemplates.read(folder.root).routines.isEmpty())
    }

    @Test fun repliesOnlyAfterWriteAndPublishAndCorrelatesClear() {
        val id = "00000000-0000-0000-0000-000000000001"
        var active: Library? = null
        val result = WatchTemplates.accept(folder.root, fixture) {
            assertEquals(it, WatchTemplates.read(folder.root))
            active = it
        }
        assertEquals("$id:1", result)
        assertEquals("Core", active!!.routines.single().name)
        val clear = fixture.copyOf(48).also { it[47] = 0 }
        assertEquals("$id:0", WatchTemplates.accept(folder.root, clear) { active = it })
        assertTrue(active!!.routines.isEmpty())
        assertEquals(active, WatchTemplates.read(folder.root))
    }

    @Test fun rejectionReceiptsNeverPublishOrOverwriteTheOfflineLibrary() {
        val id = "00000000-0000-0000-0000-000000000001"
        val before = WatchTemplates.replace(folder.root, fixture)
        val reject: (Library) -> Unit = { fail("Rejected data must not be published") }
        assertNull(WatchTemplates.accept(folder.root, fixture.copyOf(30), reject))
        assertNull(WatchTemplates.accept(folder.root, fixture.clone().also { it[5] = 0 }, reject))
        assertEquals("$id:1:invalid", WatchTemplates.accept(folder.root, fixture.copyOf(70), reject))
        val notADirectory = folder.newFile("blocked")
        assertEquals("$id:1:storage", WatchTemplates.accept(notADirectory, fixture, reject))
        assertEquals(before, WatchTemplates.read(folder.root))
    }

    @Test fun invalidReplacementNeverDestroysSavedTemplates() {
        val saved = WatchTemplates.replace(folder.root, fixture)
        for (data in listOf(
            fixture.copyOf(70), fixture + byteArrayOf(1), ByteArray(81921),
            fixture.clone().also { ByteBuffer.wrap(it).putInt(44, Int.MAX_VALUE) },
            fixture.clone().also { ByteBuffer.wrap(it).putDouble(103, Double.NaN) },
            fixture.clone().also { it[5] = 0 },
        )) {
            assertThrows(Exception::class.java) { WatchTemplates.replace(folder.root, data) }
            assertEquals(saved, WatchTemplates.read(folder.root))
        }
    }
}
