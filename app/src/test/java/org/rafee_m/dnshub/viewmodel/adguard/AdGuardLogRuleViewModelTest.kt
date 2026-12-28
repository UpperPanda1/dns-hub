package org.rafee_m.dnshub.viewmodel.adguard

import com.google.gson.JsonObject
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.editList
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardLogEntry
import org.rafee_m.dnshub.domain.adguard.AdGuardLogResult
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRow
import org.rafee_m.dnshub.domain.adguard.AdGuardLogRuleAction
import org.rafee_m.dnshub.domain.adguard.AdGuardLogSource
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInputError
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType

/**
 * Block, unblock, remove, create and undo from a request's details (plan 2026-12-23-adguard-log-rules, Task 2), on a real
 * account store. The fake keeps each server's rules and runs the **real** `editList`, so "fresh read, one change, re-read"
 * is what the app does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardLogRuleViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val writes = AdGuardServerWrites()

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        /** The rules AdGuard stores, by server. A missing server answers 404. */
        val rules = mutableMapOf<String, List<String>?>("s1" to listOf("||a.example^"), "s2" to emptyList())
        var rulesOn = true
        var readFails: ApiResult<Nothing>? = null
        var writeFails: ApiResult<Nothing>? = null

        /** A failed answer although the change was stored, as seen live. */
        var appliesAnyway = false
        var readGate: CompletableDeferred<Unit>? = null
        var writeGate: CompletableDeferred<Unit>? = null
        val log = mutableListOf<String>()

        private fun snapshot(serverId: String) = AdGuardServerSettingsSnapshot(
            userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = rulesOn, rules = rules[serverId]),
            filterLists = lists,
        )
        var lists: AdGuardServerSettingsSnapshot.FilterLists? = null

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            log += "read ${account.value} $serverId"
            val answer = readFails
                ?: if (serverId in rules) ApiResult.Success(snapshot(serverId), 200) else ApiResult.ServerFailure(404, emptyList())
            readGate?.await()
            return answer
        }

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
            log += "switch ${account.value} $serverId $value"
            writeFails?.let { return it }
            rulesOn = value
            return ApiResult.Success(Unit, 200)
        }

        private suspend fun store(account: AccountId, serverId: String, body: JsonObject): ApiResult<Unit> {
            log += "write ${account.value} $serverId"
            writeGate?.await()
            val sent = body.getAsJsonObject("user_rules_settings").getAsJsonArray("rules").map { it.asString }
            if (writeFails == null || appliesAnyway) rules[serverId] = sent
            return writeFails ?: ApiResult.Success(Unit, 200)
        }

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
            error("not used here")

        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> = editList(
            writes, account, serverId, list, edit,
            read = { read(account, serverId) },
            write = { store(account, serverId, it) },
        )
    }

    private val calls = FakeCalls()
    private val offline: ApiResult<Nothing> = ApiResult.NetworkFailure(IOException("offline"))

    private suspend fun accounts(): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        add("me@example.com")
        setProfile(requireNotNull(active.value).id, "s1", "Main")
    }

    private suspend fun AccountRepository.add(email: String) = saveSignIn(
        DnsService.ADGUARD, email, AccountCredential.AdGuard(AdGuardCredential.ApiKey("key-$email")), activate = true, target = null,
    )

    private fun row(
        domain: String = "www.shop.example",
        server: String? = "s1",
        result: AdGuardLogResult = AdGuardLogResult.Processed,
        source: AdGuardLogSource? = null,
    ) = AdGuardLogRow(domain, listOf(AdGuardLogEntry(1, domain, result, source, serverId = server)))

    private fun viewModel(accounts: AccountRepository) =
        AdGuardLogRuleViewModel(accounts, calls, writes, isPublicSuffix = { it == "example" }, ioDispatcher = dispatcher)

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    private suspend fun opened(row: AdGuardLogRow = row(), accounts: AccountRepository? = null): AdGuardLogRuleViewModel =
        viewModel(accounts ?: accounts()).also {
            settle()
            it.open(row)
            settle()
        }

    private val AdGuardLogRuleViewModel.now get() = state.value

    // --- opening ---

    @Test
    fun `opening reads the row's server once and writes nothing`() = runTest(dispatcher) {
        val vm = opened(row(server = "s2"))

        assertEquals(listOf("read id-1 s2"), calls.log)
        assertEquals(AdGuardLogRuleAction.Block, vm.now.options?.action)
        assertFalse(vm.now.loading)
        assertEquals(listOf("www.shop.example", "shop.example"), vm.now.levels)
    }

    @Test
    fun `a request without a server asks and offers nothing`() = runTest(dispatcher) {
        val vm = opened(row(server = null))
        assertTrue(calls.log.isEmpty())
        assertNotNull(vm.now.row)
        assertNull(vm.now.options)
        vm.act()
        settle()
        assertTrue(calls.log.isEmpty())
    }

    @Test
    fun `offline says so and Retry reads again`() = runTest(dispatcher) {
        calls.readFails = offline
        val vm = opened()
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
        assertNull(vm.now.options)

        calls.readFails = null
        vm.retry()
        settle()
        assertNull(vm.now.error)
        assertNotNull(vm.now.options)
    }

    @Test
    fun `a deleted server and rules the read lacks offer nothing`() = runTest(dispatcher) {
        val gone = opened(row(server = "s9"))
        assertEquals(AdGuardLoadError.Unknown, gone.now.error)

        calls.rules["s1"] = null
        val unknown = opened()
        assertEquals(AdGuardLoadError.Unknown, unknown.now.error)
        assertNull(unknown.now.options)
    }

    @Test
    fun `an answer for details that were closed is dropped`() = runTest(dispatcher) {
        calls.readGate = CompletableDeferred()
        val vm = opened()
        assertTrue(vm.now.loading)
        vm.close()
        calls.readGate?.complete(Unit)
        settle()
        assertEquals(AdGuardLogRuleUiState(), vm.now)
    }

    @Test
    fun `an answer for the row opened before is dropped`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        calls.readGate = gate
        val vm = opened(row("first.example"))
        calls.readGate = null
        calls.rules["s2"] = listOf("||second.example^")
        vm.open(row("second.example", server = "s2"))
        settle()
        gate.complete(Unit)
        settle()
        assertEquals("||second.example^", vm.now.options?.own?.stored)
    }

    @Test
    fun `neither rules nor sites are in the state's toString`() = runTest(dispatcher) {
        calls.rules["s1"] = listOf("||shop.example^")
        val text = opened().now.toString()
        assertFalse(text, "shop" in text)
    }

    // --- changing ---

    @Test
    fun `blocking writes the rule to the row's server, closes the details and says so`() = runTest(dispatcher) {
        val vm = opened(row(server = "s2"))
        vm.act()
        assertTrue(vm.now.saving)
        settle()

        assertEquals(listOf("||www.shop.example^"), calls.rules["s2"])
        assertEquals(listOf("||a.example^"), calls.rules["s1"])
        assertNull(vm.now.row)
        assertFalse(vm.now.saving)
        assertEquals(AdGuardLogRuleMessage.Done(AdGuardLogRuleDone.Blocked, canUndo = true), vm.now.message)
    }

    @Test
    fun `unblocking under a parent rule adds an exception, Remove rule removes the parent`() = runTest(dispatcher) {
        calls.rules["s1"] = listOf("||shop.example^", "||b^")
        val vm = opened(row(result = AdGuardLogResult.Blocked))
        vm.act()
        settle()
        assertEquals(listOf("@@||www.shop.example^", "||shop.example^", "||b^"), calls.rules["s1"])
        assertEquals(AdGuardLogRuleDone.Unblocked, (vm.now.message as AdGuardLogRuleMessage.Done).what)

        vm.open(row())
        settle()
        assertEquals("@@||www.shop.example^", vm.now.options?.own?.stored)
        vm.removeRule()
        settle()
        assertEquals(listOf("||shop.example^", "||b^"), calls.rules["s1"])
        assertEquals(AdGuardLogRuleDone.Removed, (vm.now.message as AdGuardLogRuleMessage.Done).what)
    }

    @Test
    fun `a rule added on the website meanwhile survives`() = runTest(dispatcher) {
        val vm = opened()
        calls.rules["s1"] = listOf("||web.example^", "||a.example^")
        vm.act()
        settle()
        assertEquals(listOf("||www.shop.example^", "||web.example^", "||a.example^"), calls.rules["s1"])
    }

    @Test
    fun `two quick taps write once`() = runTest(dispatcher) {
        val vm = opened()
        vm.act()
        vm.act()
        vm.removeRule()
        assertEquals(AdGuardRuleSubmit.Busy, vm.create(AdGuardRuleType.BlockDomain, "x.example"))
        settle()
        assertEquals(1, calls.log.count { it.startsWith("write") })
    }

    @Test
    fun `a change that isn't needed any more keeps the details open and shows how it is now`() = runTest(dispatcher) {
        val vm = opened()
        calls.rules["s1"] = listOf("||shop.example^")
        vm.act()
        settle()
        assertNotNull(vm.now.row)
        assertEquals(AdGuardLogRuleProblem.AlreadyThere, vm.now.problem)
        assertEquals("||shop.example^", vm.now.options?.own?.stored)
        assertNull(vm.now.message)
        assertTrue(calls.log.none { it.startsWith("write") })
    }

    @Test
    fun `blocking is refused when an unblocking rule appeared meanwhile`() = runTest(dispatcher) {
        val vm = opened()
        calls.rules["s1"] = listOf("@@||shop.example^")
        vm.act()
        settle()
        assertEquals(AdGuardLogRuleProblem.Failed(AdGuardSettingWriteError.ChangedElsewhere), vm.now.problem)
        assertEquals("@@||shop.example^", vm.now.options?.own?.stored)
    }

    @Test
    fun `the rule limit keeps the details open and says why`() = runTest(dispatcher) {
        calls.writeFails = ApiResult.ServerFailure(400, listOf(ApiProblem("FIELD_REACHED_LIMIT", field = "user_rules_settings.rules")))
        val vm = opened()
        vm.act()
        settle()
        assertNotNull(vm.now.row)
        assertFalse(vm.now.saving)
        assertEquals(AdGuardLogRuleProblem.Failed(AdGuardSettingWriteError.LimitReached), vm.now.problem)
        assertEquals(AdGuardLogRuleAction.Block, vm.now.options?.action)
    }

    @Test
    fun `offline while saving says so`() = runTest(dispatcher) {
        val vm = opened()
        calls.readFails = offline
        vm.act()
        settle()
        assertEquals(AdGuardLogRuleProblem.Failed(AdGuardSettingWriteError.Offline), vm.now.problem)
        assertNotNull(vm.now.options)
    }

    @Test
    fun `a write that failed but was stored counts as done`() = runTest(dispatcher) {
        calls.writeFails = ApiResult.ServerFailure(500, emptyList())
        calls.appliesAnyway = true
        val vm = opened()
        vm.act()
        settle()
        assertEquals(AdGuardLogRuleMessage.Done(AdGuardLogRuleDone.Blocked, canUndo = true), vm.now.message)
    }

    @Test
    fun `closing while saving never stops the write, and its end is told`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeGate = CompletableDeferred()
        vm.act()
        settle()
        vm.close()
        assertNull(vm.now.row)
        calls.writeGate?.complete(Unit)
        settle()
        assertEquals(listOf("||www.shop.example^", "||a.example^"), calls.rules["s1"])
        assertEquals(AdGuardLogRuleMessage.Done(AdGuardLogRuleDone.Blocked, canUndo = true), vm.now.message)
    }

    @Test
    fun `a failure after closing is told too`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeGate = CompletableDeferred()
        calls.writeFails = ApiResult.ServerFailure(500, emptyList())
        vm.act()
        settle()
        vm.close()
        calls.writeGate?.complete(Unit)
        settle()
        assertEquals(AdGuardLogRuleMessage.Failed(AdGuardSettingWriteError.Unknown), vm.now.message)
    }

    @Test
    fun `another row opened while saving stays open and is read again afterwards`() = runTest(dispatcher) {
        val vm = opened()
        val gate = CompletableDeferred<Unit>()
        calls.writeGate = gate
        vm.act()
        settle()
        vm.close()
        vm.open(row("img.shop.example"))
        settle()
        assertTrue(vm.now.saving)
        calls.log.clear()
        gate.complete(Unit)
        settle()
        assertEquals("img.shop.example", vm.now.row?.key)
        assertFalse(vm.now.saving)
        assertEquals(AdGuardLogRuleMessage.Done(AdGuardLogRuleDone.Blocked, canUndo = true), vm.now.message)
        assertEquals(2, calls.log.count { it.startsWith("read") })
    }

    // --- create rule ---

    @Test
    fun `a created rule is checked against the row's server`() = runTest(dispatcher) {
        calls.rules["s2"] = listOf("||there.example^")
        val vm = opened(row(server = "s2"))
        assertEquals(AdGuardRuleSubmit.Invalid(AdGuardRuleInputError.Duplicate), vm.create(AdGuardRuleType.BlockDomain, "there.example"))
        assertEquals(AdGuardRuleSubmit.Sent, vm.create(AdGuardRuleType.Custom, "/ads/"))
        settle()
        assertEquals(listOf("/ads/", "||there.example^"), calls.rules["s2"])
        assertEquals(AdGuardLogRuleDone.CustomAdded, (vm.now.message as AdGuardLogRuleMessage.Done).what)
    }

    @Test
    fun `the dialog's hint names an unblocking rule only while user rules are on`() = runTest(dispatcher) {
        calls.rules["s1"] = listOf("@@||shop.example^")
        val vm = opened()
        assertEquals("@@||shop.example^", vm.winningRule(AdGuardRuleType.BlockDomain, "www.shop.example"))
        calls.rulesOn = false
        vm.retry()
        settle()
        assertNull(vm.winningRule(AdGuardRuleType.BlockDomain, "www.shop.example"))
    }

    // --- user rules off ---

    @Test
    fun `Enable switches user rules on and the details follow`() = runTest(dispatcher) {
        calls.rulesOn = false
        calls.rules["s1"] = listOf("||shop.example^")
        val vm = opened()
        assertEquals(false, vm.now.rulesOn)
        assertNull(vm.now.options?.own)

        vm.enableRules()
        settle()
        assertEquals(true, vm.now.rulesOn)
        assertEquals("||shop.example^", vm.now.options?.own?.stored)
        assertNotNull(vm.now.row)
        assertEquals(listOf("read id-1 s1", "switch id-1 s1 true", "read id-1 s1"), calls.log)
    }

    @Test
    fun `Enable that fails says so`() = runTest(dispatcher) {
        calls.rulesOn = false
        val vm = opened()
        calls.writeFails = ApiResult.ServerFailure(500, emptyList())
        vm.enableRules()
        settle()
        assertEquals(false, vm.now.rulesOn)
        assertEquals(AdGuardLogRuleProblem.Failed(AdGuardSettingWriteError.Unknown), vm.now.problem)
        assertFalse(vm.now.saving)
    }

    @Test
    fun `Enable that fails after closing offers no undo of an older change`() = runTest(dispatcher) {
        val vm = opened()
        vm.act()
        settle()
        vm.consumeMessage(requireNotNull(vm.now.message))
        calls.rulesOn = false
        vm.open(row("other.example"))
        settle()
        calls.writeFails = ApiResult.ServerFailure(500, emptyList())
        vm.enableRules()
        vm.close()
        settle()
        assertEquals(AdGuardLogRuleMessage.Failed(AdGuardSettingWriteError.Unknown, canUndo = false), vm.now.message)
    }

    @Test
    fun `the state says which change runs, so the right button shows it`() = runTest(dispatcher) {
        calls.rules["s1"] = listOf("||shop.example^")
        val vm = opened()
        assertNull(vm.now.running)
        vm.removeRule()
        assertEquals(AdGuardLogRuleRunning.Remove, vm.now.running)
        settle()
        vm.open(row())
        settle()
        vm.act()
        assertEquals(AdGuardLogRuleRunning.Act, vm.now.running)
        settle()
        vm.undo()
        assertEquals(AdGuardLogRuleRunning.Other, vm.now.running)
        settle()
        assertNull(vm.now.running)
    }

    // --- undo ---

    @Test
    fun `undo takes back only this change`() = runTest(dispatcher) {
        val vm = opened()
        vm.act()
        settle()
        calls.rules["s1"] = listOf("||web.example^") + calls.rules["s1"].orEmpty()
        vm.consumeMessage(requireNotNull(vm.now.message))
        assertNull(vm.now.message)
        vm.undo()
        settle()
        assertEquals(listOf("||web.example^", "||a.example^"), calls.rules["s1"])
        assertEquals(AdGuardLogRuleMessage.Done(AdGuardLogRuleDone.Undone, canUndo = false), vm.now.message)

        calls.log.clear()
        vm.undo()
        settle()
        assertTrue("undone once", calls.log.isEmpty())
    }

    @Test
    fun `undo of what was taken back elsewhere already still says it is undone`() = runTest(dispatcher) {
        val vm = opened()
        vm.act()
        settle()
        calls.rules["s1"] = listOf("||a.example^")
        vm.undo()
        settle()
        assertEquals(AdGuardLogRuleMessage.Done(AdGuardLogRuleDone.Undone, canUndo = false), vm.now.message)
    }

    @Test
    fun `undo that fails is told and can be tried again`() = runTest(dispatcher) {
        val vm = opened()
        vm.act()
        settle()
        calls.readFails = offline
        vm.undo()
        settle()
        assertEquals(AdGuardLogRuleMessage.Failed(AdGuardSettingWriteError.Offline, canUndo = true), vm.now.message)
        calls.readFails = null
        vm.undo()
        settle()
        assertEquals(listOf("||a.example^"), calls.rules["s1"])
    }

    @Test
    fun `undo goes to the server the change was made on`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(row(server = "s2"), accounts)
        vm.act()
        settle()
        vm.open(row("other.example", server = "s1"))
        settle()
        vm.close()
        vm.undo()
        settle()
        assertEquals(emptyList<String>(), calls.rules["s2"])
        assertEquals(listOf("||a.example^"), calls.rules["s1"])
    }

    // --- several accounts ---

    @Test
    fun `another account closes the details and drops a late answer`() = runTest(dispatcher) {
        val accounts = accounts()
        calls.readGate = CompletableDeferred()
        val vm = opened(accounts = accounts)
        accounts.add("other@example.com")
        settle()
        assertNull(vm.now.row)
        calls.readGate?.complete(Unit)
        settle()
        assertEquals(AdGuardLogRuleUiState(), vm.now)
    }

    @Test
    fun `a write ends for the account it began with and is not told to the next one`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts = accounts)
        calls.writeGate = CompletableDeferred()
        vm.act()
        settle()
        accounts.add("other@example.com")
        settle()
        calls.writeGate?.complete(Unit)
        settle()
        assertEquals(listOf("||www.shop.example^", "||a.example^"), calls.rules["s1"])
        assertTrue(calls.log.all { "id-1" in it })
        assertEquals(AdGuardLogRuleUiState(), vm.now)
        vm.undo()
        settle()
        assertEquals(listOf("||www.shop.example^", "||a.example^"), calls.rules["s1"])
    }

    @Test
    fun `undo is gone once another account is in use`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = opened(accounts = accounts)
        vm.act()
        settle()
        accounts.add("other@example.com")
        settle()
        assertNull(vm.now.message)
        calls.log.clear()
        vm.undo()
        settle()
        assertTrue(calls.log.isEmpty())
    }

    // --- AdGuard's own API (plan 2026-12-24-adguard-access, Task 5) ---

    @Test
    fun `an undo that brings back a rule blocking AdGuard's API is noticed`() = runTest(dispatcher) {
        calls.rules["s1"] = listOf("||api.adguard-dns.io^")
        val vm = opened(row(domain = "api.adguard-dns.io"))
        vm.removeRule()
        settle()
        assertEquals(emptyList<String>(), calls.rules["s1"])
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.undoRisk())

        vm.open(row())
        settle()
        vm.act()
        settle()
        assertNull(vm.undoRisk())
    }

    @Test
    fun `blocking the app's own way to AdGuard is noticed, blocking anything else isn't`() = runTest(dispatcher) {
        val vm = opened(row(domain = "api.adguard-dns.io"))
        assertEquals(AdGuardLogRuleAction.Block, vm.now.options?.action)
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardLogRuleChange.Act))
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardLogRuleChange.Create(AdGuardRuleType.BlockDomain, "adguard-dns.io")))
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardLogRuleChange.Create(AdGuardRuleType.Custom, "||adguard-dns.io^")))
        assertNull(vm.risk(AdGuardLogRuleChange.Create(AdGuardRuleType.UnblockDomain, "adguard-dns.io")))
        assertNull(vm.risk(AdGuardLogRuleChange.Create(AdGuardRuleType.BlockDomain, "not a domain")))

        vm.open(row())
        settle()
        assertNull(vm.risk(AdGuardLogRuleChange.Act))
        assertTrue(calls.log.none { it.startsWith("write") })
    }

    @Test
    fun `removing the exception that keeps AdGuard's API reachable is noticed, and switching user rules on`() = runTest(dispatcher) {
        calls.rules["s1"] = listOf("@@||api.adguard-dns.io^", "||adguard-dns.io^")
        val vm = opened(row(domain = "api.adguard-dns.io", result = AdGuardLogResult.Unblocked, source = AdGuardLogSource.UserRule))
        assertEquals("@@||api.adguard-dns.io^", vm.now.options?.own?.stored)
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardLogRuleChange.Remove))

        calls.rules["s1"] = listOf("||adguard-dns.io^")
        calls.rulesOn = false
        vm.retry()
        settle()
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(AdGuardLogRuleChange.Enable))
    }

    @Test
    fun `with no details open nothing is noticed`() = runTest(dispatcher) {
        val vm = viewModel(accounts())
        settle()
        for (change in listOf(AdGuardLogRuleChange.Act, AdGuardLogRuleChange.Remove, AdGuardLogRuleChange.Enable)) assertNull(vm.risk(change))
    }

    @Test
    fun `the exception for AdGuard is asked about when it is removed, and when Undo takes it back`() = runTest(dispatcher) {
        val vm = opened(row(domain = "api.adguard-dns.io"))
        assertEquals(AdGuardRuleSubmit.Sent, vm.create(AdGuardRuleType.UnblockDomain, "adguard-dns.io"))
        settle()
        assertEquals("@@||adguard-dns.io^", calls.rules["s1"]?.first())
        assertEquals(AdGuardAccessRisk.ExceptionGoes, vm.undoRisk())

        vm.open(row(domain = "api.adguard-dns.io", result = AdGuardLogResult.Unblocked, source = AdGuardLogSource.UserRule))
        settle()
        assertEquals(AdGuardAccessRisk.ExceptionGoes, vm.risk(AdGuardLogRuleChange.Remove))
    }

    @Test
    fun `the blocklists that are on are known for a report`() = runTest(dispatcher) {
        val lists = AdGuardServerSettingsSnapshot.FilterLists(true, listOf(AdGuardListEntry("dns", true), AdGuardListEntry("popup", false)))
        calls.lists = lists
        val vm = opened(row())
        assertEquals(listOf("dns"), vm.now.activeLists)

        calls.lists = lists.copy(enabled = false)
        vm.retry()
        settle()
        assertEquals("the page is off", emptyList<String>(), vm.now.activeLists)
    }
}
