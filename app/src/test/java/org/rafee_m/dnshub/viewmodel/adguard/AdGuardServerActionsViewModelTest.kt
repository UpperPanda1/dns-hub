package org.rafee_m.dnshub.viewmodel.adguard

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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
import org.rafee_m.dnshub.data.account.AccountCredential
import org.rafee_m.dnshub.data.account.AccountRepository
import org.rafee_m.dnshub.data.account.repository
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.device.AdGuardDevice
import org.rafee_m.dnshub.data.adguard.device.AdGuardDeviceType
import org.rafee_m.dnshub.data.adguard.device.adGuardPrivateDnsHostname
import org.rafee_m.dnshub.data.adguard.settings.AdGuardKnownIds
import org.rafee_m.dnshub.data.adguard.settings.AdGuardLeftOut
import org.rafee_m.dnshub.data.adguard.settings.AdGuardServerWrites
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsChange
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFile
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsFileProblem
import org.rafee_m.dnshub.data.adguard.settings.AdGuardSettingsPart
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.account.DnsService
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessRisk
import org.rafee_m.dnshub.domain.adguard.AdGuardExceptionOffer
import org.rafee_m.dnshub.domain.adguard.AdGuardImportRisk
import org.rafee_m.dnshub.domain.adguard.KEEP_ADGUARD_OPEN
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerAction.Export
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerAction.Import
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerAction.Reset
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerAction.Undo
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsMessage.Done
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardServerActionsMessage.Failed

