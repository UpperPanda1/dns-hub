package org.rafee_m.dnshub.domain.adguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList.AllowedClients
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList.DisallowedClients
import org.rafee_m.dnshub.domain.adguard.AdGuardAccessList.DisallowedDomains

/** What an Access entry means, what the app writes, and which change locks this phone out (plan 2026-12-24-adguard-access, Task 1). */
class AdGuardAccessTest {

    private fun build(list: AdGuardAccessList, typed: String, existing: List<String> = emptyList(), replacing: String? = null) =
        buildAccessEntries(list, typed, existing, replacing)

    private fun valid(vararg entries: String) = AdGuardAccessInput.Valid(entries.toList())

    private fun invalid(value: String, error: AdGuardAccessError) = AdGuardAccessInput.Invalid(value, error)

    // --- clients ---

    @Test
    fun `a network number is written the way AdGuard stores it`() {
        for (typed in listOf("1234", "as1234", "AS 1234", "AS01234", "ASN1234", "AS1234")) {
            assertEquals(typed, valid("AS1234"), build(DisallowedClients, typed))
        }
    }

    @Test
    fun `a number AdGuard stores but can't use is refused, a stored one is named`() {
        assertEquals(valid("AS2147483647"), build(DisallowedClients, "2147483647"))
        assertEquals(AdGuardAccessKind.Network, adGuardAccessRow(DisallowedClients, "AS2147483647").kind)
        for (high in listOf("AS2147483648", "AS4200000000", "AS4294967294")) {
            assertEquals(invalid(high, AdGuardAccessError.StopsServer), build(AllowedClients, high))
            assertEquals(AdGuardAccessKind.StopsServer, adGuardAccessRow(AllowedClients, high).kind)
        }
    }

    @Test
    fun `addresses and ranges keep the user's spelling, a prefix loses its zeros`() {
        for (typed in listOf("1.1.1.1", "192.168.1.5/24", "2001:DB8::/32", "::1", "::ffff:1.2.3.4", "0.0.0.0/0", "::/0", "10.0.0.1/32", "::1/128")) {
            assertEquals(valid(typed), build(AllowedClients, typed))
        }
        assertEquals(valid("10.0.0.0/8"), build(DisallowedClients, "10.0.0.0/08"))
    }

    @Test
    fun `what AdGuard refuses as a client is refused before it is sent`() {
        for (typed in listOf(
            "AS0", "AS4294967295", "AS4294967296", "99999999999", "1.1.1.1/33", "::1/129", "1.1.1.1/", "1.1.1.1/a", "1.1.1.1/8/8", "01.2.3.4", "1.2.3",
            "1.2.3.256", "fe80::1%eth0", "::ffff:1.2.3", "1:2:3:4:5:6:7:1.2.3.4", "example.com", "AS12 34",
        )) {
            assertEquals(invalid(typed, AdGuardAccessError.NotClient), build(DisallowedClients, typed))
        }
    }

    // --- domains ---

    @Test
    fun `each form of a domain is kept as typed`() {
        for (typed in listOf("example.com", "*.example.com", "||example.com^", "@@||www.example.com^", "/^ads[0-9]\\./", "||example.com^\$dnstype=AAAA", "||com^")) {
            assertEquals(valid(typed), build(DisallowedDomains, typed))
        }
    }

    @Test
    fun `an international name is written as DNS carries it, in every form`() {
        assertEquals(valid("xn--mnchen-3ya.de"), build(DisallowedDomains, "münchen.de"))
        assertEquals(valid("*.xn--mnchen-3ya.de"), build(DisallowedDomains, "*.münchen.de"))
        assertEquals(valid("||xn--mnchen-3ya.de^"), build(DisallowedDomains, "||münchen.de^"))
        assertEquals(valid("@@||xn--mnchen-3ya.de^\$dnstype=A"), build(DisallowedDomains, "@@||münchen.de^\$dnstype=A"))
        // No safe conversion: another name would be refused (see adGuardAsciiDomain).
        assertEquals(invalid("straße.de", AdGuardAccessError.NoEffect), build(DisallowedDomains, "straße.de"))
        assertEquals(invalid("||straße.de^", AdGuardAccessError.NoEffect), build(DisallowedDomains, "||straße.de^"))
    }

