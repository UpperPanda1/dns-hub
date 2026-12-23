package org.rafee_m.dnshub.viewmodel.nextdns

import java.io.IOException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.nextDnsKey
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.nextdns.api.NextDnsProfile
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** Creating and removing a NextDNS profile while the user switches accounts (Slice 7c, Task 2). */
class ProfileListActionsTest {
    private val a = AccountId("id-1")
    private val b = AccountId("id-2")
    private val home = NextDnsProfile(id = "home", name = "Home")
    private val kids = NextDnsProfile(id = "kids", name = "Kids")
    private val work = NextDnsProfile(id = "work", name = "Work")
    private val offline = ApiResult.NetworkFailure(IOException("offline"))

    /** Answers per account; [duringProfiles]/[duringCreate] run while the call is "on the way". */
    private inner class FakeCalls : ProfileListCalls {
        val lists = mutableMapOf<AccountId, ApiResult<List<NextDnsProfile>>>(
            a to ApiResult.Success(listOf(home, kids), 200),
            b to ApiResult.Success(listOf(work), 200),
        )
        var createResult: ApiResult<NextDnsProfile> = ApiResult.Success(kids, 200)
        val created = mutableListOf<Pair<AccountId, String>>()
        var duringCreate: suspend () -> Unit = {}
        var duringProfiles: suspend () -> Unit = {}

        override suspend fun profiles(account: AccountId): ApiResult<List<NextDnsProfile>> {
            duringProfiles()
            return lists.getValue(account)
        }

        override suspend fun create(account: AccountId, name: String): ApiResult<NextDnsProfile> {
            created += account to name
            duringCreate()
            return createResult
        }
    }

    private class FakePhone(var usesNextDns: Boolean = false, var saved: String? = null) : NextDnsPhoneProfile {
        val moves = mutableListOf<String>()

        override fun usesNextDns(): Boolean = usesNextDns
        override fun savedProfileId(): String? = saved
        override suspend fun moveTo(profileId: String?) {
            moves += "phone:$profileId"
        }

        override fun saveOnly(profileId: String?) {
            moves += "saved:$profileId"
        }
    }

    private val calls = FakeCalls()
    private val phone = FakePhone()

    /** Accounts A (active, configures "home") and B (configures "work"). */
    private suspend fun TestScope.accounts(): AccountRepository =
        repository(ioDispatcher = StandardTestDispatcher(testScheduler)).apply {
            saveSignIn(DnsService.NEXTDNS, "alice@example.com", nextDnsKey("key-a"), activate = true, target = null)
            saveSignIn(DnsService.NEXTDNS, "bob@example.com", nextDnsKey("key-b"), activate = false, target = null)
            setProfile(a, "home", "Home")
            setProfile(b, "work", "Work")
        }

    private fun AccountRepository.profileOf(id: AccountId) = accounts.value.first { it.id == id }.profileId

    @Test
    fun `creating a profile returns the account's new list`() = runTest {
        val change = ProfileListActions(accounts(), calls, phone).create("Kids")

        assertEquals(listOf(a to "Kids"), calls.created)
        assertEquals(ProfileListChange(profiles = listOf(home, kids), error = null), change)
    }

    @Test
    fun `a failed create or reload returns the error and no list`() = runTest {
        val accounts = accounts()
        calls.createResult = offline
        val failedCreate = ProfileListActions(accounts, calls, phone).create("Kids")
        assertNull(failedCreate?.profiles)
        assertSame(offline, failedCreate?.error)

        calls.createResult = ApiResult.Success(kids, 200)
        calls.lists[a] = offline
        assertSame(offline, ProfileListActions(accounts, calls, phone).create("Kids")?.error)
    }

    @Test
    fun `switching accounts while a profile is created shows nothing on the new account`() = runTest {
        val accounts = accounts()
        calls.duringCreate = { accounts.activate(b) }

        assertNull(ProfileListActions(accounts, calls, phone).create("Kids"))
    }

    @Test
    fun `switching accounts while the new list loads shows nothing on the new account`() = runTest {
        val accounts = accounts()
        calls.duringProfiles = { accounts.activate(b) }

        assertNull(ProfileListActions(accounts, calls, phone).create("Kids"))
    }

    @Test
    fun `removing the configured profile moves the account to the first remaining one`() = runTest {
        val accounts = accounts()

        val change = ProfileListActions(accounts, calls, phone).removed("home", shown = listOf(home, kids))

        assertEquals(ProfileListChange(profiles = listOf(kids), error = null), change)
        assertEquals("kids", accounts.profileOf(a))
        assertTrue(phone.moves.isEmpty())
    }

    @Test
    fun `switching accounts while a profile is removed changes only the account it belonged to`() = runTest {
        val accounts = accounts()
        calls.duringProfiles = { accounts.activate(b) }

        val change = ProfileListActions(accounts, calls, phone).removed("home", shown = listOf(home, kids))

        assertNull("nothing to show: another account is on screen", change)
        assertEquals("kids", accounts.profileOf(a))
        assertEquals("work", accounts.profileOf(b))
    }

    @Test
    fun `the phone leaves a removed profile even when the user switched accounts meanwhile`() = runTest {
        val accounts = accounts()
        phone.usesNextDns = true
        phone.saved = "home"
        calls.duringProfiles = { accounts.activate(b) }

        ProfileListActions(accounts, calls, phone).removed("home", shown = listOf(home, kids))

        assertEquals(listOf("phone:kids"), phone.moves)
    }

    @Test
    fun `removing the last profile clears the phone and only this account's choice`() = runTest {
        val accounts = accounts()
        phone.usesNextDns = true
        phone.saved = "home"
        calls.lists[a] = ApiResult.Success(emptyList(), 200)
        calls.duringProfiles = { accounts.activate(b) }

        ProfileListActions(accounts, calls, phone).removed("home", shown = listOf(home))

        assertEquals(listOf("phone:null"), phone.moves)
        assertNull(accounts.profileOf(a))
        assertEquals("work", accounts.profileOf(b))
    }

    @Test
    fun `a saved hostname of a removed profile moves without touching a phone on another provider`() = runTest {
        phone.saved = "home"

        ProfileListActions(accounts(), calls, phone).removed("home", shown = listOf(home, kids))

        assertEquals(listOf("saved:kids"), phone.moves)
    }

    @Test
    fun `offline after a removal the shown list is used and the error is kept`() = runTest {
        calls.lists[a] = offline

        val change = ProfileListActions(accounts(), calls, phone).removed("home", shown = listOf(home, kids))

        assertEquals(listOf(kids), change?.profiles)
        assertSame(offline, change?.error)
    }

    @Test
    fun `without an active NextDNS account nothing is sent`() = runTest {
        val accounts = repository(ioDispatcher = StandardTestDispatcher(testScheduler))

        assertNull(ProfileListActions(accounts, calls, phone).create("Kids"))
        assertTrue(calls.created.isEmpty())
    }
}
