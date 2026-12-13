package co.horv.still

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutTest {
    @Test fun pinsStayAbovePlayer() {
        val pinned = defaults.toggleApp("a").toggleApp("b")
        assertEquals(listOf(CLOCK, DATE, GAP, "a", "b", PLAYER), pinned)
        assertEquals(defaults, pinned.toggleApp("a").toggleApp("b"))
    }

    @Test fun movePreservesOtherRowsAndStopsAtEdges() {
        assertEquals(defaults, defaults.move(0, -1))
        assertEquals(defaults, defaults.move(3, 1))
        assertEquals(listOf(CLOCK, GAP, DATE, PLAYER), defaults.move(1, 1))
    }
}
