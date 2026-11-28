package org.rafee_m.dnshub.data.account

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.nextdns.auth.NextDnsManagementSession
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

class AccountRepositoryTest {

    private val a = AccountId("id-1")
    private val b = AccountId("id-2")

    private suspend fun AccountRepository.signIn(
        email: String?,
        key: String,
        activate: Boolean = true,
        target: AccountId? = null,
    ): SaveSignInResult = saveSignIn(DnsService.NEXTDNS, email, nextDnsKey(key), activate, target)

    @Test
    fun `a saved account is read back by a new repository on the same storage`() = runTest {
        val storage = FakeStorage()
        val first = repository(storage)
        first.signIn("alice@example.com", "key-a")
        first.signIn("bob@example.com", "key-b", activate = false)
        first.setProfile(a, "abc123", "Home")

        val reloaded = repository(storage)

        assertEquals(first.accounts.value, reloaded.accounts.value)
        assertEquals(a, reloaded.activeId())
        assertEquals("key-b", reloaded.nextDnsKey(b))
    }

    @Test
    fun `stored data never contains the e-mail or the key in plain text`() = runTest {
        val storage = FakeStorage()
        repository(storage).signIn("alice@example.com", "secret-key")

        storage.values.values.forEach { value ->
            assertFalse(value, "alice" in value)
            assertFalse(value, "secret-key" in value)
        }
    }

    @Test
    fun `an entry copied under another account id no longer decrypts`() = runTest {
        val storage = FakeStorage()
        val repository = repository(storage)
        repository.signIn("alice@example.com", "key-a")
        repository.signIn("bob@example.com", "key-b")
        storage.values["entry.id-2"] = storage.values.getValue("entry.id-1")

        val reloaded = repository(storage)

        assertEquals(listOf(a), reloaded.accounts.value.map { it.id })
    }

    @Test
    fun `an entry that can't be decrypted is skipped and the others load`() = runTest {
        val storage = FakeStorage()
        val repository = repository(storage)
        repository.signIn("alice@example.com", "key-a")
        repository.signIn("bob@example.com", "key-b")
        storage.values["entry.id-1"] = "not base64 !"

        val reloaded = repository(storage)

        assertEquals(listOf(b), reloaded.accounts.value.map { it.id })
        assertEquals(b, reloaded.activeId())
    }

    @Test
    fun `nothing loads and nothing crashes when the cipher fails`() = runTest {
        val storage = FakeStorage()
        repository(storage).signIn("alice@example.com", "key-a")

        val reloaded = repository(storage, cipher = FakeCipher().apply { failAll = true })

        assertTrue(reloaded.accounts.value.isEmpty())
        assertEquals(NextDnsManagementSession.SignedOut, reloaded.session)
    }

    @Test
    fun `the first account becomes active even when activation was not asked for`() = runTest {
        val repository = repository()

        repository.signIn("alice@example.com", "key-a", activate = false)

        assertEquals(a, repository.activeId())
        assertEquals(NextDnsManagementSession.Active, repository.session)
    }

