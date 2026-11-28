package org.rafee_m.dnshub.data.adguard.api

import org.junit.Assert.assertEquals
import org.junit.Test
import org.rafee_m.dnshub.domain.ApiProblem

/**
 * Bodies below are real AdGuard answers (probe 2026-11-26, owner's account 2026-11-28; docs/API.md §3.1).
 */
class AdGuardErrorParserTest {

    @Test
    fun `ErrorResponse yields the top code and one problem per field`() {
        val body = """{"error_code":"BAD_REQUEST","message":null,"fields":[""" +
            """{"field":"username","error_code":"FIELD_WRONG_VALUE","message":"username is required"}]}"""

        assertEquals(
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_WRONG_VALUE", field = "username")),
            AdGuardErrorParser.parse(body),
        )
    }

    @Test
    fun `OAuth error yields its error_code`() {
        val body = """{"error":"unauthorized","error_code":"2fa_required","error_description":"2FA is required"}"""

        assertEquals(listOf(ApiProblem("2fa_required")), AdGuardErrorParser.parse(body))
    }

    @Test
    fun `OAuth error with a null error_code falls back to error`() {
        val body = """{"error":"invalid_grant","error_code":null,"error_description":"Invalid refresh token"}"""

        assertEquals(listOf(ApiProblem("invalid_grant")), AdGuardErrorParser.parse(body))
    }

    @Test
    fun `404 shape yields no problems`() {
        assertEquals(emptyList<ApiProblem>(), AdGuardErrorParser.parse("""{"message":"Not Found","status":"404"}"""))
    }

    @Test
    fun `400 parameter shape yields no problems`() {
        val body = """{"success":false,"error":"Invalid request parameter"}"""

        assertEquals(emptyList<ApiProblem>(), AdGuardErrorParser.parse(body))
    }

    @Test
    fun `empty, blank, null and malformed bodies yield no problems`() {
        listOf(null, "", "   ", "{not json", "[1,2]", "\"text\"").forEach { body ->
            assertEquals("body=$body", emptyList<ApiProblem>(), AdGuardErrorParser.parse(body))
        }
    }

    @Test
    fun `field entries without a code are skipped`() {
        val body = """{"error_code":"BAD_REQUEST","fields":[{"field":"name"},null,{"error_code":"FIELD_REQUIRED"}]}"""

        assertEquals(
            listOf(ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REQUIRED")),
            AdGuardErrorParser.parse(body),
        )
    }
}
