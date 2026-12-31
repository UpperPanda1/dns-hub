package org.rafee_m.dnshub.data.account

import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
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
    fun `accounts that can't be decrypted now are back once they can, after a sign-in in between`() = runTest {
        val storage = FakeStorage()
        repository(storage).apply {
            signIn("alice@example.com", "key-a")
            signIn("bob@example.com", "key-b")
        }
        val cipher = FakeCipher().apply { failAll = true }
        val broken = repository(storage, cipher, newId = { "id-3" })
        assertTrue(broken.accounts.value.isEmpty())
        cipher.failAll = false // the Keystore answers again, in the same app run

        broken.signIn("carol@example.com", "key-c")

        assertEquals("listed again at once", listOf(a, b, AccountId("id-3")), broken.accounts.value.map { it.id })
        val reloaded = repository(storage)
        assertEquals(listOf(a, b, AccountId("id-3")), reloaded.accounts.value.map { it.id })
        assertEquals("key-b", reloaded.nextDnsKey(b))
    }

    @Test
    fun `an unreadable account keeps its place through every kind of change`() = runTest {
        val storage = FakeStorage()
        repository(storage).apply {
            signIn("alice@example.com", "key-a")
            signIn("bob@example.com", "key-b")
            signIn("carol@example.com", "key-c")
        }
        val bobsEntry = storage.values.getValue("entry.id-2")
        storage.values["entry.id-2"] = storage.values.getValue("entry.id-1") // wrong account: refuses to decrypt
        val repository = repository(storage)

        repository.activate(a)
        repository.setProfile(a, "abc123", "Home")
        repository.signOut(AccountId("id-3"))

        storage.values["entry.id-2"] = bobsEntry
        assertEquals(listOf(a, b), repository(storage).accounts.value.map { it.id })
    }

    @Test
    fun `signing in again to an account that was unreadable at start replaces it and never doubles it`() = runTest {
        val storage = FakeStorage()
        repository(storage).apply {
            signIn("alice@example.com", "key-a")
            setProfile(a, "abc123", "Home")
        }
        val cipher = FakeCipher().apply { failAll = true }
        val broken = repository(storage, cipher, newId = { "id-3" })
        cipher.failAll = false

        broken.signIn("alice@example.com", "new-key")
        assertEquals(listOf(a), broken.accounts.value.map { it.id })
        assertEquals("new-key", broken.nextDnsKey(a))
        assertEquals("abc123", broken.active.value?.profileId)

        broken.signOut(a)
        assertTrue("signed out stays signed out", repository(storage).accounts.value.isEmpty())
    }

    @Test
    fun `an id without an entry is dropped by the next change`() = runTest {
        val storage = FakeStorage()
        repository(storage).apply {
            signIn("alice@example.com", "key-a")
            signIn("bob@example.com", "key-b")
        }
        storage.values.remove("entry.id-1")

        repository(storage).setProfile(b, "abc123", "Home")

        assertEquals("id-2", storage.values["order"])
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

        assertEquals(SaveSignInResult.Saved(a, replaced = nextDnsKey("old-key")), result)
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

    @Test
    fun `only a password sign-in to AdGuard has the website's calls`() = runTest {
        // AdGuard refuses an API key on its website's own paths [live 2026-12-01].
        suspend fun flag(service: DnsService, credential: AccountCredential): Boolean =
            repository().apply { saveSignIn(service, "a@example.com", credential, activate = true, target = null) }
                .let { requireNotNull(it.active.value).hasAdGuardWebApi }

        val password = AccountCredential.AdGuard(AdGuardCredential.OAuth("t", "r", 1L))
        assertTrue(flag(DnsService.ADGUARD, password))
        assertFalse(flag(DnsService.ADGUARD, AccountCredential.AdGuard(AdGuardCredential.ApiKey("k"))))
        assertFalse(flag(DnsService.NEXTDNS, nextDnsKey("k")))

        val accounts = repository().apply { saveSignIn(DnsService.ADGUARD, "a@example.com", password, activate = true, target = null) }
        accounts.expireBlocking(requireNotNull(accounts.active.value).id, password)
        assertFalse("signed out", requireNotNull(accounts.active.value).hasAdGuardWebApi)
    }

    @Test
    fun `a profile is replaced only while it is still the expected one`() = runTest {
        val repository = repository()
        repository.signIn("alice@example.com", "key-a")
        repository.setProfile(a, "kids", "Kids")

        assertFalse(repository.replaceProfile(a, "other", "Kids", "main", "Default"))
        assertFalse(repository.replaceProfile(a, "kids", "Old name", "main", "Default"))
        assertFalse(repository.replaceProfile(b, "kids", "Kids", "main", "Default"))
        assertEquals("kids", repository.active.value?.profileId)

        assertTrue(repository.replaceProfile(a, "kids", "Kids", "main", "Default"))
        assertEquals("main", repository.active.value?.profileId)
        assertEquals("Default", repository.active.value?.profileName)
    }

    private val c = AccountId("id-3")

    private suspend fun three(storage: FakeStorage) = repository(storage).apply {
        signIn("alice@example.com", "key-a")
        signIn("bob@example.com", "key-b", activate = false)
        signIn("carol@example.com", "key-c", activate = false)
    }

    @Test
    fun `a new order is kept over a restart, and the active account and the keys stay`() = runTest {
        val storage = FakeStorage()
        val repository = three(storage)

        assertTrue(repository.reorder(listOf(c, a, b)))

        assertEquals(listOf(c, a, b), repository.accounts.value.map { it.id })
        val reloaded = repository(storage)
        assertEquals(listOf(c, a, b), reloaded.accounts.value.map { it.id })
        assertEquals(a, reloaded.activeId())
        assertEquals("key-c", reloaded.nextDnsKey(c))
    }

    @Test
    fun `an account added after a new order stands at the bottom`() = runTest {
        val repository = three(FakeStorage())
        repository.reorder(listOf(c, b, a))

        repository.signIn("aaron@example.com", "key-d")

        assertEquals(listOf(c, b, a, AccountId("id-4")), repository.accounts.value.map { it.id })
    }

    @Test
    fun `an order made before an account came or went loses nobody and brings nobody back`() = runTest {
        val repository = three(FakeStorage())

        repository.reorder(listOf(b, AccountId("gone"), a, b))

        assertEquals("carol wasn't in it: at the bottom", listOf(b, a, c), repository.accounts.value.map { it.id })
    }

    @Test
    fun `an account that can't be read right now keeps its place when the others are moved`() = runTest {
        val storage = FakeStorage()
        three(storage)
        val bobsEntry = storage.values.getValue("entry.id-2")
        storage.values["entry.id-2"] = storage.values.getValue("entry.id-1") // wrong account: refuses to decrypt
        val repository = repository(storage)

        repository.reorder(listOf(c, a))

        storage.values["entry.id-2"] = bobsEntry
        assertEquals(listOf(c, b, a), repository(storage).accounts.value.map { it.id })
    }

    @Test
    fun `when the order can't be written it stays as it was`() = runTest {
        val storage = FakeStorage()
        val repository = three(storage)
        storage.failWrites = true

        assertFalse(repository.reorder(listOf(c, b, a)))

        assertEquals(listOf(a, b, c), repository.accounts.value.map { it.id })
    }
}
