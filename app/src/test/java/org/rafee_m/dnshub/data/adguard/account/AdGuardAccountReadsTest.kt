package org.rafee_m.dnshub.data.adguard.account

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The account reads the sign-in and the account page use (plan 2026-12-01-adguard-sign-in-and-account, Task 1),
 * against MockWebServer with the scrubbed real answers in `src/test/resources/adguard/official/` (2026-11-28) and
 * the API-key behaviour seen live on 2026-12-01 (`user.email` is null with an API key).
 */
class AdGuardAccountReadsTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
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

    private fun enqueueFixture(name: String) = enqueue(adGuardFixture("official/$name"))

    private fun path(): String = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
        .requestUrl.let { url -> requireNotNull(url).encodedPath + (url.encodedQuery?.let { "?$it" } ?: "") }

    /** The overview asks for limits and licence in parallel, so answers are chosen by path, not by order. */
    private fun answerByPath(vararg answers: Pair<String, MockResponse>) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                answers.firstOrNull { request.path == it.first }?.second ?: MockResponse().setResponseCode(404)
        }
    }

    private fun ok(fixture: String) = MockResponse().setResponseCode(200).setBody(adGuardFixture("official/$fixture"))

    private fun status(code: Int) = MockResponse().setResponseCode(code)

    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success<T>).value

    @Test
    fun `uses the user e-mail when present`() = runTest {
        enqueueFixture("user.json")

        assertEquals("user@example.com", api.signInEmail().value())
        assertEquals("/oapi/v1/user", path())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `falls back to the owner e-mail of accounts when user has none`() = runTest {
        enqueue("""{"email":null}""")
        enqueue(
            """[{"account_id":7,"owner_email":"team@example.com","access_level":"ADMIN"},
               {"account_id":1,"owner_email":"me@example.com","access_level":"OWNER"}]""",
        )

        assertEquals("me@example.com", api.signInEmail().value())
        assertEquals("/oapi/v1/user", path())
        assertEquals("/oapi/v1/accounts", path())
    }

    @Test
    fun `no e-mail anywhere is a success without e-mail`() = runTest {
        enqueue("""{"email":null}""")
        enqueue("""[]""")

        assertNull(api.signInEmail().value())
    }

    @Test
    fun `a 401 is returned as a server failure`() = runTest {
        enqueue("", code = 401)

        val result = api.signInEmail()

        assertTrue(result is ApiResult.ServerFailure && result.status == 401)
    }

    @Test
    fun `the list says which server filters nothing`() = runTest {
        fun server(id: String, rulesOn: Boolean) = """{"id":"$id","name":"$id","settings":{"protection_enabled":true,
            "safebrowsing_settings":{"enabled":false},"filter_lists_settings":{"enabled":false,"filter_list":[]},
            "parental_control_settings":{"enabled":false},"user_rules_settings":{"enabled":$rulesOn,"rules":[],"rules_count":2}}}"""
        enqueue("""{"items":[${server("a", rulesOn = false)},${server("b", rulesOn = true)},{"id":"c","name":"c"}]}""")

        assertEquals(listOf(true, false, false), api.allServers().value().map { it.filtersNothing })
    }

    @Test
    fun `servers follow the page cursor and put the default first`() = runTest {
        enqueue(
            """{"items":[{"id":"b","name":"Kids","default":false,"devices_count":1,
               "settings":{"protection_enabled":false}}],
               "navigation":{"next":{"page_cursor":"c2"}}}""",
        )
        enqueue(
            """{"items":[{"id":"a","name":"Default","default":true,"devices_count":2,
               "settings":{"protection_enabled":true}},
               {"id":"c","name":"Guests","default":false}],"navigation":{"next":null}}""",
        )

        val servers = api.allServers().value()

        assertEquals(listOf("a", "c", "b"), servers.map { it.id })
        assertEquals(AdGuardServer("a", "Default", isDefault = true, devicesCount = 2, protectionEnabled = true), servers[0])
        assertEquals(0, servers[1].devicesCount)
        assertEquals("not said is not off", listOf(true, null, false), servers.map { it.protectionEnabled })
        assertEquals("/oapi/v2/dns_servers", path())
        assertEquals("/oapi/v2/dns_servers?cursor=c2", path())
    }

    @Test
    fun `a server without id is skipped and a blank name gets the id`() = runTest {
        enqueue("""{"items":[{"name":"Ghost"},{"id":"x1","name":"  "}],"navigation":{}}""")

        val servers = api.allServers().value()

        assertEquals(listOf("x1"), servers.map { it.id })
        assertEquals("x1", servers.single().name)
    }

    @Test
    fun `server paging stops at the page limit`() = runTest {
        repeat(3) { enqueue("""{"items":[{"id":"s$it","name":"S$it"}],"navigation":{"next":{"page_cursor":"n$it"}}}""") }

        val servers = api.allServers(maxPages = 2).value()

        assertEquals(2, servers.size)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a failing page fails the whole list`() = runTest {
        enqueue("""{"items":[{"id":"a","name":"A"}],"navigation":{"next":{"page_cursor":"n"}}}""")
        enqueue("", code = 500)

        assertTrue(api.allServers() is ApiResult.ServerFailure)
    }

    @Test
    fun `overview maps every limit and the licence`() = runTest {
        answerByPath(
            "/oapi/v1/account/limits" to ok("account_limits.json"),
            "/oapi/v1/account/license" to ok("account_license.json"),
        )

        val overview = api.accountOverview().value()

        assertEquals(AdGuardPlan(type = "STARTER", status = "VALID"), overview.plan)
        assertEquals(AdGuardUsage(829, 300_000), overview.requests)
        assertEquals(AdGuardUsage(2, 5), overview.devices)
        assertEquals(AdGuardUsage(1, 2), overview.servers)
        assertEquals(AdGuardUsage(0, 100), overview.userRules)
        assertEquals(AdGuardUsage(0, 100), overview.accessRules)
        assertEquals(AdGuardUsage(0, 0), overview.dedicatedIpv4)
    }

    @Test
    fun `overview without licence still succeeds`() = runTest {
        answerByPath(
            "/oapi/v1/account/limits" to ok("account_limits.json"),
            "/oapi/v1/account/license" to status(403),
        )

        val overview = api.accountOverview().value()

        assertEquals(AdGuardPlan(type = null, status = null), overview.plan)
        assertEquals(AdGuardUsage(2, 5), overview.devices)
    }

    @Test
    fun `overview fails when the limits fail`() = runTest {
        answerByPath(
            "/oapi/v1/account/limits" to status(401),
            "/oapi/v1/account/license" to ok("account_license.json"),
        )

        assertTrue(api.accountOverview() is ApiResult.ServerFailure)
    }

    // --- the user rules counter (plan 2026-12-18-adguard-user-rules, Task 4) ---

    @Test
    fun `the month's requests in one request`() = runTest {
        server.enqueue(MockResponse().setBody("""{"requests":{"used":317,"limit":300000}}"""))
        assertEquals(AdGuardUsage(317, 300_000), api.requestUsage().value())
        assertEquals("/oapi/v1/account/limits", server.takeRequest(1, TimeUnit.SECONDS)?.path)
        assertEquals(1, server.requestCount)
        server.enqueue(MockResponse().setBody("{}"))
        assertNull("AdGuard didn't say", api.requestUsage().value())
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(500, (api.requestUsage() as ApiResult.ServerFailure).status)
    }

    @Test
    fun `the rule counter reads the account's limits`() = runTest {
        enqueueFixture("account_limits.json")

        val usage = api.userRulesUsage().value()

        assertEquals("/oapi/v1/account/limits", path())
        assertEquals(AdGuardRulesUsage(rules = AdGuardUsage(used = 0, limit = 100), servers = 1), usage)
    }

    @Test
    fun `the rule counter without user rules in the answer is unreadable`() = runTest {
        enqueue("""{"dns_servers":{"used":2,"limit":2}}""")

        assertTrue(api.userRulesUsage() is ApiResult.SerializationFailure)
    }

    @Test
    fun `the rule counter keeps the rules when the server count is missing`() = runTest {
        enqueue("""{"user_rules":{"used":3,"limit":100}}""")

        assertEquals(AdGuardRulesUsage(AdGuardUsage(3, 100), servers = null), api.userRulesUsage().value())
    }

    @Test
    fun `the rule counter passes failures on`() = runTest {
        enqueue("", code = 401)
        assertEquals(401, (api.userRulesUsage() as ApiResult.ServerFailure).status)

        enqueue("not json")
        assertTrue(api.userRulesUsage() is ApiResult.SerializationFailure)

        server.shutdown()
        assertTrue(api.userRulesUsage() is ApiResult.NetworkFailure)
    }

    @Test
    fun `the access counter reads its own limit`() = runTest {
        enqueue("""{"access_rules":{"used":5,"limit":100},"user_rules":{"used":3,"limit":7},"dns_servers":{"used":2,"limit":2}}""")

        assertEquals(AdGuardRulesUsage(AdGuardUsage(5, 100), servers = 2), api.accessRulesUsage().value())
        assertEquals("/oapi/v1/account/limits", path())
    }

    @Test
    fun `the access counter is unreadable without its limit, and passes failures on`() = runTest {
        enqueue("""{"user_rules":{"used":3,"limit":100}}""")
        assertTrue(api.accessRulesUsage() is ApiResult.SerializationFailure)

        enqueue("", code = 403)
        assertEquals(403, (api.accessRulesUsage() as ApiResult.ServerFailure).status)

        server.shutdown()
        assertTrue(api.accessRulesUsage() is ApiResult.NetworkFailure)
    }

    private fun serverWithLists(id: String, vararg lists: String) = """{"id":"$id","name":"$id","settings":{"protection_enabled":true,
        "safebrowsing_settings":{"enabled":false},"parental_control_settings":{"enabled":false},
        "user_rules_settings":{"enabled":false,"rules":[],"rules_count":0},
        "filter_lists_settings":{"enabled":true,"filter_list":[${lists.joinToString(",") { """{"filter_id":"$it","enabled":true}""" }}]}}}"""

    private val ownLists = """{"items":[
        {"filter_id":"custom_1","type":"CUSTOM","name":"Big","custom":{"sync_status":"NORMAL","availability_status":"OVER_LIMIT"}},
        {"filter_id":"custom_2","type":"CUSTOM","name":"Small","custom":{"sync_status":"NORMAL","availability_status":"AVAILABLE"}}]}"""

    @Test
    fun `an own list over the limit doesn't count as a filter`() = runTest {
        enqueue("""{"items":[${serverWithLists("a", "custom_1")},${serverWithLists("b", "custom_1", "custom_2")}]}""")
        enqueue(ownLists)

        val servers = api.allServers().value()

        assertEquals(listOf(true, false), servers.map { it.filtersNothing })
        assertEquals(setOf("custom_1", "custom_2"), servers.first().customLists.keys)
        path()
        assertEquals("/oapi/v2/filter_lists", path())
    }

    @Test
    fun `the state of own lists is asked for only when one is on`() = runTest {
        enqueue("""{"items":[${serverWithLists("a", "adguard_dns_filter")}]}""")

        assertEquals(listOf(false), api.allServers().value().map { it.filtersNothing })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `without an answer about own lists the servers still come, and nothing is claimed`() = runTest {
        enqueue("""{"items":[${serverWithLists("a", "custom_1")}]}""")
        enqueue("", code = 500)

        assertEquals(listOf(null), api.allServers().value().map { it.filtersNothing })
    }
}
