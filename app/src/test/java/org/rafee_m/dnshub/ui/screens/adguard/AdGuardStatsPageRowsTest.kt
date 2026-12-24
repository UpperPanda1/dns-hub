package org.rafee_m.dnshub.ui.screens.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.rafee_m.dnshub.data.adguard.web.AdGuardWebCompanyRowDto
import org.rafee_m.dnshub.domain.adguard.AdGuardCompanies
import org.rafee_m.dnshub.domain.adguard.AdGuardCompany
import org.rafee_m.dnshub.domain.adguard.AdGuardDestinations
import org.rafee_m.dnshub.domain.adguard.AdGuardStatsRow
import org.rafee_m.dnshub.viewmodel.adguard.AdGuardStatsList

/** The keys of the Companies and Traffic destination rows: a lazy list crashes on two equal ones. */
class AdGuardStatsPageRowsTest {

    private fun company(id: String?, requests: Long, topDomain: String? = null) = AdGuardCompany(id, null, requests, 0, 1, topDomain, null)

    @Test
    fun `companies that look the same keep their own rows and keys`() {
        val same = listOf(company("dpdns.org", 5), company("dpdns.org", 3), company(null, 2), company(null, 1))
        val rows = pageRows(AdGuardStatsList.Companies(AdGuardCompanies(same)))
        assertEquals(listOf(5L, 3L, 2L, 1L), rows.map { it.requests })
        assertEquals("four different keys", 4, rows.map { it.key }.toSet().size)
    }

    @Test
    fun `a row's key doesn't depend on the order, so an open sheet stays with its company`() {
        val list = listOf(company("a.example", 5), company("b.example", 3))
        fun keys(rows: List<AdGuardCompany>) = pageRows(AdGuardStatsList.Companies(AdGuardCompanies(rows))).associate { it.requests to it.key }
        assertEquals(keys(list), keys(list.reversed()))
    }

    @Test
    fun `destinations have their code as key`() {
        val rows = pageRows(AdGuardStatsList.Destinations(AdGuardDestinations(listOf(AdGuardStatsRow("US", null, 9, 1), AdGuardStatsRow("QN", null, 2, 0)))))
        assertEquals(listOf("country US", "country QN"), rows.map { it.key })
    }

    @Test
    fun `a row never prints the site it stands for`() {
        val rows = pageRows(AdGuardStatsList.Companies(AdGuardCompanies(listOf(company("secret.example", 5, "www.secret.example")))))
        assertFalse("secret" in rows.toString())
        val dto = AdGuardWebCompanyRowDto(topQueriesDomain = "www.secret.example", topBlockedDomain = "ads.secret.example")
        assertFalse("secret" in dto.toString())
    }
}
