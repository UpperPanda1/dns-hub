package org.rafee_m.dnshub.viewmodel.adguard

import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountChange
import org.rafee_m.dnshub.data.adguard.account.AdGuardAccountSettings
import org.rafee_m.dnshub.data.adguard.account.AdGuardTimezone
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.adGuardPrivateDnsHostname
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardRetention
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday

/** The account's settings on the account page (plan 2026-12-30-adguard-account-settings, Task 3), on a real account store. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardAccountSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val dhaka = AdGuardTimezone("Asia/Dhaka", "(UTC+06:00) Asia/Dhaka")
    private val berlin = AdGuardTimezone("Europe/Berlin", "(UTC+01:00) Europe/Berlin")
    private val neverSent: ApiResult<Nothing> = ApiResult.NetworkFailure(UnknownHostException("no route"))

    /** Changes what it has, as AdGuard does, unless told otherwise. */
    private inner class FakeAdGuard : AdGuardAccountSettingsCalls {
        val calls = mutableListOf<String>()
        var stored = AdGuardAccountSettings(protected = true, keeping = keptFor(), timezone = dhaka, reports = true)
        var applies = true
        var answer: ApiResult<Unit> = ok(Unit)

        /** Instead of what is stored; one for each read, then the stored settings again. */
        val reads = ArrayDeque<ApiResult<AdGuardAccountSettings>>()
        var readGate: CompletableDeferred<Unit>? = null
        var changeGate: CompletableDeferred<Unit>? = null
        var zones: ApiResult<List<AdGuardTimezone>> = ok(listOf(dhaka, berlin))
        var devices: ApiResult<List<AdGuardDevice>> = ok(
            listOf(AdGuardDevice("d1", "Pixel", AdGuardDeviceType.Android, "s2", true, adGuardPrivateDnsHostname("tls://d1.d.adguard-dns.com"), dohPasswordOnly = false)),
        )
        var server: ApiResult<AdGuardServerSettingsSnapshot> = ok(server())

        val changes get() = calls.filter { it.startsWith("change") }

        override suspend fun read(account: AccountId): ApiResult<AdGuardAccountSettings> {
            calls += "read ${account.value}"
            val taken = reads.removeFirstOrNull() ?: ok(stored)
            readGate?.await()
            return taken
        }

        override suspend fun change(account: AccountId, change: AdGuardAccountChange): ApiResult<Unit> {
            calls += "change ${account.value}"
            changeGate?.await()
            if (applies) {
                stored = when (change) {
                    is AdGuardAccountChange.Protection -> error("Home's")
                    is AdGuardAccountChange.Logging -> stored.copy(keeping = stored.keeping.copy(logging = change.on))
                    is AdGuardAccountChange.LogRetention -> stored.copy(keeping = stored.keeping.copy(log = change.value))
                    is AdGuardAccountChange.StatisticsRetention -> stored.copy(keeping = stored.keeping.copy(statistics = change.value))
                    is AdGuardAccountChange.Timezone -> stored.copy(timezone = change.value)
                    is AdGuardAccountChange.Reports -> stored.copy(reports = change.on)
                }
            }
            return answer
        }

        override suspend fun timezones(account: AccountId) = zones.also { calls += "zones" }
        override suspend fun devices(account: AccountId) = devices.also { calls += "devices" }
        override suspend fun server(account: AccountId, serverId: String) = server.also { calls += "server $serverId" }
    }

    private val noon = AdGuardTimeOfDay(12, 0)

    /** A server with the category that holds AdGuard's address blocked, and a pause that may be keeping it asleep. */
    private fun server(software: Boolean = true, pauses: Boolean = true, parentalOn: Boolean = true) = AdGuardServerSettingsSnapshot(
        userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = true, rules = emptyList()),
        access = AdGuardServerSettingsSnapshot.Access(enabled = false, allowedClients = emptyList(), blockedClients = emptyList(), blockedDomainRules = emptyList()),
        parental = AdGuardServerSettingsSnapshot.Parental(
            enabled = parentalOn,
            blockedCategories = listOf(AdGuardListEntry("software", software)),
            schedule = listOf(AdGuardScheduleDay(AdGuardWeekday.entries.first(), if (pauses) listOf(AdGuardPause(noon, AdGuardTimeOfDay(13, 0))) else emptyList())),
        ),
    )

    private val adGuard = FakeAdGuard()
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "d1.d.adguard-dns.com"))
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun AccountRepository.add(email: String, credential: AdGuardCredential) {
        saveSignIn(DnsService.ADGUARD, email, AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(requireNotNull(active.value).id, "s1", "Main")
    }

    private suspend fun accounts(credential: AdGuardCredential = password) = repository(ioDispatcher = dispatcher).apply { add("me@example.com", credential) }

    private fun viewModel(accounts: AccountRepository) =
        AdGuardAccountSettingsViewModel(accounts, adGuard, phone, AdGuardServerWrites(), "api.adguard-dns.io")

    /** The page, read once; what follows is counted from zero. */
    private suspend fun TestScope.page(accounts: AccountRepository? = null): AdGuardAccountSettingsViewModel {
        val vm = viewModel(accounts ?: accounts())
        vm.open()
        advanceUntilIdle()
        adGuard.calls.clear()
        return vm
    }

    private val AdGuardAccountSettingsViewModel.now get() = state.value

    private fun week(log: AdGuardRetention) = AdGuardAccountChange.LogRetention(log)

    // --- reading ---

    @Test
    fun `nothing is asked before the page opens, then the settings`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
        vm.open()
        assertTrue(vm.now.loading)
        advanceUntilIdle()
        assertEquals(listOf("read id-1"), adGuard.calls)
        assertEquals(adGuard.stored to false, vm.now.settings to vm.now.loading)
        vm.open()
        assertFalse("read again quietly", vm.now.loading)
        advanceUntilIdle()
        assertEquals(2, adGuard.calls.size)
    }

    @Test
    fun `an API key asks nothing`() = runTest(dispatcher) {
        val vm = viewModel(accounts(AdGuardCredential.ApiKey("key")))
        vm.open()
        vm.openTimezones()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
        assertEquals(false to false, vm.now.available to vm.now.loading)
    }

    @Test
    fun `a failed read is an error, and a failed one later keeps what is there`() = runTest(dispatcher) {
        adGuard.reads += offline
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline to null, vm.now.error to vm.now.settings)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(null to adGuard.stored, vm.now.error to vm.now.settings)
        adGuard.reads += failure(500)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Unknown to adGuard.stored, vm.now.error to vm.now.settings)
    }

    @Test
    fun `a private call that is refused doesn't mean signed out`() = runTest(dispatcher) {
        adGuard.reads += failure(401)
        val vm = viewModel(accounts())
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Unknown, vm.now.error)
    }

    // --- switches ---

    @Test
    fun `a switch shows its change at once, and AdGuard's settings decide`() = runTest(dispatcher) {
        val vm = page()
        vm.set(AdGuardAccountChange.Logging(false))
        assertEquals("nothing is deleted, so nothing is asked", false to null, vm.now.logging to vm.now.question)
        advanceUntilIdle()
        assertEquals(listOf("change id-1", "read id-1"), adGuard.calls)
        assertEquals(listOf(false, null, null), listOf(vm.now.logging, vm.now.saving, vm.now.notice))

        adGuard.applies = false
        vm.set(AdGuardAccountChange.Reports(false))
        assertEquals(false, vm.now.reports)
        advanceUntilIdle()
        assertEquals("200, and nothing happened", true, vm.now.reports)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Unknown), vm.now.notice)
    }

    @Test
    fun `one change at a time, and none that is there already`() = runTest(dispatcher) {
        val vm = page()
        vm.set(AdGuardAccountChange.Reports(true))
        vm.set(AdGuardAccountChange.LogRetention(AdGuardRetention.Days90))
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.calls)
        adGuard.changeGate = CompletableDeferred()
        vm.set(AdGuardAccountChange.Reports(false))
        vm.set(AdGuardAccountChange.Reports(false))
        vm.set(AdGuardAccountChange.Logging(false))
        advanceUntilIdle()
        adGuard.changeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, adGuard.changes.size)
        assertEquals(false to true, vm.now.reports to vm.now.logging)
    }

    @Test
    fun `a read on its way when a change starts can't bring the old value back`() = runTest(dispatcher) {
        val vm = page()
        val slow = CompletableDeferred<Unit>()
        adGuard.readGate = slow
        vm.refresh()
        advanceUntilIdle()
        adGuard.readGate = null
        vm.set(AdGuardAccountChange.Logging(false))
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(false to false, vm.now.logging to vm.now.refreshing)
    }

    @Test
    fun `after an answer that got lost the settings are looked at again`() = runTest(dispatcher) {
        val vm = page()
        adGuard.answer = offline
        vm.set(AdGuardAccountChange.Logging(false))
        advanceUntilIdle()
        assertEquals("it happened", false to null, vm.now.logging to vm.now.notice)

        adGuard.reads += offline
        vm.set(AdGuardAccountChange.Logging(true))
        advanceUntilIdle()
        assertEquals("nobody knows: nothing is claimed", null to AdGuardLoadError.Offline, vm.now.settings to vm.now.error)
    }

    @Test
    fun `without a connection nothing changed`() = runTest(dispatcher) {
        val vm = page()
        adGuard.answer = neverSent
        adGuard.applies = false
        adGuard.reads += neverSent
        vm.set(AdGuardAccountChange.Logging(false))
        advanceUntilIdle()
        assertEquals(true to AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), vm.now.logging to vm.now.notice)
        assertNull(vm.now.error)
    }

    // --- retention ---

    @Test
    fun `a shorter time asks first, a longer one doesn't`() = runTest(dispatcher) {
        val vm = page()
        vm.set(week(AdGuardRetention.Days7))
        advanceUntilIdle()
        assertEquals(AdGuardAccountQuestion.Deletes(week(AdGuardRetention.Days7)), vm.now.question)
        assertEquals(emptyList<String>(), adGuard.changes)
        assertEquals("not said before it is so", AdGuardRetention.Days90, vm.now.logRetention)
        vm.dismiss()
        advanceUntilIdle()
        assertEquals(emptyList<String>() to null, adGuard.changes to vm.now.question)

        vm.set(week(AdGuardRetention.Days7))
        advanceUntilIdle()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(1 to AdGuardRetention.Days7, adGuard.changes.size to vm.now.logRetention)

        vm.set(week(AdGuardRetention.Days30))
        advanceUntilIdle()
        assertNull(vm.now.question)
        assertEquals(2 to AdGuardRetention.Days30, adGuard.changes.size to vm.now.logRetention)
    }

    @Test
    fun `what AdGuard has now decides, not what the page shows`() = runTest(dispatcher) {
        adGuard.stored = adGuard.stored.copy(keeping = keptFor(AdGuardRetention.Hour1))
        val vm = page()
        // Made longer on the website since: the "longer" 24 hours would delete 89 days.
        adGuard.stored = adGuard.stored.copy(keeping = keptFor(AdGuardRetention.Days90))
        val day = AdGuardAccountChange.StatisticsRetention(AdGuardRetention.Hours24)
        vm.set(day)
        advanceUntilIdle()
        assertEquals(AdGuardAccountQuestion.Deletes(day), vm.now.question)
        assertEquals(AdGuardRetention.Days90 to emptyList<String>(), vm.now.statisticsRetention to adGuard.changes)
    }

    @Test
    fun `already so on the website needs neither a question nor a change`() = runTest(dispatcher) {
        val vm = page()
        adGuard.stored = adGuard.stored.copy(keeping = keptFor(log = AdGuardRetention.Days7))
        vm.set(week(AdGuardRetention.Days7))
        advanceUntilIdle()
        assertEquals(listOf(null, null, null), listOf(vm.now.question, vm.now.saving, vm.now.notice))
        assertEquals(AdGuardRetention.Days7 to emptyList<String>(), vm.now.logRetention to adGuard.changes)
    }

    @Test
    fun `when nobody knows how long it is kept now, it is asked`() = runTest(dispatcher) {
        val vm = page()
        adGuard.reads += failure(500)
        vm.set(week(AdGuardRetention.Days30))
        advanceUntilIdle()
        assertEquals(AdGuardAccountQuestion.Deletes(week(AdGuardRetention.Days30)), vm.now.question)
        vm.dismiss()

        adGuard.reads += neverSent
        vm.set(week(AdGuardRetention.Days30))
        advanceUntilIdle()
        assertEquals("nothing can be sent either", null to AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), vm.now.question to vm.now.notice)
        assertNull(vm.now.saving)
    }

    // --- the time zone ---

    private suspend fun TestScope.move(): AdGuardAccountSettingsViewModel {
        val vm = page()
        vm.set(AdGuardAccountChange.Timezone(berlin))
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `the time zone moves the pauses, and one that ends can cut this phone off`() = runTest(dispatcher) {
        val vm = move()
        assertEquals("this phone's server, not the one being configured", listOf("devices", "server s2"), adGuard.calls)
        assertEquals(AdGuardAccountQuestion.Lockout(AdGuardAccountChange.Timezone(berlin), server = null, byCategory = true), vm.now.question)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(1 to berlin, adGuard.changes.size to vm.now.timezone)
    }

    @Test
    fun `nothing is asked where nothing can happen`() = runTest(dispatcher) {
        for (harmless in listOf(server(software = false), server(pauses = false), server(parentalOn = false))) {
            adGuard.server = ok(harmless)
            adGuard.stored = adGuard.stored.copy(timezone = dhaka)
            assertEquals(null to berlin, move().now.let { it.question to it.timezone })
        }
        adGuard.server = ok(server())
        adGuard.stored = adGuard.stored.copy(timezone = dhaka)
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null)
        assertEquals("this phone doesn't use AdGuard", null to berlin, move().now.let { it.question to it.timezone })
        assertEquals("so nothing is looked at", listOf("change id-1", "read id-1"), adGuard.calls)
    }

    @Test
    fun `not knowing this phone's server, or what it blocks, is a reason to ask`() = runTest(dispatcher) {
        adGuard.server = failure(500)
        assertEquals(AdGuardAccountQuestion.Lockout(AdGuardAccountChange.Timezone(berlin), null, byCategory = false), move().now.question)
        adGuard.devices = failure(500)
        assertEquals(AdGuardAccountQuestion.Lockout(AdGuardAccountChange.Timezone(berlin), null, byCategory = false), move().now.question)
    }

    @Test
    fun `the time zones are asked once, when their page opens`() = runTest(dispatcher) {
        val vm = page()
        adGuard.zones = offline
        vm.openTimezones()
        assertTrue(vm.now.zones.loading)
        advanceUntilIdle()
        assertEquals(AdGuardLoadError.Offline, vm.now.zones.error)
        adGuard.zones = ok(listOf(dhaka, berlin))
        repeat(2) {
            vm.openTimezones()
            advanceUntilIdle()
        }
        assertEquals(listOf(dhaka, berlin) to null, vm.now.zones.list to vm.now.zones.error)
        assertEquals(2, adGuard.calls.count { it == "zones" })
    }

    // --- leaving ---

    @Test
    fun `a question nobody waited for never comes later`() = runTest(dispatcher) {
        val vm = page()
        adGuard.readGate = CompletableDeferred()
        vm.set(week(AdGuardRetention.Days7))
        advanceUntilIdle()
        vm.pageLeft()
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals("its button deletes, and it would open on the next visit", null to null, vm.now.question to vm.now.saving)

        adGuard.readGate = null
        vm.set(AdGuardAccountChange.Timezone(berlin))
        advanceUntilIdle()
        assertTrue(vm.now.question is AdGuardAccountQuestion.Lockout)
        vm.pageLeft()
        assertNull("one that is open goes with its page", vm.now.question)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `leaving doesn't stop a change that is on its way`() = runTest(dispatcher) {
        val vm = page()
        val slow = CompletableDeferred<Unit>()
        adGuard.changeGate = slow
        vm.set(AdGuardAccountChange.Logging(false))
        advanceUntilIdle()
        vm.pageLeft()
        assertEquals(AdGuardAccountChange.Logging(false), vm.now.saving)
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(false to null, vm.now.logging to vm.now.saving)

        // Longer: looked at first, then sent without a question. After that it is on its way too.
        adGuard.stored = adGuard.stored.copy(keeping = keptFor(AdGuardRetention.Days7))
        vm.refresh()
        advanceUntilIdle()
        val slower = CompletableDeferred<Unit>()
        adGuard.changeGate = slower
        vm.set(AdGuardAccountChange.StatisticsRetention(AdGuardRetention.Days30))
        advanceUntilIdle()
        vm.pageLeft()
        slower.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardRetention.Days30 to null, vm.now.statisticsRetention to vm.now.saving)
    }

    // --- several accounts ---

    @Test
    fun `another account closes the question and gets none of the answers`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = page(accounts)
        vm.set(week(AdGuardRetention.None))
        advanceUntilIdle()
        accounts.add("other@example.com", AdGuardCredential.OAuth("access-2", "refresh-2", Long.MAX_VALUE))
        advanceUntilIdle()
        assertEquals(listOf(null, null, null), listOf(vm.now.question, vm.now.settings, vm.now.saving))
        vm.confirm()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)

        vm.open()
        advanceUntilIdle()
        val slow = CompletableDeferred<Unit>()
        adGuard.changeGate = slow
        vm.set(AdGuardAccountChange.Logging(false))
        advanceUntilIdle()
        accounts.activate(AccountId("id-1"))
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals("the first account's page starts empty", null to null, vm.now.settings to vm.now.notice)
    }
}
