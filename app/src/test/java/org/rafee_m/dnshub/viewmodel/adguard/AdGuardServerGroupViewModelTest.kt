package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.net.UnknownHostException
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
import org.rafee_m.dnshub.data.adguard.settings.editList
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.domain.adguard.KEEP_ADGUARD_OPEN
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.gate
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardOnOf
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate

/** The server's rows on the Settings tab (plan 2026-12-26-adguard-server-group, Task 4), against an AdGuard that remembers. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerGroupViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val blocklists = AdGuardSettingRegistry.filterListsEnabled
    private val security = AdGuardSettingRegistry.securityEnabled
    private val parental = AdGuardSettingRegistry.parentalEnabled
    private val rules = AdGuardSettingRegistry.userRulesEnabled
    private val access = AdGuardSettingRegistry.accessEnabled

    private fun settings(userRules: List<String>? = listOf("||ads.example^", "! note", "!rule||off.example^"), domains: List<String>? = emptyList(), on: Boolean = true) =
        AdGuardServerSettingsSnapshot(
            protectionEnabled = true,
            safebrowsing = AdGuardServerSettingsSnapshot.Safebrowsing(enabled = on, blockDangerousDomains = true),
            filterLists = AdGuardServerSettingsSnapshot.FilterLists(on, listOf(AdGuardListEntry("a", true), AdGuardListEntry("b", false))),
            userRules = AdGuardServerSettingsSnapshot.UserRules(on, userRules, userRules?.count { !it.startsWith("!") }),
            parental = AdGuardServerSettingsSnapshot.Parental(enabled = on),
            access = AdGuardServerSettingsSnapshot.Access(on, emptyList(), emptyList(), domains, true),
        )

    private inner class FakeAdGuard : AdGuardServerSettingsCalls {
        val stored = mutableMapOf("s1" to settings(), "s2" to settings(userRules = emptyList(), on = false))
        var servers = listOf(
            AdGuardServer("s1", "Main", isDefault = true, devicesCount = 2, protectionEnabled = true),
            AdGuardServer("s2", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = true),
        )
        val calls = mutableListOf<String>()
        var offline = false
        var applies = true
        var gate: CompletableDeferred<Unit>? = null
        var readGate: CompletableDeferred<Unit>? = null
        var readsFail = false
        var cause = IOException("offline")
        val changes get() = calls.filter { it.startsWith("write") }

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            calls += "read ${account.value} $serverId"
            readGate?.await()
            if (readsFail) return ApiResult.ServerFailure(500, emptyList())
            if (offline) return ApiResult.NetworkFailure(cause)
            return stored[serverId]?.let { ApiResult.Success(it, 200) } ?: ApiResult.ServerFailure(404, emptyList())
        }

        suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>> {
            calls += "servers ${account.value}"
            return if (offline) ApiResult.NetworkFailure(IOException("offline")) else ApiResult.Success(servers, 200)
        }

        /** Whether the category "Software" is blocked; `null`: it can't be read. */
        var software: Boolean? = false

        suspend fun gate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?> {
            if (website) calls += "categories"
            return when (val read = read(account, serverId)) {
                is ApiResult.Success -> ApiResult.Success(read.value.gate(seesCategories = false)?.copy(softwareBlocked = if (website) software else false), 200)
                is ApiResult.ServerFailure -> read
                is ApiResult.NetworkFailure -> read
                is ApiResult.SerializationFailure -> read
            }
        }

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
            calls += "write $serverId ${setting.id.value} $value"
            gate?.await()
            if (offline) return ApiResult.NetworkFailure(cause)
            val now = stored.getValue(serverId)
            if (applies) stored[serverId] = when (setting) {
                blocklists -> now.copy(filterLists = now.filterLists?.copy(enabled = value))
                security -> now.copy(safebrowsing = now.safebrowsing?.copy(enabled = value))
                parental -> now.copy(parental = now.parental?.copy(enabled = value))
                rules -> now.copy(userRules = now.userRules?.copy(enabled = value))
                else -> now.copy(access = now.access?.copy(enabled = value))
            }
            return if (applies) ApiResult.Success(Unit, 200) else ApiResult.ServerFailure(500, emptyList())
        }

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
            error("not used here")

        override suspend fun <E> editList(
            account: AccountId, serverId: String, list: AdGuardListSetting<E>, edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> = editList(
            writes = AdGuardServerWrites(),
            account = account,
            serverId = serverId,
            list = list,
            edit = edit,
            read = { read(account, serverId) },
            write = { body ->
                val sent = body.getAsJsonObject("user_rules_settings").getAsJsonArray("rules").map { it.asString }
                calls += "write $serverId rules $sent"
                val now = stored.getValue(serverId)
                if (applies) stored[serverId] = now.copy(userRules = now.userRules?.copy(rules = sent))
                if (applies) ApiResult.Success(Unit, 200) else ApiResult.ServerFailure(500, emptyList())
            },
        )
    }

    private val adGuard = FakeAdGuard()

    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun accounts(credential: AdGuardCredential = AdGuardCredential.ApiKey("key")): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(credential), activate = true, target = null)
        setProfile(AccountId("id-1"), "s1", "Main")
    }

    private suspend fun opened(accounts: AccountRepository? = null) =
        AdGuardServerGroupViewModel(
            accounts ?: accounts(), adGuard, adGuard::servers, adGuard::gate, AdGuardServerWrites(), "api.adguard-dns.io", cpu = dispatcher,
        ).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private val AdGuardServerGroupViewModel.now get() = state.value
    private val all = listOf(blocklists, security, parental, rules, access)

    // --- what it shows ---

    @Test
    fun `opening reads the settings and the servers once and changes nothing`() = runTest(dispatcher) {
        val vm = opened()
        assertEquals(listOf("read id-1 s1", "servers id-1"), adGuard.calls.sorted())
        assertEquals(all.associateWith { true }, all.associateWith { vm.now.isOn(it) })
        assertEquals(2, vm.now.devices)
        assertEquals(AdGuardOnOf(1, 2), vm.now.blocklists)
        assertEquals("the note isn't a rule", AdGuardOnOf(1, 2), vm.now.userRules)
        assertFalse(vm.now.filtersNothing)
    }

    @Test
    fun `coming back reads again and shows what a page changed`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.stored["s1"] = settings(userRules = listOf("||a^"), on = false)
        vm.open()
        assertEquals("kept until the answer comes", true, vm.now.isOn(security))
        advanceUntilIdle()
        assertEquals(false, vm.now.isOn(security))
        assertEquals(AdGuardOnOf(1, 1), vm.now.userRules)
        assertTrue(vm.now.filtersNothing)
    }

    @Test
    fun `before AdGuard answered nothing is off and nothing is counted`() = runTest(dispatcher) {
        adGuard.offline = true
        val vm = opened()
        assertEquals(all.associateWith { null }, all.associateWith { vm.now.isOn(it) })
        assertEquals(listOf(null, null, null), listOf(vm.now.devices, vm.now.blocklists, vm.now.userRules))
        assertFalse(vm.now.filtersNothing)
        assertNull("Settings works offline: no message", vm.now.page.notice)
        all.forEach { vm.set(it, false) }
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `offline later keeps what was shown`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.offline = true
        vm.open()
        advanceUntilIdle()
        assertEquals(true, vm.now.isOn(blocklists))
        assertEquals(2, vm.now.devices)
        assertNull(vm.now.page.notice)
    }

    @Test
    fun `a list AdGuard left out has no number`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(userRules = null).let { it.copy(filterLists = it.filterLists?.copy(lists = null)) }
        val vm = opened()
        assertNull(vm.now.userRules)
        assertNull(vm.now.blocklists)
        assertEquals(true, vm.now.isOn(rules))
    }

    // --- switching ---

    @Test
    fun `a page switched off can be undone, once`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.gate = CompletableDeferred()
        vm.set(security, false)
        advanceUntilIdle()
        assertEquals("the switch moves at once", false, vm.now.isOn(security))
        assertNull("the message waits for the answer", vm.now.message)
        vm.set(blocklists, false)
        advanceUntilIdle()
        assertEquals("one at a time", 1, adGuard.changes.size)
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardServerGroupMessage.SwitchedOff(security), vm.now.message)

        vm.undo()
        vm.undo()
        advanceUntilIdle()
        assertEquals(listOf("write s1 safebrowsing.enabled false", "write s1 safebrowsing.enabled true"), adGuard.changes)
        assertEquals(true, vm.now.isOn(security))
        assertNull("nothing left to undo", vm.now.message)
    }

    @Test
    fun `a change that failed goes back, says so and offers no undo`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.applies = false
        vm.set(parental, false)
        advanceUntilIdle()
        assertEquals(true, vm.now.isOn(parental))
        assertNull(vm.now.message)
        assertTrue(vm.now.page.notice is AdGuardSettingsNotice.Failed)
        vm.consumeNotice()
        advanceUntilIdle()
        assertNull(vm.now.page.notice)
    }

    @Test
    fun `the next change takes the message of the one before`() = runTest(dispatcher) {
        val vm = opened()
        vm.set(security, false)
        advanceUntilIdle()
        adGuard.gate = CompletableDeferred()
        vm.set(blocklists, false)
        advanceUntilIdle()
        assertNull(vm.now.message)
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardServerGroupMessage.SwitchedOff(blocklists), vm.now.message)
    }

    @Test
    fun `a message is gone once the page was switched on elsewhere`() = runTest(dispatcher) {
        val vm = opened()
        vm.set(security, false)
        advanceUntilIdle()
        assertTrue(vm.now.message != null)
        adGuard.stored["s1"] = settings()
        vm.open()
        advanceUntilIdle()
        assertNull(vm.now.message)
        vm.undo()
        advanceUntilIdle()
        assertEquals("nothing to undo", 1, adGuard.changes.size)
    }

    // --- questions ---

    @Test
    fun `User rules and Access ask before they would cut the app off, Undo too`() = runTest(dispatcher) {
        val against = "||adguard-dns.io^"
        adGuard.stored["s1"] = settings(userRules = listOf(against), domains = listOf(against))
        val vm = opened()
        for (setting in listOf(rules, access)) {
            adGuard.calls.clear()
            vm.set(setting, false)
            advanceUntilIdle()
            assertNull("off never asks", vm.now.asking)
            vm.undo()
            advanceUntilIdle()
            assertEquals(AdGuardLockoutQuestion(setting, AdGuardAccessRisk.AdGuardItself), vm.now.asking)
            assertEquals("still off", false, vm.now.isOn(setting))
            vm.dismiss()
            advanceUntilIdle()
            assertNull(vm.now.asking)
            assertEquals(1, adGuard.changes.size)

            vm.set(setting, true)
            advanceUntilIdle()
            vm.confirm()
            vm.confirm()
            advanceUntilIdle()
            assertEquals(2, adGuard.changes.size)
            assertEquals(true, vm.now.isOn(setting))
        }
    }

    @Test
    fun `Parental control asks when it would wake the category Software, Undo too`() = runTest(dispatcher) {
        adGuard.software = true
        val vm = opened(accounts(password))
        vm.set(parental, false)
        advanceUntilIdle()
        assertNull("off never asks", vm.now.asking)
        vm.undo()
        advanceUntilIdle()
        assertEquals(AdGuardLockoutQuestion(parental, AdGuardAccessRisk.AdGuardItself, byCategory = true), vm.now.asking)
        assertEquals(1, adGuard.changes.size)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(true, vm.now.isOn(parental))

        vm.set(parental, false)
        advanceUntilIdle()
        adGuard.software = null
        vm.set(parental, true)
        advanceUntilIdle()
        assertEquals("couldn't be read", AdGuardLockoutQuestion(parental, risk = null), vm.now.asking)
        vm.dismiss()
        adGuard.software = false
        vm.set(parental, true)
        advanceUntilIdle()
        assertNull(vm.now.asking)
        assertEquals(true, vm.now.isOn(parental))
    }

    @Test
    fun `an API key can't see the categories, so nothing is read or asked`() = runTest(dispatcher) {
        adGuard.software = true
        adGuard.stored["s1"] = settings(on = false)
        val vm = opened()
        adGuard.calls.clear()
        vm.set(parental, true)
        advanceUntilIdle()
        assertNull(vm.now.asking)
        assertEquals("write s1 parental_control.enabled true", adGuard.calls.first())
        assertTrue("categories" !in adGuard.calls)
    }

    @Test
    fun `entries that aren't known are asked about`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(domains = null, on = false)
        val vm = opened()
        vm.set(access, true)
        advanceUntilIdle()
        assertEquals(AdGuardLockoutQuestion(access, risk = null), vm.now.asking)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `the other pages, and harmless entries, are switched on without a question`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(on = false)
        val vm = opened()
        for (setting in all) {
            vm.set(setting, true)
            advanceUntilIdle()
            assertNull(vm.now.asking)
            assertEquals(true, vm.now.isOn(setting))
            assertNull("on needs no message", vm.now.message)
        }
    }

    @Test
    fun `switching on looks at what AdGuard has now, not at what the row showed`() = runTest(dispatcher) {
        // The rule was added while the page was off, so nothing asked about it there.
        adGuard.stored["s1"] = settings(on = false)
        val vm = opened()
        adGuard.stored["s1"] = settings(userRules = listOf("||adguard-dns.io^"), on = false)
        adGuard.readGate = CompletableDeferred()
        vm.open()
        vm.set(rules, true)
        advanceUntilIdle()
        assertEquals("the switch moves at once", true, vm.now.isOn(rules))
        assertFalse("and no other can be tapped meanwhile", vm.now.canSwitch)
        vm.set(security, true)
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardLockoutQuestion(rules, AdGuardAccessRisk.AdGuardItself), vm.now.asking)
        assertEquals("back again", false, vm.now.isOn(rules))
        assertTrue(vm.now.canSwitch)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `rules that can't be read are asked about, but without a connection it just fails`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(on = false)
        val vm = opened()
        adGuard.offline = true
        vm.set(rules, true)
        advanceUntilIdle()
        assertEquals("cut off in the middle", AdGuardLockoutQuestion(rules, risk = null), vm.now.asking)
        vm.dismiss()

        adGuard.cause = UnknownHostException()
        vm.set(rules, true)
        advanceUntilIdle()
        assertNull(vm.now.asking)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), vm.now.page.notice)
        assertEquals(false, vm.now.isOn(rules))
    }

    @Test
    fun `the switches wait while the page starts again after an error`() = runTest(dispatcher) {
        val vm = opened()
        assertTrue(vm.now.canSwitch)
        adGuard.offline = true
        vm.open()
        advanceUntilIdle()
        assertTrue("the old values are still there", vm.now.canSwitch)
        adGuard.offline = false
        adGuard.readGate = CompletableDeferred()
        vm.open()
        advanceUntilIdle()
        assertTrue(vm.now.page.loading)
        assertFalse("a tap would be ignored", vm.now.canSwitch)
        vm.set(rules, false)
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.now.canSwitch)
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `nothing is said about the filters when the last read failed`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(on = false)
        val vm = opened()
        assertTrue(vm.now.filtersNothing)
        adGuard.readsFail = true
        vm.set(blocklists, true)
        advanceUntilIdle()
        assertEquals("accepted", true, vm.now.isOn(blocklists))
        assertFalse(vm.now.filtersNothing)
    }

    @Test
    fun `another server while the app looks gets neither the change nor the question`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(userRules = listOf("||adguard-dns.io^"), on = false)
        val accounts = accounts()
        val vm = opened(accounts)
        adGuard.readGate = CompletableDeferred()
        vm.set(rules, true)
        advanceUntilIdle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        vm.open()
        adGuard.readGate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.now.asking)
        assertTrue(vm.now.canSwitch)
        assertEquals(false, vm.now.isOn(rules))
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    // --- another server, another account ---

    @Test
    fun `another server takes the message and the question of the one before`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(domains = listOf("||adguard-dns.io^"))
        val accounts = accounts()
        val vm = opened(accounts)
        vm.set(access, false)
        advanceUntilIdle()
        vm.undo()
        advanceUntilIdle()
        assertTrue(vm.now.asking != null)
        vm.set(security, false)
        advanceUntilIdle()
        assertTrue(vm.now.message != null)
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        vm.open()
        advanceUntilIdle()
        assertNull(vm.now.message)
        assertNull(vm.now.asking)
        assertEquals(0, vm.now.devices)
        assertTrue(vm.now.filtersNothing)
        vm.undo()
        vm.confirm()
        advanceUntilIdle()
        assertTrue(adGuard.changes.none { "s2" in it })
    }

    @Test
    fun `a chosen server that was deleted elsewhere makes room for the default one, and it is said`() = runTest(dispatcher) {
        val accounts = accounts().apply { setProfile(AccountId("id-1"), "s2", "Kids") }
        adGuard.servers = adGuard.servers.filter { it.isDefault }
        adGuard.stored.remove("s2")
        val vm = opened(accounts)
        assertEquals("s1", accounts.active.value?.profileId)
        // The screen opens it again when the account's server changes.
        vm.open()
        advanceUntilIdle()
        assertEquals(AdGuardServerGroupMessage.ChosenGone("Main"), vm.now.message)
        assertEquals(2, vm.now.devices)
        assertEquals(true, vm.now.isOn(security))
        vm.undo()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), adGuard.changes)
    }

    @Test
    fun `another account while a change runs sees nothing of it`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts)
        adGuard.gate = CompletableDeferred()
        vm.set(security, false)
        advanceUntilIdle()
        accounts.saveSignIn(
            DnsService.ADGUARD, "other@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("key-2")), activate = true, target = null,
        )
        accounts.setProfile(requireNotNull(accounts.active.value).id, "s2", "Kids")
        vm.open()
        adGuard.gate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.now.message)
        assertNull(vm.now.page.saving)
        assertEquals("id-2", vm.now.page.account?.id?.value)
    }

    // --- own blocklists ---

    private fun withOwnList(vararg userRules: String) = settings(userRules = userRules.toList()).let {
        it.copy(filterLists = AdGuardServerSettingsSnapshot.FilterLists(false, listOf(AdGuardListEntry("custom_1", true))))
    }

    @Test
    fun `Blocklists ask when an own list wakes with them, and add the exception first`() = runTest(dispatcher) {
        adGuard.stored["s1"] = withOwnList()
        val vm = opened()
        vm.set(blocklists, true)
        advanceUntilIdle()
        assertEquals(AdGuardLockoutQuestion(blocklists, risk = null, ownList = AdGuardExceptionOffer.Offered), vm.now.asking)
        assertEquals(emptyList<String>(), adGuard.changes)

        vm.confirm(withException = true)
        advanceUntilIdle()
        assertEquals(listOf("write s1 rules [$KEEP_ADGUARD_OPEN]", "write s1 ${blocklists.id.value} true"), adGuard.changes)
        assertEquals(true, vm.now.isOn(blocklists))
        assertNull(vm.now.looking)
    }

    @Test
    fun `Blocklists stay off when the exception can't be added`() = runTest(dispatcher) {
        adGuard.stored["s1"] = withOwnList()
        val vm = opened()
        vm.set(blocklists, true)
        advanceUntilIdle()
        adGuard.applies = false
        vm.confirm(withException = true)
        advanceUntilIdle()
        assertEquals(listOf("write s1 rules [$KEEP_ADGUARD_OPEN]"), adGuard.changes)
        assertEquals(false, vm.now.isOn(blocklists))
        assertTrue(vm.now.canSwitch)
        assertTrue(vm.now.page.notice is AdGuardSettingsNotice.Failed)
    }

    @Test
    fun `Undo asks about an own list too, and an exception settles it`() = runTest(dispatcher) {
        adGuard.stored["s1"] = withOwnList().let { it.copy(filterLists = it.filterLists?.copy(enabled = true)) }
        val vm = opened()
        vm.set(blocklists, false)
        advanceUntilIdle()
        vm.undo()
        advanceUntilIdle()
        assertEquals(AdGuardExceptionOffer.Offered, vm.now.asking?.ownList)
        vm.dismiss()

        adGuard.stored["s1"] = withOwnList(KEEP_ADGUARD_OPEN)
        vm.set(blocklists, true)
        advanceUntilIdle()
        assertNull(vm.now.asking)
        assertEquals(true, vm.now.isOn(blocklists))
    }

    @Test
    fun `AdGuard's own lists need no question`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(on = false)
        val vm = opened()
        vm.set(blocklists, true)
        advanceUntilIdle()
        assertNull(vm.now.asking)
        assertEquals(true, vm.now.isOn(blocklists))
    }

    @Test
    fun `a server with an own list over the limit filters nothing`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(on = false).let {
            it.copy(filterLists = AdGuardServerSettingsSnapshot.FilterLists(true, listOf(AdGuardListEntry("custom_1", true))))
        }
        assertFalse("not while nobody knows", opened().now.filtersNothing)
        adGuard.servers = adGuard.servers.map { it.copy(customLists = mapOf("custom_1" to AdGuardCustomListState.OverLimit)) }
        assertTrue(opened().now.filtersNothing)
    }

    @Test
    fun `User rules ask before they go off with the rule that keeps AdGuard open`() = runTest(dispatcher) {
        adGuard.stored["s1"] = settings(userRules = listOf(KEEP_ADGUARD_OPEN))
        val vm = opened()
        vm.set(rules, false)
        advanceUntilIdle()
        assertEquals(AdGuardLockoutQuestion(rules, AdGuardAccessRisk.ExceptionGoes, on = false), vm.now.asking)
        assertEquals(emptyList<String>(), adGuard.changes)
        assertEquals("still on", true, vm.now.isOn(rules))

        vm.confirm()
        advanceUntilIdle()
        assertEquals(false, vm.now.isOn(rules))
        assertEquals(AdGuardServerGroupMessage.SwitchedOff(rules), vm.now.message)
    }
}
