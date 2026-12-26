package org.rafee_m.dnshub.viewmodel.adguard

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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInput
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleInputError
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleKind
import org.rafee_m.dnshub.domain.adguard.AdGuardRuleType

/**
 * The User rules page (plan 2026-12-18-adguard-user-rules, Task 4) on a real account store, a real
 * [AdGuardServerSettingsPage] and fake AdGuard calls whose list edits apply the page's change to the fake's own
 * ("fresh") list, as `editServerList` does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardUserRulesViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        /** What AdGuard stores for server s1. `null` = the read lacks the list. */
        var rules: List<String>? = listOf("||ads.example^", "! my note", "!rule@@||ok.example^")
        var enabled = true
        var writeFails: ApiResult.ServerFailure? = null
        var rereadFails = false
        val sent = mutableListOf<List<String>>()
        val switchWrites = mutableListOf<Pair<AdGuardBooleanSetting, Boolean>>()

        fun snapshot() = AdGuardServerSettingsSnapshot(
            userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = enabled, rules = rules),
        )

        override suspend fun read(account: AccountId, serverId: String) = ApiResult.Success(snapshot(), 200)

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
            switchWrites += setting to value
            if (setting == AdGuardSettingRegistry.userRulesEnabled) enabled = value
            return ApiResult.Success(Unit, 200)
        }

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
            error("not used here")

        @Suppress("UNCHECKED_CAST")
        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> {
            val fresh = rules ?: return AdGuardListEdit.ListUnknown
            val after = edit(fresh as List<E>) ?: return AdGuardListEdit.Refused(fresh as List<E>)
            if (after == fresh) return AdGuardListEdit.Unchanged(fresh as List<E>)
            sent += after as List<String>
            val failure = writeFails
            if (failure == null) rules = after
            val reread = if (rereadFails) ApiResult.NetworkFailure(IOException("cut off")) else ApiResult.Success(snapshot(), 200)
            return AdGuardListEdit.Written(failure ?: ApiResult.Success(Unit, 200), reread, failure == null)
        }
    }

    private inner class FakeUsage : AdGuardRulesUsageCalls {
        var used = 2L
        var servers: Long? = 1
        var reads = 0
        var fails = false
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun usage(account: AccountId): ApiResult<AdGuardRulesUsage> {
            reads++
            gate?.await()
            if (fails) return ApiResult.ServerFailure(500, emptyList())
            return ApiResult.Success(AdGuardRulesUsage(AdGuardUsage(used, 100), servers), 200)
        }
    }

    private val calls = FakeCalls()
    private val usage = FakeUsage()

    private suspend fun accounts(): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(
            DnsService.ADGUARD,
            "me@example.com",
            AccountCredential.AdGuard(AdGuardCredential.ApiKey("key")),
            activate = true,
            target = null,
        )
        setProfile(AccountId("id-1"), "s1", "Default")
    }

    private suspend fun opened(): AdGuardUserRulesViewModel =
        AdGuardUserRulesViewModel(accounts(), calls, usage, AdGuardServerWrites()).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun AdGuardUserRulesViewModel.stored() = state.value.rows?.map { it.stored }

    @Test
    fun `rows come from the stored rules, in their order, read as the website does`() = runTest(dispatcher) {
        val vm = opened()

        val rows = requireNotNull(vm.state.value.rows)
        assertEquals(listOf("||ads.example^", "! my note", "!rule@@||ok.example^"), rows.map { it.stored })
        assertEquals(listOf(AdGuardRuleKind.Blocked, AdGuardRuleKind.Comment, AdGuardRuleKind.Unblocked), rows.map { it.kind })
        assertFalse(rows[2].on)
        assertEquals(true, vm.state.value.page.values[AdGuardSettingRegistry.userRulesEnabled.id])
    }

    @Test
    fun `rules the read lacks are unknown, never an empty list`() = runTest(dispatcher) {
        calls.rules = null

        val vm = opened()

        assertTrue(vm.state.value.page.loaded)
        assertNull(vm.state.value.rows)
        assertEquals(AdGuardRuleSubmit.Busy, vm.add(AdGuardRuleType.BlockDomain, "x.example"))
    }

    @Test
    fun `adding sends the new rule first and shows the re-read`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardRuleSubmit.Sent, vm.add(AdGuardRuleType.BlockDomain, " new.example "))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("||new.example^", "||ads.example^", "! my note", "!rule@@||ok.example^"), vm.stored())
    }

    @Test
    fun `a rule added on the website meanwhile survives an add`() = runTest(dispatcher) {
        val vm = opened()
        calls.rules = listOf("||web.example^") + requireNotNull(calls.rules)

        vm.add(AdGuardRuleType.Comment, "mine")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("!mine", "||web.example^", "||ads.example^", "! my note", "!rule@@||ok.example^"), calls.sent.single())
    }

    @Test
    fun `invalid input is refused before anything is sent`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardRuleSubmit.Invalid(AdGuardRuleInputError.NotDomainOrIp), vm.add(AdGuardRuleType.BlockDomain, "not a domain"))
        assertEquals(AdGuardRuleSubmit.Invalid(AdGuardRuleInputError.Duplicate), vm.add(AdGuardRuleType.UnblockDomain, "ok.example"))
        assertEquals(AdGuardRuleSubmit.Invalid(AdGuardRuleInputError.Empty), vm.add(AdGuardRuleType.Custom, " "))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `the counter is read on open and again after each change`() = runTest(dispatcher) {
        val vm = opened()
        assertEquals(AdGuardRulesUsage(AdGuardUsage(2, 100), 1), vm.state.value.usage)

        usage.used = 3
        vm.add(AdGuardRuleType.BlockDomain, "new.example")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(2, usage.reads)
        assertEquals(3L, vm.state.value.usage?.rules?.used)
    }

    @Test
    fun `a counter that can't be read is hidden and never blocks the page`() = runTest(dispatcher) {
        usage.fails = true

        val vm = opened()

        assertNull(vm.state.value.usage)
        assertTrue(vm.state.value.page.loaded)
    }

    @Test
    fun `the limit answer says so and the counter is read again`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeFails = ApiResult.ServerFailure(
            400,
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REACHED_LIMIT", "user_rules_settings.rules")),
        )
        usage.used = 100

        vm.setOn("!rule@@||ok.example^", on = true)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.LimitReached), vm.state.value.page.notice)
        assertEquals("!rule@@||ok.example^", vm.stored()?.last())
        assertEquals(100L, vm.state.value.usage?.rules?.used)
    }

    @Test
    fun `a limit reached by switching a rule off is the one for comments`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeFails = ApiResult.ServerFailure(
            400,
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REACHED_LIMIT", "user_rules_settings.rules")),
        )

        vm.setOn("||ads.example^", on = false)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.CommentLimitReached), vm.state.value.page.notice)
    }

    @Test
    fun `which limit was reached follows from what counts`() {
        val rules = listOf("||a^", "||b^")
        assertEquals(AdGuardSettingWriteError.LimitReached, userRulesLimitError(rules, rules + "||c^"))
        assertEquals("# counts as a rule", AdGuardSettingWriteError.LimitReached, userRulesLimitError(rules, rules + "# note"))
        assertEquals(AdGuardSettingWriteError.CommentLimitReached, userRulesLimitError(rules, rules + "! note"))
        assertEquals(AdGuardSettingWriteError.CommentLimitReached, userRulesLimitError(rules, listOf("||a^", "!rule||b^")))
        // An import of rules and many comments: the rules would have fitted.
        assertEquals(AdGuardSettingWriteError.CommentLimitReached, userRulesLimitError(rules, rules + "||c^" + "! note", free = 3))
        assertEquals(AdGuardSettingWriteError.LimitReached, userRulesLimitError(rules, rules + "||c^" + "! note", free = 2))
    }

    @Test
    fun `switching a rule off and on writes the website's mark`() = runTest(dispatcher) {
        val vm = opened()

        vm.setOn("||ads.example^", on = false)
        dispatcher.scheduler.advanceUntilIdle()
        vm.setOn("!rule@@||ok.example^", on = true)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("!rule||ads.example^", "! my note", "@@||ok.example^"), vm.stored())
    }

    @Test
    fun `a rule deleted on the website refuses the edit and reads again`() = runTest(dispatcher) {
        val vm = opened()
        calls.rules = listOf("! my note")

        vm.delete("||ads.example^")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.ChangedElsewhere), vm.state.value.page.notice)
        assertEquals(listOf("! my note"), vm.stored())
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `editing replaces the rule in place, and an off rule stays off`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardRuleSubmit.Sent, vm.edit("!rule@@||ok.example^", AdGuardRuleType.UnblockDomain, "fine.example"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("||ads.example^", "! my note", "!rule@@||fine.example^"), vm.stored())
    }

    @Test
    fun `an edit that changes nothing sends nothing`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardRuleSubmit.Sent, vm.edit("! my note", AdGuardRuleType.Comment, "my note"))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `one change at a time`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardRuleSubmit.Sent, vm.add(AdGuardRuleType.BlockDomain, "a.example"))
        assertEquals(AdGuardRuleSubmit.Busy, vm.add(AdGuardRuleType.BlockDomain, "b.example"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, calls.sent.size)
    }

    @Test
    fun `the page switch writes only the rules' enabled setting`() = runTest(dispatcher) {
        val vm = opened()

        vm.setEnabled(false)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(AdGuardSettingRegistry.userRulesEnabled to false), calls.switchWrites)
        assertEquals(false, vm.state.value.page.values[AdGuardSettingRegistry.userRulesEnabled.id])
        assertTrue(calls.sent.isEmpty())
    }

    // --- added after the independent review (2026-12-18) ---

    @Test
    fun `deleting removes exactly that rule`() = runTest(dispatcher) {
        val vm = opened()

        assertTrue(vm.delete("! my note"))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("||ads.example^", "!rule@@||ok.example^"), calls.sent.single())
        assertEquals(listOf("||ads.example^", "!rule@@||ok.example^"), vm.stored())
    }

    @Test
    fun `the dialog's check uses the rules the page shows`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(
            AdGuardRuleInput.Invalid(AdGuardRuleInputError.Duplicate),
            vm.check(AdGuardRuleType.BlockDomain, "ads.example"),
        )
        assertTrue(vm.check(AdGuardRuleType.BlockDomain, "ads.example", replacing = "||ads.example^") is
            AdGuardRuleInput.Valid)
    }

    @Test
    fun `an off rule edited into another type stays off`() = runTest(dispatcher) {
        val vm = opened()

        vm.edit("!rule@@||ok.example^", AdGuardRuleType.BlockDomain, "ok.example")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("!rule||ok.example^", vm.stored()?.last())
    }

    @Test
    fun `another account's counter is never shown, even before its own arrives`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = AdGuardUserRulesViewModel(accounts, calls, usage, AdGuardServerWrites())
        vm.open()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(2L, vm.state.value.usage?.rules?.used)

        accounts.saveSignIn(
            DnsService.ADGUARD,
            "other@example.com",
            AccountCredential.AdGuard(AdGuardCredential.ApiKey("key-2")),
            activate = true,
            target = null,
        )
        usage.gate = CompletableDeferred()
        vm.open()
        dispatcher.scheduler.advanceUntilIdle()

        assertNull(vm.state.value.usage)
        usage.gate?.complete(Unit)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(2L, vm.state.value.usage?.rules?.used)
    }

    @Test
    fun `a change that blocks AdGuard's own API is noticed, whichever control makes it`() = runTest(dispatcher) {
        calls.rules = listOf("@@||api.adguard-dns.io^", "!rule||adguard-dns.io^\$important", "||io^", "||ads.example^")
        val vm = opened()

        assertTrue(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.Custom, "||api.adguard-dns.io^\$important")))
        assertTrue(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.Custom, "||api.adguard-dns.io^\$important", replacing = "||ads.example^")))
        // The exception itself is edited into something else.
        assertTrue(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.UnblockDomain, "x.example", replacing = "@@||api.adguard-dns.io^")))
        assertTrue(vm.cutsOff(AdGuardUserRuleChange.SetOn("!rule||adguard-dns.io^\$important", on = true)))
        assertTrue(vm.cutsOff(AdGuardUserRuleChange.SetOn("@@||api.adguard-dns.io^", on = false)))
        assertTrue(vm.cutsOff(AdGuardUserRuleChange.Delete("@@||api.adguard-dns.io^")))

        // The exception still wins, or the rule is about another site, or it goes.
        assertFalse(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.BlockDomain, "adguard-dns.io")))
        assertFalse(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.BlockDomain, "my-adguard-dns.io")))
        assertFalse(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.BlockDomain, "not a domain")))
        assertFalse(vm.cutsOff(AdGuardUserRuleChange.Delete("||io^")))
        assertFalse(vm.cutsOff(AdGuardUserRuleChange.Enable(false)))
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `switching all user rules on is noticed when a stored one blocks AdGuard's API, and nothing while they are off`() = runTest(dispatcher) {
        calls.enabled = false
        calls.rules = listOf("||adguard-dns.io^")
        val vm = opened()

        assertTrue(vm.cutsOff(AdGuardUserRuleChange.Enable(true)))
        assertFalse(vm.cutsOff(AdGuardUserRuleChange.Save(AdGuardRuleType.BlockDomain, "api.adguard-dns.io")))
    }

    @Test
    fun `a saved rule stays on screen when the re-read fails, for example because the rule cut the phone off`() = runTest(dispatcher) {
        val vm = opened()
        calls.rereadFails = true

        vm.add(AdGuardRuleType.BlockDomain, "adguard-dns.io")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("||adguard-dns.io^", vm.stored()?.first())
        assertNull(vm.state.value.page.notice)
        // And it can be deleted again, although AdGuard hasn't been read since.
        calls.rereadFails = false
        assertTrue(vm.delete("||adguard-dns.io^"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("||ads.example^", vm.stored()?.first())
    }
}