    @Test
    fun `an added account stays inactive until it is activated`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "key-a")

        repository.signIn("bob@example.com", "key-b", activate = false)

        assertEquals(a, repository.activeId())
        assertTrue(repository.activate(b))
        assertEquals(b, repository.active.value?.id)
    }

    @Test
    fun `activating an unknown account changes nothing`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "key-a")

        assertFalse(repository.activate(AccountId("missing")))
        assertEquals(a, repository.activeId())
    }

    @Test
    fun `signing in again with a known e-mail replaces the key without a second account`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "old-key")

        val result = repository.signIn("ALICE@example.com", "new-key")

        assertEquals(SaveSignInResult.Saved(a), result)
        assertEquals(1, repository.accounts.value.size)
        assertEquals("new-key", repository.nextDnsKey(a))
    }

    @Test
    fun `signing in again keeps the remembered profile`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "old-key")
        repository.setProfile(a, "abc123", "Home")

        repository.signIn("alice@example.com", "new-key")

        assertEquals("abc123", repository.active.value?.profileId)
    }

    @Test
    fun `signing out of the active account removes it and activates the first remaining one`() = runTest {
        val storage = FakeStorage()
        val repository = repository(storage)
        repository.signIn("alice@example.com", "key-a")
        repository.signIn("bob@example.com", "key-b", activate = false)

        repository.signOut(a)

        assertEquals(listOf(b), repository.accounts.value.map { it.id })
        assertEquals(b, repository.activeId())
        assertNull(storage.values["entry.id-1"])
    }

    @Test
    fun `signing out of the last account leaves the session signed out`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "key-a")

        repository.signOut(a)

        assertNull(repository.activeId())
        assertEquals(NextDnsManagementSession.SignedOut, repository.session)
    }

    @Test
    fun `expiring with the current key signs the account out but keeps it listed`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "key-a")

        assertTrue(repository.expireBlocking(a, nextDnsKey("key-a")))

        assertNull(repository.nextDnsKey(a))
        assertFalse(repository.accounts.value.single().signedIn)
        assertEquals(NextDnsManagementSession.Expired, repository.session)
    }

    @Test
    fun `expiring with an old key keeps the current key`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "old-key")
        repository.signIn("alice@example.com", "new-key")

        assertFalse(repository.expireBlocking(a, nextDnsKey("old-key")))

        assertEquals("new-key", repository.nextDnsKey(a))
    }

    @Test
    fun `a 21st account is refused and nothing is stored`() = runTest {
        val repository = repository()
        repeat(20) { repository.signIn("user$it@example.com", "key-$it", activate = false) }

        val result = repository.signIn("one-more@example.com", "key-x")

        assertEquals(SaveSignInResult.LimitReached, result)
        assertEquals(20, repository.accounts.value.size)
    }

    @Test
    fun `a failed write reports StorageFailed and changes nothing`() = runTest {
        val storage = FakeStorage()
        val repository = repository(storage)
        repository.signIn("alice@example.com", "key-a")
        storage.failWrites = true

        val result = repository.signIn("bob@example.com", "key-b")

        assertEquals(SaveSignInResult.StorageFailed, result)
        assertEquals(listOf(a), repository.accounts.value.map { it.id })
    }

    @Test
    fun `the legacy key becomes the active account and the legacy store is cleared`() {
        val legacy = FakeLegacy(LegacyNextDnsCredential("legacy-key", "alice@example.com", profileId = "abc123"))

        val repository = repository(legacy = legacy)

        val account = repository.active.value
        assertEquals("alice@example.com", account?.email)
        assertEquals("abc123", account?.profileId)
        assertEquals("legacy-key", account?.let { repository.nextDnsKey(it.id) })
        assertEquals(1, legacy.cleared)
    }

    @Test
    fun `the legacy key is migrated only once even if the legacy store was not cleared`() {
        val storage = FakeStorage()
        val credential = LegacyNextDnsCredential("legacy-key", "alice@example.com", profileId = null)
        repository(storage, legacy = FakeLegacy(credential))

        val again = repository(storage, legacy = FakeLegacy(credential))

        assertEquals(1, again.accounts.value.size)
    }

    @Test
    fun `a legacy e-mail without an at sign is treated as no e-mail`() {
        val legacy = FakeLegacy(LegacyNextDnsCredential("legacy-key", "API Key Account", profileId = null))

        val repository = repository(legacy = legacy)

        assertNull(repository.active.value?.email)
    }

    @Test
    fun `the legacy store is kept when the migrated account can't be written`() {
        val legacy = FakeLegacy(LegacyNextDnsCredential("legacy-key", "alice@example.com", profileId = null))

        repository(FakeStorage().apply { failWrites = true }, legacy = legacy)

        assertEquals(0, legacy.cleared)
    }

    @Test
    fun `the admission check before sign-in sees the stored accounts`() = runTest {
        val repository = repository()
        repeat(20) { repository.signIn("user$it@example.com", "key-$it", activate = false) }

        assertEquals(
            AccountAdmission.LimitReached,
            repository.admission(DnsService.NEXTDNS, "new@example.com", credential = null, target = null),
        )
        assertEquals(
            AccountAdmission.Existing(AccountId("id-4")),
            repository.admission(DnsService.NEXTDNS, "user3@example.com", credential = null, target = null),
        )
    }
}
