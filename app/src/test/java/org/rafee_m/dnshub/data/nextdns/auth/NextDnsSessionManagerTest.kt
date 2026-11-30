package org.rafee_m.dnshub.data.nextdns.auth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.nextDnsKey
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** The NextDNS session seen through the account store (per-account expiry, CLAUDE.md §11; roadmap Task 2.2). */
class NextDnsSessionManagerTest {
    private val a = AccountId("id-1")
    private val b = AccountId("id-2")

    private suspend fun AccountRepository.signIn(email: String, key: String, activate: Boolean = true) {
        saveSignIn(DnsService.NEXTDNS, email, nextDnsKey(key), activate, target = null)
    }

    @Test
    fun `a 401 with the current key expires the active account and asks to sign in again`() = runTest {
        val accounts = repository().apply { signIn("alice@example.com", "key-a") }
        val manager = NextDnsSessionManager(accounts)

        manager.unauthorized(a, "key-a")

        assertEquals(NextDnsManagementSession.Expired, manager.state.value)
        assertTrue(manager.reauthenticationRequested.value)
    }

    @Test
    fun `repeated 401s for one key ask to sign in again only once`() = runTest {
        val accounts = repository().apply { signIn("alice@example.com", "key-a") }
        val manager = NextDnsSessionManager(accounts)
        manager.unauthorized(a, "key-a")
        manager.dismissReauthenticationRequest()

        manager.unauthorized(a, "key-a")

        assertFalse(manager.reauthenticationRequested.value)
    }

    @Test
    fun `a 401 for an old key does not expire the current key`() = runTest {
        val accounts = repository().apply {
            signIn("alice@example.com", "old-key")
            signIn("alice@example.com", "new-key")
        }
        val manager = NextDnsSessionManager(accounts)

        manager.unauthorized(a, "old-key")

        assertEquals("new-key", accounts.nextDnsKey(a))
        assertEquals(NextDnsManagementSession.Active, manager.state.value)
        assertFalse(manager.reauthenticationRequested.value)
    }

    @Test
    fun `expiring an inactive account keeps the active session and asks nothing`() = runTest {
        val accounts = repository().apply {
            signIn("alice@example.com", "key-a")
            signIn("bob@example.com", "key-b", activate = false)
        }
        val manager = NextDnsSessionManager(accounts)

        manager.unauthorized(b, "key-b")

        assertFalse(accounts.accounts.value.first { it.id == b }.signedIn)
        assertEquals(NextDnsManagementSession.Active, manager.state.value)
        assertFalse(manager.reauthenticationRequested.value)
    }

    @Test
    fun `feature access is refused and sign-in requested while the active account is signed out`() = runTest {
        val accounts = repository().apply { signIn("alice@example.com", "key-a") }
        val manager = NextDnsSessionManager(accounts)
        manager.unauthorized(a, "key-a")
        manager.dismissReauthenticationRequest()

        assertFalse(manager.requestFeatureAccess())
        assertTrue(manager.reauthenticationRequested.value)
    }
}
