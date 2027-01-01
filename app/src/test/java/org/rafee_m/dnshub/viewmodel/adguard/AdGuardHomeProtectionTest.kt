package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountOverview
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardPlan
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.adGuardPrivateDnsHostname
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessState
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardHomeTotals
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneStatus
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionChange
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget.Account
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget.Device
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget.Server
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardServerProtection
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPoint
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

/** Home's protection switches (plan 2026-12-24-adguard-home-switches, Task 2), against an AdGuard that remembers what it was told. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardHomeProtectionTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> ok(value: T): ApiResult<T> = ApiResult.Success(value, 200)
    private fun failure(status: Int): ApiResult<Nothing> = ApiResult.ServerFailure(status, emptyList())
    private val offline: ApiResult<Nothing> = ApiResult.NetworkFailure(IOException("offline"))

    private fun gate(vararg rules: String) =
        AdGuardServerGate(AdGuardAccessState(true, emptyList(), emptyList(), emptyList()), rulesOn = true, rules = rules.toList())

    private inner class FakeAdGuard : AdGuardHomeCalls {
        val calls = mutableListOf<String>()
        val stored = mutableMapOf<AdGuardProtectionTarget, Boolean>(
            Account to true, Server("s1") to true, Server("s2") to true, Device("d1") to true,
        )

        /** What a change is answered with, and whether it happens anyway. */
        var answer: ApiResult<Unit> = ok(Unit)
        var applies = true

        /** What reading one switch again is answered with; `null` = the stored value. */
        var reread: ApiResult<Boolean?>? = null
        var devicesFail = false
        var changeGate: CompletableDeferred<Unit>? = null

        /** The answer is taken before the wait, as when a slow network delivers an old one. */
        var readGate: CompletableDeferred<Unit>? = null

        /** What each server refuses; read before protection goes on. */
        val gates = mutableMapOf<String, ApiResult<AdGuardServerGate?>>("s1" to ok(gate()), "s2" to ok(gate()))

        override suspend fun gate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?> {
            gateWebsite = website
            calls += "gate ${account.value} $serverId"
            return gates.getValue(serverId)
        }

        var gateWebsite: Boolean? = null
        var filtersNothing = emptySet<String>()

        val changes get() = calls.filter { it.startsWith("set") }
        val lists get() = calls.filter { it.startsWith("servers") }

        private suspend fun <T> read(name: String, value: () -> T): ApiResult<T> {
            calls += name
            val taken = value()
            readGate?.await()
            return ok(taken)
        }

        override suspend fun website(account: AccountId, span: AdGuardStatsSpan) = read("web") {
            AdGuardHomeTotals(AdGuardStats(span, listOf(AdGuardStatsPoint(1, 7, 1))))
        }
        override suspend fun official(account: AccountId, span: AdGuardStatsSpan) = website(account, span)
        override suspend fun accountSettings(account: AccountId): ApiResult<AdGuardAccountSettings> =
            read("switch") { AdGuardAccountSettings(stored[Account], keptFor(), timezone = null, reports = null) }
        override suspend fun overview(account: AccountId) =
            read("overview") { AdGuardAccountOverview(AdGuardPlan("STARTER", "VALID"), AdGuardUsage(5, 300_000), null, null, null, null, null) }

        var serversFail = false

        override suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>> = if (serversFail) failure(500) else read("servers ${account.value}") {
            listOf(
                AdGuardServer("s1", "Main", isDefault = true, devicesCount = 1, protectionEnabled = stored[Server("s1")], filtersNothing = "s1" in filtersNothing),
                AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = stored[Server("s2")]),
            )
        }

        override suspend fun devices(account: AccountId): ApiResult<List<AdGuardDevice>> = if (devicesFail) failure(500) else read("devices") {
            listOf(
                AdGuardDevice(
                    "d1", "Pixel", AdGuardDeviceType.Android, "s1", stored[Device("d1")], adGuardPrivateDnsHostname("tls://d1.d.adguard-dns.com"),
                    dohPasswordOnly = false,
                ),
            )
        }

        override suspend fun counts(account: AccountId, span: AdGuardStatsSpan) = read("counts $span") { mapOf("d1" to AdGuardCounts(7, 1)) }

        override suspend fun setProtection(account: AccountId, change: AdGuardProtectionChange): ApiResult<Unit> {
            calls += "set ${account.value} ${change.target} ${change.on}"
            changeGate?.await()
            if (applies) stored[change.target] = change.on
            return answer
        }

        override suspend fun isProtected(account: AccountId, target: AdGuardProtectionTarget): ApiResult<Boolean?> {
            calls += "again ${account.value} $target"
            return reread ?: ok(stored[target])
        }
    }

    private val adGuard = FakeAdGuard()
    private val writes = AdGuardServerWrites()
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com"))

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(requireNotNull(active.value).id, "s1", "Main")
    }

    private suspend fun accounts(credential: AdGuardCredential = password) =
        repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    /** Home, read once; what follows is counted from zero. */
    private suspend fun TestScope.home(accounts: AccountRepository? = null): AdGuardHomeViewModel {
        val vm = AdGuardHomeViewModel(accounts ?: accounts(), adGuard, phone, writes, "api.adguard-dns.io") { 1_000_000L }
        vm.open()
        advanceUntilIdle()
        adGuard.calls.clear()
        return vm
    }

    private val AdGuardHomeViewModel.now get() = state.value
    private val AdGuardHomeViewModel.status get() = now.phoneStatus(privateDnsOn = true)
    private fun AdGuardHomeViewModel.server(id: String) = now.serverRows.first { it.server.id == id }

    // --- one server ---

    @Test
    fun `the switch moves at once, what is said waits for AdGuard`() = runTest(dispatcher) {
        val vm = home()
        adGuard.changeGate = CompletableDeferred()
        vm.setProtection(Server("s1"), false)
        assertEquals("the switch", false, vm.server("s1").switchOn)
        assertEquals("the words", AdGuardServerProtection.On, vm.server("s1").protection)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.status)
        assertEquals(AdGuardProtectionChange(Server("s1"), false), vm.now.saving)

        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("set id-1 Server(id=s1) false", "again id-1 Server(id=s1)"), adGuard.calls)
        assertEquals(AdGuardPhoneStatus.ServerOff, vm.status)
        assertEquals(false to AdGuardServerProtection.Off, vm.server("s1").let { it.switchOn to it.protection })
        assertEquals("the other server is as it was", AdGuardServerProtection.On, vm.server("s2").protection)
        assertNull(vm.now.saving)
    }

    @Test
    fun `a server switched off can be undone, once`() = runTest(dispatcher) {
        val vm = home()
        vm.setProtection(Server("s2"), false)
        advanceUntilIdle()
        val off = AdGuardProtectionChange(Server("s2"), false)
        assertEquals(AdGuardProtectionNotice.Changed(off, "Kids", canUndo = true, noEffect = false), vm.now.notice)

        vm.undo()
        advanceUntilIdle()
        assertEquals(true, adGuard.stored[Server("s2")])
        assertEquals(AdGuardProtectionNotice.Changed(off.copy(on = true), "Kids", canUndo = false, noEffect = false), vm.now.notice)
        vm.undo()
        advanceUntilIdle()
        assertEquals("nothing left to undo", 2, adGuard.changes.size)
    }

    @Test
    fun `a server's change waits for other changes to the same server`() = runTest(dispatcher) {
        // The Security page of the same server is still saving.
        val vm = home()
        val other = CompletableDeferred<Unit>()
        launch { writes.run(AccountId("id-1"), "s1") { other.await() } }
        advanceUntilIdle()
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
        other.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, adGuard.changes.size)
    }

    // --- the whole account ---

    @Test
    fun `switching the account off asks first, on doesn't`() = runTest(dispatcher) {
        val vm = home()
        vm.setProtection(Account, false)
        advanceUntilIdle()
        assertTrue(vm.now.askingAccountOff)
        assertEquals("the switch stays where it is", true, vm.now.accountSwitch)
        vm.dismissAccountOff()
        advanceUntilIdle()
        assertFalse(vm.now.askingAccountOff)
        assertEquals(emptyList<String>(), adGuard.calls)

        vm.setProtection(Account, false)
        vm.confirmAccountOff()
        advanceUntilIdle()
        assertFalse(vm.now.askingAccountOff)
        assertEquals(listOf("set id-1 Account false", "again id-1 Account"), adGuard.calls)
        assertEquals(AdGuardPhoneStatus.AccountOff, vm.status)
        assertEquals(false, vm.now.accountSwitch)
        assertEquals(
            AdGuardProtectionNotice.Changed(AdGuardProtectionChange(Account, false), null, canUndo = false, noEffect = false),
            vm.now.notice,
        )
        assertEquals("each server keeps its own switch", listOf(true, true), vm.now.serverRows.map { it.switchOn })
        assertEquals(List(2) { AdGuardServerProtection.AccountOff }, vm.now.serverRows.map { it.protection })

        vm.setProtection(Account, true)
        advanceUntilIdle()
        assertFalse(vm.now.askingAccountOff)
        assertEquals(AdGuardPhoneStatus.Protected, vm.status)
    }

    @Test
    fun `confirming without a question sends nothing`() = runTest(dispatcher) {
        val vm = home()
        vm.confirmAccountOff()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
    }

    @Test
    fun `an API key has no account switch, but a server's`() = runTest(dispatcher) {
        val vm = home(accounts(AdGuardCredential.ApiKey("key")))
        assertNull(vm.now.accountSwitch)
        vm.setProtection(Account, false)
        vm.setProtection(Account, true)
        advanceUntilIdle()
        assertFalse(vm.now.askingAccountOff)
        assertEquals(emptyList<String>(), adGuard.calls)

        assertEquals("no promise", AdGuardServerProtection.OnHere, vm.server("s1").protection)
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.ServerOff, vm.status)
        assertTrue("the private read isn't used either", adGuard.calls.none { "Account" in it || it == "switch" })
    }

    @Test
    fun `a server's change while the account is off is saved, but said to have no effect`() = runTest(dispatcher) {
        adGuard.stored[Account] = false
        val vm = home()
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals(false, adGuard.stored[Server("s1")])
        assertEquals(
            AdGuardProtectionNotice.Changed(AdGuardProtectionChange(Server("s1"), false), "Main", canUndo = false, noEffect = true),
            vm.now.notice,
        )
    }

    @Test
    fun `the phone's device is switched on from its status`() = runTest(dispatcher) {
        adGuard.stored[Device("d1")] = false
        val vm = home()
        assertEquals(AdGuardPhoneStatus.DeviceOff, vm.status)
        vm.setProtection(Device("d1"), true)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.status)
        assertEquals("Pixel", (vm.now.notice as AdGuardProtectionNotice.Changed).name)
    }

    // --- what AdGuard answers and what it does ---

    @Test
    fun `an error although it happened is a change`() = runTest(dispatcher) {
        val vm = home()
        adGuard.answer = failure(500)
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.ServerOff, vm.status)
        assertTrue(vm.now.notice is AdGuardProtectionNotice.Changed)
    }

    @Test
    fun `a success although nothing happened is a failure`() = runTest(dispatcher) {
        val vm = home()
        adGuard.applies = false
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals(true, vm.server("s1").switchOn)
        assertEquals(AdGuardPhoneStatus.Protected, vm.status)
        assertEquals(AdGuardProtectionNotice.Failed(AdGuardSettingWriteError.Unknown, offerWebsite = false), vm.now.notice)
    }

    @Test
    fun `a refused change goes back, and the website is offered only for the account`() = runTest(dispatcher) {
        val vm = home()
        adGuard.applies = false
        adGuard.answer = failure(403)
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals(true, vm.server("s1").switchOn)
        assertEquals(AdGuardProtectionNotice.Failed(AdGuardSettingWriteError.NotAllowed, offerWebsite = false), vm.now.notice)

        vm.setProtection(Account, false)
        vm.confirmAccountOff()
        advanceUntilIdle()
        assertEquals(true, vm.now.accountSwitch)
        assertEquals(AdGuardProtectionNotice.Failed(AdGuardSettingWriteError.NotAllowed, offerWebsite = true), vm.now.notice)
    }

    @Test
    fun `offline in the middle nothing goes on saying protected`() = runTest(dispatcher) {
        val vm = home()
        adGuard.answer = offline
        adGuard.reread = offline
        vm.setProtection(Account, false)
        vm.confirmAccountOff()
        advanceUntilIdle()
        assertNull("may be off: not known", vm.now.accountSwitch)
        assertEquals(AdGuardPhoneStatus.Connected, vm.status)
        assertEquals(AdGuardProtectionNotice.Unsure, vm.now.notice)

        adGuard.calls.clear()
        vm.setProtection(Account, true)
        advanceUntilIdle()
        assertEquals("an unknown switch can't be changed", emptyList<String>(), adGuard.calls)
        vm.open()
        advanceUntilIdle()
        assertEquals("but it is asked for at the next visit", false, vm.now.accountSwitch)
    }

    @Test
    fun `without a connection nothing was sent, so nothing changed`() = runTest(dispatcher) {
        // Airplane mode: the address can't even be looked up.
        val noConnection = ApiResult.NetworkFailure(UnknownHostException("api"))
        val vm = home()
        adGuard.applies = false
        adGuard.answer = noConnection
        adGuard.reread = noConnection
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertEquals("the switch goes back", true, vm.server("s1").switchOn)
        assertEquals(AdGuardPhoneStatus.Protected, vm.status)
        assertEquals(AdGuardProtectionNotice.Failed(AdGuardSettingWriteError.Offline, offerWebsite = false), vm.now.notice)
    }

    @Test
    fun `offline without a connection the old state is still known to be off`() = runTest(dispatcher) {
        adGuard.stored[Server("s1")] = false
        val vm = home()
        adGuard.applies = false
        adGuard.answer = offline
        adGuard.reread = offline
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.ServerOff, vm.status)
        assertEquals(AdGuardProtectionNotice.Failed(AdGuardSettingWriteError.Offline, offerWebsite = false), vm.now.notice)
    }

    @Test
    fun `the account switched on doesn't make an old device list proof of protection`() = runTest(dispatcher) {
        adGuard.stored[Account] = false
        val vm = home()
        // Switched off elsewhere, and the list that would show it can't be read.
        adGuard.stored[Device("d1")] = false
        adGuard.devicesFail = true
        vm.refresh()
        advanceUntilIdle()
        val seen = mutableListOf<AdGuardPhoneStatus?>()
        val watch = launch { vm.state.collect { seen += it.phoneStatus(privateDnsOn = true) } }
        adGuard.devicesFail = false
        vm.setProtection(Account, true)
        advanceUntilIdle()
        watch.cancel()
        assertFalse("$seen", AdGuardPhoneStatus.Protected in seen)
        assertEquals("everything was read again", AdGuardPhoneStatus.DeviceOff, vm.status)
    }

    // --- two things at once ---

    @Test
    fun `an old answer on its way doesn't flip the switch back`() = runTest(dispatcher) {
        val vm = home()
        adGuard.readGate = CompletableDeferred()
        vm.refresh()
        advanceUntilIdle()
        val old = adGuard.readGate
        adGuard.readGate = null
        adGuard.calls.clear()

        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        old?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.ServerOff, vm.status)
        assertEquals("what was dropped is read once more", 1, adGuard.lists.size)
        assertFalse(vm.now.refreshing)
    }

    @Test
    fun `an old answer that comes during a change isn't shown under a new period`() = runTest(dispatcher) {
        val vm = home()
        adGuard.readGate = CompletableDeferred()
        vm.refresh()
        advanceUntilIdle()
        val old = adGuard.readGate
        adGuard.readGate = null
        adGuard.changeGate = CompletableDeferred()
        vm.setProtection(Server("s1"), false)
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()

        old?.complete(Unit)
        advanceUntilIdle()
        assertTrue("24 hours' numbers are still marked as old", vm.now.outdated)
        assertNull("and lead nowhere", vm.logFilter(blocked = true, server = null))
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardStatsSpan.Days7, vm.now.totals?.stats?.span)
        assertFalse(vm.now.outdated || vm.now.refreshing || vm.now.loading)
    }

    @Test
    fun `switching on looks at the other switches too before it says protected`() = runTest(dispatcher) {
        // Each time another switch was turned off on the website since Home was read.
        listOf(
            Triple(Account, Device("d1"), AdGuardPhoneStatus.DeviceOff),
            Triple(Server("s1"), Account, AdGuardPhoneStatus.AccountOff),
            Triple(Device("d1"), Server("s1"), AdGuardPhoneStatus.ServerOff),
        ).forEach { (target, meanwhileOff, status) ->
            adGuard.stored.keys.toList().forEach { adGuard.stored[it] = it != target }
            val vm = home()
            adGuard.stored[meanwhileOff] = false
            val seen = mutableListOf<AdGuardPhoneStatus?>()
            val watch = launch { vm.state.collect { seen += it.phoneStatus(privateDnsOn = true) } }
            vm.setProtection(target, true)
            advanceUntilIdle()
            watch.cancel()
            assertEquals("$target", status, vm.status)
            assertFalse("$target: $seen", AdGuardPhoneStatus.Protected in seen)
            assertTrue("$target", vm.now.notice is AdGuardProtectionNotice.Changed)
        }
    }

    @Test
    fun `switched on, but the lists can't be read, isn't protected yet`() = runTest(dispatcher) {
        adGuard.stored[Account] = false
        val vm = home()
        adGuard.devicesFail = true
        vm.setProtection(Account, true)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Connected, vm.status)
    }

    @Test
    fun `accepted but not confirmed is never on, and off stays off`() = runTest(dispatcher) {
        adGuard.stored[Account] = false
        val vm = home()
        adGuard.reread = offline
        vm.setProtection(Account, true)
        advanceUntilIdle()
        assertEquals("known to be off until AdGuard says otherwise", AdGuardPhoneStatus.AccountOff, vm.status)
        assertEquals(AdGuardProtectionNotice.Unsure, vm.now.notice)
    }

    @Test
    fun `a server that may be off has no switch until it is known again`() = runTest(dispatcher) {
        val vm = home()
        adGuard.answer = offline
        adGuard.reread = offline
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertNull(vm.server("s1").switchOn)
        assertNull(vm.server("s1").protection)
        assertEquals(AdGuardPhoneStatus.Connected, vm.status)
        assertEquals(AdGuardProtectionNotice.Unsure, vm.now.notice)
        assertEquals(AdGuardServerProtection.On, vm.server("s2").protection)
    }

    @Test
    fun `reading during a change waits for it and happens once`() = runTest(dispatcher) {
        val vm = home()
        adGuard.changeGate = CompletableDeferred()
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        vm.refresh()
        vm.open(changed = true)
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertEquals("only the change so far", listOf("set id-1 Server(id=s1) false"), adGuard.calls)

        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, adGuard.lists.size)
        assertTrue("with the new period", "counts Days7" in adGuard.calls)
        assertEquals(AdGuardStatsSpan.Days7, vm.now.totals?.stats?.span)
        assertFalse(vm.now.refreshing || vm.now.outdated)
        assertEquals(AdGuardPhoneStatus.ServerOff, vm.status)
    }

    @Test
    fun `one change at a time, and none to what it is already`() = runTest(dispatcher) {
        val vm = home()
        vm.setProtection(Server("s1"), true)
        vm.setProtection(Server("gone"), false)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)

        adGuard.changeGate = CompletableDeferred()
        vm.setProtection(Server("s1"), false)
        vm.setProtection(Server("s2"), false)
        vm.setProtection(Server("s1"), true)
        vm.setProtection(Account, false)
        advanceUntilIdle()
        assertFalse(vm.now.askingAccountOff)
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("set id-1 Server(id=s1) false"), adGuard.changes)
    }

    @Test
    fun `another account ends the change, the question and the undo`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = home(accounts)
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertTrue(vm.now.notice != null)
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        assertNull(vm.now.notice)
        vm.undo()
        vm.open()
        advanceUntilIdle()

        vm.setProtection(Account, false)
        accounts.activate(AccountId("id-1"))
        advanceUntilIdle()
        assertFalse(vm.now.askingAccountOff)
        vm.confirmAccountOff()
        vm.open()
        advanceUntilIdle()

        adGuard.changeGate = CompletableDeferred()
        vm.setProtection(Server("s2"), false)
        advanceUntilIdle()
        accounts.activate(AccountId("id-2"))
        advanceUntilIdle()
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertNull("no message about the account before", vm.now.notice)
        assertNull(vm.now.saving)
        assertTrue("${adGuard.changes}", adGuard.changes.all { "id-1" in it })
    }

    @Test
    fun `a message left on Home is gone after a visit to Settings`() = runTest(dispatcher) {
        // The same switch may have been changed there, or on the website: the old message and its undo would be about the past.
        val vm = home()
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        vm.open()
        assertTrue("after a look at another tab it is still true", vm.now.notice != null)
        vm.open(changed = true)
        assertNull(vm.now.notice)
    }

    @Test
    fun `a message is shown once`() = runTest(dispatcher) {
        val vm = home()
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        vm.consumeNotice()
        assertNull(vm.now.notice)
        vm.undo()
        advanceUntilIdle()
        assertEquals("the undo went with it", 1, adGuard.changes.size)
    }

    // --- protection that wakes a rule against AdGuard itself (measured 2026-12-26) ---

    private val cutsOff = ok<AdGuardServerGate?>(gate("||adguard-dns.io^"))

    @Test
    fun `every way to switch this phone's protection on asks first when a rule blocks AdGuard`() = runTest(dispatcher) {
        adGuard.gates["s1"] = cutsOff
        for (target in listOf(Account, Server("s1"), Device("d1"))) {
            adGuard.stored[target] = false
            val vm = home()
            vm.setProtection(target, true)
            advanceUntilIdle()

            val change = AdGuardProtectionChange(target, true)
            assertEquals("$target", AdGuardProtectionQuestion(change, certain = true), vm.now.askingLockout)
            assertEquals("only looked", listOf("gate id-1 s1"), adGuard.calls)
            assertNull(vm.now.saving)
            assertEquals("the switch is back", false, vm.now.protectionOf(target))

            vm.dismissLockout()
            advanceUntilIdle()
            assertNull(vm.now.askingLockout)
            assertEquals(emptyList<String>(), adGuard.changes)

            vm.setProtection(target, true)
            advanceUntilIdle()
            vm.confirmLockout()
            vm.confirmLockout()
            advanceUntilIdle()
            assertEquals("sent once, not asked again", listOf("set id-1 $target true"), adGuard.changes)
            assertNull(vm.now.askingLockout)
            assertEquals(true, vm.now.protectionOf(target))
        }
    }

    @Test
    fun `the blocked category Software is asked about, and named`() = runTest(dispatcher) {
        adGuard.gates["s1"] = ok(gate().copy(softwareBlocked = true))
        adGuard.stored[Server("s1")] = false
        val vm = home()
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertEquals(AdGuardProtectionQuestion(AdGuardProtectionChange(Server("s1"), true), certain = true, byCategory = true), vm.now.askingLockout)
        assertEquals("signed in with a password", true, adGuard.gateWebsite)
        vm.dismissLockout()

        adGuard.gates["s1"] = ok(gate().copy(softwareBlocked = null))
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertEquals("couldn't be read", AdGuardProtectionQuestion(AdGuardProtectionChange(Server("s1"), true), certain = false), vm.now.askingLockout)
    }

    @Test
    fun `undo switches on too, so it asks`() = runTest(dispatcher) {
        adGuard.gates["s1"] = cutsOff
        val vm = home()
        vm.setProtection(Server("s1"), false)
        advanceUntilIdle()
        assertTrue("switching off looks at nothing", adGuard.calls.none { it.startsWith("gate") })
        vm.undo()
        advanceUntilIdle()
        assertEquals(AdGuardProtectionChange(Server("s1"), true), vm.now.askingLockout?.change)
        assertEquals(1, adGuard.changes.size)
    }

    @Test
    fun `what isn't about this phone is switched on without a look`() = runTest(dispatcher) {
        adGuard.gates["s1"] = cutsOff
        adGuard.gates["s2"] = cutsOff
        adGuard.stored[Server("s2")] = false
        val other = home()
        other.setProtection(Server("s2"), true)
        advanceUntilIdle()
        assertEquals(listOf("set id-1 Server(id=s2) true"), adGuard.changes)
        assertTrue("the phone is on s1", adGuard.calls.none { it.startsWith("gate") })

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = "d1.d.adguard-dns.com")
        adGuard.stored[Server("s1")] = false
        val elsewhere = home()
        elsewhere.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertTrue("the phone uses another provider", adGuard.calls.none { it.startsWith("gate") })
        assertEquals(true, adGuard.stored[Server("s1")])
    }

    @Test
    fun `without the device list this phone may be behind any server`() = runTest(dispatcher) {
        adGuard.devicesFail = true
        adGuard.stored[Server("s2")] = false
        adGuard.gates["s2"] = cutsOff
        val vm = home()
        vm.setProtection(Server("s2"), true)
        advanceUntilIdle()
        assertEquals(AdGuardProtectionChange(Server("s2"), true), vm.now.askingLockout?.change)
    }

    @Test
    fun `rules that can't be read are asked about, but not without a connection`() = runTest(dispatcher) {
        adGuard.stored[Server("s1")] = false
        for (unreadable in listOf(failure(500), offline, ok(null))) {
            adGuard.gates["s1"] = unreadable
            val vm = home()
            vm.setProtection(Server("s1"), true)
            advanceUntilIdle()
            assertEquals("$unreadable", false, vm.now.askingLockout?.certain)
        }
        // Nothing could be sent at all: the change fails the same way, and says so.
        val nowhere: ApiResult<Nothing> = ApiResult.NetworkFailure(UnknownHostException())
        adGuard.gates["s1"] = nowhere
        adGuard.answer = nowhere
        adGuard.applies = false
        adGuard.reread = nowhere
        val vm = home()
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertNull(vm.now.askingLockout)
        assertEquals(AdGuardSettingWriteError.Offline, (vm.now.notice as AdGuardProtectionNotice.Failed).error)
    }

    @Test
    fun `the look waits for a change to the same server`() = runTest(dispatcher) {
        adGuard.stored[Server("s1")] = false
        val vm = home()
        val rulesBeingSaved = CompletableDeferred<Unit>()
        launch { writes.run(AccountId("id-1"), "s1") { rulesBeingSaved.await() } }
        advanceUntilIdle()
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
        assertEquals("a second tap waits", AdGuardProtectionChange(Server("s1"), true), vm.now.saving)
        adGuard.gates["s1"] = cutsOff
        rulesBeingSaved.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardProtectionChange(Server("s1"), true), vm.now.askingLockout?.change)
    }

    @Test
    fun `another account ends the question about a lockout`() = runTest(dispatcher) {
        adGuard.gates["s1"] = cutsOff
        adGuard.stored[Server("s1")] = false
        val accounts = accounts()
        val vm = home(accounts)
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        assertNull(vm.now.askingLockout)
        vm.confirmLockout()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `a server that filters nothing takes the promise from the phone and from its own card`() = runTest(dispatcher) {
        adGuard.filtersNothing = setOf("s1")
        val vm = home()
        assertEquals(AdGuardPhoneStatus.NothingOn, vm.status)
        assertEquals(AdGuardServerProtection.NothingOn, vm.server("s1").protection)
        assertEquals("its switch is still on", true, vm.server("s1").switchOn)
        assertEquals(AdGuardServerProtection.On, vm.server("s2").protection)
    }

    @Test
    fun `lists that couldn't be read don't skip the question`() = runTest(dispatcher) {
        // Which server the phone is on isn't known: then rather one question too many.
        adGuard.stored[Account] = false
        adGuard.devicesFail = true
        val noDevices = home()
        noDevices.setProtection(Account, true)
        advanceUntilIdle()
        assertEquals(AdGuardProtectionQuestion(AdGuardProtectionChange(Account, true), certain = false), noDevices.now.askingLockout)
        assertEquals("nothing to look at", emptyList<String>(), adGuard.calls)

        // The device says which server it is on, also without the list of servers.
        adGuard.devicesFail = false
        adGuard.serversFail = true
        adGuard.gates["s1"] = cutsOff
        val noServers = home()
        noServers.setProtection(Account, true)
        advanceUntilIdle()
        assertEquals(AdGuardProtectionChange(Account, true), noServers.now.askingLockout?.change)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `while another switch is off the rules go on sleeping, so the question only says may`() = runTest(dispatcher) {
        adGuard.gates["s1"] = cutsOff
        adGuard.stored[Account] = false
        adGuard.stored[Server("s1")] = false
        val vm = home()
        vm.setProtection(Account, true)
        advanceUntilIdle()
        assertEquals(false, vm.now.askingLockout?.certain)
        vm.dismissLockout()
        vm.setProtection(Server("s1"), true)
        advanceUntilIdle()
        assertEquals(false, vm.now.askingLockout?.certain)
    }
}
