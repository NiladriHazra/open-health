package dev.watchtracker.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReplyFilesTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun savesOnlyToTheRightAccountAndCanRemove() {
        val files = ReplyFiles(dir.root, "user")
        val f = files.save("## Notes\n\nCycle report", "Report")
        assertEquals(listOf(f), ReplyFiles(dir.root, "user").list())
        assertTrue(ReplyFiles(dir.root, "other").list().isEmpty())
        assertTrue(ReplyFiles(dir.root, null).list().isEmpty())
        assertFalse(dir.root.list().orEmpty().contains("user"))
        assertTrue(runCatching { files.delete("../other") }.isFailure)
        files.delete(f.id)
        assertTrue(files.list().isEmpty())
    }

    @Test fun clearOnlyRemovesThisAccountsSavedReplies() {
        val first = ReplyFiles(dir.root, "first")
        val second = ReplyFiles(dir.root, "second")
        val offline = ReplyFiles(dir.root, null)
        val one = first.save("One", "Reply")
        first.save("Two", "Reply")
        val folder = dir.root.listFiles()!!.single()
        val unowned = folder.resolve("manual.md").apply { writeText("keep") }
        val pending = folder.resolve("draft.tmp").apply { writeText("keep") }
        val keep = second.save("Three", "Report")
        val local = offline.save("Four", "Report")
        first.clear()
        first.clear()
        assertFalse(folder.resolve(one.id + ".md").exists())
        assertTrue(first.list().isEmpty())
        assertEquals("keep", unowned.readText())
        assertEquals("keep", pending.readText())
        assertEquals(listOf(keep), second.list())
        assertEquals(listOf(local), offline.list())
    }

    @Test fun filtersByBodyOrTitleAndSorts() {
        val files = ReplyFiles(dir.root, null)
        files.save("Sleep", "Z")
        files.save("Run", "A")
        assertEquals(listOf("A","Z"), files.list().matching("", true).map { it.title })
        assertEquals("Z", files.list().matching(" SLEEP ", false).single().title)
        assertEquals("Run", files.list().matching("a", false).single().text)
        assertTrue(runCatching { files.save(" ", "x") }.isFailure)
    }
}
