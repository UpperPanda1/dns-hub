package org.rafee_m.dnshub.viewmodel.adguard

import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.settings.AdGuardBooleanSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEdit
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListEntry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardListSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerSettingsSnapshot
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.editList
import org.rafee_m.dnshub.data.adguard.settings.toSnapshot
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay

/**
 * The Parental pages' ViewModel (plan 2026-12-19-adguard-parental, Tasks 4–5) on a real account store, the real
 * [AdGuardServerSettingsPage] and a fake AdGuard. List changes run through the real `editList` steps (fresh read →
 * edit → complete list → re-read) against the fake, which applies what is sent the way AdGuard does (replace).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardParentalViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val catalog = listOf(AdGuardWebService("youtube", "YouTube"), AdGuardWebService("chatgpt", "ChatGPT"))

    private inner class Fake : AdGuardServerSettingsCalls, AdGuardWebServiceCalls {
        var switches = mutableMapOf(
            AdGuardSettingRegistry.parentalEnabled to false,
            AdGuardSettingRegistry.blockAdultWebsites to true,
            AdGuardSettingRegistry.safeSearch to true,
            AdGuardSettingRegistry.youtubeRestricted to true,
        )
        var services: List<AdGuardListEntry>? = listOf(AdGuardListEntry("chatgpt", false), AdGuardListEntry("youtube", true))
        var schedule: List<AdGuardScheduleDay>? = emptyList()
        var catalogResult: ApiResult<List<AdGuardWebService>> = ApiResult.Success(catalog, 200)
        var writeResult: ApiResult<Unit> = ApiResult.Success(Unit, 200)
        var writeGate: CompletableDeferred<Unit>? = null
        val log = mutableListOf<String>()
        val writes = AdGuardServerWrites()

        fun snapshot() = AdGuardServerSettingsSnapshot(
            parental = AdGuardServerSettingsSnapshot.Parental(
                enabled = switches[AdGuardSettingRegistry.parentalEnabled],
                blockAdultWebsites = switches[AdGuardSettingRegistry.blockAdultWebsites],
                safeSearch = switches[AdGuardSettingRegistry.safeSearch],
                youtubeRestricted = switches[AdGuardSettingRegistry.youtubeRestricted],
                blockedServices = services,
                schedule = schedule,
            ),
        )

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            log += "read"
            return ApiResult.Success(snapshot(), 200)
        }

        override suspend fun catalog(account: AccountId): ApiResult<List<AdGuardWebService>> {
            log += "catalog"
            return catalogResult
        }

        override suspend fun write(account: AccountId, serverId: String, setting: AdGuardBooleanSetting, value: Boolean): ApiResult<Unit> {
            log += "write:${setting.body(value)}"
            writeGate?.await()
            if (writeResult is ApiResult.Success) switches[setting] = value
            return writeResult
        }

        override suspend fun <E> editList(
            account: AccountId,
            serverId: String,
            list: AdGuardListSetting<E>,
            edit: (List<E>) -> List<E>?,
        ): AdGuardListEdit<E> = editList(
            writes = writes,
            account = account,
            serverId = serverId,
            list = list,
            edit = edit,
            read = { read(account, serverId) },
            write = { body -> apply(body) },
        )

        private suspend fun apply(body: JsonObject): ApiResult<Unit> {
            log += "list:$body"
            writeGate?.await()
            if (writeResult !is ApiResult.Success) return writeResult
            val sent = Gson().fromJson(body, AdGuardDnsServerSettingsDto::class.java).toSnapshot().parental
            sent?.blockedServices?.let { services = it }
            sent?.schedule?.let { schedule = it }
            return writeResult
        }
    }

    private val fake = Fake()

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

    private suspend fun opened(): AdGuardParentalViewModel =
        AdGuardParentalViewModel(accounts(), fake, fake, fake.writes).also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun writes() = fake.log.filter { it.startsWith("write") || it.startsWith("list") }

    // --- opening ---

    @Test
    fun `opening reads the settings and the services catalog once, and writes nothing`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(listOf("catalog", "read"), fake.log.sorted())
        val state = vm.state.value
        assertTrue(state.page.loaded)
        assertEquals(false, state.enabled)
        assertEquals(listOf(true, true, true), listOf(
            AdGuardSettingRegistry.blockAdultWebsites, AdGuardSettingRegistry.safeSearch, AdGuardSettingRegistry.youtubeRestricted,
        ).map { state.page.values[it.id] })
        assertEquals(listOf(AdGuardServiceRow("chatgpt", "ChatGPT", false), AdGuardServiceRow("youtube", "YouTube", true)), state.services)
        assertEquals(1, state.blockedCount)
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `a failed catalog read shows the error`() = runTest(dispatcher) {
        fake.catalogResult = ApiResult.NetworkFailure(IOException("offline"))

        val vm = opened()

        assertFalse(vm.state.value.page.loaded)
        assertEquals(AdGuardLoadError.Offline, vm.state.value.page.error)
        assertNull(vm.state.value.services)
    }

    @Test
    fun `settings without the services list leave the services unknown, never empty`() = runTest(dispatcher) {
        fake.services = null

        val vm = opened()

        assertTrue(vm.state.value.servicesUnknown)
        assertNull(vm.state.value.blockedCount)
    }

    // --- the switches ---

    @Test
    fun `a protection switch writes only its own field`() = runTest(dispatcher) {
        val vm = opened()

        vm.set(AdGuardSettingRegistry.safeSearch, false)
        advanceUntilIdle()

        assertEquals(listOf("""write:{"parental_control_settings":{"engines_safe_search_enabled":false}}"""), writes())
        assertEquals(false, vm.state.value.page.values[AdGuardSettingRegistry.safeSearch.id])
    }

    @Test
    fun `Enable switches Parental control on`() = runTest(dispatcher) {
        val vm = opened()

        vm.enable()
        advanceUntilIdle()

        assertEquals(listOf("""write:{"parental_control_settings":{"enabled":true}}"""), writes())
        assertEquals(true, vm.state.value.enabled)
    }

    // --- the services ---

    @Test
    fun `blocking a service sends the complete list with only that entry changed, and shows the re-read`() = runTest(dispatcher) {
        val vm = opened()
        fake.writeGate = CompletableDeferred()

        vm.setServiceBlocked("chatgpt", true)
        runCurrent()
        assertEquals(true, vm.state.value.services?.first { it.id == "chatgpt" }?.blocked)
        assertEquals("chatgpt", vm.state.value.savingService)
        fake.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(
            listOf("""list:{"parental_control_settings":{"blocked_services":[{"id":"chatgpt","enabled":true},{"id":"youtube","enabled":true}]}}"""),
            writes(),
        )
        assertEquals(2, vm.state.value.blockedCount)
        assertNull(vm.state.value.savingService)
    }

    @Test
    fun `a service write AdGuard refused goes back with a message`() = runTest(dispatcher) {
        val vm = opened()
        fake.writeResult = ApiResult.NetworkFailure(IOException("offline"))

        vm.setServiceBlocked("chatgpt", true)
        advanceUntilIdle()

        assertEquals(false, vm.state.value.services?.first { it.id == "chatgpt" }?.blocked)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), vm.state.value.page.notice)
    }

    @Test
    fun `a second change while one is saving is ignored`() = runTest(dispatcher) {
        val vm = opened()
        fake.writeGate = CompletableDeferred()

        vm.setServiceBlocked("chatgpt", true)
        runCurrent()
        vm.setServiceBlocked("youtube", false)
        vm.set(AdGuardSettingRegistry.safeSearch, false)
        fake.writeGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, writes().size)
    }
}