    @Test
    fun `the final dot of a full name goes, with it the entry would do nothing`() {
        assertEquals(valid("example.com"), build(DisallowedDomains, "example.com."))
        assertEquals(valid("*.example.com"), build(DisallowedDomains, "*.example.com."))
        assertEquals(valid("||example.com^\$important"), build(DisallowedDomains, "||example.com.^\$important"))
    }

    @Test
    fun `entries that would do nothing are refused with the reason`() {
        for (typed in listOf("*", "! note", "# note", "!rule||example.com^")) {
            assertEquals(invalid(typed, AdGuardAccessError.NoEffect), build(DisallowedDomains, typed))
        }
        for (typed in listOf("https://a.example/", "a.example/path")) {
            assertEquals(invalid(typed, AdGuardAccessError.WebAddress), build(DisallowedDomains, typed))
        }
        for (typed in listOf("not a domain", "1.2.3.4", "-x-", "::1")) {
            assertEquals(invalid(typed, AdGuardAccessError.NotDomain), build(DisallowedDomains, typed))
        }
    }

    @Test
    fun `a rule with letters DNS can't carry is refused, a pattern isn't judged`() {
        for (typed in listOf("||münchen.de", "||*.münchen.de^", "münchen.de\$important", "|münchen.de^")) {
            assertEquals(invalid(typed, AdGuardAccessError.NoEffect), build(DisallowedDomains, typed))
            assertEquals(typed, AdGuardAccessKind.NoEffect, adGuardAccessRow(DisallowedDomains, typed).kind)
        }
        assertEquals(valid("/münchen/"), build(DisallowedDomains, "/münchen/"))
        assertEquals(AdGuardAccessKind.Custom, adGuardAccessRow(DisallowedDomains, "/münchen/").kind)
    }

    @Test
    fun `an entry may have 1024 characters`() {
        val longest = "/" + "a".repeat(1022) + "/"
        assertEquals(valid(longest), build(DisallowedDomains, longest))
        assertEquals(invalid("/a" + longest.drop(1), AdGuardAccessError.TooLong), build(DisallowedDomains, "/a" + longest.drop(1)))
    }

    // --- several at once ---

    @Test
    fun `one entry per line, blanks and repeats left out, order kept`() {
        assertEquals(valid("AS1", "1.1.1.1", "::1"), build(DisallowedClients, " 1 \r\n\r\n1.1.1.1\n  \nAS1\n::1\n"))
        assertEquals(AdGuardAccessInput.Empty, build(DisallowedClients, " \n\r\n "))
    }

    @Test
    fun `one wrong line is named and holds back everything`() {
        assertEquals(invalid("bad value", AdGuardAccessError.NotClient), build(DisallowedClients, "1.1.1.1\nbad value\nworse"))
    }

    @Test
    fun `entries that are stored already are skipped, only those alone are a duplicate`() {
        val stored = listOf("AS1", "Example.com")
        assertEquals(valid("1.1.1.1"), build(DisallowedClients, "1\n1.1.1.1", stored))
        assertEquals(invalid("AS1", AdGuardAccessError.Duplicate), build(DisallowedClients, "1", stored))
        assertEquals(invalid("example.com", AdGuardAccessError.Duplicate), build(DisallowedDomains, "example.com", stored))
    }

    @Test
    fun `the entry being edited is no duplicate of itself, another one is`() {
        val stored = listOf("a.example", "b.example")
        assertEquals(valid("a.example"), build(DisallowedDomains, "a.example", stored, replacing = "a.example"))
        assertEquals(invalid("b.example", AdGuardAccessError.Duplicate), build(DisallowedDomains, "b.example", stored, replacing = "a.example"))
    }

    // --- what a row says ---

