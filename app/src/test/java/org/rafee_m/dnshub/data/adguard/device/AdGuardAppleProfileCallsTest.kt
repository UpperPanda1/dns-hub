package org.rafee_m.dnshub.data.adguard.device

import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardAppleProfile
import org.rafee_m.dnshub.domain.adguard.AdGuardProfileProtocol
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The profile as a file (official) and as a link (the website's call), as measured on 2027-01-01 with a device made for it. */
class AdGuardAppleProfileCallsTest {
    private lateinit var server: MockWebServer
    private lateinit var api: AdGuardApi
    private lateinit var web: AdGuardWebApi
    private val plain = AdGuardAppleProfile()

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val retrofit = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
        api = retrofit.create(AdGuardApi::class.java)
        web = retrofit.create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun enqueue(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
    private fun RecordedRequest.values(name: String): List<String?> = requireNotNull(requestUrl).queryParameterValues(name)
    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success<T>).value

    @Test
    fun `the file arrives byte for byte`() = runTest {
        val bytes = ByteArray(512) { it.toByte() }
        server.enqueue(MockResponse().setBody(okio.Buffer().write(bytes)))

        assertArrayEquals(bytes, api.appleProfile("d1", plain).value())
        assertEquals("GET /oapi/v1/devices/d1/doh.mobileconfig HTTP/1.1", taken().requestLine)
    }

    @Test
    fun `the options go along, each entry by itself`() = runTest {
        enqueue("file")
        api.appleProfile("d1", AdGuardAppleProfile(AdGuardProfileProtocol.Tls, listOf("Home", "A+B & C, 2nd"), listOf("example.com", "bank.example"))).value()

        val request = taken()
        assertEquals("/oapi/v1/devices/d1/dot.mobileconfig", request.requestUrl?.encodedPath)
        assertEquals(listOf("Home", "A+B & C, 2nd"), request.values("exclude_wifi_networks"))
        assertEquals(listOf("example.com", "bank.example"), request.values("exclude_domain"))
    }

    /** AdGuard splits a parameter that comes only once: "Café, 2nd floor" became the networks "Café" and "2nd floor" [live 2027-01-01]. */
    @Test
    fun `a single Wi-Fi name with a comma is sent twice, or it would become two`() = runTest {
        enqueue("file")
        enqueue("file")
        api.appleProfile("d1", AdGuardAppleProfile(wifi = listOf("Café, 2nd floor")))
        assertEquals(listOf("Café, 2nd floor", "Café, 2nd floor"), taken().values("exclude_wifi_networks"))
        api.appleProfile("d1", AdGuardAppleProfile(wifi = listOf("Home")))
        assertEquals(listOf("Home"), taken().values("exclude_wifi_networks"))
    }

    @Test
    fun `each failure of the file comes back`() = runTest {
        enqueue("")
        enqueue("", 401)
        enqueue("", 404)
        enqueue("""{"message":"URI Too Long","status":"414"}""", 414)

        assertTrue("an empty file is no profile", api.appleProfile("d1", plain) is ApiResult.SerializationFailure)
        listOf(401, 404, 414).forEach { assertEquals(it, (api.appleProfile("d1", plain) as ApiResult.ServerFailure).status) }
        server.shutdown()
        assertTrue(api.appleProfile("d1", plain) is ApiResult.NetworkFailure)
    }

    @Test
    fun `the link is made with the same options and leads to AdGuard`() = runTest {
        enqueue("""{"download_link":"/public_api/v1/settings/28e7f478-bbeb/dot_mobileconfig.xml"}""")
        val link = web.appleProfileLink("d1", AdGuardAppleProfile(AdGuardProfileProtocol.Tls, listOf("Café, 2nd floor"), listOf("example.com"))).value()

        assertEquals("https://api.adguard-dns.io/public_api/v1/settings/28e7f478-bbeb/dot_mobileconfig.xml", link.reveal())
        assertFalse(link.toString().contains("28e7"))
        val request = taken()
        assertEquals("POST /api/v1/devices/d1/mobile_config/download_link HTTP/1.1", request.requestLine)
        assertEquals(
            JsonParser.parseString(
                """{"dns_proto_type":"DOT","filtering_type":"DEFAULT","bootstrap_ips":true,
                    "exclude_wifi_networks":["Café, 2nd floor"],"exclude_domain":["example.com"]}""",
            ),
            JsonParser.parseString(request.body.readUtf8()),
        )
    }

    @Test
    fun `a link to somewhere else isn't handed on, and each failure comes back`() = runTest {
        listOf("""{"download_link":"https://evil.example/doh_mobileconfig.xml"}""", """{"download_link":null}""", "{}", "no json", "").forEach { answer ->
            enqueue(answer)
            assertTrue(answer, web.appleProfileLink("d1", plain) is ApiResult.SerializationFailure)
        }
        listOf(400, 401, 404, 429).forEach { code ->
            enqueue("", code)
            assertEquals(code, (web.appleProfileLink("d1", plain) as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        assertTrue(web.appleProfileLink("d1", plain) is ApiResult.NetworkFailure)
    }
}
