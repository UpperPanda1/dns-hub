package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogFilter
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogOrigin
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogPage
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource

/** The Logs tab of an AdGuard account (plan 2026-12-23-adguard-logs, Task 4), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardLogsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private var clock = 1_000_000L

    /** A request [apart] ms older than the one made before it: far enough apart, by default, not to fold. */
    private fun entry(domain: String = "example.com", apart: Long = 10_000, device: String? = null, source: AdGuardLogSource? = null) =
        AdGuardLogEntry(
            timeMillis = clock.also { clock -= apart },
            domain = domain,
            deviceId = device,
            source = source,
            result = if (source == null) AdGuardLogResult.Processed else AdGuardLogResult.Blocked,
        )

    private fun page(vararg entries: AdGuardLogEntry, next: String? = null): ApiResult<AdGuardLogPage> =
        ApiResult.Success(AdGuardLogPage(entries.toList(), next), 200)

    private fun failure(status: Int): ApiResult<Nothing> = ApiResult.ServerFailure(status, emptyList())
    private val offline: ApiResult<Nothing> = ApiResult.NetworkFailure(IOException("offline"))

    private class FakeCalls : AdGuardLogCalls {
        /** Answers by cursor (`null` = the newest page); overridden per test. */
        var pages: (AccountId, AdGuardLogOrigin, AdGuardLogFilter, String?) -> ApiResult<AdGuardLogPage> =
            { _, _, _, _ -> ApiResult.Success(AdGuardLogPage(emptyList(), null), 200) }
        var gate: CompletableDeferred<Unit>? = null
        var devices: ApiResult<List<AdGuardDevice>> = ApiResult.Success(emptyList(), 200)
        var blocklists: ApiResult<List<AdGuardBlocklist>> = ApiResult.Success(emptyList(), 200)
        var services: ApiResult<List<AdGuardWebService>> = ApiResult.Success(emptyList(), 200)
        val calls = mutableListOf<String>()

        override suspend fun page(
            account: AccountId,
            serverId: String,
            origin: AdGuardLogOrigin,
            filter: AdGuardLogFilter,
            cursor: String?,
        ): ApiResult<AdGuardLogPage> {
            calls += "${account.value}:$serverId:$origin:$filter:$cursor"
            val answer = pages(account, origin, filter, cursor)
            gate?.await()
            return answer
        }

        override suspend fun devices(account: AccountId, serverId: String) = devices.also { calls += "devices" }
        override suspend fun blocklists(account: AccountId) = blocklists.also { calls += "blocklists" }
        override suspend fun services(account: AccountId) = services.also { calls += "services" }
    }

    private val calls = FakeCalls()

    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)
    private val apiKey = AdGuardCredential.ApiKey("key")

    private suspend fun accounts(credential: AdGuardCredential = password, server: String? = "s1"): AccountRepository =
        repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential, server) }

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential, server: String?) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        if (server != null) setProfile(requireNotNull(active.value).id, server, "Default")
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardLogsViewModel(accounts, calls, foldDispatcher = dispatcher)

    private fun AdGuardLogsViewModel.domains() = state.value.rows.map { it.newest.domain }
    private fun pageCalls() = calls.calls.filter { ":" in it }

    // --- first page ---

    @Test
    fun `nothing is asked before the tab opens`() = runTest(dispatcher) {
        viewModel(accounts())
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)
    }

    @Test
    fun `a password sign-in reads the website's log, an API key the official one`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        viewModel(accounts(password)).open()
        advanceUntilIdle()
        viewModel(accounts(apiKey)).open()
        advanceUntilIdle()

        assertEquals(listOf("id-1:s1:Website:All:null", "id-1:s1:Official:All:null"), calls.calls)
    }

    @Test
    fun `opening shows the newest page, once`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), entry("b.com")) }
        val vm = viewModel(accounts())

        vm.open()
        vm.open()
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()

        assertEquals(1, pageCalls().size)
        assertEquals(listOf("a.com", "b.com"), vm.domains())
        assertTrue(vm.state.value.loaded)
        assertFalse(vm.state.value.loading)
        assertEquals(AdGuardLogMore.End, vm.state.value.more)
    }

    @Test
    fun `an empty log is loaded, not an error`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertTrue(vm.state.value.loaded)
        assertNull(vm.state.value.error)
        assertEquals(AdGuardLogMore.End, vm.state.value.more)
    }

    @Test
    fun `without a server or a signed-in AdGuard account nothing is asked`() = runTest(dispatcher) {
        val vm = viewModel(accounts(server = null))
        vm.open()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)
        assertNull(vm.state.value.account)
    }

    @Test
    fun `a failed first page says why, and refresh tries again`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> offline }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        assertFalse(vm.state.value.loaded)

        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals(listOf("a.com"), vm.domains())
    }

    // --- which log ---

    @Test
    fun `an answer the app can't use moves to the official log for good`() = runTest(dispatcher) {
        listOf(failure(400), failure(404), ApiResult.SerializationFailure(IllegalStateException())).forEach { broken ->
            calls.calls.clear()
            calls.pages = { _, origin, _, cursor ->
                if (origin == AdGuardLogOrigin.Website) broken else page(entry("official.com"), next = if (cursor == null) "c2" else null)
            }
            val vm = viewModel(accounts())
            vm.open()
            advanceUntilIdle()
            assertEquals(listOf("official.com"), vm.domains())
            vm.loadMore()
            advanceUntilIdle()
            vm.refresh()
            advanceUntilIdle()

            assertEquals(
                listOf("Website:All:null", "Official:All:null", "Official:All:c2", "Official:All:null"),
                pageCalls().map { it.removePrefix("id-1:s1:") },
            )
        }
    }

    @Test
    fun `a 401 tries the official log once and the website again next time`() = runTest(dispatcher) {
        calls.pages = { _, origin, _, _ -> if (origin == AdGuardLogOrigin.Website) failure(401) else page(entry("a.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(listOf("a.com"), vm.domains())

        calls.pages = { _, _, _, _ -> page(entry("b.com")) }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("Website", "Official", "Website"), pageCalls().map { it.split(":")[2] })
    }

    @Test
    fun `offline, a refusal and a server error are not asked twice`() = runTest(dispatcher) {
        listOf(offline, failure(403), failure(429), failure(500)).forEach { result ->
            calls.calls.clear()
            calls.pages = { _, _, _, _ -> result }
            viewModel(accounts()).open()
            advanceUntilIdle()
            assertEquals(1, pageCalls().size)
        }
    }

    @Test
    fun `a failed older page never changes the log`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> if (cursor == null) page(entry("a.com"), next = "c2") else failure(404) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()

        assertEquals(AdGuardLogMore.Failed, vm.state.value.more)
        assertEquals("page 1 stays", listOf("a.com"), vm.domains())
        assertNull("the list itself is fine", vm.state.value.error)
        assertTrue(pageCalls().none { "Official" in it })
    }

    // --- older pages ---

    @Test
    fun `older pages are added until the end`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor ->
            when (cursor) {
                null -> page(entry("a.com"), next = "c2")
                "c2" -> page(entry("b.com"), next = "c3")
                else -> page(entry("c.com"))
            }
        }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLogMore.Idle, vm.state.value.more)
        vm.loadMore()
        vm.loadMore() // tapping or scrolling twice asks once
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()
        vm.loadMore() // at the end: nothing
        advanceUntilIdle()

        assertEquals(listOf("a.com", "b.com", "c.com"), vm.domains())
        assertEquals(AdGuardLogMore.End, vm.state.value.more)
        assertEquals(3, pageCalls().size)
        assertEquals(3, vm.state.value.pages)
    }

    @Test
    fun `a page that only folds into the last row goes on by itself`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor ->
            when (cursor) {
                null -> page(entry("a.com", apart = 100), next = "c2")
                "c2" -> page(entry("a.com", apart = 100), next = "c3")
                else -> page(entry("a.com", apart = 10_000), entry("b.com"), next = "c4")
            }
        }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("a.com", "b.com"), vm.domains())
        assertEquals("three lookups, one row", 3, vm.state.value.rows.first().entries.size)
        assertEquals(AdGuardLogMore.Idle, vm.state.value.more)
    }

    @Test
    fun `after five pages with nothing to show it waits for the user`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> page(next = "after-$cursor") }
        val vm = viewModel(accounts())
        vm.setFilter(AdGuardLogFilter.Blocked)
        vm.open()
        advanceUntilIdle()

        assertEquals("the first page and five more", 6, pageCalls().size)
        assertEquals(AdGuardLogMore.Paused, vm.state.value.more)
        assertTrue(vm.state.value.loaded)
        vm.loadMore()
        advanceUntilIdle()
        assertEquals("\"Load more\" reads five more", 11, pageCalls().size)
    }

    @Test
    fun `an older page that failed is asked again only on request`() = runTest(dispatcher) {
        var fail = true
        calls.pages = { _, _, _, cursor ->
            if (cursor == null) page(entry("a.com"), next = "c2") else if (fail) offline else page(entry("b.com"))
        }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(2, pageCalls().size)

        fail = false
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a.com", "b.com"), vm.domains())
    }

    // --- refresh ---

    @Test
    fun `refresh keeps the rows until the newest page is there, then starts from it`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> if (cursor == null) page(entry("a.com"), next = "c2") else page(entry("b.com"), next = "c3") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()

        val gate = CompletableDeferred<Unit>()
        calls.gate = gate
        calls.pages = { _, _, _, _ -> page(entry("new.com"), next = "n2") }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a.com", "b.com"), vm.domains())
        assertTrue(vm.state.value.refreshing)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new.com"), vm.domains())
        assertEquals(1, vm.state.value.pages)
    }

    @Test
    fun `a failed refresh keeps the rows and their older pages`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> if (cursor == null) page(entry("a.com"), next = "c2") else page(entry("b.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val older = calls.pages
        calls.pages = { _, _, _, _ -> offline }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
        assertEquals(listOf("a.com"), vm.domains())
        assertEquals("older pages wait for a tap, not for the list's own trigger", AdGuardLogMore.Paused, vm.state.value.more)

        calls.pages = older
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a.com", "b.com"), vm.domains())
    }

    @Test
    fun `a refresh during an older page, and failing, loses no page`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> if (cursor == null) page(entry("a.com"), next = "c2") else page(entry("b.com"), next = "c3") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val older = calls.pages
        calls.gate = CompletableDeferred()
        vm.loadMore()
        testScheduler.runCurrent()
        calls.gate = null
        calls.pages = { _, _, _, _ -> offline }
        vm.refresh()
        advanceUntilIdle()

        calls.pages = older
        calls.calls.clear()
        vm.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("id-1:s1:Website:All:c2"), pageCalls())
        assertEquals(listOf("a.com", "b.com"), vm.domains())
    }

    @Test
    fun `coming back to the tab reads the newest page again, however far the user had scrolled`() = runTest(dispatcher) {
        // The list starts at the top again after a tab change, so an hour-old first row must not stay there (review 1).
        calls.pages = { _, _, _, cursor -> if (cursor == null) page(entry("a.com"), next = "c2") else page(entry("b.com"), next = "c3") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.loadMore()
        advanceUntilIdle()
        calls.pages = { _, _, _, _ -> page(entry("new.com")) }
        vm.open()
        assertEquals("the kept rows show meanwhile", listOf("a.com", "b.com"), vm.domains())
        advanceUntilIdle()
        assertEquals(listOf("new.com"), vm.domains())
    }

    @Test
    fun `a rotation keeps the rows and asks nothing`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), next = "c2") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.open(restored = true)
        advanceUntilIdle()
        assertEquals(1, pageCalls().size)
        assertEquals(listOf("a.com"), vm.domains())
    }

    @Test
    fun `after the app was killed, a restored screen loads`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        val vm = viewModel(accounts())
        vm.open(restored = true)
        advanceUntilIdle()
        assertEquals(listOf("a.com"), vm.domains())
    }

    @Test
    fun `while a refresh runs, nothing says the log is empty`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> page(next = "after-$cursor") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals("nothing found, but more to look at", null, vm.state.value.empty)
        calls.gate = CompletableDeferred()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(null, vm.state.value.empty)

        calls.gate?.complete(Unit)
        calls.pages = { _, _, _, _ -> page() }
        vm.setFilter(AdGuardLogFilter.Blocked)
        advanceUntilIdle()
        assertEquals("only a finished read to the end says so", AdGuardLogFilter.Blocked, vm.state.value.empty)
    }

    // --- filter ---

    @Test
    fun `changing the filter during a load shows only the new filter's answer`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        calls.gate = gate
        calls.pages = { _, _, filter, _ -> page(entry("$filter.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setFilter(AdGuardLogFilter.Blocked)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(AdGuardLogFilter.Blocked, vm.state.value.filter)
        assertEquals(listOf("Blocked.com"), vm.domains())
        vm.setFilter(AdGuardLogFilter.Blocked)
        advanceUntilIdle()
        assertEquals("the same filter asks nothing", 2, pageCalls().size)
    }

    // --- several accounts ---

    @Test
    fun `another account clears the rows at once and drops the late answer`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.pages = { account, _, _, _ -> page(entry("${account.value}.com"), next = "c2") }
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        calls.gate = gate
        vm.loadMore()
        advanceUntilIdle()

        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE), "s2")
        advanceUntilIdle()
        assertEquals("gone before the tab is opened again", emptyList<String>(), vm.domains())
        assertEquals("and the screen is told whose log comes next", "s2", vm.state.value.account?.profileId)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("the late page isn't shown", emptyList<String>(), vm.domains())

        vm.open()
        advanceUntilIdle()
        assertEquals(listOf("id-2.com"), vm.domains())
        assertTrue(pageCalls().last().startsWith("id-2:s2:"))
    }

    @Test
    fun `another server of the same account clears the rows too`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        advanceUntilIdle()
        assertEquals(emptyList<String>(), vm.domains())
        vm.open()
        advanceUntilIdle()
        assertEquals("id-1:s2:Website:All:null", pageCalls().last())
        assertEquals("Kids", vm.state.value.account?.profileName)
    }

    @Test
    fun `an expired sign-in clears the rows`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        assertTrue(accounts.expireBlocking(AccountId("id-1"), AccountCredential.AdGuard(password)))
        advanceUntilIdle()
        assertEquals(emptyList<String>(), vm.domains())
    }

    // --- names ---

    @Test
    fun `names are asked only when a row needs them, and once`() = runTest(dispatcher) {
        calls.devices = ApiResult.Success(listOf(AdGuardDevice("d1", "Pixel", AdGuardDeviceType.Android, "s1", true, null)), 200)
        calls.blocklists = ApiResult.Success(listOf(AdGuardBlocklist("f1", "AdGuard DNS filter")), 200)
        calls.services = ApiResult.Success(listOf(AdGuardWebService("tiktok", "TikTok")), 200)
        calls.pages = { _, _, _, cursor ->
            if (cursor == null) page(entry("a.com"), next = "c2") else page(
                entry("b.com", device = "d1"),
                entry("c.com", source = AdGuardLogSource.Blocklist),
                entry("d.com", source = AdGuardLogSource.Service),
                next = "c3",
            )
        }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals("a plain row needs no names", 1, calls.calls.size)

        repeat(2) {
            vm.loadMore()
            advanceUntilIdle()
        }
        assertEquals(listOf("blocklists", "devices", "services"), calls.calls.filterNot { ":" in it }.sorted())
        assertEquals(
            AdGuardLogNames(mapOf("d1" to "Pixel"), mapOf("f1" to "AdGuard DNS filter"), mapOf("tiktok" to "TikTok")),
            vm.state.value.names,
        )
    }

    @Test
    fun `a failed names read costs only the names and is tried again with the next page`() = runTest(dispatcher) {
        calls.devices = offline
        calls.pages = { _, _, _, cursor -> page(entry("$cursor.com", device = "d1"), next = "$cursor+") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals(1, vm.state.value.rows.size)

        vm.loadMore()
        advanceUntilIdle()
        assertEquals(2, calls.calls.count { it == "devices" })
    }

    @Test
    fun `a refresh reads the device names again, so a new or renamed device isn't shown by its id`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com", device = "d1")) }
        val vm = viewModel(accounts(apiKey))
        vm.open()
        advanceUntilIdle()
        calls.devices = ApiResult.Success(listOf(AdGuardDevice("d1", "Renamed", AdGuardDeviceType.Android, "s1", true, null)), 200)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(mapOf("d1" to "Renamed"), vm.state.value.names.devices)
    }
}
