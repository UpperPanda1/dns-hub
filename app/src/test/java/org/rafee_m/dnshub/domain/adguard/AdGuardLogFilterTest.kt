package org.rafee_m.dnshub.domain.adguard

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the Logs tab's filters mean and ask for (plan 2026-12-23-adguard-log-filters, Task 1). */
class AdGuardLogFilterTest {

    private val now = 1_800_000_000_000L
    private fun AdGuardLogFilter.asked() = query("s1", now)

    @Test
    fun `without a filter the whole log of the current server is asked for`() {
        val query = AdGuardLogFilter().asked()

        assertEquals(listOf("s1"), query.serverIds)
        assertNull(query.fromMillis)
        assertNull(query.toMillis)
        assertNull(query.search)
        assertNull(query.status)
        assertTrue((query.deviceIds + query.countries + query.contents + query.companyIds + query.categories).isEmpty())
        assertTrue(query.canGrow)
        assertFalse(AdGuardLogFilter().isSet)
        assertEquals(0, AdGuardLogFilter().count)
    }

    @Test
    fun `every filter reaches the query`() {
        val query = AdGuardLogFilter(
            status = AdGuardLogResult.Blocked,
            search = " Goo ",
            servers = AdGuardLogServers.Some(mapOf("s2" to "Kids", "s3" to "Work")),
            devices = mapOf("d1" to "Pixel"),
            countries = setOf("US", "UNKNOWN_COUNTRY"),
            contents = setOf(AdGuardLogContent.Ads, AdGuardLogContent.Cdn),
            companies = mapOf("google" to "Google"),
            categories = setOf(AdGuardParentalCategory.Dating),
        ).asked()

        assertEquals(AdGuardLogResult.Blocked, query.status)
        assertEquals("Goo", query.search)
        assertEquals(listOf("s2", "s3"), query.serverIds)
        assertEquals(listOf("d1"), query.deviceIds)
        assertEquals(listOf("US", "UNKNOWN_COUNTRY"), query.countries)
        assertEquals(listOf("ADS", "CDN"), query.contents)
        assertEquals(listOf("google"), query.companyIds)
        assertEquals(listOf("dating"), query.categories)
        assertEquals("all servers is no server filter", emptyList<String>(), AdGuardLogFilter(servers = AdGuardLogServers.All).asked().serverIds)
    }

    // --- period ---

    @Test
    fun `a shortcut counts back from now and stays open at the end`() {
        val query = AdGuardLogFilter(period = AdGuardLogPeriod.Last(AdGuardLogRange.Days7)).asked()
        assertEquals(now - 7 * 86_400_000L, query.fromMillis)
        assertNull(query.toMillis)
        assertTrue(query.canGrow)
    }

    @Test
    fun `the shortcuts are the website's twelve, from one minute to 90 days`() {
        assertEquals(
            listOf(1L, 5L, 15L, 30L, 60L, 360L, 720L, 1_440L, 2_880L, 10_080L, 43_200L, 129_600L),
            AdGuardLogRange.entries.map { it.millis / 60_000 },
        )
    }

    @Test
    fun `fixed ends are kept, a start after the end is swapped`() {
        fun between(from: Long?, to: Long?) = AdGuardLogFilter(period = AdGuardLogPeriod.Between(from, to)).asked()

        assertEquals(10L to 20L, between(10, 20).let { it.fromMillis to it.toMillis })
        assertEquals(10L to 20L, between(20, 10).let { it.fromMillis to it.toMillis })
        assertEquals(null to 20L, between(null, 20).let { it.fromMillis to it.toMillis })
        assertFalse("nothing new can appear before a fixed end", between(10, 20).canGrow)
        assertTrue(between(10, null).canGrow)
    }

    @Test
    fun `a day and time in the phone's zone, an end with its whole minute`() {
        val dhaka = ZoneId.of("Asia/Dhaka")
        val date = LocalDate.of(2026, 12, 23)
        val start = adGuardLogPeriodEnd(date, LocalTime.of(14, 30), dhaka, isEnd = false)

        assertEquals(java.time.Instant.parse("2026-12-23T08:30:00Z").toEpochMilli(), start)
        assertEquals(start + 59_999, adGuardLogPeriodEnd(date, LocalTime.of(14, 30), dhaka, isEnd = true))
        // 02:30 doesn't exist on the night the clocks go forward: it must still give a time, not crash.
        adGuardLogPeriodEnd(LocalDate.of(2026, 3, 29), LocalTime.of(2, 30), ZoneId.of("Europe/Berlin"), isEnd = false)
    }

