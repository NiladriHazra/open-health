package dev.watchtracker.ui.screens

import dev.watchtracker.domain.ATOM_VISUAL_GUIDE
import org.junit.Assert.*
import org.junit.Test

class AtomVisualTest {
    private val data = """{"title":"Sleep by day","type":"line","unit":"h","labels":["Mon","Tue","Wed","Thu"],"values":[6.5,null,7,7.5]}"""
    private val chart = "```chart\n$data\n```"
    private val diagram = """{"title":"Wind-down routine","alt":"Read, dim the lights, then sleep.","marks":[{"box":[6,48,84,50]},{"text":"Read","at":[48,73]},{"arrow":[94,73,116,73]},{"box":[120,48,96,50],"ink":"accent"},{"text":"Dim lights","at":[168,73]},{"arrow":[220,73,242,73]},{"oval":[246,48,84,50]},{"text":"Sleep","at":[288,73]}]}"""
    private val sketch = "```sketch\n$diagram\n```"

    @Test fun promptExamplesAreActuallyRenderable() {
        val visuals = replyBlocks(ATOM_VISUAL_GUIDE).filterIsInstance<ReplyBlock.Graphic>()
        assertEquals(2, visuals.size)
        assertTrue(visuals[0].visual is AtomChart)
        assertTrue(visuals[1].visual is AtomSketch)
    }

    @Test fun chartPreservesMissingSlotsAndCopiesAsReadableText() {
        val plot = (replyBlocks(chart).single() as ReplyBlock.Graphic).visual as AtomChart
        assertEquals(3, plot.initial)
        assertEquals(listOf(6.5, null, 7.0, 7.5), plot.values)
        assertEquals("Sleep by day\nMon: 6.5 h\nTue: No data\nWed: 7 h\nThu: 7.5 h", copyReply(chart))
        assertEquals(0, plot.nearest(-.01f))
        assertEquals(1, plot.nearest(.36f))
        assertEquals(2, plot.nearest(.5f))
        assertEquals(3, plot.nearest(1.01f))
        assertEquals(.5f, plot.fraction(7.0), .001f)
    }

    @Test fun barsUseZeroBaselineAndConstantValuesStayFinite() {
        fun plot(values: String, type: String = "bar") = parseAtomVisual(
            "chart", data.replace("6.5,null,7,7.5", values).replace("line", type),
        ) as AtomChart
        val mixed = plot("-3,0,1,null")
        assertEquals(.75f, mixed.fraction(0.0), .001f)
        assertEquals(2, mixed.initial)
        assertEquals(.5f, plot("2,3,3,4").fraction(2.0), .001f)
        assertEquals(0f, plot("0,0,0,0").fraction(0.0), .001f)
        assertEquals(.5f, plot("7,7,7,7", "line").fraction(7.0), .001f)
    }

    @Test fun sketchKeepsCoordinatesAndProvidesTextEquivalent() {
        val drawing = (replyBlocks(sketch).single() as ReplyBlock.Graphic).visual as AtomSketch
        assertEquals(8, drawing.marks.size)
        assertEquals(MarkKind.ARROW, drawing.marks[2].kind)
        assertTrue(drawing.marks[3].accent)
        assertEquals("Read", drawing.marks[1].text)
        assertEquals("Wind-down routine\nRead, dim the lights, then sleep.", copyReply(sketch))
    }

    @Test fun partialStreamDoesNotExposeRawVisualData() {
        val stream = StreamingReply()
        for (end in chart.indexOf('\n') until chart.length) {
            val prefix = chart.take(end)
            val block = stream.parse(prefix).single() as ReplyBlock.Graphic
            assertTrue(block.pending)
            assertNull(block.visual)
            assertEquals("Visual unavailable", copyReply(prefix))
        }
        assertEquals(replyBlocks(chart), stream.parse(chart))
        assertEquals(replyBlocks(sketch), stream.parse(sketch))
    }

    @Test fun onlyTwoGraphicsEvenAcrossRetainedStreamPrefix() {
        val stream = StreamingReply()
        val prefix = "$chart\nFirst\nSecond\n$sketch\nThird\nFourth\n"
        stream.parse(prefix)
        val result = stream.parse(prefix + chart)
        assertEquals(replyBlocks(prefix + chart), result)
        assertNull((result.last() as ReplyBlock.Graphic).visual)
        assertEquals(ReplyBlock.Code("plain"), replyBlocks("```txt\nplain\n```").single())
    }

    @Test fun rejectsUnexpectedFieldsLinksDeepInputsAndMalformedChartValues() {
        val bad = listOf(
            data + "{}",
            data.replace("line", "pie"),
            data.replace("Wed", "https://example.com"),
            data.replace("Tue", "<script>"),
            data.replace("Mon", "example.net"),
            data.replace("6.5", "\"6.5\""),
            data.replace("6.5", "NaN"),
            data.replace("6.5", "1e200"),
            data.replace("6.5", "1e-200"),
            data.replace("6.5", "10000001"),
            data.replace("6.5", "[".repeat(2000)),
            data.replace("6.5,null,7", "null,null,null"),
            data.replace("6.5,null,7", "1,2"),
            data.replace("6.5", (1..15).joinToString(",")),
            data.replace("Mon", "a".repeat(6200)),
            data.replaceFirst("{", """{"url":"file:///sensitive","""),
            data.replaceFirst("{", """{"title":"Other","""),
        )
        bad.forEach { assertNull(parseAtomVisual("chart", it)) }
    }

    @Test fun rejectsInvalidShapesWithoutRenderingPartOfTheSketch() {
        val invalidMarks = listOf(
            """{"box":[320,20,48,80]}""",
            """{"oval":[0,0,-1,2]}""",
            """{"line":[0,0,2,161]}""",
            """{"arrow":[1,1,1,1]}""",
            """{"text":"No coordinates"}""",
            """{"at":[1,1]}""",
            """{"text":"A","line":[0,0,2,2]}""",
            """{"line":[1,2,3,4],"arrow":[5,6,7,8]}""",
            """{"image":"file://missing"}""",
            """{"line":[1,2,3,4],"ink":"red"}""",
            List(25) { """{"line":[0,0,10,10]}""" }.joinToString(","),
        )
        invalidMarks.forEach { mark ->
            val source = """{"title":"Routine","alt":"Steps","marks":[$mark]}"""
            assertNull(parseAtomVisual("sketch", source))
        }
    }
}
