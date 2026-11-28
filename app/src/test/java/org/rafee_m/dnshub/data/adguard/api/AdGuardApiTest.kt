package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Every official AdGuard call against MockWebServer: exact method, path, query and body sent, and parsing of
 * the scrubbed real answers in `src/test/resources/adguard/official/` (owner's account, 2026-11-28).
 */
class AdGuardApiTest {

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

    private fun enqueueFixture(name: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(adGuardFixture("official/$name")))
    }

    private fun taken(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    private fun RecordedRequest.pathAndQuery(): String = requireNotNull(requestUrl).let { url ->
        url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: "")
    }

    private fun <T : Any> ApiResult<T>.value(): T = (this as ApiResult.Success<T>).value

    // --- account ---

    @Test
    fun `user and accounts parse`() = runTest {
        enqueueFixture("user.json")
        enqueueFixture("accounts.json")

        val user = adGuardApiCall { api.getUser().toAdGuardResult() }.value()
        val accounts = adGuardApiCall { api.getAccounts().toAdGuardResult() }.value()

        assertEquals("user@example.com", user.email)
        assertEquals("/oapi/v1/user", taken().pathAndQuery())
        assertEquals("/oapi/v1/accounts", taken().pathAndQuery())
        assertEquals(1000001L, accounts.single().accountId)
        assertEquals("OWNER", accounts.single().accessLevel)
        assertNull(accounts.single().organizationName)
    }

    @Test
    fun `limits and license parse`() = runTest {
        enqueueFixture("account_limits.json")
        enqueueFixture("account_license.json")

        val limits = adGuardApiCall { api.getAccountLimits().toAdGuardResult() }.value()
        val license = adGuardApiCall { api.getAccountLicense().toAdGuardResult() }.value()

        assertEquals("/oapi/v1/account/limits", taken().pathAndQuery())
        assertEquals("/oapi/v1/account/license", taken().pathAndQuery())
        assertEquals(829L, limits.requests?.used)
        assertEquals(300_000L, limits.requests?.limit)
        assertEquals(5L, limits.devices?.limit)
        assertEquals("STARTER", license.licenseType)
        assertNull(license.expirationDate)
    }

    // --- servers and settings ---

    @Test
    fun `server page sends cursor and limit and parses settings`() = runTest {
        enqueueFixture("dns_servers_v2.json")

        val page = adGuardApiCall { api.getDnsServers(cursor = "c1", limit = 100).toAdGuardResult() }.value()

        assertEquals("/oapi/v2/dns_servers?cursor=c1&limit=100", taken().pathAndQuery())
        val server = page.items.orEmpty().single()
        assertEquals("a1b2c3d4", server.id)
        assertEquals(true, server.isDefault)
        assertEquals(2, server.devicesCount)
        assertEquals("NULL_IP", server.settings?.blockingMode?.mode)
        assertNull(page.navigation?.next)
    }

    @Test
    fun `server settings parse every group`() = runTest {
        enqueueFixture("dns_server_settings.json")

        val settings = adGuardApiCall { api.getDnsServerSettings("a1b2c3d4").toAdGuardResult() }.value()

        assertEquals("/oapi/v1/dns_servers/a1b2c3d4/settings", taken().pathAndQuery())
        assertEquals(true, settings.protectionEnabled)
        assertEquals(false, settings.safebrowsing?.blockNewlyRegisteredDomains)
        assertEquals("adguard_dns_filter", settings.filterLists?.filterList?.single()?.filterId)
        assertEquals(0, settings.userRules?.rulesCount)
        assertEquals(false, settings.parental?.enabled)
        assertEquals("4chan", settings.parental?.blockedServices?.first()?.id)
        assertEquals(emptyList<AdGuardScheduleDayDto>(), settings.parental?.schedule?.days)
        assertEquals(true, settings.access?.blockKnownScanners)
        assertEquals(10, settings.blockTtlSeconds)
    }

    @Test
    fun `settings update sends only the given JSON with PUT`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200))
        val body = JsonParser.parseString("""{"safebrowsing_settings":{"block_nrd":true}}""").asJsonObject

        val result = adGuardApiCall { api.updateDnsServerSettings("a1b2c3d4", body).toAdGuardEmptyResult() }

        assertEquals(ApiResult.Success(Unit, 200), result)
        val request = taken()
        assertEquals("PUT", request.method)
        assertEquals("/oapi/v1/dns_servers/a1b2c3d4/settings", request.pathAndQuery())
        assertEquals(body, JsonParser.parseString(request.body.readUtf8()).asJsonObject)
    }

    @Test
    fun `create, rename and delete a server`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"s2","name":"Kids","default":false}"""))

        adGuardApiCall { api.renameDnsServer("s2", AdGuardDnsServerUpdateDto("Kids 2")).toAdGuardEmptyResult() }
        adGuardApiCall { api.deleteDnsServer("s2").toAdGuardEmptyResult() }
        val created = adGuardApiCall {
            api.createDnsServer(AdGuardDnsServerCreateDto("Kids")).toAdGuardResult()
        }.value()

        taken().let {
            assertEquals("PUT", it.method)
            assertEquals("/oapi/v1/dns_servers/s2", it.pathAndQuery())
            assertEquals("""{"name":"Kids 2"}""", it.body.readUtf8())
        }
        taken().let {
            assertEquals("DELETE", it.method)
            assertEquals("/oapi/v1/dns_servers/s2", it.pathAndQuery())
        }
        taken().let {
            assertEquals("POST", it.method)
            assertEquals("/oapi/v1/dns_servers", it.pathAndQuery())
            assertEquals("""{"name":"Kids"}""", it.body.readUtf8())
        }
        assertEquals("s2", created.id)
    }

    // --- devices ---

    @Test
    fun `device page filters by server and parses addresses`() = runTest {
        enqueueFixture("devices_v2.json")

        val page = adGuardApiCall {
            api.getDevices(dnsServerIds = listOf("a1b2c3d4"), limit = 100).toAdGuardResult()
        }.value()

        assertEquals("/oapi/v2/devices?dns_servers=a1b2c3d4&limit=100", taken().pathAndQuery())
        val device = page.items.orEmpty().first()
        assertEquals("ANDROID", device.deviceType)
        assertEquals("tls://d1e2f3a4.d.adguard-dns.com", device.addresses?.dnsOverTlsUrl)
        assertEquals(true, device.settings?.protectionEnabled)
    }

    @Test
    fun `device addresses never print the DoH password`() = runTest {
        enqueueFixture("device.json")

        val device = adGuardApiCall { api.getDevice("d1e2f3a4").toAdGuardResult() }.value()

        // AG-21: the value is there for the app to use, but toString (logs, crash reports) hides it.
        assertTrue(device.addresses?.dnsOverHttpsWithAuthUrl.orEmpty().contains("example-password"))
        assertFalse(device.toString().contains("example-password"))
        assertFalse(device.addresses.toString().contains("example-password"))
    }

    @Test
    fun `device writes send the documented bodies`() = runTest {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(200)) }
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"n1","name":"Pixel","device_type":"ANDROID"}"""))

        adGuardApiCall { api.updateDevice("d1", AdGuardDeviceUpdateDto(dnsServerId = "s2")).toAdGuardEmptyResult() }
        adGuardApiCall {
            api.updateDeviceSettings("d1", AdGuardDeviceSettingsUpdateDto(protectionEnabled = false))
                .toAdGuardEmptyResult()
        }
        adGuardApiCall { api.deleteDevice("d1").toAdGuardEmptyResult() }
        adGuardApiCall {
            api.createDevice(AdGuardDeviceCreateDto(name = "Pixel", deviceType = "ANDROID", dnsServerId = "s1"))
                .toAdGuardResult()
        }

        taken().let {
            assertEquals("PUT /oapi/v1/devices/d1", "${it.method} ${it.pathAndQuery()}")
            assertEquals("""{"dns_server_id":"s2"}""", it.body.readUtf8())
        }
        taken().let {
            assertEquals("PUT /oapi/v1/devices/d1/settings", "${it.method} ${it.pathAndQuery()}")
            assertEquals("""{"protection_enabled":false}""", it.body.readUtf8())
        }
        assertEquals("DELETE /oapi/v1/devices/d1", taken().let { "${it.method} ${it.pathAndQuery()}" })
        taken().let {
            assertEquals("POST /oapi/v1/devices", "${it.method} ${it.pathAndQuery()}")
            val body = JsonParser.parseString(it.body.readUtf8()).asJsonObject
            assertEquals(
                JsonObject().apply {
                    addProperty("name", "Pixel")
                    addProperty("device_type", "ANDROID")
                    addProperty("dns_server_id", "s1")
                },
                body,
            )
        }
    }

    // --- reference data ---

    @Test
    fun `reference lists parse`() = runTest {
        enqueueFixture("filter_lists_v2.json")
        enqueueFixture("web_services.json")
        enqueueFixture("parental_control_categories.json")

        val filters = adGuardApiCall { api.getFilterLists().toAdGuardResult() }.value()
        val services = adGuardApiCall { api.getWebServices().toAdGuardResult() }.value()
        val categories = adGuardApiCall { api.getParentalControlCategories().toAdGuardResult() }.value()

        assertEquals("/oapi/v2/filter_lists", taken().pathAndQuery())
        assertEquals("/oapi/v1/web_services", taken().pathAndQuery())
        assertEquals("/oapi/v1/parental_control_categories", taken().pathAndQuery())
        assertEquals("adguard_dns_filter", filters.items?.first()?.filterId)
        assertEquals("INTERNAL", filters.items?.first()?.type)
        assertEquals("GENERAL", filters.items?.first()?.internal?.categories?.first()?.category)
        assertEquals(195_903L, filters.items?.first()?.rulesCount)
        assertEquals("4chan", services.first().id)
        assertEquals("adult", categories.first().id)
    }

    // --- stats ---

    @Test
    fun `stats time sends timespan and filters and keeps milliseconds`() = runTest {
        enqueueFixture("stats_time_24h.json")

        val time = adGuardApiCall {
            api.getTimeStats(timespan = "LAST_HOUR_24", dnsServerIds = listOf("a1b2c3d4"), deviceIds = listOf("d1", "d2"))
                .toAdGuardResult()
        }.value()

        assertEquals(
            "/oapi/v1/stats/time?timespan=LAST_HOUR_24&dns_servers=a1b2c3d4&devices=d1&devices=d2",
            taken().pathAndQuery(),
        )
        assertEquals(25, time.stats?.size)
        assertEquals(1_795_770_000_000L, time.stats?.first()?.timeMillis)
        assertEquals(164L, time.stats.orEmpty().sumOf { it.value?.queries ?: 0L })
    }

    @Test
    fun `stats lists parse their own keys`() = runTest {
        listOf(
            "stats_domains.json", "stats_companies_detailed.json", "stats_countries.json", "stats_devices.json",
        ).forEach(::enqueueFixture)

        val domains = adGuardApiCall { api.getDomainStats("LAST_HOUR_24", limit = 3).toAdGuardResult() }.value()
        val companies = adGuardApiCall { api.getCompanyDetailedStats("LAST_HOUR_24").toAdGuardResult() }.value()
        val countries = adGuardApiCall { api.getCountryStats("LAST_HOUR_24").toAdGuardResult() }.value()
        val devices = adGuardApiCall { api.getDeviceStats("LAST_HOUR_24").toAdGuardResult() }.value()

        assertEquals("/oapi/v1/stats/domains?timespan=LAST_HOUR_24&limit=3", taken().pathAndQuery())
        assertEquals("/oapi/v1/stats/companies/detailed?timespan=LAST_HOUR_24", taken().pathAndQuery())
        assertEquals("/oapi/v1/stats/countries?timespan=LAST_HOUR_24", taken().pathAndQuery())
        assertEquals("/oapi/v1/stats/devices?timespan=LAST_HOUR_24", taken().pathAndQuery())
        assertEquals("example.com", domains.stats?.first()?.domain)
        assertEquals(20L, domains.stats?.first()?.value?.queries)
        assertEquals("Google", companies.stats?.first()?.companyName)
        assertEquals(5L, companies.stats?.first()?.domainsCount)
        assertEquals("", countries.stats?.first()?.country)
        assertEquals("d1e2f3a4", devices.stats?.first()?.deviceId)
        assertNull(devices.stats?.last()?.lastActivityTimeMillis)
    }

    @Test
    fun `category and blocked-by stats parse`() = runTest {
        enqueueFixture("stats_categories.json")
        enqueueFixture("stats_filter_lists.json")
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"stats":[{"category":"games","blocked":4}]}"""))

        val categories = adGuardApiCall { api.getCategoryStats("LAST_DAYS_30").toAdGuardResult() }.value()
        val filters = adGuardApiCall { api.getFilterListStats("LAST_DAYS_30").toAdGuardResult() }.value()
        val parental = adGuardApiCall { api.getBlockedParentalCategoryStats("LAST_DAYS_30").toAdGuardResult() }.value()

        assertEquals("/oapi/v1/stats/categories?timespan=LAST_DAYS_30", taken().pathAndQuery())
        assertEquals("/oapi/v1/stats/filter_lists?timespan=LAST_DAYS_30", taken().pathAndQuery())
        assertEquals("/oapi/v1/stats/blocked_parental_categories?timespan=LAST_DAYS_30", taken().pathAndQuery())
        assertEquals(listOf("ADS", "TRACKERS", "SOCIAL_MEDIA", "CDN", "OTHERS"), categories.stats?.map { it.categoryType })
        assertEquals(37L, filters.stats?.single()?.blocked)
        assertEquals("games", parental.stats?.single()?.category)
    }

    // --- query log ---

    @Test
    fun `query log sends every filter and parses rows and pages`() = runTest {
        enqueueFixture("query_log.json")

        val log = adGuardApiCall {
            api.getQueryLog(
                timespan = "LAST_HOUR_24",
                dnsServerIds = listOf("a1b2c3d4"),
                deviceIds = listOf("d1e2f3a4"),
                statuses = listOf("REQUEST_BLOCKED", "RESPONSE_BLOCKED"),
                categories = listOf("ADS"),
                search = "example",
                limit = 50,
                cursor = "c2",
            ).toAdGuardResult()
        }.value()

        assertEquals(
            "/oapi/v1/query_log?timespan=LAST_HOUR_24&dns_servers=a1b2c3d4&devices=d1e2f3a4" +
                "&statuses=REQUEST_BLOCKED&statuses=RESPONSE_BLOCKED&categories=ADS&search=example&limit=50&cursor=c2",
            taken().pathAndQuery(),
        )
        val item = log.items.orEmpty().first()
        assertEquals("DOH", item.protocol)
        assertEquals("NONE", item.filtering?.status)
        assertNull(item.filtering?.source)
        assertEquals(true, log.pages?.first()?.current)
        assertEquals(3, log.pages?.size)
    }

    @Test
    fun `clear query log is a DELETE answered with 202`() = runTest {
        server.enqueue(MockResponse().setResponseCode(202))

        val result = adGuardApiCall { api.clearQueryLog().toAdGuardEmptyResult() }

        assertEquals(ApiResult.Success(Unit, 202), result)
        assertEquals("DELETE /oapi/v1/query_log", taken().let { "${it.method} ${it.pathAndQuery()}" })
    }

    // --- failure shapes (AG-6) ---

    @Test
    fun `failure shapes map to defined results`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found","status":"404"}"""))
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{not json"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))

        assertEquals(ApiResult.ServerFailure(401, emptyList()), adGuardApiCall { api.getUser().toAdGuardResult() })
        assertEquals(ApiResult.ServerFailure(404, emptyList()), adGuardApiCall { api.getUser().toAdGuardResult() })
        assertEquals(ApiResult.ServerFailure(429, emptyList()), adGuardApiCall { api.getUser().toAdGuardResult() })
        assertTrue(adGuardApiCall { api.getUser().toAdGuardResult() } is ApiResult.SerializationFailure)
        assertTrue(adGuardApiCall { api.getUser().toAdGuardResult() } is ApiResult.SerializationFailure)
        server.shutdown() // nothing listens any more: a real connection failure
        assertTrue(adGuardApiCall { api.getUser().toAdGuardResult() } is ApiResult.NetworkFailure)
    }

    // --- review 2026-11-28: parity gaps and unparsed shapes ---

    @Test
    fun `company stats and a custom date range use the official names`() = runTest {
        server.enqueue(MockResponse().setBody("""{"stats":[{"company_name":"Google","value":{"queries":22,"blocked":1}}],"navigation":{}}"""))
        server.enqueue(MockResponse().setBody("""{"stats":[]}"""))

        val companies = adGuardApiCall { api.getCompanyStats(timespan = "LAST_DAYS_7", limit = 5).toAdGuardResult() }.value()
        adGuardApiCall { api.getTimeStats(timeFromMillis = 1_000L, timeToMillis = 2_000L).toAdGuardResult() }

        assertEquals("/oapi/v1/stats/companies?timespan=LAST_DAYS_7&limit=5", taken().pathAndQuery())
        assertEquals("/oapi/v1/stats/time?time_from_millis=1000&time_to_millis=2000", taken().pathAndQuery())
        assertEquals(1L, companies.stats?.single()?.value?.blocked)
    }

    @Test
    fun `DoH password calls use the documented methods`() = runTest {
        repeat(3) { server.enqueue(MockResponse()) }

        adGuardApiCall { api.enableDohPassword("d1").toAdGuardEmptyResult() }
        adGuardApiCall { api.resetDohPassword("d1").toAdGuardEmptyResult() }
        adGuardApiCall { api.disableDohPassword("d1").toAdGuardEmptyResult() }

        assertEquals("POST /oapi/v1/devices/d1/doh_password", taken().let { "${it.method} ${it.pathAndQuery()}" })
        assertEquals("PUT /oapi/v1/devices/d1/doh_password/reset", taken().let { "${it.method} ${it.pathAndQuery()}" })
        assertEquals("DELETE /oapi/v1/devices/d1/doh_password", taken().let { "${it.method} ${it.pathAndQuery()}" })
    }

    @Test
    fun `v2 lists accept their id filters`() = runTest {
        enqueueFixture("dns_servers_v2.json")
        enqueueFixture("devices_v2.json")

        adGuardApiCall { api.getDnsServers(dnsServerIds = listOf("a", "b")).toAdGuardResult() }
        adGuardApiCall { api.getDevices(deviceIds = listOf("d")).toAdGuardResult() }

        assertEquals("/oapi/v2/dns_servers?dns_servers=a&dns_servers=b", taken().pathAndQuery())
        assertEquals("/oapi/v2/devices?devices=d", taken().pathAndQuery())
    }

    @Test
    fun `a pause schedule with periods parses`() = runTest {
        // Shape as read back from a throwaway server on 2026-11-28 (the deprecated fields come along; ignored).
        server.enqueue(
            MockResponse().setBody(
                """{"parental_control_settings":{"screen_time_schedule":{"daily_schedule":[{"day_of_week":"MONDAY",""" +
                    """"from_time":{"hours":8,"minutes":0},"to_time":{"hours":12,"minutes":0},"enabled":true,""" +
                    """"periods":[{"start":{"hours":8,"minutes":0},"end":{"hours":12,"minutes":0}},""" +
                    """{"start":{"hours":13,"minutes":0},"end":{"hours":15,"minutes":30}}]}]}}}""",
            ),
        )

        val day = adGuardApiCall { api.getDnsServerSettings("s").toAdGuardResult() }.value()
            .parental?.schedule?.days?.single()

        assertEquals("MONDAY", day?.dayOfWeek)
        assertEquals(listOf(8 to 0, 13 to 0), day?.periods?.map { (it.start?.hours ?: -1) to (it.start?.minutes ?: -1) })
        assertEquals(15 to 30, day?.periods?.last()?.end?.let { (it.hours ?: -1) to (it.minutes ?: -1) })
    }

    @Test
    fun `a custom filter list parses its source and statuses`() = runTest {
        // Shape from the spec (FilterListV2 + CustomFilterListDetails); the owner's account has no custom list.
        server.enqueue(
            MockResponse().setBody(
                """{"items":[{"filter_id":"custom_1","type":"CUSTOM","name":"My list","rules_count":3,""" +
                    """"custom":{"source":{"source_url":"https://example.com/list.txt"},""" +
                    """"sync_status":"NORMAL","availability_status":"AVAILABLE"}}]}""",
            ),
        )

        val custom = adGuardApiCall { api.getFilterLists().toAdGuardResult() }.value().items?.single()

        assertEquals("CUSTOM", custom?.type)
        assertEquals("https://example.com/list.txt", custom?.custom?.source?.sourceUrl)
        assertEquals("NORMAL", custom?.custom?.syncStatus)
        assertEquals("AVAILABLE", custom?.custom?.availabilityStatus)
    }
}
