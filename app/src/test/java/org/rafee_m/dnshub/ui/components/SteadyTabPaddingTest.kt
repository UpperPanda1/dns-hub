package org.rafee_m.dnshub.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class SteadyTabPaddingTest {

    @Test
    fun `the room for the tab bar stays when the bar goes`() {
        val room = TabBarRoom()

        assertEquals(100.dp, room.atLeast(100.dp))
        assertEquals("hidden", 100.dp, room.atLeast(0.dp))
        assertEquals("back", 100.dp, room.atLeast(100.dp))
    }

    @Test
    fun `the room grows with a bar that appears later or gets higher`() {
        val room = TabBarRoom()

        assertEquals("the app opened on a page without the bar", 0.dp, room.atLeast(0.dp))
        assertEquals(100.dp, room.atLeast(100.dp))
        assertEquals(124.dp, room.atLeast(124.dp))
    }
}
