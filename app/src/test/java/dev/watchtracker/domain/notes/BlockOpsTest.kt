package dev.watchtracker.domain.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BlockOpsTest {
    private fun b(text: String, type: BlockType = BlockType.PARAGRAPH) = Block(text = text, type = type)

    @Test
    fun `enter splits text at the cursor and focuses the new block`() {
        val r = BlockOps.split(listOf(b("Hello world")), 0, 5)
        assertEquals(listOf("Hello", " world"), r.blocks.map { it.text })
        assertEquals(1, r.focus)
        assertEquals(0, r.cursor)
        assertEquals(BlockType.PARAGRAPH, r.blocks[1].type)
    }

    @Test
    fun `enter in a list continues the list, and on an empty item ends it`() {
        val r = BlockOps.split(listOf(b("Squats", BlockType.BULLET)), 0, 6)
        assertEquals(BlockType.BULLET, r.blocks[1].type)
        val ended = BlockOps.split(r.blocks, 1, 0)
        assertEquals(2, ended.blocks.size)
        assertEquals(BlockType.PARAGRAPH, ended.blocks[1].type)
    }

    @Test
    fun `enter after a heading starts plain text`() {
        val r = BlockOps.split(listOf(b("Monday", BlockType.HEADING1)), 0, 6)
        assertEquals(BlockType.PARAGRAPH, r.blocks[1].type)
    }

    @Test
    fun `backspace on a styled block first clears the style`() {
        val r = BlockOps.backspaceAtStart(listOf(b("a"), b("Run", BlockType.CHECKLIST)), 1)
        assertEquals(BlockType.PARAGRAPH, r.blocks[1].type)
        assertEquals(2, r.blocks.size)
    }

    @Test
    fun `backspace on plain text merges into the block above`() {
        val r = BlockOps.backspaceAtStart(listOf(b("Ran "), b("5k")), 1)
        assertEquals(listOf("Ran 5k"), r.blocks.map { it.text })
        assertEquals(0, r.focus)
        assertEquals(4, r.cursor)
    }

    @Test
    fun `backspace under a divider removes the divider`() {
        val r = BlockOps.backspaceAtStart(listOf(b("a"), Block(type = BlockType.DIVIDER), b("b")), 2)
        assertEquals(listOf(BlockType.PARAGRAPH, BlockType.PARAGRAPH), r.blocks.map { it.type })
        assertEquals(listOf("a", "b"), r.blocks.map { it.text })
    }

    @Test
    fun `convert keeps text and divider opens a text block`() {
        val r = BlockOps.convert(listOf(b("Plan")), 0, BlockType.HEADING2)
        assertEquals(BlockType.HEADING2, r.blocks[0].type)
        assertEquals("Plan", r.blocks[0].text)
        val d = BlockOps.convert(listOf(b("")), 0, BlockType.DIVIDER)
        assertEquals(listOf(BlockType.DIVIDER, BlockType.PARAGRAPH), d.blocks.map { it.type })
    }

    @Test
    fun `markdown shortcuts convert as typed`() {
        assertEquals(BlockType.HEADING1, BlockOps.markdown(b("# Legs"))?.type)
        assertEquals("Legs", BlockOps.markdown(b("# Legs"))?.text)
        assertEquals(BlockType.HEADING2, BlockOps.markdown(b("## Notes"))?.type)
        assertEquals(BlockType.BULLET, BlockOps.markdown(b("- "))?.type)
        assertEquals(BlockType.CHECKLIST, BlockOps.markdown(b("[] stretch"))?.type)
        assertEquals(BlockType.QUOTE, BlockOps.markdown(b("> calm"))?.type)
        assertEquals(BlockType.DIVIDER, BlockOps.markdown(b("---"))?.type)
        assertNull(BlockOps.markdown(b("-not a list")))
        assertNull(BlockOps.markdown(b("# x", BlockType.BULLET)))
    }

    @Test
    fun `slash query and matching`() {
        assertEquals("he", BlockOps.slashQuery(b("/he")))
        assertNull(BlockOps.slashQuery(b("a/he")))
        assertEquals(BlockType.HEADING1, BlockOps.slashMatches("head").first())
        assertEquals(BlockType.CHECKLIST, BlockOps.slashMatches("todo").first())
        assertEquals(BlockType.entries.size, BlockOps.slashMatches("").size)
    }

    @Test
    fun `move reorders and delete never leaves an empty page`() {
        val moved = BlockOps.move(listOf(b("a"), b("b"), b("c")), 0, 2)
        assertEquals(listOf("b", "c", "a"), moved.map { it.text })
        assertEquals(1, BlockOps.delete(listOf(b("only")), 0).size)
    }

    @Test
    fun `plain text numbers lists and marks tasks`() {
        val doc = NoteDoc(
            blocks = listOf(b("Legs", BlockType.HEADING1), b("Squat", BlockType.NUMBERED), b("Lunge", BlockType.NUMBERED), Block(type = BlockType.CHECKLIST, text = "Stretch", checked = true)),
        )
        assertEquals("# Legs\n1. Squat\n2. Lunge\n[x] Stretch", doc.plainText())
    }
}
