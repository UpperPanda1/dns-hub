package org.rafee_m.dnshub.viewmodel.adguard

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
import org.rafee_m.dnshub.data.adguard.logs.AdGuardLogChoice
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardCounting
import org.rafee_m.dnshub.domain.adguard.AdGuardLogFilter
import org.rafee_m.dnshub.domain.adguard.AdGuardLogPeriod
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRange
import org.rafee_m.dnshub.domain.adguard.AdGuardLogServers
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsPick
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

/** The Stats tab of an AdGuard account (plan 2026-12-23-adguard-stats, Task 4), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardStatsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val calls = FakeStatsCalls()
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)
    private val apiKey = AdGuardCredential.ApiKey("key")

    private suspend fun accounts(credential: AdGuardCredential = password): AccountRepository =
        repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(requireNotNull(active.value).id, "s1", "Default")
    }

    private fun viewModel(accounts: AccountRepository) = AdGuardStatsViewModel(accounts, calls)
    private val AdGuardStatsViewModel.now get() = state.value

    @Test
    fun `nothing is asked before the tab opens, then one question about the configured server`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)

        vm.open()
        assertTrue(vm.now.loading)
        advanceUntilIdle()
        assertEquals(listOf("web id-1 s1 Hours24"), calls.calls)
        assertEquals(7L, vm.now.stats?.requests)
        assertFalse(vm.now.loading)
    }

    @Test
    fun `an API key only ever asks the official calls`() = runTest(dispatcher) {
        calls.official = { ok(stats(0)) }
        viewModel(accounts(apiKey)).open()
        advanceUntilIdle()
        assertEquals(listOf("official id-1 s1 Hours24"), calls.calls)
        assertEquals("not even what the account keeps", 0, calls.keepingAsked)
    }

    @Test
    fun `another period keeps the old numbers, marked, until the new ones are there`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()

        calls.website = { ok(stats(70)) }
        vm.setSpan(AdGuardStatsSpan.Days7)
        assertEquals(7L to true, vm.now.stats?.requests to vm.now.outdated)
        assertNull("old numbers say nothing about the new period", vm.now.empty)
        advanceUntilIdle()
        assertEquals(70L to false, vm.now.stats?.requests to vm.now.outdated)

        vm.setSpan(AdGuardStatsSpan.Hours24)
        assertEquals("at once, without asking", 7L to false, vm.now.stats?.requests to vm.now.outdated)
        advanceUntilIdle()
        assertEquals(listOf("web id-1 s1 Hours24", "web id-1 s1 Days7"), calls.calls)
    }

    @Test
    fun `of two quick changes only the last one counts`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        calls.gate = slow
        calls.website = { ok(stats(if (it.span == AdGuardStatsSpan.Days7) 70 else 900)) }

        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        calls.gate = null
        vm.setSpan(AdGuardStatsSpan.Days90)
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()

        assertEquals(900L, vm.now.stats?.requests)
        assertEquals(AdGuardStatsSpan.Days90, vm.now.span)
        assertFalse(vm.now.loading || vm.now.outdated)
    }

    @Test
    fun `going back to a kept period stops the read on its way`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.gate = CompletableDeferred()
        calls.website = { ok(stats(70)) }
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        vm.setSpan(AdGuardStatsSpan.Hours24)
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(7L, vm.now.stats?.requests)
        assertFalse(vm.now.loading || vm.now.refreshing || vm.now.outdated)
    }

    @Test
    fun `a failed refresh keeps the numbers, a failed new question doesn't`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.website = { offline }

        vm.refresh()
        assertTrue(vm.now.refreshing)
        advanceUntilIdle()
        assertEquals(7L, vm.now.stats?.requests)
        assertEquals(AdGuardLoadError.Offline, vm.now.error)

        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertNull("24 hours' numbers under '7 days'", vm.now.stats)
        assertEquals(AdGuardLoadError.Offline, vm.now.error)

        calls.website = { ok(stats(70)) }
        vm.refresh()
        assertTrue(vm.now.loading)
        advanceUntilIdle()
        assertEquals(70L to null, vm.now.stats?.requests to vm.now.error)
    }

    @Test
    fun `opening the tab again reads anew, a rotation doesn't`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        vm.open()
        advanceUntilIdle()
        vm.open(restored = true)
        advanceUntilIdle()
        assertEquals(1, calls.calls.size)
        vm.open()
        assertEquals("the numbers stay meanwhile", 7L, vm.now.stats?.requests)
        advanceUntilIdle()
        assertEquals(2, calls.calls.size)
    }

    // --- the two sources ---

    @Test
    fun `a website call that changed is not tried again, an expired token is`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        calls.website = { failure(401) }
        vm.open()
        advanceUntilIdle()
        assertEquals(3L, vm.now.stats?.requests)
        calls.website = { failure(404) }
        vm.refresh()
        advanceUntilIdle()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("web", "official", "web", "official", "official"), calls.calls.map { it.substringBefore(' ') })
    }

    @Test
    fun `offline or refused isn't asked twice`() = runTest(dispatcher) {
        listOf(offline, failure(403), failure(429), failure(500)).forEach { answer ->
            calls.calls.clear()
            calls.website = { answer }
            viewModel(accounts()).open()
            advanceUntilIdle()
            assertEquals(1, calls.calls.size)
        }
    }

    // --- accounts ---

    @Test
    fun `another server of the same account starts afresh`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        assertTrue(vm.now.stats != null)

        // As after its server was deleted: Home configures the default one.
        accounts.setProfile(requireNotNull(accounts.active.value).id, "other", "Other")
        advanceUntilIdle()
        assertNull(vm.now.stats)
        vm.open()
        advanceUntilIdle()
        assertTrue(vm.now.stats != null)
        assertEquals("other", vm.now.account?.profileId)
    }

    @Test
    fun `another account starts afresh, with the same period`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        vm.setSpan(AdGuardStatsSpan.Days30)
        vm.setFilter(AdGuardLogFilter(devices = mapOf("d1" to "Pixel")))
        advanceUntilIdle()
        calls.gate = CompletableDeferred()
        vm.refresh()
        advanceUntilIdle()

        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        calls.gate?.complete(Unit)
        advanceUntilIdle()
        assertNull("the late answer of the first account", vm.now.stats)
        assertEquals("ids of the first account", AdGuardLogFilter(), vm.now.filter)
        assertEquals("id-2", vm.now.account?.id?.value)

        calls.calls.clear()
        calls.gate = null
        vm.open(restored = true)
        advanceUntilIdle()
        assertEquals(listOf("web id-2 s1 Days30"), calls.calls)
    }

    @Test
    fun `signed out shows nothing and asks nothing`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.signOut(requireNotNull(accounts.active.value).id)
        advanceUntilIdle()
        assertNull(vm.now.stats)
        assertNull(vm.now.account)
        calls.calls.clear()
        vm.open()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), calls.calls)
    }

    // --- why it is empty ---

    @Test
    fun `an empty period says why`() = runTest(dispatcher) {
        calls.website = { ok(stats(0)) }
        val vm = viewModel(accounts())
        assertNull("not known yet", vm.now.empty)
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardStatsEmpty.NothingInPeriod, vm.now.empty)
        vm.setSpan(AdGuardStatsSpan.Days90)
        advanceUntilIdle()
        assertEquals(AdGuardStatsEmpty.NothingYet, vm.now.empty)
        vm.setFilter(AdGuardLogFilter(countries = setOf("US")))
        advanceUntilIdle()
        assertEquals(AdGuardStatsEmpty.NothingFound, vm.now.empty)
        assertEquals("what the account keeps is asked once", 1, calls.keepingAsked)
    }

    @Test
    fun `statistics kept for no time are said to be the current hour's, though there are numbers`() = runTest(dispatcher) {
        // Measured 2026-12-30: 3,216 requests became the 18 of the running hour, and those went on counting.
        calls.website = { ok(stats(18)) }
        calls.keeping = ok(keptFor(AdGuardRetention.None))
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardCounting.CurrentHour, vm.now.counting)
        assertEquals("the only period there is", AdGuardStatsSpan.Hour1, vm.now.span)
        assertEquals(listOf(AdGuardStatsSpan.Hour1), vm.now.spans)

        calls.keeping = ok(keptFor())
        vm.refresh()
        advanceUntilIdle()
        assertNull("switched on again on the website", vm.now.counting)
        assertEquals(AdGuardStatsSpan.entries, vm.now.spans)
    }

    @Test
    fun `logging off is said beside the numbers from before, and once when there are none`() = runTest(dispatcher) {
        calls.keeping = ok(keptFor(logging = false))
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(7L to AdGuardCounting.Stopped, vm.now.stats?.requests to vm.now.counting)

        calls.website = { ok(stats(0)) }
        vm.refresh()
        advanceUntilIdle()
        assertNull("the reason is there already", vm.now.empty)
        vm.setFilter(AdGuardLogFilter(countries = setOf("US")))
        advanceUntilIdle()
        assertEquals("a filter can still be taken away", AdGuardStatsEmpty.NothingFound, vm.now.empty)
    }

    @Test
    fun `a period longer than kept becomes the longest that is, and isn't offered`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.setSpan(AdGuardStatsSpan.Days90)
        calls.keeping = ok(keptFor(AdGuardRetention.Days7))
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardStatsSpan.Days7, vm.now.span)
        assertEquals(AdGuardStatsSpan.Days7, vm.now.spans.last())
        assertEquals("web id-1 s1 Days7", calls.calls.last())
        calls.website = { ok(stats(0)) }
        vm.refresh()
        advanceUntilIdle()
        assertEquals("a longer period would show nothing more", AdGuardStatsEmpty.NothingYet, vm.now.empty)
    }

    @Test
    fun `the numbers don't wait for what is kept, and without an answer nothing changes`() = runTest(dispatcher) {
        val slow = CompletableDeferred<Unit>()
        calls.keepingGate = slow
        calls.keeping = offline
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(7L, vm.now.stats?.requests)
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(null, AdGuardStatsSpan.entries, null), listOf(vm.now.counting, vm.now.spans, vm.now.error))
    }

    @Test
    fun `what one account keeps is never said about the next`() = runTest(dispatcher) {
        val slow = CompletableDeferred<Unit>()
        calls.keepingGate = slow
        calls.keeping = ok(keptFor(logging = false))
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        calls.keepingGate = null
        calls.keeping = ok(keptFor())
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertNull("the answer comes after the switch, before the tab opens again", vm.now.counting)
        vm.open()
        advanceUntilIdle()
        assertNull(vm.now.counting)
    }

    @Test
    fun `a tap on Home asks again what is kept`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.keeping = ok(keptFor(logging = false))
        vm.show(AdGuardStatsSpan.Days7, AdGuardLogServers.All)
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardCounting.Stopped, vm.now.counting)
        // The same question again comes from the kept answers, without a read.
        calls.keeping = ok(keptFor())
        vm.show(AdGuardStatsSpan.Days7, AdGuardLogServers.All)
        advanceUntilIdle()
        assertNull(vm.now.counting)
    }

    // --- names and choices ---

    @Test
    fun `blocklist names are asked once and only when a row needs one`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertFalse("blocklists" in calls.calls)
        calls.website = { ok(stats(7, blocklist = "f1")) }
        calls.blocklists = offline
        vm.refresh()
        advanceUntilIdle()
        calls.blocklists = ok(listOf(AdGuardBlocklist("f1", "AdGuard DNS filter")))
        repeat(2) {
            vm.refresh()
            advanceUntilIdle()
        }
        assertEquals("the failed one is tried again", 2, calls.calls.count { it == "blocklists" })
        assertEquals("AdGuard DNS filter", vm.now.blocklists["f1"])
    }

    @Test
    fun `the sheet asks for the drafted servers and AdGuard only when it closes`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.calls.clear()

        vm.openFilters()
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        assertEquals(AdGuardLogChoices.Ready(listOf(AdGuardLogChoice("US", requests = 9))), vm.now.choices[AdGuardLogChoiceKind.Countries])
        vm.changeDraft(AdGuardLogFilter().withServers(AdGuardLogServers.All))
        assertNull("another server has others", vm.now.choices[AdGuardLogChoiceKind.Countries])
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        advanceUntilIdle()
        assertEquals(listOf("countries of [s1]", "countries of []"), calls.calls)

        vm.changeDraft(requireNotNull(vm.now.draft).copy(countries = setOf("US")))
        vm.closeFilters()
        advanceUntilIdle()
        assertNull(vm.now.draft)
        assertEquals("web id-1  Hours24 US", calls.calls.last())
    }

    @Test
    fun `closing the sheet without a change asks nothing`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.openFilters()
        vm.closeFilters()
        advanceUntilIdle()
        assertEquals(1, calls.calls.size)
    }

    @Test
    fun `counting again shows with any new answer, not only after a refresh`() = runTest(dispatcher) {
        calls.keeping = ok(keptFor(logging = false))
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        calls.keeping = ok(keptFor())
        vm.setSpan(AdGuardStatsSpan.Days7)
        advanceUntilIdle()
        assertNull(vm.now.counting)
        vm.setSpan(AdGuardStatsSpan.Days30)
        advanceUntilIdle()
        assertEquals("known to be fine: no need to ask with every period", 2, calls.keepingAsked)
    }

    // --- what a tap opens ---

    @Test
    fun `a tap gives the log's filter for the numbers on screen`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLogPeriod.Last(AdGuardLogRange.Hours24), vm.logFilter(AdGuardStatsPick.All)?.period)
        assertEquals("s1 only, as on screen", AdGuardLogServers.Current, vm.logFilter(AdGuardStatsPick.All)?.servers)

        vm.setSpan(AdGuardStatsSpan.Days7)
        assertNull("24 hours' numbers would open 7 days of requests", vm.logFilter(AdGuardStatsPick.All))
        advanceUntilIdle()
        assertEquals(AdGuardLogPeriod.Last(AdGuardLogRange.Days7), vm.logFilter(AdGuardStatsPick.All)?.period)
    }

    @Test
    fun `choices for servers no longer drafted are dropped`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        vm.openFilters()
        vm.loadChoices(AdGuardLogChoiceKind.Countries)
        vm.changeDraft(AdGuardLogFilter().withServers(AdGuardLogServers.All))
        advanceUntilIdle()
        assertNull(vm.now.choices[AdGuardLogChoiceKind.Countries])
        vm.closeFilters()
        vm.openFilters()
        assertTrue("read again with each opening", vm.now.choices.isEmpty())
    }

    // --- opened from Home (plan 2026-12-24-adguard-home, Task 3) ---

    @Test
    fun `a number tapped on Home opens its servers and period, also before the tab was ever open`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.show(AdGuardStatsSpan.Days30, AdGuardLogServers.All)
        vm.open()
        advanceUntilIdle()
        assertEquals("one question, not the tab's usual one first", listOf("web id-1  Days30"), calls.calls)
        assertEquals(AdGuardStatsSpan.Days30 to AdGuardLogServers.All, vm.now.span to vm.now.filter.servers)
    }

    @Test
    fun `show replaces every filter and marks the numbers of the question before`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        vm.open()
        vm.setFilter(AdGuardLogFilter(countries = setOf("US")))
        advanceUntilIdle()
        vm.show(AdGuardStatsSpan.Hours24, AdGuardLogServers.Some(mapOf("s2" to "Kids")))
        assertTrue(vm.now.outdated)
        advanceUntilIdle()
        assertEquals("web id-1 s2 Hours24", calls.calls.last())
        assertEquals(AdGuardLogFilter(servers = AdGuardLogServers.Some(mapOf("s2" to "Kids"))), vm.now.filter)
    }

    @Test
    fun `show after an account change belongs to the new account`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = viewModel(accounts)
        vm.open()
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        vm.show(AdGuardStatsSpan.Days7, AdGuardLogServers.All)
        advanceUntilIdle()
        assertEquals("web id-2  Days7", calls.calls.last())
        assertEquals(AdGuardStatsSpan.Days7 to AdGuardLogServers.All, vm.now.span to vm.now.filter.servers)
        assertEquals(7L, vm.now.stats?.requests)
    }
}
