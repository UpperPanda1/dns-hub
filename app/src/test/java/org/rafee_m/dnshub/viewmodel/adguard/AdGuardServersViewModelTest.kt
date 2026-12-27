package org.rafee_m.dnshub.viewmodel.adguard

import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.account.AdGuardServer
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.provider.PrivateDnsHostname
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessState
import org.rafee_m.dnshub.domain.adguard.AdGuardCounts
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.AdGuardPhoneFate
import org.rafee_m.dnshub.domain.adguard.AdGuardServerGate
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsSpan

/** The Servers page (plan 2026-12-25-adguard-servers, Tasks 3 and 5), on a real account store with fake AdGuard calls. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServersViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val id = AccountId("id-1")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val main = AdGuardServer("main", "Default", isDefault = true, devicesCount = 1, protectionEnabled = true)
    private val kids = AdGuardServer("kids", "Kids", isDefault = false, devicesCount = 2, protectionEnabled = true)
    private val office = AdGuardServer("office", "Office", isDefault = false, devicesCount = 0, protectionEnabled = true)

    private fun device(name: String, host: String, server: String) =
        AdGuardDevice(name, name, AdGuardDeviceType.Android, server, true, PrivateDnsHostname.parse("$host.d.adguard-dns.com"))

    private val open = AdGuardServerGate(AdGuardAccessState(false, emptyList(), emptyList(), emptyList()), true, emptyList())

    private inner class FakeCalls : AdGuardServersCalls {
        val calls = mutableListOf<String>()

        /** What AdGuard holds: writes change it, reads show it. */
        var stored = listOf(main, kids)
        var devices: ApiResult<List<AdGuardDevice>> = ApiResult.Success(
            listOf(device("Laptop", "aa11", "main"), device("Tablet", "bb22", "kids"), device("TV", "stv-kids-tv", "kids")), 200,
        )
        var usage: AdGuardUsage? = AdGuardUsage(2, 5)
        var gateWebsite: Boolean? = null
        var gates = mutableMapOf("main" to open, "kids" to open, "office" to open)
        var countsResult: () -> ApiResult<Map<String, AdGuardCounts>> = { ApiResult.Success(mapOf("Tablet" to AdGuardCounts(100, 7), "TV" to AdGuardCounts(20, 24)), 200) }
        var countsGate: CompletableDeferred<Unit>? = null

        /** The next list answers are taken from here first; its gate makes one arrive late with what it saw. */
        val listAnswers = ArrayDeque<ApiResult<List<AdGuardServer>>>()
        val listGates = ArrayDeque<CompletableDeferred<Unit>?>()

        /** What a write answers; `null` = it works. */
        var refusal: ApiResult<Nothing>? = null

        /** It answers [refusal] although it was done (the answer got lost on the way). */
        var doneAnyway = false

        /** It answers 200 and does nothing, as AdGuard does for some changes. */
        var ignored = false
        var writeGate: CompletableDeferred<Unit>? = null

        override suspend fun servers(account: AccountId): ApiResult<List<AdGuardServer>> {
            calls += "servers"
            val seen = listAnswers.removeFirstOrNull() ?: ApiResult.Success(stored, 200)
            listGates.removeFirstOrNull()?.await()
            return seen
        }

        /** Moves of these devices are refused. */
        var stuck = emptySet<String>()

        /** This device was removed on the website just before its move. */
        var goneOnMove: String? = null

        /** Moves are answered with 200 and not made. */
        var movesIgnored = false

        override suspend fun devices(account: AccountId) = devices.also { calls += "devices" }

        override suspend fun move(account: AccountId, deviceId: String, serverId: String): ApiResult<Unit> {
            calls += "move:$deviceId:$serverId"
            if (deviceId == goneOnMove) {
                devices = (devices as ApiResult.Success).let { all -> all.copy(value = all.value.filterNot { it.id == deviceId }) }
                return ApiResult.ServerFailure(404, emptyList())
            }
            if (deviceId in stuck) return ApiResult.ServerFailure(400, emptyList())
            if (!movesIgnored) devices = (devices as ApiResult.Success).let { all -> all.copy(value = all.value.map { if (it.id == deviceId) it.copy(serverId = serverId) else it }) }
            return ApiResult.Success(Unit, 200)
        }

        override suspend fun counts(account: AccountId, span: AdGuardStatsSpan): ApiResult<Map<String, AdGuardCounts>> {
            calls += "counts:$span"
            val answer = countsResult()
            countsGate?.let { gate -> countsGate = null; gate.await() }
            return answer
        }

        override suspend fun usage(account: AccountId) = ApiResult.Success(usage, 200).also { calls += "usage" }

        override suspend fun gate(account: AccountId, serverId: String, website: Boolean): ApiResult<AdGuardServerGate?> {
            calls += "gate:$serverId"
            gateWebsite = website
            return gates[serverId]?.let { ApiResult.Success(it, 200) } ?: ApiResult.ServerFailure(500, emptyList())
        }

        private suspend fun write(call: String, change: () -> Unit): ApiResult<Unit> {
            calls += call
            writeGate?.await()
            if ((refusal == null || doneAnyway) && !ignored) change()
            return refusal ?: ApiResult.Success(Unit, 200)
        }

        override suspend fun create(account: AccountId, name: String): ApiResult<AdGuardServer> {
            val new = AdGuardServer("new", name, isDefault = false, devicesCount = 0, protectionEnabled = true)
            return when (val result = write("create:$name") { stored = stored + new }) {
                is ApiResult.Success -> ApiResult.Success(new, 200)
                is ApiResult.ServerFailure -> result
                is ApiResult.NetworkFailure -> result
                is ApiResult.SerializationFailure -> result
            }
        }

        override suspend fun rename(account: AccountId, serverId: String, name: String) =
            write("rename:$serverId:$name") { stored = stored.map { if (it.id == serverId) it.copy(name = name) else it } }

        override suspend fun delete(account: AccountId, serverId: String) =
            write("delete:$serverId") { stored = stored.filterNot { it.id == serverId } }
    }

    private val calls = FakeCalls()
    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null))
    private lateinit var accounts: AccountRepository

    private suspend fun signIn(server: AdGuardServer = kids) {
        accounts = repository(ioDispatcher = dispatcher)
        accounts.saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(AdGuardCredential.ApiKey("key")), activate = true, target = null)
        accounts.setProfile(id, server.id, server.name)
    }

    private fun create() = AdGuardServersViewModel(accounts, calls, phone, AdGuardServerWrites(), "api.adguard-dns.io")

    private suspend fun opened(server: AdGuardServer = kids): AdGuardServersViewModel {
        signIn(server)
        return create().also {
            it.open()
            idle()
        }
    }

    private fun idle() = dispatcher.scheduler.advanceUntilIdle()
    private fun writes() = calls.calls.filter { it.substringBefore(':') in setOf("create", "rename", "delete", "move") }
    private fun chosen() = accounts.accounts.value.first { it.id == id }.let { it.profileId to it.profileName }
    private val AdGuardServersViewModel.now get() = state.value
    private val AdGuardServersViewModel.delete get() = state.value.dialog as AdGuardServersDialog.Delete
    private val AdGuardServersViewModel.name get() = state.value.dialog as AdGuardServersDialog.Name
    private val lost = ApiResult.NetworkFailure(IOException("reset"))
    private val offline = ApiResult.NetworkFailure(UnknownHostException())

    // --- reading ---

    @Test
    fun `the page reads everything once and adds the numbers up by server`() = runTest(dispatcher) {
        val vm = opened()

        assertEquals(listOf("counts:Hours24", "devices", "servers", "usage"), calls.calls.sorted())
        assertEquals(listOf(AdGuardCounts(0, 0), AdGuardCounts(120, 31)), vm.now.rows.map { it.counts })
        assertEquals(listOf(false, true), vm.now.rows.map { it.chosen })
        // The default server always exists.
        assertEquals(listOf(false, true), vm.now.rows.map { it.canDelete })
        assertFalse(vm.now.loading)
    }

    @Test
    fun `without numbers the rows say nothing instead of zero`() = runTest(dispatcher) {
        calls.countsResult = { offline }
        assertEquals(listOf(null, null), opened().now.rows.map { it.counts })
    }

    @Test
    fun `only the list decides whether the page works`() = runTest(dispatcher) {
        calls.devices = offline
        assertNull(opened().now.error)
        calls.listAnswers += offline
        val vm = opened()
        assertEquals(AdGuardLoadError.Offline, vm.now.error)
        vm.refresh()
        idle()
        assertNull(vm.now.error)
    }

    @Test
    fun `a list without a default server lets nothing be deleted`() = runTest(dispatcher) {
        calls.stored = listOf(main.copy(isDefault = false), kids)
        val vm = opened()
        assertTrue(vm.now.rows.none { it.canDelete })
        vm.askDelete(kids)
        assertNull(vm.now.dialog)
    }

    @Test
    fun `another period reads only the numbers, and an old answer is dropped`() = runTest(dispatcher) {
        val vm = opened()
        calls.calls.clear()
        val slow = CompletableDeferred<Unit>()
        calls.countsGate = slow
        calls.countsResult = { ApiResult.Success(mapOf("Tablet" to AdGuardCounts(1, 1)), 200) }
        vm.setSpan(AdGuardStatsSpan.Days7)
        idle()
        assertTrue(vm.now.outdated)
        calls.countsResult = { ApiResult.Success(mapOf("Tablet" to AdGuardCounts(30, 3)), 200) }
        vm.setSpan(AdGuardStatsSpan.Days30)
        idle()
        slow.complete(Unit)
        idle()

        assertEquals(listOf("counts:Days7", "counts:Days30"), calls.calls)
        assertEquals(AdGuardCounts(30, 3), vm.now.rows[1].counts)
        assertFalse(vm.now.outdated)
    }

    @Test
    fun `numbers of the period before never stand under the new one`() = runTest(dispatcher) {
        val vm = opened()
        calls.countsResult = { offline }
        vm.setSpan(AdGuardStatsSpan.Days7)
        idle()
        assertNull(vm.now.rows[1].counts)
        assertFalse(vm.now.outdated)
    }

    @Test
    fun `choosing a server remembers it`() = runTest(dispatcher) {
        val vm = opened()
        vm.select(main)
        idle()
        assertEquals("main" to "Default", chosen())
        assertEquals(listOf(true, false), vm.now.rows.map { it.chosen })
    }

    // --- creating ---

    @Test
    fun `a new server is shown but not configured until the user says so`() = runTest(dispatcher) {
        val vm = opened()
        vm.startCreating()
        vm.setName(" Guest\nroom ")
        vm.confirmName()
        idle()

        assertEquals(listOf("create:Guest room"), writes())
        assertNull(vm.now.dialog)
        val notice = vm.now.notice as AdGuardServersNotice.Created
        assertEquals("Guest room", notice.server.name)
        assertEquals("kids" to "Kids", chosen())

        vm.configureCreated()
        idle()
        assertEquals("new" to "Guest room", chosen())
        assertNull(vm.now.notice)
    }

    @Test
    fun `a wrong name stays in the dialog and sends nothing`() = runTest(dispatcher) {
        val vm = opened()
        vm.startCreating()
        vm.setName("\t")
        vm.confirmName()
        assertEquals(AdGuardNameError.Required, vm.name.error)
        vm.setName("a".repeat(65))
        assertNull(vm.name.error)
        vm.confirmName()
        assertEquals(AdGuardNameError.TooLong, vm.name.error)
        idle()
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `a lost answer is not a failure when the server is there`() = runTest(dispatcher) {
        val vm = opened()
        calls.refusal = lost
        calls.doneAnyway = true
        vm.startCreating()
        vm.setName("Guest")
        vm.confirmName()
        idle()
        assertEquals("new", (vm.now.notice as AdGuardServersNotice.Created).server.id)
        assertNull(vm.now.dialog)
    }

    @Test
    fun `an older server of the same name isn't taken for the new one`() = runTest(dispatcher) {
        val vm = opened()
        calls.refusal = lost
        vm.startCreating()
        vm.setName("Kids")
        vm.confirmName()
        idle()
        assertNull(vm.now.notice)
        assertEquals(AdGuardSettingWriteError.Offline, vm.name.failure)
        assertEquals("Kids", vm.name.text)
    }

    @Test
    fun `sent but not to be checked is said as such`() = runTest(dispatcher) {
        val vm = opened()
        calls.refusal = lost
        calls.listAnswers += offline
        vm.startCreating()
        vm.setName("Guest")
        vm.confirmName()
        idle()
        assertEquals(AdGuardServersNotice.Unsure, vm.now.notice)
        assertNull(vm.now.dialog)
    }

    @Test
    fun `at the plan's limit the page explains it and sends nothing`() = runTest(dispatcher) {
        calls.usage = AdGuardUsage(2, 2)
        val vm = opened()
        vm.startCreating()
        assertEquals(AdGuardServersDialog.LimitReached, vm.now.dialog)
        vm.confirmName()
        vm.dismiss()
        idle()
        assertNull(vm.now.dialog)
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `a limit only AdGuard knows is explained the same way`() = runTest(dispatcher) {
        calls.usage = null
        val vm = opened()
        calls.refusal = ApiResult.ServerFailure(400, listOf(ApiProblem("RESOURCE_REACHED_LIMIT")))
        vm.startCreating()
        vm.setName("Guest")
        vm.confirmName()
        idle()
        assertEquals(AdGuardServersDialog.LimitReached, vm.now.dialog)
    }

    // --- renaming ---

    @Test
    fun `a new name of the chosen server is remembered too`() = runTest(dispatcher) {
        val vm = opened()
        vm.startRenaming(kids)
        assertEquals("Kids", vm.name.text)
        vm.setName("Children")
        vm.confirmName()
        idle()
        assertEquals("kids" to "Children", chosen())
        assertEquals(AdGuardServersNotice.Saved, vm.now.notice)
        assertEquals("Children", vm.now.rows[1].server.name)
    }

    @Test
    fun `the same name sends nothing`() = runTest(dispatcher) {
        val vm = opened()
        vm.startRenaming(kids)
        vm.setName(" Kids ")
        vm.confirmName()
        idle()
        assertNull(vm.now.dialog)
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `accepted but unchanged is a failure`() = runTest(dispatcher) {
        val vm = opened()
        calls.ignored = true
        vm.startRenaming(kids)
        vm.setName("Children")
        vm.confirmName()
        idle()
        assertEquals(AdGuardSettingWriteError.Unknown, vm.name.failure)
        assertEquals("kids" to "Kids", chosen())
    }

    @Test
    fun `renaming a server that is gone says so`() = runTest(dispatcher) {
        val vm = opened(server = main)
        calls.stored = listOf(main)
        calls.refusal = ApiResult.ServerFailure(404, emptyList())
        vm.startRenaming(kids)
        vm.setName("Children")
        vm.confirmName()
        idle()
        assertEquals(AdGuardSettingWriteError.Gone, vm.name.failure)
    }

    // --- deleting ---

    @Test
    fun `the question names what happens to each device, from a fresh read`() = runTest(dispatcher) {
        val vm = opened()
        calls.devices = ApiResult.Success(listOf(device("Tablet", "bb22", "kids"), device("TV", "stv-kids-tv", "kids"), device("Phone", "adr-kids-phone", "kids")), 200)
        phone.value = AdGuardPhoneSetting(true, "adr-kids-phone.d.adguard-dns.com")
        vm.askDelete(kids)
        assertFalse(vm.delete.canConfirm)
        vm.confirmDelete()
        idle()

        val dialog = vm.delete
        assertTrue(dialog.canConfirm)
        assertEquals(listOf("Tablet"), dialog.deletion?.moved)
        assertEquals(listOf("TV", "Phone"), dialog.deletion?.lost)
        assertEquals(AdGuardPhoneFate.Lost, dialog.deletion?.phone)
        assertEquals("main", dialog.moveTo?.id)
        assertTrue(writes().isEmpty())
    }

    @Test
    fun `a phone set to another provider is not on the server`() = runTest(dispatcher) {
        val vm = opened()
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = "bb22.d.adguard-dns.com")
        vm.askDelete(kids)
        idle()
        assertEquals(AdGuardPhoneFate.NotHere, vm.delete.deletion?.phone)
        assertTrue(calls.calls.none { it.startsWith("gate") })
    }

    @Test
    fun `nothing can be deleted until the devices are known`() = runTest(dispatcher) {
        val vm = opened()
        val devices = calls.devices
        calls.devices = offline
        vm.askDelete(kids)
        idle()
        assertTrue(vm.delete.readFailed)
        vm.confirmDelete()
        idle()
        assertTrue(writes().isEmpty())

        calls.devices = devices
        vm.retryDelete()
        idle()
        assertTrue(vm.delete.canConfirm)
    }

    @Test
    fun `deleting the chosen server configures the default one`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        vm.confirmDelete()
        vm.confirmDelete()
        idle()
        assertEquals(listOf("move:Tablet:main", "delete:kids"), writes())
        assertEquals("main" to "Default", chosen())
        assertEquals(AdGuardServersNotice.Deleted("Kids", nowConfigured = "Default"), vm.now.notice)
        assertEquals(listOf("main"), vm.now.rows.map { it.server.id })
        assertNull(vm.now.dialog)
    }

    @Test
    fun `deleting another server leaves the chosen one`() = runTest(dispatcher) {
        val vm = opened(server = main)
        vm.askDelete(kids)
        idle()
        vm.confirmDelete()
        idle()
        assertEquals("main" to "Default", chosen())
        assertEquals(AdGuardServersNotice.Deleted("Kids", nowConfigured = null), vm.now.notice)
    }

    @Test
    fun `a lost answer or a 404 is no failure when the server is gone`() = runTest(dispatcher) {
        listOf(lost, ApiResult.ServerFailure(404, emptyList())).forEach { answer ->
            calls.stored = listOf(main, kids)
            calls.refusal = null
            val vm = opened()
            calls.refusal = answer
            calls.doneAnyway = true
            vm.askDelete(kids)
            idle()
            vm.confirmDelete()
            idle()
            assertTrue(vm.now.notice is AdGuardServersNotice.Deleted)
            assertEquals("main" to "Default", chosen())
        }
    }

    @Test
    fun `a refused deletion changes nothing and says why`() = runTest(dispatcher) {
        val vm = opened()
        calls.refusal = ApiResult.ServerFailure(403, emptyList())
        vm.askDelete(kids)
        idle()
        vm.confirmDelete()
        idle()
        assertEquals(AdGuardServerDeleteFailure.NotDeleted(AdGuardSettingWriteError.NotAllowed), vm.delete.failure)
        assertTrue(vm.delete.canConfirm)
        assertEquals("kids" to "Kids", chosen())
    }

    @Test
    fun `accepted, but the server is still there, is a failure`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.ignored = true
        vm.confirmDelete()
        idle()
        assertEquals(AdGuardServerDeleteFailure.NotDeleted(AdGuardSettingWriteError.Unknown), vm.delete.failure)
        assertEquals("kids" to "Kids", chosen())
    }

    @Test
    fun `accepted but not to be checked is said as such`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        repeat(2) { calls.listAnswers += offline }
        vm.confirmDelete()
        idle()
        assertEquals(AdGuardServersNotice.Unsure, vm.now.notice)
        assertNull(vm.now.dialog)
        assertEquals("kids" to "Kids", chosen())

        // As soon as the list can be read again, the truth comes out.
        vm.refresh()
        idle()
        assertEquals(AdGuardServersNotice.ChosenGone("Default"), vm.now.notice)
        assertEquals("main" to "Default", chosen())
    }

    @Test
    fun `a server deleted elsewhere while the question loads needs no question`() = runTest(dispatcher) {
        val vm = opened()
        calls.stored = listOf(main)
        vm.askDelete(kids)
        idle()
        assertNull(vm.now.dialog)
        assertTrue(writes().isEmpty())
        assertEquals("main" to "Default", chosen())
    }

    @Test
    fun `the app moves the devices itself, because AdGuard leaves those it moves unfiltered`() = runTest(dispatcher) {
        calls.stored = listOf(main, kids, office)
        val vm = opened()
        vm.askDelete(kids)
        idle()
        assertEquals(listOf("main", "office"), vm.delete.targets.map { it.id })
        vm.setMoveTo("office")
        vm.confirmDelete()
        idle()
        // The TV was added by a link: AdGuard refuses to move it.
        assertEquals(listOf("move:Tablet:office", "delete:kids"), writes())
        assertEquals("office" to "Office", chosen())
    }

    @Test
    fun `a device added since the question is moved too`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.devices = ApiResult.Success(listOf(device("Tablet", "bb22", "kids"), device("Watch", "cc33", "kids")), 200)
        vm.confirmDelete()
        idle()
        assertEquals(listOf("move:Tablet:main", "move:Watch:main", "delete:kids"), writes())
    }

    @Test
    fun `while a device is left the server is not deleted`() = runTest(dispatcher) {
        calls.stored = listOf(main, kids, office)
        val vm = opened()
        vm.askDelete(kids)
        idle()
        vm.setMoveTo("office")
        calls.stuck = setOf("Tablet")
        vm.confirmDelete()
        idle()
        assertTrue(writes().none { it.startsWith("delete") })
        assertTrue(vm.delete.failure is AdGuardServerDeleteFailure.NotMoved)
        assertEquals("kids" to "Kids", chosen())
        // What is left is read again, and the choice stays.
        assertEquals("office", vm.delete.moveTo?.id)
        assertTrue(vm.delete.canConfirm)

        calls.stuck = emptySet()
        vm.confirmDelete()
        idle()
        assertTrue(vm.now.notice is AdGuardServersNotice.Deleted)
    }

    @Test
    fun `a move that is accepted but not made doesn't count`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.movesIgnored = true
        vm.confirmDelete()
        idle()
        assertTrue(writes().none { it.startsWith("delete") })
        assertEquals(AdGuardServerDeleteFailure.NotMoved(AdGuardSettingWriteError.Unknown), vm.delete.failure)
    }

    @Test
    fun `a device removed elsewhere meanwhile doesn't stop the deletion`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.goneOnMove = "Tablet"
        vm.confirmDelete()
        idle()
        assertTrue(vm.now.notice is AdGuardServersNotice.Deleted)
    }

    @Test
    fun `after a failure nothing can be chosen until the devices were read again`() = runTest(dispatcher) {
        calls.stored = listOf(main, kids, office)
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.refusal = ApiResult.ServerFailure(500, emptyList())
        val slow = CompletableDeferred<Unit>()
        // The devices were moved and the refusal was checked; the reads after that are on their way.
        calls.listGates += listOf(null, slow, slow)
        vm.confirmDelete()
        idle()
        assertTrue(vm.delete.reading)
        vm.setMoveTo("office")
        assertEquals("main", vm.delete.moveTo?.id)
        slow.complete(Unit)
        idle()
        assertEquals(emptyList<String>(), vm.delete.deletion?.moved)
        vm.setMoveTo("office")
        assertEquals("office", vm.delete.moveTo?.id)
    }

    @Test
    fun `if the devices can't be read, nothing is moved or deleted`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.devices = offline
        vm.confirmDelete()
        idle()
        assertTrue(writes().isEmpty())
        assertEquals(AdGuardServerDeleteFailure.NotMoved(AdGuardSettingWriteError.Offline), vm.delete.failure)
    }

    @Test
    fun `a device that connects by a link after the question is named before anything happens`() = runTest(dispatcher) {
        calls.devices = ApiResult.Success(listOf(device("Tablet", "bb22", "kids")), 200)
        val vm = opened()
        vm.askDelete(kids)
        idle()
        assertEquals(emptyList<String>(), vm.delete.deletion?.lost)
        calls.devices = ApiResult.Success(listOf(device("Tablet", "bb22", "kids"), device("TV", "stv-kids-tv", "kids")), 200)
        vm.confirmDelete()
        idle()
        assertTrue(writes().isEmpty())
        assertEquals(AdGuardServerDeleteFailure.Changed, vm.delete.failure)
        assertEquals(listOf("TV"), vm.delete.deletion?.lost)

        vm.confirmDelete()
        idle()
        assertEquals(listOf("move:Tablet:main", "delete:kids"), writes())
    }

    @Test
    fun `an old answer never stands in for the devices after a failure`() = runTest(dispatcher) {
        val vm = opened()
        vm.askDelete(kids)
        idle()
        val devices = calls.devices
        calls.devices = offline
        vm.confirmDelete()
        idle()
        assertTrue(vm.delete.readFailed)
        assertFalse(vm.delete.canConfirm)

        calls.devices = devices
        vm.retryDelete()
        idle()
        assertTrue(vm.delete.canConfirm)
    }

    @Test
    fun `devices that were moved before a failure are named, this phone too`() = runTest(dispatcher) {
        phone.value = AdGuardPhoneSetting(true, "bb22.d.adguard-dns.com")
        calls.gates["main"] = open.copy(rules = listOf("||adguard-dns.io^"))
        val vm = opened()
        vm.askDelete(kids)
        idle()
        calls.refusal = ApiResult.ServerFailure(500, emptyList())
        vm.confirmDelete()
        idle()
        assertEquals(emptyList<String>(), vm.delete.deletion?.moved)
        assertEquals(listOf(AdGuardAlreadyMoved(listOf("Tablet"), "Default", withPhone = true, mayCutOff = true)), vm.delete.alreadyMoved)

        // A second failure moves nothing more, and doesn't forget it.
        vm.confirmDelete()
        idle()
        assertEquals(1, vm.delete.alreadyMoved.size)
    }

    @Test
    fun `that another server is configured is said even when the read is interrupted`() = runTest(dispatcher) {
        calls.stored = listOf(main)
        signIn()
        val vm = create()
        calls.countsGate = CompletableDeferred()
        vm.open()
        idle()
        vm.setSpan(AdGuardStatsSpan.Days7)
        idle()
        assertEquals("main" to "Default", chosen())
        assertEquals(AdGuardServersNotice.ChosenGone("Default"), vm.now.notice)
    }

    @Test
    fun `this phone moving to a server that blocks the category Software is said before`() = runTest(dispatcher) {
        phone.value = AdGuardPhoneSetting(true, "bb22.d.adguard-dns.com")
        calls.gates["main"] = open.copy(softwareBlocked = true)
        val vm = opened()
        vm.askDelete(kids)
        idle()
        assertTrue(vm.delete.mayCutOff)
        assertEquals("an API key asks nothing of the website", false, calls.gateWebsite)
        vm.dismiss()

        accounts.saveSignIn(
            DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(AdGuardCredential.OAuth("a", "r", Long.MAX_VALUE)), activate = true, target = id,
        )
        vm.open()
        idle()
        vm.askDelete(kids)
        idle()
        assertEquals("a password does", true, calls.gateWebsite)
    }

    @Test
    fun `this phone moving to a server that refuses it is said before`() = runTest(dispatcher) {
        calls.stored = listOf(main, kids, office)
        phone.value = AdGuardPhoneSetting(true, "bb22.d.adguard-dns.com")
        calls.gates["main"] = open.copy(rules = listOf("||adguard-dns.io^"))
        val vm = opened()
        vm.askDelete(kids)
        idle()
        assertEquals(AdGuardPhoneFate.Moves, vm.delete.deletion?.phone)
        assertTrue(vm.delete.mayCutOff)

        vm.setMoveTo("office")
        assertFalse(vm.delete.canConfirm)
        idle()
        assertFalse(vm.delete.mayCutOff)
        assertTrue(vm.delete.canConfirm)

        calls.gates.remove("office")
        vm.setMoveTo("main")
        vm.setMoveTo("office")
        idle()
        assertTrue(vm.delete.mayCutOff)
    }

    @Test
    fun `a dialog of another account closes and its answers are dropped`() = runTest(dispatcher) {
        val vm = opened()
        val gate = CompletableDeferred<Unit>()
        vm.askDelete(kids)
        idle()
        calls.writeGate = gate
        vm.confirmDelete()
        idle()
        accounts.signOut(id)
        idle()
        gate.complete(Unit)
        idle()
        assertNull(vm.now.dialog)
        assertNull(vm.now.notice)
        assertTrue(vm.now.servers.isEmpty())
    }

    @Test
    fun `one thing at a time`() = runTest(dispatcher) {
        val vm = opened()
        val gate = CompletableDeferred<Unit>()
        calls.writeGate = gate
        vm.startRenaming(kids)
        vm.setName("Children")
        vm.confirmName()
        idle()
        vm.dismiss()
        vm.askDelete(kids)
        vm.startCreating()
        vm.confirmName()
        assertTrue(vm.name.submitting)
        gate.complete(Unit)
        idle()
        assertEquals(listOf("rename:kids:Children"), writes())
    }

    // --- a chosen server that is gone or renamed elsewhere (Task 5) ---

    @Test
    fun `a chosen server deleted elsewhere makes room for the default one, and the page says so`() = runTest(dispatcher) {
        calls.stored = listOf(main)
        val vm = opened()
        assertEquals("main" to "Default", chosen())
        assertEquals(AdGuardServersNotice.ChosenGone("Default"), vm.now.notice)
    }

    @Test
    fun `a chosen server renamed elsewhere gets its new name quietly`() = runTest(dispatcher) {
        calls.stored = listOf(main, kids.copy(name = "Children"))
        val vm = opened()
        assertEquals("kids" to "Children", chosen())
        assertNull(vm.now.notice)
    }

    @Test
    fun `a failed read says nothing about the chosen server`() = runTest(dispatcher) {
        calls.listAnswers += offline
        opened()
        assertEquals("kids" to "Kids", chosen())
    }

    @Test
    fun `a list from before a choice doesn't undo it`() = runTest(dispatcher) {
        calls.stored = listOf(main)
        signIn(server = main)
        val late = CompletableDeferred<Unit>()
        calls.listGates += late
        val vm = create()
        vm.open()
        idle()
        // Created and chosen on another page while the list is on its way.
        accounts.setProfile(id, "new", "Guest")
        late.complete(Unit)
        idle()
        assertEquals("new" to "Guest", chosen())
        assertNull(vm.now.notice)
    }
}
