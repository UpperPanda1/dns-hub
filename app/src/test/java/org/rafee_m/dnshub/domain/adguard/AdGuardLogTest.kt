package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a logged request means, and which requests share a row (plan 2026-12-23-adguard-logs, Task 2). */
class AdGuardLogTest {

    // --- result ---

    @Test
    fun `blocked and allowed statuses win whatever the source`() {
        (AdGuardLogSource.entries + null).forEach { source ->
            assertEquals(AdGuardLogResult.Blocked, adGuardLogResult("REQUEST_BLOCKED", source))
            assertEquals(AdGuardLogResult.Blocked, adGuardLogResult("RESPONSE_BLOCKED", source))
            assertEquals(AdGuardLogResult.Unblocked, adGuardLogResult("REQUEST_ALLOWED", source))
            assertEquals(AdGuardLogResult.Unblocked, adGuardLogResult("RESPONSE_ALLOWED", source))
        }
    }

    @Test
    fun `modified means blocked for adult sites and threats, modified for the rest`() {
        val blocked = (AdGuardLogSource.entries + null)
            .filter { adGuardLogResult("MODIFIED", it) == AdGuardLogResult.Blocked }

        assertEquals(
            listOf(
                AdGuardLogSource.Security, AdGuardLogSource.Adult, AdGuardLogSource.NewDomain,
                AdGuardLogSource.Typosquatting, AdGuardLogSource.Homoglyph,
            ),
            blocked,
        )
        // Seen live 2026-12-23: these sites open.
        assertEquals(AdGuardLogResult.Modified, adGuardLogResult("MODIFIED", AdGuardLogSource.SafeSearch))
        assertEquals(AdGuardLogResult.Modified, adGuardLogResult("MODIFIED", AdGuardLogSource.YouTube))
        assertEquals(AdGuardLogResult.Modified, adGuardLogResult("MODIFIED", null))
    }

    @Test
    fun `no status, and one AdGuard adds later, is processed`() {
        listOf("NONE", "UNKNOWN", null, "", "SOMETHING_NEW").forEach { status ->
            (AdGuardLogSource.entries + null).forEach { source ->
                assertEquals(AdGuardLogResult.Processed, adGuardLogResult(status, source))
            }
        }
    }

    @Test
    fun `every source of the API is known, a new one is none`() {
        val api = listOf(
            "FILTERS", "USER_FILTER", "SAFEBROWSING", "PARENTAL_SAFE_SEARCH", "PARENTAL_YOUTUBE", "PARENTAL_ADULT",
            "PARENTAL_BLOCKED_SERVICE", "PARENTAL_FILTERING_CATEGORY", "PARENTAL_SCHEDULE", "NEWLY_REGISTERED_DOMAINS",
            "TYPOSQUATTING", "HOMOGLYPH",
        )
        assertEquals(AdGuardLogSource.entries, api.map { AdGuardLogSource.fromApi(it) })
        assertNull(AdGuardLogSource.fromApi("SOMETHING_NEW"))
        assertNull(AdGuardLogSource.fromApi(null))
    }

    @Test
    fun `response codes get their usual names`() {
        assertEquals("NOERROR", adGuardResponseCode("RcodeSuccess"))
        assertEquals("NXDOMAIN", adGuardResponseCode("RcodeNameError"))
        assertEquals("SERVFAIL", adGuardResponseCode("RcodeServerFailure"))
        assertEquals("BADVERS", adGuardResponseCode("RcodeBadVers"))
        assertNull(adGuardResponseCode(null))
        assertNull(adGuardResponseCode(" "))
    }

    // --- folding ---

    private fun entry(
        time: Long,
        domain: String = "example.com",
        type: String = "A",
        device: String = "d1",
        result: AdGuardLogResult = AdGuardLogResult.Processed,
        id: String? = null,
    ) = AdGuardLogEntry(timeMillis = time, domain = domain, requestType = type, deviceId = device, result = result, id = id)

    private fun fold(vararg entries: AdGuardLogEntry) = emptyList<AdGuardLogRow>().plusLogEntries(entries.toList())

    @Test
    fun `the lookups of one visit are one row`() {
        val rows = fold(entry(10_300, type = "AAAA"), entry(10_100, type = "HTTPS"), entry(10_000, type = "A"), entry(9_900, type = "A"))

        assertEquals(1, rows.size)
        assertEquals(4, rows.single().entries.size)
        assertEquals(10_300, rows.single().newest.timeMillis)
        assertEquals("each type once, first asked first", listOf("A", "HTTPS", "AAAA"), rows.single().requestTypes)
    }

    @Test
    fun `two seconds fold, one millisecond more doesn't`() {
        assertEquals(1, fold(entry(12_000), entry(10_000)).size)
        assertEquals(2, fold(entry(12_001), entry(10_000)).size)
    }

    @Test
    fun `the two seconds count from the row's newest request, so a busy site isn't one endless row`() {
        assertEquals(listOf(2, 2), fold(entry(13_000), entry(11_500), entry(10_000), entry(8_500)).map { it.entries.size })
    }

    @Test
    fun `different results, reasons, devices or names never share a row`() {
        val base = entry(10_000).copy(source = AdGuardLogSource.Blocklist, blocklistId = "a", rule = "r", serviceId = "s", categoryId = "c")
        listOf(
            base.copy(result = AdGuardLogResult.Blocked),
            base.copy(deviceId = "d2"),
            base.copy(domain = "www.example.com"),
            base.copy(source = AdGuardLogSource.UserRule),
            base.copy(blocklistId = "b"),
            base.copy(rule = "r2"),
            base.copy(serviceId = "s2"),
            base.copy(categoryId = "c2"),
        ).forEach { other -> assertEquals(other.toString(), 2, fold(base, other).size) }
        assertEquals("the same twice folds", 1, fold(base, base).size)
    }

