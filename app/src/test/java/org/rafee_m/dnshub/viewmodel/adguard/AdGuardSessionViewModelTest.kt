package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.nextDnsKey
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** When "AdGuard DNS session expired" is shown (Slice 7c, Task 4), on a real repository with fake storage. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardSessionViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val adGuard = AccountId("id-1")
    private val otherAdGuard = AccountId("id-2")
    private val nextDns = AccountId("id-3")
    private val key = AccountCredential.AdGuard(AdGuardCredential.ApiKey("ag-1"))
    private val otherKey = AccountCredential.AdGuard(AdGuardCredential.ApiKey("ag-2"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** The first AdGuard account is active. */
    private suspend fun accounts(): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(DnsService.ADGUARD, "one@example.com", key, activate = true, target = null)
        saveSignIn(DnsService.ADGUARD, "two@example.com", otherKey, activate = false, target = null)
        saveSignIn(DnsService.NEXTDNS, "three@example.com", nextDnsKey("k"), activate = false, target = null)
    }

    @Test
    fun `the active account's refused sign-in is announced once`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = AdGuardSessionViewModel(accounts)
        advanceUntilIdle()
        assertNull(vm.expired.value)

        accounts.expireBlocking(adGuard, key)
        advanceUntilIdle()
        assertEquals(adGuard, vm.expired.value)

        vm.dismiss()
        accounts.setProfile(adGuard, "s1", "Default") // any later change of the same signed-out account
        advanceUntilIdle()
        assertNull("not announced again", vm.expired.value)
    }

    @Test
    fun `switching to an account that is already signed out announces nothing`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = AdGuardSessionViewModel(accounts)
        accounts.expireBlocking(otherAdGuard, otherKey) // not the active one: its row says "Signed out"
        advanceUntilIdle()
        assertNull(vm.expired.value)

        accounts.activate(otherAdGuard) // Change Account opens the sign-in itself
        advanceUntilIdle()
        assertNull(vm.expired.value)
    }

    @Test
    fun `signing out by hand announces nothing`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = AdGuardSessionViewModel(accounts)
        advanceUntilIdle()

        accounts.signOut(adGuard)
        advanceUntilIdle()

        assertNull(vm.expired.value)
    }

    @Test
    fun `an expired NextDNS account is left to the NextDNS dialog`() = runTest(dispatcher) {
        val accounts = accounts().apply { activate(nextDns) }
        val vm = AdGuardSessionViewModel(accounts)
        advanceUntilIdle()

        accounts.expireBlocking(nextDns, nextDnsKey("k"))
        advanceUntilIdle()

        assertNull(vm.expired.value)
    }

    @Test
    fun `the notice goes away when the account signs in again or another one is chosen`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = AdGuardSessionViewModel(accounts)
        advanceUntilIdle()

        accounts.expireBlocking(adGuard, key)
        advanceUntilIdle()
        accounts.saveSignIn(DnsService.ADGUARD, "one@example.com", otherKey, activate = true, target = adGuard)
        advanceUntilIdle()
        assertNull(vm.expired.value)

        accounts.expireBlocking(adGuard, otherKey)
        advanceUntilIdle()
        assertEquals("a second expiry is announced again", adGuard, vm.expired.value)
        accounts.activate(nextDns)
        advanceUntilIdle()
        assertNull(vm.expired.value)
    }
}
