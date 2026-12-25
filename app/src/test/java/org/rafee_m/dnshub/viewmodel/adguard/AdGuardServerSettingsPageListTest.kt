package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * List edits on a settings page (plan 2026-12-18-adguard-user-rules, Task 2): what the page shows and says for each
 * outcome of `editServerList`. The list path itself is tested in `AdGuardServerListEditTest`; here a fake returns
 * each outcome.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerSettingsPageListTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val rules = AdGuardSettingRegistry.userRules

    private fun snapshot(vararg rules: String) = AdGuardServerSettingsSnapshot(
        userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = true, rules = rules.toList()),
    )

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        var stored = mapOf("s1" to snapshot("||a.example^"), "s2" to snapshot("||other.example^"))
        var readResult: ApiResult<AdGuardServerSettingsSnapshot>? = null
        var outcome: AdGuardListEdit<*> = AdGuardListEdit.Unchanged(emptyList<String>())
        var gate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            calls += "read:$serverId"
            readResult?.let { return it }
            return stored[serverId]?.let { ApiResult.Success(it, 200) } ?: ApiResult.ServerFailure(404, emptyList())
        }

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean) =
            error("not used here")

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V) =
            error("not used here")

        @Suppress("UNCHECKED_CAST")
        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> {
            calls += "edit:$serverId:${list.id.value}"
            gate?.await()
            return outcome as AdGuardListEdit<E>
        }
    }

    private val calls = FakeCalls()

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

    private suspend fun opened(accounts: AccountRepository? = null): AdGuardServerSettingsPage<Nothing> =
        AdGuardServerSettingsPage<Nothing>(scope, emptyList(), accounts ?: accounts(), calls, AdGuardServerWrites()).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun written(write: ApiResult<Unit>, reread: ApiResult<AdGuardServerSettingsSnapshot>, applied: Boolean) =
        AdGuardListEdit.Written(write, reread, applied)

    private fun AdGuardServerSettingsPage<*>.shownRules() = state.value.settings?.userRules?.rules

    private val limit = ApiResult.ServerFailure(
        400,
        listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REACHED_LIMIT", "user_rules_settings.rules")),
    )

    @Test
    fun `an applied edit shows the re-read and calls back`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = written(ApiResult.Success(Unit, 200), ApiResult.Success(snapshot("||b.example^", "||a.example^"), 200), true)
        var done = 0

        assertTrue(page.editList(rules, { listOf("||b.example^") + it }) { done++ })
        assertEquals(rules.id, page.state.value.saving)
        advanceUntilIdle()

        assertEquals(listOf("||b.example^", "||a.example^"), page.shownRules())
        assertNull(page.state.value.saving)
        assertNull(page.state.value.notice)
        assertEquals(1, done)
    }

    @Test
    fun `a refused edit says it changed elsewhere and reads again`() = runTest(dispatcher) {
        val page = opened()
        calls.stored = mapOf("s1" to snapshot("||new.example^"))
        calls.outcome = AdGuardListEdit.Refused(listOf("||new.example^"))

        page.editList(rules, { null })
        advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.ChangedElsewhere), page.state.value.notice)
        assertEquals(listOf("||new.example^"), page.shownRules())
        assertEquals("read:s1", calls.calls.last())
    }

    @Test
    fun `a limit answer says so and shows the re-read list`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = written(limit, ApiResult.Success(snapshot("||a.example^"), 200), applied = false)

        page.editList(rules, { listOf("||b.example^") + it })
        advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.LimitReached), page.state.value.notice)
        assertEquals(listOf("||a.example^"), page.shownRules())
    }

    @Test
    fun `a refused value says it wasn't accepted`() = runTest(dispatcher) {
        val page = opened()
        val invalid = ApiResult.ServerFailure(
            400,
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_WRONG_VALUE", "user_rules_settings.rules[0]")),
        )
        calls.outcome = written(invalid, ApiResult.Success(snapshot("||a.example^"), 200), applied = false)

        page.editList(rules, { listOf("x".repeat(1025)) + it })
        advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Invalid), page.state.value.notice)
    }

    @Test
    fun `an unknown list says something went wrong and keeps what is shown`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = AdGuardListEdit.ListUnknown

        page.editList(rules, { it })
        advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Unknown), page.state.value.notice)
        assertEquals(listOf("||a.example^"), page.shownRules())
        assertNull(page.state.value.saving)
    }

    @Test
    fun `a failed fresh read offline says so`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = AdGuardListEdit.ReadFailed(ApiResult.NetworkFailure(IOException("offline")))

        page.editList(rules, { it })
        advanceUntilIdle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), page.state.value.notice)
    }

    @Test
    fun `an expired sign-in shows the sign-in error`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = AdGuardListEdit.ReadFailed(ApiResult.ServerFailure(401, emptyList()))

        page.editList(rules, { it })
        advanceUntilIdle()

        assertEquals(AdGuardLoadError.SignedOut, page.state.value.error)
        assertNull(page.state.value.notice)
    }

    @Test
    fun `a written change whose re-read failed keeps the list and reports by the write's status`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = written(
            ApiResult.NetworkFailure(IOException("lost")),
            ApiResult.NetworkFailure(IOException("lost")),
            applied = false,
        )

        page.editList(rules, { listOf("||b.example^") + it })
        advanceUntilIdle()

        assertEquals(listOf("||a.example^"), page.shownRules())
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), page.state.value.notice)
    }

    @Test
    fun `one edit at a time, and none before the page has loaded`() = runTest(dispatcher) {
        calls.readResult = ApiResult.NetworkFailure(IOException("offline"))
        val notLoaded = opened()
        assertFalse(notLoaded.editList(rules, { it }))

        calls.readResult = null
        val page = opened()
        calls.gate = CompletableDeferred()
        calls.outcome = written(ApiResult.Success(Unit, 200), ApiResult.Success(snapshot("||a.example^"), 200), true)
        assertTrue(page.editList(rules, { it }))
        runCurrentCompat()

        assertFalse(page.editList(rules, { it }))
        calls.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, calls.calls.count { it.startsWith("edit") })
    }

    @Test
    fun `an edit's answer is dropped once another server is shown`() = runTest(dispatcher) {
        val accounts = accounts()
        val page = opened(accounts)
        calls.gate = CompletableDeferred()
        calls.outcome = written(ApiResult.Success(Unit, 200), ApiResult.Success(snapshot("||b.example^"), 200), true)
        var done = 0
        page.editList(rules, { it }) { done++ }
        runCurrentCompat()

        accounts.setProfile(AccountId("id-1"), "s2", "Other")
        page.open()
        advanceUntilIdle()
        calls.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("||other.example^"), page.shownRules())
        assertEquals(0, done)
    }

    private fun runCurrentCompat() = dispatcher.scheduler.runCurrent()

    private fun advanceUntilIdle() = dispatcher.scheduler.advanceUntilIdle()

    // --- saved, but the re-read failed: the change stays on screen until a read tells more (Slice 8.4 review) ---

    private val cutOff = ApiResult.NetworkFailure(IOException("cut off"))
    private fun shown(page: AdGuardServerSettingsPage<*>) = page.state.value.shownList(rules)
    private val add = { rule: String -> { list: List<String> -> listOf(rule) + list } }

    @Test
    fun `a saved change stays on screen when the next one can't even be tried`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = written(ApiResult.Success(Unit, 200), cutOff, applied = true)
        page.editList(rules, add("||saved.example^"))
        advanceUntilIdle()

        for (next in listOf(AdGuardListEdit.ReadFailed(cutOff), AdGuardListEdit.ListUnknown, written(cutOff, cutOff, applied = false))) {
            calls.outcome = next
            page.editList(rules, add("||failed.example^"))
            advanceUntilIdle()
            assertEquals("$next", listOf("||saved.example^", "||a.example^"), shown(page))
        }
    }

    @Test
    fun `two saved changes both stay, in one list or in two`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = written(ApiResult.Success(Unit, 200), cutOff, applied = true)
        page.editList(rules, add("||one.example^"))
        advanceUntilIdle()
        page.editList(rules, add("||two.example^"))
        advanceUntilIdle()
        page.editList(AdGuardSettingRegistry.blockedClients, { it + "AS1" })
        advanceUntilIdle()

        assertEquals(listOf("||two.example^", "||one.example^", "||a.example^"), shown(page))
        assertEquals(3, page.state.value.pending.size)
    }

    @Test
    fun `the next read that works ends it, as does a re-read`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = written(ApiResult.Success(Unit, 200), cutOff, applied = true)
        page.editList(rules, add("||saved.example^"))
        advanceUntilIdle()
        calls.outcome = written(ApiResult.Success(Unit, 200), ApiResult.Success(snapshot("||now.example^"), 200), applied = true)
        page.editList(rules, add("||now.example^"))
        advanceUntilIdle()

        assertEquals(listOf("||now.example^"), shown(page))
        assertTrue(page.state.value.pending.isEmpty())
    }
}
