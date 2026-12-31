package org.rafee_m.dnshub.viewmodel.adguard

import androidx.lifecycle.viewModelScope
import java.io.ByteArrayInputStream
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogFormat
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/** "Export logs" on the account page (plan 2026-12-30-adguard-account-settings, Task 4), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardLogExportViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val files = FakeDocuments()
    private val asked = mutableListOf<Pair<AccountId, AdGuardLogFormat>>()
    private var gate: CompletableDeferred<Unit>? = null

    /** Instead of the file; `null`: the file arrives. */
    private var failure: ApiResult<Boolean>? = null

    private suspend fun accounts(credential: AdGuardCredential = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)) =
        repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential): AccountId {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        return requireNotNull(active.value).id
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardLogExportViewModel(accounts, { account, format, write ->
        asked += account to format
        gate?.await()
        failure ?: ApiResult.Success(write(ByteArrayInputStream("log of ${account.value}".toByteArray())), 200)
    }, files)

    @Test
    fun `the log of the account goes into the chosen file`() = runTest(dispatcher) {
        val accounts = accounts()
        val me = requireNotNull(accounts.activeId())
        val vm = viewModel(accounts)
        gate = CompletableDeferred()
        vm.export(me, AdGuardLogFormat.Json, "content://log")
        advanceUntilIdle()
        assertTrue("its row shows it", vm.state.value.isRunning(me))
        assertNull(vm.state.value.message(me))
        gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(me to AdGuardLogFormat.Json), asked)
        assertEquals(mapOf("content://log" to "log of ${me.value}"), files.written)
        assertEquals(emptyList<String>(), files.discarded)
        assertFalse(vm.state.value.isRunning(me))
        assertEquals(AdGuardLogExportMessage.Saved, vm.state.value.message(me))
        vm.consumeMessage(me)
        assertNull(vm.state.value.message(me))
    }

    @Test
    fun `no place chosen, nothing happens`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.export(requireNotNull(accounts.activeId()), AdGuardLogFormat.Csv, null)
        advanceUntilIdle()
        assertEquals(AdGuardLogExportUiState(), vm.state.value)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a failure takes the empty file away again and says why`() = runTest(dispatcher) {
        val accounts = accounts()
        val me = requireNotNull(accounts.activeId())
        val vm = viewModel(accounts)
        val cases = listOf(
            ApiResult.NetworkFailure(UnknownHostException()) to AdGuardLogExportMessage.Failed(AdGuardSettingWriteError.Offline),
            // Plain text, without a code: the plan has no limit for this, whatever a bare 429 means elsewhere.
            ApiResult.ServerFailure(429, emptyList()) to AdGuardLogExportMessage.Failed(AdGuardSettingWriteError.TooManyRequests),
            ApiResult.ServerFailure(401, emptyList()) to AdGuardLogExportMessage.Failed(AdGuardSettingWriteError.NotAllowed),
            ApiResult.SerializationFailure(IllegalStateException()) to AdGuardLogExportMessage.Failed(AdGuardSettingWriteError.Unknown),
            ApiResult.Success(false, 200) to AdGuardLogExportMessage.NotSaved,
        )
        for ((result, message) in cases) {
            failure = result
            vm.export(me, AdGuardLogFormat.Csv, "content://log")
            advanceUntilIdle()
            assertEquals(message, vm.state.value.message(me))
            assertFalse(vm.state.value.isRunning(me))
        }
        assertEquals("each time", cases.size, files.discarded.size)
        assertTrue(files.written.isEmpty())
    }

    @Test
    fun `another account came while the place was chosen, so nothing is saved`() = runTest(dispatcher) {
        val accounts = accounts()
        val me = requireNotNull(accounts.activeId())
        val vm = viewModel(accounts)
        accounts.add("other@example.com", AdGuardCredential.OAuth("access 2", "refresh 2", Long.MAX_VALUE))
        vm.export(me, AdGuardLogFormat.Csv, "content://log")
        advanceUntilIdle()
        assertTrue(asked.isEmpty())
        assertEquals("the empty file goes", listOf("content://log"), files.discarded)
        assertEquals("and its page says so", AdGuardLogExportMessage.Failed(AdGuardSettingWriteError.Unknown), vm.state.value.message(me))
    }

    @Test
    fun `an API key asks nothing`() = runTest(dispatcher) {
        val accounts = accounts(AdGuardCredential.ApiKey("key"))
        val vm = viewModel(accounts)
        vm.export(requireNotNull(accounts.activeId()), AdGuardLogFormat.Csv, "content://log")
        advanceUntilIdle()
        assertTrue(asked.isEmpty())
        assertEquals(listOf("content://log"), files.discarded)
    }

    @Test
    fun `changing the account doesn't stop a file under way, and its message waits for its account`() = runTest(dispatcher) {
        val accounts = accounts()
        val me = requireNotNull(accounts.activeId())
        val vm = viewModel(accounts)
        gate = CompletableDeferred()
        vm.export(me, AdGuardLogFormat.Csv, "content://log")
        advanceUntilIdle()
        val other = accounts.add("other@example.com", AdGuardCredential.OAuth("access 2", "refresh 2", Long.MAX_VALUE))
        assertFalse(vm.state.value.isRunning(other))
        gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(mapOf("content://log" to "log of ${me.value}"), files.written)
        assertNull("not on the other account's page", vm.state.value.message(other))
        assertEquals(AdGuardLogExportMessage.Saved, vm.state.value.message(me))
    }

    @Test
    fun `a second one waits for the first`() = runTest(dispatcher) {
        val accounts = accounts()
        val me = requireNotNull(accounts.activeId())
        val vm = viewModel(accounts)
        gate = CompletableDeferred()
        vm.export(me, AdGuardLogFormat.Csv, "content://1")
        vm.export(me, AdGuardLogFormat.Csv, "content://2")
        advanceUntilIdle()
        assertEquals(1, asked.size)
        assertEquals(listOf("content://2"), files.discarded)
        assertNull("the first one's message is still to come", vm.state.value.message(me))
    }

    @Test
    fun `when the app closes in the middle, no empty file stays`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        gate = CompletableDeferred()
        vm.export(requireNotNull(accounts.activeId()), AdGuardLogFormat.Csv, "content://log")
        advanceUntilIdle()
        vm.viewModelScope.cancel()
        advanceUntilIdle()
        assertEquals(listOf("content://log"), files.discarded)
    }

    @Test
    fun `a phone without an app for files says so`() = runTest(dispatcher) {
        val accounts = accounts()
        val me = requireNotNull(accounts.activeId())
        val vm = viewModel(accounts)
        vm.noFileApp(me)
        assertEquals(AdGuardLogExportMessage.NoFileApp, vm.state.value.message(me))
    }
}
