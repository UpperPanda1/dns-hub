package org.rafee_m.dnshub.domain.adguard

import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.ApiResult

/** What "Check a domain" asks and what its answers mean (plan 2026-12-27-adguard-check-domain, Task 2). */
class AdGuardDomainCheckTest {

    // --- the name ---

    @Test
    fun `a pasted address becomes its name`() {
        assertEquals("example.net", checkableDomain("  https://Example.net:443/a?b=c "))
        assertEquals("example.net", checkableDomain("example.net/path"))
        assertEquals("example.net", checkableDomain("https://user@example.net#top"))
    }

    @Test
    fun `a name with a dot at the end or in capitals is the same name`() = assertEquals("www.example.net", checkableDomain("WWW.Example.NET."))

    @Test
    fun `an international name is asked in its ASCII form`() = assertEquals("xn--mnchen-3ya.de", checkableDomain("München.de"))

    @Test
    fun `what isn't a domain name is refused`() =
        listOf("", " ", "a b", "com", "1.1.1.1", "2606:4700::1111", "https://", "||example.net^", "*.example.net", "faß.de")
            .forEach { assertNull(it, checkableDomain(it)) }

    // --- the answer ---

    private val nothing = AdGuardDomainCheck(AdGuardLogResult.Processed)
    private val blocked = AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.UserRule, rule = "||example.net^")
    private val allOn = AdGuardProtectionState(account = true, server = true, device = true)
    private val refused = ApiResult.ServerFailure(503, emptyList())
    private fun access(vararg domains: String, on: Boolean = true) = AdGuardAccessState(on, emptyList(), emptyList(), domains.toList())

    private fun verdict(
        result: ApiResult<AdGuardDomainCheck>,
        protection: AdGuardProtectionState = allOn,
        access: AdGuardAccessState? = access(),
    ) = adGuardDomainVerdict(result, "example.net", access, protection)

    private fun ok(check: AdGuardDomainCheck) = ApiResult.Success(check, 200)

    @Test
    fun `with protection off nothing is blocked, and that is what is said`() {
        assertEquals(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Server), verdict(ok(nothing), allOn.copy(server = false)))
        assertEquals(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Device), verdict(ok(nothing), allOn.copy(device = false)))
    }

    @Test
    fun `the switch that rules over the others is named first`() {
        val off = AdGuardProtectionState(account = false, server = false, device = false)
        assertEquals(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Account), verdict(ok(nothing), off))
        assertEquals(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Server), verdict(ok(nothing), off.copy(account = null)))
    }

    @Test
    fun `a switch that isn't known leaves a doubt`() =
        assertEquals(AdGuardDomainVerdict.Answer(nothing, protectionUnknown = true), verdict(ok(nothing), allOn.copy(account = null)))

    @Test
    fun `with the switches known to be on there is no doubt left`() {
        assertEquals(AdGuardDomainVerdict.Answer(nothing, protectionUnknown = false), verdict(ok(nothing)))
        assertEquals(AdGuardDomainVerdict.Answer(blocked, protectionUnknown = false), verdict(ok(blocked), AdGuardProtectionState(null, null, null)))
    }

    @Test
    fun `what AdGuard blocks is blocked, whatever the switches say`() =
        assertEquals(AdGuardDomainVerdict.Answer(blocked), verdict(ok(blocked), allOn.copy(server = false)))

    @Test
    fun `an error for a name on the Access list is Access refusing it`() {
        assertEquals(AdGuardDomainVerdict.RefusedByAccess, verdict(refused, access = access("||example.net^")))
        // Access refuses with protection off too [live 2026-12-26].
        assertEquals(AdGuardDomainVerdict.RefusedByAccess, verdict(refused, allOn.copy(server = false), access("example.net")))
    }

    @Test
    fun `Access that refuses everybody refuses AdGuard's own check too`() {
        val everybody = AdGuardAccessState(true, emptyList(), listOf("0.0.0.0/0"), emptyList())
        assertEquals(AdGuardDomainVerdict.ClientsRefused, adGuardAccessVerdict(everybody, "example.net"))
        assertNull("off", adGuardAccessVerdict(everybody.copy(enabled = false), "example.net"))
        assertNull("one address", adGuardAccessVerdict(everybody.copy(disallowed = listOf("192.0.2.1")), "example.net"))
        // The name is the better reason: it holds for every client, allowed ones too.
        assertEquals(AdGuardDomainVerdict.RefusedByAccess, adGuardAccessVerdict(everybody.copy(domains = listOf("example.net")), "example.net"))
    }

    @Test
    fun `any other error isn't an answer`() {
        assertNull("not on the list", verdict(refused, access = access("||example.org^")))
        assertNull("Access is off", verdict(refused, access = access("||example.net^", on = false)))
        assertNull("Access isn't known", verdict(refused, access = null))
        assertNull("offline", verdict(ApiResult.NetworkFailure(IOException("offline")), access = access("||example.net^")))
        assertNull("the device is gone", verdict(ApiResult.ServerFailure(404, emptyList()), access = access("||example.net^")))
        assertNull("unreadable", verdict(ApiResult.SerializationFailure(IllegalStateException()), access = access("||example.net^")))
    }

    @Test
    fun `the settings are read only for an answer that needs them`() {
        assertTrue(needsSettings(ok(nothing)))
        assertTrue(needsSettings(refused))
        assertFalse(needsSettings(ok(blocked)))
        assertFalse(needsSettings(ApiResult.ServerFailure(404, emptyList())))
        assertFalse(needsSettings(ApiResult.NetworkFailure(IOException("offline"))))
    }

    // --- where it is changed ---

    private fun way(source: AdGuardLogSource?, result: AdGuardLogResult = AdGuardLogResult.Blocked, category: String? = null) =
        adGuardCheckWay(AdGuardDomainVerdict.Answer(AdGuardDomainCheck(result, source, categoryId = category)), "d1")

    @Test
    fun `every reason leads to the page that holds it`() {
        val expected = mapOf(
            AdGuardLogSource.UserRule to AdGuardCheckWay.UserRules,
            AdGuardLogSource.Blocklist to AdGuardCheckWay.Blocklists,
            AdGuardLogSource.Service to AdGuardCheckWay.Services,
            AdGuardLogSource.Security to AdGuardCheckWay.Security,
            AdGuardLogSource.NewDomain to AdGuardCheckWay.Security,
            AdGuardLogSource.Typosquatting to AdGuardCheckWay.Security,
            AdGuardLogSource.Homoglyph to AdGuardCheckWay.Security,
            AdGuardLogSource.Adult to AdGuardCheckWay.Parental,
            AdGuardLogSource.SafeSearch to AdGuardCheckWay.Parental,
            AdGuardLogSource.YouTube to AdGuardCheckWay.Parental,
            AdGuardLogSource.Schedule to AdGuardCheckWay.Parental,
            AdGuardLogSource.Category to AdGuardCheckWay.Category("news"),
        )
        assertEquals("a new reason needs its page", AdGuardLogSource.entries.toSet(), expected.keys)
        expected.forEach { (source, page) -> assertEquals(source.name, page, way(source, category = "news")) }
    }

    @Test
    fun `a list of one's own leads to the website, for the Blocklists page doesn't show it`() {
        fun list(id: String) = adGuardCheckWay(AdGuardDomainVerdict.Answer(AdGuardDomainCheck(AdGuardLogResult.Blocked, AdGuardLogSource.Blocklist, id)), "d1")
        assertEquals("own lists stand on the same page", AdGuardCheckWay.Blocklists, list("custom_5113"))
        assertEquals(AdGuardCheckWay.Blocklists, list("adguard_dns_filter"))
    }

    @Test
    fun `a category AdGuard didn't name leads to Parental control`() = assertEquals(AdGuardCheckWay.Parental, way(AdGuardLogSource.Category))

    @Test
    fun `without a reason there is no page to lead to`() = assertNull(way(null, AdGuardLogResult.Processed))

    @Test
    fun `a switch that is off leads to the switch`() {
        assertEquals(AdGuardCheckWay.Home, adGuardCheckWay(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Account), "d1"))
        assertEquals(AdGuardCheckWay.Home, adGuardCheckWay(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Server), "d1"))
        assertEquals(AdGuardCheckWay.Device("d1"), adGuardCheckWay(AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Device), "d1"))
        assertEquals(AdGuardCheckWay.Access, adGuardCheckWay(AdGuardDomainVerdict.RefusedByAccess, "d1"))
        assertEquals(AdGuardCheckWay.Access, adGuardCheckWay(AdGuardDomainVerdict.ClientsRefused, "d1"))
        assertNull("nothing in the app brings requests back", adGuardCheckWay(AdGuardDomainVerdict.RequestsUsedUp(february), "d1"))
    }

    private val february = LocalDate.of(2027, 2, 1)

    @Test
    fun `a used-up month overrules what the filters say, not what Access refuses`() {
        val usedUp = AdGuardMonth(AdGuardRequestLimit.UsedUp, february)
        assertEquals(AdGuardDomainVerdict.RequestsUsedUp(february), AdGuardDomainVerdict.Answer(blocked).inMonth(usedUp))
        assertEquals(AdGuardDomainVerdict.RequestsUsedUp(february), AdGuardDomainVerdict.NothingFiltered(AdGuardProtectionPart.Server).inMonth(usedUp))
        assertEquals(AdGuardDomainVerdict.RefusedByAccess, AdGuardDomainVerdict.RefusedByAccess.inMonth(usedUp))
        listOf(null, AdGuardMonth(AdGuardRequestLimit.NearlyUsedUp, february)).forEach {
            assertEquals(AdGuardDomainVerdict.Answer(blocked), AdGuardDomainVerdict.Answer(blocked).inMonth(it))
        }
    }

    @Test
    fun `which site was checked never shows in a log line`() =
        assertFalse("example.net" in AdGuardDomainVerdict.Answer(blocked).toString())
}