    @Test
    fun `a row says what the entry covers`() {
        fun kind(list: AdGuardAccessList, stored: String) = adGuardAccessRow(list, stored).kind
        assertEquals(AdGuardAccessKind.Address, kind(AllowedClients, "203.0.113.7"))
        assertEquals(AdGuardAccessKind.Address, kind(AllowedClients, "2001:db8::1"))
        assertEquals(AdGuardAccessKind.Range, kind(DisallowedClients, "192.168.0.0/24"))
        assertEquals(AdGuardAccessKind.Network, kind(DisallowedClients, "AS01234"))
        assertEquals(AdGuardAccessKind.Custom, kind(DisallowedClients, "???"))
        assertEquals(AdGuardAccessKind.NameOnly, kind(DisallowedDomains, "example.org"))
        assertEquals(AdGuardAccessKind.BelowOnly, kind(DisallowedDomains, "*.example.org"))
        assertEquals(AdGuardAccessKind.NameAndBelow, kind(DisallowedDomains, "||example.org^"))
        for (custom in listOf("/regex/", "@@||example.org^", "||example.org^\$dnstype=A")) {
            assertEquals(custom, AdGuardAccessKind.Custom, kind(DisallowedDomains, custom))
        }
        for (idle in listOf("*", "", " ", "! note", "!rule||x.example^", "münchen.de", "*.münchen.de", "||münchen.de^", "example.com.", "https://a.example/")) {
            assertEquals(idle, AdGuardAccessKind.NoEffect, kind(DisallowedDomains, idle))
        }
    }

    @Test
    fun `the wider form of a domain entry`() {
        assertEquals("||example.org^", widerAccessEntry("example.org"))
        assertEquals("||example.org^", widerAccessEntry("*.example.org"))
        assertNull(widerAccessEntry("||example.org^"))
        assertNull(widerAccessEntry("/regex/"))
    }

    // --- edits, on the list as AdGuard stores it now ---

    @Test
    fun `new entries go on top and everything else stays`() {
        assertEquals(listOf("c", "d", "a", "b", "b"), saveAccessEntries(listOf("c", "d"), null)(listOf("a", "b", "b")))
    }

    @Test
    fun `an entry added elsewhere meanwhile isn't added twice, and nothing new refuses`() {
        assertEquals(listOf("d", "C", "a"), saveAccessEntries(listOf("c", "d"), null)(listOf("C", "a")))
        assertNull(saveAccessEntries(listOf("c"), null)(listOf("C", "a")))
    }

    @Test
    fun `an edit keeps the place, and refuses when its entry is gone or the new one is there`() {
        assertEquals(listOf("a", "x", "c"), saveAccessEntries(listOf("x"), "b")(listOf("a", "b", "c")))
        assertEquals(listOf("a", "x", "y", "c"), saveAccessEntries(listOf("x", "y"), "b")(listOf("a", "b", "c")))
        assertEquals(listOf("a", "B"), saveAccessEntries(listOf("B"), "b")(listOf("a", "b")))
        assertNull(saveAccessEntries(listOf("x"), "b")(listOf("a", "c")))
        assertNull(saveAccessEntries(listOf("c"), "b")(listOf("a", "b", "c")))
    }

    @Test
    fun `removing takes one copy, and refuses when there is none`() {
        assertEquals(listOf("a", "b"), removeAccessEntry("b")(listOf("b", "a", "b")))
        assertNull(removeAccessEntry("x")(listOf("a")))
    }

    // --- what locks this phone or the app out ---

    private val host = "api.adguard-dns.io"
    private val open = AdGuardAccessState(enabled = true, allowed = emptyList(), disallowed = emptyList(), domains = emptyList())

    private fun risk(before: AdGuardAccessState, change: AdGuardAccessChange) = accessRisk(before, before.after(change), host)

    private fun adding(list: AdGuardAccessList, entry: String, before: AdGuardAccessState = open) =
        risk(before, AdGuardAccessChange.Save(list, listOf(entry), replacing = null))

    @Test
    fun `a range wider than any one network is asked about, only where it disallows`() {
        for (wide in listOf("0.0.0.0/0", "::/0", "10.0.0.0/7", "2000::/3", "::/15")) {
            assertEquals(wide, AdGuardAccessRisk.Everybody, adding(DisallowedClients, wide))
            assertNull(wide, adding(AllowedClients, wide))
        }
        for (normal in listOf("10.0.0.0/8", "2001::/16", "1.2.3.4", "AS1234")) assertNull(normal, adding(DisallowedClients, normal))
    }

