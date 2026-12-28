package org.rafee_m.dnshub.viewmodel.adguard

import com.google.gson.JsonObject
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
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
import org.rafee_m.dnshub.domain.adguard.AdGuardListSource
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.domain.adguard.KEEP_ADGUARD_OPEN
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessState
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklist
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlocklistCategory
import org.rafee_m.dnshub.data.adguard.settings.AdGuardCustomListState
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.editList
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * The Blocklists pages' ViewModel (plan 2026-12-18-adguard-blocklists, Task 4), on a real account store with fake
 * storage and a fake AdGuard that keeps each server's lists. List changes run through the real `editList` steps (fresh
 * read → edit → complete list → re-read) against that fake, so what is tested is the whole path the app takes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardBlocklistsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val dns = AdGuardBlocklist("dns", "AdGuard DNS filter", rulesCount = 207_344, category = AdGuardBlocklistCategory.General)
    private val popup = AdGuardBlocklist("popup", "Popup Hosts", rulesCount = 1_000, category = AdGuardBlocklistCategory.General)
    private val mine = AdGuardBlocklist("custom_1", "Mine", rulesCount = 5, customState = AdGuardCustomListState.Working)
    private val catalog = listOf(dns, popup)

    private class Server(
        var master: Boolean? = true,
        var lists: List<AdGuardListEntry>? = listOf(AdGuardListEntry("dns", true)),
        var rulesOn: Boolean = true,
        var rules: List<String> = emptyList(),
    )

    private inner class FakeCalls : AdGuardBlocklistCalls {
        val servers = mutableMapOf("s1" to Server(), "s2" to Server(lists = emptyList()))
        var settingsResult: (() -> ApiResult<AdGuardServerSettingsSnapshot>)? = null
        var catalogResult: ApiResult<List<AdGuardBlocklist>> = ApiResult.Success(catalog, 200)
        var writeResult: ApiResult<Unit> = ApiResult.Success(Unit, 200)

        /** Whether AdGuard applies a write, whatever [writeResult] says (docs/API.md §3.5: a 500 that applied). */
        var applies: Boolean? = null
        var writeGate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()
        var gateFails: ApiResult<Nothing>? = null

        /** AdGuard's answer to a list of rules; anything but a success stores nothing. */
        var rulesResult: ApiResult<Unit> = ApiResult.Success(Unit, 200)

        override suspend fun gate(account: AccountId, serverId: String): ApiResult<AdGuardServerGate?> {
            gateFails?.let { return it }
            val server = servers.getValue(serverId)
            val open = AdGuardAccessState(false, emptyList(), emptyList(), emptyList())
            val customOn = server.lists.orEmpty().any { it.enabled && it.id.startsWith("custom_") }
            return ApiResult.Success(AdGuardServerGate(open, server.rulesOn, server.rules, customListOn = customOn), 200)
        }

        override suspend fun editRules(account: AccountId, serverId: String, edit: (List<String>) -> List<String>?): AdGuardListEdit<String> = editList(
            writes = writes,
            account = account,
            serverId = serverId,
            list = AdGuardSettingRegistry.userRules,
            edit = edit,
            read = { settings(account, serverId) },
            write = { body ->
                val sent = body.getAsJsonObject("user_rules_settings").getAsJsonArray("rules").map { it.asString }
                calls += "rules:$serverId:$sent"
                writeGate?.await()
                if (rulesResult is ApiResult.Success) servers.getValue(serverId).rules = sent
                rulesResult
            },
        )

        override suspend fun settings(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            calls += "settings:$serverId"
            settingsResult?.let { return it() }
            val server = servers[serverId] ?: return ApiResult.ServerFailure(404, emptyList())
            return ApiResult.Success(
                AdGuardServerSettingsSnapshot(
                    filterLists = AdGuardServerSettingsSnapshot.FilterLists(server.master, server.lists),
                    userRules = AdGuardServerSettingsSnapshot.UserRules(server.rulesOn, server.rules, server.rules.size),
                ),
                200,
            )
        }

        override suspend fun catalog(account: AccountId): ApiResult<List<AdGuardBlocklist>> {
            calls += "catalog"
            return catalogResult
        }

        override suspend fun setMaster(account: AccountId, serverId: String, value: Boolean): ApiResult<Unit> {
            calls += "master:$serverId:$value"
            writeGate?.await()
            if (applies ?: (writeResult is ApiResult.Success)) servers.getValue(serverId).master = value
            return writeResult
        }

        override suspend fun editList(
            account: AccountId,
            serverId: String,
            edit: (List<AdGuardListEntry>) -> List<AdGuardListEntry>?,
        ): AdGuardListEdit<AdGuardListEntry> = editList(
            writes = writes,
            account = account,
            serverId = serverId,
            list = AdGuardSettingRegistry.filterLists,
            edit = edit,
            read = { settings(account, serverId) },
            write = { body ->
                calls += "write:$serverId:${body.sent()}"
                writeGate?.await()
                if (applies ?: (writeResult is ApiResult.Success)) servers.getValue(serverId).lists = body.sentEntries()
                writeResult
            },
        )
    }

    private fun JsonObject.sentEntries(): List<AdGuardListEntry> =
        getAsJsonObject("filter_lists_settings").getAsJsonArray("filter_list").map {
            val entry = it.asJsonObject
            AdGuardListEntry(entry["filter_id"].asString, entry["enabled"].asBoolean)
        }

    private fun JsonObject.sent(): String = sentEntries().joinToString(",") { "${it.id}=${it.enabled}" }

    private val calls = FakeCalls()

    private val ownCalls = object : AdGuardCustomListCalls {
        override suspend fun preview(account: AccountId, source: AdGuardListSource) = ApiResult.Success(AdGuardListPreview("||ads.example^"), 200)
        override suspend fun add(account: AccountId, name: String, description: String, source: AdGuardListSource): ApiResult<Unit> = ApiResult.Success(Unit, 200)
        override suspend fun change(account: AccountId, id: String, name: String?, description: String?): ApiResult<Unit> = ApiResult.Success(Unit, 200)
        override suspend fun remove(account: AccountId, id: String): ApiResult<Unit> = ApiResult.Success(Unit, 200)
        override suspend fun update(account: AccountId): ApiResult<Unit> = ApiResult.Success(Unit, 200)
    }

    private val usageCalls = object : AdGuardRulesUsageCalls {
        override suspend fun usage(account: AccountId) = ApiResult.Success(AdGuardRulesUsage(AdGuardUsage(5, 100), 1), 200)
    }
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

    private suspend fun opened(accounts: AccountRepository? = null): AdGuardBlocklistsViewModel =
        AdGuardBlocklistsViewModel(accounts ?: accounts(), calls, ownCalls, usageCalls, writes).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun writeCalls() = calls.calls.filter { it.startsWith("write") || it.startsWith("master") }

    // --- opening ---

    @Test
    fun `without a chosen server nothing is asked`() = runTest(dispatcher) {
        val vm = opened(accounts(server = null))

        assertTrue(calls.calls.isEmpty())
        assertFalse(vm.state.value.loaded)
    }

    @Test
    fun `opening reads the settings and the catalog once, and writes nothing`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(listOf("catalog", "settings:s1"), calls.calls.sorted())
        assertTrue(vm.state.value.loaded)
        assertEquals(true, vm.state.value.masterEnabled)
        assertEquals(listOf(AddedBlocklist("dns", dns, true)), vm.state.value.added)
        assertEquals(AdGuardBlocklistsSummary(1, 207_344), vm.state.value.summary)
        assertTrue(writeCalls().isEmpty())
    }

    @Test
    fun `a failed catalog read shows an error, not a page without names`() = runTest(dispatcher) {
        calls.catalogResult = ApiResult.NetworkFailure(IOException("offline"))

        val vm = opened()

        assertFalse(vm.state.value.loaded)
        assertEquals(AdGuardLoadError.Offline, vm.state.value.error)
    }

    @Test
    fun `settings without the list show an error, never an empty list`() = runTest(dispatcher) {
        calls.servers.getValue("s1").lists = null

        val vm = opened()

        assertFalse(vm.state.value.loaded)
        assertEquals(AdGuardLoadError.Unknown, vm.state.value.error)
    }

    @Test
    fun `a server deleted elsewhere shows as gone`() = runTest(dispatcher) {
        calls.servers.remove("s1")

        val vm = opened()

        assertTrue(vm.state.value.gone)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `a refused account shows sign in`() = runTest(dispatcher) {
        calls.settingsResult = { ApiResult.ServerFailure(401, emptyList()) }

        val vm = opened()

        assertEquals(AdGuardLoadError.SignedOut, vm.state.value.error)
    }

    // --- list changes ---

    @Test
    fun `switching a list off sends the complete list and shows the re-read`() = runTest(dispatcher) {
        val vm = opened()
        // Added on the website after the page was shown: the write keeps it, and the re-read shows it.
        calls.servers.getValue("s1").lists = listOf(AdGuardListEntry("dns", true), AdGuardListEntry("popup", true))

        // Held open so the moment between tap and answer can be looked at: the derived state arrives one dispatch
        // later (combine + stateIn, Slice 8.7 Task 1), and that dispatch would otherwise finish the write too.
        calls.writeGate = CompletableDeferred()
        vm.setEnabled("dns", false)
        runCurrent()
        assertEquals(false, vm.state.value.added.single().enabled)
        assertEquals(AdGuardBlocklistWork.Entry("dns"), vm.state.value.saving)
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("write:s1:dns=false,popup=true"), writeCalls())
        assertEquals(listOf(AddedBlocklist("dns", dns, false), AddedBlocklist("popup", popup, true)), vm.state.value.added)
        assertNull(vm.state.value.saving)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `adding appends the list switched on`() = runTest(dispatcher) {
        val vm = opened()

        vm.add("popup")
        advanceUntilIdle()

        assertEquals(listOf("write:s1:dns=true,popup=true"), writeCalls())
        assertEquals(listOf("dns", "popup"), vm.state.value.added.map { it.id })
    }

    @Test
    fun `removing leaves the list out`() = runTest(dispatcher) {
        val vm = opened()

        vm.remove("dns")
        advanceUntilIdle()

        assertEquals(listOf("write:s1:"), writeCalls())
        assertTrue(vm.state.value.added.isEmpty())
    }

    @Test
    fun `a list removed elsewhere meanwhile is not sent back, and the page says so`() = runTest(dispatcher) {
        val vm = opened()
        calls.servers.getValue("s1").lists = emptyList()

        vm.setEnabled("dns", false)
        advanceUntilIdle()

        assertTrue(writeCalls().isEmpty())
        assertTrue(vm.state.value.added.isEmpty())
        assertEquals(AdGuardBlocklistsNotice.ChangedElsewhere, vm.state.value.notice)
    }

    @Test
    fun `a write AdGuard didn't apply goes back with a message`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(500, emptyList())

        vm.setEnabled("dns", false)
        advanceUntilIdle()

        assertEquals(true, vm.state.value.added.single().enabled)
        assertEquals(AdGuardBlocklistsNotice.Failed(AdGuardSettingWriteError.Unknown), vm.state.value.notice)
    }

    @Test
    fun `a write answered 500 that AdGuard applied shows as applied`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.ServerFailure(500, emptyList())
        calls.applies = true

        vm.setEnabled("dns", false)
        advanceUntilIdle()

        assertEquals(false, vm.state.value.added.single().enabled)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `offline before the write goes back and says offline`() = runTest(dispatcher) {
        val vm = opened()
        calls.settingsResult = { ApiResult.NetworkFailure(IOException("offline")) }

        vm.add("popup")
        advanceUntilIdle()

        assertTrue(writeCalls().isEmpty())
        assertEquals(listOf("dns"), vm.state.value.added.map { it.id })
        assertEquals(AdGuardBlocklistsNotice.Failed(AdGuardSettingWriteError.Offline), vm.state.value.notice)
    }

    @Test
    fun `a second change while one is saving is ignored`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeGate = CompletableDeferred()

        vm.setEnabled("dns", false)
        runCurrent()
        vm.add("popup")
        vm.setMaster(false)
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("write:s1:dns=false"), writeCalls())
    }

    // --- the Blocklists switch ---

    @Test
    fun `the Blocklists switch writes and shows the re-read`() = runTest(dispatcher) {
        val vm = opened()

        calls.writeGate = CompletableDeferred()
        vm.setMaster(false)
        runCurrent() // held open as above, to see the switch move before AdGuard answers
        assertEquals(false, vm.state.value.masterEnabled)
        calls.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("master:s1:false"), writeCalls())
        assertEquals(false, vm.state.value.masterEnabled)
        assertNull(vm.state.value.notice)
    }

    @Test
    fun `a Blocklists switch AdGuard refused goes back`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeResult = ApiResult.NetworkFailure(IOException("offline"))

        vm.setMaster(false)
        advanceUntilIdle()

        assertEquals(true, vm.state.value.masterEnabled)
        assertEquals(AdGuardBlocklistsNotice.Failed(AdGuardSettingWriteError.Offline), vm.state.value.notice)
    }

    // --- account and server changes ---

    @Test
    fun `an answer for a server no longer shown is dropped`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = AdGuardBlocklistsViewModel(accounts, calls, ownCalls, usageCalls, writes)
        vm.open()
        accounts.setProfile(AccountId("id-1"), "s2", "Other")
        vm.open()
        advanceUntilIdle()

        assertEquals("Other", vm.state.value.serverName)
        assertTrue(vm.state.value.added.isEmpty())
    }

    // --- the account's own lists ---

    @Test
    fun `an own list the server doesn't have yet is switched on by adding it`() = runTest(dispatcher) {
        calls.catalogResult = ApiResult.Success(catalog + mine, 200)
        val vm = opened()
        calls.servers.getValue("s1").rules = listOf(KEEP_ADGUARD_OPEN)
        assertEquals(listOf(AddedBlocklist("custom_1", mine, enabled = false)), vm.state.value.custom)

        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()

        assertTrue("write:s1:dns=true,custom_1=true" in calls.calls)
        assertEquals(listOf(true), vm.state.value.custom.map { it.enabled })
        assertEquals(2, vm.state.value.summary.enabledLists)

        vm.setCustomEnabled("custom_1", false)
        advanceUntilIdle()
        assertEquals("it stays on the server, off", listOf(AdGuardListEntry("dns", true), AdGuardListEntry("custom_1", false)), calls.servers.getValue("s1").lists)
    }

    @Test
    fun `an own list deleted elsewhere is never shown as on`() = runTest(dispatcher) {
        // AdGuard answers 200 to a list that is gone, and stores nothing (live 2026-12-27).
        calls.catalogResult = ApiResult.Success(catalog + mine, 200)
        calls.applies = false
        calls.servers.getValue("s1").rules = listOf(KEEP_ADGUARD_OPEN)
        val vm = opened()
        calls.catalogResult = ApiResult.Success(catalog, 200)

        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()

        assertEquals(AdGuardBlocklistsNotice.ChangedElsewhere, vm.state.value.notice)
        assertEquals("the catalog was read again", emptyList<AddedBlocklist>(), vm.state.value.custom)
    }

    // --- the question before an own list goes on ---

    private val changes get() = calls.calls.filterNot { it == "catalog" || it.startsWith("settings") }
    private val entry = AdGuardBlocklistWork.Entry("custom_1")

    private suspend fun openedWithOwnList(on: Boolean = false, master: Boolean = true): AdGuardBlocklistsViewModel {
        calls.catalogResult = ApiResult.Success(catalog + mine, 200)
        calls.servers["s1"] = Server(master, listOf(AdGuardListEntry("dns", true), AdGuardListEntry("custom_1", on)))
        return opened()
    }

    @Test
    fun `an own list asks first and offers the rule that keeps AdGuard open`() = runTest(dispatcher) {
        val vm = openedWithOwnList()
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()

        assertEquals(AdGuardOwnListQuestion(entry, AdGuardExceptionOffer.Offered), vm.state.value.asking)
        assertEquals("nothing sent", emptyList<String>(), changes)
        assertEquals("the switch is back", listOf(false), vm.state.value.custom.map { it.enabled })

        vm.confirm(withException = true)
        advanceUntilIdle()
        assertEquals("the rule first", listOf("rules:s1:[$KEEP_ADGUARD_OPEN]", "write:s1:dns=true,custom_1=true"), changes)
        assertEquals(listOf(true), vm.state.value.custom.map { it.enabled })
        assertNull(vm.state.value.saving)

        vm.setCustomEnabled("custom_1", false)
        advanceUntilIdle()
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        assertNull("never again", vm.state.value.asking)
        assertEquals(listOf(true), vm.state.value.custom.map { it.enabled })
    }

    @Test
    fun `without the rule the list goes on alone, and Cancel changes nothing`() = runTest(dispatcher) {
        val vm = openedWithOwnList()
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        vm.dismiss()
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertEquals(emptyList<String>(), changes)

        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        vm.confirm(withException = false)
        advanceUntilIdle()
        assertEquals(listOf("write:s1:dns=true,custom_1=true"), changes)
    }

    @Test
    fun `when the rule can't be added the list stays off and the page says why`() = runTest(dispatcher) {
        val vm = openedWithOwnList()
        calls.rulesResult = ApiResult.ServerFailure(400, listOf(ApiProblem("FIELD_REACHED_LIMIT", "user_rules_settings.rules")))
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        vm.confirm(withException = true)
        advanceUntilIdle()

        assertEquals(listOf("rules:s1:[$KEEP_ADGUARD_OPEN]"), changes)
        assertEquals(listOf(false), vm.state.value.custom.map { it.enabled })
        assertEquals(AdGuardBlocklistsNotice.Failed(AdGuardSettingWriteError.LimitReached), vm.state.value.notice)
        assertNull("usable again", vm.state.value.saving)
    }

    @Test
    fun `the page's switch asks when an own list would wake with it, and only then`() = runTest(dispatcher) {
        val vm = openedWithOwnList(on = true, master = false)
        vm.setMaster(true)
        advanceUntilIdle()
        assertEquals(AdGuardOwnListQuestion(AdGuardBlocklistWork.Master, AdGuardExceptionOffer.Offered), vm.state.value.asking)
        vm.confirm(withException = true)
        advanceUntilIdle()
        assertEquals(listOf("rules:s1:[$KEEP_ADGUARD_OPEN]", "master:s1:true"), changes)

        calls.calls.clear()
        val without = openedWithOwnList(on = false, master = false)
        without.setMaster(true)
        advanceUntilIdle()
        assertEquals(listOf("master:s1:true"), changes)
    }

    @Test
    fun `while the page is off an own list sleeps, so nothing is asked`() = runTest(dispatcher) {
        val vm = openedWithOwnList(master = false)
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertEquals(listOf("write:s1:dns=true,custom_1=true"), changes)
    }

    @Test
    fun `rules that can't be read are asked about, without an offer`() = runTest(dispatcher) {
        val vm = openedWithOwnList()
        calls.gateFails = ApiResult.ServerFailure(500, emptyList())
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        assertEquals(AdGuardOwnListQuestion(entry, AdGuardExceptionOffer.Unknown), vm.state.value.asking)
        vm.dismiss()

        calls.gateFails = ApiResult.NetworkFailure(java.net.UnknownHostException())
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        assertNull("offline the change can't be sent either, and says so", vm.state.value.asking)
    }

    @Test
    fun `a page without own lists doesn't ask about them when a read fails`() = runTest(dispatcher) {
        calls.servers["s1"] = Server(master = false)
        val vm = opened()
        calls.gateFails = ApiResult.ServerFailure(500, emptyList())
        vm.setMaster(true)
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertEquals(listOf("master:s1:true"), changes)
    }

    @Test
    fun `the question goes when another server is shown`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.catalogResult = ApiResult.Success(catalog + mine, 200)
        val vm = opened(accounts)
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        assertTrue(vm.state.value.asking != null)

        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        vm.open()
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        vm.confirm(withException = true)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), changes)
    }

    // --- a list just added ---

    @Test
    fun `a new list is followed until AdGuard has read it`() = runTest(dispatcher) {
        val reading = mine.copy(customState = AdGuardCustomListState.Checking, rulesCount = null)
        calls.catalogResult = ApiResult.Success(catalog + reading, 200)
        val vm = opened()
        assertTrue(vm.state.value.checking)
        calls.calls.clear()

        val following = launch { vm.followNewLists() }
        advanceTimeBy(2_000)
        assertEquals(listOf("catalog"), calls.calls)
        calls.catalogResult = ApiResult.Success(catalog + mine, 200)
        advanceUntilIdle()
        assertEquals("one more, then it stops", listOf("catalog", "catalog"), calls.calls)
        assertFalse(vm.state.value.checking)
        assertTrue(following.isCompleted)
    }

    @Test
    fun `it doesn't ask for ever`() = runTest(dispatcher) {
        calls.catalogResult = ApiResult.Success(catalog + mine.copy(customState = AdGuardCustomListState.Checking), 200)
        val vm = opened()
        calls.calls.clear()
        vm.followNewLists()
        assertEquals(5, calls.calls.count { it == "catalog" })
    }

    @Test
    fun `the rule limit is shown for the account on screen`() = runTest(dispatcher) {
        assertEquals(AdGuardUsage(5, 100), opened().state.value.usage)
    }

    // --- found by the independent review ---

    @Test
    fun `an exception that is there but switched off is switched on again`() = runTest(dispatcher) {
        val vm = openedWithOwnList()
        calls.servers.getValue("s1").rules = listOf("||ads.example^", "!rule$KEEP_ADGUARD_OPEN")
        vm.setCustomEnabled("custom_1", true)
        advanceUntilIdle()
        vm.confirm(withException = true)
        advanceUntilIdle()

        assertEquals(listOf("||ads.example^", KEEP_ADGUARD_OPEN), calls.servers.getValue("s1").rules)
        assertEquals(listOf(true), vm.state.value.custom.map { it.enabled })
        assertNull(vm.state.value.notice)
    }
}
