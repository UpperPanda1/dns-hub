package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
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
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

/**
 * The AdGuard Devices list and "Add device" (plan 2026-12-13-adguard-devices-and-phone-use, Task 3), on a real
 * account store with fake storage, fake AdGuard calls and a fake phone setting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardDevicesViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun device(id: String, name: String, type: AdGuardDeviceType = AdGuardDeviceType.Android) =
        AdGuardDevice(id, name, type, "s1", true, PrivateDnsHostname.parse("$id.d.adguard-dns.com"))

    private val pixel = device("d1", "Pixel")
    private val laptop = device("d2", "Laptop", AdGuardDeviceType.Windows)
    private val tv = device("d3", "Living room", AdGuardDeviceType.SmartTv)

    private inner class FakeCalls : AdGuardDeviceCalls {
        var devicesFor: (AccountId, String) -> ApiResult<List<AdGuardDevice>> =
            { _, _ -> ApiResult.Success(listOf(laptop, pixel), 200) }
        var usageResult: ApiResult<AdGuardUsage?> = ApiResult.Success(AdGuardUsage(2, 5), 200)
        var createResult: ApiResult<AdGuardDevice> = ApiResult.Success(tv, 200)
        var devicesGate: CompletableDeferred<Unit>? = null

        /** When set, [devicesGate] holds back only this account's list; the others answer at once. */
        var devicesGateAccount: String? = null
        var createGate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()

        override suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>> {
            calls += "devices:${account.value}:$serverId"
            if (devicesGateAccount == null || devicesGateAccount == account.value) devicesGate?.await()
            return devicesFor(account, serverId)
        }

        override suspend fun deviceUsage(account: AccountId): ApiResult<AdGuardUsage?> {
            calls += "usage:${account.value}"
            return usageResult
        }

        var activityResult: ApiResult<Map<String, Long>> = ApiResult.Success(mapOf("d1" to 5_000L), 200)

        override suspend fun lastActivity(account: AccountId, serverId: String): ApiResult<Map<String, Long>> {
            calls += "activity:${account.value}:$serverId"
            return activityResult
        }

        var protocolsResult: ApiResult<Map<String, String>> = ApiResult.Success(mapOf("d1" to "DOT", "d2" to "DOH"), 200)
        var protocolsGate: CompletableDeferred<Unit>? = null

        override suspend fun protocols(account: AccountId, serverId: String): ApiResult<Map<String, String>> {
            calls += "protocols:${account.value}:$serverId"
            protocolsGate?.await()
            return protocolsResult
        }

        var countsFor: (AdGuardStatsSpan) -> ApiResult<Map<String, AdGuardCounts>> =
            { ApiResult.Success(mapOf("d1" to AdGuardCounts(2_412, 17)), 200) }
        var countsGate: CompletableDeferred<Unit>? = null

        override suspend fun counts(account: AccountId, span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>> {
            calls += "counts:${account.value}:$span"
            val answer = countsFor(span)
            countsGate?.also { countsGate = null }?.await()
            return answer
        }

        override suspend fun createDevice(
            account: AccountId,
            name: String,
            type: AdGuardDeviceType,
            serverId: String,
        ): ApiResult<AdGuardDevice> {
            calls += "create:${account.value}:$serverId:$name:$type"
            createGate?.await()
            // Like the real server: a device that was added counts towards the plan's usage from then on.
            val usage = (usageResult as? ApiResult.Success)?.value
            if (createResult is ApiResult.Success && usage != null) {
                usageResult = ApiResult.Success(usage.copy(used = usage.used + 1), 200)
            }
            return createResult
        }
    }

    private val calls = FakeCalls()
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null))

    private suspend fun accounts(
        server: String? = "s1",
        credential: AdGuardCredential = AdGuardCredential.ApiKey("key"),
    ): AccountRepository =
        repository(ioDispatcher = dispatcher).apply {
            saveSignIn(
                DnsService.ADGUARD,
                "me@example.com",
                AccountCredential.AdGuard(credential),
                activate = true,
                target = null,
            )
            if (server != null) setProfile(AccountId("id-1"), server, "Default")
        }

    private fun viewModel(accounts: AccountRepository) =
        AdGuardDevicesViewModel(accounts, calls, phone, suggestedName = "Pixel 9")

    private fun creates() = calls.calls.count { it.startsWith("create") }

    // --- the protocol of each device (W5) ---

    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    @Test
    fun `the protocols come after the list, which doesn't wait for them`() = runTest(dispatcher) {
        calls.protocolsGate = CompletableDeferred()
        val vm = viewModel(accounts(credential = password))

        vm.open()
        advanceUntilIdle()
        assertEquals(2, vm.state.value.rows.size)
        assertFalse(vm.state.value.loading)

        calls.protocolsGate?.complete(Unit)
        advanceUntilIdle()
        // Only beside a last activity: the laptop has sent nothing.
        assertEquals(mapOf("d1" to "DOT", "d2" to null), vm.state.value.rows.associate { it.device.id to it.protocol })
    }

    @Test
    fun `a failed read keeps the protocols that were known`() = runTest(dispatcher) {
        val vm = viewModel(accounts(credential = password))
        vm.open()
        advanceUntilIdle()

        calls.protocolsResult = ApiResult.NetworkFailure(IOException("offline"))
        vm.refresh()
        advanceUntilIdle()

        assertEquals("DOT", vm.state.value.rows.first { it.device.id == "d1" }.protocol)
    }

    @Test
    fun `an API key isn't asked for what it can't read`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        assertTrue(calls.calls.none { it.startsWith("protocols") })
        assertTrue(vm.state.value.rows.all { it.protocol == null })
    }

    // --- the list ---

    @Test
    fun `opening loads the server's devices and the plan usage`() = runTest(dispatcher) {
        val vm = viewModel(accounts())

        vm.open()
        vm.open() // a second open while the first load runs asks nothing more
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(listOf(laptop, pixel), state.devices)
        assertEquals(AdGuardUsage(2, 5), state.usage)
        assertTrue(state.loaded)
        assertFalse(state.loading)
        assertEquals(listOf("activity:id-1:s1", "counts:id-1:Hours24", "devices:id-1:s1", "usage:id-1"), calls.calls.sorted())
    }

    @Test
    fun `opening again reads the list again quietly, keeping it on screen meanwhile`() = runTest(dispatcher) {
        // Coming back from a device's page, where it may have been renamed, moved or removed (plan Task 4c).
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.devicesGate = CompletableDeferred()

        vm.open()
        advanceUntilIdle()
        assertTrue(vm.state.value.refreshing)
        assertFalse(vm.state.value.loading)
        assertEquals(listOf(laptop, pixel), vm.state.value.devices)

        calls.devicesFor = { _, _ -> ApiResult.Success(listOf(pixel), 200) }
        calls.devicesGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(pixel), vm.state.value.devices)
        assertEquals(2, calls.calls.count { it.startsWith("devices") })
    }

    // --- requests and blocked ---

    @Test
    fun `each row has its numbers, and a device AdGuard has none for had no requests`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        assertEquals(mapOf("d1" to AdGuardCounts(2_412, 17), "d2" to AdGuardCounts(0, 0)), vm.counts())
    }

    @Test
    fun `numbers that can't be read are missing, not zero, and the list is shown all the same`() = runTest(dispatcher) {
        calls.countsFor = { ApiResult.ServerFailure(500, emptyList()) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        assertEquals(mapOf("d1" to null, "d2" to null), vm.counts())
        assertNull(vm.state.value.error)
    }

    @Test
    fun `another period asks for the numbers only, and marks the old ones until they are there`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        calls.countsFor = { ApiResult.Success(mapOf("d1" to AdGuardCounts(9, 1)), 200) }

        vm.setSpan(AdGuardStatsSpan.Days7)
        vm.setSpan(AdGuardStatsSpan.Days7)
        assertTrue(vm.state.value.outdated)
        advanceUntilIdle()

        assertEquals(listOf("counts:id-1:Days7"), calls.calls)
        assertEquals(AdGuardCounts(9, 1), vm.counts()["d1"])
        assertFalse(vm.state.value.outdated)
    }

    @Test
    fun `numbers of another period never stand under this one's name`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        calls.countsFor = { ApiResult.NetworkFailure(IOException("offline")) }
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertNull(vm.counts()["d1"])

        // A slow answer for 30 days arrives after the user went on to 90.
        val slow = CompletableDeferred<Unit>()
        calls.countsGate = slow
        calls.countsFor = { span -> ApiResult.Success(mapOf("d1" to AdGuardCounts(span.ordinal.toLong(), 0)), 200) }
        vm.setSpan(AdGuardStatsSpan.Days30)
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Days90)
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardStatsSpan.Days90.ordinal.toLong(), vm.counts()["d1"]?.requests)
    }

    @Test
    fun `another period during the first read doesn't lose the list`() = runTest(dispatcher) {
        calls.devicesGate = CompletableDeferred()
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        vm.setSpan(AdGuardStatsSpan.Days7)
        calls.devicesGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(laptop, pixel), vm.state.value.devices)
        assertFalse(vm.state.value.loading)
        assertEquals("counts:id-1:Days7", calls.calls.last { it.startsWith("counts") })
    }

    private fun AdGuardDevicesViewModel.counts() = state.value.rows.associate { it.device.id to it.counts }

    @Test
    fun `another server chosen in Settings loads that server's devices`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")

        vm.open()
        advanceUntilIdle()

        assertTrue("devices:id-1:s2" in calls.calls)
        assertEquals("s2", vm.state.value.serverId)
    }

    @Test
    fun `without a chosen server nothing is asked`() = runTest(dispatcher) {
        val vm = viewModel(accounts(server = null))

        vm.open()
        advanceUntilIdle()

        assertTrue(calls.calls.isEmpty())
        assertNull(vm.state.value.serverId)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `nothing is loaded when the active account is not an AdGuard account`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.NEXTDNS, "n@example.com", AccountCredential.NextDnsApiKey("k"), activate = true, target = null)
        }
        val vm = viewModel(accounts)

        vm.open()
        advanceUntilIdle()

        assertTrue(calls.calls.isEmpty())
        assertNull(vm.state.value.account)
    }

    @Test
    fun `refresh asks again and a failed refresh keeps the list`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.devicesFor = { _, _ -> ApiResult.NetworkFailure(IOException("offline")) }

        vm.refresh()
        advanceUntilIdle()

        assertEquals(2, calls.calls.count { it.startsWith("devices") })
        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        assertEquals(listOf(laptop, pixel), vm.state.value.devices)
        assertFalse(vm.state.value.refreshing)
    }

    @Test
    fun `opening again after a failed load tries again`() = runTest(dispatcher) {
        calls.devicesFor = { _, _ -> ApiResult.NetworkFailure(IOException("offline")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertFalse(vm.state.value.loaded)
        calls.devicesFor = { _, _ -> ApiResult.Success(listOf(pixel), 200) }

        vm.open()
        advanceUntilIdle()

        assertNull(vm.state.value.error)
        assertEquals(listOf(pixel), vm.state.value.devices)
    }

    @Test
    fun `each row says when its device was last active`() = runTest(dispatcher) {
        val vm = viewModel(accounts())

        vm.open()
        advanceUntilIdle()

        // pixel (d1) sent requests; laptop (d2) none in the last 90 days.
        assertEquals(mapOf("d2" to null, "d1" to 5_000L), vm.state.value.rows.associate { it.device.id to it.lastActivityMillis })
    }

    @Test
    fun `a failed activity read only leaves the activity out`() = runTest(dispatcher) {
        calls.activityResult = ApiResult.NetworkFailure(IOException("offline"))
        val vm = viewModel(accounts())

        vm.open()
        advanceUntilIdle()

        assertNull(vm.state.value.error)
        assertEquals(listOf(laptop, pixel), vm.state.value.devices)
        assertTrue(vm.state.value.rows.all { it.lastActivityMillis == null })
    }

    @Test
    fun `a failed usage read alone doesn't fail the page`() = runTest(dispatcher) {
        calls.usageResult = ApiResult.ServerFailure(500, emptyList())
        val vm = viewModel(accounts())

        vm.open()
        advanceUntilIdle()

        assertNull(vm.state.value.error)
        assertNull(vm.state.value.usage)
        assertEquals(listOf(laptop, pixel), vm.state.value.devices)
    }

    @Test
    fun `a refused credential reads as signed out`() = runTest(dispatcher) {
        calls.devicesFor = { _, _ -> ApiResult.ServerFailure(401, emptyList()) }
        val vm = viewModel(accounts())

        vm.open()
        advanceUntilIdle()

        assertEquals(AdGuardLoadError.SignedOut, vm.state.value.error)
    }

    @Test
    fun `an answer for an account that is no longer active is dropped`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.devicesGate = CompletableDeferred()
        calls.devicesGateAccount = "id-1"
        calls.devicesFor = { account, _ ->
            ApiResult.Success(if (account.value == "id-1") listOf(pixel) else listOf(laptop), 200)
        }
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle() // account 1's list is still on its way
        accounts.saveSignIn(
            DnsService.ADGUARD, "other@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("k2")),
            activate = true, target = null,
        )
        accounts.setProfile(AccountId("id-2"), "s9", "Other")
        advanceUntilIdle()

        vm.open()
        advanceUntilIdle() // account 2's list arrives first
        assertEquals(listOf(laptop), vm.state.value.devices)
        calls.devicesGate?.complete(Unit) // then account 1's late answer
        advanceUntilIdle()

        assertEquals("other@example.com", vm.state.value.account?.email)
        assertEquals(listOf(laptop), vm.state.value.devices)
        assertTrue(vm.state.value.loaded)
    }

    // --- "This phone" ---

    @Test
    fun `the device this phone uses is marked, and only while the phone uses it`() = runTest(dispatcher) {
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "D1.d.adguard-dns.com")
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        assertEquals(listOf(false, true), vm.state.value.rows.map { it.isThisPhone })
        assertFalse(vm.state.value.phoneUsesUnknownDevice)

        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = "d1.d.adguard-dns.com")
        advanceUntilIdle()

        assertEquals(listOf(false, false), vm.state.value.rows.map { it.isThisPhone })
    }

    @Test
    fun `a phone on an AdGuard device this server doesn't list is told so`() = runTest(dispatcher) {
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "gone.d.adguard-dns.com")
        val vm = viewModel(accounts())
        assertFalse(vm.state.value.phoneUsesUnknownDevice) // nothing loaded yet: nothing to compare with

        vm.open()
        advanceUntilIdle()

        assertTrue(vm.state.value.phoneUsesUnknownDevice)
        assertTrue(vm.state.value.rows.none { it.isThisPhone })
    }

    @Test
    fun `a phone on another provider is neither marked nor told about`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        assertFalse(vm.state.value.phoneUsesUnknownDevice)
        assertTrue(vm.state.value.rows.none { it.isThisPhone })
    }

    // --- "Add device" ---

    @Test
    fun `the form starts with this phone's model as an Android device`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        vm.startAdding()

        val form = vm.state.value.addForm
        assertEquals("Pixel 9", form?.name)
        assertEquals(AdGuardDeviceType.Android, form?.type)
        assertNull(form?.error)
    }

    @Test
    fun `an empty or too long name is refused without asking AdGuard`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.startAdding()

        vm.setAddName("   ")
        vm.confirmAdd()
        advanceUntilIdle()
        assertEquals(AdGuardNameError.Required, vm.state.value.addForm?.nameError)

        vm.setAddName("x".repeat(65))
        vm.confirmAdd()
        advanceUntilIdle()
        assertEquals(AdGuardNameError.TooLong, vm.state.value.addForm?.nameError)

        assertEquals(0, creates())
        assertEquals(1, calls.calls.count { it.startsWith("usage") }) // only the page's own read
    }

    @Test
    fun `typing clears the name error`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.startAdding()
        vm.setAddName("")
        vm.confirmAdd()
        advanceUntilIdle()

        vm.setAddName("T")

        assertNull(vm.state.value.addForm?.nameError)
    }

    @Test
    fun `at the plan's device limit nothing is added and the limit is shown`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.usageResult = ApiResult.Success(AdGuardUsage(5, 5), 200)
        vm.startAdding()

        vm.confirmAdd()
        advanceUntilIdle()

        assertEquals(0, creates())
        assertEquals(AdGuardAddDeviceError.LimitReached, vm.state.value.addForm?.error)
        assertEquals(AdGuardUsage(5, 5), vm.state.value.usage)
        assertFalse(vm.state.value.addForm?.submitting ?: true)
    }

    @Test
    fun `adding asks AdGuard once, closes the form, shows the device and reads the list again`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.startAdding()
        vm.setAddName("  Living room ")
        vm.setAddType(AdGuardDeviceType.SmartTv)
        calls.devicesFor = { _, _ -> ApiResult.Success(listOf(laptop, tv, pixel), 200) }

        vm.confirmAdd()
        vm.confirmAdd() // a second tap while the first runs
        advanceUntilIdle()

        assertEquals(listOf("create:id-1:s1:Living room:SmartTv"), calls.calls.filter { it.startsWith("create") })
        val state = vm.state.value
        assertNull(state.addForm)
        assertEquals(tv, state.added)
        assertEquals(listOf(laptop, tv, pixel), state.devices)
        assertEquals(2, calls.calls.count { it.startsWith("devices") })
        // Read at the start, before the add and again after it: the usage shown is the server's.
        assertEquals(3, calls.calls.count { it.startsWith("usage") })
        assertEquals(AdGuardUsage(3, 5), state.usage)

        vm.consumeAdded()
        assertNull(vm.state.value.added)
    }

    @Test
    fun `the added device is shown even when the list can't be read again`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.startAdding()
        calls.devicesFor = { _, _ -> ApiResult.NetworkFailure(IOException("offline")) }

        vm.confirmAdd()
        advanceUntilIdle()

        assertEquals(listOf(laptop, tv, pixel), vm.state.value.devices) // sorted by name, like the list
    }

    @Test
    fun `AdGuard's refusals keep the form open with their own message`() = runTest(dispatcher) {
        val cases = listOf(
            ApiResult.ServerFailure(429, emptyList()) to AdGuardAddDeviceError.LimitReached,
            ApiResult.ServerFailure(400, listOf(ApiProblem("FIELD_REACHED_LIMIT", "dns_server_id"))) to
                AdGuardAddDeviceError.LimitReached,
            ApiResult.ServerFailure(400, listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_WRONG_LENGTH", "name"))) to
                AdGuardAddDeviceError.NameRefused,
            ApiResult.ServerFailure(403, emptyList()) to AdGuardAddDeviceError.NotAllowed,
            ApiResult.ServerFailure(404, emptyList()) to AdGuardAddDeviceError.ServerGone,
            ApiResult.ServerFailure(400, listOf(ApiProblem("INSUFFICIENT_LICENSE_TYPE"))) to
                AdGuardAddDeviceError.NotInPlan,
            ApiResult.ServerFailure(429, listOf(ApiProblem("TOO_MANY_REQUESTS"))) to
                AdGuardAddDeviceError.TooManyRequests,
            ApiResult.NetworkFailure(IOException("offline")) to AdGuardAddDeviceError.Offline,
            ApiResult.ServerFailure(500, emptyList()) to AdGuardAddDeviceError.Unknown,
        )
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        for ((answer, expected) in cases) {
            calls.createResult = answer
            vm.startAdding()
            vm.setAddName("TV")

            vm.confirmAdd()
            advanceUntilIdle()

            val form = vm.state.value.addForm
            assertEquals("answer $answer", expected, form?.error)
            assertEquals("TV", form?.name)
            assertFalse(form?.submitting ?: true)
            vm.dismissAdd()
        }
        assertEquals(listOf(laptop, pixel), vm.state.value.devices)
    }

    @Test
    fun `a refused sign-in closes the form and the page asks to sign in again`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.createResult = ApiResult.ServerFailure(401, emptyList())
        vm.startAdding()

        vm.confirmAdd()
        advanceUntilIdle()

        assertNull(vm.state.value.addForm)
        assertEquals(AdGuardLoadError.SignedOut, vm.state.value.error)
    }

    @Test
    fun `a failed limit read is shown and nothing is added`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.usageResult = ApiResult.NetworkFailure(IOException("offline"))
        vm.startAdding()

        vm.confirmAdd()
        advanceUntilIdle()

        assertEquals(0, creates())
        assertEquals(AdGuardAddDeviceError.Offline, vm.state.value.addForm?.error)
    }

    @Test
    fun `no known device limit doesn't stop adding`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.usageResult = ApiResult.Success(null, 200)
        vm.startAdding()

        vm.confirmAdd()
        advanceUntilIdle()

        assertEquals(1, creates())
        assertNull(vm.state.value.addForm)
    }

    @Test
    fun `the form can't be closed while AdGuard is asked`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.createGate = CompletableDeferred()
        vm.startAdding()
        vm.confirmAdd()
        advanceUntilIdle()
        assertTrue(vm.state.value.addForm?.submitting == true)

        vm.dismissAdd()
        vm.setAddName("changed")

        assertEquals("Pixel 9", vm.state.value.addForm?.name)
        calls.createGate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.addForm)
    }

    @Test
    fun `a device added for an account that is no longer active doesn't join the new account's list`() =
        runTest(dispatcher) {
            val accounts = accounts()
            calls.devicesFor = { account, _ ->
                ApiResult.Success(if (account.value == "id-1") listOf(pixel) else listOf(laptop), 200)
            }
            val vm = viewModel(accounts)
            vm.open()
            advanceUntilIdle()
            calls.createGate = CompletableDeferred()
            vm.startAdding()
            vm.confirmAdd()
            advanceUntilIdle()
            accounts.saveSignIn(
                DnsService.ADGUARD, "other@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("k2")),
                activate = true, target = null,
            )
            accounts.setProfile(AccountId("id-2"), "s9", "Other")
            advanceUntilIdle()
            vm.open()
            advanceUntilIdle()

            calls.createGate?.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(laptop), vm.state.value.devices)
            assertNull(vm.state.value.added)
            assertNull(vm.state.value.addForm)
        }
}