    @Test
    fun `a domain entry that covers AdGuard's API is asked about`() {
        for (entry in listOf(host, "API.AdGuard-DNS.io", "*.adguard-dns.io", "||adguard-dns.io^", "||io^", "||adguard-dns.io^\$dnstype=A", "||adguard-dns.io",
            "|api.adguard-dns.io^", "api.adguard-dns.io^", "api.adguard-dns.io\$important", "||*.adguard-dns.io^", "||adguard-dns.*^", "api.*.io", "/io/")) {
            assertEquals(entry, AdGuardAccessRisk.AdGuardItself, adding(DisallowedDomains, entry))
        }
        for (entry in listOf("adguard-dns.io", "||my-adguard-dns.io^", "||guard-dns.io^", "*.guard-dns.io", "@@||adguard-dns.io^", "*.api.adguard-dns.io", "*.my.io", "||d.adguard-dns.com^", "/^io/", "||*.example^", "*", "^", "adguard-dns.*")) {
            assertNull(entry, adding(DisallowedDomains, entry))
        }
    }

    @Test
    fun `an exception keeps the API reachable, removing it is asked about`() {
        val kept = open.copy(domains = listOf("@@||api.adguard-dns.io^", "||adguard-dns.io^"))
        assertNull(accessRisk(open, kept, host))
        assertEquals(AdGuardAccessRisk.AdGuardItself, risk(kept, AdGuardAccessChange.Remove(DisallowedDomains, "@@||api.adguard-dns.io^")))
        assertNull(risk(kept, AdGuardAccessChange.Remove(DisallowedDomains, "||adguard-dns.io^")))
    }

    @Test
    fun `switching Access on is asked about when a stored entry locks out`() {
        val off = open.copy(enabled = false)
        assertNull(adding(DisallowedClients, "0.0.0.0/0", off))
        assertEquals(AdGuardAccessRisk.Everybody, risk(off.copy(disallowed = listOf("0.0.0.0/0")), AdGuardAccessChange.Enable(true)))
        assertEquals(AdGuardAccessRisk.AdGuardItself, risk(off.copy(domains = listOf("||adguard-dns.io^")), AdGuardAccessChange.Enable(true)))
        assertNull(risk(off.copy(disallowed = listOf("1.2.3.4")), AdGuardAccessChange.Enable(true)))
        assertNull(risk(open.copy(disallowed = listOf("0.0.0.0/0")), AdGuardAccessChange.Enable(false)))
    }

    @Test
    fun `taking away an allowed client is asked about while everybody else is disallowed`() {
        val few = open.copy(allowed = listOf("1.1.1.1", "2.2.2.2"), disallowed = listOf("0.0.0.0/0", "::/0"))
        assertEquals(AdGuardAccessRisk.AllowedRemoved, risk(few, AdGuardAccessChange.Remove(AllowedClients, "1.1.1.1")))
        assertEquals(AdGuardAccessRisk.AllowedRemoved, risk(few, AdGuardAccessChange.Save(AllowedClients, listOf("3.3.3.3"), "1.1.1.1")))
        assertNull(risk(few, AdGuardAccessChange.Save(AllowedClients, listOf("3.3.3.3"), null)))
        assertNull(risk(few.copy(disallowed = listOf("9.9.9.9")), AdGuardAccessChange.Remove(AllowedClients, "1.1.1.1")))
        assertNull(risk(few.copy(enabled = false), AdGuardAccessChange.Remove(AllowedClients, "1.1.1.1")))
    }

    @Test
    fun `what already applies isn't asked about again`() {
        val shut = open.copy(disallowed = listOf("0.0.0.0/0"), domains = listOf("||adguard-dns.io^"))
        assertNull(adding(DisallowedClients, "1.2.3.4", shut))
        assertNull(adding(DisallowedDomains, "||io^", shut))
        assertNull(risk(shut, AdGuardAccessChange.Remove(DisallowedClients, "0.0.0.0/0")))
        // The other half of "everybody": IPv6 was still open.
        assertEquals(AdGuardAccessRisk.Everybody, adding(DisallowedClients, "::/0", shut))
    }

    // --- the same for user rules (Task 5) ---

    private fun cutOff(before: List<String>, after: List<String>, beforeOn: Boolean = true, afterOn: Boolean = true) =
        userRulesCutOff(beforeOn, before, afterOn, after, host)

