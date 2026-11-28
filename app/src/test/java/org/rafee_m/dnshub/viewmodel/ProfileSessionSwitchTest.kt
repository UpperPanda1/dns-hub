package org.rafee_m.dnshub.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile

class ProfileSessionSwitchTest {
    private val old = ProfileSessionState(
        loading = false,
        profiles = listOf(NextDnsProfile(id = "old", name = "Old")),
        selectedProfileId = "old",
        selected = NextDnsProfile(id = "old", name = "Old"),
        logsRevision = 4,
    )

    @Test
    fun `after switching accounts nothing of the old account's profiles is left`() {
        val next = profileSessionAfterAccountSwitch(old, selectedProfileId = "new")

        assertTrue(next.profiles.isEmpty())
        assertNull(next.selected)
        assertEquals("new", next.selectedProfileId)
    }

    @Test
    fun `a switched-to account doesn't claim to be loading before its load starts`() {
        // A signed-out account never starts a load; "loading" would spin forever.
        assertFalse(profileSessionAfterAccountSwitch(old, selectedProfileId = null).loading)
    }

    @Test
    fun `switching accounts makes the logs reload`() {
        assertEquals(5, profileSessionAfterAccountSwitch(old, selectedProfileId = "new").logsRevision)
    }
}
