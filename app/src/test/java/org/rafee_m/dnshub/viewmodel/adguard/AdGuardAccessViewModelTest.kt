package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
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
import org.rafee_m.dnshub.data.adguard.account.AdGuardRulesUsage
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot.Access
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessChange
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessError
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessInput
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessKind
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList.AllowedClients
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList.DisallowedClients
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList.DisallowedDomains
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk

/**
 * The Access page (plan 2026-12-24-adguard-access, Task 3) on a real account store and a real [AdGuardServerSettingsPage],
 * with fake AdGuard calls that edit the fake's own ("fresh") lists, as `editServerList` does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardAccessViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inner class FakeCalls : AdGuardServerSettingsCalls {
        /** What AdGuard stores, for each server. */
        val stored = mutableMapOf(
            "s1" to Access(true, listOf("1.1.1.1"), listOf("AS9"), listOf("example.org"), true),
            "s2" to Access(true, emptyList(), emptyList(), emptyList(), true),
        )
        var writeFails: ApiResult.ServerFailure? = null
        var rereadFails = false
        var gate: CompletableDeferred<Unit>? = null
        val sent = mutableListOf<Triple<String, String, List<String>>>()
        val switchWrites = mutableListOf<Pair<AdGuardBooleanSetting, Boolean>>()

        private fun snapshot(server: String) = AdGuardServerSettingsSnapshot(access = stored[server])

        override suspend fun read(account: AccountId, serverId: String) = ApiResult.Success(snapshot(serverId), 200)

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
            switchWrites += setting to value
            val access = stored.getValue(serverId)
            stored[serverId] = if (setting == AdGuardSettingRegistry.accessEnabled) access.copy(enabled = value) else access.copy(blockKnownScanners = value)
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
            // Not cancellable: a request that reached AdGuard ends there, whatever the page does meanwhile.
            gate?.let { withContext(NonCancellable) { it.await() } }
            val fresh = list.read(snapshot(serverId)) ?: return AdGuardListEdit.ListUnknown
            val after = edit(fresh) ?: return AdGuardListEdit.Refused(fresh)
            if (after == fresh) return AdGuardListEdit.Unchanged(fresh)
            after as List<String>
            sent += Triple(serverId, list.field, after)
            val failure = writeFails
            if (failure == null) {
                val access = stored.getValue(serverId)
                stored[serverId] = when (list) {
                    AdGuardSettingRegistry.allowedClients -> access.copy(allowedClients = after)
                    AdGuardSettingRegistry.blockedClients -> access.copy(blockedClients = after)
                    else -> access.copy(blockedDomainRules = after)
                }
            }
            val reread = if (rereadFails) ApiResult.NetworkFailure(IOException("cut off")) else ApiResult.Success(snapshot(serverId), 200)
            return AdGuardListEdit.Written(failure ?: ApiResult.Success(Unit, 200), reread, applied = failure == null)
        }
    }

    private inner class FakeUsage : AdGuardRulesUsageCalls {
        var used = 2L
        var reads = 0
        override suspend fun usage(account: AccountId): ApiResult<AdGuardRulesUsage> {
            reads++
            return ApiResult.Success(AdGuardRulesUsage(AdGuardUsage(used, 100), 2), 200)
        }
    }

    private val calls = FakeCalls()
    private val usage = FakeUsage()
    private lateinit var accounts: AccountRepository

    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    private suspend fun opened(): AdGuardAccessViewModel {
        accounts = repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("key")), activate = true, target = null)
            setProfile(AccountId("id-1"), "s1", "Default")
        }
        return AdGuardAccessViewModel(accounts, calls, usage, AdGuardServerWrites(), apiHost = "api.adguard-dns.io").also {
            it.open()
            settle()
        }
    }

    private fun save(list: AdGuardAccessList, vararg entries: String, replacing: String? = null) =
        AdGuardAccessChange.Save(list, entries.toList(), replacing)

    @Test
    fun `the page shows the three lists, the switches and the counter`() = runTest(dispatcher) {
        val state = opened().state.value

        assertEquals(listOf("1.1.1.1"), state.rows(AllowedClients)?.map { it.stored })
        assertEquals(listOf(AdGuardAccessKind.Network), state.rows(DisallowedClients)?.map { it.kind })
        assertEquals(listOf(AdGuardAccessKind.NameOnly), state.rows(DisallowedDomains)?.map { it.kind })
        assertEquals(true, state.page.values[AdGuardSettingRegistry.accessEnabled.id])
        assertEquals(true, state.page.values[AdGuardSettingRegistry.blockKnownScanners.id])
        assertEquals(2L, state.usage?.rules?.used)
    }

    @Test
    fun `a list the read lacks is unknown, and can't be changed`() = runTest(dispatcher) {
        calls.stored["s1"] = Access(true, allowedClients = null, blockedClients = emptyList(), blockedDomainRules = emptyList(), blockKnownScanners = true)
        val vm = opened()

        assertNull(vm.state.value.rows(AllowedClients))
        assertEquals(emptyList<Any>(), vm.state.value.rows(DisallowedClients))
        assertFalse(vm.apply(save(AllowedClients, "2.2.2.2")))
        settle()
        assertTrue(calls.sent.isEmpty())
    }

    @Test
    fun `each list sends only itself, with what the website added meanwhile`() = runTest(dispatcher) {
        val vm = opened()
        calls.stored["s1"] = calls.stored.getValue("s1").copy(allowedClients = listOf("7.7.7.7", "1.1.1.1"), blockedClients = listOf("AS9", "AS8"))

        for (change in listOf(save(AllowedClients, "2.2.2.2"), save(DisallowedClients, "AS1", "AS2"), save(DisallowedDomains, "||x.example^", replacing = "example.org"))) {
            assertTrue(vm.apply(change))
            settle()
        }

        assertEquals(
            listOf(
                Triple("s1", "allowed_clients", listOf("2.2.2.2", "7.7.7.7", "1.1.1.1")),
                Triple("s1", "blocked_clients", listOf("AS1", "AS2", "AS9", "AS8")),
                Triple("s1", "blocked_domain_rules", listOf("||x.example^")),
            ),
            calls.sent,
        )
        assertEquals(listOf("||x.example^"), vm.state.value.rows(DisallowedDomains)?.map { it.stored })
    }

    @Test
    fun `removing an entry sends the rest, one gone meanwhile says changed elsewhere`() = runTest(dispatcher) {
        val vm = opened()
        vm.apply(AdGuardAccessChange.Remove(DisallowedClients, "AS9"))
        settle()
        assertEquals(Triple("s1", "blocked_clients", emptyList<String>()), calls.sent.single())

        calls.stored["s1"] = calls.stored.getValue("s1").copy(allowedClients = emptyList())
        vm.apply(AdGuardAccessChange.Remove(AllowedClients, "1.1.1.1"))
        settle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.ChangedElsewhere), vm.state.value.page.notice)
        assertEquals(emptyList<Any>(), vm.state.value.rows(AllowedClients))
        assertEquals(1, calls.sent.size)
    }

    @Test
    fun `the change shows at once, and a second one waits`() = runTest(dispatcher) {
        val vm = opened()
        calls.gate = CompletableDeferred()

        assertTrue(vm.apply(save(DisallowedClients, "AS1")))
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf("AS1", "AS9"), vm.state.value.rows(DisallowedClients)?.map { it.stored })
        assertFalse(vm.apply(save(DisallowedDomains, "a.example")))
        assertFalse(vm.apply(AdGuardAccessChange.Enable(false)))
        calls.gate?.complete(Unit)
        settle()
        assertEquals(1, calls.sent.size)
        assertTrue(calls.switchWrites.isEmpty())
    }

    @Test
    fun `at the limit nothing of a paste stays, and the message says why`() = runTest(dispatcher) {
        val vm = opened()
        calls.writeFails = ApiResult.ServerFailure(
            400,
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REACHED_LIMIT", "access_settings.blocked_domain_rules")),
        )

        vm.apply(save(DisallowedDomains, "a.example", "b.example"))
        settle()

        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.LimitReached), vm.state.value.page.notice)
        assertEquals(listOf("example.org"), vm.state.value.rows(DisallowedDomains)?.map { it.stored })
    }

    @Test
    fun `a saved entry that cuts the phone off stays on screen and isn't called failed`() = runTest(dispatcher) {
        val vm = opened()
        calls.rereadFails = true

        vm.apply(save(DisallowedClients, "0.0.0.0/0"))
        settle()

        assertNull(vm.state.value.page.notice)
        assertEquals(listOf("0.0.0.0/0", "AS9"), vm.state.value.rows(DisallowedClients)?.map { it.stored })
    }

    @Test
    fun `the counter is read again after what counts, not after an allowed client`() = runTest(dispatcher) {
        val vm = opened()
        vm.apply(save(AllowedClients, "2.2.2.2"))
        settle()
        assertEquals(1, usage.reads)

        usage.used = 3
        vm.apply(save(DisallowedClients, "AS1"))
        settle()

        assertEquals(2, usage.reads)
        assertEquals(3L, vm.state.value.usage?.rules?.used)
    }

    @Test
    fun `the two switches write their own setting`() = runTest(dispatcher) {
        val vm = opened()
        vm.setBlockScanners(false)
        settle()
        assertTrue(vm.apply(AdGuardAccessChange.Enable(false)))
        settle()

        assertEquals(listOf(AdGuardSettingRegistry.blockKnownScanners to false, AdGuardSettingRegistry.accessEnabled to false), calls.switchWrites)
        assertEquals(false, vm.state.value.page.values[AdGuardSettingRegistry.accessEnabled.id])
    }

    @Test
    fun `typed entries are checked against the list as shown`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(AdGuardAccessInput.Valid(listOf("AS5")), vm.check(DisallowedClients, "5"))
        assertEquals(AdGuardAccessInput.Invalid("9", AdGuardAccessError.Duplicate).error, (vm.check(DisallowedClients, "9") as AdGuardAccessInput.Invalid).error)
        assertEquals(AdGuardAccessInput.Valid(listOf("AS9")), vm.check(DisallowedClients, "9", replacing = "AS9"))
        // The same address may stand in the other list: then "allowed" wins.
        assertEquals(AdGuardAccessInput.Valid(listOf("1.1.1.1")), vm.check(DisallowedClients, "1.1.1.1"))
    }

    @Test
    fun `the risk of a change is judged on what the page shows`() = runTest(dispatcher) {
        val vm = opened()
        assertEquals(AdGuardAccessRisk.Everybody, vm.risk(save(DisallowedClients, "0.0.0.0/0")))
        assertEquals(AdGuardAccessRisk.AdGuardItself, vm.risk(save(DisallowedDomains, "||adguard-dns.io^")))
        assertNull(vm.risk(AdGuardAccessChange.Remove(AllowedClients, "1.1.1.1")))

        vm.apply(save(DisallowedClients, "0.0.0.0/0"))
        settle()
        assertEquals(AdGuardAccessRisk.AllowedRemoved, vm.risk(AdGuardAccessChange.Remove(AllowedClients, "1.1.1.1")))

        vm.apply(AdGuardAccessChange.Enable(false))
        settle()
        assertNull(vm.risk(save(DisallowedDomains, "||adguard-dns.io^")))
        assertEquals(AdGuardAccessRisk.Everybody, vm.risk(AdGuardAccessChange.Enable(true)))
    }

    @Test
    fun `while it isn't known whether Access is on, a risky change is asked about`() = runTest(dispatcher) {
        calls.stored["s1"] = calls.stored.getValue("s1").copy(enabled = null)
        val vm = opened()

        assertEquals(AdGuardAccessRisk.Everybody, vm.risk(save(DisallowedClients, "::/0")))
    }

    @Test
    fun `another server shows its own lists, whatever the first one still answers`() = runTest(dispatcher) {
        val vm = opened()
        calls.gate = CompletableDeferred()
        vm.apply(save(DisallowedClients, "AS1"))
        dispatcher.scheduler.runCurrent()

        accounts.setProfile(AccountId("id-1"), "s2", "Second")
        vm.open()
        calls.gate?.complete(Unit)
        settle()

        // The change ended on its own server, and its answer isn't shown on this one.
        assertEquals(listOf("s1"), calls.sent.map { it.first })
        assertEquals(emptyList<Any>(), vm.state.value.rows(DisallowedClients))
        assertNull(vm.state.value.page.notice)
    }

    @Test
    fun `more entries than the plan has room for are noticed before a paste is lost`() = runTest(dispatcher) {
        usage.used = 98
        val vm = opened()

        assertEquals(2L, vm.state.value.roomFor(DisallowedDomains))
        assertEquals(2L, vm.state.value.roomFor(DisallowedClients))
        assertNull("allowed clients don't count", vm.state.value.roomFor(AllowedClients))
        assertNull("not known", AdGuardAccessUiState().roomFor(DisallowedDomains))
        usage.used = 101
        vm.refresh()
        settle()
        assertEquals(0L, vm.state.value.roomFor(DisallowedDomains))
    }
}
