package org.rafee_m.dnshub.data.adguard.device

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * One device's page: its reads and its writes (plan 2026-12-13-adguard-devices-and-phone-use, Task 4a), against
 * MockWebServer. Shapes as AdGuard answered on 2026-12-15 on a throwaway device (plan Task 4 revision): writes
 * answer **200 with an empty body**, a missing device or server **404** (empty, or `{"message","status"}` on GET).
 */
class AdGuardDeviceDetailCallsTest {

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

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    private fun RecordedRequest.pathAndQuery(): String = requireNotNull(requestUrl).let { url ->
        url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
    }

    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success<T>).value

    private fun addresses(dot: String?, doh: String?, doq: String?) =
        """{"id":"d1","name":"Phone","device_type":"ANDROID","dns_server_id":"s1",
           "settings":{"protection_enabled":false},
           "dns_addresses":{"dns_over_tls_url":${dot?.let { "\"$it\"" }},"dns_over_https_url":${doh?.let { "\"$it\"" }},
           "dns_over_quic_url":${doq?.let { "\"$it\"" }}}}"""

    // --- deviceDetail ---

    @Test
    fun `reads one device with its encrypted addresses`() = runTest {
        enqueue(adGuardFixture("official/device.json"))

        val detail = api.deviceDetail("d1e2f3a4").value()

        val request = taken()
        assertEquals("GET", request.method)
        assertEquals("/oapi/v1/devices/d1e2f3a4", request.pathAndQuery())
        assertEquals("d1e2f3a4", detail.device.id)
        assertEquals("Android 1", detail.device.name)
        assertEquals(AdGuardDeviceType.Android, detail.device.type)
        assertEquals("a1b2c3d4", detail.device.serverId)
        assertEquals(true, detail.device.protectionEnabled)
        assertEquals("d1e2f3a4.d.adguard-dns.com", detail.device.privateDnsHost?.ascii)
        assertEquals("tls://d1e2f3a4.d.adguard-dns.com", detail.addresses.dnsOverTls)
        assertEquals("https://d.adguard-dns.com/dns-query/d1e2f3a4", detail.addresses.dnsOverHttps)
        assertEquals("quic://d1e2f3a4.d.adguard-dns.com", detail.addresses.dnsOverQuic)
    }

    @Test
    fun `reads whether the device takes a DoH password, and only that`() = runTest {
        fun settings(json: String) = """{"id":"d1","name":"Phone","device_type":"ANDROID"$json}"""
        enqueue(settings(""","settings":{"protection_enabled":true,"detect_doh_auth_only":true,"doh_auth_enabled":true}"""))
        enqueue(settings(""","settings":{"protection_enabled":true,"detect_doh_auth_only":false,"doh_auth_enabled":false}"""))
        enqueue(settings(""","settings":{"protection_enabled":true}"""))
        enqueue(settings(""","settings":null"""))

        val read = List(4) { api.deviceDetail("d1").value().device }

        assertEquals(listOf(true, false, null, null), read.map { it.dohPasswordOnly })
        assertEquals(listOf(true, false, null, null), read.map { it.dohPassword })
    }

    @Test
    fun `closing and opening a device to other protocols sends only that field`() = runTest {
        enqueue("")
        enqueue("")
        enqueue("""{"error_code":"BAD_REQUEST","message":"DoH authorization must be enabled first","fields":[]}""", code = 400)

        assertTrue(api.setDohPasswordOnly("d1", true) is ApiResult.Success)
        assertTrue(api.setDohPasswordOnly("d1", false) is ApiResult.Success)
        assertEquals(400, (api.setDohPasswordOnly("d1", true) as ApiResult.ServerFailure).status)

        val sent = List(2) { taken() }
        assertEquals(listOf("PUT", "PUT"), sent.map { it.method })
        assertEquals("/oapi/v1/devices/d1/settings", sent[0].pathAndQuery())
        assertEquals(listOf("""{"detect_doh_auth_only":true}""", """{"detect_doh_auth_only":false}"""), sent.map { it.body.readUtf8() })
    }

    @Test
    fun `keeps the DoH password address so that printing it says nothing`() = runTest {
        enqueue(adGuardFixture("official/device.json"))

        val detail = api.deviceDetail("d1e2f3a4").value()

        // The fixture's `*_with_auth_url` values hold "example-password" (README).
        assertTrue(requireNotNull(detail.dohWithPassword).reveal().contains("example-password"))
        assertFalse(detail.toString().contains("example-password"))
        assertFalse(detail.toString().contains("d1e2f3a4:"))
    }

    @Test
    fun `the DoH password address is passed on exactly as sent, or not at all`() = runTest {
        fun device(url: String?) = """{"id":"d1","name":"PC","dns_addresses":{"dns_over_https_with_auth_url":${url?.let { "\"$it\"" }}}}"""
        val good = "https://d1:a%25*-._~B@d.adguard-dns.com/dns-query"
        val refused = listOf(null, "", "https://d.adguard-dns.com/dns-query/d1", "http://d1:pw@d.adguard-dns.com/dns-query", "https://d1@d.adguard-dns.com/dns-query", "https://d1:@d.adguard-dns.com/x", "https://d1:%zz@d")
        enqueue(device(good))
        refused.forEach { enqueue(device(it)) }

        assertEquals(good, api.deviceDetail("d1").value().dohWithPassword?.reveal())
        refused.forEach { assertNull(it, api.deviceDetail("d1").value().dohWithPassword) }
    }

    @Test
    fun `the Apple profile arrives byte for byte`() = runTest {
        val bytes = ByteArray(512) { it.toByte() }
        server.enqueue(MockResponse().setBody(okio.Buffer().write(bytes)))
        enqueue("")
        enqueue("", 401)
        enqueue("", 404)

        assertArrayEquals(bytes, api.appleProfile("d1").value())
        assertEquals("GET /oapi/v1/devices/d1/doh.mobileconfig", taken().let { "${it.method} ${it.pathAndQuery()}" })
        assertTrue("an empty file is no profile", api.appleProfile("d1") is ApiResult.SerializationFailure)
        assertEquals(401, (api.appleProfile("d1") as ApiResult.ServerFailure).status)
        assertEquals(404, (api.appleProfile("d1") as ApiResult.ServerFailure).status)
        server.shutdown()
        assertTrue(api.appleProfile("d1") is ApiResult.NetworkFailure)
    }

    @Test
    fun `the three password calls send no body, and each failure comes back`() = runTest {
        repeat(3) { enqueue("") }
        assertTrue(api.turnDohPasswordOn("d1") is ApiResult.Success)
        assertTrue(api.renewDohPassword("d1") is ApiResult.Success)
        assertTrue(api.turnDohPasswordOff("d1") is ApiResult.Success)
        val sent = List(3) { taken() }
        assertEquals(
            listOf("POST /oapi/v1/devices/d1/doh_password", "PUT /oapi/v1/devices/d1/doh_password/reset", "DELETE /oapi/v1/devices/d1/doh_password"),
            sent.map { "${it.method} ${it.pathAndQuery()}" },
        )
        assertEquals(listOf(0L, 0L, 0L), sent.map { it.bodySize })

        listOf(400, 401, 403, 404, 429).forEach { code ->
            enqueue("", code)
            assertEquals(code, (api.renewDohPassword("d1") as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        assertTrue(api.turnDohPasswordOn("d1") is ApiResult.NetworkFailure)
    }

    @Test
    fun `drops an address that carries a login or has another scheme`() = runTest {
        enqueue(addresses(dot = "https://d1.d.adguard-dns.com", doh = "https://d1:secret@d.adguard-dns.com/dns-query", doq = "quic://d1.d.adguard-dns.com"))

        val detail = api.deviceDetail("d1").value()

        assertNull(detail.addresses.dnsOverTls)
        assertNull(detail.addresses.dnsOverHttps)
        assertNull(detail.device.privateDnsHost)
        assertEquals("quic://d1.d.adguard-dns.com", detail.addresses.dnsOverQuic)
        assertFalse(detail.toString().contains("secret"))
    }

    @Test
    fun `a device without addresses still reads`() = runTest {
        enqueue("""{"id":"d1","name":"Phone","device_type":"ANDROID"}""")

        val detail = api.deviceDetail("d1").value()

        assertEquals(AdGuardDeviceAddresses(null, null, null), detail.addresses)
        assertNull(detail.device.protectionEnabled)
    }

    @Test
    fun `a removed device is a 404`() = runTest {
        enqueue("""{"message":"Not Found","status":"404"}""", code = 404)

        val result = api.deviceDetail("gone")

        assertEquals(404, (result as ApiResult.ServerFailure).status)
    }

    @Test
    fun `an answer without an id is unreadable`() = runTest {
        enqueue("""{"name":"Phone"}""")

        assertTrue(api.deviceDetail("d1") is ApiResult.SerializationFailure)
    }

    @Test
    fun `malformed JSON, an empty body, a refused key and no connection each have their result`() = runTest {
        enqueue("{not json")
        assertTrue(api.deviceDetail("d1") is ApiResult.SerializationFailure)

        enqueue("")
        assertTrue(api.deviceDetail("d1") is ApiResult.SerializationFailure)

        enqueue("", code = 401)
        assertEquals(401, (api.deviceDetail("d1") as ApiResult.ServerFailure).status)

        server.shutdown()
        assertTrue(api.deviceDetail("d1") is ApiResult.NetworkFailure)
    }

    // --- dedicatedAddresses ---

    @Test
    fun `reads the device's dedicated addresses`() = runTest {
        enqueue(adGuardFixture("official/device_dedicated_addresses.json"))

        val addresses = api.dedicatedAddresses("d1e2f3a4").value()

        assertEquals("/oapi/v1/devices/d1e2f3a4/dedicated_addresses", taken().pathAndQuery())
        assertEquals(emptyList<String>(), addresses.ipv4)
        assertEquals(listOf("2001:db8:c000::d1e2:f3a4", "2001:db8:c000::1:d1e2:f3a4"), addresses.ipv6)
    }

    @Test
    fun `missing lists and blank entries read as no addresses`() = runTest {
        enqueue("""{"ipv4":["192.0.2.15"," ",null]}""")

        val addresses = api.dedicatedAddresses("d1").value()

        assertEquals(listOf("192.0.2.15"), addresses.ipv4)
        assertEquals(emptyList<String>(), addresses.ipv6)
    }

    // --- deviceLastActivity ---

    @Test
    fun `without a server the activity of the whole account is asked`() = runTest {
        enqueue("""{"stats":[{"device_id":"d1","last_activity_time_millis":5,"value":{"queries":1}}]}""")

        assertEquals(mapOf("d1" to 5L), api.deviceLastActivity(null).value())
        assertFalse(taken().pathAndQuery().contains("dns_servers"))
    }

    @Test
    fun `reads the last activity of a server's devices over 90 days`() = runTest {
        enqueue(adGuardFixture("official/stats_devices.json"))

        val activity = api.deviceLastActivity("a1b2c3d4").value()

        assertEquals(
            "/oapi/v1/stats/devices?timespan=LAST_DAYS_90&dns_servers=a1b2c3d4&limit=100",
            taken().pathAndQuery(),
        )
        // d5e6f7a8 sent null: no activity is no entry, not "1970".
        assertEquals(mapOf("d1e2f3a4" to 1_795_857_133_000L), activity)
    }

    @Test
    fun `follows the stats cursor and ignores rows without a device or a time`() = runTest {
        enqueue(
            """{"stats":[{"device_id":"d1","last_activity_time_millis":10},{"last_activity_time_millis":11},
               {"device_id":"d0","last_activity_time_millis":0}],"navigation":{"next":{"page_cursor":"p2"}}}""",
        )
        enqueue("""{"stats":[{"device_id":"d2","last_activity_time_millis":20}],"navigation":{}}""")

        val activity = api.deviceLastActivity("s1").value()

        taken()
        assertEquals(
            "/oapi/v1/stats/devices?timespan=LAST_DAYS_90&dns_servers=s1&limit=100&cursor=p2",
            taken().pathAndQuery(),
        )
        assertEquals(mapOf("d1" to 10L, "d2" to 20L), activity)
    }

    @Test
    fun `a failing stats page fails the activity read`() = runTest {
        enqueue("""{"stats":[],"navigation":{"next":{"page_cursor":"p2"}}}""")
        enqueue("", code = 500)

        assertEquals(500, (api.deviceLastActivity("s1") as ApiResult.ServerFailure).status)
    }

    // --- writes ---

    @Test
    fun `protection is switched with only that field`() = runTest {
        enqueue("")

        val result = api.setDeviceProtection("d1", enabled = false)

        val request = taken()
        assertEquals("PUT", request.method)
        assertEquals("/oapi/v1/devices/d1/settings", request.pathAndQuery())
        assertEquals("""{"protection_enabled":false}""", request.body.readUtf8())
        assertTrue(result is ApiResult.Success)
    }

    @Test
    fun `each device change sends only its own field`() = runTest {
        repeat(3) { enqueue("") }

        api.changeDevice("d1", AdGuardDeviceChange.Name("  Kitchen tablet  "))
        api.changeDevice("d1", AdGuardDeviceChange.Type(AdGuardDeviceType.SmartTv))
        api.changeDevice("d1", AdGuardDeviceChange.Server("s2"))

        val rename = taken()
        assertEquals("PUT", rename.method)
        assertEquals("/oapi/v1/devices/d1", rename.pathAndQuery())
        assertEquals("""{"name":"Kitchen tablet"}""", rename.body.readUtf8())
        assertEquals("""{"device_type":"SMART_TV"}""", taken().body.readUtf8())
        assertEquals("""{"dns_server_id":"s2"}""", taken().body.readUtf8())
    }

    @Test
    fun `a blank or too long name is never sent`() = runTest {
        // AdGuard stores a blank name as "" [live 2026-12-15], so this check is the only guard.
        assertTrue(api.changeDevice("d1", AdGuardDeviceChange.Name("   ")) is ApiResult.SerializationFailure)
        assertTrue(api.changeDevice("d1", AdGuardDeviceChange.Name("x".repeat(65))) is ApiResult.SerializationFailure)

        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a refused name and a missing server keep AdGuard's codes`() = runTest {
        enqueue(
            """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"name","error_code":"FIELD_WRONG_VALUE",
               "message":"size must be between 1 and 64"}]}""",
            code = 400,
        )
        enqueue("", code = 404)

        val refused = api.changeDevice("d1", AdGuardDeviceChange.Name("Phone")) as ApiResult.ServerFailure
        val moved = api.changeDevice("d1", AdGuardDeviceChange.Server("gone")) as ApiResult.ServerFailure

        assertEquals(
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem(code = "FIELD_WRONG_VALUE", field = "name")),
            refused.problems,
        )
        assertEquals(404, moved.status)
    }

    @Test
    fun `removing a device is a DELETE and a second one is a 404`() = runTest {
        enqueue("")
        enqueue("", code = 404)

        val first = api.removeDevice("d1")
        val second = api.removeDevice("d1")

        val request = taken()
        assertEquals("DELETE", request.method)
        assertEquals("/oapi/v1/devices/d1", request.pathAndQuery())
        assertTrue(first is ApiResult.Success)
        assertEquals(404, (second as ApiResult.ServerFailure).status)
    }

    @Test
    fun `a write without a connection is a network failure`() = runTest {
        server.shutdown()

        assertTrue(api.setDeviceProtection("d1", enabled = true) is ApiResult.NetworkFailure)
    }
}