    // --- search ---

    @Test
    fun `search is trimmed, and a copied xn-- name is searched the way the log stores it`() {
        assertNull(adGuardLogSearch("  "))
        assertEquals("goo", adGuardLogSearch(" goo "))
        assertEquals("еріс.com", adGuardLogSearch("xn--e1awd7f.com"))
        assertEquals("www.münchen.de", adGuardLogSearch("www.XN--mnchen-3ya.de"))
        assertEquals("a broken one stays as typed", "xn--", adGuardLogSearch("xn--"))
    }

    // --- counting, website only ---

    @Test
    fun `each kind of filter counts once, status and search show themselves`() {
        val all = AdGuardLogFilter(
            status = AdGuardLogResult.Blocked, search = "x", period = AdGuardLogPeriod.Last(AdGuardLogRange.Hour1),
            servers = AdGuardLogServers.All, devices = mapOf("a" to "A", "b" to "B"), countries = setOf("US"),
            contents = setOf(AdGuardLogContent.Ads), companies = mapOf("c" to "C"), categories = setOf(AdGuardParentalCategory.Audio),
        )
        assertEquals(7, all.count)
        assertTrue(AdGuardLogFilter(search = "x").isSet)
        assertTrue(AdGuardLogFilter(status = AdGuardLogResult.Processed).isSet)
        assertFalse(AdGuardLogFilter(search = " ").isSet)
    }

    @Test
    fun `only companies and parental categories need the website's log`() {
        assertTrue(AdGuardLogFilter(companies = mapOf("google" to "Google")).asked().needsWebsite)
        assertTrue(AdGuardLogFilter(categories = setOf(AdGuardParentalCategory.Adult)).needsWebsite)
        assertFalse(
            AdGuardLogFilter(
                status = AdGuardLogResult.Blocked, search = "x", period = AdGuardLogPeriod.Last(AdGuardLogRange.Hour1),
                servers = AdGuardLogServers.All, devices = mapOf("a" to "A"), countries = setOf("US"), contents = setOf(AdGuardLogContent.Ads),
            ).asked().needsWebsite,
        )
    }

    @Test
    fun `other servers drop the devices, another account drops everything but the status`() {
        val filter = AdGuardLogFilter(status = AdGuardLogResult.Blocked, search = "x", devices = mapOf("d" to "D"), countries = setOf("US"))

        assertEquals(emptyMap<String, String>(), filter.withServers(AdGuardLogServers.All).devices)
        assertEquals(setOf("US"), filter.withServers(AdGuardLogServers.All).countries)
        assertEquals("the same servers keep them", filter, filter.withServers(AdGuardLogServers.Current))
        assertEquals(AdGuardLogFilter(status = AdGuardLogResult.Blocked), filter.forAnotherServer())
    }

    @Test
    fun `the 25 parental categories are AdGuard's`() {
        assertEquals(25, AdGuardParentalCategory.entries.map { it.apiValue }.toSet().size)
        assertEquals(AdGuardParentalCategory.Weapons, AdGuardParentalCategory.fromApi("weapons"))
        assertNull(AdGuardParentalCategory.fromApi("something_new"))
    }

    @Test
    fun `toString shows neither the search nor names`() {
        val filter = AdGuardLogFilter(search = "secret-site", devices = mapOf("d" to "Kids tablet"))
        val text = "$filter ${filter.asked()}"
        assertFalse("secret-site" in text)
        assertFalse("Kids" in text)
    }

    // --- choosing servers ---

    @Test
    fun `servers are ticked and unticked, none means all, only the own one is the normal state`() {
        val names = mapOf("s1" to "Main", "s2" to "Kids")
        fun AdGuardLogServers.tap(id: String) = toggled(id, currentServer = "s1", names)

        assertEquals(setOf("s1"), AdGuardLogServers.Current.chosenIds("s1"))
        assertEquals(AdGuardLogServers.Some(names), AdGuardLogServers.Current.tap("s2"))
        assertEquals(AdGuardLogServers.Some(mapOf("s2" to "Kids")), AdGuardLogServers.Current.tap("s2").tap("s1"))
        assertEquals(AdGuardLogServers.Current, AdGuardLogServers.Current.tap("s2").tap("s2"))
        assertEquals(AdGuardLogServers.All, AdGuardLogServers.Current.tap("s1"))
        assertEquals("from all servers to just this one", AdGuardLogServers.Some(mapOf("s2" to "Kids")), AdGuardLogServers.All.tap("s2"))
    }
}
