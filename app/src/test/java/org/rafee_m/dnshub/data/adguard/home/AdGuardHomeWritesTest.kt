package org.rafee_m.dnshub.data.adguard.home

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The account's protection switch, the app's first private write (plan 2026-12-24-adguard-home-switches, Task 1). */
class AdGuardHomeWritesTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        web = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build()
            .create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `the change is a PUT with its one field and nothing else`() = runTest {
        // AdGuard answers 200 to an empty change too (live 2026-12-24), so a missing field would look like a success.
        listOf(true, false).forEach { on ->
            server.enqueue(MockResponse())
            assertTrue(web.setAccountProtected(on) is ApiResult.Success)
            val sent = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
            assertEquals("PUT /api/v1/account/settings", "${sent.method} ${sent.path}")
            assertEquals("""{"protection_enabled":$on}""", sent.body.readUtf8())
        }
    }

    @Test
    fun `refused and offline are passed on`() = runTest {
        // 400 comes with an empty body (live 2026-12-24).
        listOf(400, 401, 403, 500).forEach { code ->
            server.enqueue(MockResponse().setResponseCode(code))
            assertEquals(code, (web.setAccountProtected(false) as ApiResult.ServerFailure).status)
        }
        server.shutdown()
        assertTrue(web.setAccountProtected(false) is ApiResult.NetworkFailure)
    }
}
