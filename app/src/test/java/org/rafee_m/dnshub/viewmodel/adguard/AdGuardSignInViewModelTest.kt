package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountAdmission
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.SaveSignInResult
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountStore
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardSignInAuth
import org.rafee_m.dnshub.data.adguard.account.AdGuardSignInProbe
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.auth.AdGuardSignInOutcome
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.Account
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * The AdGuard sign-in (plan 2026-12-01-adguard-sign-in-and-account, Task 3). A plain `ViewModel` with fakes
 * (CLAUDE.md §10): `Dispatchers.setMain` replaces Android's main thread with a test dispatcher, and
 * `advanceUntilIdle()` runs every queued coroutine before the assertions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardSignInViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val oauth = AdGuardCredential.OAuth("access", "refresh", 1_000L)
    private val main = AdGuardServer("s1", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true)
    private val kids = AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = true)

    /**
     * Stands in for the app scope, on the test dispatcher. Not `backgroundScope`: `advanceUntilIdle()` doesn't wait
     * for background work, and the revoke and the event collection must have run before the assertions.
     */
    private val outerScope = CoroutineScope(dispatcher + Job())

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        outerScope.cancel()
        Dispatchers.resetMain()
    }

    private class FakeAuth : AdGuardSignInAuth {
        val outcomes = ArrayDeque<AdGuardSignInOutcome>()
        val calls = mutableListOf<Triple<String, String, String?>>()
        val revoked = mutableListOf<String>()
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun signInWithPassword(email: String, password: String, code: String?): AdGuardSignInOutcome {
            calls += Triple(email, password, code)
            gate?.await()
            return outcomes.removeFirst()
        }

        override suspend fun revoke(refreshToken: String): ApiResult<Unit> {
            revoked += refreshToken
            return ApiResult.Success(Unit, 200)
        }
    }

    /** Answers with whatever the test put in [emailResult] / [serversResult] at the time of the call. */
    private inner class FakeProbe(private val credential: AdGuardCredential) : AdGuardSignInProbe {
        override suspend fun email(): ApiResult<String?> = emailResult
        override suspend fun servers(): ApiResult<List<AdGuardServer>> = serversResult
        override fun credential(): AdGuardCredential = credential
    }

    private class FakeStore : AdGuardAccountStore {
        var admission: AccountAdmission = AccountAdmission.New
        val known = mutableMapOf<AccountId, Account>()
        var saveGate: CompletableDeferred<Unit>? = null
        var saveResult: SaveSignInResult = SaveSignInResult.Saved(AccountId("new"))
        val saved = mutableListOf<Pair<String?, AccountCredential>>()
        val profiles = mutableListOf<Triple<AccountId, String?, String?>>()

        override fun account(id: AccountId): Account? = known[id]

        override fun admission(
            service: DnsService,
            email: String?,
            credential: AccountCredential?,
            target: AccountId?,
        ): AccountAdmission = admission

        override suspend fun saveSignIn(
            service: DnsService,
            email: String?,
            credential: AccountCredential,
            activate: Boolean,
            target: AccountId?,
        ): SaveSignInResult {
            assertEquals(DnsService.ADGUARD, service)
            assertTrue("a new sign-in becomes the active account", activate)
            saved += email to credential
            saveGate?.await()
            return saveResult
        }

        override suspend fun setProfile(id: AccountId, profileId: String?, profileName: String?) {
            profiles += Triple(id, profileId, profileName)
        }
    }

    private val auth = FakeAuth()
    private val store = FakeStore()
    private val probes = mutableListOf<AdGuardCredential>()
    private var emailResult: ApiResult<String?> = ApiResult.Success("me@example.com", 200)
    private var serversResult: ApiResult<List<AdGuardServer>> = ApiResult.Success(listOf(kids, main), 200)

    private fun viewModel(target: AccountId? = null) = AdGuardSignInViewModel(
        auth = auth,
        probeFactory = { credential ->
            probes += credential
            FakeProbe(credential)
        },
        store = store,
        appScope = outerScope,
        target = target,
    )

    private fun AdGuardSignInViewModel.typePassword(email: String = " me@example.com ", password: String = "pw") {
        onEmailChanged(email)
        onPasswordChanged(password)
    }

    @Test
    fun `password sign-in loads the servers and preselects the default`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        val vm = viewModel()

        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(AdGuardSignInStep.Server, state.step)
        assertEquals(listOf(kids, main), state.servers)
        assertEquals("the default server is preselected even when it isn't first", "s1", state.selectedServerId)
        assertEquals(Triple("me@example.com", "pw", null), auth.calls.single())
        assertEquals("", state.password)
    }

    @Test
    fun `two-factor asks for the code and the next submit sends it`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.TwoFactorRequired
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        val vm = viewModel()

        vm.typePassword()
        vm.submit()
        advanceUntilIdle()
        assertTrue(vm.state.value.needsCode)
        assertFalse(vm.state.value.canSubmit)

        vm.onCodeChanged("12 34-56x7")
        assertEquals("123456", vm.state.value.code)
        vm.submit()
        advanceUntilIdle()

        assertEquals(Triple("me@example.com", "pw", "123456"), auth.calls[1])
        assertEquals(AdGuardSignInStep.Server, vm.state.value.step)
    }

    @Test
    fun `a wrong code clears the code but keeps the password for the next try`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.TwoFactorRequired
        auth.outcomes += AdGuardSignInOutcome.InvalidCode
        val vm = viewModel()
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()
        vm.onCodeChanged("111111")
        vm.submit()
        advanceUntilIdle()

        assertEquals(AdGuardSignInError.InvalidCode, vm.state.value.error)
        assertEquals("", vm.state.value.code)
        assertEquals("pw", vm.state.value.password)
    }

    @Test
    fun `wrong credentials clear the password`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.InvalidCredentials
        val vm = viewModel()
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        assertEquals(AdGuardSignInError.InvalidCredentials, vm.state.value.error)
        assertEquals("", vm.state.value.password)
        assertEquals(AdGuardSignInStep.Credentials, vm.state.value.step)
    }

    @Test
    fun `two submits while one runs send one request`() = runTest(dispatcher) {
        auth.gate = CompletableDeferred()
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        val vm = viewModel()
        vm.typePassword()

        vm.submit()
        advanceUntilIdle()
        vm.submit()
        auth.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, auth.calls.size)
    }

    @Test
    fun `an API key is trimmed and checked through the probe`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setMode(AdGuardSignInMode.ApiKey)
        vm.onApiKeyChanged("  key-123 \n")
        vm.submit()
        advanceUntilIdle()

        assertEquals(AdGuardCredential.ApiKey("key-123"), probes.single())
        assertTrue(auth.calls.isEmpty())
        assertEquals(AdGuardSignInStep.Server, vm.state.value.step)
    }

    @Test
    fun `a refused API key says so and stores nothing`() = runTest(dispatcher) {
        emailResult = ApiResult.ServerFailure(status = 401, problems = emptyList())
        val vm = viewModel()
        vm.setMode(AdGuardSignInMode.ApiKey)
        vm.onApiKeyChanged("bad")
        vm.submit()
        advanceUntilIdle()

        assertEquals(AdGuardSignInError.InvalidKey, vm.state.value.error)
        assertEquals(AdGuardSignInStep.Credentials, vm.state.value.step)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `offline while reading the servers offers a retry on the server step`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        serversResult = ApiResult.NetworkFailure(IOException("offline"))
        val vm = viewModel()
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()
        assertEquals(AdGuardSignInStep.Server, vm.state.value.step)
        assertEquals(AdGuardSignInError.Offline, vm.state.value.error)
        assertFalse(vm.state.value.canFinish)

        serversResult = ApiResult.Success(listOf(main), 200)
        vm.retryServers()
        advanceUntilIdle()

        assertNull(vm.state.value.error)
        assertEquals("s1", vm.state.value.selectedServerId)
        assertEquals(1, auth.calls.size)
    }

    @Test
    fun `finish saves the account and remembers the chosen server`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        val vm = viewModel()
        val events = mutableListOf<AdGuardSignInEvent>()
        outerScope.launch { vm.events.toList(events) }
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        vm.selectServer("s2")
        vm.finish()
        advanceUntilIdle()

        assertEquals("me@example.com" to AccountCredential.AdGuard(oauth), store.saved.single())
        assertEquals(Triple(AccountId("new"), "s2", "Kids"), store.profiles.single())
        assertEquals(listOf<AdGuardSignInEvent>(AdGuardSignInEvent.Finished), events)
        assertTrue(auth.revoked.isEmpty())
    }

    @Test
    fun `the account limit stops the sign-in before anything is saved`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        store.admission = AccountAdmission.LimitReached
        val vm = viewModel()
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        assertEquals(AdGuardSignInError.LimitReached, vm.state.value.error)
        assertEquals(AdGuardSignInStep.Credentials, vm.state.value.step)
        assertEquals(listOf("refresh"), auth.revoked)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `cancel after a password sign-in revokes the token and stores nothing`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        val vm = viewModel()
        val events = mutableListOf<AdGuardSignInEvent>()
        outerScope.launch { vm.events.toList(events) }
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        vm.cancel()
        advanceUntilIdle()

        assertEquals(listOf("refresh"), auth.revoked)
        assertTrue(store.saved.isEmpty())
        assertEquals(listOf<AdGuardSignInEvent>(AdGuardSignInEvent.Cancelled), events)
        assertEquals("", vm.state.value.password)
    }

    @Test
    fun `back from the server step revokes the unused token and returns to the form`() = runTest(dispatcher) {
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
        val vm = viewModel()
        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        vm.back()
        advanceUntilIdle()

        assertEquals(AdGuardSignInStep.Credentials, vm.state.value.step)
        assertEquals(listOf("refresh"), auth.revoked)
        assertTrue(vm.state.value.servers.isEmpty())
    }

    @Test
    fun `an API-key sign-in is never revoked on cancel`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.setMode(AdGuardSignInMode.ApiKey)
        vm.onApiKeyChanged("key-1")
        vm.submit()
        advanceUntilIdle()

        vm.cancel()
        advanceUntilIdle()

        assertTrue(auth.revoked.isEmpty())
    }

    // --- Signing in again (Slice 7c, Task 4b): nothing the account had chosen is lost ---

    private val old = AccountId("old")

    /** A signed-out account that configured the server "Kids". */
    private fun knownAccount(server: String? = "s2") {
        store.known[old] = Account(old, DnsService.ADGUARD, "me@example.com", server, "Kids", signedIn = false)
        store.admission = AccountAdmission.Existing(old)
        store.saveResult = SaveSignInResult.Saved(old)
        auth.outcomes += AdGuardSignInOutcome.Success(oauth)
    }

    @Test
    fun `signing in again fills in the e-mail and keeps the server without asking`() = runTest(dispatcher) {
        knownAccount()
        val vm = viewModel(target = old)
        val events = mutableListOf<AdGuardSignInEvent>()
        outerScope.launch { vm.events.collect { events += it } }
        assertEquals("me@example.com", vm.state.value.email)

        vm.onPasswordChanged("pw")
        vm.submit()
        advanceUntilIdle()

        assertEquals(listOf(Triple<AccountId, String?, String?>(old, "s2", "Kids")), store.profiles)
        assertEquals(listOf<AdGuardSignInEvent>(AdGuardSignInEvent.Finished), events)
    }

    @Test
    fun `signing in again asks for a server when the old one is gone`() = runTest(dispatcher) {
        knownAccount(server = "deleted")
        val vm = viewModel(target = old)

        vm.onPasswordChanged("pw")
        vm.submit()
        advanceUntilIdle()

        assertEquals(AdGuardSignInStep.Server, vm.state.value.step)
        assertEquals("the default server", "s1", vm.state.value.selectedServerId)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `adding an account that is already there preselects its server but still asks`() = runTest(dispatcher) {
        knownAccount()
        val vm = viewModel()

        vm.typePassword()
        vm.submit()
        advanceUntilIdle()

        assertEquals("s2", vm.state.value.selectedServerId)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `signing in as somebody else instead asks for a server`() = runTest(dispatcher) {
        knownAccount()
        store.admission = AccountAdmission.New
        val vm = viewModel(target = old)

        vm.typePassword(email = "other@example.com")
        vm.submit()
        advanceUntilIdle()

        assertEquals("s1", vm.state.value.selectedServerId)
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun `the token pair a new sign-in replaced is ended after the new one is saved`() = runTest(dispatcher) {
        knownAccount()
        val replaced = AdGuardCredential.OAuth("access-0", "refresh-0", 1_000L)
        store.saveResult = SaveSignInResult.StorageFailed
        val vm = viewModel(target = old)
        vm.onPasswordChanged("pw")
        vm.submit()
        advanceUntilIdle()
        assertTrue("nothing was replaced", auth.revoked.isEmpty())

        store.saveResult = SaveSignInResult.Saved(old, replaced = AccountCredential.AdGuard(replaced))
        vm.finish()
        advanceUntilIdle()

        assertEquals(listOf("refresh-0"), auth.revoked)
    }

    @Test
    fun `a replaced API key or the same token pair is never revoked`() = runTest(dispatcher) {
        for (replaced in listOf(AdGuardCredential.ApiKey("mine"), oauth.copy(accessToken = "older"))) {
            knownAccount()
            store.saveResult = SaveSignInResult.Saved(old, replaced = AccountCredential.AdGuard(replaced))
            val vm = viewModel(target = old)
            vm.onPasswordChanged("pw")
            vm.submit()
            advanceUntilIdle()
        }

        assertTrue(auth.revoked.isEmpty())
    }

    @Test
    fun `back and cancel while the account is being saved don't end the sign-in that is stored`() = runTest(dispatcher) {
        knownAccount()
        store.saveGate = CompletableDeferred()
        val vm = viewModel(target = old)
        val events = mutableListOf<AdGuardSignInEvent>()
        outerScope.launch { vm.events.collect { events += it } }
        vm.onPasswordChanged("pw")
        vm.submit()
        advanceUntilIdle() // finishing by itself, waiting for the disk

        vm.back()
        vm.cancel()
        advanceUntilIdle()
        store.saveGate?.complete(Unit)
        advanceUntilIdle()

        assertTrue(auth.revoked.isEmpty())
        assertEquals(listOf<AdGuardSignInEvent>(AdGuardSignInEvent.Finished), events)
    }

    @Test
    fun `after a failed save back works again and ends the unused sign-in`() = runTest(dispatcher) {
        knownAccount()
        store.saveResult = SaveSignInResult.StorageFailed
        val vm = viewModel(target = old)
        vm.onPasswordChanged("pw")
        vm.submit()
        advanceUntilIdle()

        vm.back()
        advanceUntilIdle()

        assertEquals(listOf("refresh"), auth.revoked)
        assertEquals(AdGuardSignInStep.Credentials, vm.state.value.step)
    }
}