    @Test
    fun `a pattern that matches AdGuard's API is noticed`() {
        assertTrue(cutOff(emptyList(), listOf("/adguard-dns\\.io$/")))
        assertTrue("options after it", cutOff(listOf("@@||adguard-dns.io^"), listOf("@@||adguard-dns.io^", "/ADGUARD/\$important")))
        assertTrue("spaces around a rule don't matter to AdGuard", cutOff(emptyList(), listOf("  ||adguard-dns.io^ ")))
        assertFalse("another name", cutOff(emptyList(), listOf("/^ads[0-9]/")))
        assertFalse("AdGuard ignores what is no pattern", cutOff(emptyList(), listOf("/(unclosed/", "/", "//", "/adguard")))
    }

    @Test
    fun `a user rule that newly blocks AdGuard's API is noticed however it comes about`() {
        assertTrue(cutOff(emptyList(), listOf("||adguard-dns.io^")))
        assertTrue(cutOff(emptyList(), listOf("||API.adguard-dns.io^")))
        assertTrue(cutOff(emptyList(), listOf("||adguard-dns.io^\$important")))
        assertTrue("hosts file", cutOff(emptyList(), listOf("0.0.0.0 x.example api.adguard-dns.io")))
        assertTrue("switched on", cutOff(listOf("!rule||adguard-dns.io^"), listOf("||adguard-dns.io^")))
        assertTrue("page switch", cutOff(listOf("||adguard-dns.io^"), listOf("||adguard-dns.io^"), beforeOn = false))
        assertTrue("exception gone", cutOff(listOf("@@||adguard-dns.io^", "||adguard-dns.io^"), listOf("||adguard-dns.io^")))
        assertTrue("important beats the exception", cutOff(listOf("@@||adguard-dns.io^"), listOf("||adguard-dns.io^\$important", "@@||adguard-dns.io^")))
    }

    @Test
    fun `other user rules aren't asked about`() {
        assertFalse(cutOff(emptyList(), listOf("||ads.example^", "! ||adguard-dns.io^", "||my-adguard-dns.io^", "@@||adguard-dns.io^")))
        assertFalse("hosts file", cutOff(emptyList(), listOf("0.0.0.0 adguard-dns.io", ":: x.example", "# 0.0.0.0 api.adguard-dns.io")))
        assertFalse("switched off", cutOff(emptyList(), listOf("!rule||adguard-dns.io^")))
        assertFalse("page off", cutOff(emptyList(), listOf("||adguard-dns.io^"), afterOn = false))
        assertFalse("excepted", cutOff(emptyList(), listOf("@@||api.adguard-dns.io^", "||adguard-dns.io^")))
        assertFalse("already blocked", cutOff(listOf("||adguard-dns.io^"), listOf("||x.example^", "||adguard-dns.io^")))
        assertFalse("removed", cutOff(listOf("||adguard-dns.io^"), emptyList()))
    }

    @Test
    fun `entries stay out of logs and crash reports`() {
        val secret = "secret.example"
        val shown = listOf(
            adGuardAccessRow(DisallowedDomains, secret),
            build(DisallowedDomains, secret),
            build(DisallowedClients, secret),
            open.copy(domains = listOf(secret), allowed = listOf(secret), disallowed = listOf(secret)),
            AdGuardAccessChange.Save(DisallowedDomains, listOf(secret), secret),
            AdGuardAccessChange.Remove(DisallowedDomains, secret),
        ).joinToString()
        assertFalse(shown, secret in shown)
    }

    // --- moving this phone to another server ---

    private fun gate(access: AdGuardAccessState = open, rulesOn: Boolean = true, rules: List<String> = emptyList()) =
        AdGuardServerGate(access, rulesOn, rules)

    @Test
    fun `moving to a server that disallows everybody cuts this phone off`() {
        val closed = gate(open.copy(disallowed = listOf("0.0.0.0/0")))
        assertTrue(movingCutsOff(gate(), closed, host))
        assertFalse(movingCutsOff(gate(), gate(closed.access.copy(enabled = false)), host))
        // It works on such a server already, with the same exceptions.
        assertFalse(movingCutsOff(closed, closed, host))
        assertTrue(movingCutsOff(gate(closed.access.copy(allowed = listOf("203.0.113.7"))), closed, host))
    }

