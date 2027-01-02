package org.rafee_m.dnshub.data.adguard.device

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebDeviceIdDto
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The protocol of every device of a server, in one request. The answer is AdGuard's of 2027-01-02. */
class AdGuardDeviceProtocolsTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        web = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `each device with the protocol of its newest request`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """{"devices":[
                    {"device":{"id":"d1","name":"Android 1","linked_ip_bind_url":"/linkip/d1/Secret"},
                     "activity":{"queries":8580,"blocked":104,"last_activity_time":"2027-01-02T08:56:52Z","dns_proto_type":"DOT","client_country":"BD"}},
                    {"device":{"id":"d2","name":"Browser"},
                     "activity":{"queries":0,"blocked":0,"last_activity_time":null,"dns_proto_type":"DOH","client_country":"US"}},
                    {"device":{"id":"d3"},"activity":{"last_activity_time":"2027-01-02T08:56:52Z"}}, {"device":null}, null
                   ],"pages":[],"all_items_count":2}""",
            ),
        )

        val result = web.deviceProtocols("s1")

        // d2 never sent anything, and AdGuard names a protocol all the same.
        assertEquals(mapOf("d1" to "DOT"), (result as ApiResult.Success).value)
        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("GET /api/v1/dns_servers/s1/devices_detailed?timespan=LAST_DAYS_90&limit=100", "${request.method} ${request.path}")
    }

    @Test
    fun `what isn't an answer is none`() = runTest {
        listOf(
            MockResponse().setResponseCode(401),
            MockResponse().setBody("{}"),
            MockResponse().setBody("<html>"),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
        ).forEach { answer ->
            server.enqueue(answer)
            assertTrue(web.deviceProtocols("s1") !is ApiResult.Success)
        }
    }

    /** The same answer holds links that need no sign-in: what isn't declared is never read. */
    @Test
    fun `of the device only its id is read`() {
        assertEquals(listOf("id"), AdGuardWebDeviceIdDto::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") })
    }
}
