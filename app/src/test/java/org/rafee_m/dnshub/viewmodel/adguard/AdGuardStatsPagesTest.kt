package org.rafee_m.dnshub.viewmodel.adguard

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanySort
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardStats
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPoint
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

/** The Companies and Traffic destination pages of the Stats tab (plan 2026-12-24-adguard-companies-destinations, Task 3). */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardStatsPagesTest {

    private val dispatcher = StandardTestDispatcher()
    private val calls = FakeStatsCalls()
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)
    private val companiesPage = AdGuardStatsPage.Companies()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun accounts(credential: AdGuardCredential = password): AccountRepository =
        repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(requireNotNull(active.value).id, "s1", "Default")
    }

    private val AdGuardStatsViewModel.now get() = state.value
    private val AdGuardStatsViewModel.companyIds get() = (now.list.list as? AdGuardStatsList.Companies)?.companies?.rows?.map { it.id }

    /** The tab is open and has its numbers; [calls] starts empty. */
    private fun TestScope.openTab(accounts: AccountRepository): AdGuardStatsViewModel {
        val vm = AdGuardStatsViewModel(accounts, calls)
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()
        return vm
    }

    @Test
    fun `opening a page asks once, with the tab's question`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        assertTrue(vm.now.list.loading)
        vm.openPage(companiesPage)
        advanceUntilIdle()
        assertEquals(listOf("web-companies id-1 s1 Hours24"), calls.calls)
        assertEquals(listOf("google", "meta"), vm.companyIds)
        assertFalse(vm.now.list.loading)
    }

    @Test
    fun `going back asks nothing, and a second visit neither`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.closePage()
        assertNull(vm.now.page)
        assertEquals("the tab's numbers are still there", 7L to false, vm.now.stats?.requests to vm.now.outdated)
        vm.openPage(companiesPage)
        assertEquals("at once", listOf("google", "meta"), vm.companyIds)
        advanceUntilIdle()
        assertEquals(1, calls.calls.size)
    }

    @Test
    fun `an API key reads the official companies, and the same destinations`() = runTest(dispatcher) {
        val vm = openTab(accounts(AdGuardCredential.ApiKey("key")))
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.closePage()
        vm.openPage(AdGuardStatsPage.Destinations)
        advanceUntilIdle()
        assertEquals(listOf("key-companies id-1 s1 Hours24", "destinations id-1 s1 Hours24"), calls.calls)
    }

    @Test
    fun `a website list that changed is replaced by the official one, without costing the tab its website`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        calls.webCompanies = { failure(404) }
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals("not tried again", listOf("web-companies id-1 s1 Hours24", "key-companies id-1 s1 Hours24", "key-companies id-1 s1 Hours24"), calls.calls)
        calls.calls.clear()
        vm.closePage()
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertEquals("web id-1 s1 Days7", calls.calls.last())
    }

    @Test
    fun `another order asks nothing, also for the list still on its way`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        vm.setCompanySort(AdGuardCompanySort.Blocked)
        advanceUntilIdle()
        assertEquals("meta has more blocked", listOf("meta", "google"), vm.companyIds)
        vm.setCompanySort(AdGuardCompanySort.Requests)
        assertEquals(listOf("google", "meta"), vm.companyIds)
        assertEquals(1, calls.calls.size)
    }

    @Test
    fun `a new period on a page asks for the page only, and closing it for the tab`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Days7)
        assertEquals("the old rows stay, marked", true to listOf("google", "meta"), vm.now.list.outdated to vm.companyIds)
        assertNull("they would open 7 days of requests", vm.logFilter(AdGuardStatsPick.Company("google", "Google")))
        advanceUntilIdle()
        assertFalse(vm.now.list.outdated)
        assertEquals(listOf("web-companies id-1 s1 Hours24", "web-companies id-1 s1 Days7"), calls.calls)

        vm.closePage()
        assertTrue("24 hours' numbers under 7 days", vm.now.outdated)
        advanceUntilIdle()
        assertEquals("web id-1 s1 Days7", calls.calls.last())
        assertFalse(vm.now.outdated)
    }

    @Test
    fun `of two quick changes on a page only the last one counts`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        calls.pageGate = slow
        calls.webCompanies = { ok(companies(it.span.name to 1L)) }
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        calls.pageGate = null
        vm.setSpan(AdGuardStatsSpan.Days90)
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf<String?>("Days90"), vm.companyIds)
    }

    @Test
    fun `back while the list is on its way leaves nothing behind`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        calls.pageGate = CompletableDeferred()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.closePage()
        calls.pageGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardStatsListState(), vm.now.list)
        assertNull(vm.now.page)
    }

    @Test
    fun `a page opened while the tab still reads doesn't stop the tab`() = runTest(dispatcher) {
        val vm = AdGuardStatsViewModel(accounts(), calls)
        vm.open()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.closePage()
        advanceUntilIdle()
        assertEquals(7L to false, vm.now.stats?.requests to vm.now.outdated)
        assertEquals("the tab was asked once", 1, calls.calls.count { it.startsWith("web id") })
    }

    // --- one country's companies ---

    @Test
    fun `a destination's companies are about that country, and back leads to the destinations at once`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.setFilter(AdGuardLogFilter(countries = setOf("US", "DE")))
        advanceUntilIdle()
        calls.calls.clear()
        vm.openPage(AdGuardStatsPage.Destinations)
        advanceUntilIdle()
        vm.openPage(AdGuardStatsPage.Companies("DE"))
        advanceUntilIdle()
        assertEquals(listOf("destinations id-1 s1 Hours24 US DE", "web-companies id-1 s1 Hours24 DE"), calls.calls)
        assertEquals("the log is asked about it too", setOf("DE"), vm.logFilter(AdGuardStatsPick.Company("google", "Google"))?.countries)
        assertEquals("the tab's filter stays", setOf("US", "DE"), vm.now.filter.countries)

        vm.closePage()
        assertEquals(AdGuardStatsPage.Destinations, vm.now.page)
        assertTrue(vm.now.list.list is AdGuardStatsList.Destinations)
        vm.closePage()
        assertNull(vm.now.page)
        advanceUntilIdle()
        assertEquals("nothing was asked again", 2, calls.calls.size)
    }

    @Test
    fun `only the blocked requests of a row`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        val pick = AdGuardStatsPick.Company("google", "Google")
        assertNull(vm.logFilter(pick)?.status)
        assertEquals(AdGuardLogResult.Blocked, vm.logFilter(pick, onlyBlocked = true)?.status)
    }

    // --- refresh, errors, empty ---

    @Test
    fun `pulling a page down reads it anew, and the tab follows when it closes`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.refresh()
        assertTrue(vm.now.list.refreshing)
        assertEquals("the rows stay meanwhile", listOf("google", "meta"), vm.companyIds)
        advanceUntilIdle()
        vm.closePage()
        assertFalse("the same question: nothing is dimmed", vm.now.outdated)
        advanceUntilIdle()
        assertEquals(listOf("web-companies id-1 s1 Hours24", "web-companies id-1 s1 Hours24", "web id-1 s1 Hours24"), calls.calls)
    }

    @Test
    fun `pulling the tab down forgets the pages' rows too`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.closePage()
        calls.webCompanies = { ok(companies("new" to 1L)) }
        vm.refresh()
        advanceUntilIdle()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        assertEquals("not the rows from before, under a card with new ones", listOf<String?>("new"), vm.companyIds)
    }

    @Test
    fun `leaving the tab and coming back forgets them as well, also while the tab already reads`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.closePage()
        calls.webCompanies = { ok(companies("new" to 1L)) }
        vm.show(AdGuardStatsSpan.Days7, AdGuardLogServers.Current)
        vm.open()
        vm.setSpan(AdGuardStatsSpan.Hours24)
        vm.openPage(companiesPage)
        advanceUntilIdle()
        assertEquals(listOf<String?>("new"), vm.companyIds)
    }

    @Test
    fun `after a page was pulled down no period of the tab shows older numbers`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Hours24)
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        calls.website = { ok(stats(70)) }
        vm.closePage()
        advanceUntilIdle()
        assertEquals(70L, vm.now.stats?.requests)
    }

    @Test
    fun `back from a refreshed country page the destinations are there at once, and refreshed quietly`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(AdGuardStatsPage.Destinations)
        advanceUntilIdle()
        vm.openPage(AdGuardStatsPage.Companies("DE"))
        advanceUntilIdle()
        vm.open() // back from Logs
        advanceUntilIdle()
        calls.calls.clear()
        vm.closePage()
        assertTrue("an empty list would lose the place", vm.now.list.list is AdGuardStatsList.Destinations)
        assertTrue(vm.now.list.refreshing)
        assertFalse("the same question: they still lead somewhere", vm.now.list.outdated)
        advanceUntilIdle()
        assertEquals(listOf("destinations id-1 s1 Hours24"), calls.calls)
        assertFalse(vm.now.list.refreshing)
    }

    @Test
    fun `rows that count since a full hour open the log since then`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        calls.places = { ok(AdGuardDestinations(listOf(AdGuardStatsRow("DE", null, 30, 0)), sinceMillis = 1_798_120_800_000)) }
        vm.setSpan(AdGuardStatsSpan.Hour1)
        vm.openPage(AdGuardStatsPage.Destinations)
        advanceUntilIdle()
        assertEquals(AdGuardLogPeriod.Between(1_798_120_800_000, null), vm.logFilter(AdGuardStatsPick.Country("DE"))?.period)
    }

    @Test
    fun `the tab's own whole hours too`() = runTest(dispatcher) {
        val hours = AdGuardStats(AdGuardStatsSpan.Hour1, listOf(AdGuardStatsPoint(1_798_120_800_000, 3, 0), AdGuardStatsPoint(1_798_124_400_000, 1, 0)), wholeHours = true)
        calls.official = { ok(hours) }
        val vm = openTab(accounts(AdGuardCredential.ApiKey("key")))
        assertEquals(AdGuardLogPeriod.Between(1_798_120_800_000, null), vm.logFilter(AdGuardStatsPick.All)?.period)
    }

    @Test
    fun `a refreshed page isn't read again at the next visit`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        vm.closePage()
        advanceUntilIdle()
        calls.calls.clear()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)
        assertEquals(listOf("google", "meta"), vm.companyIds)
    }

    @Test
    fun `back from Logs shows the same page and reads it anew, a rotation doesn't`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.open(restored = true)
        advanceUntilIdle()
        assertEquals(1, calls.calls.size)
        vm.open()
        advanceUntilIdle()
        assertEquals(companiesPage, vm.now.page)
        assertEquals(listOf("web-companies id-1 s1 Hours24", "web-companies id-1 s1 Hours24"), calls.calls)
    }

    @Test
    fun `a failed refresh keeps the rows, a failed new question doesn't`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        calls.webCompanies = { offline }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline to listOf<String?>("google", "meta"), vm.now.list.error to vm.companyIds)
        vm.setSpan(AdGuardStatsSpan.Days30)
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline to null, vm.now.list.error to vm.companyIds)
        assertFalse(vm.now.list.loading || vm.now.list.outdated)
        calls.webCompanies = { ok(companies("google" to 9L)) }
        vm.refresh()
        advanceUntilIdle()
        assertEquals(null to listOf<String?>("google"), vm.now.list.error to vm.companyIds)
    }

    @Test
    fun `an empty page says why`() = runTest(dispatcher) {
        calls.places = { ok(AdGuardDestinations(emptyList())) }
        calls.webCompanies = { ok(companies()) }
        val vm = openTab(accounts())
        vm.openPage(AdGuardStatsPage.Destinations)
        assertNull("not known yet", vm.now.listEmpty)
        advanceUntilIdle()
        assertEquals(AdGuardStatsEmpty.NothingInPeriod, vm.now.listEmpty)
        vm.setFilter(AdGuardLogFilter(devices = mapOf("d1" to "Pixel")))
        advanceUntilIdle()
        assertEquals(AdGuardStatsEmpty.NothingFound, vm.now.listEmpty)
        vm.openPage(AdGuardStatsPage.Companies("DE"))
        advanceUntilIdle()
        assertEquals("without the filters it would be as empty", AdGuardStatsEmpty.NothingInPeriod, vm.now.listEmpty)
        vm.setSpan(AdGuardStatsSpan.Days90)
        advanceUntilIdle()
        assertEquals(AdGuardStatsEmpty.NothingYet, vm.now.listEmpty)
    }

    // --- another account, another tab ---

    @Test
    fun `another account closes the page and never gets the old one's rows`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = openTab(accounts)
        vm.setCompanySort(AdGuardCompanySort.Blocked)
        calls.pageGate = CompletableDeferred()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        calls.pageGate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.now.page)
        assertEquals(AdGuardStatsListState(), vm.now.list)
        assertEquals("a way of reading, not data", AdGuardCompanySort.Blocked, vm.now.companySort)
        vm.open()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        assertEquals("web-companies id-2 s1 Hours24", calls.calls.last())
    }

    @Test
    fun `rows kept for one account are never shown for another with the same question`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = openTab(accounts)
        vm.openPage(companiesPage)
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        calls.webCompanies = { ok(companies("other" to 1L)) }
        vm.open()
        vm.openPage(companiesPage)
        assertNull(vm.companyIds)
        advanceUntilIdle()
        assertEquals(listOf<String?>("other"), vm.companyIds)
    }

    @Test
    fun `a period changed back before the page closes costs the tab nothing`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        vm.setSpan(AdGuardStatsSpan.Days7)
        vm.setSpan(AdGuardStatsSpan.Hours24)
        advanceUntilIdle()
        vm.closePage()
        advanceUntilIdle()
        assertEquals(0, calls.calls.count { it.startsWith("web id") })
        assertEquals(7L to false, vm.now.stats?.requests to vm.now.outdated)
    }

    @Test
    fun `the tab's own answer coming late, while a page asks something else, never stands under the new period`() = runTest(dispatcher) {
        val vm = AdGuardStatsViewModel(accounts(), calls)
        val slow = CompletableDeferred<Unit>()
        calls.gate = slow
        vm.open()
        advanceUntilIdle()
        calls.gate = null
        vm.openPage(companiesPage)
        vm.setSpan(AdGuardStatsSpan.Days7)
        slow.complete(Unit)
        advanceUntilIdle()
        calls.website = { ok(stats(70)) }
        vm.closePage()
        assertTrue("24 hours' numbers", vm.now.outdated)
        advanceUntilIdle()
        assertEquals(70L to false, vm.now.stats?.requests to vm.now.outdated)
    }

    @Test
    fun `a number tapped on Home shows the tab, not the page left open`() = runTest(dispatcher) {
        val vm = openTab(accounts())
        vm.openPage(companiesPage)
        advanceUntilIdle()
        vm.show(AdGuardStatsSpan.Days30, AdGuardLogServers.All)
        assertNull(vm.now.page)
        advanceUntilIdle()
        assertEquals("web id-1  Days30", calls.calls.last())
    }

    @Test
    fun `signed out there is no page to open`() = runTest(dispatcher) {
        val vm = AdGuardStatsViewModel(repository(ioDispatcher = dispatcher), calls)
        vm.open()
        vm.openPage(companiesPage)
        advanceUntilIdle()
        assertNull(vm.now.page)
        assertEquals(emptyList<String>(), calls.calls)
    }
}