    @Test
    fun `moving to a server that refuses AdGuard itself cuts the app off`() {
        assertTrue(movingCutsOff(gate(), gate(open.copy(domains = listOf("||adguard-dns.io^"))), host))
        assertTrue(movingCutsOff(gate(), gate(rules = listOf("||adguard-dns.io^")), host))
        assertFalse(movingCutsOff(gate(), gate(rulesOn = false, rules = listOf("||adguard-dns.io^")), host))
        assertFalse(movingCutsOff(gate(rules = listOf("||adguard-dns.io^")), gate(rules = listOf("||adguard-dns.io^")), host))
        assertFalse(movingCutsOff(gate(), gate(rules = listOf("||ads.example^")), host))
    }

    @Test
    fun `an unknown target may cut off, an unknown start hides nothing`() {
        assertTrue(movingCutsOff(gate(), null, host))
        assertFalse(movingCutsOff(null, gate(), host))
        assertTrue(movingCutsOff(null, gate(rules = listOf("||adguard-dns.io^")), host))
    }

    // --- protection switched on ---

    @Test
    fun `protection that wakes a rule against AdGuard cuts the app off`() {
        val rule = "||adguard-dns.io^"
        assertTrue(protectionCutsOff(gate(rules = listOf(rule)), host))
        assertFalse("switched off, the rules stay asleep", protectionCutsOff(gate(rulesOn = false, rules = listOf(rule)), host))
        assertFalse("excepted", protectionCutsOff(gate(rules = listOf(rule, "@@$rule")), host))
        assertFalse("another site", protectionCutsOff(gate(rules = listOf("||ads.example^")), host))
    }

    @Test
    fun `Access refuses with protection off too, so protection changes nothing about it`() {
        assertFalse(protectionCutsOff(gate(open.copy(domains = listOf("||adguard-dns.io^"), disallowed = listOf("0.0.0.0/0"))), host))
    }

    @Test
    fun `settings that couldn't be read count as the worse case`() = assertTrue(protectionCutsOff(null, host))

    // --- the category "Software", which holds AdGuard's own address (plan 2026-12-27-adguard-parental-categories, Task 1) ---

    private val exception = "@@||adguard-dns.io^"
    private fun software(blocked: Boolean? = true, parentalOn: Boolean = true, rulesOn: Boolean = true, rules: List<String> = emptyList()) =
        gate(rulesOn = rulesOn, rules = rules).copy(parentalOn = parentalOn, softwareBlocked = blocked)

    @Test
    fun `protection wakes the category too`() {
        assertTrue(protectionCutsOff(software(), host))
        assertFalse("it sleeps while Parental control is off", protectionCutsOff(software(parentalOn = false), host))
        assertFalse("not blocked", protectionCutsOff(software(blocked = false), host))
        assertTrue("couldn't be read", protectionCutsOff(software(blocked = null), host))
        assertFalse("excepted", protectionCutsOff(software(rules = listOf(exception)), host))
        assertTrue("the exception is switched off", protectionCutsOff(software(rulesOn = false, rules = listOf(exception)), host))
    }

    @Test
    fun `moving to a server that blocks it cuts the app off, unless the old one did too`() {
        assertTrue(movingCutsOff(gate(), software(), host))
        assertTrue(movingCutsOff(null, software(), host))
        assertFalse(movingCutsOff(software(), software(), host))
        assertTrue("unknown on the old server is no excuse", movingCutsOff(software(blocked = null), software(), host))
        assertTrue("unknown on the new one may be", movingCutsOff(gate(), software(blocked = null), host))
        assertFalse(movingCutsOff(gate(), software(parentalOn = false), host))
    }

    @Test
    fun `the question names the category only when nothing else blocks AdGuard`() {
        assertTrue(software().softwareAloneBlocks(host))
        assertFalse(software(rules = listOf("||adguard-dns.io^")).softwareAloneBlocks(host))
        assertFalse(software(blocked = null).softwareAloneBlocks(host))
        assertFalse(software(parentalOn = false).softwareAloneBlocks(host))
        assertFalse(software(rules = listOf(exception)).softwareAloneBlocks(host))
    }

