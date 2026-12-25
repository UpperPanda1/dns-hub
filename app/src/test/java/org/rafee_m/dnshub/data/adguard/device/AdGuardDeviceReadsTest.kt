package org.rafee_m.dnshub.data.adguard.device

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.account.AdGuardUsage
import org.rafee_m.dnshub.data.adguard.api.AdGuardApi
import org.rafee_m.dnshub.data.adguard.api.adGuardFixture
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardNameError
import org.rafee_m.dnshub.domain.adguard.adGuardNameError
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * The device reads and the "Add device" request (plan 2026-12-13-adguard-devices-and-phone-use, Task 3), against
 * MockWebServer with the scrubbed real answers in `src/test/resources/adguard/official/` (2026-11-28).
 */
class AdGuardDeviceReadsTest {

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

    private fun device(id: String?, name: String? = "Device $id", server: String? = "s1", type: String? = "ANDROID") =
        """{"id":${id?.let { "\"$it\"" }},"name":${name?.let { "\"$it\"" }},"device_type":${type?.let { "\"$it\"" }},
           "dns_server_id":${server?.let { "\"$it\"" }},"settings":{"protection_enabled":true},
           "dns_addresses":{"dns_over_tls_url":"tls://$id.d.adguard-dns.com"}}"""

    private fun page(vararg devices: String, next: String? = null) =
        """{"items":[${devices.joinToString(",")}],
           "navigation":${next?.let { """{"next":{"page_cursor":"$it"}}""" } ?: "{}"}}"""

    // --- devicesOf ---

    @Test
    fun `lists a server's devices with the filter and reads each one`() = runTest {
        enqueue(adGuardFixture("official/devices_v2.json"))

        val devices = api.devicesOf("a1b2c3d4").value()

        assertEquals("/oapi/v2/devices?dns_servers=a1b2c3d4&limit=100", taken().pathAndQuery())
        assertEquals(listOf("d1e2f3a4", "d5e6f7a8"), devices.map { it.id })
        val phone = devices.first()
        assertEquals("Android 1", phone.name)
        assertEquals(AdGuardDeviceType.Android, phone.type)
        assertEquals("a1b2c3d4", phone.serverId)
        assertEquals(true, phone.protectionEnabled)
        assertEquals("d1e2f3a4.d.adguard-dns.com", phone.privateDnsHost?.ascii)
        assertEquals(AdGuardDeviceType.Other, devices[1].type) // AdGuard's UNKNOWN is the dashboard's "Other"
    }

    @Test
    fun `never keeps the DoH password addresses`() = runTest {
        enqueue(adGuardFixture("official/devices_v2.json"))

        val devices = api.devicesOf("a1b2c3d4").value()

        // The fixture's auth URLs carry "example-password"; nothing of them may reach the model.
        assertFalse(devices.toString().contains("example-password"))
        assertFalse(devices.toString().contains("dns-query"))
    }

