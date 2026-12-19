package org.rafee_m.dnshub.data.adguard.settings

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.AdGuardDnsServerSettingsDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The one way the app changes a list in a server's settings (plan 2026-12-18-adguard-settings-snapshot-and-list-
 * writes, Task 2). AdGuard replaces a list with what is sent (docs/API.md §3.5, live 2026-12-18), so every body here
 * must be the complete list as AdGuard stores it now plus the one change, and nothing may be sent when the app doesn't
 * know the list whole.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdGuardServerListEditTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi
    private val writes = AdGuardServerWrites()
    private val alice = AccountId("alice")
    private val registry = AdGuardSettingRegistry

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        // No silent retry: a dropped connection must reach the code as the network failure it is, not as the next
        // queued answer.
        val client = OkHttpClient.Builder().retryOnConnectionFailure(false).build()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AdGuardApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    }

    // Dropped after the request: DISCONNECT_AT_START only acts on a new connection, and these calls reuse one.
    private fun enqueueDisconnect() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
    }

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    private fun rules(vararg rules: String) =
        """{"user_rules_settings":{"enabled":true,"rules":[${rules.joinToString(",") { "\"$it\"" }}]}}"""

    private fun assertBody(expected: String, request: RecordedRequest) {
        assertEquals("PUT", request.method)
        assertEquals("/oapi/v1/dns_servers/s1/settings", request.requestUrl?.encodedPath)
        assertEquals(JsonParser.parseString(expected), JsonParser.parseString(request.body.readUtf8()))
    }

    private suspend fun <E> edit(list: AdGuardListSetting<E>, edit: (List<E>) -> List<E>?) =
        api.editServerList(writes, alice, "s1", list, edit)

    @Test
    fun `adding a rule reads fresh, sends the complete list, then reads again`() = runTest {
        enqueue(rules("a", "b", "c"))
        enqueue("")
        enqueue(rules("a", "b", "c", "d"))
        var given: List<String>? = null

        val outcome = edit(registry.userRules) { given = it; it + "d" }

        assertEquals(listOf("a", "b", "c"), given)
        val read = taken()
        assertEquals("GET", read.method)
        assertEquals("/oapi/v1/dns_servers/s1/settings", read.requestUrl?.encodedPath)
        assertBody("""{"user_rules_settings":{"rules":["a","b","c","d"]}}""", taken())
        assertEquals("GET", taken().method)
        assertEquals(3, server.requestCount)
        outcome as AdGuardListEdit.Written
        assertTrue(outcome.write is ApiResult.Success)
        assertEquals(listOf("a", "b", "c", "d"), registry.userRules.read((outcome.reread as ApiResult.Success).value))
        assertTrue(outcome.applied)
    }

    @Test
    fun `a read without the list sends nothing and never calls the edit`() = runTest {
        enqueue("""{"protection_enabled":true}""")
        enqueue("""{"user_rules_settings":{"enabled":true,"rules_count":3}}""")
        var called = false

        val noSection = edit(registry.userRules) { called = true; it + "d" }
        val noField = edit(registry.userRules) { called = true; it + "d" }

        assertEquals(AdGuardListEdit.ListUnknown, noSection)
        assertEquals(AdGuardListEdit.ListUnknown, noField)
        assertEquals(false, called)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a read with an entry the app can't send back sends nothing`() = runTest {
        enqueue("""{"user_rules_settings":{"rules":["a",null]}}""")
        enqueue("""{"filter_lists_settings":{"filter_list":[{"filter_id":"a","enabled":true},{"enabled":true}]}}""")

        assertEquals(AdGuardListEdit.ListUnknown, edit(registry.userRules) { it + "d" })
        assertEquals(
            AdGuardListEdit.ListUnknown,
            edit(registry.filterLists) { it + AdGuardListEntry("peter_lowe_list", enabled = true) },
        )
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `an edit that changes nothing sends nothing`() = runTest {
        enqueue(rules("a"))
        enqueue(rules("a"))

        assertEquals(AdGuardListEdit.Unchanged(listOf("a")), edit(registry.userRules) { it })
        assertEquals(AdGuardListEdit.Unchanged(listOf("a")), edit(registry.userRules) { it - "not there" })
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a failed read sends nothing and carries its result`() = runTest {
        enqueue("", code = 401)
        enqueue("""{"message":"Not found","status":404}""", code = 404)
        enqueue("{not json")
        enqueueDisconnect()

        val refused = edit(registry.userRules) { it + "d" }
        val gone = edit(registry.userRules) { it + "d" }
        val garbled = edit(registry.userRules) { it + "d" }
        val offline = edit(registry.userRules) { it + "d" }

        assertEquals(401, ((refused as AdGuardListEdit.ReadFailed).result as ApiResult.ServerFailure).status)
        assertEquals(404, ((gone as AdGuardListEdit.ReadFailed).result as ApiResult.ServerFailure).status)
        assertTrue((garbled as AdGuardListEdit.ReadFailed).result is ApiResult.SerializationFailure)
        val offlineResult = (offline as AdGuardListEdit.ReadFailed).result
        assertTrue(offlineResult.toString(), offlineResult is ApiResult.NetworkFailure)
        repeat(4) { assertEquals("GET", taken().method) }
    }

    @Test
    fun `blocklists and blocked services go back whole, each with its own key`() = runTest {
        enqueue(
            """{"filter_lists_settings":{"enabled":true,"filter_list":[
               {"filter_id":"adguard_dns_filter","enabled":true},{"filter_id":"custom_123","enabled":false}]}}""",
        )
        enqueue("")
        enqueue("{}")
        enqueue(
            """{"parental_control_settings":{"blocked_services":[{"id":"4chan","enabled":false},
               {"id":"9gag","enabled":true},{"id":"tiktok","enabled":false}]}}""",
        )
        enqueue("")
        enqueue("{}")

        edit(registry.filterLists) { it + AdGuardListEntry("peter_lowe_list", enabled = true) }
        edit(registry.blockedServices) { list ->
            list.map { if (it.id == "tiktok") it.copy(enabled = true) else it }
        }

        taken()
        assertBody(
            """{"filter_lists_settings":{"filter_list":[{"filter_id":"adguard_dns_filter","enabled":true},
               {"filter_id":"custom_123","enabled":false},{"filter_id":"peter_lowe_list","enabled":true}]}}""",
            taken(),
        )
        taken()
        taken()
        assertBody(
            """{"parental_control_settings":{"blocked_services":[{"id":"4chan","enabled":false},
               {"id":"9gag","enabled":true},{"id":"tiktok","enabled":true}]}}""",
            taken(),
        )
    }

    @Test
    fun `an access list goes back alone, without its sibling lists or switches`() = runTest {
        enqueue(
            """{"access_settings":{"enabled":true,"allowed_clients":["10.0.0.0/8"],"blocked_clients":["5.6.7.8"],
               "blocked_domain_rules":["x.example"],"block_known_scanners":true}}""",
        )
        enqueue("")
        enqueue("{}")

        val outcome = edit(registry.blockedClients) { it + "1.2.3.4" } as AdGuardListEdit.Written

        taken()
        assertBody("""{"access_settings":{"blocked_clients":["5.6.7.8","1.2.3.4"]}}""", taken())
        // The re-read ({}) lacks the list, so the accepted write decides.
        assertEquals(true, outcome.applied)
    }

    @Test
    fun `a refused write whose re-read lacks the list is not applied`() = runTest {
        enqueue(rules("a"))
        enqueue("", code = 400)
        enqueue("{}")

        val outcome = edit(registry.userRules) { it + "b" } as AdGuardListEdit.Written

        assertEquals(false, outcome.applied)
    }

    @Test
    fun `a write whose answer was lost but shows in the re-read is applied`() = runTest {
        enqueue(rules("a"))
        enqueueDisconnect()
        enqueue(rules("a", "b"))

        val outcome = edit(registry.userRules) { it + "b" } as AdGuardListEdit.Written

        assertTrue(outcome.write.toString(), outcome.write is ApiResult.NetworkFailure)
        assertEquals(true, outcome.applied)
    }

    @Test
    fun `an edit that refuses sends nothing and returns the fresh list`() = runTest {
        enqueue(rules("a", "c"))

        val outcome = edit(registry.userRules) { fresh ->
            if ("b" in fresh) fresh.map { if (it == "b") "b2" else it } else null
        }

        assertEquals(AdGuardListEdit.Refused(listOf("a", "c")), outcome)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a refused write whose re-read shows the old list is not applied`() = runTest {
        enqueue(rules("a"))
        enqueue("""{"error_code":"BAD_REQUEST","fields":[]}""", code = 400)
        enqueue(rules("a"))

        val outcome = edit(registry.userRules) { it + "b" } as AdGuardListEdit.Written

        assertEquals(400, (outcome.write as ApiResult.ServerFailure).status)
        assertTrue(outcome.reread is ApiResult.Success)
        assertEquals(false, outcome.applied)
    }

    @Test
    fun `a write that answered 500 but shows in the re-read is applied`() = runTest {
        enqueue(rules("a"))
        enqueue("", code = 500)
        enqueue(rules("a", "b"))

        val outcome = edit(registry.userRules) { it + "b" } as AdGuardListEdit.Written

        assertTrue(outcome.write is ApiResult.ServerFailure)
        assertEquals(true, outcome.applied)
    }

    @Test
    fun `when the re-read fails, the write's status decides`() = runTest {
        enqueue(rules("a"))
        enqueue("")
        enqueue("", code = 500)
        enqueue(rules("a"))
        enqueue("", code = 400)
        enqueueDisconnect()

        val accepted = edit(registry.userRules) { it + "b" } as AdGuardListEdit.Written
        val refused = edit(registry.userRules) { it + "b" } as AdGuardListEdit.Written

        assertEquals(500, (accepted.reread as ApiResult.ServerFailure).status)
        assertEquals(true, accepted.applied)
        assertTrue(refused.reread is ApiResult.NetworkFailure)
        assertEquals(false, refused.applied)
    }

    @Test
    fun `blocked services stay applied when AdGuard's catalog grew between the reads`() = runTest {
        enqueue(
            """{"parental_control_settings":{"blocked_services":[{"id":"a","enabled":false},
               {"id":"b","enabled":false}]}}""",
        )
        enqueue("")
        enqueue(
            """{"parental_control_settings":{"blocked_services":[{"id":"a","enabled":false},{"id":"b","enabled":true},
               {"id":"c","enabled":false}]}}""",
        )

        val outcome = edit(registry.blockedServices) { list ->
            list.map { if (it.id == "b") it.copy(enabled = true) else it }
        } as AdGuardListEdit.Written

        assertEquals(true, outcome.applied)
    }

    @Test
    fun `an edit that only reorders or drops a duplicate is applied only if the re-read equals what was sent`() =
        runTest {
            enqueue(rules("a", "b"))
            enqueue("")
            enqueue(rules("a", "b"))
            enqueue(rules("a", "a"))
            enqueue("")
            enqueue(rules("a", "a"))
            enqueue(rules("a", "b"))
            enqueue("")
            enqueue(rules("b", "a"))

            val reorderLost = edit(registry.userRules) { it.reversed() } as AdGuardListEdit.Written
            val duplicateLost = edit(registry.userRules) { it.drop(1) } as AdGuardListEdit.Written
            val reorderKept = edit(registry.userRules) { it.reversed() } as AdGuardListEdit.Written

            assertEquals(false, reorderLost.applied)
            assertEquals(false, duplicateLost.applied)
            assertEquals(true, reorderKept.applied)
        }

    @Test
    fun `a second edit of the server reads only after the first one's re-read, so both land`() = runTest {
        // The calls are faked so the first edit's write and re-read can be held open without a real clock (CLAUDE.md
        // §10). Each edit gets its own tagged calls, so the log shows whose read ran when.
        var stored = emptyList<String>()
        val events = mutableListOf<String>()
        val firstWriteMayEnd = CompletableDeferred<Unit>()
        val firstRereadMayEnd = CompletableDeferred<Unit>()
        fun calls(tag: String, holdWrite: CompletableDeferred<Unit>?, holdReread: CompletableDeferred<Unit>?) =
            object {
                var reads = 0
                val read: suspend () -> ApiResult<AdGuardServerSettingsSnapshot> = {
                    reads++
                    if (reads == 2) holdReread?.await()
                    events += "$tag read $stored"
                    val rules = AdGuardServerSettingsSnapshot.UserRules(rules = stored)
                    ApiResult.Success(AdGuardServerSettingsSnapshot(userRules = rules), 200)
                }
                val write: suspend (JsonObject) -> ApiResult<Unit> = { body ->
                    holdWrite?.await()
                    stored = body.getAsJsonObject("user_rules_settings").getAsJsonArray("rules").map { it.asString }
                    events += "$tag write $stored"
                    ApiResult.Success(Unit, 200)
                }
            }
        val a = calls("A", firstWriteMayEnd, firstRereadMayEnd)
        val b = calls("B", null, null)

        launch { editList(writes, alice, "s1", registry.userRules, { it + "x" }, a.read, a.write) }
        launch { editList(writes, alice, "s1", registry.userRules, { it + "y" }, b.read, b.write) }
        runCurrent()
        assertEquals(listOf("A read []"), events)

        firstWriteMayEnd.complete(Unit)
        runCurrent()
        assertEquals(listOf("A read []", "A write [x]"), events)

        firstRereadMayEnd.complete(Unit)
        runCurrent()
        assertEquals(
            listOf("A read []", "A write [x]", "A read [x]", "B read [x]", "B write [x, y]", "B read [x, y]"),
            events,
        )
        assertEquals(listOf("x", "y"), stored)
    }

    @Test
    fun `every list row writes only its own list, and reads back what it wrote`() {
        val strings =
            listOf(registry.userRules, registry.allowedClients, registry.blockedClients, registry.blockedDomainRules)
        val entries = listOf(registry.filterLists, registry.blockedServices)
        // The pause schedule (Slice 8.7) sits three levels deep; AdGuardParentalSettingsTest checks its body and round trip.
        assertEquals((strings + entries + registry.pauseSchedule).toSet(), registry.lists.toSet())

        val someStrings = listOf("b", "a")
        val someEntries = listOf(AdGuardListEntry("b", enabled = true), AdGuardListEntry("a", enabled = false))
        strings.forEach { assertRoundTrip(it, someStrings) }
        entries.forEach { assertRoundTrip(it, someEntries) }
    }

    private fun <E> assertRoundTrip(list: AdGuardListSetting<E>, value: List<E>) {
        val body = list.body(value)
        assertEquals(list.id.value, setOf(list.section), body.keySet())
        assertEquals(list.id.value, setOf(list.field), body.getAsJsonObject(list.section).keySet())
        val echoed = Gson().fromJson(body, AdGuardDnsServerSettingsDto::class.java).toSnapshot()
        assertEquals(list.id.value, value, list.read(echoed))
    }

    @Test
    fun `every setting and list has its own id`() {
        val ids = registry.all.map { it.id } + registry.lists.map { it.id }

        assertEquals(ids.distinct(), ids)
    }
}