    // --- own blocklists: the app can't look into them (live 2026-12-27: one with ||adguard-dns.io^ cuts the app off) ---

    private fun ownListGate(rulesOn: Boolean = true, vararg rules: String) =
        AdGuardServerGate(AdGuardAccessState(false, emptyList(), emptyList(), emptyList()), rulesOn, rules.toList(), customListOn = true)

    @Test
    fun `an own list asks unless an own rule keeps AdGuard open`() {
        assertEquals(AdGuardExceptionOffer.Offered, exceptionOffer(ownListGate(), host))
        assertNull(exceptionOffer(ownListGate(true, KEEP_ADGUARD_OPEN), host))
        assertNull("a wider one does too", exceptionOffer(ownListGate(true, "@@||io^"), host))
        assertEquals("switched off it does nothing", AdGuardExceptionOffer.Offered, exceptionOffer(ownListGate(true, "!rule$KEEP_ADGUARD_OPEN"), host))
        assertEquals("for another name", AdGuardExceptionOffer.Offered, exceptionOffer(ownListGate(true, "@@||example.com^"), host))
    }

    @Test
    fun `with User rules off an exception wouldn't help, so it isn't offered`() {
        assertEquals(AdGuardExceptionOffer.RulesOff, exceptionOffer(ownListGate(false), host))
        assertEquals("it is there, asleep", AdGuardExceptionOffer.RulesOff, exceptionOffer(ownListGate(false, KEEP_ADGUARD_OPEN), host))
    }

    @Test
    fun `what couldn't be read is asked about without an offer`() {
        assertEquals(AdGuardExceptionOffer.Unknown, exceptionOffer(null, host))
    }

    @Test
    fun `nothing is asked where AdGuard is blocked already`() {
        // Whoever sees this page doesn't use that server; a list can't make it worse.
        assertNull(exceptionOffer(ownListGate(true, "||adguard-dns.io^"), host))
    }

    @Test
    fun `the rule the app offers does keep the app's address open`() {
        assertTrue(keepsOpen(rulesOn = true, listOf(KEEP_ADGUARD_OPEN), host))
        assertFalse(keepsOpen(rulesOn = false, listOf(KEEP_ADGUARD_OPEN), host))
    }

    // --- the rule that keeps AdGuard open goes ---

    private fun ruleRisk(before: List<String>, after: List<String>, onBefore: Boolean = true, onAfter: Boolean = true) =
        userRulesRisk(onBefore, before, onAfter, after, host)

    @Test
    fun `the last rule that keeps AdGuard open is asked about, whatever way it goes`() {
        val kept = listOf("||ads.example^", KEEP_ADGUARD_OPEN)
        assertEquals("deleted", AdGuardAccessRisk.ExceptionGoes, ruleRisk(kept, listOf("||ads.example^")))
        assertEquals("switched off", AdGuardAccessRisk.ExceptionGoes, ruleRisk(kept, listOf("||ads.example^", "!rule$KEEP_ADGUARD_OPEN")))
        assertEquals("another list", AdGuardAccessRisk.ExceptionGoes, ruleRisk(kept, listOf("||other.example^")))
        assertEquals("the page off", AdGuardAccessRisk.ExceptionGoes, ruleRisk(kept, kept, onAfter = false))
        assertEquals("a rule was held back too", AdGuardAccessRisk.AdGuardItself, ruleRisk(listOf("||io^", KEEP_ADGUARD_OPEN), listOf("||io^")))
    }

    @Test
    fun `nothing is asked while another rule keeps it open, or none did`() {
        assertNull(ruleRisk(listOf(KEEP_ADGUARD_OPEN, KEEP_ADGUARD_OPEN), listOf(KEEP_ADGUARD_OPEN)))
        assertNull(ruleRisk(listOf(KEEP_ADGUARD_OPEN, "@@||io^"), listOf("@@||io^")))
        assertNull("asleep before", ruleRisk(listOf(KEEP_ADGUARD_OPEN), emptyList(), onBefore = false, onAfter = false))
        assertNull("any other rule", ruleRisk(listOf("||ads.example^", KEEP_ADGUARD_OPEN), listOf(KEEP_ADGUARD_OPEN)))
    }
}
