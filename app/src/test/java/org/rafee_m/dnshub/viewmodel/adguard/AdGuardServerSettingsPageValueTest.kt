package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBlockingMode
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService

/**
 * Settings that are neither a switch nor a list on a settings page (plan 2026-12-25-adguard-advanced, Task 2): the same
 * promises as for switches. The fake keeps one settings object per server and applies what is written, so a re-read shows it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerSettingsPageValueTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val ttl = AdGuardSettingRegistry.blockTtl
    private val answer = AdGuardSettingRegistry.blockingAnswer
    private val relay = AdGuardSettingRegistry.blockPrivateRelay

    private val offline = ApiResult.NetworkFailure(IOException("offline"))
    private val refused = ApiResult.ServerFailure(400, listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_WRONG_VALUE", "block_ttl_seconds")))

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        private val start = AdGuardServerSettingsSnapshot(
            blockTtlSeconds = 10,
            blockingMode = AdGuardBlockingMode("NULL_IP"),
            blockPrivateRelay = true,
        )
        val servers = mutableMapOf("s1" to start, "s2" to start.copy(blockTtlSeconds = 222))
        var readResult: ApiResult<AdGuardServerSettingsSnapshot>? = null
        var writeResult: ApiResult<Unit> = ApiResult.Success(Unit, 200)
        var applies: Boolean? = null
        var gate: CompletableDeferred<Unit>? = null

        /** `false`: the answer arrives although the request was cancelled, because it was already on its way. */
        var cancellable = true
        var listOutcome: AdGuardListEdit<*>? = null
        val writes = mutableListOf<String>()

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> =
            readResult ?: ApiResult.Success(servers.getValue(serverId), 200)

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
            writes += "$serverId:${setting.body(value)}"
            gate?.await()
            return writeResult
        }

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V): ApiResult<Unit> {
            writes += "$serverId:${setting.body(value)}"
            if (cancellable) gate?.await() else withContext(NonCancellable) { gate?.await() }
            if (applies ?: (writeResult is ApiResult.Success)) servers[serverId] = setting.change(servers.getValue(serverId), value)
            return writeResult
        }

        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> {
            @Suppress("UNCHECKED_CAST")
            return requireNotNull(listOutcome) as AdGuardListEdit<E>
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
        AdGuardServerSettingsPage<Nothing>(scope, listOf(relay), accounts ?: accounts(), calls, AdGuardServerWrites()).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun AdGuardServerSettingsPage<*>.shownTtl() = state.value.settings?.let(ttl::read)
    private fun AdGuardServerSettingsPage<*>.notice() = state.value.notice

    @Test
    fun `the new value shows at once, then AdGuard's answer`() = runTest(dispatcher) {
        val page = opened()

        assertTrue(page.setValue(ttl, 60))
        assertEquals(60, page.shownTtl())
        assertEquals(ttl.id, page.state.value.saving)
        // Changed on the website meanwhile: the re-read brings it along.
        calls.servers["s1"] = calls.servers.getValue("s1").copy(blockPrivateRelay = false)
        advanceUntilIdle()

        assertEquals(listOf("""s1:{"block_ttl_seconds":60}"""), calls.writes)
        assertEquals(60, page.shownTtl())
        assertEquals(false, page.state.value.values[relay.id])
        assertNull(page.state.value.saving)
        assertNull(page.notice())
    }

    @Test
    fun `accepted but not readable afterwards - the new value stays, until AdGuard says otherwise`() = runTest(dispatcher) {
        val page = opened()
        calls.readResult = offline

        page.setValue(answer, AdGuardBlockingMode("REFUSED"))
        advanceUntilIdle()
        assertEquals(AdGuardBlockingMode("REFUSED"), page.state.value.settings?.blockingMode)
        assertNull(page.notice())

        // A switch that also can't be read afterwards doesn't bring the old answer back.
        page.set(relay, false)
        advanceUntilIdle()
        assertEquals(AdGuardBlockingMode("REFUSED"), page.state.value.settings?.blockingMode)

        calls.readResult = null
        calls.servers["s1"] = calls.servers.getValue("s1").copy(blockingMode = AdGuardBlockingMode("NXDOMAIN"))
        page.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardBlockingMode("NXDOMAIN"), page.state.value.settings?.blockingMode)
    }

    @Test
    fun `refused and not readable afterwards - the old value is back, with the reason`() = runTest(dispatcher) {
        val page = opened()
        calls.readResult = offline
        calls.writeResult = refused

        page.setValue(ttl, 60)
        advanceUntilIdle()

        assertEquals(10, page.shownTtl())
        assertNull(page.state.value.saving)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Invalid), page.notice())
    }

    @Test
    fun `the re-read wins over the status, both ways`() = runTest(dispatcher) {
        val page = opened()
        calls.applies = false
        page.setValue(ttl, 60)
        advanceUntilIdle()
        assertEquals(10, page.shownTtl())
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Unknown), page.notice())
        page.consumeNotice()

        calls.applies = true
        calls.writeResult = ApiResult.ServerFailure(500, emptyList())
        page.setValue(ttl, 60)
        advanceUntilIdle()
        assertEquals(60, page.shownTtl())
        assertNull(page.notice())
    }

    @Test
    fun `an answer for a server no longer shown is dropped`() = runTest(dispatcher) {
        val accounts = accounts()
        val page = opened(accounts)
        calls.gate = CompletableDeferred()
        page.setValue(ttl, 60)
        dispatcher.scheduler.runCurrent()

        accounts.setProfile(AccountId("id-1"), "s2", "Other")
        page.open()
        calls.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(222, page.shownTtl())
        assertNull(page.state.value.saving)
        assertTrue(calls.writes.none { it.startsWith("s2") })
    }

    @Test
    fun `an answer that arrives in spite of the cancellation isn't shown either`() = runTest(dispatcher) {
        val accounts = accounts()
        val page = opened(accounts)
        calls.gate = CompletableDeferred()
        calls.cancellable = false
        page.setValue(ttl, 60)
        dispatcher.scheduler.runCurrent()

        accounts.setProfile(AccountId("id-1"), "s2", "Other")
        page.open()
        advanceUntilIdle()
        calls.gate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(222, page.shownTtl())
    }

    @Test
    fun `one change at a time, whatever its kind`() = runTest(dispatcher) {
        val page = opened()
        calls.gate = CompletableDeferred()

        page.setValue(ttl, 60)
        page.set(relay, false)
        assertFalse(page.setValue(answer, AdGuardBlockingMode("REFUSED")))
        assertFalse(page.editList(AdGuardSettingRegistry.userRules, { it }))
        dispatcher.scheduler.runCurrent()
        assertEquals(1, calls.writes.size)
        calls.gate?.complete(Unit)
        advanceUntilIdle()

        calls.gate = CompletableDeferred()
        page.set(relay, false)
        assertFalse(page.setValue(ttl, 5))
        assertEquals(60, page.shownTtl())
        calls.gate?.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun `the value already shown is done without asking AdGuard`() = runTest(dispatcher) {
        val page = opened()

        assertTrue(page.setValue(ttl, 10))
        advanceUntilIdle()

        assertTrue(calls.writes.isEmpty())
        assertNull(page.state.value.saving)
    }

    @Test
    fun `nothing is written before the page has loaded, or for a value it doesn't know`() = runTest(dispatcher) {
        val early = AdGuardServerSettingsPage<Nothing>(scope, emptyList(), accounts(), calls, AdGuardServerWrites())
        assertFalse(early.setValue(ttl, 60))

        calls.servers["s1"] = AdGuardServerSettingsSnapshot()
        val page = opened()
        assertFalse(page.setValue(ttl, 60))
        advanceUntilIdle()
        assertTrue(calls.writes.isEmpty())
    }

    @Test
    fun `an expired sign-in shows the sign-in error and the old value`() = runTest(dispatcher) {
        val page = opened()
        calls.writeResult = ApiResult.ServerFailure(401, emptyList())
        calls.readResult = ApiResult.ServerFailure(401, emptyList())

        page.setValue(ttl, 60)
        advanceUntilIdle()

        assertEquals(10, page.shownTtl())
        assertEquals(AdGuardLoadError.SignedOut, page.state.value.error)
        assertNull(page.notice())
    }

    // --- whether a link for automatic connection would be filtered (its switch, `links`) ---

    private val links = AdGuardSettingRegistry.autoConnectDevices

    private suspend fun openedWithLinks(on: Boolean?): AdGuardServerSettingsPage<Nothing> {
        calls.servers["s1"] = calls.servers.getValue("s1").copy(autoConnectDevicesEnabled = on)
        return AdGuardServerSettingsPage<Nothing>(scope, listOf(links), accounts(), calls, AdGuardServerWrites()).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }
    }

    @Test
    fun `a link is ready only while AdGuard's last answer said on`() = runTest(dispatcher) {
        assertEquals(AdGuardLinkState.Ready, openedWithLinks(true).state.value.linkState)
        assertEquals(AdGuardLinkState.SwitchOff, openedWithLinks(false).state.value.linkState)
        assertEquals(AdGuardLinkState.Unknown, openedWithLinks(null).state.value.linkState)
        assertEquals(AdGuardLinkState.Unknown, AdGuardSettingsPageUiState().linkState)
    }

    @Test
    fun `a tap on the switch isn't AdGuard's answer yet`() = runTest(dispatcher) {
        val page = openedWithLinks(false)
        calls.gate = CompletableDeferred()

        page.set(links, true)
        dispatcher.scheduler.runCurrent()

        assertEquals(true, page.state.value.values[links.id])
        assertEquals(AdGuardLinkState.SwitchOff, page.state.value.linkState)
        calls.gate?.complete(Unit)
    }

    @Test
    fun `an old on doesn't count once AdGuard can't be read, until it can again`() = runTest(dispatcher) {
        val page = openedWithLinks(true)

        calls.readResult = offline
        page.refresh()
        advanceUntilIdle()
        assertEquals(true, page.state.value.values[links.id])
        assertEquals(AdGuardLinkState.Unknown, page.state.value.linkState)

        calls.readResult = null
        page.refresh()
        // Not already while asking again.
        assertEquals(AdGuardLinkState.Unknown, page.state.value.linkState)
        advanceUntilIdle()
        assertEquals(AdGuardLinkState.Ready, page.state.value.linkState)
    }

    @Test
    fun `switched off with an unclear answer - the switch goes back, but there is no link`() = runTest(dispatcher) {
        val page = openedWithLinks(true)
        calls.writeResult = offline
        calls.readResult = offline

        page.set(links, false)
        advanceUntilIdle()

        assertEquals(true, page.state.value.values[links.id])
        assertEquals(AdGuardLinkState.Unknown, page.state.value.linkState)
    }

    @Test
    fun `a list change that can't be read afterwards leaves the page outdated, a read one doesn't`() = runTest(dispatcher) {
        val page = openedWithLinks(true)
        calls.listOutcome = AdGuardListEdit.Written(ApiResult.Success(Unit, 200), offline, applied = true)
        page.editList(AdGuardSettingRegistry.userRules, { it })
        advanceUntilIdle()
        assertTrue(page.state.value.outdated)

        calls.listOutcome = AdGuardListEdit.Written(ApiResult.Success(Unit, 200), ApiResult.Success(calls.servers.getValue("s1"), 200), applied = true)
        page.editList(AdGuardSettingRegistry.userRules, { it })
        advanceUntilIdle()
        assertFalse(page.state.value.outdated)

        calls.listOutcome = AdGuardListEdit.ReadFailed(offline)
        page.editList(AdGuardSettingRegistry.userRules, { it })
        advanceUntilIdle()
        assertTrue(page.state.value.outdated)
    }
}
