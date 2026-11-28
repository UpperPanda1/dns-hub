package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.rafee_m.dnshub.domain.ApiProblem
import org.rafee_m.dnshub.domain.ApiResult
import java.io.IOException

/** AG-6: every failure shape maps to a defined [AdGuardProblem]. */
class AdGuardProblemTest {

    private fun failure(status: Int, vararg problems: ApiProblem) =
        ApiResult.ServerFailure(status, problems.toList())

    @Test
    fun `success is not a problem`() {
        assertNull(ApiResult.Success(Unit, 200).adGuardProblem())
    }

    @Test
    fun `network failure is Offline`() {
        assertEquals(AdGuardProblem.Offline, ApiResult.NetworkFailure(IOException()).adGuardProblem())
    }

    @Test
    fun `serialization failure is Unknown`() {
        assertEquals(AdGuardProblem.Unknown, ApiResult.SerializationFailure(IllegalStateException()).adGuardProblem())
    }

    @Test
    fun `401 is Expired`() {
        assertEquals(AdGuardProblem.Expired, failure(401).adGuardProblem())
    }

    @Test
    fun `403 or ACCESS_FORBIDDEN is Forbidden`() {
        assertEquals(AdGuardProblem.Forbidden, failure(403).adGuardProblem())
        assertEquals(AdGuardProblem.Forbidden, failure(400, ApiProblem("ACCESS_FORBIDDEN")).adGuardProblem())
    }

    @Test
    fun `404 is NotFound`() {
        assertEquals(AdGuardProblem.NotFound, failure(404).adGuardProblem())
    }

    @Test
    fun `plan code is PlanRequired`() {
        assertEquals(
            AdGuardProblem.PlanRequired,
            failure(400, ApiProblem("INSUFFICIENT_LICENSE_TYPE")).adGuardProblem(),
        )
    }

    @Test
    fun `limit codes and a bare 429 are LimitReached with the field when given`() {
        assertEquals(
            AdGuardProblem.LimitReached(field = "rules"),
            failure(400, ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_REACHED_LIMIT", "rules")).adGuardProblem(),
        )
        assertEquals(
            AdGuardProblem.LimitReached(field = null),
            failure(400, ApiProblem("RESOURCE_REACHED_LIMIT")).adGuardProblem(),
        )
        assertEquals(AdGuardProblem.LimitReached(field = null), failure(429).adGuardProblem())
    }

    @Test
    fun `TOO_MANY_REQUESTS is TooManyRequests`() {
        assertEquals(
            AdGuardProblem.TooManyRequests,
            failure(429, ApiProblem("TOO_MANY_REQUESTS")).adGuardProblem(),
        )
    }

    @Test
    fun `400 with field problems is Invalid with those fields`() {
        assertEquals(
            AdGuardProblem.Invalid(fields = listOf("name")),
            failure(400, ApiProblem("BAD_REQUEST"), ApiProblem("FIELD_WRONG_VALUE", "name")).adGuardProblem(),
        )
    }

    @Test
    fun `other failures and unknown codes are Unknown`() {
        assertEquals(AdGuardProblem.Unknown, failure(500).adGuardProblem())
        assertEquals(AdGuardProblem.Unknown, failure(400).adGuardProblem())
        assertEquals(AdGuardProblem.Unknown, failure(400, ApiProblem("SOMETHING_NEW")).adGuardProblem())
    }
}
