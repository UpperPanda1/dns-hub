package org.rafee_m.dnshub.data.adguard.api

import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import retrofit2.Response
import java.io.EOFException
import java.io.IOException

class AdGuardApiCallTest {

    @Test
    fun `success with a body maps to Success`() {
        val result = Response.success(200, "value").toAdGuardResult()

        assertEquals(ApiResult.Success("value", 200), result)
    }

    @Test
    fun `success without a body maps to SerializationFailure`() {
        val result = Response.success<String>(200, null).toAdGuardResult()

        assertTrue(result is ApiResult.SerializationFailure)
    }

    @Test
    fun `empty success maps to Success of Unit`() {
        assertEquals(ApiResult.Success(Unit, 200), Response.success<Unit>(200, null).toAdGuardEmptyResult())
    }

    @Test
    fun `401 with an empty body maps to ServerFailure 401 without problems`() {
        val result = Response.error<String>(401, "".toResponseBody()).toAdGuardResult()

        assertEquals(ApiResult.ServerFailure(401, emptyList()), result)
    }

    @Test
    fun `400 ErrorResponse keeps its problems`() {
        val body = """{"error_code":"FIELD_REACHED_LIMIT","fields":[{"field":"rules","error_code":"FIELD_REACHED_LIMIT"}]}"""
        val result = Response.error<Unit>(400, body.toResponseBody()).toAdGuardEmptyResult()

        assertEquals(
            ApiResult.ServerFailure(
                400,
                listOf(ApiProblem("FIELD_REACHED_LIMIT"), ApiProblem("FIELD_REACHED_LIMIT", "rules")),
            ),
            result,
        )
    }

    @Test
    fun `adGuardApiCall maps IOException to NetworkFailure`() = runTest {
        val error = IOException("offline")

        val result = adGuardApiCall<String> { throw error }

        assertEquals(ApiResult.NetworkFailure(error), result)
    }

    @Test
    fun `adGuardApiCall maps parse errors to SerializationFailure`() = runTest {
        val result = adGuardApiCall<String> { throw IllegalStateException("Expected BEGIN_OBJECT") }

        assertTrue(result is ApiResult.SerializationFailure)
    }

    @Test
    fun `adGuardApiCall maps Gson's IOException-typed parse errors to SerializationFailure, not NetworkFailure`() =
        runTest {
            // Gson reports a malformed or empty body with IOException subclasses; they are server bugs, not "offline".
            val malformed = adGuardApiCall<String> { throw MalformedJsonException("Expected ':'") }
            val empty = adGuardApiCall<String> { throw EOFException("End of input at line 1 column 1") }

            assertTrue(malformed is ApiResult.SerializationFailure)
            assertTrue(empty is ApiResult.SerializationFailure)
        }

    @Test
    fun `adGuardApiCall rethrows cancellation`() = runTest {
        try {
            adGuardApiCall<String> { throw CancellationException("cancelled") }
            fail("CancellationException must propagate")
        } catch (expected: CancellationException) {
            assertEquals("cancelled", expected.message)
        }
    }
}
