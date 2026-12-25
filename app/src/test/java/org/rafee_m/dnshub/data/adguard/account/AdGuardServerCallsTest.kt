package org.rafee_m.dnshub.data.adguard.account

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardProblem
import org.rafee_m.dnshub.domain.adguard.adGuardProblem
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Creating, renaming and deleting a server (plan 2026-12-25-adguard-servers, Task 3); answers as seen live 2026-12-25. */
class AdGuardServerCallsTest {

    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val retrofit = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        api = retrofit.create(AdGuardApi::class.java)
        web = retrofit.create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(code: Int, body: String = "") = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    private fun sent(): Pair<String, String> {
        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
        return "${request.method} ${request.path}" to request.body.readUtf8()
    }

    private val created = """{"id":"5389bdf8","name":"Kids","default":false,"device_ids":[],"settings":{"protection_enabled":true}}"""

    @Test
    fun `create sends the name and returns the new server`() = runTest {
        answer(200, created)
        val result = api.createServer("Kids") as ApiResult.Success
        assertEquals(AdGuardServer("5389bdf8", "Kids", isDefault = false, devicesCount = 0, protectionEnabled = true), result.value)
        assertEquals("POST /oapi/v1/dns_servers" to """{"name":"Kids"}""", sent())
    }

    @Test
    fun `an answer without an id is not a new server`() = runTest {
        answer(200, """{"name":"Kids"}""")
        assertTrue(api.createServer("Kids") is ApiResult.SerializationFailure)
        answer(200, "")
        assertTrue(api.createServer("Kids") is ApiResult.SerializationFailure)
        answer(200, "<html>")
        assertTrue(api.createServer("Kids") is ApiResult.SerializationFailure)
    }

    @Test
    fun `the plan's limit is recognised`() = runTest {
        answer(400, """{"error_code":"RESOURCE_REACHED_LIMIT","message":null,"fields":[]}""")
        assertTrue(api.createServer("Kids").adGuardProblem() is AdGuardProblem.LimitReached)
    }

    @Test
    fun `rename and delete name their server`() = runTest {
        answer(200)
        assertTrue(api.renameServer("5389bdf8", "Children") is ApiResult.Success)
        assertEquals("PUT /oapi/v1/dns_servers/5389bdf8" to """{"name":"Children"}""", sent())
        answer(200)
        assertTrue(api.deleteServer("5389bdf8") is ApiResult.Success)
        assertEquals("DELETE /oapi/v1/dns_servers/5389bdf8" to "", sent())
    }

    @Test
    fun `the website's call says where the devices go`() = runTest {
        answer(200)
        assertTrue(web.deleteServer("5389bdf8", moveTo = "f5e9e1be") is ApiResult.Success)
        assertEquals("DELETE /api/v1/dns_servers/5389bdf8?to_dns_server_id=f5e9e1be" to "", sent())
    }

    @Test
    fun `refusals keep their reason`() = runTest {
        answer(400, """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"name","error_code":"FIELD_WRONG_VALUE","message":"size must be between 1 and 64"}]}""")
        assertTrue(api.renameServer("s", "x").adGuardProblem() is AdGuardProblem.Invalid)
        answer(404, """{"message":"Not Found","status":"404"}""")
        assertEquals(AdGuardProblem.NotFound, api.deleteServer("s").adGuardProblem())
        answer(401)
        assertEquals(AdGuardProblem.Expired, web.deleteServer("s", "t").adGuardProblem())
        answer(403)
        assertEquals(AdGuardProblem.Forbidden, api.renameServer("s", "x").adGuardProblem())
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertTrue(api.deleteServer("s") is ApiResult.NetworkFailure)
    }

    @Test
    fun `how many servers the plan has room for`() = runTest {
        answer(200, """{"dns_servers":{"used":1,"limit":2}}""")
        assertEquals(AdGuardUsage(1, 2), (api.serverUsage() as ApiResult.Success).value)
        assertEquals("GET /oapi/v1/account/limits", sent().first)
        answer(200, "{}")
        assertNull((api.serverUsage() as ApiResult.Success).value)
        answer(500)
        assertTrue(api.serverUsage() is ApiResult.ServerFailure)
    }
}
