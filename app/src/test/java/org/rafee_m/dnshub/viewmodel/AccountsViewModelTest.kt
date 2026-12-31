package org.rafee_m.dnshub.viewmodel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.FakeStorage
import org.rafee_m.dnshub.data.account.nextDnsKey
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.appearance.AppearancePreferences
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.AccountOrder
import org.rafee_m.dnshub.domain.account.DnsService

@OptIn(ExperimentalCoroutinesApi::class)
class AccountsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val a = AccountId("id-1")
    private val b = AccountId("id-2")
    private val c = AccountId("id-3")
    private val appearance = MutableStateFlow(AppearancePreferences())

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun AccountRepository.add(email: String, activate: Boolean = false) {
        saveSignIn(DnsService.NEXTDNS, email, nextDnsKey("key-$email"), activate, target = null)
    }

    /** A ViewModel on a real repository (fake storage), with its state observed like a screen does. */
    private fun TestScope.viewModel(accounts: AccountRepository): AccountsViewModel =
        AccountsViewModel(accounts, appearance) { appearance.value = appearance.value.copy(accountOrder = it) }.also { vm -> backgroundScope.launch { vm.state.collect {} } }

    @Test
    fun `the state lists every account and marks the active one`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            add("bob@example.com")
        }

        val vm = viewModel(accounts)
        advanceUntilIdle()

        assertEquals(listOf(a, b), vm.state.value.accounts.map { it.id })
        assertEquals(a, vm.state.value.activeId)
    }

    @Test
    fun `choosing a signed-in account makes it active and asks for nothing`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            add("bob@example.com")
        }
        val vm = viewModel(accounts)
        val events = mutableListOf<AccountsEvent>()
        backgroundScope.launch { vm.events.collect { events += it } }

        vm.select(b)
        advanceUntilIdle()

        assertEquals(b, vm.state.value.activeId)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `choosing a signed-out account makes it active and asks to sign in again`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            add("bob@example.com")
            expireBlocking(AccountId("id-2"), nextDnsKey("key-bob@example.com"))
        }
        val vm = viewModel(accounts)

        vm.select(b)
        val event = vm.events.first()

        assertEquals(AccountsEvent.SignInAgain(DnsService.NEXTDNS, b), event)
        assertEquals(b, accounts.activeId())
    }

    @Test
    fun `a signed-out AdGuard account asks for the AdGuard sign-in`() = runTest(dispatcher) {
        val key = AccountCredential.AdGuard(AdGuardCredential.ApiKey("ag-key"))
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            saveSignIn(DnsService.ADGUARD, "carol@example.com", key, activate = false, target = null)
            expireBlocking(b, key)
        }
        val vm = viewModel(accounts)

        vm.select(b)
        val event = vm.events.first()

        assertEquals(AccountsEvent.SignInAgain(DnsService.ADGUARD, b), event)
    }

    @Test
    fun `a signed-out account can be removed and the next one becomes active`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            add("bob@example.com")
            expireBlocking(a, nextDnsKey("key-alice@example.com"))
        }
        val vm = viewModel(accounts)

        vm.remove(a)
        advanceUntilIdle()

        assertEquals(listOf(b), vm.state.value.accounts.map { it.id })
        assertEquals(b, vm.state.value.activeId)
    }

    @Test
    fun `a signed-in account is never removed from the list`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply { add("alice@example.com") }
        val vm = viewModel(accounts)

        vm.remove(a)
        vm.remove(AccountId("unknown"))
        advanceUntilIdle()

        assertEquals(listOf(a), vm.state.value.accounts.map { it.id })
        assertEquals("the key is still there", "key-alice@example.com", accounts.nextDnsKey(a))
    }

    @Test
    fun `adding an account is offered until 20 accounts exist`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply { repeat(19) { add("user$it@example.com") } }
        val vm = viewModel(accounts)
        advanceUntilIdle()
        assertTrue(vm.state.value.canAddAccount)

        accounts.add("last@example.com")
        advanceUntilIdle()

        assertFalse(vm.state.value.canAddAccount)
    }

    @Test
    fun `the chosen order is shown at once and the custom one stays as it was`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("carol@example.com")
            add("alice@example.com")
            add("bob@example.com")
        }
        val vm = viewModel(accounts)
        advanceUntilIdle()
        assertEquals("as they were added", listOf(a, b, c), vm.state.value.accounts.map { it.id })

        vm.setOrder(AccountOrder.NameDescending)
        advanceUntilIdle()

        assertEquals(AccountOrder.NameDescending, vm.state.value.order)
        assertEquals(listOf(a, c, b), vm.state.value.accounts.map { it.id })
        assertEquals(listOf(a, b, c), vm.state.value.customOrder.map { it.id })
    }

    @Test
    fun `the very first state is in the chosen order already`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("bob@example.com")
            add("alice@example.com")
        }
        appearance.value = AppearancePreferences(accountOrder = AccountOrder.NameAscending)

        assertEquals(listOf(b, a), AccountsViewModel(accounts, appearance) {}.state.value.accounts.map { it.id })
    }

    @Test
    fun `a dragged order is stored`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            add("bob@example.com")
        }
        val vm = viewModel(accounts)

        vm.reorder(listOf(b, a))
        advanceUntilIdle()

        assertEquals(listOf(b, a), vm.state.value.accounts.map { it.id })
        assertEquals(0, vm.state.value.failedReorders)
    }

    @Test
    fun `a dragged order that can't be stored is said each time`() = runTest(dispatcher) {
        val storage = FakeStorage()
        val accounts = repository(storage, ioDispatcher = dispatcher).apply {
            add("alice@example.com")
            add("bob@example.com")
        }
        val vm = viewModel(accounts)
        storage.failWrites = true

        repeat(2) { vm.reorder(listOf(b, a)) }
        advanceUntilIdle()

        assertEquals(2, vm.state.value.failedReorders)
        assertEquals(listOf(a, b), vm.state.value.customOrder.map { it.id })
    }
}
