package org.rafee_m.dnshub.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where Back leads after a page sent the user to another one to change something (plan 2026-12-27-adguard-check-domain, Task 3). */
class SettingsDetourTest {

    private enum class Page { Main, Rules, Check, Blocklists, Manage, Security }

    private val detour = SettingsDetour(home = Page.Main)

    @Test
    fun `without a detour Back leads where it always does`() =
        assertEquals(Page.Main, detour.backFrom(Page.Blocklists, usual = Page.Main))

    @Test
    fun `Back from the page it led to leads back to the check`() {
        detour.start(from = Page.Check, to = Page.Blocklists)
        assertEquals(Page.Check, detour.backFrom(Page.Blocklists, usual = Page.Main))
    }

    @Test
    fun `a page further in goes back one step at a time`() {
        detour.start(from = Page.Check, to = Page.Blocklists)
        detour.arrived(Page.Manage)
        assertEquals(Page.Blocklists, detour.backFrom(Page.Manage, usual = Page.Blocklists))
        detour.arrived(Page.Blocklists)
        assertEquals(Page.Check, detour.backFrom(Page.Blocklists, usual = Page.Main))
    }

    @Test
    fun `it is over once the user is back or at the start`() {
        listOf(Page.Check, Page.Main).forEach { end ->
            detour.start(from = Page.Check, to = Page.Blocklists)
            detour.arrived(end)
            assertEquals(end.name, Page.Main, detour.backFrom(Page.Blocklists, usual = Page.Main))
        }
    }

    @Test
    fun `the same page opened anew from elsewhere is no detour any more`() {
        detour.start(from = Page.Check, to = Page.Blocklists)
        detour.opened(Page.Security)
        assertEquals("another page changes nothing", Page.Check, detour.backFrom(Page.Blocklists, usual = Page.Main))
        detour.opened(Page.Blocklists)
        assertEquals(Page.Main, detour.backFrom(Page.Blocklists, usual = Page.Main))
    }

    @Test
    fun `other pages don't take part in it`() {
        detour.start(from = Page.Check, to = Page.Blocklists)
        assertEquals(Page.Main, detour.backFrom(Page.Security, usual = Page.Main))
    }
}
