package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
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
import org.rafee_m.dnshub.domain.adguard.AdGuardCounting
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardHomeTotals
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneStatus
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionChange
import org.rafee_m.dnshub.domain.adguard.AdGuardProtectionTarget
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.AdGuardServerProtection
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPoint
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

/** Home's part of an AdGuard account (plan 2026-12-24-adguard-home, Task 3), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardHomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> ok(value: T): ApiResult<T> = ApiResult.Success(value, 200)
    private fun failure(status: Int): ApiResult<Nothing> = ApiResult.ServerFailure(status, emptyList())
    private val offline: ApiResult<Nothing> = ApiResult.NetworkFailure(IOException("offline"))

    private fun totals(requests: Long, span: AdGuardStatsSpan = AdGuardStatsSpan.Hours24) =
        AdGuardHomeTotals(AdGuardStats(span, listOf(AdGuardStatsPoint(1, requests, 0))), companies = 4, blockedBefore = 2)

    private fun device(id: String, server: String?, on: Boolean? = true, dohPasswordOnly: Boolean? = false) = AdGuardDevice(
        id, "Device $id", AdGuardDeviceType.Android, server, on, adGuardPrivateDnsHostname("tls://$id.d.adguard-dns.com"),
        dohPasswordOnly = dohPasswordOnly,
    )

    private val main = AdGuardServer("s1", "Main", isDefault = true, devicesCount = 1, protectionEnabled = true)
    private val kids = AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = true)

    private inner class FakeCalls : AdGuardHomeCalls {
        val calls = mutableListOf<String>()
        var website: (AdGuardStatsSpan) -> ApiResult<AdGuardHomeTotals> = { ok(totals(7, it)) }
        var official: (AdGuardStatsSpan) -> ApiResult<AdGuardHomeTotals> = { ok(totals(3, it)) }
        var accountOn: ApiResult<Boolean?> = ok(true)
        var overview: ApiResult<AdGuardAccountOverview> =
            ok(AdGuardAccountOverview(AdGuardPlan("STARTER", "VALID"), AdGuardUsage(5, 10), null, null, null, null, null))
        var servers: ApiResult<List<AdGuardServer>> = ok(listOf(main, kids))
        var devices: ApiResult<List<AdGuardDevice>> = ok(listOf(device("d1", "s1")))
        var counts: ApiResult<Map<String, AdGuardCounts>> = ok(mapOf("d1" to AdGuardCounts(7, 1)))
        var gate: CompletableDeferred<Unit>? = null

        /** Lets only the first totals wait. */
        var slowTotals: CompletableDeferred<Unit>? = null

        private suspend fun <T> answer(name: String, value: () -> T): T {
            calls += name
            val answer = value()
            gate?.await()
            if (name.startsWith("web")) slowTotals?.let { slow -> slowTotals = null; slow.await() }
            return answer
        }

        override suspend fun website(account: AccountId, span: AdGuardStatsSpan) = answer("web ${account.value} $span") { website(span) }
        override suspend fun official(account: AccountId, span: AdGuardStatsSpan) = answer("official ${account.value} $span") { official(span) }
        var keeping = keptFor()
        override suspend fun accountSettings(account: AccountId): ApiResult<AdGuardAccountSettings> = answer("switch ${account.value}") {
            when (val on = accountOn) {
                is ApiResult.Success -> ok(AdGuardAccountSettings(on.value, keeping, timezone = null, reports = null))
                is ApiResult.ServerFailure -> on
                is ApiResult.NetworkFailure -> on
                is ApiResult.SerializationFailure -> on
            }
        }
        override suspend fun overview(account: AccountId) = answer("overview ${account.value}") { overview }
        override suspend fun servers(account: AccountId) = answer("servers ${account.value}") { servers }
        override suspend fun devices(account: AccountId) = answer("devices ${account.value}") { devices }
        override suspend fun counts(account: AccountId, span: AdGuardStatsSpan) = answer("counts ${account.value} $span") { counts }

        // Changing something: AdGuardHomeProtectionTest.
        override suspend fun setProtection(account: AccountId, change: AdGuardProtectionChange) = error("Home only reads here")
        override suspend fun gate(account: AccountId, serverId: String, website: Boolean) = error("Home only reads here")
        override suspend fun isProtected(account: AccountId, target: AdGuardProtectionTarget) = error("Home only reads here")
    }

    private val calls = FakeCalls()
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com"))
    private var now = 1_000_000L
    private val minute = 60_000L
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)
    private val apiKey = AdGuardCredential.ApiKey("key")

    private suspend fun accounts(credential: AdGuardCredential = password): AccountRepository =
        repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(requireNotNull(active.value).id, "s1", "Main")
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardHomeViewModel(accounts, calls, phone, AdGuardServerWrites(), "api.adguard-dns.io") { now }
    private val AdGuardHomeViewModel.now get() = state.value

    private val everything = setOf(
        "web id-1 Hours24", "switch id-1", "overview id-1", "servers id-1", "devices id-1", "counts id-1 Hours24",
    )

    // --- when something is asked ---

    @Test
    fun `nothing is asked before Home shows, then everything at the same time and once`() = runTest(dispatcher) {
        calls.gate = CompletableDeferred()
        val vm = viewModel(accounts())
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)

        vm.open()
        advanceUntilIdle()
        assertEquals("all started before the first answer", everything, calls.calls.toSet())
        assertEquals(everything.size, calls.calls.size)
        assertTrue(vm.now.loading)

        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.now.loading)
        assertEquals(7L, vm.now.totals?.stats?.requests)
        assertNull(vm.now.error)
    }

    private fun used(requests: Long) =
        ok(AdGuardAccountOverview(AdGuardPlan("STARTER", "VALID"), AdGuardUsage(requests, 300_000), null, null, null, null, null))

    @Test
    fun `a used-up month is said instead of protected, and since when it ends`() = runTest(dispatcher) {
        now = 1_798_780_500_000 // 2027-01-01 05:15 UTC
        calls.overview = used(300_000)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.RequestsUsedUp, vm.now.phoneStatus(privateDnsOn = true))
        assertEquals("without control of Private DNS too", AdGuardPhoneStatus.RequestsUsedUp, vm.now.phoneStatus(privateDnsOn = null))
        assertEquals(listOf(AdGuardServerProtection.RequestsUsedUp), vm.now.serverRows.map { it.protection }.distinct())
        assertEquals(LocalDate.of(2027, 2, 1), vm.now.month?.startsAgain)
    }

    @Test
    fun `a limit that can't be read is no promise, and used up outlives a failed read`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))

        calls.overview = offline
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Connected, vm.now.phoneStatus(privateDnsOn = true))

        calls.overview = used(300_001)
        vm.refresh()
        advanceUntilIdle()
        calls.overview = offline
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.RequestsUsedUp, vm.now.phoneStatus(privateDnsOn = true))

        calls.overview = used(12)
        vm.refresh()
        advanceUntilIdle()
        assertEquals("the new month", AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `an API key asks no website call`() = runTest(dispatcher) {
        val vm = viewModel(accounts(apiKey))
        vm.open()
        advanceUntilIdle()
        assertEquals(everything - "web id-1 Hours24" - "switch id-1" + "official id-1 Hours24", calls.calls.toSet())
        assertEquals("the account's switch can't be seen", AdGuardPhoneStatus.Connected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `Home says when nothing is counted, and offers the periods that are kept`() = runTest(dispatcher) {
        calls.keeping = keptFor(AdGuardRetention.Days7, logging = false)
        val vm = viewModel(accounts())
        vm.setSpan(AdGuardStatsSpan.Days90)
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardCounting.Stopped, vm.now.counting)
        assertEquals(AdGuardStatsSpan.Days7 to AdGuardStatsSpan.Days7, vm.now.span to vm.now.spans.last())
        assertEquals("the numbers belong to the period that is named", AdGuardStatsSpan.Days7, vm.now.totals?.stats?.span)
        assertFalse(vm.now.outdated || vm.now.loading)
        assertEquals("only the numbers were read again", 1, calls.calls.count { it.startsWith("servers") })

        // The next read fails: what is known about the account stays, as the numbers do.
        calls.accountOn = offline
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardCounting.Stopped, vm.now.counting)
    }

    @Test
    fun `coming back asks again only after five minutes`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()

        now += 5 * minute - 1
        vm.open()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)

        now += 1
        vm.open()
        assertFalse("quietly: no spinner over what is there", vm.now.loading || vm.now.refreshing)
        advanceUntilIdle()
        assertEquals(everything, calls.calls.toSet())
    }

    @Test
    fun `a clock set back doesn't keep old numbers`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        now -= 60 * minute
        vm.open()
        advanceUntilIdle()
        assertEquals(everything, calls.calls.toSet())
    }

    @Test
    fun `this phone's device closed to Private DNS on the website shows with the next read`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))

        calls.devices = ok(listOf(device("d1", "s1", dohPasswordOnly = true)))
        vm.refresh()
        advanceUntilIdle()

        assertEquals(AdGuardPhoneStatus.DohPasswordOnly, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `another device closed to Private DNS says nothing about this phone`() = runTest(dispatcher) {
        calls.devices = ok(listOf(device("d1", "s1"), device("d2", "s1", dohPasswordOnly = true)))

        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        assertEquals(AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `after a visit to Settings everything is asked again at once`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))

        calls.devices = ok(listOf(device("d1", "s1", on = false)))
        vm.open(changed = true)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.DeviceOff, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `a visit to Settings during the first read starts it over`() = runTest(dispatcher) {
        calls.gate = CompletableDeferred()
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.devices = ok(listOf(device("d1", "s1", on = false)))
        vm.open(changed = true)
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals("not the answer from before the change", AdGuardPhoneStatus.DeviceOff, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `pulling down during a quiet read shows the indicator until that read is done`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.gate = CompletableDeferred()
        vm.open(changed = true)
        advanceUntilIdle()
        calls.calls.clear()
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.now.refreshing)
        assertEquals("the read on its way is enough", emptyList<String>(), calls.calls)
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.now.refreshing)
    }

    @Test
    fun `pulling down asks everything and says so`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        vm.refresh()
        assertTrue(vm.now.refreshing)
        advanceUntilIdle()
        assertFalse(vm.now.refreshing)
        assertEquals(everything, calls.calls.toSet())
    }

    // --- the period ---

    @Test
    fun `another period asks only for its numbers and marks the old ones`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()

        vm.setSpan(AdGuardStatsSpan.Days7)
        assertTrue(vm.now.outdated)
        assertNull("old numbers lead nowhere", vm.logFilter(blocked = true, server = null))
        advanceUntilIdle()
        assertEquals(setOf("web id-1 Days7", "counts id-1 Days7"), calls.calls.toSet())
        assertFalse(vm.now.outdated)
        assertEquals(AdGuardStatsSpan.Days7, vm.now.totals?.stats?.span)
        assertEquals("the switches weren't asked again", AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `the last hour is counted the official way, as its servers are`() = runTest(dispatcher) {
        // The website's last hour has other limits: 44 requests beside servers with 26 and 20 (live 2026-12-24).
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        vm.setSpan(AdGuardStatsSpan.Hour1)
        advanceUntilIdle()
        assertEquals(setOf("official id-1 Hour1", "counts id-1 Hour1"), calls.calls.toSet())
    }

    @Test
    fun `of two quick choices the last one wins`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        calls.gate = slow
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        calls.gate = null
        vm.setSpan(AdGuardStatsSpan.Days90)
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals("the slow answer to the first choice comes last", AdGuardStatsSpan.Days90, vm.now.totals?.stats?.span)
        assertFalse(vm.now.outdated)
    }

    @Test
    fun `a period chosen during the first read still reads everything`() = runTest(dispatcher) {
        calls.gate = CompletableDeferred()
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Days30)
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardStatsSpan.Days30, vm.now.totals?.stats?.span)
        assertEquals(2, vm.now.serverRows.size)
        assertFalse(vm.now.loading)
    }

    @Test
    fun `numbers of the old period don't stand under the new one's name when it fails`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.website = { offline }
        calls.counts = offline
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertNull(vm.now.totals)
        assertEquals(listOf(null, null), vm.now.serverRows.map { it.counts })
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
    }

    // --- accounts ---

    @Test
    fun `another account never sees the first one's answers`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()

        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        assertNull("cleared before Home shows again", vm.now.totals)
        assertEquals(emptyList<AdGuardHomeServer>(), vm.now.serverRows)

        calls.calls.clear()
        vm.open()
        advanceUntilIdle()
        assertTrue(calls.calls.all { "id-2" in it })
        assertEquals(7L, vm.now.totals?.stats?.requests)
    }

    @Test
    fun `an answer on its way when the account changes is dropped`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.gate = CompletableDeferred()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.now.totals)
        assertFalse(vm.now.loading)
    }

    @Test
    fun `a NextDNS account or none asks nothing`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher)
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.saveSignIn(DnsService.NEXTDNS, "me@example.com", AccountCredential.NextDnsApiKey("key"), activate = true, target = null)
        vm.open()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)
        assertNull(vm.now.account)
    }

    // --- this phone ---

    @Test
    fun `the status follows the phone's setting without a request`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        assertEquals("Device d1" to "Main", vm.now.phoneDevice?.name to vm.now.phoneServer?.name)
        assertEquals(AdGuardPhoneStatus.PrivateDnsOff, vm.now.phoneStatus(privateDnsOn = false))

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = "d1.d.adguard-dns.com")
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.OtherProvider, vm.now.phoneStatus(privateDnsOn = true))

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "zz.d.adguard-dns.com")
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.UnknownDevice, vm.now.phoneStatus(privateDnsOn = true))
        assertEquals(emptyList<String>(), calls.calls)
    }

    @Test
    fun `without the device list nothing is claimed`() = runTest(dispatcher) {
        calls.devices = failure(500)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertNull(vm.now.phoneStatus(privateDnsOn = true))
        assertEquals("no zeros either", listOf(null, null), vm.now.serverRows.map { it.counts })
        assertEquals(AdGuardLoadError.Unknown, vm.now.error)
    }

    @Test
    fun `an account switch that couldn't be read again is unknown, not still on`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.accountOn = failure(500)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Connected, vm.now.phoneStatus(privateDnsOn = true))
        assertNull("not worth an error card", vm.now.error)
    }

    @Test
    fun `an account known to be off stays off until AdGuard says otherwise`() = runTest(dispatcher) {
        calls.accountOn = ok(false)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.accountOn = offline
        vm.refresh()
        advanceUntilIdle()
        assertEquals("a failed read is no reason to say goodbye to ads", AdGuardPhoneStatus.AccountOff, vm.now.phoneStatus(privateDnsOn = true))

        calls.accountOn = ok(true)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `a device or server list from before can't prove protection`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val devices = calls.devices
        // Switched off in Settings, and then the list can't be read.
        calls.devices = failure(500)
        vm.open(changed = true)
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Connected, vm.now.phoneStatus(privateDnsOn = true))

        calls.devices = devices
        calls.servers = failure(500)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Connected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `after a look at the website everything is asked again, whatever the time`() = runTest(dispatcher) {
        calls.accountOn = ok(false)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.accountOn = ok(true)
        vm.websiteOpened()
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.Protected, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `servers' numbers of the old period are marked too when there is no total`() = runTest(dispatcher) {
        calls.website = { failure(500) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertNull(vm.now.totals)
        assertEquals(AdGuardCounts(7, 1), vm.now.serverRows.first().counts)

        calls.counts = offline
        vm.setSpan(AdGuardStatsSpan.Days7)
        assertTrue(vm.now.outdated)
        advanceUntilIdle()
        assertNull("24 hours' numbers must not stand under 7 days", vm.now.serverRows.first().counts)
    }

    @Test
    fun `where the app doesn't manage Private DNS only the account's switch is spoken of`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertNull(vm.now.phoneStatus(privateDnsOn = null))
        calls.accountOn = ok(false)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPhoneStatus.AccountOff, vm.now.phoneStatus(privateDnsOn = null))
    }

    // --- servers ---

    @Test
    fun `servers have their devices' numbers, and zeros only when that is known`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(listOf(AdGuardCounts(7, 1), AdGuardCounts(0, 0)), vm.now.serverRows.map { it.counts })
    }

    @Test
    fun `with the account switched off no server counts as on`() = runTest(dispatcher) {
        calls.accountOn = ok(false)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(List(2) { AdGuardServerProtection.AccountOff }, vm.now.serverRows.map { it.protection })
        assertEquals(AdGuardPhoneStatus.AccountOff, vm.now.phoneStatus(privateDnsOn = true))
    }

    @Test
    fun `Settings of a server makes it the configured one, without a request`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        vm.configure(kids)
        advanceUntilIdle()
        assertEquals("s2" to "Kids", accounts.active.value?.let { it.profileId to it.profileName })
        assertEquals("the numbers stay: they are the account's", 7L, vm.now.totals?.stats?.requests)
        assertEquals(emptyList<String>(), calls.calls)
    }

    // --- failures ---

    @Test
    fun `everything offline is one error, and Retry asks again`() = runTest(dispatcher) {
        calls.website = { offline }
        calls.official = { offline }
        calls.accountOn = offline
        calls.overview = offline
        calls.servers = offline
        calls.devices = offline
        calls.counts = offline
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
        assertFalse(vm.now.loading)

        vm.refresh()
        assertEquals("one spinner, not two", true to false, vm.now.loading to vm.now.refreshing)
        advanceUntilIdle()
        assertFalse(vm.now.loading)

        calls.calls.clear()
        vm.open()
        advanceUntilIdle()
        assertTrue("coming back after a failure doesn't wait five minutes", calls.calls.isNotEmpty())
    }

    @Test
    fun `a failed refresh keeps the numbers of the same period`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.website = { offline }
        calls.counts = offline
        vm.refresh()
        advanceUntilIdle()
        assertEquals(7L, vm.now.totals?.stats?.requests)
        assertEquals(AdGuardCounts(7, 1), vm.now.serverRows.first().counts)
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
    }

    @Test
    fun `after a failure the next period reads what is missing too`() = runTest(dispatcher) {
        calls.servers = failure(500)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.servers = ok(listOf(main))
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertEquals(listOf("Main"), vm.now.serverRows.map { it.server.name })
        assertNull(vm.now.error)
    }

    @Test
    fun `a refused website call falls back to the official one, for good when the app can't use it`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        calls.website = { failure(401) }
        vm.open()
        advanceUntilIdle()
        assertEquals(3L, vm.now.totals?.stats?.requests)

        calls.website = { failure(404) }
        vm.refresh()
        advanceUntilIdle()
        assertEquals("asked again after a 401", 2, calls.calls.count { it.startsWith("web") })
        vm.refresh()
        advanceUntilIdle()
        assertEquals("not after a 404", 2, calls.calls.count { it.startsWith("web") })
        assertEquals(3L, vm.now.totals?.stats?.requests)
    }

    // --- where a tap leads ---

    @Test
    fun `the last hour's numbers lead to the log since the full hour they count from`() = runTest(dispatcher) {
        // Official on Home for every sign-in, so it counts whole clock hours (live 2026-12-24: 87 requests, 42 of them in the last 60 minutes).
        calls.official = { ok(AdGuardHomeTotals(AdGuardStats(it, listOf(AdGuardStatsPoint(1_798_120_800_000, 87, 5)), wholeHours = true))) }
        val vm = viewModel(accounts())
        vm.open()
        vm.setSpan(AdGuardStatsSpan.Hour1)
        advanceUntilIdle()
        assertEquals(AdGuardLogPeriod.Between(1_798_120_800_000, null), vm.logFilter(blocked = true, server = null)?.period)
        assertEquals("a server's number counts the same way", AdGuardLogPeriod.Between(1_798_120_800_000, null), vm.logFilter(blocked = true, server = main)?.period)
    }

    @Test
    fun `numbers lead to the same servers and period`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val day = AdGuardLogPeriod.Last(AdGuardLogRange.Hours24)
        assertEquals(
            AdGuardLogFilter(status = AdGuardLogResult.Blocked, period = day, servers = AdGuardLogServers.All),
            vm.logFilter(blocked = true, server = null),
        )
        assertEquals(
            "the configured server is the tabs' normal state",
            AdGuardLogFilter(status = AdGuardLogResult.Blocked, period = day, servers = AdGuardLogServers.Current),
            vm.logFilter(blocked = true, server = main),
        )
        assertEquals(AdGuardLogServers.Some(mapOf("s2" to "Kids")), vm.serversOf(kids))
        assertEquals(AdGuardLogServers.All, vm.serversOf(null))
    }

    // --- the server being configured is gone or renamed (Slice 8.8 Task 5) ---

    private fun AccountRepository.chosen() = active.value?.let { it.profileId to it.profileName }

    @Test
    fun `a chosen server that was deleted elsewhere makes room for the default one, and Home says so`() = runTest(dispatcher) {
        val accounts = accounts().apply { setProfile(AccountId("id-1"), "gone", "Old") }
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        assertEquals("s1" to "Main", accounts.chosen())
        assertEquals(AdGuardProtectionNotice.ChosenGone("Main"), vm.now.notice)
        assertEquals("s1", vm.now.account?.profileId)

        // Said once.
        vm.consumeNotice()
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.now.notice)
    }

    @Test
    fun `a new name of the chosen server is taken over quietly`() = runTest(dispatcher) {
        calls.servers = ok(listOf(main.copy(name = "Home"), kids))
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        assertEquals("s1" to "Home", accounts.chosen())
        assertNull(vm.now.notice)
    }

    @Test
    fun `a list that couldn't be read, or is older than the choice, changes nothing`() = runTest(dispatcher) {
        calls.servers = offline
        val accounts = accounts().apply { setProfile(AccountId("id-1"), "gone", "Old") }
        viewModel(accounts).open()
        advanceUntilIdle()
        assertEquals("gone" to "Old", accounts.chosen())

        accounts.setProfile(AccountId("id-1"), "s1", "Main")
        calls.servers = ok(listOf(main, kids))
        calls.gate = CompletableDeferred()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "new", "Guest")
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals("new" to "Guest", accounts.chosen())
        assertNull(vm.now.notice)
    }

    @Test
    fun `that another server is configured is said even when the read is interrupted`() = runTest(dispatcher) {
        val accounts = accounts().apply { setProfile(AccountId("id-1"), "gone", "Old") }
        calls.slowTotals = CompletableDeferred()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertEquals("s1" to "Main", accounts.chosen())
        assertEquals(AdGuardProtectionNotice.ChosenGone("Main"), vm.now.notice)
    }
}
