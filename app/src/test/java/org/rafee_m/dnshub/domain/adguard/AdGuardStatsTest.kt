package org.rafee_m.dnshub.domain.adguard

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The rules of the Stats tab (plan 2026-12-23-adguard-stats, Task 3). */
class AdGuardStatsTest {

    private val filter = AdGuardLogFilter(
        servers = AdGuardLogServers.Some(mapOf("s2" to "Kids")),
        devices = mapOf("d1" to "Pixel"),
        countries = setOf("US"),
    )

    private fun pick(pick: AdGuardStatsPick, website: Boolean = true) =
        filter.forStatsPick(pick, AdGuardStatsSpan.Days7, website)

    /** What every tap takes along: the website's links lose the period (F3). */
    private val base = filter.copy(period = AdGuardLogPeriod.Last(AdGuardLogRange.Days7))

    @Test
    fun `a tap keeps the period, servers, devices and countries`() {
        assertEquals(base, pick(AdGuardStatsPick.All))
        assertEquals(base.copy(status = AdGuardLogResult.Blocked), pick(AdGuardStatsPick.Blocked))
        assertEquals(base.copy(contents = setOf(AdGuardLogContent.Ads)), pick(AdGuardStatsPick.Content(AdGuardLogContent.Ads)))
        assertEquals(base.copy(search = "example.com"), pick(AdGuardStatsPick.Domain("example.com")))
        assertEquals(base.copy(search = "AS64500"), pick(AdGuardStatsPick.Client(64500)))
        assertEquals(base.copy(companies = mapOf("google" to "Google")), pick(AdGuardStatsPick.Company("google", "Google")))
        assertEquals(base.copy(categories = setOf(AdGuardParentalCategory.Dating)), pick(AdGuardStatsPick.Category("dating")))
    }

    @Test
    fun `a destination replaces the country filter`() {
        assertEquals(base.copy(countries = setOf("SG")), pick(AdGuardStatsPick.Country("SG")))
    }

    @Test
    fun `every period of the statistics exists in the log`() {
        AdGuardStatsSpan.entries.forEach { span ->
            val period = filter.forStatsPick(AdGuardStatsPick.All, span, true)?.period
            assertEquals(AdGuardLogPeriod.Last(span.logRange), period)
        }
        assertEquals(
            listOf(3_600_000L, 86_400_000L, 7 * 86_400_000L, 30 * 86_400_000L, 90 * 86_400_000L),
            AdGuardStatsSpan.entries.map { it.logRange.millis },
        )
    }

    @Test
    fun `what the log can't be asked for leads nowhere`() {
        // Rows of the official API have no id.
        assertNull(pick(AdGuardStatsPick.Company(null, "Google")))
        // A category AdGuard adds later; and the official log ignores every parental category (F7 of the log's filters).
        assertNull(pick(AdGuardStatsPick.Category("brand-new")))
        assertNull(pick(AdGuardStatsPick.Category("dating"), website = false))
        assertNull(pick(AdGuardStatsPick.Company("google", "Google"), website = false))
    }

    @Test
    fun `a company without a name is searched by its id, which is its site`() {
        // As a company filter both logs would ignore it and answer with everything (live 2026-12-23).
        assertEquals(base.copy(search = "proton.me"), pick(AdGuardStatsPick.Company("proton.me", null)))
    }

    @Test
    fun `percentages are rounded once, from the counters`() {
        assertEquals(1, percentOf(5, 932))
        assertEquals(0, percentOf(1, 932))
        // 23.498: AdGuard sends 23.5 and its website makes 24 of it, so its five types add up to 101.
        assertEquals(23, percentOf(219, 932))
        assertEquals(61, percentOf(566, 932))
        assertEquals(100, percentOf(932, 932))
        assertEquals("nothing asked", 0, percentOf(0, 0))
    }

    @Test
    fun `totals are the sum of the points`() {
        val stats = AdGuardStats(AdGuardStatsSpan.Hours24, points = listOf(AdGuardStatsPoint(1, 3_000_000_000, 5), AdGuardStatsPoint(2, 7, 1)))
        assertEquals(3_000_000_007, stats.requests)
        assertEquals(6, stats.blocked)
    }

    @Test
    fun `a day is labelled with its own date in the zones around the account's`() {
        // The account's day starts at midnight in Dhaka (UTC+6), 18:00Z of the day before (F8).
        val start = Instant.parse("2026-12-22T18:00:00Z").toEpochMilli()
        listOf("Asia/Dhaka", "Europe/Berlin", "Asia/Tokyo", "UTC").forEach { zone ->
            val shown = Instant.ofEpochMilli(AdGuardStatsSpan.Days7.labelMillis(start)).atZone(ZoneId.of(zone)).toLocalDate()
            assertEquals(zone, LocalDate.of(2026, 12, 23), shown)
        }
        assertEquals("hours are exact", start, AdGuardStatsSpan.Hours24.labelMillis(start))
        assertEquals("minutes are exact", start, AdGuardStatsSpan.Hour1.labelMillis(start))
    }

    @Test
    fun `where the user was isn't printed`() {
        val row = AdGuardStatsRow("secret.example", "secret.example", 1, 0)
        val client = AdGuardStatsClient(1, "secret network", "DE", 1, 0)
        assertFalse("secret" in "$row $client ${AdGuardStatsPick.Domain("secret.example")}")
        assertFalse("secret" in AdGuardStats(AdGuardStatsSpan.Hours24, emptyList(), domains = listOf(row), clients = listOf(client)).toString())
    }

    @Test
    fun `a company's row leads to the log unless only an id would find it`() {
        fun pick(id: String?, name: String?, website: Boolean) = AdGuardStatsRow(id, name, 1, 0).companyPick(website)
        assertEquals(AdGuardStatsPick.Company("google", "Google"), pick("google", "Google", website = true))
        assertNull("the official log doesn't know the website's ids", pick("google", "Google", website = false))
        assertNull(pick(null, "Google", website = false))
        assertEquals("found by search", AdGuardStatsPick.Company("signal.org", null), pick("signal.org", null, website = false))
        assertEquals("signal.org", pick("signal.org", null, website = false)?.let { AdGuardLogFilter().forStatsPick(it, AdGuardStatsSpan.Days7, false) }?.search)
    }
}
