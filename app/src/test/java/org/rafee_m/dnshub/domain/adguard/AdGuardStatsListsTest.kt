package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Rules of the Companies and Traffic destination pages (plan 2026-12-24-adguard-companies-destinations, Task 2). */
class AdGuardStatsListsTest {

    private fun company(id: String, requests: Long, blocked: Long) = AdGuardCompany(id, null, requests, blocked, 1, id, null)

    /** One device's companies as AdGuard ordered them with `sort=BLOCKED` [live 2026-12-24]. */
    private val websiteOrder = listOf(
        company("google", 5005, 426), company("wing.st", 250, 28), company("microsoft", 1000, 5), company("softbank", 188, 5), company("markmonitor", 7, 5),
    )

    @Test
    fun `blocked first is the website's order, equal ones by requests`() {
        assertEquals(websiteOrder, websiteOrder.reversed().sortedFor(AdGuardCompanySort.Blocked))
        assertEquals(websiteOrder, websiteOrder.sortedBy { it.id }.sortedFor(AdGuardCompanySort.Blocked))
    }

    @Test
    fun `requested first ignores what was blocked`() {
        assertEquals(
            listOf("google", "microsoft", "wing.st", "softbank", "markmonitor"),
            websiteOrder.sortedFor(AdGuardCompanySort.Requests).map { it.id },
        )
    }

    @Test
    fun `only the blocked requests of a row keep everything else of its question`() {
        val filter = AdGuardLogFilter(devices = mapOf("d1" to "Pixel"), countries = setOf("US"))
        val pick = AdGuardStatsPick.Company("google", "Google")
        val all = filter.forStatsPick(pick, AdGuardStatsSpan.Days7, websiteLog = true)
        assertNull(all?.status)
        assertEquals(all?.copy(status = AdGuardLogResult.Blocked), filter.forStatsPick(pick, AdGuardStatsSpan.Days7, websiteLog = true, onlyBlocked = true))
        assertNull("still nowhere", filter.forStatsPick(pick, AdGuardStatsSpan.Days7, websiteLog = false, onlyBlocked = true))
    }

    @Test
    fun `a row never prints the site it stands for`() {
        assertFalse("google" in websiteOrder.toString())
        assertFalse("google" in AdGuardCompanyTypes("google", "google", emptyList()).toString())
    }
}
