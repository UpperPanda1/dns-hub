package org.rafee_m.dnshub.data.adguard.device

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.web.AdGuardLinkIpApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.network.AdGuardCredentialSource
import org.rafee_m.dnshub.data.network.AdGuardHeadersInterceptor
import org.rafee_m.dnshub.data.network.AdGuardRefreshLocks
import org.rafee_m.dnshub.data.network.adGuardAccountClient
import org.rafee_m.dnshub.data.network.adGuardLinkClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import org.rafee_m.dnshub.domain.adguard.AdGuardAddressUse
import org.rafee_m.dnshub.domain.adguard.AdGuardConnection
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Linked IP address and DDNS: the account's calls and those of the second host. Answers are AdGuard's of 2026-12-31 and 2027-01-01. */
class AdGuardLinkedIpTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi
    private lateinit var links: AdGuardLinkIpApi

    private object Token : AdGuardCredentialSource {
        override fun credential(accountId: AccountId): AdGuardCredential = AdGuardCredential.OAuth("token", "refresh", Long.MAX_VALUE)
        override fun adGuardAccountId(accountId: AccountId): Long? = 7L
        override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) = error("no refresh expected")
        override fun expire(accountId: AccountId) = error("nobody is signed out here")
    }

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val headers = AdGuardHeadersInterceptor(userAgent = "test", language = { "" })
        val account = adGuardAccountClient(
            base = OkHttpClient(), account = AccountId("a"), credentials = Token, locks = AdGuardRefreshLocks(),
            refresh = { error("no refresh expected") }, headers = headers,
            allowedHost = server.hostName, allowedScheme = "http", allowedPort = server.port,
        )
        fun retrofit(client: OkHttpClient) =
            Retrofit.Builder().baseUrl(server.url("/")).client(client).addConverterFactory(GsonConverterFactory.create()).build()
        web = retrofit(account).create(AdGuardWebApi::class.java)
        links = retrofit(adGuardLinkClient(OkHttpClient(), headers)).create(AdGuardLinkIpApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun sent(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
    private fun RecordedRequest.line() = "$method $path"
    private fun <T> ApiResult<T>.value(): T = (this as ApiResult.Success).value

    private fun device(
        linked: String = "null",
        bind: String = "\"/linkip/d1/Abc123\"",
        ddnsBind: String = "\"/ddns/d1/Abc123/\"",
        ddnsId: String = "null",
    ) = """{"id":"d1","name":"Living room TV","device_type":"SMART_TV","dns_server_id":"s1","linked_ip":$linked,"linked_ip_bind_url":$bind,
        "linked_ip_status_url":"/linkip/d1/Abc123/status","ddns_domain_id":$ddnsId,"ddns_domain_bind_url":$ddnsBind,
        "settings":{"protection_enabled":true,"detect_doh_auth_only":false,"doh_auth_enabled":true},
        "dns_addresses":{"dns_over_https_with_auth_url":"https://d1:s3cret@d.adguard-dns.com/dns-query","ip_addresses":[
        {"ip_address":"94.140.14.49","type":"V4"},{"ip_address":"94.140.14.59","type":"V4"},{"ip_address":"2a10:50c0::ded:ff","type":"V6"}]}}"""

    private suspend fun linked(body: String = device()): AdGuardLinkedDevice {
        answer(body)
        return web.linkedDevice("d1").value().also { sent() }
    }

    private suspend fun link() = requireNotNull(linked().link)
    private suspend fun ddnsLink() = requireNotNull(linked().ddnsLink)

    // --- the device ---

    @Test
    fun `one request tells what the page needs`() = runTest {
        answer(device(linked = "\"203.0.113.7\"", ddnsId = "24162"))
        val device = web.linkedDevice("d1").value()
        assertEquals("GET /api/v1/devices/d1", sent().line())
        assertEquals("Living room TV", device.name)
        assertEquals("203.0.113.7", device.address)
        assertEquals(24162L, device.ddnsId)
        assertEquals("only what a TV can be given", listOf("94.140.14.49", "94.140.14.59"), device.dnsServers)
        assertEquals(false, device.dohPasswordOnly)
        assertNotNull(device.link)
        assertNotNull(device.ddnsLink)
    }

    @Test
    fun `a device without anything linked`() = runTest {
        val device = linked()
        assertNull(device.address)
        assertNull(device.ddnsId)
    }

    @Test
    fun `a link that isn't exactly the expected one is dropped`() = runTest {
        listOf(
            "/linkip/d2/Abc123", "/linkip/d1/../d2/Abc", "/linkip/d1/Abc123?x=1", "https://evil.example/linkip/d1/Abc123",
            "//evil.example/linkip/d1/Abc123", "/linkip/d1/Abc123/status", "/linkip/d1/", "/linkip/d1/Abc%2F123", "",
        ).forEach { assertNull(it, linked(device(bind = "\"$it\"")).link) }
        listOf("/ddns/d2/Abc123/", "/ddns/d1/Abc123", "/ddns/d1/Abc123/home.example.org", "/linkip/d1/Abc123").forEach {
            assertNull(it, linked(device(ddnsBind = "\"$it\"")).ddnsLink)
        }
        assertNull(linked(device(bind = "null")).link)
    }

    @Test
    fun `an answer about another device isn't this one`() = runTest {
        answer(device().replace("\"id\":\"d1\"", "\"id\":\"d2\""))
        assertTrue(web.linkedDevice("d1") is ApiResult.SerializationFailure)
    }

    @Test
    fun `a device that is gone, an empty and a broken answer`() = runTest {
        answer("""{"message":"Not Found","status":"404"}""", 404)
        assertEquals(404, (web.linkedDevice("d1") as ApiResult.ServerFailure).status)
        answer("")
        assertTrue(web.linkedDevice("d1") is ApiResult.SerializationFailure)
        answer("{\"id\":")
        assertTrue(web.linkedDevice("d1") is ApiResult.SerializationFailure)
        server.shutdown()
        assertTrue(web.linkedDevice("d1") is ApiResult.NetworkFailure)
    }

    @Test
    fun `nothing printed holds the token`() = runTest {
        answer(device())
        val dto = web.getDevice("d1").body()
        val device = linked()
        listOf("$dto", "$device", "${device.link}", "${device.ddnsLink}", "${device.link?.forScripts()}").forEach {
            assertFalse(it, "Abc123" in it)
            assertFalse(it, "s3cret" in it)
        }
        assertEquals("https://linkip.adguard-dns.com/linkip/d1/Abc123", device.link?.forScripts()?.reveal())
    }

    // --- the other host ---

    @Test
    fun `the status is asked without the account's credential`() = runTest {
        val link = link()
        answer("""{"client_ip":"203.0.113.7","busy_device_id":"d9","busy_device_name":"Console","status":"BUSY_SAME_USER"}""")
        assertEquals(AdGuardConnection("203.0.113.7", AdGuardAddressUse.OtherDevice("Console")), links.connection(link).value())
        val request = sent()
        assertEquals("GET /linkip/d1/Abc123/status", request.line())
        assertNull(request.getHeader("Authorization"))
        assertNull(request.getHeader("X-Account-Id"))
    }

    @Test
    fun `a status without an address can't be linked, whatever it says`() = runTest {
        val link = link()
        answer("""{"client_ip":" ","status":"FREE"}""")
        assertEquals(AdGuardAddressUse.Unknown, links.connection(link).value().use)
    }

    @Test
    fun `linking is a POST without a credential`() = runTest {
        val link = link()
        answer("""{"message":"Your device Living room TV has been linked to 203.0.113.7."}""")
        assertTrue(links.linkHere(link) is ApiResult.Success)
        val request = sent()
        assertEquals("POST /linkip/d1/Abc123", request.line())
        assertNull(request.getHeader("Authorization"))
        assertNull(request.getHeader("X-Account-Id"))
    }

    @Test
    fun `no redirect is followed, for the address holds the token`() = runTest {
        val link = link()
        listOf(302, 307, 308).forEach { code ->
            server.enqueue(MockResponse().setResponseCode(code).setHeader("Location", server.url("/elsewhere")))
            assertEquals(code, (links.linkHere(link) as ApiResult.ServerFailure).status)
            sent()
            assertNull("$code", server.takeRequest(50, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun `refused, and no connection`() = runTest {
        val link = link()
        answer("""{"message":"no"}""", 400)
        assertEquals(400, (links.linkHere(link) as ApiResult.ServerFailure).status)
        server.shutdown()
        assertTrue(links.linkHere(link) is ApiResult.NetworkFailure)
        assertTrue(links.connection(link) is ApiResult.NetworkFailure)
    }

    // --- unlinking ---

    @Test
    fun `unlinking`() = runTest {
        answer("")
        assertTrue(web.unlinkIpOf("d1") is ApiResult.Success)
        val request = sent()
        assertEquals("DELETE /api/v1/devices/d1/linked_ip", request.line())
        assertEquals("Bearer token", request.getHeader("Authorization"))
    }

    // --- DDNS ---

    private val names = """[null,{"ddns_domain_id":1,"ddns_domain_name":"other.example.org","last_update_time":"2027-01-01T05:24:38Z","update_status":"SUCCESS"},
        {"ddns_domain_id":24162,"ddns_domain_name":"home.example.org","last_update_time":"2027-01-01T05:24:38Z","update_status":"SUCCESS"}]"""

    @Test
    fun `the device's own name out of all`() = runTest {
        answer(names)
        assertEquals(AdGuardDdns("home.example.org", 1_798_781_078_000L, failed = false), web.ddnsName(24162).value())
        assertEquals("GET /api/v1/devices/ddns", sent().line())
        answer(names)
        assertNull(web.ddnsName(5).value())
    }

    @Test
    fun `a name that AdGuard couldn't look up, and a time nobody can read`() = runTest {
        answer(names.replace("SUCCESS", "FAILED").replace("2027-01-01T05:24:38Z", "yesterday"))
        assertEquals(AdGuardDdns("home.example.org", null, failed = true), web.ddnsName(24162).value())
    }

    @Test
    fun `setting a name`() = runTest {
        val link = ddnsLink()
        answer("""{"message":"linked","status":"SUCCESS"}""")
        assertTrue(links.setDdns(link, "home.example.org") is ApiResult.Success)
        val request = sent()
        assertEquals("POST /ddns/d1/Abc123/home.example.org", request.line())
        assertNull(request.getHeader("Authorization"))
    }

    @Test
    fun `a name AdGuard can't use says so`() = runTest {
        val link = ddnsLink()
        listOf("IP_ADDRESS_NOT_RESOLVABLE", "IP_ADDRESS_MISMATCH").forEach { status ->
            answer("""{"message":"We could not link your device","status":"$status"}""", 400)
            assertTrue(status, links.setDdns(link, "home.example.org").isDdnsNameRefused())
        }
        answer("""{"error_code":"BAD_REQUEST","message":"Invalid domain name","fields":[]}""", 400)
        assertTrue(links.setDdns(link, "home.example.org").isDdnsNameRefused())
        answer("""{"message":"Not Found","status":"404"}""", 404)
        assertFalse(links.setDdns(link, "home.example.org").isDdnsNameRefused())
        answer("", 500)
        assertFalse(links.setDdns(link, "home.example.org").isDdnsNameRefused())
    }

    @Test
    fun `a 200 that says it failed is a failure`() = runTest {
        val link = ddnsLink()
        answer("""{"message":"x","status":"IP_ADDRESS_MISMATCH"}""")
        assertTrue(links.setDdns(link, "home.example.org").isDdnsNameRefused())
    }

    @Test
    fun `looking the name up now, and removing it`() = runTest {
        answer("")
        assertTrue(web.updateDdnsOf("d1") is ApiResult.Success)
        assertEquals("POST /api/v1/devices/d1/ddns", sent().line())
        answer("")
        assertTrue(web.removeDdnsOf("d1") is ApiResult.Success)
        assertEquals("DELETE /api/v1/devices/d1/ddns", sent().line())
        answer("""{"error_code":"BAD_REQUEST","message":"Device doesn't have DDNS-domain","fields":[]}""", 400)
        assertEquals(400, (web.updateDdnsOf("d1") as ApiResult.ServerFailure).status)
    }
}
