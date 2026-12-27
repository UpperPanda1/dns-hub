package org.rafee_m.dnshub.viewmodel.adguard

import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.IOException
import java.net.UnknownHostException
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
import org.rafee_m.dnshub.data.adguard.settings.AdGuardValueSetting
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingRegistry
import org.rafee_m.dnshub.data.adguard.settings.AdGuardWebService
import org.rafee_m.dnshub.data.adguard.settings.editList
import org.rafee_m.dnshub.data.adguard.settings.toSnapshot
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardPause
import org.rafee_m.dnshub.domain.adguard.AdGuardPauseCheck
import org.rafee_m.dnshub.domain.adguard.AdGuardScheduleDay
import org.rafee_m.dnshub.domain.adguard.AdGuardTimeOfDay
import org.rafee_m.dnshub.domain.adguard.AdGuardWeekday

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
        var categories: List<AdGuardListEntry>? = listOf(AdGuardListEntry("news", false), AdGuardListEntry("software", false))
        var userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = true, rules = emptyList())
        var readFails: ApiResult<Nothing>? = null
        var categoriesFailAfterWrite = false
        var readGate: CompletableDeferred<Unit>? = null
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
                blockedCategories = categories,
            ),
            userRules = userRules,
            access = AdGuardServerSettingsSnapshot.Access(true, emptyList(), emptyList(), emptyList(), true),
        )

        override suspend fun read(account: AccountId, serverId: String): ApiResult<AdGuardServerSettingsSnapshot> {
            log += "read"
            readGate?.await()
            return readFails ?: ApiResult.Success(snapshot(), 200)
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

        override suspend fun <V : Any> writeValue(account: AccountId, serverId: String, setting: AdGuardValueSetting<V>, value: V): ApiResult<Unit> {
            val body = setting.body(value)
            log += "category:$body"
            writeGate?.await()
            if (writeResult is ApiResult.Success) {
                categories = categories?.map { if (it.id == body["id"].asString) it.copy(enabled = body["enabled"].asBoolean) else it }
            }
            if (categoriesFailAfterWrite) categories = null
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

    private val apiKey = AdGuardCredential.ApiKey("key")
    private val password = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)

    private suspend fun accounts(credential: AdGuardCredential = apiKey): AccountRepository = repository(ioDispatcher = dispatcher).apply {
        saveSignIn(
            DnsService.ADGUARD,
            "me@example.com",
            AccountCredential.AdGuard(credential),
            activate = true,
            target = null,
        )
        setProfile(AccountId("id-1"), "s1", "Default")
    }

    private suspend fun opened(credential: AdGuardCredential = apiKey) = opened(accounts(credential))

    private fun opened(accounts: AccountRepository): AdGuardParentalViewModel =
        AdGuardParentalViewModel(accounts, fake, fake, fake.writes, "api.adguard-dns.io").also {
            it.open()
            dispatcher.scheduler.advanceUntilIdle()
        }

    private fun writes() = fake.log.filter { it.startsWith("write") || it.startsWith("list") || it.startsWith("category") }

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

    // --- the category "Software", which holds AdGuard's own address (plan 2026-12-27-adguard-parental-categories, Task 1) ---

    private fun blockSoftware() {
        fake.categories = listOf(AdGuardListEntry("news", false), AdGuardListEntry("software", true))
    }
    private val on = """write:{"parental_control_settings":{"enabled":true}}"""

    @Test
    fun `switching Parental control on asks before it wakes Software, Enable too`() = runTest(dispatcher) {
        blockSoftware()
        for (tap in listOf<(AdGuardParentalViewModel) -> Unit>({ it.enable() }, { it.set(AdGuardSettingRegistry.parentalEnabled, true) })) {
            fake.log.clear()
            fake.switches[AdGuardSettingRegistry.parentalEnabled] = false
            val vm = opened(password)
            tap(vm)
            advanceUntilIdle()
            assertEquals(AdGuardParentalQuestion(AdGuardParentalRisky.Enable, certain = true), vm.state.value.asking)
            assertEquals("the switch is back", false, vm.state.value.enabled)
            assertTrue(writes().isEmpty())

            vm.dismiss()
            vm.confirm()
            advanceUntilIdle()
            assertTrue("Cancel means nothing happens", writes().isEmpty())

            tap(vm)
            advanceUntilIdle()
            vm.confirm()
            vm.confirm()
            advanceUntilIdle()
            assertEquals(listOf(on), writes())
            assertEquals(true, vm.state.value.enabled)
            assertNull(vm.state.value.asking)
        }
    }

    @Test
    fun `nothing is asked when it changes nothing for AdGuard's address`() = runTest(dispatcher) {
        val vm = opened(password)
        vm.enable()
        advanceUntilIdle()
        assertEquals(listOf(on), writes())

        blockSoftware()
        vm.set(AdGuardSettingRegistry.parentalEnabled, false)
        advanceUntilIdle()
        assertNull("off never asks", vm.state.value.asking)
        assertEquals(2, writes().size)

        fake.userRules = fake.userRules.copy(rules = listOf("@@||adguard-dns.io^"))
        vm.enable()
        advanceUntilIdle()
        assertNull("an own rule keeps the way open", vm.state.value.asking)
        assertEquals(3, writes().size)
    }

    @Test
    fun `the exception doesn't count while the user rules are off`() = runTest(dispatcher) {
        blockSoftware()
        fake.userRules = AdGuardServerSettingsSnapshot.UserRules(enabled = false, rules = listOf("@@||adguard-dns.io^"))
        val vm = opened(password)
        vm.enable()
        advanceUntilIdle()
        assertTrue(vm.state.value.asking != null)
    }

    @Test
    fun `an API key isn't asked and reads nothing first`() = runTest(dispatcher) {
        fake.categories = null
        val vm = opened(apiKey)
        fake.log.clear()
        vm.enable()
        advanceUntilIdle()
        assertEquals(on, fake.log.first())
        assertNull(vm.state.value.asking)
    }

    @Test
    fun `it is decided by what AdGuard has now, and unknown counts as the worse case`() = runTest(dispatcher) {
        val vm = opened(password)
        blockSoftware()
        vm.enable()
        advanceUntilIdle()
        assertEquals("set on the website meanwhile", true, vm.state.value.asking?.certain)
        vm.dismiss()

        fake.categories = null
        vm.enable()
        advanceUntilIdle()
        assertEquals(false, vm.state.value.asking?.certain)
        vm.dismiss()

        fake.readFails = ApiResult.ServerFailure(500, emptyList())
        vm.enable()
        advanceUntilIdle()
        assertEquals(false, vm.state.value.asking?.certain)
        vm.dismiss()

        // Nothing can be sent at all: the change itself fails and says so.
        fake.readFails = ApiResult.NetworkFailure(UnknownHostException())
        fake.writeResult = ApiResult.NetworkFailure(UnknownHostException())
        vm.enable()
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Offline), vm.state.value.page.notice)
    }

    @Test
    fun `while the app looks the switch is on and nothing else can be changed`() = runTest(dispatcher) {
        fake.schedule = listOf(monday9to12)
        val vm = opened(password)
        fake.readGate = CompletableDeferred()
        vm.enable()
        runCurrent()
        assertEquals(true, vm.state.value.enabled)
        assertTrue(vm.state.value.busy)
        vm.enable()
        vm.set(AdGuardSettingRegistry.safeSearch, false)
        vm.setServiceBlocked("chatgpt", true)
        assertEquals(AdGuardPauseSubmit.Busy, vm.addPause(AdGuardWeekday.SUNDAY, t(9, 0), t(10, 0), false))
        assertFalse(vm.removePause(AdGuardWeekday.MONDAY, monday9to12.pauses.single()))
        fake.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(on), writes())
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun `another server while the app looks gets neither the change nor the question`() = runTest(dispatcher) {
        blockSoftware()
        val accounts = accounts(password)
        val vm = opened(accounts)
        fake.readGate = CompletableDeferred()
        vm.enable()
        runCurrent()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        vm.open()
        fake.readGate?.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertFalse(vm.state.value.busy)
        assertTrue(writes().isEmpty())

        vm.enable()
        advanceUntilIdle()
        assertTrue(vm.state.value.asking != null)
        accounts.setProfile(AccountId("id-1"), "s1", "Default")
        vm.open()
        advanceUntilIdle()
        assertNull("the question was about the server before", vm.state.value.asking)
    }

    // --- the categories (Task 2) ---

    private fun AdGuardParentalViewModel.blocked() = state.value.categories?.filter { it.blocked }?.map { it.id }

    @Test
    fun `a category shows at once, sends only itself, and the re-read wins`() = runTest(dispatcher) {
        val vm = opened(password)
        assertEquals(listOf("news", "software"), vm.state.value.categories?.map { it.id })
        assertEquals(0, vm.state.value.categoriesBlocked)
        fake.writeGate = CompletableDeferred()
        vm.setCategoryBlocked("news", true)
        runCurrent()
        assertEquals(listOf("news"), vm.blocked())
        assertTrue(vm.state.value.isSaving("news"))
        assertFalse(vm.state.value.isSaving("software"))
        // Meanwhile someone blocks another one on the website.
        fake.categories = listOf(AdGuardListEntry("news", false), AdGuardListEntry("software", true))
        fake.writeGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("""category:{"id":"news","enabled":true}"""), writes())
        assertEquals(listOf("news", "software"), vm.blocked())
        assertEquals(2, vm.state.value.categoriesBlocked)
        assertFalse(vm.state.value.busy)
    }

    @Test
    fun `a category AdGuard refused goes back with a message`() = runTest(dispatcher) {
        val vm = opened(password)
        fake.writeResult = ApiResult.ServerFailure(500, emptyList())
        vm.setCategoryBlocked("news", true)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), vm.blocked())
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.Unknown), vm.state.value.page.notice)
    }

    @Test
    fun `Software asks while Parental control is on`() = runTest(dispatcher) {
        fake.switches[AdGuardSettingRegistry.parentalEnabled] = true
        val vm = opened(password)
        fake.readGate = CompletableDeferred()
        vm.setCategoryBlocked("software", true)
        runCurrent()
        assertEquals("the switch moves at once", listOf("software"), vm.blocked())
        assertTrue(vm.state.value.isSaving("software"))
        fake.readGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(AdGuardParentalQuestion(AdGuardParentalRisky.Block("software"), certain = true), vm.state.value.asking)
        assertEquals(emptyList<String>(), vm.blocked())
        assertTrue(writes().isEmpty())
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("""category:{"id":"software","enabled":true}"""), writes())
        assertEquals(listOf("software"), vm.blocked())

        vm.setCategoryBlocked("software", false)
        advanceUntilIdle()
        assertNull("off never asks", vm.state.value.asking)
        vm.setCategoryBlocked("news", true)
        advanceUntilIdle()
        assertNull("no other category does", vm.state.value.asking)
        assertEquals(listOf("news"), vm.blocked())
    }

    @Test
    fun `Software doesn't ask while it would sleep, or when an own rule keeps the way open`() = runTest(dispatcher) {
        val vm = opened(password)
        vm.setCategoryBlocked("software", true)
        advanceUntilIdle()
        assertNull("Parental control is off; switching it on will ask", vm.state.value.asking)
        assertEquals(1, writes().size)
        vm.enable()
        advanceUntilIdle()
        assertEquals(AdGuardParentalRisky.Enable, vm.state.value.asking?.change)
        vm.dismiss()

        vm.setCategoryBlocked("software", false)
        advanceUntilIdle()
        fake.switches[AdGuardSettingRegistry.parentalEnabled] = true
        fake.userRules = fake.userRules.copy(rules = listOf("@@||adguard-dns.io^"))
        vm.setCategoryBlocked("software", true)
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertEquals(listOf("software"), vm.blocked())
    }

    @Test
    fun `Software asks with a may when the settings can't be read`() = runTest(dispatcher) {
        val vm = opened(password)
        fake.readFails = ApiResult.ServerFailure(500, emptyList())
        vm.setCategoryBlocked("software", true)
        advanceUntilIdle()
        assertEquals(AdGuardParentalQuestion(AdGuardParentalRisky.Block("software"), certain = false), vm.state.value.asking)
        assertEquals("the reason is what is being switched on", true, vm.state.value.asking?.namesCategory)
    }

    @Test
    fun `categories that can't be read are unknown, and the rest of the page works`() = runTest(dispatcher) {
        fake.categories = null
        val vm = opened(password)
        assertTrue(vm.state.value.page.loaded)
        assertTrue(vm.state.value.categoriesUnknown)
        assertNull(vm.state.value.categoriesBlocked)
        vm.setCategoryBlocked("news", true)
        advanceUntilIdle()
        assertTrue("nothing to change", writes().isEmpty())
        vm.set(AdGuardSettingRegistry.safeSearch, false)
        advanceUntilIdle()
        assertEquals(false, vm.state.value.page.values[AdGuardSettingRegistry.safeSearch.id])
    }

    @Test
    fun `a change AdGuard accepted is no failure when the categories can't be read again`() = runTest(dispatcher) {
        val vm = opened(password)
        fake.categoriesFailAfterWrite = true
        vm.setCategoryBlocked("news", true)
        advanceUntilIdle()
        assertNull(vm.state.value.page.notice)
        assertTrue("and nothing is shown that isn't known", vm.state.value.categoriesUnknown)
    }

    @Test
    fun `a service or a pause leaves the categories where they are`() = runTest(dispatcher) {
        fake.categories = listOf(AdGuardListEntry("news", true), AdGuardListEntry("software", false))
        val vm = opened(password)
        vm.setServiceBlocked("chatgpt", true)
        advanceUntilIdle()
        assertEquals(listOf("news"), vm.blocked())
        vm.addPause(AdGuardWeekday.SUNDAY, t(9, 0), t(10, 0), false)
        advanceUntilIdle()
        assertEquals(1, fake.schedule?.size)
        assertEquals(listOf("news"), vm.blocked())
    }

    @Test
    fun `ending a pause asks when Software only sleeps because of it`() = runTest(dispatcher) {
        fake.switches[AdGuardSettingRegistry.parentalEnabled] = true
        fake.schedule = listOf(monday9to12)
        blockSoftware()
        val vm = opened(password)
        val pause = monday9to12.pauses.single()
        val ways = listOf<() -> Unit>(
            { assertTrue(vm.removePause(AdGuardWeekday.MONDAY, pause)) },
            { assertEquals(AdGuardPauseSubmit.Sent, vm.editPause(AdGuardWeekday.MONDAY, pause, t(20, 0), t(21, 0), false)) },
        )
        ways.forEach { end ->
            end()
            runCurrent()
            advanceUntilIdle()
            val asked = requireNotNull(vm.state.value.asking)
            assertTrue(asked.change is AdGuardParentalRisky.EndPause)
            assertFalse("it may not be running now", asked.certain)
            assertTrue("but the reason is known", asked.namesCategory)
            assertTrue(writes().isEmpty())
            vm.dismiss()
        }
        vm.addPause(AdGuardWeekday.SUNDAY, t(9, 0), t(10, 0), false)
        advanceUntilIdle()
        assertNull("a new pause wakes nothing", vm.state.value.asking)
        fake.log.clear()

        vm.removePause(AdGuardWeekday.MONDAY, pause)
        advanceUntilIdle()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(1, writes().size)
        assertEquals(listOf(AdGuardWeekday.SUNDAY), fake.schedule?.map { it.day })
    }

    @Test
    fun `a pause ends without a question when nothing sleeps under it`() = runTest(dispatcher) {
        fake.schedule = listOf(monday9to12)
        blockSoftware()
        val vm = opened(password)
        vm.removePause(AdGuardWeekday.MONDAY, monday9to12.pauses.single())
        advanceUntilIdle()
        assertNull("Parental control is off", vm.state.value.asking)
        assertEquals(1, writes().size)

        fake.schedule = listOf(monday9to12)
        fake.switches[AdGuardSettingRegistry.parentalEnabled] = true
        fake.categories = listOf(AdGuardListEntry("software", false))
        vm.refresh()
        advanceUntilIdle()
        vm.removePause(AdGuardWeekday.MONDAY, monday9to12.pauses.single())
        advanceUntilIdle()
        assertNull(vm.state.value.asking)
        assertEquals(2, writes().size)
    }

    @Test
    fun `confirming while the page starts again keeps the question, so the change isn't lost`() = runTest(dispatcher) {
        blockSoftware()
        val vm = opened(password)
        fake.readFails = ApiResult.ServerFailure(500, emptyList())
        vm.refresh()
        advanceUntilIdle()
        vm.enable()
        advanceUntilIdle()
        assertTrue(vm.state.value.asking != null)
        // The phone is turned: the page appears again and, after an error, loads from the start.
        fake.readFails = null
        fake.readGate = CompletableDeferred()
        vm.open()
        runCurrent()
        vm.confirm()
        runCurrent()
        assertTrue("still asking", vm.state.value.asking != null)
        fake.readGate?.complete(Unit)
        advanceUntilIdle()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf(on), writes())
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
    fun `the groups come with the catalog, and there are none without`() = runTest(dispatcher) {
        assertEquals(emptyList<String>(), opened().state.value.serviceGroups)
        fake.catalogResult = ApiResult.Success(listOf(AdGuardWebService("chatgpt", "ChatGPT", "ai"), AdGuardWebService("youtube", "YouTube", "streaming")), 200)
        val vm = opened(password)
        assertEquals(listOf("ai", "streaming"), vm.state.value.serviceGroups)
        assertEquals("ai", vm.state.value.services?.first()?.group)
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

    // --- the pause schedule (Task 5) ---

    private fun t(h: Int, m: Int) = AdGuardTimeOfDay(h, m)
    private val monday9to12 = AdGuardScheduleDay(AdGuardWeekday.MONDAY, listOf(AdGuardPause(t(9, 0), t(12, 0))))

    @Test
    fun `the schedule shows all seven days, Monday first`() = runTest(dispatcher) {
        fake.schedule = listOf(monday9to12)

        val vm = opened()

        val week = requireNotNull(vm.state.value.week)
        assertEquals(AdGuardWeekday.entries, week.map { it.day })
        assertEquals(monday9to12.pauses, week.first().pauses)
    }

    @Test
    fun `a schedule the app can't send back whole is shown as unknown`() = runTest(dispatcher) {
        fake.schedule = null

        val vm = opened()

        assertNull(vm.state.value.week)
        assertTrue(vm.state.value.scheduleUnknown)
    }

    @Test
    fun `adding a pause across midnight sends both days in one write, periods only`() = runTest(dispatcher) {
        val vm = opened()

        val result = vm.addPause(AdGuardWeekday.SUNDAY, t(22, 0), t(7, 0), allDay = false)
        advanceUntilIdle()

        assertEquals(AdGuardPauseSubmit.Sent, result)
        assertEquals(
            listOf(
                "list:" + """{"parental_control_settings":{"screen_time_schedule":{"daily_schedule":[""" +
                    """{"day_of_week":"MONDAY","periods":[{"start":{"hours":0,"minutes":0},"end":{"hours":7,"minutes":0}}]},""" +
                    """{"day_of_week":"SUNDAY","periods":[{"start":{"hours":22,"minutes":0},"end":{"hours":23,"minutes":59}}]}]}}}""",
            ),
            writes(),
        )
        assertEquals(listOf(AdGuardPause(t(0, 0), t(7, 0))), vm.state.value.week?.first()?.pauses)
    }

    @Test
    fun `a pause that overlaps is refused before anything is sent`() = runTest(dispatcher) {
        fake.schedule = listOf(monday9to12)
        val vm = opened()

        val result = vm.addPause(AdGuardWeekday.MONDAY, t(12, 0), t(13, 0), allDay = false)
        advanceUntilIdle()

        assertEquals(
            AdGuardPauseSubmit.Invalid(AdGuardPauseCheck.Overlaps(listOf(AdGuardWeekday.MONDAY to AdGuardPause(t(9, 0), t(12, 0))))),
            result,
        )
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `editing and removing work on the pause found by value`() = runTest(dispatcher) {
        fake.schedule = listOf(monday9to12)
        val vm = opened()

        assertEquals(AdGuardPauseSubmit.Sent, vm.editPause(AdGuardWeekday.MONDAY, AdGuardPause(t(9, 0), t(12, 0)), t(8, 0), t(11, 0), false))
        advanceUntilIdle()
        assertEquals(listOf(AdGuardPause(t(8, 0), t(11, 0))), vm.state.value.week?.first()?.pauses)

        assertTrue(vm.removePause(AdGuardWeekday.MONDAY, AdGuardPause(t(8, 0), t(11, 0))))
        advanceUntilIdle()
        assertEquals(emptyList<AdGuardScheduleDay>(), fake.schedule)
    }

    @Test
    fun `a pause removed on the website meanwhile is not brought back, and the page says so`() = runTest(dispatcher) {
        fake.schedule = listOf(monday9to12)
        val vm = opened()
        fake.schedule = emptyList()

        vm.editPause(AdGuardWeekday.MONDAY, AdGuardPause(t(9, 0), t(12, 0)), t(8, 0), t(11, 0), false)
        advanceUntilIdle()

        assertTrue(writes().isEmpty())
        assertEquals(AdGuardSettingsNotice.Failed(AdGuardSettingWriteError.ChangedElsewhere), vm.state.value.page.notice)
        assertEquals(emptyList<AdGuardPause>(), vm.state.value.week?.first()?.pauses)
    }

    @Test
    fun `nothing can be added while another change runs or the schedule is unknown`() = runTest(dispatcher) {
        val vm = opened()
        fake.writeGate = CompletableDeferred()
        vm.setServiceBlocked("chatgpt", true)
        runCurrent()

        assertEquals(AdGuardPauseSubmit.Busy, vm.addPause(AdGuardWeekday.MONDAY, t(9, 0), t(10, 0), false))
        fake.writeGate?.complete(Unit)
        advanceUntilIdle()

        fake.schedule = null
        vm.refresh()
        advanceUntilIdle()
        assertEquals(AdGuardPauseSubmit.Busy, vm.addPause(AdGuardWeekday.MONDAY, t(9, 0), t(10, 0), false))
    }
}
