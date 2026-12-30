package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogOrigin
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogPage
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogUpdate
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.AdGuardKeeping
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogQuery
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardParentalCategory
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

    private fun page(vararg entries: AdGuardLogEntry, next: String? = null, newer: String? = null): ApiResult<AdGuardLogPage> =
        ApiResult.Success(AdGuardLogPage(entries.toList(), next, newer), 200)

    private fun failure(status: Int): ApiResult<Nothing> = ApiResult.ServerFailure(status, emptyList())
    private val offline: ApiResult<Nothing> = ApiResult.NetworkFailure(IOException("offline"))

    private class FakeCalls : AdGuardLogCalls {
        /** Answers by cursor (`null` = the newest page); overridden per test. */
        var pages: (AccountId, AdGuardLogOrigin, AdGuardLogQuery, String?) -> ApiResult<AdGuardLogPage> =
            { _, _, _, _ -> ApiResult.Success(AdGuardLogPage(emptyList(), null), 200) }
        var newer: (String) -> ApiResult<AdGuardLogUpdate> = { ApiResult.Success(AdGuardLogUpdate(emptyList(), it, false), 200) }
        var gate: CompletableDeferred<Unit>? = null
        var newerGate: CompletableDeferred<Unit>? = null
        var choicesGate: CompletableDeferred<Unit>? = null
        var servers: ApiResult<List<AdGuardServer>> = ApiResult.Success(emptyList(), 200)
        var devices: ApiResult<List<AdGuardDevice>> = ApiResult.Success(emptyList(), 200)
        var blocklists: ApiResult<List<AdGuardBlocklist>> = ApiResult.Success(emptyList(), 200)
        var services: ApiResult<List<AdGuardWebService>> = ApiResult.Success(emptyList(), 200)
        var countries: ApiResult<List<AdGuardLogChoice>> = ApiResult.Success(listOf(AdGuardLogChoice("US", requests = 9)), 200)
        var keeping: ApiResult<AdGuardKeeping> = ok(keptFor())
        var keepingAsked = 0
        val calls = mutableListOf<String>()
        val queries = mutableListOf<AdGuardLogQuery>()

        override suspend fun page(
            account: AccountId,
            origin: AdGuardLogOrigin,
            query: AdGuardLogQuery,
            cursor: String?,
        ): ApiResult<AdGuardLogPage> {
            calls += "${account.value}:${query.serverIds.joinToString("+")}:$origin:${query.status ?: "All"}:$cursor"
            queries += query
            val answer = pages(account, origin, query, cursor)
            gate?.await()
            return answer
        }

        override suspend fun newer(account: AccountId, query: AdGuardLogQuery, cursor: String): ApiResult<AdGuardLogUpdate> {
            calls += "newer $cursor"
            val answer = newer(cursor)
            newerGate?.await()
            return answer
        }

        override suspend fun servers(account: AccountId) = servers.also { calls += "servers" }
        override suspend fun devices(account: AccountId, serverIds: List<String>) =
            devices.also { calls += if (serverIds == listOf("s1")) "devices" else "devices of $serverIds" }
        override suspend fun blocklists(account: AccountId) = blocklists.also { calls += "blocklists" }
        override suspend fun services(account: AccountId) = services.also { calls += "services" }
        override suspend fun countries(account: AccountId, serverIds: List<String>): ApiResult<List<AdGuardLogChoice>> {
            calls += "countries of $serverIds"
            choicesGate?.await()
            return countries
        }
        override suspend fun contents(account: AccountId, serverIds: List<String>) =
            ApiResult.Success(emptyList<AdGuardLogChoice>(), 200).also { calls += "contents" }
        override suspend fun companies(account: AccountId, serverIds: List<String>) =
            ApiResult.Success(emptyList<AdGuardLogChoice>(), 200).also { calls += "companies" }
        override suspend fun keeping(account: AccountId) = keeping.also { keepingAsked++ }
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

    private fun viewModel(accounts: AccountRepository) =
        AdGuardLogsViewModel(accounts, calls, foldDispatcher = dispatcher, clock = { time + dispatcher.scheduler.currentTime })

    /** The wall clock at the test's start; it runs with the test's virtual time. */
    private val time = 1_800_000_000_000L

    private fun AdGuardLogsViewModel.domains() = state.value.rows.map { it.newest.domain }
    private fun pageCalls() = calls.calls.filter { ":" in it }
    private fun newerCalls() = calls.calls.filter { it.startsWith("newer") }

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
        vm.setStatus(AdGuardLogResult.Blocked)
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
        vm.setStatus(AdGuardLogResult.Blocked)
        advanceUntilIdle()
        assertEquals("only a finished read to the end says so", AdGuardLogEmpty.NothingBlocked, vm.state.value.empty)
    }

    // --- filter ---

    @Test
    fun `changing the filter during a load shows only the new filter's answer`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        calls.gate = gate
        calls.pages = { _, _, query, _ -> page(entry("${query.status}.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setStatus(AdGuardLogResult.Blocked)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(AdGuardLogResult.Blocked, vm.state.value.filter.status)
        assertEquals(listOf("Blocked.com"), vm.domains())
        vm.setStatus(AdGuardLogResult.Blocked)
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
            AdGuardLogNames(
                devices = mapOf("d1" to "Pixel"), blocklists = mapOf("f1" to "AdGuard DNS filter"), services = mapOf("tiktok" to "TikTok"),
            ),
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

    // --- search ---

    @Test
    fun `typing asks once, half a second after the last letter`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        listOf("g", "go", "goo").forEach {
            vm.setSearch(it)
            advanceTimeBy(300)
        }
        assertEquals("shown while typing", "goo", vm.state.value.filter.search)
        assertEquals(1, pageCalls().size)
        advanceUntilIdle()

        assertEquals(2, pageCalls().size)
        assertEquals("goo", calls.queries.last().search)
    }

    @Test
    fun `the keyboard's search key doesn't wait, and nothing is asked twice`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setSearch("goo")
        vm.searchNow()
        advanceUntilIdle()
        vm.searchNow()
        advanceUntilIdle()
        assertEquals(2, pageCalls().size)

        vm.setSearch("goog")
        vm.refresh() // pull-to-refresh right after typing uses the new text, once
        advanceUntilIdle()
        assertEquals(3, pageCalls().size)
        assertEquals("goog", calls.queries.last().search)
    }

    // --- the Filters sheet ---

    @Test
    fun `the sheet changes a draft, closing it asks once`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.openFilters()
        val draft = requireNotNull(vm.state.value.draft)
        vm.changeDraft(draft.copy(countries = setOf("US")))
        vm.changeDraft(draft.copy(countries = setOf("US", "SG"), period = AdGuardLogPeriod.Last(AdGuardLogRange.Days7)))
        advanceUntilIdle()
        assertEquals("not applied yet", 1, pageCalls().size)
        assertEquals(AdGuardLogFilter(), vm.state.value.filter)

        vm.closeFilters()
        advanceUntilIdle()
        assertNull(vm.state.value.draft)
        assertEquals(2, pageCalls().size)
        assertEquals(listOf("US", "SG"), calls.queries.last().countries)
        assertEquals(time - 7 * 86_400_000L, calls.queries.last().fromMillis)

        vm.openFilters()
        vm.closeFilters()
        advanceUntilIdle()
        assertEquals("nothing changed, nothing asked", 2, pageCalls().size)
    }

    @Test
    fun `older pages keep the period their list started with`() = runTest(dispatcher) {
        calls.pages = { _, _, _, cursor -> page(entry("$cursor.com"), next = "$cursor+") }
        val vm = viewModel(accounts())
        vm.setFilter(AdGuardLogFilter(period = AdGuardLogPeriod.Last(AdGuardLogRange.Hour1)))
        vm.open()
        advanceUntilIdle()
        advanceTimeBy(600_000)
        vm.loadMore()
        advanceUntilIdle()
        assertEquals("a moved start would skip or repeat requests", calls.queries[0], calls.queries[1])

        vm.refresh()
        advanceUntilIdle()
        assertEquals("a new list counts back from now", requireNotNull(calls.queries[0].fromMillis) + 600_000, calls.queries[2].fromMillis)
    }

    @Test
    fun `choices are read when their page opens, once, and again after a failure`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        assertEquals("only in the open sheet", emptyList<String>(), calls.calls)
        vm.openFilters()
        calls.countries = offline
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        assertEquals(AdGuardLogChoices.Failed, vm.state.value.choices[AdGuardLogChoiceKind.Countries])
        assertEquals(1, calls.calls.size)

        val us = listOf(AdGuardLogChoice("US", requests = 9))
        calls.countries = ApiResult.Success(us, 200)
        repeat(2) {
            vm.loadChoices(AdGuardLogChoiceKind.Countries)
            advanceUntilIdle()
        }
        assertEquals(AdGuardLogChoices.Ready(us), vm.state.value.choices[AdGuardLogChoiceKind.Countries])
        assertEquals(2, calls.calls.size)
    }

    @Test
    fun `other servers read their own choices, and a late answer for the old ones is dropped`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.openFilters()
        val gate = CompletableDeferred<Unit>()
        calls.choicesGate = gate
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        val draft = requireNotNull(vm.state.value.draft).withServers(AdGuardLogServers.All)
        vm.changeDraft(draft)
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull("the old servers' countries", vm.state.value.choices[AdGuardLogChoiceKind.Countries])

        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        assertEquals("countries of []", calls.calls.last())
        assertTrue(vm.state.value.choices[AdGuardLogChoiceKind.Countries] is AdGuardLogChoices.Ready)
    }

    @Test
    fun `the old servers' countries never show as the new servers'`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.openFilters()
        val old = CompletableDeferred<Unit>()
        calls.choicesGate = old
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        vm.changeDraft(requireNotNull(vm.state.value.draft).withServers(AdGuardLogServers.All))
        calls.choicesGate = CompletableDeferred() // the new ones are still on their way
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        old.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardLogChoices.Loading, vm.state.value.choices[AdGuardLogChoiceKind.Countries])
    }

    @Test
    fun `all servers ask for every server's log and names`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com", device = "d1").copy(serverId = "s9")) }
        calls.servers = ApiResult.Success(listOf(AdGuardServer("s9", "Work", false, 1, true)), 200)
        val vm = viewModel(accounts(apiKey))
        vm.setFilter(AdGuardLogFilter(servers = AdGuardLogServers.All))
        vm.open()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), calls.queries.single().serverIds)
        assertTrue("devices of []" in calls.calls)
        assertEquals(mapOf("s9" to "Work"), vm.state.value.names.servers)
    }

    @Test
    fun `a filter only the website's log knows never falls back to the official one`() = runTest(dispatcher) {
        // The official log ignores it and would show every request as if it matched (plan F7).
        listOf(failure(400), failure(401), ApiResult.SerializationFailure(IllegalStateException())).forEach { broken ->
            calls.calls.clear()
            calls.pages = { _, _, _, _ -> broken }
            val vm = viewModel(accounts())
            vm.setFilter(AdGuardLogFilter(categories = setOf(AdGuardParentalCategory.Dating)))
            vm.open()
            advanceUntilIdle()
            assertTrue(pageCalls().single().contains("Website"))
            assertTrue(vm.state.value.error != null)
            assertTrue("the website's log isn't given up for it", vm.state.value.websiteLog)
        }
    }

    @Test
    fun `another account starts with fresh filters but keeps the way of reading`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        vm.setFilter(AdGuardLogFilter(status = AdGuardLogResult.Blocked, search = "x", devices = mapOf("d1" to "Pixel")))
        vm.setGrouped(false)
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        advanceUntilIdle()

        assertEquals(AdGuardLogFilter(status = AdGuardLogResult.Blocked), vm.state.value.filter)
        assertFalse(vm.state.value.grouped)
    }

    // --- why it is empty ---

    @Test
    fun `an empty log says why`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLogEmpty.NothingYet, vm.state.value.empty)

        vm.setFilter(AdGuardLogFilter(countries = setOf("US")))
        advanceUntilIdle()
        assertEquals(AdGuardLogEmpty.NothingFound, vm.state.value.empty)
        assertEquals("not with every filter", 1, calls.keepingAsked)
    }

    @Test
    fun `logging off, or a log kept for no time, is said whatever is in the list`() = runTest(dispatcher) {
        calls.keeping = ok(keptFor(logging = false))
        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(listOf("a.com") to AdGuardLogGap.LoggingOff, vm.domains() to vm.state.value.gap)

        // Measured 2026-12-30: the switch goes on saying "on", and the log is empty.
        calls.keeping = ok(keptFor(log = AdGuardRetention.None))
        calls.pages = { _, _, _, _ -> page() }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardLogGap.KeptForNoTime, vm.state.value.gap)
        assertNull("never: they appear here a few seconds after …", vm.state.value.empty)

        calls.keeping = ok(keptFor())
        vm.refresh()
        advanceUntilIdle()
        assertEquals(null to AdGuardLogEmpty.NothingYet, vm.state.value.gap to vm.state.value.empty)
    }

    @Test
    fun `a period longer than the log says so`() = runTest(dispatcher) {
        calls.keeping = ok(keptFor(log = AdGuardRetention.Days7))
        val vm = viewModel(accounts())
        vm.show(AdGuardLogFilter(period = AdGuardLogPeriod.Last(AdGuardLogRange.Days90)))
        vm.open()
        advanceUntilIdle()
        assertEquals("a number of 90 days in Stats led here", AdGuardLogGap.ShorterThanPeriod, vm.state.value.gap)
        assertEquals(AdGuardLogRange.Days7, vm.state.value.ranges.last())
        vm.setFilter(AdGuardLogFilter())
        advanceUntilIdle()
        assertNull(vm.state.value.gap)
    }

    @Test
    fun `a number that leads here asks again what is kept`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLogRange.Days90, vm.state.value.ranges.last())
        // Shortened on the account page since; the tab's own `open` finds the list loading and asks nothing.
        calls.keeping = ok(keptFor(log = AdGuardRetention.Days7))
        vm.show(AdGuardLogFilter(period = AdGuardLogPeriod.Last(AdGuardLogRange.Days90)))
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLogGap.ShorterThanPeriod to AdGuardLogRange.Days7, vm.state.value.gap to vm.state.value.ranges.last())
    }

    @Test
    fun `an API key never asks the website's settings`() = runTest(dispatcher) {
        val vm = viewModel(accounts(apiKey))
        vm.open()
        advanceUntilIdle()
        assertEquals(0 to null, calls.keepingAsked to vm.state.value.gap)
        assertEquals(AdGuardLogRange.entries, vm.state.value.ranges)
    }

    // --- grouping ---

    @Test
    fun `the group switch shows the same requests without asking`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com", apart = 100), entry("a.com", apart = 100), entry("b.com"), next = "c2") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(listOf("a.com", "b.com"), vm.domains())
        vm.setGrouped(false)
        advanceUntilIdle()
        assertEquals(listOf("a.com", "a.com", "b.com"), vm.domains())
        vm.loadMore()
        advanceUntilIdle()
        assertEquals("older pages too", 6, vm.state.value.rows.size)
        assertEquals(2, pageCalls().size)
    }

    // --- new requests ---

    /** Runs the screen's loop until [block] is done, as long as the tab is visible. */
    private suspend fun kotlinx.coroutines.test.TestScope.whileVisible(vm: AdGuardLogsViewModel, block: suspend () -> Unit) {
        val loop = launch { vm.keepFresh() }
        block()
        loop.cancel()
    }

    private fun update(vararg entries: AdGuardLogEntry, cursor: String = "n2", more: Boolean = false): ApiResult<AdGuardLogUpdate> =
        ApiResult.Success(AdGuardLogUpdate(entries.toList(), cursor, more), 200)

    private fun newest(domain: String, millis: Long) = AdGuardLogEntry(timeMillis = 5_000_000L + millis, domain = domain)

    @Test
    fun `auto refresh is off until chosen and stops when the tab is hidden`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        whileVisible(vm) {
            advanceTimeBy(120_000)
            assertEquals("off by default", 0, newerCalls().size)
            vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds30)
            advanceTimeBy(65_000)
            assertEquals(2, newerCalls().size)
        }
        advanceTimeBy(300_000)
        assertEquals("hidden: nothing is asked", 2, newerCalls().size)
        assertEquals("the newest page was read once", 1, pageCalls().size)
    }

    @Test
    fun `new requests go on top, from the cursor of the last answer`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        calls.newer = { cursor ->
            if (cursor == "n1") update(newest("new.com", 1)) else ApiResult.Success(AdGuardLogUpdate(emptyList(), cursor, false), 200)
        }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val readAt = vm.state.value.readAtMillis
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        whileVisible(vm) { advanceTimeBy(11_000) }

        assertEquals(listOf("newer n1", "newer n2"), newerCalls())
        assertEquals(listOf("new.com", "a.com"), vm.domains())
        assertTrue(vm.state.value.unseen)
        assertEquals("Last refreshed", requireNotNull(readAt) + 10_000, vm.state.value.readAtMillis)
        vm.consumeUnseen()
        assertFalse(vm.state.value.unseen)
    }

    @Test
    fun `nothing new is nothing to look at`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        whileVisible(vm) { advanceTimeBy(6_000) }
        assertEquals(1, newerCalls().size)
        assertFalse(vm.state.value.unseen)
    }

    @Test
    fun `more new requests than one answer holds come oldest first and are put in order`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        calls.newer = { cursor ->
            if (cursor == "n1") update(newest("older.com", 1), more = true) else update(newest("newest.com", 60_000), cursor = "n3")
        }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        whileVisible(vm) { advanceTimeBy(6_000) }
        assertEquals(listOf("newest.com", "older.com", "a.com"), vm.domains())
    }

    @Test
    fun `after a long pause, or far too many new requests, the newest page is read instead`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        val vm = viewModel(accounts())
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        vm.open()
        advanceUntilIdle()
        advanceTimeBy(2 * 3_600_000L) // the app was in the background: AdGuard would answer an old cursor with nothing
        whileVisible(vm) { advanceTimeBy(6_000) }
        assertEquals(0, newerCalls().size)
        assertEquals(2, pageCalls().size)

        var n = 0
        calls.newer = { update(newest("x${n++}.com", n * 10_000L), cursor = "m$n", more = true) }
        whileVisible(vm) { advanceTimeBy(6_000) }
        assertEquals(5, newerCalls().size)
        assertEquals(3, pageCalls().size)
    }

    @Test
    fun `a failed look pauses auto refresh until the user refreshes`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        calls.newer = { failure(429) }
        val vm = viewModel(accounts())
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        vm.open()
        advanceUntilIdle()
        whileVisible(vm) {
            advanceTimeBy(60_000)
            assertEquals("asked once, not every 5 seconds", 1, newerCalls().size)
            assertTrue(vm.state.value.error != null)
            assertEquals("the rows stay", listOf("a.com"), vm.domains())

            calls.newer = { update(cursor = it) }
            vm.refresh()
            advanceTimeBy(6_000)
            assertEquals(2, newerCalls().size)
        }
    }

    @Test
    fun `new requests of a replaced list are dropped`() = runTest(dispatcher) {
        calls.pages = { _, _, query, _ -> page(entry("${query.status}.com"), newer = "n1") }
        calls.newer = { update(newest("late.com", 1)) }
        val vm = viewModel(accounts())
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        vm.open()
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        calls.newerGate = gate
        val loop = launch { vm.keepFresh() }
        advanceTimeBy(5_500)
        assertEquals(1, newerCalls().size)
        vm.refresh() // the same filter: the loop goes on, but its answer belongs to the list before
        testScheduler.runCurrent()
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf("null.com"), vm.domains())
        loop.cancel()
    }

    /** Folding that waits until it is let go: the moment between an answer and its rows. */
    private class HeldDispatcher : CoroutineDispatcher() {
        var held = false
        private val waiting = mutableListOf<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (held) waiting += block else block.run()
        }
        fun release() {
            held = false
            waiting.toList().also { waiting.clear() }.forEach(Runnable::run)
        }
    }

    // The dangerous order in these three: the old answer is already queued on the main thread when the user taps, so it runs
    // before the cancellation does. The next page is held back, so nothing covers up what the old answer did.

    private fun heldFolding(accounts: AccountRepository, folding: HeldDispatcher): AdGuardLogsViewModel {
        calls.pages = { _, _, query, _ -> page(entry("${query.status}.com"), newer = "n1") }
        return AdGuardLogsViewModel(accounts, calls, folding, clock = { time + dispatcher.scheduler.currentTime })
    }

    @Test
    fun `new requests folded just before another filter is chosen don't show under it`() = runTest(dispatcher) {
        calls.newer = { update(newest("late.com", 1)) }
        val folding = HeldDispatcher()
        val vm = heldFolding(accounts(), folding)
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        vm.open()
        advanceUntilIdle()
        folding.held = true
        val loop = launch { vm.keepFresh() }
        advanceTimeBy(5_500)
        calls.gate = CompletableDeferred()
        folding.release()
        vm.setStatus(AdGuardLogResult.Blocked)
        testScheduler.runCurrent()
        assertEquals(emptyList<String>(), vm.domains())
        loop.cancel()
    }

    @Test
    fun `a failure of the old list isn't shown as the new list's`() = runTest(dispatcher) {
        calls.newer = { failure(500) }
        val vm = heldFolding(accounts(), HeldDispatcher())
        vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
        vm.open()
        advanceUntilIdle()
        val answer = CompletableDeferred<Unit>()
        calls.newerGate = answer
        val loop = launch { vm.keepFresh() }
        advanceTimeBy(5_500)
        calls.gate = CompletableDeferred()
        answer.complete(Unit)
        vm.setStatus(AdGuardLogResult.Blocked)
        testScheduler.runCurrent()
        assertNull(vm.state.value.error)
        loop.cancel()
    }

    @Test
    fun `rows regrouped just before another filter is chosen don't come back`() = runTest(dispatcher) {
        val folding = HeldDispatcher()
        val vm = heldFolding(accounts(), folding)
        vm.open()
        advanceUntilIdle()
        folding.held = true
        vm.setGrouped(false)
        testScheduler.runCurrent()
        calls.gate = CompletableDeferred()
        folding.release()
        vm.setStatus(AdGuardLogResult.Blocked)
        testScheduler.runCurrent()
        assertEquals(emptyList<String>(), vm.domains())
    }

    @Test
    fun `a period with a fixed end, and an API key, have no auto refresh`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com"), newer = "n1") }
        listOf(
            accounts() to AdGuardLogFilter(period = AdGuardLogPeriod.Between(1, 2)),
            accounts(apiKey) to AdGuardLogFilter(),
        ).forEach { (accounts, filter) ->
            val vm = viewModel(accounts)
            vm.setAutoRefresh(AdGuardLogAutoRefresh.Seconds5)
            vm.setFilter(filter)
            vm.open()
            advanceUntilIdle()
            assertNull(vm.state.value.runningAutoRefresh)
            whileVisible(vm) { advanceTimeBy(20_000) }
        }
        assertEquals(0, newerCalls().size)
    }

    // --- a number tapped in Stats (plan 2026-12-23-adguard-stats) ---

    private val fromStats = AdGuardLogFilter(search = "a.com", period = AdGuardLogPeriod.Last(AdGuardLogRange.Days7))

    @Test
    fun `a tap in Stats shows those requests, asked once although the tab then opens`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("a.com")) }
        val vm = viewModel(accounts())
        vm.show(fromStats)
        vm.open()
        advanceUntilIdle()
        assertEquals(fromStats, vm.state.value.filter)
        assertEquals("a.com", calls.queries.single().search)
        assertEquals(listOf("a.com"), vm.domains())
    }

    @Test
    fun `it replaces what the tab showed before, also a search still waiting`() = runTest(dispatcher) {
        calls.pages = { _, _, _, _ -> page(entry("old.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.setSearch("typed")
        vm.openFilters()
        vm.show(fromStats)
        assertEquals("the old rows would be wrong under it", emptyList<String>(), vm.domains())
        assertNull(vm.state.value.draft)
        advanceUntilIdle()
        assertEquals(listOf(null, "a.com"), calls.queries.map { it.search })
    }

    @Test
    fun `it survives that the tab last showed another account`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE), "s2")
        // Before the ViewModel has noticed the change: `show` must forget the old list itself, and not the new filter.
        vm.show(fromStats)
        advanceUntilIdle()
        vm.open()
        advanceUntilIdle()
        assertEquals(fromStats, vm.state.value.filter)
        assertEquals("id-2:s2:Website:All:null", pageCalls().last { "s2" in it })
        assertEquals("a.com", calls.queries.last().search)
    }

    @Test
    fun `without an AdGuard account a tap does nothing`() = runTest(dispatcher) {
        val vm = viewModel(repository(ioDispatcher = dispatcher))
        vm.show(fromStats)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)
    }

    @Test
    fun `a company tapped in Stats is asked of the website although its log failed before`() = runTest(dispatcher) {
        calls.pages = { _, origin, _, _ -> if (origin == AdGuardLogOrigin.Website) failure(404) else page(entry("a.com")) }
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertFalse(vm.state.value.websiteLog)

        calls.pages = { _, origin, _, _ -> if (origin == AdGuardLogOrigin.Website) page(entry("google.com")) else failure(400) }
        vm.show(AdGuardLogFilter(companies = mapOf("google" to "Google")))
        advanceUntilIdle()
        assertEquals("the official log can't answer it", listOf("google.com"), vm.domains())
    }
}
