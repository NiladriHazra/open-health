package dev.watchtracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyBriefGuardsTest {
    private fun json(headline: String = "Sleep fell **short** while strain held steady", focus: String = "In bed by **22:45** on weeknights", points: String = POINTS) =
        """{"headline":"$headline","trend":"harder","points":[$points],"focus":"$focus"}"""

    @Test
    fun `parses a real report`() {
        val b = WeeklyBrief.parse(json())
        assertNotNull(b)
        b!!
        assertEquals(WeeklyBrief.Trend.HARDER, b.trend)
        assertEquals(2, b.points.size)
        assertEquals("In bed by **22:45** on weeknights", b.focus)
        assertEquals("3h 39m of 7h 30m", b.points[0].value)
    }

    @Test
    fun `junk focus is blanked, not shown`() {
        val b = WeeklyBrief.parse(json(focus = "Test focus string"))!!
        assertEquals("", b.focus)
        assertEquals("", WeeklyBrief.parse(json(focus = "focus"))!!.focus)
        assertEquals("", WeeklyBrief.parse(json(focus = "Lorem ipsum dolor sit amet"))!!.focus)
        assertEquals("", WeeklyBrief.parse(json(focus = "TODO"))!!.focus)
    }

    @Test
    fun `junk headline drops the whole report so it is rewritten`() {
        assertNull(WeeklyBrief.parse(json(headline = "Test headline")))
        assertNull(WeeklyBrief.parse(json(headline = "string")))
        assertNull(WeeklyBrief.parse(json(headline = "This is a placeholder")))
        assertNull(WeeklyBrief.parse(json(headline = "Example headline here")))
    }

    @Test
    fun `junk points are dropped or blanked`() {
        val points = """
            {"kind":"sleep","title":"Test title","value":"1h","detail":"Real detail about sleep"},
            {"kind":"heart","title":"Resting HR down","value":"string","detail":"Example detail"}
        """.trimIndent()
        val b = WeeklyBrief.parse(json(points = points))!!
        assertEquals(1, b.points.size)
        assertEquals("Resting HR down", b.points[0].title)
        assertEquals("", b.points[0].value)
        assertEquals("", b.points[0].detail)
    }

    @Test
    fun `real text that mentions a test is kept`() {
        assertFalse(WeeklyBrief.isJunk("Book a **blood test** this week"))
        assertFalse(WeeklyBrief.isJunk("For example, walk 20 minutes after lunch"))
        assertFalse(WeeklyBrief.isJunk("3 workouts"))
        assertFalse(WeeklyBrief.isJunk("52 bpm"))
        assertTrue(WeeklyBrief.isJunk("Test focus string"))
        assertTrue(WeeklyBrief.isJunk("**test**"))
    }

    @Test
    fun `old plain text cache is not a brief`() {
        assertNull(WeeklyBrief.parse("Your week was good."))
        assertNull(WeeklyBrief.parse("""{"headline":"","points":[],"focus":""}"""))
    }

    @Test
    fun `highlight metric follows the title before the kind or the detail`() {
        fun m(kind: WeeklyBrief.Kind, title: String, value: String = "", detail: String = "") =
            WeeklyBrief.metricOf(WeeklyBrief.Point(kind, title, value, detail))
        // The screenshot's case: a sleep point whose detail talks about recovery.
        assertEquals(WeeklyBrief.Metric.SLEEP, m(WeeklyBrief.Kind.WATCH, "Sleep way short", "3h 39m of 7h 30m", "Short nights dragged your **recovery** down"))
        assertEquals(WeeklyBrief.Metric.HRV, m(WeeklyBrief.Kind.HEART, "HRV climbing", "+8 ms"))
        assertEquals(WeeklyBrief.Metric.RESTING_HR, m(WeeklyBrief.Kind.WIN, "Resting HR down", "-3 bpm"))
        assertEquals(WeeklyBrief.Metric.RESTING_HR, m(WeeklyBrief.Kind.HEART, "Heart calmer"))
        assertEquals(WeeklyBrief.Metric.RECOVERY, m(WeeklyBrief.Kind.WIN, "Recovery up", "+12%"))
        assertEquals(WeeklyBrief.Metric.STRAIN, m(WeeklyBrief.Kind.TRAINING, "Big week", "14.2"))
        assertEquals(WeeklyBrief.Metric.STEPS, m(WeeklyBrief.Kind.WIN, "More steps", "9,120"))
        assertEquals(WeeklyBrief.Metric.SLEEP, m(WeeklyBrief.Kind.WATCH, "Short nights", "6h 10m"))
        assertEquals(WeeklyBrief.Metric.RESTING_HR, m(WeeklyBrief.Kind.WATCH, "Higher at night", "58 bpm"))
        assertNull(m(WeeklyBrief.Kind.FOOD, "Protein low", "62 g", "Below your **120 g** goal"))
        assertNull(m(WeeklyBrief.Kind.WATCH, "Missed doses", "2"))
    }

    private companion object {
        const val POINTS = """
            {"kind":"watch","title":"Sleep way short","value":"3h 39m of 7h 30m","detail":"Short nights pulled **recovery** down"},
            {"kind":"heart","title":"Resting HR up","value":"+4 bpm","detail":"Higher than your usual **52 bpm**"}
        """
    }

    @org.junit.Test
    fun `repeated highlights collapse to one and flag the report`() {
        val json = """{"headline":"Short sleep drove your red recovery.","trend":"harder","points":[
            {"kind":"sleep","title":"Sleep way short","value":"3h 39m","detail":"Half your need."},
            {"kind":"sleep","title":"Sleep way short","value":"3h39m","detail":"Half your need."},
            {"kind":"heart","title":"Resting HR","value":"51 bpm","detail":"Steady."}],"focus":"Bed by 22:30."}"""
        org.junit.Assert.assertTrue(WeeklyBrief.repeats(json))
        org.junit.Assert.assertEquals(listOf("Sleep way short", "Resting HR"), WeeklyBrief.parse(json)!!.points.map { it.title })
    }
}
