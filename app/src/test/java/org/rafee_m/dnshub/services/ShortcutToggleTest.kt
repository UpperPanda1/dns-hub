package org.rafee_m.dnshub.services

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The launcher shortcut "Enable/Disable blocker" toggles Private DNS through [ShortcutToggleActivity], a
 * non-exported activity, so no other app can trigger it (roadmap Task 2.1, AdGuard plan §0.7 C10).
 */
class ShortcutToggleTest {

    @Test
    fun `toggles once for our action on a fresh start`() {
        assertTrue(shouldToggleFromShortcut(ShortcutToggleActivity.ACTION_TOGGLE, restoredFromState = false))
    }

    @Test
    fun `ignores the action after recreation`() {
        // Android re-delivers the same Intent when an activity is recreated (rotation, process death): it must not
        // toggle a second time.
        assertFalse(shouldToggleFromShortcut(ShortcutToggleActivity.ACTION_TOGGLE, restoredFromState = true))
    }

    @Test
    fun `ignores other actions`() {
        assertFalse(shouldToggleFromShortcut("android.intent.action.MAIN", restoredFromState = false))
        assertFalse(shouldToggleFromShortcut(null, restoredFromState = false))
        // ADNS's old action on the exported MainActivity is not honoured by the new activity either.
        assertFalse(shouldToggleFromShortcut("org.rafee_m.dnshub.TOGGLE_ACTION", restoredFromState = false))
    }
}
