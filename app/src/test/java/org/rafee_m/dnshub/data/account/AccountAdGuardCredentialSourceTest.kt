package org.rafee_m.dnshub.data.account

import java.util.Base64
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** The account store seen by the AdGuard credential interceptor and token authenticator (plan Slice 3). */
class AccountAdGuardCredentialSourceTest {
    private val a = AccountId("id-1")
    private val b = AccountId("id-2")
    private val oauth = AdGuardCredential.OAuth("access-1", "refresh-1", expiresAtMillis = 1_000L)

    private suspend fun AccountRepository.addAdGuard(email: String, credential: AdGuardCredential) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = false, target = null)
    }

    @Test
    fun `returns the stored AdGuard credential`() = runTest {
        val accounts = repository().apply { addAdGuard("family@example.com", oauth) }

        assertEquals(oauth, AccountAdGuardCredentialSource(accounts).credential(a))
    }

    @Test
    fun `a NextDNS account has no AdGuard credential`() = runTest {
        val accounts = repository().apply {
            saveSignIn(DnsService.NEXTDNS, "n@example.com", nextDnsKey("k"), activate = true, target = null)
        }

        assertNull(AccountAdGuardCredentialSource(accounts).credential(a))
    }

    @Test
    fun `the X-Account-Id comes from the stored entry and is null for the login's own account`() = runTest {
        val storage = FakeStorage()
        val cipher = FakeCipher()
        seed(storage, cipher, adGuardEntry("team", adGuardAccountId = 42L))
        val accounts = repository(storage, cipher).apply { addAdGuard("own@example.com", oauth) }
        val source = AccountAdGuardCredentialSource(accounts)

        assertEquals(42L, source.adGuardAccountId(AccountId("team")))
        assertNull(source.adGuardAccountId(a))
    }

    @Test
    fun `a refreshed token pair is still there after a restart`() = runTest {
        val storage = FakeStorage()
        val accounts = repository(storage).apply { addAdGuard("family@example.com", oauth) }
        val refreshed = AdGuardCredential.OAuth("access-2", "refresh-1", expiresAtMillis = 2_000L)

        AccountAdGuardCredentialSource(accounts).replaceToken(a, refreshed)

        assertEquals(refreshed, AccountAdGuardCredentialSource(repository(storage)).credential(a))
    }

    @Test
    fun `replacing the token of a NextDNS account changes nothing`() = runTest {
        val accounts = repository().apply {
            saveSignIn(DnsService.NEXTDNS, "n@example.com", nextDnsKey("k"), activate = true, target = null)
        }

        AccountAdGuardCredentialSource(accounts).replaceToken(a, oauth)

        assertEquals("k", accounts.nextDnsKey(a))
    }

    @Test
    fun `expiring signs out only that account`() = runTest {
        val accounts = repository().apply {
            addAdGuard("one@example.com", oauth)
            addAdGuard("two@example.com", AdGuardCredential.ApiKey("key-2"))
        }

        AccountAdGuardCredentialSource(accounts).expire(a)

        assertFalse(accounts.accounts.value.first { it.id == a }.signedIn)
        assertTrue(accounts.accounts.value.first { it.id == b }.signedIn)
    }

    private fun adGuardEntry(id: String, adGuardAccountId: Long) = StoredAccount(
        id = AccountId(id),
        service = DnsService.ADGUARD,
        email = "team@example.com",
        profileId = null,
        profileName = null,
        adGuardAccountId = adGuardAccountId,
        credential = AccountCredential.AdGuard(oauth),
    )

    /** Writes [account] the way the repository stores entries, as if an earlier version had saved it. */
    private fun seed(storage: FakeStorage, cipher: FakeCipher, account: StoredAccount) {
        val plain = AccountEntryCodec.encode(account).toByteArray(Charsets.UTF_8)
        val sealed = cipher.encrypt(plain, account.id.value.toByteArray(Charsets.UTF_8))
        storage.values["entry.${account.id.value}"] = Base64.getEncoder().encodeToString(sealed)
        storage.values["order"] = listOfNotNull(storage.values["order"], account.id.value).joinToString(",")
    }
}
