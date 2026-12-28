package dev.watchtracker.data.workout

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActivityEffortsTest {
    @get:Rule val temp = TemporaryFolder()
    private val first = "a".repeat(64)
    private val second = "b".repeat(64)

    @Test fun ratingsAreExplicitEditableAndRemovable() {
        val ratings = ActivityEfforts(temp.root, "person") { "person" }
        assertNull(ratings.read(first))
        assertTrue(runCatching { ratings.save(first, 11) }.isFailure)
        assertTrue(runCatching { ratings.save(first, 0) }.isFailure)
        assertTrue(runCatching { ratings.save("../bad", 3) }.isFailure)
        ratings.save(first, 1)
        assertEquals(1, ratings.read(first))
        ratings.save(first, 10)
        assertEquals(10, ActivityEfforts(temp.root, "person") { "person" }.read(first))
        assertNull(ratings.read(second))
        ratings.save(first, null)
        assertNull(ratings.read(first))
    }

    @Test fun staleAccountCannotReadOrRecreateRatingsAndDeletionIsScoped() {
        var subject: String? = "one"
        val ratings = ActivityEfforts(temp.root, "one") { subject }
        ratings.save(first, 4)
        ratings.save(second, 7)
        subject = "two"
        val other = ActivityEfforts(temp.root, "two") { subject }
        assertNull(other.read(first))
        other.save(first, 8)
        assertTrue(runCatching { ratings.read(first) }.isFailure)
        assertTrue(ActivityEfforts.clear(temp.root, "one"))
        assertTrue(runCatching { ratings.save(first, 5) }.isFailure)
        assertEquals(8, other.read(first))
        subject = null
        assertTrue(runCatching { other.save(first, 3) }.isFailure)
        subject = "one"
        assertNull(ratings.read(first))
        assertNull(ratings.read(second))
    }
}
