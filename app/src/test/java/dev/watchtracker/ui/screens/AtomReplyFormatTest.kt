package dev.watchtracker.ui.screens

import org.junit.Assert.*
import org.junit.Test

class AtomReplyFormatTest {
    @Test fun formatsDataAndKeepsLiteralNumbersAndUnitsIntact() {
        val input = "Recovery **84%** · *yesterday* · `7h 32m`"
        val runs = replyRuns(input)
        assertTrue(ReplyRun("84%", ReplyStyle.STRONG) in runs)
        assertTrue(ReplyRun("yesterday", ReplyStyle.EMPHASIS) in runs)
        assertTrue(ReplyRun("7h 32m", ReplyStyle.CODE) in runs)
        assertEquals("Recovery 84% · yesterday · 7h 32m", copyReply(input))
    }

    @Test fun headingsNestedListsAndNumbersAreDistinctFromPlainMetrics() {
        val lines = replyBlocks("### Plan\n1. Start\n  - Warm up\n2) Walk\n8.5 km\n#42").filterIsInstance<ReplyBlock.Line>()
        assertEquals(3, lines.first().heading)
        assertEquals(listOf("", "1.", "•", "2)", "", ""), lines.map { it.marker })
        assertTrue(lines[2].nested)
        assertEquals("#42", lines.last().text)
    }

    @Test fun escapedPipesAndAlignmentRulesProduceOneTable() {
        val text = "| Metric | Today |\n| :---- | ----: |\n| Sleep \\| duration | **8h** |\n\nNext step"
        val blocks = replyBlocks(text)
        assertEquals(2, blocks.size)
        val table = blocks.first() as ReplyBlock.Table
        assertEquals(listOf("Sleep | duration", "**8h**"), table.rows[1])
        assertEquals("Metric\tToday\nSleep | duration\t8h\nNext step", copyReply(text))
    }

    @Test fun partialRepliesNeverDropUnfinishedData() {
        assertEquals("Weight **62.", copyReply("Weight **62."))
        assertEquals("2 * 3 * 4", copyReply("2 * 3 * 4"))
        assertEquals("step_count", copyReply("step_count"))
        val blocks = replyBlocks("A | B\n--- | ---\n| 123")
        assertEquals(ReplyBlock.Line("| 123"), blocks.last())
        assertEquals(ReplyBlock.Code("**raw**"), replyBlocks("```txt\n**raw**").single())
    }

    @Test fun proseContainingPipesIsNotATable() {
        val blocks = replyBlocks("Morning | Evening\nSleep | Walk\n---\n> Ask first")
        assertTrue(blocks.none { it is ReplyBlock.Table })
        assertTrue(blocks[2] is ReplyBlock.Divider)
        assertTrue((blocks[3] as ReplyBlock.Line).quote)
    }

    @Test fun incrementalOutputMatchesFullParseAtEveryTokenBoundary() {
        val message = "\n### Sleep\n\n**Summary**\n- First\n- Second\n" +
            "| Metric | Today |\n| --- | --- |\n| Sleep | 7h |\n| HRV | 45 ms |\n" +
            "\n```txt\ntext | literal\n\n- raw\n```\n> Note\nFinal"
        for (newline in listOf("\n", "\r\n", "\r")) {
            val stream = StreamingReply()
            val input = message.replace("\n", newline)
            for (end in 1..input.length) {
                val prefix = input.take(end)
                assertEquals(replyBlocks(prefix), stream.parse(prefix))
            }
        }
    }

    @Test fun completedBlocksAreReusedAndMessageReplacementResetsCache() {
        val stream = StreamingReply()
        val text = "\n\nHeading\n- First\n- Second\n- Third"
        val original = stream.parse(text)
        val extended = stream.parse("$text point")
        assertSame(original.first(), extended.first())
        assertEquals(replyBlocks("New response"), stream.parse("New response"))
        assertTrue(stream.parse("").isEmpty())
    }
}
