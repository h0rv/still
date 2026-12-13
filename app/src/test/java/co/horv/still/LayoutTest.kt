package co.horv.still

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutTest {
    @Test fun pinsStayAbovePlayer() {
        val pinned = defaults.toggleApp("a").toggleApp("b")
        assertEquals(listOf(CLOCK, DATE, GAP, "a", "b", PLAYER), pinned)
        assertEquals(defaults, pinned.toggleApp("a").toggleApp("b"))
    }

    @Test fun spacesCanBeRepeatedMovedRemovedAndRestored() {
        val config = Config().addSpace().addSpace()
        val gaps = config.order.filter { it.isSpace() }
        assertEquals(3, gaps.distinct().size)
        val shifted = config.copy(order = config.order.move(2, 3), clockFormat = ClockFormat.Twelve)
        assertEquals(shifted, Config.decode(shifted.encode()))
        val none = gaps.fold(shifted) { state, id -> state.removeRow(id) }
        assertEquals(none, Config.decode(none.encode()))
        val pinned = none.addSource(DeviceStat.BATTERY.source())
        assertEquals(1, pinned.sources.size)
        assertEquals(1, pinned.addSpace().order.count { it.isSpace() })
        assertEquals(shifted, shifted.removeRow(GAP).restoreRow(shifted, GAP))
    }

    @Test fun removingAndUndoingDoesNotUndoOtherEdits() {
        val before = Config().addSource(DeviceStat.BATTERY.source())
        val id = before.sources.keys.single()
        val after = before.removeRow(id).copy(lowercase = true).restoreRow(before, id)
        assertEquals(before.copy(lowercase = true), after)
        assertEquals(before, before.removeRow(CLOCK))
    }

    @Test fun existingScreenRowsCollapseAtTheVisiblePosition() {
        val before = Config().addSource(DeviceStat.TODAY.source()).addSource(DeviceStat.WEEK.source())
        val (daily, weekly) = before.sources.keys.toList()
        val after = before.copy(hidden = setOf(daily)).combineScreenTime()
        assertEquals(mapOf(weekly to DeviceStat.SCREEN_TIME.source()), after.sources)
        assertEquals(before.order - daily, after.order)
        assertEquals(emptySet<String>(), after.hidden)
        assertEquals(after, after.combineScreenTime())
    }

    @Test fun movePreservesOtherRowsAndStopsAtEdges() {
        assertEquals(defaults, defaults.move(0, -1))
        assertEquals(defaults, defaults.move(3, 1))
        assertEquals(listOf(CLOCK, GAP, DATE, PLAYER), defaults.move(1, 1))
    }
}
