package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardPlan
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * The AdGuard account page (plan 2026-12-01-adguard-sign-in-and-account, Task 6), on a real account
 * store with fake storage and fake reads.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardAccountViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val outerScope = CoroutineScope(dispatcher + Job())
    private val oauth = AdGuardCredential.OAuth("access", "refresh-1", 1L)
    private val overview = AdGuardAccountOverview(
        plan = AdGuardPlan("STARTER", "VALID"),
        requests = AdGuardUsage(829, 300_000),
        devices = AdGuardUsage(2, 5),
        servers = AdGuardUsage(2, 2),
        userRules = null,
        accessRules = null,
        dedicatedIpv4 = null,
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        outerScope.cancel()
        Dispatchers.resetMain()
    }

    private inner class FakeReads : AdGuardAccountReads {
        var overviewResult: ApiResult<AdGuardAccountOverview> = ApiResult.Success(overview, 200)
        val calls = mutableListOf<String>()
        override suspend fun overview(account: AccountId) = overviewResult.also { calls += "overview:${account.value}" }

        var averageResult: ApiResult<Long?> = ApiResult.Success(1_537L, 200)
        val averages = mutableListOf<String>()
        override suspend fun averageRequests(account: AccountId) = averageResult.also { averages += account.value }
    }

    private val reads = FakeReads()
    private val revoked = mutableListOf<String>()

    private suspend fun accountsWith(credential: AdGuardCredential): AccountRepository =
        repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(credential), activate = true, target = null)
        }

    private fun viewModel(accounts: AccountRepository) = AdGuardAccountViewModel(
        accounts = accounts,
        reads = reads,
        revoke = { token -> revoked += token; ApiResult.Success(Unit, 200) },
        appScope = outerScope,
    )

    @Test
    fun `opening again shows what is kept and reads it again quietly`() = runTest(dispatcher) {
        val vm = viewModel(accountsWith(oauth))

        vm.open()
        advanceUntilIdle()
        val newer = overview.copy(servers = AdGuardUsage(3, 5))
        reads.overviewResult = ApiResult.Success(newer, 200)
        vm.open()
        assertEquals(overview, vm.state.value.overview)
        assertEquals(false, vm.state.value.loading || vm.state.value.refreshing)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(newer, state.overview)
        assertEquals(AdGuardSignInMode.Password, state.method)
        assertEquals("me@example.com", state.account?.email)
        assertEquals(listOf("overview:id-1", "overview:id-1"), reads.calls)
    }

    @Test
    fun `the average per day is an extra that can fail`() = runTest(dispatcher) {
        val vm = viewModel(accountsWith(oauth))
        vm.open()
        advanceUntilIdle()
        assertEquals(1_537L, vm.state.value.averageRequests)

        reads.averageResult = ApiResult.ServerFailure(500, emptyList())
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1_537L, vm.state.value.averageRequests)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `an API key isn't asked for the average`() = runTest(dispatcher) {
        val vm = viewModel(accountsWith(AdGuardCredential.ApiKey("key")))
        vm.open()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), reads.averages)
        assertEquals(overview, vm.state.value.overview)
    }

    @Test
    fun `refresh loads again`() = runTest(dispatcher) {
        val vm = viewModel(accountsWith(oauth))
        vm.open()
        advanceUntilIdle()

        vm.refresh()
        advanceUntilIdle()

        assertEquals(2, reads.calls.size)
        assertEquals(false, vm.state.value.refreshing)
    }

    @Test
    fun `a failed refresh keeps the old data and shows the error`() = runTest(dispatcher) {
        val vm = viewModel(accountsWith(oauth))
        vm.open()
        advanceUntilIdle()
        reads.overviewResult = ApiResult.NetworkFailure(IOException("offline"))

        vm.refresh()
        advanceUntilIdle()

        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        assertEquals(overview, vm.state.value.overview)
    }

    @Test
    fun `opening again after a failed load tries again`() = runTest(dispatcher) {
        reads.overviewResult = ApiResult.NetworkFailure(IOException("offline"))
        val vm = viewModel(accountsWith(oauth))
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        reads.overviewResult = ApiResult.Success(overview, 200)

        vm.open()
        advanceUntilIdle()

        assertNull(vm.state.value.error)
        assertEquals(overview, vm.state.value.overview)
    }

    @Test
    fun `a refused credential reads as signed out`() = runTest(dispatcher) {
        reads.overviewResult = ApiResult.ServerFailure(status = 401, problems = emptyList())
        val vm = viewModel(accountsWith(oauth))

        vm.open()
        advanceUntilIdle()

        assertEquals(AdGuardLoadError.SignedOut, vm.state.value.error)
    }

    @Test
    fun `signing out a password account revokes its token and deletes it`() = runTest(dispatcher) {
        val accounts = accountsWith(oauth)
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()

        vm.signOut()
        advanceUntilIdle()

        assertEquals(listOf("refresh-1"), revoked)
        assertTrue(accounts.accounts.value.isEmpty())
        assertTrue(vm.state.value.signedOut)
    }

    @Test
    fun `signing out an API-key account deletes it without revoking anything`() = runTest(dispatcher) {
        val accounts = accountsWith(AdGuardCredential.ApiKey("key"))
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardSignInMode.ApiKey, vm.state.value.method)

        vm.signOut()
        advanceUntilIdle()

        assertTrue(revoked.isEmpty())
        assertTrue(accounts.accounts.value.isEmpty())
    }

    @Test
    fun `another active account reloads for that account`() = runTest(dispatcher) {
        val accounts = accountsWith(oauth)
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.saveSignIn(
            DnsService.ADGUARD,
            "other@example.com",
            AccountCredential.AdGuard(AdGuardCredential.ApiKey("k2")),
            activate = true,
            target = null,
        )

        vm.open()
        advanceUntilIdle()

        assertEquals("other@example.com", vm.state.value.account?.email)
        assertTrue(reads.calls.contains("overview:id-2"))
    }

    @Test
    fun `nothing is loaded when the active account is not an AdGuard account`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.NEXTDNS, "n@example.com", AccountCredential.NextDnsApiKey("k"), activate = true, target = null)
        }
        val vm = viewModel(accounts)

        vm.open()
        advanceUntilIdle()

        assertTrue(reads.calls.isEmpty())
        assertNull(vm.state.value.account)
    }
}
