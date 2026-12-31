package org.rafee_m.dnshub.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The highest the tab bar has been so far. */
internal class TabBarRoom {
    private var highest = 0.dp

    fun atLeast(now: Dp): Dp = maxOf(highest, now).also { highest = it }
}

/**
 * The padding a `Scaffold` keeps for the tab bar, but without letting go of it while the bar is hidden.
 *
 * The bar slides away while a list is scrolled down, and the padding behind the list's last row went with it, all at once: a fast
 * swipe is at the end before the bar is gone, and the whole list then fell down by the bar's height within one frame. With the room
 * always there, nothing has to move, neither when the bar goes nor when it comes back over the last row.
 */
@Composable
internal fun steadyTabPadding(now: PaddingValues): PaddingValues {
    // Not a Compose state on purpose: it is only written while the padding is worked out, and must not ask for another round.
    // Turning the phone or another font size makes a new activity, and with it a new measurement.
    val room = remember { TabBarRoom() }
    return PaddingValues(top = now.calculateTopPadding(), bottom = room.atLeast(now.calculateBottomPadding()))
}
