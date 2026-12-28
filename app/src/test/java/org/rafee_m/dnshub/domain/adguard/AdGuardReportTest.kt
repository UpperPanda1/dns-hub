package org.rafee_m.dnshub.domain.adguard

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The website's "Report blocking issue" (its code read 2026-12-28, build 959f1d2b): the same fields in the same order. */
class AdGuardReportTest {

    private val blocked = AdGuardLogEntry(
        timeMillis = 1, domain = "shop.example", result = AdGuardLogResult.Blocked, source = AdGuardLogSource.Blocklist,
        blocklistId = "adguard_dns_filter", rule = "||shop.example^",
    )

    private fun fields(url: String?) = requireNotNull(url).toHttpUrl().let { u -> u.queryParameterNames.map { it to u.queryParameter(it) } }

    @Test
    fun `a site blocked by a list opens the form filled in`() {
        val url = blockingReportUrl(blocked, "AdGuard DNS filter", listOf(27, 1, 27))

        assertTrue(url, requireNotNull(url).startsWith("https://reports.adguard.com/new_issue.html?_plc=en&"))
        assertFalse("as the website: a space is %20, never +", "+" in url)
        assertEquals(
            listOf(
                "_plc" to "en", "scheme_version" to "4", "product_type" to "dns", "dns_setup" to "router", "dns_server" to "private",
                "regular_filters" to "1,27", "problem_type" to "incorrectBlocking", "dns_report_source" to "filter",
                "dns_report_domain" to "shop.example", "dns_report_filter_name" to "AdGuard DNS filter", "dns_report_rule" to "||shop.example^",
            ),
            fields(url),
        )
    }

    @Test
    fun `characters of a rule survive the address`() {
        val rule = "||a.example^\$denyallow=b.example|c.example&x=1#y"
        assertEquals(rule, fields(blockingReportUrl(blocked.copy(rule = rule), "L", emptyList())).toMap()["dns_report_rule"])
        assertNull("no list known, no empty field", fields(blockingReportUrl(blocked, "L", emptyList())).toMap()["regular_filters"])
    }

    @Test
    fun `a lookalike names the site it was taken for`() {
        val entry = blocked.copy(domain = "gogle.example", source = AdGuardLogSource.Typosquatting, blocklistId = null, rule = "xn--mnchen-3ya.example")
        val fields = fields(blockingReportUrl(entry, null, emptyList())).toMap()
        assertEquals("typosquatting", fields["dns_report_source"])
        assertEquals("münchen.example", fields["dns_report_matched_domain"])
        assertNull(fields["dns_report_rule"])
    }

    @Test
    fun `it is offered only where AdGuard could correct something`() {
        val nothing = listOf(
            "not blocked" to blocked.copy(result = AdGuardLogResult.Processed),
            "unblocked" to blocked.copy(result = AdGuardLogResult.Unblocked),
            "an own list" to blocked.copy(blocklistId = "custom_5113"),
            "an own rule" to blocked.copy(source = AdGuardLogSource.UserRule),
            "a service" to blocked.copy(source = AdGuardLogSource.Service),
            "no rule" to blocked.copy(rule = " "),
            "no list" to blocked.copy(blocklistId = null),
        )
        for ((why, entry) in nothing) assertNull(why, blockingReportUrl(entry, "AdGuard DNS filter", listOf(1)))
        assertNull("its name isn't known yet", blockingReportUrl(blocked, null, listOf(1)))
    }
}