    @Test
    fun `follows the page cursor and asks for every page`() = runTest {
        enqueue(page(device("d1"), next = "c2"))
        enqueue(page(device("d2"), next = "c3"))
        enqueue(page(device("d3")))

        val devices = api.devicesOf("s1").value()

        assertEquals("/oapi/v2/devices?dns_servers=s1&limit=100", taken().pathAndQuery())
        assertEquals("/oapi/v2/devices?dns_servers=s1&cursor=c2&limit=100", taken().pathAndQuery())
        assertEquals("/oapi/v2/devices?dns_servers=s1&cursor=c3&limit=100", taken().pathAndQuery())
        assertEquals(listOf("d1", "d2", "d3"), devices.map { it.id })
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `stops after the page limit even if AdGuard keeps sending a cursor`() = runTest {
        repeat(3) { enqueue(page(device("d$it"), next = "again")) }

        val devices = api.devicesOf("s1", maxPages = 3).value()

        assertEquals(3, server.requestCount)
        assertEquals(3, devices.size)
    }

    @Test
    fun `a failing page fails the whole list`() = runTest {
        enqueue(page(device("d1"), next = "c2"))
        enqueue("", code = 500)

        val result = api.devicesOf("s1")

        assertEquals(ApiResult.ServerFailure(500, emptyList()), result)
    }

    @Test
    fun `skips a device without an id, keeps one of each id, and leaves out other servers' devices`() = runTest {
        enqueue(page(device(null), device("  "), device("d1"), device("d2", server = "other"), next = "c2"))
        enqueue(page(device("d1"), device("d3", server = null)))

        val devices = api.devicesOf("s1").value()

        // d1 once; d2 belongs to another server (AdGuard ignored the filter); d3 says no server, so it is kept.
        assertEquals(listOf("d1", "d3"), devices.map { it.id })
    }

    @Test
    fun `sorts by name ignoring case, and names a device without a name by its id`() = runTest {
        enqueue(page(device("d1", name = "pixel"), device("d2", name = " "), device("d3", name = "Laptop")))

        val devices = api.devicesOf("s1").value()

        assertEquals(listOf("d2", "Laptop", "pixel"), devices.map { it.name })
    }

    @Test
    fun `an unknown type reads as Other, and missing settings or addresses read as unknown`() = runTest {
        enqueue("""{"items":[{"id":"d1","name":"Fridge","device_type":"FRIDGE"},
                   {"id":"d2","name":"Old","dns_addresses":{"dns_over_tls_url":"https://not-a-tls.example"}}]}""")

        val (fridge, old) = api.devicesOf("s1").value()

        assertEquals(AdGuardDeviceType.Other, fridge.type)
        assertNull(fridge.protectionEnabled)
        assertNull(fridge.privateDnsHost)
        assertEquals(AdGuardDeviceType.Other, old.type)
        assertNull(old.privateDnsHost)
    }

    @Test
    fun `an empty server is an empty list, not an error`() = runTest {
        enqueue("""{"items":[],"navigation":{}}""")

        assertEquals(emptyList<AdGuardDevice>(), api.devicesOf("s1").value())
    }

    @Test
    fun `refused, unreadable, empty and offline answers come back as failures`() = runTest {
        enqueue("", code = 401)
        enqueue("{not json")
        enqueue("")

        assertEquals(ApiResult.ServerFailure(401, emptyList()), api.devicesOf("s1"))
        assertTrue(api.devicesOf("s1") is ApiResult.SerializationFailure)
        assertTrue(api.devicesOf("s1") is ApiResult.SerializationFailure)
        server.shutdown()
        assertTrue(api.devicesOf("s1") is ApiResult.NetworkFailure)
    }

    // --- createDevice ---

    @Test
    fun `adds a device with the trimmed name, the type's constant and the server`() = runTest {
        enqueue(adGuardFixture("official/device.json"))

        val created = api.createDevice("  Pixel 9  ", AdGuardDeviceType.SmartTv, "a1b2c3d4").value()

        val request = taken()
        assertEquals("POST", request.method)
        assertEquals("/oapi/v1/devices", request.pathAndQuery())
        assertEquals(
            """{"name":"Pixel 9","device_type":"SMART_TV","dns_server_id":"a1b2c3d4"}""",
            request.body.readUtf8(),
        )
        assertEquals("d1e2f3a4", created.id)
        assertEquals("d1e2f3a4.d.adguard-dns.com", created.privateDnsHost?.ascii)
        assertFalse(created.toString().contains("example-password"))
    }

    @Test
    fun `the device limit, a refused field and a refused login come back with AdGuard's codes`() = runTest {
        enqueue("", code = 429)
        enqueue("""{"error_code":"BAD_REQUEST","fields":[{"field":"name","error_code":"FIELD_WRONG_LENGTH"}]}""", 400)
        enqueue("", code = 401)

        assertEquals(ApiResult.ServerFailure(429, emptyList()), api.createDevice("A", AdGuardDeviceType.Android, "s1"))
        val invalid = api.createDevice("A", AdGuardDeviceType.Android, "s1") as ApiResult.ServerFailure
        assertEquals(400, invalid.status)
        assertTrue(ApiProblem("FIELD_WRONG_LENGTH", "name") in invalid.problems)
        assertEquals(ApiResult.ServerFailure(401, emptyList()), api.createDevice("A", AdGuardDeviceType.Android, "s1"))
    }

    @Test
    fun `an added device without an id is a broken answer`() = runTest {
        enqueue("""{"name":"Pixel"}""")

        assertTrue(api.createDevice("Pixel", AdGuardDeviceType.Android, "s1") is ApiResult.SerializationFailure)
    }

    @Test
    fun `adding never sends an empty or too long name`() = runTest {
        // The ViewModel checks the name first; this is the last guard before the network.
        assertTrue(api.createDevice("   ", AdGuardDeviceType.Android, "s1") is ApiResult.SerializationFailure)
        assertTrue(api.createDevice("x".repeat(65), AdGuardDeviceType.Android, "s1") is ApiResult.SerializationFailure)
        assertEquals(0, server.requestCount)
    }

    // --- deviceUsage ---

    @Test
    fun `reads the plan's device usage from the account limits`() = runTest {
        enqueue(adGuardFixture("official/account_limits.json"))

        assertEquals(AdGuardUsage(2, 5), api.deviceUsage().value())
        assertEquals("/oapi/v1/account/limits", taken().pathAndQuery())
    }

    @Test
    fun `no device limit in the answer is no limit known, and a failure stays a failure`() = runTest {
        enqueue("""{"requests":{"used":1,"limit":2}}""")
        enqueue("", code = 500)

        assertNull(api.deviceUsage().value())
        assertEquals(ApiResult.ServerFailure(500, emptyList()), api.deviceUsage())
    }

    // --- the name rule ---

    @Test
    fun `a name is 1 to 64 characters once trimmed`() {
        assertEquals(AdGuardNameError.Required, adGuardNameError(""))
        assertEquals(AdGuardNameError.Required, adGuardNameError("   "))
        assertNull(adGuardNameError("a"))
        assertNull(adGuardNameError("x".repeat(64)))
        assertNull(adGuardNameError("  " + "x".repeat(64) + "  "))
        assertEquals(AdGuardNameError.TooLong, adGuardNameError("x".repeat(65)))
    }
}
