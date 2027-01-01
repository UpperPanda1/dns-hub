package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What may be said after a protection switch was changed (plan 2026-12-24-adguard-home-switches, Task 1). */
class AdGuardProtectionTest {

    /** Everything fine but what a test is about. */
    private fun adGuardServerProtection(
        accountOn: Boolean?,
        serverOn: Boolean?,
        filtersNothing: Boolean? = false,
        requestLimit: AdGuardRequestLimit? = AdGuardRequestLimit.Fine,
    ) = org.rafee_m.dnshub.domain.adguard.adGuardServerProtection(accountOn, serverOn, filtersNothing, requestLimit)

    @Test
    fun `a server that is on filters nothing once the month is used up`() {
        val usedUp = AdGuardRequestLimit.UsedUp
        assertEquals(AdGuardServerProtection.RequestsUsedUp, adGuardServerProtection(true, true, requestLimit = usedUp))
        assertEquals(AdGuardServerProtection.RequestsUsedUp, adGuardServerProtection(null, true, filtersNothing = true, requestLimit = usedUp))
        assertEquals("its switch is off all the same", AdGuardServerProtection.Off, adGuardServerProtection(true, false, requestLimit = usedUp))
        assertEquals(AdGuardServerProtection.AccountOff, adGuardServerProtection(false, true, requestLimit = usedUp))
        assertEquals("not known is no promise", AdGuardServerProtection.OnHere, adGuardServerProtection(true, true, requestLimit = null))
    }

    @Test
    fun `reading again wins over what the change was answered with`() {
        assertEquals("refused, but applied", false, protectionAfterChange(before = true, wanted = false, accepted = false, reread = false))
        assertEquals("accepted, but not applied", true, protectionAfterChange(before = true, wanted = false, accepted = true, reread = true))
        assertEquals("refused, but applied", true, protectionAfterChange(before = false, wanted = true, accepted = false, reread = true))
        assertEquals("accepted, but not applied", false, protectionAfterChange(before = false, wanted = true, accepted = true, reread = false))
    }

    @Test
    fun `without reading again off may be said, on never`() {
        assertEquals(false, protectionAfterChange(before = true, wanted = false, accepted = true, reread = null))
        assertNull("may have been applied", protectionAfterChange(before = true, wanted = false, accepted = false, reread = null))
        assertEquals("a 200 proves nothing: off stays off", false, protectionAfterChange(before = false, wanted = true, accepted = true, reread = null))
        assertEquals("nothing says that it changed", false, protectionAfterChange(before = false, wanted = true, accepted = false, reread = null))
        assertNull(protectionAfterChange(before = null, wanted = true, accepted = true, reread = null))
    }

    @Test
    fun `a server counts as protected only when the account is known to be on`() {
        assertEquals(AdGuardServerProtection.On, adGuardServerProtection(accountOn = true, serverOn = true))
        assertEquals("an API key can't see the account", AdGuardServerProtection.OnHere, adGuardServerProtection(accountOn = null, serverOn = true))
        assertEquals(AdGuardServerProtection.Off, adGuardServerProtection(accountOn = true, serverOn = false))
        assertEquals(AdGuardServerProtection.Off, adGuardServerProtection(accountOn = null, serverOn = false))
    }

    @Test
    fun `the account overrules its servers`() {
        assertEquals(AdGuardServerProtection.AccountOff, adGuardServerProtection(accountOn = false, serverOn = true))
        assertEquals("first the account must go on", AdGuardServerProtection.AccountOff, adGuardServerProtection(accountOn = false, serverOn = false))
    }

    @Test
    fun `nothing is said about a server whose switch isn't known`() {
        listOf(true, false, null).forEach { assertNull(adGuardServerProtection(accountOn = it, serverOn = null)) }
    }

    @Test
    fun `a server whose pages are all off isn't called protected`() {
        for (account in listOf(true, null)) {
            assertEquals(AdGuardServerProtection.NothingOn, adGuardServerProtection(account, serverOn = true, filtersNothing = true))
        }
        assertEquals(AdGuardServerProtection.Off, adGuardServerProtection(true, serverOn = false, filtersNothing = true))
        assertEquals(AdGuardServerProtection.AccountOff, adGuardServerProtection(false, serverOn = true, filtersNothing = true))
        assertNull(adGuardServerProtection(true, serverOn = null, filtersNothing = true))
    }

    @Test
    fun `a server that may filter nothing is on without a promise`() {
        assertEquals(AdGuardServerProtection.OnHere, adGuardServerProtection(accountOn = true, serverOn = true, filtersNothing = null))
        assertEquals(AdGuardServerProtection.Off, adGuardServerProtection(accountOn = true, serverOn = false, filtersNothing = null))
    }
}
