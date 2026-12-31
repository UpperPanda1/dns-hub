package org.rafee_m.dnshub.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RowDragTest {

    private val slots = listOf(RowSlot("a", 0, 100), RowSlot("b", 100, 200), RowSlot("c", 300, 100))

    @Test
    fun `a row takes the place of another once its middle has passed the other's middle`() {
        assertNull("not yet", dropTarget("a", middle = 199f, slots))
        assertEquals("b", dropTarget("a", middle = 201f, slots))
        assertEquals("two at once", "c", dropTarget("a", middle = 351f, slots))
        assertNull(dropTarget("c", middle = 201f, slots))
        assertEquals("b", dropTarget("c", middle = 199f, slots))
        assertEquals("a", dropTarget("c", middle = 49f, slots))
    }

    @Test
    fun `rows of different heights don't swap back and forth under a finger that rests`() {
        val middle = 201f
        assertEquals("b", dropTarget("a", middle, slots))

        // What the list looks like after that swap.
        val swapped = listOf(RowSlot("b", 0, 200), RowSlot("a", 200, 100), RowSlot("c", 300, 100))

        assertNull(dropTarget("a", middle, swapped))
    }

    @Test
    fun `a row that isn't on screen has no target`() {
        assertNull(dropTarget("x", middle = 150f, slots))
    }

    @Test
    fun `near an end the list scrolls, the nearer the faster, and never in the middle`() {
        fun scroll(top: Float) = edgeScroll(top, bottom = top + 100, start = 0, end = 1000, zone = 80f, fastest = 20f)

        assertEquals(0f, scroll(400f), 0f)
        assertEquals("half way in", -10f, scroll(40f), 0.01f)
        assertEquals("not faster than the limit", -20f, scroll(-300f), 0.01f)
        assertEquals(10f, scroll(860f), 0.01f)
        assertTrue(scroll(890f) > scroll(860f))
    }
}
