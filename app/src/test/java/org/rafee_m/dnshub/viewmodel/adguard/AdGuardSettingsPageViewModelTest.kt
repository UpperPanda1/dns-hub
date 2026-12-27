package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingId
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * A page of AdGuard server switches (plan 2026-12-17-adguard-settings-foundation-and-security, Task 2), on a real
 * account store with fake storage, fake AdGuard calls and a real [AdGuardServerWrites].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardSettingsPageViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val security = AdGuardSettingRegistry.security
    private val master = AdGuardSettingRegistry.securityEnabled
    private val nrd = AdGuardSettingRegistry.blockNewlyRegisteredDomains

    private fun stored(): MutableMap<AdGuardSettingId, Boolean?> = mutableMapOf(
        AdGuardSettingRegistry.securityEnabled.id to true,
        AdGuardSettingRegistry.blockDangerousDomains.id to true,
        AdGuardSettingRegistry.blockNewlyRegisteredDomains.id to false,
        AdGuardSettingRegistry.typosquatting.id to false,
        AdGuardSettingRegistry.homoglyph.id to false,
    )

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        /** What AdGuard holds per server; a write that "applies" changes it, so a re-read shows it. */
        val servers = mutableMapOf("s1" to stored(), "s2" to stored())
        var readResult: (() -> ApiResult<AdGuardServerSettingsSnapshot>)? = null
        var writeResult: ApiResult<Unit> = ApiResult.Success(Unit, 200)

        /** Whether AdGuard applies the write, whatever [writeResult] says (docs/API.md §3.5: a 500 that applied). */
        var applies: Boolean? = null
        var writeGate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            calls += "read:${account.value}:$serverId"
            readResult?.let { return it() }
            return servers[serverId]?.let { ApiResult.Success(it.toSnapshot(), 200) }
                ?: ApiResult.ServerFailure(404, emptyList())
        }

        override suspend fun write(
            account: AccountId,
            serverId: String,
            setting: AdGuardBooleanSetting,
            value: Boolean,
        ): ApiResult<Unit> {
            calls += "write:${account.value}:$serverId:${setting.id.value}:$value"
            writeGate?.await()
            if (applies ?: (writeResult is ApiResult.Success)) servers[serverId]?.set(setting.id, value)
            return writeResult
        }

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
            error("not used here")

        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> = error("the Security page edits no list")
    }

    /** What a settings read returns for the Security values this fake keeps (plan 2026-12-18, Task 1). */
    private fun Map<AdGuardSettingId, Boolean?>.toSnapshot() = AdGuardServerSettingsSnapshot(
        safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(
            enabled = this[AdGuardSettingRegistry.securityEnabled.id],
            blockDangerousDomains = this[AdGuardSettingRegistry.blockDangerousDomains.id],
            blockNewlyRegisteredDomains = this[AdGuardSettingRegistry.blockNewlyRegisteredDomains.id],
            typosquatting = this[AdGuardSettingRegistry.typosquatting.id],
            homoglyph = this[AdGuardSettingRegistry.homoglyph.id],
        ),
    )

    private val calls = FakeCalls()
    private val writes = AdGuardServerWrites()

    private suspend fun accounts(server: String? = "s1"): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(
            DnsService.ADGUARD,
            "me@example.com",
            AccountCredential.AdGuard(AdGuardCredential.ApiKey("key")),
            activate = true,
            target = null,
        )
        setProfile(AccountId("id-1"), server, server?.let { "Default" })
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardSettingsPageViewModel(security, accounts, calls, writes)

    private suspend fun opened(accounts: AccountRepository? = null): AdGuardSettingsPageViewModel =
        viewModel(accounts ?: accounts()).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun AdGuardSettingsPageViewModel.value(setting: AdGuardBooleanSetting) = state.value.values[setting.id]

    private fun writeCalls() = calls.calls.filter { it.startsWith("write") }

    // --- opening ---

    @Test
    fun `without a signed-in AdGuard account nothing is asked`() = runTest(dispatcher) {
        val accounts = repository(ioDispatcher = dispatcher)

        val vm = opened(accounts)

        assertTrue(calls.calls.isEmpty())
        assertNull(vm.state.value.account)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `without a chosen server nothing is asked`() = runTest(dispatcher) {
        val vm = opened(accounts(server = null))

        assertTrue(calls.calls.isEmpty())
        assertEquals("id-1", vm.state.value.account?.id?.value)
        assertNull(vm.state.value.serverName)
    }

    @Test
    fun `opening reads the chosen server's settings once`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(listOf("read:id-1:s1"), calls.calls)
        assertEquals(true, vm.value(master))
        assertEquals(false, vm.value(nrd))
        assertTrue(vm.state.value.loaded)
        assertEquals("Default", vm.state.value.serverName)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `opening again reads again quietly, keeping the switches meanwhile`() = runTest(dispatcher) {
        val vm = opened()
        calls.servers.getValue("s1")[nrd.id] = true

        vm.open()
        assertTrue(vm.state.value.refreshing)
        assertEquals(false, vm.value(nrd))
        advanceUntilIdle()

        assertEquals(true, vm.value(nrd))
        assertFalse(vm.state.value.refreshing)
    }

    @Test
    fun `a failed read says why`() = runTest(dispatcher) {
        calls.readResult = { ApiResult.NetworkFailure(IOException("offline")) }
        assertEquals(AdGuardLoadError.Offline, opened().state.value.error)

        calls.readResult = { ApiResult.ServerFailure(401, emptyList()) }
        assertEquals(AdGuardLoadError.SignedOut, opened().state.value.error)

        calls.readResult = { ApiResult.ServerFailure(500, emptyList()) }
        assertEquals(AdGuardLoadError.Unknown, opened().state.value.error)
    }

    @Test
    fun `a server that no longer exists says so`() = runTest(dispatcher) {
        calls.servers.remove("s1")

        val state = opened().state.value

        assertTrue(state.gone)
        assertNull(state.error)
        assertFalse(state.loaded)
    }

    @Test
    fun `another server opens with its own values, never the previous one's`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts)
        calls.servers.getValue("s2")[nrd.id] = true

        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        vm.open()
        assertFalse(vm.state.value.loaded)
        assertNull(vm.value(nrd))
        advanceUntilIdle()

        assertEquals(true, vm.value(nrd))
        assertEquals("Kids", vm.state.value.serverName)
    }

    // --- writing ---

    @Test
    fun `a switch shows the new value at once, then the write and the re-read run`() = runTest(dispatcher) {
        val vm = opened()

        vm.set(nrd, true)
        assertEquals(true, vm.value(nrd))
        assertEquals(nrd.id, vm.state.value.saving)
        advanceUntilIdle()

        assertEquals(listOf("read:id-1:s1", "write:id-1:s1:safebrowsing.block_nrd:true", "read:id-1:s1"), calls.calls)
        assertEquals(true, vm.value(nrd))
        assertNull(vm.state.value.saving)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `the re-read wins over a failed status`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(500, emptyList())
        calls.applies = true

        vm.set(nrd, true)
        advanceUntilIdle()

        assertEquals(true, vm.value(nrd))
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `the re-read wins over a success status`() = runTest(dispatcher) {
        val vm = opened()
        calls.applies = false

        vm.set(nrd, true)
        advanceUntilIdle()

        assertEquals(false, vm.value(nrd))
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Unknown), vm.state.value.notice)
    }

    @Test
    fun `the re-read also brings changes made elsewhere meanwhile`() = runTest(dispatcher) {
        val vm = opened()
        calls.servers.getValue("s1")[AdGuardSettingRegistry.homoglyph.id] = true

        vm.set(nrd, true)
        advanceUntilIdle()

        assertEquals(true, vm.value(AdGuardSettingRegistry.homoglyph))
    }

    @Test
    fun `offline, the old value comes back with the connection message`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.NetworkFailure(IOException("offline"))
        calls.readResult = { ApiResult.NetworkFailure(IOException("offline")) }

        vm.set(nrd, true)
        advanceUntilIdle()

        assertEquals(false, vm.value(nrd))
        assertNull(vm.state.value.saving)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), vm.state.value.notice)

        vm.consumeNotice()
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `refused, gone and rate-limited writes each have their message`() = runTest(dispatcher) {
        val vm = opened()
        val cases = listOf(
            ApiResult.ServerFailure(403, emptyList()) to AdGuardSettingWriteError.NotAllowed,
            ApiResult.ServerFailure(404, emptyList()) to AdGuardSettingWriteError.Gone,
            ApiResult.ServerFailure(429, listOf(org.rafee_m.dnshub.domain.ApiProblem("TOO_MANY_REQUESTS"))) to
                AdGuardSettingWriteError.TooManyRequests,
        )
        cases.forEach { (result, error) ->
            calls.writeResult = result
            vm.set(nrd, true)
            advanceUntilIdle()
            assertEquals(false, vm.value(nrd))
            assertEquals(AdGuardSettingsNotice.Failed(error), vm.state.value.notice)
        }
    }

    @Test
    fun `an expired sign-in shows the sign-in error, not a notice`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(401, emptyList())
        calls.readResult = { ApiResult.ServerFailure(401, emptyList()) }

        vm.set(nrd, true)
        advanceUntilIdle()

        assertEquals(AdGuardLoadError.SignedOut, vm.state.value.error)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `one write at a time on the page`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeGate = CompletableDeferred()

        vm.set(nrd, true)
        runCurrent()
        vm.set(AdGuardSettingRegistry.homoglyph, true)
        vm.refresh()
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("write:id-1:s1:safebrowsing.block_nrd:true"), writeCalls())
        assertEquals(false, vm.value(AdGuardSettingRegistry.homoglyph))
    }

    @Test
    fun `nothing is written for the value already shown, an unknown value or a row of another page`() =
        runTest(dispatcher) {
            calls.servers.getValue("s1")[AdGuardSettingRegistry.typosquatting.id] = null
            val vm = opened()
            val otherPage = AdGuardBooleanSetting(AdGuardSettingId("other"), section = null, field = "ip_log_enabled") {
                it.ipLogEnabled
            }

            vm.set(master, true)
            vm.set(AdGuardSettingRegistry.typosquatting, true)
            vm.set(otherPage, true)
            advanceUntilIdle()

            assertTrue(writeCalls().isEmpty())
        }

    @Test
    fun `a write waits while another screen writes the same server`() = runTest(dispatcher) {
        val vm = opened()
        val otherScreen = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        launch {
            writes.run(AccountId("id-1"), "s1") {
                events += "other start"
                otherScreen.await()
                events += "other end"
            }
        }
        runCurrent()

        vm.set(nrd, true)
        runCurrent()
        assertTrue(writeCalls().isEmpty())
        assertEquals(nrd.id, vm.state.value.saving)

        otherScreen.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("other start", "other end"), events)
        assertEquals(1, writeCalls().size)
    }

    @Test
    fun `a write's answer is dropped once another server is shown`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts)
        calls.writeGate = CompletableDeferred()
        calls.servers.getValue("s2")[nrd.id] = false

        vm.set(nrd, true)
        runCurrent()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        vm.open()
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals("Kids", vm.state.value.serverName)
        assertEquals(false, vm.value(nrd))
        assertNull(vm.state.value.saving)
        assertNull(vm.state.value.notice)
    }

    // --- two pages of the same server (AdGuard plan §0.17, EE6) ---

    @Test
    fun `a page opened while another one saves shows what was saved`() = runTest(dispatcher) {
        val accounts = accounts()
        val first = opened(accounts)
        calls.calls.clear()
        calls.writeGate = CompletableDeferred()
        first.set(master, false)
        advanceUntilIdle()

        val second = opened(accounts)
        assertEquals("the read waits", listOf("write:id-1:s1:safebrowsing.enabled:false"), calls.calls)
        assertTrue(second.state.value.loading)
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, second.value(master))
        assertFalse(second.state.value.loading)
    }

    @Test
    fun `a change ends the page's own reading, which leaves the lock free`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts)
        val saving = CompletableDeferred<Unit>()
        launch { writes.run(AccountId("id-1"), "s1") { saving.await() } }
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        // Its read still waits for the lock; the tap drops it and waits in its place.
        vm.set(master, false)
        saving.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, vm.value(master))
        assertNull(vm.state.value.saving)
        assertEquals(false, opened(accounts).value(master))
    }

    @Test
    fun `the caller learns whether a switch really changed`() = runTest(dispatcher) {
        val accounts = accounts()
        val page = AdGuardServerSettingsPage<Nothing>(this, security, accounts, calls, writes)
        val done = mutableListOf<Boolean>()
        page.open()
        advanceUntilIdle()
        page.set(master, false, done::add)
        assertEquals("not before the answer", emptyList<Boolean>(), done)
        advanceUntilIdle()
        calls.applies = false
        page.set(master, true, done::add)
        advanceUntilIdle()
        assertEquals(listOf(true, false), done)

        calls.applies = null
        calls.writeGate = CompletableDeferred()
        page.set(master, true, done::add)
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        page.open()
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals("nothing about a server no longer shown", listOf(true, false), done)
    }
}
