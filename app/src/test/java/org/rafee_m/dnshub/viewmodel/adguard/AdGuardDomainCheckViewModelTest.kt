package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardDomainVerdict
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionPart

/** User rules → Check a domain (plan 2026-12-27-adguard-check-domain, Task 3). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardDomainCheckViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun device(id: String, name: String, protected: Boolean? = true) =
        AdGuardDevice(id, name, AdGuardDeviceType.Android, "s1", protected, PrivateDnsHostname.parse("$id.d.adguard-dns.com"))

    private val laptop = device("d2", "Laptop")
    private val pixel = device("d1", "Pixel")
    private val nothing = AdGuardDomainCheck(AdGuardLogResult.Processed)
    private val byRule = AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.UserRule, rule = "||example.net^")

    private inner class FakeCalls : AdGuardDomainCheckCalls {
        val sent = mutableListOf<String>()
        var devices: ApiResult<List<AdGuardDevice>> = ApiResult.Success(listOf(laptop, pixel), 200)
        var devicesGate: CompletableDeferred<Unit>? = null
        var answer: ApiResult<AdGuardDomainCheck> = ApiResult.Success(byRule, 200)
        var gate: CompletableDeferred<Unit>? = null

        /** How long AdGuard takes; the clock of `runTest` is virtual, so nobody waits. */
        var takes = 0L
        var settings: ApiResult<AdGuardServerSettingsSnapshot> = ApiResult.Success(AdGuardServerSettingsSnapshot(protectionEnabled = true), 200)
        var device: ApiResult<AdGuardDevice> = ApiResult.Success(pixel, 200)
        var account: ApiResult<Boolean?> = ApiResult.Success(true, 200)

        override suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>> {
            sent += "devices:${account.value}:$serverId"
            val result = devices
            devicesGate?.await()
            return result
        }

        override suspend fun check(account: AccountId, deviceId: String, domain: String): ApiResult<AdGuardDomainCheck> {
            sent += "check:${account.value}:$deviceId:$domain"
            val result = answer
            gate?.await()
            delay(takes)
            return result
        }

        var settingsTake = 0L
        override suspend fun settings(account: AccountId, serverId: String) = settings.also {
            sent += "settings"
            delay(settingsTake)
        }
        override suspend fun device(account: AccountId, deviceId: String) = device.also { sent += "device" }
        var requests: ApiResult<AdGuardUsage?> = ApiResult.Success(AdGuardUsage(5, 300_000), 200)
        var requestsGate: CompletableDeferred<Unit>? = null
        override suspend fun requestUsage(account: AccountId): ApiResult<AdGuardUsage?> {
            sent += "limit"
            requestsGate?.await()
            return requests
        }

        override suspend fun accountProtected(account: AccountId) = this.account.also { sent += "account" }

        override suspend fun blocklists(account: AccountId): ApiResult<List<AdGuardBlocklist>> {
            sent += "blocklists"
            return ApiResult.Success(listOf(AdGuardBlocklist("adguard_dns_filter", "AdGuard DNS filter")), 200)
        }

        override suspend fun services(account: AccountId): ApiResult<List<AdGuardWebService>> {
            sent += "services"
            return ApiResult.Success(listOf(AdGuardWebService("facebook", "Facebook")), 200)
        }
    }

    private val calls = FakeCalls()
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null))
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun accounts(credential: AdGuardCredential = password): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(AccountId("id-1"), "s1", "Default")
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardDomainCheckViewModel(accounts, calls, phone)

    private val AdGuardDomainCheckViewModel.answer get() = state.value.answer
    private fun checks() = calls.sent.count { it.startsWith("check:") }

    // --- opening ---

    @Test
    fun `a used-up month comes before any answer, whenever it is known`() = runTest(dispatcher) {
        calls.requests = ApiResult.Success(AdGuardUsage(300_000, 300_000), 200)
        calls.requestsGate = CompletableDeferred()
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.type("example.net")
        vm.check()
        advanceUntilIdle()
        assertEquals("nobody waits for the limit", AdGuardDomainVerdict.Answer(byRule), vm.state.value.shownAnswer?.verdict)

        calls.requestsGate?.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.state.value.shownAnswer?.verdict is AdGuardDomainVerdict.RequestsUsedUp)
        vm.type("example.com")
        vm.check()
        advanceUntilIdle()
        assertTrue(vm.state.value.shownAnswer?.verdict is AdGuardDomainVerdict.RequestsUsedUp)
        assertEquals("read once for the visit, not for each check", 1, calls.sent.count { it == "limit" })
    }

    @Test
    fun `opening reads the devices and checks nothing`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()
        assertEquals(setOf("devices:id-1:s1", "limit"), calls.sent.toSet())
        assertEquals(2, calls.sent.size)
        assertEquals(listOf(laptop, pixel), vm.state.value.devices)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `this phone's device is chosen, else the first one`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals("d2", vm.state.value.device?.id)
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
        advanceUntilIdle()
        assertEquals("d1", vm.state.value.device?.id)
        assertEquals("d1", vm.state.value.thisPhone)
        vm.choose("d2")
        assertEquals("d2", vm.state.value.device?.id)
    }

    @Test
    fun `a server without devices says so`() = runTest(dispatcher) {
        calls.devices = ApiResult.Success(emptyList(), 200)
        val vm = viewModel(accounts())
        vm.open()
        vm.type("example.net")
        advanceUntilIdle()
        assertEquals(emptyList<AdGuardDevice>(), vm.state.value.devices)
        assertFalse(vm.state.value.canCheck)
        vm.check()
        advanceUntilIdle()
        assertEquals(0, checks())
    }

    @Test
    fun `devices that can't be read are an error and not an empty server`() = runTest(dispatcher) {
        calls.devices = ApiResult.NetworkFailure(IOException("offline"))
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertNull(vm.state.value.devices)
        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        calls.devices = ApiResult.Success(listOf(pixel), 200)
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals("d1", vm.state.value.device?.id)
    }

    @Test
    fun `a chosen device that is gone gives way to one that exists`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.choose("d1")
        calls.devices = ApiResult.Success(listOf(laptop), 200)
        vm.open()
        advanceUntilIdle()
        assertEquals("d2", vm.state.value.device?.id)
    }

    // --- checking ---

    private suspend fun TestScope.opened(accounts: AccountRepository? = null, typed: String = "example.net") =
        viewModel(accounts ?: accounts()).also {
            it.open()
            it.type(typed)
            advanceUntilIdle()
            calls.sent.clear()
        }

    @Test
    fun `a blocked name costs one request`() = runTest(dispatcher) {
        val vm = opened(typed = " https://Example.net/a ")
        vm.check()
        advanceUntilIdle()
        assertEquals(listOf("check:id-1:d2:example.net"), calls.sent)
        assertEquals(AdGuardDomainAnswer("example.net", "d2", AdGuardDomainVerdict.Answer(byRule)), vm.answer)
        assertFalse(vm.state.value.checking)
    }

    @Test
    fun `nothing blocked looks at the three switches`() = runTest(dispatcher) {
        calls.answer = ApiResult.Success(nothing, 200)
        calls.device = ApiResult.Success(pixel.copy(protectionEnabled = false), 200)
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertEquals(setOf("check:id-1:d2:example.net", "settings", "device", "account"), calls.sent.toSet())
        assertEquals(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Device), vm.answer?.verdict)
    }

    @Test
    fun `switches that can't be read don't hide the answer`() = runTest(dispatcher) {
        calls.answer = ApiResult.Success(nothing, 200)
        calls.settings = ApiResult.NetworkFailure(IOException())
        calls.device = ApiResult.ServerFailure(500, emptyList())
        calls.account = ApiResult.ServerFailure(401, emptyList())
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertEquals(AdGuardDomainVerdict.Answer(nothing, protectionUnknown = true), vm.answer?.verdict)
    }

    @Test
    fun `a name that Access refuses is told apart from a failure`() = runTest(dispatcher) {
        calls.answer = ApiResult.ServerFailure(503, emptyList())
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertNull(vm.answer)
        assertEquals(AdGuardDomainCheckError.Unknown, vm.state.value.failure)

        calls.settings = ApiResult.Success(
            AdGuardServerSettingsSnapshot(
                access = AdGuardServerSettingsSnapshot.Access(
                    enabled = true, allowedClients = emptyList(), blockedClients = emptyList(), blockedDomainRules = listOf("||example.net^"),
                ),
            ),
            200,
        )
        vm.check()
        advanceUntilIdle()
        assertEquals(AdGuardDomainVerdict.RefusedByAccess, vm.answer?.verdict)
        assertNull(vm.state.value.failure)
    }

    private fun access(domains: List<String> = emptyList(), clients: List<String> = emptyList()) = ApiResult.Success(
        AdGuardServerSettingsSnapshot(
            protectionEnabled = true,
            access = AdGuardServerSettingsSnapshot.Access(true, allowedClients = emptyList(), blockedClients = clients, blockedDomainRules = domains),
        ),
        200,
    )

    // Live 2026-12-27: for a name that Access refuses AdGuard answers 503 after 30 seconds, long after the app has stopped waiting.

    @Test
    fun `a name that Access refuses is told without waiting for AdGuard to give up`() = runTest(dispatcher) {
        calls.takes = 30_000
        calls.answer = ApiResult.ServerFailure(503, emptyList())
        calls.settings = access(domains = listOf("||example.net^"))
        val vm = opened()
        val start = testScheduler.currentTime
        vm.check()
        while (vm.state.value.checking) testScheduler.advanceTimeBy(100)
        assertEquals(AdGuardDomainVerdict.RefusedByAccess, vm.answer?.verdict)
        assertTrue("after ${testScheduler.currentTime - start} ms", testScheduler.currentTime - start < 5_000)
    }

    @Test
    fun `a server that refuses every client says that it can't be checked`() = runTest(dispatcher) {
        calls.takes = 30_000
        calls.settings = access(clients = listOf("0.0.0.0/0", "::/0"))
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertEquals(AdGuardDomainVerdict.ClientsRefused, vm.answer?.verdict)
    }

    @Test
    fun `a slow answer that Access doesn't explain is waited for`() = runTest(dispatcher) {
        calls.takes = 9_000
        calls.settings = access(domains = listOf("||example.org^"))
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertEquals(AdGuardDomainVerdict.Answer(byRule), vm.answer?.verdict)
        assertEquals(1, checks())
    }

    @Test
    fun `an answer that is there doesn't wait for the settings`() = runTest(dispatcher) {
        calls.takes = 4_000
        calls.settingsTake = 15_000
        val vm = opened()
        val start = testScheduler.currentTime
        vm.check()
        while (vm.state.value.checking) testScheduler.advanceTimeBy(100)
        assertEquals(AdGuardDomainVerdict.Answer(byRule), vm.answer?.verdict)
        assertTrue(testScheduler.currentTime - start < 5_000)
    }

    @Test
    fun `a sign-in that ends takes the name and the answer with it`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts)
        vm.check()
        advanceUntilIdle()
        accounts.signOut(AccountId("id-1"))
        advanceUntilIdle()
        assertEquals("", vm.state.value.typed)
        assertNull(vm.answer)
    }

    @Test
    fun `AdGuard not answering in time isn't called offline`() = runTest(dispatcher) {
        calls.takes = 15_000
        calls.answer = ApiResult.NetworkFailure(SocketTimeoutException("timeout"))
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertEquals(AdGuardDomainCheckError.Unknown, vm.state.value.failure)
    }

    @Test
    fun `what isn't a name is never sent`() = runTest(dispatcher) {
        val vm = opened(typed = "a b")
        vm.check()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.sent)
        assertTrue(vm.state.value.invalid)
        vm.type("a b.")
        assertFalse("the message goes once the text changes", vm.state.value.invalid)
    }

    @Test
    fun `a second tap while it is checking does nothing`() = runTest(dispatcher) {
        calls.gate = CompletableDeferred()
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        vm.check()
        advanceUntilIdle()
        assertTrue(vm.state.value.checking)
        assertEquals(1, checks())
    }

    @Test
    fun `offline keeps the name and says so`() = runTest(dispatcher) {
        calls.answer = ApiResult.NetworkFailure(IOException("offline"))
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        assertEquals("example.net", vm.state.value.typed)
        assertEquals(AdGuardDomainCheckError.Offline, vm.state.value.failure)
    }

    @Test
    fun `a device removed elsewhere is named, and the list read again`() = runTest(dispatcher) {
        calls.answer = ApiResult.ServerFailure(404, emptyList())
        val vm = opened()
        calls.devices = ApiResult.Success(listOf(pixel), 200)
        vm.check()
        advanceUntilIdle()
        assertEquals(AdGuardDomainCheckError.DeviceGone, vm.state.value.failure)
        assertEquals("d1", vm.state.value.device?.id)
    }

    // --- an answer belongs to its name, device, server and account ---

    @Test
    fun `typing or another device takes the old answer away`() = runTest(dispatcher) {
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        vm.type("example.org")
        assertNull(vm.answer)
        vm.check()
        advanceUntilIdle()
        assertEquals("example.org", vm.answer?.domain)
        vm.choose("d1")
        assertNull(vm.answer)
    }

    @Test
    fun `an answer that comes after the name was changed is dropped`() = runTest(dispatcher) {
        val late = CompletableDeferred<Unit>()
        calls.gate = late
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        vm.type("example.org")
        assertFalse(vm.state.value.checking)
        late.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.answer)
    }

    @Test
    fun `an answer for a server that isn't configured any more is dropped`() = runTest(dispatcher) {
        val late = CompletableDeferred<Unit>()
        calls.gate = late
        val accounts = accounts()
        val vm = opened(accounts)
        vm.check()
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        late.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.answer)
        vm.open()
        assertNull("the devices of the other server aren't shown either", vm.state.value.devices)
        assertEquals("", vm.state.value.typed)
        assertFalse(vm.state.value.checking)
    }

    @Test
    fun `an API key never checks`() = runTest(dispatcher) {
        val vm = opened(accounts(AdGuardCredential.ApiKey("key")))
        vm.check()
        advanceUntilIdle()
        assertEquals(0, checks())
    }

    // --- names ---

    @Test
    fun `the list's name is read once, and only when a list blocks`() = runTest(dispatcher) {
        calls.answer = ApiResult.Success(AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.Blocklist, "adguard_dns_filter"), 200)
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        vm.type("example.org")
        vm.check()
        advanceUntilIdle()
        assertEquals("AdGuard DNS filter", vm.state.value.names.blocklists["adguard_dns_filter"])
        assertEquals(1, calls.sent.count { it == "blocklists" })
        assertEquals(0, calls.sent.count { it == "services" })
    }

    // --- leaving ---

    @Test
    fun `back from where it is set the name is still there, the old answer isn't`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose("d1")
        vm.check()
        advanceUntilIdle()
        vm.leaveToChange()
        assertTrue("it stays while the page slides away", vm.answer != null)
        vm.open()
        assertNull(vm.answer)
        assertEquals("example.net", vm.state.value.typed)
        assertEquals("d1", vm.state.value.device?.id)
    }

    @Test
    fun `turning the phone keeps the answer`() = runTest(dispatcher) {
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        vm.open()
        advanceUntilIdle()
        assertEquals("example.net", vm.answer?.domain)
    }

    @Test
    fun `closing the page forgets which site was looked up`() = runTest(dispatcher) {
        calls.gate = CompletableDeferred()
        val vm = opened()
        vm.check()
        advanceUntilIdle()
        vm.leave()
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertNull("an answer nobody waits for any more", vm.answer)
        vm.open()
        assertEquals("", vm.state.value.typed)
        assertNull(vm.answer)
        assertFalse(vm.state.value.checking)
        assertFalse("example.net" in opened().state.value.toString())
    }
}
