package org.rafee_m.dnshub.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The update check is the app's only request to a host that isn't a DNS service (CLAUDE.md §7), so two rules are
 * pinned here: it asks **this** repository, and the `foss` flavor never asks at all.
 */
class UpdateCheckTest {

    @Test
    fun `update check asks our repository`() {
        assertEquals("https://api.github.com/repos/UpperPanda1/dns-hub/releases", RELEASES_API_URL)
        assertEquals("https://github.com/UpperPanda1/dns-hub/releases", RELEASES_PAGE_URL)
    }

    @Test
    fun `foss builds never check for updates`() {
        assertFalse(shouldCheckForUpdates(isFoss = true))
        assertTrue(shouldCheckForUpdates(isFoss = false))
    }
}
