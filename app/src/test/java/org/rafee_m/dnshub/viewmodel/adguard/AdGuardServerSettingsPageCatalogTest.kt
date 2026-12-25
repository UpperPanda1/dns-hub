package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * A settings page with a catalog read and a list change shown at once (plan 2026-12-19-adguard-parental, Task 1;
 * AdGuard plan §0.13 K8): both reads are needed before the page shows, either failing shows the error, writes never
 * read the catalog again, and a tapped list change is shown until AdGuard's answer replaces it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerSettingsPageCatalogTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val rules = AdGuardSettingRegistry.userRules

    private fun snapshot(vararg rules: String) = AdGuardServerSettingsSnapshot(
        userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = true, rules = rules.toList()),
    )

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        var stored = mapOf("s1" to snapshot("||a.example^"), "s2" to snapshot("||other.example^"))
        var readResult: ApiResult<AdGuardServerSettingsSnapshot>? = null
        var catalogResult: ApiResult<List<String>> = ApiResult.Success(listOf("names"), 200)
        var catalogGate: CompletableDeferred<Unit>? = null
        var outcome: AdGuardListEdit<*> = AdGuardListEdit.Unchanged(emptyList<String>())
        var gate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<String>()

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            calls += "read:$serverId"
            readResult?.let { return it }
            return stored[serverId]?.let { ApiResult.Success(it, 200) } ?: ApiResult.ServerFailure(404, emptyList())
        }

        suspend fun catalog(account: AccountId): ApiResult<List<String>> {
            calls += "catalog"
            catalogGate?.await()
            return catalogResult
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
            calls += "edit:$serverId"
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

    private fun page(accounts: AccountRepository) = AdGuardServerSettingsPage(
        scope = scope,
        rows = emptyList(),
        accounts = accounts,
        calls = calls,
        writes = AdGuardServerWrites(),
        catalogRead = calls::catalog,
    )

    private suspend fun opened(accounts: AccountRepository? = null) = page(accounts ?: accounts()).also {
        it.open()
        dispatcher.scheduler.advanceUntilIdle()
    }

    private fun AdGuardServerSettingsPage<*>.shown() = state.value.shownList(rules)

    // --- the catalog read ---

    @Test
    fun `opening reads the settings and the catalog once and shows both`() = runTest(dispatcher) {
        val page = opened()

        assertEquals(listOf("catalog", "read:s1"), calls.calls.sorted())
        assertTrue(page.state.value.loaded)
        assertEquals(listOf("names"), page.catalog.value)
        assertEquals(listOf("||a.example^"), page.shown())
    }

    @Test
    fun `a failed catalog read shows the error and not the settings`() = runTest(dispatcher) {
        calls.catalogResult = ApiResult.NetworkFailure(IOException("offline"))

        val page = opened()

        assertFalse(page.state.value.loaded)
        assertEquals(AdGuardLoadError.Offline, page.state.value.error)
        assertNull(page.catalog.value)
        assertNull(page.state.value.settings)
    }

    @Test
    fun `a failed settings read shows the error and not the catalog`() = runTest(dispatcher) {
        calls.readResult = ApiResult.NetworkFailure(IOException("offline"))

        val page = opened()

        assertFalse(page.state.value.loaded)
        assertEquals(AdGuardLoadError.Offline, page.state.value.error)
        assertNull(page.catalog.value)
    }

    @Test
    fun `a refresh reads both, and a failed catalog keeps what is shown with the error`() = runTest(dispatcher) {
        val page = opened()
        calls.calls.clear()
        calls.stored = mapOf("s1" to snapshot("||b.example^"))
        calls.catalogResult = ApiResult.NetworkFailure(IOException("offline"))

        page.refresh()
        advanceUntilIdle()

        assertEquals(listOf("catalog", "read:s1"), calls.calls.sorted())
        assertTrue(page.state.value.loaded)
        assertEquals(AdGuardLoadError.Offline, page.state.value.error)
        assertEquals(listOf("||a.example^"), page.shown())
        assertEquals(listOf("names"), page.catalog.value)
    }

    @Test
    fun `a server deleted elsewhere forgets the catalog too`() = runTest(dispatcher) {
        val page = opened()
        calls.stored = emptyMap()

        page.refresh()
        advanceUntilIdle()

        assertTrue(page.state.value.gone)
        assertNull(page.catalog.value)
        assertNull(page.shown())
    }

    @Test
    fun `a catalog answer for a server no longer shown is dropped`() = runTest(dispatcher) {
        val accounts = accounts()
        val page = page(accounts)
        calls.catalogGate = CompletableDeferred()
        page.open()
        dispatcher.scheduler.runCurrent()
        calls.catalogResult = ApiResult.Success(listOf("late"), 200)
        accounts.setProfile(AccountId("id-1"), "s2", "Other")
        page.open()
        calls.catalogGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals("Other", page.state.value.serverName)
        assertEquals(listOf("||other.example^"), page.shown())
        assertEquals(listOf("late"), page.catalog.value)
        assertTrue(page.state.value.loaded)
    }

    @Test
    fun `a list change doesn't read the catalog again`() = runTest(dispatcher) {
        val page = opened()
        calls.calls.clear()
        calls.outcome = AdGuardListEdit.Written(
            ApiResult.Success(Unit, 200),
            ApiResult.Success(snapshot("||b.example^", "||a.example^"), 200),
            applied = true,
        )

        page.editList(rules, { listOf("||b.example^") + it })
        advanceUntilIdle()

        assertEquals(listOf("edit:s1"), calls.calls)
    }

    // --- a list change shown at once ---

    @Test
    fun `a tapped list change shows at once and the re-read replaces it`() = runTest(dispatcher) {
        val page = opened()
        calls.gate = CompletableDeferred()
        calls.outcome = AdGuardListEdit.Written(
            ApiResult.Success(Unit, 200),
            ApiResult.Success(snapshot("||b.example^", "||web.example^", "||a.example^"), 200),
            applied = true,
        )

        page.editList(rules, { listOf("||b.example^") + it })
        assertEquals(listOf("||b.example^", "||a.example^"), page.shown())
        calls.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("||b.example^", "||web.example^", "||a.example^"), page.shown())
        assertTrue(page.state.value.pending.isEmpty())
    }

    @Test
    fun `a change AdGuard didn't apply goes back to the re-read`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = AdGuardListEdit.Written(
            ApiResult.ServerFailure(500, emptyList()),
            ApiResult.Success(snapshot("||a.example^"), 200),
            applied = false,
        )

        page.editList(rules, { listOf("||b.example^") + it })
        advanceUntilIdle()

        assertEquals(listOf("||a.example^"), page.shown())
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Unknown), page.state.value.notice)
    }

    @Test
    fun `an accepted change whose re-read failed stays shown until the next read`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = AdGuardListEdit.Written(
            ApiResult.Success(Unit, 200),
            ApiResult.NetworkFailure(IOException("offline")),
            applied = true,
        )

        page.editList(rules, { listOf("||b.example^") + it })
        advanceUntilIdle()
        assertEquals(listOf("||b.example^", "||a.example^"), page.shown())

        calls.stored = mapOf("s1" to snapshot("||b.example^", "||a.example^", "||c.example^"))
        page.refresh()
        advanceUntilIdle()

        assertEquals(listOf("||b.example^", "||a.example^", "||c.example^"), page.shown())
        assertTrue(page.state.value.pending.isEmpty())
    }

    @Test
    fun `a change that failed before the write shows the list as it was`() = runTest(dispatcher) {
        val page = opened()
        calls.outcome = AdGuardListEdit.ReadFailed(ApiResult.NetworkFailure(IOException("offline")))

        page.editList(rules, { listOf("||b.example^") + it })
        advanceUntilIdle()

        assertEquals(listOf("||a.example^"), page.shown())
        assertTrue(page.state.value.pending.isEmpty())
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), page.state.value.notice)
    }

    @Test
    fun `another list's pending change doesn't touch this list`() = runTest(dispatcher) {
        val page = opened()
        calls.gate = CompletableDeferred()

        page.editList(rules, { listOf("||b.example^") + it })

        assertNull(page.state.value.shownList(AdGuardSettingRegistry.allowedClients))
        assertEquals(listOf("||b.example^", "||a.example^"), page.shown())
    }
}
