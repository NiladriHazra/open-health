package dev.watchtracker.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class AtomVisualViewerTest {
    private val panel = IntSize(320, 180)

    @Test fun resetCentersTheWholeGraphic() {
        assertEquals(Offset.Zero, boundedVisualPan(Offset(-99f, 50f), panel, 1f))
        assertEquals(Offset.Zero, boundedVisualPan(Offset(99f, -50f), IntSize.Zero, 3f))
    }

    @Test fun panCannotExposeEmptyEdges() {
        assertEquals(Offset(-160f, 90f), boundedVisualPan(Offset(-200f, 150f), panel, 2f))
        assertEquals(Offset(80f, -45f), boundedVisualPan(Offset(210f, -110f), panel, 1.5f))
    }

    @Test fun validPanIsNotRoundedOrSnapped() {
        val drag = Offset(11.75f, -12.25f)
        assertEquals(drag, boundedVisualPan(drag, panel, 1.25f))
    }
}
