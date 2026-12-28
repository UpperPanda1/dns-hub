package org.rafee_m.dnshub.data.adguard.settings

import java.io.IOException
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
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebApi
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebListSourceDto
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebNewListDto
import org.rafee_m.dnshub.domain.ApiResult
import org.rafee_m.dnshub.domain.adguard.AdGuardListPreview
import org.rafee_m.dnshub.domain.adguard.AdGuardListProblem
import org.rafee_m.dnshub.domain.adguard.AdGuardListSource
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** The website's calls for the account's own blocklists. Answers are AdGuard's of 2026-12-27 and 2026-12-28, addresses replaced. */
class AdGuardCustomListCallsTest {

    private lateinit var server: MockWebServer
    private lateinit var web: AdGuardWebApi

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        web = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create()).build().create(AdGuardWebApi::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun sent(): RecordedRequest = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)) { "no request" }

    private val source = AdGuardListSource("https://example.org/list.txt")
    private val withLogin = AdGuardListSource("https://example.org/list.txt", "me", "secret")

    @Test
    fun `the preview sends the address, and a login only when there is one`() = runTest {
        answer("""{"legible":true,"content":"! Title\n||ads.example^","illegitimacy_reason":null}""")
        assertEquals(AdGuardListPreview("! Title\n||ads.example^"), (web.previewList(source) as ApiResult.Success).value)
        val request = sent()
        assertEquals("POST /api/v1/filters/custom/preview", "${request.method} ${request.path}")
        assertEquals("""{"source_url":"https://example.org/list.txt"}""", request.body.readUtf8())

        answer("""{"legible":true,"content":""}""")
        web.previewList(withLogin)
        assertEquals("""{"source_url":"https://example.org/list.txt","username":"me","password":"secret"}""", sent().body.readUtf8())

        answer("""{"legible":true,"content":""}""")
        web.previewList(AdGuardListSource("https://example.org/list.txt", " ", ""))
        assertEquals("""{"source_url":"https://example.org/list.txt"}""", sent().body.readUtf8())
    }

    @Test
    fun `a list AdGuard can't use comes with its reason`() = runTest {
        val reasons = mapOf(
            "INVALID_CONTENT_TYPE" to AdGuardListProblem.NotText,
            "INVALID_CONTENT" to AdGuardListProblem.NoRules,
            "CONTENT_TOO_LARGE" to AdGuardListProblem.TooLarge,
            "SOMETHING_NEW" to AdGuardListProblem.Unknown,
        )
        for ((reason, problem) in reasons) {
            answer("""{"legible":false,"content":"<!doctype html>","illegitimacy_reason":"$reason"}""")
            assertEquals(AdGuardListPreview("<!doctype html>", problem), (web.previewList(source) as ApiResult.Success).value)
        }
        answer("{}")
        assertTrue("no word about it is no yes", web.previewList(source) is ApiResult.SerializationFailure)
    }

    @Test
    fun `adding sends name, description and source, the description only when there is one`() = runTest {
        answer("")
        assertTrue(web.addList("Mine", "By hand", withLogin) is ApiResult.Success)
        val request = sent()
        assertEquals("POST /api/v1/filters/custom", "${request.method} ${request.path}")
        assertEquals(
            """{"name":"Mine","description":"By hand","source":{"source_url":"https://example.org/list.txt","username":"me","password":"secret"}}""",
            request.body.readUtf8(),
        )
        answer("")
        web.addList("Mine", " ", source)
        assertEquals("""{"name":"Mine","source":{"source_url":"https://example.org/list.txt"}}""", sent().body.readUtf8())
    }

    @Test
    fun `each refusal is told apart, wherever AdGuard puts its code`() = runTest {
        val refusals = listOf(
            // A typo in the path gets this too, not only a wrong login.
            """{"error_code":"CUSTOM_FILTER_SOURCE_FORBIDDEN","message":null,"fields":[]}""" to AdGuardListProblem.NoAccess,
            """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"source_url","error_code":"CUSTOM_FILTER_SOURCE_UNREACHABLE","message":"x"}]}"""
                to AdGuardListProblem.NotFound,
            """{"error_code":"ALREADY_EXISTS","message":null,"fields":[]}""" to AdGuardListProblem.AlreadyAdded,
            """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"custom_filters","error_code":"FIELD_REACHED_LIMIT"}]}""" to AdGuardListProblem.TooMany,
            """{"error_code":"BAD_REQUEST","message":null,"fields":[{"field":"name","error_code":"FIELD_WRONG_VALUE"}]}""" to AdGuardListProblem.Unknown,
            "<html>" to AdGuardListProblem.Unknown,
        )
        for ((body, problem) in refusals) {
            answer(body, code = 400)
            assertEquals(problem, web.addList("Mine", null, source).listProblem())
        }
        assertEquals(AdGuardListProblem.NoAnswer, ApiResult.NetworkFailure(IOException()).listProblem())
        assertNull(ApiResult.Success(Unit, 200).listProblem())
    }

    @Test
    fun `what is sent never prints the address or the login`() {
        val dto = AdGuardWebListSourceDto("https://example.org/private-path", "me", "secret")
        for (text in listOf("$dto", "${AdGuardWebNewListDto("Mine", null, dto)}")) {
            assertFalse(text, "secret" in text || "private-path" in text)
        }
    }

    @Test
    fun `a change sends only what changed, and an empty description`() = runTest {
        answer("")
        assertTrue(web.changeList("custom_7", name = "New", description = null) is ApiResult.Success)
        val request = sent()
        assertEquals("POST /api/v1/filters/custom/custom_7", "${request.method} ${request.path}")
        assertEquals("""{"name":"New"}""", request.body.readUtf8())
        answer("")
        web.changeList("custom_7", name = null, description = "")
        assertEquals("""{"description":""}""", sent().body.readUtf8())
        answer("""{"message":"Requested resource not found","status":"404"}""", code = 404)
        assertEquals(404, (web.changeList("custom_7", "x", null) as ApiResult.ServerFailure).status)
    }

    @Test
    fun `removing and updating are the website's calls`() = runTest {
        answer("")
        assertTrue(web.removeList("custom_7") is ApiResult.Success)
        assertEquals("DELETE /api/v1/filters/custom/custom_7", sent().let { "${it.method} ${it.path}" })
        answer("")
        assertTrue(web.updateLists() is ApiResult.Success)
        assertEquals("POST /api/v1/filters/custom/sync", sent().let { "${it.method} ${it.path}" })
    }
}
