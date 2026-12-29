package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardClearScope
import org.rafee_m.dnshub.domain.adguard.AdGuardClearWhat
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.logsShownScope

/** "Clear logs" and "Clear statistics" on every page (plan 2026-12-29-adguard-clear-and-remove, Task 2). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardClearViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val asked = mutableListOf<String>()
    private var answer: ApiResult<Boolean> = ApiResult.Success(true, 200)
    private var gate: CompletableDeferred<Unit>? = null
    private val calls = AdGuardClearCalls { account, scope, what ->
        asked += "${account.value} $scope $what"
        gate?.await()
        answer
    }

    private suspend fun accounts(credential: AdGuardCredential = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)): AccountRepository =
        repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(credential), activate = true, target = null)
            setProfile(AccountId("id-1"), "s1", "Main")
        }

    private fun idle() = dispatcher.scheduler.advanceUntilIdle()
    private fun model(accounts: AccountRepository) = AdGuardClearViewModel(accounts, calls).also { idle() }
    private val AdGuardClearViewModel.now get() = state.value

    private val tv = AdGuardClearScope.Device("d1", "TV")
    private val main = AdGuardClearScope.Server("s1", "Main")

    @Test
    fun `nothing is cleared before the answer, then exactly what was asked`() = runTest(dispatcher) {
        val vm = model(accounts())
        vm.ask(AdGuardClearWhat.Logs, tv)
        idle()
        assertEquals(AdGuardClearQuestion(AdGuardClearWhat.Logs, tv), vm.now.question)
        assertEquals(emptyList<String>(), asked)
        vm.confirm()
        idle()
        assertEquals(listOf("id-1 $tv Logs"), asked)
        assertNull(vm.now.question)
        assertEquals(AdGuardClearMessage(AdGuardClearWhat.Logs, confirmed = true), vm.now.message)
        assertTrue("the page reads again", vm.now.readAgain)
        vm.consumeReadAgain()
        assertFalse("once, and not at each visit", vm.now.readAgain)
        assertNotNull("the message stays", vm.now.message)
        vm.consumeMessage()
        assertNull(vm.now.message)
    }

    @Test
    fun `a job AdGuard hasn't finished isn't called cleared`() = runTest(dispatcher) {
        val vm = model(accounts())
        answer = ApiResult.Success(false, 200)
        vm.ask(AdGuardClearWhat.Statistics, main)
        vm.confirm()
        idle()
        assertEquals(AdGuardClearMessage(AdGuardClearWhat.Statistics, confirmed = false), vm.now.message)
    }

    @Test
    fun `what failed stays in the question and can be tried again`() = runTest(dispatcher) {
        val vm = model(accounts())
        answer = ApiResult.NetworkFailure(IOException("offline"))
        vm.ask(AdGuardClearWhat.Logs, main)
        vm.confirm()
        idle()
        assertEquals(AdGuardClearQuestion(AdGuardClearWhat.Logs, main, error = AdGuardSettingWriteError.Offline), vm.now.question)
        assertFalse(vm.now.readAgain)
        answer = ApiResult.Success(true, 200)
        vm.confirm()
        idle()
        assertNull(vm.now.question)
        assertEquals(2, asked.size)
    }

    @Test
    fun `with an API key only the account's log`() = runTest(dispatcher) {
        val vm = model(accounts(AdGuardCredential.ApiKey("key")))
        vm.ask(AdGuardClearWhat.Logs, main)
        vm.ask(AdGuardClearWhat.Statistics, AdGuardClearScope.Account)
        vm.ask(AdGuardClearWhat.Logs, tv)
        assertNull(vm.now.question)
        vm.ask(AdGuardClearWhat.Logs, AdGuardClearScope.Account)
        assertNotNull(vm.now.question)
    }

    @Test
    fun `two taps clear once, and the question can't be closed meanwhile`() = runTest(dispatcher) {
        val vm = model(accounts())
        val open = CompletableDeferred<Unit>().also { gate = it }
        vm.ask(AdGuardClearWhat.Logs, main)
        vm.confirm()
        vm.confirm()
        idle()
        vm.dismiss()
        vm.ask(AdGuardClearWhat.Statistics, main)
        assertEquals(AdGuardClearWhat.Logs, vm.now.question?.what)
        open.complete(Unit)
        idle()
        assertEquals(1, asked.size)
        vm.ask(AdGuardClearWhat.Logs, main)
        vm.dismiss()
        assertNull(vm.now.question)
    }

    @Test
    fun `another server closes the question, and its late answer isn't shown`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = model(accounts)
        vm.ask(AdGuardClearWhat.Logs, main)
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        idle()
        assertNull(vm.now.question)

        val open = CompletableDeferred<Unit>().also { gate = it }
        vm.ask(AdGuardClearWhat.Logs, AdGuardClearScope.Server("s2", "Kids"))
        vm.confirm()
        idle()
        accounts.setProfile(AccountId("id-1"), "s1", "Main")
        idle()
        open.complete(Unit)
        idle()
        assertNull(vm.now.message)
        assertFalse(vm.now.readAgain)
    }

    @Test
    fun `the Logs tab clears what it shows`() {
        fun scope(servers: AdGuardLogServers, website: Boolean = true) = logsShownScope(servers, main, website)
        assertEquals(main, scope(AdGuardLogServers.Current))
        assertEquals(AdGuardClearScope.Server("s2", "Kids"), scope(AdGuardLogServers.Some(mapOf("s2" to "Kids"))))
        assertEquals(AdGuardClearScope.Account, scope(AdGuardLogServers.All))
        assertEquals("two of three: the app can't clear just those at once", AdGuardClearScope.Account, scope(AdGuardLogServers.Some(mapOf("s1" to "Main", "s2" to "Kids"))))
        assertEquals("an API key can't clear one server", AdGuardClearScope.Account, scope(AdGuardLogServers.Current, website = false))
    }
}
