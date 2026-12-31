package org.rafee_m.dnshub.data.adguard.logs

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.auth.AdGuardCredential
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebLogLinkDto
import org.rafee_m.dnshub.data.network.AdGuardCredentialSource
import org.rafee_m.dnshub.data.network.AdGuardHeadersInterceptor
import org.rafee_m.dnshub.data.network.AdGuardRefreshLocks
import org.rafee_m.dnshub.data.network.adGuardAccountClient
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.account.AccountId
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The log as a file, through the client the app builds for an account. Answers are AdGuard's of 2026-12-30 and 2026-12-31. */
class AdGuardLogExportTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    private object Token : AdGuardCredentialSource {
        override fun credential(accountId: AccountId): AdGuardCredential = AdGuardCredential.OAuth("token", "refresh", Long.MAX_VALUE)
        override fun adGuardAccountId(accountId: AccountId): Long? = null
        override fun replaceToken(accountId: AccountId, new: AdGuardCredential.OAuth) = error("no refresh expected")
        override fun expire(accountId: AccountId) = error("nobody is signed out here")
    }

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        val client = adGuardAccountClient(
            base = OkHttpClient(),
            account = AccountId("a"),
            credentials = Token,
            locks = AdGuardRefreshLocks(),
            refresh = { error("no refresh expected") },
            headers = AdGuardHeadersInterceptor(userAgent = "test", language = { "" }),
            allowedHost = server.hostName,
            allowedScheme = "http",
            allowedPort = server.port,
        )
        web = Retrofit.Builder().baseUrl(server.url("/")).client(client).addConverterFactory(GsonConverterFactory.create()).build()
            .create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun sent(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }
    private fun RecordedRequest.line() = "$method $path"

    private fun link(format: String) = "/public_api/v1/query_log/download/0f8fad5b-d9cb-469f-a165-70867728950e?format=$format"

    private val zip: ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("dns_query_logs.csv"))
            // Not compressible, so that the file is longer than one part of the body.
            it.write(ByteArray(40_000) { i -> (i * 31 % 251 xor (i / 7)).toByte() })
        }
    }.toByteArray()

    /** As AdGuard sends it: in parts, without a length. */
    private fun file(bytes: ByteArray = zip) = MockResponse().setHeader("Content-Type", "application/zip").setChunkedBody(Buffer().write(bytes), 4_096)

    /** Where the file would be written; [opened] says whether it was touched at all. */
    private class Place(private val works: Boolean = true) {
        var opened = false
        var bytes: ByteArray? = null

        fun write(content: InputStream): Boolean {
            opened = true
            // As on Android, where whatever goes wrong comes out as "no".
            return try {
                bytes = content.readBytes()
                works
            } catch (_: IOException) {
                false
            }
        }
    }

    @Test
    fun `the log is asked for in its format and fetched without the sign-in`() = runTest {
        for (format in AdGuardLogFormat.entries) {
            val name = if (format == AdGuardLogFormat.Csv) "CSV" else "JSON"
            val place = Place()
            answer("""{"download_link":"${link(name)}"}""")
            server.enqueue(file())
            assertEquals(true, (web.exportLog(format, write = place::write) as ApiResult.Success).value)
            assertArrayEquals("every byte", zip, place.bytes)
            sent().let {
                assertEquals("POST /api/v1/query_log/download_link?format=$name", it.line())
                assertEquals("Bearer token", it.getHeader("Authorization"))
            }
            sent().let {
                assertEquals("GET ${link(name)}", it.line())
                assertNull("the link needs no sign-in", it.getHeader("Authorization"))
            }
        }
    }

    @Test
    fun `a link that isn't exactly AdGuard's is never opened`() = runTest {
        val good = link("CSV")
        val odd = listOf(
            "\"https://evil.example$good\"", "\"//evil.example$good\"", "\"/public_api/v1/query_log/download/../../x?format=CSV\"",
            "\"${link("JSON")}\"", "\"$good&to=x\"", "\"${good.substringBefore('?')}\"", "\"/public_api/v1/query_log/download/?format=CSV\"",
            "\"/api/v1/account\"", "\"\"", "null",
        )
        val place = Place()
        for (value in odd) {
            answer("""{"download_link":$value}""")
            assertTrue(value, web.exportLog(AdGuardLogFormat.Csv, write = place::write) is ApiResult.SerializationFailure)
        }
        assertEquals("only the question, each time", odd.size, server.requestCount)
        assertFalse(place.opened)
    }

    @Test
    fun `without a file from AdGuard the place isn't touched`() = runTest {
        val place = Place()
        // In either step; AdGuard's 429 is plain text.
        answer("Too many requests", 429)
        assertEquals(429, (web.exportLog(AdGuardLogFormat.Csv, write = place::write) as ApiResult.ServerFailure).status)
        answer("""{"download_link":"${link("CSV")}"}""")
        answer("Too many requests", 429)
        assertEquals(429, (web.exportLog(AdGuardLogFormat.Csv, write = place::write) as ApiResult.ServerFailure).status)
        // A 200 that isn't a ZIP file, or nothing at all, or gone after the headers.
        for (response in listOf(file("<html>".toByteArray()), file("P".toByteArray()), MockResponse())) {
            answer("""{"download_link":"${link("CSV")}"}""")
            server.enqueue(response)
            assertTrue(web.exportLog(AdGuardLogFormat.Csv, write = place::write) is ApiResult.SerializationFailure)
        }
        answer("""{"download_link":"${link("CSV")}"}""")
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertTrue(web.exportLog(AdGuardLogFormat.Csv, write = place::write) is ApiResult.NetworkFailure)
        server.shutdown()
        assertTrue(web.exportLog(AdGuardLogFormat.Csv, write = place::write) is ApiResult.NetworkFailure)
        assertFalse("an older file there is still whole", place.opened)
    }

    @Test
    fun `a connection that breaks in the middle is the connection's fault, a full disk isn't`() = runTest {
        answer("""{"download_link":"${link("CSV")}"}""")
        server.enqueue(file().setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        val cut = Place()
        assertTrue(web.exportLog(AdGuardLogFormat.Csv, write = cut::write) is ApiResult.NetworkFailure)
        assertTrue("it had begun", cut.opened)

        answer("""{"download_link":"${link("CSV")}"}""")
        server.enqueue(file())
        assertEquals(false, (web.exportLog(AdGuardLogFormat.Csv, write = Place(works = false)::write) as ApiResult.Success).value)
    }

    @Test
    fun `the link doesn't print itself`() = assertFalse("0f8fad5b" in AdGuardWebLogLinkDto(link("CSV")).toString())
}
