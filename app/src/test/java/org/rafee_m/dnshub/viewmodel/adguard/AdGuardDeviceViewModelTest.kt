package org.rafee_m.dnshub.viewmodel.adguard

import java.io.InputStream
import java.io.IOException
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDedicatedAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceAddresses
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceChange
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceDetail
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.AdGuardSecretAddress
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.gate
import org.rafee_m.dnshub.data.dns.DnsConfigurationResult
import org.rafee_m.dnshub.data.provider.DnsProviderCatalog
import org.rafee_m.dnshub.data.provider.DnsProviderSelection
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardMonth
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneDeviceUse
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardRequestLimit
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate

/**
 * One AdGuard device's page (plan 2026-12-13-adguard-devices-and-phone-use, Task 4b), on a real account store with
 * fake storage, fake AdGuard calls, a fake phone setting and a fake Private DNS writer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardDeviceViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun detail(
        name: String = "Pixel",
        type: AdGuardDeviceType = AdGuardDeviceType.Android,
        server: String = "s1",
        protection: Boolean = true,
        dohPassword: Boolean? = false,
        dohPasswordOnly: Boolean? = false,
    ) = AdGuardDeviceDetail(
        AdGuardDevice(
            "d1", name, type, server, protection, PrivateDnsHostname.parse("d1.d.adguard-dns.com"), dohPassword, dohPasswordOnly,
        ),
        AdGuardDeviceAddresses(
            dnsOverTls = "tls://d1.d.adguard-dns.com",
            dnsOverHttps = "https://d.adguard-dns.com/dns-query/d1",
            dnsOverQuic = "quic://d1.d.adguard-dns.com",
        ),
        dohWithPassword = secret(1).takeIf { dohPassword == true },
    )

    private fun secret(number: Int) = AdGuardSecretAddress("https://d1:pw$number@d.adguard-dns.com/dns-query")

    private fun settings(rules: List<String> = emptyList()) = AdGuardServerSettingsSnapshot(
        userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = true, rules = rules),
        access = AdGuardServerSettingsSnapshot.Access(
            enabled = false,
            allowedClients = emptyList(),
            blockedClients = emptyList(),
            blockedDomainRules = emptyList(),
        ),
    )

    private val servers = listOf(
        AdGuardServer("s1", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true),
        AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = true),
    )

    private inner class FakeCalls : AdGuardDevicePageCalls {
        /** What AdGuard holds; writes change it, so a re-read shows them as the real server does. */
        var stored: AdGuardDeviceDetail? = detail()
        var detailResult: (() -> ApiResult<AdGuardDeviceDetail>)? = null
        var writeResult: ApiResult<Unit> = ApiResult.Success(Unit, 200)
        var writeGate: CompletableDeferred<Unit>? = null
        var detailGate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()

        /** Lets one read take its answer now and deliver it later, as a slow network does. */
        var detailTaken: ((AdGuardDeviceDetail?) -> Pair<AdGuardDeviceDetail?, CompletableDeferred<Unit>>)? = null

        override suspend fun detail(account: AccountId, deviceId: String): ApiResult<AdGuardDeviceDetail> {
            calls += "detail:${account.value}:$deviceId"
            detailTaken?.invoke(stored)?.let { (taken, gate) ->
                gate.await()
                return ApiResult.Success(requireNotNull(taken), 200)
            }
            detailGate?.await()
            detailResult?.let { return it() }
            return stored?.let { ApiResult.Success(it, 200) } ?: ApiResult.ServerFailure(404, emptyList())
        }

        override suspend fun dedicatedAddresses(account: AccountId, deviceId: String) =
            ApiResult.Success(AdGuardDedicatedAddresses(emptyList(), listOf("2001:db8::d1")), 200)
                .also { calls += "dedicated:$deviceId" }

        override suspend fun lastActivity(account: AccountId): ApiResult<Map<String, Long>> {
            calls += "activity"
            return ApiResult.Success(mapOf("d1" to 1_000L, "d2" to 2_000L), 200)
        }

        var countsResult: ApiResult<Map<String, AdGuardCounts>> = ApiResult.Success(mapOf("d1" to AdGuardCounts(2_412, 17)), 200)
        var protocolResult: ApiResult<String?> = ApiResult.Success("DOT", 200)

        override suspend fun counts(account: AccountId): ApiResult<Map<String, AdGuardCounts>> {
            calls += "counts"
            return countsResult
        }

        override suspend fun lastProtocol(account: AccountId, deviceId: String): ApiResult<String?> {
            calls += "protocol:$deviceId"
            return protocolResult
        }

        override suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>> {
            calls += "servers"
            return ApiResult.Success(serversNow, 200)
        }

        var serversNow = servers
        var accountOn: ApiResult<Boolean?> = ApiResult.Success(true, 200)

        var requests: ApiResult<AdGuardUsage?> = ApiResult.Success(AdGuardUsage(5, 300_000), 200)
        override suspend fun requestUsage(account: AccountId) = requests.also { calls += "limit" }

        override suspend fun isAccountProtected(account: AccountId): ApiResult<Boolean?> {
            calls += "account switch"
            return accountOn
        }

        override suspend fun setProtection(account: AccountId, deviceId: String, enabled: Boolean): ApiResult<Unit> {
            calls += "protection:$deviceId:$enabled"
            writeGate?.await()
            if (writeResult is ApiResult.Success) {
                stored = stored?.let { it.copy(device = it.device.copy(protectionEnabled = enabled)) }
            }
            return writeResult
        }

        override suspend fun setDohPasswordOnly(account: AccountId, deviceId: String, only: Boolean): ApiResult<Unit> {
            calls += "only:$deviceId:$only"
            writeGate?.await()
            if (writeResult is ApiResult.Success && applies) {
                stored = stored?.let { it.copy(device = it.device.copy(dohPasswordOnly = only)) }
            }
            return writeResult
        }

        var profile: ApiResult<ByteArray> = ApiResult.Success(byteArrayOf(1, 2, 3), 200)

        override suspend fun appleProfile(account: AccountId, deviceId: String): ApiResult<ByteArray> {
            calls += "profile:$deviceId"
            return profile
        }

        private var passwords = 1

        private suspend fun password(name: String, change: (AdGuardDeviceDetail) -> AdGuardDeviceDetail): ApiResult<Unit> {
            calls += "$name:d1"
            writeGate?.await()
            if (writeResult is ApiResult.Success && applies) stored = stored?.let(change)
            return writeResult
        }

        override suspend fun enableDohPassword(account: AccountId, deviceId: String) = password("password on") {
            it.copy(device = it.device.copy(dohPassword = true), dohWithPassword = secret(passwords))
        }

        // As measured: it switches "Deny other protocols" off too.
        override suspend fun disableDohPassword(account: AccountId, deviceId: String) = password("password off") {
            it.copy(device = it.device.copy(dohPassword = false, dohPasswordOnly = false), dohWithPassword = null)
        }

        override suspend fun resetDohPassword(account: AccountId, deviceId: String) =
            password("password new") { it.copy(dohWithPassword = secret(++passwords)) }

        /** AdGuard also answers 200 to a change it doesn't make. */
        var applies = true

        override suspend fun change(account: AccountId, deviceId: String, change: AdGuardDeviceChange): ApiResult<Unit> {
            calls += "change:$deviceId:$change"
            writeGate?.await()
            if (writeResult is ApiResult.Success) {
                stored = stored?.let { current ->
                    val device = when (change) {
                        is AdGuardDeviceChange.Name -> current.device.copy(name = change.name.trim())
                        is AdGuardDeviceChange.Type -> current.device.copy(type = change.type)
                        is AdGuardDeviceChange.Server -> current.device.copy(serverId = change.serverId)
                    }
                    current.copy(device = device)
                }
            }
            return writeResult
        }

        val settings = mutableMapOf("s1" to settings(), "s2" to settings())
        var settingsGate: CompletableDeferred<Unit>? = null

        override suspend fun gate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?> {
            calls += "settings:$serverId"
            settingsGate?.await()
            return settings[serverId]?.let { ApiResult.Success(it.gate(website), 200) } ?: ApiResult.ServerFailure(500, emptyList())
        }

        override suspend fun remove(account: AccountId, deviceId: String): ApiResult<Unit> {
            calls += "remove:$deviceId"
            writeGate?.await()
            if (writeResult is ApiResult.Success) stored = null
            return writeResult
        }
    }

    private inner class FakeWriter : AdGuardPhoneDnsWriter {
        var result: DnsConfigurationResult =
            DnsConfigurationResult.Changed(DnsProviderSelection.Enhanced(DnsProviderCatalog.ADGUARD_ACCOUNT), true)
        var gate: CompletableDeferred<Unit>? = null
        val written = mutableListOf<String>()

        override suspend fun useOnThisPhone(host: PrivateDnsHostname): DnsConfigurationResult {
            written += host.ascii
            gate?.await()
            if (result is DnsConfigurationResult.Changed) {
                phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = host.ascii)
            }
            return result
        }
    }

    private inner class FakeFiles : AdGuardDocuments {
        var works = true
        val written = mutableListOf<Pair<String, List<Byte>>>()

        val discarded = mutableListOf<String>()

        override suspend fun read(source: String, max: Int) = error("not used here")

        override suspend fun discard(destination: String) {
            discarded += destination
        }

        override suspend fun write(destination: String, content: ByteArray): Boolean {
            if (works) written += destination to content.toList()
            return works
        }

        override suspend fun write(destination: String, content: InputStream) = error("not used here")
    }

    private val files = FakeFiles()
    private val calls = FakeCalls()
    private val writer = FakeWriter()
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null))

    private suspend fun accounts(credential: AdGuardCredential = AdGuardCredential.ApiKey("key")): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(
            DnsService.ADGUARD,
            "me@example.com",
            AccountCredential.AdGuard(credential),
            activate = true,
            target = null,
        )
        setProfile(AccountId("id-1"), "s1", "Default")
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardDeviceViewModel(accounts, calls, phone, writer, files, "api.adguard-dns.io")

    private suspend fun opened(): AdGuardDeviceViewModel = viewModel(accounts()).also {
        it.open("d1")
        dispatcher.scheduler.advanceUntilIdle()
    }

    private fun writes() = calls.calls.filter { it.substringBefore(":") in setOf("protection", "change", "remove", "only", "password on", "password off", "password new") }

    // --- loading ---

    @Test
    fun `opening reads the device, its addresses, activity and the servers once`() = runTest(dispatcher) {
        val vm = opened()

        val state = vm.state.value
        assertEquals(detail(), state.detail)
        assertEquals(listOf("2001:db8::d1"), state.dedicated?.ipv6)
        assertEquals(1_000L, state.lastActivityMillis)
        assertTrue(state.activityKnown)
        assertEquals(servers, state.servers)
        assertFalse(state.loading)
        assertEquals(
            listOf("activity", "counts", "dedicated:d1", "detail:id-1:d1", "limit", "protocol:d1", "servers"),
            calls.calls.sorted(),
        )
    }

    @Test
    fun `opening the same device again reads it again, keeping the page meanwhile`() = runTest(dispatcher) {
        val vm = opened()
        calls.stored = detail(name = "Renamed on the website")

        vm.open("d1")
        assertTrue(vm.state.value.refreshing)
        assertEquals("Pixel", vm.state.value.detail?.device?.name)
        advanceUntilIdle()

        assertEquals("Renamed on the website", vm.state.value.detail?.device?.name)
        assertFalse(vm.state.value.refreshing)
    }

    @Test
    fun `after a removal the same page starts afresh instead of leaving again`() = runTest(dispatcher) {
        val vm = opened()
        vm.askRemove()
        vm.confirmRemove()
        advanceUntilIdle()
        assertTrue(vm.state.value.removed)
        calls.stored = detail()

        vm.open("d1")
        advanceUntilIdle()

        assertFalse(vm.state.value.removed)
        assertEquals("Pixel", vm.state.value.detail?.device?.name)
    }

    @Test
    fun `another device opens with its own answers`() = runTest(dispatcher) {
        val vm = opened()

        vm.open("d2")
        advanceUntilIdle()

        assertTrue("detail:id-1:d2" in calls.calls)
        assertEquals("d2", vm.state.value.deviceId)
    }

    @Test
    fun `a removed device says so`() = runTest(dispatcher) {
        calls.stored = null

        val vm = opened()

        assertTrue(vm.state.value.gone)
        assertNull(vm.state.value.detail)
    }

    @Test
    fun `offline shows the error and keeps nothing stale`() = runTest(dispatcher) {
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }

        val vm = opened()

        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        assertNull(vm.state.value.detail)
    }

    @Test
    fun `a refused credential asks to sign in again`() = runTest(dispatcher) {
        calls.detailResult = { ApiResult.ServerFailure(401, emptyList()) }

        assertEquals(AdGuardLoadError.SignedOut, opened().state.value.error)
    }

    @Test
    fun `an answer for a device no longer shown is dropped`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        val gate = CompletableDeferred<Unit>()
        calls.detailGate = gate
        vm.open("d1")
        advanceUntilIdle()

        calls.detailGate = null
        calls.stored = detail(name = "Laptop")
        vm.open("d2")
        advanceUntilIdle()
        calls.stored = detail(name = "Stale")
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("Laptop", vm.state.value.detail?.device?.name)
        assertEquals("d2", vm.state.value.deviceId)
    }

    // --- numbers and protocol ---

    @Test
    fun `it shows what the device did in the last 24 hours, and those requests in Logs`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardCounts(2_412, 17), vm.state.value.counts)
        assertEquals("DOT", vm.state.value.protocol)
        assertEquals(
            AdGuardLogFilter(
                period = AdGuardLogPeriod.Last(AdGuardLogRange.Hours24),
                // Whatever server it was on: its number counts them all.
                servers = AdGuardLogServers.All,
                devices = mapOf("d1" to "Pixel"),
            ),
            vm.state.value.logFilter,
        )
    }

    @Test
    fun `no row for the device is zero requests, a failed read is nothing at all`() = runTest(dispatcher) {
        calls.countsResult = ApiResult.Success(emptyMap(), 200)
        calls.protocolResult = ApiResult.Success(null, 200)
        val vm = opened()
        assertEquals(AdGuardCounts(0, 0), vm.state.value.counts)
        assertNull(vm.state.value.protocol)

        calls.countsResult = ApiResult.ServerFailure(500, emptyList())
        calls.protocolResult = ApiResult.ServerFailure(500, emptyList())
        vm.open("d2")
        advanceUntilIdle()
        assertNull(vm.state.value.counts)
        assertNull(vm.state.value.error)
    }

    // --- a device closed to Private DNS ("Deny other protocols") ---

    @Test
    fun `it doesn't protect this phone, but any other device keeps its claim`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = viewModel(accounts(AdGuardCredential.OAuth("a", "r", Long.MAX_VALUE)))
        vm.open("d1")
        advanceUntilIdle()
        assertTrue("reached with the password address it is protected", vm.state.value.isProtected)

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
        advanceUntilIdle()
        assertFalse(vm.state.value.isProtected)
        assertTrue(vm.state.value.closedToPrivateDns)

        calls.stored = detail(dohPasswordOnly = null)
        vm.refresh()
        advanceUntilIdle()
        assertFalse("not known is no promise", vm.state.value.isProtected)
        assertFalse(vm.state.value.closedToPrivateDns)
    }

    @Test
    fun `this phone isn't pointed at it`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()

        vm.useOnThisPhone()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), writer.written)
    }

    @Test
    fun `allowing the other protocols is sent once, and the device read afterwards decides`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()
        calls.writeGate = CompletableDeferred()

        vm.allowOtherProtocols()
        vm.allowOtherProtocols()
        advanceUntilIdle()
        assertEquals(AdGuardDeviceAction.Doh, vm.state.value.working)
        assertTrue("the words wait for the answer", vm.state.value.closedToPrivateDns)
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("only:d1:false"), writes())
        assertFalse(vm.state.value.closedToPrivateDns)
        assertEquals(AdGuardDeviceNotice.OthersAllowed, vm.state.value.notice)
        assertNull(vm.state.value.working)
    }

    @Test
    fun `a 200 that changed nothing is a failure, and a refusal says why`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()
        calls.applies = false

        vm.allowOtherProtocols()
        advanceUntilIdle()
        assertTrue(vm.state.value.closedToPrivateDns)
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Unknown), vm.state.value.notice)

        vm.consumeNotice()
        calls.writeResult = ApiResult.NetworkFailure(UnknownHostException("offline"))
        vm.allowOtherProtocols()
        advanceUntilIdle()
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Offline), vm.state.value.notice)
    }

    @Test
    fun `sent, but AdGuard couldn't be asked again - said so, and nothing is promised`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }

        vm.allowOtherProtocols()
        advanceUntilIdle()

        assertEquals(AdGuardDeviceNotice.NotConfirmed, vm.state.value.notice)
        assertTrue("it may still be closed, so nothing is offered that needs it open", vm.state.value.closedToPrivateDns)
    }

    @Test
    fun `denying that couldn't be checked counts as done - this phone isn't pointed at the device`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }

        vm.setDenyOthers(true)
        vm.confirmDoh()
        advanceUntilIdle()
        vm.useOnThisPhone()
        advanceUntilIdle()

        assertEquals(AdGuardDeviceNotice.NotConfirmed, vm.state.value.notice)
        assertTrue(vm.state.value.closedToPrivateDns)
        assertEquals("the address is the same whatever happened", secret(1), vm.state.value.detail?.dohWithPassword)
        assertEquals(emptyList<String>(), writer.written)
    }

    @Test
    fun `a new password that couldn't be checked doesn't close the device`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }

        vm.askNewPassword()
        vm.confirmDoh()
        advanceUntilIdle()

        assertEquals(false, vm.state.value.detail?.device?.dohPasswordOnly)
    }

    @Test
    fun `the sign-in ended during a change - the page offers to sign in`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(401, emptyList())
        calls.detailResult = { ApiResult.ServerFailure(401, emptyList()) }

        vm.setDohPassword(false)
        advanceUntilIdle()

        assertEquals(AdGuardLoadError.SignedOut, vm.state.value.error)
        assertNull(vm.state.value.notice)
        assertNull(vm.state.value.working)
    }

    // --- DNS-over-HTTPS with a password ---

    @Test
    fun `switching the password on shows its address, off takes it away without a question`() = runTest(dispatcher) {
        val vm = opened()

        vm.setDohPassword(true)
        assertTrue("the switch follows the finger", vm.state.value.dohPasswordSwitch == true)
        advanceUntilIdle()
        assertEquals(secret(1), vm.state.value.detail?.dohWithPassword)
        assertNull(vm.state.value.dohChange)

        vm.setDohPassword(false)
        advanceUntilIdle()
        assertNull(vm.state.value.detail?.dohWithPassword)
        assertEquals(listOf("password on:d1", "password off:d1"), writes())
    }

    @Test
    fun `switching the password off opens the device to the other protocols again`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()

        vm.setDohPassword(false)
        advanceUntilIdle()

        assertFalse(vm.state.value.closedToPrivateDns)
    }

    @Test
    fun `a new password asks first, then shows the new address`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()

        vm.askNewPassword()
        assertEquals(AdGuardDohQuestion.NewPassword, vm.state.value.dohQuestion)
        vm.dismissDoh()
        advanceUntilIdle()
        assertEquals("only a question so far", emptyList<String>(), writes())

        vm.askNewPassword()
        vm.confirmDoh()
        vm.confirmDoh()
        advanceUntilIdle()
        assertEquals(listOf("password new:d1"), writes())
        assertEquals(secret(2), vm.state.value.detail?.dohWithPassword)
        assertEquals(AdGuardDeviceNotice.NewPassword, vm.state.value.notice)
        assertNull(vm.state.value.dohQuestion)
    }

    @Test
    fun `the same address after a 200 is a failure`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        calls.applies = false
        val vm = opened()

        vm.askNewPassword()
        vm.confirmDoh()
        advanceUntilIdle()

        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Unknown), vm.state.value.notice)
    }

    @Test
    fun `sent, but not readable afterwards - the old address isn't shown as if it were valid`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }

        vm.askNewPassword()
        vm.confirmDoh()
        advanceUntilIdle()

        assertNull(vm.state.value.detail?.dohWithPassword)
        assertNull(vm.state.value.detail?.device?.dohPassword)
        assertEquals(AdGuardDeviceNotice.NotConfirmed, vm.state.value.notice)
        assertEquals("everything else stays", "Pixel", vm.state.value.detail?.device?.name)
    }

    @Test
    fun `never sent keeps what is known`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        calls.writeResult = ApiResult.NetworkFailure(UnknownHostException("offline"))
        calls.detailResult = { ApiResult.NetworkFailure(UnknownHostException("offline")) }

        vm.askNewPassword()
        vm.confirmDoh()
        advanceUntilIdle()

        assertEquals(secret(1), vm.state.value.detail?.dohWithPassword)
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Offline), vm.state.value.notice)
    }

    @Test
    fun `denying other protocols asks first`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()

        vm.setDenyOthers(true)
        advanceUntilIdle()
        assertEquals(AdGuardDohQuestion.DenyOthers, vm.state.value.dohQuestion)
        assertEquals(emptyList<String>(), writes())

        vm.confirmDoh()
        advanceUntilIdle()
        assertEquals(listOf("only:d1:true"), writes())
        assertTrue(vm.state.value.closedToPrivateDns)
        assertEquals(AdGuardDeviceNotice.OthersDenied, vm.state.value.notice)

        vm.setDenyOthers(false)
        advanceUntilIdle()
        assertEquals("allowing needs no question", listOf("only:d1:true", "only:d1:false"), writes())
    }

    @Test
    fun `denying isn't offered without a password, for this phone's device, or while it isn't known`() = runTest(dispatcher) {
        val vm = opened()
        assertFalse("no password", vm.state.value.canDenyOthers)

        calls.stored = detail(dohPassword = true)
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.state.value.canDenyOthers)

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
        advanceUntilIdle()
        assertFalse("this phone", vm.state.value.canDenyOthers)
        vm.setDenyOthers(true)
        assertNull(vm.state.value.dohQuestion)

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null)
        calls.stored = detail(dohPassword = true, dohPasswordOnly = null)
        vm.refresh()
        advanceUntilIdle()
        assertFalse("not known", vm.state.value.canDenyOthers)
    }

    @Test
    fun `this phone moved to the device while the question is open - nothing is sent`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        vm.setDenyOthers(true)

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
        advanceUntilIdle()
        vm.confirmDoh()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), writes())
        assertNull(vm.state.value.dohQuestion)
    }

    @Test
    fun `the device removed elsewhere while the question is open - the question goes too`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val vm = opened()
        vm.askNewPassword()

        calls.stored = null
        vm.refresh()
        advanceUntilIdle()
        vm.confirmDoh()
        advanceUntilIdle()

        assertNull(vm.state.value.dohQuestion)
        assertEquals(emptyList<String>(), writes())
    }

    @Test
    fun `a device added by a link has no password to offer`() = runTest(dispatcher) {
        calls.stored = detail().let { it.copy(device = it.device.copy(privateDnsHost = PrivateDnsHostname.parse("adr-s1-tv.d.adguard-dns.com"))) }
        val vm = opened()

        vm.setDohPassword(true)
        advanceUntilIdle()

        assertFalse(vm.state.value.offersDohPassword)
        assertEquals(emptyList<String>(), writes())
    }

    @Test
    fun `another account gets nothing of this one, the address above all`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open("d1")
        advanceUntilIdle()
        assertEquals(secret(1), vm.state.value.detail?.dohWithPassword)

        accounts.saveSignIn(DnsService.ADGUARD, "other@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("k2")), activate = true, target = null)
        advanceUntilIdle()

        assertNull(vm.state.value.detail)
    }

    @Test
    fun `the page's state never prints the password`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true)

        assertFalse(opened().state.value.toString().contains("pw1"))
    }

    // --- the profile for Apple devices ---

    @Test
    fun `the profile is there before anyone is asked where to save it`() = runTest(dispatcher) {
        val vm = opened()

        vm.loadProfile()
        vm.loadProfile()
        assertEquals(AdGuardProfileStep.Loading, vm.state.value.profileStep)
        advanceUntilIdle()
        assertEquals(1, calls.calls.count { it == "profile:d1" })
        assertEquals(AdGuardProfileStep.AskWhere, vm.state.value.profileStep)
        vm.profileAsked()
        assertNull("asked once, also after a rotation", vm.state.value.profileStep)

        vm.saveProfile("content://downloads/1")
        advanceUntilIdle()
        assertEquals(listOf("content://downloads/1" to listOf<Byte>(1, 2, 3)), files.written)
        assertEquals(AdGuardDeviceNotice.ProfileSaved, vm.state.value.notice)
    }

    @Test
    fun `cancelling writes nothing and says nothing`() = runTest(dispatcher) {
        val vm = opened()
        vm.loadProfile()
        advanceUntilIdle()
        vm.profileAsked()

        vm.saveProfile(null)
        advanceUntilIdle()

        assertTrue(files.written.isEmpty())
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `a profile that can't be read or written is said, and nobody is asked for a place in vain`() = runTest(dispatcher) {
        val vm = opened()
        calls.profile = ApiResult.NetworkFailure(IOException("offline"))
        vm.loadProfile()
        advanceUntilIdle()
        assertNull(vm.state.value.profileStep)
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Offline), vm.state.value.notice)

        calls.profile = ApiResult.Success(byteArrayOf(1), 200)
        files.works = false
        vm.loadProfile()
        advanceUntilIdle()
        vm.saveProfile("content://full")
        advanceUntilIdle()
        assertEquals(AdGuardDeviceNotice.ProfileNotSaved, vm.state.value.notice)

        // Android ended the app while the place was chosen: the profile is gone.
        vm.saveProfile("content://again")
        advanceUntilIdle()
        assertEquals(AdGuardDeviceNotice.ProfileNotSaved, vm.state.value.notice)
        assertEquals("no empty file stays behind", listOf("content://full", "content://again"), files.discarded)
    }

    @Test
    fun `leaving the page forgets the profile - nobody is asked for a place later`() = runTest(dispatcher) {
        val vm = opened()
        vm.loadProfile()

        vm.pageLeft()
        advanceUntilIdle()
        vm.open("d1")
        advanceUntilIdle()

        assertNull(vm.state.value.profileStep)
        vm.loadProfile()
        advanceUntilIdle()
        assertEquals("a new tap works", AdGuardProfileStep.AskWhere, vm.state.value.profileStep)
    }

    @Test
    fun `no profile for a device it would leave unfiltered`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()

        vm.loadProfile()
        advanceUntilIdle()

        assertFalse("profile:d1" in calls.calls)
    }

    // --- this phone ---

    @Test
    fun `the phone's setting decides whether this is this phone`() = runTest(dispatcher) {
        val vm = opened()
        assertEquals(AdGuardPhoneDeviceUse.NotAdGuard, vm.state.value.phoneUse)

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "D1.d.adguard-dns.com")
        advanceUntilIdle()

        assertEquals(AdGuardPhoneDeviceUse.ThisDevice, vm.state.value.phoneUse)
    }

    @Test
    fun `use on this phone writes the device's own hostname once however often tapped`() = runTest(dispatcher) {
        val vm = opened()
        writer.gate = CompletableDeferred()

        vm.useOnThisPhone()
        vm.useOnThisPhone()
        advanceUntilIdle()
        assertTrue(vm.state.value.applyingPhone)
        writer.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("d1.d.adguard-dns.com"), writer.written)
        assertFalse(vm.state.value.applyingPhone)
        assertEquals(AdGuardPhoneDeviceUse.ThisDevice, vm.state.value.phoneUse)
        assertEquals(AdGuardDeviceNotice.UsedOnPhone, vm.state.value.notice)
    }

    @Test
    fun `saved but not applied says how to turn it on`() = runTest(dispatcher) {
        writer.result = DnsConfigurationResult.Changed(
            DnsProviderSelection.Enhanced(DnsProviderCatalog.ADGUARD_ACCOUNT),
            appliedToDevice = false,
        )
        val vm = opened()

        vm.useOnThisPhone()
        advanceUntilIdle()

        assertEquals(AdGuardDeviceNotice.SelectedNotApplied, vm.state.value.notice)
    }

    @Test
    fun `without the permission nothing is written and the page asks for it`() = runTest(dispatcher) {
        writer.result = DnsConfigurationResult.PermissionMissing
        val vm = opened()

        vm.useOnThisPhone()
        advanceUntilIdle()

        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.PermissionNeeded), vm.state.value.notice)
        assertEquals(AdGuardPhoneDeviceUse.NotAdGuard, vm.state.value.phoneUse)
    }

    @Test
    fun `a device without a Private DNS hostname is never written`() = runTest(dispatcher) {
        calls.stored = detail().let { it.copy(device = it.device.copy(privateDnsHost = null)) }
        val vm = opened()

        vm.useOnThisPhone()
        advanceUntilIdle()

        assertTrue(writer.written.isEmpty())
    }

    // --- protection ---

    @Test
    fun `the switch shows the new value at once and the re-read confirms it`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeGate = CompletableDeferred()

        vm.setProtection(false)
        advanceUntilIdle()
        assertEquals("the switch", false, vm.state.value.protectionSwitch)
        assertEquals("the words wait", true, vm.state.value.detail?.device?.protectionEnabled)
        assertEquals(AdGuardDeviceAction.Protection, vm.state.value.working)

        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(false, vm.state.value.detail?.device?.protectionEnabled)
        assertEquals(false, vm.state.value.protectionSwitch)
        assertNull(vm.state.value.working)
        assertEquals(2, calls.calls.count { it.startsWith("detail") })
    }

    // --- a switch above this one that is off (plan 2026-12-24-adguard-home-switches, Task 4) ---

    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun openedWithPassword() = viewModel(accounts(password)).also {
        it.open("d1")
        dispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `the page knows when the account or the server overrules the device's switch`() = runTest(dispatcher) {
        val vm = openedWithPassword()
        assertNull(vm.state.value.overruledBy)

        calls.serversNow = servers.map { it.copy(protectionEnabled = it.id != "s1") }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardProtectionTarget.Server("s1"), vm.state.value.overruledBy)

        calls.accountOn = ApiResult.Success(false, 200)
        vm.refresh()
        advanceUntilIdle()
        assertEquals("the account counts first", AdGuardProtectionTarget.Account, vm.state.value.overruledBy)

        calls.serversNow = servers.map { it.copy(protectionEnabled = it.id == "s1") }
        calls.accountOn = ApiResult.Success(true, 200)
        vm.refresh()
        advanceUntilIdle()
        assertNull("another server's switch doesn't matter", vm.state.value.overruledBy)
    }

    @Test
    fun `what isn't known overrules nothing, and doesn't fail the page`() = runTest(dispatcher) {
        calls.accountOn = ApiResult.ServerFailure(500, emptyList())
        calls.serversNow = servers.map { it.copy(protectionEnabled = null) }
        val vm = openedWithPassword()
        assertNull(vm.state.value.overruledBy)
        assertNull(vm.state.value.error)
        assertTrue(vm.state.value.detail != null)
    }

    @Test
    fun `an account known to be off stays off when it can't be read again`() = runTest(dispatcher) {
        calls.accountOn = ApiResult.Success(false, 200)
        val vm = openedWithPassword()
        calls.accountOn = ApiResult.ServerFailure(500, emptyList())
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardProtectionTarget.Account, vm.state.value.overruledBy)
    }

    @Test
    fun `an API key never asks for the account's switch`() = runTest(dispatcher) {
        opened()
        assertTrue("account switch" !in calls.calls)
    }

    @Test
    fun `no device is protected once the month is used up, and an unknown limit is no promise`() = runTest(dispatcher) {
        val vm = openedWithPassword()
        assertTrue(vm.state.value.isProtected)
        assertEquals("one small request", 1, calls.calls.count { it == "limit" })
        assertNull(vm.state.value.usedUpUntil)

        calls.requests = ApiResult.ServerFailure(500, emptyList())
        vm.refresh()
        advanceUntilIdle()
        assertFalse(vm.state.value.isProtected)

        calls.requests = ApiResult.Success(AdGuardUsage(300_000, 300_000), 200)
        vm.refresh()
        advanceUntilIdle()
        assertFalse(vm.state.value.isProtected)
        assertEquals("its own switch is on all the same", true, vm.state.value.protectionSwitch)
        assertNotNull(vm.state.value.usedUpUntil)
    }

    @Test
    fun `the page calls a device protected only when everything above it is known to be on`() = runTest(dispatcher) {
        val vm = openedWithPassword()
        assertTrue(vm.state.value.isProtected)
        calls.accountOn = ApiResult.ServerFailure(500, emptyList())
        vm.refresh()
        advanceUntilIdle()
        assertFalse("the account isn't known", vm.state.value.isProtected)

        calls.accountOn = ApiResult.Success(true, 200)
        calls.serversNow = servers.map { it.copy(protectionEnabled = null) }
        vm.refresh()
        advanceUntilIdle()
        assertFalse("the server isn't known", vm.state.value.isProtected)
        assertFalse("an API key can't know", opened().state.value.isProtected)
    }

    @Test
    fun `an old answer on its way doesn't undo a change`() = runTest(dispatcher) {
        val vm = openedWithPassword()
        val slow = CompletableDeferred<Unit>()
        calls.detailTaken = { it.also { calls.detailTaken = null } to slow }
        vm.refresh()
        advanceUntilIdle()
        vm.setProtection(false)
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.detail?.device?.protectionEnabled)
        assertFalse(vm.state.value.refreshing)

        val again = CompletableDeferred<Unit>()
        calls.detailTaken = { it.also { calls.detailTaken = null } to again }
        vm.refresh()
        advanceUntilIdle()
        vm.startEdit(AdGuardDeviceField.Name)
        vm.setEditName("Tablet")
        vm.confirmEdit()
        advanceUntilIdle()
        again.complete(Unit)
        advanceUntilIdle()
        assertEquals("Tablet", vm.state.value.detail?.device?.name)
        assertFalse(vm.state.value.refreshing)
    }

    @Test
    fun `an old load that fails during a change shows no error`() = runTest(dispatcher) {
        val vm = openedWithPassword()
        val slow = CompletableDeferred<Unit>()
        calls.detailGate = slow
        vm.refresh()
        advanceUntilIdle()
        calls.detailGate = null
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }
        calls.writeGate = CompletableDeferred()
        vm.setProtection(false)
        slow.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.error)

        calls.detailResult = null
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.detail?.device?.protectionEnabled)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `pulling down during a change waits for it`() = runTest(dispatcher) {
        val vm = openedWithPassword()
        calls.writeGate = CompletableDeferred()
        vm.setProtection(false)
        advanceUntilIdle()
        calls.calls.clear()
        vm.refresh()
        advanceUntilIdle()
        assertEquals("the change reads the device anyway", emptyList<String>(), calls.calls)
        assertFalse(vm.state.value.refreshing)
    }

    @Test
    fun `accepted but not confirmed is never on`() = runTest(dispatcher) {
        calls.stored = detail(protection = false)
        val vm = openedWithPassword()
        calls.detailResult = { ApiResult.NetworkFailure(IOException("offline")) }
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.detail?.device?.protectionEnabled)
        assertEquals(AdGuardDeviceNotice.NotConfirmed, vm.state.value.notice)
    }

    @Test
    fun `a failed switch puts the old value back and says why`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.NetworkFailure(IOException("offline"))

        vm.setProtection(false)
        advanceUntilIdle()

        assertEquals(true, vm.state.value.detail?.device?.protectionEnabled)
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Offline), vm.state.value.notice)
    }

    @Test
    fun `without a connection the switch goes back and says to check it`() = runTest(dispatcher) {
        val vm = opened()
        val noConnection = ApiResult.NetworkFailure(UnknownHostException("api"))
        calls.writeResult = noConnection
        calls.detailResult = { noConnection }
        vm.setProtection(false)
        advanceUntilIdle()
        assertEquals(true, vm.state.value.protectionSwitch)
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.Offline), vm.state.value.notice)
    }

    @Test
    fun `a connection lost on the way leaves the switch unknown`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.NetworkFailure(IOException("reset"))
        calls.detailResult = { ApiResult.NetworkFailure(IOException("reset")) }
        vm.setProtection(false)
        advanceUntilIdle()
        assertNull("AdGuard may have applied it", vm.state.value.protectionSwitch)
        assertEquals(AdGuardDeviceNotice.NotConfirmed, vm.state.value.notice)
    }

    @Test
    fun `the re-read wins over the write's answer`() = runTest(dispatcher) {
        val vm = opened()
        // The write "fails" but AdGuard applied it anyway (seen with a private write, CLAUDE.md §9).
        calls.writeResult = ApiResult.ServerFailure(500, emptyList())
        calls.stored = detail(protection = false)

        vm.setProtection(false)
        advanceUntilIdle()

        assertEquals(false, vm.state.value.detail?.device?.protectionEnabled)
        assertNull("no failure message for a change AdGuard applied", vm.state.value.notice)
    }

    @Test
    fun `only one write runs at a time`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeGate = CompletableDeferred()

        vm.setProtection(false)
        vm.setProtection(true)
        vm.startEdit(AdGuardDeviceField.Name)
        vm.askRemove()
        advanceUntilIdle()

        assertEquals(listOf("protection:d1:false"), writes())
        assertNull(vm.state.value.edit)
        assertFalse(vm.state.value.confirmingRemove)
    }

    // --- name, type, server ---

    @Test
    fun `renaming checks the name first and sends it trimmed`() = runTest(dispatcher) {
        val vm = opened()
        vm.startEdit(AdGuardDeviceField.Name)
        assertEquals("Pixel", (vm.state.value.edit as AdGuardDeviceEdit.Name).text)

        vm.setEditName("   ")
        vm.confirmEdit()
        advanceUntilIdle()
        assertEquals(AdGuardNameError.Required, (vm.state.value.edit as AdGuardDeviceEdit.Name).error)
        assertTrue(writes().isEmpty())

        vm.setEditName("  Kitchen tablet ")
        vm.confirmEdit()
        advanceUntilIdle()

        assertEquals(listOf("change:d1:Name(name=Kitchen tablet)"), writes())
        assertNull(vm.state.value.edit)
        assertEquals("Kitchen tablet", vm.state.value.detail?.device?.name)
        assertEquals(AdGuardDeviceNotice.Saved, vm.state.value.notice)
    }

    @Test
    fun `an unchanged value closes the dialog without a request`() = runTest(dispatcher) {
        val vm = opened()

        vm.startEdit(AdGuardDeviceField.Type)
        vm.confirmEdit()
        vm.startEdit(AdGuardDeviceField.Server)
        vm.confirmEdit()
        advanceUntilIdle()

        assertTrue(writes().isEmpty())
        assertNull(vm.state.value.edit)
    }

    @Test
    fun `changing the type and the server sends one field each`() = runTest(dispatcher) {
        val vm = opened()

        vm.startEdit(AdGuardDeviceField.Type)
        vm.setEditType(AdGuardDeviceType.SmartTv)
        vm.confirmEdit()
        advanceUntilIdle()
        vm.startEdit(AdGuardDeviceField.Server)
        vm.setEditServer("s2")
        vm.confirmEdit()
        advanceUntilIdle()

        assertEquals(
            listOf("change:d1:Type(type=SmartTv)", "change:d1:Server(serverId=s2)"),
            writes(),
        )
        assertEquals("s2", vm.state.value.detail?.device?.serverId)
        assertEquals("Kids", vm.state.value.serverName)
    }

    @Test
    fun `a refused name keeps the dialog open with AdGuard's reason`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(400, listOf(ApiProblem("FIELD_WRONG_VALUE", "name")))

        vm.startEdit(AdGuardDeviceField.Name)
        vm.setEditName("Phone")
        vm.confirmEdit()
        advanceUntilIdle()

        val edit = vm.state.value.edit as AdGuardDeviceEdit.Name
        assertEquals(AdGuardDeviceActionError.NameRefused, edit.failure)
        assertFalse(edit.submitting)
    }

    // --- remove ---

    @Test
    fun `remove asks first, then removes once and leaves the page`() = runTest(dispatcher) {
        val vm = opened()

        vm.askRemove()
        assertTrue(vm.state.value.confirmingRemove)
        vm.confirmRemove()
        vm.confirmRemove()
        advanceUntilIdle()

        assertEquals(listOf("remove:d1"), writes())
        assertTrue(vm.state.value.removed)
    }

    @Test
    fun `a device already removed elsewhere also leaves the page`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(404, emptyList())

        vm.askRemove()
        vm.confirmRemove()
        advanceUntilIdle()

        assertTrue(vm.state.value.removed)
    }

    @Test
    fun `a failed remove keeps the page and says why`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(403, emptyList())

        vm.askRemove()
        vm.confirmRemove()
        advanceUntilIdle()

        assertFalse(vm.state.value.removed)
        assertFalse(vm.state.value.confirmingRemove)
        assertEquals(AdGuardDeviceNotice.Failed(AdGuardDeviceActionError.NotAllowed), vm.state.value.notice)
    }

    @Test
    fun `a write answered after another account became active is dropped`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open("d1")
        advanceUntilIdle()
        calls.writeGate = CompletableDeferred()
        vm.askRemove()
        vm.confirmRemove()
        advanceUntilIdle()

        accounts.saveSignIn(
            DnsService.NEXTDNS, "n@example.com", AccountCredential.NextDnsApiKey("k"), activate = true, target = null,
        )
        vm.open("d1")
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertFalse(vm.state.value.removed)
        assertNull(vm.state.value.detail)
    }

    @Test
    fun `a notice is shown once`() = runTest(dispatcher) {
        val vm = opened()
        vm.startEdit(AdGuardDeviceField.Name)
        vm.setEditName("Tablet")
        vm.confirmEdit()
        advanceUntilIdle()
        assertEquals(AdGuardDeviceNotice.Saved, vm.state.value.notice)

        vm.consumeNotice()

        assertNull(vm.state.value.notice)
    }

    // --- a device added by a link; this phone moving to another server (Slice 8.8 Task 1) ---

    private fun linkDetail() = detail().let {
        it.copy(device = it.device.copy(privateDnsHost = PrivateDnsHostname.parse("adr-s1-tv.d.adguard-dns.com")))
    }

    @Test
    fun `AdGuard doesn't let a link device change its type or server, so the page doesn't offer it`() = runTest(dispatcher) {
        calls.stored = linkDetail()
        val vm = opened()
        assertTrue(vm.state.value.detail?.device?.addedByLink == true)

        vm.startEdit(AdGuardDeviceField.Type)
        vm.startEdit(AdGuardDeviceField.Server)
        assertNull(vm.state.value.edit)

        vm.startEdit(AdGuardDeviceField.Name)
        vm.setEditName("Living room")
        vm.confirmEdit()
        advanceUntilIdle()
        assertEquals(listOf("change:d1:Name(name=Living room)"), writes())
    }

    private suspend fun movingThisPhone(): AdGuardDeviceViewModel {
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
        return opened().also {
            it.startEdit(AdGuardDeviceField.Server)
            it.setEditServer("s2")
            it.confirmEdit()
            dispatcher.scheduler.advanceUntilIdle()
        }
    }

    @Test
    fun `this phone moves without a question where nothing refuses it`() = runTest(dispatcher) {
        val vm = movingThisPhone()

        assertEquals(listOf("settings:s1", "settings:s2"), calls.calls.filter { it.startsWith("settings") }.sorted())
        assertEquals(1, writes().size)
        assertNull(vm.state.value.edit)
    }

    @Test
    fun `this phone moves only after a second tap where it could be cut off`() = runTest(dispatcher) {
        calls.settings["s2"] = settings(rules = listOf("||adguard-dns.io^"))
        val vm = movingThisPhone()

        assertEquals(AdGuardDeviceEdit.Server("s2", mayCutOff = true), vm.state.value.edit)
        assertTrue(writes().isEmpty())

        vm.confirmEdit()
        advanceUntilIdle()
        assertEquals("s2", vm.state.value.detail?.device?.serverId)
        assertNull(vm.state.value.edit)
    }

    @Test
    fun `choosing another server takes the warning back`() = runTest(dispatcher) {
        calls.settings["s2"] = settings(rules = listOf("||adguard-dns.io^"))
        val vm = movingThisPhone()

        vm.setEditServer("s1")
        assertEquals(AdGuardDeviceEdit.Server("s1"), vm.state.value.edit)
        vm.setEditServer("s2")
        vm.confirmEdit()
        advanceUntilIdle()
        assertTrue(writes().isEmpty())
        assertEquals(true, (vm.state.value.edit as AdGuardDeviceEdit.Server).mayCutOff)
    }

    @Test
    fun `settings that can't be read are asked about too`() = runTest(dispatcher) {
        calls.settings.remove("s2")
        val vm = movingThisPhone()

        assertEquals(AdGuardDeviceEdit.Server("s2", mayCutOff = true), vm.state.value.edit)
        assertNull(vm.state.value.working)
    }

    @Test
    fun `another device moves without reading any settings`() = runTest(dispatcher) {
        calls.settings.clear()
        val vm = opened()
        vm.startEdit(AdGuardDeviceField.Server)
        vm.setEditServer("s2")
        vm.confirmEdit()
        advanceUntilIdle()

        assertEquals(1, writes().size)
        assertTrue(calls.calls.none { it.startsWith("settings") })
    }

    @Test
    fun `a move being checked is dropped with its account`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        calls.settingsGate = gate
        val accounts = accounts()
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
        val vm = viewModel(accounts)
        vm.open("d1")
        advanceUntilIdle()
        vm.startEdit(AdGuardDeviceField.Server)
        vm.setEditServer("s2")
        vm.confirmEdit()
        advanceUntilIdle()
        accounts.signOut(AccountId("id-1"))
        vm.open("d1")
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(writes().isEmpty())
        assertNull(vm.state.value.edit)
    }

    // --- what puts this phone behind a server that refuses AdGuard (measured 2026-12-26) ---

    private val againstAdGuard = settings(rules = listOf("||adguard-dns.io^"))
    private fun useThisDevice() {
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com")
    }
    private fun looks() = calls.calls.filter { it.startsWith("settings") }

    @Test
    fun `this phone's protection goes on only after a question when a rule blocks AdGuard`() = runTest(dispatcher) {
        useThisDevice()
        calls.stored = detail(protection = false)
        calls.settings["s1"] = againstAdGuard
        val vm = opened()
        vm.setProtection(true)
        assertEquals("the switch moves at once", true, vm.state.value.protectionSwitch)
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockout(AdGuardDeviceLockoutAction.Protection, certain = true), vm.state.value.lockout)
        assertNull(vm.state.value.working)
        assertEquals("and back", false, vm.state.value.protectionSwitch)
        assertEquals(emptyList<String>(), writes())

        vm.dismissLockout()
        assertNull(vm.state.value.lockout)
        vm.confirmLockout()
        advanceUntilIdle()
        assertEquals("no question, no change", emptyList<String>(), writes())

        vm.setProtection(true)
        advanceUntilIdle()
        vm.confirmLockout()
        vm.confirmLockout()
        advanceUntilIdle()
        assertEquals(listOf("protection:d1:true"), writes())
        assertEquals(true, vm.state.value.protectionSwitch)
        assertNull(vm.state.value.lockout)
    }

    @Test
    fun `protection asks nothing for another device, for off, and without such a rule`() = runTest(dispatcher) {
        calls.settings["s1"] = againstAdGuard
        val vm = opened()
        vm.setProtection(false)
        advanceUntilIdle()
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals("another device", emptyList<String>(), looks())

        useThisDevice()
        vm.setProtection(false)
        advanceUntilIdle()
        assertEquals("off", emptyList<String>(), looks())
        calls.settings["s1"] = settings()
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals(listOf("settings:s1"), looks())
        assertNull(vm.state.value.lockout)
        assertEquals(4, writes().size)
    }

    @Test
    fun `the blocked category Software is asked about, and named`() = runTest(dispatcher) {
        useThisDevice()
        calls.stored = detail(protection = false)
        val software = listOf(AdGuardListEntry("software", true))
        calls.settings["s1"] = settings().copy(parental = AdGuardServerSettingsSnapshot.Parental(enabled = true, blockedCategories = software))
        val vm = viewModel(accounts(AdGuardCredential.OAuth("a", "r", Long.MAX_VALUE)))
        vm.open("d1")
        advanceUntilIdle()
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockout(AdGuardDeviceLockoutAction.Protection, certain = true, byCategory = true), vm.state.value.lockout)
        vm.dismissLockout()

        calls.settings["s1"] = settings().copy(parental = AdGuardServerSettingsSnapshot.Parental(enabled = true, blockedCategories = null))
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockout(AdGuardDeviceLockoutAction.Protection, certain = false), vm.state.value.lockout)
        vm.dismissLockout()
        vm.useOnThisPhone()
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockoutAction.UseOnPhone, vm.state.value.lockout?.action)
        assertEquals(emptyList<String>(), writes())
    }

    @Test
    fun `settings that can't be read are asked about`() = runTest(dispatcher) {
        useThisDevice()
        calls.stored = detail(protection = false)
        calls.settings.remove("s1")
        val vm = opened()
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockout(AdGuardDeviceLockoutAction.Protection, certain = false), vm.state.value.lockout)
        assertEquals(emptyList<String>(), writes())
    }

    @Test
    fun `use on this phone asks when the server would refuse the phone or the app`() = runTest(dispatcher) {
        val refusing = listOf(againstAdGuard, settings().let { it.copy(access = it.access?.copy(enabled = true, blockedClients = listOf("0.0.0.0/0"))) }, null)
        for (server in refusing) {
            if (server == null) calls.settings.remove("s1") else calls.settings["s1"] = server
            val vm = opened()
            vm.useOnThisPhone()
            assertTrue(vm.state.value.applyingPhone)
            advanceUntilIdle()
            assertEquals(AdGuardDeviceLockout(AdGuardDeviceLockoutAction.UseOnPhone, certain = false), vm.state.value.lockout)
            assertFalse(vm.state.value.applyingPhone)
            assertEquals(emptyList<String>(), writer.written)
        }
        val vm = opened()
        vm.useOnThisPhone()
        advanceUntilIdle()
        vm.confirmLockout()
        vm.confirmLockout()
        advanceUntilIdle()
        assertEquals(listOf("d1.d.adguard-dns.com"), writer.written)
        assertEquals(AdGuardDeviceNotice.UsedOnPhone, vm.state.value.notice)
    }

    @Test
    fun `allowing other protocols asks for this phone, for then its server's rules count again`() = runTest(dispatcher) {
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        calls.settings["s1"] = againstAdGuard
        val other = opened()
        other.allowOtherProtocols()
        advanceUntilIdle()
        assertEquals("another device", emptyList<String>(), looks())

        useThisDevice()
        calls.calls.clear()
        calls.stored = detail(dohPassword = true, dohPasswordOnly = true)
        val vm = opened()
        vm.allowOtherProtocols()
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockoutAction.AllowOthers, vm.state.value.lockout?.action)
        assertNull(vm.state.value.dohChange)
        assertEquals(emptyList<String>(), writes())
        vm.confirmLockout()
        advanceUntilIdle()
        assertEquals(listOf("only:d1:false"), writes())
    }

    @Test
    fun `another device's page doesn't inherit the question`() = runTest(dispatcher) {
        calls.settings["s1"] = againstAdGuard
        val vm = opened()
        calls.settingsGate = CompletableDeferred()
        vm.useOnThisPhone()
        advanceUntilIdle()
        vm.open("d2")
        calls.settingsGate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.lockout)
        assertFalse(vm.state.value.applyingPhone)
        assertEquals(emptyList<String>(), writer.written)
    }

    @Test
    fun `a device isn't protected by a server that filters nothing`() = runTest(dispatcher) {
        fun state(filtersNothing: Boolean) = AdGuardDeviceUiState(
            detail = detail(),
            servers = servers.map { it.copy(filtersNothing = filtersNothing) },
            accountOn = true,
            month = AdGuardMonth(AdGuardRequestLimit.Fine, LocalDate.of(2027, 2, 1)),
        )
        assertTrue(state(filtersNothing = false).isProtected)
        assertFalse(state(filtersNothing = true).isProtected)
    }

    @Test
    fun `under a server that is off the question only says may`() = runTest(dispatcher) {
        useThisDevice()
        calls.stored = detail(protection = false)
        calls.settings["s1"] = againstAdGuard
        calls.serversNow = servers.map { it.copy(protectionEnabled = false) }
        val vm = opened()
        vm.setProtection(true)
        advanceUntilIdle()
        assertEquals(AdGuardDeviceLockout(AdGuardDeviceLockoutAction.Protection, certain = false), vm.state.value.lockout)
    }

    @Test
    fun `a device moved while the app looked is looked at again`() = runTest(dispatcher) {
        calls.settings["s2"] = againstAdGuard
        val vm = opened()
        calls.settingsGate = CompletableDeferred()
        vm.useOnThisPhone()
        advanceUntilIdle()
        calls.stored = detail(server = "s2")
        vm.refresh()
        advanceUntilIdle()
        calls.settingsGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("settings:s1", "settings:s2"), looks())
        assertEquals(AdGuardDeviceLockoutAction.UseOnPhone, vm.state.value.lockout?.action)
        assertEquals(emptyList<String>(), writer.written)
    }
}
