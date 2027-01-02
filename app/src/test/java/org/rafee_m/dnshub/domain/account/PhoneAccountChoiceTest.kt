package org.rafee_m.dnshub.domain.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the accounts, opened from Change Provider, lead on to the page with "Use on this phone". */
class PhoneAccountChoiceTest {

    private val nextDns = account("1", DnsService.NEXTDNS)
    private val adGuard = account("2", DnsService.ADGUARD)

    @Test
    fun `the chosen account leads on once it is the active one`() {
        val choice = PhoneAccountChoice.Chosen(adGuard.id)

        assertFalse("the one before is still active", choice.isMade(nextDns))
        assertTrue(choice.isMade(adGuard))
    }

    @Test
    fun `a signed-out account leads on only after its sign-in`() {
        val choice = PhoneAccountChoice.Chosen(adGuard.id)

        assertFalse(choice.isMade(adGuard.copy(signedIn = false)))
        assertTrue(choice.isMade(adGuard))
    }

    @Test
    fun `an added account leads on, one that was there before doesn't`() {
        val choice = PhoneAccountChoice.Adding(known = setOf(nextDns.id))

        assertFalse("the sign-in was closed, or another account was removed", choice.isMade(nextDns))
        assertTrue(choice.isMade(adGuard))
    }

    @Test
    fun `without an account there is nothing to lead to`() {
        assertFalse(PhoneAccountChoice.Chosen(nextDns.id).isMade(null))
        assertFalse(PhoneAccountChoice.Adding(known = emptySet()).isMade(null))
    }

    private fun account(id: String, service: DnsService) =
        Account(AccountId(id), service, "$id@example.com", "profile", "Home", signedIn = true)
}
