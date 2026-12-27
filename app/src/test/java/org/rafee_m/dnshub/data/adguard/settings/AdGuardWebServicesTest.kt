package org.rafee_m.dnshub.data.adguard.settings

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The services catalog read and the service switch edit (plan 2026-12-19-adguard-parental, Task 3). The catalog
 * shape is AdGuard's live answer of 2026-12-19 (throwaway account): 141 `{id, name, icon_svg}`, cut to a few here.
 */
class AdGuardWebServicesTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
        api = retrofit.create(AdGuardApi::class.java)
        web = retrofit.create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun read(body: String? = null, code: Int = 200): ApiResult<List<AdGuardWebService>> {
        if (body != null) server.enqueue(MockResponse().setResponseCode(code).setBody(body))
        var result: ApiResult<List<AdGuardWebService>>? = null
        runTest { result = api.webServiceCatalog() }
        return requireNotNull(result)
    }

    private val live = """
        [{"id":"4chan","name":"4chan","icon_svg":"<svg/>"},
         {"id":"chatgpt","name":"ChatGPT","icon_svg":"<svg/>"},
         {"id":"9gag","name":"9GAG","icon_svg":"<svg/>"}]
    """.trimIndent()

    @Test
    fun `reads the official web services with GET`() {
        read(live)

        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
        assertEquals("GET", request.method)
        assertEquals("/oapi/v1/web_services", request.path)
        assertEquals(0L, request.bodySize)
    }

    @Test
    fun `keeps id and name in AdGuard's order and never the icon`() {
        val result = read(live)

        assertEquals(
            ApiResult.Success(
                listOf(
                    AdGuardWebService("4chan", "4chan"),
                    AdGuardWebService("chatgpt", "ChatGPT"),
                    AdGuardWebService("9gag", "9GAG"),
                ),
                200,
            ),
            result,
        )
    }

    // --- the website's catalog, which knows the groups (plan 2026-12-27-adguard-parental-categories, Task 3) ---

    private fun paths() = generateSequence { server.takeRequest(200, TimeUnit.MILLISECONDS) }.map { it.path }.toList()

    @Test
    fun `a password sign-in reads the groups from the website's catalog and asks nothing else`() = runTest {
        server.enqueue(MockResponse().setBody("""[{"id":"4chan","name":"4chan","icon_svg":"<svg/>","group_name":"social_network"},{"id":"new","name":"New"}]"""))
        assertEquals(
            ApiResult.Success(listOf(AdGuardWebService("4chan", "4chan", "social_network"), AdGuardWebService("new", "New", null)), 200),
            api.webServiceCatalog(web),
        )
        assertEquals(listOf("/api/v1/dns_servers/settings/web_services"), paths())
    }

    @Test
    fun `when the website's catalog can't be used the official one is, without groups`() = runTest {
        val unusable = listOf(404, 401, 500).map { MockResponse().setResponseCode(it) } +
            listOf("{not json", "", "[]", """[{"group_name":"ai"}]""").map { MockResponse().setBody(it) }
        unusable.forEachIndexed { index, answer ->
            server.enqueue(answer)
            server.enqueue(MockResponse().setBody(live))
            val services = (api.webServiceCatalog(web) as ApiResult.Success).value
            assertEquals("case $index", listOf("4chan" to null, "chatgpt" to null, "9gag" to null), services.map { it.id to it.group })
            assertEquals(listOf("/api/v1/dns_servers/settings/web_services", "/oapi/v1/web_services"), paths())
        }
    }

    @Test
    fun `an API key asks only the official catalog, and offline is a network failure for both`() = runTest {
        server.enqueue(MockResponse().setBody(live))
        assertEquals(3, (api.webServiceCatalog(null) as ApiResult.Success).value.size)
        assertEquals(listOf("/oapi/v1/web_services"), paths())
        server.shutdown()
        assertTrue(api.webServiceCatalog(web) is ApiResult.NetworkFailure)
    }

    @Test
    fun `an entry without id or name is left out, the rest kept`() {
        val result = read("""[{"id":"a","name":"A"},{"name":"no id"},{"id":"b"},null,{"id":" ","name":"blank"},{"id":"c","name":"C"}]""")

        assertEquals(listOf("a", "c"), (result as ApiResult.Success).value.map { it.id })
    }

    @Test
    fun `a refused token is a 401 server failure`() {
        val result = read("", code = 401)

        assertTrue(result is ApiResult.ServerFailure && result.status == 401)
    }

    @Test
    fun `malformed JSON is a serialization failure`() {
        assertTrue(read("""{"not":"a list"}""") is ApiResult.SerializationFailure)
    }

    @Test
    fun `an empty body is a serialization failure, not an empty catalog`() {
        assertTrue(read("") is ApiResult.SerializationFailure)
    }

    @Test
    fun `no connection is a network failure`() {
        server.shutdown()

        assertTrue(read() is ApiResult.NetworkFailure)
    }

    // --- the service switch ---

    private val fresh = listOf(AdGuardListEntry("4chan", false), AdGuardListEntry("chatgpt", false), AdGuardListEntry("9gag", true))

    @Test
    fun `blocking a service changes only that entry, in place`() {
        assertEquals(
            listOf(AdGuardListEntry("4chan", false), AdGuardListEntry("chatgpt", true), AdGuardListEntry("9gag", true)),
            setServiceBlocked("chatgpt", true)(fresh),
        )
    }

    @Test
    fun `unblocking keeps the entry, switched off`() {
        assertEquals(
            listOf(AdGuardListEntry("4chan", false), AdGuardListEntry("chatgpt", false), AdGuardListEntry("9gag", false)),
            setServiceBlocked("9gag", false)(fresh),
        )
    }

    @Test
    fun `a service the fresh list lacks is added at the end`() {
        assertEquals(fresh + AdGuardListEntry("new", true), setServiceBlocked("new", true)(fresh))
    }
}