/** Settings → Server actions (plan 2026-12-29-adguard-server-actions, Task 3), against an AdGuard that remembers. */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerActionsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val text = File("src/test/resources/adguard/web/settings_export.json").readText()
    private fun obj(text: String) = JsonParser.parseString(text) as JsonObject
    private fun with(edit: String) = obj(text).apply { obj(edit).entrySet().forEach { add(it.key, it.value) } }
    private fun JsonObject.rules() = getAsJsonArray("user_rules").map { it.asString }

    private val plain = with("""{"user_rules":["||a^","||b^"],"blocked_clients":[],"allowed_clients":[]}""")
    private val fresh = with(
        """{"user_rules":[],"blocked_clients":[],"allowed_clients":[],"blocked_domain_rules":[],"blocked_services":[],"blocked_filtering_categories":[],
            "screen_time_schedule":{"daily_schedule":[]},"parental_enabled":false,"auto_connect_devices_enabled":false}""",
    )

    private inner class FakeAdGuard : AdGuardServerActionsCalls {
        val stored = mutableMapOf("s1" to plain, "s2" to fresh)
        val calls = mutableListOf<String>()
        val sent = mutableListOf<JsonObject>()
        var written = 0L
        var known: ApiResult<AdGuardKnownIds> = ApiResult.Success(AdGuardKnownIds(setOf("hagezi", "custom_1"), setOf("netflix"), setOf("software", "news")), 200)

        /** What the next reads answer instead, first come first served; `null` is the ordinary answer. */
        val reads = ArrayDeque<ApiResult<Nothing>?>()
        var answer: ApiResult<Unit> = ApiResult.Success(Unit, 200)
        var applies = true
        var gate: CompletableDeferred<Unit>? = null
        var readGate: CompletableDeferred<Unit>? = null

        override suspend fun file(account: AccountId, serverId: String): ApiResult<AdGuardSettingsFile> {
            calls += "read $serverId"
            readGate?.await()
            reads.removeFirstOrNull()?.let { return it }
            // Each export carries its own time, as AdGuard's do.
            val now = stored.getValue(serverId).deepCopy().apply { addProperty("time_created", "2026-12-29T00:00:0${written++ % 10}Z") }
            return ApiResult.Success(requireNotNull(AdGuardSettingsFile.of(now)), 200)
        }

        override suspend fun import(account: AccountId, serverId: String, file: AdGuardSettingsFile): ApiResult<Unit> {
            calls += "import $serverId"
            sent += file.json
            gate?.await()
            if (applies) stored[serverId] = file.json
            return answer
        }

        override suspend fun reset(account: AccountId, serverId: String): ApiResult<Unit> {
            calls += "reset $serverId"
            gate?.await()
            if (applies) stored[serverId] = fresh
            return answer
        }

        var devices = listOf(device("d1", "TV"), device("d2", "Tablet"))
        val deviceReads = ArrayDeque<ApiResult<Nothing>?>()

        override suspend fun devices(account: AccountId, serverId: String): ApiResult<List<AdGuardDevice>> {
            calls += "devices $serverId"
            return deviceReads.removeFirstOrNull() ?: ApiResult.Success(devices, 200)
        }

        override suspend fun removeDevices(account: AccountId, serverId: String): ApiResult<Unit> {
            calls += "remove $serverId"
            gate?.await()
            if (applies) devices = emptyList()
            return answer
        }

        override suspend fun known(account: AccountId, serverId: String): ApiResult<AdGuardKnownIds> = known.also { calls += "known" }
    }

    private fun device(id: String, name: String, host: String = "$id.d.adguard-dns.com") = AdGuardDevice(
        id, name, AdGuardDeviceType.Android, serverId = "s1", protectionEnabled = true, privateDnsHost = adGuardPrivateDnsHostname("tls://$host"),
    )

    private val phone = MutableStateFlow(AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = null))
    private val adGuard = FakeAdGuard()
    private val files = FakeDocuments()
    private val writes = AdGuardServerWrites()
    private val refused = ApiResult.ServerFailure(400, emptyList())
    private val lost = ApiResult.NetworkFailure(IOException("timeout"))
    private val offline = ApiResult.NetworkFailure(UnknownHostException("offline"))

    private suspend fun accounts(credential: AdGuardCredential = AdGuardCredential.OAuth("access", "refresh", Long.MAX_VALUE)): AccountRepository =
        repository(ioDispatcher = dispatcher).apply {
            saveSignIn(DnsService.ADGUARD, "me@example.com", AccountCredential.AdGuard(credential), activate = true, target = null)
            setProfile(AccountId("id-1"), "s1", "Main")
        }

    private fun model(accounts: AccountRepository) =
        AdGuardServerActionsViewModel(accounts, adGuard, files, writes, "api.adguard-dns.io", phone, cpu = dispatcher).also { dispatcher.scheduler.advanceUntilIdle() }

    private suspend fun opened() = model(accounts())
    private val AdGuardServerActionsViewModel.now get() = state.value
    private val AdGuardServerActionsViewModel.importing get() = now.dialog as AdGuardServerActionsDialog.Import
    private fun idle() = dispatcher.scheduler.advanceUntilIdle()

    private fun AdGuardServerActionsViewModel.choose(content: String) {
        files.files["f"] = content.toByteArray()
        fileChosen("f")
        idle()
    }

    private fun AdGuardServerActionsViewModel.confirmed() {
        confirm()
        idle()
    }

    private val oneRule = """{"user_rules":["||new^"]}"""

    // --- opening ---

    @Test
    fun `opening asks AdGuard nothing`() = runTest(dispatcher) {
        val vm = opened()
        assertEquals("Main", vm.now.account?.profileName)
        assertTrue(vm.now.canStart)
        assertEquals(emptyList<String>(), adGuard.calls)
    }

    @Test
    fun `with an API key nothing starts`() = runTest(dispatcher) {
        val vm = model(accounts(AdGuardCredential.ApiKey("key")))
        assertFalse(vm.now.canStart)
        vm.askReset()
        vm.choose(oneRule)
        assertEquals(emptyList<String>(), adGuard.calls)
        vm.exportTo("place")
        idle()
        assertEquals("the empty file doesn't stay", listOf("place"), files.discarded)
    }

    // --- export ---

    @Test
    fun `an export writes AdGuard's file as it is`() = runTest(dispatcher) {
        val vm = opened()
        vm.exportTo(null)
        idle()
        assertEquals("the user went back", emptyList<String>(), adGuard.calls)
        vm.exportTo("place")
        assertEquals(Export, vm.now.busy)
        idle()
        assertEquals(plain.keySet(), obj(files.written.getValue("place")).keySet())
        assertEquals(listOf("||a^", "||b^"), obj(files.written.getValue("place")).rules())
        assertEquals(Done(Export), vm.now.message)
        assertNull(vm.now.busy)
        assertNull(vm.now.canUndo)
    }

    @Test
    fun `an export that fails leaves no empty file behind`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.reads += offline
        vm.exportTo("place")
        idle()
        assertEquals(Failed(Export, AdGuardServerActionError.Offline), vm.now.message)
        files.works = false
        vm.exportTo("full")
        idle()
        assertEquals(AdGuardServerActionsMessage.NotSaved, vm.now.message)
        assertEquals(listOf("place", "full"), files.discarded)
    }

    // --- import ---

    @Test
    fun `a file with only rules changes the rules and leaves protection on`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        assertEquals(listOf(AdGuardSettingsChange.Entries(AdGuardSettingsPart.UserRules, 2, 1)), vm.importing.changes)
        assertEquals("nothing is sent before the answer, and nothing had to be looked up", listOf("read s1"), adGuard.calls)
        vm.confirmed()
        val sent = adGuard.sent.single()
        assertEquals(listOf("||new^"), sent.rules())
        assertTrue(sent.get("protection_enabled").asBoolean)
        assertEquals("whole", plain.keySet(), sent.keySet())
        assertEquals(listOf("read s1", "read s1", "import s1", "read s1"), adGuard.calls)
        assertNull(vm.now.dialog)
        assertEquals(Done(Import), vm.now.message)
        assertEquals(Import, vm.now.canUndo)
    }

    @Test
    fun `a file that can't be used says why, without a request`() = runTest(dispatcher) {
        val vm = opened()
        vm.fileChosen("missing")
        idle()
        assertEquals(AdGuardServerActionsMessage.CantUse(AdGuardSettingsFileProblem.Unreadable), vm.now.message)
        for (content in listOf("||ads.example^", "{}", "")) {
            vm.choose(content)
            assertEquals(content, AdGuardServerActionsMessage.CantUse(AdGuardSettingsFileProblem.NotSettings), vm.now.message)
        }
        vm.choose(" ".repeat(900_001))
        assertEquals(AdGuardServerActionsMessage.CantUse(AdGuardSettingsFileProblem.TooBig), vm.now.message)
        assertEquals(emptyList<String>(), adGuard.calls)
        vm.choose("""{"user_rules":"||x^"}""")
        assertEquals("damaged", AdGuardServerActionsMessage.CantUse(AdGuardSettingsFileProblem.NotSettings), vm.now.message)
        assertNull(vm.now.dialog)
        assertNull(vm.now.busy)
    }

    @Test
    fun `the settings the server has already can't be imported`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(plain.toString())
        assertTrue(vm.importing.changes.isEmpty())
        assertFalse(vm.importing.canConfirm)
        vm.confirmed()
        assertTrue(adGuard.sent.isEmpty())
        vm.dismiss()
        assertNull(vm.now.dialog)
    }

    @Test
    fun `unknown entries are looked up, left out and counted`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose("""{"filter_list":[{"filter_id":"hagezi","enabled":true},{"filter_id":"custom_9","enabled":true}],"blocked_filtering_categories":[{"id":"odd","enabled":true}]}""")
        assertEquals(1, adGuard.calls.count { it == "known" })
        assertEquals(mapOf(AdGuardLeftOut.Blocklists to 1, AdGuardLeftOut.Categories to 1), vm.importing.leftOut)
        vm.confirmed()
        assertEquals("""[{"filter_id":"hagezi","enabled":true}]""", adGuard.sent.single().get("filter_list").toString())
    }

    @Test
    fun `without the look-up there is no question`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.known = lost
        vm.choose("""{"filter_list":[{"filter_id":"hagezi","enabled":true}]}""")
        assertNull(vm.now.dialog)
        assertEquals(Failed(Import, AdGuardServerActionError.Offline), vm.now.message)
    }

    @Test
    fun `an entry that would freeze the server stops the import`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose("""{"blocked_clients":["AS4200000000"]}""")
        assertEquals("AS4200000000", vm.importing.stops)
        vm.confirmed()
        assertTrue(adGuard.sent.isEmpty())
    }

    @Test
    fun `an import that locks out asks first, and Cancel sends nothing`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose("""{"user_rules":["||adguard-dns.io^"]}""")
        vm.confirmed()
        assertEquals(AdGuardImportRisk.LocksOut(AdGuardAccessRisk.AdGuardItself), vm.now.asking)
        assertTrue(adGuard.sent.isEmpty())
        vm.dismissRisk()
        assertNull(vm.now.asking)
        assertNotNull("the question stays", vm.now.dialog)
        vm.confirmed()
        vm.confirmRisk()
        idle()
        assertEquals(listOf("||adguard-dns.io^"), adGuard.stored.getValue("s1").rules())
        assertNull(vm.now.asking)
        assertNull(vm.now.dialog)
    }

    @Test
    fun `the exception for an own blocklist goes along in the same file`() = runTest(dispatcher) {
        val list = """{"filter_list":[{"filter_id":"custom_1","enabled":true}]}"""
        val vm = opened()
        vm.choose(list)
        vm.confirmed()
        assertEquals(AdGuardImportRisk.OwnList(AdGuardExceptionOffer.Offered), vm.now.asking)
        vm.confirmRisk(withException = true)
        idle()
        assertEquals(listOf(KEEP_ADGUARD_OPEN, "||a^", "||b^"), adGuard.sent.single().rules())
        vm.undo()
        idle()
        assertEquals("the rule goes with it", listOf("||a^", "||b^"), adGuard.stored.getValue("s1").rules())
        vm.choose(list)
        vm.confirmed()
        vm.confirmRisk(withException = false)
        idle()
        assertEquals(listOf("||a^", "||b^"), adGuard.sent.last().rules())
    }

    @Test
    fun `a server changed since the question isn't overwritten, the question comes again`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        adGuard.stored["s1"] = with("""{"user_rules":["||a^","||b^","||website^"],"blocked_clients":[],"allowed_clients":[]}""")
        vm.confirmed()
        assertTrue(adGuard.sent.isEmpty())
        assertEquals(AdGuardServerActionError.ChangedElsewhere, vm.importing.error)
        assertEquals("the new numbers", listOf(AdGuardSettingsChange.Entries(AdGuardSettingsPart.UserRules, 3, 1)), vm.importing.changes)
        vm.confirmed()
        assertEquals(Done(Import), vm.now.message)
        vm.undo()
        idle()
        assertEquals(listOf("||a^", "||b^", "||website^"), adGuard.stored.getValue("s1").rules())
    }

    @Test
    fun `a refusal stays in the question with its reason`() = runTest(dispatcher) {
        fun limit(field: String) = ApiResult.ServerFailure(400, listOf(ApiProblem("FIELD_REACHED_LIMIT", field)))
        val cases = listOf(
            refused to AdGuardServerActionError.BadFile,
            ApiResult.ServerFailure(413, emptyList()) to AdGuardServerActionError.BadFile,
            ApiResult.ServerFailure(500, emptyList()) to AdGuardServerActionError.Unknown,
            ApiResult.ServerFailure(404, emptyList()) to AdGuardServerActionError.Gone,
            ApiResult.ServerFailure(400, listOf(ApiProblem("INSUFFICIENT_LICENSE_TYPE", null))) to AdGuardServerActionError.PlanRequired,
            ApiResult.ServerFailure(400, listOf(ApiProblem("FIELD_WRONG_VALUE", "access_settings.blocked_clients[0]"))) to AdGuardServerActionError.BadFile,
            limit("access_settings.blocked_clients") to AdGuardServerActionError.AccessLimit,
            limit("user_rules_settings.rules") to AdGuardServerActionError.RuleLimit,
            offline to AdGuardServerActionError.Offline,
            lost to AdGuardServerActionError.Offline,
        )
        val vm = opened()
        adGuard.applies = false
        for ((answer, error) in cases) {
            adGuard.answer = answer
            vm.choose("""{"user_rules":["||a^","||b^","||c^"]}""")
            vm.confirmed()
            assertEquals("$answer", error, vm.importing.error)
            assertNull(vm.now.canUndo)
        }
        adGuard.answer = limit("user_rules_settings.rules")
        vm.choose("""{"user_rules":["||a^","||b^","! note"]}""")
        vm.confirmed()
        assertEquals(AdGuardServerActionError.CommentLimit, vm.importing.error)
    }

    // --- what really happened ---

    @Test
    fun `AdGuard's yes doesn't count when nothing changed`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.applies = false
        vm.choose(oneRule)
        vm.confirmed()
        assertEquals(AdGuardServerActionError.Unknown, vm.importing.error)
        assertNull(vm.now.canUndo)
    }

    @Test
    fun `an answer that got lost is looked up`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.answer = lost
        vm.choose(oneRule)
        vm.confirmed()
        assertEquals("it did happen", Done(Import), vm.now.message)
        vm.askReset()
        idle()
        vm.confirmed()
        assertEquals(Done(Reset), vm.now.message)
    }

    @Test
    fun `when neither answer nor read comes back it says so, and the way back stays`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        adGuard.answer = lost
        adGuard.reads += listOf(null, lost)
        vm.confirmed()
        assertEquals(AdGuardServerActionsMessage.Unsure, vm.now.message)
        assertEquals(Import, vm.now.canUndo)
        adGuard.answer = ApiResult.Success(Unit, 200)
        vm.undo()
        idle()
        assertEquals(listOf("||a^", "||b^"), adGuard.stored.getValue("s1").rules())
        assertEquals(Done(Undo), vm.now.message)
    }

    @Test
    fun `without a connection nothing is sent`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        adGuard.reads += offline
        vm.confirmed()
        assertEquals(AdGuardServerActionError.Offline, vm.importing.error)
        assertTrue(adGuard.sent.isEmpty())
    }

    // --- reset ---

    @Test
    fun `a reset names what goes, and can be undone`() = runTest(dispatcher) {
        val vm = opened()
        vm.askReset()
        idle()
        val question = vm.now.dialog as AdGuardServerActionsDialog.Reset
        assertEquals(AdGuardSettingsChange.Entries(AdGuardSettingsPart.UserRules, 2, 0), question.losses.first())
        assertTrue("links not used yet", question.linksStop)
        assertFalse("reset s1" in adGuard.calls)
        vm.confirmed()
        assertEquals(Done(Reset), vm.now.message)
        assertEquals(Reset, vm.now.canUndo)
        vm.undo()
        idle()
        assertEquals(listOf("||a^", "||b^"), adGuard.stored.getValue("s1").rules())
        assertEquals("one file, put back whole", plain.keySet(), adGuard.sent.single().keySet())
        assertNull(vm.now.canUndo)
    }

    @Test
    fun `resetting a server that is like new works too`() = runTest(dispatcher) {
        adGuard.stored["s1"] = fresh
        val vm = opened()
        vm.askReset()
        idle()
        assertTrue((vm.now.dialog as AdGuardServerActionsDialog.Reset).losses.isEmpty())
        vm.confirmed()
        assertEquals(Done(Reset), vm.now.message)
    }

    @Test
    fun `a server changed since the reset question is named again`() = runTest(dispatcher) {
        val vm = opened()
        vm.askReset()
        idle()
        adGuard.stored["s1"] = with("""{"user_rules":["||a^"],"blocked_clients":[],"allowed_clients":[]}""")
        vm.confirmed()
        assertFalse("reset s1" in adGuard.calls)
        assertEquals(AdGuardServerActionError.ChangedElsewhere, vm.now.dialog?.error)
        assertEquals(1, (vm.now.dialog as AdGuardServerActionsDialog.Reset).losses.first().before)
    }

    // --- undo ---

    @Test
    fun `undo never overwrites a later change`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        vm.confirmed()
        adGuard.stored["s1"] = with("""{"user_rules":["||new^","||later^"],"blocked_clients":[],"allowed_clients":[]}""")
        vm.undo()
        idle()
        assertEquals(listOf("||new^", "||later^"), adGuard.stored.getValue("s1").rules())
        assertEquals(Failed(Undo, AdGuardServerActionError.ChangedElsewhere), vm.now.message)
        assertNull(vm.now.canUndo)
    }

    @Test
    fun `undo that didn't get through can be tried again`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        vm.confirmed()
        adGuard.reads += offline
        vm.undo()
        idle()
        assertEquals(Failed(Undo, AdGuardServerActionError.Offline), vm.now.message)
        assertEquals(Import, vm.now.canUndo)
        vm.undo()
        idle()
        assertEquals(Done(Undo), vm.now.message)
    }

    @Test
    fun `undo of a change that never happened has nothing to do`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        adGuard.applies = false
        adGuard.answer = lost
        adGuard.reads += listOf(null, lost)
        vm.confirmed()
        assertEquals(AdGuardServerActionsMessage.Unsure, vm.now.message)
        vm.undo()
        idle()
        assertEquals(Done(Undo), vm.now.message)
        assertEquals("nothing sent for it", 1, adGuard.sent.size)
        assertNull(vm.now.canUndo)
    }

    @Test
    fun `undo asks when what it brings back would lock out`() = runTest(dispatcher) {
        adGuard.stored["s1"] = with("""{"user_rules":["||adguard-dns.io^"],"blocked_clients":[],"allowed_clients":[]}""")
        val vm = opened()
        vm.choose(oneRule)
        vm.confirmed()
        vm.undo()
        idle()
        assertEquals(AdGuardImportRisk.LocksOut(AdGuardAccessRisk.AdGuardItself), vm.now.asking)
        assertEquals(1, adGuard.sent.size)
        vm.dismissRisk()
        assertEquals("still possible", Import, vm.now.canUndo)
        vm.undo()
        idle()
        vm.confirmRisk()
        idle()
        assertEquals(listOf("||adguard-dns.io^"), adGuard.stored.getValue("s1").rules())
        assertEquals(Done(Undo), vm.now.message)
    }

    @Test
    fun `undo that wakes an own blocklist adds the exception that was ticked`() = runTest(dispatcher) {
        adGuard.stored["s1"] = with("""{"user_rules":["||a^"],"filter_list":[{"filter_id":"custom_1","enabled":true}],"blocked_clients":[],"allowed_clients":[]}""")
        val vm = opened()
        vm.askReset()
        idle()
        vm.confirmed()
        vm.undo()
        idle()
        assertEquals(AdGuardImportRisk.OwnList(AdGuardExceptionOffer.Offered), vm.now.asking)
        vm.confirmRisk(withException = true)
        idle()
        assertEquals(listOf(KEEP_ADGUARD_OPEN, "||a^"), adGuard.stored.getValue("s1").rules())
        assertEquals(Done(Undo), vm.now.message)
    }

    @Test
    fun `undo never overwrites a later change, also when the last read had failed`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        adGuard.reads += listOf(null, lost)
        vm.confirmed()
        assertEquals(Import, vm.now.canUndo)
        val later = with("""{"user_rules":["||new^","||later^"],"blocked_clients":[],"allowed_clients":[]}""").also { adGuard.stored["s1"] = it }
        vm.undo()
        idle()
        assertEquals(Failed(Undo, AdGuardServerActionError.ChangedElsewhere), vm.now.message)
        assertEquals(later, adGuard.stored["s1"])

        vm.askReset()
        idle()
        adGuard.reads += listOf(null, lost)
        vm.confirmed()
        assertEquals(Reset, vm.now.canUndo)
        adGuard.stored["s1"] = fresh.deepCopy().apply { add("user_rules", obj("""{"r":["||mine^"]}""").get("r")) }
        vm.undo()
        idle()
        assertEquals("what was added after the reset", listOf("||mine^"), adGuard.stored.getValue("s1").rules())
        assertEquals(Failed(Undo, AdGuardServerActionError.ChangedElsewhere), vm.now.message)
    }

    @Test
    fun `undo works after a reset whose last read failed`() = runTest(dispatcher) {
        val vm = opened()
        vm.askReset()
        idle()
        adGuard.reads += listOf(null, lost)
        vm.confirmed()
        vm.undo()
        idle()
        assertEquals(listOf("||a^", "||b^"), adGuard.stored.getValue("s1").rules())
    }

    @Test
    fun `undo that can't look first changes nothing`() = runTest(dispatcher) {
        adGuard.stored["s1"] = with("""{"user_rules":["||adguard-dns.io^"],"blocked_clients":[],"allowed_clients":[]}""")
        val vm = opened()
        vm.choose(oneRule)
        vm.confirmed()
        adGuard.reads += offline
        vm.undo()
        idle()
        assertEquals("not without the question", 1, adGuard.sent.size)
        assertEquals(Failed(Undo, AdGuardServerActionError.Offline), vm.now.message)
        assertEquals(Import, vm.now.canUndo)
    }

    @Test
    fun `an import that ends automatic connection says what that means`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose("""{"auto_connect_devices_enabled":false}""")
        assertTrue(vm.importing.linksStop)
        vm.dismiss()
        vm.choose(oneRule)
        assertFalse(vm.importing.linksStop)
    }

    // --- remove all devices ---

    private val AdGuardServerActionsViewModel.removing get() = now.dialog as AdGuardServerActionsDialog.RemoveDevices

    private fun AdGuardServerActionsViewModel.askRemove() {
        askRemoveDevices()
        idle()
    }

    @Test
    fun `the question names the devices, and removes them after the answer`() = runTest(dispatcher) {
        val vm = opened()
        vm.askRemove()
        assertEquals(listOf("TV", "Tablet"), vm.removing.names)
        assertNull(vm.removing.phone)
        assertFalse(vm.removing.comeBack)
        assertFalse("remove s1" in adGuard.calls)
        vm.confirmed()
        assertEquals(1, adGuard.calls.count { it == "remove s1" })
        assertNull(vm.now.dialog)
        assertEquals(Done(AdGuardServerAction.RemoveDevices), vm.now.message)
        assertNull("nothing to undo here", vm.now.canUndo)
        vm.askRemove()
        assertEquals("none left", AdGuardServerActionsMessage.NoDevices, vm.now.message)
        assertNull(vm.now.dialog)
    }

    @Test
    fun `this phone's device is named, only while the phone uses the account`() = runTest(dispatcher) {
        val vm = opened()
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "D2.d.adguard-dns.com")
        idle()
        vm.askRemove()
        assertEquals("Tablet", vm.removing.phone)
        vm.dismiss()
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = false, savedHost = "d2.d.adguard-dns.com")
        idle()
        vm.askRemove()
        assertNull(vm.removing.phone)
    }

    @Test
    fun `devices with a link come back while automatic connection is on`() = runTest(dispatcher) {
        adGuard.devices = listOf(device("d3", "Kitchen", host = "adr-s1-kitchen.d.adguard-dns.com"))
        val vm = opened()
        phone.value = AdGuardPhoneSetting(providerIsAdGuardAccount = true, savedHost = "adr-s1-kitchen.d.adguard-dns.com")
        idle()
        vm.askRemove()
        assertTrue(vm.removing.comeBack)
        assertNull("this phone comes back too, so it isn't left without filtering", vm.removing.phone)
        vm.dismiss()
        adGuard.stored["s1"] = with("""{"auto_connect_devices_enabled":false}""")
        vm.askRemove()
        assertFalse(vm.removing.comeBack)
        assertEquals("now it is", "Kitchen", vm.removing.phone)
    }

    @Test
    fun `a device added since the question isn't removed without a word`() = runTest(dispatcher) {
        val vm = opened()
        vm.askRemove()
        adGuard.devices += device("d9", "Laptop")
        vm.confirmed()
        assertFalse("remove s1" in adGuard.calls)
        assertEquals(listOf("TV", "Tablet", "Laptop"), vm.removing.names)
        assertEquals(AdGuardServerActionError.ChangedElsewhere, vm.removing.error)
        vm.confirmed()
        assertEquals(Done(AdGuardServerAction.RemoveDevices), vm.now.message)
    }

    @Test
    fun `one that went meanwhile doesn't matter`() = runTest(dispatcher) {
        val vm = opened()
        vm.askRemove()
        adGuard.devices = adGuard.devices.drop(1)
        vm.confirmed()
        assertEquals(Done(AdGuardServerAction.RemoveDevices), vm.now.message)
    }

    @Test
    fun `what the devices say counts, not AdGuard's answer`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.applies = false
        vm.askRemove()
        vm.confirmed()
        assertEquals("a yes, and all still there", AdGuardServerActionError.Unknown, vm.removing.error)
        adGuard.applies = true
        adGuard.answer = lost
        vm.confirmed()
        assertEquals("no answer, and all gone", Done(AdGuardServerAction.RemoveDevices), vm.now.message)
    }

    @Test
    fun `removing without an answer and without a look says so`() = runTest(dispatcher) {
        val vm = opened()
        vm.askRemove()
        adGuard.answer = lost
        adGuard.deviceReads += listOf(null, lost)
        vm.confirmed()
        assertEquals(AdGuardServerActionsMessage.UnsureRemoved, vm.now.message)
        assertNull(vm.now.dialog)
    }

    @Test
    fun `without a connection there is no question, and nothing is removed`() = runTest(dispatcher) {
        val vm = opened()
        adGuard.deviceReads += offline
        vm.askRemove()
        assertEquals(Failed(AdGuardServerAction.RemoveDevices, AdGuardServerActionError.Offline), vm.now.message)
        adGuard.reads += offline
        vm.askRemove()
        assertEquals(Failed(AdGuardServerAction.RemoveDevices, AdGuardServerActionError.Offline), vm.now.message)
        vm.askRemove()
        adGuard.deviceReads += offline
        vm.confirmed()
        assertEquals(AdGuardServerActionError.Offline, vm.removing.error)
        assertFalse("remove s1" in adGuard.calls)
    }

    @Test
    fun `an import can still be undone after the devices are gone`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        vm.confirmed()
        vm.askRemove()
        vm.confirmed()
        assertEquals(Import, vm.now.canUndo)
        vm.undo()
        idle()
        assertEquals(listOf("||a^", "||b^"), adGuard.stored.getValue("s1").rules())
    }

    // --- one at a time, one server ---

    @Test
    fun `a second tap does nothing while the first runs`() = runTest(dispatcher) {
        val vm = opened()
        vm.choose(oneRule)
        val gate = CompletableDeferred<Unit>().also { adGuard.gate = it }
        vm.confirm()
        vm.confirm()
        idle()
        vm.askReset()
        vm.dismiss()
        assertNotNull("the question can't be closed while AdGuard is at it", vm.now.dialog)
        gate.complete(Unit)
        idle()
        assertEquals(1, adGuard.calls.count { it.startsWith("import") })
        assertNull(vm.now.dialog)
    }

    @Test
    fun `another server drops everything about the one before`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = model(accounts)
        vm.choose(oneRule)
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        idle()
        assertNull("no question about s1 that would then change s2", vm.now.dialog)
        assertEquals("Kids", vm.now.account?.profileName)

        accounts.setProfile(AccountId("id-1"), "s1", "Main")
        idle()
        vm.choose(oneRule)
        val gate = CompletableDeferred<Unit>().also { adGuard.gate = it }
        vm.confirm()
        idle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        idle()
        gate.complete(Unit)
        idle()
        assertNull("the answer for s1 isn't shown on s2", vm.now.message)
        assertNull(vm.now.canUndo)
        assertTrue(vm.now.canStart)
        assertEquals(listOf("import s1"), adGuard.calls.filter { it.startsWith("import") })
    }

    @Test
    fun `a question still being prepared doesn't open on another server`() = runTest(dispatcher) {
        val accounts = accounts()
        val vm = model(accounts)
        val gate = CompletableDeferred<Unit>().also { adGuard.readGate = it }
        vm.askReset()
        idle()
        accounts.setProfile(AccountId("id-1"), "s2", "Kids")
        idle()
        assertTrue("s2 needn't wait for s1", vm.now.canStart)
        gate.complete(Unit)
        idle()
        assertNull("a reset of s1, asked and confirmed on s2", vm.now.dialog)
    }

    @Test
    fun `it waits for another page's change to this server`() = runTest(dispatcher) {
        val vm = opened()
        val other = CompletableDeferred<Unit>()
        launch { writes.run(AccountId("id-1"), "s1") { other.await() } }
        idle()
        vm.exportTo("place")
        idle()
        assertEquals(emptyList<String>(), adGuard.calls)
        other.complete(Unit)
        idle()
        assertEquals(listOf("read s1"), adGuard.calls)
    }

    @Test
    fun `a message goes when it was shown, a newer one stays`() = runTest(dispatcher) {
        val vm = opened()
        vm.say(AdGuardServerActionsMessage.NoFileApp)
        val first = requireNotNull(vm.now.message)
        vm.exportTo("place")
        idle()
        vm.consumeMessage(first)
        assertEquals(Done(Export), vm.now.message)
        vm.consumeMessage(requireNotNull(vm.now.message))
        assertNull(vm.now.message)
    }
}
