package org.rafee_m.dnshub.data.adguard.web

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.api.AdGuardStatsRowDto
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT

/**
 * Every private call the app declares is one AdGuard's website makes (D16, plan 2026-12-23-adguard-logs, Task 1b). The
 * snapshot `tools/adguard-api/private-api-paths.txt` is refreshed from the website's public code; when AdGuard drops a call the
 * app uses, this test names it.
 */
class AdGuardWebApiPathsTest {

    private val used: List<String> = AdGuardWebApi::class.java.declaredMethods.mapNotNull { method ->
        method.getAnnotation(GET::class.java)?.let { "GET /${it.value}" }
            ?: method.getAnnotation(POST::class.java)?.let { "POST /${it.value}" }
            ?: method.getAnnotation(PUT::class.java)?.let { "PUT /${it.value}" }
            ?: method.getAnnotation(DELETE::class.java)?.let { "DELETE /${it.value}" }
    }.map { it.replace(Regex("""\{[^}]+\}"""), "{id}") }

    // Unit tests run in the module's folder (app/).
    private val snapshot: Set<String> = File("../tools/adguard-api/private-api-paths.txt").readLines()
        .filter(String::isNotBlank).map { it.trim().replace(Regex("""\s+"""), " ") }.toSet()

    @Test
    fun `the lists are read`() {
        // Guards the test itself: with nothing read, the check below would pass.
        assertTrue(used.isNotEmpty())
        assertEquals(128, snapshot.size)
    }

    /** These addresses come from AdGuard's answers to the two exports, so the website's code doesn't hold them (live 2026-12-29 and 2026-12-30). */
    private val fromAnAnswer = setOf("GET /public_api/v1/settings/export/{id}", "GET /public_api/v1/query_log/download/{id}")

    @Test
    fun `every private call is one the website makes`() {
        assertEquals(emptyList<String>(), used.filterNot { it in snapshot || it in fromAnAnswer })
    }

    @Test
    fun `no answer class reads an icon address`() {
        // icons.adguard.org is never contacted (AG-22): what isn't declared can't be loaded by mistake.
        val classes = listOf(
            AdGuardWebQueryLogDto::class.java, AdGuardWebLogItemDto::class.java, AdGuardWebLogRequestDto::class.java,
            AdGuardWebLogCompanyDto::class.java, AdGuardWebLogResponseDto::class.java, AdGuardWebLogIpInfoDto::class.java,
            AdGuardWebLogNameDto::class.java, AdGuardWebStatsDto::class.java, AdGuardWebClientRowDto::class.java, AdGuardStatsRowDto::class.java,
            AdGuardWebParentalDto::class.java, AdGuardWebServiceGroupDto::class.java, AdGuardWebFilteringInfoDto::class.java,
            AdGuardWebListPreviewDto::class.java,
        )
        assertEquals(emptyList<String>(), classes.flatMap { it.declaredFields.toList() }.map { it.name }.filter { "icon" in it.lowercase() })
    }
}