    @Test
    fun `only neighbours fold, the order stays`() {
        val rows = fold(entry(10_000), entry(9_900, domain = "other.com"), entry(9_800))

        assertEquals(listOf("example.com", "other.com", "example.com"), rows.map { it.newest.domain })
    }

    @Test
    fun `a visit split over two pages gives the same rows as in one page`() {
        val all = listOf(entry(10_300, type = "HTTPS"), entry(10_100), entry(9_000, "b.com"), entry(8_900, "b.com"), entry(2_000, "c.com"))

        val whole = emptyList<AdGuardLogRow>().plusLogEntries(all)
        (0..all.size).forEach { cut ->
            val split = emptyList<AdGuardLogRow>().plusLogEntries(all.take(cut)).plusLogEntries(all.drop(cut))
            assertEquals("cut at $cut", whole, split)
        }
    }

    @Test
    fun `an entry newer than the row above never folds into it`() {
        // The log is newest first; an answer that isn't must not hide a request under a wrong time.
        assertEquals(2, fold(entry(10_000), entry(10_500)).size)
    }

    // --- keys ---

    @Test
    fun `equal requests apart from each other get different keys`() {
        val rows = fold(entry(10_000), entry(10_000, "b.com"), entry(10_000), entry(10_000, "b.com"), entry(10_000))

        assertEquals(5, rows.size)
        assertEquals("keys are unique", 5, rows.map { it.key }.toSet().size)
    }

    @Test
    fun `keys stay unique and unchanged when a page is added`() {
        val first = fold(entry(10_000), entry(10_000, "b.com"))
        val both = first.plusLogEntries(listOf(entry(10_000), entry(10_000, "b.com")))

        assertEquals(first.map { it.key }, both.take(2).map { it.key })
        assertEquals(4, both.map { it.key }.toSet().size)
    }

    @Test
    fun `the website's id is the key, and a repeated id still gives different keys`() {
        val rows = fold(entry(10_000, id = "x"), entry(5_000, id = "x"))

        assertEquals("x", rows.first().key)
        assertNotEquals(rows[0].key, rows[1].key)
    }

    // --- not grouped, and newer requests on top ---

    @Test
    fun `without grouping every request is a row, and switching back gives the same rows`() {
        val entries = listOf(entry(10_300, type = "HTTPS"), entry(10_100), entry(9_000, "b.com"), entry(9_000, "b.com"))
        val folded = emptyList<AdGuardLogRow>().plusLogEntries(entries)
        val flat = folded.regrouped(fold = false)

        assertEquals(2, folded.size)
        assertEquals(entries, flat.map { it.entries.single() })
        assertEquals("still no key twice", 4, flat.map { it.key }.toSet().size)
        assertEquals(folded, flat.regrouped(fold = true))
    }

    @Test
    fun `newer requests go on top, the rows below keep their keys`() {
        val old = fold(entry(10_000), entry(5_000, "b.com"))
        val all = old.withNewerLogEntries(listOf(entry(30_000, "d.com"), entry(20_000, "c.com")))

        assertEquals(listOf("d.com", "c.com", "example.com", "b.com"), all.map { it.newest.domain })
        assertEquals(old.map { it.key }, all.drop(2).map { it.key })
        assertEquals("nothing new changes nothing", old, old.withNewerLogEntries(emptyList()))
    }

    @Test
    fun `a visit split between old and new is one row that keeps its key`() {
        val old = fold(entry(10_000, type = "A"), entry(5_000, "b.com"))
        val all = old.withNewerLogEntries(listOf(entry(30_000, "c.com"), entry(10_400, type = "AAAA"), entry(10_200, type = "HTTPS")))

        assertEquals(listOf("c.com", "example.com", "b.com"), all.map { it.newest.domain })
        assertEquals(listOf("A", "HTTPS", "AAAA"), all[1].requestTypes)
        assertEquals("the place in the list is held by this key", old[0].key, all[1].key)
    }

    @Test
    fun `a split visit longer than two seconds stays two rows, and so does everything without grouping`() {
        val old = fold(entry(10_000), entry(8_500))
        assertEquals(1, old.size)
        assertEquals("8,500 is more than two seconds before 11,000", 2, old.withNewerLogEntries(listOf(entry(11_000))).size)
        assertEquals(2, fold(entry(10_000)).withNewerLogEntries(listOf(entry(10_100)), fold = false).size)
    }

    @Test
    fun `a request that is shown already isn't added again, and equal keys get a counter`() {
        val old = fold(entry(10_000, id = "x"))
        assertEquals(old, old.withNewerLogEntries(listOf(entry(10_000, id = "x"))))

        val same = fold(entry(10_000), entry(9_000, "b.com")).withNewerLogEntries(listOf(entry(20_000, "c.com"), entry(10_000)), fold = false)
        assertEquals(same.size, same.map { it.key }.toSet().size)
    }

    // --- personal data ---

    @Test
    fun `toString shows neither the site nor the client`() {
        val secret = entry(10_000, "private.example").copy(
            client = AdGuardLogClient(country = "DE", city = "Berlin", network = "Street 1", asn = 64500, ipAddress = "192.0.2.1"),
        )
        val text = "$secret ${secret.client} ${fold(secret)}"

        listOf("private.example", "Berlin", "Street 1", "64500", "192.0.2.1").forEach { assertFalse(it, it in text) }
        assertTrue(AdGuardLogClient().isEmpty)
        assertFalse(secret.client.isEmpty)
    }
}
